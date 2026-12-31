package com.x255.launcher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.view.WindowManager
import java.io.File
import java.util.UUID

/** Applies wallpapers through Android's WallpaperManager. */
class LauncherWallpaperManager(private val context: Context) {
    private val system = WallpaperManager.getInstance(context)

    val allowed get() = system.isWallpaperSupported && system.isSetWallpaperAllowed

    fun screenSize(): Pair<Int, Int> {
        val windows = context.getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= 30) windows.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        else {
            val metrics = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            windows.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    /** Scrolling and centered wallpapers are twice as wide as the screen. */
    fun targetSize(mode: ScrollMode) = screenSize().let { (w, h) -> (if (mode == ScrollMode.STATIC) w else w * 2) to h }

    /** [home] and [lock] choose the screens. False when the system refused. */
    fun apply(bitmap: Bitmap, home: Boolean, lock: Boolean): Boolean = runCatching {
        val which = (if (home) WallpaperManager.FLAG_SYSTEM else 0) or (if (lock) WallpaperManager.FLAG_LOCK else 0)
        system.setBitmap(bitmap, null, true, which) != 0
    }.getOrDefault(false)

    /** [position] is the page plus the swipe fraction. Some devices ignore offsets. */
    fun scroll(token: IBinder?, position: Float, pages: Int, mode: ScrollMode) {
        if (token == null) return
        runCatching {
            val x = if (mode == ScrollMode.SCROLLING && pages > 1) (position / (pages - 1)).coerceIn(0f, 1f) else 0.5f
            system.setWallpaperOffsetSteps(if (pages > 1) 1f / (pages - 1) else 1f, 0f)
            system.setWallpaperOffsets(token, x, 0.5f)
        }
    }
}

/** Built-in and imported wallpapers. Imports are private copies, so deleting one never touches the gallery. */
class WallpaperRepository(private val context: Context) {
    private val folder = File(context.filesDir, "wallpapers")

    fun imported(): List<String> = folder.list()?.sortedDescending().orEmpty()

    fun import(uri: Uri): String? = runCatching {
        val bitmap = decodeImage(context, uri, 2160, 2560) ?: return null
        folder.mkdirs()
        val name = "${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(6)}.jpg"
        val file = File(folder, name)
        val written = file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        if (!written) { file.delete(); return null }
        name
    }.getOrNull()

    fun delete(name: String) { File(folder, File(name).name).delete() }

    private fun open(source: WallpaperSource) = when (source) {
        is WallpaperSource.Asset -> context.assets.open(source.path)
        is WallpaperSource.Imported -> File(folder, File(source.file).name).inputStream()
        is WallpaperSource.Colors -> error("colors have no stream")
    }

    /** A downsampled image with its stored size, for positioning on screen. */
    fun load(source: WallpaperSource, maxW: Int, maxH: Int): Triple<Bitmap, Int, Int>? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(source).use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxW, maxH)
        }
        Triple(open(source).use { BitmapFactory.decodeStream(it, null, options) }!!, bounds.outWidth, bounds.outHeight)
    }.getOrNull()

    /**
     * Draws the wallpaper for a [width] x [height] target, shrunk by [shrink] for previews.
     * Null when an image is missing or damaged.
     */
    fun render(source: WallpaperSource, config: WallpaperConfiguration, width: Int, height: Int, shrink: Int = 1): Bitmap? =
        runCatching {
            val out = Bitmap.createBitmap(width / shrink, height / shrink, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.scale(1f / shrink, 1f / shrink)
            if (source is WallpaperSource.Colors) {
                if (source.colors.size == 1) canvas.drawColor(source.colors[0])
                else canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint(Paint.DITHER_FLAG).apply {
                    shader = LinearGradient(0f, 0f, 0f, height.toFloat(), source.colors.toIntArray(), null,
                        Shader.TileMode.CLAMP)
                })
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                open(source).use { BitmapFactory.decodeStream(it, null, bounds) }
                // placement uses the stored size, so "Original size" does not depend on downsampling
                val p = place(bounds.outWidth, bounds.outHeight, width, height, config)
                val options = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight,
                        (p.width / shrink).toInt(), (p.height / shrink).toInt())
                }
                val image = open(source).use { BitmapFactory.decodeStream(it, null, options) }!!
                canvas.drawColor(config.background)
                canvas.drawBitmap(image, null, RectF(p.left, p.top, p.left + p.width, p.top + p.height),
                    Paint(Paint.FILTER_BITMAP_FLAG))
            }
            out
        }.getOrNull()
}
