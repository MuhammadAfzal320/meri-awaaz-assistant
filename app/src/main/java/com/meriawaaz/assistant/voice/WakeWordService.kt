package com.meriawaaz.assistant.voice

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.meriawaaz.assistant.MeriAwaazApp
import com.meriawaaz.assistant.R
import com.meriawaaz.assistant.data.VoiceAttemptLog
import com.meriawaaz.assistant.ui.MainActivity
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Battery-saving two-stage Wake Word Service:
 * Stage 1 (SLEEP): Runs a tiny low-power PCM RMS energy gate (SpeechRecognizer stays OFF!).
 * Stage 2 (CHECK): Only when real speech energy is heard, checks if user called the custom Wake Word.
 * Stage 3 (VERIFY + COMMAND): Verifies owner voiceprint (if enabled) and executes command, then sleeps again!
 */
class WakeWordService : Service() {

    private val running = AtomicBoolean(false)
    private val busyChecking = AtomicBoolean(false)
    private var screenOff = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var speechManager: MultilingualSpeechManager
    private var toneGenerator: ToneGenerator? = null
    private var lastTriggerPcm: ShortArray? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> screenOff = true
                Intent.ACTION_SCREEN_ON -> screenOff = false
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val app = MeriAwaazApp.instance
        speechManager = MultilingualSpeechManager(this, app.settings)
        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 55)
        } catch (_: Exception) {
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, filter)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            MeriAwaazApp.instance.settings.wakeServiceEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification("سو رہی ہے — نام پکاریں: ${MeriAwaazApp.instance.settings.wakeWord}"))
        MeriAwaazApp.instance.settings.wakeServiceEnabled = true

        if (!running.getAndSet(true)) {
            broadcastState(STATE_SLEEPING, "کم بیٹری سلیپ موڈ فعال — \"${MeriAwaazApp.instance.settings.wakeWord}\" پکاریں")
            startVadLoop()
        }
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startVadLoop() {
        Thread {
            val sampleRate = MfccExtractor.SAMPLE_RATE
            val bufferSize = maxOf(
                AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT) * 2,
                4096
            )
            var record: AudioRecord? = null
            val frame = ShortArray(1600) // 100ms chunk
            val rollingBuffer = ShortArray(sampleRate * 2) // 2s rolling buffer for speaker verification!
            var writePos = 0

            while (running.get()) {
                val settings = MeriAwaazApp.instance.settings
                if (busyChecking.get() || (settings.pauseWhenScreenOff && screenOff)) {
                    try { record?.stop(); record?.release() } catch (_: Exception) {}
                    record = null
                    Thread.sleep(350)
                    continue
                }

                try {
                    if (record == null) {
                        record = AudioRecord(
                            MediaRecorder.AudioSource.VOICE_RECOGNITION,
                            sampleRate,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            bufferSize
                        )
                        if (record.state != AudioRecord.STATE_INITIALIZED) {
                            record.release()
                            record = null
                            Thread.sleep(1000)
                            continue
                        }
                        record.startRecording()
                    }

                    val read = record.read(frame, 0, frame.size)
                    if (read > 0) {
                        // Save to rolling buffer
                        for (i in 0 until read) {
                            rollingBuffer[writePos] = frame[i]
                            writePos = (writePos + 1) % rollingBuffer.size
                        }

                        val rms = MfccExtractor.computeRms(frame, read)
                        if (rms >= settings.vadEnergyThreshold) {
                            // Wait briefly to gather tail of wake phrase
                            Thread.sleep(650)
                            val extra = ShortArray(sampleRate / 2)
                            val r2 = record.read(extra, 0, extra.size)
                            if (r2 > 0) {
                                for (i in 0 until r2) {
                                    rollingBuffer[writePos] = extra[i]
                                    writePos = (writePos + 1) % rollingBuffer.size
                                }
                            }
                            // Unwrap rolling buffer chronologically
                            val ordered = ShortArray(rollingBuffer.size)
                            val firstPart = rollingBuffer.size - writePos
                            System.arraycopy(rollingBuffer, writePos, ordered, 0, firstPart)
                            System.arraycopy(rollingBuffer, 0, ordered, firstPart, writePos)
                            lastTriggerPcm = ordered

                            // Release mic so SpeechRecognizer can use it cleanly
                            try { record.stop(); record.release() } catch (_: Exception) {}
                            record = null

                            busyChecking.set(true)
                            mainHandler.post { checkWakeAndMaybeExecute() }
                        } else {
                            // Ultra-low-power pause between chunks when quiet
                            Thread.sleep(80)
                        }
                    }
                } catch (_: Exception) {
                    try { record?.release() } catch (_: Exception) {}
                    record = null
                    Thread.sleep(600)
                }
            }

            try { record?.stop(); record?.release() } catch (_: Exception) {}
        }.start()
    }

    private fun checkWakeAndMaybeExecute() {
        val app = MeriAwaazApp.instance
        val settings = app.settings
        broadcastState(STATE_CHECKING, "آواز سنی جا رہی ہے...")

        speechManager.startListening(callback = object : SpeechCallback {
            override fun onResult(text: String, capturedPcm: ShortArray?) {
                val lower = text.lowercase().trim()
                val wakeTerms = settings.getAllWakeTerms()
                val matchedWake = wakeTerms.firstOrNull { term ->
                    term.isNotEmpty() && lower.contains(term)
                }

                if (matchedWake == null) {
                    returnToSleep()
                    return
                }

                // Extract command spoken right after wake word (e.g., "Jarvis torch on karo")
                val remainder = lower.substringAfter(matchedWake, "").trim()
                val pcmToVerify = capturedPcm ?: lastTriggerPcm

                // Verify owner voice if Voice Lock is enabled & enrolled
                if (settings.voiceLockEnabled && app.speakerVerifier.isEnrolled() && pcmToVerify != null) {
                    val verify = app.speakerVerifier.verify(pcmToVerify, settings.voiceThresholdPercent)
                    if (!verify.isOwner) {
                        app.activityLogStore.addLog(
                            VoiceAttemptLog(
                                timestamp = System.currentTimeMillis(),
                                commandText = text,
                                scorePercent = verify.scorePercent,
                                accepted = false,
                                reason = "Wake rejected: ${verify.messageEn}"
                            )
                        )
                        speechManager.speak("معذرت، یہ آواز مالک کی نہیں۔")
                        broadcastState(STATE_REJECTED, verify.messageUr, text, verify.scorePercent)
                        mainHandler.postDelayed({ returnToSleep() }, 1800)
                        return
                    }
                }

                // Play subtle wake beep
                try { toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 120) } catch (_: Exception) {}
                updateNotification("فعال — حکم سن رہی ہوں...")

                if (remainder.length >= 2) {
                    // User said wake word + command in one sentence!
                    executeCommand(remainder, pcmToVerify)
                } else {
                    // Wake word only -> listen for the follow-up command
                    broadcastState(STATE_LISTENING, "جی حکم کریں؟ میں سن رہی ہوں...")
                    speechManager.speak("جی؟")
                    mainHandler.postDelayed({ listenForCommandAfterWake() }, 650)
                }
            }

            override fun onError(errorMessage: String, errorCode: Int) {
                returnToSleep()
            }
        })
    }

    private fun listenForCommandAfterWake() {
        val app = MeriAwaazApp.instance
        speechManager.startListening(callback = object : SpeechCallback {
            override fun onResult(text: String, capturedPcm: ShortArray?) {
                executeCommand(text, capturedPcm ?: lastTriggerPcm)
            }

            override fun onError(errorMessage: String, errorCode: Int) {
                returnToSleep()
            }
        })
    }

    private fun executeCommand(commandText: String, pcmForVerify: ShortArray?) {
        val app = MeriAwaazApp.instance
        val settings = app.settings

        var score = 100
        if (settings.voiceLockEnabled && app.speakerVerifier.isEnrolled() && pcmForVerify != null) {
            val verify = app.speakerVerifier.verify(pcmForVerify, settings.voiceThresholdPercent)
            score = verify.scorePercent
            if (!verify.isOwner) {
                app.activityLogStore.addLog(
                    VoiceAttemptLog(
                        timestamp = System.currentTimeMillis(),
                        commandText = commandText,
                        scorePercent = verify.scorePercent,
                        accepted = false,
                        reason = verify.messageEn
                    )
                )
                speechManager.speak(verify.messageUr)
                broadcastState(STATE_REJECTED, verify.messageUr, commandText, score)
                mainHandler.postDelayed({ returnToSleep() }, 2000)
                return
            }
        }

        val result = app.commandRegistry.dispatch(this, commandText)
        val reply = if (result.handled) result.messageUr else "یہ کمانڈ سمجھ نہیں آئی: $commandText"
        app.activityLogStore.addLog(
            VoiceAttemptLog(
                timestamp = System.currentTimeMillis(),
                commandText = commandText,
                scorePercent = score,
                accepted = true,
                reason = if (result.handled) result.actionName else "Unmatched"
            )
        )
        speechManager.speak(reply)
        broadcastState(
            if (result.success) STATE_SUCCESS else STATE_SLEEPING,
            reply,
            commandText,
            score
        )
        mainHandler.postDelayed({ returnToSleep() }, 2200)
    }

    private fun returnToSleep() {
        busyChecking.set(false)
        val wake = MeriAwaazApp.instance.settings.wakeWord
        updateNotification("سو رہی ہے — نام پکاریں: $wake")
        broadcastState(STATE_SLEEPING, "کم بیٹری سلیپ موڈ فعال — \"$wake\" پکاریں")
    }

    private fun broadcastState(state: String, statusText: String, transcript: String = "", score: Int = -1) {
        val intent = Intent(ACTION_STATE_UPDATE).apply {
            setPackage(packageName)
            putExtra(EXTRA_STATE, state)
            putExtra(EXTRA_STATUS, statusText)
            putExtra(EXTRA_TRANSCRIPT, transcript)
            putExtra(EXTRA_SCORE, score)
        }
        sendBroadcast(intent)
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(android.app.NotificationManager::class.java)
        nm?.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, WakeWordService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, MeriAwaazApp.CHANNEL_WAKE_SERVICE)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "بند کریں", stopIntent)
            .build()
    }

    override fun onDestroy() {
        running.set(false)
        busyChecking.set(false)
        speechManager.destroy()
        try { toneGenerator?.release() } catch (_: Exception) {}
        try { unregisterReceiver(screenReceiver) } catch (_: Exception) {}
        broadcastState(STATE_STOPPED, "Wake Word سروس بند ہے")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.meriawaaz.assistant.ACTION_STOP_WAKE"
        const val ACTION_STATE_UPDATE = "com.meriawaaz.assistant.ACTION_WAKE_STATE"
        const val EXTRA_STATE = "extra_state"
        const val EXTRA_STATUS = "extra_status"
        const val EXTRA_TRANSCRIPT = "extra_transcript"
        const val EXTRA_SCORE = "extra_score"

        const val STATE_SLEEPING = "SLEEPING"
        const val STATE_CHECKING = "CHECKING"
        const val STATE_LISTENING = "LISTENING"
        const val STATE_SUCCESS = "SUCCESS"
        const val STATE_REJECTED = "REJECTED"
        const val STATE_STOPPED = "STOPPED"

        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, WakeWordService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }
    }
}
