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
import com.radarchollos.domain.MotorChollos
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
        const val ID_FIJA = 1
        const val ID_RESUMEN = 2
        const val GRUPO_CHOLLOS = "com.radarchollos.CHOLLOS"
        const val EXTRA_TITULO_CORTO = "com.radarchollos.TITULO_CORTO"
        const val PAUSA_NOCHE_DESDE = 2
        const val PAUSA_NOCHE_HASTA = 7

        fun iniciar(ctx: Context) {
            val i = Intent(ctx, RadarService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun detener(ctx: Context) = ctx.stopService(Intent(ctx, RadarService::class.java))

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
            val n = Notification.Builder(ctx, CANAL_CHOLLOS)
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
    private val nm by lazy { getSystemService(NotificationManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        almacen = Almacen(this)
        val canalRadar = NotificationChannel(CANAL_RADAR, "Snipr activo", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Estado del radar en segundo plano"
            setShowBadge(false)
        }
        val canalChollos = NotificationChannel(CANAL_CHOLLOS, "Chollos", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Avisos de chollos y bajadas de precio detectadas"
        }
        nm.createNotificationChannel(canalRadar)
        nm.createNotificationChannel(canalChollos)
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
        var esperaFrenadoMin = 0
        var erroresSeguidos = 0
        while (corriendo) {
            try {
                val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                enPausaNocturna = h in PAUSA_NOCHE_DESDE until PAUSA_NOCHE_HASTA
                if (enPausaNocturna) {
                    actualizarEstado("Pausa nocturna hasta las $PAUSA_NOCHE_HASTA:00")
                    esperar(10 * 60_000L); continue
                }
                try {
                    revisar()
                    esperaFrenadoMin = 0
                    erroresSeguidos = 0
                    esperar(50_000L + Random.nextLong(30_000))   // 50–80 s, no exactamente 60
                } catch (e: HttpFrenado) {
                    esperaFrenadoMin = minOf(if (esperaFrenadoMin == 0) 10 else esperaFrenadoMin * 2, 60)
                    val retrySec = e.retryAfterSec
                    val pausaMs = if (retrySec != null && retrySec > 0) {
                        maxOf(esperaFrenadoMin * 60_000L, retrySec * 1_000L)
                    } else {
                        esperaFrenadoMin * 60_000L
                    }
                    val pausaMin = ((pausaMs + 59_999L) / 60_000L).toInt()
                    actualizarEstado("${e.message}: pausa de $pausaMin min")
                    esperar(pausaMs)
                } catch (e: InterruptedException) {
                    throw e
                } catch (e: IOException) {
                    erroresSeguidos++
                    val esperaMin = minOf(2 * erroresSeguidos, 10)
                    val motivo = when (e) {
                        is UnknownHostException, is ConnectException -> "Sin conexión"
                        is SocketTimeoutException -> "Tiempo de espera agotado"
                        else -> "Error de red (${e.message ?: e.javaClass.simpleName})"
                    }
                    actualizarEstado("$motivo. Reintento en $esperaMin min")
                    esperar(esperaMin * 60_000L)
                } catch (e: Exception) {
                    erroresSeguidos++
                    val esperaMin = minOf(2 * erroresSeguidos, 10)
                    actualizarEstado("Error: ${e.message ?: e.javaClass.simpleName}. Reintento en $esperaMin min")
                    esperar(esperaMin * 60_000L)
                }
            } catch (e: InterruptedException) { break }
        }
    }

    private fun revisar() {
        val b = almacen.busqueda
        val anuncios = WallapopClient.buscar(b)
        val vistos = almacen.vistos()
        val primera = almacen.primeraPasada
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
                // Detecta bajadas de precio relevantes en anuncios ya vistos
                val precioAnterior = previo.optDouble("p", Double.NaN)
                if (!MotorChollos.esBajadaSignificativa(precioAnterior, a.precio)) continue

                val ultimoAlertado = previo.optDouble("a", Double.POSITIVE_INFINITY)
                val v = MotorChollos.evaluar(b, a, historial)
                val descartado = v is Veredicto.Descartado
                val debeAvisar = !primera && a.precio < ultimoAlertado &&
                    (v is Veredicto.Chollo || v is Veredicto.BajoMaximo)

                previo.put("p", a.precio).put("t", ahora).put("d", descartado)
                if (debeAvisar) {
                    previo.put("a", a.precio)
                    bajadas++
                    when (v) {
                        is Veredicto.Chollo -> avisar(
                            "📉 −${v.ahorroPct} % · ${fmt(a.precio)} €",
                            a,
                            "Ha bajado de ${fmt(precioAnterior)} € a ${fmt(a.precio)} €\n" +
                                "Precio normal ~${fmt(v.referencia)} € · ahorras ${fmt(v.referencia - a.precio)} €",
                            b,
                            referencia = v.referencia,
                            ahorroPct = v.ahorroPct,
                        )
                        Veredicto.BajoMaximo -> avisar(
                            "📉 Bajada · ${fmt(a.precio)} €",
                            a,
                            "Ha bajado de ${fmt(precioAnterior)} € a ${fmt(a.precio)} €\n" +
                                "Por debajo de tu máximo (${fmt(b.precioMax)} €)",
                            b,
                        )
                        else -> {}
                    }
                }
                continue
            }

            nuevos++
            val v = MotorChollos.evaluar(b, a, historial)
            val descartado = v is Veredicto.Descartado
            val entrada = JSONObject().put("p", a.precio).put("t", ahora).put("d", descartado)
            if (!descartado) historial.add(a.precio)

            if (!primera) {
                when (v) {
                    is Veredicto.Chollo -> {
                        entrada.put("a", a.precio)
                        avisar(
                            "🔥 −${v.ahorroPct} % · ${fmt(a.precio)} €",
                            a,
                            "${fmt(a.precio)} € frente a ~${fmt(v.referencia)} € de precio normal\n" +
                                "Ahorras ${fmt(v.referencia - a.precio)} €",
                            b,
                            referencia = v.referencia,
                            ahorroPct = v.ahorroPct,
                        )
                    }
                    Veredicto.BajoMaximo -> {
                        entrada.put("a", a.precio)
                        avisar(
                            "👀 ${fmt(a.precio)} € · bajo tu máximo",
                            a,
                            "Por debajo de tu máximo (${fmt(b.precioMax)} €)\n" +
                                "Aún aprendiendo el precio normal de la zona",
                            b,
                        )
                    }
                    else -> {}
                }
            }
            vistos.put(a.id, entrada)
        }

        almacen.primeraPasada = false
        almacen.guardarVistos(vistos)

        val refPrecio = MotorChollos.referencia(historial, b)
        val muestrasValidas = historial.count { it.isFinite() && it >= b.precioMin && it <= b.precioMax * 3.0 }
        val ref = if (refPrecio != null) "precio normal ~${fmt(refPrecio)} €"
                  else "aprendiendo precios ($muestrasValidas/${MotorChollos.MIN_MUESTRAS})"
        val hora = SimpleDateFormat("HH:mm", LOCALE_ES).format(Date())
        ultimaRevision = hora
        val resumenCambios = if (bajadas > 0) "$nuevos nuevos, $bajadas bajadas" else "$nuevos nuevos"
        actualizarEstado("$hora · ${b.producto} en ${b.ciudad.nombre}: $resumenCambios · $ref")
    }

    private fun avisar(
        titulo: String,
        a: Anuncio,
        detalle: String,
        b: Busqueda,
        referencia: Double = Double.NaN,
        ahorroPct: Int = 0,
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
        )

        val notifId = idPara(a)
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
        val miniatura = if (a.imagenUrl.isNotBlank()) descargarMiniatura(a.imagenUrl) else null
        val builder = Notification.Builder(this, CANAL_CHOLLOS)
            .setSmallIcon(R.drawable.ic_stat_snipr)
            .setColor(getColor(R.color.snipr_acento))
            .setContentTitle(titulo)
            .setContentText(a.titulo)
            .setSubText(b.producto)
            .setStyle(Notification.BigTextStyle().bigText(cuerpo))
            .setCategory(Notification.CATEGORY_RECOMMENDATION)
            .setWhen(System.currentTimeMillis()).setShowWhen(true)
            .setGroup(GRUPO_CHOLLOS)
            .setContentIntent(abrir).setAutoCancel(true)
            .addAction(Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_notif_abrir), "Abrir en Wallapop", abrir).build())
            .addAction(Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_notif_ignorar), "Ignorar", ignorar).build())
            .addExtras(android.os.Bundle().apply { putCharSequence(EXTRA_TITULO_CORTO, lineaCorta) })
        if (miniatura != null) builder.setLargeIcon(miniatura)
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
            val sample = if (maxDim > 256) Integer.highestOneBit(maxDim / 256).coerceAtLeast(1) else 1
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
        val producto = runCatching { almacen.busqueda.producto }.getOrNull().orEmpty()
        val titulo = when {
            enPausaNocturna -> "🌙 Pausa nocturna hasta las $PAUSA_NOCHE_HASTA:00"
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
            ACCION_DETENER -> {
                Almacen(ctx).activo = false
                RadarService.detener(ctx)
                nm.cancel(RadarService.ID_FIJA)
            }
        }
    }
}
