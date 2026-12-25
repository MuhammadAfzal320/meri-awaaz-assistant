package com.meriawaaz.assistant.ui.fragments

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.meriawaaz.assistant.MeriAwaazApp
import com.meriawaaz.assistant.R
import com.meriawaaz.assistant.ui.MainActivity

class CommandsFragment : Fragment() {

    private lateinit var container: LinearLayout

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_commands, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        container = view.findViewById(R.id.ll_commands_container)
        val search = view.findViewById<EditText>(R.id.et_search_commands)
        renderList("")

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderList(s?.toString()?.trim().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun renderList(query: String) {
        container.removeAllViews()
        val ctx = requireContext()
        val all = MeriAwaazApp.instance.commandRegistry.getAllExamples()
        val filtered = if (query.isBlank()) all else all.filter {
            it.titleUr.contains(query, true) ||
                it.titleEn.contains(query, true) ||
                it.sampleUr.contains(query, true) ||
                it.sampleEn.contains(query, true) ||
                it.category.titleUr.contains(query, true)
        }

        val grouped = filtered.groupBy { it.category }
        for ((category, items) in grouped) {
            val header = TextView(ctx).apply {
                text = "${category.emoji} ${category.titleUr}"
                setTextColor(ContextCompat.getColor(ctx, R.color.accent_cyan))
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(4, 24, 4, 10)
            }
            container.addView(header)

            for (item in items) {
                val card = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundResource(R.drawable.bg_card)
                    setPadding(36, 28, 36, 28)
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    lp.bottomMargin = 16
                    layoutParams = lp
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        // Extract first clean sample to test
                        val sampleToRun = item.sampleUr.substringBefore("/").trim()
                        (activity as? MainActivity)?.navigateToHomeAndRun(sampleToRun)
                    }
                }

                val title = TextView(ctx).apply {
                    text = "${item.titleUr}  •  ${item.titleEn}"
                    setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                    textSize = 14f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                }
                val sample = TextView(ctx).apply {
                    text = "مثال: \"${item.sampleUr}\"  |  \"${item.sampleEn}\""
                    setTextColor(ContextCompat.getColor(ctx, R.color.accent_emerald))
                    textSize = 12.5f
                    setPadding(0, 8, 0, 0)
                }
                card.addView(title)
                card.addView(sample)

                if (item.permissionNote.isNotBlank()) {
                    val perm = TextView(ctx).apply {
                        text = "اجازت: ${item.permissionNote}"
                        setTextColor(ContextCompat.getColor(ctx, R.color.text_muted))
                        textSize = 11f
                        setPadding(0, 6, 0, 0)
                    }
                    card.addView(perm)
                }
                container.addView(card)
            }
        }
    }
}
