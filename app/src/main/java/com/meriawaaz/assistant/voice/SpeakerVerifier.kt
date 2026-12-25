package com.meriawaaz.assistant.voice

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt

data class VerificationResult(
    val isOwner: Boolean,
    val scorePercent: Int,
    val messageUr: String,
    val messageEn: String
)

/**
 * Pluggable interface so the offline MFCC verifier can be upgraded later
 * to a neural speaker-embedding model (e.g., TFLite ECAPA-TDNN / SpeechBrain)
 * without touching UI or service code.
 */
interface VoiceVerifierEngine {
    fun isEnrolled(): Boolean
    fun getSampleCount(): Int
    fun enrollSample(pcm: ShortArray): Boolean
    fun clearProfile()
    fun verify(pcm: ShortArray, thresholdPercent: Int): VerificationResult
}

/**
 * Offline Owner Voice Lock using multi-sample MFCC + Pitch + Spectral embeddings.
 * Only the enrolled owner's voice passes the configured threshold.
 */
class SpeakerVerifier(context: Context) : VoiceVerifierEngine {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val sampleEmbeddings = mutableListOf<DoubleArray>()
    private var centroid: DoubleArray? = null
    private var featureStds: DoubleArray? = null

    init {
        loadProfile()
    }

    override fun isEnrolled(): Boolean = sampleEmbeddings.isNotEmpty() && centroid != null

    override fun getSampleCount(): Int = sampleEmbeddings.size

    override fun enrollSample(pcm: ShortArray): Boolean {
        val raw = MfccExtractor.extractEmbedding(pcm) ?: return false
        val emb = MfccExtractor.normalizeWithoutEnergy(raw)
        sampleEmbeddings.add(emb)
        if (sampleEmbeddings.size > MAX_SAMPLES) {
            sampleEmbeddings.removeAt(0)
        }
        recomputeCentroidAndStats()
        saveProfile()
        return true
    }

    override fun clearProfile() {
        sampleEmbeddings.clear()
        centroid = null
        featureStds = null
        prefs.edit().remove(KEY_PROFILE).apply()
    }

    override fun verify(pcm: ShortArray, thresholdPercent: Int): VerificationResult {
        if (!isEnrolled()) {
            return VerificationResult(
                isOwner = true,
                scorePercent = 100,
                messageUr = "ابھی مالک کی آواز ریکارڈ نہیں ہے (سب کو اجازت)",
                messageEn = "No owner voice enrolled yet (unlocked)"
            )
        }
        val raw = MfccExtractor.extractEmbedding(pcm)
            ?: return VerificationResult(
                isOwner = false,
                scorePercent = 0,
                messageUr = "آواز واضح نہیں سنائی دی، دوبارہ بولیں",
                messageEn = "Voice too quiet or unclear"
            )
        val probe = MfccExtractor.normalizeWithoutEnergy(raw)
        val c = centroid ?: return VerificationResult(false, 0, "پروفائل لوڈ نہیں ہو سکا", "Profile error")

        // Combine best sample cosine similarity + centroid cosine + normalized distance score
        val centroidCos = MfccExtractor.cosineSimilarity(probe, c)
        val bestSampleCos = sampleEmbeddings.maxOfOrNull { MfccExtractor.cosineSimilarity(probe, it) } ?: centroidCos
        val blendedCos = 0.55 * centroidCos + 0.45 * bestSampleCos

        val dist = MfccExtractor.weightedDistance(probe, c, featureStds)
        // Map distance smoothly: 0 -> ~1.0, 1.5 -> ~0.68, 3.0 -> ~0.35, 5.0 -> ~0.12
        val distScore = exp(-0.28 * dist)

        // Cosine for same speaker timbre usually falls ~0.82..0.99; different speaker ~0.50..0.85
        val cosScore = ((blendedCos - 0.50) / 0.48).coerceIn(0.0, 1.0)

        val combined = (0.55 * cosScore + 0.45 * distScore).coerceIn(0.0, 1.0)
        val percent = (combined * 100.0).toInt().coerceIn(0, 100)
        val matched = percent >= thresholdPercent

        return if (matched) {
            VerificationResult(
                isOwner = true,
                scorePercent = percent,
                messageUr = "مالک کی آواز تصدیق ہو گئی ($percent%)",
                messageEn = "Owner voice verified ($percent%)"
            )
        } else {
            VerificationResult(
                isOwner = false,
                scorePercent = percent,
                messageUr = "معذرت! یہ آواز مالک کی نہیں لگتی ($percent% < $thresholdPercent%)",
                messageEn = "Access denied: voice mismatch ($percent% < $thresholdPercent%)"
            )
        }
    }

    private fun recomputeCentroidAndStats() {
        val count = sampleEmbeddings.size
        if (count == 0) {
            centroid = null
            featureStds = null
            return
        }
        val dim = MfccExtractor.EMBEDDING_DIM
        val mean = DoubleArray(dim)
        for (emb in sampleEmbeddings) {
            for (i in 0 until dim) mean[i] += emb[i]
        }
        for (i in 0 until dim) mean[i] = mean[i] / count

        val std = DoubleArray(dim)
        if (count > 1) {
            for (i in 0 until dim) {
                var v = 0.0
                for (emb in sampleEmbeddings) {
                    v += (emb[i] - mean[i]).pow(2)
                }
                std[i] = sqrt(v / count).coerceAtLeast(0.8)
            }
        } else {
            for (i in 0 until dim) std[i] = 1.6
        }
        centroid = mean
        featureStds = std
    }

    private fun saveProfile() {
        val root = JSONObject()
        val arr = JSONArray()
        for (emb in sampleEmbeddings) {
            val row = JSONArray()
            emb.forEach { row.put(it) }
            arr.put(row)
        }
        root.put("samples", arr)
        root.put("dim", MfccExtractor.EMBEDDING_DIM)
        prefs.edit().putString(KEY_PROFILE, root.toString()).apply()
    }

    private fun loadProfile() {
        sampleEmbeddings.clear()
        val raw = prefs.getString(KEY_PROFILE, null) ?: return
        try {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("samples") ?: return
            for (i in 0 until arr.length()) {
                val row = arr.getJSONArray(i)
                if (row.length() == MfccExtractor.EMBEDDING_DIM) {
                    val emb = DoubleArray(row.length()) { row.getDouble(it) }
                    sampleEmbeddings.add(emb)
                }
            }
            recomputeCentroidAndStats()
        } catch (_: Exception) {
            sampleEmbeddings.clear()
            centroid = null
            featureStds = null
        }
    }

    companion object {
        private const val PREFS_NAME = "meri_awaaz_voice_profile"
        private const val KEY_PROFILE = "owner_voiceprint_v1"
        const val RECOMMENDED_SAMPLES = 3
        private const val MAX_SAMPLES = 6
    }
}
