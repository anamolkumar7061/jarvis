package com.jarvis.assistant.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.connectors.ConnectorTier
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

internal object ConnectorUiHelpers {

    fun displayFont(ctx: Context): Typeface? = ResourcesCompat.getFont(ctx, R.font.space_grotesk)
    fun monoFont(ctx: Context): Typeface? = ResourcesCompat.getFont(ctx, R.font.jetbrains_mono)

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()
    fun c(ctx: Context, id: Int): Int = ContextCompat.getColor(ctx, id)

    fun card(ctx: Context, bottomMarginDp: Int = 10): MaterialCardView = MaterialCardView(ctx).apply {
        setCardBackgroundColor(c(ctx, R.color.surface))
        strokeColor = c(ctx, R.color.stroke)
        strokeWidth = dp(ctx, 1)
        radius = dp(ctx, 16).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(ctx, bottomMarginDp) }
    }

    fun cardBody(ctx: Context, card: MaterialCardView, padV: Int = 14): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(ctx, 14), dp(ctx, padV), dp(ctx, 14), dp(ctx, padV))
        card.addView(this)
    }

    fun sectionLabel(ctx: Context, text: String): TextView = TextView(ctx).apply {
        this.text = text.uppercase()
        typeface = displayFont(ctx)
        textSize = 11f
        letterSpacing = 0.1f
        setTextColor(c(ctx, R.color.text_dim))
        setPadding(dp(ctx, 2), dp(ctx, 10), dp(ctx, 2), dp(ctx, 6))
    }

    fun inputField(ctx: Context, hint: String, initial: String = "", minLines: Int = 1): EditText = EditText(ctx).apply {
        this.hint = hint
        setText(initial)
        this.minLines = minLines
        setTextColor(c(ctx, R.color.text))
        setHintTextColor(c(ctx, R.color.text_dim))
        textSize = 13f
        minimumHeight = dp(ctx, 48)
    }

    fun primaryBtn(ctx: Context, label: String, onClick: () -> Unit): MaterialButton = MaterialButton(ctx).apply {
        text = label
        isAllCaps = false
        minimumHeight = dp(ctx, 48)
        setBackgroundColor(c(ctx, R.color.accent))
        setTextColor(c(ctx, R.color.on_accent))
        cornerRadius = dp(ctx, 12)
        textSize = 12f
        setOnClickListener { onClick() }
    }

    fun outlinedBtn(ctx: Context, label: String, onClick: () -> Unit): MaterialButton = MaterialButton(
        ctx,
        null,
        com.google.android.material.R.attr.materialButtonOutlinedStyle,
    ).apply {
        text = label
        isAllCaps = false
        minimumHeight = dp(ctx, 48)
        setTextColor(c(ctx, R.color.text))
        strokeColor = ColorStateList.valueOf(c(ctx, R.color.stroke))
        cornerRadius = dp(ctx, 12)
        textSize = 12f
        setOnClickListener { onClick() }
    }

    fun monogramBadge(ctx: Context, monogram: String, sizeDp: Int = 40): TextView = TextView(ctx).apply {
        text = monogram.take(2).uppercase()
        typeface = monoFont(ctx)
        textSize = 13f
        gravity = Gravity.CENTER
        setTextColor(c(ctx, R.color.text))
        setBackgroundResource(R.drawable.bg_icon_circle)
        layoutParams = LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp)).apply {
            marginEnd = dp(ctx, 12)
        }
    }

    fun pill(ctx: Context, label: String, textColorRes: Int): TextView = TextView(ctx).apply {
        text = label
        typeface = monoFont(ctx)
        textSize = 10f
        setTextColor(c(ctx, textColorRes))
        setBackgroundResource(R.drawable.bg_pill)
        setPadding(dp(ctx, 8), dp(ctx, 4), dp(ctx, 8), dp(ctx, 4))
    }

    fun tierColorRes(tier: ConnectorTier): Int = when (tier) {
        ConnectorTier.LIVE -> R.color.ok
        ConnectorTier.OAUTH_SETUP -> R.color.accent_silver
        ConnectorTier.PLANNED -> R.color.text_dim
    }

    fun divider(ctx: Context): View = View(ctx).apply {
        setBackgroundColor(c(ctx, R.color.stroke))
        layoutParams = LinearLayout.LayoutParams(-1, 1).apply {
            topMargin = dp(ctx, 8)
            bottomMargin = dp(ctx, 8)
        }
    }
}
