package com.x255.launcher

enum class Motion(val title: String) {
    FOLDER("Folders"), DRAWER("App drawer"), SEARCH("Search"), MODE("Mode switching")
}

enum class PageMotion(val title: String) { SLIDE("Slide"), FADE("Fade"), SCALE("Scale"), DEPTH("Depth") }
enum class PressMotion(val title: String) { NONE("None"), SHRINK("Shrink"), GROW("Grow") }

data class AnimationConfiguration(
    val speed: Int = 100, val intensity: Int = 100, val reduced: Boolean = false, val off: Boolean = false,
    val styles: Map<Motion, Anim> = emptyMap(), // missing: the drawer's or folder's own setting
    val pages: PageMotion = PageMotion.SLIDE, val press: PressMotion = PressMotion.NONE
) {
    val still get() = off || reduced

    /** The style to use for [motion] when the item itself asks for [own]. */
    fun style(motion: Motion, own: Anim): Anim {
        val chosen = styles[motion] ?: own
        return when {
            off || chosen == Anim.NONE -> Anim.NONE
            reduced -> Anim.MINIMAL // a short fade with no movement
            else -> chosen
        }
    }

    fun combinedSpeed(own: Int) = (own * speed / 100).coerceIn(50, 200)
    val strength get() = if (still) 0f else intensity / 100f

    fun encode() = encodeMap(mapOf(
        "speed" to speed, "intensity" to intensity, "reduced" to reduced, "off" to off,
        "pages" to pages.name, "press" to press.name) +
        Motion.entries.associate { "style.${it.name}" to (styles[it]?.name ?: "") })

    companion object {
        fun decode(text: String): AnimationConfiguration {
            val f = Fields(text)
            return AnimationConfiguration(
                f.int("speed", 100, 50..200), f.int("intensity", 100, 0..200), f.flag("reduced", false),
                f.flag("off", false),
                Motion.entries.mapNotNull { m ->
                    Anim.entries.find { it.name == f.text("style.${m.name}", "") }?.let { m to it }
                }.toMap(),
                f.choice("pages", PageMotion.SLIDE), f.choice("press", PressMotion.NONE))
        }
    }
}

/** Makes movement and scaling stronger or weaker; fading is unchanged. */
fun intensify(frame: Frame, strength: Float) =
    Frame(frame.alpha, 1f + (frame.scale - 1f) * strength, frame.offset * strength + 0f)

/** A page [distance] pages away from the middle of the screen, from -1 to 1. */
fun pageFrame(motion: PageMotion, distance: Float, strength: Float): Frame {
    val away = kotlin.math.abs(distance).coerceAtMost(1f) * strength.coerceAtMost(1.5f)
    return when (motion) {
        PageMotion.SLIDE -> Frame(1f, 1f, 0f)
        PageMotion.FADE -> Frame((1f - away).coerceIn(0f, 1f), 1f, 0f)
        PageMotion.SCALE -> Frame(1f, 1f - 0.15f * away, 0f)
        PageMotion.DEPTH -> Frame((1f - 0.6f * away).coerceIn(0f, 1f), 1f - 0.25f * away, 0f)
    }
}
