import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { iniciarDashboard } from '../src/dashboard.mjs';
import { avisar, enviarDiscord, enviarNtfy } from '../src/notifier.mjs';

const RADAR_PATH = fileURLToPath(new URL('../radar.mjs', import.meta.url));

test('enviarDiscord genera embed enriquecido con campos, thumbnail y enlace', async () => {
  const llamadas = [];
  const fakeFetch = async (url, opts) => {
    llamadas.push({ url, body: JSON.parse(opts.body) });
    return { ok: true, status: 204 };
  };
  const ok = await enviarDiscord(
    {
      tipo: 'bajada',
      titulo: 'PS5 Slim',
      precio: 199,
      ref: 380,
      ahorro: 48,
      evolucionPrecio: '280 € → 199 €',
      url: 'https://es.wallapop.com/item/ps5-1',
      imagenUrl: 'https://cdn.w/ps5.jpg',
    },
    'https://discord.com/api/webhooks/1/abc',
    fakeFetch,
  );
  assert.equal(ok, true);
  assert.equal(llamadas.length, 1);
  const embed = llamadas[0].body.embeds[0];
  assert.equal(embed.title, 'PS5 Slim');
  assert.equal(embed.url, 'https://es.wallapop.com/item/ps5-1');
  assert.equal(embed.thumbnail.url, 'https://cdn.w/ps5.jpg');
  assert.ok(embed.fields.some(f => f.name === 'Evolución' && f.value === '280 € → 199 €'));
});

test('enviarNtfy y avisar disparan Discord y ntfy configurados sin romper consola', async () => {
  const llamadas = [];
  const fakeFetch = async (url, opts) => {
    llamadas.push({ url, headers: opts.headers, body: opts.body });
    return { ok: true, status: 200 };
  };
  const okNtfy = await enviarNtfy(
    {
      tipo: 'chollo',
      titulo: 'Switch OLED',
      precio: 160,
      texto: '🔥 Switch OLED · 160 €',
      url: 'https://es.wallapop.com/item/sw-1',
      imagenUrl: 'https://cdn.w/sw.jpg',
    },
    { ntfyUrl: 'https://ntfy.sh', ntfyTopic: 'snipr-test' },
    fakeFetch,
  );
  assert.equal(okNtfy, true);
  assert.equal(llamadas[0].url, 'https://ntfy.sh/snipr-test');
  assert.equal(llamadas[0].headers.Click, 'https://es.wallapop.com/item/sw-1');
  assert.equal(llamadas[0].headers.Attach, 'https://cdn.w/sw.jpg');

  const res = await avisar(
    { tipo: 'chollo', titulo: 'PS5', precio: 220, texto: '🔥 PS5 · 220 €', url: 'https://es.wallapop.com/item/1' },
    {},
    fakeFetch,
    { notificaciones: { discordWebhookUrl: 'https://discord.com/api/webhooks/1/x', ntfyTopic: 'snipr-test' } },
  );
  assert.deepEqual(res, { enviado: false, metodo: 'consola' });
  assert.equal(llamadas.length, 3);
});

test('CLI: --dry-run evalúa fixture, imprime resumen y no crea ni modifica el archivo DB', () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'snipr-dry-'));
  try {
    const fixturePath = path.join(tmpDir, 'fixture.json');
    const dbPath = path.join(tmpDir, 'no-debe-existir.json');
    fs.writeFileSync(
      fixturePath,
      JSON.stringify({
        data: {
          section: {
            payload: {
              items: [
                { id: '1', title: 'PS5 Slim', price: { amount: 350 } },
                { id: '2', title: 'PS5 caja vacía', price: { amount: 200 } },
              ],
            },
          },
        },
      }),
      'utf8',
    );
    const out = execFileSync(
      process.execPath,
      [RADAR_PATH, '--dry-run', '--fixture', fixturePath, '--db', dbPath],
      { encoding: 'utf8' },
    );
    assert.match(out, /\[DRY-RUN\]/);
    assert.match(out, /1 descartados/);
    assert.equal(fs.existsSync(dbPath), false);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('dashboard incluye conmutador de auto-refresco 30 s, filtros por tipo y contador visible', async () => {
  const { server, host, port } = await iniciarDashboard({
    port: 0,
    dbFile: '/tmp/inexistente-snipr.json',
    config: { busquedas: [] },
    loadDbFn: () => ({}),
  });
  try {
    const res = await fetch(`http://${host}:${port}/`);
    assert.equal(res.status, 200);
    const html = await res.text();
    assert.match(html, /id="auto-refresh"/);
    assert.match(html, /Auto-refresco 30 s/);
    assert.match(html, /data-filter="todos"/);
    assert.match(html, /data-filter="chollo"/);
    assert.match(html, /data-filter="bajada"/);
    assert.match(html, /id="contador"/);
  } finally {
    await new Promise(resolve => server.close(resolve));
  }
});
