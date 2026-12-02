import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import {
  calcularResumenMercado,
  estaEnPausaNocturna,
  formatearEvolucionPrecio,
  procesarPasada,
} from '../src/engine.mjs';
import { avisar, formatearCaptionHtml } from '../src/notifier.mjs';
import { escaparCsv, exportarChollos, registrarPrecio, saveDb } from '../src/storage.mjs';
import { validarConfig } from '../radar.mjs';

const RADAR_PATH = fileURLToPath(new URL('../radar.mjs', import.meta.url));
const BUSQUEDA = {
  nombre: 'PS5 Madrid',
  producto: 'ps5',
  lat: 40.4168,
  lon: -3.7038,
  radioKm: 30,
  precioMin: 100,
  precioMax: 300,
};

test('registrarPrecio guarda últimos 10 cambios y formatearEvolucionPrecio genera cadena', () => {
  const entrada = {};
  for (let i = 1; i <= 12; i++) {
    registrarPrecio(entrada, 400 - i * 10, i * 1000);
  }
  // Repetir último precio no duplica entrada
  registrarPrecio(entrada, 280, 99999);
  assert.equal(entrada.historialPrecios.length, 10);
  assert.equal(entrada.historialPrecios[0].p, 370);
  assert.equal(entrada.historialPrecios[9].p, 280);

  const evo = formatearEvolucionPrecio([
    { p: 280, t: 1 },
    { p: 240, t: 2 },
    { p: 199, t: 3 },
  ]);
  assert.equal(evo, '280 € → 240 € → 199 €');
});

test('calcularResumenMercado devuelve muestras, min, max, mediana, P25/P75 y umbral chollo', () => {
  const precios = [300, 320, 340, 360, 380, 400, 420, 440, 460, 480];
  const r = calcularResumenMercado(precios, BUSQUEDA, { descuentoMinimoPct: 25, minMuestras: 10 });
  assert.equal(r.muestras, 10);
  assert.equal(r.min, 300);
  assert.equal(r.max, 480);
  assert.equal(r.mediana, 390);
  assert.equal(r.p25, 345);
  assert.equal(r.p75, 435);
  assert.equal(r.referencia, 390);
  assert.equal(r.umbralChollo, 292.5);
  assert.equal(r.descuentoMinimoPct, 25);

  const vacio = calcularResumenMercado([], BUSQUEDA);
  assert.equal(vacio.muestras, 0);
  assert.equal(vacio.umbralChollo, null);
});

test('procesarPasada y notifier incluyen evolución de precios tras múltiples bajadas', async () => {
  const st = { vistos: {}, primeraPasada: true };
  const base = Array.from({ length: 12 }, (_, i) => ({
    id: `p-${i}`,
    title: `PS5 ${i}`,
    web_slug: `ps5-${i}`,
    price: { amount: 400 },
  }));
  procesarPasada(BUSQUEDA, base, st, { descuentoMinimoPct: 25, minMuestras: 10 }, 1000);

  // Primera bajada a 280 € (chollo)
  procesarPasada(
    BUSQUEDA,
    [{ id: 'p-0', title: 'PS5 0', web_slug: 'ps5-0', price: { amount: 280 } }],
    st,
    { descuentoMinimoPct: 25, minMuestras: 10 },
    2000,
  );
  // Segunda bajada a 220 € -> ahora hay 3 precios: 400 -> 280 -> 220
  const r3 = procesarPasada(
    BUSQUEDA,
    [{ id: 'p-0', title: 'PS5 0', web_slug: 'ps5-0', price: { amount: 220 } }],
    st,
    { descuentoMinimoPct: 25, minMuestras: 10 },
    3000,
  );
  assert.equal(r3.bajadas, 1);
  assert.equal(r3.avisosDetallados[0].evolucionPrecio, '400 € → 280 € → 220 €');
  assert.match(r3.avisos[0], /400 € → 280 € → 220 €/);

  const caption = formatearCaptionHtml(r3.avisosDetallados[0]);
  assert.match(caption, /400 € → 280 € → 220 €/);

  let enviadoBody = null;
  await avisar(
    r3.avisosDetallados[0],
    { TELEGRAM_TOKEN: 'TOK', TELEGRAM_CHAT_ID: '123' },
    async (_url, opts) => {
      enviadoBody = JSON.parse(opts.body);
      return { ok: true, status: 200 };
    },
  );
  assert.match(enviadoBody.text, /400 € → 280 € → 220 €/);
});

test('estaEnPausaNocturna soporta objeto configurable, cruce de medianoche y formato heredado', () => {
  assert.equal(estaEnPausaNocturna({ activa: true, desdeHora: 2, hastaHora: 7 }, 3), true);
  assert.equal(estaEnPausaNocturna({ activa: true, desdeHora: 2, hastaHora: 7 }, 10), false);
  assert.equal(estaEnPausaNocturna({ activa: false, desdeHora: 2, hastaHora: 7 }, 3), false);
  assert.equal(estaEnPausaNocturna({ activa: true, desdeHora: 23, hastaHora: 7 }, 23), true);
  assert.equal(estaEnPausaNocturna({ activa: true, desdeHora: 23, hastaHora: 7 }, 6), true);
  assert.equal(estaEnPausaNocturna({ activa: true, desdeHora: 23, hastaHora: 7 }, 12), false);
  assert.equal(estaEnPausaNocturna([2, 7], 4), true);

  assert.deepEqual(
    validarConfig({
      descuentoMinimoPct: 25,
      minMuestras: 10,
      pausaNocturna: { activa: true, desdeHora: 2, hastaHora: 7 },
      busquedas: [BUSQUEDA],
    }),
    [],
  );
});

test('CLI: --stats y --export (JSON y CSV escapado) funcionan con --db temporal', () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'snipr-r2-'));
  try {
    const dbPath = path.join(tmpDir, 'datos.json');
    const jsonOut = path.join(tmpDir, 'chollos.json');
    const csvOut = path.join(tmpDir, 'chollos.csv');

    const db = {
      'PS5 Madrid': {
        primeraPasada: false,
        vistos: Object.fromEntries(
          Array.from({ length: 10 }, (_, i) => [
            `id-${i}`,
            { titulo: `PS5 ${i}`, precio: 300 + i * 20, visto: Date.now(), url: `https://es.wallapop.com/item/id-${i}` },
          ]),
        ),
        chollos: [
          {
            tipo: 'bajada',
            titulo: 'PS5 Slim, "Edición" Especial',
            precio: 220,
            ref: 390,
            ahorro: 44,
            evolucionPrecio: '350 € → 280 € → 220 €',
            t: 1700000000000,
            url: 'https://es.wallapop.com/item/ps5-esp',
            imagenUrl: 'https://cdn.w/ps5.jpg',
          },
        ],
      },
    };
    saveDb(dbPath, db);

    const statsOut = execFileSync(process.execPath, [RADAR_PATH, '--stats', '--db', dbPath], { encoding: 'utf8' });
    assert.match(statsOut, /PS5 Madrid: 10 muestras/);
    assert.match(statsOut, /P25/);
    assert.match(statsOut, /umbral chollo/);

    execFileSync(process.execPath, [RADAR_PATH, '--export', jsonOut, '--db', dbPath], { encoding: 'utf8' });
    const exportedJson = JSON.parse(fs.readFileSync(jsonOut, 'utf8'));
    assert.equal(exportedJson.length, 1);
    assert.equal(exportedJson[0].evolucion, '350 € → 280 € → 220 €');

    execFileSync(process.execPath, [RADAR_PATH, '--export', csvOut, '--db', dbPath], { encoding: 'utf8' });
    const csv = fs.readFileSync(csvOut, 'utf8');
    assert.match(csv, /"PS5 Slim, ""Edición"" Especial"/);
    assert.equal(escaparCsv('a,b'), '"a,b"');
    assert.equal(exportarChollos(db, csvOut).total, 1);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});
