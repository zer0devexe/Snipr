package com.radarchollos.network

import com.radarchollos.domain.Anuncio
import com.radarchollos.domain.Busqueda
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream

class HttpFrenado(val code: Int, val retryAfterSec: Int? = null) :
    Exception("Wallapop ha respondido $code")

object WallapopClient {
    fun buscar(b: Busqueda): List<Anuncio> {
        val producto = b.producto.trim()
        if (producto.isEmpty()) return emptyList()
        val radioKm = b.radioKm.coerceIn(1, 500)
        val q = listOf(
            "keywords" to producto,
            "latitude" to b.ciudad.lat,
            "longitude" to b.ciudad.lon,
            "distance" to radioKm * 1000,
            "order_by" to "newest",
            "source" to "search_box",
        ).joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v.toString(), "UTF-8") }
        val con = URL("https://api.wallapop.com/api/v3/search?$q").openConnection() as HttpURLConnection
        con.connectTimeout = 15_000
        con.readTimeout = 20_000
        con.instanceFollowRedirects = true
        con.useCaches = false
        con.setRequestProperty("X-DeviceOS", "0")
        con.setRequestProperty("Accept", "application/json")
        con.setRequestProperty("Accept-Language", "es-ES,es;q=0.9")
        con.setRequestProperty("Accept-Encoding", "gzip")
        con.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
        )
        try {
            val code = con.responseCode
            if (code == 429 || code == 403) {
                val retryAfter = con.getHeaderField("Retry-After")?.trim()?.toIntOrNull()
                runCatching { con.errorStream?.close() }
                throw HttpFrenado(code, retryAfter)
            }
            if (code !in 200..299) {
                runCatching { con.errorStream?.close() }
                throw IOException("HTTP $code")
            }
            val rawStream = if ("gzip".equals(con.contentEncoding, ignoreCase = true)) {
                GZIPInputStream(con.inputStream)
            } else {
                con.inputStream
            }
            val body = rawStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val items = json.optJSONObject("data")
                ?.optJSONObject("section")
                ?.optJSONObject("payload")
                ?.optJSONArray("items")
                ?: return emptyList()
            val resultado = ArrayList<Anuncio>(items.length())
            for (i in 0 until items.length()) {
                val it = items.optJSONObject(i) ?: continue
                val id = it.optString("id").trim()
                if (id.isEmpty()) continue
                val precio = it.optJSONObject("price")?.optDouble("amount", Double.NaN) ?: Double.NaN
                if (!precio.isFinite() || precio < 0.0) continue
                val flags = it.optJSONObject("flags")
                val reservado = (it.optJSONObject("reserved")?.optBoolean("flag", false) == true) ||
                    (flags?.optBoolean("reserved", false) == true)
                val vendido = flags?.optBoolean("sold", false) == true
                val slug = it.optString("web_slug").ifBlank { id }
                val imagenes = extraerImagenes(it)
                resultado.add(
                    Anuncio(
                        id = id,
                        titulo = it.optString("title").trim(),
                        descripcion = it.optString("description").trim(),
                        precio = precio,
                        url = "https://es.wallapop.com/item/$slug",
                        reservado = reservado,
                        vendido = vendido,
                        imagenUrl = imagenes.firstOrNull().orEmpty(),
                        imagenes = imagenes,
                    ),
                )
            }
            return resultado
        } finally {
            con.disconnect()
        }
    }

    /** Todas las fotos válidas del anuncio (máx. 10, sin duplicados, en orden). */
    internal fun extraerImagenes(item: JSONObject): List<String> {
        val res = LinkedHashSet<String>()
        val imgs = item.optJSONArray("images")
        if (imgs != null) {
            for (i in 0 until imgs.length()) {
                if (res.size >= 10) break
                val img = imgs.optJSONObject(i)
                val url = if (img != null) urlDeImagen(img) else urlValida(imgs.optString(i))
                if (url.isNotEmpty()) res.add(url)
            }
        }
        if (res.isEmpty()) urlValida(item.optString("image")).takeIf { it.isNotEmpty() }?.let(res::add)
        return res.toList()
    }

    internal fun extraerImagenUrl(item: JSONObject): String = extraerImagenes(item).firstOrNull().orEmpty()

    private fun urlDeImagen(img: JSONObject): String {
        img.optJSONObject("urls")?.let { urls ->
            for (clave in listOf("medium", "big", "small", "original", "xlarge")) {
                val candidato = urlValida(urls.optString(clave))
                if (candidato.isNotEmpty()) return candidato
            }
        }
        for (clave in listOf("medium", "big", "small", "original")) {
            val candidato = urlValida(img.optString(clave))
            if (candidato.isNotEmpty()) return candidato
        }
        return ""
    }

    private fun urlValida(raw: String?): String {
        val s = raw?.trim().orEmpty()
        return if (s.startsWith("https://", ignoreCase = true) || s.startsWith("http://", ignoreCase = true)) {
            s
        } else {
            ""
        }
    }
}
