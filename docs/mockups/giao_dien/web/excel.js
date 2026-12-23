// Working prototype of the web page "Duyệt file Excel" (docs/WEB_SERVER_PLAN.md, mục 3). Made-up data, no library, no network.
'use strict';
const $ = id => document.getElementById(id), el = (t, c, x) => { const e = document.createElement(t); if (c) e.className = c; if (x != null) e.textContent = x; return e; };
const HH = 28, SECRET = /bearer\s+\S+|[\w.+-]+@[\w-]+\.[\w.]+|\beyJ[\w-]+|\b(?:\d{1,3}\.){3}\d{1,3}\b/i;
let nid = 1, book, cur = 0, undoS = [], redoS = [], sel = { r: 0, c: 0, r2: 0, c2: 0 }, vr = [], vc = [], tops = [0], zoom = 1, ed = null, lang = 'vi';

// ---------------------------------------------------------------- made-up data
const col = (id, vi, en, w, grp = 'ok', hide = false) => ({ id, vi, en, w, grp, hide });
const API = ['POST /api/v1/login|Đăng nhập', 'GET /api/v1/profile|Đăng nhập', 'PUT /api/v1/profile|', 'GET /api/v1/products|Tìm kiếm', 'GET /api/v1/products/{id}|Tìm kiếm', 'GET /api/v1/vouchers|', 'GET /api/v1/cart|Giỏ hàng', 'POST /api/v1/cart/items|Giỏ hàng', 'DELETE /api/v1/cart/items/{id}|Giỏ hàng', 'POST /api/v1/checkout|Thanh toán', 'GET /api/v1/shipping/fee|', 'GET /api/v1/orders|Đơn đã mua', 'GET /api/v1/orders/{id}|Đơn đã mua', 'POST /api/v1/orders/{id}/cancel|Đơn đã mua', 'GET /api/v1/payments/cards|Thanh toán', 'POST /api/v1/payments/cards|Thanh toán', 'GET /api/v1/users|Người dùng', 'GET /api/v1/users/{id}|Người dùng', 'PATCH /api/v1/users/{id}/role|Người dùng', 'GET /api/v1/admin/stats|Thống kê', 'GET /api/v1/admin/audit-log|Thống kê', 'POST /api/v1/export/report|', 'GET /api/v1/notifications|', 'POST /api/v1/coupons/apply|'];
const NOTE = { 9: 'Xóa thử bằng mục tự tạo', 13: 'Đã sửa, kiểm lại 22/12', 15: 'Môi trường test dùng thẻ giả', 18: 'Đổi id thấy hồ sơ người khác', 17: 'Hỏi thêm an@example.test' };
const VN = [['Đã gọi', 'ok'], ['Chưa gọi', 'gray'], ['Bị chặn 403', 'gray'], ['Cần xem', 'bad']];
const row = (c, t = {}, w = {}) => ({ id: nid++, c, o: { ...c }, t, w, add: false });
function apiRow(i, n) {
  const [mp, br] = API[i % API.length].split('|'), [m, p] = mp.split(' '), k = i + 1, a = br ? 0 : 1, b = [2, 7, 12].includes(k) ? 0 : k === 18 ? 3 : k === 20 ? 2 : 1;
  return row({ stt: k, m, p: n > 100 ? p.replace('/api/v1', '/api/v' + (1 + i % 9) + '/khu' + (i % 40)) : p, f: br || 'Chưa gặp', a: VN[a][0], b: VN[b][0], kl: k === 18 ? 'Cần xem: B đọc được dữ liệu người khác' : '', gc: NOTE[k] || '', nl: a ? '' : k % 3 ? 'An' : 'Bình', len: a ? '' : 180 + (i * 37) % 900 }, { a: VN[a][1], b: VN[b][1], ...(k === 18 ? { kl: 'bad' } : {}) });
}
function make(n = API.length) {
  nid = 1; cur = 0; undoS = []; redoS = []; sel = { r: 0, c: 0, r2: 0, c2: 0 };
  book = [{ name: 'Danh sách API', fz: 3, filter: {}, cols: [col('stt', 'STT', 'No.', 66), col('m', 'Method', 'Method', 94), col('p', 'Đường dẫn', 'Path', 250), col('f', 'Chức năng', 'Feature', 128), col('a', 'A. Quản lý', 'A. Manager', 112), col('b', 'B. Nhân viên', 'B. Staff', 124), col('kl', 'Kết luận', 'Conclusion', 262), col('len', 'Độ dài', 'Length', 74, 'wait', true), col('gc', 'Ghi chú', 'Note', 210, 'in', true), col('nl', 'Người làm', 'Done by', 92, 'in', true)], rows: Array.from({ length: n }, (_, i) => apiRow(i, n)) },
    { name: 'Hỏi đáp', fz: 1, filter: {}, cols: [col('stt', 'Câu', 'No.', 66), col('f', 'Chức năng', 'Feature', 128), col('q', 'Câu hỏi', 'Question', 330), col('mu', 'Mức', 'Level', 96), col('tl', 'Khách hàng trả lời', 'Your answer', 280), col('han', 'Trả lời trước', 'Due', 128), col('nl', 'Người hỏi', 'Asked by', 92, 'in', true)], rows: [
      row({ stt: 1, f: 'Người dùng', q: 'Nhân viên có được xem hồ sơ của người dùng khác không?', mu: 'Cao', tl: '', han: '30/12/2026', nl: 'An' }, { mu: 'bad' }, { q: 1 }), row({ stt: 2, f: 'Đơn đã mua', q: 'Đơn đã giao có được hủy không?', mu: 'Trung bình', tl: 'Không, chỉ hủy khi chưa giao.', han: '22/12/2026', nl: 'Bình' }, { mu: 'warn' }, { q: 1 }), row({ stt: 3, f: 'Giỏ hàng', q: 'Một mã giảm giá dùng được mấy lần cho một tài khoản?', mu: 'Trung bình', tl: '', han: '30/12/2026', nl: 'An' }, { mu: 'warn' }, { q: 1 })] },
    { name: 'Tiến độ', fz: 1, filter: {}, cols: [col('k', 'Tài khoản', 'Account', 140), col('x', 'Đã gọi', 'Called', 100), col('y', 'Chưa gọi', 'Not called', 108), col('z', 'Cần xem', 'To check', 104)], rows: [row({ k: 'A. Quản lý', x: 18, y: 6, z: 0 }), row({ k: 'B. Nhân viên', x: 4, y: 20, z: 1 })] }];
}
const S = () => book[cur], title = c => c[lang] || c.vi, letter = i => { let s = ''; for (i++; i; i = (i - 1) / 26 | 0) s = String.fromCharCode(65 + (i - 1) % 26) + s; return s; };

// ---------------------------------------------------------------- every change is one command that knows how to go back
function run(label, go, back) { go(); undoS.push({ label, go, back }); redoS = []; draw(true); }
function swap(from, to, k) { const c = from.pop(); if (!c) return; c[k](); to.push(c); draw(true); toast((k === 'back' ? 'Đã hoàn tác: ' : 'Đã làm lại: ') + c.label); }
const setProp = (label, list) => { const old = list.map(([o, k]) => [o, k, o[k], k in o]); run(label, () => list.forEach(([o, k, v]) => { if (v === undefined) delete o[k]; else o[k] = v; }), () => old.forEach(([o, k, v, had]) => { if (had) o[k] = v; else delete o[k]; })); };
const setList = (label, obj, key, next) => { const old = obj[key]; run(label, () => { obj[key] = next; }, () => { obj[key] = old; }); };
const box = () => ({ r1: Math.min(sel.r, sel.r2), r2: Math.max(sel.r, sel.r2), c1: Math.min(sel.c, sel.c2), c2: Math.max(sel.c, sel.c2) });
const selRows = () => { const b = box(); return vr.slice(b.r1, b.r2 + 1); }, selCols = () => { const b = box(); return vc.slice(b.c1, b.c2 + 1); };
function setCells(label, list) { const l = list.filter(([r, id, v]) => String(r.c[id] ?? '') !== String(v)); if (l.length) setProp(label, l.map(([r, id, v]) => [r.c, id, v !== '' && /^\d+$/.test(v) && String(+v) === String(v) ? +v : v])); }
function moveCols(cols, before) { const s = S(), rest = s.cols.filter(c => !cols.includes(c)), at = before ? rest.indexOf(before) : rest.length; if (before && cols.includes(before)) return; rest.splice(at, 0, ...cols); if (rest.some((c, i) => c !== s.cols[i])) { setList('chuyển cột', s, 'cols', rest); const f = vc.indexOf(cols[0]); sel = { r: 0, c: f, r2: vr.length - 1, c2: f + cols.length - 1 }; see(null, f); draw(); } }
function moveRows(rows, before) { const s = S(), rest = s.rows.filter(r => !rows.includes(r)), at = before ? rest.indexOf(before) : rest.length; if (before && rows.includes(before)) return; rest.splice(at, 0, ...rows); setList('chuyển hàng', s, 'rows', rest); const f = vr.indexOf(rows[0]); sel = { r: f, c: 0, r2: f + rows.length - 1, c2: vc.length - 1 }; see(f, null); draw(); }
function sort(dir) { const c = vc[sel.c]; if (!c) return; const v = r => r.c[c.id] ?? ''; setList('sắp xếp theo ' + title(c), S(), 'rows', [...S().rows].sort((x, y) => (v(x) === '') - (v(y) === '') || dir * String(v(x)).localeCompare(String(v(y)), 'vi', { numeric: true }))); }
function dropRows() { const d = selRows(); if (!d.length) return; const s = new Set(d); setList('bỏ ' + d.length + ' hàng', S(), 'rows', S().rows.filter(r => !s.has(r))); toast('Đã bỏ ' + d.length + ' hàng khỏi file. Dữ liệu gốc còn nguyên.', true); }
function insRow(after) { const r = row({}); r.add = true; const l = [...S().rows], at = vr[sel.r]; l.splice(at ? l.indexOf(at) + (after ? 1 : 0) : l.length, 0, r); setList('chèn hàng', S(), 'rows', l); pick(vr.indexOf(r), sel.c); }
function insCol(after) { const c = col('n' + nid++, 'Cột mới', 'New column', 130), l = [...S().cols], at = vc[sel.c]; l.splice(at ? l.indexOf(at) + (after ? 1 : 0) : l.length, 0, c); setList('chèn cột', S(), 'cols', l); pick(sel.r, vc.indexOf(c)); }
function showCol(c, on) { const go = () => setProp((on ? 'hiện cột ' : 'ẩn cột ') + title(c), [[c, 'hide', !on]]); if (on && c.grp === 'in' && $('who').value === 'kh') ask('Đưa cột nội bộ vào file khách?', `Cột "${title(c)}" chỉ dành cho nội bộ. Khách sẽ đọc được nội dung cột này.`, 'Đưa vào file', go); else go(); }
function tone(t) { const l = []; for (const r of selRows()) for (const c of selCols()) l.push([r.t, c.id, t || undefined]); setProp(t ? 'tô màu' : 'bỏ màu', l); }

// ---------------------------------------------------------------- drawing: only the rows on screen exist in the page
const secret = v => SECRET.test(String(v ?? ''));
function lines(r) { let n = 1; for (const c of vc) if (r.w[c.id]) n = Math.max(n, String(r.c[c.id] ?? '').split('\n').reduce((a, s) => a + Math.max(1, Math.ceil(s.length * 7.1 / (c.w - 14))), 0)); return n; }
function layout() {
  const s = S(), q = $('find').value.trim().toLocaleLowerCase('vi'), f = Object.entries(s.filter); vc = s.cols.filter(c => !c.hide);
  vr = s.rows.filter(r => f.every(([k, set]) => set.has(String(r.c[k] ?? ''))) && (!q || vc.some(c => String(r.c[c.id] ?? '').toLocaleLowerCase('vi').includes(q))));
  tops = new Array(vr.length + 1); tops[0] = 0; for (let i = 0; i < vr.length; i++) tops[i + 1] = tops[i] + (lines(vr[i]) - 1) * 19 + HH;
  sel.r = clamp(sel.r, vr.length); sel.r2 = clamp(sel.r2, vr.length); sel.c = clamp(sel.c, vc.length); sel.c2 = clamp(sel.c2, vc.length);
}
const clamp = (v, n) => Math.max(0, Math.min(n - 1, v));
let queued = false; function later() { if (!queued) { queued = true; requestAnimationFrame(() => { queued = false; paint(); }); } }
function draw(all) { if (all) layout(); paint(); if (all) { side(); tabs(); } info(); }
function paint() {
  const v = $('view'), b = box(), fz = Math.min(S().fz, vc.length), left = []; let x = 46; vc.forEach((c, i) => { left[i] = x; x += c.w; });
  const freeze = (e, i) => { if (i < fz) { e.classList.add('fz'); e.style.left = left[i] + 'px'; if (i === fz - 1) e.classList.add('lastfz'); } };
  const h = $('head'), hr = el('div', 'hr'), tr = el('div', 'hr'); hr.append(el('div', 'n l')); const one = el('div', 'n', '1'); one.style.height = '32px'; one.style.cursor = 'default'; tr.append(one);
  vc.forEach((c, i) => {
    const l = el('div', 'l' + (i >= b.c1 && i <= b.c2 ? ' s' : ''), letter(i)); l.style.width = c.w + 'px'; l.dataset.c = i; const g = el('i'); g.dataset.g = i; l.append(g); freeze(l, i); hr.append(l);
    const t = el('div', 't'); t.style.width = c.w + 'px'; t.dataset.h = i; t.append(el('span', '', title(c))); const fb = el('button', S().filter[c.id] ? 'on' : '', '▼'); fb.dataset.f = i; fb.setAttribute('aria-label', 'Lọc cột ' + title(c)); fb.tabIndex = -1; t.append(fb); freeze(t, i); tr.append(t);
  });
  h.replaceChildren(hr, tr);
  const y = v.scrollTop / zoom, vh = v.clientHeight / zoom; let i = 0, hi = vr.length; while (i < hi) { const m = i + hi >> 1; if (tops[m + 1] < y - 80) i = m + 1; else hi = m; }
  const out = document.createDocumentFragment();
  for (; i < vr.length && tops[i] < y + vh + 80; i++) {
    const r = vr[i], e = el('div', 'r'), hh = tops[i + 1] - tops[i]; e.style.top = tops[i] + 'px'; e.style.height = hh + 'px'; const n = el('div', 'n' + (i >= b.r1 && i <= b.r2 ? ' s' : ''), i + 2); n.dataset.n = i; e.append(n);
    vc.forEach((c, k) => {
      const val = r.c[c.id] ?? '', d = el('div', 'c' + (typeof val === 'number' ? ' num' : '') + (r.t[c.id] ? ' g-' + r.t[c.id] : '') + (r.w[c.id] ? ' wrap' : ''), val); d.style.width = c.w + 'px'; d.dataset.r = i; d.dataset.k = k; d.setAttribute('role', 'gridcell');
      if (!r.add && String(r.o[c.id] ?? '') !== String(val)) d.classList.add('e'); if (secret(val)) d.classList.add('k');
      if (i >= b.r1 && i <= b.r2 && k >= b.c1 && k <= b.c2) d.classList.add('s'); if (i === sel.r && k === sel.c) d.classList.add('a'); freeze(d, k); e.append(d);
    });
    out.append(e);
  }
  $('rows').style.height = tops[vr.length] + 60 + 'px'; $('rows').style.width = x + 40 + 'px'; $('rows').replaceChildren(out);
  if (!vr.length) { const m = el('div', 'mu', 'Không có hàng nào khớp bộ lọc. '); m.style.cssText = 'padding:26px 60px'; const a = el('button', 'link', 'Bỏ lọc'); a.onclick = () => { S().filter = {}; $('find').value = ''; draw(true); }; m.append(a); $('rows').append(m); }
}
function info() {
  const c = vc[sel.c], r = vr[sel.r]; $('undo').disabled = !undoS.length; $('redo').disabled = !redoS.length; $('undo').title = undoS.length ? 'Hoàn tác: ' + undoS.at(-1).label + ' (Ctrl+Z)' : ''; $('ref').textContent = c ? letter(sel.c) + (sel.r + 2) : '';
  if (document.activeElement !== $('val')) $('val').value = r && c ? r.c[c.id] ?? '' : ''; const o = $('orig'); o.replaceChildren();
  if (r && c && !r.add && String(r.o[c.id] ?? '') !== String(r.c[c.id] ?? '')) { o.append('Chữ gốc: ' + (r.o[c.id] || '(trống)')); const b = el('button', 'link', 'Về chữ gốc'); b.onclick = () => setProp('về chữ gốc', [[r.c, c.id, r.o[c.id]]]); o.append(b); } else o.append('Bấm đúp hoặc F2 để sửa');
  $('draft').textContent = undoS.length ? 'Nháp: ' + undoS.length + ' thay đổi' : 'Chưa thay đổi gì'; const q = box(), n = (q.r2 - q.r1 + 1) * (q.c2 - q.c1 + 1), s = $('stat'); if (s) { let sum = 0, k = 0; if (n > 1) for (const a of selRows()) for (const z of selCols()) if (typeof a.c[z.id] === 'number') { sum += a.c[z.id]; k++; } s.textContent = (n > 1 ? 'Đang chọn ' + n + ' ô' + (k > 1 ? ', tổng ' + sum.toLocaleString('vi') : '') + '. ' : '') + vr.length.toLocaleString('vi') + ' / ' + S().rows.length.toLocaleString('vi') + ' hàng'; }
}
function tabs() { const t = $('tabs'); t.replaceChildren(...book.map((s, i) => { const b = el('button', 'tb' + (i === cur ? ' on' : ''), s.name); b.onclick = () => { stopEdit(true); cur = i; sel = { r: 0, c: 0, r2: 0, c2: 0 }; $('find').value = ''; $('view').scrollTo(0, 0); draw(true); }; b.ondblclick = () => { askText('Đổi tên sheet (tối đa 31 ký tự)', s.name, v => setProp('đổi tên sheet', [[s, 'name', v.slice(0, 31).replace(/[\\/?*[\]:]/g, ' ')]])); }; return b; })); const st = el('div', 'st'); st.append(el('span', '')); st.firstChild.id = 'stat'; t.append(st); }
function problems() { const out = []; for (const s of book) for (const r of s.rows) for (const c of s.cols) if (!c.hide && secret(r.c[c.id])) out.push([s, r, c]); return out; }
function counts() { let e = 0, a = 0; for (const s of book) for (const r of s.rows) { if (r.add) { a++; continue; } for (const c of s.cols) if (!c.hide && String(r.o[c.id] ?? '') !== String(r.c[c.id] ?? '')) e++; } return { e, a, d: book.reduce((n, s) => n + (s.n0 - s.rows.filter(r => !r.add).length), 0) }; }
function side() {
  const s = S(), w = $('side'); w.replaceChildren(); const sec = t => { const x = el('section'); x.append(el('h2', '', t)); w.append(x); return x; };
  for (const [g, t] of [['ok', 'Cột có trong file'], ['wait', 'Cột mới, chờ bạn duyệt'], ['in', 'Cột chỉ nội bộ']]) { const l = s.cols.filter(c => c.grp === g); if (!l.length) continue; const x = sec(t); for (const c of l) { const d = el('div', 'ck'), i = el('input'), b = el('label', '', title(c)); i.type = 'checkbox'; i.id = 'k' + c.id; b.htmlFor = i.id; i.checked = !c.hide; i.onchange = () => { i.checked = !c.hide; showCol(c, c.hide); }; d.append(i, b); if (!c.hide) d.append(el('span', 'mu', letter(vc.indexOf(c)))); x.append(d); } }
  const x = sec('Kiểm tra trước khi xuất'), k = counts(), p = problems(), kv = (a, b) => { const d = el('div', 'kv'); d.append(el('span', 'mu', a), el('b', '', b)); x.append(d); };
  kv('Hàng, cột của sheet này', s.rows.length.toLocaleString('vi') + ', ' + vc.length); kv('Hàng đã bỏ', k.d); kv('Ô đã sửa', k.e); kv('Hàng đã thêm', k.a);
  if (p.length) { const d = el('div', 'warnb'); d.append(el('div', '', p.length + ' ô có email, token hoặc IP')); const a = el('button', 'link', 'Tới ô đầu tiên'), b = el('button', 'link', 'Che hết'); a.onclick = () => { const [q, r, c] = p[0]; cur = book.indexOf(q); q.filter = {}; $('find').value = ''; draw(true); pick(vr.indexOf(r), vc.indexOf(c)); }; b.onclick = () => setProp('che ' + p.length + ' ô', p.map(([, r, c]) => [r.c, c.id, String(r.c[c.id]).replace(new RegExp(SECRET, 'gi'), '***')])); d.append(a, b); x.append(d); } else x.append(el('div', 'okb', 'Không thấy token, email, IP nội bộ'));
  if (Object.keys(s.filter).length || $('find').value) x.append(el('p', 'mu', 'Đang lọc để xem. Hàng bị lọc vẫn có trong file, muốn bỏ thì chọn rồi bấm Bỏ hàng.'));
}

// ---------------------------------------------------------------- choosing and typing
function pick(r, c, r2 = r, c2 = c) { sel = { r: clamp(r, vr.length), c: clamp(c, vc.length), r2: clamp(r2, vr.length), c2: clamp(c2, vc.length) }; see(sel.r2, sel.c2); draw(); }
function see(r, c) { const v = $('view'), y1 = tops[r] * zoom, y2 = tops[r + 1] * zoom, h = 54 * zoom; if (r != null && y1 < v.scrollTop) v.scrollTop = y1; else if (r != null && y2 + h > v.scrollTop + v.clientHeight - 16) v.scrollTop = y2 + h - v.clientHeight + 16; if (c == null) return; const fz = Math.min(S().fz, vc.length); if (c < fz) return; let x = 46, f = 46; vc.forEach((q, i) => { if (i < c) x += q.w; if (i < fz) f += q.w; }); if (x * zoom < v.scrollLeft + f * zoom) v.scrollLeft = (x - f) * zoom; else if ((x + vc[c].w) * zoom > v.scrollLeft + v.clientWidth - 14) v.scrollLeft = (x + vc[c].w) * zoom - v.clientWidth + 14; }
function edit(first) { const r = vr[sel.r], c = vc[sel.c]; if (!r || !c) return; pick(sel.r, sel.c); const d = $('rows').querySelector(`[data-r="${sel.r}"][data-k="${sel.c}"]`); if (!d) return; const t = el('textarea'); t.id = 'ed'; t.value = first ?? r.c[c.id] ?? ''; const p = d.getBoundingClientRect(), v = $('view'), q = v.getBoundingClientRect(); t.style.left = (p.left - q.left + v.scrollLeft) / zoom + 'px'; t.style.top = (p.top - q.top + v.scrollTop) / zoom + 'px'; t.style.width = Math.max(c.w, 160) + 'px'; t.style.height = Math.max(d.offsetHeight + 2, String(t.value).length > 40 ? 68 : 30) + 'px'; v.append(t); ed = { t, r, c }; t.focus({ preventScroll: true }); if (first == null) t.select(); t.onkeydown = e => { e.stopPropagation(); if (e.key === 'Escape') { e.preventDefault(); stopEdit(false); } else if (e.key === 'Enter' && !e.altKey && !e.shiftKey) { e.preventDefault(); stopEdit(true); pick(sel.r + 1, sel.c); } else if (e.key === 'Tab') { e.preventDefault(); stopEdit(true); pick(sel.r, sel.c + (e.shiftKey ? -1 : 1)); } }; t.onblur = () => stopEdit(true); }
function stopEdit(keep) { if (!ed) return; const { t, r, c } = ed; ed = null; t.onblur = null; const v = t.value; t.remove(); if (keep) setCells('sửa ô', [[r, c.id, v]]); $('view').focus({ preventScroll: true }); }
function renameCol(i) { const c = vc[i]; askText('Tên cột trong file (' + (lang === 'vi' ? 'Tiếng Việt' : 'English') + ')', title(c), v => setProp('đổi tên cột', [[c, lang, v]])); }
$('view').addEventListener('keydown', e => {
  if (ed) return; const g = e.ctrlKey || e.metaKey, mv = { ArrowUp: [-1, 0], ArrowDown: [1, 0], ArrowLeft: [0, -1], ArrowRight: [0, 1], PageDown: [18, 0], PageUp: [-18, 0] }[e.key]; let ok = true;
  if (mv && g) { const R = e.key === 'ArrowUp' ? 0 : e.key === 'ArrowDown' ? vr.length - 1 : sel.r2, C = e.key === 'ArrowLeft' ? 0 : e.key === 'ArrowRight' ? vc.length - 1 : sel.c2; e.shiftKey ? pick(sel.r, sel.c, R, C) : pick(R, C); }
  else if (mv) e.shiftKey ? pick(sel.r, sel.c, clamp(sel.r2 + mv[0], vr.length), clamp(sel.c2 + mv[1], vc.length)) : pick(sel.r + mv[0], sel.c + mv[1]);
  else if (e.key === 'Tab') { const n = sel.c + (e.shiftKey ? -1 : 1); if (n < 0 || n >= vc.length) ok = false; else pick(sel.r, n); } else if (e.key === 'Enter') pick(sel.r + 1, sel.c); else if (e.key === 'F2') edit(); else if (e.key === 'Home') pick(g ? 0 : sel.r, 0); else if (e.key === 'End') pick(g ? vr.length - 1 : sel.r, vc.length - 1);
  else if (e.key === 'Delete' || e.key === 'Backspace') setCells('xóa nội dung ô', selRows().flatMap(r => selCols().map(c => [r, c.id, ''])));
  else if (g && e.key.toLowerCase() === 'z') e.shiftKey ? swap(redoS, undoS, 'go') : swap(undoS, redoS, 'back'); else if (g && e.key.toLowerCase() === 'y') swap(redoS, undoS, 'go'); else if (g && e.key.toLowerCase() === 'a') { sel = { r: 0, c: 0, r2: vr.length - 1, c2: vc.length - 1 }; draw(); } else if (g && e.key.toLowerCase() === 'f') { $('find').focus(); $('find').select(); } else if (g && e.key.toLowerCase() === 'b') tone('b');
  else if (!g && !e.altKey && e.key.length === 1) edit(e.key); else ok = false; if (ok) e.preventDefault();
});
const onGrid = () => document.activeElement === $('view') && !ed;
const tsv = () => selRows().map(r => selCols().map(c => { const v = String(r.c[c.id] ?? ''); return /[\t\n"]/.test(v) ? '"' + v.replace(/"/g, '""') + '"' : v; }).join('\t')).join('\n');
document.addEventListener('copy', e => { if (onGrid()) { e.clipboardData.setData('text/plain', tsv()); e.preventDefault(); toast('Đã chép, dán thẳng vào Excel được'); } });
document.addEventListener('cut', e => { if (onGrid()) { e.clipboardData.setData('text/plain', tsv()); e.preventDefault(); setCells('cắt ô', selRows().flatMap(r => selCols().map(c => [r, c.id, '']))); } });
document.addEventListener('paste', e => { if (onGrid()) { paste(e.clipboardData.getData('text/plain')); e.preventDefault(); } });
function parse(t) { const out = [[]]; let s = '', q = false; for (let i = 0; i < t.length; i++) { const c = t[i]; if (q) { if (c === '"' && t[i + 1] === '"') { s += '"'; i++; } else if (c === '"') q = false; else s += c; } else if (c === '"' && s === '') q = true; else if (c === '\t') { out.at(-1).push(s); s = ''; } else if (c === '\n') { out.at(-1).push(s); s = ''; out.push([]); } else if (c !== '\r') s += c; } if (s !== '' || out.at(-1).length) out.at(-1).push(s); else out.pop(); return out; }
function paste(t) { const d = parse(t), b = box(), l = []; if (!d.length) return; const one = d.length === 1 && d[0].length === 1; if (one) selRows().forEach(r => selCols().forEach(c => l.push([r, c.id, d[0][0]]))); else d.forEach((x, i) => x.forEach((v, k) => { const r = vr[b.r1 + i], c = vc[b.c1 + k]; if (r && c) l.push([r, c.id, v]); })); setCells('dán', l); if (!one) { pick(b.r1, b.c1, b.r1 + d.length - 1, b.c1 + d[0].length - 1); const lost = b.r1 + d.length - vr.length; if (lost > 0) toast('Thiếu ' + lost + ' hàng để dán hết. Chèn thêm hàng rồi dán lại.'); } }

// ---------------------------------------------------------------- mouse / touch: choose, move, resize
let drag = null; const over = e => { const h = document.elementFromPoint(e.clientX, e.clientY); return h && $('view').contains(h) ? h.closest('[data-r],[data-c],[data-h],[data-n]') : null; };
$('view').addEventListener('pointerdown', e => {
  if (e.target.id === 'ed') return; const d = e.target.dataset, x = e.target.closest('[data-c],[data-h],[data-n],[data-r]'); closePop(); if (ed) stopEdit(true); if (e.button || !x) return;
  if (d.g != null) { const c = vc[+d.g]; drag = { k: 'size', c, x: e.clientX, w: c.w }; } else if (d.f != null) return; else if (x.dataset.r != null) { const r = +x.dataset.r, k = +x.dataset.k; if (e.shiftKey) pick(sel.r, sel.c, r, k); else pick(r, k); drag = { k: 'sel' }; }
  else if (x.dataset.n != null) { const n = +x.dataset.n, b = box(), full = b.c1 === 0 && b.c2 === vc.length - 1; if (e.shiftKey) sel = { r: sel.r, c: 0, r2: n, c2: vc.length - 1 }; else if (!(full && n >= b.r1 && n <= b.r2)) sel = { r: n, c: 0, r2: n, c2: vc.length - 1 }; drag = { k: 'row', y: e.clientY }; draw(); }
  else { const i = +(x.dataset.c ?? x.dataset.h), b = box(), full = b.r1 === 0 && b.r2 === vr.length - 1; if (e.shiftKey) sel = { r: 0, c: sel.c, r2: vr.length - 1, c2: i }; else if (!(full && i >= b.c1 && i <= b.c2)) sel = { r: 0, c: i, r2: vr.length - 1, c2: i }; drag = { k: 'col', x: e.clientX }; draw(); }
  $('view').focus({ preventScroll: true }); if (x.dataset.r == null) e.preventDefault();
});
let last = null, rolling = false;
function roll() { // near an edge while dragging: keep scrolling, like Excel
  rolling = false; if (!drag || !last || drag.k === 'size') return; const v = $('view'), q = v.getBoundingClientRect(), y0 = v.scrollTop, x0 = v.scrollLeft;
  if (drag.k !== 'col') v.scrollTop += last.clientY > q.bottom - 26 ? 16 : last.clientY < q.top + 54 * zoom + 10 ? -16 : 0; if (drag.k !== 'row') v.scrollLeft += last.clientX > q.right - 26 ? 14 : last.clientX < q.left + 60 ? -14 : 0;
  if (v.scrollTop !== y0 || v.scrollLeft !== x0) { paint(); onMove(last); rolling = true; requestAnimationFrame(roll); }
}
addEventListener('pointermove', e => { if (!drag) return; last = { clientX: e.clientX, clientY: e.clientY }; onMove(last); if (!rolling && (drag.on || drag.k === 'sel')) { rolling = true; requestAnimationFrame(roll); } });
function onMove(e) {
  const v = $('view'), q = v.getBoundingClientRect(), m = $('drop'), h = over(e);
  if (drag.k === 'size') { drag.c.w = Math.max(40, Math.round(drag.w + (e.clientX - drag.x) / zoom)); layout(); later(); }
  else if (drag.k === 'sel' && h?.dataset.r != null) { sel.r2 = +h.dataset.r; sel.c2 = +h.dataset.k; later(); info(); }
  else if (drag.k === 'col' && (drag.on || Math.abs(e.clientX - drag.x) > 5)) { drag.on = true; const i = h?.dataset.c ?? h?.dataset.h ?? h?.dataset.k; if (i == null) return; const p = h.getBoundingClientRect(), a = e.clientX > p.left + p.width / 2; drag.to = +i + (a ? 1 : 0); Object.assign(m.style, { display: 'block', width: '3px', height: v.clientHeight / zoom + 'px', top: v.scrollTop / zoom + 'px', left: ((a ? p.right : p.left) - q.left + v.scrollLeft) / zoom - 2 + 'px' }); }
  else if (drag.k === 'row' && (drag.on || Math.abs(e.clientY - drag.y) > 5)) { drag.on = true; const i = h?.dataset.n ?? h?.dataset.r; if (i == null) return; const p = h.getBoundingClientRect(), a = e.clientY > p.top + p.height / 2; drag.to = +i + (a ? 1 : 0); Object.assign(m.style, { display: 'block', height: '3px', width: v.clientWidth / zoom + 'px', left: v.scrollLeft / zoom + 'px', top: ((a ? p.bottom : p.top) - q.top + v.scrollTop) / zoom - 2 + 'px' }); }
}
addEventListener('pointerup', () => { const d = drag; drag = last = null; $('drop').style.display = 'none'; if (!d) return; if (d.k === 'size' && d.c.w !== d.w) { const w = d.c.w; d.c.w = d.w; setProp('đổi độ rộng cột', [[d.c, 'w', w]]); } else if (d.on && d.to != null) d.k === 'col' ? moveCols(selCols(), vc[d.to]) : moveRows(selRows(), vr[d.to]); });
addEventListener('pointercancel', () => { drag = null; $('drop').style.display = 'none'; });
$('view').addEventListener('dblclick', e => { const x = e.target.closest('[data-r],[data-h]'); if (e.target.dataset.g != null) { const c = vc[+e.target.dataset.g], w = Math.min(520, Math.max(title(c).length * 8.4 + 34, ...S().rows.slice(0, 400).map(r => String(r.c[c.id] ?? '').length * 7.4 + 18))); setProp('vừa độ rộng cột', [[c, 'w', Math.round(w)]]); } else if (x?.dataset.r != null) edit(); else if (x) renameCol(+x.dataset.h); });
$('view').addEventListener('click', e => { if (e.target.dataset.f != null) filterPop(+e.target.dataset.f, e.target); });
$('view').addEventListener('scroll', later);

// ---------------------------------------------------------------- menus, filter, dialog, toast
let pop = null; function closePop() { pop?.remove(); pop = null; }
function open(x, y, kids) { closePop(); pop = el('div', 'pop'); pop.append(...kids); document.body.append(pop); pop.style.left = Math.min(x, innerWidth - pop.offsetWidth - 6) + 'px'; pop.style.top = Math.min(y, innerHeight - pop.offsetHeight - 6) + 'px'; }
const item = (t, f, k = '', c = '') => { const b = el('button', 'i ' + c); b.append(el('span', '', t), el('span', 'mu', k)); b.onclick = () => { closePop(); f(); $('view').focus({ preventScroll: true }); }; return b; };
$('view').addEventListener('contextmenu', e => {
  const x = e.target.closest('[data-r],[data-c],[data-h],[data-n]'); if (!x) return; e.preventDefault(); const b = box();
  if (x.dataset.r != null && !(+x.dataset.r >= b.r1 && +x.dataset.r <= b.r2 && +x.dataset.k >= b.c1 && +x.dataset.k <= b.c2)) pick(+x.dataset.r, +x.dataset.k);
  if (x.dataset.n != null && !(+x.dataset.n >= b.r1 && +x.dataset.n <= b.r2)) { sel = { r: +x.dataset.n, c: 0, r2: +x.dataset.n, c2: vc.length - 1 }; draw(); } const i = x.dataset.c ?? x.dataset.h; if (i != null) { sel = { r: 0, c: +i, r2: vr.length - 1, c2: +i }; draw(); }
  const n = selRows().length, m = selCols().length, C = [item('Chèn cột bên trái', () => insCol(false)), item('Chèn cột bên phải', () => insCol(true)), item(m > 1 ? 'Ẩn ' + m + ' cột' : 'Ẩn cột', hideCols), item('Đổi tên cột...', () => renameCol(sel.c)), el('hr'), item('Xếp A đến Z', () => sort(1)), item('Xếp Z đến A', () => sort(-1))], R = [item('Chèn hàng phía trên', () => insRow(false)), item('Chèn hàng phía dưới', () => insRow(true)), item(n > 1 ? 'Bỏ ' + n + ' hàng khỏi file' : 'Bỏ hàng khỏi file', dropRows, '', 'red')];
  open(e.clientX, e.clientY, i != null ? C : x.dataset.n != null ? R : [item('Sửa ô', () => edit(), 'F2'), item('Xóa nội dung', () => setCells('xóa nội dung ô', selRows().flatMap(r => selCols().map(c => [r, c.id, '']))), 'Delete'), item('Về chữ gốc', () => setProp('về chữ gốc', selRows().filter(r => !r.add).flatMap(r => selCols().map(c => [r.c, c.id, r.o[c.id]])))), el('hr'), ...R]);
});
function hideCols() { const l = selCols(); if (l.length >= vc.length) return toast('File phải còn ít nhất một cột'); setProp('ẩn ' + l.length + ' cột', l.map(c => [c, 'hide', true])); toast('Đã ẩn ' + l.length + ' cột. Tích lại ở khung bên phải để hiện.', true); }
function filterPop(i, at) {
  const c = vc[i], s = S(), all = [...new Set(s.rows.map(r => String(r.c[c.id] ?? '')))].sort((a, b) => a.localeCompare(b, 'vi', { numeric: true })), on = new Set(s.filter[c.id] || all), p = at.getBoundingClientRect(), list = el('div', 'pd'), q = el('input'); q.type = 'search'; q.placeholder = 'Tìm giá trị'; q.style.width = '100%'; list.style.maxHeight = '240px'; list.style.overflow = 'auto';
  const show = () => list.replaceChildren(...all.filter(v => v.toLocaleLowerCase('vi').includes(q.value.toLocaleLowerCase('vi'))).slice(0, 200).map((v, k) => { const d = el('div', 'ck'), b = el('input'), l = el('label', '', v || '(trống)'); b.type = 'checkbox'; b.id = 'fv' + k; l.htmlFor = b.id; b.checked = on.has(v); b.onchange = () => b.checked ? on.add(v) : on.delete(v); d.append(b, l); return d; })); q.oninput = show; show();
  const w = el('div', 'pd'); w.append(q); const f = el('div', 'pd'); f.style.cssText = 'display:flex;gap:6px'; const go = (t, fn, k) => { const b = el('button', k || '', t); b.onclick = fn; f.append(b); }; go('Lọc', () => { if (on.size === all.length) delete s.filter[c.id]; else s.filter[c.id] = new Set(on); closePop(); draw(true); }, 'main'); go('Bỏ chọn hết', () => { on.clear(); show(); }); go('Bỏ lọc', () => { delete s.filter[c.id]; closePop(); draw(true); }); open(p.left - 120, p.bottom + 4, [w, list, f]); q.focus();
}
addEventListener('pointerdown', e => { if (pop && !pop.contains(e.target)) closePop(); if (innerWidth <= 900 && !$('side').contains(e.target) && e.target !== $('sideBtn')) $('side').classList.remove('open'); });
addEventListener('keydown', e => { if (e.key === 'Escape') closePop(); });
function ask(t, body, yes, fn) { $('toast').style.display = 'none'; const d = $('dlg'); d.replaceChildren(el('h3', '', t)); const b = el('div', 'bd'); b.append(...[].concat(body).map(x => typeof x === 'string' ? el('div', '', x) : x)); const f = el('div', 'ft'), n = el('button', '', yes ? 'Hủy' : 'Đóng'); n.onclick = () => d.close(); f.append(n); if (yes) { const y = el('button', 'main', yes); y.onclick = () => { d.close(); fn(); }; f.append(y); } d.append(b, f); d.showModal(); n.focus(); }
function askText(t, val, fn) { const i = el('input'); i.type = 'text'; i.value = val; i.className = 'wide'; const go = () => { const v = i.value.trim(); if (v) fn(v); }; ask(t, [i], 'Đổi tên', go); i.setAttribute('aria-label', t); i.onkeydown = e => { if (e.key === 'Enter') { e.preventDefault(); $('dlg').close(); go(); } }; i.focus(); i.select(); }
let th; function toast(t, u) { const x = $('toast'); x.replaceChildren(el('span', '', t)); if (u) { const b = el('button', 'link', 'Hoàn tác'); b.onclick = () => swap(undoS, redoS, 'back'); x.append(b); } x.style.display = 'flex'; clearTimeout(th); th = setTimeout(() => { x.style.display = 'none'; }, 4200); }

// ---------------------------------------------------------------- buttons
const on = (id, f) => { $(id).onclick = () => { stopEdit(true); f(); $('view').focus({ preventScroll: true }); }; };
on('undo', () => swap(undoS, redoS, 'back')); on('redo', () => swap(redoS, undoS, 'go')); on('insR', () => insRow(true)); on('insC', () => insCol(true)); on('delR', dropRows); on('hideC', hideCols); on('asc', () => sort(1)); on('desc', () => sort(-1));
on('wrap', () => { const l = selRows().flatMap(r => selCols().map(c => [r.w, c.id])), y = l.every(([o, k]) => o[k]); setProp('xuống dòng', l.map(([o, k]) => [o, k, y ? undefined : 1])); }); on('freeze', () => { const n = box().c2 + 1; setProp('cố định cột', [[S(), 'fz', S().fz === n ? 0 : n]]); toast(S().fz ? 'Cố định tới cột ' + letter(S().fz - 1) : 'Đã bỏ cố định cột'); });
document.querySelectorAll('[data-t]').forEach(b => { b.onclick = () => { tone(b.dataset.t); $('view').focus({ preventScroll: true }); }; });
$('find').oninput = () => draw(true); $('find').onkeydown = e => { if (e.key === 'Enter') $('view').focus(); }; $('zoom').onchange = () => { zoom = +$('zoom').value; for (const x of ['head', 'rows', 'drop']) $(x).style.zoom = zoom; draw(); };
$('val').onkeydown = e => { if (e.key === 'Enter') { const r = vr[sel.r], c = vc[sel.c]; if (r && c) setCells('sửa ô', [[r, c.id, $('val').value]]); $('view').focus(); } else if (e.key === 'Escape') { $('view').focus(); info(); } }; $('val').onblur = () => info();
$('lang').onchange = () => { lang = $('lang').value; draw(true); }; $('who').onchange = () => { const l = $('who').value === 'kh' ? book.flatMap(s => s.cols.filter(c => c.grp === 'in' && !c.hide)) : []; if (l.length) { setProp('ẩn cột nội bộ', l.map(c => [c, 'hide', true])); toast('File gửi khách: đã ẩn ' + l.length + ' cột nội bộ', true); } }; $('sideBtn').onclick = () => $('side').classList.toggle('open');
on('export', () => { const p = problems(), k = counts(); if (p.length && $('who').value === 'kh') return ask('Chưa xuất được file gửi khách', `Còn ${p.length} ô có email, token hoặc IP. Che lại hoặc sửa ô rồi xuất.`, 'Che hết', () => setProp('che ' + p.length + ' ô', p.map(([, r, c]) => [r.c, c.id, String(r.c[c.id]).replace(new RegExp(SECRET, 'gi'), '***')]))); ask('Sẵn sàng xuất', [...book.map(s => s.name + ': ' + s.rows.length.toLocaleString('vi') + ' hàng, ' + s.cols.filter(c => !c.hide).length + ' cột'), `Đã bỏ ${k.d} hàng, sửa ${k.e} ô, thêm ${k.a} hàng.`, 'Đây là bản chạy thử nên chưa ghi file. Bản thật ghi vào thư mục báo cáo của dự án rồi hiện nút Mở file.']); });
function start(n) { make(n); book.forEach(s => { s.n0 = s.rows.length; }); $('find').value = ''; $('view').scrollTo(0, 0); draw(true); }
$('big').onclick = () => { start(3000); toast('3.000 hàng. Cuộn, lọc, sắp xếp thử xem có mượt không.'); }; $('reset').onclick = () => start();
addEventListener('resize', later); start(); $('view').focus({ preventScroll: true });
