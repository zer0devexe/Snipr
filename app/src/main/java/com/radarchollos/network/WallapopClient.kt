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
        val con = URL(construirUrlBusqueda(b)).openConnection() as HttpURLConnection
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
            // Comportamiento histórico: un body que no es JSON lanza JSONException (no IOException)
            // y RadarService lo registra como error genérico. Un JSON válido sin items → lista vacía.
            return anunciosDe(JSONObject(body))
        } finally {
            con.disconnect()
        }
    }

    /**
     * Parsea el body de /api/v3/search. Nunca lanza: JSON inválido o sin
     * data.section.payload.items → lista vacía. Descarta items sin id o con precio
     * ausente/NaN/negativo.
     */
    internal fun parsearRespuestaBusqueda(body: String): List<Anuncio> =
        runCatching { anunciosDe(JSONObject(body)) }.getOrDefault(emptyList())

    private fun anunciosDe(json: JSONObject): List<Anuncio> {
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
            val precio = precioDe(it)
            if (!precio.isFinite() || precio < 0.0) continue
            val flags = it.optJSONObject("flags")
            val reservado = (it.optJSONObject("reserved")?.optBoolean("flag", false) == true) ||
                (flags?.optBoolean("reserved", false) == true)
            val vendido = (it.optJSONObject("sold")?.optBoolean("flag", false) == true) ||
                (flags?.optBoolean("sold", false) == true)
            val imagenes = extraerImagenes(it)
            resultado.add(
                Anuncio(
                    id = id,
                    titulo = it.optString("title").trim(),
                    descripcion = it.optString("description").trim(),
                    precio = precio,
                    url = normalizarUrlAnuncio(it.optString("web_slug"), id),
                    reservado = reservado,
                    vendido = vendido,
                    imagenUrl = imagenes.firstOrNull().orEmpty(),
                    imagenes = imagenes,
                ),
            )
        }
        return resultado
    }

    /** price.amount (formato actual); NaN si falta o no es numérico. */
    private fun precioDe(item: JSONObject): Double {
        val amount = item.optJSONObject("price")?.opt("amount") ?: return Double.NaN
        return when (amount) {
            is Number -> amount.toDouble()
            is String -> amount.trim().toDoubleOrNull() ?: Double.NaN
            else -> Double.NaN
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
        if (res.isEmpty()) {
            val img = item.optJSONObject("image")
            val url = if (img != null) urlDeImagen(img) else urlValida(item.optString("image"))
            if (url.isNotEmpty()) res.add(url)
        }
        return res.toList()
    }

    internal fun extraerImagenUrl(item: JSONObject): String = extraerImagenes(item).firstOrNull().orEmpty()

    private fun urlDeImagen(img: JSONObject): String {
        img.optJSONObject("urls")?.let { urls ->
            val mapa = PRIORIDAD_IMAGEN.associateWith { urls.optString(it) }
            val candidato = seleccionarMejorImagen(mapa)
            if (candidato.isNotEmpty()) return candidato
        }
        for (clave in listOf("medium", "big", "small", "original")) {
            val candidato = urlValida(img.optString(clave))
            if (candidato.isNotEmpty()) return candidato
        }
        return ""
    }

    private fun urlValida(raw: String?): String = if (esUrlHttpValida(raw)) raw!!.trim() else ""

    // --- Helpers puros (sin org.json), testeables en JVM ---

    private const val BASE_BUSQUEDA = "https://api.wallapop.com/api/v3/search"
    private const val BASE_ANUNCIO = "https://es.wallapop.com/item/"
    internal val PRIORIDAD_IMAGEN = listOf("medium", "big", "small", "original", "xlarge")

    /** true si es http(s)://algo (sin distinguir mayúsculas, ignorando espacios alrededor, sin espacios dentro). */
    fun esUrlHttpValida(raw: String?): Boolean {
        val s = raw?.trim() ?: return false
        val resto = when {
            s.startsWith("https://", ignoreCase = true) -> s.substring(8)
            s.startsWith("http://", ignoreCase = true) -> s.substring(7)
            else -> return false
        }
        return resto.isNotEmpty() && !resto.startsWith("/") && resto.none { it.isWhitespace() || it.isISOControl() }
    }

    /** Primera URL válida según la prioridad medium > big > small > original > xlarge; "" si ninguna. */
    fun seleccionarMejorImagen(urls: Map<String, String>): String {
        for (clave in PRIORIDAD_IMAGEN) {
            val v = urls[clave]
            if (esUrlHttpValida(v)) return v!!.trim()
        }
        return ""
    }

    /** URL pública del anuncio: slug (o id si el slug está vacío), con caracteres no seguros codificados. */
    fun normalizarUrlAnuncio(slug: String, id: String): String {
        val parte = slug.trim().ifEmpty { id.trim() }
        if (parte.isEmpty()) return ""
        return BASE_ANUNCIO + codificarSegmento(parte)
    }

    private fun codificarSegmento(s: String): String {
        val sb = StringBuilder()
        for (byte in s.toByteArray(Charsets.UTF_8)) {
            val c = byte.toInt() and 0xFF
            val ch = c.toChar()
            if (c < 0x80 && (ch.isLetterOrDigit() || ch in "-_.~")) sb.append(ch)
            else sb.append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 0xF])
        }
        return sb.toString()
    }

    /**
     * URL de búsqueda de la API (idéntica a la histórica). Producto con trim, radio 1..500 km.
     * Los Double se pasan con Double.toString, que no depende del Locale (equivale a Locale.ROOT).
     */
    fun construirUrlBusqueda(b: Busqueda): String {
        val q = listOf(
            "keywords" to b.producto.trim(),
            "latitude" to b.ciudad.lat,
            "longitude" to b.ciudad.lon,
            "distance" to b.radioKm.coerceIn(1, 500) * 1000,
            "order_by" to "newest",
            "source" to "search_box",
        ).joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v.toString(), "UTF-8") }
        return "$BASE_BUSQUEDA?$q"
    }
}
