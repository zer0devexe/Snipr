package com.radarchollos.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import com.radarchollos.R
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

object ImagenLoader {
    private const val LIMITE_DISCO = 25L * 1024 * 1024
    private val cache by lazy {
        object : LruCache<String, Bitmap>(12 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int =
                (value.byteCount / 1024).coerceAtLeast(1)
        }
    }
    private val principal by lazy { Handler(Looper.getMainLooper()) }
    private val disco = Any()
    private val executor = Executors.newFixedThreadPool(3) { tarea ->
        Thread(tarea, "snipr-img").apply { isDaemon = true }
    }

    /** Conserva la firma del cargador de miniaturas. */
    fun cargar(imageView: ImageView, url: String, onSinImagen: (() -> Unit)? = null) =
        cargar(imageView, url, 640, onSinImagen)

    /** Carga a una resolución acotada. Volver a llamar permite reintentar un fallo. */
    fun cargar(imageView: ImageView, url: String, ladoMaximo: Int, onSinImagen: (() -> Unit)? = null) {
        val limpia = url.trim()
        val solicitud = Any()
        imageView.tag = solicitud
        imageView.setImageDrawable(ColorDrawable(imageView.context.getColor(R.color.snipr_superficie_alta)))
        if (!limpia.startsWith("https://") && !limpia.startsWith("http://")) {
            onSinImagen?.invoke()
            return
        }

        val directorio = File(imageView.context.cacheDir, "snipr_imgs")
        val limite = ladoMaximo.coerceIn(1, 2048)
        val clave = claveImagen(limpia)
        val claveMemoria = "$clave:$limite"
        cache.get(claveMemoria)?.let {
            imageView.setImageBitmap(it)
            return
        }
        executor.execute {
            val archivo = File(directorio, "$clave.img")
            val imagen = try {
                leerEnDisco(archivo, limite) ?: descargar(directorio, archivo, limpia, limite)
            } catch (_: IOException) {
                null
            }
            if (imagen != null) cache.put(claveMemoria, imagen)
            principal.post {
                if (imageView.tag === solicitud) {
                    if (imagen == null) onSinImagen?.invoke() else imageView.setImageBitmap(imagen)
                }
            }
        }
    }

    private fun leerEnDisco(archivo: File, limite: Int): Bitmap? = synchronized(disco) {
        if (!archivo.isFile) return@synchronized null
        decodificar(archivo, limite)?.also { archivo.setLastModified(System.currentTimeMillis()) }
            ?: run { archivo.delete(); null }
    }

    private fun descargar(directorio: File, destino: File, url: String, limite: Int): Bitmap? {
        directorio.mkdirs()
        val temporal = File.createTempFile("snipr-", ".tmp", directorio)
        var conexion: HttpURLConnection? = null
        try {
            conexion = URL(url).openConnection() as? HttpURLConnection ?: return null
            conexion.connectTimeout = 8_000
            conexion.readTimeout = 10_000
            conexion.setRequestProperty("User-Agent", "Snipr/1.0")
            if (conexion.responseCode !in 200..299) return null
            conexion.inputStream.use { entrada ->
                temporal.outputStream().use { salida ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val leidos = entrada.read(buffer)
                        if (leidos < 0) break
                        total += leidos
                        if (total > LIMITE_DISCO) return null
                        salida.write(buffer, 0, leidos)
                    }
                }
            }
            val imagen = decodificar(temporal, limite) ?: return null
            synchronized(disco) {
                if (temporal.renameTo(destino)) {
                    destino.setLastModified(System.currentTimeMillis())
                    limpiarCacheImagenes(directorio, LIMITE_DISCO)
                }
            }
            return imagen
        } finally {
            conexion?.disconnect()
            temporal.delete()
        }
    }

    private fun decodificar(archivo: File, limite: Int): Bitmap? = try {
        val opciones = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(archivo.path, opciones)
        if (opciones.outWidth <= 0 || opciones.outHeight <= 0) null else {
            opciones.inJustDecodeBounds = false
            opciones.inSampleSize = muestraImagen(opciones.outWidth, opciones.outHeight, limite)
            BitmapFactory.decodeFile(archivo.path, opciones)
        }
    } catch (_: OutOfMemoryError) {
        null
    }
}

internal fun claveImagen(url: String): String =
    MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

internal fun muestraImagen(ancho: Int, alto: Int, limite: Int): Int {
    val lado = maxOf(ancho, alto).toLong()
    val objetivo = limite.coerceAtLeast(1)
    var muestra = 1
    while ((lado + muestra - 1) / muestra > objetivo && muestra <= Int.MAX_VALUE / 2) muestra *= 2
    return muestra
}

internal fun limpiarCacheImagenes(directorio: File, maxBytes: Long) {
    val archivos = directorio.listFiles { archivo -> archivo.isFile && archivo.extension == "img" }
        ?.sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name }) ?: return
    var total = archivos.sumOf { it.length() }
    for (archivo in archivos) {
        if (total <= maxBytes.coerceAtLeast(0)) break
        val bytes = archivo.length()
        if (archivo.delete()) total -= bytes
    }
}
