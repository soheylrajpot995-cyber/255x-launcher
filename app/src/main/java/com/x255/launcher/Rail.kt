package com.x255.launcher

import java.text.Normalizer

/** A heading for the fast-scroll bar: '#' for digits and symbols, otherwise the first letter. */
fun letterGroup(label: String): String {
    val text = label.trim()
    if (text.isEmpty()) return "#"
    val first = text.codePointAt(0)
    if (!Character.isLetter(first)) return "#"
    val single = String(Character.toChars(first))
    val base = Normalizer.normalize(single, Normalizer.Form.NFD)
    // Latin accents group with their letter; other scripts keep their own character
    return if (Character.UnicodeScript.of(base.codePointAt(0)) == Character.UnicodeScript.LATIN)
        base.substring(0, 1).uppercase() else single.uppercase()
}

data class RailSection(val title: String, val index: Int)

/** The headings present in an already sorted list, each with the row where it first appears. */
fun railSections(labels: List<String>, group: (String) -> String = ::letterGroup): List<RailSection> =
    labels.mapIndexed { i, label -> RailSection(group(label), i) }.distinctBy { it.title }
