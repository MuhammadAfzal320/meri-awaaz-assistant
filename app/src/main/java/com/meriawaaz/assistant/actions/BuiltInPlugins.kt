package com.meriawaaz.assistant.actions

import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.view.KeyEvent
import com.meriawaaz.assistant.data.CommandCategory
import com.meriawaaz.assistant.data.CommandExample
import com.meriawaaz.assistant.data.CommandPlugin
import com.meriawaaz.assistant.data.CommandResult

/**
 * Modular built-in plugins covering Urdu, Roman Urdu, English, Hindi/Punjabi variations.
 */
object BuiltInPlugins {

    fun all(): List<CommandPlugin> = listOf(
        CallPlugin(),
        MessagePlugin(),
        AppLauncherPlugin(),
        DeviceControlPlugin(),
        MediaVolumePlugin(),
        AlarmTimerPlugin(),
        SettingsPanelPlugin(),
        WebMapsPlugin(),
        AccessibilityPlugin(),
        DeviceInfoPlugin()
    )

    // ─── 1. Calls & Contacts ────────────────────────────────────────────────
    class CallPlugin : CommandPlugin {
        override val id = "builtin.calls"
        override val name = "Calls & Contacts"
        override val category = CommandCategory.CALLS
        override val examples = listOf(
            CommandExample(category, "کال ملانا", "Call Contact", "خالد کو کال ملاؤ", "Call Khalid", "READ_CONTACTS, CALL_PHONE"),
            CommandExample(category, "نمبر ڈائل کرنا", "Call Number", "03001234567 پر کال کرو", "Dial 03001234567", "CALL_PHONE")
        )

        override fun tryExecute(context: Context, rawText: String, normalizedText: String): CommandResult {
            val isCall = IntentParser.containsAny(
                normalizedText,
                listOf("کال", "فون ملاو", "فون کرو", "call ", "call", "dial", "phone lagao", "call milao", "call karo", "cal ")
            )
            if (!isCall) return CommandResult.NOT_HANDLED

            // Avoid hijacking "call volume"
            if (normalizedText.contains("volume") || normalizedText.contains("آواز")) {
                return CommandResult.NOT_HANDLED
            }

            val directNum = IntentParser.extractPhoneNumber(normalizedText)
            if (directNum != null) {
                return DeviceActions.placeCall(context, directNum)
            }

            val target = normalizedText
                .replace(Regex("(کو|پر|کا|کی|ملاو|ملاؤ|ملائیں|کرو|کریں|لگاو|لگاؤ|کر دو|دو|کال|فون|call|dial|milao|milo|karo|lagao|ko|par|to|please|ذرا|ابھی)"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            if (target.isBlank()) {
                return CommandResult.fail("کس کو کال ملانی ہے؟ نام دوبارہ بتائیں۔", "Who would you like to call?")
            }
            return DeviceActions.placeCall(context, target)
        }
    }

    // ─── 2. SMS & WhatsApp ──────────────────────────────────────────────────
    class MessagePlugin : CommandPlugin {
        override val id = "builtin.messages"
        override val name = "SMS & WhatsApp"
        override val category = CommandCategory.MESSAGES
        override val examples = listOf(
            CommandExample(category, "واٹس ایپ میسج", "WhatsApp Message", "خالد کو واٹس ایپ پر میسج بھیجو السلام علیکم", "Send WhatsApp to Khalid hello", "READ_CONTACTS, Accessibility"),
            CommandExample(category, "ایس ایم ایس بھیجنا", "Send SMS", "علی کو میسج بھیجو میں آ رہا ہوں", "Send SMS to Ali I am coming", "READ_CONTACTS, SEND_SMS")
        )

        override fun tryExecute(context: Context, rawText: String, normalizedText: String): CommandResult {
            val isWhatsapp = IntentParser.containsAny(
                normalizedText,
                listOf("whatsapp", "whatsap", "watsap", "واٹس ایپ", "وٹساپ", "واٹساپ")
            )
            val isMessage = IntentParser.containsAny(
                normalizedText,
                listOf("میسج", "پیغام", "ایس ایم ایس", "sms", "message", "msg", "text ", "بھیجو", "bhejo", "send")
            )
            if (!isMessage && !(isWhatsapp && normalizedText.contains("پر"))) {
                return CommandResult.NOT_HANDLED
            }
            if (!isMessage) return CommandResult.NOT_HANDLED

            // Try to split recipient and body around keywords
            val clean = rawText.trim()
            val bodySplit = Regex("(?:بھیجو|لکھو|کہو|bhejo|likho|kaho|saying|message|msg|sms)\\s+(.+)", RegexOption.IGNORE_CASE)
                .find(clean)
            val body = bodySplit?.groupValues?.get(1)?.trim().orEmpty()

            val beforeBody = if (bodySplit != null) clean.substring(0, bodySplit.range.first) else clean
            val recipient = IntentParser.normalize(beforeBody)
                .replace(Regex("(کو|پر|میسج|پیغام|واٹس ایپ|وٹساپ|ایس ایم ایس|sms|whatsapp|whatsap|message|msg|send|text|to|ko|par|mein|میں|please)"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            return if (isWhatsapp) {
                DeviceActions.sendWhatsApp(context, recipient, body)
            } else {
                DeviceActions.sendSms(context, recipient, body)
            }
        }
    }

    // ─── 3. Open Any App / Camera ───────────────────────────────────────────
    class AppLauncherPlugin : CommandPlugin {
        override val id = "builtin.apps"
        override val name = "App Launcher"
        override val category = CommandCategory.APPS
        override val examples = listOf(
            CommandExample(category, "کوئی بھی ایپ کھولنا", "Open Any App", "واٹس ایپ کھولو", "Open YouTube", "QUERY_ALL_PACKAGES"),
            CommandExample(category, "کیمرہ / فوٹو", "Open Camera", "کیمرہ کھولو", "Open camera", "CAMERA")
        )

        override fun tryExecute(context: Context, rawText: String, normalizedText: String): CommandResult {
            val isVideo = IntentParser.containsAny(normalizedText, listOf("ویڈیو ریکارڈ", "record video", "video banao", "ویڈیو کیمرہ"))
            if (isVideo) return DeviceActions.openCamera(context, video = true)

            val isPhoto = IntentParser.containsAny(normalizedText, listOf("تصویر کھینچو", "فوٹو لو", "take photo", "take selfie", "photo khincho", "کیمرہ کھولو", "open camera", "camera kholo"))
            if (isPhoto) return DeviceActions.openCamera(context, video = false)

            val isOpen = IntentParser.containsAny(
                normalizedText,
                listOf("کھولو", "کھولیں", "کھول دو", "اوپن", "چلاو", "چلاؤ", "open ", "launch ", "start app", "kholo", "kholen", "khol do", "open")
            )
            if (!isOpen) return CommandResult.NOT_HANDLED

            // Let Settings/Web handle their own specific keywords
            if (IntentParser.containsAny(normalizedText, listOf("wifi", "وائی فائی", "bluetooth", "بلوٹوتھ", "نوٹیفکیشن", "notification", "quick settings", "کوئیک سیٹنگ"))) {
                return CommandResult.NOT_HANDLED
            }

            val appName = normalizedText
                .replace(Regex("(کھولو|کھولیں|کھول دو|اوپن|کرو|ایپ|ذرا|open|launch|start|app|kholo|kholen|khol do|karo|please)"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            return if (appName.isNotEmpty()) DeviceActions.openApp(context, appName) else CommandResult.NOT_HANDLED
        }
    }

    // ─── 4. Torch & Brightness ──────────────────────────────────────────────
    class DeviceControlPlugin : CommandPlugin {
        override val id = "builtin.device"
        override val name = "Torch & Brightness"
        override val category = CommandCategory.DEVICE
        override val examples = listOf(
            CommandExample(category, "ٹارچ / فلیش لائٹ", "Flashlight", "ٹارچ آن کرو / ٹارچ بند کرو", "Turn flashlight on / off", "CAMERA"),
            CommandExample(category, "اسکرین برائٹنس", "Brightness", "برائٹنس 70 کرو / روشنی کم کرو", "Set brightness to 50%", "WRITE_SETTINGS")
        )

        override fun tryExecute(context: Context, rawText: String, normalizedText: String): CommandResult {
            val isTorch = IntentParser.containsAny(
                normalizedText,
                listOf("ٹارچ", "فلیش", "بتی", "لائٹ", "torch", "flashlight", "flash light", "batti", "light")
            )
            if (isTorch) {
                val off = IntentParser.containsAny(normalizedText, listOf("بند", "آف", "بجھا", "off", "band", "close", "stop", "disable"))
                val on = IntentParser.containsAny(normalizedText, listOf("ان", "آن", "جلا", "چالو", "on", "chalu", "jala", "enable", "start"))
                return when {
                    off -> DeviceActions.setFlashlight(context, false)
                    on -> DeviceActions.setFlashlight(context, true)
                    else -> DeviceActions.toggleFlashlight(context)
                }
            }

            val isBrightness = IntentParser.containsAny(
                normalizedText,
                listOf("برائٹنس", "روشنی", "چمک", "brightness", "roshni", "screen light")
            )
            if (isBrightness) {
                val pct = IntentParser.extractFirstInt(normalizedText)
                if (pct != null) return DeviceActions.setBrightness(context, pct)
                return when {
                    IntentParser.containsAny(normalizedText, listOf("فل", "مکمل", "پوری", "max", "full", "high")) -> DeviceActions.setBrightness(context, 100)
                    IntentParser.containsAny(normalizedText, listOf("زیادہ", "بڑھا", "تیز", "up", "increase", "barhao", "zyada")) -> DeviceActions.stepBrightness(context, 25)
                    IntentParser.containsAny(normalizedText, listOf("کم", "گھٹا", "down", "decrease", "kam", "low", "dim")) -> DeviceActions.stepBrightness(context, -25)
                    else -> DeviceActions.setBrightness(context, 60)
                }
            }

            return CommandResult.NOT_HANDLED
        }
    }

    // ─── 5. Volume, Ringer & Media Keys ─────────────────────────────────────
    class MediaVolumePlugin : CommandPlugin {
        override val id = "builtin.media"
        override val name = "Volume, Ringer & Media"
        override val category = CommandCategory.MEDIA
        override val examples = listOf(
            CommandExample(category, "آواز کنٹرول", "Volume Control", "آواز زیادہ کرو / آواز 50 کرو", "Volume up / mute volume", "MODIFY_AUDIO_SETTINGS"),
            CommandExample(category, "سائلنٹ / وائبریٹ", "Ringer Mode", "موبائل سائلنٹ کرو / نارمل کرو", "Set silent / vibrate mode", "ACCESS_NOTIFICATION_POLICY"),
            CommandExample(category, "میڈیا پلے / پاز", "Media Playback", "گانا روکو / اگلا گانا چلاؤ", "Pause music / next song", "")
        )

        override fun tryExecute(context: Context, rawText: String, normalizedText: String): CommandResult {
            // Ringer mode
            if (IntentParser.containsAny(normalizedText, listOf("سائلنٹ", "خاموش", "silent mode", "silent"))) {
                return DeviceActions.setRingerMode(context, AudioManager.RINGER_MODE_SILENT)
            }
            if (IntentParser.containsAny(normalizedText, listOf("وائبریٹ", "vibrate mode", "vibrate"))) {
                return DeviceActions.setRingerMode(context, AudioManager.RINGER_MODE_VIBRATE)
            }
            if (IntentParser.containsAny(normalizedText, listOf("رنگ موڈ نارمل", "نارمل موڈ", "sound on", "normal mode", "unmute phone", "ring mode"))) {
                return DeviceActions.setRingerMode(context, AudioManager.RINGER_MODE_NORMAL)
            }

            // Volume
            if (IntentParser.containsAny(normalizedText, listOf("آواز", "والیوم", "volume", "awaz", "awaaz", "sound"))) {
                val pct = IntentParser.extractFirstInt(normalizedText)
                if (pct != null && pct in 0..100) return DeviceActions.adjustVolume(context, "set", pct)
                return when {
                    IntentParser.containsAny(normalizedText, listOf("بند", "میوٹ", "mute", "band", "zero")) -> DeviceActions.adjustVolume(context, "mute")
                    IntentParser.containsAny(normalizedText, listOf("فل", "مکمل", "پوری", "max", "full")) -> DeviceActions.adjustVolume(context, "max")
                    IntentParser.containsAny(normalizedText, listOf("زیادہ", "بڑھا", "تیز", "up", "increase", "barhao", "zyada", "high")) -> DeviceActions.adjustVolume(context, "up")
                    IntentParser.containsAny(normalizedText, listOf("کم", "آہستہ", "گھٹا", "down", "decrease", "kam", "low")) -> DeviceActions.adjustVolume(context, "down")
                    else -> CommandResult.NOT_HANDLED
                }
            }

            // Media playback keys
            if (IntentParser.containsAny(normalizedText, listOf("اگلا گانا", "نیکسٹ", "next song", "next track", "agla gana"))) {
                return DeviceActions.sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT, "اگلا ٹریک چلا دیا۔", "Next track")
            }
            if (IntentParser.containsAny(normalizedText, listOf("پچھلا گانا", "previous song", "previous track", "pichla gana"))) {
                return DeviceActions.sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS, "پچھلا ٹریک چلا دیا۔", "Previous track")
            }
            if (IntentParser.containsAny(normalizedText, listOf("گانا روکو", "پاز", "pause music", "stop music", "gana roko"))) {
                return DeviceActions.sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PAUSE, "میڈیا روک دیا۔", "Media paused")
            }
            if (IntentParser.containsAny(normalizedText, listOf("گانا چلاو", "میوزک چلاو", "play music", "resume music", "gana chalao"))) {
                return DeviceActions.sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY, "میڈیا چلا دیا۔", "Media resumed")
            }

            return CommandResult.NOT_HANDLED
        }
    }

    // ─── 6. Alarm & Timer ───────────────────────────────────────────────────
    class AlarmTimerPlugin : CommandPlugin {
        override val id = "builtin.alarm"
        override val name = "Alarm & Timer"
        override val category = CommandCategory.ALARM
        override val examples = listOf(
            CommandExample(category, "الارم لگانا", "Set Alarm", "صبح 6 بجے کا الارم لگاؤ", "Set alarm for 7:30 am", "SET_ALARM"),
            CommandExample(category, "ٹائمر شروع کرنا", "Start Timer", "5 منٹ کا ٹائمر لگاؤ", "Set timer for 10 minutes", "SET_ALARM")
        )

        override fun tryExecute(context: Context, rawText: String, normalizedText: String): CommandResult {
            if (IntentParser.containsAny(normalizedText, listOf("ٹائمر", "timer"))) {
                val n = IntentParser.extractFirstInt(normalizedText) ?: 1
                val seconds = when {
                    IntentParser.containsAny(normalizedText, listOf("گھنٹ", "hour", "hr", "ghant")) -> n * 3600
                    IntentParser.containsAny(normalizedText, listOf("سیکنڈ", "sec", "second")) -> n
                    else -> n * 60
                }
                return DeviceActions.setTimer(context, seconds)
            }

            if (IntentParser.containsAny(normalizedText, listOf("الارم", "alarm", "جگا دو", "uthana"))) {
                val time = IntentParser.extractTime(normalizedText)
                    ?: return CommandResult.fail("وقت واضح بتائیں، مثلاً: صبح 6 بجے کا الارم لگاؤ", "Please specify a time, e.g. set alarm for 6:30 am")
                return DeviceActions.setAlarm(context, time.first, time.second)
            }

            return CommandResult.NOT_HANDLED
        }
    }

    // ─── 7. System Settings Panels ──────────────────────────────────────────
    class SettingsPanelPlugin : CommandPlugin {
        override val id = "builtin.settings"
        override val name = "System Settings Panels"
        override val category = CommandCategory.SETTINGS
        override val examples = listOf(
            CommandExample(category, "وائی فائی / بلوٹوتھ", "Wi-Fi & Bluetooth", "وائی فائی کھولو / بلوٹوتھ سیٹنگز", "Open Wi-Fi / Bluetooth", ""),
            CommandExample(category, "موبائل ڈیٹا / ایئرپلین", "Data & Airplane", "موبائل ڈیٹا کھولو / لوکیشن", "Open mobile data / location", "")
        )

        override fun tryExecute(context: Context, rawText: String, normalizedText: String): CommandResult = when {
            IntentParser.containsAny(normalizedText, listOf("وائی فائی", "wifi", "wi fi")) ->
                DeviceActions.openWifiControl(context)
            IntentParser.containsAny(normalizedText, listOf("بلوٹوتھ", "bluetooth")) ->
                DeviceActions.openSettingsPanel(context, Settings.ACTION_BLUETOOTH_SETTINGS, "بلوٹوتھ")
            IntentParser.containsAny(normalizedText, listOf("ایئرپلین", "فلائٹ موڈ", "airplane mode", "flight mode")) ->
                DeviceActions.openSettingsPanel(context, Settings.ACTION_AIRPLANE_MODE_SETTINGS, "ایئرپلین موڈ")
            IntentParser.containsAny(normalizedText, listOf("موبائل ڈیٹا", "mobile data", "cellular data", "data settings")) ->
                DeviceActions.openSettingsPanel(context, Settings.ACTION_DATA_ROAMING_SETTINGS, "موبائل ڈیٹا")
            IntentParser.containsAny(normalizedText, listOf("ہاٹ سپاٹ", "hotspot", "tether")) ->
                DeviceActions.openSettingsPanel(context, Settings.ACTION_WIRELESS_SETTINGS, "ہاٹ سپاٹ / نیٹ ورک")
            IntentParser.containsAny(normalizedText, listOf("لوکیشن سیٹنگ", "gps", "جی پی ایس", "location settings")) ->
                DeviceActions.openSettingsPanel(context, Settings.ACTION_LOCATION_SOURCE_SETTINGS, "لوکیشن / GPS")
            IntentParser.containsAny(normalizedText, listOf("بیٹری سیٹنگ", "battery settings", "battery saver")) ->
                DeviceActions.openSettingsPanel(context, Settings.ACTION_BATTERY_SAVER_SETTINGS, "بیٹری سیور")
            IntentParser.containsAny(normalizedText, listOf("ڈسپلے سیٹنگ", "display settings")) ->
                DeviceActions.openSettingsPanel(context, Settings.ACTION_DISPLAY_SETTINGS, "ڈسپلے")
            IntentParser.containsAny(normalizedText, listOf("ساؤنڈ سیٹنگ", "sound settings")) ->
                DeviceActions.openSettingsPanel(context, Settings.ACTION_SOUND_SETTINGS, "ساؤنڈ")
            else -> CommandResult.NOT_HANDLED
        }
    }

    // ─── 8. Web, YouTube & Google Maps ──────────────────────────────────────
    class WebMapsPlugin : CommandPlugin {
        override val id = "builtin.web"
        override val name = "Web, YouTube & Maps"
        override val category = CommandCategory.WEB
        override val examples = listOf(
            CommandExample(category, "یوٹیوب تلاش", "YouTube Search", "یوٹیوب پر نعت چلاؤ", "Search YouTube for naat", "INTERNET"),
            CommandExample(category, "گوگل تلاش", "Google Search", "گوگل پر لاہور کا موسم بتاؤ", "Search Google for weather", "INTERNET"),
            CommandExample(category, "میپس راستہ", "Maps Navigation", "راستہ دکھاؤ لاہور", "Navigate to Islamabad", "INTERNET")
        )

        override fun tryExecute(context: Context, rawText: String, normalizedText: String): CommandResult {
            // YouTube search
            if (IntentParser.containsAny(normalizedText, listOf("یوٹیوب پر", "youtube par", "youtube pe", "search youtube", "on youtube"))) {
                val query = normalizedText
                    .replace(Regex("(یوٹیوب پر|youtube par|youtube pe|search youtube|on youtube|for|چلاو|چلاؤ|تلاش کرو|دکھاو|دکھاؤ|play|search|chalao|dikhao)"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                if (query.isNotEmpty()) return DeviceActions.searchYouTube(context, query)
            }

            // Google Maps Navigation
            if (IntentParser.containsAny(normalizedText, listOf("راستہ", "میپس پر", "navigate to", "directions to", "route to", "rasta"))) {
                val dest = normalizedText
                    .replace(Regex("(کا راستہ|کی طرف|راستہ دکھاو|راستہ دکھاؤ|راستہ بتاو|میپس پر|navigate to|directions to|route to|maps|rasta|dikhao|batao|to|ka)"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                if (dest.isNotEmpty()) return DeviceActions.navigateMaps(context, dest)
            }

            // Google Search
            if (IntentParser.containsAny(normalizedText, listOf("گوگل پر", "سرچ کرو", "تلاش کرو", "google par", "google search", "search google", "search for"))) {
                val q = normalizedText
                    .replace(Regex("(گوگل پر|سرچ کرو|تلاش کرو|google par|google search|search google|search for|google|search|karo|talaash|بتاو|بتاؤ)"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                if (q.isNotEmpty()) return DeviceActions.searchGoogle(context, q)
            }

            return CommandResult.NOT_HANDLED
        }
    }

    // ─── 9. Accessibility Screen Controls ───────────────────────────────────
    class AccessibilityPlugin : CommandPlugin {
        override val id = "builtin.accessibility"
        override val name = "Accessibility Controls"
        override val category = CommandCategory.ACCESSIBILITY
        override val examples = listOf(
            CommandExample(category, "ہوم / بیک / ریسنٹ", "Navigation", "ہوم اسکرین / پیچھے جاؤ", "Go home / go back", "Accessibility"),
            CommandExample(category, "اسکرین شاٹ / لاک", "Lock & Screenshot", "اسکرین لاک کرو / اسکرین شاٹ لو", "Lock screen / take screenshot", "Accessibility"),
            CommandExample(category, "اسکرول / بٹن کلک", "Scroll & Tap", "نیچے اسکرول کرو / اوپر جاؤ", "Scroll down / scroll up", "Accessibility")
        )

        override fun tryExecute(context: Context, rawText: String, normalizedText: String): CommandResult = when {
            IntentParser.containsAny(normalizedText, listOf("ہوم اسکرین", "ہوم پر جاو", "go home", "home screen", "home jao")) ->
                DeviceActions.requireAccessibility({ it.goHome() }, "ہوم اسکرین پر آ گئے۔", "Went to Home screen")
            IntentParser.containsAny(normalizedText, listOf("پیچھے جاو", "واپس جاو", "go back", "piche jao", "wapas jao", "back jao")) ->
                DeviceActions.requireAccessibility({ it.goBack() }, "پیچھے چلے گئے۔", "Navigated back")
            IntentParser.containsAny(normalizedText, listOf("ریسنٹ", "recent apps", "recents")) ->
                DeviceActions.requireAccessibility({ it.openRecents() }, "حالیہ ایپس کھل گئیں۔", "Opened recent apps")
            IntentParser.containsAny(normalizedText, listOf("نوٹیفکیشن کھولو", "open notifications", "notifications dikhao", "نوٹیفیکیشن")) ->
                DeviceActions.requireAccessibility({ it.openNotifications() }, "نوٹیفکیشن پینل کھل گیا۔", "Opened notifications")
            IntentParser.containsAny(normalizedText, listOf("کوئیک سیٹنگ", "quick settings", "control panel")) ->
                DeviceActions.requireAccessibility({ it.openQuickSettings() }, "کوئیک سیٹنگز کھل گئیں۔", "Opened quick settings")
            IntentParser.containsAny(normalizedText, listOf("اسکرین لاک", "موبائل لاک", "lock screen", "phone lock", "screen band karo")) ->
                DeviceActions.requireAccessibility({ it.lockScreen() }, "اسکرین لاک کر دی۔", "Screen locked")
            IntentParser.containsAny(normalizedText, listOf("اسکرین شاٹ", "screenshot", "screen shot")) ->
                DeviceActions.requireAccessibility({ it.takeScreenshot() }, "اسکرین شاٹ لے لیا۔", "Screenshot taken")
            IntentParser.containsAny(normalizedText, listOf("پاور مینو", "power menu", "power dialog")) ->
                DeviceActions.requireAccessibility({ it.openPowerDialog() }, "پاور مینو کھل گیا۔", "Opened power menu")
            IntentParser.containsAny(normalizedText, listOf("نیچے اسکرول", "scroll down", "niche scroll")) ->
                DeviceActions.requireAccessibility({ it.scroll(down = true) }, "نیچے اسکرول کر دیا۔", "Scrolled down")
            IntentParser.containsAny(normalizedText, listOf("اوپر اسکرول", "scroll up", "upar scroll")) ->
                DeviceActions.requireAccessibility({ it.scroll(down = false) }, "اوپر اسکرول کر دیا۔", "Scrolled up")
            IntentParser.containsAny(normalizedText, listOf("کلک کرو", "click ", "tap ")) -> {
                val target = rawText
                    .replace(Regex("(پر کلک کرو|کلک کرو|click on|click|tap on|tap)", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (target.isNotEmpty()) {
                    DeviceActions.requireAccessibility({ it.clickTextOnScreen(target) }, "\"$target\" پر کلک کر دیا۔", "Clicked $target")
                } else CommandResult.NOT_HANDLED
            }
            else -> CommandResult.NOT_HANDLED
        }
    }

    // ─── 10. Device Info ────────────────────────────────────────────────────
    class DeviceInfoPlugin : CommandPlugin {
        override val id = "builtin.info"
        override val name = "Device Status & Info"
        override val category = CommandCategory.INFO
        override val examples = listOf(
            CommandExample(category, "بیٹری فیصد", "Battery Level", "بیٹری کتنی ہے؟", "What is the battery level?", ""),
            CommandExample(category, "وقت اور تاریخ", "Time & Date", "وقت کیا ہوا ہے؟ / آج کی تاریخ", "What time is it? / today's date", ""),
            CommandExample(category, "انٹرنیٹ اسٹیٹس", "Network Status", "انٹرنیٹ چیک کرو", "Check internet status", "")
        )

        override fun tryExecute(context: Context, rawText: String, normalizedText: String): CommandResult = when {
            IntentParser.containsAny(normalizedText, listOf("بیٹری کتنی", "بیٹری چیک", "battery level", "battery percentage", "battery kitni", "battery")) &&
                !normalizedText.contains("settings") && !normalizedText.contains("سیٹنگ") ->
                DeviceActions.getBatteryInfo(context)
            IntentParser.containsAny(normalizedText, listOf("وقت کیا", "ٹائم کیا", "time kya", "what time", "current time", "waqt kya")) ->
                DeviceActions.getTimeInfo()
            IntentParser.containsAny(normalizedText, listOf("تاریخ کیا", "آج کیا دن", "today date", "what date", "tareekh kya", "date kya")) ->
                DeviceActions.getDateInfo()
            IntentParser.containsAny(normalizedText, listOf("انٹرنیٹ چیک", "نیٹ اسٹیٹس", "network status", "internet status", "wifi connected")) ->
                DeviceActions.getNetworkInfo(context)
            else -> CommandResult.NOT_HANDLED
        }
    }
}
