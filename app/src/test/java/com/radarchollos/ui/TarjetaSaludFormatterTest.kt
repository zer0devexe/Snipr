package com.radarchollos.ui

import com.radarchollos.domain.EstadoSalud
import com.radarchollos.domain.MetricasSalud
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TarjetaSaludFormatterTest {
    @Test fun muestraTasaSoloCuandoHayEscaneos() {
        assertEquals("—", TarjetaSaludFormatter.tasa(MetricasSalud()))
        assertEquals("67 %", TarjetaSaludFormatter.tasa(MetricasSalud(escaneosOk = 2, bloqueos429 = 1)))
        assertEquals("0 %", TarjetaSaludFormatter.tasa(MetricasSalud(erroresRed = 1)))
    }

    @Test fun agrupaMilesYDescribeUltimoEscaneo() {
        assertEquals("1.234.567", TarjetaSaludFormatter.cantidad(1_234_567))
        assertEquals("Aún no hay escaneos correctos", TarjetaSaludFormatter.ultimoEscaneo(MetricasSalud(), 180_000))
        assertEquals(
            "Hace 2 min",
            TarjetaSaludFormatter.ultimoEscaneo(MetricasSalud(ultimoExitoMs = 60_000), 180_000),
        )
    }

    @Test fun distingueLosTresEstados() {
        assertEquals("Óptimo", TarjetaSaludFormatter.estado(EstadoSalud.OPTIMO))
        assertEquals("Con avisos", TarjetaSaludFormatter.estado(EstadoSalud.AVISO))
        assertEquals("Frenado", TarjetaSaludFormatter.estado(EstadoSalud.FRENADO))
    }

    @Test fun pausaRedondeaHaciaArribaYDesapareceAlVencer() {
        assertNull(TarjetaSaludFormatter.pausa(0L, 10L))
        assertNull(TarjetaSaludFormatter.pausa(10L, 10L))
        assertEquals("Pausa temporal · Quedan 1 min", TarjetaSaludFormatter.pausa(11L, 10L))
        assertEquals("Pausa temporal · Quedan 1 h", TarjetaSaludFormatter.pausa(3_600_010L, 10L))
        assertEquals("Pausa temporal · Quedan 1 h 1 min", TarjetaSaludFormatter.pausa(3_600_011L, 10L))
    }
}
