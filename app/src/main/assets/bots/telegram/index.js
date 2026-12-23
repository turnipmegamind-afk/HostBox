'use strict';
// Long-polling bot using the official Bot API. Replies only to users who message it.
const path = require('path');
const { parseCommand, parseReminder, createLimiter, createStore } = require('./lib');
const catalog = require('./catalog.json');

const token = process.env.BOT_TOKEN;
if (!token) { console.error('Token belum diisi.'); process.exit(1); }
const store = createStore(path.join(__dirname, 'data', 'store.json'));
const allow = createLimiter(15);
const started = Date.now();

async function api(method, body) {
  const response = await fetch(`https://api.telegram.org/bot${token}/${method}`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(65000),
  });
  const json = await response.json();
  if (!json.ok) throw new Error(`${method}: ${json.description}`); // never include the URL: it holds the token
  return json.result;
}

const send = (chat, text) => (allow(chat) ? api('sendMessage', { chat_id: chat, text }) : null);

async function handle(message) {
  const command = parseCommand(message.text);
  if (!command) return;
  const chat = message.chat.id;
  const key = `${chat}|${message.from.id}`;
  switch (command.name) {
    case 'start':
    case 'menu': return send(chat, '/menu /status /katalog\n/catat <teks> /catatan /hapuscatatan\n/ingat <menit> <teks>');
    case 'status': return send(chat, `Aktif ${Math.floor((Date.now() - started) / 60000)} menit.`);
    case 'katalog': return send(chat, catalog.map((i) => `${i.name} - Rp${i.price}`).join('\n'));
    case 'catat': {
      if (!command.args) return send(chat, 'Tulis: /catat <teks>');
      const notes = (store.data.notes[key] = store.data.notes[key] || []);
      if (notes.length >= 50) return send(chat, 'Catatan penuh.');
      notes.push(command.args.slice(0, 1000)); store.save();
      return send(chat, 'Tersimpan.');
    }
    case 'catatan': return send(chat, (store.data.notes[key] || []).map((n, i) => `${i + 1}. ${n}`).join('\n') || 'Belum ada catatan.');
    case 'hapuscatatan': delete store.data.notes[key]; store.save(); return send(chat, 'Catatan dihapus.');
    case 'ingat': {
      const reminder = parseReminder(command.args);
      if (!reminder) return send(chat, 'Tulis: /ingat <menit> <teks>');
      if (store.data.reminders.filter((r) => r.key === key).length >= 10) return send(chat, 'Maksimal 10 pengingat.');
      store.data.reminders.push({ key, chat, text: reminder.text, due: Date.now() + reminder.minutes * 60000 }); store.save();
      return send(chat, 'Pengingat dibuat.');
    }
    default: return null;
  }
}

setInterval(async () => {
  for (const r of store.data.reminders.filter((x) => x.due <= Date.now())) {
    try {
      // send() returns null when the rate limiter blocks it; keep the reminder for the next pass.
      if (!(await send(r.chat, `Pengingat: ${r.text}`))) continue;
      store.data.reminders.splice(store.data.reminders.indexOf(r), 1);
      store.save();
    } catch (e) { console.error(e.message); }
  }
}, 15000);

(async () => {
  let offset = 0;
  console.log('Bot Telegram berjalan.');
  for (;;) {
    try {
      for (const update of await api('getUpdates', { offset, timeout: 50, allowed_updates: ['message'] })) {
        offset = update.update_id + 1;
        if (update.message) await handle(update.message);
      }
    } catch (e) {
      console.error('Gangguan:', e.message);
      await new Promise((resolve) => setTimeout(resolve, 5000));
    }
  }
})();
