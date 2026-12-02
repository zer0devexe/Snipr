package com.radarchollos.data

import com.radarchollos.domain.Busqueda
import com.radarchollos.domain.CIUDADES
import com.radarchollos.domain.ConfigFiltros
import com.radarchollos.domain.MetricasSalud
import com.radarchollos.domain.MultiBusqueda
import com.radarchollos.domain.PuntoPrecio
import com.radarchollos.domain.RadarConfig
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Store en memoria: los cambios de editar{} se aplican juntos y de inmediato. */
class MemoriaPrefsStore : PreferenciasStore {
    val datos = HashMap<String, Any>()

    override fun getString(clave: String, def: String?) = datos[clave] as? String ?: def
    override fun getInt(clave: String, def: Int) = datos[clave] as? Int ?: def
    override fun getLong(clave: String, def: Long) = datos[clave] as? Long ?: def
    override fun getFloat(clave: String, def: Float) = datos[clave] as? Float ?: def
    override fun getBoolean(clave: String, def: Boolean) = datos[clave] as? Boolean ?: def
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(clave: String, def: Set<String>?) = (datos[clave] as? Set<String>)?.toSet() ?: def
    override fun contains(clave: String) = clave in datos

    override fun editar(bloque: PreferenciasStore.Editor.() -> Unit) {
        val cambios = ArrayList<Pair<String, Any?>>()
        val e = object : PreferenciasStore.Editor {
            override fun putString(clave: String, v: String?) = apply { cambios += clave to v }
            override fun putInt(clave: String, v: Int) = apply { cambios += clave to v }
            override fun putLong(clave: String, v: Long) = apply { cambios += clave to v }
            override fun putFloat(clave: String, v: Float) = apply { cambios += clave to v }
            override fun putBoolean(clave: String, v: Boolean) = apply { cambios += clave to v }
            override fun putStringSet(clave: String, v: Set<String>?) = apply { cambios += clave to v?.toSet() }
            override fun remove(clave: String) = apply { cambios += clave to null }
        }
        e.bloque()
        for ((k, v) in cambios) if (v == null) datos.remove(k) else datos[k] = v
    }

    fun copia(): Map<String, Any> = HashMap(datos)
}

class AlmacenTest {
    private lateinit var store: MemoriaPrefsStore
    private lateinit var a: Almacen
    private var ahora = 1_000_000L

    private val madrid = CIUDADES[0]
    private fun busq(p: String, min: Double = 100.0, max: Double = 300.0) = Busqueda(p, madrid, 30, min, max)
    private fun radar(id: String, nombre: String = "R $id", producto: String = "prod $id") =
        RadarConfig(id, nombre, busq(producto))

    private fun visto(p: Double, t: Long = 1L) = JSONObject().put("p", p).put("t", t)

    @Before fun setUp() {
        store = MemoriaPrefsStore()
        a = Almacen(store).also { it.reloj = { ahora } }
    }

    // --- Migración ---

    @Test fun migraARadarPrincipalConservandoVistos() {
        store.datos["producto"] = "switch"
        store.datos["ciudad"] = "Sevilla"
        store.datos["radio"] = 50
        store.datos["min"] = 50f
        store.datos["max"] = 200f
        store.datos["vistos"] = JSONObject().put("x1", visto(120.0)).toString()
        val lista = a.radares()
        assertEquals(1, lista.size)
        val r = lista[0]
        assertEquals(Almacen.PRINCIPAL, r.id)
        assertEquals("Radar principal", r.nombre)
        assertEquals("switch", r.busqueda.producto)
        assertEquals("Sevilla", r.busqueda.ciudad.nombre)
        assertEquals(50, r.busqueda.radioKm)
        assertTrue(store.contains("radares"))
        assertTrue(a.vistos().has("x1"))
        assertTrue(a.vistos(Almacen.PRINCIPAL).has("x1"))
        // Segunda lectura idéntica y sin reinicio
        assertEquals(lista, a.radares())
        assertTrue(a.vistos().has("x1"))
    }

    @Test fun radaresCorruptoNoSePisaEnLectura() {
        store.datos["radares"] = "{no json"
        assertEquals(listOf(Almacen.PRINCIPAL), a.radares().map { it.id })
        assertEquals("{no json", store.datos["radares"])
    }

    // --- CRUD radares ---

    @Test fun crudHastaOchoRadares() {
        a.radares()
        for (i in 1 until MultiBusqueda.MAX_RADARES) assertNull(a.guardarRadar(radar("r$i")))
        assertEquals(8, a.radares().size)
        assertNotNull(a.guardarRadar(radar("r9")))
        assertEquals(8, a.radares().size)
        // Sustituir uno existente sí se permite estando lleno
        assertNull(a.guardarRadar(radar("r3", nombre = "  Renombrado  ")))
        assertEquals("Renombrado", a.radares().first { it.id == "r3" }.nombre)
        a.alternarRadar("r3", false)
        assertFalse(a.radares().first { it.id == "r3" }.activa)
        a.registrarRevision("r3", 500L, 2)
        a.registrarRevision("r3", 600L, -5)
        val r3 = a.radares().first { it.id == "r3" }
        assertEquals(600L, r3.ultimaRevisionMs)
        assertEquals(2, r3.chollosEncontrados)
        a.eliminarRadar("r3")
        assertEquals(7, a.radares().size)
        assertTrue(a.radares().none { it.id == "r3" })
    }

    @Test fun validaciones() {
        a.radares()
        assertNull(a.guardarRadar(radar("r1", nombre = "Consolas")))
        assertNotNull(a.guardarRadar(radar("r2", nombre = "  consolas ")))       // nombre duplicado
        assertNotNull(a.guardarRadar(radar("r2", nombre = "")))                  // nombre vacío
        assertNotNull(a.guardarRadar(radar("", nombre = "x")))                   // sin id
        assertNotNull(a.guardarRadar(radar("r2", nombre = "Otro", producto = "prod r1"))) // búsqueda repetida
        assertEquals(2, a.radares().size)
        // Búsqueda saneada
        assertNull(a.guardarRadar(RadarConfig("r3", "S", Busqueda("  tv ", madrid, 9999, -5.0, Double.NaN))))
        val b = a.radares().first { it.id == "r3" }.busqueda
        assertEquals("tv", b.producto); assertEquals(500, b.radioKm)
        assertEquals(0.0, b.precioMin, 0.0); assertEquals(1.0, b.precioMax, 0.0)
    }

    @Test fun vistosAisladosYBorrarRadarBorraSusVistos() {
        a.radares()
        a.guardarRadar(radar("r1"))
        a.guardarVistos(JSONObject().put("p1", visto(1.0)))
        a.guardarVistos("r1", JSONObject().put("q1", visto(2.0)))
        a.setPrimeraPasada("r1", false)
        assertTrue(a.vistos().has("p1")); assertFalse(a.vistos().has("q1"))
        assertTrue(a.vistos("r1").has("q1")); assertFalse(a.vistos("r1").has("p1"))
        a.eliminarRadar("r1")
        assertEquals(0, a.vistos("r1").length())
        assertTrue(a.primeraPasada("r1"))
        assertTrue(a.vistos().has("p1"))
    }

    @Test fun eliminarUltimoRadarNoDejaListaVacia() {
        a.radares()
        a.eliminarRadar(Almacen.PRINCIPAL)
        assertEquals(1, a.radares().size)
    }

    @Test fun guardarVistosOlvidaLosMasAntiguos() {
        val v = JSONObject()
        for (i in 1..5) v.put("k$i", visto(1.0, t = i.toLong()))
        a.guardarVistos("r", v, maximo = 3)
        assertEquals(setOf("k3", "k4", "k5"), a.vistos("r").keys().asSequence().toSet())
    }

    // --- Cambio de búsqueda ---

    @Test fun cambioDeBusquedaReiniciaVistos() {
        a.busqueda = busq("ps5")
        a.guardarVistos(JSONObject().put("x", visto(1.0))); a.primeraPasada = false
        a.busqueda = busq("ps5")                       // misma → no reinicia
        assertTrue(a.vistos().has("x")); assertFalse(a.primeraPasada)
        a.busqueda = busq("xbox")
        assertFalse(a.vistos().has("x")); assertTrue(a.primeraPasada)
    }

    @Test fun mismaBusquedaConPrecioNoRepresentableEnFloatNoReinicia() {
        a.busqueda = busq("ps5", 99.99, 299.99)
        a.guardarVistos(JSONObject().put("x", visto(1.0))); a.primeraPasada = false
        a.busqueda = busq("ps5", 99.99, 299.99)
        assertTrue(a.vistos().has("x")); assertFalse(a.primeraPasada)
    }

    @Test fun cambioBusquedaRadarSecundarioReiniciaSusVistos() {
        a.radares(); a.guardarRadar(radar("r1"))
        a.guardarVistos("r1", JSONObject().put("x", visto(1.0))); a.setPrimeraPasada("r1", false)
        a.guardarRadar(radar("r1", nombre = "otro nombre"))
        assertTrue(a.vistos("r1").has("x"))
        a.guardarRadar(radar("r1", producto = "nuevo"))
        assertFalse(a.vistos("r1").has("x")); assertTrue(a.primeraPasada("r1"))
    }

    @Test fun guardarRadarPrincipalEscribeClavesHistoricas() {
        a.radares()
        a.guardarVistos(JSONObject().put("x", visto(1.0)))
        assertNull(a.guardarRadar(RadarConfig(Almacen.PRINCIPAL, "Radar principal", busq("gameboy"),
            ConfigFiltros(descuentoMinimoPct = 40))))
        assertEquals("gameboy", a.busqueda.producto)
        assertEquals(40, a.filtros.descuentoMinimoPct)
        assertFalse(a.vistos().has("x"))
    }

    // --- Chollos ---

    @Test fun anadirCholloCompleto() {
        a.anadirChollo("t", "https://w/1", imagenUrl = " https://img/1 ", descripcion = " d ", titulo = " T ",
            precio = 100.0, referencia = 150.0, ahorroPct = 33,
            imagenes = listOf("https://img/1", " https://img/2", "https://img/1", "", "javascript:x"),
            precioAnterior = 120.0,
            historialPrecios = listOf(PuntoPrecio(2, 120.0), PuntoPrecio(1, 130.0), PuntoPrecio(3, Double.NaN)),
            radarId = "r1")
        val c = a.chollos().getJSONObject(0)
        assertEquals("https://img/1", c.getString("img"))
        assertEquals("d", c.getString("desc")); assertEquals("T", c.getString("titulo"))
        assertEquals(listOf("https://img/1", "https://img/2"), (0 until c.getJSONArray("imgs").length()).map { c.getJSONArray("imgs").getString(it) })
        assertEquals(120.0, c.getDouble("precioAnterior"), 0.0)
        assertEquals(listOf(PuntoPrecio(1, 130.0), PuntoPrecio(2, 120.0)), a.historialPrecios(c))
        assertEquals("r1", c.getString("radar"))
        assertEquals(ahora, c.getLong("t"))
        assertEquals(33, c.getInt("ahorro"))
    }

    @Test fun anadirCholloOmiteOpcionalesVaciosYNoHttp() {
        a.anadirChollo("t", "https://w/1", imagenUrl = "content://x", precioAnterior = Double.NaN)
        val c = a.chollos().getJSONObject(0)
        assertFalse(c.has("img")); assertFalse(c.has("imgs")); assertFalse(c.has("precio"))
        assertFalse(c.has("precioAnterior")); assertFalse(c.has("histPrecios")); assertFalse(c.has("radar"))
    }

    @Test fun anadirCholloDedupePorUrlYLimite50() {
        a.anadirChollo("viejo", "https://w/dup")
        for (i in 1..60) a.anadirChollo("c$i", "https://w/$i")
        a.anadirChollo("nuevo", "https://w/dup")
        val ch = a.chollos()
        assertEquals(50, ch.length())
        assertEquals("nuevo", ch.getJSONObject(0).getString("texto"))
        assertEquals(1, (0 until ch.length()).count { ch.getJSONObject(it).getString("url") == "https://w/dup" })
        assertEquals("c60", ch.getJSONObject(1).getString("texto"))
    }

    @Test fun favoritosYEliminarChollo() {
        assertTrue(a.alternarFavorito("https://w/1"))
        assertTrue(a.esFavorito("https://w/1"))
        assertTrue(a.alternarFavorito("https://w/2"))
        assertEquals(setOf("https://w/1", "https://w/2"), a.favoritos())
        assertFalse(a.alternarFavorito("https://w/1"))
        assertEquals(setOf("https://w/2"), a.favoritos())

        a.anadirChollo("a", "https://w/a"); a.anadirChollo("b", "https://w/b")
        a.eliminarChollo("https://w/a")
        assertEquals(1, a.chollos().length())
        a.limpiarChollos()
        assertEquals(0, a.chollos().length())
    }

    // --- Filtros y preferencias ---

    @Test fun filtrosNormalizados() {
        a.filtros = ConfigFiltros(listOf("  PlayStátion  5 ", "Mando,Extra"), listOf("ROTA", "rota"), 200, false, -3, 30)
        val f = a.filtros
        assertEquals(listOf("playstation 5", "mando", "extra"), f.palabrasRequeridas)
        assertEquals(listOf("rota"), f.palabrasExcluidas)
        assertEquals(80, f.descuentoMinimoPct)
        assertFalse(f.pausaNocturnaActiva)
        assertEquals(0, f.pausaDesdeHora); assertEquals(23, f.pausaHastaHora)
        assertEquals(ConfigFiltros(), Almacen(MemoriaPrefsStore()).filtros)
    }

    @Test fun pausaYNotificaciones() {
        assertEquals(0L, a.pausaHastaMs)
        a.pausaHastaMs = 123L; assertEquals(123L, a.pausaHastaMs)
        a.pausaHastaMs = -5L; assertEquals(0L, a.pausaHastaMs)
        assertTrue(a.notifSonido); assertTrue(a.notifVibracion); assertFalse(a.soloChollosConfirmados)
        a.notifSonido = false; a.notifVibracion = false; a.soloChollosConfirmados = true
        assertFalse(a.notifSonido); assertFalse(a.notifVibracion); assertTrue(a.soloChollosConfirmados)
        a.estado = "x"; a.activo = true
        assertEquals("x", a.estado); assertTrue(a.activo)
    }

    // --- Salud ---

    @Test fun salud() {
        assertEquals(MetricasSalud(), a.salud)
        a.registrarEscaneoOk(10, 2, 1)
        ahora = 2_000_000L
        a.registrarError("sin red", esBloqueo429 = false)
        ahora = 3_000_000L
        a.registrarError("429", esBloqueo429 = true)
        val s = a.salud
        assertEquals(1, s.escaneosOk); assertEquals(10, s.anunciosEvaluados)
        assertEquals(2, s.trampasDescartadas); assertEquals(1, s.chollosDetectados)
        assertEquals(1_000_000L, s.ultimoExitoMs)
        assertEquals(1, s.erroresRed); assertEquals(1, s.bloqueos429)
        assertEquals(2, s.erroresSeguidos); assertEquals(1, s.bloqueosSeguidos)
        assertEquals("429", s.ultimoError); assertEquals(3_000_000L, s.ultimoErrorMs); assertEquals(3_000_000L, s.ultimoBloqueoMs)
        a.registrarEscaneoOk(0, 0, 0)
        assertEquals(0, a.salud.erroresSeguidos)
        a.reiniciarSalud()
        assertEquals(MetricasSalud(), a.salud)
    }

    // --- Backup ---

    private fun poblar() {
        a.busqueda = busq("ps5", 99.5, 299.5)
        a.filtros = ConfigFiltros(listOf("digital"), listOf("roto"), 30, true, 1, 6)
        a.radares()
        a.guardarRadar(RadarConfig("r1", "Switch", busq("switch"), ConfigFiltros(descuentoMinimoPct = 50), activa = false))
        a.registrarRevision("r1", 777L, 3)
        a.alternarFavorito("https://w/fav")
        a.anadirChollo("c", "https://w/1", imagenUrl = "https://img/1", precio = 10.0, referencia = 20.0,
            ahorroPct = 50, imagenes = listOf("https://img/1", "https://img/2"), precioAnterior = 12.0,
            historialPrecios = listOf(PuntoPrecio(1, 12.0), PuntoPrecio(2, 10.0)), radarId = "r1")
        a.notifSonido = false; a.soloChollosConfirmados = true
    }

    @Test fun exportarImportarRoundTrip() {
        poblar()
        val json = a.exportarBackupJson()
        val otroStore = MemoriaPrefsStore()
        val b = Almacen(otroStore)
        assertTrue(b.importarBackupJson(json))
        assertEquals(a.radares(), b.radares())
        assertEquals(a.busqueda, b.busqueda)
        assertEquals(a.filtros, b.filtros)
        assertEquals(a.favoritos(), b.favoritos())
        assertEquals(a.chollos().toString(), b.chollos().toString())
        assertEquals(a.notifSonido, b.notifSonido)
        assertEquals(a.notifVibracion, b.notifVibracion)
        assertEquals(a.soloChollosConfirmados, b.soloChollosConfirmados)
        // y la re-exportación es idéntica salvo la fecha
        fun sinFecha(s: String) = JSONObject(s).apply { remove("fecha") }.toString()
        assertEquals(sinFecha(json), sinFecha(b.exportarBackupJson()))
    }

    @Test fun importarBorraVistosDeRadaresQueDesaparecen() {
        poblar()
        val json = a.exportarBackupJson()
        a.guardarRadar(radar("r2"))
        a.guardarVistos("r2", JSONObject().put("x", visto(1.0)))
        assertTrue(a.importarBackupJson(json))
        assertTrue(a.radares().none { it.id == "r2" })
        assertEquals(0, a.vistos("r2").length())
    }

    private fun mutar(json: String, f: (JSONObject) -> Unit): String = JSONObject(json).also(f).toString()

    @Test fun importarRechazaAtomicamente() {
        poblar()
        val json = a.exportarBackupJson()
        val r0 = { o: JSONObject -> o.getJSONArray("radares").getJSONObject(0) }
        val malos = listOf(
            "{corrupto",
            "",
            "[]",
            mutar(json) { it.put("version", 99) },
            mutar(json) { it.put("version", "1") },
            mutar(json) { it.remove("fecha") },
            mutar(json) { it.put("radares", JSONArray()) },
            mutar(json) { r0(it).put("nombre", "") },
            mutar(json) { r0(it).getJSONObject("busqueda").put("ciudad", "Atlantis") },
            mutar(json) { r0(it).getJSONObject("busqueda").put("radio", 0) },
            mutar(json) { r0(it).getJSONObject("busqueda").put("min", 500) },
            mutar(json) { r0(it).getJSONObject("filtros").put("desde", 25) },
            mutar(json) { r0(it).getJSONObject("filtros").put("desc", 1) },
            mutar(json) { r0(it).put("activa", "si") },
            mutar(json) { val arr = it.getJSONArray("radares"); arr.put(JSONObject(arr.getJSONObject(1).toString())) },
            mutar(json) {
                val arr = it.getJSONArray("radares")
                for (i in 0 until 7) arr.put(JSONObject(arr.getJSONObject(1).toString()).put("id", "x$i").put("nombre", "n$i")
                    .put("busqueda", arr.getJSONObject(1).getJSONObject("busqueda").let { b -> JSONObject(b.toString()).put("producto", "p$i") }))
            },
            mutar(json) { it.put("favoritos", JSONArray().put("javascript:alert(1)")) },
            mutar(json) { it.getJSONArray("chollos").getJSONObject(0).put("url", "javascript:alert(1)") },
            mutar(json) { it.getJSONArray("chollos").getJSONObject(0).put("img", "data:x") },
            mutar(json) { it.getJSONArray("chollos").getJSONObject(0).put("imgs", JSONArray().put("ftp://x")) },
            mutar(json) { it.getJSONArray("chollos").getJSONObject(0).put("precio", "NaN") },
            mutar(json) { it.getJSONArray("chollos").getJSONObject(0).put("histPrecios", JSONArray().put(JSONArray().put(1))) },
            mutar(json) { val c = it.getJSONArray("chollos"); for (i in 0 until 50) c.put(c.getJSONObject(0)) },
            mutar(json) { it.put("notif", JSONObject().put("sonido", true)) },
        )
        // El JSON en texto con NaN literal también debe rechazarse
        val conNaN = json.replaceFirst(Regex("\"precio\": [0-9.]+"), "\"precio\": NaN")
        // Cambiamos el estado actual para detectar cualquier aplicación parcial
        a.guardarVistos("r1", JSONObject().put("x", visto(1.0)))
        a.guardarVistos(JSONObject().put("y", visto(1.0)))
        val antes = store.copia()
        (malos + conNaN).forEachIndexed { i, m ->
            assertFalse("caso $i debería rechazarse", a.importarBackupJson(m))
            assertEquals("caso $i cambió el estado", antes, store.copia())
        }
        assertTrue(a.importarBackupJson(json))
    }
}
