const test = require('node:test');
const assert = require('node:assert');
const { engines, clean } = require('../adminer/lib/db');

test('SQL export keeps binary values typed and text untouched', () => {
  const bytes = Buffer.from([0x01, 0x02, 0xff]);
  assert.strictEqual(engines.mariadb.literal(bytes), "X'0102ff'");
  assert.strictEqual(engines.postgresql.literal(bytes), "'\\x0102ff'::bytea");
  assert.strictEqual(engines.mariadb.literal('0x0102ff'), "'0x0102ff'");
  assert.strictEqual(engines.postgresql.literal('0x0102ff'), "'0x0102ff'");
  assert.ok(Buffer.isBuffer(clean(bytes)));
  assert.strictEqual(clean(bytes, false), '0x0102ff');
});
