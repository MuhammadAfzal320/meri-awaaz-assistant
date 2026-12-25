package com.meriawaaz.assistant.ui.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import com.meriawaaz.assistant.MeriAwaazApp
import com.meriawaaz.assistant.R
import com.meriawaaz.assistant.data.AppSettings
import com.meriawaaz.assistant.ui.MainActivity
import com.meriawaaz.assistant.util.PermissionHelper

class SettingsFragment : Fragment() {

    private lateinit var permissionsContainer: LinearLayout

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_settings, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = MeriAwaazApp.instance
        val s = app.settings

        val etWake = view.findViewById<EditText>(R.id.et_wake_word)
        val etAliases = view.findViewById<EditText>(R.id.et_wake_aliases)
        val tvVad = view.findViewById<TextView>(R.id.tv_vad_label)
        val seekVad = view.findViewById<SeekBar>(R.id.seek_vad)
        val swScreenOff = view.findViewById<SwitchMaterial>(R.id.switch_screen_off_pause)
        val spinnerLang = view.findViewById<Spinner>(R.id.spinner_language)
        val etCustomLang = view.findViewById<EditText>(R.id.et_custom_lang)
        val swSpeak = view.findViewById<SwitchMaterial>(R.id.switch_speak_replies)
        val swWaAuto = view.findViewById<SwitchMaterial>(R.id.switch_wa_auto_send)
        val btnSave = view.findViewById<MaterialButton>(R.id.btn_save_settings)
        val btnGrantAll = view.findViewById<MaterialButton>(R.id.btn_grant_all)
        permissionsContainer = view.findViewById(R.id.ll_permissions_container)

        etWake.setText(s.wakeWord)
        etAliases.setText(s.wakeAliases)
        seekVad.progress = (s.vadEnergyThreshold - 150).coerceIn(0, 2350)
        tvVad.text = "بیٹری سیور حساسیت (VAD): ${s.vadEnergyThreshold}"
        seekVad.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                tvVad.text = "بیٹری سیور حساسیت (VAD): ${progress + 150}"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        swScreenOff.isChecked = s.pauseWhenScreenOff
        swSpeak.isChecked = s.speakReplies
        swWaAuto.isChecked = s.whatsappAutoSend
        etCustomLang.setText(s.customLanguageTag)

        val langs = AppSettings.SUPPORTED_LANGUAGES
        spinnerLang.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            langs.map { it.second }
        )
        val selectedIdx = langs.indexOfFirst { it.first == s.speechLanguage }.coerceAtLeast(0)
        spinnerLang.setSelection(selectedIdx)

        btnSave.setOnClickListener {
            s.wakeWord = etWake.text.toString()
            s.wakeAliases = etAliases.text.toString()
            s.vadEnergyThreshold = seekVad.progress + 150
            s.pauseWhenScreenOff = swScreenOff.isChecked
            s.speakReplies = swSpeak.isChecked
            s.whatsappAutoSend = swWaAuto.isChecked
            s.speechLanguage = langs[spinnerLang.selectedItemPosition].first
            s.customLanguageTag = etCustomLang.text.toString().trim()
            Toast.makeText(requireContext(), "تمام سیٹنگز محفوظ ہو گئیں!", Toast.LENGTH_SHORT).show()
        }

        btnGrantAll.setOnClickListener {
            (activity as? MainActivity)?.requestAllRuntimePermissions()
        }

        refreshPermissions()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
    }

    fun refreshPermissions() {
        if (!isAdded) return
        permissionsContainer.removeAllViews()
        val ctx = requireContext()
        val items = PermissionHelper.getAllStatuses(ctx)

        for (item in items) {
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_card)
                setPadding(32, 24, 32, 24)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = 12
                layoutParams = lp
                isClickable = true
                setOnClickListener {
                    if (item.isSpecial) {
                        PermissionHelper.openSpecialPermission(ctx, item.id)
                    } else {
                        (activity as? MainActivity)?.requestAllRuntimePermissions()
                    }
                }
            }

            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val title = TextView(ctx).apply {
                text = item.titleUr
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                textSize = 14f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val desc = TextView(ctx).apply {
                text = item.descUr
                setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                textSize = 11.5f
            }
            textCol.addView(title)
            textCol.addView(desc)

            val badge = TextView(ctx).apply {
                text = if (item.granted) "✓ آن" else "اجازت دیں"
                setBackgroundResource(R.drawable.bg_pill)
                setPadding(24, 10, 24, 10)
                textSize = 11.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(
                    ContextCompat.getColor(ctx, if (item.granted) R.color.badge_ok_text else R.color.badge_warn_text)
                )
            }

            card.addView(textCol)
            card.addView(badge)
            permissionsContainer.addView(card)
        }
    }
}
