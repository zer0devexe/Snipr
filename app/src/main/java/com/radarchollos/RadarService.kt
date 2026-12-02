package com.radarchollos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.IBinder
import com.radarchollos.data.Almacen
import com.radarchollos.domain.FiltrosUsuario
import com.radarchollos.domain.MotorChollos
import com.radarchollos.domain.MultiBusqueda
import com.radarchollos.domain.PuntoPrecio
import com.radarchollos.domain.RadarConfig
import com.radarchollos.domain.SaludRadar
import com.radarchollos.domain.Veredicto
import com.radarchollos.network.HttpFrenado
import com.radarchollos.network.WallapopClient
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/**
 * Servicio en primer plano: Android solo permite revisar cada minuto así
 * (las tareas en segundo plano normales tienen un mínimo de 15 minutos).
 */
class RadarService : Service() {

    companion object {
        const val CANAL_RADAR = "radar"
        const val CANAL_CHOLLOS = "chollos"
        /*
         * En Android ≥ 8 (minSdk 26) el sonido y la vibración los decide el CANAL, no la notificación:
         * Builder.setSound/setVibrate se ignoran y un canal ya creado no se puede modificar desde la app.
         * Por eso hay un canal por combinación y se elige al publicar (ver [canalChollos]). El usuario
         * aún puede retocar cada canal en Ajustes del sistema, y eso prevalece sobre las prefs de la app.
         */
        /** Sin sonido ni vibración (importancia baja: sin heads-up). */
        const val CANAL_CHOLLOS_SILENCIOSO = "chollos_silencioso"
        /** Vibra pero sin sonido. */
        const val CANAL_CHOLLOS_SIN_SONIDO = "chollos_sin_sonido"
        /** Suena pero sin vibración. */
        const val CANAL_CHOLLOS_SIN_VIBRACION = "chollos_sin_vibracion"
        const val ID_FIJA = 1
        const val ID_RESUMEN = 2
        const val GRUPO_CHOLLOS = "com.radarchollos.CHOLLOS"
        const val EXTRA_TITULO_CORTO = "com.radarchollos.TITULO_CORTO"
        /** URL del anuncio cuando se abre la app desde una notificación de chollo. */
        const val EXTRA_URL_AVISO = "com.radarchollos.URL_AVISO"
        const val PAUSA_MANUAL_MS = 60 * 60_000L
        const val PAUSA_NOCHE_DESDE = 2
        const val PAUSA_NOCHE_HASTA = 7

        fun iniciar(ctx: Context) {
            val i = Intent(ctx, RadarService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun detener(ctx: Context) = ctx.stopService(Intent(ctx, RadarService::class.java))

        /** Canal de chollos para la combinación sonido/vibración elegida (puro). */
        fun canalPara(sonido: Boolean, vibracion: Boolean): String = when {
            sonido && vibracion -> CANAL_CHOLLOS
            sonido -> CANAL_CHOLLOS_SIN_VIBRACION
            vibracion -> CANAL_CHOLLOS_SIN_SONIDO
            else -> CANAL_CHOLLOS_SILENCIOSO
        }

        fun canalChollos(ctx: Context): String {
            val a = Almacen(ctx)
            return canalPara(a.notifSonido, a.notifVibracion)
        }

        /** Crea (idempotente) los canales de chollos. */
        fun crearCanalesChollos(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            val desc = "Avisos de chollos y bajadas de precio detectadas"
            nm.createNotificationChannel(
                NotificationChannel(CANAL_CHOLLOS, "Chollos", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = desc
                })
            nm.createNotificationChannel(
                NotificationChannel(CANAL_CHOLLOS_SIN_SONIDO, "Chollos (solo vibración)", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = desc
                    setSound(null, null)
                    enableVibration(true)
                })
            nm.createNotificationChannel(
                NotificationChannel(CANAL_CHOLLOS_SIN_VIBRACION, "Chollos (solo sonido)", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = desc
                    enableVibration(false)
                })
            nm.createNotificationChannel(
                NotificationChannel(CANAL_CHOLLOS_SILENCIOSO, "Chollos (silencioso)", NotificationManager.IMPORTANCE_LOW).apply {
                    description = desc
                    setSound(null, null)
                    enableVibration(false)
                })
        }

        fun horaCorta(ms: Long): String = SimpleDateFormat("HH:mm", Locale.forLanguageTag("es-ES")).format(Date(ms))

        /** Rehace (o retira) la notificación resumen según los chollos que sigan visibles. */
        fun refrescarResumen(ctx: Context, nuevaId: Int? = null, nuevaLinea: CharSequence? = null) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            // notify() es asíncrono: la recién publicada puede no aparecer aún, se añade a mano
            val previas = nm.activeNotifications.filter {
                it.id != ID_RESUMEN && it.id != ID_FIJA && it.id != nuevaId &&
                    it.notification.group == GRUPO_CHOLLOS
            }.sortedByDescending { it.postTime }
                .map { it.notification.extras.getCharSequence(EXTRA_TITULO_CORTO) ?: "" }
            val lineas = listOfNotNull(nuevaLinea) + previas
            if (lineas.size < 2) { nm.cancel(ID_RESUMEN); return }
            val total = lineas.size
            val estilo = Notification.InboxStyle()
                .setBigContentTitle("🔥 ${total} chollos nuevos")
            lineas.take(6).forEach { estilo.addLine(it) }
            if (total > 6) estilo.setSummaryText("+${total - 6} más")
            val abrirApp = PendingIntent.getActivity(
                ctx, ID_RESUMEN, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            crearCanalesChollos(ctx)
            val n = Notification.Builder(ctx, canalChollos(ctx))
                .setSmallIcon(R.drawable.ic_stat_snipr)
                .setColor(ctx.getColor(R.color.snipr_acento))
                .setContentTitle("🔥 ${total} chollos nuevos")
                .setContentText("Toca para verlos en Snipr")
                .setStyle(estilo)
                .setNumber(total)
                .setGroup(GRUPO_CHOLLOS).setGroupSummary(true)
                .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
                .setContentIntent(abrirApp).setAutoCancel(true)
                .build()
            nm.notify(ID_RESUMEN, n)
        }
    }

    @Volatile private var corriendo = false
    private val pausaLock = Object()
    private var hilo: Thread? = null
    private lateinit var almacen: Almacen
    @Volatile private var ultimaRevision: String? = null
    @Volatile private var enPausaNocturna = false
    @Volatile private var pausaManualHasta = 0L
    @Volatile private var radaresActivos = 1
    @Volatile private var productoActual: String? = null
    private val nm by lazy { getSystemService(NotificationManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        almacen = Almacen(this)
        val canalRadar = NotificationChannel(CANAL_RADAR, "Snipr activo", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Estado del radar en segundo plano"
            setShowBadge(false)
        }
        nm.createNotificationChannel(canalRadar)
        crearCanalesChollos(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = notifFija(almacen.estado.ifBlank { "Arrancando…" })
        if (Build.VERSION.SDK_INT >= 34) startForeground(ID_FIJA, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(ID_FIJA, n)
        almacen.activo = true
        if (!corriendo || hilo?.isAlive != true) {
            corriendo = true
            hilo = Thread(::bucle, "radar").also { it.start() }
        } else {
            // Si ya estaba corriendo y se relanza, despierta para revisar inmediatamente
            synchronized(pausaLock) { pausaLock.notifyAll() }
        }
        return START_STICKY   // si Android lo mata, que lo vuelva a levantar
    }

    override fun onDestroy() {
        corriendo = false
        synchronized(pausaLock) { pausaLock.notifyAll() }
        hilo?.interrupt()
        hilo = null
        almacen.activo = false
        almacen.estado = "Radar detenido"
        super.onDestroy()
    }

    private fun esperar(ms: Long) {
        if (ms <= 0L || !corriendo) return
        synchronized(pausaLock) {
            if (corriendo) pausaLock.wait(ms)
        }
    }

    private fun bucle() {
        var bloqueosSeguidos = 0
        var erroresSeguidos = 0
        while (corriendo) {
            try {
                val ahora = System.currentTimeMillis()
                val pausaHasta = almacen.pausaHastaMs
                pausaManualHasta = if (pausaHasta > ahora) pausaHasta else 0L
                if (pausaManualHasta > 0L) {
                    actualizarEstado("Pausado hasta ${horaCorta(pausaManualHasta)}")
                    esperar(minOf(pausaManualHasta - ahora, 10 * 60_000L)); continue
                }
                if (pausaHasta != 0L) almacen.pausaHastaMs = 0L   // pausa vencida
                // La pausa nocturna es global: usa los filtros globales (= radar principal), no los de cada radar
                val filtros = almacen.filtros
                val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                enPausaNocturna = FiltrosUsuario.estaEnPausaNocturna(h, filtros)
                if (enPausaNocturna) {
                    actualizarEstado("Pausa nocturna hasta las ${filtros.pausaHastaHora}:00")
                    esperar(10 * 60_000L); continue
                }
                val activos = MultiBusqueda.activos(almacen.radares())
                radaresActivos = activos.size
                productoActual = activos.singleOrNull()?.busqueda?.producto
                if (activos.isEmpty()) {
                    actualizarEstado("Sin radares activos: activa alguno para empezar a vigilar")
                    esperar(5 * 60_000L); continue
                }
                try {
                    revisarTodos(activos)
                    bloqueosSeguidos = 0
                    erroresSeguidos = 0
                    esperar(50_000L + Random.nextLong(30_000))   // 50–80 s, no exactamente 60
                } catch (e: HttpFrenado) {
                    bloqueosSeguidos++
                    almacen.registrarError(e.message ?: "Wallapop ha respondido ${e.code}", esBloqueo429 = true)
                    val pausaMs = SaludRadar.calcularBackoffMs(bloqueosSeguidos, e.retryAfterSec, esBloqueo = true)
                    val pausaMin = ((pausaMs + 59_999L) / 60_000L).toInt()
                    actualizarEstado("${e.message}: pausa de $pausaMin min")
                    esperar(pausaMs)
                } catch (e: InterruptedException) {
                    throw e
                } catch (e: IOException) {
                    erroresSeguidos++
                    val esperaMs = SaludRadar.calcularBackoffMs(erroresSeguidos, null, esBloqueo = false)
                    val esperaMin = esperaMs / 60_000L
                    val motivo = when (e) {
                        is UnknownHostException, is ConnectException -> "Sin conexión"
                        is SocketTimeoutException -> "Tiempo de espera agotado"
                        else -> "Error de red (${e.message ?: e.javaClass.simpleName})"
                    }
                    almacen.registrarError(motivo, esBloqueo429 = false)
                    actualizarEstado("$motivo. Reintento en $esperaMin min")
                    esperar(esperaMs)
                } catch (e: Exception) {
                    erroresSeguidos++
                    val esperaMs = SaludRadar.calcularBackoffMs(erroresSeguidos, null, esBloqueo = false)
                    val esperaMin = esperaMs / 60_000L
                    val msg = "Error: ${e.message ?: e.javaClass.simpleName}"
                    almacen.registrarError(msg, esBloqueo429 = false)
                    actualizarEstado("$msg. Reintento en $esperaMin min")
                    esperar(esperaMs)
                }
            } catch (e: InterruptedException) { break }
        }
    }

    /**
     * Revisa todos los radares activos seguidos, con 4–8 s aleatorios entre consultas para no
     * provocar 429. Un HttpFrenado corta la ronda y se propaga: el backoff se aplica a todo el servicio.
     */
    private fun revisarTodos(activos: List<RadarConfig>) {
        rondaAnuncios = 0; rondaTrampas = 0; rondaAvisos = 0
        val resumenes = ArrayList<String>()
        activos.forEachIndexed { i, r ->
            if (!corriendo) return
            if (i > 0) esperar(4_000L + Random.nextLong(4_001L))
            resumenes.add(revisar(r, varios = activos.size > 1))
        }
        // Solo cuenta como escaneo OK si la ronda se completó (un HttpFrenado/IOException sale antes)
        if (corriendo) almacen.registrarEscaneoOk(rondaAnuncios, rondaTrampas, rondaAvisos)
        val hora = SimpleDateFormat("HH:mm", LOCALE_ES).format(Date())
        ultimaRevision = hora
        if (activos.size == 1) actualizarEstado("$hora · ${resumenes.firstOrNull().orEmpty()}")
        else actualizarEstado("$hora · ${activos.size} radares\n" + resumenes.joinToString("\n"))
    }

    /*
     * Métricas de la ronda en curso (solo las toca el hilo del bucle):
     * - anuncios: todos los anuncios devueltos por Wallapop (vistos o no).
     * - trampas: anuncios NUEVOS descartados con motivo "anuncio trampa" (no se cuentan vendidos,
     *   reservados, precio absurdo ni filtros de palabras del usuario; cada anuncio cuenta una vez).
     * - avisos: notificaciones de chollo/bajada enviadas.
     */
    private var rondaAnuncios = 0
    private var rondaTrampas = 0
    private var rondaAvisos = 0

    /** Revisa un radar con su propia búsqueda, filtros, vistos y primera pasada; devuelve un resumen. */
    private fun revisar(r: RadarConfig, varios: Boolean): String {
        val b = r.busqueda
        val filtros = r.filtros
        val anuncios = WallapopClient.buscar(b)
        rondaAnuncios += anuncios.size
        val soloConfirmados = almacen.soloChollosConfirmados
        val vistos = almacen.vistos(r.id)
        val primera = almacen.primeraPasada(r.id)
        val etiqueta = r.nombre.takeIf { varios }
        var avisos = 0
        val ahora = System.currentTimeMillis()

        // Construimos el historial una sola vez (O(M)) en lugar de reconstruirlo en cada anuncio (O(N*M))
        val historial = ArrayList<Double>(vistos.length())
        for (clave in vistos.keys()) {
            val obj = vistos.optJSONObject(clave) ?: continue
            if (!obj.optBoolean("d", false)) {
                val p = obj.optDouble("p", Double.NaN)
                if (p.isFinite()) historial.add(p)
            }
        }

        var nuevos = 0
        var bajadas = 0
        for (a in anuncios) {
            val previo = vistos.optJSONObject(a.id)
            if (previo != null) {
                val hp = Almacen.registrarPrecioVisto(previo, ahora, a.precio)
                // Detecta bajadas de precio relevantes en anuncios ya vistos
                val precioAnterior = previo.optDouble("p", Double.NaN)
                if (!MotorChollos.esBajadaSignificativa(precioAnterior, a.precio)) continue

                val ultimoAlertado = previo.optDouble("a", Double.POSITIVE_INFINITY)
                val v = MotorChollos.evaluar(b, a, historial, filtros)
                val descartado = v is Veredicto.Descartado
                val debeAvisar = !primera && a.precio < ultimoAlertado &&
                    (v is Veredicto.Chollo || (v is Veredicto.BajoMaximo && !soloConfirmados))

                previo.put("p", a.precio).put("t", ahora).put("d", descartado)
                if (debeAvisar) {
                    previo.put("a", a.precio)
                    bajadas++
                    avisos++
                    when (v) {
                        is Veredicto.Chollo -> avisar(
                            "📉 −${v.ahorroPct} % · ${fmt(a.precio)} €",
                            a,
                            "Ha bajado de ${fmt(precioAnterior)} € a ${fmt(a.precio)} €\n" +
                                "Precio normal ~${fmt(v.referencia)} € · ahorras ${fmt(v.referencia - a.precio)} €",
                            b,
                            referencia = v.referencia,
                            ahorroPct = v.ahorroPct,
                            precioAnterior = precioAnterior,
                            historial = hp, radarId = r.id, etiqueta = etiqueta,
                        )
                        Veredicto.BajoMaximo -> avisar(
                            "📉 Bajada · ${fmt(a.precio)} €",
                            a,
                            "Ha bajado de ${fmt(precioAnterior)} € a ${fmt(a.precio)} €\n" +
                                "Por debajo de tu máximo (${fmt(b.precioMax)} €)",
                            b,
                            precioAnterior = precioAnterior,
                            historial = hp, radarId = r.id, etiqueta = etiqueta,
                        )
                        else -> {}
                    }
                }
                continue
            }

            nuevos++
            val v = MotorChollos.evaluar(b, a, historial, filtros)
            val descartado = v is Veredicto.Descartado
            if (v is Veredicto.Descartado && v.motivo == "anuncio trampa") rondaTrampas++
            val entrada = JSONObject().put("p", a.precio).put("t", ahora).put("d", descartado)
            val hp = Almacen.registrarPrecioVisto(entrada, ahora, a.precio)
            if (!descartado) historial.add(a.precio)

            if (!primera) {
                when (v) {
                    is Veredicto.Chollo -> {
                        entrada.put("a", a.precio)
                        avisos++
                        avisar(
                            "🔥 −${v.ahorroPct} % · ${fmt(a.precio)} €",
                            a,
                            "${fmt(a.precio)} € frente a ~${fmt(v.referencia)} € de precio normal\n" +
                                "Ahorras ${fmt(v.referencia - a.precio)} €",
                            b,
                            referencia = v.referencia,
                            ahorroPct = v.ahorroPct,
                            historial = hp, radarId = r.id, etiqueta = etiqueta,
                        )
                    }
                    Veredicto.BajoMaximo -> if (!soloConfirmados) {
                        entrada.put("a", a.precio)
                        avisos++
                        avisar(
                            "👀 ${fmt(a.precio)} € · bajo tu máximo",
                            a,
                            "Por debajo de tu máximo (${fmt(b.precioMax)} €)\n" +
                                "Aún aprendiendo el precio normal de la zona",
                            b,
                            historial = hp, radarId = r.id, etiqueta = etiqueta,
                        )
                    }
                    else -> {}
                }
            }
            vistos.put(a.id, entrada)
        }

        almacen.setPrimeraPasada(r.id, false)
        almacen.guardarVistos(r.id, vistos)
        almacen.registrarRevision(r.id, System.currentTimeMillis(), avisos)
        rondaAvisos += avisos

        val refPrecio = MotorChollos.referencia(historial, b)
        val muestrasValidas = historial.count { it.isFinite() && it >= b.precioMin && it <= b.precioMax * 3.0 }
        val ref = if (refPrecio != null) "precio normal ~${fmt(refPrecio)} €"
                  else "aprendiendo precios ($muestrasValidas/${MotorChollos.MIN_MUESTRAS})"
        val resumenCambios = if (bajadas > 0) "$nuevos nuevos, $bajadas bajadas" else "$nuevos nuevos"
        val quien = if (varios) "${r.nombre}: " else ""
        return "$quien${b.producto} en ${b.ciudad.nombre}: $resumenCambios · $ref"
    }

    private fun avisar(
        titulo: String,
        a: Anuncio,
        detalle: String,
        b: Busqueda,
        referencia: Double = Double.NaN,
        ahorroPct: Int = 0,
        precioAnterior: Double = Double.NaN,
        historial: List<PuntoPrecio> = emptyList(),
        radarId: String = "",
        etiqueta: String? = null,
    ) {
        // Formato histórico "titulo\ntexto" para el listado de la app
        almacen.anadirChollo(
            texto = "$titulo\n${a.titulo} · ${detalle.replace('\n', ' ')}",
            url = a.url,
            imagenUrl = a.imagenUrl,
            descripcion = a.descripcion,
            titulo = a.titulo,
            precio = a.precio,
            referencia = referencia,
            ahorroPct = ahorroPct,
            imagenes = a.imagenes.ifEmpty { listOfNotNull(a.imagenUrl.takeIf { it.isNotBlank() }) },
            precioAnterior = precioAnterior,
            historialPrecios = historial,
            radarId = radarId,
        )

        val notifId = idPara(a)
        val verEnApp = PendingIntent.getActivity(
            this, notifId,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_URL_AVISO, a.url),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val abrir = PendingIntent.getActivity(
            this, notifId, Intent(Intent.ACTION_VIEW, Uri.parse(a.url)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val ignorar = PendingIntent.getBroadcast(
            this, notifId,
            Intent(this, NotifReceiver::class.java)
                .setAction(NotifReceiver.ACCION_IGNORAR)
                .putExtra(NotifReceiver.EXTRA_ID, notifId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val lineaCorta = "$titulo  ${a.titulo}"
        val zona = "${b.ciudad.nombre} · ${b.radioKm} km"
        val cuerpo = "${a.titulo}\n$detalle\n📍 $zona"
        val foto = a.imagenes.firstOrNull() ?: a.imagenUrl
        val miniatura = if (foto.isNotBlank()) descargarMiniatura(foto) else null
        val builder = Notification.Builder(this, canalPara(almacen.notifSonido, almacen.notifVibracion))
            .setSmallIcon(R.drawable.ic_stat_snipr)
            .setColor(getColor(R.color.snipr_acento))
            .setContentTitle(titulo)
            .setContentText(a.titulo)
            .setSubText(if (etiqueta != null) "$etiqueta · ${b.producto}" else b.producto)
            .setStyle(Notification.BigTextStyle().bigText(cuerpo))
            .setCategory(Notification.CATEGORY_RECOMMENDATION)
            .setWhen(System.currentTimeMillis()).setShowWhen(true)
            .setGroup(GRUPO_CHOLLOS)
            .setContentIntent(verEnApp).setAutoCancel(true)
            .addAction(Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_notif_abrir), "Abrir en Wallapop", abrir).build())
            .addAction(Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_notif_ignorar), "Ignorar", ignorar).build())
            .addExtras(android.os.Bundle().apply { putCharSequence(EXTRA_TITULO_CORTO, lineaCorta) })
        if (miniatura != null) {
            builder.setLargeIcon(miniatura)
                .setStyle(
                    Notification.BigPictureStyle()
                        .bigPicture(miniatura)
                        .bigLargeIcon(null as Bitmap?)
                        .setSummaryText("${a.titulo} · ${detalle.substringBefore('\n')}"),
                )
        }
        nm.notify(notifId, builder.build())
        refrescarResumen(this, notifId, lineaCorta)
    }

    private fun descargarMiniatura(url: String): Bitmap? = runCatching {
        if (!url.startsWith("https://", ignoreCase = true) && !url.startsWith("http://", ignoreCase = true)) {
            return null
        }
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = 3_000
        con.readTimeout = 3_000
        con.instanceFollowRedirects = true
        try {
            if (con.responseCode !in 200..299) return null
            val bytes = con.inputStream.use { it.readBytes() }
            if (bytes.isEmpty()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            val sample = if (maxDim > 768) Integer.highestOneBit(maxDim / 768).coerceAtLeast(1) else 1
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } finally {
            con.disconnect()
        }
    }.getOrNull()

    /** Id estable por anuncio que nunca choca con la fija ni con el resumen. */
    private fun idPara(a: Anuncio): Int {
        val h = a.id.ifBlank { a.url }.hashCode()
        return if (h == ID_FIJA || h == ID_RESUMEN) h + 3 else h
    }

    private fun actualizarEstado(s: String) {
        almacen.estado = s
        nm.notify(ID_FIJA, notifFija(s))
    }

    private fun notifFija(estado: String): Notification {
        val abrirApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val detener = PendingIntent.getBroadcast(
            this, ID_FIJA,
            Intent(this, NotifReceiver::class.java).setAction(NotifReceiver.ACCION_DETENER),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val pausar = PendingIntent.getBroadcast(
            this, ID_FIJA + 100,
            Intent(this, NotifReceiver::class.java).setAction(NotifReceiver.ACCION_PAUSAR),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val producto = productoActual ?: runCatching { almacen.busqueda.producto }.getOrNull().orEmpty()
        val titulo = when {
            pausaManualHasta > System.currentTimeMillis() -> "⏸ Pausado hasta ${horaCorta(pausaManualHasta)}"
            enPausaNocturna -> "🌙 Pausa nocturna hasta las ${almacen.filtros.pausaHastaHora}:00"
            radaresActivos > 1 -> "Vigilando $radaresActivos radares" +
                (ultimaRevision?.let { " · última revisión $it" } ?: "")
            producto.isNotBlank() -> "Vigilando «$producto»" +
                (ultimaRevision?.let { " · última revisión $it" } ?: "")
            else -> "Snipr vigilando"
        }
        return Notification.Builder(this, CANAL_RADAR)
            .setSmallIcon(R.drawable.ic_stat_snipr)
            .setColor(getColor(R.color.snipr_acento))
            .setContentTitle(titulo)
            .setContentText(estado)
            .setStyle(Notification.BigTextStyle().bigText(estado))
            .setCategory(Notification.CATEGORY_SERVICE)
            .setShowWhen(false).setOnlyAlertOnce(true)
            .setContentIntent(abrirApp).setOngoing(true)
            .apply {
                if (pausaManualHasta <= System.currentTimeMillis()) {
                    addAction(Notification.Action.Builder(
                        Icon.createWithResource(this@RadarService, R.drawable.ic_notif_detener), "Pausar 1 h", pausar).build())
                }
            }
            .addAction(Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_notif_detener), "Detener", detener).build())
            .build()
    }

    private fun fmt(x: Double) =
        if (x % 1.0 == 0.0) x.toLong().toString() else String.format(LOCALE_ES, "%.2f", x)

    private val LOCALE_ES: Locale = Locale.forLanguageTag("es-ES")
}

/** Acciones de las notificaciones: "Ignorar" un chollo y "Detener" el radar. */
class NotifReceiver : BroadcastReceiver() {
    companion object {
        const val ACCION_IGNORAR = "com.radarchollos.IGNORAR"
        const val ACCION_DETENER = "com.radarchollos.DETENER"
        const val ACCION_PAUSAR = "com.radarchollos.PAUSAR"
        const val EXTRA_ID = "id"
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        when (intent.action) {
            ACCION_IGNORAR -> {
                val id = intent.getIntExtra(EXTRA_ID, 0)
                if (id != 0) nm.cancel(id)
                RadarService.refrescarResumen(ctx)
            }
            ACCION_PAUSAR -> {
                Almacen(ctx).pausaHastaMs = System.currentTimeMillis() + RadarService.PAUSA_MANUAL_MS
                RadarService.iniciar(ctx)   // despierta el bucle para aplicar la pausa ya
            }
            ACCION_DETENER -> {
                Almacen(ctx).activo = false
                RadarService.detener(ctx)
                nm.cancel(RadarService.ID_FIJA)
            }
        }
    }
}
