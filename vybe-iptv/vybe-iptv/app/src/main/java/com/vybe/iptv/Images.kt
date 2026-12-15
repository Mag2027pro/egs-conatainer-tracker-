package com.vybe.iptv

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.util.concurrent.Executors

/** Logos et affiches : téléchargés en arrière-plan et gardés en mémoire. */
object Images {
    private val pool = Executors.newFixedThreadPool(4)
    private val main = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun load(view: ImageView, url: String) {
        view.tag = url
        val cached = if (url.isEmpty()) null else cache.get(url)
        view.setImageBitmap(cached)
        if (cached != null || !url.startsWith("http")) return
        pool.execute {
            // La case a peut-être défilé hors de l'écran entre-temps.
            if (view.tag != url) return@execute
            val bitmap = runCatching { decode(Net.open(url).use { it.readBytes() }) }.getOrNull()
                ?: return@execute
            cache.put(url, bitmap)
            main.post { if (view.tag == url) view.setImageBitmap(bitmap) }
        }
    }

    /** Réduit les grandes images pour ne pas saturer la mémoire de la TV. */
    private fun decode(data: ByteArray): Bitmap? {
        val options = BitmapFactory.Options()
        options.inJustDecodeBounds = true
        BitmapFactory.decodeByteArray(data, 0, data.size, options)
        var sample = 1
        while (options.outWidth / sample > 500 || options.outHeight / sample > 700) sample *= 2
        options.inJustDecodeBounds = false
        options.inSampleSize = sample
        return BitmapFactory.decodeByteArray(data, 0, data.size, options)
    }
}
