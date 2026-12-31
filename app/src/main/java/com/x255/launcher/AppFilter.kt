package com.x255.launcher

/** "ComponentInfo{pkg/.Cls}" to "pkg/pkg.Cls"; null for anything else. */
fun componentKey(raw: String): String? {
    val body = raw.substringAfter("ComponentInfo{", "").substringBefore('}').trim()
    if ('/' !in body) return null
    val (pkg, cls) = body.split('/', limit = 2)
    if (pkg.isEmpty() || cls.isEmpty()) return null
    return "$pkg/" + if (cls.startsWith('.')) pkg + cls else cls
}

fun resourceName(raw: String?): String? =
    raw?.trim()?.takeIf { it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() || c == '_' || c == '.' } }

/** A layered clock drawable that the pack declares as animatable. */
data class ClockSpec(
    val hourLayer: Int, val minuteLayer: Int, val secondLayer: Int,
    val defaultHour: Int, val defaultMinute: Int, val defaultSecond: Int
) {
    /** Drawable levels for the hour and minute layers, as used by Launcher3-compatible packs. */
    fun hourLevel(hour: Int, minute: Int) = (hour % 12 + 12 - defaultHour % 12) % 12 * 60 + minute
    /** Ten levels per second, as Launcher3 does. */
    fun secondLevel(second: Int) = (second + 60 - defaultSecond % 60) % 60 * 10
    fun minuteLevel(hour: Int, minute: Int) = hour % 12 * 60 + (minute + 60 - defaultMinute % 60) % 60
}

data class AppFilter(
    val map: Map<String, String> = emptyMap(),
    val backs: List<String> = emptyList(), val mask: String? = null, val upon: String? = null,
    val scale: Float = 1f,
    val calendars: Map<String, String> = emptyMap(), // component to drawable prefix
    val clocks: Map<String, ClockSpec> = emptyMap(), // drawable name to layer description
    val skipped: Int = 0
) {
    val masks get() = backs.isNotEmpty() || mask != null || upon != null
    val dynamic get() = calendars.isNotEmpty() || clocks.isNotEmpty()
}

/** Collects appfilter.xml start tags. The first valid mapping for a component wins. */
class AppFilterBuilder {
    private val map = LinkedHashMap<String, String>()
    private val backs = mutableListOf<String>()
    private var mask: String? = null
    private var upon: String? = null
    private var scale = 1f
    private val calendars = HashMap<String, String>()
    private val clocks = HashMap<String, ClockSpec>()
    private var skipped = 0

    fun tag(name: String, attributes: Map<String, String>) {
        fun images() = attributes.entries.filter { it.key.startsWith("img") }
            .sortedBy { it.key }.mapNotNull { resourceName(it.value) }
        when (name) {
            "item" -> {
                val key = attributes["component"]?.let(::componentKey)
                val drawable = resourceName(attributes["drawable"])
                if (key == null || drawable == null) skipped++ else if (key !in map) map[key] = drawable
            }
            "iconback" -> backs += images()
            "iconmask" -> mask = mask ?: images().firstOrNull()
            "iconupon" -> upon = upon ?: images().firstOrNull()
            "scale" -> attributes["factor"]?.toFloatOrNull()?.let { if (it > 0f) scale = it.coerceIn(0.1f, 2f) }
            "calendar" -> {
                val key = attributes["component"]?.let(::componentKey)
                val prefix = resourceName(attributes["prefix"])
                if (key == null || prefix == null) skipped++ else calendars[key] = prefix
            }
            "dynamic-clock" -> {
                val drawable = resourceName(attributes["drawable"]) ?: return
                fun n(k: String, d: Int) = attributes[k]?.toIntOrNull() ?: d
                clocks[drawable] = ClockSpec(n("hourLayerIndex", -1), n("minuteLayerIndex", -1),
                    n("secondLayerIndex", -1), n("defaultHour", 0), n("defaultMinute", 0), n("defaultSecond", 0))
            }
        }
    }

    fun build() = AppFilter(map, backs.distinct(), mask, upon, scale, calendars, clocks, skipped)
}

/** Largest width and height with the same aspect ratio that fit a square of [box]. */
fun fitSize(width: Int, height: Int, box: Int): Pair<Int, Int> {
    if (width <= 0 || height <= 0) return box to box
    return if (width >= height) box to maxOf(1, box * height / width) else maxOf(1, box * width / height) to box
}
