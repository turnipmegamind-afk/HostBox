'use strict';

// Driver database untuk Adminer HostBox.
// Mendukung dua engine: MariaDB/MySQL (mysql2) dan PostgreSQL (pg).

const mysql = require('mysql2/promise');
const pg = require('pg');

// Biarkan tanggal & angka besar PostgreSQL tetap berupa teks apa adanya.
for (const oid of [20, 1082, 1083, 1114, 1184, 1266]) {
  pg.types.setTypeParser(oid, (v) => v);
}

function clean(v, preserveBuffers = true) {
  if (v === null || v === undefined) return null;
  if (Buffer.isBuffer(v)) return preserveBuffers ? v : '0x' + v.toString('hex');
  if (v instanceof Date) return v.toISOString();
  if (typeof v === 'bigint') return v.toString();
  if (typeof v === 'object') return JSON.stringify(v);
  return v;
}

// ---------- MariaDB ----------
const maria = {
  name: 'mariadb',
  defaultPort: 3306,
  quote: (s) => '`' + String(s).replace(/`/g, '``') + '`',
  ph: () => '?',
  limitOne: ' LIMIT 1',

  async connect(cfg, db) {
    // Host yang diawali "/" dianggap socket Unix, misalnya /run/mysqld/mysqld.sock.
    const target = String(cfg.host).startsWith('/') ? { socketPath: cfg.host } : { host: cfg.host, port: cfg.port };
    const c = await mysql.createConnection({
      ...target,
      user: cfg.user,
      password: cfg.password,
      database: db || cfg.database || undefined,
      multipleStatements: true,
      dateStrings: true,
      supportBigNumbers: true,
      bigNumberStrings: true,
      connectTimeout: 8000,
    });
    return {
      async query(sql, params, options = {}) {
        const binary = options.binary === true;
        const [res, fields] = await c.query({ sql, rowsAsArray: true }, params || []);
        const multi = Array.isArray(fields) && fields.length > 0 &&
          (Array.isArray(fields[0]) || fields[0] == null);
        const one = (r, f) => Array.isArray(f)
          ? { columns: f.map((x) => x.name), rows: r.map((row) => row.map((v) => clean(v, binary))), affected: null }
          : { columns: [], rows: [], affected: r.affectedRows, insertId: r.insertId || null };
        return multi ? res.map((r, i) => one(r, fields[i])) : [one(res, fields)];
      },
      close: () => c.end().catch(() => {}),
    };
  },

  sql: {
    version: 'SELECT VERSION()',
    databases: 'SHOW DATABASES',
    tables: `SELECT TABLE_SCHEMA, TABLE_NAME, TABLE_TYPE, TABLE_ROWS
             FROM information_schema.TABLES WHERE TABLE_SCHEMA = ? ORDER BY TABLE_NAME`,
    columns: `SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE = 'YES', COLUMN_DEFAULT,
                     COLUMN_KEY = 'PRI', EXTRA
              FROM information_schema.COLUMNS
              WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? ORDER BY ORDINAL_POSITION`,
  },
  tablesParams: (db) => [db],
  table: (db, schema, name) => maria.quote(db) + '.' + maria.quote(name),
  literal(v) {
    if (v === null || v === undefined) return 'NULL';
    if (Buffer.isBuffer(v)) return "X'" + v.toString('hex') + "'";
    if (typeof v === 'number' || typeof v === 'boolean') return String(Number(v));
    return "'" + String(v).replace(/\\/g, '\\\\').replace(/'/g, "''") + "'";
  },
  async createTableDDL(conn, db, schema, name) {
    const [r] = await conn.query('SHOW CREATE TABLE ' + maria.table(db, schema, name));
    return r.rows[0] ? r.rows[0][1] + ';' : '';
  },
};

// ---------- PostgreSQL ----------
const postgres = {
  name: 'postgresql',
  defaultPort: 5432,
  quote: (s) => '"' + String(s).replace(/"/g, '""') + '"',
  ph: (i) => '$' + i,
  limitOne: '',

  async connect(cfg, db) {
    // Untuk PostgreSQL, host yang diawali "/" adalah folder socket, misalnya /tmp.
    const c = new pg.Client({
      host: cfg.host,
      port: cfg.port,
      user: cfg.user,
      password: cfg.password,
      database: db || cfg.database || 'postgres',
      connectionTimeoutMillis: 8000,
    });
    c.on('error', () => {});
    await c.connect();
    return {
      async query(sql, params, options = {}) {
        const binary = options.binary === true;
        const q = { text: sql, rowMode: 'array' };
        if (params && params.length) q.values = params;
        const res = await c.query(q);
        const list = Array.isArray(res) ? res : [res];
        return list.map((r) => (r.fields && r.fields.length)
          ? { columns: r.fields.map((f) => f.name), rows: r.rows.map((row) => row.map((v) => clean(v, binary))), affected: null }
          : { columns: [], rows: [], affected: r.rowCount, command: r.command });
      },
      close: () => c.end().catch(() => {}),
    };
  },

  sql: {
    version: 'SELECT version()',
    databases: 'SELECT datname FROM pg_database WHERE NOT datistemplate ORDER BY datname',
    tables: `SELECT n.nspname, c.relname,
                    CASE c.relkind WHEN 'v' THEN 'VIEW' WHEN 'm' THEN 'MATERIALIZED VIEW' ELSE 'BASE TABLE' END,
                    COALESCE(st.n_live_tup, GREATEST(c.reltuples, 0))::bigint
             FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
             LEFT JOIN pg_stat_user_tables st ON st.relid = c.oid
             WHERE c.relkind IN ('r','v','m','p')
               AND n.nspname NOT IN ('pg_catalog','information_schema')
               AND n.nspname NOT LIKE 'pg_toast%'
             ORDER BY n.nspname, c.relname`,
    columns: `SELECT a.attname, format_type(a.atttypid, a.atttypmod), NOT a.attnotnull,
                     pg_get_expr(d.adbin, d.adrelid), COALESCE(i.indisprimary, false),
                     CASE WHEN a.attidentity <> '' THEN 'identity' ELSE '' END
              FROM pg_attribute a
              JOIN pg_class c ON c.oid = a.attrelid
              JOIN pg_namespace n ON n.oid = c.relnamespace
              LEFT JOIN pg_attrdef d ON d.adrelid = a.attrelid AND d.adnum = a.attnum
              LEFT JOIN pg_index i ON i.indrelid = c.oid AND i.indisprimary AND a.attnum = ANY(i.indkey)
              WHERE n.nspname = $1 AND c.relname = $2 AND a.attnum > 0 AND NOT a.attisdropped
              ORDER BY a.attnum`,
  },
  tablesParams: () => [],
  table: (db, schema, name) => postgres.quote(schema || 'public') + '.' + postgres.quote(name),
  literal(v) {
    if (v === null || v === undefined) return 'NULL';
    if (Buffer.isBuffer(v)) return "'\\x" + v.toString('hex') + "'::bytea";
    if (typeof v === 'number') return String(v);
    if (typeof v === 'boolean') return v ? 'TRUE' : 'FALSE';
    return "'" + String(v).replace(/'/g, "''") + "'";
  },
  async createTableDDL(conn, db, schema, name, lang) {
    return lang === 'en'
      ? '-- PostgreSQL table structure is not included. Use pg_dump --schema-only if needed.'
      : '-- Struktur tabel PostgreSQL tidak disertakan. Gunakan pg_dump --schema-only bila perlu.';
  },
};

const engines = { mariadb: maria, postgresql: postgres };

module.exports = { engines, clean };
