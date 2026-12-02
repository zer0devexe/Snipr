package com.radarchollos

import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Paint
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Constructores de vistas del sistema visual de Snipr (sin XML de layout). */
object Ui {

    /** Variante visual de un chip. */
    enum class TipoChip { NEUTRO, ACENTO, AVISO }

    /** Convierte dp a píxeles. */
    fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    /** Convierte dp (float) a píxeles. */
    fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

    private fun Context.dimen(id: Int): Int = resources.getDimensionPixelSize(id)
    private fun Context.color(id: Int): Int = getColor(id)

    private fun texto(ctx: Context, s: CharSequence, estilo: Int) = TextView(ctx).apply {
        setTextAppearance(estilo)
        text = s
    }

    /** Texto grande de pantalla. */
    fun display(ctx: Context, texto: CharSequence): TextView = texto(ctx, texto, R.style.Snipr_Text_Display)

    /** Título de sección o tarjeta. */
    fun titulo(ctx: Context, texto: CharSequence): TextView = texto(ctx, texto, R.style.Snipr_Text_Title)

    /** Texto de cuerpo (secundario). */
    fun cuerpo(ctx: Context, texto: CharSequence): TextView = texto(ctx, texto, R.style.Snipr_Text_Body)

    /** Texto pequeño en mayúsculas. */
    fun caption(ctx: Context, texto: CharSequence): TextView = texto(ctx, texto, R.style.Snipr_Text_Caption)

    /** Precio destacado en color acento. */
    fun precio(ctx: Context, texto: CharSequence): TextView = texto(ctx, texto, R.style.Snipr_Text_Price)

    private fun boton(ctx: Context, texto: CharSequence, estilo: Int, fondo: Int, color: Int, onClick: () -> Unit) =
        Button(ctx, null, 0, estilo).apply {
            text = texto
            isAllCaps = false
            background = ctx.getDrawable(fondo)
            setTextColor(ctx.color(color))
            minHeight = ctx.dimen(R.dimen.snipr_alto_boton)
            stateListAnimator = null
            setOnClickListener { vista ->
                vista.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            }
        }

    /** Botón principal (fondo acento). */
    fun botonPrimario(ctx: Context, texto: CharSequence, onClick: () -> Unit): Button =
        boton(ctx, texto, R.style.Snipr_Button_Primary, R.drawable.bg_boton_primario, R.color.snipr_sobre_acento, onClick)

    /** Botón secundario (contorno). */
    fun botonSecundario(ctx: Context, texto: CharSequence, onClick: () -> Unit): Button =
        boton(ctx, texto, R.style.Snipr_Button_Secondary, R.drawable.bg_boton_secundario, R.color.snipr_texto, onClick)

    /** Campo de texto con estilo Snipr. */
    fun campo(ctx: Context, hint: CharSequence, inputType: Int = InputType.TYPE_CLASS_TEXT): EditText =
        EditText(ctx, null, 0, R.style.Snipr_EditText).apply {
            this.hint = hint
            this.inputType = inputType
            background = ctx.getDrawable(R.drawable.bg_campo)
            minHeight = ctx.dimen(R.dimen.snipr_alto_campo)
            setTextColor(ctx.color(R.color.snipr_texto))
            setHintTextColor(ctx.color(R.color.snipr_texto_terciario))
            val p = ctx.dimen(R.dimen.snipr_esp_m)
            setPadding(p, 0, p, 0)
            isSingleLine = inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE == 0
        }

    /** Contenedor vertical tipo tarjeta, con margen inferior y elevación. */
    fun tarjeta(ctx: Context, pulsable: Boolean = false): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ctx.getDrawable(if (pulsable) R.drawable.bg_tarjeta_pulsable else R.drawable.bg_tarjeta)
        val p = ctx.dimen(R.dimen.snipr_esp_m)
        setPadding(p, p, p, p)
        elevation = ctx.dpf(2f)
        isClickable = pulsable
        isFocusable = pulsable
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = ctx.dimen(R.dimen.snipr_esp_s) }
    }

    /** Píldora de texto pequeña. */
    fun chip(ctx: Context, texto: CharSequence, tipo: TipoChip = TipoChip.NEUTRO): TextView = TextView(ctx).apply {
        setTextAppearance(R.style.Snipr_Text_Caption)
        text = texto
        val (fondo, color) = when (tipo) {
            TipoChip.NEUTRO -> R.drawable.bg_pildora to R.color.snipr_texto_secundario
            TipoChip.ACENTO -> R.drawable.bg_pildora_acento to R.color.snipr_acento
            TipoChip.AVISO -> R.drawable.bg_pildora_aviso to R.color.snipr_aviso
        }
        background = ctx.getDrawable(fondo)
        setTextColor(ctx.color(color))
        setPadding(ctx.dp(10), ctx.dp(4), ctx.dp(10), ctx.dp(4))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    /** Cabecera con degradado que añade el inset de la status bar a su padding superior. */
    fun cabecera(ctx: Context, titulo: CharSequence, subtitulo: CharSequence? = null): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.getDrawable(R.drawable.bg_cabecera)
            val p = ctx.dimen(R.dimen.snipr_esp_l)
            setPadding(p, p, p, ctx.dimen(R.dimen.snipr_esp_m))
            addView(display(ctx, titulo))
            if (subtitulo != null) addView(cuerpo(ctx, subtitulo).apply { setPadding(0, ctx.dp(4), 0, 0) })
            setOnApplyWindowInsetsListener { v, insets ->
                @Suppress("DEPRECATION")
                val arriba = insets.systemWindowInsetTop
                v.setPadding(v.paddingLeft, p + arriba, v.paddingRight, v.paddingBottom)
                insets
            }
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = v.requestApplyInsets()
                override fun onViewDetachedFromWindow(v: View) {}
            })
        }

    /**
     * Tarjeta de chollo: título, precio grande en acento, precio de referencia tachado,
     * chip "−XX %" y etiqueta.
     */
    fun tarjetaChollo(
        ctx: Context,
        titulo: CharSequence,
        precio: CharSequence,
        precioRef: CharSequence?,
        ahorroPct: Int?,
        etiqueta: CharSequence?,
        onClick: (() -> Unit)?,
    ): LinearLayout = tarjeta(ctx, pulsable = onClick != null).apply {
        addView(titulo(ctx, titulo).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
        val fila = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, ctx.dp(6), 0, 0)
        }
        fila.addView(precio(ctx, precio))
        if (precioRef != null) {
            fila.addView(cuerpo(ctx, precioRef).apply {
                paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                setPadding(ctx.dp(10), 0, 0, 0)
            })
        }
        fila.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        if (ahorroPct != null && ahorroPct > 0) fila.addView(chip(ctx, "−$ahorroPct %", TipoChip.ACENTO))
        addView(fila)
        if (!etiqueta.isNullOrEmpty()) addView(caption(ctx, etiqueta).apply { setPadding(0, ctx.dp(6), 0, 0) })
        if (onClick != null) setOnClickListener { onClick() }
    }

    /** Estado vacío: ilustración y textos centrados. */
    fun estadoVacio(ctx: Context, titulo: CharSequence, texto: CharSequence): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        val p = ctx.dimen(R.dimen.snipr_esp_xl)
        setPadding(p, p, p, p)
        addView(ImageView(ctx).apply { setImageResource(R.drawable.ill_radar_vacio) },
            LinearLayout.LayoutParams(ctx.dp(160), ctx.dp(160)))
        addView(titulo(ctx, titulo).apply { gravity = Gravity.CENTER; setPadding(0, ctx.dp(16), 0, ctx.dp(6)) })
        addView(cuerpo(ctx, texto).apply { gravity = Gravity.CENTER })
    }

    /**
     * Indicador del radar: anillo base con ondas que se expanden en bucle si [activo];
     * si no, muestra un punto de aviso. Las animaciones se paran al desacoplarse de la ventana.
     */
    fun indicadorRadar(ctx: Context, activo: Boolean, tamanoDp: Int = 96): FrameLayout {
        val animadores = mutableListOf<Animator>()
        val marco = object : FrameLayout(ctx) {
            override fun onAttachedToWindow() {
                super.onAttachedToWindow()
                animadores.forEach { if (!it.isStarted) it.start() }
            }
            override fun onDetachedFromWindow() {
                animadores.forEach { it.cancel() }
                super.onDetachedFromWindow()
            }
        }
        val lado = ctx.dp(tamanoDp)
        marco.layoutParams = ViewGroup.LayoutParams(lado, lado)
        fun capa(drawable: Int, tam: Int) = ImageView(ctx).apply {
            setImageResource(drawable)
            layoutParams = FrameLayout.LayoutParams(tam, tam, Gravity.CENTER)
        }
        if (activo) {
            repeat(2) { i ->
                val onda = capa(R.drawable.bg_anillo_radar, lado).apply { alpha = 0f }
                marco.addView(onda)
                animadores += ObjectAnimator.ofPropertyValuesHolder(
                    onda,
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 0.4f, 1f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.4f, 1f),
                    PropertyValuesHolder.ofFloat(View.ALPHA, 0.9f, 0f),
                ).apply {
                    duration = 2000
                    startDelay = i * 1000L
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = DecelerateInterpolator()
                }
            }
            marco.addView(capa(R.drawable.bg_anillo_radar, (lado * 0.55f).toInt()))
            val nucleo = capa(R.drawable.bg_punto_activo, ctx.dp(14))
            marco.addView(nucleo)
            animadores += ValueAnimator.ofFloat(1f, 1.3f).apply {
                duration = 900
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                interpolator = AccelerateDecelerateInterpolator()
                addUpdateListener { val s = it.animatedValue as Float; nucleo.scaleX = s; nucleo.scaleY = s }
            }
        } else {
            marco.addView(capa(R.drawable.bg_anillo_radar, (lado * 0.55f).toInt()).apply { alpha = 0.5f })
            marco.addView(capa(R.drawable.bg_punto_aviso, ctx.dp(14)))
        }
        return marco
    }

    /** Fila de ajuste pulsable con punto de estado (activo/aviso), título y descripción. */
    fun filaAjuste(
        ctx: Context,
        titulo: CharSequence,
        descripcion: CharSequence,
        estadoOk: Boolean,
        onClick: (() -> Unit)?,
    ): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = ctx.getDrawable(R.drawable.bg_tarjeta_pulsable)
        val p = ctx.dimen(R.dimen.snipr_esp_m)
        setPadding(p, p, p, p)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = ctx.dimen(R.dimen.snipr_esp_xs) }
        addView(View(ctx).apply {
            background = ctx.getDrawable(if (estadoOk) R.drawable.bg_punto_activo else R.drawable.bg_punto_aviso)
        }, LinearLayout.LayoutParams(ctx.dp(10), ctx.dp(10)).apply { marginEnd = p })
        val textos = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        textos.addView(titulo(ctx, titulo).apply { textSize = 16f })
        textos.addView(cuerpo(ctx, descripcion))
        addView(textos, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (onClick != null) setOnClickListener { onClick() } else isClickable = false
    }

    /** Animación de entrada escalonada (fade + desplazamiento vertical) según [indice]. */
    fun animarEntrada(view: View, indice: Int = 0) {
        view.alpha = 0f
        view.translationY = view.context.dpf(16f)
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(indice.coerceAtMost(10) * 50L)
            .setDuration(320)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    /** Línea separadora horizontal de 1 dp. */
    fun separador(ctx: Context): View = View(ctx).apply {
        setBackgroundColor(ctx.color(R.color.snipr_borde))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dimen(R.dimen.snipr_borde))
            .apply { topMargin = ctx.dimen(R.dimen.snipr_esp_s); bottomMargin = ctx.dimen(R.dimen.snipr_esp_s) }
    }
}
