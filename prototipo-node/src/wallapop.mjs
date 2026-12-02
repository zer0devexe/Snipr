import fs from 'node:fs';

const ES_HTTP = url => typeof url === 'string' && /^https?:\/\//i.test(url.trim());

// Elige la mejor resolución disponible de un objeto imagen de Wallapop.
function mejorUrlImagen(img) {
  if (!img || typeof img !== 'object') return '';
  const urls = img.urls && typeof img.urls === 'object' ? img.urls : null;
  const candidatas = [
    urls?.original,
    urls?.xlarge,
    urls?.big,
    urls?.medium,
    urls?.small,
    img.original,
    img.xlarge,
    img.big,
    img.medium,
    img.small,
    img.url,
  ];
  for (const c of candidatas) {
    if (ES_HTTP(c)) return c.trim();
  }
  return '';
}

// Extrae imagenUrl (mejor resolución de la portada) y la lista completa imagenes[].
export function extraerImagenes(item) {
  const vistas = new Set();
  const imagenes = [];
  if (Array.isArray(item?.images)) {
    for (const img of item.images) {
      const u = typeof img === 'string' && ES_HTTP(img) ? img.trim() : mejorUrlImagen(img);
      if (u && !vistas.has(u)) {
        vistas.add(u);
        imagenes.push(u);
      }
    }
  }
  if (!imagenes.length && ES_HTTP(item?.image)) {
    imagenes.push(item.image.trim());
  }
  return { imagenUrl: imagenes[0] ?? '', imagenes };
}

// Extrae los anuncios de la respuesta de Wallapop; si la forma no es la esperada, [] y aviso.
export function extraerItems(data, log = console.warn) {
  const items = data?.data?.section?.payload?.items;
  if (Array.isArray(items)) {
    return items.map(it => (it && typeof it === 'object' ? { ...it, ...extraerImagenes(it) } : it));
  }
  log('Respuesta de Wallapop con forma inesperada (sin data.section.payload.items); se ignora');
  return [];
}

export async function fetchItems(b, { fixture = null, signal = null } = {}) {
  if (fixture) {
    const raw = JSON.parse(fs.readFileSync(fixture, 'utf8'));
    return extraerItems(raw);
  }
  const q = new URLSearchParams({
    keywords: b.producto,
    latitude: b.lat,
    longitude: b.lon,
    distance: b.radioKm * 1000,
    order_by: 'newest',
    source: 'search_box',
  });
  const signals = [AbortSignal.timeout(20_000)];
  if (signal) signals.push(signal);

  const res = await fetch(`https://api.wallapop.com/api/v3/search?${q}`, {
    signal: AbortSignal.any(signals),
    headers: {
      'X-DeviceOS': '0',
      Accept: 'application/json',
      'Accept-Language': 'es-ES,es;q=0.9',
      'User-Agent': 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36',
    },
  });
  if (res.status === 429 || res.status === 403) {
    const e = new Error(`HTTP ${res.status}`);
    e.frenar = true;
    const ra = Number.parseInt(res.headers.get('retry-after') ?? '', 10);
    if (Number.isFinite(ra) && ra > 0) e.retryAfterSec = ra;
    throw e;
  }
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  const data = await res.json();
  return extraerItems(data);
}
