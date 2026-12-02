package com.radarchollos

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import com.radarchollos.ui.AvisoCardFormatter
import com.radarchollos.ui.DetalleAviso
import com.radarchollos.ui.DetalleAvisoDialog
import com.radarchollos.ui.ImagenLoader
import com.radarchollos.ui.PlantillasBusquedaView
import com.radarchollos.ui.PlantillaBusqueda
import com.radarchollos.ui.ComparadorAvisosDialog
import com.radarchollos.ui.OfertaComparable
import com.radarchollos.ui.ValoresComparacion
import com.radarchollos.ui.formatearPrecioGrafico
import com.radarchollos.ui.resumirAvisos
import com.radarchollos.ui.RadarVisual
import com.radarchollos.ui.TarjetaMercadoView
import com.radarchollos.ui.TarjetaSaludView
import com.radarchollos.ui.TarjetaSaludFormatter
import com.radarchollos.ui.GestorRadaresView
import com.radarchollos.domain.MultiBusqueda
import com.radarchollos.domain.RadarConfig
import com.radarchollos.ui.DialogoFiltrosAvanzados
import com.radarchollos.ui.BarraFiltrosAvisos
import com.radarchollos.ui.AvisoParaFiltrar
import com.radarchollos.ui.FiltroTipoAviso
import com.radarchollos.ui.OrdenAviso
import com.radarchollos.ui.filtrarAvisos
import com.radarchollos.domain.MotorChollos
import com.radarchollos.domain.Veredicto.Descartado
import com.radarchollos.network.WallapopClient
import org.json.JSONObject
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
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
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
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Date

class MainActivity : Activity() {

    private lateinit var almacen: Almacen
    private lateinit var producto: EditText
    private lateinit var nombreRadar: EditText
    private lateinit var gestor: GestorRadaresView
    private lateinit var guardarRadar: Button
    private var seleccionado: String? = MultiBusqueda.ID_PRINCIPAL
    private var estadoGestor: Pair<List<RadarConfig>, String?>? = null
    private lateinit var ciudad: Spinner
    private lateinit var radio: EditText
    private lateinit var min: EditText
    private lateinit var max: EditText
    private lateinit var boton: Button
    private lateinit var botonProbar: Button
    private lateinit var filtrosAvanzados: Button
    private lateinit var mercado: TarjetaMercadoView
    private lateinit var barraAvisos: BarraFiltrosAvisos
    private var ultimoMercado: ResumenMercado? = null
    private var ultimaSeleccion: BarraFiltrosAvisos.Estado? = null
    private var ultimosFavoritos: Set<String>? = null
    private lateinit var estado: TextView
    private lateinit var lista: LinearLayout
    private lateinit var resumenAvisos: TextView
    private lateinit var botonComparar: Button
    private lateinit var botonVistaAvisos: Button
    private var vistaCompacta = false
    private var avisosVisibles: List<JSONObject> = emptyList()
    private var exclusionesPlantilla: List<String> = emptyList()
    private lateinit var indicador: TextView
    private lateinit var tabs: List<Button>
    private lateinit var pantallas: List<ScrollView>
    private lateinit var opcionesAjustes: LinearLayout
    private lateinit var saludRadar: TarjetaSaludView
    private lateinit var pausaRadar: Button
    private lateinit var estadoPausa: TextView
    private lateinit var permisosAvisos: LinearLayout
    private var pestanaActual = 0
    private lateinit var radar: RadarVisual
    private var avisosMostrados: String? = null
    private var estadoActivo: Boolean? = null
    private val fondo get() = getColor(R.color.snipr_fondo)
    private val panel get() = getColor(R.color.snipr_superficie)
    private val elevado get() = getColor(R.color.snipr_superficie_alta)
    private val borde get() = getColor(R.color.snipr_borde)
    private val claro get() = getColor(R.color.snipr_texto)
    private val secundario get() = getColor(R.color.snipr_texto_secundario)
    private val acento get() = getColor(R.color.snipr_acento)
    private val sobreAcento get() = getColor(R.color.snipr_sobre_acento)
    private val acentoLegible get() = if (resources.getBoolean(R.bool.snipr_barras_claras)) 0xff326000.toInt() else acento
    private val ui = Handler(Looper.getMainLooper())
    private val refresco = object : Runnable {
        override fun run() { pintar(); ui.postDelayed(this, 3000) }
    }

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        almacen = Almacen(this)
        val radares = almacen.radares()
        seleccionado = if (savedInstanceState?.getBoolean("nuevoRadar") == true) null else
            (savedInstanceState?.getString("radarSeleccionado") ?: MultiBusqueda.ID_PRINCIPAL)
                .takeIf { id -> radares.any { it.id == id } } ?: radares.firstOrNull()?.id
        val radarInicial = radares.firstOrNull { it.id == seleccionado }
        val b = radarInicial?.busqueda ?: almacen.busqueda
        vistaCompacta = savedInstanceState?.getBoolean("vistaCompacta") ?: false
        exclusionesPlantilla = savedInstanceState?.getStringArrayList("exclusionesPlantilla").orEmpty()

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
        // Alto fijo: un View vacío con WRAP_CONTENT ocuparía todo el espacio y dejaría las páginas a 0 px.
        estructura.addView(View(this).apply { setBackgroundColor(borde) },
            LinearLayout.LayoutParams(-1, dp(1).coerceAtLeast(1)))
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
                contentDescription = nombre
                setOnClickListener { vista ->
                    if (pestanaActual != indice) vista.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    mostrarPestana(indice)
                }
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
        filtros.agregar(PlantillasBusquedaView(this).apply { alElegir = ::aplicarPlantilla }, 8)
        nombreRadar = Ui.campo(this, "Nombre del radar").apply {
            id = View.generateViewId()
            setText(savedInstanceState?.getString("nombreRadar") ?: radarInicial?.nombre.orEmpty())
        }
        filtros.agregar(campoConEtiqueta("Nombre del radar", nombreRadar), 14)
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
        guardarRadar = accionSecundaria("Guardar búsqueda") { guardarBusqueda() }
        filtros.agregar(guardarRadar, 16)
        filtros.agregar(boton, 8)
        filtrosAvanzados = accionSecundaria("Filtros avanzados") {
            DialogoFiltrosAvanzados.mostrar(this, almacen) { pintar() }
        }
        filtros.agregar(filtrosAvanzados, 8)
        botonProbar = accionSecundaria("Probar búsqueda ahora") { probarBusqueda() }
        filtros.agregar(botonProbar, 8)
        col.agregar(filtros, 14)
        mercado = TarjetaMercadoView(this)
        col.agregar(mercado, 14)
        gestor = GestorRadaresView(this).apply {
            alSeleccionar = { seleccionarRadar(it, desplazar = true) }
            alCrear = { seleccionarRadar(null, desplazar = true) }
            alAlternar = { radar, activo ->
                almacen.alternarRadar(radar.id, activo)
                pintar()
            }
            alEliminar = { radar -> confirmarEliminarRadar(radar) }
        }
        col.agregar(gestor, 16)

        avisos.agregar(titulo("Avisos"))
        barraAvisos = BarraFiltrosAvisos(this).apply {
            actualizar(BarraFiltrosAvisos.Estado(
                FiltroTipoAviso.entries[savedInstanceState?.getInt("filtroAvisos") ?: 0],
                OrdenAviso.entries[savedInstanceState?.getInt("ordenAvisos") ?: 0],
                savedInstanceState?.getString("consultaAvisos").orEmpty(),
            ))
            alCambiar = { pintarAvisos() }
        }
        avisos.agregar(barraAvisos, 10)
        resumenAvisos = texto("", 14, secundario).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
        }
        avisos.agregar(resumenAvisos, 4)
        botonVistaAvisos = accionSecundaria("") {
            vistaCompacta = !vistaCompacta
            avisosMostrados = null
            pintarAvisos()
        }
        botonComparar = accionSecundaria("Comparar") { elegirComparacion() }
        avisos.agregar(parejaDeCampos(botonVistaAvisos, botonComparar), 8)
        lista = columna()
        avisos.agregar(lista, 14)

        ajustes.agregar(titulo("Ajustes"))
        opcionesAjustes = columna()
        ajustes.agregar(opcionesAjustes, 14)

        mostrarPestana(savedInstanceState?.getInt("pestana") ?: 0)
        col.requestFocus()
        pintar()
        if (savedInstanceState == null) abrirAvisoDeNotificacion(intent)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("pestana", pestanaActual)
        outState.putString("radarSeleccionado", seleccionado)
        outState.putBoolean("nuevoRadar", seleccionado == null)
        outState.putString("nombreRadar", nombreRadar.text.toString())
        outState.putBoolean("vistaCompacta", vistaCompacta)
        outState.putStringArrayList("exclusionesPlantilla", ArrayList(exclusionesPlantilla))
        outState.putInt("filtroAvisos", barraAvisos.estado.tipo.ordinal)
        outState.putInt("ordenAvisos", barraAvisos.estado.orden.ordinal)
        outState.putString("consultaAvisos", barraAvisos.estado.consulta)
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

    private fun canalAvisos() = RadarService.canalPara(almacen.notifSonido, almacen.notifVibracion)

    private fun avisosSilenciados(notificaciones: NotificationManager) =
        notificaciones.getNotificationChannel(canalAvisos())?.importance == NotificationManager.IMPORTANCE_NONE

    private fun gestionarNotificaciones() {
        val notificaciones = getSystemService(NotificationManager::class.java)
        val canalBloqueado = notificaciones.areNotificationsEnabled() && avisosSilenciados(notificaciones)
        startActivity(Intent(
            if (canalBloqueado) Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS else Settings.ACTION_APP_NOTIFICATION_SETTINGS
        ).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            if (canalBloqueado) putExtra(Settings.EXTRA_CHANNEL_ID, canalAvisos())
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
        opcionesAjustes.removeAllViews()
        permisosAvisos = columna()
        saludRadar = TarjetaSaludView(this)
        opcionesAjustes.agregar(saludRadar)
        opcionesAjustes.agregar(tarjeta().apply {
            agregar(titulo("Preferencias de alertas"))
            agregar(preferencia("Sonido", almacen.notifSonido) { almacen.notifSonido = it }, 8)
            agregar(preferencia("Vibración", almacen.notifVibracion) { almacen.notifVibracion = it })
            agregar(preferencia("Solo chollos confirmados", almacen.soloChollosConfirmados) {
                almacen.soloChollosConfirmados = it
            })
            estadoPausa = Ui.cuerpo(this@MainActivity, "").apply {
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
            agregar(estadoPausa, 8)
            pausaRadar = accionSecundaria(getString(R.string.alertas_pausa)) { alternarPausa() }
            agregar(pausaRadar, 6)
        }, 12)
        opcionesAjustes.agregar(permisosAvisos, 12)
        actualizarEstadoPermiso()
        val accionBateria = if (sinOptimizacion) null else ::pedirSinOptimizacionBateria
        val descripcionBateria = if (sinOptimizacion) "El radar funciona sin restricciones de batería."
            else "Optimización activa · Toca para permitir la actividad."
        opcionesAjustes.agregar(Ui.filaAjuste(
            this, "Actividad en segundo plano", descripcionBateria, sinOptimizacion, accionBateria
        ), 10)
        opcionesAjustes.agregar(tarjeta().apply {
            agregar(titulo("Copia de seguridad"))
            agregar(accionSecundaria("Exportar backup JSON") { exportarBackup() }, 8)
            agregar(accionSecundaria("Importar backup JSON") { importarBackup() }, 8)
        }, 12)
        pintarSalud()
    }

    private fun preferencia(nombre: String, marcada: Boolean, guardar: (Boolean) -> Unit) =
        Switch(this).apply {
            text = nombre
            minHeight = dp(48)
            isChecked = marcada
            setTextColor(claro)
            setOnCheckedChangeListener { vista, valor ->
                vista.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                guardar(valor)
                actualizarEstadoPermiso()
            }
        }

    private fun actualizarEstadoPermiso() {
        val notificaciones = getSystemService(NotificationManager::class.java)
        val habilitadas = notificaciones.areNotificationsEnabled()
        val silenciadas = avisosSilenciados(notificaciones)
        val descripcion = when {
            !habilitadas -> "Desactivadas · Toca para gestionar el permiso."
            silenciadas -> "Canal de chollos desactivado · Toca para gestionarlo."
            else -> "Activadas · Toca para gestionar los avisos."
        }
        permisosAvisos.removeAllViews()
        permisosAvisos.agregar(Ui.filaAjuste(this, "Notificaciones", descripcion, habilitadas && !silenciadas) {
            gestionarNotificaciones()
        })
    }

    private fun alternarPausa() {
        val ahora = System.currentTimeMillis()
        val pausado = almacen.pausaHastaMs > ahora
        if (!almacen.activo && !pausado) return
        almacen.pausaHastaMs = if (pausado) 0L else ahora + RadarService.PAUSA_MANUAL_MS
        if (almacen.activo) RadarService.iniciar(this)
        pintar()
    }

    private fun pintarSalud() {
        if (!::saludRadar.isInitialized) return
        val ahora = System.currentTimeMillis()
        saludRadar.actualizar(almacen.salud, ahora)
        val pausa = TarjetaSaludFormatter.pausa(almacen.pausaHastaMs, ahora)
        val texto = pausa ?: getString(R.string.alertas_sin_pausa)
        if (estadoPausa.text.toString() != texto) estadoPausa.text = texto
        val accion = getString(if (pausa != null) R.string.alertas_reanudar else R.string.alertas_pausa)
        if (pausaRadar.text.toString() != accion) pausaRadar.text = accion
        pausaRadar.isEnabled = pausa != null || almacen.activo
    }

    private fun seleccionarRadar(config: RadarConfig?, desplazar: Boolean = false) {
        seleccionado = config?.id
        exclusionesPlantilla = emptyList()
        nombreRadar.setText(config?.nombre.orEmpty())
        if (config != null) {
            val b = config.busqueda
            producto.setText(b.producto)
            ciudad.setSelection(CIUDADES.indexOf(b.ciudad).coerceAtLeast(0))
            radio.setText(String.format(java.util.Locale.ROOT, "%d", b.radioKm))
            min.setText(formatoPrecio(b.precioMin))
            max.setText(formatoPrecio(b.precioMax))
        }
        filtrosAvanzados.isEnabled = seleccionado == MultiBusqueda.ID_PRINCIPAL
        pintar()
        if (desplazar) {
            pantallas[0].smoothScrollTo(0, 0)
            nombreRadar.requestFocus()
        }
    }

    private fun aplicarPlantilla(plantilla: PlantillaBusqueda) {
        if (nombreRadar.text.isNullOrBlank()) nombreRadar.setText(plantilla.nombre)
        producto.setText(plantilla.producto)
        min.setText(String.format(java.util.Locale.ROOT, "%d", plantilla.minimo))
        max.setText(String.format(java.util.Locale.ROOT, "%d", plantilla.maximo))
        exclusionesPlantilla = plantilla.exclusiones
        Toast.makeText(this, "Plantilla aplicada. Revisa el rango y guarda la búsqueda.", Toast.LENGTH_SHORT).show()
    }

    private fun filtrosConPlantilla(config: ConfigFiltros): ConfigFiltros = config.copy(
        palabrasExcluidas = (config.palabrasExcluidas + exclusionesPlantilla).distinct(),
    )

    private fun guardarBusqueda(mostrarConfirmacion: Boolean = true): Boolean {
        val busqueda = leerBusqueda() ?: return false
        val nombre = nombreRadar.text.toString().trim()
        if (nombre.isEmpty()) {
            nombreRadar.error = "Escribe un nombre para el radar"
            nombreRadar.requestFocus()
            return false
        }
        val actual = almacen.radares().firstOrNull { it.id == seleccionado }
        val filtros = filtrosConPlantilla(actual?.filtros ?: ConfigFiltros())
        val nuevo = actual?.copy(nombre = nombre, busqueda = busqueda, filtros = filtros)
            ?: RadarConfig(MultiBusqueda.nuevoId(), nombre, busqueda, filtros)
        val error = almacen.guardarRadar(nuevo)
        if (error != null) {
            Toast.makeText(this, error, Toast.LENGTH_LONG).show()
            return false
        }
        seleccionado = nuevo.id
        exclusionesPlantilla = emptyList()
        if (mostrarConfirmacion) Toast.makeText(this, "Búsqueda guardada", Toast.LENGTH_SHORT).show()
        pintar()
        return true
    }

    private fun confirmarEliminarRadar(radar: RadarConfig) {
        AlertDialog.Builder(this).setTitle("¿Eliminar radar?")
            .setMessage("Se eliminará «${radar.nombre}» y su historial de precios.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Eliminar") { _, _ ->
                if (almacen.radares().size > 1) {
                    almacen.eliminarRadar(radar.id)
                    if (seleccionado == radar.id) seleccionarRadar(almacen.radares().firstOrNull())
                    else pintar()
                }
            }.show()
    }

    private fun exportarBackup() {
        AlertDialog.Builder(this).setTitle("Exportar backup JSON")
            .setItems(arrayOf("Copiar JSON", "Compartir JSON")) { _, opcion ->
                val json = almacen.exportarBackupJson()
                if (opcion == 0) {
                    getSystemService(ClipboardManager::class.java).setPrimaryClip(
                        ClipData.newPlainText("Copia de Snipr", json)
                    )
                    if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, "Copia guardada en el portapapeles", Toast.LENGTH_SHORT).show()
                } else {
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_TEXT, json)
                    }, "Compartir copia de Snipr"))
                }
            }.show()
    }

    private fun importarBackup() {
        val entrada = Ui.campo(this, "Pega el JSON de Snipr", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE).apply {
            minLines = 4
            maxLines = 10
            gravity = Gravity.TOP or Gravity.START
        }
        val dialogo = AlertDialog.Builder(this).setTitle("Importar backup JSON")
            .setMessage("La copia sustituirá tus radares, favoritos y avisos actuales.")
            .setView(columna(16).apply { agregar(entrada) })
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Importar", null).create()
        dialogo.setOnShowListener {
            dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (!almacen.importarBackupJson(entrada.text.toString().trim())) {
                    entrada.error = "Copia de Snipr inválida o incompatible"
                    entrada.requestFocus()
                    return@setOnClickListener
                }
                dialogo.dismiss()
                val radares = almacen.radares()
                seleccionarRadar(radares.firstOrNull { it.id == seleccionado } ?: radares.firstOrNull())
                Toast.makeText(this, "Copia restaurada", Toast.LENGTH_SHORT).show()
            }
        }
        dialogo.show()
    }

    override fun onPause() { super.onPause(); ui.removeCallbacks(refresco) }

    private fun alternar() {
        if (almacen.activo) {
            RadarService.detener(this)
            almacen.activo = false
            pintar()
            return
        }
        if (seleccionado == null || almacen.radares().firstOrNull { it.id == seleccionado }?.activa == true) {
            if (!guardarBusqueda(mostrarConfirmacion = false)) return
        }
        if (almacen.radares().none { it.activa }) {
            Toast.makeText(this, "Activa al menos un radar en Mis radares", Toast.LENGTH_SHORT).show()
            return
        }
        almacen.estado = "Arrancando… la primera revisión solo aprende precios"
        RadarService.iniciar(this)
        almacen.activo = true
        pintar()
    }

    private fun leerBusqueda(): Busqueda? {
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
            return null
        }
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(boton.windowToken, 0)
        currentFocus?.clearFocus()
        return Busqueda(prod, CIUDADES[ciudad.selectedItemPosition], requireNotNull(r), requireNotNull(pMin), requireNotNull(pMax))
    }

    private fun probarBusqueda() {
        val busqueda = leerBusqueda() ?: return
        val filtros = filtrosConPlantilla(
            almacen.radares().firstOrNull { it.id == seleccionado }?.filtros ?: ConfigFiltros()
        )
        botonProbar.isEnabled = false
        botonProbar.setText(R.string.busqueda_probando)
        Thread({
            val resultado = runCatching {
                val encontrados = WallapopClient.buscar(busqueda)
                val aceptados = encontrados.filter {
                    MotorChollos.evaluar(busqueda, it, emptyList(), filtros) !is Descartado
                }
                val precios = MotorChollos.preciosValidos(aceptados.map { it.precio }, busqueda)
                val mediana = precios.takeIf { it.isNotEmpty() }?.let(MotorChollos::mediana)
                val mejores = aceptados.filter { it.precio <= busqueda.precioMax }.sortedBy { it.precio }.take(3)
                Triple(encontrados.size, encontrados.size - aceptados.size, mediana to mejores)
            }
            ui.post {
                if (isFinishing || isDestroyed) return@post
                botonProbar.setText(R.string.busqueda_probar)
                botonProbar.isEnabled = true
                resultado.fold(
                    onSuccess = { (total, descartados, datos) ->
                        mostrarPrueba(total, descartados, datos.first, datos.second)
                    },
                    onFailure = {
                        AlertDialog.Builder(this).setTitle("No se pudo completar la búsqueda")
                            .setMessage("Comprueba tu conexión o vuelve a intentarlo más tarde.")
                            .setPositiveButton("Cerrar", null).show()
                    },
                )
            }
        }, "snipr-prueba").start()
    }

    private fun mostrarPrueba(total: Int, descartados: Int, mediana: Double?, ofertas: List<Anuncio>) {
        val contenido = columna(16)
        contenido.agregar(Ui.cuerpo(this, "Encontrados: $total · Descartados: $descartados"))
        contenido.agregar(Ui.cuerpo(this, "Mediana estimada: ${mediana?.let { "${formatoPrecio(it)} €" } ?: "sin muestras"}"), 8)
        if (ofertas.isEmpty()) contenido.agregar(Ui.cuerpo(this, "Sin ofertas dentro de tu presupuesto."), 12)
        ofertas.forEach { oferta ->
            val card = Ui.tarjetaChollo(this, oferta.titulo, "${formatoPrecio(oferta.precio)} €", null, null, null) {
                abrirAnuncio(oferta.url)
            }
            agregarFoto(card, oferta.imagenes.firstOrNull() ?: oferta.imagenUrl, oferta.titulo)
            contenido.agregar(card, 10)
        }
        AlertDialog.Builder(this).setTitle("Resultado de la búsqueda")
            .setView(ScrollView(this).apply { addView(contenido) })
            .setPositiveButton("Cerrar", null).show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        abrirAvisoDeNotificacion(intent)
    }

    private fun abrirAvisoDeNotificacion(intent: Intent) {
        val url = intent.getStringExtra(RadarService.EXTRA_URL_AVISO)?.takeIf { it.isNotBlank() } ?: return
        intent.removeExtra(RadarService.EXTRA_URL_AVISO)
        mostrarPestana(1)
        val guardados = almacen.chollos()
        val aviso = (0 until guardados.length()).asSequence().mapNotNull(guardados::optJSONObject)
            .firstOrNull { it.optString("url") == url }
        if (aviso != null) abrirDetalle(aviso)
        else Toast.makeText(this, "Este aviso ya no está en el historial", Toast.LENGTH_SHORT).show()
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

        }
        val detalle = if (activo) almacen.estado else "Configura tu búsqueda para empezar a recibir avisos."
        if (estado.text.toString() != detalle) estado.text = detalle

        val radares = almacen.radares()
        val estado = radares to seleccionado
        if (estado != estadoGestor) {
            estadoGestor = estado
            gestor.actualizar(radares, seleccionado)
        }
        guardarRadar.text = if (seleccionado == null) "Crear radar" else "Guardar búsqueda"
        filtrosAvanzados.isEnabled = seleccionado == MultiBusqueda.ID_PRINCIPAL
        val resumen = seleccionado?.let(almacen::resumenMercado)
        mercado.visibility = if (resumen == null) View.GONE else View.VISIBLE
        if (resumen != null && resumen != ultimoMercado) {
            ultimoMercado = resumen
            mercado.actualizar(resumen.muestras, resumen.minimo, resumen.maximo, resumen.mediana,
                resumen.umbralChollo, resumen.progresoCalibracionPct)
        }
        val filtroActivo = almacen.filtros != ConfigFiltros()
        val etiqueta = when {
            seleccionado != MultiBusqueda.ID_PRINCIPAL -> "Filtros avanzados · Radar principal"
            filtroActivo -> "Filtros avanzados · Activos"
            else -> "Filtros avanzados"
        }
        if (filtrosAvanzados.text.toString() != etiqueta) {
            filtrosAvanzados.text = if (!etiqueta.endsWith("Activos")) etiqueta else SpannableString(etiqueta).apply {
                val inicio = etiqueta.indexOf("Activos")
                setSpan(BackgroundColorSpan(getColor(R.color.snipr_acento_suave)), inicio, length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(ForegroundColorSpan(acentoLegible), inicio, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        if (pestanaActual == 2) pintarSalud()
        pintarAvisos()
    }

    private fun pintarAvisos() {
        val guardados = almacen.chollos()
        val contenido = guardados.toString()
        val seleccion = barraAvisos.estado
        val favoritos = almacen.favoritos()
        if (contenido == avisosMostrados && seleccion == ultimaSeleccion && favoritos == ultimosFavoritos) return
        avisosMostrados = contenido
        ultimaSeleccion = seleccion
        ultimosFavoritos = favoritos
        val entradas = (0 until guardados.length()).mapNotNull(guardados::optJSONObject)
        val avisos = filtrarAvisos(entradas.map { aviso ->
            val ficha = AvisoCardFormatter.parsear(aviso.optString("texto"))
            val tipo = when (ficha.categoria) {
                "Bajada de precio" -> FiltroTipoAviso.BAJADAS
                "Chollo detectado" -> FiltroTipoAviso.CHOLLOS
                "Bajo tu máximo" -> FiltroTipoAviso.BAJO_MAXIMO
                else -> FiltroTipoAviso.TODOS
            }
            AvisoParaFiltrar(aviso, tipo, aviso.optString("url") in favoritos,
                "${aviso.optString("texto")} ${aviso.optString("titulo")} ${aviso.optString("desc")}",
                aviso.optLong("t"), precioAviso(aviso, ficha.precio),
                aviso.optInt("ahorro").takeIf { it > 0 } ?: ficha.ahorroPct)
        }, seleccion)
        avisosVisibles = avisos
        lista.removeAllViews()
        val resumen = resumirAvisos(avisos.map(::valoresAviso))
        val descuento = resumen.ahorroMedio?.let {
            getString(R.string.avisos_ahorro_valor, java.text.NumberFormat.getNumberInstance().apply {
                maximumFractionDigits = 1
            }.format(it))
        } ?: getString(R.string.avisos_dato_ausente)
        resumenAvisos.text = getString(
            R.string.avisos_resumen, resumen.cantidad, descuento,
            resumen.mejorPrecio?.let { formatearPrecioGrafico(it) } ?: getString(R.string.avisos_dato_ausente),
        )
        botonComparar.isEnabled = avisos.size >= 2
        botonVistaAvisos.setText(if (vistaCompacta) R.string.avisos_vista_tarjetas else R.string.avisos_vista_compacta)
        botonVistaAvisos.isSelected = vistaCompacta
        botonVistaAvisos.contentDescription = getString(
            if (vistaCompacta) R.string.avisos_mostrar_tarjetas else R.string.avisos_mostrar_compacta
        )
        if (avisos.isEmpty()) {
            lista.agregar(Ui.estadoVacio(
                this,
                if (entradas.isEmpty()) "Aún no hay avisos" else "Sin coincidencias",
                if (entradas.isEmpty()) "Los chollos y bajadas aparecerán aquí." else "Prueba otro filtro o término de búsqueda.",
            ).apply {
                if (entradas.isEmpty()) agregar(accionSecundaria("Ir al radar") { mostrarPestana(0) }, 16)
                else agregar(accionSecundaria("Limpiar filtros") {
                    barraAvisos.actualizar(BarraFiltrosAvisos.Estado())
                    pintarAvisos()
                }, 16)
            })
            return
        }
        avisos.forEachIndexed { indice, aviso ->
            val detalle = detalleAviso(aviso)
            val tarjeta = if (vistaCompacta) {
                Ui.tarjeta(this, pulsable = true).apply {
                    agregar(titulo(detalle.titulo))
                    val linea = listOfNotNull(detalle.precio, detalle.ahorroPct?.let { "−$it %" }, detalle.categoria)
                    if (linea.isNotEmpty()) agregar(Ui.cuerpo(this@MainActivity, linea.joinToString(" · ")), 4)
                    setOnClickListener { abrirDetalle(aviso) }
                }
            } else if (detalle.precio != null) {
                Ui.tarjetaChollo(this, detalle.titulo, detalle.precio, detalle.referencia, detalle.ahorroPct,
                    detalle.categoria) { abrirDetalle(aviso) }
            } else tarjeta().apply { agregar(titulo(detalle.titulo)) }
            if (!vistaCompacta) agregarFoto(tarjeta, detalle.imagenes.firstOrNull() ?: detalle.imagenUrl, detalle.titulo)
            tarjeta.apply {
                detalle.fechaTexto?.let { agregar(texto(it, 13, secundario), 4) }
                if (!vistaCompacta) agregar(accionSecundaria("Ver detalles") { abrirDetalle(aviso) }, 8)
                if (detalle.url.isNotBlank() && !vistaCompacta) {
                    agregar(parejaDeCampos(
                        accionSecundaria(if (detalle.favorito) "★ Favorito" else "☆ Favorito") {
                            almacen.alternarFavorito(detalle.url)
                            pintarAvisos()
                        }.apply {
                            isSelected = detalle.favorito
                            contentDescription = getString(
                                if (detalle.favorito) R.string.aviso_favorito_quitar else R.string.aviso_favorito_agregar,
                                detalle.titulo,
                            )
                        },
                        accionSecundaria("Eliminar") {
                            AlertDialog.Builder(this@MainActivity).setTitle("¿Eliminar aviso?")
                                .setMessage(detalle.titulo).setNegativeButton("Cancelar", null)
                                .setPositiveButton("Eliminar") { _, _ ->
                                    almacen.eliminarChollo(detalle.url)
                                    pintarAvisos()
                                }.show()
                        }.apply { contentDescription = getString(R.string.aviso_eliminar, detalle.titulo) }
                    ), 8)
                }
            }
            lista.agregar(tarjeta, if (indice == 0) 0 else 10)
            if (pestanaActual == 1 && indice < 5) Ui.animarEntrada(tarjeta, indice)
        }
    }

    private fun elegirComparacion() {
        val disponibles = avisosVisibles
        if (disponibles.size < 2) return
        val etiquetas = disponibles.map {
            val detalle = detalleAviso(it)
            listOfNotNull(detalle.titulo, detalle.precio).joinToString(" · ")
        }.toTypedArray()
        val elegidos = linkedSetOf<Int>()
        val dialogo = AlertDialog.Builder(this).setTitle("Elige dos avisos")
            .setMultiChoiceItems(etiquetas, null) { dialog, indice, marcado ->
                if (!marcado) elegidos.remove(indice)
                else if (elegidos.size < 2) elegidos.add(indice)
                else (dialog as AlertDialog).listView.setItemChecked(indice, false)
                (dialog as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = elegidos.size == 2
            }
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Comparar") { _, _ ->
                val ofertas = elegidos.map { disponibles[it] }.map {
                    OfertaComparable(detalleAviso(it), valoresAviso(it))
                }
                if (ofertas.size == 2) ComparadorAvisosDialog.mostrar(this, ofertas[0], ofertas[1], ::abrirAnuncio)
            }
            .create()
        dialogo.setOnShowListener { dialogo.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false }
        dialogo.show()
    }

    private fun valoresAviso(aviso: JSONObject): ValoresComparacion {
        val ficha = AvisoCardFormatter.parsear(aviso.optString("texto"))
        val referencia = aviso.optDouble("ref").takeIf { it.isFinite() && it > 0.0 }
            ?: ficha.referencia?.trim()?.removePrefix("~")?.removeSuffix("€")?.trim()
                ?.replace(',', '.')?.toDoubleOrNull()
        return ValoresComparacion(
            precioAviso(aviso, ficha.precio), referencia,
            aviso.optInt("ahorro").takeIf { it > 0 } ?: ficha.ahorroPct,
        )
    }

    private fun precioAviso(aviso: JSONObject, historico: String?): Double? =
        aviso.optDouble("precio").takeIf { it.isFinite() && it >= 0.0 }
            ?: historico?.substringBefore('€')?.trim()?.replace(',', '.')?.toDoubleOrNull()

    private fun detalleAviso(aviso: JSONObject): DetalleAviso {
        val ficha = AvisoCardFormatter.parsear(aviso.optString("texto"))
        val instante = aviso.optLong("t")
        val fecha = if (instante > 0) {
            val fecha = Date(instante)
            val dia = android.text.format.DateFormat.getMediumDateFormat(this).format(fecha)
            val hora = android.text.format.DateFormat.getTimeFormat(this).format(fecha)
            "$dia · $hora"
        } else null
        val url = aviso.optString("url")
        val fotos = aviso.optJSONArray("imgs")
        return DetalleAviso(
            titulo = aviso.optString("titulo").trim().ifBlank { ficha.titulo },
            descripcion = aviso.optString("desc").trim(),
            precio = precioAviso(aviso, ficha.precio)?.let { "${formatoPrecio(it)} €" } ?: ficha.precio,
            referencia = aviso.optDouble("ref").takeIf { it.isFinite() }?.let { "${formatoPrecio(it)} €" }
                ?: ficha.referencia,
            ahorroPct = aviso.optInt("ahorro").takeIf { it > 0 } ?: ficha.ahorroPct,
            categoria = ficha.categoria,
            fechaTexto = fecha,
            imagenUrl = aviso.optString("img"),
            url = url,
            imagenes = if (fotos == null) emptyList() else (0 until fotos.length()).map { fotos.optString(it) }
                .filter { it.isNotBlank() },
            favorito = almacen.esFavorito(url),
            precioAnterior = aviso.optDouble("precioAnterior").takeIf { it.isFinite() },
            histPrecios = almacen.historialPrecios(aviso).map { it.timestampMs to it.precio },
        )
    }

    private fun abrirDetalle(aviso: JSONObject) {
        val detalle = detalleAviso(aviso)
        val alternar: (() -> Boolean)? = detalle.url.takeIf { it.isNotBlank() }?.let { url ->
            { almacen.alternarFavorito(url).also { pintarAvisos() } }
        }
        DetalleAvisoDialog.mostrar(this, detalle, alternar, ::abrirAnuncio)
    }

    private fun agregarFoto(tarjeta: LinearLayout, url: String, titulo: String) {
        if (url.isBlank()) return
        val foto = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = forma(elevado, 14)
            clipToOutline = true
            contentDescription = "Foto de $titulo"
        }
        tarjeta.addView(foto, 0, LinearLayout.LayoutParams(-1, dp(156)).apply { bottomMargin = dp(12) })
        ImagenLoader.cargar(foto, url) { foto.visibility = View.GONE }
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
