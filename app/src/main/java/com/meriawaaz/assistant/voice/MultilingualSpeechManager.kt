package com.meriawaaz.assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import com.meriawaaz.assistant.data.AppSettings
import java.io.ByteArrayOutputStream
import java.util.Locale

interface SpeechCallback {
    fun onReady() {}
    fun onRmsChanged(rmsdB: Float) {}
    fun onPartial(text: String) {}
    fun onResult(text: String, capturedPcm: ShortArray?)
    fun onError(errorMessage: String, errorCode: Int)
}

/**
 * Manages multilingual SpeechRecognizer + TextToSpeech with raw audio capture hook
 * (via onBufferReceived when supported by the device's recognizer) and multi-language fallback.
 */
class MultilingualSpeechManager(
    private val context: Context,
    private val settings: AppSettings
) : TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val pcmBuffer = ByteArrayOutputStream()
    private var activeCallback: SpeechCallback? = null

    init {
        tts = TextToSpeech(context.applicationContext, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            configureTtsLanguage(settings.getEffectiveSpeechLanguage())
        }
    }

    private fun configureTtsLanguage(tag: String) {
        val engine = tts ?: return
        val locale = when {
            tag == "device" || tag.isBlank() -> Locale("ur", "PK")
            else -> Locale.forLanguageTag(tag)
        }
        val res = engine.setLanguage(locale)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            // Try Hindi (shares much spoken phrasing) then English fallback
            val fallback = engine.setLanguage(Locale("hi", "IN"))
            if (fallback == TextToSpeech.LANG_MISSING_DATA || fallback == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.US)
            }
        }
        engine.setSpeechRate(0.98f)
    }

    fun speak(text: String) {
        if (!settings.speakReplies || text.isBlank()) return
        mainHandler.post {
            if (!ttsReady) return@post
            val containsUrdu = text.any { it in '\u0600'..'\u06FF' }
            if (containsUrdu) {
                configureTtsLanguage("ur-PK")
            } else {
                configureTtsLanguage("en-US")
            }
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply_${System.currentTimeMillis()}")
        }
    }

    fun stopSpeaking() {
        tts?.stop()
    }

    fun startListening(languageOverride: String? = null, callback: SpeechCallback) {
        mainHandler.post {
            stopListeningInternal()
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                callback.onError("اس فون میں Speech Recognition دستیاب نہیں۔", -1)
                return@post
            }

            activeCallback = callback
            pcmBuffer.reset()
            recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    activeCallback?.onReady()
                }

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {
                    activeCallback?.onRmsChanged(rmsdB)
                }

                override fun onBufferReceived(buffer: ByteArray?) {
                    if (buffer != null && buffer.isNotEmpty() && pcmBuffer.size() < 320_000) {
                        pcmBuffer.write(buffer)
                    }
                }

                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    val cb = activeCallback
                    activeCallback = null
                    val msg = mapError(error)
                    cb?.onError(msg, error)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    val audio = if (pcmBuffer.size() > 1600) {
                        AudioCaptureHelper.bytesToShorts(pcmBuffer.toByteArray())
                    } else null
                    val cb = activeCallback
                    activeCallback = null
                    if (best.isNotEmpty()) {
                        cb?.onResult(best, audio)
                    } else {
                        cb?.onError("کوئی آواز سمجھ نہیں آئی", SpeechRecognizer.ERROR_NO_MATCH)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()?.trim().orEmpty()
                    if (partial.isNotEmpty()) activeCallback?.onPartial(partial)
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val effectiveLang = languageOverride ?: settings.getEffectiveSpeechLanguage()
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                if (effectiveLang != "device" && effectiveLang.isNotBlank()) {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, effectiveLang)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, effectiveLang)
                }
            }

            try {
                recognizer?.startListening(intent)
            } catch (e: Exception) {
                val cb = activeCallback
                activeCallback = null
                cb?.onError(e.message ?: "Recognizer start error", -2)
            }
        }
    }

    fun stopListening() {
        mainHandler.post { stopListeningInternal() }
    }

    private fun stopListeningInternal() {
        activeCallback = null
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
    }

    fun destroy() {
        stopListeningInternal()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
    }

    private fun mapError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH -> "کوئی لفظ سمجھ نہیں آیا"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "کوئی آواز سنائی نہیں دی"
        SpeechRecognizer.ERROR_AUDIO -> "مائیکروفون آڈیو مسئلہ"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "انٹرنیٹ یا آف لائن لینگویج پیک چیک کریں"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "مائیکروفون کی اجازت درکار ہے"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "اسپیچ انجن مصروف ہے"
        else -> "آواز سننے میں خرابی ($code)"
    }
}
