package com.radarchollos.ui

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.widget.ImageView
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
)

/** Diálogo modal con el detalle completo de una oferta detectada por Snipr. */
object DetalleAvisoDialog {

    /** Muestra el detalle de [detalle] en un diálogo temático sobre [activity]. */
    fun mostrar(activity: Activity, detalle: DetalleAviso, onAbrirUrl: (String) -> Unit) {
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

        if (detalle.imagenUrl.isNotBlank()) {
            val radioFoto = activity.dpf(14f)
            val foto = ImageView(activity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(activity.getColor(R.color.snipr_superficie_alta))
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, radioFoto)
                    }
                }
                clipToOutline = true
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    activity.dp(200),
                ).apply { bottomMargin = activity.dp(14) }
            }
            contenido.addView(foto)
            ImagenLoader.cargar(foto, detalle.imagenUrl) {
                foto.visibility = View.GONE
            }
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
