package com.x255.launcher

enum class SearchSource(val title: String) {
    APPS("Apps"), FAVORITES("Favorites"), SHORTCUTS("Home shortcuts"), FOLDERS("Folders"), TABS("Tabs"),
    CATEGORIES("Categories"), SETTINGS("Settings"), ACTIONS("Actions")
}

/** [id] is what opening the result needs: an app key, a route or an action name. */
data class SearchItem(
    val source: SearchSource, val id: String, val title: String, val subtitle: String = "",
    val keywords: List<String> = emptyList()
)

/**
 * Text is folded once when the index is built, so typing only compares strings.
 * Lower ranks are better: exact, start, start of a word, inside the name, then other text.
 */
class UnifiedSearchManager(items: List<SearchItem>) {
    private class Indexed(val item: SearchItem, val title: String, val keywords: List<String>)

    private val index = items.map { Indexed(it, fold(it.title.trim()), it.keywords.map(::fold)) }

    private fun rank(entry: Indexed, q: String): Int? {
        val at = entry.title.indexOf(q)
        return when {
            entry.title == q -> 0
            at == 0 -> 2
            at > 0 && wordStart(entry.title, q) -> 3
            entry.keywords.any { it == q } -> 1
            at > 0 -> 4
            entry.keywords.any { it.contains(q) } -> 5
            else -> null
        }
    }

    private fun wordStart(text: String, q: String): Boolean {
        var i = text.indexOf(q)
        while (i >= 0) {
            if (i == 0 || !text[i - 1].isLetterOrDigit()) return true
            i = text.indexOf(q, i + 1)
        }
        return false
    }

    fun search(query: String, sources: Set<SearchSource> = SearchSource.entries.toSet(), limit: Int = 60): List<SearchItem> {
        val q = fold(query.trim())
        if (q.isEmpty()) return emptyList()
        return index.asSequence()
            .filter { it.item.source in sources }
            .mapNotNull { e -> rank(e, q)?.let { it to e } }
            .sortedWith(compareBy<Pair<Int, Indexed>>({ it.first }, { it.second.item.source.ordinal }, { it.second.title }))
            .map { it.second.item }
            // a favorite also matches as an app; show it once, from the better ranked source
            .distinctBy { if (it.source == SearchSource.FAVORITES) SearchSource.APPS to it.id else it.source to it.id }
            .take(limit)
            .toList()
    }
}

/** Arrow keys move the highlighted result and stop at the ends. */
fun moveSelection(selected: Int, by: Int, count: Int) =
    if (count <= 0) 0 else (selected + by).coerceIn(0, count - 1)
