package com.radarchollos.data

import android.content.Context
import com.radarchollos.domain.Busqueda
import com.radarchollos.domain.CIUDADES
import com.radarchollos.domain.ConfigFiltros
import com.radarchollos.domain.FiltrosUsuario
import com.radarchollos.domain.MetricasSalud
import com.radarchollos.domain.MotorChollos
import com.radarchollos.domain.MultiBusqueda
import com.radarchollos.domain.PuntoPrecio
import com.radarchollos.domain.RadarConfig
import com.radarchollos.domain.ResumenMercado
import com.radarchollos.domain.SaludRadar
import org.json.JSONArray
import org.json.JSONObject

/** Persistencia en SharedPreferences. Solo datos del anuncio, nunca del vendedor. */
class Almacen internal constructor(private val p: PreferenciasStore) {
    constructor(ctx: Context) : this(AndroidPrefsStore(ctx))

    /** Reloj inyectable para tests; por defecto el del sistema. */
    internal var reloj: () -> Long = System::currentTimeMillis

    companion object {
        private val LOCK = Any()
        const val PRINCIPAL = MultiBusqueda.ID_PRINCIPAL
        const val VERSION_BACKUP = 1
        private const val MAX_CHOLLOS = 50

        /** Historial de precios ("hp": [[t, precio], ...]) de una entrada de vistos. */
        fun historialVisto(o: JSONObject): List<PuntoPrecio> = leerPuntos(o.optJSONArray("hp"))

        /** Registra [precio] en el "hp" de una entrada de vistos (dedupe y límite de MultiBusqueda). */
        fun registrarPrecioVisto(o: JSONObject, t: Long, precio: Double): List<PuntoPrecio> {
            val h = MultiBusqueda.registrarPrecio(historialVisto(o), PuntoPrecio(t, precio))
            o.put("hp", escribirPuntos(h))
            return h
        }

        private fun leerPuntos(arr: JSONArray?): List<PuntoPrecio> {
            if (arr == null) return emptyList()
            val out = ArrayList<PuntoPrecio>(arr.length())
            for (i in 0 until arr.length()) {
                val par = arr.optJSONArray(i) ?: continue
                val t = par.optLong(0, -1L)
                val precio = par.optDouble(1, Double.NaN)
                if (t >= 0 && precio.isFinite() && precio > 0.0) out.add(PuntoPrecio(t, precio))
            }
            return out.sortedBy { it.timestampMs }
        }

        private fun escribirPuntos(h: List<PuntoPrecio>): JSONArray {
            val arr = JSONArray()
            h.forEach { arr.put(JSONArray().put(it.timestampMs).put(it.precio)) }
            return arr
        }

        private fun esUrlHttp(s: String): Boolean =
            s.startsWith("https://", ignoreCase = true) || s.startsWith("http://", ignoreCase = true)

        private fun claveVistos(id: String) = if (id == PRINCIPAL) "vistos" else "vistos_$id"
        private fun clavePrimera(id: String) = if (id == PRINCIPAL) "primera" else "primera_$id"
    }

    private fun sanearBusqueda(b: Busqueda): Busqueda {
        val producto = b.producto.trim().ifEmpty { "ps5" }
        val radio = b.radioKm.coerceIn(1, 500)
        val min = if (b.precioMin.isFinite() && b.precioMin >= 0.0) b.precioMin else 0.0
        val max = if (b.precioMax.isFinite() && b.precioMax > min) b.precioMax else min + 1.0
        return Busqueda(producto, b.ciudad, radio, min, max)
    }

    var busqueda: Busqueda
        get() = sanearBusqueda(
            Busqueda(
                p.getString("producto", "ps5") ?: "ps5",
                CIUDADES.firstOrNull { it.nombre == p.getString("ciudad", "Madrid") } ?: CIUDADES[0],
                p.getInt("radio", 30),
                p.getFloat("min", 100f).toDouble(),
                p.getFloat("max", 300f).toDouble(),
            ),
        )
        set(b) = synchronized(LOCK) {
            val limpia = sanearBusqueda(b)
            // Se guarda como Float: se compara con la precisión guardada para no reiniciar vistos
            // en cada guardado de un precio no representable (p. ej. 99.99).
            val guardada = limpia.copy(
                precioMin = limpia.precioMin.toFloat().toDouble(),
                precioMax = limpia.precioMax.toFloat().toDouble(),
            )
            val cambio = guardada != busqueda
            p.editar { this.putString("producto", limpia.producto).putString("ciudad", limpia.ciudad.nombre)
                .putInt("radio", limpia.radioKm).putFloat("min", limpia.precioMin.toFloat())
                .putFloat("max", limpia.precioMax.toFloat()) }
            if (cambio) reiniciar()   // otra búsqueda = otro precio de referencia
        }

    /** Reinicia vistos y primera pasada del radar principal. */
    fun reiniciar() = reiniciar(PRINCIPAL)

    fun reiniciar(radarId: String) = synchronized(LOCK) {
        p.editar { this.remove(claveVistos(radarId)).putBoolean(clavePrimera(radarId), true) }
    }

    var primeraPasada: Boolean
        get() = primeraPasada(PRINCIPAL)
        set(v) = setPrimeraPasada(PRINCIPAL, v)

    fun primeraPasada(radarId: String): Boolean = p.getBoolean(clavePrimera(radarId), true)

    fun setPrimeraPasada(radarId: String, v: Boolean) = p.editar { this.putBoolean(clavePrimera(radarId), v) }

    var estado: String
        get() = p.getString("estado", "Radar detenido") ?: "Radar detenido"
        set(v) = p.editar { this.putString("estado", v) }

    var activo: Boolean
        get() = p.getBoolean("activo", false)
        set(v) = p.editar { this.putBoolean("activo", v) }

    fun vistos(): JSONObject = vistos(PRINCIPAL)

    fun vistos(radarId: String): JSONObject = synchronized(LOCK) {
        runCatching {
            JSONObject(p.getString(claveVistos(radarId), "{}") ?: "{}")
        }.getOrElse { JSONObject() }
    }

    fun guardarVistos(v: JSONObject, maximo: Int = 600) = guardarVistos(PRINCIPAL, v, maximo)

    fun guardarVistos(radarId: String, v: JSONObject, maximo: Int = 600) = synchronized(LOCK) {
        val limite = maximo.coerceAtLeast(1)
        if (v.length() > limite) {   // olvida los más antiguos
            val claves = v.keys().asSequence()
                .sortedBy { v.optJSONObject(it)?.optLong("t", 0L) ?: 0L }
                .toList()
            claves.take(v.length() - limite).forEach { v.remove(it) }
        }
        p.editar { this.putString(claveVistos(radarId), v.toString()) }
    }

    fun chollos(): JSONArray = synchronized(LOCK) {
        runCatching {
            JSONArray(p.getString("chollos", "[]") ?: "[]")
        }.getOrElse { JSONArray() }
    }

    fun anadirChollo(
        texto: String,
        url: String,
        imagenUrl: String = "",
        descripcion: String = "",
        titulo: String = "",
        precio: Double = Double.NaN,
        referencia: Double = Double.NaN,
        ahorroPct: Int = 0,
        imagenes: List<String> = emptyList(),
        precioAnterior: Double = Double.NaN,
        historialPrecios: List<PuntoPrecio> = emptyList(),
        radarId: String = "",
    ) = synchronized(LOCK) {
        val viejos = chollos()
        val entrada = JSONObject()
            .put("texto", texto)
            .put("url", url)
            .put("t", reloj())
        // Solo http(s): lo demás haría que importarBackupJson rechazase la copia exportada.
        if (esUrlHttp(imagenUrl.trim())) entrada.put("img", imagenUrl.trim())
        if (descripcion.isNotBlank()) entrada.put("desc", descripcion.trim())
        if (titulo.isNotBlank()) entrada.put("titulo", titulo.trim())
        if (precio.isFinite()) entrada.put("precio", precio)
        if (referencia.isFinite()) entrada.put("ref", referencia)
        if (ahorroPct > 0) entrada.put("ahorro", ahorroPct)
        val fotos = imagenes.map { it.trim() }.filter(::esUrlHttp).distinct()
        if (fotos.isNotEmpty()) entrada.put("imgs", JSONArray(fotos))
        if (precioAnterior.isFinite()) entrada.put("precioAnterior", precioAnterior)
        val hist = historialPrecios.filter { it.precio.isFinite() && it.precio > 0.0 }
            .sortedBy { it.timestampMs }.takeLast(MultiBusqueda.MAX_HISTORIAL)
        if (hist.isNotEmpty()) entrada.put("histPrecios", escribirPuntos(hist))
        if (radarId.isNotBlank()) entrada.put("radar", radarId)

        val nuevos = JSONArray().put(entrada)
        for (i in 0 until viejos.length()) {
            if (nuevos.length() >= MAX_CHOLLOS) break
            val item = viejos.optJSONObject(i) ?: continue
            if (item.optString("url") == url) continue // evita duplicados del mismo anuncio
            nuevos.put(item)
        }
        p.editar { this.putString("chollos", nuevos.toString()) }
    }

    /** Historial de precios guardado en un chollo ("histPrecios"); vacío si no tiene. */
    fun historialPrecios(chollo: JSONObject): List<PuntoPrecio> = leerPuntos(chollo.optJSONArray("histPrecios"))

    fun limpiarChollos() = synchronized(LOCK) {
        p.editar { this.remove("chollos") }
    }

    fun eliminarChollo(url: String) = synchronized(LOCK) {
        val viejos = chollos()
        val quedan = JSONArray()
        for (i in 0 until viejos.length()) {
            val item = viejos.optJSONObject(i) ?: continue
            if (item.optString("url") != url) quedan.put(item)
        }
        p.editar { this.putString("chollos", quedan.toString()) }
    }

    // --- Favoritos (por URL del anuncio) ---

    fun favoritos(): Set<String> = synchronized(LOCK) {
        p.getStringSet("favoritos", emptySet())?.toSet() ?: emptySet()
    }

    fun esFavorito(url: String): Boolean = url in favoritos()

    /** Marca o desmarca; devuelve si queda como favorito. */
    fun alternarFavorito(url: String): Boolean = synchronized(LOCK) {
        val actual = favoritos().toMutableSet()
        val ahora = if (!actual.remove(url)) actual.add(url) else false
        p.editar { this.putStringSet("favoritos", actual) }
        ahora
    }

    // --- Filtros del usuario ---

    var filtros: ConfigFiltros
        get() = ConfigFiltros(
            palabrasRequeridas = FiltrosUsuario.parsearPalabras(p.getString("f_req", "") ?: ""),
            palabrasExcluidas = FiltrosUsuario.parsearPalabras(p.getString("f_exc", "") ?: ""),
            descuentoMinimoPct = FiltrosUsuario.normalizarDescuentoPct(p.getInt("f_desc", 25)),
            pausaNocturnaActiva = p.getBoolean("f_pausa", true),
            pausaDesdeHora = FiltrosUsuario.normalizarHora(p.getInt("f_desde", 2)),
            pausaHastaHora = FiltrosUsuario.normalizarHora(p.getInt("f_hasta", 7)),
        )
        set(f) = synchronized(LOCK) {
            p.editar { this
                .putString("f_req", f.palabrasRequeridas.joinToString("\n"))
                .putString("f_exc", f.palabrasExcluidas.joinToString("\n"))
                .putInt("f_desc", FiltrosUsuario.normalizarDescuentoPct(f.descuentoMinimoPct))
                .putBoolean("f_pausa", f.pausaNocturnaActiva)
                .putInt("f_desde", FiltrosUsuario.normalizarHora(f.pausaDesdeHora))
                .putInt("f_hasta", FiltrosUsuario.normalizarHora(f.pausaHastaHora))
                 }
        }

    /** Pausa manual del radar hasta este instante (epoch ms); 0 = sin pausa. */
    var pausaHastaMs: Long
        get() = p.getLong("pausaHasta", 0L)
        set(v) = p.editar { this.putLong("pausaHasta", v.coerceAtLeast(0L)) }

    // --- Preferencias de notificación ---

    var notifSonido: Boolean
        get() = p.getBoolean("n_sonido", true)
        set(v) = p.editar { this.putBoolean("n_sonido", v) }

    var notifVibracion: Boolean
        get() = p.getBoolean("n_vibracion", true)
        set(v) = p.editar { this.putBoolean("n_vibracion", v) }

    /** Si true, no se avisa de anuncios "bajo tu máximo" mientras no haya precio de referencia. */
    var soloChollosConfirmados: Boolean
        get() = p.getBoolean("n_solo_confirmados", false)
        set(v) = p.editar { this.putBoolean("n_solo_confirmados", v) }

    // --- Salud del radar ---

    var salud: MetricasSalud
        get() = synchronized(LOCK) {
            MetricasSalud(
                escaneosOk = p.getInt("s_ok", 0),
                erroresRed = p.getInt("s_red", 0),
                bloqueos429 = p.getInt("s_429", 0),
                ultimoExitoMs = p.getLong("s_exito_ms", 0L),
                ultimoError = p.getString("s_error", "") ?: "",
                anunciosEvaluados = p.getInt("s_anuncios", 0),
                trampasDescartadas = p.getInt("s_trampas", 0),
                chollosDetectados = p.getInt("s_chollos", 0),
                ultimoErrorMs = p.getLong("s_error_ms", 0L),
                erroresSeguidos = p.getInt("s_err_seg", 0),
                bloqueosSeguidos = p.getInt("s_bloq_seg", 0),
                ultimoBloqueoMs = p.getLong("s_bloq_ms", 0L),
            )
        }
        set(m) = synchronized(LOCK) {
            p.editar { this
                .putInt("s_ok", m.escaneosOk).putInt("s_red", m.erroresRed).putInt("s_429", m.bloqueos429)
                .putLong("s_exito_ms", m.ultimoExitoMs).putString("s_error", m.ultimoError)
                .putInt("s_anuncios", m.anunciosEvaluados).putInt("s_trampas", m.trampasDescartadas)
                .putInt("s_chollos", m.chollosDetectados).putLong("s_error_ms", m.ultimoErrorMs)
                .putInt("s_err_seg", m.erroresSeguidos).putInt("s_bloq_seg", m.bloqueosSeguidos)
                .putLong("s_bloq_ms", m.ultimoBloqueoMs)
                 }
        }

    fun registrarEscaneoOk(anuncios: Int, trampas: Int, chollos: Int) = synchronized(LOCK) {
        salud = SaludRadar.conExito(salud, anuncios, trampas, chollos, reloj())
    }

    fun registrarError(mensaje: String, esBloqueo429: Boolean) = synchronized(LOCK) {
        salud = SaludRadar.conError(salud, mensaje, esBloqueo429, reloj())
    }

    fun reiniciarSalud() { salud = MetricasSalud() }

    /** Estadísticas de precios de los anuncios vistos no descartados (radar principal). */
    fun resumenMercado(): ResumenMercado = resumenMercado(PRINCIPAL)

    fun resumenMercado(radarId: String): ResumenMercado {
        val r = radares().firstOrNull { it.id == radarId }
        val b = r?.busqueda ?: busqueda
        val f = r?.filtros ?: filtros
        val v = vistos(radarId)
        val precios = ArrayList<Double>(v.length())
        for (k in v.keys()) {
            val o = v.optJSONObject(k) ?: continue
            if (o.optBoolean("d", false)) continue
            val precio = o.optDouble("p", Double.NaN)
            if (precio.isFinite()) precios.add(precio)
        }
        return MotorChollos.resumenMercado(precios, b, f)
    }

    // --- Varios radares ---
    // El radar "principal" se guarda en las claves históricas (busqueda/filtros/vistos/primera):
    // esas claves son su fuente de verdad, así que asignar `busqueda`/`filtros` lo actualiza
    // automáticamente y guardarRadar(principal) escribe en ellas.

    private fun nombrePrincipalPorDefecto() = "Radar principal"

    /** Lista de radares; la primera vez migra creando el principal con la búsqueda y filtros actuales. */
    fun radares(): List<RadarConfig> = synchronized(LOCK) {
        val crudo = p.getString("radares", null)
        val lista = crudo?.let { runCatching { radaresDesdeJson(JSONArray(it)) }.getOrNull() }
        if (lista == null) {
            val principal = RadarConfig(PRINCIPAL, nombrePrincipalPorDefecto(), busqueda, filtros)
            // Solo se escribe al migrar: si lo guardado está corrupto no se pisa en una lectura
            if (crudo == null) escribirRadares(listOf(principal))
            return listOf(principal)
        }
        lista.map { if (it.id == PRINCIPAL) it.copy(busqueda = busqueda, filtros = filtros) else it }
    }

    private fun escribirRadares(lista: List<RadarConfig>) {
        p.editar { this.putString("radares", radaresAJson(lista).toString()) }
    }

    /** Valida y guarda (añade o sustituye por id). Devuelve el motivo del error o null si se guardó. */
    fun guardarRadar(r: RadarConfig): String? = synchronized(LOCK) {
        val lista = radares()
        val limpio = r.copy(
            nombre = r.nombre.trim(),
            busqueda = sanearBusqueda(r.busqueda),
            filtros = sanearFiltros(r.filtros),
            chollosEncontrados = r.chollosEncontrados.coerceAtLeast(0),
            ultimaRevisionMs = r.ultimaRevisionMs.coerceAtLeast(0L),
        )
        MultiBusqueda.validar(lista, limpio)?.let { return it }
        val previo = lista.firstOrNull { it.id == limpio.id }
        if (limpio.id == PRINCIPAL) {
            busqueda = limpio.busqueda   // reinicia vistos si cambia
            filtros = limpio.filtros
        } else if (previo != null && previo.busqueda != limpio.busqueda) {
            reiniciar(limpio.id)
        }
        escribirRadares(MultiBusqueda.upsert(lista, limpio))
        null
    }

    /** Elimina el radar y sus vistos. */
    fun eliminarRadar(id: String) = synchronized(LOCK) {
        val quedan = MultiBusqueda.eliminar(radares(), id)
        // Nunca deja la lista vacía: radares() ya no podría migrar y no habría nada que vigilar.
        if (quedan.isEmpty()) return@synchronized
        escribirRadares(quedan)
        p.editar { this.remove(claveVistos(id)).remove(clavePrimera(id)) }
    }

    fun alternarRadar(id: String, activa: Boolean) = synchronized(LOCK) {
        escribirRadares(MultiBusqueda.alternar(radares(), id, activa))
    }

    /** Actualiza las estadísticas de un radar tras revisarlo (no toca su búsqueda ni filtros). */
    fun registrarRevision(id: String, ms: Long, chollosNuevos: Int) = synchronized(LOCK) {
        escribirRadares(radares().map {
            if (it.id == id) it.copy(ultimaRevisionMs = ms, chollosEncontrados = it.chollosEncontrados + chollosNuevos.coerceAtLeast(0))
            else it
        })
    }

    private fun sanearFiltros(f: ConfigFiltros) = ConfigFiltros(
        palabrasRequeridas = f.palabrasRequeridas.map(FiltrosUsuario::normalizar).filter { it.isNotEmpty() }.distinct(),
        palabrasExcluidas = f.palabrasExcluidas.map(FiltrosUsuario::normalizar).filter { it.isNotEmpty() }.distinct(),
        descuentoMinimoPct = FiltrosUsuario.normalizarDescuentoPct(f.descuentoMinimoPct),
        pausaNocturnaActiva = f.pausaNocturnaActiva,
        pausaDesdeHora = FiltrosUsuario.normalizarHora(f.pausaDesdeHora),
        pausaHastaHora = FiltrosUsuario.normalizarHora(f.pausaHastaHora),
    )

    // --- (De)serialización ---

    private fun filtrosAJson(f: ConfigFiltros) = JSONObject()
        .put("req", JSONArray(f.palabrasRequeridas))
        .put("exc", JSONArray(f.palabrasExcluidas))
        .put("desc", f.descuentoMinimoPct)
        .put("pausa", f.pausaNocturnaActiva)
        .put("desde", f.pausaDesdeHora)
        .put("hasta", f.pausaHastaHora)

    private fun radaresAJson(lista: List<RadarConfig>): JSONArray {
        val arr = JSONArray()
        for (r in lista) {
            arr.put(JSONObject()
                .put("id", r.id).put("nombre", r.nombre).put("activa", r.activa)
                .put("ultima", r.ultimaRevisionMs).put("chollos", r.chollosEncontrados)
                .put("busqueda", JSONObject()
                    .put("producto", r.busqueda.producto).put("ciudad", r.busqueda.ciudad.nombre)
                    .put("radio", r.busqueda.radioKm).put("min", r.busqueda.precioMin).put("max", r.busqueda.precioMax))
                .put("filtros", filtrosAJson(r.filtros)))
        }
        return arr
    }

    private class Invalido(msg: String) : Exception(msg)

    private fun req(c: Boolean, msg: String) { if (!c) throw Invalido(msg) }

    private fun texto(o: JSONObject, k: String): String {
        val v = o.opt(k); req(v is String, "$k no es texto"); return v as String
    }

    private fun numero(o: JSONObject, k: String): Double {
        val v = o.opt(k); req(v is Number, "$k no es número")
        val d = (v as Number).toDouble(); req(d.isFinite(), "$k no es finito"); return d
    }

    private fun entero(o: JSONObject, k: String): Int {
        val d = numero(o, k); req(d == Math.floor(d) && d in -1e9..1e9, "$k no es entero"); return d.toInt()
    }

    private fun booleano(o: JSONObject, k: String): Boolean {
        val v = o.opt(k); req(v is Boolean, "$k no es booleano"); return v as Boolean
    }

    private fun textos(arr: Any?, k: String): List<String> {
        req(arr is JSONArray, "$k no es lista")
        val a = arr as JSONArray
        return (0 until a.length()).map { val v = a.opt(it); req(v is String, "$k contiene no-texto"); v as String }
    }

    private fun filtrosDesdeJson(o: JSONObject): ConfigFiltros {
        val f = ConfigFiltros(
            palabrasRequeridas = textos(o.opt("req"), "req"),
            palabrasExcluidas = textos(o.opt("exc"), "exc"),
            descuentoMinimoPct = entero(o, "desc"),
            pausaNocturnaActiva = booleano(o, "pausa"),
            pausaDesdeHora = entero(o, "desde"),
            pausaHastaHora = entero(o, "hasta"),
        )
        req(f.pausaDesdeHora in 0..23 && f.pausaHastaHora in 0..23, "horas fuera de rango")
        req(f.descuentoMinimoPct in FiltrosUsuario.DESCUENTO_MIN_PCT..FiltrosUsuario.DESCUENTO_MAX_PCT, "descuento fuera de rango")
        return f
    }

    /** Estricto: lanza [Invalido] ante cualquier dato mal formado. */
    private fun radaresDesdeJson(arr: JSONArray): List<RadarConfig> {
        req(arr.length() <= MultiBusqueda.MAX_RADARES, "demasiados radares")
        var lista = emptyList<RadarConfig>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: throw Invalido("radar $i no es objeto")
            val bo = o.optJSONObject("busqueda") ?: throw Invalido("radar $i sin búsqueda")
            val ciudad = CIUDADES.firstOrNull { it.nombre == texto(bo, "ciudad") } ?: throw Invalido("ciudad desconocida")
            val b = Busqueda(texto(bo, "producto").trim(), ciudad, entero(bo, "radio"), numero(bo, "min"), numero(bo, "max"))
            req(b.producto.isNotEmpty() && b.radioKm in 1..500 && b.precioMin >= 0.0 && b.precioMax > b.precioMin, "búsqueda inválida")
            val r = RadarConfig(
                id = texto(o, "id"),
                nombre = texto(o, "nombre").trim(),
                busqueda = b,
                filtros = filtrosDesdeJson(o.optJSONObject("filtros") ?: throw Invalido("radar $i sin filtros")),
                activa = booleano(o, "activa"),
                ultimaRevisionMs = numero(o, "ultima").toLong().coerceAtLeast(0L),
                chollosEncontrados = entero(o, "chollos").coerceAtLeast(0),
            )
            req(r.id.isNotBlank() && r.id.length <= 64, "id inválido")
            req(lista.none { it.id == r.id }, "id duplicado")
            MultiBusqueda.validar(lista, r)?.let { throw Invalido(it) }
            lista = lista + r
        }
        return lista
    }

    // --- Copia de seguridad ---

    fun exportarBackupJson(): String = synchronized(LOCK) {
        JSONObject()
            .put("version", VERSION_BACKUP)
            .put("fecha", reloj())
            .put("radares", radaresAJson(radares()))
            .put("filtros", filtrosAJson(filtros))
            .put("favoritos", JSONArray(favoritos().sorted()))
            .put("chollos", chollos())
            .put("notif", JSONObject()
                .put("sonido", notifSonido).put("vibracion", notifVibracion)
                .put("soloConfirmados", soloChollosConfirmados))
            .toString(2)
    }

    /** Todo o nada: valida la copia entera antes de aplicar. false ante cualquier error, sin lanzar. */
    fun importarBackupJson(json: String): Boolean = runCatching {
        synchronized(LOCK) {
            val raiz = JSONObject(json)
            val version = entero(raiz, "version")
            req(version in 1..VERSION_BACKUP, "versión no soportada")
            numero(raiz, "fecha")
            val lista = radaresDesdeJson(raiz.optJSONArray("radares") ?: throw Invalido("sin radares"))
            req(lista.isNotEmpty(), "sin radares")
            val f = filtrosDesdeJson(raiz.optJSONObject("filtros") ?: throw Invalido("sin filtros"))
            val favs = textos(raiz.opt("favoritos"), "favoritos")
            req(favs.all(::esUrlHttp), "favorito con URL inválida")
            val ch = raiz.optJSONArray("chollos") ?: throw Invalido("sin chollos")
            req(ch.length() <= MAX_CHOLLOS, "demasiados chollos")
            for (i in 0 until ch.length()) {
                val c = ch.optJSONObject(i) ?: throw Invalido("chollo $i no es objeto")
                texto(c, "texto")
                req(esUrlHttp(texto(c, "url")), "chollo con URL inválida")
                numero(c, "t")
                if (c.has("img")) req(esUrlHttp(texto(c, "img")), "imagen inválida")
                c.optJSONArray("imgs")?.let { a -> req(textos(a, "imgs").all(::esUrlHttp), "imagen inválida") }
                for (k in listOf("precio", "ref", "precioAnterior", "ahorro")) if (c.has(k)) numero(c, k)
                c.opt("histPrecios")?.let { h ->
                    req(h is JSONArray, "histPrecios no es lista")
                    val a = h as JSONArray
                    for (j in 0 until a.length()) {
                        val par = a.optJSONArray(j) ?: throw Invalido("punto inválido")
                        req(par.length() == 2 && par.opt(0) is Number && par.opt(1) is Number &&
                            par.getDouble(0).isFinite() && par.getDouble(1).isFinite(), "punto inválido")
                    }
                }
            }

            // Opcional (copias antiguas no lo traen)
            val notif = raiz.optJSONObject("notif")?.let {
                Triple(booleano(it, "sonido"), booleano(it, "vibracion"), booleano(it, "soloConfirmados"))
            }

            // Aplicar (ya validado)
            val previos = radares().associateBy { it.id }
            for (r in lista) {
                val antes = previos[r.id]
                if (r.id != PRINCIPAL && antes != null && antes.busqueda != r.busqueda) reiniciar(r.id)
            }
            previos.keys.filter { id -> lista.none { it.id == id } && id != PRINCIPAL }
                .forEach { p.editar { this.remove(claveVistos(it)).remove(clavePrimera(it)) } }
            lista.firstOrNull { it.id == PRINCIPAL }?.let { busqueda = it.busqueda }
            filtros = lista.firstOrNull { it.id == PRINCIPAL }?.filtros ?: f
            p.editar { this
                .putString("radares", radaresAJson(lista).toString())
                .putStringSet("favoritos", favs.toSet())
                .putString("chollos", ch.toString())
                 }
            notif?.let { (son, vib, solo) ->
                notifSonido = son; notifVibracion = vib; soloChollosConfirmados = solo
            }
            true
        }
    }.getOrDefault(false)
}
