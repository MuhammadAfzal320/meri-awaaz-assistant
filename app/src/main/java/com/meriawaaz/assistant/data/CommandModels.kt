package com.meriawaaz.assistant.data

import android.content.Context

enum class CommandCategory(val titleUr: String, val titleEn: String, val emoji: String) {
    CALLS("کال اور رابطے", "Calls & Contacts", "📞"),
    MESSAGES("ایس ایم ایس اور واٹس ایپ", "SMS & WhatsApp", "💬"),
    APPS("ایپس کھولنا", "Open Apps", "📱"),
    DEVICE("فون کنٹرول اور ٹارچ", "Device Controls", "🔦"),
    MEDIA("آواز اور میڈیا", "Audio & Media", "🔊"),
    ALARM("الارم اور ٹائمر", "Alarm & Timer", "⏰"),
    SETTINGS("سیٹنگز پینل", "Settings Panels", "⚙️"),
    WEB("انٹرنیٹ اور میپس", "Web & Maps", "🌐"),
    ACCESSIBILITY("اسکرین کنٹرول (Accessibility)", "Accessibility Actions", "🖐️"),
    INFO("فون کی معلومات", "Device Info", "ℹ️"),
    CUSTOM("کسٹم فنکشنز اور روٹینز", "Custom & Routines", "✨")
}

data class CommandResult(
    val handled: Boolean,
    val success: Boolean,
    val messageUr: String,
    val messageEn: String = messageUr,
    val actionName: String = ""
) {
    companion object {
        val NOT_HANDLED = CommandResult(handled = false, success = false, messageUr = "", messageEn = "")

        fun ok(ur: String, en: String = ur, action: String = "") =
            CommandResult(handled = true, success = true, messageUr = ur, messageEn = en, actionName = action)

        fun fail(ur: String, en: String = ur, action: String = "") =
            CommandResult(handled = true, success = false, messageUr = ur, messageEn = en, actionName = action)
    }
}

data class CommandExample(
    val category: CommandCategory,
    val titleUr: String,
    val titleEn: String,
    val sampleUr: String,
    val sampleEn: String,
    val permissionNote: String = ""
)

/**
 * Clean plugin interface!
 * To add ANY brand-new capability to MeriAwaaz in code, create a class implementing
 * CommandPlugin and register it with CommandRegistry.registerPlugin(...).
 */
interface CommandPlugin {
    val id: String
    val name: String
    val category: CommandCategory
    val examples: List<CommandExample>
    fun tryExecute(context: Context, rawText: String, normalizedText: String): CommandResult
}

enum class CustomActionType(val labelUr: String, val labelEn: String) {
    OPEN_APP("ایپ کھولیں", "Open App"),
    CALL_NUMBER("کال ملائیں", "Call Number"),
    SEND_SMS("ایس ایم ایس بھیجیں", "Send SMS"),
    OPEN_URL("ویب لنک / ڈیپ لنک", "Open URL / Deep Link"),
    WEBHOOK_GET("Webhook / Smart Home (GET)", "Webhook / API (GET)"),
    SPEAK_ONLY("صرف جواب بولیں", "Speak Custom Reply"),
    RUN_COMMAND("دوسری کمانڈ چلائیں", "Run Existing Command"),
    MULTI_ROUTINE("ملٹی اسٹیپ روٹین (ایک سے زیادہ کام)", "Multi-Step Routine")
}

data class CustomCommand(
    val id: String,
    val name: String,
    /** Comma-separated phrases in any language (Urdu, Roman Urdu, English, etc.) */
    val triggers: List<String>,
    val actionType: CustomActionType,
    /** Primary payload (package/app name, phone number, URL, reply text, or command text) */
    val target: String,
    /** Optional secondary payload (e.g., SMS body) */
    val extra: String = "",
    /** Custom spoken response after running */
    val replyText: String = "",
    /** For MULTI_ROUTINE: ordered list of voice commands or action specs separated by newlines */
    val routineSteps: List<String> = emptyList(),
    val enabled: Boolean = true
)

data class VoiceAttemptLog(
    val timestamp: Long,
    val commandText: String,
    val scorePercent: Int,
    val accepted: Boolean,
    val reason: String
)

data class PermissionStatusItem(
    val id: String,
    val titleUr: String,
    val titleEn: String,
    val descUr: String,
    val granted: Boolean,
    val isSpecial: Boolean = false
)
