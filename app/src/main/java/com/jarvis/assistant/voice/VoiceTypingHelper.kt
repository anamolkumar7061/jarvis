package com.jarvis.assistant.voice

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.speech.RecognizerIntent
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.ContextCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.persona.ReplyLanguage
import com.google.android.material.button.MaterialButton

/**
 * Shared real Voice Typing helper (v0.6.0).
 * Uses Android's official [RecognizerIntent.ACTION_RECOGNIZE_SPEECH] so dictation works in
 * Hindi (`hi-IN`) and English without silently activating the microphone in the background.
 * Transcribed text is inserted into the target [EditText] for review & editing before submit.
 */
object VoiceTypingHelper {

    fun buildIntent(context: Context, prompt: String = "Speak in Hindi or English…"): Intent {
        val lang = Settings(context).speechLanguage
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, ReplyLanguage.recognizerTag(lang))
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
        }
    }

    fun extractBestText(resultCode: Int, data: Intent?): String? {
        if (resultCode != Activity.RESULT_OK || data == null) return null
        val matches = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        return matches?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun launch(context: Context, launcher: ActivityResultLauncher<Intent>, prompt: String = "Speak in Hindi or English…") {
        runCatching { launcher.launch(buildIntent(context, prompt)) }
            .onFailure {
                Toast.makeText(
                    context,
                    "No speech-typing service found on this device.",
                    Toast.LENGTH_SHORT,
                ).show()
            }
    }

    /** Wraps an [EditText] and a 48dp accessible Microphone icon button side by side. */
    fun wrapWithMic(
        context: Context,
        input: EditText,
        onMicTap: () -> Unit,
    ): LinearLayout {
        val density = context.resources.displayMetrics.density
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val inputLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(input, inputLp)
        row.addView(MaterialButton(context, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_mic)
            iconTint = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.accent_silver))
            contentDescription = context.getString(R.string.voice_typing_desc)
            minimumWidth = (48 * density).toInt()
            minimumHeight = (48 * density).toInt()
            setOnClickListener { onMicTap() }
            layoutParams = LinearLayout.LayoutParams((48 * density).toInt(), (48 * density).toInt())
        })
        return row
    }

    /** Appends [spoken] cleanly into [target] so the user can edit before submitting. */
    fun insertDictation(target: EditText, spoken: String) {
        val current = target.text?.toString().orEmpty()
        val combined = if (current.isBlank()) spoken else "$current $spoken"
        target.setText(combined)
        target.setSelection(combined.length)
        target.visibility = View.VISIBLE
        target.requestFocus()
    }
}
