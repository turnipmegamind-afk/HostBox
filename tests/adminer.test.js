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

const net = require('node:net');
const http = require('node:http');
const path = require('node:path');
const { spawn } = require('node:child_process');

function freePort() {
  return new Promise((resolve, reject) => {
    const probe = net.createServer();
    probe.once('error', reject);
    probe.listen(0, '127.0.0.1', () => {
      const { port } = probe.address();
      probe.close(() => resolve(port));
    });
  });
}

test('invalid adminer URL returns 400 and keeps serving', async () => {
  const port = await freePort();
  const child = spawn(process.execPath, [path.join(__dirname, '..', 'adminer', 'server.js')], {
    env: { ...process.env, HOST: '127.0.0.1', PORT: String(port) },
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  try {
    await new Promise((resolve, reject) => {
      let output = '';
      const timer = setTimeout(() => reject(new Error(`server did not start: ${output}`)), 5000);
      child.stdout.on('data', (chunk) => {
        output += chunk;
        if (output.includes('jalan di')) { clearTimeout(timer); resolve(); }
      });
      child.once('exit', (code) => { clearTimeout(timer); reject(new Error(`server exited ${code}: ${output}`)); });
    });
    const response = await new Promise((resolve, reject) => {
      const socket = net.connect(port, '127.0.0.1', () => socket.write(
        'GET //[ HTTP/1.1\r\nHost: localhost\r\nX-Lang: en\r\nConnection: close\r\n\r\n',
      ));
      let data = '';
      socket.on('data', (chunk) => { data += chunk; });
      socket.on('end', () => resolve(data));
      socket.on('error', reject);
    });
    assert.match(response, /^HTTP\/1\.1 400/);
    assert.match(response, /Invalid URL/);
    const health = await new Promise((resolve, reject) => {
      http.get({ host: '127.0.0.1', port, path: '/api/info', agent: false }, (res) => {
        let body = '';
        res.on('data', (chunk) => { body += chunk; });
        res.on('end', () => resolve({ status: res.statusCode, body: JSON.parse(body) }));
      }).on('error', reject);
    });
    assert.strictEqual(health.status, 200);
    assert.ok('hostbox' in health.body);
  } finally {
    if (child.exitCode === null) await new Promise((resolve) => { child.once('exit', resolve); child.kill(); });
  }
});
