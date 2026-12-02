import { recopilarChollos } from './storage.mjs';

export function calcularAnalitica(db = {}) {
  const porHora = Array(24).fill(0);
  const chollos = recopilarChollos(db);

  for (const c of chollos) {
    const ms = c.fecha ? Date.parse(c.fecha) : NaN;
    if (Number.isFinite(ms)) {
      const h = new Date(ms).getHours();
      if (h >= 0 && h < 24) porHora[h]++;
    }
  }

  let mejorHora = null;
  for (let h = 0; h < 24; h++) {
    if (porHora[h] > 0 && (!mejorHora || porHora[h] > mejorHora.cantidad)) {
      mejorHora = { hora: h, cantidad: porHora[h] };
    }
  }

  const topChollos = chollos
    .map(c => {
      const precio = Number(c.precio);
      const ref = Number(c.referencia);
      const ahorroEur = Number.isFinite(precio) && Number.isFinite(ref) && ref > precio
        ? Math.round((ref - precio) * 100) / 100
        : 0;
      const ahorroPct = Number.isFinite(Number(c.ahorroPct)) ? Number(c.ahorroPct) : 0;
      return {
        busqueda: c.busqueda,
        titulo: c.titulo || 'Sin título',
        precio: Number.isFinite(precio) ? precio : null,
        referencia: Number.isFinite(ref) && c.referencia !== '' ? ref : null,
        ahorroPct,
        ahorroEur,
        url: c.url || '',
      };
    })
    .filter(c => c.ahorroPct > 0 || c.ahorroEur > 0)
    .sort((a, b) => b.ahorroPct - a.ahorroPct || b.ahorroEur - a.ahorroEur)
    .slice(0, 5);

  let totalVistos = 0;
  let descartados = 0;
  const bajadas = [];

  for (const [busqueda, st] of Object.entries(db ?? {})) {
    if (!st || typeof st !== 'object') continue;
    for (const v of Object.values(st.vistos ?? {})) {
      if (!v || typeof v !== 'object') continue;
      totalVistos++;
      if (v.descartado) descartados++;
      const hist = Array.isArray(v.historialPrecios) ? v.historialPrecios.filter(h => Number.isFinite(h?.p)) : [];
      if (hist.length >= 2) {
        const primero = hist[0].p;
        const ultimo = hist[hist.length - 1].p;
        if (primero > ultimo && primero > 0) {
          const caidaEur = Math.round((primero - ultimo) * 100) / 100;
          const caidaPct = Math.round(((primero - ultimo) / primero) * 100);
          bajadas.push({
            busqueda,
            titulo: v.titulo || 'Sin título',
            precioInicial: primero,
            precioActual: ultimo,
            caidaEur,
            caidaPct,
            evolucion: hist.map(h => `${h.p} €`).join(' → '),
            url: v.url || '',
          });
        }
      }
    }
  }

  bajadas.sort((a, b) => b.caidaEur - a.caidaEur || b.caidaPct - a.caidaPct);
  const validos = totalVistos - descartados;
  const tasaDescartePct = totalVistos > 0 ? Math.round((descartados / totalVistos) * 100) : 0;

  return {
    porHora,
    mejorHora,
    topChollos,
    mayoresBajadas: bajadas.slice(0, 5),
    eficienciaFiltros: {
      totalVistos,
      descartados,
      validos,
      tasaDescartePct,
    },
  };
}
