package com.radarchollos.domain

import java.util.UUID
import kotlin.math.roundToInt

/** Un radar = una búsqueda vigilada con sus propios filtros y estadísticas. */
data class RadarConfig(
    val id: String,
    val nombre: String,
    val busqueda: Busqueda,
    val filtros: ConfigFiltros = ConfigFiltros(),
    val activa: Boolean = true,
    val ultimaRevisionMs: Long = 0L,
    val chollosEncontrados: Int = 0,
)

/** Precio observado de un anuncio en un instante. */
data class PuntoPrecio(val timestampMs: Long, val precio: Double)

data class TendenciaPrecio(
    val inicial: Double?,
    val actual: Double?,
    val minimo: Double?,
    /** % que ha bajado el precio actual respecto al inicial (0 si no ha bajado). */
    val bajadaTotalPct: Int,
    /** Número de bajadas (cambios a un precio menor) registradas en el historial. */
    val bajadas: Int,
    /** true si el último cambio fue una bajada. */
    val bajando: Boolean,
)

/** Lógica pura de varios radares simultáneos e historial de precios (sin Android ni JSON). */
object MultiBusqueda {
    const val MAX_RADARES = 8
    const val MAX_HISTORIAL = 10
    const val ID_PRINCIPAL = "principal"

    private fun claveNombre(s: String) = FiltrosUsuario.normalizar(s)

    private fun claveBusqueda(b: Busqueda) = listOf(
        FiltrosUsuario.normalizar(b.producto), b.ciudad.nombre, b.radioKm, b.precioMin, b.precioMax,
    )

    /** `null` si [nuevo] puede guardarse en [lista] (añadiéndolo o sustituyendo el de su id); si no, el motivo. */
    fun validar(lista: List<RadarConfig>, nuevo: RadarConfig): String? {
        if (nuevo.id.isBlank()) return "El radar no tiene identificador"
        if (nuevo.nombre.isBlank()) return "El nombre del radar no puede estar vacío"
        if (nuevo.busqueda.producto.isBlank()) return "El producto no puede estar vacío"
        val otros = lista.filter { it.id != nuevo.id }
        if (otros.size == lista.size && lista.size >= MAX_RADARES) {
            return "Máximo $MAX_RADARES radares"
        }
        val nombre = claveNombre(nuevo.nombre)
        if (otros.any { claveNombre(it.nombre) == nombre }) return "Ya hay un radar llamado «${nuevo.nombre.trim()}»"
        val clave = claveBusqueda(nuevo.busqueda)
        otros.firstOrNull { claveBusqueda(it.busqueda) == clave }
            ?.let { return "Esa búsqueda ya la vigila «${it.nombre}»" }
        return null
    }

    /**
     * Sustituye el radar con el mismo id (manteniendo su posición) o lo añade al final.
     * Si [validar] devuelve un motivo, **ignora** el cambio y devuelve [lista] intacta
     * (no lanza): llama antes a [validar] si necesitas mostrar el motivo.
     */
    fun upsert(lista: List<RadarConfig>, r: RadarConfig): List<RadarConfig> {
        if (validar(lista, r) != null) return lista
        val r2 = r.copy(nombre = r.nombre.trim())
        return if (lista.any { it.id == r.id }) lista.map { if (it.id == r.id) r2 else it } else lista + r2
    }

    fun eliminar(lista: List<RadarConfig>, id: String): List<RadarConfig> = lista.filter { it.id != id }

    fun alternar(lista: List<RadarConfig>, id: String, activa: Boolean): List<RadarConfig> =
        lista.map { if (it.id == id) it.copy(activa = activa) else it }

    fun activos(lista: List<RadarConfig>): List<RadarConfig> = lista.filter { it.activa }

    /**
     * Round-robin entre los activos: el siguiente activo tras [ultimoIdRevisado] en el orden de [lista].
     * Si el id es null, no existe o era el último, vuelve al primer activo. null si no hay activos.
     */
    fun siguienteTurno(lista: List<RadarConfig>, ultimoIdRevisado: String?): RadarConfig? {
        if (lista.none { it.activa }) return null
        val idx = lista.indexOfFirst { it.id == ultimoIdRevisado }
        if (idx < 0) return lista.first { it.activa }
        for (paso in 1..lista.size) {
            val r = lista[(idx + paso) % lista.size]
            if (r.activa) return r
        }
        return null
    }

    fun nuevoId(): String = UUID.randomUUID().toString()

    /**
     * Añade [punto] al historial: ignora precios no finitos o ≤ 0 y no lo añade si el precio
     * coincide con el más reciente. Devuelve los [max] más recientes ordenados por tiempo.
     */
    fun registrarPrecio(hist: List<PuntoPrecio>, punto: PuntoPrecio, max: Int = MAX_HISTORIAL): List<PuntoPrecio> {
        val limpio = hist.filter { it.precio.isFinite() && it.precio > 0.0 }.sortedBy { it.timestampMs }
        val base = if (!punto.precio.isFinite() || punto.precio <= 0.0 || limpio.lastOrNull()?.precio == punto.precio) {
            limpio
        } else {
            (limpio + punto).sortedBy { it.timestampMs }
        }
        return base.takeLast(max.coerceAtLeast(1))
    }

    fun tendencia(hist: List<PuntoPrecio>): TendenciaPrecio {
        val h = hist.filter { it.precio.isFinite() && it.precio > 0.0 }.sortedBy { it.timestampMs }
        if (h.isEmpty()) return TendenciaPrecio(null, null, null, 0, 0, false)
        val inicial = h.first().precio
        val actual = h.last().precio
        val bajadaPct = if (actual < inicial) ((inicial - actual) / inicial * 100).roundToInt() else 0
        val bajadas = h.zipWithNext().count { (a, b) -> b.precio < a.precio }
        val bajando = h.size >= 2 && h[h.size - 1].precio < h[h.size - 2].precio
        return TendenciaPrecio(inicial, actual, h.minOf { it.precio }, bajadaPct, bajadas, bajando)
    }
}
