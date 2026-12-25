package com.meriawaaz.assistant.ui.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import com.meriawaaz.assistant.MeriAwaazApp
import com.meriawaaz.assistant.R
import com.meriawaaz.assistant.ui.MainActivity
import com.meriawaaz.assistant.util.PermissionHelper
import com.meriawaaz.assistant.voice.AudioCaptureHelper
import com.meriawaaz.assistant.voice.SpeakerVerifier
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VoiceLockFragment : Fragment() {

    private val audioHelper = AudioCaptureHelper()
    private lateinit var tvSamples: TextView
    private lateinit var tvStatus: TextView
    private lateinit var progressLevel: ProgressBar
    private lateinit var logsContainer: LinearLayout
    private lateinit var btnRecord: MaterialButton
    private lateinit var btnTest: MaterialButton

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_voice_lock, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = MeriAwaazApp.instance

        val switchLock = view.findViewById<SwitchMaterial>(R.id.switch_voice_lock)
        val seekThreshold = view.findViewById<SeekBar>(R.id.seek_threshold)
        val tvThreshold = view.findViewById<TextView>(R.id.tv_threshold_label)
        val btnClear = view.findViewById<MaterialButton>(R.id.btn_clear_voiceprint)
        val btnClearLogs = view.findViewById<TextView>(R.id.btn_clear_logs)

        tvSamples = view.findViewById(R.id.tv_voice_samples_count)
        tvStatus = view.findViewById(R.id.tv_record_status)
        progressLevel = view.findViewById(R.id.progress_voice_level)
        logsContainer = view.findViewById(R.id.ll_logs_container)
        btnRecord = view.findViewById(R.id.btn_record_sample)
        btnTest = view.findViewById(R.id.btn_test_voice)

        switchLock.isChecked = app.settings.voiceLockEnabled
        switchLock.setOnCheckedChangeListener { _, isChecked ->
            app.settings.voiceLockEnabled = isChecked
        }

        val currentTh = app.settings.voiceThresholdPercent
        seekThreshold.progress = (currentTh - 40).coerceIn(0, 52)
        tvThreshold.text = "سیکیورٹی سختی (Threshold): $currentTh%"
        seekThreshold.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val valPct = progress + 40
                tvThreshold.text = "سیکیورٹی سختی (Threshold): $valPct%"
                app.settings.voiceThresholdPercent = valPct
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        btnRecord.setOnClickListener {
            if (!PermissionHelper.hasAudioPermission(requireContext())) {
                (activity as? MainActivity)?.requestAllRuntimePermissions()
                Toast.makeText(requireContext(), "پہلے مائیکروفون کی اجازت دیں", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            recordEnrollmentSample()
        }

        btnTest.setOnClickListener {
            if (!PermissionHelper.hasAudioPermission(requireContext())) {
                (activity as? MainActivity)?.requestAllRuntimePermissions()
                return@setOnClickListener
            }
            testVoiceMatch()
        }

        btnClear.setOnClickListener {
            app.speakerVerifier.clearProfile()
            refreshInfo()
            tvStatus.text = "تمام ریکارڈ شدہ آواز کے نمونے حذف کر دیے گئے۔"
        }

        btnClearLogs.setOnClickListener {
            app.activityLogStore.clear()
            renderLogs()
        }

        refreshInfo()
        renderLogs()
    }

    private fun recordEnrollmentSample() {
        btnRecord.isEnabled = false
        btnTest.isEnabled = false
        tvStatus.text = "🎙️ ریکارڈنگ جاری ہے (3 سیکنڈ)... اپنا جملہ بولیں!"

        audioHelper.recordPcm(
            durationMs = 3000L,
            onLevel = { rms ->
                activity?.runOnUiThread {
                    progressLevel.progress = ((rms / 4500.0) * 100).toInt().coerceIn(0, 100)
                }
            },
            onFinished = { pcm ->
                activity?.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    btnRecord.isEnabled = true
                    btnTest.isEnabled = true
                    progressLevel.progress = 0
                    if (pcm == null) {
                        tvStatus.text = "آواز بہت ہلکی تھی یا ریکارڈ نہ ہو سکی۔ دوبارہ کوشش کریں۔"
                        return@runOnUiThread
                    }
                    val ok = MeriAwaazApp.instance.speakerVerifier.enrollSample(pcm)
                    if (ok) {
                        refreshInfo()
                        val cnt = MeriAwaazApp.instance.speakerVerifier.getSampleCount()
                        tvStatus.text = if (cnt >= SpeakerVerifier.RECOMMENDED_SAMPLES) {
                            "✓ بہترین! آپ کی آواز محفوظ ہو گئی ($cnt نمونے)۔ اب ٹیسٹ کریں!"
                        } else {
                            "✓ نمونہ #$cnt محفوظ ہو گیا! بہتر سیکیورٹی کے لیے کم از کم 3 نمونے لیں۔"
                        }
                    } else {
                        tvStatus.text = "آواز واضح نہیں تھی، مائیک کے قریب بولیں۔"
                    }
                }
            }
        )
    }

    private fun testVoiceMatch() {
        val verifier = MeriAwaazApp.instance.speakerVerifier
        if (!verifier.isEnrolled()) {
            tvStatus.text = "پہلے کم از کم ایک بار اپنی آواز ریکارڈ کریں۔"
            return
        }
        btnRecord.isEnabled = false
        btnTest.isEnabled = false
        tvStatus.text = "🔍 ٹیسٹنگ... 2.5 سیکنڈ کچھ بولیں!"

        audioHelper.recordPcm(
            durationMs = 2500L,
            onLevel = { rms ->
                activity?.runOnUiThread {
                    progressLevel.progress = ((rms / 4500.0) * 100).toInt().coerceIn(0, 100)
                }
            },
            onFinished = { pcm ->
                activity?.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    btnRecord.isEnabled = true
                    btnTest.isEnabled = true
                    progressLevel.progress = 0
                    if (pcm == null) {
                        tvStatus.text = "آواز نہیں ملی، دوبارہ بولیں۔"
                        return@runOnUiThread
                    }
                    val res = verifier.verify(pcm, MeriAwaazApp.instance.settings.voiceThresholdPercent)
                    tvStatus.text = if (res.isOwner) "✓ ${res.messageUr}" else "✕ ${res.messageUr}"
                    tvStatus.setTextColor(
                        ContextCompat.getColor(
                            requireContext(),
                            if (res.isOwner) R.color.accent_emerald else R.color.accent_rose
                        )
                    )
                }
            }
        )
    }

    private fun refreshInfo() {
        val count = MeriAwaazApp.instance.speakerVerifier.getSampleCount()
        tvSamples.text = "محفوظ نمونے: $count / ${SpeakerVerifier.RECOMMENDED_SAMPLES}"
    }

    private fun renderLogs() {
        logsContainer.removeAllViews()
        val ctx = requireContext()
        val logs = MeriAwaazApp.instance.activityLogStore.getLogs()
        if (logs.isEmpty()) {
            val empty = TextView(ctx).apply {
                text = "ابھی کوئی لاگ موجود نہیں۔"
                setTextColor(ContextCompat.getColor(ctx, R.color.text_muted))
                textSize = 12f
            }
            logsContainer.addView(empty)
            return
        }
        val fmt = SimpleDateFormat("hh:mm a", Locale.US)
        for (log in logs.take(15)) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_card)
                setPadding(28, 20, 28, 20)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = 10
                layoutParams = lp
            }
            val top = TextView(ctx).apply {
                val mark = if (log.accepted) "✓ قبول" else "✕ مسترد"
                text = "$mark  •  ${log.scorePercent}%  •  ${fmt.format(Date(log.timestamp))}"
                setTextColor(
                    ContextCompat.getColor(ctx, if (log.accepted) R.color.accent_emerald else R.color.accent_rose)
                )
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val cmd = TextView(ctx).apply {
                text = log.commandText
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                textSize = 13f
                setPadding(0, 4, 0, 0)
            }
            row.addView(top)
            row.addView(cmd)
            logsContainer.addView(row)
        }
    }

    override fun onDestroyView() {
        audioHelper.stop()
        super.onDestroyView()
    }
}
