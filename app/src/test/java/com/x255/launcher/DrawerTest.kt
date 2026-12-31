package com.x255.launcher

import org.junit.Assert.*
import org.junit.Test

class DrawerTest {
    @Test fun migratesCategoriesAndAssignments() {
        val l = Library.migrate("Work%2C+play,a/x;b/y\nEmpty,\n\nWork%2C+play,c/z")
        assertEquals(listOf("Work, play", "Empty"), l.categories.map { it.name })
        assertEquals(setOf("a/x", "b/y"), l.categories[0].apps)
        val tab = l.tabs.first { it.name == "Work, play" }
        assertEquals(listOf(l.categories[0].id), tab.categories)
        assertTrue(l.inTab(tab, "a/x", favorite = false, system = false, group = null))
        assertFalse(l.inTab(tab, "c/z", favorite = false, system = false, group = null))
    }
    @Test fun libraryRoundTrip() {
        var l = Library().addCategory("A;B,=\n").addTab("T").addFolder("F", listOf("a/x", "b/y"))
        val f = l.folders[0].copy(icon = "★", color = -5, shape = IconShape.CIRCLE, columns = 3,
            anim = Anim.ZOOM, style = FolderStyle.FULL, tabs = setOf(l.tabs.last().id),
            categories = setOf(l.categories[0].id))
        l = l.update(f).copy(defaultTab = l.tabs.last().id)
        assertEquals(l, Library.decode(l.encode()))
        assertEquals(l, Library.decode(l.encode() + "F,broken\n"))
    }
    @Test fun idsStayUnique() {
        val l = Library.decode("C,c7,Name,,\n")
        assertEquals("c8", l.addCategory("Next").categories.last().id)
    }
    @Test fun deletingCleansReferences() {
        var l = Library().addCategory("C").addTab("T")
        val category = l.categories[0].id
        val tab = l.tabs.last().id
        l = l.update(l.tabs.last().copy(categories = listOf(category))).addFolder("F", listOf("a/x"))
        l = l.update(l.folders[0].copy(tabs = setOf(tab), categories = setOf(category))).copy(defaultTab = tab)
        l = l.deleteCategory(category).deleteTab(tab)
        assertEquals(Tab.ALL, l.defaultTab)
        assertTrue(l.folders[0].tabs.isEmpty() && l.folders[0].categories.isEmpty())
        assertEquals(l, l.deleteTab(Tab.ALL))
    }
    @Test fun foldersAndTabs() {
        var l = Library().addCategory("C").addTab("T")
        val tab = l.tabs.last().copy(categories = listOf(l.categories[0].id))
        l = l.update(tab).addFolder("F").run { update(folders[0].copy(categories = setOf(categories[0].id))) }
        assertEquals(1, l.foldersIn(tab).size)
        assertEquals(0, l.foldersIn(l.tab(Tab.FAVORITES)!!).size)
    }
    @Test fun tabsNeverEmpty() {
        val l = Library(tabs = Tab.defaults.map { it.copy(hidden = true) })
        assertEquals(listOf(Tab.ALL), l.visibleTabs { true }.map { it.id })
    }
    @Test fun uninstall() {
        val l = Library().addFolder("F", listOf("a/x", "b/y")).without("a")
        assertEquals(listOf("b/y"), l.folders[0].apps)
    }
    @Test fun settingsRoundTripAndLimits() {
        val s = DrawerSettings(style = DrawerStyle.PAGES, sort = DrawerSort.MANUAL, cols = 7, labelColor = -1,
            anim = Anim.NONE, history = false)
        assertEquals(s, DrawerSettings.decode(s.encode()))
        assertEquals(12, DrawerSettings.decode("cols=99\njunk").cols)
        val a = IconAppearance(IconShape.CUSTOM, 80, 10, -3, true, "content://a/b?c=1")
        assertEquals(a, IconAppearance.decode(a.encode()))
    }
    @Test fun settingsMigration() {
        val s = DrawerSettings.migrate(style = 2, sort = 2, cols = 6, rows = 4, icon = 64, labels = false)
        assertEquals(listOf(DrawerStyle.LIST, DrawerSort.NEWEST, 6, 4, 64, false),
            listOf(s.style, s.sort, s.cols, s.rows, s.iconSize, s.labels))
    }
    @Test fun iconChoices() {
        assertEquals(IconChoice.Inherit, IconChoice.decode(null))
        assertEquals(IconChoice.Original, IconChoice.decode("original"))
        assertEquals(IconChoice.FromPack("p.k", "name"), IconChoice.decode("p.k|name"))
        val picture = IconChoice.Picture("content://x/y|z")
        assertEquals(picture, IconChoice.decode(picture.encode()))
    }
    @Test fun sorting() {
        val items = listOf("a", "b", "c")
        fun by(sort: DrawerSort) = sortItems(items, sort, { it }, { if (it == "b") 2 else 1 },
            { if (it == "c") 5 else 0 }, { if (it == "b") 9L else 0L }, listOf("c", "a"))
        assertEquals(listOf("c", "b", "a"), by(DrawerSort.ZA))
        assertEquals(listOf("b", "a", "c"), by(DrawerSort.NEWEST))
        assertEquals(listOf("c", "a", "b"), by(DrawerSort.MOST_USED))
        assertEquals(listOf("b", "a", "c"), by(DrawerSort.RECENT))
        assertEquals(listOf("c", "a", "b"), by(DrawerSort.MANUAL))
    }
    @Test fun reorderKeepsOtherItems() {
        val full = listOf("a", "x", "b", "y", "c")
        assertEquals(listOf("c", "x", "a", "y", "b"), reorderWithin(full, listOf("a", "b", "c"), "c", "a"))
        assertEquals(full, reorderWithin(full, listOf("a", "b"), "a", "missing"))
    }
    @Test fun sessions() = assertEquals(mapOf("a" to 2, "b" to 1), countSessions(listOf("a", "a", "b", "a")))
    @Test fun searchRanking() {
        val docs = listOf(SearchDoc("1", "Google Maps", "g.maps"), SearchDoc("2", "Mapper", "m"),
            SearchDoc("3", "Other", "o", categories = listOf("Maps")), SearchDoc("4", "Clock", "c"))
        assertEquals(listOf("2", "1", "3"), search(docs, "map"))
        assertEquals(emptyList<String>(), search(docs, " "))
        assertEquals(0..2, matchRange("Éclair", "ecl"))
    }
    @Test fun history() {
        assertEquals(listOf("Mail", "maps"), remembered(listOf("maps", "mail"), " Mail "))
        assertEquals(10, (1..20).fold(emptyList<String>()) { h, i -> remembered(h, "$i") }.size)
    }
    @Test fun appFilter() {
        val b = AppFilterBuilder()
        b.tag("item", mapOf("component" to "ComponentInfo{a/.M}", "drawable" to "one"))
        b.tag("item", mapOf("component" to "ComponentInfo{a/a.M}", "drawable" to "two"))
        b.tag("item", mapOf("component" to "ComponentInfo{b/b.M}", "drawable" to "bad name"))
        b.tag("iconback", mapOf("img2" to "back2", "img1" to "back1"))
        b.tag("scale", mapOf("factor" to "0.75"))
        b.tag("calendar", mapOf("component" to "ComponentInfo{c/c.M}", "prefix" to "cal_"))
        val f = b.build()
        assertEquals(mapOf("a/a.M" to "one"), f.map)
        assertEquals(listOf("back1", "back2"), f.backs)
        assertEquals(1, f.skipped)
        assertEquals(0.75f, f.scale, 0f)
        assertEquals("cal_", f.calendars["c/c.M"])
    }
    @Test fun clockLevels() {
        val c = ClockSpec(0, 1, 2, 10, 10, 0)
        assertEquals(0, c.hourLevel(10, 0))
        assertEquals(0, c.minuteLevel(0, 10))
    }
    @Test fun aspect() = assertEquals(100 to 50, fitSize(200, 100, 100))
    @Test fun colors() {
        assertEquals(-65536, parseColor("#FF0000"))
        assertNull(parseColor("red"))
    }
    @Test fun motionEndsAtRest() =
        Anim.entries.forEach { assertEquals(Frame(1f, 1f, 0f), frame(it, 1f)) }
}
