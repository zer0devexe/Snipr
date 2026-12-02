package com.radarchollos.ui

import android.content.Context
import android.widget.LinearLayout
import android.widget.Switch
import com.radarchollos.Ui
import com.radarchollos.Ui.dp
import com.radarchollos.domain.MultiBusqueda
import com.radarchollos.domain.RadarConfig

class GestorRadaresView(contexto: Context) : LinearLayout(contexto) {
    var alSeleccionar: ((RadarConfig) -> Unit)? = null
    var alAlternar: ((RadarConfig, Boolean) -> Unit)? = null
    var alEliminar: ((RadarConfig) -> Unit)? = null
    var alCrear: (() -> Unit)? = null

    private val tarjetas = LinearLayout(contexto).apply { orientation = VERTICAL }
    private val nuevo = Ui.botonSecundario(contexto, "+ Nuevo radar") { alCrear?.invoke() }

    init {
        orientation = VERTICAL
        agregar(Ui.titulo(contexto, "Mis radares"))
        agregar(tarjetas, 8)
        agregar(nuevo, 8)
    }

    fun actualizar(radares: List<RadarConfig>, seleccionado: String?) {
        nuevo.isEnabled = radares.size < MultiBusqueda.MAX_RADARES && seleccionado != null
        nuevo.text = if (radares.size >= MultiBusqueda.MAX_RADARES) "Máximo de ${MultiBusqueda.MAX_RADARES} radares" else "+ Nuevo radar"
        tarjetas.removeAllViews()
        radares.forEach { radar ->
            val busqueda = radar.busqueda
            val tarjeta = Ui.tarjeta(context).apply {
                addView(Ui.titulo(context, radar.nombre))
                if (radar.nombre != busqueda.producto) addView(Ui.cuerpo(context, busqueda.producto))
                addView(Ui.cuerpo(context, "${busqueda.ciudad.nombre} · ${busqueda.radioKm} km"))
                addView(Ui.cuerpo(context,
                    "${formatearPrecioGrafico(busqueda.precioMin)} – ${formatearPrecioGrafico(busqueda.precioMax)}"))
                addView(Ui.cuerpo(context, "Chollos encontrados: ${radar.chollosEncontrados}"))
                addView(Switch(context).apply {
                    text = if (radar.activa) "Activado" else "En pausa"
                    contentDescription = "Vigilancia de ${radar.nombre}"
                    minHeight = context.dp(48)
                    isChecked = radar.activa
                    setOnCheckedChangeListener { _, activo -> alAlternar?.invoke(radar, activo) }
                })
                addView(LinearLayout(context).apply {
                    val editar = Ui.botonSecundario(context, if (radar.id == seleccionado) "Editando" else "Editar") {
                        alSeleccionar?.invoke(radar)
                    }.apply { isEnabled = radar.id != seleccionado }
                    addView(editar, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                    val eliminar = Ui.botonSecundario(context, "Eliminar") { alEliminar?.invoke(radar) }.apply {
                        isEnabled = radares.size > 1
                        contentDescription = "Eliminar ${radar.nombre}"
                    }
                    addView(eliminar, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = context.dp(8)
                    })
                })
            }
            tarjetas.addView(tarjeta, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = context.dp(8)
            })
        }
    }

    private fun agregar(vista: android.view.View, margen: Int = 0) {
        addView(vista, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(margen)
        })
    }
}
