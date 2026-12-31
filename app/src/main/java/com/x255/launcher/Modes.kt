package com.x255.launcher

enum class LauncherMode(val title: String, val summary: String) {
    CLASSIC("Classic", "Home pages with icons, folders, widgets, a dock and an app drawer."),
    PRODUCTIVITY("Productivity", "Sections for search, favorites, calendar, tasks, notes and widgets, on pages you arrange."),
    MINIMAL("Minimal", "One list of app names with favorites and A to Z navigation.")
}

/** The selected mode and the one before it. Each mode keeps its own settings, so switching changes nothing else. */
data class LauncherModeManager(
    val current: LauncherMode = LauncherMode.MINIMAL, val previous: LauncherMode? = null
) {
    fun switch(to: LauncherMode) = if (to == current) this else LauncherModeManager(to, current)
    fun back() = previous?.let(::switch) ?: this
}

enum class ModeTheme(val title: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }
enum class ClockStyle(val title: String) { SYSTEM("System format"), H12("12-hour"), H24("24-hour") }
enum class MinimalSort(val title: String) {
    AZ("A to Z"), ZA("Z to A"), MOST_USED("Most used"), RECENT("Recently used"), NEWEST("Recently installed");
    val needsUsage get() = this == MOST_USED || this == RECENT
    val alphabetical get() = this == AZ || this == ZA
}

/** A widget hosted inside Productivity or Minimal Mode. */
data class ModeWidget(val id: Int, val height: Int = 160)

fun encodeWidgets(list: List<ModeWidget>) = list.joinToString(";") { "${it.id}:${it.height}" }
fun decodeWidgets(text: String) = text.split(';').mapNotNull { part ->
    val id = part.substringBefore(':').toIntOrNull() ?: return@mapNotNull null
    ModeWidget(id, (part.substringAfter(':', "").toIntOrNull() ?: 160).coerceIn(60, 480))
}.distinctBy { it.id }

data class MinimalConfiguration(
    val icons: Boolean = true, val iconSize: Int = 40, val textSize: Int = 20, val spacing: Int = 10,
    val font: LabelFont = LabelFont.DEFAULT, val textColor: Int = 0, val accent: Int = 0,
    val wallpaper: Boolean = true, val backgroundColor: Int = 0, val image: String = "", val dim: Int = 35,
    val theme: ModeTheme = ModeTheme.DARK,
    val clock: Boolean = true, val date: Boolean = true, val clockSize: Int = 48,
    val clockStyle: ClockStyle = ClockStyle.SYSTEM, val centerClock: Boolean = false,
    val showFavorites: Boolean = true, val favoriteCount: Int = 8, val frequentCount: Int = 0,
    val sort: MinimalSort = MinimalSort.AZ, val rail: Boolean = true, val railLeft: Boolean = false,
    val oneHanded: Int = 0
) {
    fun encode() = encodeMap(mapOf(
        "icons" to icons, "iconSize" to iconSize, "textSize" to textSize, "spacing" to spacing, "font" to font.name,
        "textColor" to textColor, "accent" to accent, "wallpaper" to wallpaper, "backgroundColor" to backgroundColor,
        "image" to image, "dim" to dim, "theme" to theme.name, "clock" to clock, "date" to date,
        "clockSize" to clockSize, "clockStyle" to clockStyle.name, "centerClock" to centerClock,
        "showFavorites" to showFavorites, "favoriteCount" to favoriteCount, "frequentCount" to frequentCount,
        "sort" to sort.name, "rail" to rail, "railLeft" to railLeft, "oneHanded" to oneHanded))

    companion object {
        fun decode(text: String): MinimalConfiguration {
            val f = Fields(text)
            val d = MinimalConfiguration()
            return MinimalConfiguration(
                f.flag("icons", true), f.int("iconSize", d.iconSize, 24..64), f.int("textSize", d.textSize, 14..40),
                f.int("spacing", d.spacing, 0..32), f.choice("font", d.font), f.int("textColor", 0),
                f.int("accent", 0), f.flag("wallpaper", true), f.int("backgroundColor", 0), f.text("image", ""),
                f.int("dim", d.dim, 0..90), f.choice("theme", d.theme), f.flag("clock", true), f.flag("date", true),
                f.int("clockSize", d.clockSize, 24..96), f.choice("clockStyle", d.clockStyle),
                f.flag("centerClock", false), f.flag("showFavorites", true),
                f.int("favoriteCount", d.favoriteCount, 1..100), f.int("frequentCount", 0, 0..8),
                f.choice("sort", d.sort), f.flag("rail", true), f.flag("railLeft", false),
                f.int("oneHanded", 0, 0..50))
        }
    }
}

enum class Section(val title: String) {
    CLOCK("Clock and date"), SEARCH("Search bar"), FAVORITES("Favorites"), SHORTCUTS("Shortcuts and folders"),
    FREQUENT("Frequently used"), CALENDAR("Upcoming events"), TODO("To-do list"), NOTES("Notes"),
    FEED("Activity feed"), WIDGETS("Widgets")
}

/** [half] shares a row with another half-width section; a [height] of 0 means as tall as needed. */
data class SectionSlot(
    val section: Section, val page: Int = 0, val enabled: Boolean = true, val half: Boolean = false,
    val height: Int = 0
)

/** A folder in Productivity Mode, separate from Classic and drawer folders. */
data class ModeFolder(val id: String, val name: String, val apps: List<String> = emptyList())

data class ProductivityConfiguration(
    val pageNames: List<String> = listOf("Home", "Today"),
    val sections: List<SectionSlot> = defaultSections,
    val shortcuts: List<String> = emptyList(), // app keys and "folder:id"
    val folders: List<ModeFolder> = emptyList(),
    val dock: List<String> = emptyList(), val showDock: Boolean = true,
    val theme: ModeTheme = ModeTheme.SYSTEM, val accent: Int = 0, val cardOpacity: Int = 88, val corner: Int = 20,
    val columns: Int = 4, val iconSize: Int = 44, val labels: Boolean = true,
    val wallpaper: Boolean = true, val backgroundColor: Int = 0, val image: String = "", val dim: Int = 30,
    val nextFolder: Int = 1
) {
    fun sectionsOn(page: Int) = sections.filter { it.enabled && it.page == page }.map { it.section }
    fun toggle(section: Section, on: Boolean) =
        copy(sections = sections.map { if (it.section == section) it.copy(enabled = on) else it })
    fun moveToPage(section: Section, page: Int) = copy(
        sections = sections.map { if (it.section == section) it.copy(page = page.coerceIn(0, pageNames.lastIndex)) else it })

    /** Moves a section before or after its neighbour on the same page. */
    fun move(section: Section, by: Int): ProductivityConfiguration {
        val from = sections.indexOfFirst { it.section == section }
        if (from < 0) return this
        val same = sections.indices.filter { sections[it].page == sections[from].page }
        val to = same.getOrNull(same.indexOf(from) + by) ?: return this
        val next = sections.toMutableList()
        next[from] = sections[to]
        next[to] = sections[from]
        return copy(sections = next)
    }

    /** Drag and drop: [dragged] takes the place, and the page, of [target]. */
    fun reorder(dragged: Section, target: Section): ProductivityConfiguration {
        val from = sections.indexOfFirst { it.section == dragged }
        val to = sections.indexOfFirst { it.section == target }
        if (from < 0 || to < 0 || from == to) return this
        val next = sections.toMutableList()
        val moving = next.removeAt(from).copy(page = sections[to].page)
        next.add(to, moving)
        return copy(sections = next)
    }

    fun resize(section: Section, half: Boolean, height: Int) = copy(sections = sections.map {
        if (it.section != section) it
        else it.copy(half = half, height = if (height <= 0) 0 else height.coerceIn(MIN_HEIGHT, MAX_HEIGHT))
    })

    /** The sections of a page as rows: two half-width neighbours share one. */
    fun rows(page: Int): List<List<SectionSlot>> {
        val rows = mutableListOf<MutableList<SectionSlot>>()
        sections.filter { it.enabled && it.page == page }.forEach { slot ->
            val last = rows.lastOrNull()
            if (slot.half && last != null && last.size == 1 && last[0].half) last.add(slot)
            else rows.add(mutableListOf(slot))
        }
        return rows
    }

    /** Looks and arrangement go back to the start; pages, shortcuts, folders and dock apps stay. */
    fun resetLook(): ProductivityConfiguration = ProductivityConfiguration(
        pageNames = pageNames, shortcuts = shortcuts, folders = folders, dock = dock, nextFolder = nextFolder,
        sections = defaultSections.map { it.copy(page = it.page.coerceAtMost(pageNames.lastIndex)) })

    fun addPage(name: String) =
        if (pageNames.size >= MAX_PAGES) this else copy(pageNames = pageNames + name.ifBlank { "Page" })
    fun renamePage(index: Int, name: String) =
        copy(pageNames = pageNames.mapIndexed { i, old -> if (i == index) name else old })
    /** Sections of a removed page move to the one before it. */
    fun removePage(index: Int): ProductivityConfiguration {
        if (pageNames.size <= 1 || index !in pageNames.indices) return this
        return copy(pageNames = pageNames.filterIndexed { i, _ -> i != index },
            sections = sections.map {
                if (it.page >= index && it.page > 0) it.copy(page = it.page - 1) else it
            })
    }

    fun addFolder(name: String): ProductivityConfiguration {
        val id = "p$nextFolder"
        return copy(folders = folders + ModeFolder(id, name.ifBlank { "Folder" }),
            shortcuts = shortcuts + "folder:$id", nextFolder = nextFolder + 1)
    }
    fun update(folder: ModeFolder) = copy(folders = folders.map { if (it.id == folder.id) folder else it })
    /** The apps stay installed. */
    fun deleteFolder(id: String) =
        copy(folders = folders.filterNot { it.id == id }, shortcuts = shortcuts - "folder:$id")
    fun takeOut(id: String, key: String): ProductivityConfiguration {
        val folder = folders.find { it.id == id } ?: return this
        return update(folder.copy(apps = folder.apps - key))
            .let { it.copy(shortcuts = (it.shortcuts + key).distinct()) }
    }

    /** Replaces the chosen apps and leaves folders where they are. */
    fun chooseShortcuts(apps: List<String>) = copy(
        shortcuts = shortcuts.filter { it.startsWith("folder:") || it in apps } +
            apps.filter { it !in shortcuts })

    fun without(pkg: String): ProductivityConfiguration {
        fun gone(key: String) = key.substringBefore('/') == pkg
        return copy(shortcuts = shortcuts.filterNot(::gone), dock = dock.filterNot(::gone),
            folders = folders.map { it.copy(apps = it.apps.filterNot(::gone)) })
    }

    fun encode(): String = encodeMap(mapOf(
        "pages" to encList(pageNames),
        "sections" to sections.joinToString(";") { "${it.section.name}:${it.page}:${it.enabled}:${it.half}:${it.height}" },
        "shortcuts" to encList(shortcuts),
        "folders" to folders.joinToString("\n") { "${enc(it.id)},${enc(it.name)},${encList(it.apps)}" },
        "dock" to encList(dock), "showDock" to showDock, "theme" to theme.name, "accent" to accent,
        "cardOpacity" to cardOpacity, "corner" to corner, "columns" to columns, "iconSize" to iconSize,
        "labels" to labels, "wallpaper" to wallpaper, "backgroundColor" to backgroundColor, "image" to image,
        "dim" to dim, "nextFolder" to nextFolder))

    companion object {
        const val MAX_PAGES = 5
        const val MAX_DOCK = 6
        const val MIN_HEIGHT = 80
        const val MAX_HEIGHT = 600

        val defaultSections = listOf(
            SectionSlot(Section.CLOCK), SectionSlot(Section.SEARCH), SectionSlot(Section.FAVORITES),
            SectionSlot(Section.SHORTCUTS), SectionSlot(Section.FREQUENT), SectionSlot(Section.CALENDAR, 1),
            SectionSlot(Section.TODO, 1), SectionSlot(Section.NOTES, 1), SectionSlot(Section.FEED, 1),
            SectionSlot(Section.WIDGETS, 0))

        fun decode(text: String): ProductivityConfiguration {
            val f = Fields(text)
            val d = ProductivityConfiguration()
            val pages = decList(f.text("pages", "")).take(MAX_PAGES).ifEmpty { d.pageNames }
            val stored = f.text("sections", "").split(';').mapNotNull { part ->
                runCatching {
                    val x = part.split(':')
                    val height = x.getOrNull(4)?.toIntOrNull() ?: 0 // half and height are new in 0.14
                    SectionSlot(Section.valueOf(x[0]), x[1].toInt().coerceIn(0, pages.lastIndex), x[2].toBoolean(),
                        x.getOrNull(3).toBoolean(), if (height <= 0) 0 else height.coerceIn(MIN_HEIGHT, MAX_HEIGHT))
                }.getOrNull()
            }.distinctBy { it.section }
            // sections added by a later version appear without disturbing the saved order
            val sections = stored + defaultSections.filter { new -> stored.none { it.section == new.section } }
                .map { it.copy(page = it.page.coerceAtMost(pages.lastIndex)) }
            val folders = f.text("folders", "").split('\n').mapNotNull { line ->
                runCatching {
                    val (id, name, apps) = line.split(',')
                    ModeFolder(dec(id), dec(name), decList(apps))
                }.getOrNull()
            }.distinctBy { it.id }
            val used = folders.mapNotNull { it.id.drop(1).toIntOrNull() }.maxOrNull() ?: 0
            return ProductivityConfiguration(
                pages, sections, decList(f.text("shortcuts", "")).distinct(), folders,
                decList(f.text("dock", "")).distinct().take(MAX_DOCK), f.flag("showDock", true),
                f.choice("theme", d.theme), f.int("accent", 0), f.int("cardOpacity", d.cardOpacity, 20..100),
                f.int("corner", d.corner, 0..40), f.int("columns", d.columns, 3..6),
                f.int("iconSize", d.iconSize, 24..64), f.flag("labels", true), f.flag("wallpaper", true),
                f.int("backgroundColor", 0), f.text("image", ""), f.int("dim", d.dim, 0..90),
                maxOf(f.int("nextFolder", 1), used + 1))
        }
    }
}

data class Todo(val id: Long, val text: String, val done: Boolean = false)
data class Note(val id: Long, val title: String, val body: String = "", val updated: Long = 0)

fun encodeTodos(list: List<Todo>) = list.joinToString("\n") { "${it.id},${it.done},${enc(it.text)}" }
fun decodeTodos(text: String) = text.split('\n').mapNotNull { line ->
    runCatching {
        val (id, done, body) = line.split(',')
        Todo(id.toLong(), dec(body), done.toBoolean())
    }.getOrNull()
}.distinctBy { it.id }

fun encodeNotes(list: List<Note>) =
    list.joinToString("\n") { "${it.id},${it.updated},${enc(it.title)},${enc(it.body)}" }
fun decodeNotes(text: String) = text.split('\n').mapNotNull { line ->
    runCatching {
        val (id, updated, title, body) = line.split(',')
        Note(id.toLong(), dec(title), dec(body), updated.toLong())
    }.getOrNull()
}.distinctBy { it.id }

fun nextId(ids: List<Long>) = (ids.maxOrNull() ?: 0L) + 1
