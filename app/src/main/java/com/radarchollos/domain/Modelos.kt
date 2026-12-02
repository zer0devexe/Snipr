package com.radarchollos.domain

data class Ciudad(val nombre: String, val lat: Double, val lon: Double)

val CIUDADES = listOf(
    Ciudad("Madrid", 40.4168, -3.7038),
    Ciudad("Barcelona", 41.3874, 2.1686),
    Ciudad("Valencia", 39.4699, -0.3763),
    Ciudad("Sevilla", 37.3891, -5.9845),
    Ciudad("Zaragoza", 41.6488, -0.8891),
    Ciudad("Málaga", 36.7213, -4.4214),
    Ciudad("Bilbao", 43.2630, -2.9350),
    Ciudad("Murcia", 37.9922, -1.1307),
    Ciudad("Valladolid", 41.6523, -4.7245),
    Ciudad("A Coruña", 43.3623, -8.4115),
)

data class Busqueda(
    val producto: String,
    val ciudad: Ciudad,
    val radioKm: Int,
    val precioMin: Double,
    val precioMax: Double,
)

data class Anuncio(
    val id: String,
    val titulo: String,
    val descripcion: String,
    val precio: Double,
    val url: String,
    val reservado: Boolean,
    val vendido: Boolean = false,
    val imagenUrl: String = "",
    val imagenes: List<String> = emptyList(),
)

sealed class Veredicto {
    data class Descartado(val motivo: String) : Veredicto()
    data class Chollo(val referencia: Double, val ahorroPct: Int) : Veredicto()
    object BajoMaximo : Veredicto()           // sin historial suficiente, pero bajo tu precio máximo
    object Normal : Veredicto()
}
