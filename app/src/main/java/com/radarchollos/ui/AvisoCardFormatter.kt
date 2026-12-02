package com.radarchollos.ui

/** Representación estructurada de un aviso guardado para mostrarlo en una tarjeta. */
data class AvisoFormateado(
    val titulo: String,
    val precio: String?,
    val referencia: String?,
    val ahorroPct: Int?,
    val categoria: String?,
)

/** Parsea los textos de avisos generados por el radar y formatea tiempos relativos en español. */
object AvisoCardFormatter {

    private val PRECIO_REGEX = Regex("""\d+(?:[.,]\d+)?\s*€""")
    private val DESCUENTO_REGEX = Regex("""[−-]\s*(\d+)\s*%""")
    private val PARENTESIS_FINAL_REGEX = Regex("""^(.*?)\s*\(([^()]+)\)\s*$""")
    private val NORMALMENTE_PREFIJO_REGEX = Regex("""^normalmente\s+""", RegexOption.IGNORE_CASE)

    private const val MS_POR_MINUTO = 60_000L
    private const val MS_POR_HORA = 3_600_000L
    private const val MS_POR_DIA = 86_400_000L

    /**
     * Extrae título limpio, precio, referencia de precio, porcentaje de ahorro y categoría
     * a partir del texto guardado en el historial de avisos.
     */
    fun parsear(texto: String): AvisoFormateado {
        val limpio = texto.trim()
        if (limpio.isEmpty()) {
            return AvisoFormateado(
                titulo = "",
                precio = null,
                referencia = null,
                ahorroPct = null,
                categoria = null,
            )
        }

        val cabecera = limpio.substringBefore('\n').trim()
        val cuerpo = limpio.substringAfter('\n', "").trim()

        val precio = PRECIO_REGEX.find(cabecera)?.value
        val ahorroPct = DESCUENTO_REGEX.find(cabecera)?.groupValues?.get(1)?.toIntOrNull()
        val categoria = when {
            "Bajada" in cabecera || "📉" in cabecera -> "Bajada de precio"
            ahorroPct != null -> "Chollo detectado"
            cabecera.contains("bajo tu máximo", ignoreCase = true) -> "Bajo tu máximo"
            else -> null
        }

        val (titulo, referencia) = if (cuerpo.isBlank()) {
            cabecera to null
        } else {
            separarTituloYReferencia(cuerpo)
        }

        return AvisoFormateado(
            titulo = titulo,
            precio = precio,
            referencia = referencia,
            ahorroPct = ahorroPct,
            categoria = categoria,
        )
    }

    /**
     * Devuelve un texto relativo en español ("Ahora mismo", "Hace 3 min", "Hace 2 h",
     * "Ayer", "Hace 4 días") o `null` si [timestampMs] no es válido (`<= 0`).
     */
    fun tiempoRelativo(timestampMs: Long, ahoraMs: Long = System.currentTimeMillis()): String? {
        if (timestampMs <= 0L) return null
        val diffMs = (ahoraMs - timestampMs).coerceAtLeast(0L)
        val minutos = diffMs / MS_POR_MINUTO
        val horas = diffMs / MS_POR_HORA
        val dias = diffMs / MS_POR_DIA

        return when {
            minutos < 1L -> "Ahora mismo"
            minutos < 60L -> "Hace $minutos min"
            horas < 24L -> "Hace $horas h"
            dias == 1L -> "Ayer"
            else -> "Hace $dias días"
        }
    }

    private fun separarTituloYReferencia(cuerpo: String): Pair<String, String?> {
        if (" · " in cuerpo) {
            val titulo = cuerpo.substringBefore(" · ").trim()
            val ref = cuerpo.substringAfter(" · ").trim().ifBlank { null }
            if (titulo.isNotEmpty()) return titulo to ref
        }

        val match = PARENTESIS_FINAL_REGEX.matchEntire(cuerpo)
        if (match != null) {
            val titulo = match.groupValues[1].trim()
            val refBruta = match.groupValues[2].trim()
            if (titulo.isNotEmpty() && refBruta.isNotEmpty()) {
                return titulo to normalizarReferencia(refBruta)
            }
        }

        return cuerpo to null
    }

    private fun normalizarReferencia(refBruta: String): String {
        val sinNormalmente = NORMALMENTE_PREFIJO_REGEX.replace(refBruta, "Normal ")
        val conSeparador = sinNormalmente.replace(", ", " · ")
        return conSeparador.replaceFirstChar { it.uppercaseChar() }
    }
}
