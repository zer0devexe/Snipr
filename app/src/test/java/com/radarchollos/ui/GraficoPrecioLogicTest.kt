package com.radarchollos.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class GraficoPrecioLogicTest {
    @Test fun ordenaYConservaLaUltimaLecturaPorFecha() {
        val datos = normalizarEvolucion(listOf(
            20L to 95.0, -1L to 90.0, 10L to 110.0, 20L to 80.0,
            30L to Double.NaN, 40L to 0.0,
        ))
        assertEquals(listOf(10L to 110.0, 20L to 80.0), datos.puntos)
    }

    @Test fun calculaCaidaNetaRespectoAlPrecioInicial() {
        val datos = normalizarEvolucion(listOf(1L to 200.0, 2L to 140.0, 3L to 150.0))
        assertEquals(50.0, datos.bajada, 0.0)
        assertEquals(25, datos.porcentaje)
    }

    @Test fun sinDatosConUnPuntoOConPreciosIgualesNoHayCaida() {
        assertNull(normalizarEvolucion(emptyList()).inicial)
        val unPunto = normalizarEvolucion(listOf(1L to 12.0))
        assertEquals(unPunto.inicial, unPunto.actual)
        assertEquals(0, unPunto.porcentaje)
        val iguales = normalizarEvolucion(listOf(1L to 12.0, 2L to 12.0))
        assertEquals(0.0, iguales.bajada, 0.0)
        assertEquals(0, iguales.porcentaje)
    }

    @Test fun unaSubidaNoSeMuestraComoCaida() {
        val datos = normalizarEvolucion(listOf(1L to 10.0, 2L to 15.0))
        assertEquals(0.0, datos.bajada, 0.0)
        assertEquals(0, datos.porcentaje)
    }

    @Test fun formateaEurosConSeparadorLocalYSinCerosDecimalesInnecesarios() {
        val locale = Locale.forLanguageTag("es-ES")
        fun normalizarEspacio(valor: String) = valor.replace('\u00a0', ' ').replace('\u202f', ' ')
        assertEquals("12,5 €", normalizarEspacio(formatearPrecioGrafico(12.5, locale)))
        assertEquals("12 €", normalizarEspacio(formatearPrecioGrafico(12.0, locale)))
    }
}
