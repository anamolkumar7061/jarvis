package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import com.jarvis.assistant.R
import com.jarvis.assistant.connectors.CatalogFilter
import com.jarvis.assistant.connectors.ConnectorAccountStore
import com.jarvis.assistant.connectors.ConnectorCatalog
import com.jarvis.assistant.connectors.ConnectorCategory
import com.jarvis.assistant.connectors.ConnectorManifest
import com.jarvis.assistant.mcp.McpManager
import com.jarvis.assistant.skills.JarvisSkill
import com.jarvis.assistant.skills.SkillStore
import com.jarvis.assistant.workflows.WorkflowStore
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.DateFormat
import java.util.Date

/**
 * Unified Jarvis Connector & Plugin Hub:
 * - Browse 140+ categorized integrations with search, indexed category filters, and pagination
 * - Manage connected multi-account apps, OAuth PKCE, custom REST/GraphQL/OpenAPI connectors, MCP servers, and workflows
 * - Retain and manage verified local Jarvis skills cleanly in one unified workspace
 */
class SkillsStoreActivity : AppCompatActivity() {

    private enum class HubTab(val label: String, val filter: CatalogFilter? = null) {
        ALL("All", CatalogFilter.ALL),
        CONNECTED("Connected", CatalogFilter.CONNECTED),
        POPULAR("Popular", CatalogFilter.POPULAR),
        RECOMMENDED("Recommended", CatalogFilter.RECOMMENDED),
        LIVE("Live Ready", CatalogFilter.AVAILABLE_LIVE),
        SETUP("Needs Setup", CatalogFilter.NEEDS_SETUP),
        PLANNED("Planned", CatalogFilter.PLANNED),
        FAVORITES("Favorites", CatalogFilter.FAVORITES),
        RECENT("Recent", CatalogFilter.RECENTLY_ADDED),
        CUSTOM("Custom", CatalogFilter.CUSTOM),
        LOCAL_SKILLS("Local Skills"),
        LOGS("Logs"),
    }

    private lateinit var skillStore: SkillStore
    private lateinit var catalog: ConnectorCatalog
    private lateinit var accountStore: ConnectorAccountStore
    private lateinit var mcpManager: McpManager
    private lateinit var workflowStore: WorkflowStore

    private lateinit var summaryView: TextView
    private lateinit var tabsRow: LinearLayout
    private lateinit var categoryRow: LinearLayout
    private lateinit var categoryScroll: HorizontalScrollView
    private lateinit var listContainer: LinearLayout

    private var activeTab: HubTab = HubTab.ALL
    private var selectedCategory: ConnectorCategory? = null
    private var query = ""
    private var currentPage = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        skillStore = SkillStore(this)
        catalog = ConnectorCatalog(this)
        accountStore = ConnectorAccountStore(this)
        mcpManager = McpManager(this)
        workflowStore = WorkflowStore(this)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(ConnectorUiHelpers.c(this@SkillsStoreActivity, R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = ConnectorUiHelpers.dp(this@SkillsStoreActivity, 20)
            setPadding(p, ConnectorUiHelpers.dp(this@SkillsStoreActivity, 16), p, ConnectorUiHelpers.dp(this@SkillsStoreActivity, 36))
        }
        scroll.addView(root)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_back)
            iconTint = ColorStateList.valueOf(ConnectorUiHelpers.c(context, R.color.text))
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        })
        header.addView(TextView(this).apply {
            text = getString(R.string.connector_hub_title)
            typeface = ConnectorUiHelpers.displayFont(context)
            textSize = 22f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginStart = ConnectorUiHelpers.dp(context, 4)
            }
        })
        header.addView(ConnectorUiHelpers.primaryBtn(this, "+ Custom") {
            startActivity(Intent(this, CustomConnectorActivity::class.java))
        })
        root.addView(header)

        summaryView = TextView(this).apply {
            typeface = ConnectorUiHelpers.monoFont(context)
            textSize = 11f
            setTextColor(ConnectorUiHelpers.c(context, R.color.accent_silver))
            setPadding(ConnectorUiHelpers.dp(context, 4), ConnectorUiHelpers.dp(context, 6), ConnectorUiHelpers.dp(context, 4), ConnectorUiHelpers.dp(context, 10))
        }
        root.addView(summaryView)

        // Sub-hub Quick Tools Row
        val toolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, ConnectorUiHelpers.dp(this@SkillsStoreActivity, 10))
        }
        toolsRow.addView(ConnectorUiHelpers.outlinedBtn(this, "Workflows") {
            startActivity(Intent(this, WorkflowsActivity::class.java))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
                .apply { marginEnd = ConnectorUiHelpers.dp(context, 4) }
        })
        toolsRow.addView(ConnectorUiHelpers.outlinedBtn(this, "MCP Servers") {
            startActivity(Intent(this, McpManagerActivity::class.java))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
                .apply { marginEnd = ConnectorUiHelpers.dp(context, 4) }
        })
        toolsRow.addView(ConnectorUiHelpers.outlinedBtn(this, "OpenAPI / SDK") {
            startActivity(Intent(this, CustomConnectorActivity::class.java))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
        })
        root.addView(toolsRow)

        val search = EditText(this).apply {
            hint = getString(R.string.connector_search_hint)
            setTextColor(ConnectorUiHelpers.c(context, R.color.text))
            setHintTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            minimumHeight = ConnectorUiHelpers.dp(context, 48)
            doAfterTextChanged {
                query = it.toString().trim()
                currentPage = 0
                renderList()
            }
        }
        root.addView(search)

        // View tabs strip
        val tabsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, ConnectorUiHelpers.dp(context, 6), 0, ConnectorUiHelpers.dp(context, 4))
        }
        tabsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabsScroll.addView(tabsRow)
        root.addView(tabsScroll)

        // Category strip
        categoryScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, 0, 0, ConnectorUiHelpers.dp(context, 10))
        }
        categoryRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        categoryScroll.addView(categoryRow)
        root.addView(categoryScroll)

        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listContainer)

        setContentView(scroll)
        scroll.padForSystemBars()
        renderAll()
    }

    override fun onResume() {
        super.onResume()
        if (::catalog.isInitialized) {
            catalog.refreshCustom()
            renderAll()
        }
    }

    private fun renderAll() {
        val (live, setup, planned) = catalog.summaryCounts()
        val connected = accountStore.connectedConnectorIds().size
        val wfCount = workflowStore.all().count { it.enabled }
        val mcpCount = mcpManager.servers().count { it.enabled }
        summaryView.text = "$live Live · $setup OAuth/Setup · $planned Planned | $connected Connected · $wfCount Workflows · $mcpCount MCP"
        renderTabs()
        renderCategories()
        renderList()
    }

    private fun renderTabs() {
        tabsRow.removeAllViews()
        HubTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val btn = if (selected) {
                ConnectorUiHelpers.primaryBtn(this, tab.label) {
                    activeTab = tab
                    currentPage = 0
                    renderAll()
                }
            } else {
                ConnectorUiHelpers.outlinedBtn(this, tab.label) {
                    activeTab = tab
                    currentPage = 0
                    renderAll()
                }
            }
            btn.layoutParams = LinearLayout.LayoutParams(-2, ConnectorUiHelpers.dp(this, 48))
                .apply { marginEnd = ConnectorUiHelpers.dp(this@SkillsStoreActivity, 6) }
            tabsRow.addView(btn)
        }
    }

    private fun renderCategories() {
        val showCats = activeTab != HubTab.LOCAL_SKILLS && activeTab != HubTab.LOGS
        categoryScroll.visibility = if (showCats) android.view.View.VISIBLE else android.view.View.GONE
        if (!showCats) return

        categoryRow.removeAllViews()
        val allChip = if (selectedCategory == null) {
            ConnectorUiHelpers.primaryBtn(this, "All Categories") {
                selectedCategory = null
                currentPage = 0
                renderAll()
            }
        } else {
            ConnectorUiHelpers.outlinedBtn(this, "All Categories") {
                selectedCategory = null
                currentPage = 0
                renderAll()
            }
        }
        allChip.layoutParams = LinearLayout.LayoutParams(-2, ConnectorUiHelpers.dp(this, 48))
            .apply { marginEnd = ConnectorUiHelpers.dp(this@SkillsStoreActivity, 6) }
        categoryRow.addView(allChip)

        ConnectorCategory.entries.forEach { cat ->
            val selected = selectedCategory == cat
            val label = "${cat.code}: ${cat.label}"
            val chip = if (selected) {
                ConnectorUiHelpers.primaryBtn(this, label) {
                    selectedCategory = null
                    currentPage = 0
                    renderAll()
                }
            } else {
                ConnectorUiHelpers.outlinedBtn(this, label) {
                    selectedCategory = cat
                    currentPage = 0
                    renderAll()
                }
            }
            chip.layoutParams = LinearLayout.LayoutParams(-2, ConnectorUiHelpers.dp(this, 48))
                .apply { marginEnd = ConnectorUiHelpers.dp(this@SkillsStoreActivity, 6) }
            categoryRow.addView(chip)
        }
    }

    private fun renderList() {
        listContainer.removeAllViews()
        when (activeTab) {
            HubTab.LOCAL_SKILLS -> renderLocalSkills()
            HubTab.LOGS -> renderLogs()
            else -> renderConnectors()
        }
    }

    private fun renderConnectors() {
        val filter = activeTab.filter ?: CatalogFilter.ALL
        val page = catalog.query(query, selectedCategory, filter, page = currentPage, pageSize = PAGE_SIZE)

        listContainer.addView(TextView(this).apply {
            text = "Showing ${page.items.size} of ${page.totalMatched} integrations"
            typeface = ConnectorUiHelpers.monoFont(context)
            textSize = 11f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            setPadding(0, 0, 0, ConnectorUiHelpers.dp(context, 8))
        })

        if (page.items.isEmpty()) {
            val emptyCard = ConnectorUiHelpers.card(this)
            ConnectorUiHelpers.cardBody(this, emptyCard).addView(TextView(this).apply {
                text = "No matching connectors in this view. Try clearing filters or tap + Custom to build one."
                textSize = 13f
                setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            })
            listContainer.addView(emptyCard)
            return
        }

        val favorites = accountStore.favoriteIds()
        page.items.forEach { manifest ->
            listContainer.addView(buildConnectorCard(manifest, manifest.id in favorites))
        }

        if (page.hasMore) {
            listContainer.addView(ConnectorUiHelpers.outlinedBtn(this, "Load More (${page.totalMatched - page.items.size} remaining)") {
                currentPage++
                renderList()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(-1, ConnectorUiHelpers.dp(context, 48))
            })
        }
    }

    private fun buildConnectorCard(m: ConnectorManifest, isFav: Boolean) = ConnectorUiHelpers.card(this).apply {
        isClickable = true
        isFocusable = true
        setOnClickListener {
            startActivity(
                Intent(this@SkillsStoreActivity, ConnectorDetailActivity::class.java)
                    .putExtra(ConnectorDetailActivity.EXTRA_CONNECTOR_ID, m.id),
            )
        }
        val b = ConnectorUiHelpers.cardBody(this@SkillsStoreActivity, this)
        val top = LinearLayout(this@SkillsStoreActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(ConnectorUiHelpers.monogramBadge(this@SkillsStoreActivity, m.monogram, 40))

        val col = LinearLayout(this@SkillsStoreActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        col.addView(TextView(this@SkillsStoreActivity).apply {
            text = m.name
            typeface = ConnectorUiHelpers.displayFont(context)
            textSize = 15f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text))
        })
        val connectedAccts = accountStore.accountsFor(m.id)
        val acctTag = if (connectedAccts.isNotEmpty()) " · ${connectedAccts.size} account(s)" else ""
        col.addView(TextView(this@SkillsStoreActivity).apply {
            text = "${m.category.code} · ${m.authType.label}$acctTag"
            textSize = 11f
            setTextColor(ConnectorUiHelpers.c(context, R.color.accent_silver))
        })
        top.addView(col)

        top.addView(ConnectorUiHelpers.pill(this@SkillsStoreActivity, m.tier.label, ConnectorUiHelpers.tierColorRes(m.tier)))

        top.addView(MaterialButton(this@SkillsStoreActivity, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(if (isFav) R.drawable.ic_star else R.drawable.ic_star_outline)
            contentDescription = if (isFav) "Unfavorite ${m.name}" else "Favorite ${m.name}"
            iconTint = ColorStateList.valueOf(
                ConnectorUiHelpers.c(context, if (isFav) R.color.accent else R.color.text_dim),
            )
            setOnClickListener {
                accountStore.toggleFavorite(m.id)
                renderList()
            }
        })
        b.addView(top)

        b.addView(TextView(this@SkillsStoreActivity).apply {
            text = m.description
            textSize = 12f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            setPadding(0, ConnectorUiHelpers.dp(context, 6), 0, 0)
        })
    }

    private fun renderLocalSkills() {
        listContainer.addView(ConnectorUiHelpers.primaryBtn(this, "Create Custom Skill") {
            showCreateSkillDialog()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, ConnectorUiHelpers.dp(context, 48))
                .apply { bottomMargin = ConnectorUiHelpers.dp(context, 12) }
        })

        val items = skillStore.all().filter {
            query.isBlank() || it.name.contains(query, true) || it.description.contains(query, true) || it.category.contains(query, true)
        }
        if (items.isEmpty()) {
            listContainer.addView(TextView(this).apply {
                text = "No matching local skills found."
                textSize = 13f
                setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            })
            return
        }
        items.forEach { listContainer.addView(buildLocalSkillCard(it)) }
    }

    private fun buildLocalSkillCard(skill: JarvisSkill) = ConnectorUiHelpers.card(this).apply {
        val body = ConnectorUiHelpers.cardBody(this@SkillsStoreActivity, this)
        val top = LinearLayout(this@SkillsStoreActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val col = LinearLayout(this@SkillsStoreActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        col.addView(TextView(this@SkillsStoreActivity).apply {
            text = "${skill.name}  v${skill.version}"
            textSize = 15f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text))
        })
        col.addView(TextView(this@SkillsStoreActivity).apply {
            text = "${skill.category} · ${skill.compatibility}"
            textSize = 11f
            setTextColor(ConnectorUiHelpers.c(context, R.color.accent_silver))
        })
        top.addView(col)
        if (skill.installed) {
            top.addView(MaterialSwitch(this@SkillsStoreActivity).apply {
                isChecked = skill.enabled
                minimumHeight = ConnectorUiHelpers.dp(context, 48)
                contentDescription = "Enable ${skill.name}"
                setOnCheckedChangeListener { _, v -> skillStore.setEnabled(skill.id, v) }
            })
        }
        body.addView(top)

        body.addView(TextView(this@SkillsStoreActivity).apply {
            text = "${skill.description}\nPermissions: ${skill.permissions.joinToString(", ")}"
            textSize = 12f
            setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            setPadding(0, ConnectorUiHelpers.dp(context, 6), 0, ConnectorUiHelpers.dp(context, 8))
        })

        val actions = LinearLayout(this@SkillsStoreActivity).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(ConnectorUiHelpers.outlinedBtn(this@SkillsStoreActivity, if (skill.installed) "Uninstall" else "Install") {
            skillStore.setInstalled(skill.id, !skill.installed)
            renderAll()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
                .apply { marginEnd = ConnectorUiHelpers.dp(context, 4) }
        })
        if (skill.isCustom) {
            actions.addView(ConnectorUiHelpers.outlinedBtn(this@SkillsStoreActivity, getString(R.string.delete)) {
                skillStore.deleteCustomSkill(skill.id)
                renderAll()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ConnectorUiHelpers.dp(context, 48), 1f)
                    .apply { marginStart = ConnectorUiHelpers.dp(context, 4) }
            })
        }
        body.addView(actions)
    }

    private fun renderLogs() {
        listContainer.addView(ConnectorUiHelpers.outlinedBtn(this, "Clear Connector Logs") {
            accountStore.clearLogs()
            renderList()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, ConnectorUiHelpers.dp(context, 48))
                .apply { bottomMargin = ConnectorUiHelpers.dp(context, 10) }
        })

        val logs = accountStore.logs()
        if (logs.isEmpty()) {
            val emptyCard = ConnectorUiHelpers.card(this)
            ConnectorUiHelpers.cardBody(this, emptyCard).addView(TextView(this).apply {
                text = "No connector activity logged yet. All logged payloads are automatically secret-redacted."
                textSize = 12f
                setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            })
            listContainer.addView(emptyCard)
            return
        }

        val fmt = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        logs.forEach { entry ->
            val card = ConnectorUiHelpers.card(this, 6)
            val b = ConnectorUiHelpers.cardBody(this, card, 10)
            b.addView(TextView(this).apply {
                text = "${if (entry.success) "✓" else "✕"} ${entry.connectorId} (${entry.accountLabel}) · ${entry.actionId} · HTTP ${entry.httpCode} · ${fmt.format(Date(entry.timestampMs))}"
                typeface = ConnectorUiHelpers.monoFont(context)
                textSize = 10f
                setTextColor(ConnectorUiHelpers.c(context, if (entry.success) R.color.ok else R.color.danger))
            })
            b.addView(TextView(this).apply {
                text = entry.message
                textSize = 12f
                setTextColor(ConnectorUiHelpers.c(context, R.color.text_dim))
            })
            listContainer.addView(card)
        }
    }

    private fun showCreateSkillDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = ConnectorUiHelpers.dp(this@SkillsStoreActivity, 20)
            setPadding(p, ConnectorUiHelpers.dp(this@SkillsStoreActivity, 12), p, ConnectorUiHelpers.dp(this@SkillsStoreActivity, 4))
        }
        val nameIn = ConnectorUiHelpers.inputField(this, "Skill name")
        val catIn = ConnectorUiHelpers.inputField(this, "Category (e.g. Productivity)")
        val descIn = ConnectorUiHelpers.inputField(this, "Short description")
        val promptIn = ConnectorUiHelpers.inputField(this, "Custom prompt instruction", "", minLines = 2)
        box.addView(nameIn); box.addView(catIn); box.addView(descIn); box.addView(promptIn)

        AlertDialog.Builder(this)
            .setTitle("Create Custom Skill")
            .setView(box)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val name = nameIn.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(this, "Enter a skill name", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                skillStore.addCustomSkill(name, descIn.text.toString(), catIn.text.toString(), promptIn.text.toString())
                renderAll()
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    companion object {
        private const val PAGE_SIZE = 20
    }
}
