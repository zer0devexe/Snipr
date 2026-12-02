package com.radarchollos.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiBusquedaTest {
    private fun b(prod: String = "ps5", ciudad: Int = 0, radio: Int = 30, min: Double = 100.0, max: Double = 300.0) =
        Busqueda(prod, CIUDADES[ciudad], radio, min, max)

    private fun r(id: String, nombre: String = "R$id", busq: Busqueda = b("prod$id"), activa: Boolean = true) =
        RadarConfig(id, nombre, busq, activa = activa)

    // --- validar ---

    @Test fun validaRadarCorrecto() = assertNull(MultiBusqueda.validar(emptyList(), r("1")))

    @Test fun nombreVacioOBlanco() {
        assertNotNull(MultiBusqueda.validar(emptyList(), r("1", nombre = "")))
        assertNotNull(MultiBusqueda.validar(emptyList(), r("1", nombre = "   ")))
    }

    @Test fun idVacioYProductoVacio() {
        assertNotNull(MultiBusqueda.validar(emptyList(), r("")))
        assertNotNull(MultiBusqueda.validar(emptyList(), r("1", busq = b(" "))))
    }

    @Test fun limiteAlAnadirPeroNoAlEditar() {
        val lista = (1..MultiBusqueda.MAX_RADARES).map { r("$it") }
        assertNotNull(MultiBusqueda.validar(lista, r("99")))
        assertNull(MultiBusqueda.validar(lista, r("3", nombre = "Otro nombre")))
        assertNull(MultiBusqueda.validar(lista.dropLast(1), r("99")))
    }

    @Test fun nombreDuplicadoSinMayusculasNiTildes() {
        val lista = listOf(r("1", nombre = "Cámara Réflex"))
        assertNotNull(MultiBusqueda.validar(lista, r("2", nombre = "camara reflex")))
        assertNotNull(MultiBusqueda.validar(lista, r("2", nombre = "  CAMARA   REFLEX ")))
        assertNull(MultiBusqueda.validar(lista, r("2", nombre = "camara")))
        assertNull(MultiBusqueda.validar(lista, r("1", nombre = "CÁMARA réflex")))   // mismo id
    }

    @Test fun busquedaDuplicadaEnOtroId() {
        val lista = listOf(r("1", busq = b("PS5")))
        assertNotNull(MultiBusqueda.validar(lista, r("2", busq = b("ps5"))))
        assertNull(MultiBusqueda.validar(lista, r("1", nombre = "x", busq = b("ps5"))))
        assertNull(MultiBusqueda.validar(lista, r("2", busq = b("ps5", ciudad = 1))))
        assertNull(MultiBusqueda.validar(lista, r("2", busq = b("ps5", radio = 50))))
        assertNull(MultiBusqueda.validar(lista, r("2", busq = b("ps5", min = 50.0))))
        assertNull(MultiBusqueda.validar(lista, r("2", busq = b("ps5", max = 400.0))))
    }

    // --- upsert / eliminar / alternar / activos ---

    @Test fun upsertAnadeYSustituyeManteniendoPosicion() {
        var l = MultiBusqueda.upsert(emptyList(), r("1"))
        l = MultiBusqueda.upsert(l, r("2"))
        l = MultiBusqueda.upsert(l, r("1", nombre = " Nuevo "))
        assertEquals(listOf("1", "2"), l.map { it.id })
        assertEquals("Nuevo", l[0].nombre)
    }

    @Test fun upsertInvalidoDevuelveListaIntacta() {
        val l = listOf(r("1", nombre = "A"))
        assertSame(l, MultiBusqueda.upsert(l, r("2", nombre = "a")))
        val llena = (1..MultiBusqueda.MAX_RADARES).map { r("$it") }
        assertSame(llena, MultiBusqueda.upsert(llena, r("x")))
    }

    @Test fun eliminarAlternarYActivos() {
        val l = listOf(r("1"), r("2"), r("3"))
        assertEquals(listOf("1", "3"), MultiBusqueda.eliminar(l, "2").map { it.id })
        assertEquals(l, MultiBusqueda.eliminar(l, "nope"))
        val alt = MultiBusqueda.alternar(l, "2", false)
        assertFalse(alt[1].activa)
        assertEquals(listOf("1", "3"), MultiBusqueda.activos(alt).map { it.id })
        assertTrue(MultiBusqueda.alternar(alt, "2", true)[1].activa)
    }

    // --- siguienteTurno ---

    @Test fun rotacionRoundRobinSaltandoInactivos() {
        val l = listOf(r("1"), r("2", activa = false), r("3"), r("4"))
        assertEquals("1", MultiBusqueda.siguienteTurno(l, null)?.id)
        assertEquals("3", MultiBusqueda.siguienteTurno(l, "1")?.id)
        assertEquals("4", MultiBusqueda.siguienteTurno(l, "3")?.id)
        assertEquals("1", MultiBusqueda.siguienteTurno(l, "4")?.id)
        assertEquals("3", MultiBusqueda.siguienteTurno(l, "2")?.id)   // desde un inactivo
    }

    @Test fun rotacionIdInexistenteYNingunActivo() {
        val l = listOf(r("1", activa = false), r("2"))
        assertEquals("2", MultiBusqueda.siguienteTurno(l, "zzz")?.id)
        assertEquals("2", MultiBusqueda.siguienteTurno(l, "2")?.id)    // único activo
        assertNull(MultiBusqueda.siguienteTurno(listOf(r("1", activa = false)), "1"))
        assertNull(MultiBusqueda.siguienteTurno(emptyList(), null))
    }

    @Test fun nuevoIdUnico() {
        val ids = (1..100).map { MultiBusqueda.nuevoId() }.toSet()
        assertEquals(100, ids.size)
        assertNotEquals(MultiBusqueda.ID_PRINCIPAL, ids.first())
    }

    // --- registrarPrecio ---

    @Test fun registrarIgnoraNoFinitosYNoPositivos() {
        val h = listOf(PuntoPrecio(1, 100.0))
        for (x in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0, -5.0)) {
            assertEquals(h, MultiBusqueda.registrarPrecio(h, PuntoPrecio(2, x)))
        }
    }

    @Test fun registrarNoDuplicaPrecioIgualAlUltimo() {
        val h = MultiBusqueda.registrarPrecio(listOf(PuntoPrecio(1, 100.0)), PuntoPrecio(2, 100.0))
        assertEquals(1, h.size)
        val h2 = MultiBusqueda.registrarPrecio(h, PuntoPrecio(3, 90.0))
        assertEquals(listOf(100.0, 90.0), h2.map { it.precio })
        assertEquals(3, MultiBusqueda.registrarPrecio(h2, PuntoPrecio(4, 100.0)).size)   // vuelve a subir: sí
    }

    @Test fun registrarOrdenaPorTiempoYLimpiaEntrada() {
        val h = listOf(PuntoPrecio(5, 80.0), PuntoPrecio(1, 100.0), PuntoPrecio(3, Double.NaN))
        val r = MultiBusqueda.registrarPrecio(h, PuntoPrecio(2, 90.0))
        assertEquals(listOf(1L, 2L, 5L), r.map { it.timestampMs })
    }

    @Test fun registrarConservaLosMasRecientes() {
        var h = emptyList<PuntoPrecio>()
        for (i in 1..15) h = MultiBusqueda.registrarPrecio(h, PuntoPrecio(i.toLong(), 200.0 - i))
        assertEquals(10, h.size)
        assertEquals((6L..15L).toList(), h.map { it.timestampMs })
        assertEquals(3, MultiBusqueda.registrarPrecio(h, PuntoPrecio(16, 1.0), max = 3).size)
        assertEquals(1, MultiBusqueda.registrarPrecio(h, PuntoPrecio(16, 1.0), max = 0).size)
    }

    // --- tendencia ---

    @Test fun tendenciaVacia() {
        val t = MultiBusqueda.tendencia(emptyList())
        assertNull(t.inicial); assertNull(t.actual); assertNull(t.minimo)
        assertEquals(0, t.bajadaTotalPct); assertEquals(0, t.bajadas); assertFalse(t.bajando)
    }

    @Test fun tendenciaUnPunto() {
        val t = MultiBusqueda.tendencia(listOf(PuntoPrecio(1, 50.0)))
        assertEquals(50.0, t.actual!!, 0.0)
        assertFalse(t.bajando)
        assertEquals(0, t.bajadaTotalPct)
    }

    @Test fun tendenciaBajandoConRebote() {
        val t = MultiBusqueda.tendencia(listOf(
            PuntoPrecio(3, 90.0), PuntoPrecio(1, 200.0), PuntoPrecio(2, 100.0), PuntoPrecio(4, 150.0),
        ))
        assertEquals(200.0, t.inicial!!, 0.0)
        assertEquals(150.0, t.actual!!, 0.0)
        assertEquals(90.0, t.minimo!!, 0.0)
        assertEquals(25, t.bajadaTotalPct)
        assertEquals(2, t.bajadas)
        assertFalse(t.bajando)
    }

    @Test fun tendenciaSubidaNoDaPctNegativo() {
        val t = MultiBusqueda.tendencia(listOf(PuntoPrecio(1, 100.0), PuntoPrecio(2, 120.0), PuntoPrecio(3, 110.0)))
        assertEquals(0, t.bajadaTotalPct)
        assertEquals(1, t.bajadas)
        assertTrue(t.bajando)
    }
}
