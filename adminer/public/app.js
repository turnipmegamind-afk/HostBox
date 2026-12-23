'use strict';

// ---------- bahasa / language ----------
const initialHash = new URLSearchParams(location.hash.slice(1));
const queryLang = new URLSearchParams(location.search).get('lang');
const LANG = (initialHash.get('lang') || queryLang || sessionStorage.getItem('adm_lang')) === 'en' ? 'en' : 'id';
sessionStorage.setItem('adm_lang', LANG);
const tr = (id, en) => (LANG === 'en' ? en : id);

function applyLang() {
  document.documentElement.lang = LANG;
  for (const el of document.querySelectorAll('[data-en]')) {
    if (!el.dataset.id) el.dataset.id = el.textContent;
    el.textContent = LANG === 'en' ? el.dataset.en : el.dataset.id;
  }
  for (const el of document.querySelectorAll('[data-en-placeholder]')) {
    if (!el.dataset.idPlaceholder) el.dataset.idPlaceholder = el.placeholder;
    el.placeholder = LANG === 'en' ? el.dataset.enPlaceholder : el.dataset.idPlaceholder;
  }
  for (const el of document.querySelectorAll('[data-en-title]')) {
    if (!el.dataset.idTitle) el.dataset.idTitle = el.title;
    el.title = LANG === 'en' ? el.dataset.enTitle : el.dataset.idTitle;
  }
  for (const el of document.querySelectorAll('[data-en-aria-label]')) {
    if (!el.dataset.idAriaLabel) el.dataset.idAriaLabel = el.getAttribute('aria-label');
    el.setAttribute('aria-label', LANG === 'en' ? el.dataset.enAriaLabel : el.dataset.idAriaLabel);
  }
}

// ---------- state ----------
const state = {
  token: sessionStorage.getItem('adm_token') || '',
  info: JSON.parse(sessionStorage.getItem('adm_info') || 'null'),
  engine: 'mariadb',
  db: '',
  tables: [],
  table: null,        // { schema, name, type, rows }
  columns: [],
  page: 1,
  limit: 50,
  order: '',
  dir: 'asc',
  rows: [],
  names: [],
  editRow: null,      // null = tambah baris baru
  autoSql: '',        // query contoh yang diisi otomatis, bukan ketikan pengguna
};

const $ = (id) => document.getElementById(id);

function h(tag, attrs = {}, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (k === 'class') el.className = v;
    else if (k === 'text') el.textContent = v;
    else if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else if (v !== false && v != null) el.setAttribute(k, v === true ? '' : v);
  }
  for (const kid of kids.flat()) if (kid != null) el.append(kid instanceof Node ? kid : String(kid));
  return el;
}

function store(key, fallback) {
  try { return JSON.parse(localStorage.getItem(key)) ?? fallback; } catch { return fallback; }
}
function save(key, val) {
  try { localStorage.setItem(key, JSON.stringify(val)); } catch { /* abaikan */ }
}

let toastTimer;
function toast(msg) {
  const t = $('toast');
  t.textContent = msg;
  t.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { t.hidden = true; }, 2600);
}

function showError(id, msg) {
  const el = $(id);
  el.textContent = msg || '';
  el.hidden = !msg;
}

// ---------- API ----------
async function api(method, url, body, raw = false) {
  const res = await fetch(url, {
    method,
    headers: { 'Content-Type': 'application/json', 'X-Session': state.token, 'X-Lang': LANG },
    body: body ? JSON.stringify(body) : undefined,
  });
  if (res.status === 401) { logout(true); throw new Error(tr('Sesi habis, silakan hubungkan ulang', 'Session expired, please connect again')); }
  if (!res.ok) {
    const j = await res.json().catch(() => ({}));
    throw new Error(j.error || `Error ${res.status}`);
  }
  return raw ? res : res.json();
}

const qs = (o) => new URLSearchParams(Object.entries(o).filter(([, v]) => v != null && v !== '')).toString();

function download(name, text, type) {
  const url = URL.createObjectURL(new Blob([text], { type }));
  const a = h('a', { href: url, download: name });
  document.body.append(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function toCSV(cols, rows) {
  const esc = (v) => {
    if (v === null || v === undefined) return '';
    const s = String(v);
    return /[",\n\r]/.test(s) ? '"' + s.replace(/"/g, '""') + '"' : s;
  };
  return [cols.map(esc).join(','), ...rows.map((r) => r.map(esc).join(','))].join('\r\n') + '\r\n';
}

// ---------- layar koneksi ----------
function pickEngine(engine) {
  state.engine = engine;
  const form = $('connect-form');
  for (const b of document.querySelectorAll('#engine-pick .chip')) {
    const on = b.dataset.engine === engine;
    b.classList.toggle('active', on);
    if (on) form.port.value = b.dataset.port;
  }
  if (engine === 'postgresql' && form.user.value === 'root') form.user.value = 'postgres';
  if (engine === 'mariadb' && form.user.value === 'postgres') form.user.value = 'root';
}

function renderSaved() {
  const list = store('adm_saved', []);
  const box = $('saved-list');
  box.replaceChildren();
  $('saved-box').hidden = !list.length;
  list.forEach((c, i) => {
    const label = `${c.user}@${c.host}:${c.port}${c.database ? '/' + c.database : ''}`;
    box.append(h('div', { class: 'item', style: 'padding:0 8px 0 0;cursor:default' },
      h('button', {
        class: 'item', style: 'border:0;flex:1;min-width:0', type: 'button',
        onclick: () => {
          const f = $('connect-form');
          pickEngine(c.engine);
          f.host.value = c.host; f.port.value = c.port; f.user.value = c.user; f.database.value = c.database || '';
          f.password.focus();
        },
      }, h('span', { class: 'name', text: label }), h('span', { class: 'side', text: c.engine })),
      h('button', {
        class: 'btn btn-small', type: 'button', 'aria-label': tr('Hapus koneksi', 'Remove connection'), text: '✕',
        onclick: () => { list.splice(i, 1); save('adm_saved', list); renderSaved(); },
      }),
    ));
  });
}

async function connect(e) {
  e.preventDefault();
  const f = e.target;
  const btn = f.querySelector('button[type=submit]');
  const payload = {
    engine: state.engine,
    host: f.host.value.trim(),
    port: Number(f.port.value),
    user: f.user.value.trim(),
    password: f.password.value,
    database: f.database.value.trim(),
  };
  if (!payload.user) return showError('connect-error', tr('User wajib diisi', 'User is required'));
  if (!payload.port) return showError('connect-error', tr('Port harus berupa angka', 'Port must be a number'));
  showError('connect-error', '');
  btn.disabled = true;
  btn.textContent = tr('Menghubungkan…', 'Connecting…');
  try {
    const out = await api('POST', '/api/connect', payload);
    saveSession(out);
    if (f.remember.checked) {
      const { password, ...rest } = payload;
      const list = store('adm_saved', []).filter((c) =>
        !(c.engine === rest.engine && c.host === rest.host && c.port === rest.port && c.user === rest.user && c.database === rest.database));
      list.unshift(rest);
      save('adm_saved', list.slice(0, 8));
    }
    f.password.value = '';
    await enterMain();
  } catch (err) {
    showError('connect-error', err.message);
  } finally {
    btn.disabled = false;
    btn.textContent = tr('Hubungkan', 'Connect');
  }
}

function logout(silent) {
  if (!silent && state.token) api('POST', '/api/disconnect').catch(() => {});
  state.token = '';
  state.info = null;
  state.table = null;
  sessionStorage.removeItem('adm_token');
  sessionStorage.removeItem('adm_info');
  $('main-view').hidden = true;
  $('connect-view').hidden = false;
  $('sql-results').replaceChildren();
  switchTab('data');
  renderSaved();
}

// ---------- layar utama ----------
async function enterMain() {
  const i = state.info;
  state.engine = i.engine;
  $('connect-view').hidden = true;
  $('main-view').hidden = false;
  $('status-tag').textContent = i.engine === 'mariadb' ? 'MariaDB' : 'PostgreSQL';
  const where = String(i.host).startsWith('/') ? 'localhost (HostBox)' : `${i.host}:${i.port}`;
  $('server-info').textContent = `${i.user}@${where} · ${i.version}`;
  await loadDatabases(i.database);
  renderHistory();
}

async function loadDatabases(prefer) {
  const sel = $('db-select');
  try {
    const { databases } = await api('GET', '/api/databases');
    sel.replaceChildren(...databases.map((d) => h('option', { value: d, text: d })));
    const want = prefer || state.db || sessionStorage.getItem('adm_db');
    const userDb = databases.find((d) => !['information_schema', 'mysql', 'performance_schema', 'sys', 'postgres'].includes(d));
    sel.value = databases.includes(want) ? want : (userDb || databases[0] || '');
    await selectDb(sel.value);
  } catch (err) {
    toast(err.message);
  }
}

async function selectDb(db) {
  state.db = db;
  state.table = null;
  sessionStorage.setItem('adm_db', db);
  // Query contoh dan hasil dari database lama tidak berlaku lagi. Ketikan pengguna tetap dibiarkan.
  const sql = $('sql-input');
  if (state.autoSql && sql.value === state.autoSql) sql.value = '';
  state.autoSql = '';
  $('sql-results').replaceChildren();
  showError('sql-error', '');
  renderTableArea();
  if (!db) return;
  try {
    const { tables } = await api('GET', '/api/tables?' + qs({ db }));
    state.tables = tables;
    renderTables();
  } catch (err) {
    toast(err.message);
  }
}

function tableLabel(t) {
  return state.engine === 'postgresql' && t.schema !== 'public' ? `${t.schema}.${t.name}` : t.name;
}

function renderTables() {
  const filter = $('table-filter').value.trim().toLowerCase();
  const list = state.tables.filter((t) => tableLabel(t).toLowerCase().includes(filter));
  $('tables-label').textContent = tr(`Tabel (${state.tables.length})`, `Tables (${state.tables.length})`);
  const box = $('table-list');
  box.replaceChildren(...list.map((t) => {
    const active = state.table && state.table.name === t.name && state.table.schema === t.schema;
    const side = t.type === 'BASE TABLE' ? tr(`~${t.rows ?? 0} baris`, `~${t.rows ?? 0} rows`) : t.type.toLowerCase();
    return h('button', { class: 'item' + (active ? ' active' : ''), type: 'button', onclick: () => selectTable(t) },
      h('span', { class: 'name', text: tableLabel(t) }), h('span', { class: 'side', text: side }));
  }));
  if (!state.tables.length) box.append(h('div', { class: 'item', text: tr('Belum ada tabel di database ini.', 'No tables in this database yet.') }));
}

async function selectTable(t) {
  state.table = t;
  state.page = 1;
  state.order = '';
  state.dir = 'asc';
  renderTables();
  const sql = $('sql-input');
  if (!sql.value.trim() || sql.value === state.autoSql) {
    state.autoSql = `SELECT * FROM ${quoteIdent(tableLabel(t))} LIMIT 20;`;
    sql.value = state.autoSql;
  }
  await Promise.all([loadRows(), loadStructure()]);
}

function quoteIdent(name) {
  if (/^[A-Za-z_][\w.]*$/.test(name)) return name;
  return state.engine === 'mariadb' ? '`' + name.replace(/`/g, '``') + '`' : '"' + name.replace(/"/g, '""') + '"';
}

function tableParams() {
  return { db: state.db, schema: state.table.schema, table: state.table.name };
}

function renderTableArea() {
  const has = !!state.table;
  $('data-empty').hidden = has;
  $('data-box').hidden = !has;
  $('structure-empty').hidden = has;
  if (!has) $('structure-table').replaceChildren();
}

// ---------- tab data ----------
async function loadRows() {
  if (!state.table) return;
  try {
    const out = await api('GET', '/api/rows?' + qs({ ...tableParams(), page: state.page, limit: state.limit, order: state.order, dir: state.dir }));
    state.columns = out.columns;
    state.rows = out.rows;
    state.names = out.names;
    renderTableArea();
    renderRows(out.total);
  } catch (err) {
    toast(err.message);
  }
}

function pkCols() { return state.columns.filter((c) => c.pk).map((c) => c.name); }

function renderRows(total) {
  const t = state.table;
  $('data-title').textContent = tableLabel(t);
  const editable = pkCols().length > 0 && t.type === 'BASE TABLE';
  $('pk-hint').hidden = editable || t.type !== 'BASE TABLE';
  $('insert-btn').hidden = t.type !== 'BASE TABLE';

  const pks = new Set(pkCols());
  const head = h('tr', {}, state.names.map((n) => {
    const arrow = state.order === n ? (state.dir === 'asc' ? ' ▲' : ' ▼') : '';
    return h('th', {
      onclick: () => {
        state.dir = state.order === n && state.dir === 'asc' ? 'desc' : 'asc';
        state.order = n;
        state.page = 1;
        loadRows();
      },
    }, pks.has(n) ? h('span', { class: 'pk', text: '🔑 ' }) : null, n + arrow);
  }));
  const body = state.rows.map((r, idx) => h('tr', {
    class: editable ? 'clickable' : '',
    onclick: editable ? () => openRow(idx) : null,
  }, r.map((v) => v === null ? h('td', { class: 'null', text: 'NULL' }) : h('td', { text: String(v), title: String(v) }))));

  const table = $('data-table');
  table.replaceChildren(h('thead', {}, head), h('tbody', {}, body));
  if (!state.rows.length) table.append(h('tbody', {}, h('tr', {}, h('td', { colspan: state.names.length || 1, class: 'null', text: tr('Tabel kosong', 'Table is empty') }))));

  const pages = Math.max(1, Math.ceil(total / state.limit));
  $('page-info').textContent = tr(`Hal ${state.page}/${pages} · ${total} baris`, `Page ${state.page}/${pages} · ${total} rows`);
  $('prev-btn').disabled = state.page <= 1;
  $('next-btn').disabled = state.page >= pages;
}

async function exportTable(format) {
  try {
    const res = await api('POST', '/api/export', { ...tableParams(), format }, true);
    download(`${state.table.name}.${format}`, await res.text(), format === 'csv' ? 'text/csv' : 'application/sql');
    toast(tr(`Ekspor ${format.toUpperCase()} selesai`, `Export ${format.toUpperCase()} done`));
  } catch (err) {
    toast(err.message);
  }
}

// ---------- dialog edit / tambah baris ----------
function openRow(idx) {
  state.editRow = idx == null ? null : state.rows[idx];
  const isNew = state.editRow == null;
  $('modal-title').textContent = isNew ? tr('Tambah baris', 'Add row') : tr('Edit baris', 'Edit row');
  $('row-delete').hidden = isNew;
  showError('modal-error', '');

  const form = $('row-form');
  form.replaceChildren(...state.columns.map((col) => {
    const i = state.names.indexOf(col.name);
    const val = isNew ? null : state.editRow[i];
    const isNull = !isNew && val === null;
    const long = /json|blob|bytea|xml/i.test(col.type) || (state.engine === 'mariadb' && /text/i.test(col.type));
    const input = h(long ? 'textarea' : 'input', { name: col.name, rows: long ? 3 : null, autocapitalize: 'off' });
    input.value = val === null ? '' : String(val);
    if (isNew) input.placeholder = col.default != null ? `default: ${col.default}` : (col.extra ? col.extra : tr('kosongkan = default', 'empty = default'));
    input.disabled = isNull;
    const nullBox = h('input', { type: 'checkbox', 'data-null': col.name });
    nullBox.checked = isNull;
    nullBox.addEventListener('change', () => { input.disabled = nullBox.checked; });
    return h('div', { class: 'field-row' },
      h('div', { class: 'field-head' },
        h('span', {}, col.pk ? '🔑 ' : '', col.name, ' ', h('span', { class: 'type', text: col.type })),
        col.nullable ? h('label', { class: 'null-toggle' }, nullBox, 'NULL') : null),
      input);
  }));
  $('modal').hidden = false;
}

function closeRow() { $('modal').hidden = true; }

function readForm() {
  const form = $('row-form');
  const out = {};
  for (const col of state.columns) {
    const input = form.elements[col.name];
    const nullBox = form.querySelector(`[data-null="${CSS.escape(col.name)}"]`);
    if (nullBox && nullBox.checked) out[col.name] = null;
    else out[col.name] = input.value;
  }
  return out;
}

function pkOf(row) {
  const pk = {};
  for (const n of pkCols()) pk[n] = row[state.names.indexOf(n)];
  return pk;
}

async function saveRow() {
  const values = readForm();
  const btn = $('row-save');
  btn.disabled = true;
  try {
    if (state.editRow == null) {
      // Kolom kosong (bukan NULL) dilewati supaya database memakai nilai default.
      for (const k of Object.keys(values)) if (values[k] === '') delete values[k];
      await api('POST', '/api/row/insert', { ...tableParams(), values });
      toast(tr('Baris ditambahkan', 'Row added'));
    } else {
      const changes = {};
      for (const [k, v] of Object.entries(values)) {
        const old = state.editRow[state.names.indexOf(k)];
        const oldStr = old === null ? null : String(old);
        if (v !== oldStr) changes[k] = v;
      }
      if (!Object.keys(changes).length) { closeRow(); return; }
      const out = await api('POST', '/api/row/update', { ...tableParams(), pk: pkOf(state.editRow), changes });
      toast(out.affected ? tr('Perubahan disimpan', 'Changes saved') : tr('Tidak ada baris yang berubah', 'No rows changed'));
    }
    closeRow();
    await loadRows();
  } catch (err) {
    showError('modal-error', err.message);
  } finally {
    btn.disabled = false;
  }
}

async function deleteRow() {
  if (!confirm(tr('Hapus baris ini? Tindakan ini tidak bisa dibatalkan.', 'Delete this row? This cannot be undone.'))) return;
  try {
    await api('POST', '/api/row/delete', { ...tableParams(), pk: pkOf(state.editRow) });
    toast(tr('Baris dihapus', 'Row deleted'));
    closeRow();
    await loadRows();
  } catch (err) {
    showError('modal-error', err.message);
  }
}

// ---------- tab struktur ----------
async function loadStructure() {
  if (!state.table) return;
  try {
    const { columns } = await api('GET', '/api/structure?' + qs(tableParams()));
    const head = h('tr', {}, (LANG === 'en' ? ['Column', 'Type', 'Null', 'Default', 'Extra'] : ['Kolom', 'Tipe', 'Null', 'Default', 'Extra']).map((x) => h('th', { text: x })));
    const rows = columns.map((c) => h('tr', {},
      h('td', {}, c.pk ? '🔑 ' : '', c.name),
      h('td', { text: c.type }),
      h('td', { text: c.nullable ? tr('ya', 'yes') : tr('tidak', 'no') }),
      c.default == null ? h('td', { class: 'null', text: 'NULL' }) : h('td', { text: String(c.default) }),
      h('td', { text: c.extra || '' })));
    $('structure-table').replaceChildren(h('thead', {}, head), h('tbody', {}, rows));
  } catch (err) {
    toast(err.message);
  }
}

// ---------- tab SQL ----------
async function runSQL(sqlText) {
  const sql = (sqlText ?? $('sql-input').value).trim();
  if (!sql) return showError('sql-error', tr('Tulis query dulu', 'Write a query first'));
  showError('sql-error', '');
  const btn = $('run-btn');
  btn.disabled = true;
  btn.textContent = tr('Menjalankan…', 'Running…');
  const box = $('sql-results');
  box.replaceChildren();
  try {
    const out = await api('POST', '/api/query', { db: state.db, sql });
    if (sqlText == null) addHistory(sql);
    out.results.forEach((r, i) => box.append(renderResult(r, i, out.ms)));
    if (/\b(create|drop|alter|rename)\b/i.test(sql)) await selectDb(state.db);
    else if (state.table && /\b(insert|update|delete|truncate|replace)\b/i.test(sql)) await loadRows();
  } catch (err) {
    showError('sql-error', err.message);
  } finally {
    btn.disabled = false;
    btn.textContent = tr('▶ Jalankan', '▶ Run');
  }
}

function renderResult(r, i, ms) {
  if (!r.columns.length) {
    return h('div', { class: 'result' }, h('p', { class: 'meta', text: tr(`#${i + 1} · OK · ${r.affected ?? 0} baris terpengaruh · ${ms} ms`, `#${i + 1} · OK · ${r.affected ?? 0} rows affected · ${ms} ms`) }));
  }
  const info = tr(`#${i + 1} · ${r.totalRows} baris · ${ms} ms`, `#${i + 1} · ${r.totalRows} rows · ${ms} ms`) + (r.truncated ? tr(' · ditampilkan 1000 pertama', ' · first 1000 shown') : '');
  const table = h('table', { class: 'grid' },
    h('thead', {}, h('tr', {}, r.columns.map((c) => h('th', { text: c })))),
    h('tbody', {}, r.rows.map((row) => h('tr', {}, row.map((v) =>
      v === null ? h('td', { class: 'null', text: 'NULL' }) : h('td', { text: String(v), title: String(v) }))))));
  return h('div', { class: 'result' },
    h('div', { class: 'row-between' },
      h('span', { class: 'meta', style: 'margin:0', text: info }),
      h('button', { class: 'btn btn-small', type: 'button', text: 'CSV', onclick: () => download(tr(`hasil-${i + 1}.csv`, `result-${i + 1}.csv`), toCSV(r.columns, r.rows), 'text/csv') })),
    h('div', { class: 'table-wrap' }, table));
}

function addHistory(sql) {
  const list = store('adm_history', []).filter((x) => x !== sql);
  list.unshift(sql);
  save('adm_history', list.slice(0, 20));
  renderHistory();
}

function renderHistory() {
  const list = store('adm_history', []);
  $('history-list').replaceChildren(...list.map((sql) => h('button', {
    class: 'item', type: 'button', onclick: () => { $('sql-input').value = sql; $('sql-input').focus(); },
  }, h('span', { class: 'name', text: sql.replace(/\s+/g, ' ') }))));
}

async function importFile(e) {
  const file = e.target.files[0];
  e.target.value = '';
  if (!file) return;
  if (file.size > 24 * 1024 * 1024) return showError('sql-error', tr('File terlalu besar (maks 24 MB)', 'File too large (max 24 MB)'));
  if (!confirm(tr(`Jalankan semua perintah di "${file.name}" pada database "${state.db}"?`, `Run all commands in "${file.name}" on database "${state.db}"?`))) return;
  const text = await file.text();
  await runSQL(text);
  toast(tr(`Import ${file.name} selesai`, `Import ${file.name} done`));
}

// ---------- event ----------
function switchTab(name) {
  for (const b of document.querySelectorAll('#tabs .tab')) b.classList.toggle('active', b.dataset.tab === name);
  for (const id of ['data', 'structure', 'sql']) $('tab-' + id).hidden = id !== name;
}

document.querySelectorAll('#engine-pick .chip').forEach((b) => b.addEventListener('click', () => pickEngine(b.dataset.engine)));
document.querySelectorAll('#tabs .tab').forEach((b) => b.addEventListener('click', () => switchTab(b.dataset.tab)));
$('connect-form').addEventListener('submit', connect);
$('logout-btn').addEventListener('click', () => logout(false));
$('db-select').addEventListener('change', (e) => selectDb(e.target.value));
$('refresh-btn').addEventListener('click', () => loadDatabases(state.db));
$('table-filter').addEventListener('input', renderTables);
$('prev-btn').addEventListener('click', () => { state.page--; loadRows(); });
$('next-btn').addEventListener('click', () => { state.page++; loadRows(); });
$('insert-btn').addEventListener('click', () => openRow(null));
$('export-csv').addEventListener('click', () => exportTable('csv'));
$('export-sql').addEventListener('click', () => exportTable('sql'));
$('modal-close').addEventListener('click', closeRow);
$('modal').addEventListener('click', (e) => { if (e.target.id === 'modal') closeRow(); });
$('row-save').addEventListener('click', saveRow);
$('row-delete').addEventListener('click', deleteRow);
$('run-btn').addEventListener('click', () => runSQL());
$('sql-input').addEventListener('keydown', (e) => { if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) runSQL(); });
$('sql-input').addEventListener('input', () => showError('sql-error', ''));
$('import-file').addEventListener('change', importFile);
$('clear-history').addEventListener('click', () => { save('adm_history', []); renderHistory(); });

// ---------- mulai ----------
function saveSession(out) {
  state.token = out.token;
  state.info = out;
  sessionStorage.setItem('adm_token', out.token);
  sessionStorage.setItem('adm_info', JSON.stringify(out));
}

/** Tautan dari HostBox: #engine=...&t=...&s=... (sekali pakai, berlaku 2 menit). */
async function autoLogin(hash) {
  // Hapus tiket dari alamat supaya tidak tersimpan di riwayat atau terbagikan.
  history.replaceState(null, '', location.pathname + location.search);
  pickEngine(hash.get('engine') === 'postgresql' ? 'postgresql' : 'mariadb');
  try {
    if (state.token) await api('POST', '/api/disconnect').catch(() => {});
    state.token = '';
    const out = await api('POST', '/api/auto', { engine: hash.get('engine'), t: Number(hash.get('t')), s: hash.get('s') });
    saveSession(out);
    state.db = '';
    sessionStorage.removeItem('adm_db');
    await enterMain();
  } catch (err) {
    logout(true);
    showError('connect-error', err.message);
  }
}

// Tab yang sudah terbuka hanya menerima perubahan #, tanpa memuat ulang halaman.
window.addEventListener('hashchange', () => {
  const next = new URLSearchParams(location.hash.slice(1));
  if (next.get('s')) autoLogin(next);
});

applyLang();
const hash = initialHash;
if (hash.get('s')) autoLogin(hash);
else if (state.token && state.info) enterMain().catch(() => logout(true));
else renderSaved();
