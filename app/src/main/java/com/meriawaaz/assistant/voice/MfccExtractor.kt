package com.meriawaaz.assistant.voice

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin acoustic feature extractor for offline speaker verification.
 * Extracts a fixed 32-dimensional voiceprint embedding from 16kHz mono PCM audio:
 * - 13 mean MFCC coefficients
 * - 13 std-dev MFCC coefficients (timbre variation signature)
 * - 2 pitch stats (mean & normalized std from autocorrelation)
 * - 4 spectral/prosody features (centroid, rolloff, ZCR, voiced ratio)
 */
object MfccExtractor {

    const val SAMPLE_RATE = 16000
    private const val FRAME_SIZE = 512      // 32ms @ 16kHz (power of 2 for FFT)
    private const val FRAME_STEP = 256      // 16ms hop
    private const val NUM_MEL_FILTERS = 26
    private const val NUM_MFCC = 13
    const val EMBEDDING_DIM = 32

    private val hammingWindow = DoubleArray(FRAME_SIZE) { n ->
        0.54 - 0.46 * cos(2.0 * PI * n / (FRAME_SIZE - 1))
    }

    private val melFilterBank: Array<DoubleArray> by lazy { buildMelFilterBank() }

    /**
     * Extract a normalized speaker embedding vector from raw 16-bit PCM samples.
     * Returns null if there is not enough voiced speech in the buffer.
     */
    fun extractEmbedding(samples: ShortArray): DoubleArray? {
        if (samples.size < FRAME_SIZE * 4) return null

        // Convert to normalized float [-1, 1] and remove DC offset
        val mean = samples.average()
        val signal = DoubleArray(samples.size) { (samples[it] - mean) / 32768.0 }

        // Pre-emphasis filter to boost vocal formants
        val emphasized = DoubleArray(signal.size)
        emphasized[0] = signal[0]
        for (i in 1 until signal.size) {
            emphasized[i] = signal[i] - 0.97 * signal[i - 1]
        }

        // Compute adaptive energy threshold for simple VAD trimming
        val frameEnergies = mutableListOf<Double>()
        var offset = 0
        while (offset + FRAME_SIZE <= emphasized.size) {
            var e = 0.0
            for (i in 0 until FRAME_SIZE) {
                val v = signal[offset + i]
                e += v * v
            }
            frameEnergies.add(e / FRAME_SIZE)
            offset += FRAME_STEP
        }
        if (frameEnergies.isEmpty()) return null

        val maxEnergy = frameEnergies.maxOrNull() ?: 0.0
        if (maxEnergy < 0.00015) return null // Too quiet (no speech)
        val vadThreshold = (maxEnergy * 0.08).coerceAtLeast(0.00008)

        val mfccFrames = mutableListOf<DoubleArray>()
        val pitchValues = mutableListOf<Double>()
        val centroids = mutableListOf<Double>()
        val rolloffs = mutableListOf<Double>()
        val zcrs = mutableListOf<Double>()

        val halfFft = FRAME_SIZE / 2 + 1
        val real = DoubleArray(FRAME_SIZE)
        val imag = DoubleArray(FRAME_SIZE)
        val powerSpec = DoubleArray(halfFft)

        var frameIdx = 0
        offset = 0
        while (offset + FRAME_SIZE <= emphasized.size) {
            val isVoiced = frameEnergies[frameIdx] >= vadThreshold
            if (isVoiced) {
                // Zero-crossing rate on raw signal frame
                var crossings = 0
                for (i in 1 until FRAME_SIZE) {
                    val prev = signal[offset + i - 1]
                    val curr = signal[offset + i]
                    if ((prev >= 0 && curr < 0) || (prev < 0 && curr >= 0)) crossings++
                }
                zcrs.add(crossings.toDouble() / FRAME_SIZE)

                // Windowed FFT
                for (i in 0 until FRAME_SIZE) {
                    real[i] = emphasized[offset + i] * hammingWindow[i]
                    imag[i] = 0.0
                }
                fft(real, imag)

                var totalMag = 0.0
                var weightedFreq = 0.0
                for (k in 0 until halfFft) {
                    val magSq = real[k] * real[k] + imag[k] * imag[k]
                    powerSpec[k] = magSq / FRAME_SIZE
                    val mag = sqrt(magSq)
                    totalMag += mag
                    weightedFreq += k * mag
                }

                // Spectral centroid (normalized 0..1)
                if (totalMag > 1e-8) {
                    centroids.add((weightedFreq / totalMag) / halfFft)
                    var cum = 0.0
                    val target = totalMag * 0.85
                    var rBin = halfFft - 1
                    for (k in 0 until halfFft) {
                        cum += sqrt(real[k] * real[k] + imag[k] * imag[k])
                        if (cum >= target) {
                            rBin = k
                            break
                        }
                    }
                    rolloffs.add(rBin.toDouble() / halfFft)
                }

                // Mel filterbank energies -> log -> DCT -> 13 MFCCs
                val logMel = DoubleArray(NUM_MEL_FILTERS)
                for (m in 0 until NUM_MEL_FILTERS) {
                    var sum = 0.0
                    val filter = melFilterBank[m]
                    for (k in 0 until halfFft) {
                        sum += powerSpec[k] * filter[k]
                    }
                    logMel[m] = ln(sum.coerceAtLeast(1e-10))
                }
                mfccFrames.add(dct(logMel, NUM_MFCC))

                // Pitch estimate via autocorrelation (human voice 75Hz - 380Hz)
                val pitch = estimatePitchHz(signal, offset, FRAME_SIZE)
                if (pitch in 70.0..400.0) {
                    pitchValues.add(pitch)
                }
            }
            offset += FRAME_STEP
            frameIdx++
        }

        // Require at least ~120ms of voiced speech
        if (mfccFrames.size < 8) return null

        val embedding = DoubleArray(EMBEDDING_DIM)

        // 0..12: MFCC mean
        for (c in 0 until NUM_MFCC) {
            var s = 0.0
            for (f in mfccFrames) s += f[c]
            embedding[c] = s / mfccFrames.size
        }

        // 13..25: MFCC std dev
        for (c in 0 until NUM_MFCC) {
            val mu = embedding[c]
            var v = 0.0
            for (f in mfccFrames) {
                val d = f[c] - mu
                v += d * d
            }
            embedding[NUM_MFCC + c] = sqrt(v / mfccFrames.size)
        }

        // 26..27: Pitch mean & std (scaled to comparable magnitude)
        val pitchMean = if (pitchValues.isNotEmpty()) pitchValues.average() else 150.0
        val pitchStd = if (pitchValues.size > 1) {
            sqrt(pitchValues.map { (it - pitchMean).pow(2) }.average())
        } else 25.0
        embedding[26] = (log10(pitchMean.coerceAtLeast(50.0)) - 2.0) * 6.0
        embedding[27] = (pitchStd / 100.0).coerceIn(0.0, 2.0) * 3.0

        // 28..31: Spectral centroid, rolloff, ZCR, voiced ratio
        embedding[28] = (if (centroids.isNotEmpty()) centroids.average() else 0.25) * 8.0
        embedding[29] = (if (rolloffs.isNotEmpty()) rolloffs.average() else 0.5) * 6.0
        embedding[30] = (if (zcrs.isNotEmpty()) zcrs.average() else 0.1) * 10.0
        embedding[31] = (mfccFrames.size.toDouble() / frameEnergies.size.coerceAtLeast(1)) * 4.0

        return embedding
    }

    /**
     * Quick RMS amplitude (0..32768) for low-battery VAD sleep gate and waveform meter.
     */
    fun computeRms(samples: ShortArray, count: Int = samples.size): Double {
        if (count <= 0) return 0.0
        var sum = 0.0
        for (i in 0 until count) {
            val v = samples[i].toDouble()
            sum += v * v
        }
        return sqrt(sum / count)
    }

    private fun estimatePitchHz(signal: DoubleArray, offset: Int, len: Int): Double {
        val minLag = SAMPLE_RATE / 380 // ~42
        val maxLag = (SAMPLE_RATE / 75).coerceAtMost(len / 2) // ~213
        var bestLag = -1
        var bestCorr = 0.0
        var zeroLag = 0.0
        for (i in 0 until len - maxLag) {
            zeroLag += signal[offset + i] * signal[offset + i]
        }
        if (zeroLag < 1e-6) return -1.0

        for (lag in minLag..maxLag) {
            var corr = 0.0
            for (i in 0 until len - maxLag) {
                corr += signal[offset + i] * signal[offset + i + lag]
            }
            val norm = corr / zeroLag
            if (norm > bestCorr) {
                bestCorr = norm
                bestLag = lag
            }
        }
        return if (bestCorr > 0.35 && bestLag > 0) SAMPLE_RATE.toDouble() / bestLag else -1.0
    }

    private fun hzToMel(hz: Double): Double = 2595.0 * log10(1.0 + hz / 700.0)
    private fun melToHz(mel: Double): Double = 700.0 * (10.0.pow(mel / 2595.0) - 1.0)

    private fun buildMelFilterBank(): Array<DoubleArray> {
        val halfFft = FRAME_SIZE / 2 + 1
        val lowMel = hzToMel(80.0)
        val highMel = hzToMel(SAMPLE_RATE / 2.0)
        val melPoints = DoubleArray(NUM_MEL_FILTERS + 2) { i ->
            lowMel + (highMel - lowMel) * i / (NUM_MEL_FILTERS + 1)
        }
        val binPoints = IntArray(NUM_MEL_FILTERS + 2) { i ->
            ((FRAME_SIZE + 1) * melToHz(melPoints[i]) / SAMPLE_RATE).toInt().coerceIn(0, halfFft - 1)
        }

        val bank = Array(NUM_MEL_FILTERS) { DoubleArray(halfFft) }
        for (m in 1..NUM_MEL_FILTERS) {
            val left = binPoints[m - 1]
            val center = binPoints[m]
            val right = binPoints[m + 1]
            if (center > left) {
                for (k in left until center) {
                    bank[m - 1][k] = (k - left).toDouble() / (center - left)
                }
            }
            if (right > center) {
                for (k in center..right) {
                    bank[m - 1][k] = (right - k).toDouble() / (right - center)
                }
            }
        }
        return bank
    }

    private fun dct(input: DoubleArray, numCepstra: Int): DoubleArray {
        val n = input.size
        val out = DoubleArray(numCepstra)
        val scale = PI / n
        for (k in 0 until numCepstra) {
            var sum = 0.0
            for (i in 0 until n) {
                sum += input[i] * cos(scale * (i + 0.5) * k)
            }
            out[k] = sum
        }
        return out
    }

    /**
     * In-place Cooley-Tukey Radix-2 FFT. Length must be a power of 2.
     */
    private fun fft(real: DoubleArray, imag: DoubleArray) {
        val n = real.size
        var j = 0
        for (i in 0 until n) {
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
            var m = n shr 1
            while (m >= 1 && j >= m) {
                j -= m
                m = m shr 1
            }
            j += m
        }

        var step = 2
        while (step <= n) {
            val half = step shr 1
            val angleStep = -2.0 * PI / step
            val wMulR = cos(angleStep)
            val wMulI = sin(angleStep)
            var i = 0
            while (i < n) {
                var wr = 1.0
                var wi = 0.0
                for (k in 0 until half) {
                    val idx1 = i + k
                    val idx2 = idx1 + half
                    val tr = wr * real[idx2] - wi * imag[idx2]
                    val ti = wr * imag[idx2] + wi * real[idx2]
                    real[idx2] = real[idx1] - tr
                    imag[idx2] = imag[idx1] - ti
                    real[idx1] += tr
                    imag[idx1] += ti
                    val nextWr = wr * wMulR - wi * wMulI
                    wi = wr * wMulI + wi * wMulR
                    wr = nextWr
                }
                i += step
            }
            step = step shl 1
        }
    }

    fun cosineSimilarity(a: DoubleArray, b: DoubleArray): Double {
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        val len = minOf(a.size, b.size)
        for (i in 0 until len) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom < 1e-10) 0.0 else (dot / denom).coerceIn(-1.0, 1.0)
    }

    fun weightedDistance(a: DoubleArray, b: DoubleArray, stds: DoubleArray?): Double {
        var sumSq = 0.0
        val len = minOf(a.size, b.size)
        // Skip coefficient 0 (overall loudness) slightly so phone distance doesn't falsely reject owner
        for (i in 1 until len) {
            val denom = if (stds != null && i < stds.size) stds[i].coerceAtLeast(0.6) else 1.5
            val d = (a[i] - b[i]) / denom
            sumSq += d * d
        }
        return sqrt(sumSq / (len - 1).coerceAtLeast(1))
    }

    fun normalizeWithoutEnergy(v: DoubleArray): DoubleArray {
        val out = v.copyOf()
        // Dampen c0 (overall volume) so speaking slightly louder/softer still matches owner timbre
        if (out.isNotEmpty()) out[0] *= 0.25
        return out
    }
}
