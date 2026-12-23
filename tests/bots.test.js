const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const wa = require('../app/src/main/assets/bots/whatsapp/lib.js');
const tg = require('../app/src/main/assets/bots/telegram/lib.js');

test('commands', () => {
  assert.deepStrictEqual(wa.parseCommand('!catat beli susu'), { name: 'catat', args: 'beli susu' });
  assert.deepStrictEqual(tg.parseCommand('/menu@my_bot'), { name: 'menu', args: '' });
  assert.strictEqual(wa.parseCommand('halo'), null);
});
test('reminders are bounded', () => {
  assert.strictEqual(wa.parseReminder('5 minum').minutes, 5);
  assert.strictEqual(tg.parseReminder('0 x'), null);
  assert.strictEqual(tg.parseReminder('99999 x'), null);
});
test('rate limit', () => {
  const allow = wa.createLimiter(2, 1000);
  assert.deepStrictEqual([allow('a', 0), allow('a', 1), allow('a', 2), allow('a', 1500)], [true, true, false, true]);
});
test('link detection', () => {
  assert.ok(wa.hasLink('lihat https://x.id'));
  assert.ok(!wa.hasLink('tanpa tautan'));
});
test('corrupt store does not crash', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'hostbox-'));
  const file = path.join(dir, 'store.json');
  fs.writeFileSync(file, '{rusak');
  const store = wa.createStore(file);
  assert.deepStrictEqual(store.data.reminders, []);
  store.save();
  assert.ok(JSON.parse(fs.readFileSync(file, 'utf8')));
  fs.rmSync(dir, { recursive: true, force: true });
});
