const ES_HTTP = url => typeof url === 'string' && /^https?:\/\//i.test(url.trim());

export function escaparHtml(s) {
  return String(s ?? '')
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;');
}

export function formatearCaptionHtml(aviso) {
  if (typeof aviso === 'string') return escaparHtml(aviso);
  if (aviso.captionHtml) return aviso.captionHtml;
  const titulo = escaparHtml(aviso.titulo || 'Oferta detectada');
  const precio = aviso.precio != null ? `${aviso.precio} €` : '';
  const linea1 =
    aviso.tipo === 'bajada'
      ? `📉 <b>Bajada · ${titulo}</b>`
      : aviso.tipo === 'chollo'
        ? `🔥 <b>${titulo}</b>`
        : `👀 <b>${titulo}</b>`;
  const detalles = [];
  if (precio) detalles.push(`<b>${escaparHtml(precio)}</b>`);
  if (aviso.precioAnterior != null) detalles.push(`antes ${aviso.precioAnterior} €`);
  if (aviso.ref != null) detalles.push(`normal ~${Math.round(aviso.ref)} €`);
  if (aviso.ahorro != null) detalles.push(`−${aviso.ahorro} %`);
  const base = detalles.length ? `${linea1}\n${detalles.join(' · ')}` : linea1;
  return aviso.evolucionPrecio ? `${base}\n📊 ${escaparHtml(aviso.evolucionPrecio)}` : base;
}

export async function avisar(aviso, env = process.env, fetchImpl = fetch) {
  const esObjeto = aviso && typeof aviso === 'object';
  let texto = esObjeto ? aviso.texto ?? '' : String(aviso ?? '');
  if (esObjeto && aviso.evolucionPrecio && !texto.includes(aviso.evolucionPrecio)) {
    texto = `${texto}\n📊 ${aviso.evolucionPrecio}`;
  }
  const url = esObjeto && ES_HTTP(aviso.url) ? aviso.url.trim() : '';
  const imagenUrl = esObjeto && ES_HTTP(aviso.imagenUrl) ? aviso.imagenUrl.trim() : '';

  console.log('\n' + texto);

  const { TELEGRAM_TOKEN: t, TELEGRAM_CHAT_ID: chat } = env ?? {};
  if (!t || !chat) return { enviado: false, metodo: 'consola' };

  const replyMarkup = url
    ? { inline_keyboard: [[{ text: 'Abrir en Wallapop', url }]] }
    : undefined;

  const captionHtml = formatearCaptionHtml(aviso);

  if (imagenUrl) {
    try {
      const res = await fetchImpl(`https://api.telegram.org/bot${t}/sendPhoto`, {
        method: 'POST',
        signal: AbortSignal.timeout(15_000),
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          chat_id: chat,
          photo: imagenUrl,
          caption: captionHtml.slice(0, 1024),
          parse_mode: 'HTML',
          ...(replyMarkup ? { reply_markup: replyMarkup } : {}),
        }),
      });
      if (res?.ok) return { enviado: true, metodo: 'sendPhoto' };
    } catch (e) {
      console.error('Telegram sendPhoto:', e.message);
    }
  }

  try {
    const payload = esObjeto
      ? {
          chat_id: chat,
          text: captionHtml,
          parse_mode: 'HTML',
          disable_web_page_preview: false,
          ...(replyMarkup ? { reply_markup: replyMarkup } : {}),
        }
      : {
          chat_id: chat,
          text: texto,
          disable_web_page_preview: false,
        };
    const res = await fetchImpl(`https://api.telegram.org/bot${t}/sendMessage`, {
      method: 'POST',
      signal: AbortSignal.timeout(15_000),
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    });
    return { enviado: Boolean(res?.ok), metodo: 'sendMessage' };
  } catch (e) {
    console.error('Telegram:', e.message);
    return { enviado: false, metodo: 'sendMessage' };
  }
}
