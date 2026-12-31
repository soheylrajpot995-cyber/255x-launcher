package com.x255.launcher

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class PolishTest {
    private val swipeDown = GestureSlot(GestureSurface.HOME, GestureType.SWIPE_DOWN)

    @Test fun scrollingModesNeverOfferSwipeUpOnTheList() {
        listOf(LauncherMode.MINIMAL, LauncherMode.PRODUCTIVITY).forEach { mode ->
            assertFalse(GestureSlot(GestureSurface.HOME, GestureType.SWIPE_UP) in Gestures.slots(mode))
            assertEquals(Gestures.none, GestureConfiguration(mode = mode)[GestureSurface.HOME, GestureType.LONG_PRESS])
            assertEquals(ActionType.OPEN_ITEM, GestureConfiguration(mode = mode)[GestureSurface.ICON, GestureType.TAP].type)
        }
    }

    @Test fun eachModeSavesItsOwnGestures() {
        val minimal = GestureConfiguration(mode = LauncherMode.MINIMAL)
            .set(swipeDown, GestureAction(ActionType.SEARCH))
        val read = GestureConfiguration.decode(minimal.encode(), LauncherMode.MINIMAL)
        assertEquals(minimal, read)
        assertEquals(ActionType.NONE, GestureConfiguration()[swipeDown].type)
        val target = GestureConfiguration().set(swipeDown, GestureAction(ActionType.HOME_FOLDER, "abc"))
        assertEquals("abc", GestureConfiguration.decode(target.encode())[swipeDown].argument)
    }

    @Test fun homeFoldersKeepTheirIdWhenMoved() {
        val start = Layout().put(Slot(0, 0, 0), Entry.Folder("F", listOf("a/b")))
        val (named, id) = start.identifyFolder(Slot(0, 0, 0), "x1")!!
        assertEquals("x1", id)
        assertEquals("x1", named.identifyFolder(Slot(0, 0, 0), "x2")!!.second)
        val moved = Layout.decode(named.move(Slot(0, 0, 0), Slot(0, 2, 2)).encode())
        assertEquals(Slot(0, 2, 2), moved.folderSlot("x1"))
        assertNull(moved.folderSlot(""))
    }

    @Test fun sectionsDragResizeAndShareRows() {
        val p = ProductivityConfiguration()
        val dragged = p.reorder(Section.TODO, Section.CLOCK)
        assertEquals(Section.TODO, dragged.sectionsOn(0).first())
        assertEquals(p.sections.size, dragged.sections.size)
        val sized = p.resize(Section.CLOCK, true, 10).resize(Section.SEARCH, true, 0)
        assertEquals(listOf(Section.CLOCK, Section.SEARCH), sized.rows(0).first().map { it.section })
        assertEquals(80, sized.rows(0).first().first().height)
        assertEquals(sized, ProductivityConfiguration.decode(sized.encode()))
        assertEquals(p.sections, sized.resetLook().sections)
    }

    @Test fun oldSectionTextStillLoads() {
        val old = ProductivityConfiguration.decode("pages=Home\nsections=NOTES%3A0%3Atrue")
        assertEquals(SectionSlot(Section.NOTES), old.sections.first())
    }

    @Test fun railCoversOtherScripts() {
        val sections = railSections(listOf("1Password", "Émoji", "Edge", "Яндекс", "카카오"))
        assertEquals(listOf("#", "E", "Я", "카"), sections.map { it.title })
        assertEquals(listOf(0, 1, 3, 4), sections.map { it.index })
    }

    @Test fun searchKeepsNonLatinLettersWhole() {
        assertEquals("edge", fold("Édge"))
        assertEquals("한", fold("한"))
        assertNull(matchRange("하늘", "한"))
    }

    @Test fun cutOffOrNewerBackupsAreRefused() {
        val text = BackupFormat.encode(mapOf("clock" to true, "date" to false))
        assertTrue(BackupFormat.read(text) is BackupRead.Ok)
        assertTrue(BackupFormat.read(text.lines().take(2).joinToString("\n")) is BackupRead.Refused)
        assertTrue(BackupFormat.read(text.replace("true", "false")) is BackupRead.Refused)
        val newer = BackupFormat.read("2.55x-backup,9\n") as BackupRead.Refused
        assertTrue("newer" in newer.reason)
    }

    @Test fun rollbackRestoresDevicePicturesAndRemovesAdditions() {
        val before = mapOf<String, Any?>("icon.a/b" to "image|content://mine")
        val saved = BackupFormat.encode(BackupFormat.select(before, setOf(BackupGroup.ICONS), allowPrivate = true))
        val read = (BackupFormat.read(saved, allowPrivate = true) as BackupRead.Ok).backup
        val plan = RestoreManager.rollback(mapOf("icon.a/b" to "original", "icon.c/d" to "original"), read,
            setOf(BackupGroup.ICONS))
        assertEquals(setOf("icon.c/d"), plan.remove)
        assertEquals("image|content://mine", plan.write["icon.a/b"])
    }

    private fun temp(): File = Files.createTempDirectory("a").toFile()

    private fun archive(): ByteArray {
        val out = ByteArrayOutputStream()
        BackupArchive.write(out, "settings text", listOf("wallpapers/1.jpg" to { "picture".byteInputStream() }),
            mapOf("a/b" to "wallpapers/1.jpg"))
        return out.toByteArray()
    }

    private fun read(bytes: ByteArray) = BackupArchive.read(ByteArrayInputStream(bytes), temp())

    @Test fun archivesRoundTrip() {
        val ok = read(archive()) as ArchiveRead.Ok
        assertEquals("settings text", ok.archive.settings)
        assertEquals("picture", ok.archive.files.getValue("wallpapers/1.jpg").readText())
        assertEquals(mapOf("a/b" to "wallpapers/1.jpg"), ok.archive.icons)
    }

    @Test fun damagedAndHostileArchivesAreRefused() {
        val good = archive()
        assertTrue(read(good.copyOf(good.size / 2)) is ArchiveRead.Refused)
        assertTrue(read("not a zip".toByteArray()) is ArchiveRead.Refused)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry("../evil")); it.write(1); it.closeEntry() }
        assertTrue(read(out.toByteArray()) is ArchiveRead.Refused)
        assertFalse(BackupArchive.safe("icons/../x"))
        assertFalse(BackupArchive.safe("icons/.hidden"))
    }
}
