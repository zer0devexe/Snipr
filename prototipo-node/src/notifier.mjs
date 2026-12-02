export async function avisar(texto, env = process.env) {
  const { TELEGRAM_TOKEN: t, TELEGRAM_CHAT_ID: chat } = env;
  console.log('\n' + texto);
  if (!t || !chat) return;
  await fetch(`https://api.telegram.org/bot${t}/sendMessage`, {
    method: 'POST',
    signal: AbortSignal.timeout(15_000),
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ chat_id: chat, text: texto, disable_web_page_preview: false }),
  }).catch(e => console.error('Telegram:', e.message));
}
