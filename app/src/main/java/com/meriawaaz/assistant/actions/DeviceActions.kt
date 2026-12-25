package com.meriawaaz.assistant.actions

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.SmsManager
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.meriawaaz.assistant.accessibility.AssistantAccessibilityService
import com.meriawaaz.assistant.data.CommandResult
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ContactMatch(val name: String, val number: String)

/**
 * Executes every permitted Android action requested by voice commands or custom plugins.
 */
object DeviceActions {

    private var torchIsOn = false

    private val APP_ALIASES = mapOf(
        "whatsapp" to listOf("whatsapp", "واٹس ایپ", "وٹساپ", "whatsap", "watsap"),
        "youtube" to listOf("youtube", "یوٹیوب", "you tube"),
        "camera" to listOf("camera", "کیمرہ", "کیمرا", "camra"),
        "chrome" to listOf("chrome", "کروم", "browser", "براؤزر"),
        "maps" to listOf("maps", "google maps", "میپس", "نقشہ", "لوکیشن"),
        "facebook" to listOf("facebook", "فیس بک", "fb"),
        "instagram" to listOf("instagram", "انسٹاگرام", "insta"),
        "tiktok" to listOf("tiktok", "ٹک ٹاک"),
        "gmail" to listOf("gmail", "جی میل", "email", "ای میل"),
        "calculator" to listOf("calculator", "کیلکولیٹر", "calc"),
        "gallery" to listOf("gallery", "photos", "گیلری", "تصاویر", "فوٹوز"),
        "settings" to listOf("settings", "سیٹنگز", "سیٹنگ"),
        "clock" to listOf("clock", "گھڑی", "alarm app"),
        "messages" to listOf("messages", "sms", "میسج", "پیغامات"),
        "phone" to listOf("phone", "dialer", "فون", "ڈائلر"),
        "spotify" to listOf("spotify", "سپاٹائفائی"),
        "telegram" to listOf("telegram", "ٹیلیگرام"),
        "files" to listOf("files", "file manager", "فائلز", "فائل مینیجر")
    )

    // ─── Calls & Contacts ───────────────────────────────────────────────────

    fun findContact(context: Context, query: String): ContactMatch? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) return null

        val cleanQuery = IntentParser.normalize(query)
        if (cleanQuery.isBlank()) return null
        val qLatin = IntentParser.urduToPhoneticLatin(cleanQuery)
        val qSkel = IntentParser.consonantSkeleton(cleanQuery)

        var best: ContactMatch? = null
        var bestScore = 0

        val cursor = context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            null, null, null
        )
        cursor?.use {
            val nameIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (it.moveToNext()) {
                val name = it.getString(nameIdx)?.trim().orEmpty()
                val num = it.getString(numIdx)?.trim().orEmpty()
                if (name.isEmpty() || num.isEmpty()) continue

                val nNorm = IntentParser.normalize(name)
                val nLatin = IntentParser.urduToPhoneticLatin(nNorm)
                val nSkel = IntentParser.consonantSkeleton(nNorm)

                val score = when {
                    nNorm == cleanQuery || nLatin == qLatin -> 100
                    nNorm.contains(cleanQuery) || nLatin.contains(qLatin) -> 85
                    cleanQuery.contains(nNorm) && nNorm.length >= 2 -> 78
                    qSkel.length >= 2 && nSkel == qSkel -> 80
                    qSkel.length >= 2 && nSkel.contains(qSkel) -> 68
                    else -> 0
                }
                if (score > bestScore) {
                    bestScore = score
                    best = ContactMatch(name, num)
                }
            }
        }
        return if (bestScore >= 68) best else null
    }

    fun placeCall(context: Context, targetQuery: String): CommandResult {
        val directNumber = IntentParser.extractPhoneNumber(targetQuery)
        val contact = if (directNumber == null) findContact(context, targetQuery) else null
        val numberToCall = directNumber ?: contact?.number
        val display = contact?.name ?: directNumber ?: targetQuery

        if (numberToCall.isNullOrBlank()) {
            return CommandResult.fail(
                "کانٹیکٹ \"$targetQuery\" نہیں ملا۔ رابطوں کی اجازت چیک کریں یا نمبر بولیں۔",
                "Contact \"$targetQuery\" not found. Check Contacts permission.",
                "call_failed"
            )
        }

        val hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
        return try {
            val intent = Intent(action, Uri.parse("tel:$numberToCall")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            if (hasCallPerm) {
                CommandResult.ok("$display کو کال ملا رہی ہوں...", "Calling $display...", "call")
            } else {
                CommandResult.ok("ڈائلر میں $display کا نمبر کھول دیا (براہِ راست کال کے لیے CALL اجازت دیں)۔", "Opened dialer for $display", "dial")
            }
        } catch (e: Exception) {
            CommandResult.fail("کال نہیں مل سکی: ${e.message}", "Call failed: ${e.message}", "call_error")
        }
    }

    // ─── SMS & WhatsApp ─────────────────────────────────────────────────────

    fun sendSms(context: Context, contactQuery: String, body: String): CommandResult {
        val directNumber = IntentParser.extractPhoneNumber(contactQuery)
        val contact = if (directNumber == null) findContact(context, contactQuery) else null
        val number = directNumber ?: contact?.number
        val display = contact?.name ?: directNumber ?: contactQuery

        if (number.isNullOrBlank()) {
            return CommandResult.fail("میسج کے لیے \"$contactQuery\" کا نمبر نہیں ملا۔", "Recipient not found for SMS.", "sms_fail")
        }

        val hasSmsPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) ==
            PackageManager.PERMISSION_GRANTED
        return try {
            if (hasSmsPerm && body.isNotBlank()) {
                val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.getSystemService(SmsManager::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                }
                smsManager.sendTextMessage(number, null, body, null, null)
                CommandResult.ok("$display کو SMS بھیج دیا: \"$body\"", "Sent SMS to $display", "sms_sent")
            } else {
                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).apply {
                    putExtra("sms_body", body)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                CommandResult.ok("$display کا SMS باکس کھول دیا۔", "Opened SMS composer for $display", "sms_open")
            }
        } catch (e: Exception) {
            CommandResult.fail("SMS بھیجنے میں مسئلہ: ${e.message}", "SMS failed: ${e.message}", "sms_error")
        }
    }

    fun sendWhatsApp(context: Context, contactQuery: String, message: String): CommandResult {
        val directNumber = IntentParser.extractPhoneNumber(contactQuery)
        val contact = if (directNumber == null) findContact(context, contactQuery) else null
        val rawNumber = (directNumber ?: contact?.number).orEmpty().replace(Regex("[^\\d+]"), "")
        val display = contact?.name ?: directNumber ?: contactQuery

        val cleanNum = rawNumber.removePrefix("+").let {
            when {
                it.startsWith("03") && it.length == 11 -> "92" + it.substring(1) // Pakistan default local->intl
                else -> it
            }
        }

        return try {
            if (cleanNum.length >= 10) {
                val encoded = URLEncoder.encode(message, "UTF-8")
                val url = "https://api.whatsapp.com/send?phone=$cleanNum&text=$encoded"
                AssistantAccessibilityService.instance?.armWhatsappAutoSend()
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                val autoNote = if (AssistantAccessibilityService.isEnabled()) " (آٹو سینڈ فعال)" else ""
                CommandResult.ok("$display کو واٹس ایپ میسج کھول دیا$autoNote", "Opening WhatsApp chat for $display", "whatsapp")
            } else {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    setPackage("com.whatsapp")
                    putExtra(Intent.EXTRA_TEXT, message)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                CommandResult.ok("واٹس ایپ میں میسج تیار کر دیا۔", "Prepared message in WhatsApp", "whatsapp")
            }
        } catch (_: Exception) {
            openApp(context, "whatsapp")
        }
    }

    // ─── Apps ───────────────────────────────────────────────────────────────

    fun openApp(context: Context, rawQuery: String): CommandResult {
        val query = IntentParser.normalize(rawQuery)
        if (query.isBlank()) return CommandResult.fail("کون سی ایپ کھولنی ہے؟", "Which app should I open?")

        // Check special built-in shortcuts
        if (query.contains("settings") || query.contains("سیٹنگ")) {
            return openSettingsPanel(context, Settings.ACTION_SETTINGS, "سیٹنگز")
        }
        if (query.contains("camera") || query.contains("کیمر")) {
            return openCamera(context, video = false)
        }

        // Resolve alias to English keyword if spoken in Urdu
        val aliasKey = APP_ALIASES.entries.firstOrNull { (_, terms) ->
            terms.any { query.contains(it) }
        }?.key
        val searchTerms = buildList {
            if (aliasKey != null) add(aliasKey)
            add(query)
            add(IntentParser.urduToPhoneticLatin(query))
        }.filter { it.length >= 2 }

        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcherIntent, 0)

        val matched = apps.firstOrNull { info ->
            val label = info.loadLabel(pm)?.toString()?.lowercase().orEmpty()
            val pkg = info.activityInfo.packageName.lowercase()
            searchTerms.any { term -> label.contains(term) || pkg.contains(term) }
        }

        if (matched != null) {
            val launch = pm.getLaunchIntentForPackage(matched.activityInfo.packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                val label = matched.loadLabel(pm)?.toString() ?: rawQuery
                return CommandResult.ok("$label کھول رہی ہوں۔", "Opening $label", "open_app")
            }
        }
        return CommandResult.fail("ایپ \"$rawQuery\" فون میں نہیں ملی۔", "App \"$rawQuery\" not found.", "app_not_found")
    }

    fun openCamera(context: Context, video: Boolean = false): CommandResult {
        return try {
            val action = if (video) MediaStore.ACTION_VIDEO_CAPTURE else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
            val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(intent)
            CommandResult.ok(if (video) "ویڈیو کیمرہ کھل گیا۔" else "کیمرہ کھل گیا۔", "Camera opened", "camera")
        } catch (e: Exception) {
            CommandResult.fail("کیمرہ نہیں کھل سکا۔", "Failed to open camera", "camera_error")
        }
    }

    // ─── Flashlight / Torch ─────────────────────────────────────────────────

    fun setFlashlight(context: Context, enable: Boolean): CommandResult {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return CommandResult.fail("اس فون میں فلیش لائٹ دستیاب نہیں۔", "Flashlight not available", "torch_error")
            cm.setTorchMode(cameraId, enable)
            torchIsOn = enable
            if (enable) {
                CommandResult.ok("ٹارچ آن کر دی۔", "Flashlight turned ON", "torch_on")
            } else {
                CommandResult.ok("ٹارچ بند کر دی۔", "Flashlight turned OFF", "torch_off")
            }
        } catch (e: Exception) {
            CommandResult.fail("ٹارچ کنٹرول کے لیے کیمرہ اجازت دیں۔", "Grant camera permission for flashlight.", "torch_error")
        }
    }

    fun toggleFlashlight(context: Context): CommandResult = setFlashlight(context, !torchIsOn)

    // ─── Volume & Ringer ────────────────────────────────────────────────────

    fun adjustVolume(context: Context, mode: String, percent: Int? = null): CommandResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val stream = AudioManager.STREAM_MUSIC
        val max = am.getStreamMaxVolume(stream)
        return when (mode) {
            "up" -> {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                CommandResult.ok("آواز بڑھا دی۔", "Volume increased", "volume_up")
            }
            "down" -> {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                CommandResult.ok("آواز کم کر دی۔", "Volume decreased", "volume_down")
            }
            "max" -> {
                am.setStreamVolume(stream, max, AudioManager.FLAG_SHOW_UI)
                CommandResult.ok("آواز فل (100%) کر دی۔", "Volume set to max", "volume_max")
            }
            "mute" -> {
                am.setStreamVolume(stream, 0, AudioManager.FLAG_SHOW_UI)
                CommandResult.ok("میڈیا آواز بند (Mute) کر دی۔", "Volume muted", "volume_mute")
            }
            "set" -> {
                val p = (percent ?: 50).coerceIn(0, 100)
                val target = (max * p / 100f).toInt()
                am.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
                CommandResult.ok("آواز $p% کر دی۔", "Volume set to $p%", "volume_set")
            }
            else -> CommandResult.fail("آواز کنٹرول سمجھ نہیں آیا۔", "Invalid volume command")
        }
    }

    fun setRingerMode(context: Context, mode: Int): CommandResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (mode == AudioManager.RINGER_MODE_SILENT && !nm.isNotificationPolicyAccessGranted) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return CommandResult.fail(
                "سائلنٹ موڈ کے لیے Do Not Disturb کی اجازت درکار ہے۔ سیٹنگ کھول دی گئی ہے۔",
                "Grant Do Not Disturb access for Silent mode.",
                "dnd_needed"
            )
        }
        return try {
            am.ringerMode = mode
            when (mode) {
                AudioManager.RINGER_MODE_SILENT -> CommandResult.ok("موبائل سائلنٹ کر دیا۔", "Phone set to Silent", "ringer_silent")
                AudioManager.RINGER_MODE_VIBRATE -> CommandResult.ok("موبائل وائبریٹ موڈ پر لگا دیا۔", "Phone set to Vibrate", "ringer_vibrate")
                else -> CommandResult.ok("رنگ موڈ نارمل کر دیا۔", "Phone set to Normal", "ringer_normal")
            }
        } catch (e: Exception) {
            CommandResult.fail("رنگ موڈ تبدیل نہیں ہو سکا۔", "Could not change ringer mode")
        }
    }

    // ─── Brightness ─────────────────────────────────────────────────────────

    fun setBrightness(context: Context, percent: Int): CommandResult {
        if (!Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return CommandResult.fail(
                "برائٹنس بدلنے کے لیے Modify System Settings کی اجازت آن کریں۔",
                "Enable Modify System Settings permission for brightness.",
                "write_settings_needed"
            )
        }
        val clamped = percent.coerceIn(5, 100)
        val rawValue = (clamped * 255 / 100f).toInt().coerceIn(10, 255)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, rawValue)
        return CommandResult.ok("اسکرین کی روشنی $clamped% کر دی۔", "Brightness set to $clamped%", "brightness")
    }

    fun stepBrightness(context: Context, deltaPercent: Int): CommandResult {
        val current = try {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        } catch (_: Exception) { 128 }
        val currentPct = (current * 100 / 255f).toInt()
        return setBrightness(context, currentPct + deltaPercent)
    }

    // ─── Alarm & Timer ──────────────────────────────────────────────────────

    fun setAlarm(context: Context, hour: Int, minute: Int, label: String = "Meri Awaaz Alarm"): CommandResult {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            val timeStr = String.format(Locale.US, "%02d:%02d", hour, minute)
            CommandResult.ok("$timeStr کا الارم لگا دیا۔", "Alarm set for $timeStr", "alarm")
        } catch (e: Exception) {
            CommandResult.fail("الارم نہیں لگ سکا۔", "Could not set alarm", "alarm_error")
        }
    }

    fun setTimer(context: Context, seconds: Int, label: String = "Meri Awaaz Timer"): CommandResult {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, seconds.coerceAtLeast(1))
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            val mins = seconds / 60
            val desc = if (mins > 0) "$mins منٹ" else "$seconds سیکنڈ"
            CommandResult.ok("$desc کا ٹائمر شروع کر دیا۔", "Timer started for $seconds seconds", "timer")
        } catch (e: Exception) {
            CommandResult.fail("ٹائمر شروع نہیں ہو سکا۔", "Could not start timer", "timer_error")
        }
    }

    // ─── Media Controls ─────────────────────────────────────────────────────

    fun sendMediaKey(context: Context, keyCode: Int, labelUr: String, labelEn: String): CommandResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        return CommandResult.ok(labelUr, labelEn, "media")
    }

    // ─── System Settings Panels ─────────────────────────────────────────────

    fun openSettingsPanel(context: Context, action: String, labelUr: String): CommandResult {
        return try {
            val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(intent)
            CommandResult.ok("$labelUr پینل کھول دیا۔", "Opened $action", "settings")
        } catch (_: Exception) {
            val fallback = Intent(Settings.ACTION_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(fallback)
            CommandResult.ok("سیٹنگز کھول دی گئیں۔", "Opened Settings", "settings")
        }
    }

    fun openWifiControl(context: Context): CommandResult {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            openSettingsPanel(context, Settings.Panel.ACTION_WIFI, "وائی فائی")
        } else {
            openSettingsPanel(context, Settings.ACTION_WIFI_SETTINGS, "وائی فائی")
        }
    }

    // ─── Web, YouTube & Maps ────────────────────────────────────────────────

    fun openUrl(context: Context, rawUrl: String): CommandResult {
        val url = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://") || rawUrl.contains("://")) {
            rawUrl
        } else {
            "https://$rawUrl"
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            CommandResult.ok("لنک کھول رہی ہوں۔", "Opening link", "open_url")
        } catch (e: Exception) {
            CommandResult.fail("لنک نہیں کھل سکا: ${e.message}", "Failed to open link")
        }
    }

    fun searchGoogle(context: Context, query: String): CommandResult {
        val q = URLEncoder.encode(query, "UTF-8")
        return openUrl(context, "https://www.google.com/search?q=$q").copy(
            messageUr = "گوگل پر \"$query\" تلاش کر رہی ہوں۔",
            messageEn = "Searching Google for \"$query\"",
            actionName = "google_search"
        )
    }

    fun searchYouTube(context: Context, query: String): CommandResult {
        val q = URLEncoder.encode(query, "UTF-8")
        return openUrl(context, "https://www.youtube.com/results?search_query=$q").copy(
            messageUr = "یوٹیوب پر \"$query\" چلا رہی ہوں۔",
            messageEn = "Searching YouTube for \"$query\"",
            actionName = "youtube_search"
        )
    }

    fun navigateMaps(context: Context, destination: String): CommandResult {
        val encoded = URLEncoder.encode(destination, "UTF-8")
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded")).apply {
                setPackage("com.google.android.apps.maps")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            CommandResult.ok("$destination کا راستہ میپس میں کھول دیا۔", "Navigating to $destination", "maps")
        } catch (_: Exception) {
            openUrl(context, "https://www.google.com/maps/search/?api=1&query=$encoded")
        }
    }

    // ─── Webhook (Smart Home / Automation / Future Integrations) ─────────────

    fun callWebhookGet(urlStr: String, replyText: String): CommandResult {
        Thread {
            try {
                val conn = URL(urlStr).openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.responseCode
                conn.disconnect()
            } catch (_: Exception) {
            }
        }.start()
        val msg = replyText.ifBlank { "ویب ہُک (Webhook) ریکوئسٹ بھیج دی گئی۔" }
        return CommandResult.ok(msg, msg, "webhook")
    }

    // ─── Device Status Info ─────────────────────────────────────────────────

    fun getBatteryInfo(context: Context): CommandResult {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else 0
        val chUr = if (charging) "اور فون چارج ہو رہا ہے" else "اور چارجر نہیں لگا"
        val chEn = if (charging) "(charging)" else "(not charging)"
        return CommandResult.ok("آپ کے فون کی بیٹری $pct فیصد ہے $chUr۔", "Battery is $pct% $chEn", "battery_info")
    }

    fun getTimeInfo(): CommandResult {
        val time = SimpleDateFormat("hh:mm a", Locale.US).format(Date())
        return CommandResult.ok("ابھی وقت $time ہے۔", "Current time is $time", "time_info")
    }

    fun getDateInfo(): CommandResult {
        val date = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.US).format(Date())
        return CommandResult.ok("آج کی تاریخ $date ہے۔", "Today is $date", "date_info")
    }

    @SuppressLint("MissingPermission")
    fun getNetworkInfo(context: Context): CommandResult {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork
        val caps = cm.getNetworkCapabilities(net)
        return when {
            caps == null -> CommandResult.ok("انٹرنیٹ کنیکٹ نہیں ہے۔", "No active internet connection.", "network_info")
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> CommandResult.ok("فون وائی فائی (Wi-Fi) سے منسلک ہے۔", "Connected via Wi-Fi.", "network_info")
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> CommandResult.ok("فون موبائل ڈیٹا سے منسلک ہے۔", "Connected via Mobile Data.", "network_info")
            else -> CommandResult.ok("انٹرنیٹ منسلک ہے۔", "Internet connected.", "network_info")
        }
    }

    // ─── Accessibility Global Controls ──────────────────────────────────────

    fun requireAccessibility(action: (AssistantAccessibilityService) -> Boolean, okUr: String, okEn: String): CommandResult {
        val svc = AssistantAccessibilityService.instance
            ?: return CommandResult.fail(
                "اس فنکشن کے لیے سیٹنگز میں جا کر Meri Awaaz Accessibility Service آن کریں۔",
                "Enable Meri Awaaz Accessibility Service in Settings first.",
                "accessibility_needed"
            )
        val ok = action(svc)
        return if (ok) CommandResult.ok(okUr, okEn, "accessibility")
        else CommandResult.fail("یہ ایکشن اس اسکرین پر نہیں ہو سکا۔", "Action unavailable on this screen.")
    }
}
