package com.meriawaaz.assistant

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.meriawaaz.assistant.actions.CommandRegistry
import com.meriawaaz.assistant.data.ActivityLogStore
import com.meriawaaz.assistant.data.AppSettings
import com.meriawaaz.assistant.data.CustomCommandStore
import com.meriawaaz.assistant.voice.SpeakerVerifier

class MeriAwaazApp : Application() {

    lateinit var settings: AppSettings
        private set

    lateinit var speakerVerifier: SpeakerVerifier
        private set

    lateinit var customCommandStore: CustomCommandStore
        private set

    lateinit var activityLogStore: ActivityLogStore
        private set

    lateinit var commandRegistry: CommandRegistry
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = AppSettings(this)
        speakerVerifier = SpeakerVerifier(this)
        customCommandStore = CustomCommandStore(this)
        activityLogStore = ActivityLogStore(this)
        commandRegistry = CommandRegistry(this, customCommandStore)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val wakeChannel = NotificationChannel(
                CHANNEL_WAKE_SERVICE,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            manager?.createNotificationChannel(wakeChannel)
        }
    }

    companion object {
        const val CHANNEL_WAKE_SERVICE = "meri_awaaz_wake_channel"
        lateinit var instance: MeriAwaazApp
            private set
    }
}
