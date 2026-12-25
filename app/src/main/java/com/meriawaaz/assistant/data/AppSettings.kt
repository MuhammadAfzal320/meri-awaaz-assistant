package com.meriawaaz.assistant.data

import android.content.Context
import android.content.SharedPreferences

class AppSettings(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var wakeWord: String
        get() = prefs.getString(KEY_WAKE_WORD, "میری آواز") ?: "میری آواز"
        set(value) = prefs.edit().putString(KEY_WAKE_WORD, value.trim().ifEmpty { "میری آواز" }).apply()

    var wakeAliases: String
        get() = prefs.getString(KEY_WAKE_ALIASES, "meri awaaz,meri awaz,jarvis,assistant,dost,ہیلو اسسٹنٹ,جارویس") ?: ""
        set(value) = prefs.edit().putString(KEY_WAKE_ALIASES, value.trim()).apply()

    var voiceLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_VOICE_LOCK_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_VOICE_LOCK_ENABLED, value).apply()

    /**
     * Similarity threshold (0..100). Higher = stricter rejection of other voices.
     */
    var voiceThresholdPercent: Int
        get() = prefs.getInt(KEY_VOICE_THRESHOLD, 68)
        set(value) = prefs.edit().putInt(KEY_VOICE_THRESHOLD, value.coerceIn(40, 92)).apply()

    /**
     * Primary speech recognition language BCP-47 tag.
     * "auto" cycles through selected languages starting with ur-PK, then en-US.
     */
    var speechLanguage: String
        get() = prefs.getString(KEY_SPEECH_LANGUAGE, "ur-PK") ?: "ur-PK"
        set(value) = prefs.edit().putString(KEY_SPEECH_LANGUAGE, value.trim().ifEmpty { "ur-PK" }).apply()

    var customLanguageTag: String
        get() = prefs.getString(KEY_CUSTOM_LANG_TAG, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CUSTOM_LANG_TAG, value.trim()).apply()

    var multiLanguageFallback: Boolean
        get() = prefs.getBoolean(KEY_MULTI_LANG_FALLBACK, true)
        set(value) = prefs.edit().putBoolean(KEY_MULTI_LANG_FALLBACK, value).apply()

    var speakReplies: Boolean
        get() = prefs.getBoolean(KEY_SPEAK_REPLIES, true)
        set(value) = prefs.edit().putBoolean(KEY_SPEAK_REPLIES, value).apply()

    var wakeServiceEnabled: Boolean
        get() = prefs.getBoolean(KEY_WAKE_SERVICE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_WAKE_SERVICE_ENABLED, value).apply()

    var pauseWhenScreenOff: Boolean
        get() = prefs.getBoolean(KEY_PAUSE_SCREEN_OFF, false)
        set(value) = prefs.edit().putBoolean(KEY_PAUSE_SCREEN_OFF, value).apply()

    /**
     * RMS VAD sensitivity (100..2500). Lower = wakes more easily; higher = ignores more noise & saves battery.
     */
    var vadEnergyThreshold: Int
        get() = prefs.getInt(KEY_VAD_THRESHOLD, 650)
        set(value) = prefs.edit().putInt(KEY_VAD_THRESHOLD, value.coerceIn(150, 2500)).apply()

    var uiLanguage: String
        get() = prefs.getString(KEY_UI_LANGUAGE, "ur") ?: "ur"
        set(value) = prefs.edit().putString(KEY_UI_LANGUAGE, if (value == "en") "en" else "ur").apply()

    var whatsappAutoSend: Boolean
        get() = prefs.getBoolean(KEY_WA_AUTO_SEND, true)
        set(value) = prefs.edit().putBoolean(KEY_WA_AUTO_SEND, value).apply()

    fun getAllWakeTerms(): List<String> {
        val list = mutableListOf<String>()
        list.add(wakeWord.lowercase())
        wakeAliases.split(",", "،", ";")
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .forEach { if (!list.contains(it)) list.add(it) }
        return list
    }

    fun getEffectiveSpeechLanguage(): String {
        val custom = customLanguageTag.trim()
        return if (speechLanguage == "custom" && custom.isNotEmpty()) custom else speechLanguage
    }

    companion object {
        private const val PREFS_NAME = "meri_awaaz_settings"
        private const val KEY_WAKE_WORD = "wake_word"
        private const val KEY_WAKE_ALIASES = "wake_aliases"
        private const val KEY_VOICE_LOCK_ENABLED = "voice_lock_enabled"
        private const val KEY_VOICE_THRESHOLD = "voice_threshold"
        private const val KEY_SPEECH_LANGUAGE = "speech_language"
        private const val KEY_CUSTOM_LANG_TAG = "custom_lang_tag"
        private const val KEY_MULTI_LANG_FALLBACK = "multi_lang_fallback"
        private const val KEY_SPEAK_REPLIES = "speak_replies"
        private const val KEY_WAKE_SERVICE_ENABLED = "wake_service_enabled"
        private const val KEY_PAUSE_SCREEN_OFF = "pause_screen_off"
        private const val KEY_VAD_THRESHOLD = "vad_threshold"
        private const val KEY_UI_LANGUAGE = "ui_language"
        private const val KEY_WA_AUTO_SEND = "wa_auto_send"

        val SUPPORTED_LANGUAGES = listOf(
            "ur-PK" to "اردو (Pakistan) — ur-PK",
            "en-US" to "English (US) — en-US",
            "en-PK" to "English (Pakistan) — en-PK",
            "pa-PK" to "پنجابی (Punjabi) — pa-PK",
            "hi-IN" to "ہندی (Hindi) — hi-IN",
            "ar-SA" to "عربی (Arabic) — ar-SA",
            "ps-AF" to "پشتو (Pashto) — ps-AF",
            "fa-IR" to "فارسی (Persian) — fa-IR",
            "bn-BD" to "بنگالی (Bengali) — bn-BD",
            "tr-TR" to "ترکی (Turkish) — tr-TR",
            "zh-CN" to "چینی (Chinese) — zh-CN",
            "device" to "فون کی ڈیفالٹ زبان (Auto)",
            "custom" to "کوئی بھی زبان (Custom Code)"
        )
    }
}
