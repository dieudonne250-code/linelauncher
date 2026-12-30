package com.example.linelauncher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build

/** Rasterises an app's icon without its background tile and converts it to line art. */
object IconRenderer {
    private const val SIZE = 192
    private const val MARGIN = 10f
    private const val STROKE_RADIUS = 2.4f

    fun render(icon: Drawable): Bitmap {
        val glyph = glyphOf(icon)
        var raster = rasterise(glyph, null)
        var bounds = contentBounds(raster)
        // Some adaptive icons keep everything in the background layer.
        val layer = if (bounds == null) icon else glyph
        if (bounds == null) {
            raster = rasterise(icon, null)
            bounds = contentBounds(raster)
        }
        // Redraw cropped to the artwork so every icon has the same optical size.
        if (bounds != null) raster = rasterise(layer, bounds)

        val pixels = IntArray(SIZE * SIZE)
        raster.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        raster.recycle()
        val coverage = LineArt.trace(pixels, SIZE, STROKE_RADIUS)
        // White with alpha: the chosen colour is applied as a tint when drawing.
        for (i in pixels.indices) pixels[i] = (coverage[i] shl 24) or 0x00FFFFFF
        return Bitmap.createBitmap(pixels, SIZE, SIZE, Bitmap.Config.ARGB_8888)
    }

    private fun glyphOf(icon: Drawable): Drawable {
        if (icon !is AdaptiveIconDrawable) return icon
        if (Build.VERSION.SDK_INT >= 33) icon.monochrome?.let { return it }
        return icon.foreground ?: icon
    }

    private fun rasterise(drawable: Drawable, crop: Rect?): Bitmap {
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (crop != null) {
            val scale = (SIZE - 2 * MARGIN) / maxOf(crop.width(), crop.height())
            canvas.translate(SIZE / 2f, SIZE / 2f)
            canvas.scale(scale, scale)
            canvas.translate(-crop.exactCenterX(), -crop.exactCenterY())
        }
        val old = drawable.copyBounds()
        drawable.setBounds(0, 0, SIZE, SIZE)
        drawable.draw(canvas)
        drawable.bounds = old
        return bitmap
    }

    private fun contentBounds(bitmap: Bitmap): Rect? {
        val px = IntArray(SIZE * SIZE)
        bitmap.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE)
        val r = Rect(SIZE, SIZE, -1, -1)
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            if (px[y * SIZE + x] ushr 24 > 40) {
                r.left = minOf(r.left, x); r.top = minOf(r.top, y)
                r.right = maxOf(r.right, x + 1); r.bottom = maxOf(r.bottom, y + 1)
            }
        }
        return if (r.right < 0) null else r
    }
}
