package com.x255.launcher

import java.net.URLDecoder
import java.net.URLEncoder

const val DOCK = -1
data class Slot(val page: Int, val col: Int, val row: Int)

sealed interface Entry {
    data class Shortcut(val key: String) : Entry
    data class Folder(val name: String, val keys: List<String>, val look: FolderLook = FolderLook()) : Entry
    data class Widget(val id: Int, val w: Int, val h: Int, val provider: String) : Entry
}

/** Appearance of one home-screen folder. A color of 0 and a corner of 24 are the defaults. */
data class FolderLook(
    val columns: Int = 4, val color: Int = 0, val opacity: Int = 100, val corner: Int = 24,
    val speed: Int = 100, val symbol: String = "",
    val id: String = "" // set once a gesture points at the folder; stays with it when it moves
) {
    fun encode() = "$columns|$color|$opacity|$corner|$speed|${URLEncoder.encode(symbol, "UTF-8")}|$id"

    companion object {
        fun decode(text: String): FolderLook {
            val x = text.split('|')
            fun n(i: Int, d: Int) = x.getOrNull(i)?.toIntOrNull() ?: d
            return FolderLook(n(0, 4).coerceIn(2, 6), n(1, 0), n(2, 100).coerceIn(20, 100), n(3, 24).coerceIn(0, 48),
                n(4, 100).coerceIn(50, 200), runCatching { URLDecoder.decode(x[5], "UTF-8") }.getOrDefault(""),
                x.getOrNull(6).orEmpty())
        }
    }
}

/** Takes [key] out of the folder at [from] and puts it where it was dropped: a folder or a free space. */
fun Layout.takeOut(from: Slot, key: String, to: Slot? = null): Layout {
    val folder = items[from] as? Entry.Folder ?: return this
    if (key !in folder.keys || to == from) return this
    val next = put(from, folder.copy(keys = folder.keys - key))
    return when (val target = to?.let { next.items[it] }) {
        is Entry.Folder -> next.put(to, target.copy(keys = (target.keys + key).distinct()))
        is Entry.Shortcut -> next.put(to, Entry.Folder("Folder", listOf(target.key, key).distinct()))
        else -> if (to != null && next.canPlace(to, Entry.Shortcut(key))) next.put(to, Entry.Shortcut(key))
            else next.add(key)
    }
}

/** The layout with an id on the folder at [slot], and that id. */
fun Layout.identifyFolder(slot: Slot, newId: String): Pair<Layout, String>? {
    val folder = items[slot] as? Entry.Folder ?: return null
    if (folder.look.id.isNotEmpty()) return this to folder.look.id
    return put(slot, folder.copy(look = folder.look.copy(id = newId))) to newId
}

fun Layout.folderSlot(id: String): Slot? =
    if (id.isEmpty()) null else items.entries.firstOrNull { (it.value as? Entry.Folder)?.look?.id == id }?.key

data class Layout(
    val cols: Int = 4, val rows: Int = 5, val dock: Int = 5, val pages: Int = 1,
    val items: Map<Slot, Entry> = emptyMap(), val home: Int = 0
) {
    fun fits(s: Slot) =
        if (s.page == DOCK) s.row == 0 && s.col in 0 until dock
        else s.page in 0 until pages && s.col in 0 until cols && s.row in 0 until rows

    fun movePage(a: Int, b: Int): Layout {
        if (a !in 0 until pages || b !in 0 until pages) return this
        val order = (0 until pages).toMutableList().also { it.add(b, it.removeAt(a)) }
        fun now(old: Int) = if (old == DOCK) DOCK else order.indexOf(old)
        return copy(items = items.mapKeys { (s, _) -> s.copy(page = now(s.page)) }, home = now(home))
    }
    fun add(key: String) = add(Entry.Shortcut(key))
    private fun cells(s: Slot, e: Entry) =
        if (e is Entry.Widget) (0 until e.w).flatMap { x -> (0 until e.h).map { y -> Slot(s.page, s.col + x, s.row + y) } }
        else listOf(s)
    /** Anchor of the item covering this cell. */
    fun at(cell: Slot): Slot? = items.entries.firstOrNull { cell in cells(it.key, it.value) }?.key
    fun canPlace(s: Slot, e: Entry, ignore: Slot? = null) =
        !(e is Entry.Widget && s.page == DOCK) &&
            cells(s, e).all { fits(it) && at(it).let { owner -> owner == null || owner == ignore } }
    /** First free space, trying the preferred page first; adds a page when all are full. */
    fun add(entry: Entry, preferred: Int = 0): Layout {
        for (p in (0 until pages).sortedBy { it != preferred })
            for (r in 0 until rows) for (c in 0 until cols) {
                val s = Slot(p, c, r)
                if (canPlace(s, entry)) return put(s, entry)
            }
        return copy(pages = pages + 1, items = items + (Slot(pages, 0, 0) to entry))
    }
    fun resizeWidget(s: Slot, w: Int, h: Int): Layout {
        val next = (items[s] as? Entry.Widget)?.copy(w = w, h = h) ?: return this
        return if (canPlace(s, next, s)) put(s, next) else this
    }
    fun put(slot: Slot, entry: Entry) = copy(items = items + (slot to entry))
    fun remove(slot: Slot) = copy(items = items - slot)
    fun move(from: Slot, to: Slot): Layout {
        val a = items[from] ?: return this
        val b = items[to]
        if (a is Entry.Widget || at(to)?.let { items[it] } is Entry.Widget)
            return if (canPlace(to, a, from)) remove(from).put(to, a) else this
        val rest = items - from - to + (to to a)
        return copy(items = if (b == null || from == to) rest else rest + (from to b))
    }
    fun canMerge(from: Slot, to: Slot) = from != to && items[from] is Entry.Shortcut && items[to].let { it is Entry.Shortcut || it is Entry.Folder }
    /** Drops a shortcut onto a shortcut or folder. */
    fun merge(from: Slot, to: Slot): Layout {
        if (!canMerge(from, to)) return move(from, to)
        val key = (items.getValue(from) as Entry.Shortcut).key
        val folder = when (val t = items.getValue(to)) {
            is Entry.Shortcut -> Entry.Folder("Folder", listOf(t.key, key).distinct())
            is Entry.Folder -> t.copy(keys = (t.keys + key).distinct())
            is Entry.Widget -> return this
        }
        return remove(from).put(to, folder)
    }
    /** Items that no longer fit move to free page cells; nothing is lost. */
    fun resize(c: Int, r: Int, d: Int): Layout {
        var next = copy(cols = c, rows = r, dock = d, items = emptyMap())
        val spill = mutableListOf<Entry>()
        items.forEach { (s, e) ->
            val sized = if (e is Entry.Widget) e.copy(w = minOf(e.w, c), h = minOf(e.h, r)) else e
            if (next.canPlace(s, sized)) next = next.put(s, sized) else spill += sized
        }
        return spill.fold(next) { layout, e -> layout.add(e) }
    }
    /** Removes a page; anything on it moves to free cells on other pages. */
    fun removePage(p: Int): Layout {
        if (pages <= 1 || p !in 0 until pages) return this
        val (moved, kept) = items.entries.partition { it.key.page == p }
        val start = copy(pages = pages - 1,
            items = kept.associate { (s, e) -> (if (s.page > p) s.copy(page = s.page - 1) else s) to e },
            home = (if (home > p) home - 1 else home).coerceIn(0, pages - 2))
        return moved.fold(start) { layout, e -> layout.add(e.value) }
    }
    /** Uninstall: drops shortcuts and removes the app from folders. */
    fun without(pkg: String): Layout {
        fun gone(key: String) = key.substringBefore('/') == pkg
        return copy(items = items.mapNotNull { (s, e) ->
            when (e) {
                is Entry.Shortcut -> if (gone(e.key)) null else s to e
                is Entry.Folder -> s to e.copy(keys = e.keys.filterNot(::gone))
                is Entry.Widget -> if (gone(e.provider)) null else s to e
            }
        }.toMap())
    }

    fun encode() = "v2\n$cols,$rows,$dock,$pages,$home\n" + items.entries.joinToString("\n") { (s, e) ->
        "${s.page},${s.col},${s.row}," + when (e) {
            is Entry.Shortcut -> "A,${e.key}"
            is Entry.Folder -> "F,${URLEncoder.encode(e.name, "UTF-8")},${e.keys.joinToString(";")}" +
                if (e.look == FolderLook()) "" else ",${e.look.encode()}"
            is Entry.Widget -> "W,${e.id},${e.w};${e.h};${e.provider}"
        }
    }

    companion object {
        /** Reads v2 and the unversioned 0.4 format. A bad line never discards the others. */
        fun decode(text: String?): Layout {
            if (text == null) return Layout()
            val all = text.split('\n')
            val v2 = all[0] == "v2"
            val lines = if (v2) all.drop(1) else all
            val head = lines.firstOrNull().orEmpty().split(',').map { it.toIntOrNull() }
            fun at(i: Int, default: Int) = head.getOrNull(i) ?: default
            var layout = Layout(at(0, 4).coerceIn(3, 12), at(1, 5).coerceIn(3, 12),
                at(2, 5).coerceIn(0, 7), at(3, 1).coerceIn(1, 100))
            val spill = mutableListOf<Entry>()
            lines.drop(1).forEach { line ->
                runCatching {
                    val x = line.split(',', limit = if (v2) 6 else 4)
                    val entry = when {
                        !v2 -> Entry.Shortcut(x[3])
                        x[3] == "F" -> Entry.Folder(URLDecoder.decode(x[4], "UTF-8"),
                            x[5].substringBefore(',').split(';').filter { it.isNotEmpty() }.distinct(),
                            FolderLook.decode(x[5].substringAfter(',', "")))
                        x[3] == "W" -> x[5].split(';').let {
                            Entry.Widget(x[4].toInt(), it[0].toInt().coerceIn(1, 12), it[1].toInt().coerceIn(1, 12), it[2])
                        }
                        else -> Entry.Shortcut(x[4])
                    }
                    val slot = Slot(x[0].toInt(), x[1].toInt(), x[2].toInt())
                    if (layout.canPlace(slot, entry)) layout = layout.put(slot, entry)
                    else spill += entry
                }
            }
            spill.forEach { e ->
                val sized = if (e is Entry.Widget) e.copy(w = minOf(e.w, layout.cols), h = minOf(e.h, layout.rows)) else e
                layout = layout.add(sized)
            }
            return layout.copy(home = at(4, 0).coerceIn(0, layout.pages - 1))
        }
    }
}
