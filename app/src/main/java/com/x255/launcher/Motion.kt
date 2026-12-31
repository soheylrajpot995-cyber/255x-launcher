package com.x255.launcher

/** [offset] is a fraction of the height, positive downwards. */
data class Frame(val alpha: Float, val scale: Float, val offset: Float)

fun duration(anim: Anim, speed: Int): Int = when (anim) {
    Anim.NONE -> 0
    Anim.MINIMAL -> 100
    Anim.SMOOTH -> 360
    else -> 240
} * 100 / speed.coerceIn(50, 200)

/** The look of an entrance at progress [t] from 0 to 1. */
fun frame(anim: Anim, t: Float): Frame = when (anim) {
    Anim.FADE, Anim.MINIMAL -> Frame(t, 1f, 0f)
    Anim.SLIDE -> Frame(1f, 1f, (1f - t) * 0.35f)
    Anim.SCALE -> Frame(t, 0.85f + 0.15f * t, 0f)
    Anim.ZOOM -> Frame(t, 1.25f - 0.25f * t, 0f)
    Anim.SMOOTH -> Frame(t, 0.95f + 0.05f * t, (1f - t) * 0.08f)
    Anim.NONE -> Frame(1f, 1f, 0f)
}
