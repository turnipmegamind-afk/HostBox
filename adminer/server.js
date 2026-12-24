'use strict';

// Adminer HostBox — pengelola database MariaDB & PostgreSQL berbasis web.
// Jalankan: npm start  lalu buka http://127.0.0.1:8088

const http = require('http');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const { engines } = require('./lib/db');

const HOST = process.env.HOST || '127.0.0.1';
const PORT = Number(process.env.PORT || 8088);
const MAX_BODY = 25 * 1024 * 1024; // 25 MB, cukup untuk import .sql
const MAX_ROWS = 1000;             // batas baris hasil query yang dikirim ke browser
const SESSION_TTL = 2 * 60 * 60 * 1000;
const PUBLIC = path.join(__dirname, 'public');

const sessions = new Map();

// Kunci dari aplikasi HostBox untuk login otomatis. Kosong = fitur ini mati.
const HOSTBOX_KEY = process.env.ADMINER_KEY || '';
const TICKET_TTL = 120; // detik
const usedTickets = new Map();
const MARIADB_SOCKET = process.env.ADMINER_MARIADB_SOCKET || '/run/mysqld/mysqld.sock';
const MARIADB_CNF = process.env.ADMINER_MYCNF || '/root/.my.cnf';
const PG_SOCKET_DIR = process.env.ADMINER_PG_SOCKET || '/tmp';

setInterval(() => {
  const now = Date.now();
  for (const [k, s] of sessions) if (now - s.last > SESSION_TTL) sessions.delete(k);
  for (const [k, until] of usedTickets) if (now > until) usedTickets.delete(k);
}, 60 * 1000).unref();

// ---------- helper ----------
const tr = (lang, id, en) => (lang === 'en' ? en : id);

class HttpError extends Error {
  constructor(status, message) { super(message); this.status = status; }
}

function send(res, status, body, headers = {}) {
  const isBuf = Buffer.isBuffer(body) || typeof body === 'string';
  const data = isBuf ? body : JSON.stringify(body);
  res.writeHead(status, {
    'Content-Type': isBuf ? 'text/plain; charset=utf-8' : 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
    'X-Content-Type-Options': 'nosniff',
    ...headers,
  });
  res.end(data);
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const chunks = [];
    req.on('data', (c) => {
      size += c.length;
      if (size > MAX_BODY) { reject(new HttpError(413, tr(req.lang, 'Data terlalu besar (maks 25 MB)', 'Data too large (max 25 MB)'))); req.destroy(); }
      else chunks.push(c);
    });
    req.on('end', () => {
      if (!chunks.length) return resolve({});
      try { resolve(JSON.parse(Buffer.concat(chunks).toString('utf8'))); }
      catch { reject(new HttpError(400, tr(req.lang, 'JSON tidak valid', 'Invalid JSON'))); }
    });
    req.on('error', reject);
  });
}

function getSession(req) {
  const s = sessions.get(req.headers['x-session'] || '');
  if (!s) throw new HttpError(401, tr(req.lang, 'Sesi habis, silakan hubungkan ulang', 'Session expired, please connect again'));
  s.last = Date.now();
  return s;
}

async function withConn(s, db, fn) {
  const conn = await s.eng.connect(s.cfg, db);
  try { return await fn(conn); } finally { conn.close(); }
}

function need(v, name, lang) {
  if (v === undefined || v === null || v === '') throw new HttpError(400, tr(lang, `Parameter "${name}" wajib diisi`, `Parameter "${name}" is required`));
  return v;
}

async function getColumns(s, conn, db, schema, table) {
  const params = s.eng.name === 'mariadb' ? [db, table] : [schema || 'public', table];
  const [r] = await conn.query(s.eng.sql.columns, params);
  return r.rows.map((x) => ({
    name: x[0], type: x[1], nullable: !!Number(x[2]) || x[2] === true,
    default: s.eng.name === 'mariadb' && x[3] === 'NULL' ? null : x[3], pk: !!Number(x[4]) || x[4] === true, extra: x[5] || '',
  }));
}

function whereByPk(eng, pk, startIdx, lang) {
  const keys = Object.keys(pk || {});
  if (!keys.length) throw new HttpError(400, tr(lang, 'Tabel ini tidak punya primary key, baris tidak bisa diubah dari sini', 'This table has no primary key, so rows cannot be changed here'));
  const parts = keys.map((k, i) => `${eng.quote(k)} = ${eng.ph(startIdx + i)}`);
  return { sql: parts.join(' AND '), values: keys.map((k) => pk[k]) };
}

function toCSV(columns, rows) {
  const esc = (v) => {
    if (v === null || v === undefined) return '';
    const s = String(v);
    return /[",\n\r]/.test(s) ? '"' + s.replace(/"/g, '""') + '"' : s;
  };
  return [columns.map(esc).join(','), ...rows.map((r) => r.map(esc).join(','))].join('\r\n') + '\r\n';
}

async function openSession(eng, cfg) {
  const conn = await eng.connect(cfg);
  let version = '';
  try { const [r] = await conn.query(eng.sql.version); version = String(r.rows[0][0]); }
  finally { conn.close(); }
  const token = crypto.randomBytes(24).toString('hex');
  sessions.set(token, { eng, cfg, last: Date.now() });
  return { token, engine: eng.name, version, user: cfg.user, host: cfg.host, port: cfg.port, database: cfg.database };
}

/** Membaca user & password root MariaDB yang dibuat HostBox di /root/.my.cnf. */
function readMyCnf(lang) {
  let text;
  try { text = fs.readFileSync(MARIADB_CNF, 'utf8'); }
  catch { throw new HttpError(400, tr(lang, 'MariaDB belum pernah dijalankan. Nyalakan dulu lewat menu Layanan.', 'MariaDB has never been started. Start it first from the Services menu.')); }
  const out = { user: 'root', password: '' };
  let inClient = false;
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim();
    if (line.startsWith('[')) { inClient = line === '[client]'; continue; }
    if (!inClient) continue;
    const m = line.match(/^(user|password)\s*=\s*(.*)$/);
    if (m) out[m[1]] = m[2].replace(/^["']|["']$/g, '');
  }
  return out;
}

/** Tiket = HMAC-SHA256(kunci, "waktu:engine"), berlaku 2 menit dan hanya sekali pakai. */
function checkTicket(engine, t, sig, lang) {
  if (!HOSTBOX_KEY) throw new HttpError(403, tr(lang, 'Masuk otomatis hanya tersedia saat Adminer dijalankan dari HostBox', 'Automatic sign-in is only available when Adminer runs from HostBox'));
  const now = Math.floor(Date.now() / 1000);
  if (!Number.isInteger(t) || Math.abs(now - t) > TICKET_TTL) {
    throw new HttpError(403, tr(lang, 'Tautan sudah kedaluwarsa. Buka lagi dari menu Database di HostBox.', 'This link has expired. Open it again from the Database menu in HostBox.'));
  }
  const expected = crypto.createHmac('sha256', HOSTBOX_KEY).update(`${t}:${engine}`).digest();
  const given = Buffer.from(/^[0-9a-f]{64}$/.test(sig) ? sig : '', 'hex');
  if (given.length !== expected.length || !crypto.timingSafeEqual(given, expected)) {
    throw new HttpError(403, tr(lang, 'Tautan masuk tidak valid', 'Invalid sign-in link'));
  }
  if (usedTickets.has(sig)) throw new HttpError(403, tr(lang, 'Tautan ini sudah dipakai. Buka lagi dari menu Database di HostBox.', 'This link has already been used. Open it again from the Database menu in HostBox.'));
  usedTickets.set(sig, Date.now() + TICKET_TTL * 2000);
}

// ---------- API ----------
const api = {
  async 'POST /api/connect'(req, body) {
    const lang = req.lang;
    const eng = engines[body.engine];
    if (!eng) throw new HttpError(400, tr(lang, 'Engine tidak dikenal', 'Unknown engine'));
    const cfg = {
      host: body.host || '127.0.0.1',
      port: Number(body.port) || eng.defaultPort,
      user: need(body.user, 'user', lang),
      password: body.password || '',
      database: body.database || '',
    };
    return openSession(eng, cfg);
  },

  async 'POST /api/auto'(req, body) {
    const lang = req.lang;
    const eng = engines[body.engine];
    if (!eng) throw new HttpError(400, tr(lang, 'Engine tidak dikenal', 'Unknown engine'));
    checkTicket(eng.name, Number(body.t), String(body.s || ''), lang);
    const cfg = eng.name === 'mariadb'
      ? { host: MARIADB_SOCKET, port: eng.defaultPort, ...readMyCnf(lang), database: '' }
      : { host: PG_SOCKET_DIR, port: eng.defaultPort, user: 'postgres', password: '', database: '' };
    try {
      return await openSession(eng, cfg);
    } catch (err) {
      if (err instanceof HttpError) throw err;
      const label = eng.name === 'mariadb' ? 'MariaDB' : 'PostgreSQL';
      throw new HttpError(400, tr(lang, `${label} belum berjalan atau menolak akses. Nyalakan dulu lewat menu Layanan.\n(${err.message})`, `${label} is not running or refused access. Start it first from the Services menu.\n(${err.message})`));
    }
  },

  async 'GET /api/info'() {
    return { hostbox: !!HOSTBOX_KEY };
  },

  async 'POST /api/disconnect'(req) {
    sessions.delete(req.headers['x-session'] || '');
    return { ok: true };
  },

  async 'GET /api/databases'(req) {
    const s = getSession(req);
    return withConn(s, null, async (c) => {
      const [r] = await c.query(s.eng.sql.databases);
      return { databases: r.rows.map((x) => x[0]) };
    });
  },

  async 'GET /api/tables'(req, body, q) {
    const s = getSession(req);
    const db = need(q.get('db'), 'db', req.lang);
    return withConn(s, db, async (c) => {
      const [r] = await c.query(s.eng.sql.tables, s.eng.tablesParams(db));
      return {
        tables: r.rows.map((x) => ({ schema: x[0], name: x[1], type: x[2], rows: x[3] == null ? null : Number(x[3]) })),
      };
    });
  },

  async 'GET /api/structure'(req, body, q) {
    const s = getSession(req);
    const db = need(q.get('db'), 'db', req.lang);
    const table = need(q.get('table'), 'table', req.lang);
    return withConn(s, db, async (c) => ({ columns: await getColumns(s, c, db, q.get('schema'), table) }));
  },

  async 'GET /api/rows'(req, body, q) {
    const s = getSession(req);
    const e = s.eng;
    const db = need(q.get('db'), 'db', req.lang);
    const table = need(q.get('table'), 'table', req.lang);
    const schema = q.get('schema');
    const limit = Math.min(Math.max(Number(q.get('limit')) || 50, 1), 500);
    const page = Math.max(Number(q.get('page')) || 1, 1);
    const order = q.get('order');
    const dir = q.get('dir') === 'desc' ? 'DESC' : 'ASC';
    return withConn(s, db, async (c) => {
      const columns = await getColumns(s, c, db, schema, table);
      const t = e.table(db, schema, table);
      let sql = `SELECT * FROM ${t}`;
      if (order && columns.some((col) => col.name === order)) sql += ` ORDER BY ${e.quote(order)} ${dir}`;
      sql += ` LIMIT ${limit} OFFSET ${(page - 1) * limit}`;
      const [r] = await c.query(sql);
      const [cnt] = await c.query(`SELECT COUNT(*) FROM ${t}`);
      return { columns, names: r.columns, rows: r.rows, total: Number(cnt.rows[0][0]), page, limit };
    });
  },

  async 'POST /api/query'(req, body) {
    const s = getSession(req);
    const sql = need(String(body.sql || '').trim(), 'sql', req.lang);
    return withConn(s, body.db || null, async (c) => {
      const t0 = Date.now();
      const results = await c.query(sql);
      const ms = Date.now() - t0;
      return {
        ms,
        results: results.map((r) => ({
          ...r,
          truncated: r.rows.length > MAX_ROWS,
          totalRows: r.rows.length,
          rows: r.rows.slice(0, MAX_ROWS),
        })),
      };
    });
  },

  async 'POST /api/row/insert'(req, body) {
    const s = getSession(req);
    const e = s.eng;
    const db = need(body.db, 'db', req.lang);
    const values = body.values || {};
    const keys = Object.keys(values);
    return withConn(s, db, async (c) => {
      const t = e.table(db, body.schema, need(body.table, 'table', req.lang));
      const sql = keys.length
        ? `INSERT INTO ${t} (${keys.map(e.quote).join(', ')}) VALUES (${keys.map((k, i) => e.ph(i + 1)).join(', ')})`
        : (e.name === 'mariadb' ? `INSERT INTO ${t} () VALUES ()` : `INSERT INTO ${t} DEFAULT VALUES`);
      const [r] = await c.query(sql, keys.map((k) => values[k]));
      return { affected: r.affected, insertId: r.insertId || null };
    });
  },

  async 'POST /api/row/update'(req, body) {
    const s = getSession(req);
    const e = s.eng;
    const db = need(body.db, 'db', req.lang);
    const changes = body.changes || {};
    const keys = Object.keys(changes);
    if (!keys.length) return { affected: 0 };
    return withConn(s, db, async (c) => {
      const t = e.table(db, body.schema, need(body.table, 'table', req.lang));
      const set = keys.map((k, i) => `${e.quote(k)} = ${e.ph(i + 1)}`).join(', ');
      const w = whereByPk(e, body.pk, keys.length + 1, req.lang);
      const sql = `UPDATE ${t} SET ${set} WHERE ${w.sql}${e.limitOne}`;
      const [r] = await c.query(sql, [...keys.map((k) => changes[k]), ...w.values]);
      return { affected: r.affected };
    });
  },

  async 'POST /api/row/delete'(req, body) {
    const s = getSession(req);
    const e = s.eng;
    const db = need(body.db, 'db', req.lang);
    return withConn(s, db, async (c) => {
      const t = e.table(db, body.schema, need(body.table, 'table', req.lang));
      const w = whereByPk(e, body.pk, 1, req.lang);
      const [r] = await c.query(`DELETE FROM ${t} WHERE ${w.sql}${e.limitOne}`, w.values);
      return { affected: r.affected };
    });
  },

  async 'POST /api/export'(req, body) {
    const s = getSession(req);
    const e = s.eng;
    const lang = req.lang;
    const db = need(body.db, 'db', lang);
    const table = need(body.table, 'table', lang);
    const format = body.format === 'sql' ? 'sql' : 'csv';
    return withConn(s, db, async (c) => {
      const t = e.table(db, body.schema, table);
      const [r] = format === 'sql'
        ? await c.query(`SELECT * FROM ${t}`, [], { binary: true })
        : await c.query(`SELECT * FROM ${t}`);
      if (format === 'csv') return { raw: toCSV(r.columns, r.rows), type: 'text/csv', file: `${table}.csv` };
      const lines = [
        tr(lang, `-- Ekspor dari Adminer HostBox (${e.name})`, `-- Export from Adminer HostBox (${e.name})`),
        tr(lang, `-- Database: ${db}  Tabel: ${table}  Baris: ${r.rows.length}`, `-- Database: ${db}  Table: ${table}  Rows: ${r.rows.length}`),
        tr(lang, `-- Waktu: ${new Date().toISOString()}`, `-- Time: ${new Date().toISOString()}`),
        '',
        await e.createTableDDL(c, db, body.schema, table, lang),
        '',
      ];
      const cols = r.columns.map(e.quote).join(', ');
      for (const row of r.rows) lines.push(`INSERT INTO ${t} (${cols}) VALUES (${row.map(e.literal).join(', ')});`);
      return { raw: lines.join('\n') + '\n', type: 'application/sql', file: `${table}.sql` };
    });
  },
};

// ---------- file statis ----------
const MIME = { '.html': 'text/html', '.css': 'text/css', '.js': 'text/javascript', '.svg': 'image/svg+xml', '.png': 'image/png' };

function serveStatic(req, res, pathname) {
  const rel = pathname === '/' ? 'index.html' : pathname.slice(1);
  const file = path.normalize(path.join(PUBLIC, rel));
  if (!file.startsWith(PUBLIC + path.sep)) return send(res, 403, 'Forbidden');
  fs.readFile(file, (err, data) => {
    if (err) return send(res, 404, 'Not found');
    res.writeHead(200, {
      'Content-Type': (MIME[path.extname(file)] || 'application/octet-stream') + '; charset=utf-8',
      'X-Content-Type-Options': 'nosniff',
      'Content-Security-Policy': "default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:",
    });
    res.end(data);
  });
}

// ---------- server ----------
const server = http.createServer(async (req, res) => {
  let url;
  try { url = new URL(req.url, 'http://local'); }
  catch {
    const lang = req.headers['x-lang'] === 'en' ? 'en' : 'id';
    return send(res, 400, { error: tr(lang, 'URL tidak valid', 'Invalid URL') });
  }
  req.lang = (req.headers['x-lang'] === 'en' || url.searchParams.get('lang') === 'en') ? 'en' : 'id';
  const handler = api[`${req.method} ${url.pathname}`];
  if (!handler) {
    if (req.method === 'GET' && !url.pathname.startsWith('/api/')) return serveStatic(req, res, url.pathname);
    return send(res, 404, { error: tr(req.lang, 'Endpoint tidak ditemukan', 'Endpoint not found') });
  }
  try {
    const body = req.method === 'POST' ? await readBody(req) : {};
    const out = await handler(req, body, url.searchParams);
    if (out && out.raw !== undefined) {
      return send(res, 200, out.raw, {
        'Content-Type': `${out.type}; charset=utf-8`,
        'Content-Disposition': `attachment; filename="${out.file.replace(/[^\w.-]/g, '_')}"`,
      });
    }
    send(res, 200, out);
  } catch (err) {
    send(res, err.status || 400, { error: err.message || String(err), code: err.code || null });
  }
});

server.listen(PORT, HOST, () => {
  console.log(`Adminer HostBox jalan di http://${HOST}:${PORT}`);
  if (HOST !== '127.0.0.1' && HOST !== 'localhost') {
    console.log('Peringatan: server bisa diakses dari jaringan lain. Pastikan jaringanmu aman.');
  }
});
