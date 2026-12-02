import { registrarPrecio } from './storage.mjs';
import { extraerImagenes } from './wallapop.mjs';

const DEFAULT_CFG = { descuentoMinimo: 0.25, descuentoMinimoPct: 25, minMuestras: 10 };

const TRAMPAS = /\b(fundas?|carcasas?|solo (?:el )?mando|mando solo|solo juegos?|replicas?|imitacion(?:es)?|solo caja|caja vacia|sin consola|sin mando|rot[ao]s?|averiad[ao]s?|estropead[ao]s?|defectuos[ao]s?|para piezas|para arreglar|para reparar|despiece|no funciona|no enciende|no carga|no lee|pantalla rota|cristal roto|con fallo|sin probar|incomplet[ao]|cambio|cambiar|intercambio|permuto|busco|se busca|compro|alquil\w*|reparar|bloquead[ao]|icloud|frp|replica|clon|imitacion|fals[ao])\b/i;

export const normalizar = s => String(s ?? '').normalize('NFD').replace(/[\u0300-\u036f]/g, '');

export function median(a) {
  if (!a.length) return 0;
  const s = [...a].sort((x, y) => x - y);
  const m = s.length >> 1;
  return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2;
}

function percentil(ordenados, p) {
  if (!ordenados.length) return null;
  if (ordenados.length === 1) return ordenados[0];
  const idx = (ordenados.length - 1) * p;
  const lo = Math.floor(idx);
  const hi = Math.ceil(idx);
  if (lo === hi) return ordenados[lo];
  return ordenados[lo] + (ordenados[hi] - ordenados[lo]) * (idx - lo);
}

function resolverDescuentoMinimo(b, cfg) {
  if (Number.isFinite(b?.descuentoMinimoPct) && b.descuentoMinimoPct > 0 && b.descuentoMinimoPct < 100) {
    return b.descuentoMinimoPct / 100;
  }
  if (Number.isFinite(cfg?.descuentoMinimoPct) && cfg.descuentoMinimoPct > 0 && cfg.descuentoMinimoPct < 100) {
    return cfg.descuentoMinimoPct / 100;
  }
  if (Number.isFinite(cfg?.descuentoMinimo) && cfg.descuentoMinimo > 0 && cfg.descuentoMinimo < 1) {
    return cfg.descuentoMinimo;
  }
  return 0.25;
}

function normalizarListaPalabras(lista) {
  if (!Array.isArray(lista)) return [];
  return lista
    .filter(p => typeof p === 'string' && p.trim().length > 0)
    .map(p => normalizar(p.trim()).toLowerCase());
}

function filtrarPreciosValidos(historial, b) {
  const minPrecio = b?.precioMin ?? 1;
  const topeOutlier = (b?.precioMax ?? Infinity) * 3;
  const brutos = (historial ?? []).filter(p => Number.isFinite(p) && p >= minPrecio && p <= topeOutlier);
  if (!brutos.length) return [];
  const m = median(brutos);
  return brutos.filter(p => p >= m * 0.3 && p <= m * 3);
}

export function referencia(historial, b, cfg = DEFAULT_CFG) {
  const validos = filtrarPreciosValidos(historial, b);
  if (validos.length < cfg.minMuestras) return null;
  if (validos.length < 20) return median(validos);
  const ordenados = [...validos].sort((x, y) => x - y);
  const recorte = Math.floor(ordenados.length / 20);
  return median(ordenados.slice(recorte, ordenados.length - recorte));
}

export function calcularResumenMercado(historial, b, cfg = DEFAULT_CFG) {
  const validos = filtrarPreciosValidos(historial, b);
  const descuentoMin = resolverDescuentoMinimo(b, cfg);
  const descuentoMinimoPct = Math.round(descuentoMin * 100);
  if (!validos.length) {
    return {
      muestras: 0,
      min: null,
      max: null,
      mediana: null,
      p25: null,
      p75: null,
      referencia: null,
      umbralChollo: null,
      descuentoMinimoPct,
    };
  }
  const ordenados = [...validos].sort((x, y) => x - y);
  const ref = referencia(historial, b, cfg);
  const umbralChollo = ref != null ? Math.round(ref * (1 - descuentoMin) * 100) / 100 : null;
  return {
    muestras: ordenados.length,
    min: ordenados[0],
    max: ordenados[ordenados.length - 1],
    mediana: median(ordenados),
    p25: percentil(ordenados, 0.25),
    p75: percentil(ordenados, 0.75),
    referencia: ref,
    umbralChollo,
    descuentoMinimoPct,
  };
}

export function formatearEvolucionPrecio(historialPrecios) {
  if (!Array.isArray(historialPrecios) || historialPrecios.length < 2) return '';
  return historialPrecios
    .filter(h => Number.isFinite(h?.p))
    .map(h => `${h.p} €`)
    .join(' → ');
}

export function estaEnPausaNocturna(pausaNocturna, hora = new Date().getHours()) {
  if (!pausaNocturna) return false;
  let activa = true;
  let desde;
  let hasta;
  if (Array.isArray(pausaNocturna) && pausaNocturna.length === 2) {
    [desde, hasta] = pausaNocturna;
  } else if (typeof pausaNocturna === 'object') {
    activa = Boolean(pausaNocturna.activa);
    desde = pausaNocturna.desdeHora;
    hasta = pausaNocturna.hastaHora;
  } else {
    return false;
  }
  if (!activa || !Number.isInteger(desde) || !Number.isInteger(hasta) || desde === hasta) return false;
  return desde < hasta ? hora >= desde && hora < hasta : hora >= desde || hora < hasta;
}

export function evaluar(b, item, historial, cfg = DEFAULT_CFG) {
  const precio = item?.price?.amount;
  if (!Number.isFinite(precio) || precio < (b.precioMin ?? 1)) {
    return { tipo: 'descartado', motivo: 'precio absurdo' };
  }
  if (item.flags?.sold) return { tipo: 'descartado', motivo: 'vendido' };
  if (item.reserved?.flag || item.flags?.reserved) return { tipo: 'descartado', motivo: 'reservado' };

  const texto = normalizar(`${item.title ?? ''} ${item.description ?? ''}`);
  if (TRAMPAS.test(texto)) return { tipo: 'descartado', motivo: 'anuncio trampa' };

  const textoMin = texto.toLowerCase();
  const excluidas = normalizarListaPalabras(b?.palabrasExcluidas ?? cfg?.palabrasExcluidas);
  if (excluidas.some(p => textoMin.includes(p))) {
    return { tipo: 'descartado', motivo: 'palabra excluida' };
  }
  const requeridas = normalizarListaPalabras(b?.palabrasRequeridas ?? cfg?.palabrasRequeridas);
  if (requeridas.length > 0 && !requeridas.every(p => textoMin.includes(p))) {
    return { tipo: 'descartado', motivo: 'falta palabra requerida' };
  }

  const ref = referencia(historial ?? [], b, cfg);
  if (b.precioMax != null && precio > b.precioMax) return { tipo: 'normal', ref };

  const descuentoMin = resolverDescuentoMinimo(b, cfg);
  if (ref && ref > 0 && precio <= ref * (1 - descuentoMin)) {
    const ahorro = Math.min(99, Math.max(1, Math.round((1 - precio / ref) * 100)));
    return { tipo: 'chollo', ref, ahorro };
  }
  if (!ref) return { tipo: 'bajo-max', ref: null };
  return { tipo: 'normal', ref };
}

export function esBajadaSignificativa(precioAnterior, precioNuevo) {
  return (
    Number.isFinite(precioAnterior) &&
    Number.isFinite(precioNuevo) &&
    precioAnterior > 0 &&
    precioNuevo < precioAnterior &&
    precioAnterior - precioNuevo >= 1 &&
    (precioAnterior - precioNuevo) / precioAnterior >= 0.05
  );
}

export function podarVistos(vistos, maximo = 600) {
  const entradas = Object.entries(vistos);
  if (entradas.length <= maximo) return;
  entradas.sort((a, b) => (a[1]?.visto ?? 0) - (b[1]?.visto ?? 0));
  for (const [k] of entradas.slice(0, entradas.length - maximo)) {
    delete vistos[k];
  }
}

// Borra anuncios vistos hace más de `dias` días.
export function purgarAntiguos(vistos, ahora = Date.now(), dias = 30) {
  const limite = ahora - dias * 86_400_000;
  for (const [k, v] of Object.entries(vistos)) if (!(v?.visto >= limite)) delete vistos[k];
}

function guardarCholloEnEstado(st, aviso, ahora) {
  if (!Array.isArray(st.chollos)) st.chollos = [];
  st.chollos = [
    { ...aviso, t: ahora },
    ...st.chollos.filter(c => c.url !== aviso.url),
  ].slice(0, 100);
}

export function procesarPasada(b, items, st, cfg = DEFAULT_CFG, ahora = Date.now()) {
  st.vistos ??= {};
  const historial = Object.values(st.vistos)
    .filter(v => !v?.descartado && Number.isFinite(v?.precio))
    .map(v => v.precio);

  let nuevos = 0;
  let bajadas = 0;
  let descartadosTotal = 0;
  const descartadosPorMotivo = {};
  const avisos = [];
  const avisosDetallados = [];

  for (const it of items ?? []) {
    if (!it?.id) continue;
    const precio = it.price?.amount;
    if (!Number.isFinite(precio) || precio < 0) continue;
    const titulo = it.title ?? 'Sin título';
    const url = `https://es.wallapop.com/item/${it.web_slug || it.id}`;
    const { imagenUrl, imagenes } = it.imagenUrl != null && Array.isArray(it.imagenes)
      ? { imagenUrl: it.imagenUrl, imagenes: it.imagenes }
      : extraerImagenes(it);
    const previo = st.vistos[it.id];

    if (previo) {
      const precioAnterior = previo.precio;
      previo.visto = ahora; // sigue publicado: no purgar
      if (imagenUrl) previo.imagenUrl = imagenUrl;
      if (!Array.isArray(previo.historialPrecios) && Number.isFinite(precioAnterior)) {
        registrarPrecio(previo, precioAnterior, previo.visto ?? ahora);
      }
      if (!esBajadaSignificativa(precioAnterior, precio)) {
        if (precio !== precioAnterior) {
          registrarPrecio(previo, precio, ahora);
          previo.precio = precio;
        }
        continue;
      }

      const ultimoAlertado = previo.alertado ?? Infinity;
      const r = evaluar(b, it, historial, cfg);
      const descartado = r.tipo === 'descartado';
      const debeAvisar = !st.primeraPasada && precio < ultimoAlertado && (r.tipo === 'chollo' || r.tipo === 'bajo-max');

      registrarPrecio(previo, precio, ahora);
      previo.precio = precio;
      previo.descartado = descartado || undefined;

      if (debeAvisar) {
        previo.alertado = precio;
        bajadas++;
        const evolucionPrecio = formatearEvolucionPrecio(previo.historialPrecios);
        const sufijoEvo = previo.historialPrecios.length >= 3 ? `\n📊 ${evolucionPrecio}` : '';
        const texto =
          r.tipo === 'chollo'
            ? `📉 Bajada · ${titulo} · ${precio} € (antes ${precioAnterior} €, normal ~${Math.round(r.ref)} €, −${r.ahorro} %)${sufijoEvo}\n${url}`
            : `📉 Bajada · ${titulo} · ${precio} € (antes ${precioAnterior} €, bajo tu máximo de ${b.precioMax} €)${sufijoEvo}\n${url}`;
        const detalle = {
          tipo: 'bajada',
          texto,
          titulo,
          precio,
          precioAnterior,
          ref: r.ref ?? null,
          ahorro: r.ahorro ?? null,
          evolucionPrecio,
          url,
          imagenUrl,
          imagenes,
        };
        avisos.push(texto);
        avisosDetallados.push(detalle);
        guardarCholloEnEstado(st, detalle, ahora);
      }
      continue;
    }

    nuevos++;
    const r = evaluar(b, it, historial, cfg);
    const descartado = r.tipo === 'descartado';
    if (descartado) {
      descartadosTotal++;
      const motivo = r.motivo ?? 'descartado';
      descartadosPorMotivo[motivo] = (descartadosPorMotivo[motivo] ?? 0) + 1;
    }
    const entrada = {
      titulo: it.title ?? '',
      precio,
      visto: ahora,
      url,
      ...(imagenUrl ? { imagenUrl } : {}),
      descartado: descartado || undefined,
    };
    registrarPrecio(entrada, precio, ahora);
    if (!descartado) historial.push(precio);

    if (!st.primeraPasada) {
      if (r.tipo === 'chollo') {
        entrada.alertado = precio;
        const texto = `🔥 ${titulo} · ${precio} € (normalmente ~${Math.round(r.ref)} €, −${r.ahorro} %)\n${url}`;
        const detalle = {
          tipo: 'chollo',
          texto,
          titulo,
          precio,
          ref: r.ref,
          ahorro: r.ahorro,
          evolucionPrecio: '',
          url,
          imagenUrl,
          imagenes,
        };
        avisos.push(texto);
        avisosDetallados.push(detalle);
        guardarCholloEnEstado(st, detalle, ahora);
      } else if (r.tipo === 'bajo-max') {
        entrada.alertado = precio;
        const texto = `👀 ${titulo} · ${precio} € (por debajo de tu máximo de ${b.precioMax} €; aún sin precio de referencia)\n${url}`;
        const detalle = {
          tipo: 'bajo-max',
          texto,
          titulo,
          precio,
          ref: null,
          ahorro: null,
          evolucionPrecio: '',
          url,
          imagenUrl,
          imagenes,
        };
        avisos.push(texto);
        avisosDetallados.push(detalle);
        guardarCholloEnEstado(st, detalle, ahora);
      }
    }
    st.vistos[it.id] = entrada;
  }

  st.primeraPasada = false;
  purgarAntiguos(st.vistos, ahora);
  podarVistos(st.vistos);
  const ref = referencia(historial, b, cfg);
  return { nuevos, bajadas, descartadosTotal, descartadosPorMotivo, avisos, avisosDetallados, ref, totalMuestras: historial.length };
}
