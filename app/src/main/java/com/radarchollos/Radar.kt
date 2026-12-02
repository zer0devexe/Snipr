package com.radarchollos

import com.radarchollos.domain.MotorChollos
import com.radarchollos.network.WallapopClient

typealias Ciudad = com.radarchollos.domain.Ciudad

val CIUDADES: List<Ciudad> = com.radarchollos.domain.CIUDADES

typealias Busqueda = com.radarchollos.domain.Busqueda
typealias Anuncio = com.radarchollos.domain.Anuncio
typealias Veredicto = com.radarchollos.domain.Veredicto
typealias HttpFrenado = com.radarchollos.network.HttpFrenado
typealias Almacen = com.radarchollos.data.Almacen
typealias ConfigFiltros = com.radarchollos.domain.ConfigFiltros
typealias ResumenMercado = com.radarchollos.domain.ResumenMercado
typealias RadarConfig = com.radarchollos.domain.RadarConfig
typealias PuntoPrecio = com.radarchollos.domain.PuntoPrecio
typealias MetricasSalud = com.radarchollos.domain.MetricasSalud
typealias EstadoSalud = com.radarchollos.domain.EstadoSalud

object Radar {
    const val DESCUENTO_MINIMO = MotorChollos.DESCUENTO_MINIMO
    const val MIN_MUESTRAS = MotorChollos.MIN_MUESTRAS

    fun mediana(xs: List<Double>): Double = MotorChollos.mediana(xs)

    fun referencia(historial: List<Double>, b: Busqueda): Double? =
        MotorChollos.referencia(historial, b)

    fun evaluar(
        b: Busqueda,
        a: Anuncio,
        historial: List<Double>,
        filtros: ConfigFiltros = ConfigFiltros(),
    ): Veredicto = MotorChollos.evaluar(b, a, historial, filtros)

    fun resumenMercado(historial: List<Double>, b: Busqueda, filtros: ConfigFiltros = ConfigFiltros()): ResumenMercado =
        MotorChollos.resumenMercado(historial, b, filtros)

    fun esBajadaSignificativa(precioAnterior: Double, precioActual: Double): Boolean =
        MotorChollos.esBajadaSignificativa(precioAnterior, precioActual)

    fun buscar(b: Busqueda): List<Anuncio> = WallapopClient.buscar(b)
}
