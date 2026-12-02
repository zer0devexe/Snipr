package com.radarchollos.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.SweepGradient
import android.view.View
import android.view.animation.LinearInterpolator
import com.radarchollos.R
import kotlin.math.abs

class RadarVisual(context: Context) : View(context) {

    private val densidad = resources.displayMetrics.density
    private val pincelGrid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1)
    }
    private val pincelBarrido = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pincelLineaBarrido = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        strokeCap = Paint.Cap.ROUND
    }
    private val pincelPunto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pincelPulso = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
    }

    private val matrizBarrido = Matrix()
    private var gradienteBarrido: SweepGradient? = null
    private var centroGradienteX = Float.NaN
    private var centroGradienteY = Float.NaN
    private var colorGradiente = 0

    private var anguloBarrido = 302f

    private val animador = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 3200L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            anguloBarrido = it.animatedValue as Float
            invalidate()
        }
    }

    var activo: Boolean = false
        set(valor) {
            if (field == valor) return
            field = valor
            actualizarAnimacion()
            invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun dp(valor: Float): Float = valor * densidad
    private fun dp(valor: Int): Float = valor * densidad

    private fun colorAcentoLegible(): Int =
        if (resources.getBoolean(R.bool.snipr_barras_claras)) 0xff326000.toInt()
        else context.getColor(R.color.snipr_acento)

    private fun actualizarAnimacion() {
        val debeAnimar = activo &&
            isAttachedToWindow &&
            windowVisibility == VISIBLE &&
            isShown &&
            ValueAnimator.areAnimatorsEnabled()

        if (debeAnimar) {
            if (!animador.isStarted) {
                animador.start()
            } else if (animador.isPaused) {
                animador.resume()
            }
        } else {
            if (animador.isStarted) {
                animador.cancel()
            }
            anguloBarrido = 302f
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        actualizarAnimacion()
    }

    override fun onDetachedFromWindow() {
        animador.cancel()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        actualizarAnimacion()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        actualizarAnimacion()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val esRtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val cx = if (esRtl) width * 0.2f else width * 0.8f
        val cy = height * 0.48f
        val radio = dp(76)

        val acento = colorAcentoLegible()
        val acentoSuave = context.getColor(R.color.snipr_acento_suave)
        val borde = context.getColor(R.color.snipr_borde)
        val secundario = context.getColor(R.color.snipr_texto_secundario)

        // Concentric rings and crosshairs
        pincelGrid.color = if (activo) Color.argb(120, Color.red(borde), Color.green(borde), Color.blue(borde))
            else 0x88394d65.toInt()
        for (anillo in 1..3) {
            canvas.drawCircle(cx, cy, radio * anillo / 3f, pincelGrid)
        }
        canvas.drawLine(cx - radio, cy, cx + radio, cy, pincelGrid)
        canvas.drawLine(cx, cy - radio, cx, cy + radio, pincelGrid)

        // Radar sweep
        if (activo) {
            val colorBase = context.getColor(R.color.snipr_acento)
            if (gradienteBarrido == null || centroGradienteX != cx || centroGradienteY != cy || colorGradiente != colorBase) {
                centroGradienteX = cx
                centroGradienteY = cy
                colorGradiente = colorBase
                val transparente = Color.argb(0, Color.red(colorBase), Color.green(colorBase), Color.blue(colorBase))
                val medio = Color.argb(48, Color.red(colorBase), Color.green(colorBase), Color.blue(colorBase))
                val fuerte = Color.argb(115, Color.red(acentoSuave), Color.green(acentoSuave), Color.blue(acentoSuave))
                gradienteBarrido = SweepGradient(
                    cx,
                    cy,
                    intArrayOf(transparente, transparente, medio, fuerte, transparente),
                    floatArrayOf(0f, 0.72f, 0.88f, 0.995f, 1f)
                )
            }
            matrizBarrido.setRotate(anguloBarrido, cx, cy)
            gradienteBarrido?.setLocalMatrix(matrizBarrido)
            pincelBarrido.shader = gradienteBarrido
            canvas.drawCircle(cx, cy, radio, pincelBarrido)

            // Crisp leading edge of the sweep
            val rad = Math.toRadians(anguloBarrido.toDouble())
            pincelLineaBarrido.color = Color.argb(165, Color.red(acento), Color.green(acento), Color.blue(acento))
            canvas.drawLine(
                cx,
                cy,
                cx + (radio * kotlin.math.cos(rad)).toFloat(),
                cy + (radio * kotlin.math.sin(rad)).toFloat(),
                pincelLineaBarrido
            )
        } else {
            pincelBarrido.shader = null
            pincelBarrido.color = borde
            canvas.drawArc(cx - radio, cy - radio, cx + radio, cy + radio, -58f, 50f, true, pincelBarrido)
        }

        // Center dot
        pincelPunto.color = if (activo) acento else secundario
        canvas.drawCircle(cx, cy, dp(3), pincelPunto)

        // Target blip + subtle pulse when active
        val blipX = if (esRtl) cx - dp(40) else cx + dp(40)
        val blipY = cy - dp(34)

        if (activo && animador.isRunning) {
            // Blip sits around ~320 deg in LTR (or ~220 deg in RTL); pulse peaks right after the sweep passes it
            val anguloBlip = if (esRtl) 220f else 320f
            val delta = ((anguloBarrido - anguloBlip) % 360f + 360f) % 360f
            val fase = (delta / 180f).coerceIn(0f, 1f)
            if (delta < 180f) {
                val radioPulso = dp(3) + dp(11) * fase
                val alphaPulso = ((1f - fase) * 180f).toInt().coerceIn(0, 255)
                pincelPulso.color = Color.argb(alphaPulso, Color.red(acento), Color.green(acento), Color.blue(acento))
                canvas.drawCircle(blipX, blipY, radioPulso, pincelPulso)
            }
            val brillo = (1f - (abs(delta - 15f) / 160f)).coerceIn(0.55f, 1f)
            pincelPunto.color = Color.argb((brillo * 255).toInt(), Color.red(acento), Color.green(acento), Color.blue(acento))
            canvas.drawCircle(blipX, blipY, dp(3.2f), pincelPunto)
        } else {
            pincelPunto.color = if (activo) acento else secundario
            canvas.drawCircle(blipX, blipY, dp(3), pincelPunto)
        }
    }
}
