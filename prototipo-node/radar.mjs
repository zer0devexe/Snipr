// Radar de chollos de Wallapop.
// Uso:  node radar.mjs                   -> bucle (una consulta por búsqueda cada 50–80 s)
//       node radar.mjs --once            -> una sola pasada
//       node radar.mjs --fixture f.json  -> usa un JSON local en vez de Wallapop (pruebas)
//       node radar.mjs --db ruta.json    -> usa otro archivo de estado en vez de datos.json
// Avisos por Telegram si existen TELEGRAM_TOKEN y TELEGRAM_CHAT_ID; si no, por consola.
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  calcularResumenMercado,
  estaEnPausaNocturna,
  procesarPasada,
} from './src/engine.mjs';
import { avisar } from './src/notifier.mjs';
import { exportarChollos, loadDb, saveDb } from './src/storage.mjs';
import { fetchItems } from './src/wallapop.mjs';

export {
  calcularResumenMercado,
  esBajadaSignificativa,
  estaEnPausaNocturna,
  evaluar,
  formatearEvolucionPrecio,
  median,
  normalizar,
  podarVistos,
  procesarPasada,
  purgarAntiguos,
  referencia,
} from './src/engine.mjs';
export { exportarChollos, registrarPrecio } from './src/storage.mjs';
export { extraerImagenes, extraerItems } from './src/wallapop.mjs';

// Devuelve la lista de errores de config (vacía si es válida).
export function validarConfig(c) {
  const e = [];
  if (!c || typeof c !== 'object') return ['config.json debe ser un objeto'];
  if (c.descuentoMinimoPct != null && !(Number.isFinite(c.descuentoMinimoPct) && c.descuentoMinimoPct > 0 && c.descuentoMinimoPct < 100)) {
    e.push('descuentoMinimoPct debe estar entre 1 y 99');
  } else if (c.descuentoMinimo != null && !(c.descuentoMinimo > 0 && c.descuentoMinimo < 1)) {
    e.push('descuentoMinimo debe estar entre 0 y 1 (p. ej. 0.25)');
  } else if (c.descuentoMinimo == null && c.descuentoMinimoPct == null) {
    e.push('descuentoMinimo debe estar entre 0 y 1 (p. ej. 0.25)');
  }
  if (!(Number.isInteger(c.minMuestras) && c.minMuestras > 0)) e.push('minMuestras debe ser un entero > 0');
  const pn = c.pausaNocturna;
  const pnArrayOk = Array.isArray(pn) && pn.length === 2 && pn.every(h => Number.isInteger(h) && h >= 0 && h <= 24);
  const pnObjOk =
    pn &&
    typeof pn === 'object' &&
    !Array.isArray(pn) &&
    typeof pn.activa === 'boolean' &&
    Number.isInteger(pn.desdeHora) &&
    pn.desdeHora >= 0 &&
    pn.desdeHora <= 24 &&
    Number.isInteger(pn.hastaHora) &&
    pn.hastaHora >= 0 &&
    pn.hastaHora <= 24;
  if (!pnArrayOk && !pnObjOk) {
    e.push('pausaNocturna debe ser [horaInicio, horaFin] o { activa, desdeHora, hastaHora } entre 0 y 24');
  }
  if (!Array.isArray(c.busquedas) || !c.busquedas.length) e.push('busquedas debe ser una lista no vacía');
  else
    c.busquedas.forEach((b, i) => {
      const n = `busquedas[${i}]${b?.nombre ? ` (${b.nombre})` : ''}`;
      if (!b?.nombre || typeof b.nombre !== 'string') e.push(`${n}: falta "nombre"`);
      if (!b?.producto || typeof b.producto !== 'string') e.push(`${n}: falta "producto"`);
      if (!(Number.isFinite(b?.lat) && Math.abs(b.lat) <= 90)) e.push(`${n}: "lat" inválida`);
      if (!(Number.isFinite(b?.lon) && Math.abs(b.lon) <= 180)) e.push(`${n}: "lon" inválida`);
      if (!(b?.radioKm > 0)) e.push(`${n}: "radioKm" debe ser > 0`);
      if (!(b?.precioMax > 0)) e.push(`${n}: "precioMax" debe ser > 0`);
      if (b?.precioMin != null && !(b.precioMin >= 0 && b.precioMin < b.precioMax))
        e.push(`${n}: "precioMin" debe ser >= 0 y menor que precioMax`);
      if (b?.descuentoMinimoPct != null && !(Number.isFinite(b.descuentoMinimoPct) && b.descuentoMinimoPct > 0 && b.descuentoMinimoPct < 100))
        e.push(`${n}: "descuentoMinimoPct" debe estar entre 1 y 99`);
      if (b?.palabrasRequeridas != null && !Array.isArray(b.palabrasRequeridas))
        e.push(`${n}: "palabrasRequeridas" debe ser una lista`);
      if (b?.palabrasExcluidas != null && !Array.isArray(b.palabrasExcluidas))
        e.push(`${n}: "palabrasExcluidas" debe ser una lista`);
    });
  return e;
}

function leerArgValor(argv, flag) {
  const idx = argv.indexOf(flag);
  if (idx === -1) return null;
  const val = argv[idx + 1];
  if (!val || val.startsWith('--')) {
    console.error(`Falta la ruta para ${flag}. Ejemplo: node radar.mjs ${flag} ./archivo.json`);
    process.exit(1);
  }
  return val;
}

function cargarConfig() {
  let c;
  try {
    c = JSON.parse(fs.readFileSync(new URL('./config.json', import.meta.url), 'utf8'));
  } catch (e) {
    console.error(`No se pudo leer config.json: ${e.message}`);
    process.exit(1);
  }
  const errores = validarConfig(c);
  if (errores.length) {
    console.error('config.json no es válido:\n - ' + errores.join('\n - '));
    process.exit(1);
  }
  return c;
}

function sleep(ms, signal) {
  if (signal?.aborted) return Promise.resolve();
  return new Promise(resolve => {
    const onAbort = () => {
      clearTimeout(timer);
      resolve();
    };
    const timer = setTimeout(() => {
      signal?.removeEventListener('abort', onAbort);
      resolve();
    }, ms);
    signal?.addEventListener('abort', onAbort, { once: true });
  });
}

const isMain = Boolean(process.argv[1]) && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url);

if (isMain) {
  const args = process.argv.slice(2);
  const ONCE = args.includes('--once');
  const STATS = args.includes('--stats');
  const EXPORT = leerArgValor(args, '--export');
  const FIXTURE = leerArgValor(args, '--fixture');
  const DB_ARG = leerArgValor(args, '--db');
  const CONFIG = cargarConfig();
  const DB_FILE = DB_ARG ? path.resolve(DB_ARG) : fileURLToPath(new URL('./datos.json', import.meta.url));

  if (STATS) {
    const db = loadDb(DB_FILE);
    for (const b of CONFIG.busquedas) {
      const st = db[b.nombre];
      const precios = Object.values(st?.vistos ?? {})
        .filter(v => !v?.descartado && Number.isFinite(v?.precio))
        .map(v => v.precio);
      const r = calcularResumenMercado(precios, b, CONFIG);
      if (!r.muestras) {
        console.log(`${b.nombre}: sin muestras todavía`);
      } else {
        const umbral = r.umbralChollo != null ? `${r.umbralChollo} € (−${r.descuentoMinimoPct} %)` : 'aprendiendo';
        console.log(
          `${b.nombre}: ${r.muestras} muestras · min ${r.min} € · P25 ${r.p25} € · mediana ${r.mediana} € · P75 ${r.p75} € · max ${r.max} € · umbral chollo ${umbral}`,
        );
      }
    }
    process.exit(0);
  }

  if (EXPORT) {
    const db = loadDb(DB_FILE);
    try {
      const res = exportarChollos(db, EXPORT);
      console.log(`Exportados ${res.total} chollos (${res.formato.toUpperCase()}) en ${res.ruta}`);
      process.exit(0);
    } catch (e) {
      console.error(e.message);
      process.exit(1);
    }
  }

  if (FIXTURE && !fs.existsSync(FIXTURE)) {
    console.error(`No se encontró el archivo fixture: ${FIXTURE}`);
    process.exit(1);
  }

  const db = loadDb(DB_FILE);
  const shutdownController = new AbortController();
  let shuttingDown = false;

  const onSignal = sig => {
    if (shuttingDown) return;
    shuttingDown = true;
    console.log(`\nRecibido ${sig}, cerrando limpiamente...`);
    shutdownController.abort();
  };
  process.on('SIGINT', onSignal);
  process.on('SIGTERM', onSignal);

  async function revisar(b) {
    const key = b.nombre;
    db[key] ??= { vistos: {}, primeraPasada: true };
    const st = db[key];
    const items = await fetchItems(b, { fixture: FIXTURE, signal: shutdownController.signal });
    const { nuevos, bajadas, avisosDetallados, ref, totalMuestras } = procesarPasada(b, items, st, CONFIG);
    for (const aviso of avisosDetallados) await avisar(aviso);
    const cambios = bajadas > 0 ? `${nuevos} nuevos, ${bajadas} bajadas` : `${nuevos} nuevos`;
    console.log(
      `[${new Date().toLocaleTimeString('es-ES')}] ${key}: ${items.length} anuncios, ${cambios} · referencia ${ref ? Math.round(ref) + ' €' : 'aún aprendiendo'} (${totalMuestras} muestras)`,
    );
    saveDb(DB_FILE, db);
  }

  let espera = 0;
  do {
    const h = new Date().getHours();
    if (!FIXTURE && estaEnPausaNocturna(CONFIG.pausaNocturna, h)) {
      await sleep(10 * 60_000, shutdownController.signal);
      continue;
    }
    for (let i = 0; i < CONFIG.busquedas.length; i++) {
      if (shuttingDown) break;
      const b = CONFIG.busquedas[i];
      try {
        await revisar(b);
        espera = 0;
      } catch (e) {
        if (shuttingDown) break;
        console.error(`${b.nombre}: ${e.message}`);
        if (e.frenar) {
          espera = Math.min((espera || 5) * 2, 60);
          const pausaMs = e.retryAfterSec ? Math.max(espera * 60_000, e.retryAfterSec * 1000) : espera * 60_000;
          const pausaMin = Math.ceil(pausaMs / 60_000);
          console.error(`Wallapop nos frena: pausa de ${pausaMin} min`);
          await sleep(pausaMs, shutdownController.signal);
        }
      }
      const hayMasBusquedas = i < CONFIG.busquedas.length - 1;
      if (!shuttingDown && hayMasBusquedas && !FIXTURE) {
        await sleep(2000 + Math.random() * 3000, shutdownController.signal);
      }
    }
    if (!ONCE && !shuttingDown) await sleep(50_000 + Math.random() * 30_000, shutdownController.signal); // 50–80 s, no exactamente 60
  } while (!ONCE && !shuttingDown);
}
