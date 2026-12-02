package com.radarchollos.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.util.AttributeSet
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.radarchollos.R
import com.radarchollos.Ui
import com.radarchollos.Ui.dp
import java.text.NumberFormat
import java.util.Currency

class TarjetaMercadoView @JvmOverloads constructor(
    contexto: Context,
    atributos: AttributeSet? = null,
) : LinearLayout(contexto, atributos) {

    private val euros = NumberFormat.getCurrencyInstance().apply {
        currency = Currency.getInstance("EUR")
        minimumFractionDigits = 0
        maximumFractionDigits = 2
    }
    private val estado = Ui.chip(contexto, "")
    private val progreso = ProgressBar(contexto, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        progressTintList = ColorStateList.valueOf(contexto.getColor(R.color.snipr_acento))
        progressBackgroundTintList = ColorStateList.valueOf(contexto.getColor(R.color.snipr_borde))
        contentDescription = "Progreso de aprendizaje del mercado"
    }
    private val minimoTexto = Ui.titulo(contexto, "—")
    private val medianaTexto = Ui.precio(contexto, "—")
    private val umbralTexto = Ui.titulo(contexto, "—").apply {
        setTextColor(contexto.getColor(R.color.snipr_acento))
    }
    private val distribucion = DistribucionView(contexto)
    private val rango = Ui.cuerpo(contexto, "")

    init {
        orientation = VERTICAL
        setBackgroundResource(R.drawable.bg_tarjeta)
        val relleno = resources.getDimensionPixelSize(R.dimen.snipr_esp_m)
        setPadding(relleno, relleno, relleno, relleno)
        agregar(Ui.titulo(contexto, "Pulso del mercado").apply {
            if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        addView(estado, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = contexto.dp(8)
        })
        agregar(progreso, 8)
        val apilar = resources.configuration.fontScale >= 1.3f ||
            resources.configuration.screenWidthDp in 1..359
        val metricas = LinearLayout(contexto).apply {
            orientation = if (apilar) VERTICAL else HORIZONTAL
            isBaselineAligned = false
        }
        listOf(
            metrica("Mínimo", minimoTexto),
            metrica("Mediana", medianaTexto),
            metrica("Chollo ≤", umbralTexto),
        ).forEachIndexed { indice, metrica ->
            val espacio = if (indice == 0) 0 else contexto.dp(8)
            val medidas = if (apilar) {
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = espacio }
            } else {
                LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = espacio }
            }
            metricas.addView(metrica, medidas)
        }
        agregar(metricas, 12)
        addView(distribucion, LayoutParams(LayoutParams.MATCH_PARENT, contexto.dp(24)).apply {
            topMargin = contexto.dp(12)
        })
        agregar(rango, 4)
        actualizar(0, null, null, null, null, 0)
    }

    fun actualizar(
        muestras: Int,
        minimo: Double?,
        maximo: Double?,
        mediana: Double?,
        umbralChollo: Double?,
        progresoPct: Int,
    ) {
        val cantidad = muestras.coerceAtLeast(0)
        val minimoValido = minimo?.takeIf { it.isFinite() && it >= 0.0 }
        val maximoValido = maximo?.takeIf { it.isFinite() && minimoValido != null && it >= minimoValido }
        val medianaValida = mediana?.takeIf { it.isFinite() && it >= 0.0 }
        val umbralValido = umbralChollo?.takeIf { it.isFinite() && it >= 0.0 }
        val calibrado = cantidad >= MUESTRAS_OBJETIVO && medianaValida != null
        estado.text = if (calibrado) "Calibrado · $cantidad muestras"
            else "Aprendiendo · ${cantidad.coerceAtMost(MUESTRAS_OBJETIVO)}/$MUESTRAS_OBJETIVO"
        estado.setBackgroundResource(if (calibrado) R.drawable.bg_pildora_acento else R.drawable.bg_pildora)
        estado.setTextColor(context.getColor(if (calibrado) R.color.snipr_acento else R.color.snipr_texto_secundario))
        progreso.visibility = if (calibrado) GONE else VISIBLE
        progreso.progress = progresoPct.coerceIn(0, 100)
        minimoTexto.text = formatear(minimoValido)
        medianaTexto.text = formatear(medianaValida)
        umbralTexto.text = formatear(umbralValido)
        val hayRango = minimoValido != null && maximoValido != null
        distribucion.visibility = if (hayRango) VISIBLE else GONE
        distribucion.actualizar(minimoValido, maximoValido, medianaValida, umbralValido)
        rango.text = if (hayRango) "Rango observado · ${formatear(minimoValido)} – ${formatear(maximoValido)}"
            else "El rango aparecerá al registrar precios."
    }

    private fun formatear(valor: Double?): String = valor?.let(euros::format) ?: "—"

    private fun metrica(etiqueta: String, valor: TextView) = LinearLayout(context).apply {
        orientation = VERTICAL
        valor.id = generateViewId()
        addView(Ui.cuerpo(context, etiqueta).apply { labelFor = valor.id })
        addView(valor)
    }

    private fun agregar(vista: android.view.View, margen: Int = 0) {
        addView(vista, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(margen)
        })
    }

    private class DistribucionView(contexto: Context) : android.view.View(contexto) {
        private val pincel = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pista = RectF()
        private val neutro = contexto.getColor(R.color.snipr_borde)
        private val acento = contexto.getColor(R.color.snipr_acento)
        private val marcador = contexto.getColor(R.color.snipr_texto)
        private var min: Double? = null
        private var max: Double? = null
        private var mediana: Double? = null
        private var umbral: Double? = null

        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

        fun actualizar(minimo: Double?, maximo: Double?, central: Double?, limite: Double?) {
            min = minimo
            max = maximo
            mediana = central
            umbral = limite
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val inferior = min ?: return
            val superior = max ?: return
            val margen = context.dp(3).toFloat()
            val ancho = width - 2 * margen
            if (ancho <= 0f) return
            val centro = height / 2f
            val radio = context.dp(5).toFloat()
            pista.set(margen, centro - radio, width - margen, centro + radio)
            pincel.color = neutro
            canvas.drawRoundRect(pista, radio, radio, pincel)
            umbral?.takeIf { it >= inferior }?.let {
                val fraccion = if (superior == inferior) 1f else fraccion(it, inferior, superior)
                val extremo = margen + ancho * fraccion
                val guardado = canvas.save()
                canvas.clipRect(margen, pista.top, extremo, pista.bottom)
                pincel.color = acento
                canvas.drawRoundRect(pista, radio, radio, pincel)
                canvas.restoreToCount(guardado)
            }
            mediana?.let {
                val fraccion = if (superior == inferior) .5f else fraccion(it, inferior, superior)
                val x = margen + ancho * fraccion
                pincel.color = marcador
                pincel.strokeWidth = context.dp(2).coerceAtLeast(1).toFloat()
                canvas.drawLine(x, margen, x, height - margen, pincel)
            }
        }

        private fun fraccion(valor: Double, minimo: Double, maximo: Double): Float =
            ((valor.coerceIn(minimo, maximo) - minimo) / (maximo - minimo)).toFloat()
    }

    private companion object {
        const val MUESTRAS_OBJETIVO = 10
    }
}
