package com.nuvio.tv.core.apps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import androidx.core.graphics.PathParser

data class AppTileVisual(
    val foreground: Bitmap?,
    val tintColor: Int,
)

/**
 * Launcher artwork & subtle 135-degree brand tint extractor matching Paper `03 · Home Launcher`.
 * Draws AdaptiveIconDrawable.foreground (or transparent legacy icon) borderless without any white box,
 * and computes a calm 16% brand-tinted graphite top-left gradient stop for `#23242B` tiles.
 */
object AppTileArt {
    private const val SIZE = 192
    private const val BASE_R = 0x23
    private const val BASE_G = 0x24
    private const val BASE_B = 0x2B

    private val visualCache = LruCache<String, AppTileVisual>(128)

    private const val PLAY_STORE_PATH =
        "M22.018 13.298l-3.919 2.218-3.515-3.493 3.543-3.521 3.891 2.202a1.49 1.49 0 0 1 0 2.594z" +
            "M1.337.924a1.486 1.486 0 0 0-.112.568v21.017c0 .217.045.419.124.6l11.155-11.087L1.337.924z" +
            "m12.207 10.065l3.258-3.238L3.45.195a1.466 1.466 0 0 0-.946-.179l11.04 10.973z" +
            "m0 2.067l-11 10.933c.298.036.612-.016.906-.183l13.324-7.54-3.23-3.21z"

    fun loadForegroundAndTint(context: Context, packageName: String): AppTileVisual {
        visualCache.get(packageName)?.let { return it }

        val visual = if (packageName == "com.android.vending") {
            AppTileVisual(
                foreground = renderPlayStoreGlyph(),
                tintColor = Color.rgb(0x1F, 0x2A, 0x26),
            )
        } else {
            extractPackageVisual(context, packageName)
        }

        visualCache.put(packageName, visual)
        return visual
    }

    private fun renderPlayStoreGlyph(): Bitmap {
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val path: Path = PathParser.createPathFromPathData(PLAY_STORE_PATH)
        val matrix = Matrix()
        val scale = (SIZE * 0.84f) / 24f
        val offset = (SIZE - 24f * scale) / 2f
        matrix.setScale(scale, scale)
        matrix.postTranslate(offset, offset)
        path.transform(matrix)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#34A853")
            style = Paint.Style.FILL
        }
        canvas.drawPath(path, paint)
        return out
    }

    private fun extractPackageVisual(context: Context, packageName: String): AppTileVisual {
        val pm = context.packageManager
        val drawable = runCatching {
            val intent = pm.getLeanbackLaunchIntentForPackage(packageName)
                ?: pm.getLaunchIntentForPackage(packageName)
            val component = intent?.component
            if (component != null) pm.getActivityIcon(component) else pm.getApplicationIcon(packageName)
        }.getOrNull() ?: runCatching { pm.getApplicationIcon(packageName) }.getOrNull()

        if (drawable == null) {
            return AppTileVisual(null, Color.rgb(BASE_R, BASE_G, BASE_B))
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && drawable is AdaptiveIconDrawable) {
            val fg = drawable.foreground?.let { layer ->
                val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                // 72dp safe zone inside 108dp adaptive icon: draw 1.5x centered so glyph fills cleanly
                val off = (SIZE * 0.25f).toInt()
                layer.setBounds(-off, -off, SIZE + off, SIZE + off)
                layer.draw(c)
                bmp
            }
            val fgAccent = fg?.let { sampleVibrantAccent(it) }
            val tintSource = fgAccent ?: drawable.background?.let { bgLayer ->
                val bgBmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
                val c = Canvas(bgBmp)
                bgLayer.setBounds(0, 0, 48, 48)
                bgLayer.draw(c)
                sampleVibrantAccent(bgBmp)
            }
            val tint = tintSource?.let { mixSubtleTint(it) } ?: Color.rgb(BASE_R, BASE_G, BASE_B)
            if (fg != null) {
                return AppTileVisual(fg, tint)
            }
        }

        // Legacy or non-adaptive drawable: render directly onto transparent canvas (no white box)
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        drawable.setBounds(0, 0, SIZE, SIZE)
        drawable.draw(c)
        val accent = sampleVibrantAccent(bmp)
        val tint = accent?.let { mixSubtleTint(it) } ?: Color.rgb(BASE_R, BASE_G, BASE_B)
        return AppTileVisual(bmp, tint)
    }

    /** Samples the most representative vibrant (non-white, non-gray) hue in the bitmap. */
    private fun sampleVibrantAccent(b: Bitmap): Int? {
        var r = 0.0; var g = 0.0; var bl = 0.0; var weightSum = 0.0
        val hsv = FloatArray(3)
        val step = (b.width / 24).coerceAtLeast(1)
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                val p = b.getPixel(x, y)
                if (Color.alpha(p) > 140) {
                    val pr = Color.red(p)
                    val pg = Color.green(p)
                    val pb = Color.blue(p)
                    Color.RGBToHSV(pr, pg, pb, hsv)
                    if (hsv[1] >= 0.22f && hsv[2] >= 0.18f) {
                        val w = (hsv[1] * hsv[1]).toDouble()
                        r += pr * w
                        g += pg * w
                        bl += pb * w
                        weightSum += w
                    }
                }
                x += step
            }
            y += step
        }
        if (weightSum < 1.0) return null
        return Color.rgb(
            (r / weightSum).toInt().coerceIn(0, 255),
            (g / weightSum).toInt().coerceIn(0, 255),
            (bl / weightSum).toInt().coerceIn(0, 255),
        )
    }

    /** Mixes 16% of the brand accent into Graphite #23242B for the exact Paper 9VL-0 135° subtle tint. */
    private fun mixSubtleTint(accentColor: Int): Int {
        val alpha = 0.16f
        val r = (BASE_R * (1f - alpha) + Color.red(accentColor) * alpha).toInt().coerceIn(0, 255)
        val g = (BASE_G * (1f - alpha) + Color.green(accentColor) * alpha).toInt().coerceIn(0, 255)
        val b = (BASE_B * (1f - alpha) + Color.blue(accentColor) * alpha).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    /**
     * [source] as tile art: a square bitmap. Used for legacy Nuvio square icon-pack paths.
     */
    fun prepare(source: Bitmap, round: Boolean = false): Bitmap {
        val w = source.width.toFloat()
        val h = source.height.toFloat()
        if (kotlin.math.abs(w - h) <= maxOf(w, h) * 0.04f && cornersSolid(source)) {
            return Bitmap.createScaledBitmap(source, SIZE, SIZE, true)
        }
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val aspect = w / h
        val (fitW, fitH) = if (round) {
            val diameter = SIZE * 0.90f
            val width = diameter * aspect / kotlin.math.sqrt(1f + aspect * aspect)
            width to width / aspect
        } else {
            val box = SIZE * 0.80f
            if (aspect >= 1f) box to box / aspect else box * aspect to box
        }
        val left = (SIZE - fitW) / 2f
        val top = (SIZE - fitH) / 2f
        canvas.drawBitmap(source, null, RectF(left, top, left + fitW, top + fitH), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    /** An adaptive icon drawn full-bleed, or null for any other kind of icon. */
    fun fullBleed(drawable: Drawable): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || drawable !is AdaptiveIconDrawable) return null
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val off = (SIZE * 0.25f).toInt()
        listOfNotNull(drawable.background, drawable.foreground).forEach { layer ->
            layer.setBounds(-off, -off, SIZE + off, SIZE + off)
            layer.draw(canvas)
        }
        return out
    }

    /** True when the four corners are (almost) opaque, so the icon already fills its square. */
    private fun cornersSolid(b: Bitmap): Boolean {
        val m = (b.width * 0.03f).toInt().coerceAtLeast(1)
        val points = listOf(m to m, (b.width - 1 - m) to m, m to (b.height - 1 - m), (b.width - 1 - m) to (b.height - 1 - m))
        return points.all { (x, y) -> Color.alpha(b.getPixel(x, y)) >= 230 }
    }
}
