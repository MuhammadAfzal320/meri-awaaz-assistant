package com.meriawaaz.assistant.ui.fragments

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.meriawaaz.assistant.MeriAwaazApp
import com.meriawaaz.assistant.R
import com.meriawaaz.assistant.data.CustomActionType
import com.meriawaaz.assistant.data.CustomCommand
import com.meriawaaz.assistant.ui.MainActivity
import java.util.UUID

/**
 * Dynamic Custom Command & Routine builder — lets users add brand-new functions
 * (calls, apps, SMS, URLs, Webhooks/Smart Home, Multi-Step Routines, custom replies)
 * directly inside the app without editing a single line of code!
 */
class PluginsFragment : Fragment() {

    private lateinit var listContainer: LinearLayout

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_plugins, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        listContainer = view.findViewById(R.id.ll_custom_list)
        val btnAdd = view.findViewById<MaterialButton>(R.id.btn_add_custom)
        val btnExport = view.findViewById<MaterialButton>(R.id.btn_export_json)
        val btnImport = view.findViewById<MaterialButton>(R.id.btn_import_json)

        btnAdd.setOnClickListener { showEditorDialog(existing = null) }
        btnExport.setOnClickListener { exportCommands() }
        btnImport.setOnClickListener { showImportDialog() }

        renderCommands()
    }

    private fun renderCommands() {
        listContainer.removeAllViews()
        val ctx = requireContext()
        val store = MeriAwaazApp.instance.customCommandStore
        val commands = store.getAll()

        if (commands.isEmpty()) {
            val empty = TextView(ctx).apply {
                text = "ابھی کوئی کسٹم فنکشن نہیں ہے۔ \"+ نیا فنکشن\" دبائیں!"
                setTextColor(ContextCompat.getColor(ctx, R.color.text_muted))
                setPadding(16, 40, 16, 16)
            }
            listContainer.addView(empty)
            return
        }

        for (cmd in commands) {
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_card)
                setPadding(36, 28, 36, 28)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = 18
                layoutParams = lp
            }

            val title = TextView(ctx).apply {
                text = "✨ ${cmd.name}"
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val typeView = TextView(ctx).apply {
                text = "قسم: ${cmd.actionType.labelUr}"
                setTextColor(ContextCompat.getColor(ctx, R.color.accent_cyan))
                textSize = 12f
                setPadding(0, 4, 0, 0)
            }
            val triggers = TextView(ctx).apply {
                text = "بولنے کے الفاظ: ${cmd.triggers.joinToString(" ، ")}"
                setTextColor(ContextCompat.getColor(ctx, R.color.accent_emerald))
                textSize = 12.5f
                setPadding(0, 6, 0, 0)
            }
            card.addView(title)
            card.addView(typeView)
            card.addView(triggers)

            if (cmd.actionType == CustomActionType.MULTI_ROUTINE && cmd.routineSteps.isNotEmpty()) {
                val stepsTv = TextView(ctx).apply {
                    text = "مراحل: ${cmd.routineSteps.joinToString(" ← ")}"
                    setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                    textSize = 12f
                    setPadding(0, 6, 0, 0)
                }
                card.addView(stepsTv)
            } else if (cmd.target.isNotBlank()) {
                val targetTv = TextView(ctx).apply {
                    text = "ٹارگٹ: ${cmd.target}"
                    setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                    textSize = 12f
                    setPadding(0, 6, 0, 0)
                }
                card.addView(targetTv)
            }

            val btnRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 18, 0, 0)
            }
            val btnTest = TextView(ctx).apply {
                text = "▶ چلائیں"
                setTextColor(ContextCompat.getColor(ctx, R.color.accent_emerald))
                setPadding(0, 8, 28, 8)
                setOnClickListener {
                    val trigger = cmd.triggers.firstOrNull() ?: cmd.name
                    (activity as? MainActivity)?.navigateToHomeAndRun(trigger)
                }
            }
            val btnEdit = TextView(ctx).apply {
                text = "✎ ترمیم"
                setTextColor(ContextCompat.getColor(ctx, R.color.accent_cyan))
                setPadding(0, 8, 28, 8)
                setOnClickListener { showEditorDialog(existing = cmd) }
            }
            val btnDel = TextView(ctx).apply {
                text = "🗑 حذف"
                setTextColor(ContextCompat.getColor(ctx, R.color.accent_rose))
                setPadding(0, 8, 12, 8)
                setOnClickListener {
                    store.delete(cmd.id)
                    renderCommands()
                }
            }
            btnRow.addView(btnTest)
            btnRow.addView(btnEdit)
            btnRow.addView(btnDel)
            card.addView(btnRow)
            listContainer.addView(card)
        }
    }

    private fun showEditorDialog(existing: CustomCommand?) {
        val ctx = requireContext()
        val scroll = ScrollView(ctx)
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 24, 44, 16)
        }
        scroll.addView(layout)

        val etName = EditText(ctx).apply {
            hint = "فنکشن کا نام (مثلاً: دفتر موڈ)"
            setText(existing?.name.orEmpty())
        }
        val etTriggers = EditText(ctx).apply {
            hint = "کمانڈ کے الفاظ (کوما سے الگ کریں، کسی بھی زبان میں)"
            setText(existing?.triggers?.joinToString(", ").orEmpty())
        }
        val spinnerType = Spinner(ctx).apply {
            val types = CustomActionType.values()
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, types.map { it.labelUr })
            val idx = existing?.let { types.indexOf(it.actionType) } ?: 0
            setSelection(idx.coerceAtLeast(0))
        }
        val etTarget = EditText(ctx).apply {
            hint = "ٹارگٹ (ایپ کا نام / نمبر / URL / Webhook)"
            setText(existing?.target.orEmpty())
        }
        val etExtra = EditText(ctx).apply {
            hint = "اضافی متن (SMS کے لیے پیغام - اختیاری)"
            setText(existing?.extra.orEmpty())
        }
        val etRoutine = EditText(ctx).apply {
            hint = "روٹین مراحل (ہر لائن میں ایک کمانڈ، صرف روٹین کے لیے)"
            minLines = 3
            setText(existing?.routineSteps?.joinToString("\n").orEmpty())
        }
        val etReply = EditText(ctx).apply {
            hint = "جوابی جملہ (اسسٹنٹ کیا بولے گا)"
            setText(existing?.replyText.orEmpty())
        }

        layout.addView(etName)
        layout.addView(etTriggers)
        layout.addView(spinnerType)
        layout.addView(etTarget)
        layout.addView(etExtra)
        layout.addView(etRoutine)
        layout.addView(etReply)

        AlertDialog.Builder(ctx)
            .setTitle(if (existing == null) "نیا فنکشن شامل کریں" else "فنکشن میں ترمیم")
            .setView(scroll)
            .setPositiveButton("محفوظ کریں") { _, _ ->
                val name = etName.text.toString().trim().ifEmpty { "نیا فنکشن" }
                val triggers = etTriggers.text.toString().split(",", "،")
                    .map { it.trim() }.filter { it.isNotEmpty() }
                if (triggers.isEmpty()) {
                    Toast.makeText(ctx, "کم از کم ایک بولنے والا لفظ لکھیں", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val selectedType = CustomActionType.values()[spinnerType.selectedItemPosition]
                val steps = etRoutine.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
                val cmd = CustomCommand(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    name = name,
                    triggers = triggers,
                    actionType = selectedType,
                    target = etTarget.text.toString().trim(),
                    extra = etExtra.text.toString().trim(),
                    replyText = etReply.text.toString().trim(),
                    routineSteps = steps,
                    enabled = true
                )
                if (existing == null) {
                    MeriAwaazApp.instance.customCommandStore.add(cmd)
                } else {
                    MeriAwaazApp.instance.customCommandStore.update(cmd)
                }
                renderCommands()
                Toast.makeText(ctx, "فنکشن محفوظ ہو گیا!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("منسوخ", null)
            .show()
    }

    private fun exportCommands() {
        val json = MeriAwaazApp.instance.customCommandStore.exportJson()
        val cb = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText("MeriAwaaz Commands", json))
        Toast.makeText(requireContext(), "تمام فنکشنز کا JSON کلپ بورڈ پر کاپی ہو گیا!", Toast.LENGTH_LONG).show()
    }

    private fun showImportDialog() {
        val ctx = requireContext()
        val et = EditText(ctx).apply {
            hint = "یہاں JSON پیسٹ کریں..."
            minLines = 6
        }
        AlertDialog.Builder(ctx)
            .setTitle("نئے فنکشنز امپورٹ کریں (JSON)")
            .setView(et)
            .setPositiveButton("امپورٹ") { _, _ ->
                val count = MeriAwaazApp.instance.customCommandStore.importJson(et.text.toString())
                renderCommands()
                Toast.makeText(ctx, "$count نئے فنکشنز شامل ہو گئے!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("منسوخ", null)
            .show()
    }
}
