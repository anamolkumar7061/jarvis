package com.jarvis.assistant.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.connectors.AuthType
import com.jarvis.assistant.connectors.ConnectorAccount
import com.jarvis.assistant.connectors.ConnectorAccountStore
import com.jarvis.assistant.connectors.ConnectorAction
import com.jarvis.assistant.connectors.ConnectorCatalog
import com.jarvis.assistant.connectors.ConnectorExecutor
import com.jarvis.assistant.connectors.ConnectorManifest
import com.jarvis.assistant.connectors.ConnectorScope
import com.jarvis.assistant.connectors.ConnectorSecurity
import com.jarvis.assistant.connectors.ConnectorTier
import com.jarvis.assistant.connectors.OAuthPkceManager
import com.jarvis.assistant.security.CredentialCipher
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors

/**
 * Detailed inspector for any connector: status, capabilities, multi-account management,
 * OAuth PKCE / credential setup, scope permissions, rate limits, live connection test,
 * interactive action runner, and secret-free SDK export.
 */
class ConnectorDetailActivity : AppCompatActivity() {

    private lateinit var catalog: ConnectorCatalog
    private lateinit var store: ConnectorAccountStore
    private lateinit var executor: ConnectorExecutor
    private lateinit var manifest: ConnectorManifest
    private lateinit var contentBox: LinearLayout
    private lateinit var outputView: TextView
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        catalog = ConnectorCatalog(this)
        store = ConnectorAccountStore(this)
        executor = ConnectorExecutor(this)

        val cid = intent.getStringExtra(EXTRA_CONNECTOR_ID).orEmpty()
        val found = catalog.findById(cid)
        if (found == null) {
            Toast.makeText(this, "Connector not found.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        manifest = found

        val scroll = ScrollView(this).apply {
            setBackgroundColor(ConnectorUiHelpers.c(this@ConnectorDetailActivity, R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = ConnectorUiHelpers.dp(this@ConnectorDetailActivity, 20)
            setPadding(p, ConnectorUiHelpers.dp(this@ConnectorDetailActivity, 16), p, ConnectorUiHelpers.dp(this@ConnectorDetailActivity, 28))
        }
        scroll.addView(root)

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_back)
            iconTint = ColorStateList.valueOf(ConnectorUiHelpers.c(context, R.color.text))
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        })
        topBar.addView(TextView(this).apply {
            text = manifest.name
            typeface = ConnectorUiHelpers.displayFont(context)
            textSize = 21f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginStart = ConnectorUiHelpers.dp(context, 4)
            }
        })
        val favBtn = MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            val refreshFavIcon = {
                val fav = manifest.id in store.favoriteIds()
                setIconResource(if (fav) R.drawable.ic_star else R.drawable.ic_star_outline)
                contentDescription = if (fav) "Remove from favorites" else "Add to favorites"
                iconTint = ColorStateList.valueOf(
                    ConnectorUiHelpers.c(context, if (fav) R.color.accent else R.color.accent_silver),
                )
            }
            refreshFavIcon()
            setOnClickListener {
                store.toggleFavorite(manifest.id)
                refreshFavIcon()
            }
        }
        topBar.addView(favBtn)
        root.addView(topBar)

        contentBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(contentBox)

        setContentView(scroll)
        scroll.padForSystemBars()
        render()
    }

    override fun onResume() {
        super.onResume()
        if (::manifest.isInitialized) {
            manifest = catalog.findById(manifest.id) ?: manifest
            render()
        }
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun render() {
        contentBox.removeAllViews()
        val accts = store.accountsFor(manifest.id)
        val active = store.activeAccount(manifest.id)

        // Overview Card
        val infoCard = ConnectorUiHelpers.card(this)
        val ib = ConnectorUiHelpers.cardBody(this, infoCard)
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(ConnectorUiHelpers.monogramBadge(this, manifest.monogram, 44))
        val metaCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        metaCol.addView(TextView(this).apply {
            text = "${manifest.category.code} · ${manifest.category.label} · v${manifest.version}"
            textSize = 12f
            setTextColor(ConnectorUiHelpers.c(context, R.color.accent_silver))
        })
        metaCol.addView(TextView(this).apply {
            text = "Auth: ${manifest.authType.label}" + if (manifest.baseUrl.isNotBlank()) " · ${manifest.baseUrl}" else ""
            typeface = ConnectorUiHelpers.monoFont(context)
            textSize = 10f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
        })
        titleRow.addView(metaCol)
        titleRow.addView(ConnectorUiHelpers.pill(this, manifest.tier.label, ConnectorUiHelpers.tierColorRes(manifest.tier)))
        ib.addView(titleRow)

        ib.addView(TextView(this).apply {
            text = manifest.description
            textSize = 13f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text))
            setPadding(0, ConnectorUiHelpers.dp(context, 10), 0, 0)
        })
        if (manifest.setupNotes.isNotBlank()) {
            ib.addView(TextView(this).apply {
                text = "Setup note: ${manifest.setupNotes}"
                textSize = 12f
                setTextColor(ConnectorUiHelpers.c(context, R.color.accent_silver))
                setPadding(0, ConnectorUiHelpers.dp(context, 6), 0, 0)
            })
        }
        if (manifest.limitationNote.isNotBlank()) {
            ib.addView(TextView(this).apply {
                text = "Platform policy / note: ${manifest.limitationNote}"
                textSize = 12f
                setTextColor(ConnectorUiHelpers.c(context, R.color.danger))
                setPadding(0, ConnectorUiHelpers.dp(context, 6), 0, 0)
            })
        }
        store.rateLimitFor(manifest.id)?.let { rl ->
            ib.addView(TextView(this).apply {
                text = "Rate limit: ${rl.remaining ?: "?"}/${rl.limit ?: "?"} remaining"
                typeface = ConnectorUiHelpers.monoFont(context)
                textSize = 11f
                setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
                setPadding(0, ConnectorUiHelpers.dp(context, 6), 0, 0)
            })
        }
        contentBox.addView(infoCard)

        // Multi-account & Connection Section
        contentBox.addView(ConnectorUiHelpers.sectionLabel(this, "Accounts & Connection"))
        if (manifest.tier == ConnectorTier.PLANNED) {
            val plannedCard = ConnectorUiHelpers.card(this)
            ConnectorUiHelpers.cardBody(this, plannedCard).addView(TextView(this).apply {
                text = "This integration is marked Planned because the provider restricts or lacks an official public Android REST API. Check Custom Connector Builder if you operate a personal bridge."
                textSize = 12f
                setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            })
            contentBox.addView(plannedCard)
        } else {
            val acctBtnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, ConnectorUiHelpers.dp(this@ConnectorDetailActivity, 10))
            }
            if (manifest.authType != AuthType.NONE) {
                acctBtnRow.addView(ConnectorUiHelpers.primaryBtn(this, if (accts.isEmpty()) "Connect Account" else "Add Account") {
                    showConnectDialog(null)
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
                        .apply { marginEnd = ConnectorUiHelpers.dp(context, 6) }
                })
            }
            acctBtnRow.addView(ConnectorUiHelpers.outlinedBtn(this, "Test Connection") {
                runTestConnection(active)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
            })
            contentBox.addView(acctBtnRow)

            if (accts.isEmpty()) {
                val emptyCard = ConnectorUiHelpers.card(this)
                ConnectorUiHelpers.cardBody(this, emptyCard).addView(TextView(this).apply {
                    text = if (manifest.authType == AuthType.NONE) {
                        "Public API — ready to use without credentials. Tap Test Connection or run an action below."
                    } else {
                        "No accounts connected yet. Tap Connect Account to store encrypted credentials."
                    }
                    textSize = 12f
                    setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
                })
                contentBox.addView(emptyCard)
            } else {
                accts.forEach { acct ->
                    contentBox.addView(buildAccountCard(acct))
                }
            }
        }

        // Permissions Card for Active Account
        if (active != null) {
            contentBox.addView(ConnectorUiHelpers.sectionLabel(this, "Permissions (${active.label})"))
            val permCard = ConnectorUiHelpers.card(this)
            val pb = ConnectorUiHelpers.cardBody(this, permCard)
            pb.addView(TextView(this).apply {
                text = "Minimum-privilege scopes granted to Jarvis on this account. Destructive/Write/Messaging actions always ask confirmation."
                textSize = 12f
                setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            })
            ConnectorScope.entries.forEach { scope ->
                val cb = CheckBox(this).apply {
                    text = scope.label + if (scope.requiresConfirmationByDefault) " (requires confirmation)" else ""
                    isChecked = scope in active.grantedScopes || scope == ConnectorScope.READ_ONLY
                    isEnabled = scope != ConnectorScope.READ_ONLY
                    setTextColor(ConnectorUiHelpers.c(context, R.color.text))
                    minimumHeight = ConnectorUiHelpers.dp(context, 48)
                    setOnCheckedChangeListener { _, checked ->
                        val currentScopes = store.accountsFor(manifest.id)
                            .firstOrNull { it.id == active.id }
                            ?.grantedScopes
                            ?: active.grantedScopes
                        val next = currentScopes.toMutableSet()
                        if (checked) next.add(scope) else next.remove(scope)
                        store.updateScopes(active.id, next)
                    }
                }
                pb.addView(cb)
            }
            contentBox.addView(permCard)
        }

        // Supported Actions
        contentBox.addView(ConnectorUiHelpers.sectionLabel(this, "Supported Actions (${manifest.actions.size})"))
        if (manifest.actions.isEmpty()) {
            val noAct = ConnectorUiHelpers.card(this)
            ConnectorUiHelpers.cardBody(this, noAct).addView(TextView(this).apply {
                text = "No pre-configured actions. You can edit or import actions via Custom Connector Builder."
                textSize = 12f
                setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            })
            contentBox.addView(noAct)
        } else {
            manifest.actions.forEach { action ->
                contentBox.addView(buildActionCard(action, active))
            }
        }

        // Live Output Card
        contentBox.addView(ConnectorUiHelpers.sectionLabel(this, "Response & Health Output"))
        val outCard = ConnectorUiHelpers.card(this)
        val ob = ConnectorUiHelpers.cardBody(this, outCard)
        outputView = TextView(this).apply {
            text = "Run Test Connection or any action above to inspect live API output."
            typeface = ConnectorUiHelpers.monoFont(context)
            textSize = 11f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text))
            setTextIsSelectable(true)
        }
        ob.addView(outputView)
        contentBox.addView(outCard)

        // SDK Export / Custom Delete
        val footerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, ConnectorUiHelpers.dp(this@ConnectorDetailActivity, 6), 0, 0)
        }
        footerRow.addView(ConnectorUiHelpers.outlinedBtn(this, "Copy SDK JSON") {
            val json = store.exportManifestJson(manifest)
            val cm = getSystemService(ClipboardManager::class.java)
            cm.setPrimaryClip(ClipData.newPlainText(manifest.name, json))
            Toast.makeText(this, "Copied secret-free manifest JSON.", Toast.LENGTH_SHORT).show()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
        })
        if (manifest.isCustom) {
            footerRow.addView(ConnectorUiHelpers.outlinedBtn(this, "Delete Custom") {
                AlertDialog.Builder(this)
                    .setTitle("Delete ${manifest.name}?")
                    .setMessage("Removes this custom connector and its saved accounts.")
                    .setPositiveButton(R.string.delete) { _, _ ->
                        store.deleteCustomConnector(manifest.id)
                        finish()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
                    .apply { marginStart = ConnectorUiHelpers.dp(context, 8) }
            })
        }
        contentBox.addView(footerRow)
    }

    private fun buildAccountCard(acct: ConnectorAccount) = ConnectorUiHelpers.card(this).apply {
        val b = ConnectorUiHelpers.cardBody(this@ConnectorDetailActivity, this)
        val top = LinearLayout(this@ConnectorDetailActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this@ConnectorDetailActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        titleCol.addView(TextView(this@ConnectorDetailActivity).apply {
            text = acct.label + if (acct.isActive) " (Active)" else ""
            typeface = ConnectorUiHelpers.displayFont(context)
            textSize = 15f
            setTextColor(ConnectorUiHelpers.c(context, if (acct.isActive) R.color.ok else R.color.text))
        })
        val syncTime = if (acct.lastSyncAtMs > 0L) {
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(acct.lastSyncAtMs))
        } else "Never"
        titleCol.addView(TextView(this@ConnectorDetailActivity).apply {
            text = "Key: ${CredentialCipher.mask(acct.primarySecret)} · ${acct.lastStatus} · $syncTime"
            typeface = ConnectorUiHelpers.monoFont(context)
            textSize = 10f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
        })
        if (acct.lastError.isNotBlank()) {
            titleCol.addView(TextView(this@ConnectorDetailActivity).apply {
                text = acct.lastError
                textSize = 11f
                setTextColor(ConnectorUiHelpers.c(context, R.color.danger))
            })
        }
        top.addView(titleCol)
        top.addView(MaterialSwitch(this@ConnectorDetailActivity).apply {
            isChecked = acct.enabled
            minimumHeight = ConnectorUiHelpers.dp(context, 48)
            contentDescription = "Enable account ${acct.label}"
            setOnCheckedChangeListener { _, checked -> store.setAccountEnabled(acct.id, checked) }
        })
        b.addView(top)

        val row = LinearLayout(this@ConnectorDetailActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, ConnectorUiHelpers.dp(this@ConnectorDetailActivity, 8), 0, 0)
        }
        if (!acct.isActive && manifest.supportsMultiAccount) {
            row.addView(ConnectorUiHelpers.outlinedBtn(this@ConnectorDetailActivity, "Set Active") {
                store.setActiveAccount(manifest.id, acct.id)
                render()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
                    .apply { marginEnd = ConnectorUiHelpers.dp(context, 4) }
            })
        }
        row.addView(ConnectorUiHelpers.outlinedBtn(this@ConnectorDetailActivity, "Reconnect") {
            showConnectDialog(acct)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
                .apply { marginEnd = ConnectorUiHelpers.dp(context, 4) }
        })
        row.addView(ConnectorUiHelpers.outlinedBtn(this@ConnectorDetailActivity, "Rename") {
            val input = EditText(this@ConnectorDetailActivity).apply { setText(acct.label) }
            AlertDialog.Builder(this@ConnectorDetailActivity)
                .setTitle("Rename Account")
                .setView(input)
                .setPositiveButton(R.string.save) { _, _ ->
                    store.renameAccount(acct.id, input.text.toString())
                    render()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
                .apply { marginEnd = ConnectorUiHelpers.dp(context, 4) }
        })
        row.addView(ConnectorUiHelpers.outlinedBtn(this@ConnectorDetailActivity, "Remove") {
            store.disconnectAccount(acct.id)
            render()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
        })
        b.addView(row)
    }

    private fun buildActionCard(action: ConnectorAction, active: ConnectorAccount?) = ConnectorUiHelpers.card(this).apply {
        val b = ConnectorUiHelpers.cardBody(this@ConnectorDetailActivity, this)
        val top = LinearLayout(this@ConnectorDetailActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val col = LinearLayout(this@ConnectorDetailActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        col.addView(TextView(this@ConnectorDetailActivity).apply {
            text = "${action.name}  [${action.method.name}]"
            typeface = ConnectorUiHelpers.displayFont(context)
            textSize = 14f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text))
        })
        col.addView(TextView(this@ConnectorDetailActivity).apply {
            text = "${action.description}\nScope: ${action.scope.label}" +
                if (ConnectorSecurity.requiresConfirmation(manifest, action)) " · Requires confirmation" else ""
            textSize = 11f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
        })
        top.addView(col)
        top.addView(ConnectorUiHelpers.outlinedBtn(this@ConnectorDetailActivity, "Run") {
            promptAndRunAction(action, active)
        })
        b.addView(top)
    }

    private fun showConnectDialog(existing: ConnectorAccount?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = ConnectorUiHelpers.dp(this@ConnectorDetailActivity, 20)
            setPadding(p, ConnectorUiHelpers.dp(this@ConnectorDetailActivity, 10), p, ConnectorUiHelpers.dp(this@ConnectorDetailActivity, 4))
        }
        val labelIn = ConnectorUiHelpers.inputField(this, "Account nickname (e.g. Work, Personal)", existing?.label ?: "Default")
        val baseIn = ConnectorUiHelpers.inputField(this, "Base URL override (optional)", existing?.baseUrlOverride ?: "")
        val secretIn = ConnectorUiHelpers.inputField(
            this,
            when (manifest.authType) {
                AuthType.BASIC_AUTH -> "Username / Key ID"
                AuthType.OAUTH2_PKCE -> "OAuth 2.0 Client ID (PKCE)"
                AuthType.BOT_TOKEN -> "Bot Token"
                AuthType.WEBHOOK_SECRET -> "Webhook Secret (optional)"
                else -> "API Key / Bearer Token"
            },
            if (manifest.authType == AuthType.OAUTH2_PKCE) existing?.oauthClientId.orEmpty() else existing?.primarySecret.orEmpty(),
        )
        val secondaryIn = ConnectorUiHelpers.inputField(
            this,
            if (manifest.authType == AuthType.BASIC_AUTH) "Password / Secret" else "Manual Access Token fallback (optional)",
            existing?.secondarySecret.orEmpty(),
        )
        box.addView(labelIn)
        box.addView(secretIn)
        if (manifest.authType == AuthType.BASIC_AUTH || manifest.authType == AuthType.OAUTH2_PKCE || manifest.id == "trello" || manifest.id == "ifttt") {
            box.addView(secondaryIn)
        }
        box.addView(baseIn)

        val dlg = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Connect ${manifest.name}" else "Reconnect ${existing.label}")
            .setView(box)
            .setPositiveButton(if (manifest.authType == AuthType.OAUTH2_PKCE) "Save Token / Auth" else getString(R.string.save)) { _, _ ->
                val lbl = labelIn.text.toString().trim().ifBlank { "Default" }
                val sec1 = secretIn.text.toString().trim()
                val sec2 = secondaryIn.text.toString().trim()
                val base = baseIn.text.toString().trim()
                if (base.isNotEmpty()) {
                    val check = ConnectorSecurity.validateUrl(base, allowLocalNetwork = manifest.allowLocalNetwork, resolveDns = false)
                    if (!check.allowed) {
                        Toast.makeText(this, check.reason, Toast.LENGTH_LONG).show()
                        return@setPositiveButton
                    }
                }
                val acct = (existing ?: ConnectorAccount(connectorId = manifest.id, label = lbl, grantedScopes = manifest.scopes.toSet()))
                    .copy(
                        label = lbl,
                        primarySecret = if (manifest.authType == AuthType.OAUTH2_PKCE) {
                            sec2.ifBlank { existing?.primarySecret.orEmpty() }
                        } else sec1,
                        secondarySecret = sec2,
                        oauthClientId = if (manifest.authType == AuthType.OAUTH2_PKCE) sec1 else existing?.oauthClientId.orEmpty(),
                        baseUrlOverride = base,
                        lastStatus = "Configured",
                    )
                store.saveAccount(acct, makeActive = true)
                render()
            }
            .setNegativeButton(R.string.cancel, null)

        if (manifest.authType == AuthType.OAUTH2_PKCE && manifest.oauthConfig != null) {
            dlg.setNeutralButton("Browser PKCE Login") { _, _ ->
                val clientId = secretIn.text.toString().trim()
                val lbl = labelIn.text.toString().trim().ifBlank { "Default" }
                OAuthPkceManager.buildAuthorizationIntent(this, manifest, clientId, lbl)
                    .onSuccess { intent ->
                        runCatching { startActivity(intent) }
                            .onFailure { Toast.makeText(this, "No browser app found to open OAuth.", Toast.LENGTH_LONG).show() }
                    }
                    .onFailure { e ->
                        Toast.makeText(this, e.message ?: "OAuth setup incomplete.", Toast.LENGTH_LONG).show()
                    }
            }
        }
        dlg.show()
    }

    private fun promptAndRunAction(action: ConnectorAction, account: ConnectorAccount?) {
        if (action.params.isEmpty()) {
            confirmThenExecute(action, account, emptyMap())
            return
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = ConnectorUiHelpers.dp(this@ConnectorDetailActivity, 20)
            setPadding(p, ConnectorUiHelpers.dp(this@ConnectorDetailActivity, 10), p, ConnectorUiHelpers.dp(this@ConnectorDetailActivity, 4))
        }
        val inputs = action.params.map { param ->
            val edit = ConnectorUiHelpers.inputField(
                this,
                param.label + if (param.required) " *" else "",
                param.defaultValue,
            )
            box.addView(edit)
            param.name to edit
        }
        AlertDialog.Builder(this)
            .setTitle(action.name)
            .setView(box)
            .setPositiveButton("Execute") { _, _ ->
                val map = inputs.associate { (k, v) -> k to v.text.toString() }
                confirmThenExecute(action, account, map)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmThenExecute(action: ConnectorAction, account: ConnectorAccount?, params: Map<String, String>) {
        if (ConnectorSecurity.requiresConfirmation(manifest, action)) {
            AlertDialog.Builder(this)
                .setTitle("Confirm ${action.scope.label} Action")
                .setMessage("Allow ${manifest.name} to execute '${action.name}'?")
                .setPositiveButton("Confirm & Run") { _, _ -> executeAsync(action, account, params) }
                .setNegativeButton(R.string.cancel, null)
                .show()
        } else {
            executeAsync(action, account, params)
        }
    }

    private fun executeAsync(action: ConnectorAction, account: ConnectorAccount?, params: Map<String, String>) {
        outputView.text = "Executing ${action.name} on ${manifest.name}…"
        io.execute {
            val res = executor.execute(manifest, action, account, params)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                render()
                outputView.text = if (res.success) {
                    "✓ HTTP ${res.httpCode}\n\n${res.summary}"
                } else {
                    "✕ Failed (${res.httpCode})\n${res.summary}"
                }
            }
        }
    }

    private fun runTestConnection(account: ConnectorAccount?) {
        outputView.text = "Testing ${manifest.name} connection…"
        io.execute {
            val res = executor.testConnection(manifest, account)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                render()
                outputView.text = if (res.success) {
                    "✓ Connection healthy (HTTP ${res.httpCode})\n\n${res.summary.take(700)}"
                } else {
                    "✕ Connection failed (${res.httpCode})\n${res.summary}"
                }
            }
        }
    }

    companion object {
        const val EXTRA_CONNECTOR_ID = "connector_id"
    }
}
