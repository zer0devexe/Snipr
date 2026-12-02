package com.radarchollos.domain

/** Estado de salud del radar frente a Wallapop. */
enum class EstadoSalud { OPTIMO, AVISO, FRENADO }

/**
 * Métricas acumuladas del radar (persistidas en Almacen).
 *
 * Campos extra respecto a los básicos:
 * - [ultimoErrorMs]: instante del último error (red o bloqueo); 0 = nunca.
 * - [erroresSeguidos]: fallos consecutivos de cualquier tipo desde el último éxito.
 * - [bloqueosSeguidos]: 429/403 consecutivos desde el último éxito (intento del backoff de bloqueo).
 * - [ultimoBloqueoMs]: instante del último 429/403; 0 = nunca.
 */
data class MetricasSalud(
    val escaneosOk: Int = 0,
    val erroresRed: Int = 0,
    val bloqueos429: Int = 0,
    val ultimoExitoMs: Long = 0L,
    val ultimoError: String = "",
    val anunciosEvaluados: Int = 0,
    val trampasDescartadas: Int = 0,
    val chollosDetectados: Int = 0,
    val ultimoErrorMs: Long = 0L,
    val erroresSeguidos: Int = 0,
    val bloqueosSeguidos: Int = 0,
    val ultimoBloqueoMs: Long = 0L,
)

/** Lógica pura (sin Android) de salud del radar y política de reintentos. */
object SaludRadar {
    /** Un bloqueo se considera "vigente" durante este tiempo (= backoff máximo de bloqueo). */
    const val VENTANA_FRENADO_MS = 60 * 60_000L
    /** Fallos seguidos a partir de los cuales se avisa. */
    const val ERRORES_SEGUIDOS_AVISO = 3
    /** Con al menos estos intentos, una tasa por debajo de [TASA_MINIMA_PCT] avisa. */
    const val INTENTOS_MIN_TASA = 10
    const val TASA_MINIMA_PCT = 80
    /** Sin un escaneo correcto durante más de esto (habiendo tenido alguno) se avisa. */
    const val SIN_EXITO_AVISO_MS = 30 * 60_000L
    const val MAX_MENSAJE = 120

    const val BLOQUEO_BASE_MIN = 10
    const val BLOQUEO_TOPE_MIN = 60
    const val RED_PASO_MIN = 2
    const val RED_TOPE_MIN = 10

    private fun sat(a: Int, b: Int): Int = (a.toLong() + b.coerceAtLeast(0)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    fun intentos(m: MetricasSalud): Long =
        m.escaneosOk.coerceAtLeast(0).toLong() + m.erroresRed.coerceAtLeast(0) + m.bloqueos429.coerceAtLeast(0)

    /** % de escaneos correctos (redondeado, 0..100). Sin intentos devuelve 100 (nada ha fallado). */
    fun tasaExitoPct(m: MetricasSalud): Int {
        val total = intentos(m)
        if (total == 0L) return 100
        return ((m.escaneosOk.coerceAtLeast(0) * 100L + total / 2) / total).toInt().coerceIn(0, 100)
    }

    /**
     * Reglas, por orden:
     * 1. FRENADO: hay bloqueos seguidos, el último bloqueo es posterior al último éxito y ocurrió
     *    hace ≤ [VENTANA_FRENADO_MS] (un instante futuro por reloj cambiado cuenta como reciente).
     * 2. AVISO: bloqueos seguidos ya no recientes, ≥ [ERRORES_SEGUIDOS_AVISO] fallos seguidos,
     *    tasa < [TASA_MINIMA_PCT] con ≥ [INTENTOS_MIN_TASA] intentos, o último éxito hace
     *    más de [SIN_EXITO_AVISO_MS] (si hubo alguno; con el radar parado también avisa).
     * 3. OPTIMO en el resto (incluido sin datos).
     */
    fun estado(m: MetricasSalud, ahoraMs: Long): EstadoSalud {
        if (m.bloqueosSeguidos > 0 && m.ultimoBloqueoMs > 0L && m.ultimoBloqueoMs >= m.ultimoExitoMs &&
            ahoraMs - m.ultimoBloqueoMs <= VENTANA_FRENADO_MS
        ) return EstadoSalud.FRENADO
        if (m.bloqueosSeguidos > 0) return EstadoSalud.AVISO
        if (m.erroresSeguidos >= ERRORES_SEGUIDOS_AVISO) return EstadoSalud.AVISO
        if (intentos(m) >= INTENTOS_MIN_TASA && tasaExitoPct(m) < TASA_MINIMA_PCT) return EstadoSalud.AVISO
        if (m.ultimoExitoMs > 0L && ahoraMs - m.ultimoExitoMs > SIN_EXITO_AVISO_MS) return EstadoSalud.AVISO
        return EstadoSalud.OPTIMO
    }

    /**
     * Espera antes de reintentar (misma política histórica de RadarService).
     * - Bloqueo (429/403): 10 → 20 → 40 → 60 min (tope); si Retry-After (> 0) es mayor, manda él.
     * - Red/otros: 2, 4, 6, 8, 10 min (tope); Retry-After se ignora.
     * [intento] es 1 para el primer fallo; ≤ 0 se trata como 1.
     */
    fun calcularBackoffMs(intento: Int, retryAfterSec: Int?, esBloqueo: Boolean): Long {
        val n = intento.coerceAtLeast(1)
        return if (esBloqueo) {
            val min = if (n >= 4) BLOQUEO_TOPE_MIN else minOf(BLOQUEO_BASE_MIN shl (n - 1), BLOQUEO_TOPE_MIN)
            val base = min * 60_000L
            if (retryAfterSec != null && retryAfterSec > 0) maxOf(base, retryAfterSec * 1_000L) else base
        } else {
            val min = if (n >= RED_TOPE_MIN) RED_TOPE_MIN else minOf(RED_PASO_MIN * n, RED_TOPE_MIN)
            min * 60_000L
        }
    }

    fun conExito(m: MetricasSalud, anuncios: Int, trampas: Int, chollos: Int, ahoraMs: Long): MetricasSalud =
        m.copy(
            escaneosOk = sat(m.escaneosOk, 1),
            anunciosEvaluados = sat(m.anunciosEvaluados, anuncios),
            trampasDescartadas = sat(m.trampasDescartadas, trampas),
            chollosDetectados = sat(m.chollosDetectados, chollos),
            ultimoExitoMs = ahoraMs,
            erroresSeguidos = 0,
            bloqueosSeguidos = 0,
        )

    fun conError(m: MetricasSalud, mensaje: String, esBloqueo: Boolean, ahoraMs: Long): MetricasSalud {
        val base = m.copy(
            ultimoError = truncar(mensaje),
            ultimoErrorMs = ahoraMs,
            erroresSeguidos = sat(m.erroresSeguidos, 1),
        )
        return if (esBloqueo) {
            base.copy(bloqueos429 = sat(m.bloqueos429, 1), bloqueosSeguidos = sat(m.bloqueosSeguidos, 1), ultimoBloqueoMs = ahoraMs)
        } else {
            base.copy(erroresRed = sat(m.erroresRed, 1))
        }
    }

    /** Una línea, sin saltos; si supera [MAX_MENSAJE] se corta y acaba en "…". */
    fun truncar(mensaje: String): String {
        val s = mensaje.replace(Regex("\\s+"), " ").trim()
        return if (s.length <= MAX_MENSAJE) s else s.take(MAX_MENSAJE - 1).trimEnd() + "…"
    }

    /** 1234567 → "1.234.567" (separador español, independiente del Locale del sistema). */
    fun miles(n: Long): String {
        val s = kotlin.math.abs(n).toString()
        val sb = StringBuilder()
        s.forEachIndexed { i, c ->
            if (i > 0 && (s.length - i) % 3 == 0) sb.append('.')
            sb.append(c)
        }
        return (if (n < 0) "-" else "") + sb
    }

    private fun hace(ms: Long): String {
        val min = (ms.coerceAtLeast(0L) / 60_000L)
        return when {
            min < 1 -> "ahora mismo"
            min < 60 -> "hace $min min"
            else -> "hace ${min / 60} h"
        }
    }

    /** Resumen corto en español para la UI. */
    fun resumen(m: MetricasSalud, ahoraMs: Long): String {
        if (intentos(m) == 0L) return "Sin datos todavía"
        val tasa = "${tasaExitoPct(m)} % éxito"
        val anuncios = "${miles(m.anunciosEvaluados.toLong())} anuncios"
        return when (estado(m, ahoraMs)) {
            EstadoSalud.OPTIMO -> "Óptimo · $tasa · $anuncios"
            EstadoSalud.FRENADO -> "Frenado por Wallapop · ${hace(ahoraMs - m.ultimoBloqueoMs)} · $tasa"
            EstadoSalud.AVISO -> {
                val motivo = when {
                    m.erroresSeguidos >= ERRORES_SEGUIDOS_AVISO || m.bloqueosSeguidos > 0 ->
                        "${m.erroresSeguidos} errores seguidos"
                    m.ultimoExitoMs > 0L && ahoraMs - m.ultimoExitoMs > SIN_EXITO_AVISO_MS ->
                        "último éxito ${hace(ahoraMs - m.ultimoExitoMs)}"
                    else -> "tasa baja"
                }
                "Con incidencias · $motivo · $tasa"
            }
        }
    }
}
