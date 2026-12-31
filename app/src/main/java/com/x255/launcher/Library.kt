package com.x255.launcher

/** A group of applications. Independent of tabs. */
data class Category(val id: String, val name: String, val icon: String = "", val apps: Set<String> = emptySet())

/** A navigation destination in the drawer. Shows the apps of its categories. */
data class Tab(
    val id: String, val name: String, val icon: String = "",
    val categories: List<String> = emptyList(), val hidden: Boolean = false
) {
    val builtIn get() = id == ALL || id == FAVORITES || id == SYSTEM || id.startsWith("auto:")

    companion object {
        const val ALL = "all"
        const val FAVORITES = "fav"
        const val SYSTEM = "system"
        val defaults = listOf(Tab(ALL, "All"), Tab(FAVORITES, "Favorites")) +
            listOf("Games", "Social", "Productivity", "Photos", "Media", "News", "Maps").map { Tab("auto:$it", it) } +
            Tab(SYSTEM, "System")
    }
}

enum class FolderStyle(val title: String) { POPUP("Popup"), EXPANDED("Expanded"), GRID("Grid"), FULL("Full screen") }

/** A drawer folder. Separate from home-screen folders (Entry.Folder). */
data class DrawerFolder(
    val id: String, val name: String, val icon: String = "", val apps: List<String> = emptyList(),
    val color: Int = 0, val shape: IconShape = IconShape.ROUNDED, val columns: Int = 4,
    val anim: Anim = Anim.SCALE, val style: FolderStyle = FolderStyle.POPUP,
    val tabs: Set<String> = emptySet(), val categories: Set<String> = emptySet(),
    val opacity: Int = 100, val corner: Int = 24, val speed: Int = 100
) {
    val key get() = "folder:$id"
}

data class Library(
    val categories: List<Category> = emptyList(),
    val tabs: List<Tab> = Tab.defaults,
    val folders: List<DrawerFolder> = emptyList(),
    val defaultTab: String = Tab.ALL,
    val nextId: Int = 1
) {
    fun category(id: String) = categories.find { it.id == id }
    fun tab(id: String) = tabs.find { it.id == id }
    fun folder(id: String) = folders.find { it.id == id }

    fun canNameCategory(name: String, except: String? = null) =
        name.isNotBlank() && categories.none { it.id != except && it.name.equals(name.trim(), true) }
    fun canNameTab(name: String, except: String? = null) =
        name.isNotBlank() && tabs.none { it.id != except && it.name.equals(name.trim(), true) }

    fun addCategory(name: String) =
        copy(categories = categories + Category("c$nextId", name.trim()), nextId = nextId + 1)
    fun update(c: Category) = copy(categories = categories.map { if (it.id == c.id) c else it })
    fun deleteCategory(id: String) = copy(
        categories = categories.filterNot { it.id == id },
        tabs = tabs.map { it.copy(categories = it.categories - id) },
        folders = folders.map { it.copy(categories = it.categories - id) })
    fun moveCategory(id: String, by: Int) = copy(categories = moved(categories, categories.indexOfFirst { it.id == id }, by))

    fun addTab(name: String) = copy(tabs = tabs + Tab("t$nextId", name.trim()), nextId = nextId + 1)
    fun update(t: Tab) = copy(tabs = tabs.map { if (it.id == t.id) t else it })
    fun deleteTab(id: String): Library {
        if (tab(id)?.builtIn != false) return this
        return copy(tabs = tabs.filterNot { it.id == id },
            folders = folders.map { it.copy(tabs = it.tabs - id) },
            defaultTab = if (defaultTab == id) Tab.ALL else defaultTab)
    }
    fun moveTab(id: String, by: Int) = copy(tabs = moved(tabs, tabs.indexOfFirst { it.id == id }, by))

    fun addFolder(name: String, apps: List<String> = emptyList()) = copy(
        folders = folders + DrawerFolder("f$nextId", name.trim().ifEmpty { "Folder" }, apps = apps.distinct()),
        nextId = nextId + 1)
    fun update(f: DrawerFolder) = copy(folders = folders.map { if (it.id == f.id) f else it })
    /** The apps stay installed and reappear in the drawer. */
    fun deleteFolder(id: String) = copy(folders = folders.filterNot { it.id == id })

    fun without(pkg: String): Library {
        fun gone(key: String) = key.substringBefore('/') == pkg
        return copy(categories = categories.map { c -> c.copy(apps = c.apps.filterNot(::gone).toSet()) },
            folders = folders.map { f -> f.copy(apps = f.apps.filterNot(::gone)) })
    }

    /** Whether an app belongs to a tab. [system] and [group] describe the app. */
    fun inTab(tab: Tab, key: String, favorite: Boolean, system: Boolean, group: String?): Boolean {
        val assigned = tab.categories.any { category(it)?.apps?.contains(key) == true }
        return assigned || when {
            tab.id == Tab.ALL -> true
            tab.id == Tab.FAVORITES -> favorite
            tab.id == Tab.SYSTEM -> system
            tab.id.startsWith("auto:") -> group == tab.id.removePrefix("auto:")
            else -> false
        }
    }

    fun foldersIn(tab: Tab) = folders.filter { f ->
        tab.id == Tab.ALL || tab.id in f.tabs || f.categories.any { it in tab.categories }
    }

    /** Hidden tabs are dropped, as are empty automatic tabs. Never returns an empty list. */
    fun visibleTabs(hasContent: (Tab) -> Boolean): List<Tab> {
        val result = tabs.filter { !it.hidden && (it.id == Tab.ALL || !it.builtIn || hasContent(it)) }
        return result.ifEmpty { listOf(tab(Tab.ALL) ?: Tab.defaults[0]) }
    }

    fun encode(): String = buildString {
        append("L1,").append(enc(defaultTab)).append(',').append(nextId).append('\n')
        categories.forEach { append("C,${enc(it.id)},${enc(it.name)},${enc(it.icon)},${encList(it.apps)}\n") }
        tabs.forEach {
            append("T,${enc(it.id)},${enc(it.name)},${enc(it.icon)},${encList(it.categories)},${it.hidden}\n")
        }
        folders.forEach {
            append("F,${enc(it.id)},${enc(it.name)},${enc(it.icon)},${encList(it.apps)},${it.color},${it.shape.name},")
            append("${it.columns},${it.anim.name},${it.style.name},${encList(it.tabs)},${encList(it.categories)},")
            append("${it.opacity},${it.corner},${it.speed}\n")
        }
    }

    companion object {
        /** A damaged line is skipped without losing the others. */
        fun decode(text: String): Library {
            val categories = mutableListOf<Category>()
            val tabs = mutableListOf<Tab>()
            val folders = mutableListOf<DrawerFolder>()
            var default = Tab.ALL
            var next = 1
            text.split('\n').forEach { line ->
                runCatching {
                    val x = line.split(',')
                    when (x[0]) {
                        "L1" -> { default = dec(x[1]); next = x[2].toInt() }
                        "C" -> categories += Category(dec(x[1]), dec(x[2]), dec(x[3]), decList(x[4]).toSet())
                        "T" -> tabs += Tab(dec(x[1]), dec(x[2]), dec(x[3]), decList(x[4]), x[5].toBoolean())
                        "F" -> folders += DrawerFolder(dec(x[1]), dec(x[2]), dec(x[3]), decList(x[4]), x[5].toInt(),
                            enumOr(x[6], IconShape.ROUNDED), x[7].toInt().coerceIn(2, 6), enumOr(x[8], Anim.SCALE),
                            enumOr(x[9], FolderStyle.POPUP), decList(x[10]).toSet(), decList(x[11]).toSet(),
                            // added in 0.12
                            x.getOrNull(12)?.toIntOrNull()?.coerceIn(20, 100) ?: 100,
                            x.getOrNull(13)?.toIntOrNull()?.coerceIn(0, 48) ?: 24,
                            x.getOrNull(14)?.toIntOrNull()?.coerceIn(50, 200) ?: 100)
                    }
                }
            }
            val all = tabs.distinctBy { it.id } + Tab.defaults.filter { d -> tabs.none { it.id == d.id } }
            // never reuse an id, even if the header line was lost
            val used = (categories.map { it.id } + all.map { it.id } + folders.map { it.id })
                .mapNotNull { it.drop(1).toIntOrNull() }.maxOrNull() ?: 0
            return Library(categories.distinctBy { it.id }, all, folders.distinctBy { it.id },
                default, maxOf(next, used + 1))
        }

        /** v0.10 stored "name,app;app" lines, each shown as a tab. Keep that look with separate records. */
        fun migrate(legacy: String?): Library =
            decodeLegacyCategories(legacy).fold(Library()) { library, (name, apps) ->
                val category = "c${library.nextId}"
                val tab = "t${library.nextId + 1}"
                library.copy(categories = library.categories + Category(category, name, apps = apps),
                    tabs = library.tabs + Tab(tab, name, categories = listOf(category)),
                    nextId = library.nextId + 2)
            }
    }
}

fun decodeLegacyCategories(text: String?): List<Pair<String, Set<String>>> =
    text.orEmpty().split('\n').mapNotNull { line ->
        runCatching {
            val name = dec(line.substringBefore(','))
            val apps = line.substringAfter(',', "").split(';').filter { it.isNotEmpty() }.toSet()
            if (name.isBlank()) null else name to apps
        }.getOrNull()
    }.distinctBy { it.first }

fun <T> moved(list: List<T>, index: Int, by: Int): List<T> {
    val to = index + by
    if (index !in list.indices || to !in list.indices) return list
    return list.toMutableList().also { it.add(to, it.removeAt(index)) }
}

inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
    enumValues<T>().find { it.name == name } ?: default
