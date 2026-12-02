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

export function referencia(historial, b, cfg = DEFAULT_CFG) {
  const minPrecio = b.precioMin ?? 1;
  const topeOutlier = (b.precioMax ?? Infinity) * 3;
  const brutos = historial.filter(p => Number.isFinite(p) && p >= minPrecio && p <= topeOutlier);
  // Recorta outliers: fuera de 0.3x–3x la mediana no cuentan.
  const m = median(brutos);
  const validos = brutos.filter(p => p >= m * 0.3 && p <= m * 3);
  if (validos.length < cfg.minMuestras) return null;
  if (validos.length < 20) return median(validos);
  const ordenados = [...validos].sort((x, y) => x - y);
  const recorte = Math.floor(ordenados.length / 20);
  return median(ordenados.slice(recorte, ordenados.length - recorte));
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

export function procesarPasada(b, items, st, cfg = DEFAULT_CFG, ahora = Date.now()) {
  st.vistos ??= {};
  const historial = Object.values(st.vistos)
    .filter(v => !v?.descartado && Number.isFinite(v?.precio))
    .map(v => v.precio);

  let nuevos = 0;
  let bajadas = 0;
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
      if (!esBajadaSignificativa(precioAnterior, precio)) continue;

      const ultimoAlertado = previo.alertado ?? Infinity;
      const r = evaluar(b, it, historial, cfg);
      const descartado = r.tipo === 'descartado';
      const debeAvisar = !st.primeraPasada && precio < ultimoAlertado && (r.tipo === 'chollo' || r.tipo === 'bajo-max');

      previo.precio = precio;
      previo.descartado = descartado || undefined;

      if (debeAvisar) {
        previo.alertado = precio;
        bajadas++;
        const texto =
          r.tipo === 'chollo'
            ? `📉 Bajada · ${titulo} · ${precio} € (antes ${precioAnterior} €, normal ~${Math.round(r.ref)} €, −${r.ahorro} %)\n${url}`
            : `📉 Bajada · ${titulo} · ${precio} € (antes ${precioAnterior} €, bajo tu máximo de ${b.precioMax} €)\n${url}`;
        avisos.push(texto);
        avisosDetallados.push({
          tipo: 'bajada',
          texto,
          titulo,
          precio,
          precioAnterior,
          ref: r.ref ?? null,
          ahorro: r.ahorro ?? null,
          url,
          imagenUrl,
          imagenes,
        });
      }
      continue;
    }

    nuevos++;
    const r = evaluar(b, it, historial, cfg);
    const descartado = r.tipo === 'descartado';
    const entrada = {
      titulo: it.title ?? '',
      precio,
      visto: ahora,
      url,
      ...(imagenUrl ? { imagenUrl } : {}),
      descartado: descartado || undefined,
    };
    if (!descartado) historial.push(precio);

    if (!st.primeraPasada) {
      if (r.tipo === 'chollo') {
        entrada.alertado = precio;
        const texto = `🔥 ${titulo} · ${precio} € (normalmente ~${Math.round(r.ref)} €, −${r.ahorro} %)\n${url}`;
        avisos.push(texto);
        avisosDetallados.push({
          tipo: 'chollo',
          texto,
          titulo,
          precio,
          ref: r.ref,
          ahorro: r.ahorro,
          url,
          imagenUrl,
          imagenes,
        });
      } else if (r.tipo === 'bajo-max') {
        entrada.alertado = precio;
        const texto = `👀 ${titulo} · ${precio} € (por debajo de tu máximo de ${b.precioMax} €; aún sin precio de referencia)\n${url}`;
        avisos.push(texto);
        avisosDetallados.push({
          tipo: 'bajo-max',
          texto,
          titulo,
          precio,
          ref: null,
          ahorro: null,
          url,
          imagenUrl,
          imagenes,
        });
      }
    }
    st.vistos[it.id] = entrada;
  }

  st.primeraPasada = false;
  purgarAntiguos(st.vistos, ahora);
  podarVistos(st.vistos);
  const ref = referencia(historial, b, cfg);
  return { nuevos, bajadas, avisos, avisosDetallados, ref, totalMuestras: historial.length };
}
