<p align="center">
  <img src="docs/icono.png" width="128" alt="Icono de Snipr">
</p>

<h1 align="center">Snipr</h1>

<p align="center">
  <b>El radar de chollos de Wallapop.</b><br>
  Vigila tus búsquedas cada minuto y te avisa en cuanto aparece algo muy por debajo de su precio habitual.
</p>

<p align="center">
  Android 8.0+ · Kotlin · sin dependencias · sin cuentas ni servidores
</p>

---

## Qué hace

- 🎯 **Vigila una búsqueda** (producto, ciudad, radio, rango de precio, descuento mínimo y palabras requeridas/excluidas) cada 50–80 segundos.
- 📊 **Pulso del mercado**: aprende el precio real del producto (mediana, rango y P25/P75) y muestra el umbral de chollo.
- 🔥 **Te avisa de los chollos**: anuncios por debajo de la referencia según tu descuento mínimo (por defecto 25 %).
- 📉 **Detecta bajadas de precio** en anuncios ya vistos y muestra su evolución.
- 🖼️ **Multi-foto, detalles y favoritos**: previsualización de fotos, galería en la ficha de detalle, guardar favoritos, compartir y abrir en Wallapop.
- 🧹 **Filtra las trampas**: «solo caja», rotos, para piezas, réplicas, bloqueados por iCloud, «cambio», «busco»…
- 🌙 **Pausa nocturna configurable** (por defecto 2:00–7:00), pausa rápida de 1 h y backoff automático si Wallapop frena peticiones.

## Capturas

<!-- CAPTURAS -->
_Próximamente._

## Instalación

1. Descarga `app-debug.apk` desde los artefactos de la última ejecución de CI (pestaña **Actions**) o compílalo tú (ver más abajo).
2. Instálalo en el móvil (permite «instalar apps de origen desconocido» si te lo pide) o con:
   ```sh
   adb install app/build/outputs/apk/debug/app-debug.apk
   ```

## Primer uso

1. Escribe el **producto** (p. ej. `ps5`), elige **ciudad** y **radio**, y pon el **precio mínimo y máximo** que te interesa. El mínimo sirve para ignorar anuncios con precios absurdos (1 €, 0 €).
2. Pulsa **Activar radar** y acepta el permiso de **notificaciones**.
3. En **Ajustes**, desactiva la **optimización de batería** para Snipr; si no, Android puede pararlo en segundo plano.
4. Deja que aprenda: en la primera pasada solo memoriza precios y no avisa. Hasta tener 10 precios de referencia avisa de todo lo que esté por debajo de tu máximo.

### Qué significa cada aviso

| Aviso | Significado |
|---|---|
| 🔥 **−XX % · precio** | Chollo: al menos un 25 % por debajo del precio de referencia. |
| 📉 **Bajada · precio** | Un anuncio que ya habías visto ha bajado de precio y ahora es interesante. |
| 👀 **precio · bajo tu máximo** | Aún no hay referencia suficiente, pero está por debajo de tu máximo. |

Cada aviso tiene los botones **Abrir en Wallapop** e **Ignorar**; la notificación fija del radar tiene **Detener**.

<!-- USUARIO-EXTRA -->

### Preguntas frecuentes

- **¿Qué hago si Android detiene el radar al apagar la pantalla?** Abre **Ajustes → Actividad en segundo plano** y permite que Snipr funcione sin la optimización de batería.
- **¿Por qué no avisa al principio?** La primera revisión guarda precios para aprender la referencia. Los avisos empiezan en revisiones posteriores si aparece un anuncio que cumple tus filtros.
- **¿Cómo cambio la búsqueda?** En **Radar**, pulsa **Detener radar**, modifica los filtros y vuelve a pulsar **Iniciar radar**.

## Cómo funciona por dentro

La arquitectura completa del monorepo (capas Android, módulos Node y diagrama) está detallada en [docs/ARQUITECTURA.md](docs/ARQUITECTURA.md). En resumen, la lógica Android está separada en capas bajo `com.radarchollos`:

- **Dominio** (`domain/Modelos.kt`, `domain/MotorChollos.kt`): modelos, normalización de texto, detección de trampas, precio de referencia y reglas de bajada.
- **Red** (`network/WallapopClient.kt`): consultas a la búsqueda de Wallapop ordenada por novedad, con `gzip`, timeouts de 15 s / 20 s y manejo de `429`/`403` respetando `Retry-After`.
- **Persistencia** (`data/Almacen.kt`): `SharedPreferences`; guarda hasta 600 anuncios vistos y 50 avisos. Solo datos del anuncio, **nunca del vendedor**.
- **Servicio** (`RadarService.kt`, `BootReceiver.kt`): servicio en primer plano que ejecuta el bucle y se reactiva al encender el móvil o al actualizar la app.
- **Interfaz** (`MainActivity.kt`, `Ui.kt`, `ui/`): vistas construidas en código con un sistema visual propio (tema oscuro/claro en `res/values*`).

### Flujo de una revisión

```mermaid
flowchart TD
    A["Inicio de ciclo"] --> B{"¿02:00–07:00?"}
    B -- Sí --> C["Pausa nocturna (10 min)"] --> A
    B -- No --> D["Buscar en Wallapop"]
    D -- "429 / 403" --> E["Espera 10→60 min<br/>(o Retry-After)"] --> A
    D -- "Error de red" --> F["Espera 2→10 min"] --> A
    D -- OK --> H{"¿Anuncio ya visto?"}
    H -- Sí --> I{"¿Ha bajado ≥ 5 % y ≥ 1 €?"}
    I -- No --> P
    I -- Sí --> J
    H -- No --> J["Evaluar"]
    J -- "Descartado" --> P
    J -- "Normal" --> P
    J -- "Chollo / Bajo máximo" --> N{"¿Primera pasada?"}
    N -- Sí --> P
    N -- No --> O["Notificación + historial"] --> P
    P["Guardar vistos"] --> Q["Espera aleatoria 50–80 s"] --> A
```

### Reglas

1. **Descarte**: precio no válido o por debajo del mínimo, vendido, reservado, o texto (normalizado sin tildes) que coincide con la lista de trampas.
2. **Referencia**: mediana de los precios válidos entre el mínimo y 3× el máximo. Necesita **10 muestras**; con **20 o más** recorta el 5 % por cada extremo.
3. **Chollo**: precio ≤ máximo y ≤ 75 % de la referencia. Sin referencia aún → aviso «bajo tu máximo».
4. **Bajadas**: si un anuncio visto baja ≥ 5 % y ≥ 1 € por debajo del último precio avisado, se reevalúa.

### Por qué un servicio en primer plano

Las tareas periódicas normales de Android tienen un mínimo de 15 minutos; para revisar cada minuto hace falta un servicio en primer plano (`specialUse`) con notificación fija. Para ahorrar batería usa esperas interrumpibles, intervalos aleatorios y la pausa nocturna.

## Desarrollo

Requisitos: **JDK 17**, **Android SDK 35** (`sdk.dir` en `local.properties` o `ANDROID_HOME`) y **Node 20+** para el prototipo.

```sh
./gradlew assembleDebug          # compilar el APK debug
./gradlew assembleRelease        # compilar el APK release (R8 + shrinkResources)
./gradlew testDebugUnitTest      # tests unitarios de la app
./gradlew lintDebug              # análisis estático Android Lint
cd prototipo-node && npm test    # tests del prototipo Node
```

La integración continua (`.github/workflows/ci.yml`) compila debug y release, ejecuta `lintDebug` y los tests de Kotlin y Node en cada push, y publica `app-debug.apk` como artefacto.

### Estructura

```
app/                    App Android Snipr
  src/main/java/…       Kotlin (domain, network, data, ui, servicio)
  src/main/res/         Tema, colores, iconos y drawables
  src/test/             Tests unitarios JVM
prototipo-node/         Prototipo de escritorio en Node con Telegram (fotos, --stats, --export)
docs/                   Icono y capturas para este README
```

### Prototipo Node

`prototipo-node/` ofrece paridad de motor para ejecutar en un ordenador o servidor: alertas por consola, Telegram (con foto), Discord o ntfy, filtros de palabras y descuento, pausa nocturna configurable, `--stats`, `--analytics`, `--export` (JSON/CSV), `--dashboard` y sincronización de backups con Android. Ver su [README](prototipo-node/README.md) y la [guía de despliegue 24/7](docs/DESPLIEGUE.md).

## Aviso

Snipr no está afiliado a Wallapop. Usa la búsqueda pública con un ritmo moderado y no guarda datos de vendedores. Úsalo de forma responsable.
