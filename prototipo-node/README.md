# Radar de chollos (prototipo Node)

Consulta Wallapop periódicamente y avisa de anuncios por debajo del precio habitual. Solo Node estándar (≥ 20), sin dependencias.

## Qué hace
- Busca los anuncios más recientes de cada búsqueda de `config.json`.
- Aprende un precio de referencia (mediana de lo visto, sin outliers fuera de 0,3x–3x).
- Descarta anuncios trampa (solo caja, rotos, fundas, réplicas, iCloud…), reservados y vendidos.
- Avisa de chollos (≥ `descuentoMinimo` bajo la referencia), de anuncios bajo tu máximo mientras aún aprende, y de bajadas de precio que convierten un anuncio visto en chollo (una sola vez).
- Guarda el estado en `datos.json` (escritura atómica); purga anuncios no vistos en 30 días.

## Uso
```sh
npm start                              # bucle (cada 50–80 s, pausa nocturna)
npm run once                           # una pasada
node radar.mjs --fixture resp.json     # usa un JSON local en vez de Wallapop
node radar.mjs --dry-run               # simula una pasada sin modificar datos.json ni avisar
node radar.mjs --stats                 # resumen de mercado aprendido por búsqueda
node radar.mjs --export chollos.csv    # exporta chollos guardados (.json o .csv)
node radar.mjs --export-android b.json # exporta backup compatible con Snipr Android
node radar.mjs --import-android b.json # importa backup JSON desde Snipr Android
node radar.mjs --dashboard 8787        # dashboard web local (incluye /api/health)
npm test
```
La primera pasada solo aprende; no avisa.

## config.json
| Campo | Significado |
|---|---|
| `descuentoMinimo` | Fracción bajo la referencia para ser chollo (0–1, p. ej. `0.25`) |
| `descuentoMinimoPct` | Opcional: porcentaje de descuento mínimo (1–99, por defecto `25`; admite sobrescritura por búsqueda) |
| `minMuestras` | Muestras necesarias antes de usar la referencia |
| `pausaNocturna` | `{ activa, desdeHora, hastaHora }` (o `[desde, hasta]` heredado) en horas 0–24 sin consultar |
| `busquedas[]` | `nombre`, `producto`, `lat`, `lon`, `radioKm`, `precioMin` (opcional), `precioMax`, `palabrasRequeridas` (opcional), `palabrasExcluidas` (opcional), `descuentoMinimoPct` (opcional) |

Se valida al arrancar; si hay errores se explican y el programa sale.

## Telegram
Define `TELEGRAM_TOKEN` (token del bot de @BotFather) y `TELEGRAM_CHAT_ID`. Sin ellas los avisos salen solo por consola.
Si el anuncio incluye foto (`imagenUrl`), la alerta se envía con `sendPhoto` (caption en HTML y botón inline **Abrir en Wallapop**); si no hay foto o `sendPhoto` falla, hace fallback automático a `sendMessage`.
