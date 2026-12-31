package com.x255.launcher

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class LogicTest {
    @Test fun sorting() = assertEquals(listOf("2048", "apple", "Éclair", "Zoom"),
        listOf("Zoom", "Éclair", "2048", "apple").sortedWith(appOrder(Locale.US)))
    @Test fun search() {
        assertTrue(matches("Camera", "com.a.cam", "CAM "))
        assertFalse(matches("Camera", "com.a.cam", "mail"))
    }
    @Test fun hiddenRules() {
        assertFalse(shown("a", setOf("a"), searching = false, includeHidden = true))
        assertTrue(shown("a", setOf("a"), searching = true, includeHidden = true))
    }
    @Test fun favorites() {
        assertEquals(listOf("a"), toggled(listOf("a", "b"), "b"))
        assertEquals(listOf("b", "a"), movedUp(listOf("a", "x", "b"), "b", listOf("a", "b")).filter { it != "x" })
    }
    @Test fun components() {
        assertEquals("a.b/a.b.Main", componentKey("ComponentInfo{a.b/.Main}"))
        assertEquals(null, componentKey(":BROWSER"))
    }
    @Test fun accents() = assertEquals('E', letterOf("Éclair"))
    @Test fun invalidEntries() =
        assertEquals(listOf("a/x"), valid(listOf("a/x", "a/x", "bad", "gone/y")) { it == "a" })
    @Test fun sections() {
        val labels = listOf("2048", "Apple", "Mail")
        assertEquals(2, sectionIndex(labels, 'C'))
        assertEquals(2, sectionIndex(labels, 'Z'))
        assertEquals(-1, sectionIndex(emptyList(), 'A'))
    }
}
