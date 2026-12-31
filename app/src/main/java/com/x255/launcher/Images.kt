package com.x255.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build

/** An upright bitmap, downsampled to about the needed size; null when unreadable. */
fun decodeImage(context: Context, uri: Uri, neededW: Int, neededH: Int): Bitmap? = runCatching {
    val resolver = context.contentResolver
    if (Build.VERSION.SDK_INT >= 28) {
        // ImageDecoder applies EXIF orientation itself
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize(sampleSize(info.size.width, info.size.height, neededW, neededH))
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        val orientation = runCatching {
            resolver.openInputStream(uri)!!.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
            }
        }.getOrDefault(1)
        val (degrees, mirror) = exifTransform(orientation)
        val turned = degrees == 90 || degrees == 270
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight,
                if (turned) neededH else neededW, if (turned) neededW else neededH)
        }
        val raw = resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options) }!!
        if (degrees == 0 && !mirror) raw else {
            val matrix = Matrix().apply {
                postRotate(degrees.toFloat())
                if (mirror) postScale(-1f, 1f)
            }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        }
    }
}.getOrNull()
