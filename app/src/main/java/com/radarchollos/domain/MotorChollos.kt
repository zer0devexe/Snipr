package com.radarchollos.domain

import java.text.Normalizer

object MotorChollos {
    const val DESCUENTO_MINIMO = 0.25
    const val MIN_MUESTRAS = 10

    private val DIACRITICOS = Regex("\\p{InCombiningDiacriticalMarks}+")

    private val TRAMPAS = Regex(
        "\\b(solo caja|caja vacia|sin consola|sin mando|rot[ao]s?|averiad[ao]s?|estropead[ao]s?|" +
            "defectuos[ao]s?|para piezas|para arreglar|para reparar|despiece|no funciona|no enciende|" +
            "no carga|no lee|pantalla rota|cristal roto|con fallo|sin probar|incomplet[ao]|" +
            "cambio|cambiar|intercambio|permuto|busco|se busca|compro|alquil\\w*|reparar|" +
            "bloquead[ao]|icloud|frp|replica|clon|imitacion|fals[ao])\\b",
        RegexOption.IGNORE_CASE,
    )

    private fun normalizar(s: String): String =
        DIACRITICOS.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "")

    fun mediana(xs: List<Double>): Double {
        if (xs.isEmpty()) return 0.0
        val s = xs.sorted()
        val m = s.size / 2
        return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2.0
    }

    /** Calcula el precio de referencia filtrando precios inválidos y outliers extremos. */
    fun referencia(historial: List<Double>, b: Busqueda): Double? {
        val topeOutlier = b.precioMax * 3.0
        val validos = historial.filter { it.isFinite() && it >= b.precioMin && it <= topeOutlier }
        if (validos.size < MIN_MUESTRAS) return null
        if (validos.size < 20) return mediana(validos)
        val ordenados = validos.sorted()
        val recorte = ordenados.size / 20 // 5% por cada extremo
        return mediana(ordenados.subList(recorte, ordenados.size - recorte))
    }

    fun evaluar(b: Busqueda, a: Anuncio, historial: List<Double>): Veredicto {
        if (!a.precio.isFinite() || a.precio < b.precioMin) return Veredicto.Descartado("precio absurdo")
        if (a.vendido) return Veredicto.Descartado("vendido")
        if (a.reservado) return Veredicto.Descartado("reservado")
        val texto = normalizar("${a.titulo} ${a.descripcion}")
        if (TRAMPAS.containsMatchIn(texto)) return Veredicto.Descartado("anuncio trampa")
        val ref = referencia(historial, b)
        if (a.precio > b.precioMax) return Veredicto.Normal
        if (ref != null && ref > 0.0 && a.precio <= ref * (1.0 - DESCUENTO_MINIMO)) {
            val ahorro = Math.round((1.0 - a.precio / ref) * 100.0).toInt().coerceIn(1, 99)
            return Veredicto.Chollo(ref, ahorro)
        }
        return if (ref == null) Veredicto.BajoMaximo else Veredicto.Normal
    }

    fun esBajadaSignificativa(precioAnterior: Double, precioActual: Double): Boolean =
        precioAnterior.isFinite() &&
            precioActual.isFinite() &&
            precioAnterior > 0.0 &&
            precioActual < precioAnterior &&
            (precioAnterior - precioActual) >= 1.0 &&
            (precioAnterior - precioActual) / precioAnterior >= 0.05
}
