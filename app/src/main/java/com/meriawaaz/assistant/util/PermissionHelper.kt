package com.meriawaaz.assistant.util

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.meriawaaz.assistant.accessibility.AssistantAccessibilityService
import com.meriawaaz.assistant.data.PermissionStatusItem

object PermissionHelper {

    fun getRequiredRuntimePermissions(): Array<String> {
        val list = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.SEND_SMS,
            Manifest.permission.CAMERA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        return list.toTypedArray()
    }

    fun hasAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun getAllStatuses(context: Context): List<PermissionStatusItem> {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val has = { perm: String ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }

        return buildList {
            add(PermissionStatusItem(Manifest.permission.RECORD_AUDIO, "مائیکروفون (Microphone)", "Microphone", "آواز سننے، Wake Word اور وائس لاک کے لیے", has(Manifest.permission.RECORD_AUDIO)))
            add(PermissionStatusItem(Manifest.permission.READ_CONTACTS, "رابطے (Contacts)", "Contacts", "نام سے کال یا میسج ملانے کے لیے", has(Manifest.permission.READ_CONTACTS)))
            add(PermissionStatusItem(Manifest.permission.CALL_PHONE, "کال کرنا (Call Phone)", "Call Phone", "براہِ راست فون کال ملانے کے لیے", has(Manifest.permission.CALL_PHONE)))
            add(PermissionStatusItem(Manifest.permission.SEND_SMS, "ایس ایم ایس (Send SMS)", "Send SMS", "آواز سے ٹیکسٹ میسج بھیجنے کے لیے", has(Manifest.permission.SEND_SMS)))
            add(PermissionStatusItem(Manifest.permission.CAMERA, "کیمرہ / ٹارچ (Camera)", "Camera / Torch", "فلیش لائٹ آن/آف اور کیمرہ کھولنے کے لیے", has(Manifest.permission.CAMERA)))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(PermissionStatusItem(Manifest.permission.POST_NOTIFICATIONS, "نوٹیفکیشنز (Notifications)", "Notifications", "بیک گراؤنڈ Wake Word سروس دکھانے کے لیے", has(Manifest.permission.POST_NOTIFICATIONS)))
            }
            add(PermissionStatusItem("WRITE_SETTINGS", "سسٹم سیٹنگز (Brightness)", "Modify Settings", "اسکرین کی روشنی تبدیل کرنے کے لیے", Settings.System.canWrite(context), isSpecial = true))
            add(PermissionStatusItem("DND", "Do Not Disturb (Silent)", "DND / Silent Mode", "فون کو مکمل سائلنٹ موڈ میں کرنے کے لیے", nm.isNotificationPolicyAccessGranted, isSpecial = true))
            add(PermissionStatusItem("BATTERY", "بیٹری آپٹیمائزیشن سے استثنیٰ", "Ignore Battery Opt", "Wake Word سروس کو بند نہ ہونے دینے کے لیے", pm.isIgnoringBatteryOptimizations(context.packageName), isSpecial = true))
            add(PermissionStatusItem("ACCESSIBILITY", "Accessibility Service", "Accessibility", "ہوم/بیک، لاک اسکرین، اسکرین شاٹ، اسکرول اور واٹس ایپ آٹو سینڈ", AssistantAccessibilityService.isEnabled(), isSpecial = true))
        }
    }

    fun openSpecialPermission(context: Context, id: String) {
        val intent = when (id) {
            "WRITE_SETTINGS" -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
            "DND" -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            "BATTERY" -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
            "ACCESSIBILITY" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
