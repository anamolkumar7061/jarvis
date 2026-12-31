package com.jarvis.assistant.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.IconCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.jarvis.assistant.R
import com.jarvis.assistant.memory.MemoryStore
import java.util.concurrent.Executors

/**
 * Installed Application Manager respecting Android 11+ package visibility (<queries>).
 * Lets users search apps, launch them, pin shortcuts, and teach custom voice aliases.
 */
class AppManagerActivity : AppCompatActivity() {
    data class AppEntry(val label: String, val pkg: String, val hasSendIntent: Boolean)

    private lateinit var listContainer: LinearLayout
    private lateinit var countLabel: TextView
    private var allApps: List<AppEntry> = emptyList()
    private var query = ""
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(28))
        }
        scroll.addView(root)

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_back)
            iconTint = ColorStateList.valueOf(color(R.color.text))
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        })
        topBar.addView(TextView(this).apply {
            text = getString(R.string.app_manager_title)
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        root.addView(topBar)

        root.addView(EditText(this).apply {
            hint = "Search installed apps…"
            setSingleLine()
            setBackgroundResource(R.drawable.bg_command)
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            textSize = 14f
            setPadding(dp(16), dp(12), dp(16), dp(12))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString().orEmpty()
                    render()
                }
            })
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        countLabel = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(4), 0, dp(4), dp(10))
            text = "Loading visible apps…"
        }
        root.addView(countLabel)

        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listContainer)

        setContentView(scroll)
        scroll.padForSystemBars()
        loadApps()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun loadApps() {
        io.execute {
            val pm = packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_DEFAULT_ONLY)
            val sendPackages = runCatching {
                val sendIntent = Intent(Intent.ACTION_SEND).setType("text/plain")
                pm.queryIntentActivities(sendIntent, 0).map { it.activityInfo.packageName }.toSet()
            }.getOrDefault(emptySet())

            val apps = resolved
                .map { ri ->
                    val pkg = ri.activityInfo.packageName
                    val label = ri.loadLabel(pm).toString()
                    AppEntry(label, pkg, pkg in sendPackages)
                }
                .distinctBy { it.pkg }
                .sortedBy { it.label.lowercase() }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                allApps = apps
                render()
            }
        }
    }

    private fun render() {
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) allApps else allApps.filter {
            it.label.lowercase().contains(q) || it.pkg.lowercase().contains(q)
        }
        countLabel.text = "${filtered.size} visible launchable apps"
        listContainer.removeAllViews()
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        filtered.take(80).forEach { app ->
            val card = MaterialCardView(this).apply {
                setCardBackgroundColor(color(R.color.surface))
                strokeColor = color(R.color.stroke)
                strokeWidth = dp(1)
                radius = dp(14).toFloat()
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(12), dp(8), dp(12))
            }
            val info = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            info.addView(TextView(this).apply {
                text = app.label
                typeface = display
                textSize = 14f
                setTextColor(color(R.color.text))
            })
            val caps = if (app.hasSendIntent) "Launch · Share text" else "Launch"
            info.addView(TextView(this).apply {
                text = "${app.pkg}\n$caps"
                typeface = mono
                textSize = 10f
                setTextColor(color(R.color.text_dim))
            })
            row.addView(info)

            row.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = "Open"
                isAllCaps = false
                setOnClickListener {
                    packageManager.getLaunchIntentForPackage(app.pkg)?.let { startActivity(it) }
                        ?: Toast.makeText(context, "Unable to open ${app.label}", Toast.LENGTH_SHORT).show()
                }
            })
            row.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                setIconResource(R.drawable.ic_add)
                iconTint = ColorStateList.valueOf(color(R.color.accent_silver))
                contentDescription = "Configure ${app.label}"
                setOnClickListener { showAppActions(app) }
            })
            card.addView(row)
            listContainer.addView(card)
        }
    }

    private fun showAppActions(app: AppEntry) {
        val options = arrayOf("Teach custom voice alias", "Pin launcher shortcut", "Open app")
        MaterialAlertDialogBuilder(this)
            .setTitle(app.label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> teachAlias(app)
                    1 -> pinShortcut(app)
                    2 -> packageManager.getLaunchIntentForPackage(app.pkg)?.let { startActivity(it) }
                }
            }
            .show()
    }

    private fun teachAlias(app: AppEntry) {
        val input = EditText(this).apply { hint = "e.g. my chats, work mail" }
        MaterialAlertDialogBuilder(this)
            .setTitle("Voice alias for ${app.label}")
            .setMessage("Say this phrase to open ${app.label}.")
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                val phrase = input.text.toString().trim()
                if (phrase.isNotEmpty()) {
                    io.execute {
                        MemoryStore.get(this).addAlias(phrase, app.pkg, app.label)
                        runOnUiThread {
                            Toast.makeText(this, "Saved: \"$phrase\" opens ${app.label}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun pinShortcut(app: AppEntry) {
        val launch = packageManager.getLaunchIntentForPackage(app.pkg) ?: return
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            Toast.makeText(this, "Pinned shortcuts are not supported by your launcher.", Toast.LENGTH_SHORT).show()
            return
        }
        val info = ShortcutInfoCompat.Builder(this, "app_${app.pkg}")
            .setShortLabel(app.label.take(12))
            .setIcon(IconCompat.createWithResource(this, R.drawable.ic_bolt))
            .setIntent(launch.setAction(Intent.ACTION_VIEW))
            .build()
        ShortcutManagerCompat.requestPinShortcut(this, info, null)
        Toast.makeText(this, "Shortcut requested for ${app.label}", Toast.LENGTH_SHORT).show()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
