import { test } from 'node:test';
import assert from 'node:assert/strict';
import { evaluar, extraerItems, procesarPasada, purgarAntiguos, referencia, validarConfig } from '../radar.mjs';

const b = { nombre: 'PS5', producto: 'ps5', lat: 40, lon: -3, radioKm: 30, precioMin: 100, precioMax: 300 };
const cfg = { descuentoMinimo: 0.25, minMuestras: 10, pausaNocturna: [2, 7], busquedas: [b] };
const item = (id, amount, title = 'PS5 digital') => ({ id, title, price: { amount } });

test('extraerItems: forma inesperada → [] y log', () => {
  const logs = [];
  assert.deepEqual(extraerItems({ data: {} }, m => logs.push(m)), []);
  assert.deepEqual(extraerItems(null, m => logs.push(m)), []);
  assert.equal(logs.length, 2);
  assert.deepEqual(extraerItems({ data: { section: { payload: { items: [1] } } } }), [1]);
});

test('validarConfig acepta la válida y explica errores', () => {
  assert.deepEqual(validarConfig(cfg), []);
  const e = validarConfig({ ...cfg, descuentoMinimo: 2, busquedas: [{ ...b, lat: 'x', precioMin: 500 }] });
  assert.ok(e.some(m => m.includes('descuentoMinimo')));
  assert.ok(e.some(m => m.includes('"lat"')));
  assert.ok(e.some(m => m.includes('"precioMin"')));
  assert.ok(validarConfig({}).some(m => m.includes('busquedas')));
});

test('trampas con acentos y nuevas palabras', () => {
  const h = Array(10).fill(400);
  for (const t of ['Funda PS5', 'carcasa ps5', 'PS5 réplica', 'Imitación PS5', 'mando solo ps5', 'solo el mando PS5', 'PS5 bloqueada iCloud', 'CAJA VACÍA ps5'])
    assert.equal(evaluar(b, item(1, 150, t), h, cfg).motivo, 'anuncio trampa', t);
  assert.equal(evaluar(b, item(1, 250, 'PS5 con dos mandos'), h, cfg).tipo, 'chollo');
});

test('referencia ignora precios fuera de 0.3x–3x la mediana', () => {
  const h = [...Array(10).fill(400), 101, 102, 103];
  assert.equal(referencia(h, { precioMin: 1, precioMax: 300 }, cfg), 400);
  assert.equal(referencia([...Array(10).fill(400), 850], { precioMin: 1, precioMax: 300 }, cfg), 400);
});

test('bajada de precio a chollo avisa una sola vez', () => {
  const st = { vistos: {}, primeraPasada: true };
  const base = Array.from({ length: 10 }, (_, i) => item(`h${i}`, 400));
  procesarPasada(b, [...base, item('x', 380)], st, cfg, 1000);
  let r = procesarPasada(b, [...base, item('x', 250)], st, cfg, 2000);
  assert.equal(r.bajadas, 1);
  assert.match(r.avisos[0], /Bajada/);
  r = procesarPasada(b, [...base, item('x', 250)], st, cfg, 3000);
  assert.equal(r.bajadas, 0);
});

test('purgarAntiguos borra vistos de más de 30 días', () => {
  const ahora = 100 * 86_400_000;
  const v = { viejo: { visto: ahora - 31 * 86_400_000 }, nuevo: { visto: ahora - 86_400_000 }, roto: {} };
  purgarAntiguos(v, ahora);
  assert.deepEqual(Object.keys(v), ['nuevo']);
});

test('anuncios que siguen publicados no se purgan', () => {
  const st = { vistos: {}, primeraPasada: true };
  const dia = 86_400_000;
  procesarPasada(b, [item('a', 200)], st, cfg, 0);
  procesarPasada(b, [item('a', 200)], st, cfg, 29 * dia);
  procesarPasada(b, [item('b', 200)], st, cfg, 40 * dia);
  assert.ok(st.vistos.a);
});
