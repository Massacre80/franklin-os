package com.jio.franklin.voice.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Small poster/logo loader: decodes at tile size, keeps a few MB in memory. No extra library. */
object TileImages {
    private val cache = object : LruCache<String, ImageBitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun cached(url: String): ImageBitmap? = cache.get(url)

    suspend fun load(context: Context, url: String, maxPx: Int): ImageBitmap? = cache.get(url) ?: withContext(Dispatchers.IO) {
        runCatching {
            val bytes = open(context, url)?.use { it.readBytes() } ?: return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
        }.getOrNull()?.also { cache.put(url, it) }
    }

    private fun open(context: Context, url: String): InputStream? = when {
        url.startsWith("http://") || url.startsWith("https://") -> {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000; readTimeout = 8000; instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Assistant/1.0 (Android TV)")
            }
            if (conn.responseCode in 200..299) conn.inputStream else { conn.disconnect(); null }
        }
        else -> context.contentResolver.openInputStream(Uri.parse(url))
    }
}

@Composable
fun RemoteImage(url: String?, maxPx: Int, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop, fallback: @Composable () -> Unit = {}) {
    if (url == null) { fallback(); return }
    val context = LocalContext.current
    var image by remember(url) { mutableStateOf(TileImages.cached(url)) }
    var failed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        if (image == null) {
            image = TileImages.load(context, url, maxPx)
            failed = image == null
        }
    }
    val img = image
    if (img != null) Image(img, contentDescription = null, modifier = modifier, contentScale = contentScale)
    else if (failed) fallback()
}
