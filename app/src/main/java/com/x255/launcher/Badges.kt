package com.x255.launcher

enum class BadgeCorner(val title: String) {
    TOP_END("Top right"), TOP_START("Top left"), BOTTOM_END("Bottom right"), BOTTOM_START("Bottom left")
}

enum class AppBadge(val title: String) { DEFAULT("Default"), OFF("Hidden"), DOT("Dot"), NUMBER("Number") }

enum class BadgeSurface { HOME, DOCK }

data class BadgeStyle(
    val enabled: Boolean = true, val numbers: Boolean = false, val size: Int = 16,
    val corner: BadgeCorner = BadgeCorner.TOP_END, val color: Int = 0xFFD32F2F.toInt()
)

data class BadgeConfiguration(
    val enabled: Boolean = false, val home: BadgeStyle = BadgeStyle(), val dock: BadgeStyle = BadgeStyle(),
    val apps: Map<String, AppBadge> = emptyMap() // by package
) {
    fun style(surface: BadgeSurface) = if (surface == BadgeSurface.DOCK) dock else home
    fun set(pkg: String, value: AppBadge) =
        copy(apps = if (value == AppBadge.DEFAULT) apps - pkg else apps + (pkg to value))

    /** What to draw: null for nothing, "" for a dot, otherwise the number. */
    fun text(pkg: String, count: Int, surface: BadgeSurface): String? {
        val style = style(surface)
        val own = apps[pkg] ?: AppBadge.DEFAULT
        if (!enabled || !style.enabled || count <= 0 || own == AppBadge.OFF) return null
        val number = own == AppBadge.NUMBER || own == AppBadge.DEFAULT && style.numbers
        return if (!number) "" else if (count > 99) "99+" else count.toString()
    }

    fun encode(): String {
        fun style(prefix: String, s: BadgeStyle) = mapOf(
            "$prefix.enabled" to s.enabled, "$prefix.numbers" to s.numbers, "$prefix.size" to s.size,
            "$prefix.corner" to s.corner.name, "$prefix.color" to s.color)
        return encodeMap(mapOf("enabled" to enabled,
            "apps" to apps.entries.joinToString(";") { "${enc(it.key)}:${it.value.name}" }) +
            style("home", home) + style("dock", dock))
    }

    companion object {
        fun decode(text: String): BadgeConfiguration {
            val f = Fields(text)
            fun style(prefix: String) = BadgeStyle(
                f.flag("$prefix.enabled", true), f.flag("$prefix.numbers", false), f.int("$prefix.size", 16, 8..28),
                f.choice("$prefix.corner", BadgeCorner.TOP_END), f.int("$prefix.color", 0xFFD32F2F.toInt()))
            val apps = f.text("apps", "").split(';').mapNotNull { part ->
                runCatching { dec(part.substringBefore(':')) to AppBadge.valueOf(part.substringAfter(':')) }.getOrNull()
            }.toMap()
            return BadgeConfiguration(f.flag("enabled", false), style("home"), style("dock"), apps)
        }
    }
}

/** The only things read from a notification. Titles and text are never looked at. */
data class Posted(val pkg: String, val number: Int, val ongoing: Boolean, val summary: Boolean, val canBadge: Boolean)

/** Notifications waiting per package. Ongoing ones (music, downloads) and muted channels don't count. */
fun countsFor(posted: List<Posted>): Map<String, Int> =
    posted.filter { !it.ongoing && it.canBadge }.groupBy { it.pkg }.mapValues { (_, list) ->
        // a group summary repeats its members; it counts only when it is all there is
        val members = list.filter { !it.summary }.ifEmpty { list.take(1) }
        members.sumOf { it.number.coerceAtLeast(1) }
    }
