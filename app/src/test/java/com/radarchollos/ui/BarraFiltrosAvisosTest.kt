package com.radarchollos.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class BarraFiltrosAvisosTest {
    @Test fun estadoInicialMuestraTodosLosAvisosPorFecha() {
        val estado = BarraFiltrosAvisos.Estado()
        assertEquals(FiltroTipoAviso.TODOS, estado.tipo)
        assertEquals(OrdenAviso.RECIENTES, estado.orden)
        assertEquals("", estado.consulta)
    }

    @Test fun filtrarYOrdenarConservaLaConsulta() {
        val estado = BarraFiltrosAvisos.Estado(consulta = "PS5")
        val favoritos = estado.copy(tipo = FiltroTipoAviso.FAVORITOS)
            .copy(orden = OrdenAviso.MENOR_PRECIO)
        assertEquals("PS5", favoritos.consulta)
        assertEquals(FiltroTipoAviso.FAVORITOS, favoritos.tipo)
        assertEquals(OrdenAviso.MENOR_PRECIO, favoritos.orden)
    }

    @Test fun limpiarLaConsultaConservaElFiltroYElOrden() {
        val estado = BarraFiltrosAvisos.Estado(
            FiltroTipoAviso.BAJADAS, OrdenAviso.MAYOR_DESCUENTO, "monitor",
        )
        assertEquals(
            BarraFiltrosAvisos.Estado(FiltroTipoAviso.BAJADAS, OrdenAviso.MAYOR_DESCUENTO),
            estado.copy(consulta = ""),
        )
    }

    private val avisos = listOf(
        AvisoParaFiltrar("a", FiltroTipoAviso.CHOLLOS, true, "Cámara digital", 10L, 200.0, 40),
        AvisoParaFiltrar("b", FiltroTipoAviso.BAJADAS, false, "Cámara réflex", 20L, 150.0, 40),
        AvisoParaFiltrar("c", FiltroTipoAviso.BAJO_MAXIMO, true, "Objetivo", 30L, null, null),
    )

    @Test fun combinaFavoritosYConsultaSinTildes() {
        val estado = BarraFiltrosAvisos.Estado(tipo = FiltroTipoAviso.FAVORITOS, consulta = "camara")
        assertEquals(listOf("a"), filtrarAvisos(avisos, estado))
    }

    @Test fun filtraPorTipo() {
        assertEquals(
            listOf("b"),
            filtrarAvisos(avisos, BarraFiltrosAvisos.Estado(tipo = FiltroTipoAviso.BAJADAS)),
        )
    }

    @Test fun ordenaYEnviaLosValoresAusentesAlFinal() {
        assertEquals(listOf("c", "b", "a"), filtrarAvisos(avisos, BarraFiltrosAvisos.Estado()))
        assertEquals(
            listOf("b", "a", "c"),
            filtrarAvisos(avisos, BarraFiltrosAvisos.Estado(orden = OrdenAviso.MENOR_PRECIO)),
        )
        assertEquals(
            listOf("b", "a", "c"),
            filtrarAvisos(avisos, BarraFiltrosAvisos.Estado(orden = OrdenAviso.MAYOR_DESCUENTO)),
        )
    }
}
