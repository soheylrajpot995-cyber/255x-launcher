package com.x255.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class LayoutTest {
    private val a = Slot(0, 0, 0)
    private val b = Slot(DOCK, 4, 0)
    private val two = Layout().put(a, Entry.Shortcut("a/x")).put(b, Entry.Shortcut("b/y"))
    @Test fun migrates04() = assertEquals(two, Layout.decode("4,5,5,1\n0,0,0,a/x\n-1,4,0,b/y"))
    @Test fun folderRoundTrip() {
        val folder = two.merge(a, b).put(a, Entry.Folder("Work, \nplay", emptyList()))
        assertEquals(folder, Layout.decode(folder.encode()))
    }
    @Test fun merge() =
        assertEquals(Entry.Folder("Folder", listOf("b/y", "a/x")), two.merge(a, b).items[b])
    @Test fun swap() = assertEquals(Entry.Shortcut("b/y"), two.move(a, b).items[a])
    @Test fun badLineKeepsOthers() =
        assertEquals(two, Layout.decode(two.encode() + "\nbroken"))
    @Test fun dockBounds() = assertEquals(false, two.fits(Slot(DOCK, 5, 0)))
    @Test fun pageMoveAndRemove() {
        val moved = two.copy(pages = 2).movePage(0, 1)
        assertEquals(1, moved.home)
        assertEquals(Entry.Shortcut("a/x"), moved.removePage(1).items[a])
    }
    @Test fun widgets() {
        val l = Layout().add(Entry.Widget(7, 2, 2, "w/p"))
        assertEquals(false, l.canPlace(Slot(0, 1, 1), Entry.Shortcut("a/x")))
        assertEquals(l, Layout.decode(l.encode()))
        assertEquals(l, l.resizeWidget(Slot(0, 0, 0), 9, 2))
    }
    @Test fun resizeKeepsItems() = assertEquals(2, two.resize(3, 3, 0).items.size)
}
