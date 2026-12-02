package com.radarchollos.ui

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ScrollView
import com.radarchollos.R
import com.radarchollos.Ui
import com.radarchollos.Ui.dp

internal data class ValoresComparacion(
    val precio: Double?,
    val referencia: Double?,
    val ahorroPct: Int?,
) {
    val ahorroEuros: Double?
        get() {
            val actual = precio?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
            val base = referencia?.takeIf { it.isFinite() && it > 0.0 } ?: return null
            return (base - actual).coerceAtLeast(0.0)
        }
}

internal data class GanadoresComparacion(val precio: Int?, val ahorro: Int?)
internal data class ResumenAvisos(val cantidad: Int, val mejorPrecio: Double?, val ahorroMedio: Double?)

private fun Double?.precioValido() = this?.takeIf { it.isFinite() && it >= 0.0 }
private fun Int?.ahorroValido() = this?.takeIf { it in 0..100 }

internal fun compararAvisos(primero: ValoresComparacion, segundo: ValoresComparacion): GanadoresComparacion {
    fun ganador(a: Double?, b: Double?, menor: Boolean): Int? {
        if (a == null || b == null || a == b) return null
        return if ((a < b) == menor) 0 else 1
    }
    return GanadoresComparacion(
        ganador(primero.precio.precioValido(), segundo.precio.precioValido(), menor = true),
        ganador(primero.ahorroPct.ahorroValido()?.toDouble(), segundo.ahorroPct.ahorroValido()?.toDouble(), menor = false),
    )
}

internal fun resumirAvisos(avisos: List<ValoresComparacion>): ResumenAvisos {
    val descuentos = avisos.mapNotNull { it.ahorroPct.ahorroValido() }
    return ResumenAvisos(
        avisos.size,
        avisos.mapNotNull { it.precio.precioValido() }.minOrNull(),
        descuentos.takeIf { it.isNotEmpty() }?.average(),
    )
}

internal data class OfertaComparable(val detalle: DetalleAviso, val valores: ValoresComparacion)

internal object ComparadorAvisosDialog {
    fun mostrar(
        activity: Activity,
        primera: OfertaComparable,
        segunda: OfertaComparable,
        abrir: (String) -> Unit,
    ) {
        val ganadores = compararAvisos(primera.valores, segunda.valores)
        val lado = maxOf(activity.dp(160), (activity.resources.displayMetrics.widthPixels - activity.dp(88)) / 2)
        val columnas = LinearLayout(activity).apply {
            isBaselineAligned = false
            val espacio = activity.dp(12)
            setPadding(espacio, 0, espacio, espacio)
            listOf(primera, segunda).forEachIndexed { indice, oferta ->
                val detalle = oferta.detalle
                val tarjeta = Ui.tarjeta(activity)
                val foto = detalle.imagenes.firstOrNull() ?: detalle.imagenUrl
                if (foto.isNotBlank()) {
                    val imagen = ImageView(activity).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        contentDescription = "Foto de ${detalle.titulo}"
                        setBackgroundColor(activity.getColor(R.color.snipr_superficie_alta))
                    }
                    tarjeta.addView(imagen, LayoutParams(LayoutParams.MATCH_PARENT, activity.dp(110)))
                    ImagenLoader.cargar(imagen, foto) { imagen.visibility = View.INVISIBLE }
                }
                tarjeta.addView(Ui.titulo(activity, detalle.titulo))
                tarjeta.addView(Ui.precio(activity, detalle.precio ?: "Sin precio"))
                detalle.referencia?.let { tarjeta.addView(Ui.cuerpo(activity, "Referencia: $it")) }
                val ahorro = listOfNotNull(
                    oferta.valores.ahorroPct?.let { "$it %" },
                    oferta.valores.ahorroEuros?.let(::formatearPrecioGrafico),
                )
                if (ahorro.isNotEmpty()) tarjeta.addView(Ui.cuerpo(activity, "Ahorro: ${ahorro.joinToString(" · ")}"))
                if (ganadores.precio == indice) tarjeta.addView(Ui.chip(activity, "Mejor precio", Ui.TipoChip.ACENTO))
                if (ganadores.ahorro == indice) tarjeta.addView(Ui.chip(activity, "Mayor ahorro", Ui.TipoChip.ACENTO))
                if (detalle.histPrecios.size >= 2) {
                    tarjeta.addView(GraficoPrecioView(activity).apply { actualizar(detalle.histPrecios) })
                }
                tarjeta.addView(Ui.botonSecundario(activity, "Abrir en Wallapop") { abrir(detalle.url) }.apply {
                    isEnabled = detalle.url.isNotBlank()
                    contentDescription = "Abrir ${detalle.titulo} en Wallapop"
                })
                addView(tarjeta, LayoutParams(lado, LayoutParams.WRAP_CONTENT).apply {
                    if (indice == 1) marginStart = activity.dp(8)
                })
            }
        }
        AlertDialog.Builder(activity).setTitle("Comparar ofertas")
            .setView(ScrollView(activity).apply { addView(HorizontalScrollView(activity).apply { addView(columnas) }) })
            .setPositiveButton("Cerrar", null)
            .show()
    }
}
