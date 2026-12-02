package com.radarchollos.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImagenLoaderTest {
    @get:Rule val temporal = TemporaryFolder()

    @Test fun claveSha256EstableYDistintaPorUrl() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            claveImagen("abc"),
        )
        assertNotEquals(claveImagen("https://img.test/1"), claveImagen("https://img.test/2"))
    }

    @Test fun submuestreoAcotaElLadoMayorEnAmbasOrientaciones() {
        assertEquals(1, muestraImagen(640, 480, 640))
        assertEquals(2, muestraImagen(641, 480, 640))
        assertEquals(4, muestraImagen(1000, 2560, 640))
        assertEquals(8, muestraImagen(2561, 1000, 640))
    }

    @Test fun eliminaLasEntradasMenosRecientesSinBorrarDescargasTemporales() {
        val vieja = temporal.newFile("vieja.img").apply {
            writeBytes(ByteArray(10))
            assertTrue(setLastModified(1_000))
        }
        val reciente = temporal.newFile("reciente.img").apply {
            writeBytes(ByteArray(10))
            assertTrue(setLastModified(3_000))
        }
        val temporalEnCurso = temporal.newFile("descarga.tmp")
        limpiarCacheImagenes(temporal.root, 10)
        assertFalse(vieja.exists())
        assertTrue(reciente.exists())
        assertTrue(temporalEnCurso.exists())
    }
}
