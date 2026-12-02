package com.radarchollos.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.widget.LinearLayout
import com.radarchollos.R
import com.radarchollos.Ui
import com.radarchollos.Ui.dp
import java.text.NumberFormat
import java.util.Currency
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

internal data class EvolucionPrecio(val puntos: List<Pair<Long, Double>>) {
    val inicial get() = puntos.firstOrNull()?.second
    val actual get() = puntos.lastOrNull()?.second
    val bajada: Double
        get() {
            val primero = inicial ?: return 0.0
            val ultimo = actual ?: return 0.0
            return (primero - ultimo).coerceAtLeast(0.0)
        }
    val porcentaje get() = inicial?.let { (bajada / it * 100).roundToInt() } ?: 0
}

internal fun normalizarEvolucion(puntos: List<Pair<Long, Double>>) =
    EvolucionPrecio(puntos.filter { (fecha, precio) -> fecha >= 0L && precio.isFinite() && precio > 0.0 }
        .associate { it }.toSortedMap().toList())

internal fun formatearPrecioGrafico(precio: Double, locale: Locale = Locale.getDefault()): String =
    NumberFormat.getCurrencyInstance(locale).apply {
        currency = Currency.getInstance("EUR")
        minimumFractionDigits = 0
        maximumFractionDigits = 2
    }.format(precio)

class GraficoPrecioView(contexto: Context) : LinearLayout(contexto) {
    private val resumen = Ui.cuerpo(contexto, "")
    private val caida = Ui.cuerpo(contexto, "").apply {
        setTextColor(contexto.getColor(R.color.snipr_acento))
    }
    private val fechas = Ui.cuerpo(contexto, "")
    private val grafico = LineaPrecio(contexto)

    init {
        orientation = VERTICAL
        setBackgroundResource(R.drawable.bg_tarjeta)
        val relleno = contexto.dp(12)
        setPadding(relleno, relleno, relleno, relleno)
        addView(Ui.titulo(contexto, "Evolución del precio"))
        addView(resumen)
        addView(caida)
        addView(grafico, LayoutParams(LayoutParams.MATCH_PARENT, contexto.dp(100)))
        addView(fechas)
        visibility = GONE
    }

    fun actualizar(puntos: List<Pair<Long, Double>>) {
        val datos = normalizarEvolucion(puntos)
        val inicial = datos.inicial
        val actual = datos.actual
        if (inicial == null || actual == null || datos.puntos.size < 2) {
            visibility = GONE
            return
        }
        visibility = VISIBLE
        resumen.text = "${formatearPrecioGrafico(inicial)} → ${formatearPrecioGrafico(actual)}"
        caida.text = if (datos.bajada > 0) "−${formatearPrecioGrafico(datos.bajada)} · −${datos.porcentaje} %"
            else if (inicial == actual) "Sin cambio neto" else "El precio ha subido"
        val formato = android.text.format.DateFormat.getMediumDateFormat(context)
        fechas.text = "${formato.format(Date(datos.puntos.first().first))} – ${formato.format(Date(datos.puntos.last().first))}"
        grafico.puntos = datos.puntos
    }

    private class LineaPrecio(contexto: Context) : View(contexto) {
        private val pincel = Paint(Paint.ANTI_ALIAS_FLAG)
        private val acento = contexto.getColor(R.color.snipr_acento)
        private val borde = contexto.getColor(R.color.snipr_borde)
        var puntos: List<Pair<Long, Double>> = emptyList()
            set(valor) { field = valor; invalidate() }

        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

        override fun onDraw(canvas: Canvas) {
            val primero = puntos.firstOrNull() ?: return
            val ultimo = puntos.last()
            val min = puntos.minOf { it.second }
            val max = puntos.maxOf { it.second }
            val margen = context.dp(8).toFloat()
            val ancho = (width - 2 * margen).coerceAtLeast(0f)
            val alto = (height - 2 * margen).coerceAtLeast(0f)
            val tiempo = ultimo.first - primero.first
            pincel.color = borde
            pincel.strokeWidth = context.dp(1).toFloat()
            for (fila in 0..2) {
                val y = margen + alto * fila / 2
                canvas.drawLine(margen, y, margen + ancho, y, pincel)
            }
            pincel.color = acento
            pincel.strokeWidth = context.dp(2).toFloat()
            var previoX = 0f
            var previoY = 0f
            puntos.forEachIndexed { indice, (fecha, precio) ->
                val x = margen + ancho * ((fecha - primero.first).toDouble() / tiempo.coerceAtLeast(1)).toFloat()
                val y = margen + alto * if (max == min) .5f else ((max - precio) / (max - min)).toFloat()
                if (indice > 0) canvas.drawLine(previoX, previoY, x, y, pincel)
                canvas.drawCircle(x, y, context.dp(if (indice == puntos.lastIndex) 5 else 3).toFloat(), pincel)
                previoX = x
                previoY = y
            }
        }
    }
}
