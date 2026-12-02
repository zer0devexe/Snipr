import test from 'node:test';
import assert from 'node:assert/strict';
import { evaluar, procesarPasada } from '../src/engine.mjs';
import { avisar, escaparHtml, formatearCaptionHtml } from '../src/notifier.mjs';
import { extraerImagenes, extraerItems } from '../src/wallapop.mjs';

const BUSQUEDA = {
  nombre: 'PS5 Madrid',
  producto: 'ps5',
  lat: 40.4168,
  lon: -3.7038,
  radioKm: 30,
  precioMin: 100,
  precioMax: 300,
};

test('extraerImagenes elige la mejor resolución y devuelve lista deduplicada', () => {
  const item = {
    id: '1',
    images: [
      { urls: { small: 'https://cdn.w/1-s.jpg', medium: 'https://cdn.w/1-m.jpg', original: 'https://cdn.w/1-o.jpg' } },
      { urls: { big: 'https://cdn.w/2-b.jpg', medium: 'https://cdn.w/2-m.jpg' } },
      { urls: { original: 'https://cdn.w/1-o.jpg' } }, // duplicada
      { urls: { medium: 'javascript:alert(1)' } }, // esquema inválido
    ],
  };
  const { imagenUrl, imagenes } = extraerImagenes(item);
  assert.equal(imagenUrl, 'https://cdn.w/1-o.jpg');
  assert.deepEqual(imagenes, ['https://cdn.w/1-o.jpg', 'https://cdn.w/2-b.jpg']);
});

test('extraerItems enriquece cada anuncio con imagenUrl e imagenes', () => {
  const data = {
    data: {
      section: {
        payload: {
          items: [
            { id: 'a1', title: 'PS5', images: [{ urls: { big: 'https://cdn.w/a1.jpg' } }] },
            { id: 'a2', title: 'PS5 sin foto' },
          ],
        },
      },
    },
  };
  const items = extraerItems(data);
  assert.equal(items.length, 2);
  assert.equal(items[0].imagenUrl, 'https://cdn.w/a1.jpg');
  assert.deepEqual(items[0].imagenes, ['https://cdn.w/a1.jpg']);
  assert.equal(items[1].imagenUrl, '');
  assert.deepEqual(items[1].imagenes, []);
});

test('avisar envía sendPhoto con caption HTML y botón inline cuando hay imagenUrl', async () => {
  const llamadas = [];
  const fakeFetch = async (url, opts) => {
    llamadas.push({ url, body: JSON.parse(opts.body) });
    return { ok: true, status: 200 };
  };
  const res = await avisar(
    {
      tipo: 'chollo',
      texto: '🔥 PS5 <Slim> · 250 €\nhttps://es.wallapop.com/item/ps5-1',
      titulo: 'PS5 <Slim> & Mando',
      precio: 250,
      ref: 400,
      ahorro: 38,
      url: 'https://es.wallapop.com/item/ps5-1',
      imagenUrl: 'https://cdn.w/ps5.jpg',
    },
    { TELEGRAM_TOKEN: 'TOK', TELEGRAM_CHAT_ID: '123' },
    fakeFetch,
  );
  assert.deepEqual(res, { enviado: true, metodo: 'sendPhoto' });
  assert.equal(llamadas.length, 1);
  assert.equal(llamadas[0].url, 'https://api.telegram.org/botTOK/sendPhoto');
  assert.equal(llamadas[0].body.photo, 'https://cdn.w/ps5.jpg');
  assert.equal(llamadas[0].body.parse_mode, 'HTML');
  assert.match(llamadas[0].body.caption, /PS5 &lt;Slim&gt; &amp; Mando/);
  assert.deepEqual(llamadas[0].body.reply_markup, {
    inline_keyboard: [[{ text: 'Abrir en Wallapop', url: 'https://es.wallapop.com/item/ps5-1' }]],
  });
});

test('avisar hace fallback automático a sendMessage si sendPhoto falla', async () => {
  const urls = [];
  const fakeFetch = async url => {
    urls.push(url);
    if (url.endsWith('/sendPhoto')) return { ok: false, status: 400 };
    return { ok: true, status: 200 };
  };
  const res = await avisar(
    {
      tipo: 'chollo',
      texto: '🔥 PS5 · 250 €',
      titulo: 'PS5',
      precio: 250,
      url: 'https://es.wallapop.com/item/ps5-2',
      imagenUrl: 'https://cdn.w/rota.jpg',
    },
    { TELEGRAM_TOKEN: 'TOK', TELEGRAM_CHAT_ID: '123' },
    fakeFetch,
  );
  assert.deepEqual(res, { enviado: true, metodo: 'sendMessage' });
  assert.deepEqual(urls, [
    'https://api.telegram.org/botTOK/sendPhoto',
    'https://api.telegram.org/botTOK/sendMessage',
  ]);
});

test('avisar usa sendMessage directamente si no hay imagenUrl y soporta string plano', async () => {
  const llamadas = [];
  const fakeFetch = async (url, opts) => {
    llamadas.push({ url, body: JSON.parse(opts.body) });
    return { ok: true, status: 200 };
  };
  const res = await avisar('Mensaje simple', { TELEGRAM_TOKEN: 'TOK', TELEGRAM_CHAT_ID: '123' }, fakeFetch);
  assert.deepEqual(res, { enviado: true, metodo: 'sendMessage' });
  assert.equal(llamadas.length, 1);
  assert.equal(llamadas[0].url, 'https://api.telegram.org/botTOK/sendMessage');
  assert.equal(llamadas[0].body.text, 'Mensaje simple');
  assert.equal(escaparHtml('a < b & c > d'), 'a &lt; b &amp; c &gt; d');
  assert.match(formatearCaptionHtml({ tipo: 'bajada', titulo: 'PS5', precio: 220, precioAnterior: 300 }), /Bajada/);
});

test('evaluar soporta palabrasRequeridas, palabrasExcluidas y descuentoMinimoPct', () => {
  const hist = Array(12).fill(400);
  const bFiltros = {
    ...BUSQUEDA,
    palabrasRequeridas: ['slim', 'lector'],
    palabrasExcluidas: ['digital', 'edición'],
    descuentoMinimoPct: 30,
  };

  // Falta palabra requerida ("lector")
  assert.equal(
    evaluar(bFiltros, { id: '1', title: 'PS5 Slim', price: { amount: 250 } }, hist).motivo,
    'falta palabra requerida',
  );

  // Contiene palabra excluida (con tilde normalizada)
  assert.equal(
    evaluar(bFiltros, { id: '2', title: 'PS5 Slim lector edicion especial', price: { amount: 250 } }, hist).motivo,
    'palabra excluida',
  );

  // 290 € es -27.5 % sobre 400 €: con descuentoMinimoPct=30 NO es chollo, es normal
  assert.equal(
    evaluar(bFiltros, { id: '3', title: 'PS5 Slim con lector', price: { amount: 290 } }, hist).tipo,
    'normal',
  );

  // 280 € es -30 % sobre 400 €: SÍ es chollo
  const chollo = evaluar(bFiltros, { id: '4', title: 'PS5 Slim con lector', price: { amount: 280 } }, hist);
  assert.equal(chollo.tipo, 'chollo');
  assert.equal(chollo.ahorro, 30);
});

test('procesarPasada incluye avisosDetallados con imagenUrl e imagenes', () => {
  const st = { vistos: {}, primeraPasada: true };
  const base = Array.from({ length: 12 }, (_, i) => ({
    id: `i-${i}`,
    title: `PS5 ${i}`,
    price: { amount: 400 },
  }));
  procesarPasada(BUSQUEDA, base, st, { descuentoMinimoPct: 25, minMuestras: 10 }, 1000);

  const r2 = procesarPasada(
    BUSQUEDA,
    [
      {
        id: 'chollo-1',
        title: 'PS5 Slim',
        web_slug: 'ps5-slim',
        price: { amount: 260 },
        images: [{ urls: { original: 'https://cdn.w/chollo.jpg' } }],
      },
    ],
    st,
    { descuentoMinimoPct: 25, minMuestras: 10 },
    2000,
  );
  assert.equal(r2.avisosDetallados.length, 1);
  assert.equal(r2.avisosDetallados[0].imagenUrl, 'https://cdn.w/chollo.jpg');
  assert.deepEqual(r2.avisosDetallados[0].imagenes, ['https://cdn.w/chollo.jpg']);
});
