package com.x255.launcher

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A chosen file that passed every check. [archive] is null for a settings-only backup. */
class Opened(val backup: Backup, val archive: Archive?) {
    val wallpapers get() = archive?.files?.keys?.filter { it.startsWith("wallpapers/") }.orEmpty()
    val icons get() = archive?.icons.orEmpty()
}

sealed interface OpenResult {
    data class Ok(val opened: Opened) : OpenResult
    data class Refused(val reason: String) : OpenResult
}

/** Reads and writes backup files the user picks. Restoring first keeps a copy for undo. Call off the main thread. */
class BackupManager(private val context: Context, private val store: Store) {
    private val safety = File(context.filesDir, "before_restore.255x")
    private val safetyGroups = File(context.filesDir, "before_restore.groups")
    private val safetyFiles = File(context.filesDir, "before_restore.files")
    private val unpacked = File(context.cacheDir, "restore")
    private val wallpaperDir = File(context.filesDir, "wallpapers")
    private val iconDir = File(context.filesDir, "icons")

    private fun contents(groups: Set<BackupGroup>, allowPrivate: Boolean = false): String {
        // values created on first use must exist before they can be copied
        store.library
        store.drawer
        return BackupFormat.encode(BackupFormat.select(store.snapshot(), groups, allowPrivate))
    }

    fun wallpaperCount() = wallpaperDir.listFiles()?.size ?: 0
    private fun pictureChoices() = store.iconChoices.mapNotNull { (key, choice) ->
        (choice as? IconChoice.Picture)?.let { key to Uri.parse(it.uri) }
    }
    fun pictureIconCount() = pictureChoices().size

    /** Returns a message for the user. Pictures are included only when asked for. */
    fun export(uri: Uri, groups: Set<BackupGroup>, wallpapers: Boolean, icons: Boolean): String = runCatching {
        var unreadable = 0
        context.contentResolver.openOutputStream(uri, "wt")!!.use { out ->
            if (!wallpapers && !icons) out.write(contents(groups).toByteArray())
            else {
                val files = mutableListOf<Pair<String, () -> InputStream>>()
                val iconPaths = LinkedHashMap<String, String>()
                if (wallpapers) wallpaperDir.listFiles()?.forEach { file ->
                    val path = "wallpapers/${file.name}"
                    if (BackupArchive.safe(path)) files.add(path to { file.inputStream() }) else unreadable++
                }
                if (icons) pictureChoices().forEachIndexed { i, (key, source) ->
                    val readable = runCatching { context.contentResolver.openInputStream(source)!!.use { it.read() } }.isSuccess
                    if (!readable) unreadable++
                    else {
                        val path = "icons/$i.img"
                        files.add(path to { context.contentResolver.openInputStream(source)!! })
                        iconPaths[key] = path
                    }
                }
                BackupArchive.write(out, contents(groups), files, iconPaths)
            }
        }
        if (unreadable == 0) "Backup saved." else "Backup saved. $unreadable picture(s) could not be read and were left out."
    }.getOrElse { "The backup could not be saved: ${it.message ?: "unknown error"}. Delete the unfinished file." }

    /** Checks the whole file, pictures included, before anything can be restored. */
    fun open(uri: Uri): OpenResult = runCatching<OpenResult> {
        unpacked.deleteRecursively()
        val input = context.contentResolver.openInputStream(uri)!!.buffered()
        input.use {
            it.mark(2)
            val zip = it.read() == 'P'.code && it.read() == 'K'.code
            it.reset()
            if (zip) openArchive(it) else check(readText(it), null)
        }
    }.getOrElse { OpenResult.Refused("The file could not be read.") }

    private fun openArchive(input: InputStream): OpenResult {
        unpacked.mkdirs()
        return when (val read = BackupArchive.read(input, unpacked)) {
            is ArchiveRead.Refused -> OpenResult.Refused(read.reason)
            is ArchiveRead.Ok ->
                if (read.archive.files.values.all(::isPicture)) check(read.archive.settings, read.archive)
                else OpenResult.Refused("A picture in the archive is damaged.")
        }
    }

    /** Stops reading just past the size limit, so a huge file is refused without loading all of it. */
    private fun readText(input: InputStream): String {
        val buffer = CharArray(BackupFormat.MAX_CHARS + 1)
        val reader = input.reader()
        var length = 0
        while (length < buffer.size) {
            val n = reader.read(buffer, length, buffer.size - length)
            if (n < 0) break
            length += n
        }
        return String(buffer, 0, length)
    }

    private fun check(text: String, archive: Archive?): OpenResult = when (val read = BackupFormat.read(text)) {
        is BackupRead.Refused -> OpenResult.Refused(read.reason)
        is BackupRead.Ok -> OpenResult.Ok(Opened(read.backup, archive))
    }

    private fun isPicture(file: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }

    /** Copies the pictures first, then writes all settings in one step. A failure leaves settings as they were. */
    fun restore(opened: Opened, groups: Set<BackupGroup>, wallpapers: Boolean, icons: Boolean): Boolean {
        val added = mutableListOf<File>()
        return runCatching {
            val touched = if (icons && opened.icons.isNotEmpty()) groups + BackupGroup.ICONS else groups
            val rollback = contents(touched, allowPrivate = true)
            val archive = opened.archive
            if (archive != null && wallpapers) {
                wallpaperDir.mkdirs()
                opened.wallpapers.forEach { path ->
                    val target = File(wallpaperDir, path.substringAfter('/'))
                    // an existing picture is never overwritten
                    if (!target.exists()) { added.add(target); archive.files.getValue(path).copyTo(target) }
                }
            }
            val iconValues = LinkedHashMap<String, Any>()
            if (archive != null && icons) {
                iconDir.mkdirs()
                opened.icons.forEach { (key, path) ->
                    val target = File(iconDir, "${UUID.randomUUID()}.img")
                    added.add(target)
                    archive.files.getValue(path).copyTo(target)
                    iconValues["icon.$key"] = IconChoice.Picture(Uri.fromFile(target).toString()).encode()!!
                }
            }
            val plan = RestoreManager.plan(store.snapshot(), opened.backup, groups)
            safety.writeText(rollback)
            safetyGroups.writeText(touched.joinToString(",") { it.name })
            safetyFiles.writeText(added.joinToString("\n") { it.path })
            val saved = store.restore(RestoreManager(plan.remove - iconValues.keys, plan.write + iconValues))
            if (saved) unpacked.deleteRecursively() else added.forEach { it.delete() }
            saved
        }.getOrElse { added.forEach { it.delete() }; false }
    }

    val canUndo get() = safety.exists() && safetyGroups.exists()

    fun undo(): Boolean = runCatching {
        val backup = (BackupFormat.read(safety.readText(), allowPrivate = true) as BackupRead.Ok).backup
        val names = safetyGroups.readText().split(',')
        val groups = BackupGroup.entries.filter { it.name in names }.toSet()
        store.restore(RestoreManager.rollback(store.snapshot(), backup, groups)).also { done ->
            if (done) {
                if (safetyFiles.exists()) safetyFiles.readText().lines().filter { it.isNotEmpty() }.forEach { File(it).delete() }
                safety.delete()
                safetyGroups.delete()
                safetyFiles.delete()
            }
        }
    }.getOrDefault(false)
}

@Composable
private fun GroupBox(text: String, detail: String, checked: Boolean, toggle: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, { toggle() })
        Column {
            Text(text)
            if (detail.isNotEmpty()) Text(detail, fontSize = 12.sp)
        }
    }
}

private const val NEVER = "Never included: search history, widgets and their settings, calendar events, " +
    "notification data, usage statistics, your Android wallpaper and installed apps or icon packs."

/** [reload] restarts the screen so restored settings are read. */
@Composable
fun BackupScreen(store: Store, reload: () -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val manager = remember { BackupManager(context.applicationContext, store) }
    val scope = rememberCoroutineScope()
    var export by remember { mutableStateOf(BackupGroup.entries.filter { !it.personal }.toSet()) }
    var exportWallpapers by remember { mutableStateOf(false) }
    var exportIcons by remember { mutableStateOf(false) }
    var listing by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<Opened?>(null) }
    var picked by remember { mutableStateOf(emptySet<BackupGroup>()) }
    var restoreWallpapers by remember { mutableStateOf(false) }
    var restoreIcons by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val wallpaperCount = remember { manager.wallpaperCount() }
    val iconCount = remember { manager.pictureIconCount() }

    fun <T> work(action: () -> T, done: (T) -> Unit) {
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { action() }
            busy = false
            done(result)
        }
    }
    fun save(uri: Uri?) {
        if (uri != null) work({ manager.export(uri, export, exportWallpapers, exportIcons) }) { message = it }
    }
    val saveFile = rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { save(it) }
    val saveZip = rememberLauncherForActivityResult(CreateDocument("application/zip")) { save(it) }
    val open = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) {
            found = null
            work({ manager.open(uri) }) { result ->
                when (result) {
                    is OpenResult.Ok -> {
                        found = result.opened
                        picked = result.opened.backup.groups.toSet()
                        restoreWallpapers = false
                        restoreIcons = false
                        message = ""
                    }
                    is OpenResult.Refused -> message = result.reason + " Nothing was changed."
                }
            }
        }
    }

    Screen("Backup and restore", back) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.primary)
        Text("Export", style = MaterialTheme.typography.titleSmall)
        Text("A backup is not encrypted. It holds only what you tick.", fontSize = 13.sp)
        BackupGroup.entries.forEach { group ->
            GroupBox(group.title, if (group.personal) "Your own writing. Off unless you tick it." else "",
                group in export) { export = if (group in export) export - group else export + group }
        }
        Text("Pictures (saved as a zip archive)", style = MaterialTheme.typography.titleSmall)
        GroupBox("Imported wallpapers ($wallpaperCount)", "Copies of pictures you imported. Off unless you tick it.",
            exportWallpapers) { exportWallpapers = !exportWallpapers }
        GroupBox("Custom icon pictures ($iconCount)", "Gallery pictures you chose as icons. Off unless you tick it.",
            exportIcons) { exportIcons = !exportIcons }
        Text(NEVER, fontSize = 12.sp)
        Button({ listing = true }, enabled = !busy && export.isNotEmpty()) { Text("Review and save") }
        HorizontalDivider()
        Text("Restore", style = MaterialTheme.typography.titleSmall)
        OutlinedButton({ open.launch(arrayOf("*/*")) }, enabled = !busy) { Text("Choose backup file") }
        found?.let { opened ->
            Text("In this file:")
            opened.backup.groups.forEach { group ->
                GroupBox(group.title, opened.backup.describe(group), group in picked) {
                    picked = if (group in picked) picked - group else picked + group
                }
            }
            if (opened.wallpapers.isNotEmpty()) GroupBox("Add ${opened.wallpapers.size} imported wallpaper(s)",
                "Existing pictures are kept.", restoreWallpapers) { restoreWallpapers = !restoreWallpapers }
            if (opened.icons.isNotEmpty()) GroupBox("Restore ${opened.icons.size} custom icon picture(s)",
                "Replaces the icon choice of those apps.", restoreIcons) { restoreIcons = !restoreIcons }
            if (opened.backup.skipped > 0) Text("${opened.backup.skipped} unknown entries will be ignored.")
            Text("Android widget IDs belong to the device that created them, so widgets are not in backups. On a new " +
                "device, add them again; Android may ask you to allow or set up each one.", fontSize = 12.sp)
            Button({ confirm = true }, enabled = !busy && (picked.isNotEmpty() || restoreWallpapers || restoreIcons)) {
                Text("Restore selected")
            }
        }
        if (manager.canUndo) TextButton({
            work({ manager.undo() }) { if (it) reload() else message = "The last restore could not be undone." }
        }, enabled = !busy) { Text("Undo last restore") }
    }
    if (listing) AlertDialog(
        onDismissRequest = { listing = false },
        title = { Text("This backup will contain") },
        text = {
            val pictures = listOfNotNull(
                "$wallpaperCount imported wallpaper(s)".takeIf { exportWallpapers },
                "$iconCount custom icon picture(s)".takeIf { exportIcons })
            Text((export.sortedBy { it.ordinal }.map { it.title } + pictures).joinToString("\n") { "• $it" } +
                "\n\nNot included: " + BackupGroup.entries.filter { it !in export }.joinToString { it.title.lowercase() }
                    .ifEmpty { "no settings groups" } + ".\n" + NEVER)
        },
        confirmButton = {
            TextButton({
                listing = false
                if (exportWallpapers || exportIcons) saveZip.launch("2.55x-launcher.zip")
                else saveFile.launch("2.55x-launcher.255x")
            }) { Text("Choose where to save") }
        },
        dismissButton = { TextButton({ listing = false }) { Text("Cancel") } }
    )
    val opened = found
    if (confirm && opened != null) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Restore these?") },
        text = {
            Text(picked.joinToString("") { "• " + it.title + "\n" } + "\nThe current values of these are replaced. " +
                "This device's widgets stay. A copy is kept so you can undo.")
        },
        confirmButton = {
            TextButton({
                confirm = false
                work({ manager.restore(opened, picked, restoreWallpapers, restoreIcons) }) {
                    if (it) reload() else message = "Restore failed. Your settings were not changed."
                }
            }) { Text("Restore") }
        },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } }
    )
}
