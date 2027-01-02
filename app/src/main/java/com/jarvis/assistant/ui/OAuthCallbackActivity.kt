package com.jarvis.assistant.ui

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.connectors.OAuthPkceManager
import java.util.concurrent.Executors

/**
 * Captures `com.jarvis.assistant://oauth2redirect` browser callbacks and exchanges the
 * OAuth 2.0 PKCE authorization code for encrypted tokens.
 */
class OAuthCallbackActivity : AppCompatActivity() {
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ConnectorUiHelpers.c(this@OAuthCallbackActivity, R.color.bg))
            val p = ConnectorUiHelpers.dp(this@OAuthCallbackActivity, 24)
            setPadding(p, p, p, p)
        }
        root.addView(ProgressBar(this))
        val status = TextView(this).apply {
            text = "Completing OAuth 2.0 sign-in…"
            setTextColor(ConnectorUiHelpers.c(this@OAuthCallbackActivity, R.color.text))
            textSize = 15f
            setPadding(0, ConnectorUiHelpers.dp(this@OAuthCallbackActivity, 14), 0, 0)
        }
        root.addView(status)
        setContentView(root)
        root.padForSystemBars()

        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(callbackIntent: Intent?) {
        val uri = callbackIntent?.data
        if (uri == null) {
            Toast.makeText(this, "No OAuth callback data received.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        io.execute {
            val isOpenRouter = uri.getQueryParameter("provider") == "openrouter" ||
                com.jarvis.assistant.connectors.OpenRouterAuthManager.hasPendingSession(this) &&
                uri.getQueryParameter("state").isNullOrBlank()

            if (isOpenRouter) {
                val orResult = com.jarvis.assistant.connectors.OpenRouterAuthManager.handleCallbackOrCode(this, uri.toString())
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    orResult.onSuccess { profile ->
                        Toast.makeText(this, "Signed in to ${profile.name}!", Toast.LENGTH_LONG).show()
                        startActivity(
                            Intent(this, MainActivity::class.java)
                                .putExtra("shortcut", "hub")
                                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        )
                    }.onFailure { err ->
                        Toast.makeText(this, err.message ?: "OpenRouter sign-in failed.", Toast.LENGTH_LONG).show()
                    }
                    finish()
                }
                return@execute
            }

            val result = OAuthPkceManager.handleRedirectUri(this, uri)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { acct ->
                    Toast.makeText(this, "Connected ${acct.connectorId} (${acct.label})", Toast.LENGTH_LONG).show()
                    startActivity(
                        Intent(this, ConnectorDetailActivity::class.java)
                            .putExtra(ConnectorDetailActivity.EXTRA_CONNECTOR_ID, acct.connectorId)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    )
                }.onFailure { err ->
                    Toast.makeText(this, err.message ?: "OAuth sign-in failed.", Toast.LENGTH_LONG).show()
                }
                finish()
            }
        }
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }
}
