package com.radarchollos.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AvisoCardFormatterTest {

    @Test
    fun `parsea aviso de chollo con referencia normal`() {
        val texto = "🎯 Snipr · 250 € · −30 %\nPS5 Slim (normalmente ~360 €)"
        val res = AvisoCardFormatter.parsear(texto)

        assertEquals("PS5 Slim", res.titulo)
        assertEquals("250 €", res.precio)
        assertEquals("Normal ~360 €", res.referencia)
        assertEquals(30, res.ahorroPct)
        assertEquals("Chollo detectado", res.categoria)
    }

    @Test
    fun `parsea aviso de bajada con referencia anterior y normal`() {
        val texto = "📉 Bajada · 250 € (−30 %)\nPS5 Slim (antes 350 €, normal ~360 €)"
        val res = AvisoCardFormatter.parsear(texto)

        assertEquals("PS5 Slim", res.titulo)
        assertEquals("250 €", res.precio)
        assertEquals("Antes 350 € · normal ~360 €", res.referencia)
        assertEquals(30, res.ahorroPct)
        assertEquals("Bajada de precio", res.categoria)
    }

    @Test
    fun `parsea aviso de bajada bajo maximo sin porcentaje`() {
        val texto = "📉 Bajada · 280 €\nPS5 Slim · Ha bajado de 320 € a 280 € Por debajo de tu máximo (300 €)"
        val res = AvisoCardFormatter.parsear(texto)

        assertEquals("PS5 Slim", res.titulo)
        assertEquals("280 €", res.precio)
        assertEquals("Ha bajado de 320 € a 280 € Por debajo de tu máximo (300 €)", res.referencia)
        assertNull(res.ahorroPct)
        assertEquals("Bajada de precio", res.categoria)
    }

    @Test
    fun `parsea aviso de bajada con emoji y porcentaje`() {
        val texto = "📉 −25 % · 270 €\nNintendo Switch OLED · Ha bajado de 320 € a 270 € Precio normal ~360 €"
        val res = AvisoCardFormatter.parsear(texto)

        assertEquals("Nintendo Switch OLED", res.titulo)
        assertEquals("270 €", res.precio)
        assertEquals("Ha bajado de 320 € a 270 € Precio normal ~360 €", res.referencia)
        assertEquals(25, res.ahorroPct)
        assertEquals("Bajada de precio", res.categoria)
    }

    @Test
    fun `parsea aviso bajo tu maximo aprendiendo precio normal`() {
        val texto = "👀 250 € · bajo tu máximo\nPS5 Slim (aún aprendiendo el precio normal)"
        val res = AvisoCardFormatter.parsear(texto)

        assertEquals("PS5 Slim", res.titulo)
        assertEquals("250 €", res.precio)
        assertEquals("Aún aprendiendo el precio normal", res.referencia)
        assertNull(res.ahorroPct)
        assertEquals("Bajo tu máximo", res.categoria)
    }

    @Test
    fun `parsea texto plano sin cabecera ni precio`() {
        val res = AvisoCardFormatter.parsear("Aviso personalizado sin formato")

        assertEquals("Aviso personalizado sin formato", res.titulo)
        assertNull(res.precio)
        assertNull(res.referencia)
        assertNull(res.ahorroPct)
        assertNull(res.categoria)
    }

    @Test
    fun `parsea texto vacio`() {
        val res = AvisoCardFormatter.parsear("   ")

        assertEquals("", res.titulo)
        assertNull(res.precio)
        assertNull(res.referencia)
        assertNull(res.ahorroPct)
        assertNull(res.categoria)
    }

    @Test
    fun `tiempoRelativo devuelve null para timestamps invalidos`() {
        assertNull(AvisoCardFormatter.tiempoRelativo(0L, 100_000L))
        assertNull(AvisoCardFormatter.tiempoRelativo(-500L, 100_000L))
    }

    @Test
    fun `tiempoRelativo formatea segundos minutos horas ayer y dias`() {
        val ahora = 1_700_000_000_000L
        assertEquals("Ahora mismo", AvisoCardFormatter.tiempoRelativo(ahora - 15_000L, ahora))
        assertEquals("Ahora mismo", AvisoCardFormatter.tiempoRelativo(ahora + 10_000L, ahora))
        assertEquals("Hace 3 min", AvisoCardFormatter.tiempoRelativo(ahora - 3 * 60_000L, ahora))
        assertEquals("Hace 2 h", AvisoCardFormatter.tiempoRelativo(ahora - 2 * 3_600_000L, ahora))
        assertEquals("Ayer", AvisoCardFormatter.tiempoRelativo(ahora - 24 * 3_600_000L, ahora))
        assertEquals("Hace 4 días", AvisoCardFormatter.tiempoRelativo(ahora - 4 * 86_400_000L, ahora))
    }
}
