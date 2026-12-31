package com.x255.launcher

import java.text.Normalizer

/** Lower case without accents, one output char per input char so match positions stay valid. */
fun fold(text: String): String = buildString(text.length) {
    text.forEach {
        // accents are removed from Latin letters only; splitting Hangul or kana would match unrelated words
        val base = Normalizer.normalize(it.toString(), Normalizer.Form.NFD)[0]
        append((if (Character.UnicodeScript.of(base.code) == Character.UnicodeScript.LATIN) base else it).lowercaseChar())
    }
}

fun matchRange(text: String, query: String): IntRange? {
    val q = fold(query.trim())
    if (q.isEmpty()) return null
    val i = fold(text).indexOf(q)
    return if (i < 0) null else i until i + q.length
}

data class SearchDoc(
    val key: String, val label: String, val pkg: String, val categories: List<String> = emptyList(),
    val folders: List<String> = emptyList(), val tabs: List<String> = emptyList()
)

/** Lower is better; null means no match. */
fun score(doc: SearchDoc, query: String): Int? {
    val range = matchRange(doc.label, query)
    fun any(names: List<String>) = names.any { matchRange(it, query) != null }
    return when {
        query.isBlank() -> null
        range != null && range.first == 0 -> 0
        range != null && !doc.label[range.first - 1].isLetterOrDigit() -> 1
        range != null -> 2
        matchRange(doc.pkg, query) != null -> 3
        any(doc.categories) -> 4
        any(doc.folders) -> 5
        any(doc.tabs) -> 6
        else -> null
    }
}

fun search(docs: List<SearchDoc>, query: String): List<String> =
    docs.mapNotNull { d -> score(d, query)?.let { it to d.key } }.sortedBy { it.first }.map { it.second }

fun remembered(history: List<String>, query: String, max: Int = 10): List<String> {
    val q = query.trim()
    if (q.isEmpty()) return history
    return (listOf(q) + history.filterNot { it.equals(q, true) }).take(max)
}
