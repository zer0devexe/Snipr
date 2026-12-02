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

export async function enviarDiscord(aviso, webhookUrl, fetchImpl = fetch) {
  if (!ES_HTTP(webhookUrl)) return false;
  const esObjeto = aviso && typeof aviso === 'object';
  const titulo = esObjeto ? aviso.titulo || 'Oferta detectada' : String(aviso ?? 'Aviso Snipr');
  const fields = [];
  if (esObjeto && aviso.precio != null) fields.push({ name: 'Precio', value: `${aviso.precio} €`, inline: true });
  if (esObjeto && aviso.ref != null) fields.push({ name: 'Referencia', value: `~${Math.round(aviso.ref)} €`, inline: true });
  if (esObjeto && aviso.ahorro != null) fields.push({ name: 'Ahorro', value: `−${aviso.ahorro} %`, inline: true });
  if (esObjeto && aviso.evolucionPrecio) fields.push({ name: 'Evolución', value: aviso.evolucionPrecio, inline: false });

  const embed = {
    title: titulo.slice(0, 256),
    color: 0xc6ff3d,
    ...(esObjeto && ES_HTTP(aviso.url) ? { url: aviso.url.trim() } : {}),
    ...(fields.length ? { fields } : { description: (esObjeto ? aviso.texto : String(aviso ?? '')).slice(0, 2000) }),
    ...(esObjeto && ES_HTTP(aviso.imagenUrl) ? { thumbnail: { url: aviso.imagenUrl.trim() } } : {}),
  };

  try {
    const res = await fetchImpl(webhookUrl.trim(), {
      method: 'POST',
      signal: AbortSignal.timeout(15_000),
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ embeds: [embed] }),
    });
    return Boolean(res?.ok);
  } catch (e) {
    console.error('Discord:', e.message);
    return false;
  }
}

export async function enviarNtfy(aviso, { ntfyUrl = 'https://ntfy.sh', ntfyTopic = '' } = {}, fetchImpl = fetch) {
  const topic = String(ntfyTopic ?? '').trim().replace(/^\/+/, '');
  if (!topic || !ES_HTTP(ntfyUrl)) return false;
  const endpoint = `${ntfyUrl.trim().replace(/\/+$/, '')}/${encodeURIComponent(topic)}`;
  const esObjeto = aviso && typeof aviso === 'object';
  const titulo = esObjeto ? `${aviso.titulo || 'Snipr'}${aviso.precio != null ? ` · ${aviso.precio} €` : ''}` : 'Snipr';
  const cuerpo = esObjeto ? aviso.texto ?? titulo : String(aviso ?? '');
  const headers = {
    Title: titulo.replace(/[\r\n]+/g, ' ').slice(0, 120),
    Tags: esObjeto && aviso.tipo === 'bajada' ? 'chart_with_downwards_trend' : 'fire',
  };
  if (esObjeto && ES_HTTP(aviso.url)) headers.Click = aviso.url.trim();
  if (esObjeto && ES_HTTP(aviso.imagenUrl)) headers.Attach = aviso.imagenUrl.trim();

  try {
    const res = await fetchImpl(endpoint, {
      method: 'POST',
      signal: AbortSignal.timeout(15_000),
      headers,
      body: cuerpo,
    });
    return Boolean(res?.ok);
  } catch (e) {
    console.error('ntfy:', e.message);
    return false;
  }
}

export async function avisar(aviso, env = process.env, fetchImpl = fetch, cfg = {}) {
  const esObjeto = aviso && typeof aviso === 'object';
  let texto = esObjeto ? aviso.texto ?? '' : String(aviso ?? '');
  if (esObjeto && aviso.evolucionPrecio && !texto.includes(aviso.evolucionPrecio)) {
    texto = `${texto}\n📊 ${aviso.evolucionPrecio}`;
  }
  const url = esObjeto && ES_HTTP(aviso.url) ? aviso.url.trim() : '';
  const imagenUrl = esObjeto && ES_HTTP(aviso.imagenUrl) ? aviso.imagenUrl.trim() : '';

  console.log('\n' + texto);

  const notifCfg = cfg?.notificaciones ?? cfg ?? {};
  const discordUrl = notifCfg.discordWebhookUrl || env?.DISCORD_WEBHOOK_URL || '';
  const ntfyTopic = notifCfg.ntfyTopic || env?.NTFY_TOPIC || '';
  const ntfyUrl = notifCfg.ntfyUrl || env?.NTFY_URL || 'https://ntfy.sh';

  if (discordUrl) await enviarDiscord(aviso, discordUrl, fetchImpl);
  if (ntfyTopic) await enviarNtfy(aviso, { ntfyUrl, ntfyTopic }, fetchImpl);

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
