package com.x255.launcher

enum class DrawerStyle(val title: String) { GRID("Grid"), PAGES("Pages"), LIST("List"), COMPACT("Compact") }
enum class DrawerSort(val title: String) {
    AZ("A–Z"), ZA("Z–A"), NEWEST("Recently installed"), MOST_USED("Most used"),
    RECENT("Recently used"), MANUAL("Custom order");
    val needsUsage get() = this == MOST_USED || this == RECENT
}
enum class Anim(val title: String) {
    FADE("Fade"), SLIDE("Slide"), SCALE("Scale"), ZOOM("Zoom"), SMOOTH("Smooth"), MINIMAL("Minimal"), NONE("None")
}
enum class LabelFont(val title: String) { DEFAULT("Default"), SANS("Sans"), SERIF("Serif"), MONO("Monospace"), CURSIVE("Cursive") }
enum class Align(val title: String) { START("Start"), CENTER("Center"), END("End") }
enum class Direction(val title: String) { DEFAULT("Default"), VERTICAL("Vertical"), HORIZONTAL("Horizontal") }
enum class ThemeMode(val title: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }
enum class TabStyle(val title: String) { TEXT("Text"), ICON("Icon"), BOTH("Icon and text") }
enum class IconShape(val title: String) {
    SYSTEM("System (adaptive)"), CIRCLE("Circle"), ROUNDED("Rounded square"), SQUIRCLE("Squircle"),
    TEARDROP("Teardrop"), CUSTOM("Custom mask")
}

internal fun encodeMap(map: Map<String, Any?>) =
    map.entries.joinToString("\n") { (k, v) -> "$k=${enc(v?.toString().orEmpty())}" }

internal class Fields(text: String) {
    private val map = text.split('\n').mapNotNull { line ->
        runCatching { line.substringBefore('=') to dec(line.substringAfter('=')) }.getOrNull()
    }.toMap()
    fun text(k: String, d: String) = map[k] ?: d
    fun int(k: String, d: Int, range: IntRange? = null): Int {
        val v = map[k]?.toIntOrNull() ?: d
        return if (range == null) v else v.coerceIn(range.first, range.last)
    }
    fun flag(k: String, d: Boolean) = map[k]?.toBooleanStrictOrNull() ?: d
    inline fun <reified T : Enum<T>> choice(k: String, d: T) = enumOr(map[k], d)
}

data class DrawerSettings(
    val style: DrawerStyle = DrawerStyle.GRID, val sort: DrawerSort = DrawerSort.AZ,
    val cols: Int = 4, val rows: Int = 5, val iconSize: Int = 48, val labelSize: Int = 12,
    val font: LabelFont = LabelFont.DEFAULT, val labelColor: Int = 0, val labels: Boolean = true,
    val hSpacing: Int = 4, val vSpacing: Int = 8, val margin: Int = 0, val padding: Int = 8,
    val align: Align = Align.CENTER, val direction: Direction = Direction.DEFAULT,
    val theme: ThemeMode = ThemeMode.SYSTEM, val color: Int = 0, val opacity: Int = 85,
    val blur: Int = 0, val corner: Int = 0, val dim: Int = 0,
    val anim: Anim = Anim.FADE, val speed: Int = 100,
    val tabStyle: TabStyle = TabStyle.TEXT, val tabPills: Boolean = true, val tabScroll: Boolean = true,
    val hideFoldered: Boolean = true, val history: Boolean = true, val searchTab: Boolean = false
) {
    fun encode() = encodeMap(mapOf(
        "style" to style.name, "sort" to sort.name, "cols" to cols, "rows" to rows, "iconSize" to iconSize,
        "labelSize" to labelSize, "font" to font.name, "labelColor" to labelColor, "labels" to labels,
        "hSpacing" to hSpacing, "vSpacing" to vSpacing, "margin" to margin, "padding" to padding,
        "align" to align.name, "direction" to direction.name, "theme" to theme.name, "color" to color,
        "opacity" to opacity, "blur" to blur, "corner" to corner, "dim" to dim, "anim" to anim.name,
        "speed" to speed, "tabStyle" to tabStyle.name, "tabPills" to tabPills, "tabScroll" to tabScroll,
        "hideFoldered" to hideFoldered, "history" to history, "searchTab" to searchTab))

    companion object {
        fun decode(text: String): DrawerSettings {
            val f = Fields(text)
            val d = DrawerSettings()
            return DrawerSettings(
                f.choice("style", d.style), f.choice("sort", d.sort), f.int("cols", d.cols, 3..12),
                f.int("rows", d.rows, 3..12), f.int("iconSize", d.iconSize, 24..72),
                f.int("labelSize", d.labelSize, 8..22), f.choice("font", d.font), f.int("labelColor", 0),
                f.flag("labels", true), f.int("hSpacing", d.hSpacing, 0..32), f.int("vSpacing", d.vSpacing, 0..32),
                f.int("margin", d.margin, 0..48), f.int("padding", d.padding, 0..48), f.choice("align", d.align),
                f.choice("direction", d.direction), f.choice("theme", d.theme), f.int("color", 0),
                f.int("opacity", d.opacity, 0..100), f.int("blur", 0, 0..50), f.int("corner", 0, 0..48),
                f.int("dim", 0, 0..90), f.choice("anim", d.anim), f.int("speed", d.speed, 50..200),
                f.choice("tabStyle", d.tabStyle), f.flag("tabPills", true), f.flag("tabScroll", true),
                f.flag("hideFoldered", true), f.flag("history", true), f.flag("searchTab", false))
        }

        /** The five separate preferences used by v0.9 and v0.10 (stored as ordinals). */
        fun migrate(style: Int, sort: Int, cols: Int, rows: Int, icon: Int, labels: Boolean) = DrawerSettings(
            style = DrawerStyle.entries.getOrElse(style) { DrawerStyle.GRID },
            sort = DrawerSort.entries.getOrElse(sort) { DrawerSort.AZ },
            cols = cols.coerceIn(3, 12), rows = rows.coerceIn(3, 12), iconSize = icon.coerceIn(24, 72),
            labels = labels)
    }
}

data class IconAppearance(
    val shape: IconShape = IconShape.SYSTEM, val scale: Int = 100, val padding: Int = 0,
    val background: Int = 0, val themed: Boolean = false, val mask: String = "",
    val backgroundOpacity: Int = 100
) {
    fun encode() = encodeMap(mapOf("shape" to shape.name, "scale" to scale, "padding" to padding,
        "background" to background, "themed" to themed, "mask" to mask, "backgroundOpacity" to backgroundOpacity))

    companion object {
        fun decode(text: String): IconAppearance {
            val f = Fields(text)
            return IconAppearance(f.choice("shape", IconShape.SYSTEM), f.int("scale", 100, 50..150),
                f.int("padding", 0, 0..30), f.int("background", 0), f.flag("themed", false), f.text("mask", ""),
                f.int("backgroundOpacity", 100, 0..100))
        }
    }
}

/** How one app's icon is chosen. */
sealed interface IconChoice {
    object Inherit : IconChoice
    object Original : IconChoice
    data class FromPack(val pkg: String, val name: String) : IconChoice
    data class Picture(val uri: String) : IconChoice

    fun encode(): String? = when (this) {
        Inherit -> null
        Original -> "original"
        is FromPack -> "$pkg|$name"
        is Picture -> "image|$uri"
    }

    companion object {
        /** Also reads v0.10 values: nothing, "original" or "package|drawable". */
        fun decode(value: String?): IconChoice = when {
            value == null -> Inherit
            value == "original" -> Original
            value.startsWith("image|") -> Picture(value.removePrefix("image|"))
            '|' in value -> FromPack(value.substringBefore('|'), value.substringAfter('|'))
            else -> Original
        }
    }
}

/** "#RRGGBB" or "#AARRGGBB" to an ARGB int; null when invalid. */
fun parseColor(text: String): Int? {
    val hex = text.trim().removePrefix("#")
    if (hex.length != 6 && hex.length != 8) return null
    val value = hex.toLongOrNull(16) ?: return null
    return if (hex.length == 6) (0xFF000000L or value).toInt() else value.toInt()
}
