import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { execFileSync, spawn, spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const RADAR_PATH = fileURLToPath(new URL('../radar.mjs', import.meta.url));

test('CLI: --once --fixture ejecuta de extremo a extremo sin contaminar datos.json', () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'radar-e2e-'));
  const fixturePath = path.join(tmpDir, 'fixture.json');
  const dbPath = path.join(tmpDir, 'datos.json');

  try {
    const fixture = {
      data: {
        section: {
          payload: {
            items: Array.from({ length: 12 }, (_, i) => ({
              id: `e2e-${i}`,
              title: `PS5 Slim ${i}`,
              web_slug: `ps5-slim-${i}`,
              price: { amount: 400 },
            })),
          },
        },
      },
    };
    fs.writeFileSync(fixturePath, JSON.stringify(fixture), 'utf8');

    const out = execFileSync(process.execPath, [RADAR_PATH, '--once', '--fixture', fixturePath, '--db', dbPath], {
      encoding: 'utf8',
    });

    assert.match(out, /PS5 Madrid: 12 anuncios, 12 nuevos/);
    assert.match(out, /referencia 400 € \(12 muestras\)/);
    assert.ok(fs.existsSync(dbPath), 'Debe guardar el estado en la ruta --db');

    const saved = JSON.parse(fs.readFileSync(dbPath, 'utf8'));
    assert.equal(Object.keys(saved['PS5 Madrid'].vistos).length, 12);
    assert.equal(saved['PS5 Madrid'].primeraPasada, false);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('CLI: --fixture valida ruta faltante y archivo inexistente', () => {
  const missingVal = spawnSync(process.execPath, [RADAR_PATH, '--once', '--fixture'], { encoding: 'utf8' });
  assert.notEqual(missingVal.status, 0);
  assert.match(missingVal.stderr, /Falta la ruta para --fixture/);

  const notFound = spawnSync(process.execPath, [RADAR_PATH, '--once', '--fixture', '/no/existe/fixture.json'], {
    encoding: 'utf8',
  });
  assert.notEqual(notFound.status, 0);
  assert.match(notFound.stderr, /No se encontró el archivo fixture/);
});

test('CLI: cierre limpio con SIGINT sin colgarse en sleep', async () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'radar-sigint-'));
  const fixturePath = path.join(tmpDir, 'fixture.json');
  const dbPath = path.join(tmpDir, 'datos.json');

  try {
    fs.writeFileSync(
      fixturePath,
      JSON.stringify({ data: { section: { payload: { items: [] } } } }),
      'utf8',
    );

    const child = spawn(process.execPath, [RADAR_PATH, '--fixture', fixturePath, '--db', dbPath], {
      stdio: ['ignore', 'pipe', 'pipe'],
    });

    let stdout = '';
    const exitCode = await new Promise((resolve, reject) => {
      const timeout = setTimeout(() => {
        child.kill('SIGKILL');
        reject(new Error('El proceso no respondió a SIGINT a tiempo'));
      }, 5000);

      child.stdout.on('data', chunk => {
        stdout += chunk.toString();
        if (stdout.includes('PS5 Madrid:')) {
          child.kill('SIGINT');
        }
      });

      child.on('exit', code => {
        clearTimeout(timeout);
        resolve(code);
      });
    });

    assert.equal(exitCode, 0);
    assert.match(stdout, /Recibido SIGINT, cerrando limpiamente/);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});
