import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { iniciarDashboard } from '../src/dashboard.mjs';
import { saveDb } from '../src/storage.mjs';

const CONFIG = {
  descuentoMinimoPct: 25,
  minMuestras: 10,
  pausaNocturna: { activa: true, desdeHora: 2, hastaHora: 7 },
  busquedas: [
    {
      nombre: 'PS5 <Madrid>',
      producto: 'ps5',
      lat: 40.4168,
      lon: -3.7038,
      radioKm: 30,
      precioMin: 100,
      precioMax: 300,
    },
  ],
};

test('dashboard sirve /, /api/stats, /api/chollos, /api/export.csv, escapa XSS y devuelve 404', async () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'snipr-dash-'));
  const dbFile = path.join(tmpDir, 'datos.json');
  saveDb(dbFile, {
    'PS5 <Madrid>': {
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
          titulo: '<script>alert("xss")</script> PS5',
          precio: 199,
          ref: 390,
          ahorro: 49,
          evolucionPrecio: '280 € → 199 €',
          t: 1700000000000,
          url: 'https://es.wallapop.com/item/ps5-xss',
          imagenUrl: 'https://cdn.w/ps5.jpg',
        },
      ],
    },
  });

  const { server, host, port } = await iniciarDashboard({ port: 0, dbFile, config: CONFIG });
  const base = `http://${host}:${port}`;

  try {
    // GET /
    const resHome = await fetch(`${base}/`);
    assert.equal(resHome.status, 200);
    assert.match(resHome.headers.get('content-type') ?? '', /text\/html/);
    const html = await resHome.text();
    assert.match(html, /Snipr/);
    assert.match(html, /280 € → 199 €/);
    assert.doesNotMatch(html, /<script>alert\("xss"\)<\/script>/);
    assert.match(html, /&lt;script&gt;alert\(&quot;xss&quot;\)&lt;\/script&gt;/);

    // GET /api/stats
    const resStats = await fetch(`${base}/api/stats`);
    assert.equal(resStats.status, 200);
    const stats = await resStats.json();
    assert.equal(stats.length, 1);
    assert.equal(stats[0].muestras, 10);
    assert.equal(stats[0].mediana, 390);

    // GET /api/chollos
    const resChollos = await fetch(`${base}/api/chollos`);
    assert.equal(resChollos.status, 200);
    const chollos = await resChollos.json();
    assert.equal(chollos.length, 1);
    assert.equal(chollos[0].precio, 199);

    // GET /api/export.csv
    const resCsv = await fetch(`${base}/api/export.csv`);
    assert.equal(resCsv.status, 200);
    assert.match(resCsv.headers.get('content-type') ?? '', /text\/csv/);
    const csv = await resCsv.text();
    assert.match(csv, /280 € → 199 €/);

    // GET /no-existe -> 404
    const res404 = await fetch(`${base}/no-existe`);
    assert.equal(res404.status, 404);
  } finally {
    await new Promise(resolve => server.close(resolve));
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('dashboard restringe el Host y añade cabeceras a HTML y API', async () => {
  const { server, host, port } = await iniciarDashboard({
    port: 0, config: CONFIG, loadDbFn: () => ({}),
  });
  const base = `http://${host}:${port}`;
  try {
    const home = await fetch(base);
    assert.equal(home.status, 200);
    assert.match(home.headers.get('content-security-policy'), /script-src 'sha256-/);
    assert.equal(home.headers.get('x-frame-options'), 'DENY');
    await home.text();
    const api = await fetch(`${base}/api/health`);
    assert.equal(api.headers.get('cache-control'), 'no-store');
    assert.equal(api.headers.get('x-content-type-options'), 'nosniff');
    await api.text();
    const { request } = await import('node:http');
    const requestStatus = (path, headers) => new Promise((resolve, reject) => {
      const req = request({ host, port, path, headers }, res => {
        res.resume();
        res.on('end', () => resolve(res.statusCode));
      });
      req.on('error', reject);
      req.end();
    });
    assert.equal(await requestStatus('/api/health', { Host: 'example.invalid' }), 400);
    assert.equal(await requestStatus('//', { Host: `localhost:${port}` }), 400);
    assert.equal(await requestStatus('/api/health', { Host: `localhost:${port}` }), 200);
  } finally {
    await new Promise(resolve => server.close(resolve));
  }
});
