package com.radarchollos.ui

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.widget.ImageView
import android.widget.FrameLayout
import android.widget.Toast
import android.os.Build
import java.text.NumberFormat
import java.util.Currency
import kotlin.math.abs
import android.widget.LinearLayout
import android.widget.ScrollView
import com.radarchollos.R
import com.radarchollos.Ui
import com.radarchollos.Ui.dp
import com.radarchollos.Ui.dpf

/** Datos de una oferta para mostrar en [DetalleAvisoDialog]. */
data class DetalleAviso(
    val titulo: String,
    val descripcion: String,
    val precio: String?,
    val referencia: String?,
    val ahorroPct: Int?,
    val categoria: String?,
    val fechaTexto: String?,
    val imagenUrl: String,
    val url: String,
    val imagenes: List<String> = emptyList(),
    val favorito: Boolean = false,
    val precioAnterior: Double? = null,
    val histPrecios: List<Pair<Long, Double>> = emptyList(),
)

/** Diálogo modal con el detalle completo de una oferta detectada por Snipr. */
object DetalleAvisoDialog {

    /** Muestra el detalle de [detalle] en un diálogo temático sobre [activity]. */
    fun mostrar(activity: Activity, detalle: DetalleAviso, onAbrirUrl: (String) -> Unit) =
        mostrar(activity, detalle, null, onAbrirUrl)

    fun mostrar(
        activity: Activity,
        detalle: DetalleAviso,
        onToggleFavorito: (() -> Boolean)?,
        onAbrirUrl: (String) -> Unit,
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val pad = activity.dp(18)
        val tarjeta = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(activity.getColor(R.color.snipr_superficie))
                cornerRadius = activity.dpf(20f)
                setStroke(activity.dp(1), activity.getColor(R.color.snipr_borde))
            }
            setPadding(pad, pad, pad, pad)
        }

        val contenido = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }

        val imagenes = detalle.imagenes.map(String::trim).filter(String::isNotEmpty).distinct()
            .ifEmpty { listOf(detalle.imagenUrl.trim()).filter(String::isNotEmpty) }
        if (imagenes.isNotEmpty()) {
            contenido.addView(galeria(activity, imagenes, 0).apply {
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = activity.dp(14) }
            })
        }

        val tieneCategoria = !detalle.categoria.isNullOrBlank()
        val tieneAhorro = detalle.ahorroPct != null && detalle.ahorroPct > 0
        if (tieneCategoria || tieneAhorro) {
            val filaBadges = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = activity.dp(10) }
            }
            if (tieneCategoria) {
                filaBadges.addView(Ui.chip(activity, detalle.categoria!!, Ui.TipoChip.NEUTRO).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = activity.dp(8)
                })
            }
            if (tieneAhorro) {
                filaBadges.addView(Ui.chip(activity, "−${detalle.ahorroPct} %", Ui.TipoChip.ACENTO))
            }
            contenido.addView(filaBadges)
        }

        contenido.addView(Ui.titulo(activity, detalle.titulo))

        if (!detalle.precio.isNullOrBlank() || !detalle.referencia.isNullOrBlank()) {
            val filaPrecio = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, activity.dp(8), 0, 0)
            }
            if (!detalle.precio.isNullOrBlank()) {
                filaPrecio.addView(Ui.precio(activity, detalle.precio))
            }
            if (!detalle.referencia.isNullOrBlank()) {
                filaPrecio.addView(Ui.cuerpo(activity, detalle.referencia).apply {
                    paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                    setPadding(if (!detalle.precio.isNullOrBlank()) activity.dp(10) else 0, 0, 0, 0)
                })
            }
            contenido.addView(filaPrecio)
        }

        detalle.precioAnterior?.takeIf { it.isFinite() && it >= 0.0 }?.let { anterior ->
            val euros = NumberFormat.getCurrencyInstance().apply { currency = Currency.getInstance("EUR") }
            val bajada = if (detalle.precio.isNullOrBlank()) "Precio anterior: ${euros.format(anterior)}"
                else "${euros.format(anterior)} → ${detalle.precio}"
            contenido.addView(Ui.cuerpo(activity, bajada).apply {
                setPadding(0, activity.dp(8), 0, 0)
            })
        }
        if (detalle.histPrecios.size >= 2) {
            contenido.addView(GraficoPrecioView(activity).apply { actualizar(detalle.histPrecios) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = activity.dp(10) })
        }
        if (onToggleFavorito != null || detalle.favorito) {
            var favorito = detalle.favorito
            val estrella = Ui.botonSecundario(activity, "") { }
            fun actualizarEstrella() {
                estrella.text = if (favorito) "★ Favorito" else "☆ Añadir a favoritos"
                estrella.isSelected = favorito
            }
            estrella.isEnabled = onToggleFavorito != null
            estrella.setOnClickListener {
                favorito = onToggleFavorito?.invoke() ?: favorito
                actualizarEstrella()
            }
            actualizarEstrella()
            contenido.addView(estrella)
        }

        if (!detalle.fechaTexto.isNullOrBlank()) {
            contenido.addView(Ui.caption(activity, detalle.fechaTexto).apply {
                setPadding(0, activity.dp(6), 0, 0)
            })
        }

        if (detalle.descripcion.isNotBlank()) {
            contenido.addView(Ui.separador(activity))
            contenido.addView(Ui.cuerpo(activity, detalle.descripcion).apply {
                setTextColor(activity.getColor(R.color.snipr_texto_secundario))
                setLineSpacing(activity.dpf(2f), 1f)
            })
        }

        val scroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(contenido)
        }
        tarjeta.addView(
            scroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )

        val acciones = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, activity.dp(16), 0, 0)
        }

        acciones.addView(
            Ui.botonPrimario(activity, "Abrir en Wallapop ↗") {
                dialog.dismiss()
                onAbrirUrl(detalle.url)
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = activity.dp(8) },
        )

        if (detalle.url.isNotBlank()) {
            acciones.addView(Ui.botonSecundario(activity, "Copiar enlace") {
                activity.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Enlace del anuncio", detalle.url))
                if (Build.VERSION.SDK_INT < 33) Toast.makeText(activity, "Enlace copiado", Toast.LENGTH_SHORT).show()
            })
        }

        val filaSecundaria = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        filaSecundaria.addView(
            Ui.botonSecundario(activity, "Compartir") {
                compartir(activity, detalle)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = activity.dp(8)
            },
        )
        filaSecundaria.addView(
            Ui.botonSecundario(activity, "Cerrar") {
                dialog.dismiss()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        acciones.addView(filaSecundaria)
        tarjeta.addView(acciones)

        dialog.setContentView(tarjeta)
        dialog.show()

        val ancho = (activity.resources.displayMetrics.widthPixels * 0.92f).toInt()
        dialog.window?.setLayout(ancho, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun galeria(
        activity: Activity,
        imagenes: List<String>,
        inicial: Int,
        pantallaCompleta: Boolean = false,
    ): LinearLayout {
        var indice = inicial
        var zoom = 1f
        var inicioToque = 0f
        val marco = FrameLayout(activity).apply {
            clipChildren = true
            setBackgroundColor(if (pantallaCompleta) Color.BLACK else activity.getColor(R.color.snipr_superficie_alta))
            if (!pantallaCompleta) {
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, activity.dpf(14f))
                    }
                }
                clipToOutline = true
            }
        }
        val foto = ImageView(activity).apply {
            scaleType = if (pantallaCompleta) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
        }
        marco.addView(foto, FrameLayout.LayoutParams(-1, -1))
        val superficieGestos = View(activity).apply {
            isFocusable = !pantallaCompleta
        }
        marco.addView(superficieGestos, FrameLayout.LayoutParams(-1, -1))
        val contador = Ui.cuerpo(activity, "").apply {
            gravity = Gravity.CENTER
            if (pantallaCompleta) setTextColor(Color.WHITE)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        lateinit var cargar: () -> Unit
        lateinit var anterior: View
        lateinit var siguiente: View
        val reintentar = Ui.botonSecundario(activity, "Reintentar foto") { cargar() }
        marco.addView(reintentar, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        fun aplicarZoom(nuevo: Float, x: Float = foto.translationX, y: Float = foto.translationY) {
            zoom = nuevo.coerceIn(1f, 4f)
            foto.scaleX = zoom
            foto.scaleY = zoom
            val horizontal = foto.width * (zoom - 1f) / 2
            val vertical = foto.height * (zoom - 1f) / 2
            foto.translationX = x.coerceIn(-horizontal, horizontal)
            foto.translationY = y.coerceIn(-vertical, vertical)
        }
        cargar = {
            aplicarZoom(1f)
            reintentar.visibility = View.GONE
            contador.text = "${indice + 1} / ${imagenes.size}"
            superficieGestos.contentDescription = if (pantallaCompleta) "Foto ${indice + 1} de ${imagenes.size}"
                else "Ampliar foto ${indice + 1} de ${imagenes.size}"
            anterior.isEnabled = indice > 0
            siguiente.isEnabled = indice < imagenes.lastIndex
            ImagenLoader.cargar(foto, imagenes[indice], if (pantallaCompleta) 2048 else 960) {
                reintentar.visibility = View.VISIBLE
            }
        }
        fun navegar(paso: Int): Boolean {
            val destino = indice + paso
            if (destino !in imagenes.indices) return false
            indice = destino
            cargar()
            return true
        }
        anterior = Ui.botonSecundario(activity, "‹") { navegar(-1) }.apply {
            contentDescription = "Foto anterior"
        }
        siguiente = Ui.botonSecundario(activity, "›") { navegar(1) }.apply {
            contentDescription = "Foto siguiente"
        }
        if (!pantallaCompleta) {
            superficieGestos.setOnClickListener { abrirGaleria(activity, imagenes, indice) }
        }
        val escala = ScaleGestureDetector(activity, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                aplicarZoom(zoom * detector.scaleFactor)
                return true
            }
        })
        val gesto = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(evento: MotionEvent) = true
            override fun onSingleTapConfirmed(evento: MotionEvent) = superficieGestos.performClick()
            override fun onDoubleTap(evento: MotionEvent): Boolean {
                if (!pantallaCompleta) return superficieGestos.performClick()
                aplicarZoom(if (zoom > 1f) 1f else 2f)
                return true
            }

            override fun onScroll(inicio: MotionEvent?, fin: MotionEvent, dx: Float, dy: Float): Boolean {
                if (zoom <= 1f || escala.isInProgress) return false
                aplicarZoom(zoom, foto.translationX - dx, foto.translationY - dy)
                return true
            }

            override fun onFling(inicio: MotionEvent?, fin: MotionEvent, vx: Float, vy: Float): Boolean {
                if (inicio == null || zoom > 1f) return false
                val dx = fin.x - inicio.x
                if (abs(dx) < activity.dp(36) || abs(dx) <= abs(fin.y - inicio.y)) return false
                return navegar(if (dx < 0) 1 else -1)
            }
        })
        superficieGestos.setOnTouchListener { vista, evento ->
            if (evento.actionMasked == MotionEvent.ACTION_MOVE && (pantallaCompleta || abs(evento.x - inicioToque) > activity.dp(12))) {
                vista.parent?.requestDisallowInterceptTouchEvent(true)
            }
            if (evento.actionMasked == MotionEvent.ACTION_DOWN) inicioToque = evento.x
            if (pantallaCompleta) escala.onTouchEvent(evento)
            if (!escala.isInProgress) gesto.onTouchEvent(evento)
            true
        }
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(marco, if (pantallaCompleta) LinearLayout.LayoutParams(-1, 0, 1f)
                else LinearLayout.LayoutParams(-1, activity.dp(200)))
            if (imagenes.size > 1) addView(LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(anterior, LinearLayout.LayoutParams(activity.dp(54), -2))
                addView(contador, LinearLayout.LayoutParams(0, -2, 1f))
                addView(siguiente, LinearLayout.LayoutParams(activity.dp(54), -2))
            })
            cargar()
        }
    }

    private fun abrirGaleria(activity: Activity, imagenes: List<String>, indice: Int) {
        val visor = Dialog(activity, android.R.style.Theme_Material_NoActionBar_Fullscreen)
        val contenido = galeria(activity, imagenes, indice, pantallaCompleta = true).apply {
            setBackgroundColor(Color.BLACK)
            addView(Ui.botonSecundario(activity, "Cerrar fotos") { visor.dismiss() })
        }
        visor.setContentView(contenido)
        visor.show()
        visor.window?.setLayout(-1, -1)
    }

    private fun compartir(activity: Activity, detalle: DetalleAviso) {
        val texto = buildString {
            append(detalle.titulo)
            if (!detalle.precio.isNullOrBlank()) {
                append(" — ")
                append(detalle.precio)
            }
            if (detalle.url.isNotBlank()) {
                append('\n')
                append(detalle.url)
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, detalle.titulo)
            putExtra(Intent.EXTRA_TEXT, texto)
        }
        activity.startActivity(Intent.createChooser(intent, "Compartir oferta"))
    }
}
