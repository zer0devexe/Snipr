package com.radarchollos.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaludRadarTest {
    private val MIN = 60_000L
    private val T = 1_000_000_000L

    // --- tasaExitoPct ---

    @Test fun tasaSinIntentosEs100() = assertEquals(100, SaludRadar.tasaExitoPct(MetricasSalud()))

    @Test fun tasaTodoOk() = assertEquals(100, SaludRadar.tasaExitoPct(MetricasSalud(escaneosOk = 5)))

    @Test fun tasaTodoError() = assertEquals(0, SaludRadar.tasaExitoPct(MetricasSalud(erroresRed = 3, bloqueos429 = 2)))

    @Test fun tasaRedondea() {
        assertEquals(67, SaludRadar.tasaExitoPct(MetricasSalud(escaneosOk = 2, erroresRed = 1)))
        assertEquals(33, SaludRadar.tasaExitoPct(MetricasSalud(escaneosOk = 1, bloqueos429 = 2)))
        assertEquals(50, SaludRadar.tasaExitoPct(MetricasSalud(escaneosOk = 1, erroresRed = 1)))
        assertEquals(98, SaludRadar.tasaExitoPct(MetricasSalud(escaneosOk = 98, erroresRed = 2)))
    }

    @Test fun tasaConValoresGrandesNoDesborda() {
        val m = MetricasSalud(escaneosOk = Int.MAX_VALUE, erroresRed = Int.MAX_VALUE)
        assertEquals(50, SaludRadar.tasaExitoPct(m))
    }

    @Test fun tasaIgnoraNegativos() = assertEquals(100, SaludRadar.tasaExitoPct(MetricasSalud(escaneosOk = 1, erroresRed = -5)))

    // --- estado ---

    @Test fun estadoSinDatosOptimo() = assertEquals(EstadoSalud.OPTIMO, SaludRadar.estado(MetricasSalud(), T))

    @Test fun estadoOptimoTrasExito() {
        val m = SaludRadar.conExito(MetricasSalud(), 10, 0, 0, T)
        assertEquals(EstadoSalud.OPTIMO, SaludRadar.estado(m, T + 5 * MIN))
    }

    @Test fun frenadoBordesVentana() {
        val m = SaludRadar.conError(MetricasSalud(), "429", true, T)
        assertEquals(EstadoSalud.FRENADO, SaludRadar.estado(m, T))
        assertEquals(EstadoSalud.FRENADO, SaludRadar.estado(m, T + SaludRadar.VENTANA_FRENADO_MS))
        assertEquals(EstadoSalud.AVISO, SaludRadar.estado(m, T + SaludRadar.VENTANA_FRENADO_MS + 1))
        assertEquals(EstadoSalud.FRENADO, SaludRadar.estado(m, T - MIN)) // reloj hacia atrás
    }

    @Test fun exitoTrasBloqueoVuelveAOptimo() {
        var m = SaludRadar.conError(MetricasSalud(), "429", true, T)
        m = SaludRadar.conExito(m, 1, 0, 0, T + MIN)
        assertEquals(0, m.bloqueosSeguidos)
        assertEquals(EstadoSalud.OPTIMO, SaludRadar.estado(m, T + 2 * MIN))
    }

    @Test fun bloqueoTrasErrorDeRedSigueFrenado() {
        var m = SaludRadar.conError(MetricasSalud(), "429", true, T)
        m = SaludRadar.conError(m, "Sin conexión", false, T + MIN)
        assertEquals(EstadoSalud.FRENADO, SaludRadar.estado(m, T + 2 * MIN))
    }

    @Test fun erroresSeguidosBorde() {
        var m = SaludRadar.conExito(MetricasSalud(), 1, 0, 0, T)
        m = SaludRadar.conError(m, "x", false, T)
        m = SaludRadar.conError(m, "x", false, T)
        assertEquals(EstadoSalud.OPTIMO, SaludRadar.estado(m, T))
        m = SaludRadar.conError(m, "x", false, T)
        assertEquals(EstadoSalud.AVISO, SaludRadar.estado(m, T))
    }

    @Test fun tasaBajaConSuficientesIntentos() {
        val baja = MetricasSalud(escaneosOk = 7, erroresRed = 3, ultimoExitoMs = T)
        assertEquals(EstadoSalud.AVISO, SaludRadar.estado(baja, T))
        val justa = MetricasSalud(escaneosOk = 8, erroresRed = 2, ultimoExitoMs = T)
        assertEquals(EstadoSalud.OPTIMO, SaludRadar.estado(justa, T))
        val pocos = MetricasSalud(escaneosOk = 1, erroresRed = 2, ultimoExitoMs = T)
        assertEquals(EstadoSalud.OPTIMO, SaludRadar.estado(pocos, T))
    }

    @Test fun sinExitoHaceMuchoBorde() {
        val m = MetricasSalud(escaneosOk = 1, ultimoExitoMs = T)
        assertEquals(EstadoSalud.OPTIMO, SaludRadar.estado(m, T + SaludRadar.SIN_EXITO_AVISO_MS))
        assertEquals(EstadoSalud.AVISO, SaludRadar.estado(m, T + SaludRadar.SIN_EXITO_AVISO_MS + 1))
    }

    // --- backoff ---

    private fun bloqueo(i: Int, r: Int? = null) = SaludRadar.calcularBackoffMs(i, r, true)
    private fun red(i: Int, r: Int? = null) = SaludRadar.calcularBackoffMs(i, r, false)

    @Test fun backoffBloqueoTabla() {
        val esperado = mapOf(-5 to 10, 0 to 10, 1 to 10, 2 to 20, 3 to 40, 4 to 60, 5 to 60, 31 to 60, 32 to 60, Int.MAX_VALUE to 60)
        esperado.forEach { (i, min) -> assertEquals("intento $i", min * MIN, bloqueo(i)) }
    }

    @Test fun backoffRedTabla() {
        val esperado = mapOf(-1 to 2, 0 to 2, 1 to 2, 2 to 4, 3 to 6, 4 to 8, 5 to 10, 6 to 10, 100 to 10, Int.MAX_VALUE to 10)
        esperado.forEach { (i, min) -> assertEquals("intento $i", min * MIN, red(i)) }
    }

    @Test fun retryAfterMayorManda() {
        assertEquals(900_000L, bloqueo(1, 900))
        assertEquals(7_200_000L, bloqueo(4, 7200))
        assertEquals(Int.MAX_VALUE * 1_000L, bloqueo(1, Int.MAX_VALUE))
    }

    @Test fun retryAfterMenorIgualNuloOCeroNoManda() {
        assertEquals(10 * MIN, bloqueo(1, 60))
        assertEquals(10 * MIN, bloqueo(1, 600))
        assertEquals(20 * MIN, bloqueo(2, null))
        assertEquals(20 * MIN, bloqueo(2, 0))
        assertEquals(20 * MIN, bloqueo(2, -30))
    }

    @Test fun retryAfterIgnoradoEnRed() = assertEquals(2 * MIN, red(1, 9999))

    // --- conExito / conError ---

    @Test fun conExitoAcumulaYResetea() {
        val previo = MetricasSalud(escaneosOk = 1, anunciosEvaluados = 10, trampasDescartadas = 1, chollosDetectados = 1,
            erroresSeguidos = 4, bloqueosSeguidos = 2, ultimoError = "x", ultimoErrorMs = 5L)
        val m = SaludRadar.conExito(previo, 40, 3, 2, T)
        assertEquals(2, m.escaneosOk)
        assertEquals(50, m.anunciosEvaluados)
        assertEquals(4, m.trampasDescartadas)
        assertEquals(3, m.chollosDetectados)
        assertEquals(T, m.ultimoExitoMs)
        assertEquals(0, m.erroresSeguidos)
        assertEquals(0, m.bloqueosSeguidos)
        assertEquals("x", m.ultimoError) // el último error se conserva como histórico
    }

    @Test fun conExitoIgnoraNegativosYSatura() {
        val m = SaludRadar.conExito(MetricasSalud(anunciosEvaluados = Int.MAX_VALUE - 1), 5, -3, -1, T)
        assertEquals(Int.MAX_VALUE, m.anunciosEvaluados)
        assertEquals(0, m.trampasDescartadas)
        assertEquals(0, m.chollosDetectados)
    }

    @Test fun conErrorRed() {
        val m = SaludRadar.conError(MetricasSalud(), "Sin conexión", false, T)
        assertEquals(1, m.erroresRed)
        assertEquals(0, m.bloqueos429)
        assertEquals(1, m.erroresSeguidos)
        assertEquals(0, m.bloqueosSeguidos)
        assertEquals("Sin conexión", m.ultimoError)
        assertEquals(T, m.ultimoErrorMs)
        assertEquals(0L, m.ultimoBloqueoMs)
    }

    @Test fun conErrorBloqueo() {
        val m = SaludRadar.conError(SaludRadar.conError(MetricasSalud(), "a", true, T), "b", true, T + 1)
        assertEquals(2, m.bloqueos429)
        assertEquals(2, m.bloqueosSeguidos)
        assertEquals(2, m.erroresSeguidos)
        assertEquals(0, m.erroresRed)
        assertEquals(T + 1, m.ultimoBloqueoMs)
        assertEquals("b", m.ultimoError)
    }

    @Test fun conErrorTruncaMensaje() {
        val largo = "x".repeat(500)
        val m = SaludRadar.conError(MetricasSalud(), largo, false, T)
        assertEquals(SaludRadar.MAX_MENSAJE, m.ultimoError.length)
        assertTrue(m.ultimoError.endsWith("…"))
        assertEquals("a b", SaludRadar.truncar("  a\n\tb  "))
        assertEquals("x".repeat(120), SaludRadar.truncar("x".repeat(120)))
        assertEquals("", SaludRadar.truncar(""))
    }

    // --- resumen ---

    @Test fun miles() {
        assertEquals("0", SaludRadar.miles(0))
        assertEquals("999", SaludRadar.miles(999))
        assertEquals("1.234", SaludRadar.miles(1234))
        assertEquals("1.234.567", SaludRadar.miles(1_234_567))
        assertEquals("-1.000", SaludRadar.miles(-1000))
    }

    @Test fun resumenSinDatos() = assertEquals("Sin datos todavía", SaludRadar.resumen(MetricasSalud(), T))

    @Test fun resumenOptimo() {
        val m = MetricasSalud(escaneosOk = 98, erroresRed = 2, anunciosEvaluados = 1234, ultimoExitoMs = T)
        assertEquals("Óptimo · 98 % éxito · 1.234 anuncios", SaludRadar.resumen(m, T))
    }

    @Test fun resumenFrenado() {
        val m = SaludRadar.conError(MetricasSalud(escaneosOk = 3), "429", true, T)
        assertEquals("Frenado por Wallapop · hace 5 min · 75 % éxito", SaludRadar.resumen(m, T + 5 * MIN))
        assertEquals("Frenado por Wallapop · ahora mismo · 75 % éxito", SaludRadar.resumen(m, T))
    }

    @Test fun resumenAvisoErrores() {
        var m = MetricasSalud(escaneosOk = 100, ultimoExitoMs = T)
        repeat(3) { m = SaludRadar.conError(m, "x", false, T) }
        assertEquals("Con incidencias · 3 errores seguidos · 97 % éxito", SaludRadar.resumen(m, T))
    }

    @Test fun resumenAvisoSinExito() {
        val m = MetricasSalud(escaneosOk = 1, ultimoExitoMs = T)
        assertEquals("Con incidencias · último éxito hace 2 h · 100 % éxito", SaludRadar.resumen(m, T + 125 * MIN))
    }

    @Test fun resumenAvisoTasaBaja() {
        val m = MetricasSalud(escaneosOk = 5, erroresRed = 5, ultimoExitoMs = T)
        assertEquals("Con incidencias · tasa baja · 50 % éxito", SaludRadar.resumen(m, T))
    }
}
