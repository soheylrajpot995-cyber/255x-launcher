package com.x255.launcher

/** Home-screen look. Columns, rows and the dock slot count stay in [Layout]. */
data class HomeAppearance(
    val iconSize: Int = 44, val iconGap: Int = 2, val hSpacing: Int = 0, val vSpacing: Int = 0,
    val labelSize: Int = 11, val labelColor: Int = 0, val labels: Boolean = true,
    val font: LabelFont = LabelFont.DEFAULT, val pagePadding: Int = 0, val top: Int = 0, val bottom: Int = 0,
    val dim: Int = 35, val secondHand: Boolean = true
) {
    fun encode() = encodeMap(mapOf("iconSize" to iconSize, "iconGap" to iconGap, "hSpacing" to hSpacing,
        "vSpacing" to vSpacing, "labelSize" to labelSize, "labelColor" to labelColor, "labels" to labels,
        "font" to font.name, "pagePadding" to pagePadding, "top" to top, "bottom" to bottom, "dim" to dim,
        "secondHand" to secondHand))

    companion object {
        fun decode(text: String): HomeAppearance {
            val f = Fields(text)
            return HomeAppearance(f.int("iconSize", 44, 24..96), f.int("iconGap", 2, 0..24),
                f.int("hSpacing", 0, 0..24), f.int("vSpacing", 0, 0..24), f.int("labelSize", 11, 8..20),
                f.int("labelColor", 0), f.flag("labels", true), f.choice("font", LabelFont.DEFAULT),
                f.int("pagePadding", 0, 0..40), f.int("top", 0, 0..120), f.int("bottom", 0, 0..120),
                f.int("dim", 35, 0..90), f.flag("secondHand", true))
        }
    }
}

data class DockAppearance(
    val visible: Boolean = true, val height: Int = 64, val iconSize: Int = 44,
    val color: Int = 0, val opacity: Int = 0, val corner: Int = 0
) {
    fun encode() = encodeMap(mapOf("visible" to visible, "height" to height, "iconSize" to iconSize,
        "color" to color, "opacity" to opacity, "corner" to corner))

    companion object {
        fun decode(text: String): DockAppearance {
            val f = Fields(text)
            return DockAppearance(f.flag("visible", true), f.int("height", 64, 48..140),
                f.int("iconSize", 44, 24..96), f.int("color", 0), f.int("opacity", 0, 0..100),
                f.int("corner", 0, 0..48))
        }
    }
}
