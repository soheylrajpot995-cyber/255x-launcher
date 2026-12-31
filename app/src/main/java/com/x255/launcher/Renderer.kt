package com.x255.launcher

import android.content.Context
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.os.Build
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

const val ICON_PX = 144

enum class Dynamic { NONE, CALENDAR, CLOCK }
data class Rendered(val bitmap: Bitmap, val dynamic: Dynamic = Dynamic.NONE)

/** The one place app, folder-content and preview icons are drawn. Safe to call off the main thread. */
class IconRenderer(private val context: Context) {
    private val packs = ConcurrentHashMap<String, IconPack>()

    private fun updated(pkg: String): Long? =
        runCatching { context.packageManager.getPackageInfo(pkg, 0).lastUpdateTime }.getOrNull()

    /** Null once the pack is uninstalled; reloaded after it is updated. */
    fun pack(pkg: String): IconPack? {
        val time = updated(pkg) ?: run { packs.remove(pkg); return null }
        packs[pkg]?.takeIf { it.updated == time }?.let { return it }
        return IconPack(context, pkg, time).also { packs[pkg] = it }
    }

    fun clear() = packs.clear()

    /**
     * [original] is the app's own icon. Anything that fails falls back to it, so an app is never
     * dropped because of a missing resource.
     */
    fun render(
        key: String, original: () -> Drawable?, choice: IconChoice, globalPack: String?,
        look: IconAppearance, seconds: Boolean = false, now: Calendar = Calendar.getInstance()
    ): Rendered = runCatching {
        when (choice) {
            IconChoice.Original -> null
            is IconChoice.Picture -> picture(choice.uri)?.let { Rendered(shaped(BitmapArt(it), look)) }
            is IconChoice.FromPack -> pack(choice.pkg)?.drawable(choice.name)?.let { Rendered(shaped(DrawableArt(it), look)) }
            IconChoice.Inherit -> globalPack?.let(::pack)?.let { themed(it, key, original, look, seconds, now) }
        }
    }.getOrNull() ?: Rendered(plain(original, look))

    private fun plain(original: () -> Drawable?, look: IconAppearance): Bitmap {
        val drawable = runCatching { original() }.getOrNull() ?: context.packageManager.defaultActivityIcon
        return runCatching { monochrome(drawable, look) ?: shaped(DrawableArt(drawable), look) }
            .getOrElse { shaped(DrawableArt(context.packageManager.defaultActivityIcon), IconAppearance()) }
    }

    private fun themed(
        pack: IconPack, key: String, original: () -> Drawable?, look: IconAppearance, seconds: Boolean, now: Calendar
    ): Rendered? {
        val filter = pack.filter
        filter.calendars[key]?.let { prefix ->
            pack.drawable("$prefix${now.get(Calendar.DAY_OF_MONTH)}")
                ?.let { return Rendered(shaped(DrawableArt(it), look), Dynamic.CALENDAR) }
        }
        filter.map[key]?.let { name ->
            val drawable = pack.drawable(name) ?: return@let
            val clock = filter.clocks[name]
            val ticking = clock != null && setClock(drawable, clock, seconds, now)
            return Rendered(shaped(DrawableArt(drawable), look), if (ticking) Dynamic.CLOCK else Dynamic.NONE)
        }
        if (!filter.masks) return null
        val art = runCatching { original() }.getOrNull() ?: return null
        return Rendered(resized(masked(pack, key, art), look))
    }

    /** The second hand stays at rest unless [seconds] is set. */
    private fun setClock(drawable: Drawable, spec: ClockSpec, seconds: Boolean, now: Calendar): Boolean {
        val face = if (drawable is AdaptiveIconDrawable) drawable.foreground else drawable
        val layers = face as? LayerDrawable ?: return false
        val hour = now.get(Calendar.HOUR_OF_DAY)
        val minute = now.get(Calendar.MINUTE)
        fun set(index: Int, level: Int): Boolean {
            if (index !in 0 until layers.numberOfLayers) return false
            layers.getDrawable(index).level = level
            return true
        }
        val h = set(spec.hourLayer, spec.hourLevel(hour, minute))
        val m = set(spec.minuteLayer, spec.minuteLevel(hour, minute))
        set(spec.secondLayer, if (seconds) spec.secondLevel(now.get(Calendar.SECOND)) else 0)
        return h || m
    }

    /** iconback behind, the scaled original cut by iconmask, iconupon on top. */
    private fun masked(pack: IconPack, key: String, original: Drawable): Bitmap {
        val filter = pack.filter
        val out = blank()
        val canvas = Canvas(out)
        val size = (ICON_PX * filter.scale).toInt().coerceAtLeast(1)
        val inset = (ICON_PX - size) / 2
        DrawableArt(original).draw(canvas, Rect(inset, inset, inset + size, inset + size))
        fun layer(name: String?, mode: PorterDuff.Mode?) {
            val drawable = name?.let(pack::drawable) ?: return
            val bitmap = blank()
            drawable.setBounds(0, 0, ICON_PX, ICON_PX)
            drawable.draw(Canvas(bitmap))
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            if (mode != null) paint.xfermode = PorterDuffXfermode(mode)
            canvas.drawBitmap(bitmap, 0f, 0f, paint)
        }
        layer(filter.mask, PorterDuff.Mode.DST_OUT)
        if (filter.backs.isNotEmpty())
            layer(filter.backs[Math.floorMod(key.hashCode(), filter.backs.size)], PorterDuff.Mode.DST_OVER)
        layer(filter.upon, null)
        return out
    }

    private interface Art {
        fun draw(canvas: Canvas, box: Rect)
    }

    private class DrawableArt(val drawable: Drawable) : Art {
        override fun draw(canvas: Canvas, box: Rect) {
            val (w, h) = fitSize(drawable.intrinsicWidth, drawable.intrinsicHeight, box.width())
            val left = box.centerX() - w / 2
            val top = box.centerY() - h / 2
            drawable.setBounds(left, top, left + w, top + h)
            drawable.draw(canvas)
        }
    }

    private class BitmapArt(val bitmap: Bitmap) : Art {
        override fun draw(canvas: Canvas, box: Rect) {
            val (w, h) = fitSize(bitmap.width, bitmap.height, box.width())
            val left = box.centerX() - w / 2
            val top = box.centerY() - h / 2
            canvas.drawBitmap(bitmap, null, Rect(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
        }
    }

    private fun blank() = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
    private fun all() = Rect(0, 0, ICON_PX, ICON_PX)

    private fun shaped(art: Art, look: IconAppearance): Bitmap {
        val out = blank()
        val canvas = Canvas(out)
        val pad = ICON_PX * look.padding / 100
        val inner = Rect(pad, pad, ICON_PX - pad, ICON_PX - pad)
        val adaptive = (art as? DrawableArt)?.drawable as? AdaptiveIconDrawable
        if (look.shape == IconShape.SYSTEM) {
            art.draw(canvas, inner)
        } else {
            val base = if (look.background != 0) look.background else Color.WHITE
            val alpha = Color.alpha(base) * look.backgroundOpacity / 100
            canvas.drawColor((base and 0x00FFFFFF) or (alpha shl 24))
            if (adaptive != null) {
                // layers are 108dp with 72dp visible
                val extra = inner.width() / 4
                adaptive.background?.mutate()?.alpha = 255 * look.backgroundOpacity / 100
                listOfNotNull(adaptive.background, adaptive.foreground).forEach {
                    it.setBounds(inner.left - extra, inner.top - extra, inner.right + extra, inner.bottom + extra)
                    it.draw(canvas)
                }
            } else {
                val margin = inner.width() / 10
                art.draw(canvas, Rect(inner.left + margin, inner.top + margin, inner.right - margin, inner.bottom - margin))
            }
            clip(canvas, look)
        }
        return resized(out, look)
    }

    private fun clip(canvas: Canvas, look: IconAppearance) {
        val custom = if (look.shape == IconShape.CUSTOM) picture(look.mask) else null
        val mask = blank()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (custom != null) Canvas(mask).drawBitmap(custom, null, all(), paint)
        else Canvas(mask).drawPath(shapePath(look.shape, ICON_PX.toFloat()), paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        canvas.drawBitmap(mask, 0f, 0f, paint)
    }

    private fun resized(source: Bitmap, look: IconAppearance): Bitmap {
        if (look.scale >= 100) return source
        val out = blank()
        val size = ICON_PX * look.scale / 100
        val inset = (ICON_PX - size) / 2
        Canvas(out).drawBitmap(source, null, Rect(inset, inset, inset + size, inset + size),
            Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** Android 13 themed icon, for apps that supply a monochrome layer. */
    private fun monochrome(drawable: Drawable, look: IconAppearance): Bitmap? {
        if (!look.themed || Build.VERSION.SDK_INT < 33 || drawable !is AdaptiveIconDrawable) return null
        val glyph = drawable.monochrome?.mutate() ?: return null
        val night = context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val background = context.getColor(if (night) android.R.color.system_accent1_800 else android.R.color.system_accent1_100)
        val tint = context.getColor(if (night) android.R.color.system_accent1_100 else android.R.color.system_accent1_800)
        val out = blank()
        val canvas = Canvas(out)
        canvas.drawColor(background)
        val pad = ICON_PX * look.padding / 100
        val extra = (ICON_PX - 2 * pad) / 4
        glyph.setTint(tint)
        glyph.setBounds(pad - extra, pad - extra, ICON_PX - pad + extra, ICON_PX - pad + extra)
        glyph.draw(canvas)
        clip(canvas, if (look.shape == IconShape.SYSTEM) look.copy(shape = IconShape.CIRCLE) else look)
        return resized(out, look)
    }

    /** A gallery image, upright; null when it was deleted or access was lost. */
    fun picture(uri: String): Bitmap? =
        if (uri.isEmpty()) null else decodeImage(context, Uri.parse(uri), ICON_PX, ICON_PX)
}

fun shapePath(shape: IconShape, size: Float): Path = Path().apply {
    val half = size / 2
    when (shape) {
        IconShape.CIRCLE -> addCircle(half, half, half, Path.Direction.CW)
        IconShape.ROUNDED -> addRoundRect(0f, 0f, size, size, size * 0.22f, size * 0.22f, Path.Direction.CW)
        IconShape.SQUIRCLE -> {
            val k = size * 0.08f
            moveTo(half, 0f)
            cubicTo(size - k, 0f, size, k, size, half)
            cubicTo(size, size - k, size - k, size, half, size)
            cubicTo(k, size, 0f, size - k, 0f, half)
            cubicTo(0f, k, k, 0f, half, 0f)
            close()
        }
        IconShape.TEARDROP -> {
            val small = size * 0.12f
            addRoundRect(RectF(0f, 0f, size, size),
                floatArrayOf(half, half, half, half, small, small, half, half), Path.Direction.CW)
        }
        // CUSTOM without a readable mask image falls back to the full square
        IconShape.CUSTOM, IconShape.SYSTEM -> addRect(0f, 0f, size, size, Path.Direction.CW)
    }
}
