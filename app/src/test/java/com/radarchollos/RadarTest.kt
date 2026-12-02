package com.radarchollos

import com.radarchollos.domain.Veredicto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifica la fachada de compatibilidad en `com.radarchollos` usada por MainActivity y BootReceiver. */
class RadarTest {

    private val busqueda = Busqueda(
        producto = "ps5",
        ciudad = CIUDADES[0],
        radioKm = 30,
        precioMin = 100.0,
        precioMax = 350.0,
    )

    @Test
    fun fachadaReexportaModelosYDelegaEnMotorChollos() {
        val anuncio = Anuncio(
            id = "item-1",
            titulo = "PS5 Slim con mando",
            descripcion = "En perfecto estado",
            precio = 280.0,
            url = "https://es.wallapop.com/item/ps5-slim-1",
            reservado = false,
        )
        val historial = List(Radar.MIN_MUESTRAS) { 400.0 }

        assertEquals(300.0, Radar.mediana(listOf(400.0, 200.0, 300.0)), 0.0001)
        assertEquals(400.0, Radar.referencia(historial, busqueda)!!, 0.0001)
        assertEquals(Veredicto.Chollo(400.0, 30), Radar.evaluar(busqueda, anuncio, historial))
        assertTrue(Radar.esBajadaSignificativa(200.0, 180.0))
        assertEquals("", anuncio.imagenUrl)
        assertEquals(
            "https://cdn.wallapop.com/images/1.jpg",
            anuncio.copy(imagenUrl = "https://cdn.wallapop.com/images/1.jpg").imagenUrl,
        )
    }

    // --- Fachada con filtros ---

    @Test
    fun fachadaEvaluarAceptaFiltros() {
        val a = Anuncio("1", "PS5 slim", "", 140.0, "u", reservado = false)
        val h = List(10) { 200.0 }
        assertTrue(Radar.evaluar(busqueda, a, h) is Veredicto.Chollo)
        assertTrue(Radar.evaluar(busqueda, a, h, ConfigFiltros(palabrasExcluidas = listOf("slim"))) is Veredicto.Descartado)
    }

    @Test
    fun fachadaResumenMercado() {
        val r = Radar.resumenMercado(List(10) { 200.0 }, busqueda)
        assertTrue(r.calibrado)
        assertEquals(200.0, r.mediana!!, 0.0001)
    }

    @Test
    fun typealiasDeMultiBusqueda() {
        val r: RadarConfig = RadarConfig("x", "Consolas", busqueda)
        val d: com.radarchollos.domain.RadarConfig = r
        assertEquals("x", d.id)
        assertTrue(d.activa)
        val pp: PuntoPrecio = com.radarchollos.domain.PuntoPrecio(1L, 10.0)
        assertEquals(10.0, pp.precio, 0.0)
    }

    @Test
    fun typealiasDeSalud() {
        val m: MetricasSalud = com.radarchollos.domain.MetricasSalud(escaneosOk = 2)
        assertEquals(2, m.escaneosOk)
        val e: EstadoSalud = com.radarchollos.domain.EstadoSalud.FRENADO
        assertEquals("FRENADO", e.name)
    }
}
