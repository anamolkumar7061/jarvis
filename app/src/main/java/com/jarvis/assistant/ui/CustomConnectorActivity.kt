package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.connectors.AuthType
import com.jarvis.assistant.connectors.BodyType
import com.jarvis.assistant.connectors.ConnectorAccount
import com.jarvis.assistant.connectors.ConnectorAccountStore
import com.jarvis.assistant.connectors.ConnectorAction
import com.jarvis.assistant.connectors.ConnectorCategory
import com.jarvis.assistant.connectors.ConnectorExecutor
import com.jarvis.assistant.connectors.ConnectorManifest
import com.jarvis.assistant.connectors.ConnectorParam
import com.jarvis.assistant.connectors.ConnectorScope
import com.jarvis.assistant.connectors.ConnectorSecurity
import com.jarvis.assistant.connectors.ConnectorTier
import com.jarvis.assistant.connectors.HttpMethod
import com.jarvis.assistant.connectors.OpenApiImporter
import com.google.android.material.button.MaterialButton
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Custom Connector Builder:
 * - Guided REST / GraphQL / Webhook form with headers, query/body templates, response extraction, and live test
 * - OpenAPI 3.x / Swagger JSON importer (paste or Android SAF document picker)
 * - Secret-free Connector SDK JSON import
 */
class CustomConnectorActivity : AppCompatActivity() {

    private lateinit var store: ConnectorAccountStore
    private lateinit var executor: ConnectorExecutor
    private val io = Executors.newSingleThreadExecutor()

    private lateinit var nameIn: android.widget.EditText
    private lateinit var descIn: android.widget.EditText
    private lateinit var baseUrlIn: android.widget.EditText
    private lateinit var catSpinner: Spinner
    private lateinit var authSpinner: Spinner
    private lateinit var authHeaderIn: android.widget.EditText
    private lateinit var authPrefixIn: android.widget.EditText
    private lateinit var credIn: android.widget.EditText
    private lateinit var localNetCheck: CheckBox

    private lateinit var actionNameIn: android.widget.EditText
    private lateinit var methodSpinner: Spinner
    private lateinit var pathIn: android.widget.EditText
    private lateinit var queryKeyIn: android.widget.EditText
    private lateinit var queryValIn: android.widget.EditText
    private lateinit var bodyIn: android.widget.EditText
    private lateinit var respPathIn: android.widget.EditText
    private lateinit var testOutput: TextView

    private val openApiPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val raw = runCatching {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
        }.getOrDefault("")
        importOpenApiOrSdk(raw)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = ConnectorAccountStore(this)
        executor = ConnectorExecutor(this)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(ConnectorUiHelpers.c(this@CustomConnectorActivity, R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = ConnectorUiHelpers.dp(this@CustomConnectorActivity, 20)
            setPadding(p, ConnectorUiHelpers.dp(this@CustomConnectorActivity, 16), p, ConnectorUiHelpers.dp(this@CustomConnectorActivity, 28))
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
            text = "Custom Connector Builder"
            typeface = ConnectorUiHelpers.displayFont(context)
            textSize = 20f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginStart = ConnectorUiHelpers.dp(context, 4)
            }
        })
        root.addView(topBar)

        root.addView(TextView(this).apply {
            text = "Build custom REST, GraphQL, or Webhook integrations, or import OpenAPI 3.x / Jarvis SDK JSON manifests."
            textSize = 12f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            setPadding(0, ConnectorUiHelpers.dp(context, 4), 0, ConnectorUiHelpers.dp(context, 10))
        })

        // Import Buttons Row
        val importRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, ConnectorUiHelpers.dp(this@CustomConnectorActivity, 10))
        }
        importRow.addView(ConnectorUiHelpers.outlinedBtn(this, "Pick OpenAPI / JSON") {
            openApiPicker.launch(arrayOf("application/json", "text/plain"))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
                .apply { marginEnd = ConnectorUiHelpers.dp(context, 6) }
        })
        importRow.addView(ConnectorUiHelpers.outlinedBtn(this, "Paste OpenAPI / SDK") {
            showPasteImportDialog()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
        })
        root.addView(importRow)

        // General Config Card
        val infoCard = ConnectorUiHelpers.card(this)
        val ib = ConnectorUiHelpers.cardBody(this, infoCard)
        ib.addView(ConnectorUiHelpers.sectionLabel(this, "1. Service & Authentication"))
        nameIn = ConnectorUiHelpers.inputField(this, "Connector Name (e.g. Internal CRM)")
        descIn = ConnectorUiHelpers.inputField(this, "Description (what this connector does)")
        baseUrlIn = ConnectorUiHelpers.inputField(this, "Base URL (https://api.example.com)")

        catSpinner = Spinner(this).apply {
            minimumHeight = ConnectorUiHelpers.dp(context, 48)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, ConnectorCategory.entries.map { "${it.code}: ${it.label}" })
            setSelection(ConnectorCategory.CUSTOM_DEVELOPER.ordinal)
        }
        authSpinner = Spinner(this).apply {
            minimumHeight = ConnectorUiHelpers.dp(context, 48)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, AuthType.entries.map { it.label })
            setSelection(AuthType.BEARER_TOKEN.ordinal)
        }
        authHeaderIn = ConnectorUiHelpers.inputField(this, "Auth Header Name (default: Authorization)", "Authorization")
        authPrefixIn = ConnectorUiHelpers.inputField(this, "Auth Prefix (default: Bearer )", "Bearer ")
        authSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            private val defaultHeaders = setOf("", "Authorization", "X-API-Key", "X-Webhook-Secret")
            private val defaultPrefixes = setOf("", "Bearer ", "Bot ")
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val curHeader = authHeaderIn.text.toString()
                val curPrefix = authPrefixIn.text.toString()
                val (newHeader, newPrefix) = when (AuthType.entries[position]) {
                    AuthType.API_KEY -> "X-API-Key" to ""
                    AuthType.BEARER_TOKEN, AuthType.OAUTH2_PKCE -> "Authorization" to "Bearer "
                    AuthType.WEBHOOK_SECRET -> "X-Webhook-Secret" to ""
                    AuthType.NONE -> "" to ""
                    AuthType.BOT_TOKEN -> "Authorization" to "Bot "
                    AuthType.BASIC_AUTH -> "Authorization" to ""
                    AuthType.CUSTOM_HEADER -> "X-API-Key" to ""
                }
                if (curHeader in defaultHeaders) authHeaderIn.setText(newHeader)
                if (curPrefix in defaultPrefixes) authPrefixIn.setText(newPrefix)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        credIn = ConnectorUiHelpers.inputField(this, "Test Credential / Token (stored encrypted)")
        localNetCheck = CheckBox(this).apply {
            text = "Allow Local Network / Loopback URL (opt-in LAN service)"
            setTextColor(ConnectorUiHelpers.c(context, R.color.text))
            minimumHeight = ConnectorUiHelpers.dp(context, 48)
        }
        ib.addView(nameIn); ib.addView(descIn); ib.addView(baseUrlIn)
        ib.addView(catSpinner); ib.addView(authSpinner)
        ib.addView(authHeaderIn); ib.addView(authPrefixIn); ib.addView(credIn); ib.addView(localNetCheck)
        root.addView(infoCard)

        // Action Card
        val actCard = ConnectorUiHelpers.card(this)
        val ab = ConnectorUiHelpers.cardBody(this, actCard)
        ab.addView(ConnectorUiHelpers.sectionLabel(this, "2. Primary Endpoint & Mapping"))
        actionNameIn = ConnectorUiHelpers.inputField(this, "Action Name (e.g. Fetch Items)", "Run Endpoint")
        methodSpinner = Spinner(this).apply {
            minimumHeight = ConnectorUiHelpers.dp(context, 48)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, HttpMethod.entries.map { it.name })
        }
        pathIn = ConnectorUiHelpers.inputField(this, "Endpoint Path (e.g. /v1/items or /graphql)", "/")
        queryKeyIn = ConnectorUiHelpers.inputField(this, "Optional Query Param Key (e.g. q)")
        queryValIn = ConnectorUiHelpers.inputField(this, "Optional Query Param Value / {{param}}")
        bodyIn = ConnectorUiHelpers.inputField(this, "JSON / GraphQL Body Template (for POST/PUT/PATCH)", "", minLines = 2)
        respPathIn = ConnectorUiHelpers.inputField(this, "Response JSON Dot-Path (e.g. data.items)")
        ab.addView(actionNameIn); ab.addView(methodSpinner); ab.addView(pathIn)
        ab.addView(queryKeyIn); ab.addView(queryValIn); ab.addView(bodyIn); ab.addView(respPathIn)
        root.addView(actCard)

        // Save & Test Actions
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, ConnectorUiHelpers.dp(this@CustomConnectorActivity, 10))
        }
        btnRow.addView(ConnectorUiHelpers.outlinedBtn(this, "Test Request") { testDraft() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
                .apply { marginEnd = ConnectorUiHelpers.dp(context, 6) }
        })
        btnRow.addView(ConnectorUiHelpers.primaryBtn(this, "Save Connector") { saveDraft() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
        })
        root.addView(btnRow)

        val outCard = ConnectorUiHelpers.card(this)
        val ob = ConnectorUiHelpers.cardBody(this, outCard)
        testOutput = TextView(this).apply {
            text = "Configure your endpoint above and tap Test Request to verify."
            typeface = ConnectorUiHelpers.monoFont(context)
            textSize = 11f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text))
            setTextIsSelectable(true)
        }
        ob.addView(testOutput)
        root.addView(outCard)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun buildDraftManifest(): Result<ConnectorManifest> = runCatching {
        val name = nameIn.text.toString().trim()
        require(name.isNotBlank()) { "Enter a connector name." }
        val baseUrl = baseUrlIn.text.toString().trim()
        val allowLan = localNetCheck.isChecked
        val check = ConnectorSecurity.validateUrl(baseUrl, allowLocalNetwork = allowLan, resolveDns = false)
        require(check.allowed) { check.reason }

        val method = HttpMethod.entries[methodSpinner.selectedItemPosition]
        val bodyStr = bodyIn.text.toString().trim()
        val qk = queryKeyIn.text.toString().trim()
        val qv = queryValIn.text.toString().trim()
        val queryMap = if (qk.isNotEmpty() && qv.isNotEmpty()) mapOf(qk to qv) else emptyMap()
        val bodyType = when {
            method == HttpMethod.GET || bodyStr.isEmpty() -> BodyType.NONE
            bodyStr.contains("\"query\"") -> BodyType.GRAPHQL
            else -> BodyType.JSON
        }
        val paramNames = Regex("\\{\\{([a-zA-Z0-9_.-]+)\\}\\}")
            .findAll("${pathIn.text} $qv $bodyStr")
            .map { it.groupValues[1] }
            .filter { it != "token" && it != "secondarySecret" }
            .distinct()
            .map { ConnectorParam(it, it, required = true) }
            .toList()

        val scope = if (method == HttpMethod.GET) ConnectorScope.READ_ONLY else ConnectorScope.WRITE
        val action = ConnectorAction(
            id = "custom_action_1",
            name = actionNameIn.text.toString().trim().ifBlank { "Run Endpoint" },
            description = "${method.name} ${pathIn.text}",
            method = method,
            pathTemplate = pathIn.text.toString().trim().ifBlank { "/" },
            queryParams = queryMap,
            bodyType = bodyType,
            bodyTemplate = bodyStr,
            responsePath = respPathIn.text.toString().trim(),
            scope = scope,
            sensitive = scope.requiresConfirmationByDefault,
            params = paramNames,
        )

        ConnectorManifest(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = name,
            category = ConnectorCategory.entries[catSpinner.selectedItemPosition],
            tier = ConnectorTier.LIVE,
            description = descIn.text.toString().trim().ifBlank { "Custom user connector for $baseUrl" },
            authType = AuthType.entries[authSpinner.selectedItemPosition],
            baseUrl = baseUrl,
            authHeaderName = authHeaderIn.text.toString().trim().ifBlank { "Authorization" },
            authPrefix = authPrefixIn.text.toString(),
            scopes = listOf(ConnectorScope.READ_ONLY, scope).distinct(),
            actions = listOf(action),
            allowLocalNetwork = allowLan,
            isCustom = true,
            recentlyAdded = true,
        )
    }

    private fun testDraft() {
        val manifest = buildDraftManifest().getOrElse { e ->
            testOutput.text = "Validation error: ${e.message}"
            return
        }
        val secret = credIn.text.toString().trim()
        val tempAccount = if (manifest.authType == AuthType.NONE) null else ConnectorAccount(
            connectorId = manifest.id,
            label = "Test",
            primarySecret = secret,
            grantedScopes = manifest.scopes.toSet(),
        )
        testOutput.text = "Testing ${manifest.baseUrl}…"
        io.execute {
            val res = executor.execute(manifest, manifest.actions.first(), tempAccount)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                testOutput.text = if (res.success) {
                    "✓ HTTP ${res.httpCode}\n\n${res.summary}"
                } else {
                    "✕ HTTP ${res.httpCode}\n${res.summary}"
                }
            }
        }
    }

    private fun saveDraft() {
        val manifest = buildDraftManifest().getOrElse { e ->
            Toast.makeText(this, e.message ?: "Invalid configuration", Toast.LENGTH_LONG).show()
            return
        }
        val saved = store.saveCustomConnector(manifest)
        val secret = credIn.text.toString().trim()
        if (saved.authType != AuthType.NONE && secret.isNotEmpty()) {
            store.saveAccount(
                ConnectorAccount(
                    connectorId = saved.id,
                    label = "Default",
                    primarySecret = secret,
                    grantedScopes = saved.scopes.toSet(),
                    lastStatus = "Configured",
                ),
            )
        }
        Toast.makeText(this, "Saved ${saved.name}", Toast.LENGTH_SHORT).show()
        startActivity(
            Intent(this, ConnectorDetailActivity::class.java)
                .putExtra(ConnectorDetailActivity.EXTRA_CONNECTOR_ID, saved.id),
        )
        finish()
    }

    private fun showPasteImportDialog() {
        val input = ConnectorUiHelpers.inputField(this, "Paste OpenAPI 3.x JSON or Jarvis Connector JSON", "", minLines = 5)
        AlertDialog.Builder(this)
            .setTitle("Import OpenAPI / Connector JSON")
            .setView(input)
            .setPositiveButton("Import") { _, _ -> importOpenApiOrSdk(input.text.toString()) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun importOpenApiOrSdk(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            Toast.makeText(this, "No JSON content provided.", Toast.LENGTH_SHORT).show()
            return
        }
        val allowLan = localNetCheck.isChecked
        val isOpenApiSpec = runCatching {
            val obj = JSONObject(trimmed)
            obj.has("openapi") || obj.has("swagger") || (obj.has("paths") && obj.has("info"))
        }.getOrDefault(false)
        val result = if (isOpenApiSpec) {
            OpenApiImporter.parse(trimmed, allowLocalNetwork = allowLan).map { store.saveCustomConnector(it) }
        } else {
            store.importManifestJson(trimmed)
        }
        result.onSuccess { m ->
            Toast.makeText(this, "Imported '${m.name}' (${m.actions.size} actions)", Toast.LENGTH_LONG).show()
            startActivity(
                Intent(this, ConnectorDetailActivity::class.java)
                    .putExtra(ConnectorDetailActivity.EXTRA_CONNECTOR_ID, m.id),
            )
            finish()
        }.onFailure { err ->
            testOutput.text = "Import failed: ${err.message}"
            Toast.makeText(this, err.message ?: "Invalid JSON spec", Toast.LENGTH_LONG).show()
        }
    }
}
