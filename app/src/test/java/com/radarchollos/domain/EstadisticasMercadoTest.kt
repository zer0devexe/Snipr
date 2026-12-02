package com.radarchollos.domain

import com.radarchollos.domain.EstadisticasMercado.ahorroEnEuros
import com.radarchollos.domain.EstadisticasMercado.calcularResumenMercado
import com.radarchollos.domain.EstadisticasMercado.clasificarChollo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EstadisticasMercadoTest {

    @Test fun resumen_vacio() {
        val r = calcularResumenMercado(emptyList())
        assertEquals(0, r.muestras)
        assertNull(r.minimo); assertNull(r.maximo); assertNull(r.mediana)
        assertNull(r.percentil25); assertNull(r.percentil75); assertNull(r.umbralChollo)
        assertFalse(r.calibrado)
        assertEquals(0, r.progresoCalibracionPct)
    }

    @Test fun resumen_ignoraNoValidos() {
        val r = calcularResumenMercado(listOf(Double.NaN, Double.POSITIVE_INFINITY, 0.0, -5.0, 100.0))
        assertEquals(1, r.muestras)
        assertEquals(100.0, r.mediana!!, 1e-9)
    }

    @Test fun resumen_sinCalibrar_daEstadisticasPeroNoUmbral() {
        val r = calcularResumenMercado(listOf(300.0, 100.0, 200.0))
        assertEquals(3, r.muestras)
        assertEquals(100.0, r.minimo!!, 1e-9)
        assertEquals(300.0, r.maximo!!, 1e-9)
        assertEquals(200.0, r.mediana!!, 1e-9)
        assertEquals(150.0, r.percentil25!!, 1e-9)
        assertEquals(250.0, r.percentil75!!, 1e-9)
        assertNull(r.umbralChollo)
        assertFalse(r.calibrado)
        assertEquals(30, r.progresoCalibracionPct)
    }

    @Test fun resumen_calibrado() {
        val precios = (1..10).map { it * 100.0 } // 100..1000
        val r = calcularResumenMercado(precios)
        assertTrue(r.calibrado)
        assertEquals(100, r.progresoCalibracionPct)
        assertEquals(550.0, r.mediana!!, 1e-9)
        assertEquals(325.0, r.percentil25!!, 1e-9)
        assertEquals(775.0, r.percentil75!!, 1e-9)
        assertEquals(412.5, r.umbralChollo!!, 1e-9)
    }

    @Test fun resumen_descuentoPersonalizadoYNormalizado() {
        val precios = List(10) { 200.0 }
        assertEquals(120.0, calcularResumenMercado(precios, descuentoMinimoPct = 40).umbralChollo!!, 1e-9)
        assertEquals(40.0, calcularResumenMercado(precios, descuentoMinimoPct = 99).umbralChollo!!, 1e-9)
    }

    @Test fun resumen_minimoMuestrasPersonalizado() {
        val r = calcularResumenMercado(listOf(1.0, 2.0), minimoMuestras = 4)
        assertEquals(50, r.progresoCalibracionPct)
        assertTrue(calcularResumenMercado(listOf(1.0), minimoMuestras = 0).calibrado)
    }

    @Test fun resumen_progresoNoPasaDe100() {
        assertEquals(100, calcularResumenMercado(List(50) { 10.0 }).progresoCalibracionPct)
    }

    @Test fun resumen_ordenIndiferente() {
        assertEquals(
            calcularResumenMercado(listOf(5.0, 1.0, 3.0)),
            calcularResumenMercado(setOf(1.0, 3.0, 5.0)),
        )
    }

    @Test fun clasificar_umbralesPorDefecto() {
        assertEquals(NivelChollo.NORMAL, clasificarChollo(24))
        assertEquals(NivelChollo.CHOLLO, clasificarChollo(25))
        assertEquals(NivelChollo.CHOLLO, clasificarChollo(29))
        assertEquals(NivelChollo.MUY_BUENO, clasificarChollo(30))
        assertEquals(NivelChollo.MUY_BUENO, clasificarChollo(39))
        assertEquals(NivelChollo.INCREIBLE, clasificarChollo(40))
        assertEquals(NivelChollo.NORMAL, clasificarChollo(-10))
    }

    @Test fun clasificar_descuentoPersonalizado() {
        assertEquals(NivelChollo.NORMAL, clasificarChollo(14, 15))
        assertEquals(NivelChollo.CHOLLO, clasificarChollo(15, 15))
        assertEquals(NivelChollo.MUY_BUENO, clasificarChollo(20, 15))
        assertEquals(NivelChollo.INCREIBLE, clasificarChollo(30, 15))
    }

    @Test fun ahorro() {
        assertEquals(100.0, ahorroEnEuros(300.0, 400.0), 1e-9)
        assertEquals(33.33, ahorroEnEuros(66.67, 100.0), 1e-9)
        assertEquals(-50.0, ahorroEnEuros(150.0, 100.0), 1e-9)
        assertEquals(0.0, ahorroEnEuros(100.0, 100.0), 1e-9)
    }
}
