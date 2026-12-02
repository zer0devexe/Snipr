import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { calcularAnalitica } from '../src/analytics.mjs';
import { iniciarDashboard } from '../src/dashboard.mjs';
import { saveDb } from '../src/storage.mjs';

const RADAR_PATH = fileURLToPath(new URL('../radar.mjs', import.meta.url));

test('calcularAnalitica calcula distribución 0-23 h, top chollos, mayores bajadas y eficiencia', () => {
  const h14 = new Date(2026, 5, 10, 14, 15, 0).getTime();
  const h18 = new Date(2026, 5, 10, 18, 30, 0).getTime();
  const db = {
    'PS5 Madrid': {
      vistos: {
        a: {
          titulo: 'PS5 Slim',
          precio: 200,
          url: 'https://es.wallapop.com/item/a',
          historialPrecios: [
            { p: 320, t: 1000 },
            { p: 260, t: 2000 },
            { p: 200, t: 3000 },
          ],
        },
        b: { titulo: 'PS5 caja vacía', precio: 50, descartado: true },
        c: { titulo: 'PS5 normal', precio: 380 },
      },
      chollos: [
        { titulo: 'PS5 Slim', precio: 200, ref: 400, ahorro: 50, t: h14, url: 'https://es.wallapop.com/item/a' },
        { titulo: 'PS5 Pro', precio: 500, ref: 700, ahorro: 29, t: h14, url: 'https://es.wallapop.com/item/p' },
        { titulo: 'PS5 Fat', precio: 240, ref: 360, ahorro: 33, t: h18, url: 'https://es.wallapop.com/item/f' },
      ],
    },
  };

  const a = calcularAnalitica(db);
  assert.equal(a.porHora.length, 24);
  assert.equal(a.porHora[14], 2);
  assert.equal(a.porHora[18], 1);
  assert.deepEqual(a.mejorHora, { hora: 14, cantidad: 2 });
  assert.equal(a.topChollos[0].titulo, 'PS5 Slim');
  assert.equal(a.topChollos[0].ahorroEur, 200);
  assert.equal(a.mayoresBajadas.length, 1);
  assert.equal(a.mayoresBajadas[0].caidaEur, 120);
  assert.equal(a.mayoresBajadas[0].evolucion, '320 € → 260 € → 200 €');
  assert.deepEqual(a.eficienciaFiltros, { totalVistos: 3, descartados: 1, validos: 2, tasaDescartePct: 33 });

  const vacio = calcularAnalitica({});
  assert.equal(vacio.mejorHora, null);
  assert.equal(vacio.topChollos.length, 0);
  assert.equal(vacio.mayoresBajadas.length, 0);
  assert.equal(vacio.eficienciaFiltros.tasaDescartePct, 0);
});

test('CLI --analytics y GET /api/analytics devuelven analítica completa', async () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'snipr-r7-'));
  const dbPath = path.join(tmpDir, 'datos.json');
  const t = new Date(2026, 5, 10, 20, 0, 0).getTime();
  const db = {
    'PS5 Madrid': {
      vistos: {
        x: {
          titulo: 'PS5 Rebajada',
          precio: 210,
          historialPrecios: [{ p: 310, t: 1 }, { p: 210, t: 2 }],
          url: 'https://es.wallapop.com/item/x',
        },
      },
      chollos: [
        { titulo: 'PS5 Rebajada', precio: 210, ref: 380, ahorro: 45, t, url: 'https://es.wallapop.com/item/x' },
      ],
    },
  };
  saveDb(dbPath, db);

  const out = execFileSync(process.execPath, [RADAR_PATH, '--analytics', '--db', dbPath], { encoding: 'utf8' });
  assert.match(out, /Mejor hora: 20:00/);
  assert.match(out, /PS5 Rebajada/);

  const { server, host, port } = await iniciarDashboard({
    port: 0,
    dbFile: dbPath,
    config: { busquedas: [{ nombre: 'PS5 Madrid', producto: 'ps5', precioMax: 300 }] },
  });
  try {
    const res = await fetch(`http://${host}:${port}/api/analytics`);
    assert.equal(res.status, 200);
    const json = await res.json();
    assert.equal(json.porHora[20], 1);
    assert.equal(json.mayoresBajadas[0].caidaEur, 100);

    const html = await (await fetch(`http://${host}:${port}/`)).text();
    assert.match(html, /Analítica y Mejores Horas/);
    assert.match(html, /id="analytics-section"/);
  } finally {
    await new Promise(resolve => server.close(resolve));
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});
