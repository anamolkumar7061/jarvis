package com.jarvis.assistant.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.databinding.FragmentModelsBinding
import com.jarvis.assistant.databinding.ItemModelBinding

class ModelsFragment : Fragment() {

    private var _ui: FragmentModelsBinding? = null
    private val ui get() = _ui!!
    private lateinit var settings: Settings

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _ui = FragmentModelsBinding.inflate(inflater, container, false)
        settings = Settings(requireContext())
        ui.addButton.setOnClickListener { startActivity(Intent(requireContext(), ModelEditActivity::class.java)) }
        ui.fallbackSwitch.isChecked = settings.fallbackEnabled
        ui.fallbackSwitch.setOnCheckedChangeListener { _, v -> settings.fallbackEnabled = v }
        val rootLayout = ui.list.parent as? android.widget.LinearLayout
        if (rootLayout != null) {
            val ctx = requireContext()
            val dp = { v: Int -> (v * resources.displayMetrics.density).toInt() }
            val hubRow = android.widget.LinearLayout(ctx).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = dp(8)
                    bottomMargin = dp(10)
                }
            }
            val hubBtn = com.google.android.material.button.MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = getString(R.string.model_hub_title)
                isAllCaps = false
                textSize = 12f
                layoutParams = android.widget.LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) }
                setOnClickListener { startActivity(Intent(ctx, OnlineModelHubActivity::class.java)) }
            }
            val runtimeBtn = com.google.android.material.button.MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = "Agent Runtime"
                isAllCaps = false
                textSize = 12f
                layoutParams = android.widget.LinearLayout.LayoutParams(0, -2, 1f)
                setOnClickListener { startActivity(Intent(ctx, RuntimeManagerActivity::class.java)) }
            }
            hubRow.addView(hubBtn)
            hubRow.addView(runtimeBtn)
            val idx = rootLayout.indexOfChild(ui.list).coerceAtLeast(0)
            rootLayout.addView(hubRow, idx)
        }
        return ui.root
    }

    override fun onResume() {
        super.onResume()
        if (_ui != null) render()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _ui = null
    }

    private fun render() {
        val ctx = requireContext()
        val models = settings.modelsInOrder()
        val primaryId = settings.primaryId
        ui.list.removeAllViews()
        ui.empty.visibility = if (models.isEmpty()) View.VISIBLE else View.GONE
        models.forEachIndexed { index, profile ->
            val row = ItemModelBinding.inflate(layoutInflater, ui.list, true)
            val isPrimary = profile.id == primaryId
            row.name.text = profile.name
            row.badge.text = profile.name.firstOrNull()?.uppercase() ?: "?"
            row.detail.text = "${profile.preset.label} · ${profile.model}"
            row.primaryTag.visibility = View.VISIBLE
            if (isPrimary) {
                row.primaryTag.text = getString(R.string.primary)
                row.primaryTag.setTextColor(ctx.color(R.color.on_accent))
                row.primaryTag.backgroundTintList = android.content.res.ColorStateList.valueOf(ctx.color(R.color.accent))
            } else {
                row.primaryTag.text = getString(R.string.backup_badge, index)
                row.primaryTag.setTextColor(ctx.color(R.color.accent_silver))
                row.primaryTag.backgroundTintList = android.content.res.ColorStateList.valueOf(ctx.color(R.color.surface_high))
            }

            val diag = settings.modelTest(profile.id)
            if (diag != null) {
                row.metrics.visibility = View.VISIBLE
                if (diag.error.isNotBlank()) {
                    row.metrics.text = "Last test failed · ${diag.error.take(80)}"
                    row.metrics.setTextColor(ctx.color(R.color.danger))
                } else {
                    val tools = getString(if (diag.supportsTools) R.string.tools_ok else R.string.tools_chat_only)
                    val latency = if (diag.latencyMs > 0) "${diag.latencyMs} ms · " else ""
                    row.metrics.text = "$latency$tools"
                    row.metrics.setTextColor(ctx.color(if (diag.supportsTools) R.color.ok else R.color.accent_silver))
                }
            } else {
                row.metrics.visibility = View.GONE
            }

            row.star.setIconResource(if (isPrimary) R.drawable.ic_star else R.drawable.ic_star_outline)
            row.star.contentDescription = getString(if (isPrimary) R.string.primary_model else R.string.make_primary)
            row.card.strokeColor = ctx.color(if (isPrimary) R.color.accent else R.color.stroke)
            row.star.setOnClickListener {
                settings.primaryId = profile.id
                render()
            }
            row.card.setOnClickListener {
                startActivity(Intent(ctx, ModelEditActivity::class.java).putExtra(ModelEditActivity.EXTRA_ID, profile.id))
            }
        }
        ui.addButton.text = getString(if (models.isEmpty()) R.string.add_first_model else R.string.add_another_model)
    }
}
