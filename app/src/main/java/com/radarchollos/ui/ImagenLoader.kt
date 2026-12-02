package com.radarchollos.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Cargador de imágenes ligero sin dependencias externas con caché LRU en memoria. */
object ImagenLoader {

    private const val MAX_CACHE_KB = 12 * 1024
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 10_000

    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private val executor = Executors.newFixedThreadPool(3) { runnable ->
        Thread(runnable, "snipr-img").apply { isDaemon = true }
    }

    /**
     * Carga [url] en [imageView] usando caché en memoria y descarga asíncrona.
     * Si la URL no es HTTP/HTTPS o la descarga falla, invoca [onSinImagen] en el hilo principal.
     */
    fun cargar(imageView: ImageView, url: String, onSinImagen: (() -> Unit)? = null) {
        val limpia = url.trim()
        if (!limpia.startsWith("https://") && !limpia.startsWith("http://")) {
            imageView.tag = null
            onSinImagen?.invoke()
            return
        }

        imageView.tag = limpia
        val enCache = cache.get(limpia)
        if (enCache != null) {
            imageView.setImageBitmap(enCache)
            return
        }

        executor.execute {
            val bitmap = descargar(limpia)
            if (bitmap != null) {
                cache.put(limpia, bitmap)
                mainHandler.post {
                    if (imageView.tag == limpia) {
                        imageView.setImageBitmap(bitmap)
                    }
                }
            } else {
                mainHandler.post {
                    if (imageView.tag == limpia) {
                        onSinImagen?.invoke()
                    }
                }
            }
        }
    }

    private fun descargar(url: String): Bitmap? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as? HttpURLConnection) ?: return null
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "Snipr/1.0")
            if (conn.responseCode in 200..299) {
                conn.inputStream.use { stream -> BitmapFactory.decodeStream(stream) }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
