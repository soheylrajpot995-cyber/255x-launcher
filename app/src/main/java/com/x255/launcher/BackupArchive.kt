package com.x255.launcher

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** An archive's contents, unpacked and checked. [icons] maps an app to the path of its picture. */
data class Archive(val settings: String, val files: Map<String, File>, val icons: Map<String, String>)

sealed interface ArchiveRead {
    data class Ok(val archive: Archive) : ArchiveRead
    data class Refused(val reason: String) : ArchiveRead
}

/**
 * A zip holding the settings file and, only when asked for, pictures. The manifest is written last
 * with the size and checksum of every entry, so a cut-off or altered archive is refused.
 */
object BackupArchive {
    private const val SETTINGS = "settings.255x"
    private const val MANIFEST = "manifest.txt"
    private const val HEADER = "2.55x-archive,1"
    const val MAX_FILE = 20L * 1024 * 1024
    const val MAX_TOTAL = 100L * 1024 * 1024
    const val MAX_ENTRIES = 300
    private val picturePath = Regex("(wallpapers|icons)/[A-Za-z0-9_-][A-Za-z0-9._-]{0,99}")

    fun safe(path: String) = picturePath.matches(path)

    /** Throws when a picture is too large or cannot be read; nothing is half included. */
    fun write(out: OutputStream, settings: String, files: List<Pair<String, () -> InputStream>>, icons: Map<String, String>) {
        ZipOutputStream(out).use { zip ->
            val manifest = StringBuilder(HEADER).append('\n')
            var total = 0L
            fun add(path: String, open: () -> InputStream) {
                zip.putNextEntry(ZipEntry(path))
                val crc = CRC32()
                var size = 0L
                open().use { input ->
                    val buffer = ByteArray(16384)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        size += n
                        total += n
                        require(size <= MAX_FILE && total <= MAX_TOTAL) { "Pictures are too large for one archive" }
                        crc.update(buffer, 0, n)
                        zip.write(buffer, 0, n)
                    }
                }
                zip.closeEntry()
                manifest.append("file,${enc(path)},$size,${crc.value}\n")
            }
            require(files.size <= MAX_ENTRIES - 2) { "Too many pictures for one archive" }
            add(SETTINGS) { settings.byteInputStream() }
            files.forEach { (path, open) ->
                require(safe(path)) { "Unsupported file name" }
                add(path, open)
            }
            icons.forEach { (key, path) -> manifest.append("icon,${enc(key)},${enc(path)}\n") }
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(manifest.toString().toByteArray())
            zip.closeEntry()
        }
    }

    /** Unpacks into [dir], which should be empty. Only listed, checked files are reported. */
    fun read(input: InputStream, dir: File): ArchiveRead = runCatching<ArchiveRead> {
        val found = LinkedHashMap<String, Pair<File, Pair<Long, Long>>>() // path to file, size, checksum
        var manifest: String? = null
        var total = 0L
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val path = entry.name
                require(manifest == null && (path == SETTINGS || path == MANIFEST || safe(path))) { "unexpected entry" }
                require(path !in found && found.size < MAX_ENTRIES) { "repeated or too many entries" }
                // stored under a number, so names in the archive never decide where anything is written
                val target = File(dir, "entry${found.size}")
                val crc = CRC32()
                var size = 0L
                target.outputStream().use { out ->
                    val buffer = ByteArray(16384)
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        size += n
                        total += n
                        require(size <= MAX_FILE && total <= MAX_TOTAL) { "too large" }
                        crc.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                    }
                }
                if (path == MANIFEST) manifest = target.readText() else found[path] = target to (size to crc.value)
            }
        }
        val lines = requireNotNull(manifest) { "no manifest" }.lines().filter { it.isNotBlank() }
        if (lines.firstOrNull() != HEADER) return@runCatching ArchiveRead.Refused("This archive version is not supported.")
        val listed = HashMap<String, Pair<Long, Long>>()
        val icons = LinkedHashMap<String, String>()
        lines.drop(1).forEach { line ->
            val x = line.split(',')
            when (x[0]) {
                "file" -> listed[dec(x[1])] = x[2].toLong() to x[3].toLong()
                "icon" -> icons[dec(x[1])] = dec(x[2])
                else -> error("unknown line")
            }
        }
        require(listed == found.mapValues { it.value.second }) { "contents do not match the manifest" }
        require(icons.values.all { safe(it) && it in found }) { "missing icon picture" }
        val settings = requireNotNull(found[SETTINGS]) { "no settings" }.first.readText()
        ArchiveRead.Ok(Archive(settings, found.filterKeys { it != SETTINGS }.mapValues { it.value.first }, icons))
    }.getOrElse { ArchiveRead.Refused("The archive is incomplete or damaged.") }
}
