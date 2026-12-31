package com.x255.launcher

import org.junit.Assert.*
import org.junit.Test

class ModesTest {
    @Test fun switchingRemembersTheLastMode() {
        val m = LauncherModeManager(LauncherMode.CLASSIC).switch(LauncherMode.MINIMAL)
        assertEquals(LauncherMode.CLASSIC, m.previous)
        assertEquals(LauncherMode.CLASSIC, m.back().current)
        assertEquals(m, m.switch(LauncherMode.MINIMAL))
    }

    @Test fun configurationsSurviveSaving() {
        val minimal = MinimalConfiguration(icons = false, textSize = 30, sort = MinimalSort.ZA, image = "color:#ff")
        assertEquals(minimal, MinimalConfiguration.decode(minimal.encode()))
        val p = ProductivityConfiguration(shortcuts = listOf("a/b"), dock = listOf("c/d"))
            .addFolder("Work, = ;").addPage("Third").moveToPage(Section.NOTES, 2).toggle(Section.FEED, false)
        assertEquals(p, ProductivityConfiguration.decode(p.encode()))
        assertEquals(ProductivityConfiguration(), ProductivityConfiguration.decode(""))
        assertEquals(MinimalConfiguration(), MinimalConfiguration.decode(""))
    }

    @Test fun pagesAndSectionsRearrange() {
        val p = ProductivityConfiguration()
        assertEquals(Section.SEARCH, p.move(Section.SEARCH, -1).sectionsOn(0).first())
        assertEquals(p, p.move(Section.CLOCK, -1))
        val removed = p.removePage(1)
        assertEquals(1, removed.pageNames.size)
        assertTrue(Section.TODO in removed.sectionsOn(0))
        assertEquals(p.sections.size, removed.sections.size)
    }

    @Test fun modeFoldersKeepApps() {
        val p = ProductivityConfiguration().addFolder("F").let { it.update(it.folders[0].copy(apps = listOf("a/x", "b/y"))) }
        assertEquals(listOf("folder:p1", "a/x"), p.takeOut("p1", "a/x").shortcuts)
        assertEquals(listOf("b/y"), p.without("a").folders[0].apps)
        assertTrue(p.deleteFolder("p1").shortcuts.isEmpty())
        assertEquals(listOf("folder:p1", "c/z"), p.chooseShortcuts(listOf("c/z")).shortcuts)
    }

    @Test fun tasksNotesAndWidgets() {
        val todos = listOf(Todo(1, "a,b\nc", true))
        assertEquals(todos, decodeTodos(encodeTodos(todos)))
        val notes = listOf(Note(2, "t", "line\nline", 5))
        assertEquals(notes, decodeNotes(encodeNotes(notes)))
        assertEquals(listOf(ModeWidget(3, 60)), decodeWidgets("3:1;x;3:200"))
    }

    private fun item(title: String, source: SearchSource = SearchSource.APPS, vararg words: String) =
        SearchItem(source, title, title, keywords = words.toList())

    @Test fun exactMatchesComeFirst() {
        val search = UnifiedSearchManager(listOf(item("Google Maps"), item("Mapsme"), item("Maps"), item("Bitmaps"),
            item("Other", SearchSource.APPS, "com.maps.x")))
        assertEquals(listOf("Maps", "Mapsme", "Google Maps", "Bitmaps", "Other"), search.search("maps").map { it.title })
        assertTrue(search.search("  ").isEmpty())
    }

    @Test fun sourcesCanBeChosenAndFavoritesAreNotRepeated() {
        val search = UnifiedSearchManager(listOf(item("Camera"), item("Camera", SearchSource.FAVORITES),
            item("Camera settings", SearchSource.SETTINGS)))
        assertEquals(2, search.search("cam").size)
        assertEquals(1, search.search("cam", setOf(SearchSource.SETTINGS)).size)
        assertEquals(2, moveSelection(2, 1, 3))
        assertEquals(0, moveSelection(0, -1, 0))
    }

    @Test fun searchStaysQuickWithManyApps() {
        val search = UnifiedSearchManager((1..2000).map { item("Application number $it") })
        assertEquals(60, search.search("number").size)
    }

    @Test fun badgeCountsIgnoreOngoingAndSummaries() {
        val counts = countsFor(listOf(
            Posted("a", 0, false, false, true), Posted("a", 3, false, false, true), Posted("a", 0, false, true, true),
            Posted("b", 0, true, false, true), Posted("c", 0, false, true, true), Posted("d", 0, false, false, false)))
        assertEquals(mapOf("a" to 4, "c" to 1), counts)
    }

    @Test fun badgeRules() {
        val off = BadgeConfiguration()
        assertNull(off.text("a", 5, BadgeSurface.HOME))
        val on = BadgeConfiguration(enabled = true, dock = BadgeStyle(numbers = true)).set("b", AppBadge.OFF)
        assertEquals("", on.text("a", 5, BadgeSurface.HOME))
        assertEquals("99+", on.text("a", 500, BadgeSurface.DOCK))
        assertNull(on.text("b", 5, BadgeSurface.DOCK))
        assertNull(on.text("a", 0, BadgeSurface.DOCK))
        assertEquals("5", on.set("a", AppBadge.NUMBER).text("a", 5, BadgeSurface.HOME))
        assertEquals(on, BadgeConfiguration.decode(on.encode()))
    }

    @Test fun animationSettingsOverrideItemStyles() {
        val a = AnimationConfiguration(styles = mapOf(Motion.FOLDER to Anim.ZOOM), speed = 200)
        assertEquals(Anim.ZOOM, a.style(Motion.FOLDER, Anim.FADE))
        assertEquals(Anim.FADE, a.style(Motion.DRAWER, Anim.FADE))
        assertEquals(Anim.MINIMAL, a.copy(reduced = true).style(Motion.FOLDER, Anim.FADE))
        assertEquals(Anim.NONE, a.copy(off = true).style(Motion.FOLDER, Anim.FADE))
        assertEquals(200, a.combinedSpeed(150))
        assertEquals(a, AnimationConfiguration.decode(a.encode()))
        assertEquals(Frame(0.5f, 1f, 0f), intensify(Frame(0.5f, 0.8f, 0.3f), 0f))
        assertEquals(1f, pageFrame(PageMotion.DEPTH, 1f, 0f).scale)
    }

    @Test fun backupRoundTripLeavesOutPrivatePictures() {
        val all = mapOf<String, Any?>("favorites" to "a/b\nc/d", "hidden" to setOf("x/y"), "clock" to false,
            "icon.a/b" to "image|content://private", "icon.c/d" to "original", "pendingWidget" to 4,
            "searchHistory" to "secret", "notes" to "1,0,t,b")
        val chosen = BackupFormat.select(all, BackupGroup.entries.filter { !it.personal }.toSet())
        assertEquals(setOf("favorites", "hidden", "clock", "icon.c/d"), chosen.keys)
        val read = BackupFormat.decode(BackupFormat.encode(chosen))!!
        assertEquals(chosen, read.values)
        assertEquals("2 favorites, 1 hidden app", read.describe(BackupGroup.SETTINGS))
    }

    @Test fun badBackupsAreRefusedOrSkipped() {
        assertNull(BackupFormat.decode("hello"))
        val read = BackupFormat.decode("2.55x-backup,1\nb,favorites,true\ns,unknown,x\njunk\nb,clock,true\n")!!
        assertEquals(mapOf<String, Any>("clock" to true), read.values)
        assertEquals(3, read.skipped)
    }

    @Test fun restoreTouchesOnlyChosenGroupsAndKeepsWidgets() {
        val mine = Layout().put(Slot(0, 0, 0), Entry.Widget(7, 2, 2, "p/w"))
        val theirs = Layout().put(Slot(0, 0, 0), Entry.Shortcut("a/b")).put(Slot(0, 3, 3), Entry.Widget(99, 1, 1, "q/w"))
        val current = mapOf<String, Any?>("layout" to mine.encode(), "dock" to "x", "gestures" to "g",
            "icon.a/b" to "image|content://mine")
        val plan = RestoreManager.plan(current, Backup(mapOf("layout" to theirs.encode(), "icon.c/d" to "original")),
            setOf(BackupGroup.HOME, BackupGroup.ICONS, BackupGroup.GESTURES))
        assertEquals(setOf("dock"), plan.remove)
        val layout = Layout.decode(plan.write["layout"] as String)
        val widgets = layout.items.values.filterIsInstance<Entry.Widget>()
        assertEquals(listOf(7), widgets.map { it.id })
        assertTrue(layout.items.values.any { it is Entry.Shortcut })
    }
}
