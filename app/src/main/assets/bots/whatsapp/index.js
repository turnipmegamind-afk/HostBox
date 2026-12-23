'use strict';
// Personal and group helper. It only answers messages; it has no broadcast or bulk features.
const fs = require('fs');
const path = require('path');
const readline = require('readline');
const pino = require('pino');
const {
  default: makeWASocket, useMultiFileAuthState, DisconnectReason, jidNormalizedUser,
  Browsers, fetchLatestBaileysVersion,
} = require('@whiskeysockets/baileys');
const { parseCommand, parseReminder, createLimiter, hasLink, createStore } = require('./lib');

const pairing = process.argv.includes('--pair');
const store = createStore(path.join(__dirname, 'data', 'store.json'));
const allow = createLimiter();
const owner = (process.env.OWNER_NUMBER || '').replace(/\D/g, '');
const MENU = '!menu, !ping, !owner\n!catat <teks>, !catatan, !hapuscatatan\n!ingat <menit> <teks>\nAdmin grup: !antilink on|off, !kick (balas pesan)';
let sock;

const ask = (question) => new Promise((resolve) => {
  const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
  rl.question(question, (answer) => { rl.close(); resolve(answer.replace(/\D/g, '')); });
});

async function send(jid, content) {
  if (!allow(jid)) return false;
  await sock.sendMessage(jid, content);
  return true;
}

async function isAdmin(group, user) {
  const meta = await sock.groupMetadata(group);
  const ids = [user].map(jidNormalizedUser);
  return meta.participants.some((p) => p.admin && ids.includes(jidNormalizedUser(p.id)));
}

async function handle(message) {
  const jid = message.key.remoteJid;
  if (!message.message || message.key.fromMe || jid === 'status@broadcast') return;
  const extended = message.message.extendedTextMessage;
  const text = message.message.conversation || (extended && extended.text) || '';
  const sender = message.key.participant || jid;
  const group = jid.endsWith('@g.us');

  if (group && store.data.antilink[jid] && hasLink(text) && !(await isAdmin(jid, sender))) {
    await sock.sendMessage(jid, { delete: message.key });
    return;
  }
  const command = parseCommand(text);
  if (!command) return;
  const reply = (body) => send(jid, { text: body });
  const key = `${jid}|${sender}`;

  switch (command.name) {
    case 'menu': {
      const image = path.join(__dirname, 'data', 'menu.jpg');
      return fs.existsSync(image) ? send(jid, { image: fs.readFileSync(image), caption: MENU }) : reply(MENU);
    }
    case 'ping': return reply('pong');
    case 'owner': return reply(owner ? `Owner: wa.me/${owner}` : 'Nomor owner belum diatur.');
    case 'catat': {
      if (!command.args) return reply('Tulis: !catat <teks>');
      const notes = (store.data.notes[key] = store.data.notes[key] || []);
      if (notes.length >= 50) return reply('Catatan penuh.');
      notes.push(command.args.slice(0, 1000)); store.save();
      return reply('Tersimpan.');
    }
    case 'catatan': return reply((store.data.notes[key] || []).map((n, i) => `${i + 1}. ${n}`).join('\n') || 'Belum ada catatan.');
    case 'hapuscatatan': delete store.data.notes[key]; store.save(); return reply('Catatan dihapus.');
    case 'ingat': {
      const reminder = parseReminder(command.args);
      if (!reminder) return reply('Tulis: !ingat <menit> <teks>');
      if (store.data.reminders.filter((r) => r.key === key).length >= 10) return reply('Maksimal 10 pengingat.');
      store.data.reminders.push({ key, jid, text: reminder.text, due: Date.now() + reminder.minutes * 60000 }); store.save();
      return reply('Pengingat dibuat.');
    }
    case 'antilink':
    case 'kick': {
      if (!group || !(await isAdmin(jid, sender))) return reply('Khusus admin grup.');
      if (command.name === 'antilink') {
        store.data.antilink[jid] = command.args === 'on'; store.save();
        return reply(`Antilink ${store.data.antilink[jid] ? 'aktif' : 'mati'}.`);
      }
      const target = extended && extended.contextInfo && extended.contextInfo.participant;
      if (!target) return reply('Balas pesan anggota yang akan dikeluarkan.');
      if (await isAdmin(jid, target)) return reply('Admin tidak bisa dikeluarkan.');
      return sock.groupParticipantsUpdate(jid, [target], 'remove');
    }
    default: return undefined;
  }
}

const sessionDir = path.join(__dirname, 'session');
let codeRequested = false;

async function start() {
  const { state, saveCreds } = await useMultiFileAuthState(sessionDir);
  // "account" exists only after WhatsApp has accepted the pairing.
  const paired = Boolean(state.creds.account);
  if (!paired && !pairing) {
    console.log('Belum tersambung ke WhatsApp. Sambungkan dulu dari menu Bot.');
    process.exit(1);
  }
  const { version } = await fetchLatestBaileysVersion().catch(() => ({}));
  sock = makeWASocket({
    auth: state,
    ...(version ? { version } : {}),
    browser: Browsers.ubuntu('Chrome'),
    logger: pino({ level: 'silent' }),
    markOnlineOnConnect: false,
  });
  sock.ev.on('creds.update', saveCreds);

  sock.ev.on('connection.update', async ({ connection, lastDisconnect, qr }) => {
    // A "qr" update means the socket is ready; asking earlier ends in "Connection Closed".
    if (qr && pairing && !paired && !codeRequested) {
      codeRequested = true;
      try {
        const number = process.env.PAIR_NUMBER || await ask('Nomor WhatsApp (628...): ');
        console.log('Pairing code: ' + await sock.requestPairingCode(number.replace(/\D/g, '')));
      } catch (e) {
        console.error('Gagal meminta kode:', e.message);
        process.exit(1);
      }
    }
    if (connection === 'open') {
      console.log('Terhubung.');
      if (pairing) {
        console.log('PAIRED');
        setTimeout(() => process.exit(0), 5000); // let the session be written
      }
    }
    if (connection === 'close') {
      const code = lastDisconnect && lastDisconnect.error && lastDisconnect.error.output && lastDisconnect.error.output.statusCode;
      if (code === DisconnectReason.loggedOut) {
        fs.rmSync(sessionDir, { recursive: true, force: true });
        console.log('Sesi keluar. Sambungkan ulang.');
        process.exit(pairing ? 1 : 0);
      }
      // After a successful pairing WhatsApp asks for one reconnect. Anything else ends a pairing attempt.
      if (pairing && code !== DisconnectReason.restartRequired) process.exit(1);
      setTimeout(start, pairing ? 1000 : 5000);
    }
  });
  sock.ev.on('messages.upsert', async ({ messages, type }) => {
    if (type !== 'notify') return;
    for (const message of messages) await handle(message).catch((e) => console.error('Gagal memproses pesan:', e.message));
  });
  sock.ev.on('group-participants.update', async ({ id, action }) => {
    if (action === 'add') await send(id, { text: 'Selamat datang. Ketik !menu.' }).catch(() => {});
  });
}

setInterval(async () => {
  const due = store.data.reminders.filter((r) => r.due <= Date.now());
  for (const r of due) {
    try {
      if (!sock) return;
      // Only drop the reminder once it was actually sent; a limited send returns false.
      if (!(await send(r.jid, { text: `Pengingat: ${r.text}` }))) continue;
      store.data.reminders.splice(store.data.reminders.indexOf(r), 1);
      store.save();
    } catch (e) { console.error('Pengingat ditunda:', e.message); }
  }
}, 15000);

if (pairing) {
  const creds = path.join(sessionDir, 'creds.json');
  if (fs.existsSync(creds) && !fs.readFileSync(creds, 'utf8').includes('"account"')) {
    fs.rmSync(sessionDir, { recursive: true, force: true });
  }
  setTimeout(() => process.exit(1), 180000).unref();
}
start().catch((e) => { console.error(e.message); process.exit(1); });
