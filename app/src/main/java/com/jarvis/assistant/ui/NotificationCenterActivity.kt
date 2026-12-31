package com.jarvis.assistant.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.jarvis.assistant.R
import com.jarvis.assistant.notifications.NotificationLog
import java.text.DateFormat
import java.util.Date

/**
 * In-app Jarvis Notification Center displaying completed/failed tasks, automation events,
 * provider issues, background service changes, and permission warnings.
 */
class NotificationCenterActivity : AppCompatActivity() {
    private lateinit var listContainer: LinearLayout
    private lateinit var emptyView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)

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
            text = getString(R.string.notif_center_title)
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = "Clear"
            setTextColor(color(R.color.accent_silver))
            setOnClickListener {
                NotificationLog.clear(this@NotificationCenterActivity)
                render()
            }
        })
        root.addView(topBar)

        emptyView = TextView(this).apply {
            text = "No notifications yet. Task results, provider alerts, and automation updates will appear here."
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(color(R.color.text_dim))
            setPadding(dp(16), dp(40), dp(16), dp(24))
            visibility = View.GONE
        }
        root.addView(emptyView)

        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listContainer)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onResume() {
        super.onResume()
        render()
        NotificationLog.markAllRead(this)
    }

    private fun render() {
        val items = NotificationLog.all(this)
        listContainer.removeAllViews()
        emptyView.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        val dateFmt = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)

        items.forEach { item ->
            val card = MaterialCardView(this).apply {
                setCardBackgroundColor(color(R.color.surface))
                strokeColor = color(if (item.read) R.color.stroke else R.color.accent_silver)
                strokeWidth = dp(1)
                radius = dp(14).toFloat()
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
            }
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }
            body.addView(TextView(this).apply {
                text = "${item.category.label.uppercase()} · ${dateFmt.format(Date(item.timestamp))}"
                typeface = mono
                textSize = 10f
                setTextColor(color(R.color.accent_silver))
            })
            body.addView(TextView(this).apply {
                text = item.title
                typeface = display
                textSize = 14f
                setTextColor(color(R.color.text))
                setPadding(0, dp(3), 0, 0)
            })
            if (item.detail.isNotBlank()) {
                body.addView(TextView(this).apply {
                    text = item.detail
                    textSize = 12f
                    setTextColor(color(R.color.text_dim))
                    setPadding(0, dp(2), 0, 0)
                })
            }
            card.addView(body)
            listContainer.addView(card)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
