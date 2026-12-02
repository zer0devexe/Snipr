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
}
