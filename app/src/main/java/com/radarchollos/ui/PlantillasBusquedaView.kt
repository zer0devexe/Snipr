package com.radarchollos.ui

import android.content.Context
import android.util.AttributeSet
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.radarchollos.Ui
import com.radarchollos.Ui.dp

internal data class PlantillaBusqueda(
    val nombre: String,
    val producto: String,
    val minimo: Int,
    val maximo: Int,
    val exclusiones: List<String>,
) {
    fun valida(): Boolean = nombre.isNotBlank() && producto.isNotBlank() && minimo >= 0 &&
        maximo > minimo && exclusiones.isNotEmpty() && exclusiones.none(String::isBlank)
}

/** Presupuestos iniciales editables. La referencia de mercado se calcula con los escaneos. */
internal val plantillasBusqueda = listOf(
    PlantillaBusqueda("PS5", "PS5", 150, 400, listOf("solo mando", "solo caja", "solo juego")),
    PlantillaBusqueda("iPhone 15", "iPhone 15", 220, 550, listOf("funda", "protector", "maqueta")),
    PlantillaBusqueda("Nintendo Switch", "Nintendo Switch", 80, 260, listOf("solo joycon", "funda", "solo dock")),
    PlantillaBusqueda("Steam Deck", "Steam Deck", 180, 550, listOf("funda", "solo dock", "maqueta")),
    PlantillaBusqueda("MacBook M1", "MacBook M1", 250, 700, listOf("solo cargador", "solo carcasa", "pantalla rota")),
    PlantillaBusqueda("Bici montaña", "bicicleta montaña", 100, 550, listOf("solo cuadro", "rueda suelta", "bicicleta infantil")),
)

internal class PlantillasBusquedaView @JvmOverloads constructor(
    contexto: Context,
    atributos: AttributeSet? = null,
) : LinearLayout(contexto, atributos) {
    var alElegir: ((PlantillaBusqueda) -> Unit)? = null

    init {
        orientation = VERTICAL
        addView(Ui.cuerpo(contexto, "Plantillas rápidas"))
        addView(HorizontalScrollView(contexto).apply {
            isHorizontalScrollBarEnabled = false
            addView(LinearLayout(contexto).apply {
                plantillasBusqueda.forEach { plantilla ->
                    val boton = Ui.botonSecundario(contexto, plantilla.nombre) { alElegir?.invoke(plantilla) }.apply {
                        contentDescription = "Usar plantilla ${plantilla.nombre}, de ${plantilla.minimo} a ${plantilla.maximo} euros"
                    }
                    addView(boton, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = contexto.dp(8)
                    })
                }
            })
        })
    }
}
