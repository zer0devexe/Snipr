package com.radarchollos.ui

import android.content.Context
import android.os.Build
import android.view.View
import android.widget.LinearLayout
import com.radarchollos.R
import com.radarchollos.Ui
import com.radarchollos.Ui.dp
import com.radarchollos.domain.EstadoSalud
import com.radarchollos.domain.MetricasSalud
import com.radarchollos.domain.SaludRadar

internal object TarjetaSaludFormatter {
    fun estado(estado: EstadoSalud): String = when (estado) {
        EstadoSalud.OPTIMO -> "Óptimo"
        EstadoSalud.AVISO -> "Con avisos"
        EstadoSalud.FRENADO -> "Frenado"
    }

    fun tasa(metricas: MetricasSalud): String =
        if (SaludRadar.intentos(metricas) == 0L) "—" else "${SaludRadar.tasaExitoPct(metricas)} %"

    fun cantidad(numero: Int): String = SaludRadar.miles(numero.coerceAtLeast(0).toLong())

    fun ultimoEscaneo(metricas: MetricasSalud, ahoraMs: Long): String =
        AvisoCardFormatter.tiempoRelativo(metricas.ultimoExitoMs, ahoraMs) ?: "Aún no hay escaneos correctos"

    fun pausa(hastaMs: Long, ahoraMs: Long): String? {
        if (hastaMs <= ahoraMs || hastaMs <= 0L) return null
        val restante = hastaMs - ahoraMs.coerceAtLeast(0)
        val minutos = (restante - 1) / 60_000L + 1
        val horas = minutos / 60
        val resto = minutos % 60
        val duracion = when {
            horas == 0L -> "$minutos min"
            resto == 0L -> "$horas h"
            else -> "$horas h $resto min"
        }
        return "Pausa temporal · Quedan $duracion"
    }
}

class TarjetaSaludView(contexto: Context) : LinearLayout(contexto) {
    private val estado = Ui.chip(contexto, "")
    private val tasa = Ui.cuerpo(contexto, "")
    private val anuncios = Ui.cuerpo(contexto, "")
    private val trampas = Ui.cuerpo(contexto, "")
    private val chollos = Ui.cuerpo(contexto, "")
    private val exito = Ui.cuerpo(contexto, "")
    private val error = Ui.cuerpo(contexto, "")

    init {
        orientation = VERTICAL
        setBackgroundResource(R.drawable.bg_tarjeta)
        val espacio = contexto.dp(16)
        setPadding(espacio, espacio, espacio, espacio)
        agregar(Ui.titulo(contexto, "Salud del radar").apply {
            if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        addView(estado, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = contexto.dp(8)
        })
        agregar(tasa, 10)
        agregar(anuncios, 4)
        agregar(trampas, 4)
        agregar(chollos, 4)
        agregar(Ui.separador(contexto), 8)
        agregar(exito)
        agregar(error, 4)
        actualizar(MetricasSalud(), System.currentTimeMillis())
    }

    fun actualizar(metricas: MetricasSalud, ahoraMs: Long) {
        val nivel = SaludRadar.estado(metricas, ahoraMs)
        val (fondo, texto) = when (nivel) {
            EstadoSalud.OPTIMO -> R.drawable.bg_pildora_acento to R.color.snipr_acento
            EstadoSalud.AVISO -> R.drawable.bg_pildora to R.color.snipr_texto
            EstadoSalud.FRENADO -> R.drawable.bg_pildora_aviso to R.color.snipr_texto
        }
        estado.text = TarjetaSaludFormatter.estado(nivel)
        estado.setBackgroundResource(fondo)
        estado.setTextColor(context.getColor(texto))
        tasa.text = context.getString(R.string.salud_tasa, TarjetaSaludFormatter.tasa(metricas))
        anuncios.text = context.getString(R.string.salud_anuncios, TarjetaSaludFormatter.cantidad(metricas.anunciosEvaluados))
        trampas.text = context.getString(R.string.salud_trampas, TarjetaSaludFormatter.cantidad(metricas.trampasDescartadas))
        chollos.text = context.getString(R.string.salud_chollos, TarjetaSaludFormatter.cantidad(metricas.chollosDetectados))
        exito.text = context.getString(R.string.salud_ultimo_exito, TarjetaSaludFormatter.ultimoEscaneo(metricas, ahoraMs))
        error.visibility = if (metricas.ultimoError.isBlank()) GONE else VISIBLE
        if (error.visibility == VISIBLE) error.text = context.getString(R.string.salud_ultimo_error, metricas.ultimoError)
    }

    private fun agregar(vista: View, margen: Int = 0) {
        addView(vista, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(margen)
        })
    }
}
