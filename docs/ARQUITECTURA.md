# Arquitectura de Snipr

Snipr es un monorepo sin dependencias de runtime (solo SDK estándar de Android y Node.js ≥ 20) compuesto por dos implementaciones con paridad de motor:

- **`app/`**: aplicación nativa Android en Kotlin.
- **`prototipo-node/`**: versión CLI + dashboard web local en Node.js con alertas por consola, Telegram, Discord y ntfy.

## Diagrama de arquitectura

```mermaid
flowchart LR
    subgraph Android["Android (app/src/main/java/com/radarchollos)"]
        UI["MainActivity · Ui.kt\nui/RadarVisual · ui/DetalleAvisoDialog\nui/ImagenLoader · ui/AvisoCardFormatter"]
        SVC["RadarService (FGS specialUse)\nBootReceiver"]
        DOM["domain/\nModelos · MotorChollos"]
        NET["network/\nWallapopClient"]
        DAT["data/\nAlmacen (SharedPreferences)"]
        UI <--> DAT
        UI --> SVC
        SVC --> NET
        SVC --> DOM
        SVC --> DAT
    end

    subgraph Node["Prototipo Node (prototipo-node/)"]
        CLI["radar.mjs (CLI)\n--once · --dry-run · --stats\n--export · --dashboard"]
        ENG["src/engine.mjs"]
        WAL["src/wallapop.mjs"]
        STO["src/storage.mjs (datos.json)"]
        NOT["src/notifier.mjs\nTelegram · Discord · ntfy"]
        DSH["src/dashboard.mjs (127.0.0.1)"]
        CLI --> WAL
        CLI --> ENG
        CLI --> STO
        CLI --> NOT
        CLI --> DSH
        DSH --> STO
        DSH --> ENG
    end

    API[("Wallapop API v3")]
    NET --> API
    WAL --> API
```

## Capas Android (`com.radarchollos`)

| Capa | Archivos | Responsabilidad |
|---|---|---|
| **Dominio** | `domain/Modelos.kt`, `domain/MotorChollos.kt` | Modelos (`Ciudad`, `Busqueda`, `Anuncio`, `Veredicto`), normalización `NFD`, filtros de trampas/palabras, mediana recortada y detección de bajadas. |
| **Red** | `network/WallapopClient.kt` | Consultas HTTP con `gzip`, `User-Agent`, seguimiento de redirecciones, `Retry-After` en `429`/`403` y extracción de fotos del anuncio. |
| **Persistencia** | `data/Almacen.kt` | `SharedPreferences` sincronizado (`synchronized`), saneamiento de búsqueda, poda de vistos (máx. 600) y chollos/favoritos. Nunca guarda datos del vendedor. |
| **Servicio** | `RadarService.kt`, `BootReceiver.kt` | Bucle de vigilancia en primer plano (`50–80 s`, pausa nocturna, backoff progresivo), notificaciones con miniatura `largeIcon` y reactivación tras reinicio. |
| **Interfaz** | `MainActivity.kt`, `Ui.kt`, `ui/*` | Vistas programáticas sin XML de layout, radar animado (`RadarVisual`), carga asíncrona con `LruCache` (`ImagenLoader`), detalle con galería (`DetalleAvisoDialog`) y formateo de avisos. |

## Módulos Node (`prototipo-node/src/`)

- **`wallapop.mjs`**: consulta la API v3 (o `--fixture`) y extrae `imagenUrl` + lista deduplicada `imagenes`.
- **`engine.mjs`**: motor puro con paridad Android (trampas, `palabrasRequeridas`/`palabrasExcluidas`, `descuentoMinimoPct`, `calcularResumenMercado`, `estaEnPausaNocturna`, evolución de precios).
- **`storage.mjs`**: persistencia atómica en `datos.json` (`.tmp` + rename), historial de últimos 10 precios por anuncio y exportación JSON/CSV (`escaparCsv`).
- **`backup.mjs`**: conversión bidireccional validada entre el backup JSON v1 de Snipr Android (`Almacen.exportarBackupJson`/`importarBackupJson`) y `config.json` + `datos.json` (`--import-android` / `--export-android`).
- **`notifier.mjs`**: consola + Telegram (`sendPhoto` con botón inline y fallback a `sendMessage`) + Discord Webhook (embeds) + ntfy.
- **`dashboard.mjs`**: servidor HTTP local (`127.0.0.1`) sin dependencias con pulso del mercado, galería de chollos, filtros instantáneos, auto-refresco 30 s, `GET /api/health` y descarga CSV.
