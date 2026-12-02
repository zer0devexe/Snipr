package com.radarchollos.data

import android.content.Context
import com.radarchollos.domain.Busqueda
import com.radarchollos.domain.CIUDADES
import org.json.JSONArray
import org.json.JSONObject

/** Persistencia en SharedPreferences. Solo datos del anuncio, nunca del vendedor. */
class Almacen(ctx: Context) {
    private val p = ctx.getSharedPreferences("radar", Context.MODE_PRIVATE)

    companion object {
        private val LOCK = Any()
    }

    private fun sanearBusqueda(b: Busqueda): Busqueda {
        val producto = b.producto.trim().ifEmpty { "ps5" }
        val radio = b.radioKm.coerceIn(1, 500)
        val min = if (b.precioMin.isFinite() && b.precioMin >= 0.0) b.precioMin else 0.0
        val max = if (b.precioMax.isFinite() && b.precioMax > min) b.precioMax else min + 1.0
        return Busqueda(producto, b.ciudad, radio, min, max)
    }

    var busqueda: Busqueda
        get() = sanearBusqueda(
            Busqueda(
                p.getString("producto", "ps5") ?: "ps5",
                CIUDADES.firstOrNull { it.nombre == p.getString("ciudad", "Madrid") } ?: CIUDADES[0],
                p.getInt("radio", 30),
                p.getFloat("min", 100f).toDouble(),
                p.getFloat("max", 300f).toDouble(),
            ),
        )
        set(b) = synchronized(LOCK) {
            val limpia = sanearBusqueda(b)
            val cambio = limpia != busqueda
            p.edit().putString("producto", limpia.producto).putString("ciudad", limpia.ciudad.nombre)
                .putInt("radio", limpia.radioKm).putFloat("min", limpia.precioMin.toFloat())
                .putFloat("max", limpia.precioMax.toFloat()).apply()
            if (cambio) reiniciar()   // otra búsqueda = otro precio de referencia
        }

    fun reiniciar() = synchronized(LOCK) {
        p.edit().remove("vistos").putBoolean("primera", true).apply()
    }

    var primeraPasada: Boolean
        get() = p.getBoolean("primera", true)
        set(v) = p.edit().putBoolean("primera", v).apply()

    var estado: String
        get() = p.getString("estado", "Radar detenido") ?: "Radar detenido"
        set(v) = p.edit().putString("estado", v).apply()

    var activo: Boolean
        get() = p.getBoolean("activo", false)
        set(v) = p.edit().putBoolean("activo", v).apply()

    fun vistos(): JSONObject = synchronized(LOCK) {
        runCatching {
            JSONObject(p.getString("vistos", "{}") ?: "{}")
        }.getOrElse { JSONObject() }
    }

    fun guardarVistos(v: JSONObject, maximo: Int = 600) = synchronized(LOCK) {
        val limite = maximo.coerceAtLeast(1)
        if (v.length() > limite) {   // olvida los más antiguos
            val claves = v.keys().asSequence()
                .sortedBy { v.optJSONObject(it)?.optLong("t", 0L) ?: 0L }
                .toList()
            claves.take(v.length() - limite).forEach { v.remove(it) }
        }
        p.edit().putString("vistos", v.toString()).apply()
    }

    fun chollos(): JSONArray = synchronized(LOCK) {
        runCatching {
            JSONArray(p.getString("chollos", "[]") ?: "[]")
        }.getOrElse { JSONArray() }
    }

    fun anadirChollo(
        texto: String,
        url: String,
        imagenUrl: String = "",
        descripcion: String = "",
        titulo: String = "",
        precio: Double = Double.NaN,
        referencia: Double = Double.NaN,
        ahorroPct: Int = 0,
    ) = synchronized(LOCK) {
        val viejos = chollos()
        val entrada = JSONObject()
            .put("texto", texto)
            .put("url", url)
            .put("t", System.currentTimeMillis())
        if (imagenUrl.isNotBlank()) entrada.put("img", imagenUrl.trim())
        if (descripcion.isNotBlank()) entrada.put("desc", descripcion.trim())
        if (titulo.isNotBlank()) entrada.put("titulo", titulo.trim())
        if (precio.isFinite()) entrada.put("precio", precio)
        if (referencia.isFinite()) entrada.put("ref", referencia)
        if (ahorroPct > 0) entrada.put("ahorro", ahorroPct)

        val nuevos = JSONArray().put(entrada)
        for (i in 0 until viejos.length()) {
            if (nuevos.length() >= 50) break
            val item = viejos.optJSONObject(i) ?: continue
            if (item.optString("url") == url) continue // evita duplicados del mismo anuncio
            nuevos.put(item)
        }
        p.edit().putString("chollos", nuevos.toString()).apply()
    }

    fun limpiarChollos() = synchronized(LOCK) {
        p.edit().remove("chollos").apply()
    }
}
