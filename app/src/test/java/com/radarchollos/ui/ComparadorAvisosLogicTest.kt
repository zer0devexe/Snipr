package com.radarchollos.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComparadorAvisosLogicTest {
    @Test fun precioYDescuentoPuedenTenerGanadoresDistintos() {
        val primera = ValoresComparacion(200.0, 250.0, 20)
        val segunda = ValoresComparacion(225.0, 450.0, 50)
        assertEquals(GanadoresComparacion(precio = 0, ahorro = 1), compararAvisos(primera, segunda))
        assertEquals(225.0, requireNotNull(segunda.ahorroEuros), 0.0)
    }

    @Test fun noOtorgaDistintivoSiHayEmpateODatosAusentes() {
        val oferta = ValoresComparacion(200.0, null, 25)
        assertEquals(GanadoresComparacion(null, null), compararAvisos(oferta, oferta))
        assertEquals(GanadoresComparacion(null, null), compararAvisos(oferta, ValoresComparacion(Double.NaN, 20.0, null)))
        assertNull(oferta.ahorroEuros)
        assertEquals(0.0, requireNotNull(ValoresComparacion(200.0, 150.0, null).ahorroEuros), 0.0)
    }

    @Test fun resumeLosAvisosSinContarValoresAusentesComoCeros() {
        val resumen = resumirAvisos(listOf(
            ValoresComparacion(240.0, null, 20),
            ValoresComparacion(180.0, null, 41),
            ValoresComparacion(null, null, null),
            ValoresComparacion(-1.0, null, 110),
        ))
        assertEquals(4, resumen.cantidad)
        assertEquals(180.0, requireNotNull(resumen.mejorPrecio), 0.0)
        assertEquals(30.5, requireNotNull(resumen.ahorroMedio), 0.0)
        assertEquals(ResumenAvisos(0, null, null), resumirAvisos(emptyList()))
    }

    @Test fun lasSeisPlantillasTienenRangosValidosYExclusionesUtiles() {
        assertEquals(6, plantillasBusqueda.size)
        assertEquals(6, plantillasBusqueda.map { it.producto }.toSet().size)
        assertTrue(plantillasBusqueda.all(PlantillaBusqueda::valida))
        assertFalse(plantillasBusqueda.first().copy(minimo = 200, maximo = 100).valida())
        assertFalse(plantillasBusqueda.first().copy(exclusiones = listOf("")).valida())
    }
}
