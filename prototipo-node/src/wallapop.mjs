import fs from 'node:fs';

// Extrae los anuncios de la respuesta de Wallapop; si la forma no es la esperada, [] y aviso.
export function extraerItems(data, log = console.warn) {
  const items = data?.data?.section?.payload?.items;
  if (Array.isArray(items)) return items;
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
