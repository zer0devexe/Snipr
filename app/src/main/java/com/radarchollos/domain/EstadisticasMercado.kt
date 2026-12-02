package com.radarchollos.domain

import kotlin.math.roundToInt

enum class NivelChollo { INCREIBLE, MUY_BUENO, CHOLLO, NORMAL }

data class ResumenMercado(
    val muestras: Int,
    val minimo: Double?,
    val maximo: Double?,
    val mediana: Double?,
    val percentil25: Double?,
    val percentil75: Double?,
    /** Precio a partir del cual (o por debajo) un anuncio es chollo; null sin calibrar. */
    val umbralChollo: Double?,
    val calibrado: Boolean,
    val progresoCalibracionPct: Int,
)

object EstadisticasMercado {

    /** Percentil con interpolación lineal sobre una lista ya ordenada y no vacía. */
    fun percentil(ordenados: List<Double>, p: Double): Double {
        require(ordenados.isNotEmpty())
        val pos = (p.coerceIn(0.0, 100.0) / 100.0) * (ordenados.size - 1)
        val i = pos.toInt()
        val f = pos - i
        return if (i + 1 < ordenados.size) ordenados[i] + (ordenados[i + 1] - ordenados[i]) * f else ordenados[i]
    }

    /** Ignora precios no finitos o ≤ 0. Las estadísticas se dan en cuanto hay 1 muestra; el umbral solo al calibrar. */
    fun calcularResumenMercado(
        preciosValidos: Collection<Double>,
        descuentoMinimoPct: Int = 25,
        minimoMuestras: Int = 10,
    ): ResumenMercado {
        val xs = preciosValidos.filter { it.isFinite() && it > 0 }.sorted()
        val n = xs.size
        val minimo = minimoMuestras.coerceAtLeast(1)
        val calibrado = n >= minimo
        val progreso = if (calibrado) 100 else n * 100 / minimo
        if (n == 0) return ResumenMercado(0, null, null, null, null, null, null, false, progreso)
        val mediana = percentil(xs, 50.0)
        val factor = 1.0 - FiltrosUsuario.normalizarDescuentoPct(descuentoMinimoPct) / 100.0
        return ResumenMercado(
            muestras = n,
            minimo = xs.first(),
            maximo = xs.last(),
            mediana = mediana,
            percentil25 = percentil(xs, 25.0),
            percentil75 = percentil(xs, 75.0),
            umbralChollo = if (calibrado) mediana * factor else null,
            calibrado = calibrado,
            progresoCalibracionPct = progreso,
        )
    }

    fun clasificarChollo(ahorroPct: Int, descuentoMinimoPct: Int = 25): NivelChollo = when {
        ahorroPct >= descuentoMinimoPct + 15 -> NivelChollo.INCREIBLE
        ahorroPct >= descuentoMinimoPct + 5 -> NivelChollo.MUY_BUENO
        ahorroPct >= descuentoMinimoPct -> NivelChollo.CHOLLO
        else -> NivelChollo.NORMAL
    }

    /** Euros ahorrados respecto a la referencia, redondeado a céntimos (negativo si es más caro). */
    fun ahorroEnEuros(precio: Double, referencia: Double): Double =
        ((referencia - precio) * 100).roundToInt() / 100.0
}
