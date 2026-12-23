'use strict';
const fs = require('fs');
const path = require('path');

function parseCommand(text) {
  const match = /^!([a-z]+)(?:\s+([\s\S]*))?$/i.exec((text || '').trim());
  return match ? { name: match[1].toLowerCase(), args: (match[2] || '').trim() } : null;
}

/** "10 minum obat" -> reminder after 10 minutes (max 7 days). */
function parseReminder(args) {
  const match = /^(\d{1,5})\s+([\s\S]{1,500})$/.exec(args);
  if (!match) return null;
  const minutes = Number(match[1]);
  return minutes >= 1 && minutes <= 10080 ? { minutes, text: match[2] } : null;
}

/** Sliding window limit so the bot can never flood a chat. */
function createLimiter(max = 8, windowMs = 60000) {
  const hits = new Map();
  return (key, now = Date.now()) => {
    const recent = (hits.get(key) || []).filter((t) => now - t < windowMs);
    const allowed = recent.length < max;
    if (allowed) recent.push(now);
    hits.set(key, recent);
    return allowed;
  };
}

const hasLink = (text) => /(https?:\/\/|chat\.whatsapp\.com\/|wa\.me\/)/i.test(text || '');

function createStore(file) {
  let data = { notes: {}, reminders: [], antilink: {} };
  if (fs.existsSync(file)) {
    try {
      data = { ...data, ...JSON.parse(fs.readFileSync(file, 'utf8')) };
    } catch (e) {
      // A corrupt store must not crash the bot; start fresh instead.
      console.error('Data tersimpan rusak, memulai dari kosong:', e.message);
    }
  }
  return {
    data,
    save() {
      fs.mkdirSync(path.dirname(file), { recursive: true });
      fs.writeFileSync(file + '.tmp', JSON.stringify(data));
      fs.renameSync(file + '.tmp', file);
    },
  };
}

module.exports = { parseCommand, parseReminder, createLimiter, hasLink, createStore };
