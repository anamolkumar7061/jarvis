package com.jarvis.assistant.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import com.jarvis.assistant.R
import com.jarvis.assistant.orb.OrbConfig
import com.jarvis.assistant.profiles.AiProfile
import com.jarvis.assistant.profiles.AiProfileStore
import com.jarvis.assistant.profiles.BuiltInLogo
import com.jarvis.assistant.profiles.LogoType

/**
 * Renders an [AiProfile]'s customizable circular logo/avatar (built-in icon or private uploaded image,
 * custom background color, custom icon tint, and size scale).
 */
object AvatarRenderer {

    fun iconResFor(logo: BuiltInLogo): Int = when (logo) {
        BuiltInLogo.JARVIS -> R.drawable.jarvis_brand_mark
        BuiltInLogo.ORB -> R.drawable.ic_wave
        BuiltInLogo.SPARK -> R.drawable.ic_star_outline
        BuiltInLogo.BOLT -> R.drawable.ic_bolt
        BuiltInLogo.WAVE -> R.drawable.ic_voice
        BuiltInLogo.SHIELD -> R.drawable.ic_shield
        BuiltInLogo.NEURAL -> R.drawable.ic_memory
        BuiltInLogo.MEMORY -> R.drawable.ic_history
        BuiltInLogo.DEVICE -> R.drawable.ic_battery
    }

    fun buildAvatarView(context: Context, profile: AiProfile, store: AiProfileStore, sizeDp: Int): View {
        val density = context.resources.displayMetrics.density
        val px = (sizeDp * density).toInt()
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(OrbConfig.safeParseColor(profile.logoBgHex, 0xFF111111.toInt()))
            setStroke((1 * density).toInt().coerceAtLeast(1), OrbConfig.safeParseColor(profile.logoIconHex, 0xFFE4E4E7.toInt()) and 0x44FFFFFF)
        }
        val frame = FrameLayout(context).apply {
            layoutParams = FrameLayout.LayoutParams(px, px)
            background = bg
            clipToOutline = true
        }
        bindAvatar(context, frame, profile, store, sizeDp)
        return frame
    }

    fun bindAvatar(context: Context, frame: FrameLayout, profile: AiProfile, store: AiProfileStore, sizeDp: Int) {
        val density = context.resources.displayMetrics.density
        frame.removeAllViews()
        val bgColor = OrbConfig.safeParseColor(profile.logoBgHex, 0xFF111111.toInt())
        val fgColor = OrbConfig.safeParseColor(profile.logoIconHex, 0xFFE4E4E7.toInt())
        frame.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(bgColor)
            setStroke((1 * density).toInt().coerceAtLeast(1), (fgColor and 0x00FFFFFF) or 0x44000000)
        }

        val scale = profile.logoSizeScale.coerceIn(0.55f, 1.0f)
        val innerPx = (sizeDp * density * scale).toInt().coerceAtLeast(12)

        val customFile = if (profile.logoType == LogoType.IMAGE) store.avatarFile(profile.logoImagePath) else null
        val bitmap = customFile?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
        if (bitmap != null) {
            val img = ImageView(context).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = profile.name
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER,
                )
            }
            frame.addView(img)
        } else if (profile.logoIcon == BuiltInLogo.JARVIS) {
            val crest = ImageView(context).apply {
                setImageResource(R.drawable.jarvis_brand_mark)
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = profile.name
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER,
                )
            }
            frame.addView(crest)
        } else {
            val icon = ImageView(context).apply {
                setImageResource(iconResFor(profile.logoIcon))
                imageTintList = ColorStateList.valueOf(fgColor)
                contentDescription = profile.name
                layoutParams = FrameLayout.LayoutParams(innerPx, innerPx, Gravity.CENTER)
            }
            frame.addView(icon)
        }
    }
}
