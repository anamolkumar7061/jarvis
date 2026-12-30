package com.anamol.jarvis.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.anamol.jarvis.R
import com.anamol.jarvis.mcp.McpManager
import com.anamol.jarvis.mcp.McpServerConfig
import com.anamol.jarvis.mcp.McpTransportType
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * MCP Connector Manager: configure remote Streamable HTTP or local loopback MCP servers,
 * inspect discovered tools and descriptions, and explicitly approve individual tools before Jarvis uses them.
 */
class McpManagerActivity : AppCompatActivity() {

    private lateinit var mcp: McpManager
    private lateinit var listContainer: LinearLayout
    private lateinit var outputView: TextView
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mcp = McpManager(this)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(ConnectorUiHelpers.c(this@McpManagerActivity, R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = ConnectorUiHelpers.dp(this@McpManagerActivity, 20)
            setPadding(p, ConnectorUiHelpers.dp(this@McpManagerActivity, 16), p, ConnectorUiHelpers.dp(this@McpManagerActivity, 28))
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
            text = "MCP Server Manager"
            typeface = ConnectorUiHelpers.displayFont(context)
            textSize = 21f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginStart = ConnectorUiHelpers.dp(context, 4)
            }
        })
        root.addView(topBar)

        root.addView(TextView(this).apply {
            text = "Connect Model Context Protocol servers (Streamable HTTP / SSE). Newly discovered tools remain blocked until you explicitly approve them."
            textSize = 12f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            setPadding(0, ConnectorUiHelpers.dp(context, 4), 0, ConnectorUiHelpers.dp(context, 10))
        })

        root.addView(ConnectorUiHelpers.primaryBtn(this, "Add MCP Server") {
            showServerDialog(null)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, ConnectorUiHelpers.dp(context, 48))
                .apply { bottomMargin = ConnectorUiHelpers.dp(context, 12) }
        })

        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listContainer)

        root.addView(ConnectorUiHelpers.sectionLabel(this, "MCP Execution Output"))
        val outCard = ConnectorUiHelpers.card(this)
        outputView = TextView(this).apply {
            text = "Select a server to discover tools or execute an approved tool."
            typeface = ConnectorUiHelpers.monoFont(context)
            textSize = 11f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text))
            setTextIsSelectable(true)
        }
        ConnectorUiHelpers.cardBody(this, outCard).addView(outputView)
        root.addView(outCard)

        setContentView(scroll)
        scroll.padForSystemBars()
        render()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun render() {
        listContainer.removeAllViews()
        val servers = mcp.servers()
        if (servers.isEmpty()) {
            val emptyCard = ConnectorUiHelpers.card(this)
            ConnectorUiHelpers.cardBody(this, emptyCard).addView(TextView(this).apply {
                text = "No MCP servers configured yet. Tap Add MCP Server to connect a compatible remote HTTPS or localhost MCP server."
                textSize = 12f
                setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            })
            listContainer.addView(emptyCard)
            return
        }

        servers.forEach { srv ->
            val c = ConnectorUiHelpers.card(this)
            val b = ConnectorUiHelpers.cardBody(this, c)
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            col.addView(TextView(this).apply {
                text = srv.name
                typeface = ConnectorUiHelpers.displayFont(context)
                textSize = 15f
                setTextColor(ConnectorUiHelpers.c(context, R.color.text))
            })
            col.addView(TextView(this).apply {
                text = "${srv.transportType.label} · ${srv.endpointUrl}"
                typeface = ConnectorUiHelpers.monoFont(context)
                textSize = 10f
                setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            })
            col.addView(TextView(this).apply {
                text = srv.lastStatus
                textSize = 11f
                setTextColor(ConnectorUiHelpers.c(context, R.color.accent_silver))
            })
            top.addView(col)
            top.addView(MaterialSwitch(this).apply {
                isChecked = srv.enabled
                minimumHeight = ConnectorUiHelpers.dp(context, 48)
                contentDescription = "Enable MCP server ${srv.name}"
                setOnCheckedChangeListener { _, checked -> mcp.setServerEnabled(srv.id, checked) }
            })
            b.addView(top)

            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, ConnectorUiHelpers.dp(this@McpManagerActivity, 8), 0, 0)
            }
            actions.addView(ConnectorUiHelpers.outlinedBtn(this, "Discover Tools") {
                outputView.text = "Connecting to ${srv.name}…"
                io.execute {
                    val res = mcp.refreshTools(srv.id)
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        render()
                        outputView.text = res.fold(
                            onSuccess = { s -> "✓ Discovered ${s.tools.size} tool(s) on ${s.name}. Toggle approval below before running." },
                            onFailure = { e -> "✕ Discovery failed: ${e.message}" },
                        )
                    }
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
                    .apply { marginEnd = ConnectorUiHelpers.dp(context, 4) }
            })
            actions.addView(ConnectorUiHelpers.outlinedBtn(this, "Edit") { showServerDialog(srv) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
                    .apply { marginEnd = ConnectorUiHelpers.dp(context, 4) }
            })
            actions.addView(ConnectorUiHelpers.outlinedBtn(this, "Remove") {
                mcp.deleteServer(srv.id)
                render()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
            })
            b.addView(actions)

            if (srv.tools.isNotEmpty()) {
                b.addView(ConnectorUiHelpers.divider(this))
                b.addView(ConnectorUiHelpers.sectionLabel(this, "Discovered Tools (${srv.tools.size})"))
                srv.tools.forEach { tool ->
                    val tRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, ConnectorUiHelpers.dp(this@McpManagerActivity, 4), 0, ConnectorUiHelpers.dp(this@McpManagerActivity, 4))
                    }
                    val tCol = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    }
                    tCol.addView(TextView(this).apply {
                        text = tool.name
                        typeface = ConnectorUiHelpers.monoFont(context)
                        textSize = 12f
                        setTextColor(ConnectorUiHelpers.c(context, R.color.text))
                    })
                    tCol.addView(TextView(this).apply {
                        text = tool.description
                        textSize = 11f
                        setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
                    })
                    tRow.addView(tCol)
                    tRow.addView(CheckBox(this).apply {
                        text = "Approve"
                        isChecked = tool.approved
                        minimumHeight = ConnectorUiHelpers.dp(context, 48)
                        setTextColor(ConnectorUiHelpers.c(context, R.color.text))
                        setOnCheckedChangeListener { _, checked ->
                            mcp.setToolApproved(srv.id, tool.name, checked)
                            render()
                        }
                    })
                    tRow.addView(ConnectorUiHelpers.outlinedBtn(this, "Run") {
                        runToolPrompt(srv, tool.name)
                    })
                    b.addView(tRow)
                }
            }
            listContainer.addView(c)
        }
    }

    private fun runToolPrompt(srv: McpServerConfig, toolName: String) {
        val argsIn = ConnectorUiHelpers.inputField(this, "JSON arguments (e.g. {\"query\":\"hello\"})", "{}")
        AlertDialog.Builder(this)
            .setTitle("Run MCP Tool: $toolName")
            .setView(argsIn)
            .setPositiveButton("Execute") { _, _ ->
                val jsonObj = runCatching { JSONObject(argsIn.text.toString().ifBlank { "{}" }) }.getOrNull()
                if (jsonObj == null) {
                    Toast.makeText(this, "Invalid JSON arguments.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                outputView.text = "Calling $toolName on ${srv.name}…"
                io.execute {
                    val res = mcp.callTool(srv.id, toolName, jsonObj)
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        outputView.text = res.fold(
                            onSuccess = { out -> "✓ $toolName output:\n\n$out" },
                            onFailure = { e -> "✕ Tool call failed: ${e.message}" },
                        )
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showServerDialog(existing: McpServerConfig?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = ConnectorUiHelpers.dp(this@McpManagerActivity, 20)
            setPadding(p, ConnectorUiHelpers.dp(this@McpManagerActivity, 10), p, ConnectorUiHelpers.dp(this@McpManagerActivity, 4))
        }
        val nameIn = ConnectorUiHelpers.inputField(this, "Server Name", existing?.name ?: "")
        val descIn = ConnectorUiHelpers.inputField(this, "Description", existing?.description ?: "")
        val urlIn = ConnectorUiHelpers.inputField(this, "Endpoint URL (https://... or http://127.0.0.1:...)", existing?.endpointUrl ?: "")
        val transportSpinner = Spinner(this).apply {
            minimumHeight = ConnectorUiHelpers.dp(context, 48)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, McpTransportType.entries.map { it.label })
            setSelection(existing?.transportType?.ordinal ?: 0)
        }
        val tokenIn = ConnectorUiHelpers.inputField(this, "Bearer Auth Token (optional, encrypted)", existing?.authToken ?: "")
        val localCheck = CheckBox(this).apply {
            text = "Allow Localhost / LAN Endpoint"
            isChecked = existing?.allowLocalNetwork ?: false
            minimumHeight = ConnectorUiHelpers.dp(context, 48)
        }
        box.addView(nameIn); box.addView(descIn); box.addView(urlIn); box.addView(transportSpinner); box.addView(tokenIn); box.addView(localCheck)

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Add MCP Server" else "Edit MCP Server")
            .setView(box)
            .setPositiveButton(R.string.save) { _, _ ->
                val cfg = (existing ?: McpServerConfig(name = "", endpointUrl = "")).copy(
                    name = nameIn.text.toString(),
                    description = descIn.text.toString(),
                    endpointUrl = urlIn.text.toString(),
                    transportType = McpTransportType.entries[transportSpinner.selectedItemPosition],
                    authToken = tokenIn.text.toString().trim(),
                    allowLocalNetwork = localCheck.isChecked,
                )
                mcp.saveServer(cfg).onSuccess {
                    render()
                }.onFailure { err ->
                    Toast.makeText(this, err.message ?: "Invalid server URL", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
