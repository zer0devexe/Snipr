package com.radarchollos.ui

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import com.radarchollos.Ui
import com.radarchollos.Ui.dp
import com.radarchollos.data.Almacen
import com.radarchollos.domain.ConfigFiltros
import com.radarchollos.domain.FiltrosUsuario

object DialogoFiltrosAvanzados {
    fun mostrar(activity: Activity, almacen: Almacen, alGuardar: () -> Unit) {
        val previos = almacen.filtros
        val contenido = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val margen = activity.dp(20)
            setPadding(margen, activity.dp(8), margen, activity.dp(12))
        }
        fun campo(nombre: String, valor: String, tipo: Int): android.widget.EditText {
            val control = Ui.campo(activity, nombre, tipo).apply {
                id = android.view.View.generateViewId()
                setText(valor)
            }
            contenido.addView(Ui.cuerpo(activity, nombre).apply { labelFor = control.id })
            contenido.addView(control, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = activity.dp(10)
            })
            return control
        }

        contenido.addView(Ui.cuerpo(activity, "Separa palabras o frases con comas o saltos de línea."))
        val texto = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        val requeridas = campo("Palabras requeridas", previos.palabrasRequeridas.joinToString(", "), texto)
        val excluidas = campo("Palabras excluidas", previos.palabrasExcluidas.joinToString(", "), texto)
        val descuento = Ui.cuerpo(activity, "")
        contenido.addView(descuento)
        val minimo = FiltrosUsuario.DESCUENTO_MIN_PCT
        val barra = SeekBar(activity).apply {
            max = FiltrosUsuario.DESCUENTO_MAX_PCT - minimo
            progress = previos.descuentoMinimoPct - minimo
            contentDescription = "Descuento mínimo"
        }
        fun mostrarDescuento(progreso: Int) {
            descuento.text = "Descuento mínimo: ${progreso + minimo} %"
        }
        mostrarDescuento(barra.progress)
        barra.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(view: SeekBar, progress: Int, fromUser: Boolean) = mostrarDescuento(progress)
            override fun onStartTrackingTouch(view: SeekBar) = Unit
            override fun onStopTrackingTouch(view: SeekBar) = Unit
        })
        contenido.addView(barra)
        val pausa = Switch(activity).apply {
            text = "Pausa nocturna"
            isChecked = previos.pausaNocturnaActiva
            minHeight = activity.dp(48)
        }
        contenido.addView(pausa)
        val desde = campo("Desde (hora local, 0–23)", previos.pausaDesdeHora.toString(), InputType.TYPE_CLASS_NUMBER)
        val hasta = campo("Hasta (hora local, 0–23)", previos.pausaHastaHora.toString(), InputType.TYPE_CLASS_NUMBER)
        desde.isEnabled = pausa.isChecked
        hasta.isEnabled = pausa.isChecked
        pausa.setOnCheckedChangeListener { _, activa ->
            desde.isEnabled = activa
            hasta.isEnabled = activa
        }
        val dialogo = AlertDialog.Builder(activity)
            .setTitle("Filtros avanzados")
            .setView(ScrollView(activity).apply { addView(contenido) })
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar", null)
            .create()
        dialogo.setOnShowListener {
            dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val inicio = desde.text.toString().toIntOrNull()?.takeIf { it in 0..23 }
                val fin = hasta.text.toString().toIntOrNull()?.takeIf { it in 0..23 }
                if (pausa.isChecked && (inicio == null || fin == null || inicio == fin)) {
                    val campo = if (inicio == null) desde else hasta
                    campo.error = if (inicio != null && fin == inicio) "Elige dos horas distintas"
                        else "Introduce una hora entre 0 y 23"
                    campo.requestFocus()
                    return@setOnClickListener
                }
                almacen.filtros = ConfigFiltros(
                    FiltrosUsuario.parsearPalabras(requeridas.text.toString()),
                    FiltrosUsuario.parsearPalabras(excluidas.text.toString()),
                    barra.progress + minimo,
                    pausa.isChecked,
                    inicio ?: previos.pausaDesdeHora,
                    fin ?: previos.pausaHastaHora,
                )
                dialogo.dismiss()
                alGuardar()
            }
        }
        dialogo.show()
    }
}
