import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { performance } from 'node:perf_hooks';
import { exportarBackupAndroid, importarBackupAndroid } from '../src/backup.mjs';
import { iniciarDashboard } from '../src/dashboard.mjs';
import { calcularResumenMercado, procesarPasada } from '../src/engine.mjs';
import { saveDb } from '../src/storage.mjs';

const RADAR_PATH = fileURLToPath(new URL('../radar.mjs', import.meta.url));

test('backup.mjs: round-trip Android ↔ Node preserva radares, filtros, pausa y chollos', () => {
  const cfgOrigen = {
    descuentoMinimo: 0.3,
    descuentoMinimoPct: 30,
    minMuestras: 10,
    pausaNocturna: { activa: true, desdeHora: 1, hastaHora: 6 },
    busquedas: [
      {
        nombre: 'PS5 Barcelona',
        producto: 'ps5 slim',
        lat: 41.3874,
        lon: 2.1686,
        radioKm: 25,
        precioMin: 120,
        precioMax: 320,
        palabrasRequeridas: ['slim'],
        palabrasExcluidas: ['digital'],
        descuentoMinimoPct: 30,
      },
    ],
  };
  const dbOrigen = {
    'PS5 Barcelona': {
      primeraPasada: false,
      vistos: {},
      chollos: [
        {
          tipo: 'chollo',
          titulo: 'PS5 Slim Nueva',
          precio: 240,
          ref: 380,
          ahorro: 37,
          t: 1700000000000,
          url: 'https://es.wallapop.com/item/ps5-bcn',
          imagenUrl: 'https://cdn.w/ps5-bcn.jpg',
        },
      ],
    },
  };

  const backup = exportarBackupAndroid(cfgOrigen, dbOrigen, 1700000001000);
  assert.equal(backup.version, 1);
  assert.equal(backup.radares.length, 1);
  assert.equal(backup.radares[0].id, 'principal');
  assert.equal(backup.radares[0].busqueda.ciudad, 'Barcelona');
  assert.equal(backup.chollos.length, 1);
  assert.equal(backup.chollos[0].img, 'https://cdn.w/ps5-bcn.jpg');

  const { config: cfgRest, db: dbRest } = importarBackupAndroid(JSON.stringify(backup));
  assert.equal(cfgRest.descuentoMinimoPct, 30);
  assert.deepEqual(cfgRest.pausaNocturna, { activa: true, desdeHora: 1, hastaHora: 6 });
  assert.equal(cfgRest.busquedas[0].producto, 'ps5 slim');
  assert.deepEqual(cfgRest.busquedas[0].palabrasRequeridas, ['slim']);
  assert.equal(dbRest['PS5 Barcelona'].chollos.length, 1);
  assert.equal(dbRest['PS5 Barcelona'].chollos[0].url, 'https://es.wallapop.com/item/ps5-bcn');

  assert.throws(() => importarBackupAndroid({ version: 99, radares: [] }), /Versión/);
});

test('CLI: --export-android y --import-android funcionan en archivos temporales', () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'snipr-r6-'));
  try {
    const dbPath = path.join(tmpDir, 'datos.json');
    const backupPath = path.join(tmpDir, 'android-backup.json');
    const cfgOut = path.join(tmpDir, 'config-import.json');
    const dbOut = path.join(tmpDir, 'datos-import.json');

    saveDb(dbPath, {
      'PS5 Madrid': {
        primeraPasada: false,
        vistos: {},
        chollos: [
          {
            tipo: 'chollo',
            titulo: 'PS5 Test',
            precio: 230,
            ref: 380,
            ahorro: 39,
            t: 1700000000000,
            url: 'https://es.wallapop.com/item/ps5-test',
          },
        ],
      },
    });

    execFileSync(process.execPath, [RADAR_PATH, '--export-android', backupPath, '--db', dbPath], { encoding: 'utf8' });
    const backup = JSON.parse(fs.readFileSync(backupPath, 'utf8'));
    assert.equal(backup.version, 1);
    assert.equal(backup.chollos.length, 1);

    execFileSync(
      process.execPath,
      [RADAR_PATH, '--import-android', backupPath, '--config', cfgOut, '--db', dbOut],
      { encoding: 'utf8' },
    );
    const importedCfg = JSON.parse(fs.readFileSync(cfgOut, 'utf8'));
    const importedDb = JSON.parse(fs.readFileSync(dbOut, 'utf8'));
    assert.equal(importedCfg.busquedas.length, 1);
    assert.equal(importedDb['PS5 Madrid'].chollos.length, 1);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('dashboard expone GET /api/health e indicador en la cabecera', async () => {
  const ahora = Date.now();
  const { server, host, port } = await iniciarDashboard({
    port: 0,
    dbFile: '/tmp/inexistente.json',
    config: { busquedas: [{ nombre: 'PS5 Madrid', producto: 'ps5', precioMax: 300 }] },
    loadDbFn: () => ({
      'PS5 Madrid': {
        vistos: { a: { precio: 350, visto: ahora }, b: { precio: 360, visto: ahora } },
        chollos: [{ titulo: 'PS5', precio: 220, t: ahora, url: 'https://es.wallapop.com/item/1' }],
      },
    }),
  });
  try {
    const resHealth = await fetch(`http://${host}:${port}/api/health`);
    assert.equal(resHealth.status, 200);
    const health = await resHealth.json();
    assert.equal(health.ok, true);
    assert.equal(health.busquedas, 1);
    assert.equal(health.totalVistos, 2);
    assert.equal(health.totalChollos, 1);
    assert.ok(typeof health.uptimeSec === 'number' && health.uptimeSec >= 0);
    assert.equal(health.ultimaActividad, new Date(ahora).toISOString());

    const html = await (await fetch(`http://${host}:${port}/`)).text();
    assert.match(html, /id="health-badge"/);
    assert.match(html, /En línea/);
  } finally {
    await new Promise(resolve => server.close(resolve));
  }
});

test('rendimiento: procesarPasada y calcularResumenMercado con 2000 anuncios terminan en <500 ms', () => {
  const b = { nombre: 'Stress', producto: 'ps5', precioMin: 100, precioMax: 400 };
  const items = Array.from({ length: 2000 }, (_, i) => ({
    id: `stress-${i}`,
    title: i % 10 === 0 ? 'PS5 caja vacía' : `PS5 Slim ${i}`,
    web_slug: `ps5-slim-${i}`,
    price: { amount: 200 + (i % 250) },
  }));
  const st = { vistos: {}, primeraPasada: false };

  const t0 = performance.now();
  const res = procesarPasada(b, items, st, { descuentoMinimoPct: 25, minMuestras: 10 }, Date.now());
  const precios = items.map(it => it.price.amount);
  const resumen = calcularResumenMercado(precios, b, { descuentoMinimoPct: 25, minMuestras: 10 });
  const elapsedMs = performance.now() - t0;

  assert.equal(res.nuevos, 2000);
  assert.ok(resumen.muestras > 1000);
  assert.ok(elapsedMs < 500, `Esperado <500 ms, tardó ${elapsedMs.toFixed(1)} ms`);
});
