import http from 'node:http';
import { createHash } from 'node:crypto';
import { calcularAnalitica } from './analytics.mjs';
import { calcularResumenMercado } from './engine.mjs';
import { escaparCsv, loadDb, recopilarChollos } from './storage.mjs';

const CSV_COLUMNAS = ['busqueda', 'tipo', 'titulo', 'precio', 'referencia', 'ahorroPct', 'evolucion', 'fecha', 'url', 'imagenUrl'];

export function escaparHtml(s) {
  return String(s ?? '')
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

function construirStats(db, config) {
  return (config?.busquedas ?? []).map(b => {
    const st = db[b.nombre];
    const precios = Object.values(st?.vistos ?? {})
      .filter(v => !v?.descartado && Number.isFinite(v?.precio))
      .map(v => v.precio);
    return {
      nombre: b.nombre,
      producto: b.producto,
      precioMax: b.precioMax,
      ...calcularResumenMercado(precios, b, config),
    };
  });
}

function construirCsv(filas) {
  return [
    CSV_COLUMNAS.join(','),
    ...filas.map(f => CSV_COLUMNAS.map(c => escaparCsv(f[c])).join(',')),
  ].join('\n') + '\n';
}

function construirHealth(db, config, startedAt) {
  let totalVistos = 0;
  let ultimaActividad = 0;
  for (const st of Object.values(db ?? {})) {
    if (!st || typeof st !== 'object') continue;
    for (const v of Object.values(st.vistos ?? {})) {
      totalVistos++;
      if (Number.isFinite(v?.visto) && v.visto > ultimaActividad) ultimaActividad = v.visto;
    }
    for (const c of st.chollos ?? []) {
      if (Number.isFinite(c?.t) && c.t > ultimaActividad) ultimaActividad = c.t;
    }
  }
  return {
    ok: true,
    uptimeSec: Math.floor((Date.now() - startedAt) / 1000),
    busquedas: (config?.busquedas ?? []).length,
    totalVistos,
    totalChollos: recopilarChollos(db).length,
    ultimaActividad: ultimaActividad > 0 ? new Date(ultimaActividad).toISOString() : null,
  };
}

function renderHtml(stats, chollos, health, analytics) {
  const maxHora = Math.max(1, ...(analytics?.porHora ?? [0]));
  const barrasHoras = (analytics?.porHora ?? Array(24).fill(0))
    .map((n, h) => {
      const pct = Math.round((n / maxHora) * 100);
      return `<div class="bar-col" title="${String(h).padStart(2, '0')}:00 — ${n} chollos"><div class="bar" style="height:${Math.max(4, pct)}%"></div><span>${h % 3 === 0 ? String(h).padStart(2, '0') : ''}</span></div>`;
    })
    .join('');
  const rankingBajadas = (analytics?.mayoresBajadas ?? []).length
    ? analytics.mayoresBajadas
        .map(b => `<div class="kv"><span>${escaparHtml(b.titulo)}</span><b class="accent">−${b.caidaEur} € (−${b.caidaPct} %) · ${escaparHtml(b.evolucion)}</b></div>`)
        .join('')
    : '<p class="muted">Sin bajadas acumuladas registradas aún.</p>';
  const statsCards = stats.length
    ? stats
        .map(s => {
          const pulso = s.muestras
            ? `<div class="kv"><span>Muestras</span><b>${s.muestras}</b></div>
               <div class="kv"><span>Mediana</span><b>${s.mediana} €</b></div>
               <div class="kv"><span>P25–P75</span><b>${s.p25}–${s.p75} €</b></div>
               <div class="kv"><span>Umbral chollo</span><b class="accent">${s.umbralChollo != null ? `${s.umbralChollo} €` : 'Aprendiendo'}</b></div>`
            : `<p class="muted">Sin muestras todavía.</p>`;
          return `<article class="card">
            <h3>${escaparHtml(s.nombre)}</h3>
            <div class="grid-kv">${pulso}</div>
          </article>`;
        })
        .join('')
    : '<p class="muted">No hay búsquedas configuradas.</p>';

  const chollosCards = chollos.length
    ? chollos
        .map(c => {
          const img = /^https?:\/\//i.test(c.imagenUrl ?? '')
            ? `<img src="${escaparHtml(c.imagenUrl)}" alt="${escaparHtml(c.titulo)}" loading="lazy" />`
            : '';
          const evo = c.evolucion ? `<div class="evo">📊 ${escaparHtml(c.evolucion)}</div>` : '';
          const ahorro = c.ahorroPct ? `<span class="pill">−${escaparHtml(c.ahorroPct)} %</span>` : '';
          const link = /^https?:\/\//i.test(c.url ?? '')
            ? `<a class="btn" href="${escaparHtml(c.url)}" target="_blank" rel="noopener noreferrer">Abrir en Wallapop ↗</a>`
            : '';
          return `<article class="card chollo" data-tipo="${escaparHtml((c.tipo || 'chollo').toLowerCase())}" data-search="${escaparHtml(`${c.titulo} ${c.busqueda} ${c.tipo}`.toLowerCase())}">
            ${img}
            <div class="row"><span class="tag">${escaparHtml(c.busqueda)}</span>${ahorro}</div>
            <h3>${escaparHtml(c.titulo || 'Sin título')}</h3>
            <div class="price">${escaparHtml(c.precio)} €${c.referencia ? ` <span class="muted">· normal ~${Math.round(Number(c.referencia))} €</span>` : ''}</div>
            ${evo}
            ${link}
          </article>`;
        })
        .join('')
    : '<p class="muted">Todavía no hay chollos guardados.</p>';

  return `<!doctype html>
<html lang="es">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>Snipr · Dashboard local</title>
  <style>
    :root { --bg:#0B0F17; --card:#131A26; --border:#1E2A3D; --text:#F3F6FA; --muted:#93A4B8; --accent:#C6FF3D; }
    * { box-sizing:border-box; }
    body { margin:0; font-family:system-ui,-apple-system,sans-serif; background:var(--bg); color:var(--text); }
    header { display:flex; flex-wrap:wrap; gap:12px; align-items:center; justify-content:space-between; padding:20px 24px; border-bottom:1px solid var(--border); }
    h1 { margin:0; font-size:1.35rem; color:var(--accent); }
    h2 { margin:24px 0 12px; font-size:1.05rem; color:var(--muted); text-transform:uppercase; letter-spacing:.05em; }
    main { max-width:1120px; margin:0 auto; padding:8px 24px 40px; }
    .grid { display:grid; grid-template-columns:repeat(auto-fill,minmax(260px,1fr)); gap:14px; }
    .card { background:var(--card); border:1px solid var(--border); border-radius:16px; padding:16px; display:flex; flex-direction:column; gap:10px; }
    .card img { width:100%; height:160px; object-fit:cover; border-radius:10px; background:#0F1520; }
    .card h3 { margin:0; font-size:1rem; }
    .grid-kv { display:grid; grid-template-columns:1fr 1fr; gap:8px; }
    .kv { display:flex; flex-direction:column; font-size:.85rem; }
    .kv span { color:var(--muted); }
    .accent { color:var(--accent); }
    .muted { color:var(--muted); font-size:.9rem; }
    .row { display:flex; justify-content:space-between; align-items:center; gap:8px; }
    .tag { font-size:.75rem; color:var(--muted); }
    .pill { background:rgba(198,255,61,.15); color:var(--accent); padding:2px 8px; border-radius:999px; font-size:.78rem; font-weight:600; }
    .price { font-size:1.2rem; font-weight:700; color:var(--accent); }
    .evo { font-size:.85rem; color:#D8E4F2; }
    .btn { display:inline-block; text-align:center; padding:9px 12px; border-radius:10px; background:var(--accent); color:#0B0F17; text-decoration:none; font-weight:600; font-size:.88rem; }
    .btn-sec { background:transparent; color:var(--accent); border:1px solid var(--border); }
    .controls { display:flex; gap:10px; align-items:center; flex-wrap:wrap; }
    .filters { display:flex; gap:8px; align-items:center; flex-wrap:wrap; margin-bottom:12px; }
    .chip { background:var(--card); color:var(--muted); border:1px solid var(--border); border-radius:999px; padding:6px 12px; cursor:pointer; font-size:.82rem; font-weight:600; }
    .chip.active { background:rgba(198,255,61,.16); color:var(--accent); border-color:var(--accent); }
    .toggle { display:inline-flex; align-items:center; gap:6px; font-size:.85rem; color:var(--muted); cursor:pointer; }
    .bars { display:grid; grid-template-columns:repeat(24,1fr); gap:4px; align-items:end; height:84px; padding-top:8px; }
    .bar-col { display:flex; flex-direction:column; align-items:center; justify-content:flex-end; height:100%; gap:4px; }
    .bar { width:100%; background:var(--accent); border-radius:4px 4px 0 0; opacity:.85; }
    .bar-col span { font-size:.65rem; color:var(--muted); height:12px; }
    input[type="search"] { background:var(--card); color:var(--text); border:1px solid var(--border); border-radius:10px; padding:9px 12px; min-width:220px; }
  </style>
</head>
<body>
  <header>
    <div>
      <h1>Snipr · Radar local</h1>
      <div class="muted" id="health-badge">● En línea · ${health.busquedas} búsquedas · ${health.totalVistos} vistos · ${health.totalChollos} chollos</div>
    </div>
    <div class="controls">
      <input id="q" type="search" placeholder="Filtrar chollos..." aria-label="Filtrar chollos" />
      <label class="toggle"><input id="auto-refresh" type="checkbox" /> Auto-refresco 30 s</label>
      <a class="btn btn-sec" href="/api/export.csv">Exportar CSV</a>
    </div>
  </header>
  <main>
    <h2>Pulso del mercado</h2>
    <section class="grid">${statsCards}</section>
    <h2>Analítica y Mejores Horas</h2>
    <section class="grid" id="analytics-section">
      <article class="card">
        <h3>Chollos por hora (0–23 h)</h3>
        <div class="bars">${barrasHoras}</div>
        <div class="muted">Eficiencia filtros: ${analytics.eficienciaFiltros.descartados}/${analytics.eficienciaFiltros.totalVistos} descartados (${analytics.eficienciaFiltros.tasaDescartePct} %)</div>
      </article>
      <article class="card">
        <h3>Mayores bajadas acumuladas</h3>
        ${rankingBajadas}
      </article>
    </section>
    <h2>Chollos detectados (<span id="contador">${chollos.length}</span>)</h2>
    <div class="filters" role="group" aria-label="Filtrar por tipo">
      <button type="button" class="chip active" data-filter="todos">Todos</button>
      <button type="button" class="chip" data-filter="chollo">Chollos</button>
      <button type="button" class="chip" data-filter="bajada">Bajadas</button>
    </div>
    <section id="chollos" class="grid">${chollosCards}</section>
  </main>
  <script>
    const input = document.getElementById('q');
    const contador = document.getElementById('contador');
    const chips = document.querySelectorAll('.chip[data-filter]');
    let filtroTipo = 'todos';

    function aplicarFiltros() {
      const term = (input?.value || '').trim().toLowerCase();
      let visibles = 0;
      document.querySelectorAll('#chollos .chollo').forEach(el => {
        const okTexto = !term || (el.dataset.search || '').includes(term);
        const okTipo = filtroTipo === 'todos' || (el.dataset.tipo || 'chollo') === filtroTipo;
        const mostrar = okTexto && okTipo;
        el.style.display = mostrar ? '' : 'none';
        if (mostrar) visibles++;
      });
      if (contador) contador.textContent = String(visibles);
    }

    input?.addEventListener('input', aplicarFiltros);
    chips.forEach(btn => btn.addEventListener('click', () => {
      filtroTipo = btn.dataset.filter || 'todos';
      chips.forEach(c => c.classList.toggle('active', c === btn));
      aplicarFiltros();
    }));

    const autoRefresh = document.getElementById('auto-refresh');
    let timer = null;
    function syncAutoRefresh() {
      if (timer) clearInterval(timer);
      timer = autoRefresh?.checked ? setInterval(() => location.reload(), 30000) : null;
      try { sessionStorage.setItem('snipr_auto_refresh', autoRefresh?.checked ? '1' : '0'); } catch {}
    }
    try { if (sessionStorage.getItem('snipr_auto_refresh') === '1' && autoRefresh) autoRefresh.checked = true; } catch {}
    autoRefresh?.addEventListener('change', syncAutoRefresh);
    syncAutoRefresh();
  </script>
</body>
</html>`;
}

export function crearDashboardServer({ dbFile, config, loadDbFn = loadDb }) {
  const startedAt = Date.now();
  return http.createServer((req, res) => {
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('X-Frame-Options', 'DENY');
    res.setHeader('Referrer-Policy', 'no-referrer');
    res.setHeader('Cache-Control', 'no-store');
    const badRequest = () => {
      res.writeHead(400, { 'Content-Type': 'application/json; charset=utf-8' });
      res.end(JSON.stringify({ error: 'Bad Request' }));
    };
    // This unauthenticated service is local-only, including at the HTTP layer.
    if (!/^(?:127[.]0[.]0[.]1|localhost)(?::[0-9]{1,5})?$/i.test(req.headers.host ?? '')) {
      badRequest();
      return;
    }
    const target = req.url ?? '';
    if (!target.startsWith('/') || target.startsWith('//') || target.includes(String.fromCharCode(92))) {
      badRequest();
      return;
    }
    const pathname = new URL(target, 'http://127.0.0.1').pathname;
    if (req.method !== 'GET') {
      res.setHeader('Allow', 'GET');
      res.writeHead(405, { 'Content-Type': 'application/json; charset=utf-8' });
      res.end(JSON.stringify({ error: 'Method Not Allowed' }));
      return;
    }

    const db = loadDbFn(dbFile);

    if (pathname === '/') {
      const stats = construirStats(db, config);
      const chollos = recopilarChollos(db);
      const health = construirHealth(db, config, startedAt);
      const analytics = calcularAnalitica(db);
      const html = renderHtml(stats, chollos, health, analytics);
      const script = html.match(/<script>([\s\S]*?)<\/script>/)?.[1] ?? '';
      const digest = createHash('sha256').update(script).digest('base64');
      res.setHeader('Content-Security-Policy', [
        "default-src 'none'", "base-uri 'none'", "frame-ancestors 'none'",
        "form-action 'none'", "style-src 'unsafe-inline'", "img-src https: http:",
        "script-src 'sha256-" + digest + "'",
      ].join('; '));
      res.writeHead(200, {
        'Content-Type': 'text/html; charset=utf-8',
        'X-Content-Type-Options': 'nosniff',
      });
      res.end(html);
      return;
    }

    if (pathname === '/api/analytics') {
      res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
      res.end(JSON.stringify(calcularAnalitica(db)));
      return;
    }

    if (pathname === '/api/health') {
      res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
      res.end(JSON.stringify(construirHealth(db, config, startedAt)));
      return;
    }

    if (pathname === '/api/stats') {
      res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
      res.end(JSON.stringify(construirStats(db, config)));
      return;
    }

    if (pathname === '/api/chollos') {
      res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
      res.end(JSON.stringify(recopilarChollos(db)));
      return;
    }

    if (pathname === '/api/export.csv') {
      const csv = construirCsv(recopilarChollos(db));
      res.writeHead(200, {
        'Content-Type': 'text/csv; charset=utf-8',
        'Content-Disposition': 'attachment; filename="snipr-chollos.csv"',
      });
      res.end(csv);
      return;
    }

    res.writeHead(404, { 'Content-Type': 'application/json; charset=utf-8' });
    res.end(JSON.stringify({ error: 'Not Found' }));
  });
}

export function iniciarDashboard({ port = 8787, dbFile, config, loadDbFn = loadDb }) {
  const server = crearDashboardServer({ dbFile, config, loadDbFn });
  return new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(port, '127.0.0.1', () => {
      server.off('error', reject);
      const addr = server.address();
      resolve({ server, port: typeof addr === 'object' && addr ? addr.port : port, host: '127.0.0.1' });
    });
  });
}
