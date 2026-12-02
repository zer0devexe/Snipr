import test from 'node:test';
import assert from 'node:assert/strict';
import {
  esBajadaSignificativa,
  evaluar,
  median,
  normalizar,
  podarVistos,
  procesarPasada,
  referencia,
} from '../src/engine.mjs';

const BUSQUEDA = {
  nombre: 'PS5 Madrid',
  producto: 'ps5',
  lat: 40.4168,
  lon: -3.7038,
  radioKm: 30,
  precioMin: 100,
  precioMax: 300,
};

const CFG = { descuentoMinimo: 0.25, minMuestras: 10 };

test('normalizar elimina tildes y diacríticos', () => {
  assert.equal(normalizar('Caja vacía réplica imitación'), 'Caja vacia replica imitacion');
});

test('median maneja listas vacías, impares y pares sin mutar', () => {
  assert.equal(median([]), 0);
  const xs = [300, 100, 200];
  assert.equal(median(xs), 200);
  assert.deepEqual(xs, [300, 100, 200]);
  assert.equal(median([100, 200, 300, 400]), 250);
});

test('esBajadaSignificativa exige al menos 1 € y >= 5%', () => {
  assert.equal(esBajadaSignificativa(400, 260), true);
  assert.equal(esBajadaSignificativa(400, 380), true);
  assert.equal(esBajadaSignificativa(400, 395), false);
  assert.equal(esBajadaSignificativa(10, 9.5), false);
  assert.equal(esBajadaSignificativa(0, 0), false);
  assert.equal(esBajadaSignificativa(NaN, 100), false);
});

test('referencia filtra outliers extremos y exige minMuestras', () => {
  assert.equal(referencia([350, 360, 370], BUSQUEDA, CFG), null);
  const conOutliers = [350, 360, 370, 380, 390, 400, 400, 410, 420, 430, 9999, 50, NaN];
  assert.equal(referencia(conOutliers, BUSQUEDA, CFG), 395);
});

test('evaluar descarta precios absurdos, vendidos, reservados y trampas con tildes', () => {
  const hist = Array(12).fill(400);
  assert.equal(evaluar(BUSQUEDA, { id: '1', title: 'PS5', price: { amount: 50 } }, hist, CFG).motivo, 'precio absurdo');
  assert.equal(evaluar(BUSQUEDA, { id: '2', title: 'PS5', price: { amount: 250 }, flags: { sold: true } }, hist, CFG).motivo, 'vendido');
  assert.equal(evaluar(BUSQUEDA, { id: '3', title: 'PS5', price: { amount: 250 }, reserved: { flag: true } }, hist, CFG).motivo, 'reservado');
  assert.equal(evaluar(BUSQUEDA, { id: '4', title: 'PS5', price: { amount: 250 }, flags: { reserved: true } }, hist, CFG).motivo, 'reservado');
  assert.equal(evaluar(BUSQUEDA, { id: '5', title: 'PS5 caja vacía', price: { amount: 250 } }, hist, CFG).motivo, 'anuncio trampa');
  assert.equal(evaluar(BUSQUEDA, { id: '6', title: 'PS5 réplica sin probar', price: { amount: 250 } }, hist, CFG).motivo, 'anuncio trampa');
  assert.equal(evaluar(BUSQUEDA, { id: '7', title: 'PS5 bloqueada iCloud', price: { amount: 250 } }, hist, CFG).motivo, 'anuncio trampa');
});

test('evaluar detecta chollo, bajo-max y normal correctamente', () => {
  const histLleno = Array(12).fill(400);
  const chollo = evaluar(BUSQUEDA, { id: '1', title: 'PS5 Slim', price: { amount: 280 } }, histLleno, CFG);
  assert.equal(chollo.tipo, 'chollo');
  assert.equal(chollo.ref, 400);
  assert.equal(chollo.ahorro, 30);

  const normalCaro = evaluar(BUSQUEDA, { id: '2', title: 'PS5 Slim', price: { amount: 350 } }, histLleno, CFG);
  assert.equal(normalCaro.tipo, 'normal');

  const bajoMax = evaluar(BUSQUEDA, { id: '3', title: 'PS5 Slim', price: { amount: 280 } }, [400, 410], CFG);
  assert.equal(bajoMax.tipo, 'bajo-max');
});

test('procesarPasada aprende en primera pasada y detecta chollos y bajadas en siguientes', () => {
  const st = { vistos: {}, primeraPasada: true };
  const baseItems = Array.from({ length: 12 }, (_, i) => ({
    id: `item-${i}`,
    title: `PS5 ${i}`,
    web_slug: `ps5-${i}`,
    price: { amount: 400 },
  }));

  // Primera pasada: aprende precios, 0 avisos
  const r1 = procesarPasada(BUSQUEDA, baseItems, st, CFG, 1000);
  assert.equal(r1.nuevos, 12);
  assert.equal(r1.avisos.length, 0);
  assert.equal(st.primeraPasada, false);

  // Segunda pasada: 1 anuncio nuevo chollo + 1 bajada significativa en item-0 + 1 bajada insignificante en item-1
  const pass2 = [
    { id: 'item-0', title: 'PS5 0', web_slug: 'ps5-0', price: { amount: 260 } },
    { id: 'item-1', title: 'PS5 1', web_slug: 'ps5-1', price: { amount: 395 } },
    { id: 'item-new', title: 'PS5 Nueva', web_slug: 'ps5-new', price: { amount: 250 } },
  ];
  const r2 = procesarPasada(BUSQUEDA, pass2, st, CFG, 2000);
  assert.equal(r2.nuevos, 1);
  assert.equal(r2.bajadas, 1);
  assert.equal(r2.avisos.length, 2);
  assert.match(r2.avisos[0], /📉 Bajada/);
  assert.match(r2.avisos[1], /🔥 PS5 Nueva/);

  // Tercera pasada con los mismos precios: 0 avisos duplicados
  const r3 = procesarPasada(BUSQUEDA, pass2, st, CFG, 3000);
  assert.equal(r3.nuevos, 0);
  assert.equal(r3.bajadas, 0);
  assert.equal(r3.avisos.length, 0);
});

test('podarVistos elimina las entradas más antiguas al superar el máximo', () => {
  const vistos = {
    a: { visto: 10 },
    b: { visto: 30 },
    c: { visto: 20 },
  };
  podarVistos(vistos, 2);
  assert.deepEqual(Object.keys(vistos).sort(), ['b', 'c']);
});

test('referencia aplica mediana recortada con >= 20 muestras', () => {
  const muestras = [200, ...Array(18).fill(400), 600];
  assert.equal(referencia(muestras, BUSQUEDA, CFG), 400);

  const asimetricas = [150, ...Array(10).fill(350), ...Array(10).fill(450), 800];
  assert.equal(referencia(asimetricas, BUSQUEDA, CFG), 400);
});

test('evaluar y procesarPasada manejan entradas incompletas o nulas sin lanzar', () => {
  assert.equal(evaluar(BUSQUEDA, null, [], CFG).motivo, 'precio absurdo');
  assert.equal(evaluar(BUSQUEDA, { id: 'x' }, null, CFG).motivo, 'precio absurdo');

  const st = { primeraPasada: false };
  const res = procesarPasada(
    BUSQUEDA,
    [null, {}, { id: 'neg', price: { amount: -5 } }, { id: 'ok', price: { amount: 250 } }],
    st,
    CFG,
    1000,
  );
  assert.equal(res.nuevos, 1);
  assert.equal(res.avisos.length, 1);
  assert.match(res.avisos[0], /Sin título/);
});
