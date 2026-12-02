# Despliegue 24/7 de Snipr (prototipo Node)

Guía rápida para ejecutar el radar de `prototipo-node/` de forma continua en un servidor propio o Raspberry Pi.

## Variables de entorno (notificaciones)

| Variable | Uso |
|---|---|
| `TELEGRAM_TOKEN`, `TELEGRAM_CHAT_ID` | Alertas por Telegram (`sendPhoto` con botón inline y fallback a `sendMessage`). |
| `DISCORD_WEBHOOK_URL` | Embeds enriquecidos a un canal de Discord (también configurable en `config.json`). |
| `NTFY_TOPIC`, `NTFY_URL` | Notificaciones push vía [ntfy](https://ntfy.sh) (por defecto `https://ntfy.sh`). |

## Opción 1: Docker

```sh
cd prototipo-node
docker build -t snipr-node .

# Dashboard local con healthcheck en /api/health
docker run -d --name snipr-dashboard \
  --restart unless-stopped \
  -p 127.0.0.1:8787:8787 \
  -v "$PWD/config.json:/app/config.json:ro" \
  -v "$PWD/datos.json:/app/datos.json" \
  snipr-node

# Bucle de vigilancia 24/7 con Telegram/Discord/ntfy
docker run -d --name snipr-radar \
  --restart unless-stopped \
  -e TELEGRAM_TOKEN=... -e TELEGRAM_CHAT_ID=... \
  -v "$PWD/config.json:/app/config.json:ro" \
  -v "$PWD/datos.json:/app/datos.json" \
  snipr-node node radar.mjs
```

## Opción 2: systemd (Linux)

1. Copia `prototipo-node/` a `/opt/snipr/prototipo-node` y crea `/etc/snipr/snipr.env` con tus credenciales (`chmod 600`).
2. Instala el servicio desde `prototipo-node/snipr-radar.service.example`:
   ```sh
   sudo cp prototipo-node/snipr-radar.service.example /etc/systemd/system/snipr-radar.service
   sudo systemctl daemon-reload
   sudo systemctl enable --now snipr-radar
   sudo journalctl -u snipr-radar -f
   ```

## Sincronización de backups con Snipr Android

```sh
# Exportar desde Node para importar en Ajustes de Snipr Android
node radar.mjs --export-android backup-android.json

# Importar un backup generado en Snipr Android
node radar.mjs --import-android backup-android.json
```

## Analítica y diagnóstico CLI

```sh
node radar.mjs --dry-run      # prueba sin escribir datos.json ni avisar
node radar.mjs --stats        # pulso del mercado aprendido
node radar.mjs --analytics    # mejores horas (0–23 h), top chollos y mayores bajadas
```
