package com.radarchollos.domain

import com.radarchollos.domain.FiltrosUsuario.cumpleFiltrosTexto
import com.radarchollos.domain.FiltrosUsuario.estaEnPausaNocturna
import com.radarchollos.domain.FiltrosUsuario.factorUmbralChollo
import com.radarchollos.domain.FiltrosUsuario.normalizarDescuentoPct
import com.radarchollos.domain.FiltrosUsuario.normalizarHora
import com.radarchollos.domain.FiltrosUsuario.parsearPalabras
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FiltrosUsuarioTest {

    @Test fun parsearPalabras_separaNormalizaYDeduplica() {
        assertEquals(listOf("ps5", "edicion digital", "mando"),
            parsearPalabras(" PS5 , Edición  Digital\nmando;ps5,\r\n ,MANDO "))
    }

    @Test fun parsearPalabras_vacio() {
        assertEquals(emptyList<String>(), parsearPalabras(""))
        assertEquals(emptyList<String>(), parsearPalabras(" , \n ;"))
    }

    @Test fun normalizarDescuento_limites() {
        assertEquals(5, normalizarDescuentoPct(0))
        assertEquals(5, normalizarDescuentoPct(-10))
        assertEquals(25, normalizarDescuentoPct(25))
        assertEquals(80, normalizarDescuentoPct(80))
        assertEquals(80, normalizarDescuentoPct(95))
    }

    @Test fun normalizarHora_limites() {
        assertEquals(0, normalizarHora(-1))
        assertEquals(13, normalizarHora(13))
        assertEquals(23, normalizarHora(24))
    }

    @Test fun filtros_sinPalabras_pasa() {
        assertNull(cumpleFiltrosTexto("PS5", "", ConfigFiltros()))
    }

    @Test fun filtros_excluidaConTildesYMayusculas() {
        val c = ConfigFiltros(palabrasExcluidas = listOf("edicion digital"))
        assertNotNull(cumpleFiltrosTexto("PS5 EDICIÓN Digital", "", c))
        assertNull(cumpleFiltrosTexto("PS5 estándar", "con lector", c))
    }

    @Test fun filtros_excluidaEnDescripcion() {
        val c = ConfigFiltros(palabrasExcluidas = listOf("mando"))
        val motivo = cumpleFiltrosTexto("PS5", "Sin mando", c)
        assertTrue(motivo!!.contains("mando"))
    }

    @Test fun filtros_palabraCompleta_noTrozos() {
        val c = ConfigFiltros(palabrasExcluidas = listOf("caja"))
        assertNull(cumpleFiltrosTexto("PS5 con cajas de juegos", "", c))
        assertNotNull(cumpleFiltrosTexto("PS5 con caja", "", c))
    }

    @Test fun filtros_requeridas_todasDebenEstar() {
        val c = ConfigFiltros(palabrasRequeridas = listOf("ps5", "lector"))
        assertNull(cumpleFiltrosTexto("PS5 slim", "con lector de discos", c))
        assertTrue(cumpleFiltrosTexto("PS5 slim", "digital", c)!!.contains("lector"))
    }

    @Test fun filtros_excluidaTienePrioridad() {
        val c = ConfigFiltros(palabrasRequeridas = listOf("ps5"), palabrasExcluidas = listOf("rota"))
        assertTrue(cumpleFiltrosTexto("PS5 rota", "", c)!!.contains("excluida"))
    }

    @Test fun filtros_palabrasVaciasSeIgnoran() {
        val c = ConfigFiltros(palabrasRequeridas = listOf(" "), palabrasExcluidas = listOf(""))
        assertNull(cumpleFiltrosTexto("PS5", "", c))
    }

    @Test fun pausa_rangoNormal() {
        val c = ConfigFiltros(pausaDesdeHora = 2, pausaHastaHora = 7)
        assertFalse(estaEnPausaNocturna(1, c))
        assertTrue(estaEnPausaNocturna(2, c))
        assertTrue(estaEnPausaNocturna(6, c))
        assertFalse(estaEnPausaNocturna(7, c))
        assertFalse(estaEnPausaNocturna(15, c))
    }

    @Test fun pausa_cruzaMedianoche() {
        val c = ConfigFiltros(pausaDesdeHora = 23, pausaHastaHora = 7)
        assertTrue(estaEnPausaNocturna(23, c))
        assertTrue(estaEnPausaNocturna(0, c))
        assertTrue(estaEnPausaNocturna(6, c))
        assertFalse(estaEnPausaNocturna(7, c))
        assertFalse(estaEnPausaNocturna(22, c))
        assertFalse(estaEnPausaNocturna(12, c))
    }

    @Test fun pausa_inicioIgualFin_nuncaPausa() {
        val c = ConfigFiltros(pausaDesdeHora = 3, pausaHastaHora = 3)
        for (h in 0..23) assertFalse(estaEnPausaNocturna(h, c))
    }

    @Test fun pausa_desactivada() {
        val c = ConfigFiltros(pausaNocturnaActiva = false)
        for (h in 0..23) assertFalse(estaEnPausaNocturna(h, c))
    }

    @Test fun pausa_horasFueraDeRangoSeNormalizan() {
        val c = ConfigFiltros(pausaDesdeHora = 22, pausaHastaHora = 30) // → 22..23
        assertTrue(estaEnPausaNocturna(22, c))
        assertFalse(estaEnPausaNocturna(23, c))
        assertTrue(estaEnPausaNocturna(-3, ConfigFiltros(pausaDesdeHora = 0, pausaHastaHora = 2)))
    }

    @Test fun factorUmbral() {
        assertEquals(0.75, factorUmbralChollo(ConfigFiltros()), 1e-9)
        assertEquals(0.60, factorUmbralChollo(ConfigFiltros(descuentoMinimoPct = 40)), 1e-9)
        assertEquals(0.95, factorUmbralChollo(ConfigFiltros(descuentoMinimoPct = 1)), 1e-9)
        assertEquals(0.20, factorUmbralChollo(ConfigFiltros(descuentoMinimoPct = 99)), 1e-9)
    }
}
