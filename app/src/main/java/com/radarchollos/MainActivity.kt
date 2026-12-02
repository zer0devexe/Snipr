package com.radarchollos

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import com.radarchollos.ui.AvisoCardFormatter
import com.radarchollos.ui.DetalleAviso
import com.radarchollos.ui.DetalleAvisoDialog
import com.radarchollos.ui.ImagenLoader
import com.radarchollos.ui.RadarVisual
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.util.Date

class MainActivity : Activity() {

    private lateinit var almacen: Almacen
    private lateinit var producto: EditText
    private lateinit var ciudad: Spinner
    private lateinit var radio: EditText
    private lateinit var min: EditText
    private lateinit var max: EditText
    private lateinit var boton: Button
    private lateinit var estado: TextView
    private lateinit var lista: LinearLayout
    private lateinit var resumenAvisos: TextView
    private lateinit var indicador: TextView
    private lateinit var tabs: List<Button>
    private lateinit var pantallas: List<ScrollView>
    private lateinit var opcionesAjustes: LinearLayout
    private var pestanaActual = 0
    private lateinit var radar: RadarVisual
    private var avisosMostrados: String? = null
    private var estadoActivo: Boolean? = null
    private val importeAviso = Regex("""[0-9][0-9.,]*\s*€""")
    private val descuentoAviso = Regex("""[−-]([0-9]+)\s*%""")

    private val fondo get() = getColor(R.color.snipr_fondo)
    private val panel get() = getColor(R.color.snipr_superficie)
    private val elevado get() = getColor(R.color.snipr_superficie_alta)
    private val borde get() = getColor(R.color.snipr_borde)
    private val claro get() = getColor(R.color.snipr_texto)
    private val secundario get() = getColor(R.color.snipr_texto_secundario)
    private val acento get() = getColor(R.color.snipr_acento)
    private val sobreAcento get() = getColor(R.color.snipr_sobre_acento)
    private val acentoLegible get() = if (resources.getBoolean(R.bool.snipr_barras_claras)) 0xff326000.toInt() else acento
    private val separadorDetalleAviso =
        Regex(""" · (?=Ha bajado de |Por debajo de tu máximo |[0-9][0-9.,]*\s*€ frente a )""")
    private val ui = Handler(Looper.getMainLooper())
    private val refresco = object : Runnable {
        override fun run() { pintar(); ui.postDelayed(this, 3000) }
    }

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        almacen = Almacen(this)
        val b = almacen.busqueda

        val root = FrameLayout(this).apply { setBackgroundColor(fondo) }
        val estructura = columna()
        root.addView(estructura, FrameLayout.LayoutParams(-1, -1))
        val col = contenido()
        val avisos = contenido()
        val ajustes = contenido()
        val paginas = FrameLayout(this)
        estructura.addView(paginas, LinearLayout.LayoutParams(-1, 0, 1f))
        pantallas = listOf(col, avisos, ajustes).map { contenido ->
            ScrollView(this).apply {
                isFillViewport = true
                addView(contenido)
                paginas.addView(this, FrameLayout.LayoutParams(-1, -1))
            }
        }

        val navegacion = LinearLayout(this).apply {
            setBackgroundColor(panel)
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        estructura.agregar(View(this).apply {
            setBackgroundColor(borde)
            minimumHeight = dp(1).coerceAtLeast(1)
        })
        estructura.agregar(navegacion)
        val iconos = listOf(R.drawable.ic_stat_snipr, R.drawable.ic_nav_bell, R.drawable.ic_nav_settings)
        tabs = listOf("Radar", "Avisos", "Ajustes").mapIndexed { indice, nombre ->
            accion().apply {
                text = nombre
                minHeight = dp(56)
                textSize = 12f
                setPadding(dp(4), dp(6), dp(4), dp(6))
                val icono = getDrawable(iconos[indice])?.mutate()
                icono?.setBounds(0, 0, dp(20), dp(20))
                setCompoundDrawables(null, icono, null, null)
                compoundDrawablePadding = dp(3)
                setOnClickListener { mostrarPestana(indice) }
                navegacion.addView(this, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginStart = dp(3)
                    marginEnd = dp(3)
                })
            }
        }
        root.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val barras = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
                )
                view.setPadding(barras.left, barras.top, barras.right, barras.bottom)
            }
            insets
        }
        if (Build.VERSION.SDK_INT in 30..34) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
        }
        setContentView(root)
        root.requestApplyInsets()

        val marca = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val icono = ImageView(this).apply {
            background = forma(elevado, 12)
            setPadding(dp(9), dp(9), dp(9), dp(9))
            setImageResource(R.drawable.ic_stat_snipr)
            imageTintList = ColorStateList.valueOf(acentoLegible)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        marca.addView(icono, LinearLayout.LayoutParams(dp(42), dp(42)))
        marca.addView(texto("Snipr", 25, claro, true), LinearLayout.LayoutParams(-2, -2).apply {
            marginStart = dp(12)
        })
        col.agregar(marca)

        val cabecera = FrameLayout(this).apply {
            background = (getDrawable(R.drawable.bg_cabecera)?.mutate() as? GradientDrawable)?.apply {
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), borde)
            }
            clipToOutline = true
        }
        radar = RadarVisual(this)
        cabecera.addView(radar, FrameLayout.LayoutParams(dp(142), -1, Gravity.END))
        val resumen = columna(18).apply {
            minimumHeight = dp(138)
            setPaddingRelative(dp(18), dp(16), dp(68), dp(16))
        }
        indicador = texto("", 13, claro, true).apply {
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }
        resumen.addView(indicador, LinearLayout.LayoutParams(-2, -2))
        resumen.agregar(titulo("Tu radar"), 8)
        estado = texto("", 14, secundario).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        resumen.agregar(estado, 6)
        cabecera.addView(resumen, FrameLayout.LayoutParams(-1, -2))
        col.agregar(cabecera, 12)

        val filtros = tarjeta()
        filtros.agregar(titulo("Configura tu búsqueda"))
        producto = campo(R.id.campo_producto, b.producto, "Ej. Nintendo Switch", InputType.TYPE_CLASS_TEXT)
        filtros.agregar(campoConEtiqueta("Qué buscas", producto), 14)

        ciudad = Spinner(this, Spinner.MODE_DROPDOWN).apply {
            id = R.id.campo_ciudad
            minimumHeight = dp(48)
            background = toque(fondo, 12, borde)
            setPopupBackgroundDrawable(forma(panel, 12, borde))
            adapter = object : ArrayAdapter<String>(
                this@MainActivity, android.R.layout.simple_spinner_dropdown_item, CIUDADES.map { it.nombre }
            ) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                    (convertView as? TextView ?: texto("", 16)).apply {
                        text = getItem(position)
                        gravity = Gravity.CENTER_VERTICAL
                        minHeight = dp(48)
                        setSingleLine()
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        setPaddingRelative(dp(12), dp(8), dp(8), dp(8))
                        setCompoundDrawablesRelativeWithIntrinsicBounds(
                            null, null, getDrawable(android.R.drawable.arrow_down_float)?.mutate()?.apply {
                                setTint(secundario)
                            }, null
                        )
                        compoundDrawablePadding = dp(5)
                    }

                override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
                    (super.getDropDownView(position, convertView, parent) as TextView).apply {
                        setTextColor(claro)
                        minHeight = dp(48)
                    }
            }
            setSelection(CIUDADES.indexOf(b.ciudad).coerceAtLeast(0))
        }
        radio = campo(R.id.campo_radio, b.radioKm.toString(), "", InputType.TYPE_CLASS_NUMBER)
        filtros.agregar(parejaDeCampos(
            campoConEtiqueta("Ciudad", ciudad),
            campoConEtiqueta("Radio (km)", radio),
            pesoPrimero = 1.65f,
        ), 12)
        val precio = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        min = campo(R.id.campo_min, formatoPrecio(b.precioMin), "", precio)
        max = campo(R.id.campo_max, formatoPrecio(b.precioMax), "", precio)
        filtros.agregar(parejaDeCampos(
            campoConEtiqueta("Mínimo (€)", min),
            campoConEtiqueta("Máximo (€)", max),
        ), 12)
        filtros.agregar(texto("Se omiten los anuncios por debajo del mínimo.", 12, secundario), 8)
        boton = Ui.botonPrimario(this, "Iniciar radar") { alternar() }
        filtros.agregar(boton, 16)
        col.agregar(filtros, 14)

        avisos.agregar(titulo("Avisos"))
        resumenAvisos = texto("", 14, secundario).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
        }
        avisos.agregar(resumenAvisos, 4)
        lista = columna()
        avisos.agregar(lista, 14)

        ajustes.agregar(titulo("Ajustes"))
        opcionesAjustes = columna()
        ajustes.agregar(opcionesAjustes, 14)

        mostrarPestana(savedInstanceState?.getInt("pestana") ?: 0)
        col.requestFocus()
        pintar()

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("pestana", pestanaActual)
    }

    private fun mostrarPestana(indice: Int) {
        if (pestanaActual != indice) {
            currentFocus?.let { control ->
                getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(control.windowToken, 0)
                control.clearFocus()
            }
        }
        pestanaActual = indice
        pantallas.forEachIndexed { posicion, pantalla ->
            pantalla.visibility = if (posicion == indice) View.VISIBLE else View.GONE
        }
        tabs.forEachIndexed { posicion, tab ->
            val seleccionada = posicion == indice
            tab.isSelected = seleccionada
            val color = if (seleccionada) acentoLegible else secundario
            tab.setTextColor(color)
            tab.compoundDrawableTintList = ColorStateList.valueOf(color)
            tab.background = toque(if (seleccionada) borde else panel, 12)
        }
    }

    private fun contenido() = columna().apply {
        setPadding(dp(18), dp(12), dp(18), dp(24))
        isFocusableInTouchMode = true
    }

    private fun accionSecundaria(nombre: String, alPulsar: () -> Unit) =
        Ui.botonSecundario(this, nombre, alPulsar)

    private fun avisosSilenciados(notificaciones: NotificationManager) =
        notificaciones.getNotificationChannel(RadarService.CANAL_CHOLLOS)?.importance == NotificationManager.IMPORTANCE_NONE

    private fun gestionarNotificaciones() {
        val notificaciones = getSystemService(NotificationManager::class.java)
        val canalBloqueado = notificaciones.areNotificationsEnabled() && avisosSilenciados(notificaciones)
        startActivity(Intent(
            if (canalBloqueado) Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS else Settings.ACTION_APP_NOTIFICATION_SETTINGS
        ).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            if (canalBloqueado) putExtra(Settings.EXTRA_CHANNEL_ID, RadarService.CANAL_CHOLLOS)
        })
    }

    private fun forma(color: Int, radio: Int, trazo: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radio).toFloat()
        trazo?.let { setStroke(dp(1), it) }
    }

    private fun toque(color: Int, radio: Int, trazo: Int? = null) =
        RippleDrawable(ColorStateList.valueOf(getColor(R.color.snipr_ripple)), forma(color, radio, trazo), null)

    private fun columna(padding: Int = 0) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
    }

    private fun LinearLayout.agregar(view: View, margen: Int = 0) {
        addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(margen) })
    }

    private fun tarjeta() = Ui.tarjeta(this)

    private fun texto(valor: String, tam: Int, color: Int = claro, negrita: Boolean = false) =
        TextView(this).apply {
            text = valor
            textSize = tam.toFloat()
            setTextColor(color)
            if (negrita) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

    private fun titulo(valor: String) = Ui.titulo(this, valor).apply {
        if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }

    private fun campo(campoId: Int, valor: String, ejemplo: String, tipo: Int) =
        Ui.campo(this, ejemplo, tipo).apply {
            id = campoId
            textSize = 16f
            setHintTextColor(secundario)
            setPaddingRelative(dp(12), dp(8), dp(12), dp(8))
            setText(valor)
        }

    private fun campoConEtiqueta(nombre: String, control: View) = columna().apply {
        agregar(texto(nombre, 13, secundario, true).apply { labelFor = control.id })
        agregar(control, 5)
    }

    private fun parejaDeCampos(primero: View, segundo: View, pesoPrimero: Float = 1f): LinearLayout {
        val configuracion = resources.configuration
        if (configuracion.screenWidthDp < 360 || configuracion.fontScale >= 1.3f) {
            return columna().apply {
                agregar(primero)
                agregar(segundo, 12)
            }
        }
        return LinearLayout(this).apply {
            isBaselineAligned = false
            addView(primero, LinearLayout.LayoutParams(0, -2, pesoPrimero).apply { marginEnd = dp(10) })
            addView(segundo, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }

    private fun accion() = Button(this).apply {
        isAllCaps = false
        stateListAnimator = null
        minHeight = dp(50)
        setPadding(dp(14), dp(10), dp(14), dp(10))
        textSize = 15f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun formatoPrecio(valor: Double) =
        valor.toFloat().toString().toBigDecimalOrNull()?.stripTrailingZeros()?.toPlainString().orEmpty()

    private fun precioIntroducido(campo: EditText) = campo.text.toString()
        .replace(',', '.')
        .toFloatOrNull()
        ?.takeIf { it.isFinite() && it >= 0f }
        ?.toDouble()

    override fun onResume() {
        super.onResume()
        pintarAjustes()
        ui.post(refresco)
    }

    private fun pintarAjustes() {
        val sinOptimizacion = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        val notificaciones = getSystemService(NotificationManager::class.java)
        val habilitadas = notificaciones.areNotificationsEnabled()
        val silenciadas = avisosSilenciados(notificaciones)
        val descripcionNotificaciones = when {
            !habilitadas -> "Desactivadas · Toca para gestionar el permiso."
            silenciadas -> "Canal de chollos desactivado · Toca para gestionarlo."
            else -> "Activadas · Toca para gestionar los avisos."
        }
        opcionesAjustes.removeAllViews()
        opcionesAjustes.agregar(Ui.filaAjuste(
            this, "Notificaciones", descripcionNotificaciones, habilitadas && !silenciadas
        ) { gestionarNotificaciones() })
        val accionBateria = if (sinOptimizacion) null else ::pedirSinOptimizacionBateria
        val descripcionBateria = if (sinOptimizacion) "El radar funciona sin restricciones de batería."
            else "Optimización activa · Toca para permitir la actividad."
        opcionesAjustes.agregar(Ui.filaAjuste(
            this, "Actividad en segundo plano", descripcionBateria, sinOptimizacion, accionBateria
        ), 10)
    }

    override fun onPause() { super.onPause(); ui.removeCallbacks(refresco) }

    private fun alternar() {
        if (almacen.activo) {
            RadarService.detener(this)
            almacen.activo = false
            pintar()
            return
        }
        val prod = producto.text.toString().trim()
        val r = radio.text.toString().toIntOrNull()
        val pMin = precioIntroducido(min)
        val pMax = precioIntroducido(max)
        val error = when {
            prod.isEmpty() -> producto to "Introduce el producto que buscas"
            r == null || r <= 0 -> radio to "Introduce un radio mayor que cero"
            pMin == null -> min to "Introduce un precio mínimo válido"
            pMax == null -> max to "Introduce un precio máximo válido"
            pMax <= pMin -> max to "El máximo debe ser mayor que el mínimo"
            else -> null
        }
        if (error != null) {
            error.first.requestFocus()
            error.first.error = error.second
            getSystemService(InputMethodManager::class.java).showSoftInput(error.first, InputMethodManager.SHOW_IMPLICIT)
            return
        }
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(boton.windowToken, 0)
        currentFocus?.clearFocus()
        almacen.busqueda = Busqueda(prod, CIUDADES[ciudad.selectedItemPosition], requireNotNull(r), requireNotNull(pMin), requireNotNull(pMax))
        almacen.estado = "Arrancando… la primera revisión solo aprende precios"
        RadarService.iniciar(this)
        almacen.activo = true
        pintar()
    }

    private fun pintar() {
        val activo = almacen.activo
        if (activo != estadoActivo) {
            estadoActivo = activo
            radar.activo = activo
            indicador.text = if (activo) "Radar activo" else "Radar detenido"
            indicador.setTextColor(if (activo) acentoLegible else secundario)
            indicador.background = forma(if (activo) getColor(R.color.snipr_acento_suave) else elevado, 20)
            boton.text = if (activo) "Detener radar" else "Iniciar radar"
            boton.setTextColor(if (activo) acentoLegible else sobreAcento)
            boton.setBackgroundResource(if (activo) R.drawable.bg_boton_secundario else R.drawable.bg_boton_primario)
            listOf(producto, ciudad, radio, min, max).forEach {
                it.isEnabled = !activo
                it.alpha = if (activo) .65f else 1f
            }
        }
        val detalle = if (activo) almacen.estado else "Configura tu búsqueda para empezar a recibir avisos."
        if (estado.text.toString() != detalle) estado.text = detalle

        pintarAvisos()
    }

    private fun pintarAvisos() {
        val guardados = almacen.chollos()
        val contenido = guardados.toString()
        if (contenido == avisosMostrados) return
        avisosMostrados = contenido
        val avisos = (0 until guardados.length()).mapNotNull { guardados.optJSONObject(it) }
            .filter { it.optString("texto").isNotBlank() }
        lista.removeAllViews()
        resumenAvisos.visibility = if (avisos.isEmpty()) View.GONE else View.VISIBLE
        resumenAvisos.text = if (avisos.size == 1) "1 aviso reciente" else "${avisos.size} avisos recientes"

        if (avisos.isEmpty()) {
            lista.agregar(Ui.estadoVacio(
                this,
                "Aún no hay avisos",
                "Cuando el radar detecte un chollo o una bajada de precio, aparecerá aquí."
            ).apply {
                agregar(accionSecundaria("Ir al radar") { mostrarPestana(0) }, 16)
            })
            return
        }

        val formatoDia = android.text.format.DateFormat.getMediumDateFormat(this)
        val formatoHora = android.text.format.DateFormat.getTimeFormat(this)
        avisos.forEachIndexed { indice, aviso ->
            val mensaje = aviso.optString("texto")
            val importe = mensaje.substringBefore('\n').trim()
            val detalle = mensaje.substringAfter('\n', "").trim()
            val enlace = aviso.optString("url")
            val precio = importeAviso.find(importe)?.value
            val ahorro = descuentoAviso.find(importe)?.groupValues?.get(1)?.toIntOrNull()
            val categoria = when {
                importe.startsWith("📉") || "Bajada" in importe -> "Bajada de precio"
                importe.startsWith("🔥") || ahorro != null -> "Chollo detectado"
                importe.startsWith("👀") || "bajo tu máximo" in importe -> "Bajo tu máximo"
                else -> null
            }
            val formateado = AvisoCardFormatter.parsear(mensaje)
            val tituloAnuncio = aviso.optString("titulo").trim().ifBlank { formateado.titulo }
            val descripcion = aviso.optString("desc").trim()
            val imagenUrl = aviso.optString("img").trim()
            val precioMostrado = formateado.precio ?: precio
            val ahorroMostrado = aviso.optInt("ahorro", 0).takeIf { it > 0 } ?: formateado.ahorroPct ?: ahorro
            val categoriaMostrada = formateado.categoria ?: categoria
            val referenciaMostrada = formateado.referencia

            val fecha = aviso.optLong("t")
            val fechaTexto = if (fecha > 0) {
                val instante = Date(fecha)
                val relativa = AvisoCardFormatter.tiempoRelativo(fecha)
                val exacta = "${formatoDia.format(instante)} · ${formatoHora.format(instante)}"
                if (relativa != null) "$relativa · $exacta" else exacta
            } else null

            val detalleAviso = DetalleAviso(
                titulo = tituloAnuncio.ifBlank { importe },
                descripcion = descripcion,
                precio = precioMostrado,
                referencia = referenciaMostrada,
                ahorroPct = ahorroMostrado,
                categoria = categoriaMostrada,
                fechaTexto = fechaTexto,
                imagenUrl = imagenUrl,
                url = enlace,
            )

            val tarjetaAviso = if (precioMostrado != null && tituloAnuncio.isNotBlank()) {
                Ui.tarjetaChollo(this, tituloAnuncio, precioMostrado, referenciaMostrada, ahorroMostrado, categoriaMostrada) {
                    DetalleAvisoDialog.mostrar(this, detalleAviso) { abrirAnuncio(it) }
                }
            } else {
                tarjeta().apply {
                    if (importe.isNotBlank() && detalle.isNotBlank()) agregar(texto(importe, 14, acentoLegible, true))
                    agregar(Ui.titulo(this@MainActivity, tituloAnuncio.ifBlank { importe }), 4)
                    setOnClickListener { DetalleAvisoDialog.mostrar(this@MainActivity, detalleAviso) { abrirAnuncio(it) } }
                }
            }

            if (imagenUrl.isNotBlank()) {
                val foto = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = forma(elevado, 14)
                    clipToOutline = true
                    contentDescription = "Foto de ${tituloAnuncio.ifBlank { "la oferta" }}"
                }
                tarjetaAviso.addView(
                    foto,
                    0,
                    LinearLayout.LayoutParams(-1, dp(156)).apply { bottomMargin = dp(12) },
                )
                ImagenLoader.cargar(foto, imagenUrl) { foto.visibility = View.GONE }
            }

            tarjetaAviso.apply {
                if (!fechaTexto.isNullOrBlank()) {
                    agregar(texto(fechaTexto, 13, secundario), 8)
                }
                agregar(accionSecundaria("Ver detalles") {
                    DetalleAvisoDialog.mostrar(this@MainActivity, detalleAviso) { abrirAnuncio(it) }
                }.apply {
                    contentDescription = "Ver detalles de ${tituloAnuncio.ifBlank { importe }}"
                }, 12)
            }
            lista.agregar(tarjetaAviso, if (indice == 0) 0 else 10)
            if (pestanaActual == 1 && indice < 5) Ui.animarEntrada(tarjetaAviso, indice)
        }
    }

    private fun abrirAnuncio(enlace: String) {
        val uri = Uri.parse(enlace)
        if ((uri.scheme == "https" || uri.scheme == "http") && !uri.host.isNullOrBlank()) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, uri))
                return
            } catch (_: ActivityNotFoundException) {
                // Android puede no tener ninguna aplicación que abra este enlace.
            } catch (_: SecurityException) {
                // El acceso al destino puede estar restringido por el dispositivo.
            }
        }
        Toast.makeText(this, "No se pudo abrir el anuncio", Toast.LENGTH_SHORT).show()
    }

    private fun pedirSinOptimizacionBateria() {
        val pm = getSystemService(PowerManager::class.java)
        if (pm.isIgnoringBatteryOptimizations(packageName)) {
            Toast.makeText(this, "Ya está desactivada la optimización de batería", Toast.LENGTH_SHORT).show(); return
        }
        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
    }
}
