package com.radarchollos.ui

import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import com.radarchollos.R
import com.radarchollos.Ui
import com.radarchollos.Ui.dp

enum class FiltroTipoAviso(val etiqueta: String, internal val descripcion: String = etiqueta) {
    TODOS("Todos", "Todos los avisos"),
    CHOLLOS("🔥 Chollos", "Chollos"),
    BAJADAS("📉 Bajadas", "Bajadas de precio"),
    BAJO_MAXIMO("👀 Bajo máximo", "Por debajo de tu máximo"),
    FAVORITOS("⭐ Favoritos", "Favoritos"),
}

enum class OrdenAviso(val etiqueta: String) {
    RECIENTES("Recientes"),
    MAYOR_DESCUENTO("Mayor %"),
    MENOR_PRECIO("Menor €"),
}

class BarraFiltrosAvisos @JvmOverloads constructor(
    contexto: Context,
    atributos: AttributeSet? = null,
) : LinearLayout(contexto, atributos) {

    data class Estado(
        val tipo: FiltroTipoAviso = FiltroTipoAviso.TODOS,
        val orden: OrdenAviso = OrdenAviso.RECIENTES,
        val consulta: String = "",
    )

    var estado: Estado = Estado()
        private set

    /** Se invoca una vez por cada cambio del usuario. */
    var alCambiar: ((Estado) -> Unit)? = null

    private val chips = mutableMapOf<FiltroTipoAviso, TextView>()
    private val buscador = Ui.campo(contexto, "Buscar avisos", InputType.TYPE_CLASS_TEXT).apply {
        id = generateViewId()
        maxLines = 1
        setHintTextColor(contexto.getColor(R.color.snipr_texto_secundario))
    }
    private val limpiar = Ui.botonSecundario(contexto, "×") { buscador.text.clear() }.apply {
        contentDescription = "Limpiar búsqueda"
        minimumWidth = contexto.dp(48)
        minWidth = contexto.dp(48)
        minHeight = contexto.dp(48)
        setPadding(0, 0, 0, 0)
    }
    private val opcionesOrden = OrdenAviso.entries
    private val selector = Spinner(contexto, Spinner.MODE_DROPDOWN).apply {
        id = generateViewId()
        minimumHeight = contexto.dp(48)
        setPopupBackgroundDrawable(contexto.getDrawable(R.drawable.bg_tarjeta))
        adapter = object : ArrayAdapter<OrdenAviso>(
            contexto,
            android.R.layout.simple_spinner_dropdown_item,
            opcionesOrden,
        ) {
            private fun etiqueta(posicion: Int, reciclada: View?): TextView =
                (reciclada as? TextView ?: Ui.cuerpo(contexto, "")).apply {
                    text = getItem(posicion)?.etiqueta.orEmpty()
                    setTextColor(contexto.getColor(R.color.snipr_texto))
                    gravity = Gravity.CENTER_VERTICAL
                    minHeight = contexto.dp(48)
                    setPaddingRelative(contexto.dp(12), 0, contexto.dp(12), 0)
                }

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                etiqueta(position, convertView)

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
                (super.getDropDownView(position, convertView, parent) as TextView).apply {
                    text = getItem(position)?.etiqueta.orEmpty()
                    setTextColor(contexto.getColor(R.color.snipr_texto))
                    minHeight = contexto.dp(48)
                }
        }
    }

    init {
        orientation = VERTICAL
        val filaChips = LinearLayout(contexto)
        FiltroTipoAviso.entries.forEach { filtro ->
            val chip = Ui.chip(contexto, filtro.etiqueta).apply {
                contentDescription = filtro.descripcion
                isFocusable = true
                minHeight = contexto.dp(48)
                gravity = Gravity.CENTER
                setOnClickListener { cambiar(estado.copy(tipo = filtro)) }
            }
            chips[filtro] = chip
            filaChips.addView(chip, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginEnd = contexto.dp(8)
            })
        }
        agregar(HorizontalScrollView(contexto).apply {
            isHorizontalScrollBarEnabled = false
            addView(filaChips)
        })
        agregar(LinearLayout(contexto).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.cuerpo(contexto, "Ordenar por").apply { labelFor = selector.id })
            addView(selector, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = contexto.dp(8)
            })
        }, 4)
        agregar(LinearLayout(contexto).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(buscador, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(limpiar, LayoutParams(contexto.dp(48), LayoutParams.WRAP_CONTENT).apply {
                marginStart = contexto.dp(8)
            })
        }, 4)
        selector.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) {
                if (position == selector.selectedItemPosition) cambiar(estado.copy(orden = opcionesOrden[position]))
            }
            override fun onNothingSelected(parent: AdapterView<*>) = Unit
        }
        buscador.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                cambiar(estado.copy(consulta = s?.toString().orEmpty()))
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        mostrarEstado()
    }

    /** Restaura la selección sin emitir el callback. */
    fun actualizar(nuevo: Estado) {
        estado = nuevo
        if (selector.selectedItemPosition != nuevo.orden.ordinal) selector.setSelection(nuevo.orden.ordinal)
        if (buscador.text.toString() != nuevo.consulta) {
            buscador.setText(nuevo.consulta)
            buscador.setSelection(buscador.length())
        }
        mostrarEstado()
    }

    private fun cambiar(nuevo: Estado) {
        if (estado == nuevo) return
        estado = nuevo
        mostrarEstado()
        alCambiar?.invoke(nuevo)
    }

    private fun mostrarEstado() {
        chips.forEach { (filtro, chip) ->
            val seleccionado = filtro == estado.tipo
            chip.isSelected = seleccionado
            chip.setTextColor(context.getColor(
                if (seleccionado) R.color.snipr_acento else R.color.snipr_texto_secundario
            ))
            chip.setBackgroundResource(if (seleccionado) R.drawable.bg_pildora_acento else R.drawable.bg_pildora)
        }
        limpiar.visibility = if (estado.consulta.isEmpty()) GONE else VISIBLE
    }

    private fun agregar(vista: View, margen: Int = 0) {
        addView(vista, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(margen)
        })
    }
}

internal data class AvisoParaFiltrar<T>(
    val valor: T,
    val tipo: FiltroTipoAviso,
    val favorito: Boolean,
    val texto: String,
    val fecha: Long,
    val precio: Double?,
    val ahorro: Int?,
)

internal fun <T> filtrarAvisos(
    avisos: List<AvisoParaFiltrar<T>>,
    estado: BarraFiltrosAvisos.Estado,
): List<T> {
    val consulta = com.radarchollos.domain.FiltrosUsuario.normalizar(estado.consulta)
    val recientes = compareByDescending<AvisoParaFiltrar<T>> { it.fecha }
    val orden = when (estado.orden) {
        OrdenAviso.RECIENTES -> recientes
        OrdenAviso.MAYOR_DESCUENTO -> compareByDescending<AvisoParaFiltrar<T>> { it.ahorro ?: -1 }.then(recientes)
        OrdenAviso.MENOR_PRECIO -> compareBy<AvisoParaFiltrar<T>> { it.precio ?: Double.POSITIVE_INFINITY }.then(recientes)
    }
    return avisos.filter {
        val coincide = when (estado.tipo) {
            FiltroTipoAviso.TODOS -> true
            FiltroTipoAviso.FAVORITOS -> it.favorito
            else -> it.tipo == estado.tipo
        }
        coincide && (consulta.isEmpty() || com.radarchollos.domain.FiltrosUsuario.normalizar(it.texto).contains(consulta))
    }.sortedWith(orden).map { it.valor }
}
