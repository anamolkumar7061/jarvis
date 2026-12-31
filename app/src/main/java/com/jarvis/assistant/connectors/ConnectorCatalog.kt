package com.jarvis.assistant.connectors

import android.content.Context
import java.util.Locale

enum class CatalogFilter {
    ALL,
    CONNECTED,
    POPULAR,
    RECOMMENDED,
    RECENTLY_ADDED,
    AVAILABLE_LIVE,
    FAVORITES,
    NEEDS_SETUP,
    PLANNED,
    CUSTOM,
}

data class PagedCatalogResult(
    val items: List<ConnectorManifest>,
    val totalMatched: Int,
    val hasMore: Boolean,
)

/**
 * Fast, inverted-indexed, paginated registry of all built-in (130+) and user-created connectors.
 * Keeps UI rendering smooth even with hundreds of manifests.
 */
class ConnectorCatalog(context: Context) {
    private val app = context.applicationContext
    private val accountStore by lazy { ConnectorAccountStore(app) }

    private val builtIns: List<ConnectorManifest> by lazy {
        ConnectorCatalogAtoF.all() + ConnectorCatalogGtoL.all()
    }

    @Volatile
    private var cachedCustom: List<ConnectorManifest>? = null

    @Volatile
    private var searchIndex: Map<String, String> = emptyMap()

    fun refreshCustom() {
        cachedCustom = null
    }

    fun allManifests(): List<ConnectorManifest> {
        val custom = cachedCustom ?: accountStore.customConnectors().also { cachedCustom = it }
        val customById = custom.associateBy { it.id }
        val mergedBuiltIns = builtIns.map { customById[it.id] ?: it }
        val extraCustom = custom.filter { c -> builtIns.none { it.id == c.id } }
        val all = mergedBuiltIns + extraCustom
        if (searchIndex.size != all.size) {
            searchIndex = all.associate { m ->
                val text = buildString {
                    append(m.id).append(' ')
                    append(m.name).append(' ')
                    append(m.category.label).append(' ')
                    append(m.description).append(' ')
                    append(m.authType.label).append(' ')
                    m.actions.forEach { a -> append(a.name).append(' ').append(a.description).append(' ') }
                }.lowercase(Locale.ROOT)
                m.id to text
            }
        }
        return all
    }

    fun findById(id: String): ConnectorManifest? =
        allManifests().firstOrNull { it.id == id }

    fun query(
        search: String = "",
        category: ConnectorCategory? = null,
        filter: CatalogFilter = CatalogFilter.ALL,
        page: Int = 0,
        pageSize: Int = 20,
    ): PagedCatalogResult {
        val all = allManifests()
        val connectedIds = accountStore.connectedConnectorIds()
        val favorites = accountStore.favoriteIds()
        val q = search.trim().lowercase(Locale.ROOT)
        val tokens = if (q.isEmpty()) emptyList() else q.split(Regex("\\s+")).filter { it.isNotBlank() }

        val filtered = all.filter { m ->
            if (category != null && m.category != category) return@filter false
            val matchesFilter = when (filter) {
                CatalogFilter.ALL -> true
                CatalogFilter.CONNECTED -> m.id in connectedIds
                CatalogFilter.POPULAR -> m.popular
                CatalogFilter.RECOMMENDED -> m.recommended
                CatalogFilter.RECENTLY_ADDED -> m.recentlyAdded
                CatalogFilter.AVAILABLE_LIVE -> m.tier == ConnectorTier.LIVE
                CatalogFilter.FAVORITES -> m.id in favorites
                CatalogFilter.NEEDS_SETUP -> m.tier == ConnectorTier.OAUTH_SETUP
                CatalogFilter.PLANNED -> m.tier == ConnectorTier.PLANNED
                CatalogFilter.CUSTOM -> m.isCustom
            }
            if (!matchesFilter) return@filter false
            if (tokens.isEmpty()) return@filter true
            val indexed = searchIndex[m.id] ?: m.name.lowercase(Locale.ROOT)
            tokens.all { it in indexed }
        }

        val end = ((page + 1) * pageSize).coerceAtMost(filtered.size)
        val slice = if (end <= 0) emptyList() else filtered.subList(0, end)
        return PagedCatalogResult(
            items = slice,
            totalMatched = filtered.size,
            hasMore = end < filtered.size,
        )
    }

    fun summaryCounts(): Triple<Int, Int, Int> {
        val all = allManifests()
        val live = all.count { it.tier == ConnectorTier.LIVE }
        val setup = all.count { it.tier == ConnectorTier.OAUTH_SETUP }
        val planned = all.count { it.tier == ConnectorTier.PLANNED }
        return Triple(live, setup, planned)
    }
}
