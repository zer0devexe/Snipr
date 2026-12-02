import fs from 'node:fs';
import path from 'node:path';

// Solo guardamos datos del anuncio (nunca del vendedor): id, título, precio, fecha y enlace.
export function loadDb(dbFile) {
  if (!fs.existsSync(dbFile)) return {};
  try {
    return JSON.parse(fs.readFileSync(dbFile, 'utf8'));
  } catch {
    return {};
  }
}

export function saveDb(dbFile, db) {
  const tmp = `${dbFile}.tmp`;
  fs.writeFileSync(tmp, JSON.stringify(db, null, 1), 'utf8');
  fs.renameSync(tmp, dbFile);
}

// Registra un precio en el historial del anuncio (máximo últimos `maxHistorial` cambios).
export function registrarPrecio(entrada, precio, ahora = Date.now(), maxHistorial = 10) {
  if (!entrada || typeof entrada !== 'object' || !Number.isFinite(precio)) return [];
  if (!Array.isArray(entrada.historialPrecios)) entrada.historialPrecios = [];
  const hist = entrada.historialPrecios;
  const ultimo = hist[hist.length - 1];
  if (!ultimo || ultimo.p !== precio) {
    hist.push({ p: precio, t: ahora });
    if (hist.length > maxHistorial) {
      hist.splice(0, hist.length - maxHistorial);
    }
  }
  return hist;
}

export function escaparCsv(valor) {
  const s = valor == null ? '' : String(valor);
  if (/[",\r\n]/.test(s)) return `"${s.replaceAll('"', '""')}"`;
  return s;
}

export function recopilarChollos(db) {
  const filas = [];
  for (const [busqueda, st] of Object.entries(db ?? {})) {
    if (!st || typeof st !== 'object') continue;
    if (Array.isArray(st.chollos) && st.chollos.length) {
      for (const c of st.chollos) {
        filas.push({
          busqueda,
          tipo: c.tipo ?? 'chollo',
          titulo: c.titulo ?? '',
          precio: c.precio ?? '',
          referencia: c.ref ?? '',
          ahorroPct: c.ahorro ?? '',
          evolucion: c.evolucionPrecio ?? '',
          fecha: c.t ? new Date(c.t).toISOString() : '',
          url: c.url ?? '',
          imagenUrl: c.imagenUrl ?? '',
        });
      }
    } else if (st.vistos && typeof st.vistos === 'object') {
      for (const v of Object.values(st.vistos)) {
        if (!v || v.alertado == null) continue;
        const evo = Array.isArray(v.historialPrecios) && v.historialPrecios.length >= 2
          ? v.historialPrecios.map(h => `${h.p} €`).join(' → ')
          : '';
        filas.push({
          busqueda,
          tipo: 'chollo',
          titulo: v.titulo ?? '',
          precio: v.precio ?? '',
          referencia: '',
          ahorroPct: '',
          evolucion: evo,
          fecha: v.visto ? new Date(v.visto).toISOString() : '',
          url: v.url ?? '',
          imagenUrl: v.imagenUrl ?? '',
        });
      }
    }
  }
  return filas;
}

export function exportarChollos(db, rutaSalida) {
  const ext = path.extname(rutaSalida).toLowerCase();
  if (ext !== '.json' && ext !== '.csv') {
    throw new Error('Formato de exportación no soportado: usa extensión .json o .csv');
  }
  const filas = recopilarChollos(db);
  const abs = path.resolve(rutaSalida);
  fs.mkdirSync(path.dirname(abs), { recursive: true });

  if (ext === '.json') {
    fs.writeFileSync(abs, JSON.stringify(filas, null, 2) + '\n', 'utf8');
    return { formato: 'json', total: filas.length, ruta: abs };
  }

  const columnas = ['busqueda', 'tipo', 'titulo', 'precio', 'referencia', 'ahorroPct', 'evolucion', 'fecha', 'url', 'imagenUrl'];
  const lineas = [
    columnas.join(','),
    ...filas.map(f => columnas.map(c => escaparCsv(f[c])).join(',')),
  ];
  fs.writeFileSync(abs, lineas.join('\n') + '\n', 'utf8');
  return { formato: 'csv', total: filas.length, ruta: abs };
}
