package com.jarvis.assistant.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.cursor.CursorConfig
import com.jarvis.assistant.cursor.CursorSoundCategory
import com.jarvis.assistant.cursor.CursorSoundEngine
import com.jarvis.assistant.cursor.CursorSoundEvent
import com.jarvis.assistant.cursor.CursorSoundStyle
import com.jarvis.assistant.cursor.CursorStore
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch
import java.util.Locale

/**
 * Dedicated Cursor Sound Preview & Management screen (v0.6.1 + Part B).
 * Lists all 20 cursor sound events, 4 sound categories + 3 synth styles, saved sound profiles,
 * per-event sound slot assignment (01/02/03), separate mute toggle, master & per-event
 * volume sliders, preview button, and SAF custom sound import / reset.
 */
class CursorSoundPreviewActivity : AppCompatActivity() {

    private lateinit var store: CursorStore
    private lateinit var soundEngine: CursorSoundEngine
    private lateinit var working: CursorConfig
    private lateinit var listContainer: LinearLayout
    private var pendingUpload: CursorSoundEvent? = null

    private val audioPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val ev = pendingUpload ?: return@registerForActivityResult
        pendingUpload = null
        if (uri == null) return@registerForActivityResult
        if (soundEngine.importCustomSound(ev, uri)) {
            Toast.makeText(this, "Custom audio saved for ${ev.label}", Toast.LENGTH_SHORT).show()
            soundEngine.play(ev, working, forcePreview = true)
            renderEvents()
        } else {
            Toast.makeText(this, "Could not load audio file", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = CursorStore(this)
        soundEngine = CursorSoundEngine(this)
        working = store.load()

        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(36))
        }
        scroll.addView(root)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "Cursor Sound Preview"
            typeface = display
            textSize = 21f
            setTextColor(color(R.color.text))
        })
        titleCol.addView(TextView(this).apply {
            text = "${CursorSoundEvent.entries.size} events × ${CursorSoundCategory.entries.size} categories × 3 sound slots"
            textSize = 12f
            setTextColor(color(R.color.text_dim))
        })
        header.addView(titleCol)
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        // Controls Card
        val ctrlCard = card().apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) } }
        val ctrl = body(ctrlCard)
        ctrl.addView(MaterialSwitch(this).apply {
            text = "Mute cursor sounds (keeps visuals active)"
            isChecked = working.soundMuted
            minimumHeight = dp(48)
            setTextColor(color(R.color.text))
            setOnCheckedChangeListener { _, checked ->
                working = working.copy(soundMuted = checked)
                if (checked) soundEngine.stopAll()
                store.save(working)
            }
        })

        ctrl.addView(TextView(this).apply {
            text = "SOUND CATEGORY"
            typeface = display
            textSize = 11f
            letterSpacing = 0.1f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(8), 0, dp(4))
        })
        val catGroup = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
        }
        CursorSoundCategory.entries.forEach { cat ->
            catGroup.addView(Chip(this).apply {
                text = cat.label
                isCheckable = true
                isChecked = working.soundCategory == cat
                setOnClickListener {
                    working = working.copy(soundCategory = cat, soundStyle = cat.synthStyle)
                    store.save(working)
                    soundEngine.play(CursorSoundEvent.CLICK, working, forcePreview = true, styleOverride = cat.synthStyle)
                }
            })
        }
        ctrl.addView(catGroup)

        val styleLabel = TextView(this).apply {
            text = "SYNTH PALETTE"
            typeface = display
            textSize = 11f
            letterSpacing = 0.1f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(8), 0, dp(4))
        }
        ctrl.addView(styleLabel)
        val styleGroup = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
        }
        CursorSoundStyle.entries.forEach { st ->
            styleGroup.addView(Chip(this).apply {
                text = st.label
                isCheckable = true
                isChecked = working.soundStyle == st
                setOnClickListener {
                    working = working.copy(soundStyle = st)
                    store.save(working)
                    soundEngine.play(CursorSoundEvent.CLICK, working, forcePreview = true, styleOverride = st)
                }
            })
        }
        ctrl.addView(styleGroup)

        ctrl.addView(TextView(this).apply {
            text = "SOUND PROFILES"
            typeface = display
            textSize = 11f
            letterSpacing = 0.1f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(8), 0, dp(4))
        })
        val profGroup = ChipGroup(this).apply { isSingleSelection = true }
        store.soundProfiles().forEach { prof ->
            profGroup.addView(Chip(this).apply {
                text = prof.name
                isCheckable = true
                isChecked = working.activeSoundProfileName == prof.name
                setOnClickListener {
                    working = working.copy(
                        soundMasterVolume = prof.masterVolume,
                        soundVolumes = prof.volumes,
                        soundStyle = prof.style,
                        soundCategory = prof.category,
                        soundAssignments = prof.assignments,
                        activeSoundProfileName = prof.name,
                    )
                    store.save(working)
                    soundEngine.play(CursorSoundEvent.TASK_COMPLETE, working, forcePreview = true, profileOverride = prof)
                    renderEvents()
                }
            })
        }
        ctrl.addView(profGroup)

        val volHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        val volText = TextView(this).apply {
            text = String.format(Locale.US, "%.0f%%", working.soundMasterVolume * 100f)
            typeface = mono
            textSize = 11.5f
            setTextColor(color(R.color.accent_silver))
        }
        volHead.addView(TextView(this).apply {
            text = "Master Volume"
            textSize = 12.5f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        volHead.addView(volText)
        ctrl.addView(volHead)
        ctrl.addView(SeekBar(this).apply {
            max = 100
            progress = (working.soundMasterVolume * 100f).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    volText.text = "$p%"
                    if (fromUser) {
                        working = working.copy(soundMasterVolume = p / 100f)
                        store.save(working)
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        })
        root.addView(ctrlCard)

        root.addView(TextView(this).apply {
            text = "ALL 20 SOUND EVENTS & PER-ACTION SLOTS"
            typeface = display
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(2), dp(16), dp(2), dp(6))
        })

        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listContainer)
        renderEvents()

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    private fun renderEvents() {
        listContainer.removeAllViews()
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        val variants = CursorSoundEvent.ASSIGNMENT_VARIANTS
        CursorSoundEvent.entries.forEach { ev ->
            val hasCustom = soundEngine.hasCustomSound(ev)
            val currentSlot = working.soundAssignments[ev.id] ?: variants.first()
            val c = card().apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) } }
            val b = body(c)

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val labelCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            labelCol.addView(TextView(this).apply {
                text = ev.label + if (hasCustom) " (Custom)" else ""
                textSize = 13.5f
                setTextColor(color(R.color.text))
            })
            labelCol.addView(TextView(this).apply {
                text = "${ev.id} · p${ev.priority} · ${ev.durationMs}ms · $currentSlot"
                typeface = mono
                textSize = 10f
                setTextColor(color(R.color.text_dim))
            })
            topRow.addView(labelCol)
            topRow.addView(outlinedBtn(currentSlot.take(2)) {
                val nextIdx = (variants.indexOf(currentSlot) + 1) % variants.size
                val nextSlot = variants[nextIdx]
                val updated = working.soundAssignments.toMutableMap().apply { put(ev.id, nextSlot) }
                working = working.copy(soundAssignments = updated)
                store.save(working)
                soundEngine.play(ev, working, forcePreview = true)
                renderEvents()
            }.apply {
                contentDescription = "Cycle sound slot for ${ev.label}"
                layoutParams = LinearLayout.LayoutParams(dp(50), dp(48)).apply { marginEnd = dp(4) }
                setPadding(0, 0, 0, 0)
            })
            topRow.addView(tonalBtn("Play") {
                soundEngine.play(ev, working, forcePreview = true)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(60), dp(48)).apply { marginEnd = dp(4) }
                setPadding(0, 0, 0, 0)
            })
            topRow.addView(outlinedBtn(if (hasCustom) "Reset" else "Import") {
                if (hasCustom) {
                    soundEngine.clearCustomSound(ev)
                    renderEvents()
                } else {
                    pendingUpload = ev
                    audioPicker.launch(arrayOf("audio/*"))
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(70), dp(48))
                setPadding(0, 0, 0, 0)
            })
            b.addView(topRow)

            b.addView(SeekBar(this).apply {
                max = 100
                progress = ((working.soundVolumes[ev.id] ?: 0.75f) * 100f).toInt().coerceIn(0, 100)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                        if (fromUser) {
                            val updated = working.soundVolumes.toMutableMap().apply { put(ev.id, p / 100f) }
                            working = working.copy(soundVolumes = updated)
                            store.save(working)
                        }
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                    override fun onStopTrackingTouch(sb: SeekBar?) = Unit
                })
            })
            listContainer.addView(c)
        }
    }

    override fun onDestroy() {
        soundEngine.release()
        super.onDestroy()
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
    }

    private fun body(c: MaterialCardView) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        c.addView(this)
    }

    private fun tonalBtn(label: String, onClick: () -> Unit) = MaterialButton(this).apply {
        text = label
        minimumHeight = dp(48)
        setBackgroundColor(color(R.color.surface_high))
        setTextColor(color(R.color.text))
        cornerRadius = dp(12)
        textSize = 11.5f
        setOnClickListener { onClick() }
    }

    private fun outlinedBtn(label: String, onClick: () -> Unit) = MaterialButton(
        this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle,
    ).apply {
        text = label
        minimumHeight = dp(48)
        setTextColor(color(R.color.text))
        strokeColor = ColorStateList.valueOf(color(R.color.stroke))
        cornerRadius = dp(12)
        textSize = 11.5f
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
