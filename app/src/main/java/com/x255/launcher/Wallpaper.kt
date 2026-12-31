package com.x255.launcher

enum class FitMode(val title: String) {
    ORIGINAL("Original size"), FIT("Fit"), FILL("Fill"), CENTER_CROP("Center crop"), CUSTOM("Custom")
}
enum class ScrollMode(val title: String) { STATIC("Static"), SCROLLING("Scroll with pages"), CENTERED("Centered") }

/** [zoom] is relative to "fit"; [panX] and [panY] run from 0 (left, top) to 1 (right, bottom). */
data class WallpaperConfiguration(
    val mode: FitMode = FitMode.FILL, val zoom: Float = 1f, val panX: Float = 0.5f, val panY: Float = 0.5f,
    val background: Int = 0xFF000000.toInt()
)

/** Where the scaled image goes on the target; negative offsets mean it is cropped. */
data class Placement(val left: Float, val top: Float, val width: Float, val height: Float)

fun place(imageW: Int, imageH: Int, targetW: Int, targetH: Int, c: WallpaperConfiguration): Placement {
    if (imageW <= 0 || imageH <= 0) return Placement(0f, 0f, targetW.toFloat(), targetH.toFloat())
    val fit = minOf(targetW / imageW.toFloat(), targetH / imageH.toFloat())
    val cover = maxOf(targetW / imageW.toFloat(), targetH / imageH.toFloat())
    val scale = when (c.mode) {
        FitMode.ORIGINAL -> 1f
        FitMode.FIT -> fit
        FitMode.FILL, FitMode.CENTER_CROP -> cover
        FitMode.CUSTOM -> fit * c.zoom.coerceIn(0.25f, 8f)
    }
    val w = imageW * scale
    val h = imageH * scale
    val movable = c.mode == FitMode.FILL || c.mode == FitMode.CUSTOM
    val x = if (movable) c.panX.coerceIn(0f, 1f) else 0.5f
    val y = if (movable) c.panY.coerceIn(0f, 1f) else 0.5f
    // adding 0f turns -0.0 into 0.0
    return Placement((targetW - w) * x + 0f, (targetH - h) * y + 0f, w, h)
}

/** Power of two that keeps the decoded image at least as large as needed. */
fun sampleSize(width: Int, height: Int, neededW: Int, neededH: Int): Int {
    var sample = 1
    while (width / (sample * 2) >= neededW && height / (sample * 2) >= neededH) sample *= 2
    // never decode more than about 16 megapixels
    while ((width / sample).toLong() * (height / sample) > 16_000_000L) sample *= 2
    return sample
}

/** EXIF orientation 1..8 as clockwise degrees, then an optional horizontal mirror. */
fun exifTransform(orientation: Int): Pair<Int, Boolean> = when (orientation) {
    2 -> 0 to true
    3 -> 180 to false
    4 -> 180 to true
    5 -> 90 to true
    6 -> 90 to false
    7 -> 270 to true
    8 -> 270 to false
    else -> 0 to false
}

val wallpaperCategories = listOf("Abstract", "Nature", "Minimal", "Dark", "Light", "AMOLED", "Gradients",
    "Architecture", "Technology")

sealed interface WallpaperSource {
    val id: String
    val title: String
    val category: String

    data class Asset(override val id: String, override val title: String, override val category: String) : WallpaperSource {
        val path get() = "wallpapers/${id.removePrefix("asset:")}.jpg"
    }
    /** One color is a solid wallpaper, two or more a top-to-bottom gradient. */
    data class Colors(override val title: String, val colors: List<Int>, override val category: String) : WallpaperSource {
        override val id get() = "colors:" + colors.joinToString(":") { "%08X".format(it) }
    }
    data class Imported(val file: String) : WallpaperSource {
        override val id get() = "file:$file"
        override val title get() = "Imported image"
        override val category get() = "Imported"
    }
}

object WallpaperCatalog {
    private fun asset(file: String, title: String, category: String) =
        WallpaperSource.Asset("asset:$file", title, category)
    private fun colors(title: String, category: String, vararg c: Long) =
        WallpaperSource.Colors(title, c.map { it.toInt() }, category)

    val builtIn: List<WallpaperSource> = listOf(
        asset("abstract_orbs", "Orbs", "Abstract"), asset("abstract_waves", "Waves", "Abstract"),
        asset("nature_ridges", "Ridges", "Nature"), asset("nature_dunes", "Dunes", "Nature"),
        asset("minimal_circle", "Circle", "Minimal"), asset("minimal_line", "Horizon", "Minimal"),
        asset("dark_slate", "Slate", "Dark"), asset("dark_rays", "Rays", "Dark"),
        asset("light_paper", "Paper", "Light"), asset("light_bloom", "Bloom", "Light"),
        asset("amoled_ring", "Ring", "AMOLED"), asset("amoled_stars", "Stars", "AMOLED"),
        asset("architecture_city", "Skyline", "Architecture"), asset("architecture_arches", "Arches", "Architecture"),
        asset("technology_circuit", "Circuit", "Technology"), asset("technology_grid", "Grid", "Technology"),
        colors("Dusk", "Gradients", 0xFF1A237E, 0xFF8E24AA, 0xFFFF7043),
        colors("Lagoon", "Gradients", 0xFF004D40, 0xFF00ACC1),
        colors("Ember", "Gradients", 0xFF3E0000, 0xFFD84315),
        colors("Black", "AMOLED", 0xFF000000), colors("Graphite", "Dark", 0xFF263238),
        colors("Snow", "Light", 0xFFF5F5F5), colors("Sage", "Minimal", 0xFF8A9A86)
    )

    /** Resolves a saved id, including custom solid colors and gradients. */
    fun find(id: String, imported: List<String>): WallpaperSource? = when {
        id.startsWith("file:") -> id.removePrefix("file:").takeIf { it in imported }?.let { WallpaperSource.Imported(it) }
        id.startsWith("colors:") -> builtIn.find { it.id == id } ?: runCatching {
            val c = id.removePrefix("colors:").split(':').map { it.toLong(16).toInt() }
            WallpaperSource.Colors(if (c.size == 1) "Solid color" else "Gradient", c,
                if (c.size == 1) "Minimal" else "Gradients")
        }.getOrNull()
        else -> builtIn.find { it.id == id }
    }
}

fun WallpaperConfiguration.encode() = encodeMap(mapOf(
    "mode" to mode.name, "zoom" to zoom, "panX" to panX, "panY" to panY, "background" to background))

fun decodeWallpaperConfiguration(text: String): WallpaperConfiguration {
    val f = Fields(text)
    fun number(k: String, d: Float) = f.text(k, "").toFloatOrNull()?.takeIf { it.isFinite() } ?: d
    return WallpaperConfiguration(f.choice("mode", FitMode.FILL), number("zoom", 1f).coerceIn(0.25f, 8f),
        number("panX", 0.5f).coerceIn(0f, 1f), number("panY", 0.5f).coerceIn(0f, 1f),
        f.int("background", 0xFF000000.toInt()))
}
