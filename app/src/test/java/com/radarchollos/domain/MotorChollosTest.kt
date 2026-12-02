package com.radarchollos.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotorChollosTest {

    private val busqueda = Busqueda(
        producto = "ps5",
        ciudad = CIUDADES[0],
        radioKm = 30,
        precioMin = 100.0,
        precioMax = 350.0,
    )

    private fun anuncio(
        precio: Double = 250.0,
        titulo: String = "PS5 Slim con mando",
        descripcion: String = "En perfecto estado, poco uso",
        reservado: Boolean = false,
        vendido: Boolean = false,
    ) = Anuncio(
        id = "item-1",
        titulo = titulo,
        descripcion = descripcion,
        precio = precio,
        url = "https://es.wallapop.com/item/ps5-slim-1",
        reservado = reservado,
        vendido = vendido,
    )

    // --- MotorChollos.mediana ---

    @Test
    fun medianaVaciaDevuelveCero() {
        assertEquals(0.0, MotorChollos.mediana(emptyList()), 0.0001)
    }

    @Test
    fun medianaUnElemento() {
        assertEquals(275.0, MotorChollos.mediana(listOf(275.0)), 0.0001)
    }

    @Test
    fun medianaImparDesordenada() {
        assertEquals(300.0, MotorChollos.mediana(listOf(450.0, 200.0, 300.0, 500.0, 250.0)), 0.0001)
    }

    @Test
    fun medianaParDesordenada() {
        assertEquals(275.0, MotorChollos.mediana(listOf(400.0, 200.0, 300.0, 250.0)), 0.0001)
    }

    // --- MotorChollos.referencia ---

    @Test
    fun referenciaInsuficientesMuestrasDevuelveNull() {
        val historial = List(MotorChollos.MIN_MUESTRAS - 1) { 350.0 }
        assertNull(MotorChollos.referencia(historial, busqueda))
    }

    @Test
    fun referenciaFiltraInvalidosYOutliers() {
        val historial = listOf(
            Double.NaN,
            Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY,
            50.0,          // < precioMin (100)
            2000.0,        // > precioMax * 3 (1050)
            300.0, 310.0, 320.0, 330.0, 340.0,
            350.0, 360.0, 370.0, 380.0, 390.0,
        )
        assertEquals(345.0, MotorChollos.referencia(historial, busqueda)!!, 0.0001)
    }

    @Test
    fun referenciaRecortaExtremosConVeinteOMasMuestras() {
        val historial = mutableListOf(100.0, 1000.0) // extremos dentro del rango [100, 1050]
        repeat(18) { historial.add(400.0) }
        assertEquals(400.0, MotorChollos.referencia(historial, busqueda)!!, 0.0001)
    }

    // --- MotorChollos.evaluar ---

    @Test
    fun evaluarDescartaPrecioAbsurdoONoFinito() {
        assertEquals(Veredicto.Descartado("precio absurdo"), MotorChollos.evaluar(busqueda, anuncio(precio = 99.99), emptyList()))
        assertEquals(Veredicto.Descartado("precio absurdo"), MotorChollos.evaluar(busqueda, anuncio(precio = Double.NaN), emptyList()))
        assertEquals(Veredicto.Descartado("precio absurdo"), MotorChollos.evaluar(busqueda, anuncio(precio = Double.POSITIVE_INFINITY), emptyList()))
    }

    @Test
    fun evaluarDescartaVendidoYReservado() {
        assertEquals(Veredicto.Descartado("vendido"), MotorChollos.evaluar(busqueda, anuncio(vendido = true), emptyList()))
        assertEquals(Veredicto.Descartado("reservado"), MotorChollos.evaluar(busqueda, anuncio(reservado = true), emptyList()))
    }

    @Test
    fun evaluarDescartaTrampasConAcentosYMayusculas() {
        val casosTitulo = listOf(
            "Solo caja vacía PS5",
            "RÉPLICA exacta",
            "Imitación de consola",
            "PS5 averiada para piezas",
            "Alquiler PS5 fin de semana",
            "Consola bloqueada",
        )
        for (titulo in casosTitulo) {
            assertEquals(
                "Debería descartar: $titulo",
                Veredicto.Descartado("anuncio trampa"),
                MotorChollos.evaluar(busqueda, anuncio(titulo = titulo), emptyList()),
            )
        }
        assertEquals(
            Veredicto.Descartado("anuncio trampa"),
            MotorChollos.evaluar(busqueda, anuncio(descripcion = "Ojo: no funciona el lector"), emptyList()),
        )
    }

    @Test
    fun evaluarDetectaCholloConHistorialSuficiente() {
        val historial = List(12) { 400.0 }
        val veredicto = MotorChollos.evaluar(busqueda, anuncio(precio = 280.0), historial)
        assertTrue(veredicto is Veredicto.Chollo)
        val chollo = veredicto as Veredicto.Chollo
        assertEquals(400.0, chollo.referencia, 0.0001)
        assertEquals(30, chollo.ahorroPct)
    }

    @Test
    fun evaluarDetectaCholloEnElLimiteExactoDelDescuento() {
        val historial = List(10) { 400.0 }
        // 400 * (1 - 0.25) = 300.0
        val veredicto = MotorChollos.evaluar(busqueda, anuncio(precio = 300.0), historial)
        assertEquals(Veredicto.Chollo(400.0, 25), veredicto)
    }

    @Test
    fun evaluarDevuelveBajoMaximoSinHistorialSuficiente() {
        val historial = List(5) { 400.0 }
        assertEquals(Veredicto.BajoMaximo, MotorChollos.evaluar(busqueda, anuncio(precio = 350.0), historial))
    }

    @Test
    fun evaluarDevuelveNormalSiSuperaPrecioMaximo() {
        val historial = List(12) { 600.0 }
        // Aunque 400 sea un 33% más barato que 600, supera precioMax (350)
        assertEquals(Veredicto.Normal, MotorChollos.evaluar(busqueda, anuncio(precio = 400.0), historial))
    }

    @Test
    fun evaluarDevuelveNormalSiDescuentoEsInsuficiente() {
        val historial = List(12) { 400.0 }
        // 320 es solo 20% de descuento (< 25%)
        assertEquals(Veredicto.Normal, MotorChollos.evaluar(busqueda, anuncio(precio = 320.0), historial))
    }

    // --- MotorChollos.esBajadaSignificativa ---

    @Test
    fun bajadaSignificativaAceptaDescuentoMayorOIgualAlCincoPorCientoYUnEuro() {
        assertTrue(MotorChollos.esBajadaSignificativa(200.0, 190.0)) // -10€ (-5%)
        assertTrue(MotorChollos.esBajadaSignificativa(20.0, 19.0))   // -1€ (-5%)
    }

    @Test
    fun bajadaSignificativaRechazaBajadasPequenasOInvalidas() {
        assertFalse(MotorChollos.esBajadaSignificativa(200.0, 195.0)) // -2.5%
        assertFalse(MotorChollos.esBajadaSignificativa(10.0, 9.2))    // -0.8€ (< 1€)
        assertFalse(MotorChollos.esBajadaSignificativa(100.0, 100.0)) // igual
        assertFalse(MotorChollos.esBajadaSignificativa(100.0, 110.0)) // subida
        assertFalse(MotorChollos.esBajadaSignificativa(0.0, 0.0))
        assertFalse(MotorChollos.esBajadaSignificativa(Double.NaN, 100.0))
        assertFalse(MotorChollos.esBajadaSignificativa(100.0, Double.NaN))
    }

    // --- Filtros de usuario en evaluar ---

    private val historial200 = List(10) { 200.0 }

    @Test
    fun evaluarConTresArgumentosSigueIgual() {
        assertEquals(
            MotorChollos.evaluar(busqueda, anuncio(precio = 140.0), historial200),
            MotorChollos.evaluar(busqueda, anuncio(precio = 140.0), historial200, ConfigFiltros()),
        )
    }

    @Test
    fun evaluarDescartaPorPalabraExcluida() {
        val f = ConfigFiltros(palabrasExcluidas = listOf("slim"))
        val v = MotorChollos.evaluar(busqueda, anuncio(precio = 140.0), historial200, f)
        assertTrue(v is Veredicto.Descartado)
        assertTrue((v as Veredicto.Descartado).motivo.contains("slim"))
    }

    @Test
    fun evaluarDescartaSiFaltaPalabraRequerida() {
        val f = ConfigFiltros(palabrasRequeridas = listOf("pro"))
        assertTrue(MotorChollos.evaluar(busqueda, anuncio(precio = 140.0), historial200, f) is Veredicto.Descartado)
    }

    @Test
    fun trampaTienePrioridadSobreFiltrosUsuario() {
        val f = ConfigFiltros(palabrasExcluidas = listOf("mando"))
        val v = MotorChollos.evaluar(busqueda, anuncio(precio = 140.0, titulo = "PS5 rota con mando"), historial200, f)
        assertEquals(Veredicto.Descartado("anuncio trampa"), v)
    }

    @Test
    fun descuentoPersonalizadoCambiaElUmbral() {
        // referencia 200: con 25 % el umbral es 150; con 40 %, 120
        val a = anuncio(precio = 140.0)
        assertTrue(MotorChollos.evaluar(busqueda, a, historial200) is Veredicto.Chollo)
        assertEquals(Veredicto.Normal, MotorChollos.evaluar(busqueda, a, historial200, ConfigFiltros(descuentoMinimoPct = 40)))
        assertTrue(MotorChollos.evaluar(busqueda, anuncio(precio = 170.0), historial200, ConfigFiltros(descuentoMinimoPct = 10)) is Veredicto.Chollo)
    }

    // --- resumenMercado ---

    @Test
    fun resumenMercadoFiltraComoReferencia() {
        // fuera: NaN, < precioMin (100) y > 3×precioMax (1050)
        val h = List(10) { 200.0 } + listOf(Double.NaN, 50.0, 2000.0)
        val r = MotorChollos.resumenMercado(h, busqueda)
        assertEquals(10, r.muestras)
        assertTrue(r.calibrado)
        assertEquals(200.0, r.mediana!!, 0.0001)
        assertEquals(MotorChollos.referencia(h, busqueda)!!, r.mediana!!, 0.0001)
        assertEquals(150.0, r.umbralChollo!!, 0.0001)
    }

    @Test
    fun resumenMercadoRecortaExtremosCon20Muestras() {
        val h = (1..20).map { 100.0 + it * 10 } // 110..300
        val r = MotorChollos.resumenMercado(h, busqueda, ConfigFiltros(descuentoMinimoPct = 40))
        assertEquals(18, r.muestras)
        assertEquals(MotorChollos.referencia(h, busqueda)!!, r.mediana!!, 0.0001)
        assertEquals(r.mediana!! * 0.6, r.umbralChollo!!, 0.0001)
    }

    @Test
    fun resumenMercadoSinCalibrar() {
        val r = MotorChollos.resumenMercado(listOf(200.0, 220.0), busqueda)
        assertEquals(2, r.muestras)
        assertEquals(20, r.progresoCalibracionPct)
        assertEquals(null, r.umbralChollo)
    }

    @Test
    fun anuncioTieneImagenesVaciasPorDefecto() {
        assertTrue(anuncio().imagenes.isEmpty())
    }
}
