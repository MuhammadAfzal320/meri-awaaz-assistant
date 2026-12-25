package com.meriawaaz.assistant.ui.fragments

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.switchmaterial.SwitchMaterial
import com.meriawaaz.assistant.MeriAwaazApp
import com.meriawaaz.assistant.R
import com.meriawaaz.assistant.data.VoiceAttemptLog
import com.meriawaaz.assistant.ui.MainActivity
import com.meriawaaz.assistant.ui.views.VoiceOrbView
import com.meriawaaz.assistant.util.PermissionHelper
import com.meriawaaz.assistant.voice.AudioCaptureHelper
import com.meriawaaz.assistant.voice.MultilingualSpeechManager
import com.meriawaaz.assistant.voice.SpeechCallback
import com.meriawaaz.assistant.voice.WakeWordService

class HomeFragment : Fragment() {

    private lateinit var orb: VoiceOrbView
    private lateinit var tvStatus: TextView
    private lateinit var tvTranscript: TextView
    private lateinit var tvReply: TextView
    private lateinit var tvLockBadge: TextView
    private lateinit var tvMatchScore: TextView
    private lateinit var tvWakeCardDesc: TextView
    private lateinit var switchWake: SwitchMaterial
    private lateinit var speechManager: MultilingualSpeechManager
    private val audioHelper = AudioCaptureHelper()
    private var isListeningNow = false

    private val wakeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val state = intent?.getStringExtra(WakeWordService.EXTRA_STATE) ?: return
            val status = intent.getStringExtra(WakeWordService.EXTRA_STATUS).orEmpty()
            val transcript = intent.getStringExtra(WakeWordService.EXTRA_TRANSCRIPT).orEmpty()
            val score = intent.getIntExtra(WakeWordService.EXTRA_SCORE, -1)

            if (!isAdded) return
            tvStatus.text = status
            if (transcript.isNotBlank()) tvTranscript.text = transcript
            if (score >= 0) {
                tvMatchScore.visibility = View.VISIBLE
                tvMatchScore.text = "وائس میچ: $score%"
            }
            orb.state = when (state) {
                WakeWordService.STATE_SLEEPING -> VoiceOrbView.OrbState.SLEEPING
                WakeWordService.STATE_CHECKING, WakeWordService.STATE_LISTENING -> VoiceOrbView.OrbState.LISTENING
                WakeWordService.STATE_SUCCESS -> VoiceOrbView.OrbState.SUCCESS
                WakeWordService.STATE_REJECTED -> VoiceOrbView.OrbState.REJECTED
                else -> VoiceOrbView.OrbState.IDLE
            }
            if (state == WakeWordService.STATE_SUCCESS || state == WakeWordService.STATE_REJECTED) {
                tvReply.text = status
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_home, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = MeriAwaazApp.instance
        speechManager = MultilingualSpeechManager(requireContext(), app.settings)

        orb = view.findViewById(R.id.voice_orb)
        tvStatus = view.findViewById(R.id.tv_status)
        tvTranscript = view.findViewById(R.id.tv_transcript)
        tvReply = view.findViewById(R.id.tv_reply)
        tvLockBadge = view.findViewById(R.id.tv_lock_badge)
        tvMatchScore = view.findViewById(R.id.tv_match_score)
        tvWakeCardDesc = view.findViewById(R.id.tv_wake_card_desc)
        switchWake = view.findViewById(R.id.switch_wake_service)

        val etManual = view.findViewById<EditText>(R.id.et_manual_cmd)
        val btnRun = view.findViewById<MaterialButton>(R.id.btn_run_manual)
        val chipGroup = view.findViewById<ChipGroup>(R.id.chip_group_quick)

        refreshBadges()

        orb.setOnClickListener {
            if (!PermissionHelper.hasAudioPermission(requireContext())) {
                (activity as? MainActivity)?.requestAllRuntimePermissions()
                Toast.makeText(requireContext(), "برائے مہربانی مائیکروفون کی اجازت دیں", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (isListeningNow) {
                stopManualListen()
            } else {
                startPushToTalkFlow()
            }
        }

        switchWake.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                if (!PermissionHelper.hasAudioPermission(requireContext())) {
                    switchWake.isChecked = false
                    (activity as? MainActivity)?.requestAllRuntimePermissions()
                    Toast.makeText(requireContext(), "پہلے مائیکروفون کی اجازت دیں", Toast.LENGTH_SHORT).show()
                    return@setOnCheckedChangeListener
                }
                WakeWordService.start(requireContext())
                orb.state = VoiceOrbView.OrbState.SLEEPING
                tvStatus.text = "کم بیٹری سلیپ موڈ فعال — \"${app.settings.wakeWord}\" پکاریں"
            } else {
                WakeWordService.stop(requireContext())
                orb.state = VoiceOrbView.OrbState.IDLE
                tvStatus.text = "بولنے کے لیے مائیک بٹن دبائیں"
            }
        }

        val runManualAction = {
            val text = etManual.text?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                executeCommand(text, score = -1, fromManualText = true)
                etManual.setText("")
            }
        }
        btnRun.setOnClickListener { runManualAction() }
        etManual.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                runManualAction()
                true
            } else false
        }

        val quickChips = listOf(
            "ٹارچ آن کرو",
            "ٹارچ بند کرو",
            "بیٹری کتنی ہے؟",
            "وقت کیا ہوا ہے؟",
            "واٹس ایپ کھولو",
            "سونے کا وقت",
            "وائی فائی کھولو",
            "آواز زیادہ کرو"
        )
        quickChips.forEach { cmd ->
            val chip = Chip(requireContext()).apply {
                text = cmd
                setChipBackgroundColorResource(R.color.bg_surface_elevated)
                setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary))
                setOnClickListener { executeCommand(cmd, score = -1, fromManualText = true) }
            }
            chipGroup.addView(chip)
        }

        // Handle command forwarded from Commands/Plugins tab
        arguments?.getString(ARG_RUN_COMMAND)?.let { forwarded ->
            if (forwarded.isNotBlank()) {
                executeCommand(forwarded, score = -1, fromManualText = true)
                arguments?.remove(ARG_RUN_COMMAND)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshBadges()
        val filter = IntentFilter(WakeWordService.ACTION_STATE_UPDATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requireContext().registerReceiver(wakeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            requireContext().registerReceiver(wakeReceiver, filter)
        }
    }

    override fun onPause() {
        super.onPause()
        try { requireContext().unregisterReceiver(wakeReceiver) } catch (_: Exception) {}
    }

    override fun onDestroyView() {
        speechManager.destroy()
        audioHelper.stop()
        super.onDestroyView()
    }

    fun refreshBadges() {
        if (!isAdded) return
        val app = MeriAwaazApp.instance
        val enrolled = app.speakerVerifier.isEnrolled()
        val lockOn = app.settings.voiceLockEnabled && enrolled
        if (lockOn) {
            tvLockBadge.text = "🔐 وائس لاک آن"
            tvLockBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.accent_emerald))
        } else if (!enrolled) {
            tvLockBadge.text = "⚠️ آواز ریکارڈ کریں"
            tvLockBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.accent_amber))
        } else {
            tvLockBadge.text = "🔓 لاک آف"
            tvLockBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
        }
        tvWakeCardDesc.text = "خاص نام: \"${app.settings.wakeWord}\" — خاموشی میں سوئی رہتی ہے"
        switchWake.isChecked = app.settings.wakeServiceEnabled
        if (app.settings.wakeServiceEnabled && !isListeningNow) {
            orb.state = VoiceOrbView.OrbState.SLEEPING
        }
    }

    /**
     * When Voice Lock is enrolled & enabled, captures a short raw PCM sample first
     * so we reliably verify the owner's voice even on phones where SpeechRecognizer
     * doesn't forward onBufferReceived() PCM chunks!
     */
    private fun startPushToTalkFlow() {
        val app = MeriAwaazApp.instance
        val needVerification = app.settings.voiceLockEnabled && app.speakerVerifier.isEnrolled()
        isListeningNow = true

        // Pause wake service briefly while user manually presses the mic button
        if (app.settings.wakeServiceEnabled) {
            WakeWordService.stop(requireContext())
        }

        if (needVerification) {
            orb.state = VoiceOrbView.OrbState.VERIFYING
            tvStatus.text = "🔐 پہلے آپ کی آواز کی تصدیق ہو رہی ہے — 2 سیکنڈ بولیں..."
            audioHelper.recordPcm(
                durationMs = 2000L,
                onLevel = { rms ->
                    activity?.runOnUiThread {
                        orb.setAmplitude((rms / 4000.0).toFloat())
                    }
                },
                onFinished = { pcm ->
                    activity?.runOnUiThread {
                        if (!isAdded) return@runOnUiThread
                        if (pcm == null) {
                            isListeningNow = false
                            orb.state = VoiceOrbView.OrbState.IDLE
                            tvStatus.text = "آواز نہیں سنی گئی، دوبارہ کوشش کریں"
                            return@runOnUiThread
                        }
                        val check = app.speakerVerifier.verify(pcm, app.settings.voiceThresholdPercent)
                        tvMatchScore.visibility = View.VISIBLE
                        tvMatchScore.text = "وائس میچ: ${check.scorePercent}%"
                        if (!check.isOwner) {
                            isListeningNow = false
                            orb.state = VoiceOrbView.OrbState.REJECTED
                            tvStatus.text = check.messageUr
                            tvReply.text = check.messageUr
                            speechManager.speak("معذرت، یہ آواز مالک کی نہیں لگتی۔")
                            app.activityLogStore.addLog(
                                VoiceAttemptLog(
                                    timestamp = System.currentTimeMillis(),
                                    commandText = "(Voice Lock blocked)",
                                    scorePercent = check.scorePercent,
                                    accepted = false,
                                    reason = check.messageEn
                                )
                            )
                            return@runOnUiThread
                        }
                        // Owner verified -> listen for actual command
                        listenWithSpeechRecognizer(verifiedScore = check.scorePercent)
                    }
                }
            )
        } else {
            listenWithSpeechRecognizer(verifiedScore = -1)
        }
    }

    private fun listenWithSpeechRecognizer(verifiedScore: Int) {
        orb.state = VoiceOrbView.OrbState.LISTENING
        tvStatus.text = "🎙️ سن رہی ہوں... کسی بھی زبان میں بولیں"

        speechManager.startListening(callback = object : SpeechCallback {
            override fun onReady() {
                if (isAdded) tvStatus.text = "🎙️ بولیں..."
            }

            override fun onRmsChanged(rmsdB: Float) {
                if (isAdded) orb.setAmplitude(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }

            override fun onPartial(text: String) {
                if (isAdded) tvTranscript.text = text
            }

            override fun onResult(text: String, capturedPcm: ShortArray?) {
                isListeningNow = false
                if (!isAdded) return
                executeCommand(text, score = verifiedScore, fromManualText = false)
            }

            override fun onError(errorMessage: String, errorCode: Int) {
                isListeningNow = false
                if (!isAdded) return
                orb.state = VoiceOrbView.OrbState.IDLE
                tvStatus.text = errorMessage
            }
        })
    }

    private fun stopManualListen() {
        isListeningNow = false
        audioHelper.stop()
        speechManager.stopListening()
        orb.state = VoiceOrbView.OrbState.IDLE
        tvStatus.text = "رک گیا — دوبارہ بولنے کے لیے مائیک دبائیں"
    }

    private fun executeCommand(text: String, score: Int, fromManualText: Boolean) {
        val app = MeriAwaazApp.instance
        tvTranscript.text = text
        val result = app.commandRegistry.dispatch(requireContext(), text)
        val reply = if (result.handled) result.messageUr else "یہ کمانڈ ابھی شامل نہیں: \"$text\" — آپ اسے \"نیا فنکشن\" ٹیب سے شامل کر سکتے ہیں۔"
        tvReply.text = reply
        tvStatus.text = if (result.success) "✓ کام ہو گیا" else if (result.handled) "⚠️ توجہ درکار ہے" else "سمجھ نہیں آیا"
        orb.state = if (result.success) VoiceOrbView.OrbState.SUCCESS else VoiceOrbView.OrbState.IDLE

        if (score >= 0) {
            tvMatchScore.visibility = View.VISIBLE
            tvMatchScore.text = "وائس میچ: $score% ✓"
        }

        app.activityLogStore.addLog(
            VoiceAttemptLog(
                timestamp = System.currentTimeMillis(),
                commandText = text,
                scorePercent = if (score >= 0) score else 100,
                accepted = true,
                reason = if (fromManualText) "Manual/Tap" else if (result.handled) result.actionName else "Unmatched"
            )
        )
        speechManager.speak(reply)
    }

    companion object {
        const val ARG_RUN_COMMAND = "arg_run_command"
    }
}
