package com.x255.launcher

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class GestureWallpaperTest {
    private val up = GestureSlot(GestureSurface.HOME, GestureType.SWIPE_UP)

    @Test fun classifies() {
        fun c(fingers: Int, dx: Float, dy: Float, a: Float = 0f, b: Float = 0f, moved: Boolean = true) =
            classify(fingers, dx, dy, a, b, moved, 100f)
        assertEquals(GestureType.TAP, c(1, 0f, 0f, moved = false))
        assertEquals(GestureType.SWIPE_UP, c(1, 30f, -200f))
        assertEquals(GestureType.SWIPE_LEFT, c(1, -200f, 30f))
        assertNull(c(1, 20f, 20f))
        assertEquals(GestureType.PINCH_IN, c(2, 0f, 0f, 500f, 200f))
        assertEquals(GestureType.PINCH_OUT, c(2, 0f, 0f, 200f, 500f))
        assertEquals(GestureType.TWO_DOWN, c(2, 0f, 200f, 300f, 310f))
        assertEquals(GestureType.TWO_TAP, c(2, 0f, 0f, 300f, 300f, moved = false))
    }
    @Test fun configuration() {
        val lock = GestureAction(ActionType.APP, "a/b,c")
        val config = GestureConfiguration().set(up, lock)
        assertEquals(config, GestureConfiguration.decode(config.encode() + "\njunk"))
        assertEquals(ActionType.DRAWER, config.reset(up)[up].type)
        assertEquals(GestureConfiguration(), config.set(up, Gestures.default(up)))
    }
    @Test fun everySlotHasAnAllowedDefault() =
        Gestures.slots.forEach { assertTrue(it.id, Gestures.default(it).type in Gestures.allowed(it)) }
    @Test fun warnsBeforeBreakingTaps() {
        val tap = GestureSlot(GestureSurface.ICON, GestureType.TAP)
        assertNotNull(GestureConfiguration().warning(tap, Gestures.none))
        assertNull(GestureConfiguration().warning(tap, GestureAction(ActionType.OPEN_ITEM)))
    }
    @Test fun placements() {
        fun p(mode: FitMode, x: Float = 0.5f) = place(200, 100, 100, 100, WallpaperConfiguration(mode, 2f, x))
        assertEquals(Placement(0f, 25f, 100f, 50f), p(FitMode.FIT))
        assertEquals(Placement(-50f, 0f, 200f, 100f), p(FitMode.FILL))
        assertEquals(Placement(0f, 0f, 200f, 100f), p(FitMode.FILL, 0f))
        assertEquals(p(FitMode.FILL), p(FitMode.CENTER_CROP, 0f))
        assertEquals(Placement(-50f, -50f, 200f, 200f), place(100, 100, 100, 100, WallpaperConfiguration(FitMode.CUSTOM, 2f)))
    }
    @Test fun sampling() {
        assertEquals(1, sampleSize(1000, 2000, 1080, 2400))
        assertEquals(4, sampleSize(8000, 8000, 1080, 2000))
        assertTrue(20000 / sampleSize(20000, 20000, 20000, 20000) <= 4000)
    }
    @Test fun exif() = assertEquals(listOf(0 to false, 90 to false, 270 to true),
        listOf(1, 6, 7).map(::exifTransform))
    @Test fun catalog() {
        val all = WallpaperCatalog.builtIn
        assertEquals(all.size, all.map { it.id }.distinct().size)
        assertEquals(wallpaperCategories.toSet(), all.map { it.category }.toSet())
        all.filterIsInstance<WallpaperSource.Asset>().forEach {
            assertTrue(it.path, File("src/main/assets/${it.path}").length() > 0)
        }
        assertEquals(listOf(-1), (WallpaperCatalog.find("colors:FFFFFFFF", emptyList()) as WallpaperSource.Colors).colors)
        assertNull(WallpaperCatalog.find("file:gone", emptyList()))
    }
    @Test fun styles() {
        val home = HomeAppearance(iconSize = 60, labelColor = -1, dim = 0, secondHand = false)
        assertEquals(home, HomeAppearance.decode(home.encode()))
        val dock = DockAppearance(false, 100, 56, -3, 50, 20)
        assertEquals(dock, DockAppearance.decode(dock.encode()))
    }
    @Test fun folderLooksSurviveAndOldFoldersLoad() {
        val slot = Slot(0, 0, 0)
        val folder = Entry.Folder("A,b", listOf("a/x"), FolderLook(3, -7, 60, 8, 150, "★|,"))
        val layout = Layout().put(slot, folder)
        assertEquals(layout, Layout.decode(layout.encode()))
        assertEquals(FolderLook(), (Layout.decode("v2\n4,5,5,1,0\n0,0,0,F,Old,a/x;b/y").items[slot] as Entry.Folder).look)
    }
    @Test fun takingAppsOutOfFolders() {
        val a = Slot(0, 0, 0)
        val b = Slot(0, 1, 0)
        val free = Slot(0, 2, 2)
        val layout = Layout().put(a, Entry.Folder("F", listOf("a/x", "b/y"))).put(b, Entry.Folder("G", emptyList()))
        assertEquals(listOf("a/x"), (layout.takeOut(a, "a/x", b).items[b] as Entry.Folder).keys)
        assertEquals(Entry.Shortcut("a/x"), layout.takeOut(a, "a/x", free).items[free])
        assertEquals(listOf("b/y"), (layout.takeOut(a, "a/x").items[a] as Entry.Folder).keys)
        assertEquals(layout, layout.takeOut(a, "missing/x", b))
    }
    @Test fun secondHand() {
        val clock = ClockSpec(0, 1, 2, 10, 10, 30)
        assertEquals(0, clock.secondLevel(30))
        assertEquals(300, clock.secondLevel(0))
    }
}
