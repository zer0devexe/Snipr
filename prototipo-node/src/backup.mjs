import { recopilarChollos } from './storage.mjs';

export const VERSION_BACKUP = 1;
const MAX_CHOLLOS_ANDROID = 50;
const ES_HTTP = url => typeof url === 'string' && /^https?:\/\//i.test(url.trim());

export const CIUDADES_ANDROID = [
  { nombre: 'Madrid', lat: 40.4168, lon: -3.7038 },
  { nombre: 'Barcelona', lat: 41.3874, lon: 2.1686 },
  { nombre: 'Valencia', lat: 39.4699, lon: -0.3763 },
  { nombre: 'Sevilla', lat: 37.3891, lon: -5.9845 },
  { nombre: 'Zaragoza', lat: 41.6488, lon: -0.8891 },
  { nombre: 'Málaga', lat: 36.7213, lon: -4.4214 },
  { nombre: 'Bilbao', lat: 43.263, lon: -2.935 },
  { nombre: 'Murcia', lat: 37.9922, lon: -1.1307 },
  { nombre: 'Valladolid', lat: 41.6523, lon: -4.7245 },
  { nombre: 'A Coruña', lat: 43.3623, lon: -8.4115 },
];

function ciudadMasCercana(lat, lon) {
  let mejor = CIUDADES_ANDROID[0];
  let mejorDist = Infinity;
  for (const c of CIUDADES_ANDROID) {
    const d = (c.lat - lat) ** 2 + (c.lon - lon) ** 2;
    if (d < mejorDist) {
      mejorDist = d;
      mejor = c;
    }
  }
  return mejor;
}

function normalizarPausa(pn) {
  if (Array.isArray(pn) && pn.length === 2) {
    return { activa: true, desde: Math.min(23, Math.max(0, pn[0])), hasta: Math.min(23, Math.max(0, pn[1])) };
  }
  if (pn && typeof pn === 'object') {
    return {
      activa: Boolean(pn.activa),
      desde: Math.min(23, Math.max(0, Number.isInteger(pn.desdeHora) ? pn.desdeHora : 2)),
      hasta: Math.min(23, Math.max(0, Number.isInteger(pn.hastaHora) ? pn.hastaHora : 7)),
    };
  }
  return { activa: true, desde: 2, hasta: 7 };
}

function normalizarDescuentoPct(b, cfg) {
  const raw = b?.descuentoMinimoPct ?? cfg?.descuentoMinimoPct ?? Math.round((cfg?.descuentoMinimo ?? 0.25) * 100);
  return Math.min(90, Math.max(5, Math.round(Number(raw) || 25)));
}

export function exportarBackupAndroid(config, db = {}, ahora = Date.now()) {
  if (!config || !Array.isArray(config.busquedas) || !config.busquedas.length) {
    throw new Error('La configuración no tiene búsquedas para exportar');
  }
  const pausa = normalizarPausa(config.pausaNocturna);
  const radares = config.busquedas.slice(0, 10).map((b, i) => {
    const ciudad = ciudadMasCercana(b.lat ?? 40.4168, b.lon ?? -3.7038).nombre;
    const min = Math.max(0, Number(b.precioMin ?? 1));
    const max = Math.max(min + 1, Number(b.precioMax ?? 300));
    const radio = Math.min(500, Math.max(1, Math.round(Number(b.radioKm ?? 30))));
    const st = db[b.nombre];
    return {
      id: i === 0 ? 'principal' : `node_${i}`,
      nombre: String(b.nombre || `Radar ${i + 1}`).trim(),
      activa: true,
      ultima: ahora,
      chollos: Array.isArray(st?.chollos) ? st.chollos.length : 0,
      busqueda: {
        producto: String(b.producto || 'ps5').trim(),
        ciudad,
        radio,
        min,
        max,
      },
      filtros: {
        req: Array.isArray(b.palabrasRequeridas) ? b.palabrasRequeridas.filter(x => typeof x === 'string') : [],
        exc: Array.isArray(b.palabrasExcluidas) ? b.palabrasExcluidas.filter(x => typeof x === 'string') : [],
        desc: normalizarDescuentoPct(b, config),
        pausa: pausa.activa,
        desde: pausa.desde,
        hasta: pausa.hasta,
      },
    };
  });

  const chollos = [];
  for (const c of recopilarChollos(db)) {
    if (chollos.length >= MAX_CHOLLOS_ANDROID) break;
    if (!ES_HTTP(c.url)) continue;
    const t = c.fecha ? Date.parse(c.fecha) || ahora : ahora;
    const entrada = {
      texto: `${c.titulo || 'Oferta'} · ${c.precio} €`,
      url: c.url,
      t,
    };
    if (c.titulo) entrada.titulo = c.titulo;
    if (Number.isFinite(Number(c.precio)) && c.precio !== '') entrada.precio = Number(c.precio);
    if (Number.isFinite(Number(c.referencia)) && c.referencia !== '') entrada.ref = Number(c.referencia);
    if (Number.isFinite(Number(c.ahorroPct)) && Number(c.ahorroPct) > 0) entrada.ahorro = Math.round(Number(c.ahorroPct));
    if (ES_HTTP(c.imagenUrl)) {
      entrada.img = c.imagenUrl;
      entrada.imgs = [c.imagenUrl];
    }
    chollos.push(entrada);
  }

  return {
    version: VERSION_BACKUP,
    fecha: ahora,
    radares,
    filtros: radares[0].filtros,
    favoritos: [],
    chollos,
  };
}

export function importarBackupAndroid(backupInput, configActual = {}) {
  const data = typeof backupInput === 'string' ? JSON.parse(backupInput) : backupInput;
  if (!data || typeof data !== 'object') throw new Error('Backup Android inválido: debe ser un objeto JSON');
  if (!Number.isInteger(data.version) || data.version < 1 || data.version > VERSION_BACKUP) {
    throw new Error(`Versión de backup no soportada: ${data.version}`);
  }
  if (!Array.isArray(data.radares) || !data.radares.length) {
    throw new Error('Backup Android sin radares');
  }

  const filtrosGlobal = data.filtros ?? data.radares[0]?.filtros ?? {};
  const descGlobal = Math.min(99, Math.max(1, Number(filtrosGlobal.desc ?? 25)));

  const busquedas = data.radares.map((r, i) => {
    const bo = r?.busqueda;
    if (!bo || typeof bo.producto !== 'string' || !bo.producto.trim()) {
      throw new Error(`Radar ${i} sin producto válido`);
    }
    const ciudad = CIUDADES_ANDROID.find(c => c.nombre === bo.ciudad) ?? CIUDADES_ANDROID[0];
    const f = r?.filtros ?? filtrosGlobal;
    return {
      nombre: String(r.nombre || bo.producto).trim(),
      producto: bo.producto.trim(),
      lat: ciudad.lat,
      lon: ciudad.lon,
      radioKm: Math.min(500, Math.max(1, Math.round(Number(bo.radio ?? 30)))),
      precioMin: Math.max(0, Number(bo.min ?? 1)),
      precioMax: Math.max(1, Number(bo.max ?? 300)),
      palabrasRequeridas: Array.isArray(f?.req) ? f.req.filter(x => typeof x === 'string') : [],
      palabrasExcluidas: Array.isArray(f?.exc) ? f.exc.filter(x => typeof x === 'string') : [],
      descuentoMinimoPct: Math.min(99, Math.max(1, Number(f?.desc ?? descGlobal))),
    };
  });

  const config = {
    descuentoMinimo: Math.round((descGlobal / 100) * 1000) / 1000,
    descuentoMinimoPct: descGlobal,
    minMuestras: configActual.minMuestras ?? 10,
    pausaNocturna: {
      activa: Boolean(filtrosGlobal.pausa ?? true),
      desdeHora: Math.min(23, Math.max(0, Number(filtrosGlobal.desde ?? 2))),
      hastaHora: Math.min(23, Math.max(0, Number(filtrosGlobal.hasta ?? 7))),
    },
    ...(configActual.notificaciones ? { notificaciones: configActual.notificaciones } : {}),
    busquedas,
  };

  const db = {};
  const nombrePrincipal = busquedas[0].nombre;
  db[nombrePrincipal] = { vistos: {}, primeraPasada: false, chollos: [] };

  if (Array.isArray(data.chollos)) {
    for (const c of data.chollos) {
      if (!c || typeof c !== 'object' || !ES_HTTP(c.url)) continue;
      const hist = Array.isArray(c.histPrecios)
        ? c.histPrecios
            .filter(par => Array.isArray(par) && par.length === 2 && Number.isFinite(par[0]) && Number.isFinite(par[1]))
            .map(([t, p]) => ({ t, p }))
        : [];
      const evo = hist.length >= 2 ? hist.map(h => `${h.p} €`).join(' → ') : '';
      db[nombrePrincipal].chollos.push({
        tipo: c.precioAnterior != null ? 'bajada' : 'chollo',
        texto: c.texto ?? '',
        titulo: c.titulo ?? String(c.texto ?? '').split('\n')[0],
        precio: c.precio ?? null,
        ref: c.ref ?? null,
        ahorro: c.ahorro ?? null,
        evolucionPrecio: evo,
        t: Number.isFinite(c.t) ? c.t : Date.now(),
        url: c.url,
        imagenUrl: ES_HTTP(c.img) ? c.img : '',
      });
    }
  }

  return { config, db, favoritos: Array.isArray(data.favoritos) ? data.favoritos.filter(ES_HTTP) : [] };
}
