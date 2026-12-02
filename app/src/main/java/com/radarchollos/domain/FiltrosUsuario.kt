package com.radarchollos.domain

import java.text.Normalizer

/** Filtros configurables por el usuario. Todo puro: sin Android ni estado. */
data class ConfigFiltros(
    val palabrasRequeridas: List<String> = emptyList(),
    val palabrasExcluidas: List<String> = emptyList(),
    val descuentoMinimoPct: Int = 25,
    val pausaNocturnaActiva: Boolean = true,
    val pausaDesdeHora: Int = 2,
    val pausaHastaHora: Int = 7,
)

object FiltrosUsuario {
    const val DESCUENTO_MIN_PCT = 5
    const val DESCUENTO_MAX_PCT = 80

    private val MARCAS = Regex("\\p{Mn}+")
    private val ESPACIOS = Regex("\\s+")
    private val SEPARADORES = Regex("[,;\\n\\r]+")

    /** Minúsculas, sin tildes y con espacios colapsados. */
    fun normalizar(s: String): String =
        MARCAS.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "")
            .lowercase().replace(ESPACIOS, " ").trim()

    /** "PS5, Digital\nmando" → ["ps5", "digital", "mando"] (normalizadas y sin duplicados). */
    fun parsearPalabras(entrada: String): List<String> =
        entrada.split(SEPARADORES).map(::normalizar).filter { it.isNotEmpty() }.distinct()

    fun normalizarDescuentoPct(pct: Int): Int = pct.coerceIn(DESCUENTO_MIN_PCT, DESCUENTO_MAX_PCT)

    fun normalizarHora(hora: Int): Int = hora.coerceIn(0, 23)

    /** Busca [palabra] como palabra o frase completa (no como trozo de otra). */
    private fun contiene(texto: String, palabra: String): Boolean {
        val p = normalizar(palabra)
        if (p.isEmpty()) return false
        return Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(p) + "(?![\\p{L}\\p{N}])").containsMatchIn(texto)
    }

    /** `null` si el anuncio pasa los filtros de texto; si no, el motivo del descarte. */
    fun cumpleFiltrosTexto(titulo: String, descripcion: String, config: ConfigFiltros): String? {
        val texto = normalizar("$titulo $descripcion")
        config.palabrasExcluidas.firstOrNull { contiene(texto, it) }
            ?.let { return "contiene palabra excluida «${normalizar(it)}»" }
        config.palabrasRequeridas.firstOrNull { normalizar(it).isNotEmpty() && !contiene(texto, it) }
            ?.let { return "falta palabra requerida «${normalizar(it)}»" }
        return null
    }

    /** Rango [desde, hasta): admite cruzar medianoche (23→7). desde == hasta ⇒ sin pausa. */
    fun estaEnPausaNocturna(horaActual: Int, config: ConfigFiltros): Boolean {
        if (!config.pausaNocturnaActiva) return false
        val h = normalizarHora(horaActual)
        val desde = normalizarHora(config.pausaDesdeHora)
        val hasta = normalizarHora(config.pausaHastaHora)
        return when {
            desde == hasta -> false
            desde < hasta -> h in desde until hasta
            else -> h >= desde || h < hasta
        }
    }

    /** Fracción de la referencia por debajo de la cual hay chollo (25 % ⇒ 0.75). */
    fun factorUmbralChollo(config: ConfigFiltros): Double =
        1.0 - normalizarDescuentoPct(config.descuentoMinimoPct) / 100.0
}
