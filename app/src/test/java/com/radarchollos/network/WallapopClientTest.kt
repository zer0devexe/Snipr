package com.radarchollos.network

import com.radarchollos.domain.Busqueda
import com.radarchollos.domain.Ciudad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test

class WallapopClientTest {
    private val madrid = Ciudad("Madrid", 40.4168, -3.7038)

    // --- esUrlHttpValida ---

    @Test fun urlsValidas() {
        listOf("https://a.com/x.jpg", "http://a.com", "HTTPS://A.COM/X", "HtTp://cdn.wallapop.com/i.jpg",
            "  https://a.com/x  ").forEach { assertTrue(it, WallapopClient.esUrlHttpValida(it)) }
    }

    @Test fun urlsInvalidas() {
        listOf(null, "", "   ", "javascript:alert(1)", "JAVASCRIPT://x", "ftp://a.com", "data:image/png;base64,AA",
            "//a.com/x", "https://", "http://", "https:///x", "https://a .com", "https://a.com/\nx", "a.com",
            "file:///etc/passwd", "httpss://a.com").forEach { assertFalse("$it", WallapopClient.esUrlHttpValida(it)) }
    }

    // --- seleccionarMejorImagen ---

    @Test fun imagenMapaVacio() = assertEquals("", WallapopClient.seleccionarMejorImagen(emptyMap()))

    @Test fun imagenPrioridad() {
        val todas = mapOf("xlarge" to "https://x/xl", "original" to "https://x/o", "small" to "https://x/s",
            "big" to "https://x/b", "medium" to "https://x/m")
        assertEquals("https://x/m", WallapopClient.seleccionarMejorImagen(todas))
        assertEquals("https://x/b", WallapopClient.seleccionarMejorImagen(todas - "medium"))
        assertEquals("https://x/s", WallapopClient.seleccionarMejorImagen(todas - "medium" - "big"))
        assertEquals("https://x/o", WallapopClient.seleccionarMejorImagen(mapOf("original" to "https://x/o", "xlarge" to "https://x/xl")))
        assertEquals("https://x/xl", WallapopClient.seleccionarMejorImagen(mapOf("xlarge" to "https://x/xl")))
    }

    @Test fun imagenSaltaInvalidasYTrim() {
        val m = mapOf("medium" to "javascript:alert(1)", "big" to "", "small" to "  http://x/s.jpg ")
        assertEquals("http://x/s.jpg", WallapopClient.seleccionarMejorImagen(m))
    }

    @Test fun imagenIgnoraClavesDesconocidasYMayusculas() {
        assertEquals("", WallapopClient.seleccionarMejorImagen(mapOf("MEDIUM" to "https://x/m", "thumb" to "https://x/t")))
    }

    @Test fun imagenTodasInvalidas() =
        assertEquals("", WallapopClient.seleccionarMejorImagen(mapOf("medium" to "null", "big" to "ftp://x")))

    // --- normalizarUrlAnuncio ---

    private val base = "https://es.wallapop.com/item/"

    @Test fun anuncioSlugNormal() =
        assertEquals("${base}ps5-digital-123", WallapopClient.normalizarUrlAnuncio("ps5-digital-123", "abc"))

    @Test fun anuncioSlugVacioUsaId() {
        assertEquals("${base}abc", WallapopClient.normalizarUrlAnuncio("", "abc"))
        assertEquals("${base}abc", WallapopClient.normalizarUrlAnuncio("   ", " abc "))
    }

    @Test fun anuncioAmbosVacios() {
        assertEquals("", WallapopClient.normalizarUrlAnuncio("", ""))
        assertEquals("", WallapopClient.normalizarUrlAnuncio(" ", "\t"))
    }

    @Test fun anuncioTrimYCodifica() {
        assertEquals("${base}consola", WallapopClient.normalizarUrlAnuncio("  consola  ", "x"))
        assertEquals("${base}a%20b", WallapopClient.normalizarUrlAnuncio("a b", "x"))
        assertEquals("${base}cami%C3%B3n", WallapopClient.normalizarUrlAnuncio("camión", "x"))
        assertEquals("${base}a%26b%3Fc%23d%2Fe", WallapopClient.normalizarUrlAnuncio("a&b?c#d/e", "x"))
        assertEquals("${base}A_b.c~d", WallapopClient.normalizarUrlAnuncio("A_b.c~d", "x"))
        assertEquals("${base}%25", WallapopClient.normalizarUrlAnuncio("%", "x"))
    }

    // --- construirUrlBusqueda ---

    @Test fun busquedaBasica() {
        val url = WallapopClient.construirUrlBusqueda(Busqueda("ps5", madrid, 30, 100.0, 300.0))
        assertEquals(
            "https://api.wallapop.com/api/v3/search?keywords=ps5&latitude=40.4168&longitude=-3.7038" +
                "&distance=30000&order_by=newest&source=search_box",
            url,
        )
    }

    @Test fun busquedaTrimYEncoding() {
        val url = WallapopClient.construirUrlBusqueda(Busqueda("  iPhone 15 & cargador ñ ", madrid, 30, 0.0, 1.0))
        assertTrue(url, url.contains("keywords=iPhone+15+%26+cargador+%C3%B1&"))
    }

    @Test fun busquedaRadioAcotado() {
        assertTrue(WallapopClient.construirUrlBusqueda(Busqueda("x", madrid, 0, 0.0, 1.0)).contains("distance=1000&"))
        assertTrue(WallapopClient.construirUrlBusqueda(Busqueda("x", madrid, -7, 0.0, 1.0)).contains("distance=1000&"))
        assertTrue(WallapopClient.construirUrlBusqueda(Busqueda("x", madrid, 9999, 0.0, 1.0)).contains("distance=500000&"))
    }

    @Test fun busquedaIndependienteDelLocale() {
        val previo = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.GERMANY)
            val url = WallapopClient.construirUrlBusqueda(Busqueda("x", madrid, 30, 0.0, 1.0))
            assertTrue(url, url.contains("latitude=40.4168&longitude=-3.7038&"))
        } finally {
            java.util.Locale.setDefault(previo)
        }
    }

    // --- extraerImagenes (org.json real) ---

    private fun item(json: String) = JSONObject(json)

    @Test fun imagenesUrlsAnidadasConPrioridad() {
        val it = item("""{"images":[{"urls":{"small":"https://c/1s","medium":"https://c/1m"}},
            {"urls":{"big":"https://c/2b"}},{"medium":"https://c/3m"}]}""")
        assertEquals(listOf("https://c/1m", "https://c/2b", "https://c/3m"), WallapopClient.extraerImagenes(it))
        assertEquals("https://c/1m", WallapopClient.extraerImagenUrl(it))
    }

    @Test fun imagenesStringsSueltasYDuplicados() {
        val it = item("""{"images":["https://c/a"," https://c/b ","https://c/a",{"urls":{"medium":"https://c/b"}}]}""")
        assertEquals(listOf("https://c/a", "https://c/b"), WallapopClient.extraerImagenes(it))
    }

    @Test fun imagenesLimite10() {
        val arr = JSONArray()
        (1..15).forEach { arr.put("https://c/$it") }
        val r = WallapopClient.extraerImagenes(JSONObject().put("images", arr))
        assertEquals(10, r.size)
        assertEquals("https://c/10", r.last())
    }

    @Test fun imagenesLimiteNoCuentaDuplicados() {
        val arr = JSONArray()
        repeat(5) { arr.put("https://c/dup") }
        (1..10).forEach { arr.put("https://c/$it") }
        assertEquals(10, WallapopClient.extraerImagenes(JSONObject().put("images", arr)).size)
    }

    @Test fun imagenesNoHttpDescartadas() {
        val it = item("""{"images":["javascript:alert(1)","ftp://x",{"urls":{"medium":"data:x"}},null,3]}""")
        assertEquals(emptyList<String>(), WallapopClient.extraerImagenes(it))
    }

    @Test fun imagenesFallbackImage() {
        assertEquals(listOf("https://c/i"), WallapopClient.extraerImagenes(item("""{"image":"https://c/i"}""")))
        assertEquals(listOf("https://c/i"), WallapopClient.extraerImagenes(item("""{"images":["ftp://x"],"image":"https://c/i"}""")))
        assertEquals(listOf("https://c/o"), WallapopClient.extraerImagenes(item("""{"image":{"urls":{"medium":"https://c/o"}}}""")))
        assertEquals(emptyList<String>(), WallapopClient.extraerImagenes(item("""{"image":"javascript:x"}""")))
        // si hay fotos válidas, "image" se ignora
        assertEquals(listOf("https://c/a"), WallapopClient.extraerImagenes(item("""{"images":["https://c/a"],"image":"https://c/i"}""")))
    }

    // --- parsearRespuestaBusqueda ---

    private val respuesta = """
        {"data":{"section":{"payload":{"order":"newest","items":[
          {"id":"a1","title":" PS5 Digital ","description":" Como nueva ","price":{"amount":250.0,"currency":"EUR"},
           "web_slug":"ps5-digital-a1","reserved":{"flag":false},"flags":{"sold":false,"reserved":false},
           "images":[{"urls":{"small":"https://cdn/a1s","medium":"https://cdn/a1m"}},{"urls":{"big":"https://cdn/a1b"}}]},
          {"id":"b2","title":"PS5 reservada","price":{"amount":200},"web_slug":"","reserved":{"flag":true},"images":[]},
          {"id":"c3","title":"PS5 vendida","price":{"amount":"180.5"},"web_slug":"ps5-c3","flags":{"sold":true}},
          {"id":"d4","title":"vendida2","price":{"amount":180},"web_slug":"d4","sold":{"flag":true}},
          {"id":"e5","title":"reservada2","price":{"amount":180},"web_slug":"e5","flags":{"reserved":true}},
          {"id":"","title":"sin id","price":{"amount":100}},
          {"title":"sin id 2","price":{"amount":100}},
          {"id":"f6","title":"sin precio"},
          {"id":"g7","title":"negativo","price":{"amount":-1}},
          {"id":"h8","title":"NaN","price":{"amount":"NaN"}},
          {"id":"i9","title":"texto","price":{"amount":"gratis"}},
          "basura", null,
          {"id":"j0","title":"gratis","price":{"amount":0}}
        ]}}}}
    """.trimIndent()

    @Test fun parseaRespuestaRealista() {
        val r = WallapopClient.parsearRespuestaBusqueda(respuesta)
        assertEquals(listOf("a1", "b2", "c3", "d4", "e5", "j0"), r.map { it.id })
        val a = r[0]
        assertEquals("PS5 Digital", a.titulo)
        assertEquals("Como nueva", a.descripcion)
        assertEquals(250.0, a.precio, 0.0)
        assertEquals("https://es.wallapop.com/item/ps5-digital-a1", a.url)
        assertFalse(a.reservado); assertFalse(a.vendido)
        assertEquals(listOf("https://cdn/a1m", "https://cdn/a1b"), a.imagenes)
        assertEquals("https://cdn/a1m", a.imagenUrl)
        val b = r[1]
        assertTrue(b.reservado); assertFalse(b.vendido)
        assertEquals("https://es.wallapop.com/item/b2", b.url)   // slug vacío → id
        assertEquals("", b.imagenUrl); assertTrue(b.imagenes.isEmpty())
        assertTrue(r[2].vendido); assertEquals(180.5, r[2].precio, 0.0)
        assertTrue(r[3].vendido)
        assertTrue(r[4].reservado)
        assertEquals(0.0, r[5].precio, 0.0)
    }

    @Test fun parseaInvalidosDevuelveVacio() {
        listOf("", "no es json", "[]", "{}", "{\"data\":null}", "{\"data\":{\"section\":{}}}",
            "{\"data\":{\"section\":{\"payload\":{\"items\":{}}}}}", "{\"data\":{\"section\":{\"payload\":{\"items\":[]}}}}",
            "{\"data\":", "null").forEach {
            assertTrue(it, WallapopClient.parsearRespuestaBusqueda(it).isEmpty())
        }
    }
}
