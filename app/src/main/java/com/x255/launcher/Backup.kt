package com.x255.launcher

/** A group of settings that can be exported and restored together. */
enum class BackupGroup(val title: String, val personal: Boolean = false) {
    SETTINGS("Launcher settings, favorites and hidden apps"),
    HOME("Home screen layout and dock"),
    LIBRARY("Drawer settings, folders, categories and tabs"),
    ICONS("Icon pack, appearance and per-app icon choices"),
    GESTURES("Gestures"),
    WALLPAPER("Wallpaper preferences (not the images)"),
    MODES("Productivity and Minimal Mode setup"),
    NOTES("Tasks and notes", personal = true)
}

enum class ValueKind { TEXT, FLAG, NUMBER, SET }

/**
 * The portable file: a header, then one "kind,key,value" line per preference.
 * Only the keys listed here are ever exported or restored.
 */
object BackupFormat {
    const val VERSION = 2
    private const val PREFIX = "2.55x-backup,"
    const val HEADER = PREFIX + VERSION
    const val MAX_CHARS = 2_000_000

    private val keys: Map<String, Pair<BackupGroup, ValueKind>> = buildMap {
        fun add(group: BackupGroup, kind: ValueKind, vararg names: String) =
            names.forEach { put(it, group to kind) }
        add(BackupGroup.SETTINGS, ValueKind.TEXT, "favorites", "mode", "previousMode", "badges", "animations",
            "searchSources")
        add(BackupGroup.SETTINGS, ValueKind.SET, "hidden", "fav")
        add(BackupGroup.SETTINGS, ValueKind.FLAG, "clock", "date", "searchHidden", "classic", "gestureSearchDrawer")
        add(BackupGroup.HOME, ValueKind.TEXT, "layout", "home", "dock")
        add(BackupGroup.LIBRARY, ValueKind.TEXT, "library", "drawer", "manualOrder")
        add(BackupGroup.ICONS, ValueKind.TEXT, "iconPack", "appearance")
        add(BackupGroup.GESTURES, ValueKind.TEXT, "gestures", "gestures.PRODUCTIVITY", "gestures.MINIMAL")
        LauncherMode.entries.forEach {
            add(BackupGroup.SETTINGS, ValueKind.FLAG, "own.favorites.${it.name}", "own.hidden.${it.name}")
            add(BackupGroup.SETTINGS, ValueKind.TEXT, "favorites.${it.name}")
            add(BackupGroup.SETTINGS, ValueKind.SET, "hidden.${it.name}")
        }
        add(BackupGroup.WALLPAPER, ValueKind.TEXT, "wallpaper", "scrollMode", "wallpaperSource")
        add(BackupGroup.WALLPAPER, ValueKind.SET, "favoriteWallpapers")
        add(BackupGroup.MODES, ValueKind.TEXT, "minimal", "productivity")
        add(BackupGroup.NOTES, ValueKind.TEXT, "todos", "notes")
    }

    fun group(key: String): BackupGroup? = keys[key]?.first ?: if (key.startsWith("icon.")) BackupGroup.ICONS else null
    private fun kind(key: String): ValueKind? = keys[key]?.second ?: if (key.startsWith("icon.")) ValueKind.TEXT else null

    /** Gallery pictures stay on this device: their addresses are meaningless elsewhere and private. */
    fun private(key: String, value: Any?) = key.startsWith("icon.") && (value as? String)?.startsWith("image|") == true

    /** [allowPrivate] is only for the rollback copy, which never leaves the app's own storage. */
    fun select(all: Map<String, Any?>, groups: Set<BackupGroup>, allowPrivate: Boolean = false): Map<String, Any> = buildMap {
        all.forEach { (key, value) ->
            if (value != null && group(key) in groups && (allowPrivate || !private(key, value))) put(key, value)
        }
    }

    private fun checksum(lines: List<String>) = java.util.zip.CRC32().apply {
        lines.forEach { update((it + "\n").toByteArray()) }
    }.value

    fun encode(values: Map<String, Any>): String {
        val lines = values.toSortedMap().mapNotNull { (key, value) ->
            val text = when (kind(key)) {
                ValueKind.TEXT -> "s" to enc(value as? String ?: return@mapNotNull null)
                ValueKind.FLAG -> "b" to (value as? Boolean ?: return@mapNotNull null).toString()
                ValueKind.NUMBER -> "i" to (value as? Int ?: return@mapNotNull null).toString()
                ValueKind.SET -> "t" to encList((value as? Set<*> ?: return@mapNotNull null).filterIsInstance<String>().sorted())
                null -> return@mapNotNull null
            }
            "${text.first},${enc(key)},${text.second}"
        }
        // the last line shows that nothing was cut off or changed
        return (listOf(HEADER) + lines + "end,${lines.size},${checksum(lines)}").joinToString("\n", postfix = "\n")
    }

    /** Version 1 files (0.13) have no last line. Unknown keys are counted and skipped. */
    fun read(text: String, allowPrivate: Boolean = false): BackupRead {
        if (text.length > MAX_CHARS) return BackupRead.Refused("The file is too large to be a backup.")
        val all = text.lines().map { it.trimEnd() }
        val first = all.firstOrNull().orEmpty()
        if (!first.startsWith(PREFIX)) return BackupRead.Refused("That file is not a 2.55x Launcher backup.")
        val version = first.removePrefix(PREFIX).toIntOrNull()
            ?: return BackupRead.Refused("The backup's version number is damaged.")
        if (version > VERSION) return BackupRead.Refused("This backup was made by a newer version of the launcher.")
        if (version < 1) return BackupRead.Refused("This backup version is not supported.")
        var lines = all.drop(1).filter { it.isNotBlank() }
        if (version >= 2) {
            val end = lines.lastOrNull().orEmpty().split(',')
            lines = lines.dropLast(1)
            if (end.size != 3 || end[0] != "end" || end[1].toIntOrNull() != lines.size ||
                end[2].toLongOrNull() != checksum(lines)
            ) return BackupRead.Refused("The backup is incomplete or damaged.")
        }
        val values = mutableMapOf<String, Any>()
        var skipped = 0
        lines.forEach { line ->
            val ok = runCatching {
                val (type, rawKey, raw) = line.split(',', limit = 3)
                val key = dec(rawKey)
                val value: Any = when (kind(key)) {
                    ValueKind.TEXT -> { require(type == "s"); dec(raw) }
                    ValueKind.FLAG -> { require(type == "b"); raw.toBooleanStrict() }
                    ValueKind.NUMBER -> { require(type == "i"); raw.toInt() }
                    ValueKind.SET -> { require(type == "t"); decList(raw).toSet() }
                    null -> error("unknown key")
                }
                require(allowPrivate || !private(key, value))
                values[key] = value
            }.isSuccess
            if (!ok) skipped++
        }
        return BackupRead.Ok(Backup(values, skipped))
    }

    fun decode(text: String): Backup? = (read(text) as? BackupRead.Ok)?.backup
}

sealed interface BackupRead {
    data class Ok(val backup: Backup) : BackupRead
    data class Refused(val reason: String) : BackupRead
}

data class Backup(val values: Map<String, Any>, val skipped: Int = 0) {
    val groups get() = BackupGroup.entries.filter { g -> values.keys.any { BackupFormat.group(it) == g } }

    /** A line per group for the preview screen. */
    fun describe(group: BackupGroup): String {
        fun text(key: String) = values[key] as? String ?: ""
        fun many(n: Int, word: String) = "$n $word${if (n == 1) "" else "s"}"
        return when (group) {
            BackupGroup.SETTINGS -> many(text("favorites").split('\n').count { it.isNotEmpty() }, "favorite") + ", " +
                many((values["hidden"] as? Set<*>)?.size ?: 0, "hidden app")
            BackupGroup.HOME -> Layout.decode(values["layout"] as? String).let {
                many(it.pages, "page") + ", " + many(it.items.size, "item")
            }
            BackupGroup.LIBRARY -> (values["library"] as? String)?.let(Library::decode)?.let {
                many(it.folders.size, "drawer folder") + ", " + many(it.categories.size, "category entry") +
                    ", " + many(it.tabs.size, "tab")
            } ?: "Drawer settings"
            BackupGroup.ICONS -> many(values.keys.count { it.startsWith("icon.") }, "per-app choice")
            BackupGroup.GESTURES -> many(GestureConfiguration.decode(text("gestures")).changes.size, "changed gesture")
            BackupGroup.WALLPAPER -> many((values["favoriteWallpapers"] as? Set<*>)?.size ?: 0, "favorite wallpaper")
            BackupGroup.MODES -> ProductivityConfiguration.decode(text("productivity")).let {
                many(it.pageNames.size, "productivity page") + ", " + many(it.folders.size, "folder")
            }
            BackupGroup.NOTES -> many(decodeTodos(text("todos")).size, "task") + ", " +
                many(decodeNotes(text("notes")).size, "note")
        }
    }
}

/**
 * The changes restoring [backup] makes to [current]: keys to remove, then values to write.
 * Groups not chosen are untouched, and so are this device's gallery icons and widgets.
 */
data class RestoreManager(val remove: Set<String>, val write: Map<String, Any>) {
    companion object {
        fun plan(current: Map<String, Any?>, backup: Backup, groups: Set<BackupGroup>): RestoreManager {
            val chosen = groups.filter { it in backup.groups }.toSet()
            val write = backup.values.filterKeys {
                BackupFormat.group(it) in chosen && !BackupFormat.private(it, current[it])
            }.toMutableMap()
            val remove = current.keys.filter {
                BackupFormat.group(it) in chosen && it !in write && !BackupFormat.private(it, current[it])
            }.toSet()
            (write["layout"] as? String)?.let {
                write["layout"] = keepWidgets(Layout.decode(current["layout"] as? String), Layout.decode(it)).encode()
            }
            return RestoreManager(remove, write)
        }

        /** Puts the chosen groups back exactly as the rollback copy has them, device pictures included. */
        fun rollback(current: Map<String, Any?>, saved: Backup, groups: Set<BackupGroup>): RestoreManager {
            val write = saved.values.filterKeys { BackupFormat.group(it) in groups }.toMutableMap()
            val remove = current.keys.filter { BackupFormat.group(it) in groups && it !in write }.toSet()
            (write["layout"] as? String)?.let {
                write["layout"] = keepWidgets(Layout.decode(current["layout"] as? String), Layout.decode(it)).encode()
            }
            return RestoreManager(remove, write)
        }

        /** Widget ids only work on the device that made them, so this device's widgets are kept instead. */
        fun keepWidgets(mine: Layout, restored: Layout): Layout {
            var result = restored.copy(items = restored.items.filterValues { it !is Entry.Widget })
            mine.items.forEach { (slot, entry) ->
                if (entry is Entry.Widget) {
                    val fitted = entry.copy(w = minOf(entry.w, result.cols), h = minOf(entry.h, result.rows))
                    result = if (result.canPlace(slot, fitted)) result.put(slot, fitted) else result.add(fitted)
                }
            }
            return result
        }
    }
}
