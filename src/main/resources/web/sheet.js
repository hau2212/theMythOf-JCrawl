/* WCrawl: one file of the project as a table, before it is made. Plain JS, no library, no request to the outside.
 * Burp holds the truth: every step goes there at once and comes back as the rows that changed.
 * Every string goes on the page with textContent. */
'use strict';
(() => {
  const $ = (id) => document.getElementById(id);
  const ROW = 28, LINE = 19, MOST = 10, NUM = 50, LETTERS = 22, HEAD = 32, PART = 500, LONGEST = 32767, CELLS = 50000, INNER = 10, PICS = 6;      // INNER: padding and border of a cell
  const NONE = Object.freeze({ t: '' });

  // ---------------------------------------------------------------- small helpers
  function el(tag, a, ...kids) {
    const e = document.createElement(tag);
    for (const k of Object.keys(a || {})) {
      const v = a[k];
      if (v == null || v === false) continue;
      if (k === 'class') e.className = v;
      else if (k === 'text') e.textContent = String(v);
      else if (k === 'checked' || k === 'value' || k === 'disabled') e[k] = v;
      else if (k.startsWith('on')) e.addEventListener(k.slice(2), v);
      else e.setAttribute(k, v === true ? '' : String(v));
    }
    for (const c of kids.flat(3)) if (c != null && c !== false) e.append(c);
    return e;
  }
  const btn = (text, run, cls, more) => el('button', { class: cls || null, type: 'button', onclick: run, ...more }, text);
  const n0 = (v) => Number(v || 0).toLocaleString('vi-VN');
  const clamp = (v, n) => Math.max(0, Math.min(n - 1, v));
  const letter = (i) => (i < 26 ? '' : letter(Math.floor(i / 26) - 1)) + String.fromCharCode(65 + i % 26);
  const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);
  const key = (id) => { const i = id.indexOf('\u0001'); return i < 0 ? id : id.slice(0, i); };
  // signs no Excel file can have: Burp leaves them out too
  const fits = (s) => String(s).replace(/\r\n?/g, '\n').replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\ufffe\uffff]|\p{Cs}/gu, '').slice(0, LONGEST);
  let wake = null;
  const nap = (ms) => new Promise((ok) => { const h = setTimeout(ok, ms); wake = () => { clearTimeout(h); ok(); }; });
  const sleep = (ms) => new Promise((ok) => setTimeout(ok, ms));
  const low = (s) => s.toLocaleLowerCase('vi');
  const plain = (s) => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/đ/g, 'd');
  const ABC = new Intl.Collator('vi', { numeric: true });
  function icon(d, size) {
    const NS = 'http://www.w3.org/2000/svg', s = document.createElementNS(NS, 'svg'), p = document.createElementNS(NS, 'path');
    s.setAttribute('width', size); s.setAttribute('height', size); s.setAttribute('viewBox', '0 0 24 24'); s.setAttribute('aria-hidden', 'true');
    p.setAttribute('d', d); s.append(p);
    return s;
  }

  // ---------------------------------------------------------------- what is known
  let design = '', turn = 0, ver = 0, now = null, T = null;
  let over = new Map(), mine = null, nr = 0;          // rows and order as the user has just made them, until Burp answers with them
  let vc = [], vr = [], tops = [0], left = [NUM], num = new Map(), fz = 0, heads = true;
  let sel = { r: 0, c: 0, r2: 0, c2: 0, all: '' }, want = null, zoom = 1, ed = null, gen = 0;
  let wantPic = '';                                  // Burp opened the page for this picture: question/name
  let expired = false, lost = false, card = false, waiting = 0, saidNr = null, asOf = 0;      // asOf: the change of the draft the last step made
  const views = new Map();                            // what is filtered and looked for, by sheet
  const NOVIEW = () => ({ off: {}, find: '', show: '', top: 0, left: 0, sel: null });
  const tabKey = (t) => JSON.stringify(t);
  const view = () => { if (!T) return NOVIEW(); const k = tabKey(T.tab); if (!views.has(k)) views.set(k, NOVIEW()); return views.get(k); };
  const rowOf = (id) => { const o = over.get(id); return o ? o.row : T.rows.get(id); };
  const orderOf = () => (mine ? mine.order : T.order);
  const cellOf = (row, i) => { const v = row && row[i + 2]; return v == null ? NONE : typeof v === 'string' ? { t: v } : v; };
  const at = (r, c) => (vr[r] == null || !vc[c] ? NONE : cellOf(rowOf(vr[r]), c));
  const gone = (id) => (rowOf(id)[1] & 1) !== 0;
  const here = () => { const t = now && now.tab; return !!(T && t && T.tab[0] === t.sheet && T.tab[1] === t.nth && (T.tab[0] !== '' || T.tab[2] === t.name)); };
  const narrowed = () => { const v = view(); return !!(v.find || v.show || Object.keys(v.off).length); };

  // ---------------------------------------------------------------- Burp
  const fault = (m) => Object.assign(new Error(m), { net: true });      // on the way to Burp; anything else is a fault of this page
  async function ask(path, opt) {
    const r = await fetch('/api/' + path, { credentials: 'same-origin', cache: 'no-store', ...opt }).catch(() => { throw fault('Burp không trả lời'); });
    if (r.status === 401) { expired = true; throw fault('Phiên đã hết. Mở lại từ Burp.'); }
    const text = await r.text();
    let j = null;
    try { j = JSON.parse(text); } catch (e) { /* said below */ }
    if (!r.ok || !j) throw fault(j && j.error ? j.error : 'Burp trả lời lỗi ' + r.status);
    return j;
  }
  const get = (what, q) => ask(what + '?' + new URLSearchParams(q));
  const post = (b) => ask('sheet-do', { method: 'POST', headers: { 'Content-Type': 'application/json', 'X-WCrawl': '1' }, body: JSON.stringify(b) });

  function start() {
    let h = '';
    try { h = decodeURIComponent(location.hash.slice(1)); } catch (e) { /* not a name of ours */ }
    const [d, p] = h.split('&anh=');
    design = d; wantPic = p && p.includes('/') ? p : ''; turn++; ver = 0; now = null; T = null; vr = []; vc = []; mine = null; want = null; card = false; saidNr = null; asOf = 0; expired = false;
    over.clear(); views.clear(); stopEdit(false); closePop();
    draw(true);
    loop(turn);
  }

  async function loop(me) {
    let miss = 0;
    while (me === turn) {
      const t0 = performance.now();
      try {
        const a = await get('sheet', { id: design, ver, have: T ? T.seq : 0 });
        if (me !== turn) return;
        if (miss) { miss = 0; if (lost) { lost = false; strips(); } }
        if (a.no || a.wait) {
          now = null; T = null; vr = []; vc = [];
          cover(a.no ? 'no' : 'wait', a.no);
          await nap(a.no ? 2500 : 350);
          continue;
        }
        await take(a, me);
        if (me !== turn) return;
        if (now && now.closed) {
          if (now.over) { cover('over', now.over); return; }
          ver = 0;                                    // nobody asked for a while: it opens again by itself
        }
        if (document.hidden) await nap(1500);
        else if (!a.now && !a.table && performance.now() - t0 < 60) await nap(700);
      } catch (e) {
        if (me !== turn) return;
        if (expired) { cover('over', 'Phiên này đã hết. Trong Burp vào Dự án > Xuất file rồi bấm Mở trên web.'); return; }
        if (!e.net) console.error(e);
        if (++miss > 1 && !lost) { lost = true; strips(); }
        await nap(Math.min(4000, 300 * 2 ** miss));
      }
    }
  }

  async function take(a, me) {
    let t = a.table || null, rows = t ? t.rows : null;
    if (t && t.base == null) {
      rows = [...rows];
      while (rows.length < t.total) {
        const p = await get('sheet-rows', { id: design, seq: t.seq, from: rows.length });
        if (me !== turn) return;
        if (!p.seq || !p.rows.length) { ver = 0; return; }        // a newer one came meanwhile
        rows.push(...p.rows);
      }
    }
    if (a.now) {
      if (now && now.s !== a.now.s) { over.clear(); mine = null; asOf = 0; }
      const was = now && now.job.state;
      now = a.now;
      if (now.id && now.id !== design) { design = now.id; history.replaceState(null, '', '#' + encodeURIComponent(design)); }
      if (now.job.state === 'no' && card) { card = false; say('Chưa tạo được file', now.job.note); }
      if (now.job.state === 'run' || was === 'run' && now.job.state === 'done') card = true;
    }
    ver = a.ver;
    if (t) put(t, rows);
    draw(true);
    if (T && wantPic) { const p = wantPic, i = p.indexOf('/'); wantPic = ''; history.replaceState(null, '', '#' + encodeURIComponent(design)); pictureDraw(p.slice(0, i), p.slice(i + 1), focus); }
    if (now) {
      if (saidNr != null && saidNr !== now.say[0] && now.say[2]) toast(now.say[2], !now.say[1]);
      saidNr = now.say[0];
    }
  }

  function put(t, rows) {
    const was = T, stays = was && same(was.tab, t.tab);
    const hold = stays && sel.all !== 'a' && vr.length ? [vr[sel.r], vr[sel.r2], (vc[sel.c] || {}).id, (vc[sel.c2] || {}).id] : null;
    if (was && !stays) { keepView(); stopEdit(true); }
    if (t.base != null && was) {
      for (const r of rows) was.rows.set(r[0], r);
      if (t.order) {
        const m = new Map();
        for (const id of t.order) m.set(id, was.rows.get(id));
        was.rows = m; was.order = t.order;
      }
      T = { ...was, seq: t.seq, rev: t.rev, open: t.open, cols: t.cols, frozen: t.frozen };
    } else {
      T = { seq: t.seq, rev: t.rev, tab: t.tab, open: t.open, cols: t.cols, frozen: t.frozen, rows: new Map(rows.map((r) => [r[0], r])), order: rows.map((r) => r[0]) };
    }
    T.ci = new Map(T.cols.map((c, i) => [c.id, i]));
    if (!stays) { over.clear(); mine = null; }
    for (const [id, o] of over) if (o.rev <= T.rev || !T.rows.has(id) || o.row.length !== T.cols.length + 2) over.delete(id);
    if (mine && mine.rev <= T.rev) mine = null;
    if (mine) { const had = new Set(mine.order); mine.order = mine.order.filter((id) => T.rows.has(id)).concat(T.order.filter((id) => !had.has(id))); }
    layout();
    if (!stays) {
      const v = view();
      sel = v.sel || { r: 0, c: 0, r2: 0, c2: 0, all: '' };
      $('find').value = v.find; $('show').value = v.show;
      const y = v.top, x = v.left;
      size(); $('view').scrollTop = y; $('view').scrollLeft = x;
    } else if (hold && !sel.stay) {                    // the same cells, wherever they are now
      const r = vr.indexOf(hold[0]), r2 = hold[1] === hold[0] ? r : vr.indexOf(hold[1]), c = T.ci.get(hold[2]), c2 = T.ci.get(hold[3]);
      if (r >= 0 && r2 >= 0 && sel.all !== 'c') { sel.r = r; sel.r2 = r2; }
      if (c != null && c2 != null && sel.all !== 'r') { sel.c = c; sel.c2 = c2; }
    }
    sel.stay = false;
    tidy();
    goWant();
  }

  /** A cell to go to as soon as its row is there. */
  function goWant() {
    if (!want || !here()) return;
    const w = want, id = w.row == null ? vr[sel.r] : T.order.find((x) => x === w.row || key(x) === w.row), c = w.col == null ? sel.c : T.cols.findIndex((x) => x.id === w.col);
    if (w.row != null && id == null) {
      if (w.rev != null && T.rev < w.rev) return;       // not in this one yet
      if (w.tabs && w.tabs.length) { act('tab', w.tabs.shift(), true); return; }
      want = null;
      if (w.no) toast(w.no, true);
      return;
    }
    if (w.col != null && c < 0 && w.rev != null && T.rev < w.rev) return;
    want = null;
    let r = vr.indexOf(id);
    if (r < 0) { unfilter(); r = vr.indexOf(id); }
    queueMicrotask(() => { if (w.all === 'c') { sel = { r: 0, r2: 0, c: Math.max(0, c), c2: Math.max(0, c), all: 'c' }; see(null, sel.c); draw(); } else pick(Math.max(0, r), Math.max(0, c)); });
  }

  // ---------------------------------------------------------------- steps: one after the other, in the order they were made
  let line = Promise.resolve();
  function act(what, body, quiet) {
    waiting++;
    if ($('toast').dataset.undo) hideToast();
    const b = { do: what, ...body };
    if (T && !['tab', 'undo', 'redo', 'export', 'open', 'again', 'reread', 'lang', 'save-as', 'sheet', 'reset', 'cover', 'allow'].includes(what)) b.in = T.tab;
    state();
    const p = line.then(() => send(b)).then((r) => {
      waiting--;
      if (r.rev > asOf) asOf = r.rev;
      state();
      if (!quiet && r.note && !r.ask && !r.net) toast(r.note, !r.ok);
      if (!quiet && r.net) toast('Chưa lưu được vào Burp: ' + r.note, true);
      return r;
    });
    line = p.catch(() => {});
    return p;
  }
  async function send(b) {
    for (let i = 0; ; i++) {
      let r;
      try { r = await post({ id: design, ...b }); } catch (e) { return { ok: false, net: true, note: e.message }; }
      if (!r.wait || i > 24) return r;
      await sleep(200);
    }
  }
  /** Burp said no, or did not answer: the page shows again what Burp has. */
  function afresh() { if (T) T.seq = 0; ver = 0; }

  /** Shows a change at once. {@code list}: row, column index, what to do with a copy of the cell. */
  function atOnce(list, flags) {
    const n = ++nr, work = new Map();
    const row = (id) => { let r = work.get(id); if (!r) { r = [...rowOf(id)]; work.set(id, r); } return r; };
    for (const [id, c, fn] of list || []) { const r = row(id), x = { ...cellOf(r, c) }; fn(x, r); r[c + 2] = x; }
    for (const [id, fn] of flags || []) { const r = row(id); r[1] = fn(r[1]); }
    for (const [id, r] of work) over.set(id, { row: r, rev: Infinity, n });
    layout(); draw();
    return (r) => {
      for (const id of work.keys()) {
        const o = over.get(id);
        if (!o || o.n !== n) continue;
        if (r.ok && T && T.rev < r.rev) o.rev = r.rev; else over.delete(id);
      }
      if (!r.ok) afresh();
      layout(); draw();
    };
  }
  function orderAtOnce(order) {
    const n = ++nr;
    mine = { order, rev: Infinity, n };
    layout(); draw();
    return (r) => {
      if (mine && mine.n === n) { if (r.ok && T && T.rev < r.rev) mine.rev = r.rev; else mine = null; }
      if (!r.ok) afresh();
      layout(); draw();
    };
  }

  /** Why nothing can be changed at the moment, '' = it can. */
  function shut() {
    if (!T || !now) return 'Đang đọc dự án trong Burp';
    if (now.sealed || now.closed) return 'File đã tạo rồi. Bấm Làm file khác để làm tiếp.';
    if (now.job.state === 'run') return 'Đang tạo file, đợi một lát';
    if (!here()) return 'Đang mở sheet, đợi một lát';
    if (!T.open) return 'Trang này JCrawl tự dựng từ số liệu của dự án nên chỉ xem ở đây.';
    return '';
  }
  function may() { const no = shut(); if (no) toast(no, true); return !no; }
  function whyNot(id, c) {
    if (id == null || !vc[c]) return 'Sheet này chưa có dòng nào';
    if (rowOf(id)[1] & 4) return 'Dòng này JCrawl tự tính nên không sửa ở đây được';
    if (gone(id)) return 'Dòng này đã bỏ khỏi file. Đưa lại rồi mới sửa được.';
    if (!vc[c].can) return 'Cột ' + (vc[c].name || letter(c)) + ' JCrawl tự ghi nên không gõ vào được';
    return '';
  }

  /** {@code list}: row, column index, words, what stood there when the user began; {@code more}: the same for rows that are not there yet, by number. */
  async function setCells(list, more, sure) {
    if (!may()) return;
    let locked = 0, first = '';
    const l = [], add = more && more.length ? Math.max(...more.map((m) => m[0])) + 1 : 0;
    for (const [id, c, v, was] of list) {
      const no = whyNot(id, c), t = fits(v);
      if (no) { locked++; first = first || no; continue; }
      if (cellOf(rowOf(id), c).t !== t || sure) l.push([id, c, t, was == null ? cellOf(rowOf(id), c).t : was]);
    }
    if (l.length + (more || []).length > CELLS) { toast('Nhiều quá, mỗi lần làm được ' + n0(CELLS) + ' ô', true); return; }
    if (!l.length && !add) { if (locked) toast(first, true); return; }
    const cells = l.map(([id, c, t, was]) => (sure ? [id, vc[c].id, t] : [id, vc[c].id, t, was]));
    for (const [n, c, v] of more || []) cells.push(['+' + n, vc[c].id, fits(v)]);
    const cols = vc, done = atOnce(l.map(([id, c, t]) => [id, c, (x, r) => { if (!(r[1] & 2) && x.e == null) x.e = x.t; x.t = t; if (x.e === t) delete x.e; }]));
    const r = await act('cells', { cells, add }, true);
    done(r);
    if (!r.ok) {
      dialog(r.net ? 'Chưa lưu được vào Burp' : 'Chưa sửa được', [el('div', { text: r.note }), el('div', { class: 'mu', text: 'Chữ bạn vừa gõ vẫn còn ở đây, bấm Thử lại để ghi.' })], [['Thử lại', () => setCells(list, more, sure)]], 'Bỏ');
      return;
    }
    if (r.added && r.added.length) want = { row: r.added[0], rev: r.rev };
    const says = [];
    if (add) says.push('thêm ' + n0(add) + ' dòng mới');
    if (locked + (r.left || 0)) says.push(n0(locked + (r.left || 0)) + ' ô JCrawl tự ghi hoặc đã bỏ nên giữ nguyên');
    if (r.cut) says.push(n0(r.cut) + ' ô dài quá ' + n0(LONGEST) + ' chữ nên bị cắt');
    if (says.length) toast('Đã ghi ' + n0(r.done) + ' ô, ' + says.join(', '), false, true);
    if (r.kept && r.kept.length) {
      const k = r.kept, name = (id) => (cols.find((c) => c.id === id) || { name: '' }).name;
      dialog(n0(k.length) + ' ô vừa được sửa trong Burp', [...k.slice(0, 5).map((x) => el('div', { text: name(x[1]) + ': trong Burp là "' + brief(x[2]) + '", bạn gõ "' + brief(x[3]) + '"' })), k.length > 5 ? el('div', { class: 'mu', text: 'và ' + n0(k.length - 5) + ' ô nữa' }) : null],
        [['Dùng chữ tôi gõ', () => { const i = T ? T.ci : new Map(); setCells(k.filter((x) => i.has(x[1]) && T.rows.has(x[0])).map((x) => [x[0], i.get(x[1]), x[3]]), null, true); }]], 'Giữ bản trong Burp');
    }
  }
  const brief = (s) => (s.length > 60 ? s.slice(0, 57) + '...' : s || '(trống)');

  // ---------------------------------------------------------------- what is chosen
  function box() {
    const all = sel.all;
    return { r1: all === 'c' || all === 'a' ? 0 : Math.min(sel.r, sel.r2), r2: all === 'c' || all === 'a' ? vr.length - 1 : Math.max(sel.r, sel.r2),
      c1: all === 'r' || all === 'a' ? 0 : Math.min(sel.c, sel.c2), c2: all === 'r' || all === 'a' ? vc.length - 1 : Math.max(sel.c, sel.c2) };
  }
  const selRows = () => { const b = box(); return vr.slice(b.r1, b.r2 + 1); };
  const selCols = () => { const b = box(); return vc.slice(b.c1, b.c2 + 1); };
  const area = () => ({ rows: selRows(), cols: selCols().map((c) => c.id) });
  function tidy() { sel.r = clamp(sel.r, vr.length); sel.r2 = clamp(sel.r2, vr.length); sel.c = clamp(sel.c, vc.length); sel.c2 = clamp(sel.c2, vc.length); }

  function clearCells() {
    if (!may()) return;
    const b = box(), l = [];
    let no = '';
    for (let r = b.r1; r <= b.r2; r++) for (let c = b.c1; c <= b.c2; c++) { const w = whyNot(vr[r], c); if (w) no = no || w; else if (at(r, c).t !== '') l.push([vr[r], c, (x, row) => { if (!(row[1] & 2) && x.e == null) x.e = x.t; x.t = ''; if (x.e === '') delete x.e; }]); }
    if (!l.length) { if (no) toast(no, true); return; }
    const done = atOnce(l);
    act('clear', area()).then(done);
  }
  function original() {
    if (!may()) return;
    const b = box(), l = [];
    for (let r = b.r1; r <= b.r2; r++) for (let c = b.c1; c <= b.c2; c++) if (at(r, c).e != null) l.push([vr[r], c, (x) => { x.t = x.e; delete x.e; }]);
    const done = atOnce(l);
    act('original', area()).then(done);
  }
  function look(change) {
    if (!may() || !vr.length) return;
    const b = box(), l = [];
    if ((b.r2 - b.r1 + 1) * (b.c2 - b.c1 + 1) > CELLS) { toast('Nhiều quá, mỗi lần làm được ' + n0(CELLS) + ' ô', true); return; }
    for (let r = b.r1; r <= b.r2; r++) if (!gone(vr[r])) for (let c = b.c1; c <= b.c2; c++) l.push([vr[r], c, (x) => { if ('tone' in change) x.k = change.tone; if ('bold' in change) x.b = change.bold ? 1 : 0; if ('wrap' in change) x.w = change.wrap ? 1 : 0; x.u = 1; }]);
    if (!l.length) { toast(whyNot(vr[sel.r], sel.c), true); return; }
    const done = atOnce(l);
    act('look', { ...area(), ...change }).then(done);
  }
  function every(what) {
    const b = box();
    let n = 0;
    for (let r = b.r1; r <= b.r2 && n < 4000; r++) for (let c = b.c1; c <= b.c2; c++, n++) if (!at(r, c)[what]) return false;
    return vr.length > 0;
  }
  function dropRows(out) {
    if (!may()) return;
    const l = selRows().filter((id) => !(rowOf(id)[1] & 4) && gone(id) !== out);
    if (!l.length) { toast(out ? 'Các dòng này đã bỏ rồi hoặc JCrawl tự tính nên không bỏ được' : 'Các dòng này vẫn đang có trong file'); return; }
    const done = atOnce(null, l.map((id) => [id, (f) => (out ? f | 1 : f & ~1)]));
    act('drop', { rows: l, out }).then((r) => { done(r); if (r.ok) toast(out ? 'Đã bỏ ' + n0(l.length) + ' dòng khỏi file. Dữ liệu dự án còn nguyên.' : 'Đã đưa lại ' + n0(l.length) + ' dòng', false, true); });
  }
  function insRow(after) {
    if (!may()) return;
    if (narrowed()) unfilter();
    const b = box(), n = sel.all === 'r' ? b.r2 - b.r1 + 1 : 1, id = vr.length ? vr[after ? b.r2 : b.r1] : '';
    act('add', { n, ...(id ? { [after ? 'after' : 'before']: id } : {}) }).then((r) => { if (r.ok) want = { row: r.added[0], rev: r.rev, col: null }; });
  }
  /** Into the end of the sheet when {@code to} is behind the last row. */
  function moveRows(ids, to) {
    if (!may()) return;
    const set = new Set(ids), all = orderOf();
    let before = vr[to];
    if (before == null && vr.length) before = all[all.indexOf(vr[vr.length - 1]) + 1];
    while (before != null && set.has(before)) before = all[all.indexOf(before) + 1];
    const rest = all.filter((id) => !set.has(id));
    rest.splice(before == null ? rest.length : rest.indexOf(before), 0, ...all.filter((id) => set.has(id)));
    if (same(rest, all)) return;
    const done = orderAtOnce(rest), f = vr.indexOf(ids[0]);
    sel = { r: f, r2: f + ids.length - 1, c: 0, c2: vc.length - 1, all: 'r' }; see(f, null); draw();
    act('move', { rows: ids, before: before == null ? '' : before }).then(done);
  }
  function sort(dir) {
    const c = sel.c;
    if (!may() || !vc[c]) return;
    const rows = orderOf().map((id) => [id, cellOf(rowOf(id), c)]);
    rows.sort((x, y) => { const a = x[1].t, b = y[1].t; return (a === '') - (b === '') || dir * ABC.compare(a, b); });
    const order = rows.map((x) => x[0]);
    if (same(order, orderOf())) { toast('Cột ' + (vc[c].name || letter(c)) + ' đã theo thứ tự này rồi'); return; }
    const done = orderAtOnce(order);
    sel.stay = true;
    act('order', { rows: order }).then((r) => { done(r); if (r.ok) toast('Đã xếp theo cột ' + (vc[c] ? vc[c].name : '') + '. File cũng ra theo thứ tự này.', false, true); });
  }

  // ---------------------------------------------------------------- columns
  const colInfo = (id) => ((now && now.cols) || []).find((c) => c.id === id) || {};
  const groups = (cols) => [...new Set(cols.map((c) => c.in))].filter(Boolean);
  async function showCols(ids, on, sure) {
    if (!now || now.sealed) return;
    const r = await act('col', { cs: ids, on, sure: !!sure });
    if (r.ask) dialog(r.note, [r.ask], [[r.yes, () => showCols(ids, on, true)]], 'Hủy');
    else if (r.ok && !on) toast(ids.length > 1 ? 'Đã ẩn ' + ids.length + ' cột. Tích lại ở khung bên phải để hiện.' : 'Đã ẩn cột ' + (colInfo(ids[0]).name || '') + '. Tích lại ở khung bên phải để hiện.', false, true);
  }
  const hideCols = () => { if (may()) showCols(groups(selCols()), false); };
  function moveCols(cols, to) {
    if (!may()) return;
    const cs = groups(cols), before = vc[to] ? vc[to].in : '';
    if (!cs.length || cs.includes(before) || to > 0 && vc[to - 1] && cs.includes(vc[to - 1].in) && same(vc.slice(to - cols.length, to), cols)) return;
    act('col-move', { cs, before });
  }
  function freeze() {
    if (!may() || !vc.length) return;
    const n = box().c2 + 1, off = T.frozen === n;
    act('freeze', { c: off ? '' : vc[n - 1].in }).then((r) => { if (r.ok) toast(off ? 'Đã bỏ cố định cột' : 'Cố định tới cột ' + letter(n - 1) + ', trong file cũng vậy', false, true); });
  }
  function setWidth(cols, w) {
    if (!may()) return;
    act('col-width', { cs: groups(cols), w }).then((r) => { if (!r.ok) afresh(); });
  }
  function fitCols(cols) {
    if (!may()) return;
    const inn = groups(cols), l = vc.map((c, i) => [c, i]).filter(([c]) => inn.includes(c.in));
    let w = 0;
    for (const [c, i] of l) {
      w = Math.max(w, wide(c.name, true) + 30);
      for (const id of vr.slice(0, 1000)) { const x = cellOf(rowOf(id), i); for (const s of x.t.split('\n', 20)) w = Math.max(w, wide(s.slice(0, 400), !!x.b) + INNER + 2); }
    }
    setWidth(cols, Math.max(4, Math.min(70, Math.ceil((w - 5) / 7))));
  }
  function columnBox(id, put) {
    if (!may()) return;
    const c = id == null ? null : colInfo(id), own = !c || c.added;
    const name = el('input', { type: 'text', value: c ? c.name : '', autocomplete: 'off' }), text = el('textarea', { rows: 2 }), open = el('input', { type: 'checkbox', checked: c ? !!c.open : true });
    text.value = c ? c.text || '' : '';
    const wrong = el('div', { class: 'wrong', role: 'alert' });
    const go = async () => {
      if (own && !name.value.trim()) { wrong.textContent = 'Đặt tên cho cột trước đã.'; name.focus(); return false; }
      const b = { name: name.value.trim(), ...(own ? { text: text.value.trim(), open: open.checked } : {}) };
      const r = await act(c ? 'col-text' : 'col-add', { ...b, ...(c ? { c: id } : put || {}) });
      if (r.ok && !c) want = { col: r.added[0], rev: r.rev, all: 'c' };
      return r.ok;
    };
    dialog(!c ? 'Thêm cột' : own ? 'Sửa cột' : 'Đổi tên cột ' + c.name, [
      el('label', { class: 'fld' }, 'Tên cột trong file (' + (now.lang === 'en' ? 'English' : 'Tiếng Việt') + ')', name),
      own ? el('label', { class: 'fld' }, 'Chữ có sẵn ở mọi dòng, để trống thì cột trống', text) : el('div', { class: 'mu', text: 'Để trống thì về tên có sẵn.' }),
      own && now.client ? el('label', { class: 'ck' }, open, 'Khách ghi vào cột này') : null,
      own ? el('div', { class: 'mu', text: 'Cột này chỉ có trong file xuất, không vào dữ liệu dự án.' }) : null, wrong], [[c ? 'Lưu tên cột' : 'Thêm cột', go]], 'Hủy');
    name.focus(); name.select();
  }
  function insCol(after) {
    if (!may()) return;
    const b = box();
    columnBox(null, !vc.length ? {} : after ? { c: vc[b.c2].in } : { before: vc[b.c1].in });
  }

  // ---------------------------------------------------------------- how wide words are, how high a row is
  const pen = document.createElement('canvas').getContext('2d'), signs = [new Map(), new Map()];
  const FONT = '14.6px Calibri, Carlito, "Be Vietnam Pro", sans-serif';
  function sign(ch, bold) {
    const m = signs[bold ? 1 : 0];
    let w = m.get(ch);
    if (w === undefined) { pen.font = (bold ? '700 ' : '') + FONT; w = pen.measureText(ch).width; m.set(ch, w); }
    return w;
  }
  function wide(s, bold) { let w = 0; for (const ch of s) w += sign(ch, bold); return w; }
  function linesOf(s, w, bold) {
    let n = 0;
    for (const p of s.split('\n', MOST)) {
      n++;
      let x = 0, word = 0;
      for (const ch of p) {
        const cw = sign(ch, bold);
        if (x + word + cw > w && ch !== ' ') {
          if (x > 0) { n++; x = 0; }
          if (word + cw > w) { n++; word = 0; }
        }
        word += cw;
        if (ch === ' ' || ch === '-') { x += word; word = 0; }
        if (n >= MOST) return MOST;
      }
    }
    return n;
  }
  let high = new WeakMap(), highFor = '';
  function height(row) {
    let h = high.get(row);
    if (h === undefined) {
      let n = 1, pic = 0;
      for (let i = 0; i < vc.length; i++) {
        const v = row[i + 2];
        if (v == null || typeof v === 'string') continue;
        if (v.w && v.t && n < MOST) n = Math.max(n, linesOf(v.t, px(vc[i]) - INNER, !!v.b));
        if (v.p && v.p.length) pic = Math.max(pic, picHigh(v, px(vc[i]) - INNER));
      }
      h = Math.max((n - 1) * LINE + ROW, pic);
      high.set(row, h);
    }
    return h;
  }
  /** The pictures of a cell stand beside each other as far as there is room, the words after them (.pics). */
  function picHigh(v, w) {
    let x = 0, h = 9, line = 0;
    const put = (pw, ph) => { if (x && x + 4 + pw > w) { h += line + 4; x = 0; line = 0; } x += (x ? 4 : 0) + pw; line = Math.max(line, ph); };
    for (let i = 0; i < Math.min(PICS, v.p.length); i++) put(70, 40);
    const t = picWords(v);
    if (t) put(Math.min(w, wide(t, !!v.b) + 1), LINE);
    return h + line;
  }
  const picWords = (v) => (v.p.length > PICS ? 'và ' + (v.p.length - PICS) + ' ảnh nữa' : v.t);
  const px = (c) => Math.round(c.w * 7 + 5);

  // ---------------------------------------------------------------- which rows are shown, and where
  let words = new WeakMap();
  function has(row, q, bare) {
    let w = words.get(row);
    if (!w) { w = [low(row.slice(2).map((v) => (typeof v === 'string' ? v : v.t)).join('\n')), null]; words.set(row, w); }
    if (!bare) return w[0].includes(q);
    if (w[1] == null) w[1] = plain(w[0]);
    return w[1].includes(q);
  }
  function layout() {
    gen++;
    if (!T) { vc = []; vr = []; tops = [0]; left = [NUM]; return; }
    const v = view(), q = low(v.find.trim()), bare = q === plain(q), f = Object.entries(v.off).map(([id, set]) => [T.ci.get(id), set]).filter((x) => x[0] != null);
    vc = T.cols; heads = vc.some((c) => c.name !== '');
    left = [NUM]; vc.forEach((c, i) => { left[i + 1] = left[i] + px(c); });
    const w = vc.map((c) => c.id + c.w).join(' ');
    if (w !== highFor) { high = new WeakMap(); highFor = w; }
    vr = []; num = new Map(); tops = [0];
    let n = heads ? 1 : 0, y = 0;
    for (const id of orderOf()) {
      const r = rowOf(id), out = r[1] & 1;
      if (!out) num.set(id, ++n);
      if (v.show === 'd' && !out || v.show === 'a' && !(r[1] & 2) || v.show === 'n' && !r.some((x, i) => i > 1 && x != null && x.m) || v.show === 'e' && !r.some((x, i) => i > 1 && x != null && x.e != null)) continue;
      if (f.length && f.some(([i, set]) => set.has(cellOf(r, i).t)) || q && !has(r, q, bare)) continue;
      vr.push(id); y += height(r); tops.push(y);
    }
    tidy();
  }
  function size() {
    $('rows').style.height = tops[vr.length] + 60 + 'px'; $('rows').style.width = left[vc.length] + 40 + 'px';
  }

  // ---------------------------------------------------------------- drawing: only the rows on the screen are in the page
  let shown = new Map(), shownGen = -1, headGen = -1, queued = false;
  function later() { if (!queued) { queued = true; requestAnimationFrame(() => { queued = false; paint(); }); } }
  function pin(e, i) { if (i < fz) { e.classList.add('fz'); e.style.left = left[i] + 'px'; if (i === fz - 1) e.classList.add('lastfz'); } }
  function paintHead() {
    const v = view(), a = el('div', { class: 'hr', role: 'row' }, el('div', { class: 'n l no', 'data-all': '1', title: 'Chọn cả bảng (Ctrl+A)' })), b = el('div', { class: 'hr', role: 'row' }, el('div', { class: 'n no', text: '1' }));
    a.firstChild.style.height = LETTERS + 'px'; b.firstChild.style.height = HEAD + 'px';
    vc.forEach((c, i) => {
      const w = px(c) + 'px', l = el('div', { class: 'l', 'data-c': i }, letter(i), T.open ? el('i', { 'data-g': i, title: 'Kéo để đổi độ rộng, bấm đúp để vừa chữ' }) : null);
      l.style.width = w; pin(l, i); a.append(l);
      const on = v.off[c.id], t = el('div', { class: 't', 'data-h': i, role: 'columnheader' }, el('span', { text: c.name, title: c.name + (T.open && colInfo(c.in).tip ? '\n' + colInfo(c.in).tip : '') }),
        T.open ? el('button', { class: on ? 'on' : null, 'data-f': i, tabindex: '-1', 'aria-label': 'Lọc cột ' + c.name, title: on ? 'Đang lọc cột này' : 'Lọc cột này' }, icon('M4 8l8 9 8-9z', 10)) : null);
      if (wide(c.name, true) + 34 > px(c)) t.classList.add('tight');       // the words first, the button when the mouse is there
      t.style.width = w; t.style.height = HEAD + 'px'; pin(t, i); b.append(t);
    });
    $('head').replaceChildren(...(heads ? [a, b] : [a]));
  }
  function drawRow(i) {
    const id = vr[i], r = rowOf(id), y = tops[i], h = tops[i + 1] - y, q = low(view().find.trim()), bare = q === plain(q);
    const e = el('div', { class: 'r' + (r[1] & 1 ? ' gone' : ''), role: 'row', 'aria-rowindex': i + (heads ? 2 : 1) }), n = el('div', { class: 'n' + (T.open && !(r[1] & 4) ? '' : ' no'), 'data-n': i, role: 'rowheader', text: num.get(id) || '', title: r[1] & 1 ? 'Đã bỏ khỏi file' : r[1] & 2 ? 'Dòng bạn thêm' : null });
    e.style.top = y + 'px'; e.style.height = h + 'px'; e.append(n);
    for (let c = 0; c < vc.length; c++) {
      const x = cellOf(r, c), d = document.createElement('div');
      let k = 'c';
      if (x.n) k += ' num'; if (x.k) k += ' g-' + x.k; if (x.b) k += ' fw'; if (x.w) k += ' wrap'; if (x.e != null) k += ' e'; if (x.m) k += ' m' + x.m; if (!vc[c].can) k += ' lock';
      if (x.k === 'title' && !x.w && c + 1 < vc.length && !cellOf(r, c + 1).t) k += ' over';                    // as in Excel: a heading runs on into the empty cell beside it
      if (marks.has(key(id) + '\n' + vc[c].id)) k += ' k';
      if (q && x.t && (bare ? plain(low(x.t)) : low(x.t)).includes(q)) k += ' hit';
      d.className = k; d.style.width = left[c + 1] - left[c] + 'px'; d.dataset.r = i; d.dataset.k = c; d.setAttribute('role', 'gridcell');
      if (x.p && x.p.length) { d.classList.add('pics'); for (const [name, on, cap, , , look] of x.p.slice(0, PICS)) d.append(el('img', { src: '/api/sheet-pic?' + new URLSearchParams({ id: design, q: key(id), n: name, w: 192, v: look || '' }), alt: cap || name, class: on ? null : 'no', 'data-p': name, loading: 'lazy', draggable: 'false', title: on ? 'Bấm để xem' : 'Ảnh này không vào file' })); if (picWords(x)) d.append(el('span', { text: picWords(x) })); }
      else if (x.t) d.append(x.t.length > 4000 ? x.t.slice(0, 4000) : x.t);
      pin(d, c); e.append(d);
    }
    return e;
  }
  function paint() {
    const v = $('view');
    if (v.hidden) return;
    if (!T) { $('rows').replaceChildren(); $('head').replaceChildren(); shown.clear(); return; }
    const room = v.clientWidth / zoom * 0.7;
    let f = Math.min(T.frozen, vc.length);
    while (f > 0 && left[f] > room) f--;               // on a narrow screen the rest must stay reachable
    if (f !== fz) { fz = f; gen++; }
    if (shownGen !== gen) { for (const e of [...$('rows').children]) if (e.id !== 'ed') e.remove(); shown.clear(); size(); shownGen = gen; }      // what is being typed stays
    if (headGen !== gen) { paintHead(); headGen = gen; }
    const y = v.scrollTop / zoom - 120, y2 = y + v.clientHeight / zoom + 240;
    let i = 0, hi = vr.length;
    while (i < hi) { const m = i + hi >> 1; if (tops[m + 1] < y) i = m + 1; else hi = m; }
    const from = i, out = document.createDocumentFragment();
    while (i < vr.length && tops[i] < y2) { if (!shown.has(i)) { const e = drawRow(i); shown.set(i, e); out.append(e); } i++; }
    for (const [k, e] of shown) if (k < from || k >= i) { e.remove(); shown.delete(k); }
    $('rows').append(out);
    if (!vr.length && !$('rows').querySelector('.none')) {
      const some = T.order.length > 0;
      $('rows').append(el('div', { class: 'none' }, some ? 'Không có dòng nào khớp. ' : now.sent ? 'Không còn câu nào chưa gửi. ' : 'Sheet này chưa có dòng nào. ', some ? btn('Bỏ lọc', () => { unfilter(); draw(true); focus(); }, 'link') : T.open && !shut() ? btn('Thêm dòng', () => insRow(true), 'link') : null));
    }
    paintSel();
  }
  function paintSel() {
    const b = box();
    $('head').querySelectorAll('.l[data-c]').forEach((l) => l.classList.toggle('s', +l.dataset.c >= b.c1 && +l.dataset.c <= b.c2 && vr.length > 0 || sel.all === 'c' && +l.dataset.c >= b.c1 && +l.dataset.c <= b.c2));
    $('head').querySelectorAll('.t').forEach((t) => t.classList.toggle('s', sel.all === 'c' && +t.dataset.h >= b.c1 && +t.dataset.h <= b.c2));
    for (const [i, e] of shown) {
      const inn = i >= b.r1 && i <= b.r2, k = e.children;
      k[0].classList.toggle('s', inn);
      for (let c = 0; c < vc.length; c++) {
        const d = k[c + 1], a = i === sel.r && c === sel.c;
        d.classList.toggle('s', inn && c >= b.c1 && c <= b.c2);
        if (d.classList.contains('a') !== a) { d.classList.toggle('a', a); if (a) d.id = 'cur'; else d.removeAttribute('id'); }
      }
    }
    if ($('cur')) $('view').setAttribute('aria-activedescendant', 'cur'); else $('view').removeAttribute('aria-activedescendant');
  }
  let marks = new Set(), marksOf = null;
  function draw(all) {
    if (all) {
      const bad = now && now.bad;
      if (bad !== marksOf) { marksOf = bad; const s = new Set((bad || []).map((f) => f.row + '\n' + f.col)); if (!same([...s], [...marks])) { marks = s; gen++; } }
      frame(); side(); tabs(); strips();
    }
    paint(); info(); state();
    if (ed) placeEdit();
  }

  /** What is there instead of the table, and the bars above it. */
  function frame() {
    const s = now && now.sealed, j = now ? now.job : { state: '' };
    if (now) {
      $('name').textContent = now.title || now.name; $('name').title = now.project;
      document.title = (now.title || now.name) + (now.project ? ', ' + now.project : '');
      const d = $('design');
      if (!same([...d.options].map((o) => [o.value, o.textContent]), now.designs.map((x) => [x.id, x.name]))) d.replaceChildren(...now.designs.map((x) => el('option', { value: x.id, text: x.name })));
      d.value = now.id; $('designBox').hidden = now.designs.length < 2; $('lang').value = now.lang;
    }
    if (now && j.state === 'run') cover('run', j.note);
    else if (now && j.state === 'done' && (s || card)) cover('done', '');
    else if (now && T) cover('', '');
    else if (now && now.none && !now.busy) cover('none', now.none);
    else if (now) cover('wait', '');
    for (const id of ['design', 'lang', 'more', 'export']) $(id).disabled = !now || !!s || j.state === 'run';
  }
  let covered = null;
  function cover(kind, text) {
    const k = JSON.stringify([kind, text, kind === 'done' && now ? [now.job, now.sealed] : 0]);
    if (k === covered) return;
    covered = k;
    const c = $('cover'), on = kind !== '';
    if (on) { stopEdit(true); closePop(); }
    c.hidden = !on; $('view').hidden = on; $('side').hidden = on; $('tools').inert = on; $('tabs').inert = on;
    document.body.classList.toggle('covered', on);
    if (!on) { later(); return; }
    let b;
    if (kind === 'done') {
      const f = now.job.files;
      b = el('div', { class: 'card ok' }, el('h2', { text: f.length > 1 ? 'Đã tạo ' + f.length + ' file' : 'Đã tạo file' }), el('p', { text: 'File nằm trong thư mục báo cáo của dự án.' + (now.client ? ' Chưa gửi đi đâu, bạn tự gửi cho khách.' : '') + (now.job.note ? ' ' + now.job.note + '.' : '') }),
        f.map((name, i) => el('div', { class: 'file' }, el('span', { text: name }), btn('Mở file', () => act('open', { n: i })), el('a', { href: '/api/sheet-file?' + new URLSearchParams({ id: design, n: i }), download: name, text: 'Tải về' }))),
        el('div', { class: 'row' }, now.sealed ? btn('Làm file khác', () => { card = false; act('again'); }, 'main') : btn('Sửa tiếp', () => { card = false; frame(); focus(); }, 'main')));
    } else if (kind === 'run') b = el('div', { class: 'card' }, el('h2', { text: 'Đang tạo file' }), el('p', { text: 'File ra đúng như bảng bạn vừa thấy.' }));
    else if (kind === 'wait') b = el('div', { class: 'card' }, el('h2', { text: 'Đang đọc dự án trong Burp' }), el('p', { text: 'Xong là bảng hiện ở đây.' }));
    else if (kind === 'none') b = el('div', { class: 'card' }, el('h2', { text: 'Mẫu này chưa có số liệu' }), el('p', { text }));
    else b = el('div', { class: 'card' }, el('h2', { text: kind === 'over' ? 'Bảng này đã đóng' : 'Chưa mở được bảng' }), el('p', { text: text || '' }), el('div', { class: 'row' }, btn('Mở lại', start, 'main')));
    c.replaceChildren(b);
    if (kind === 'done' || kind === 'over') b.querySelector('.main').focus({ preventScroll: true });
  }

  let stateLater = 0;
  function state() {
    clearTimeout(stateLater);
    const busy = waiting > 0 || !now || now.busy || !now.sealed && (T || !now.none) && (!here() || T.rev < asOf), s = $('state');
    $('view').setAttribute('aria-busy', String(busy));
    if (!now) { s.textContent = ''; return; }
    if (busy) stateLater = setTimeout(() => { s.textContent = waiting > 0 ? 'Đang lưu...' : 'Đang tính lại...'; }, 250);
    else s.textContent = now.sealed ? '' : 'Đã lưu trong Burp';
  }
  function info() {
    const id = vr[sel.r], c = vc[sel.c], x = at(sel.r, sel.c), ok = !shut(), r = id == null ? null : rowOf(id);
    $('undo').disabled = !(now && now.undo) && !waiting; $('redo').disabled = !(now && now.redo);
    for (const i of ['insR', 'insC', 'delR', 'hideC', 'asc', 'desc', 'freeze', 'wrap']) $(i).disabled = !ok;
    document.querySelectorAll('[data-tone]').forEach((b) => { b.disabled = !ok; b.classList.toggle('on', b.dataset.tone === 'b' && !!x.b); });
    $('wrap').classList.toggle('on', !!x.w);
    $('freeze').textContent = T && T.frozen && T.frozen === box().c2 + 1 ? 'Bỏ cố định' : 'Cố định cột'; $('freeze').classList.toggle('on', !!(T && T.frozen && T.frozen === box().c2 + 1));
    $('delR').textContent = ok && r && r[1] & 1 ? 'Đưa lại dòng' : 'Bỏ dòng';
    $('ref').textContent = c && r ? letter(sel.c) + (num.get(id) || '') : '';
    const v = $('val');
    if (document.activeElement !== v) { v.value = x.t; v.readOnly = !ok || !!whyNot(id, sel.c); }
    const o = $('orig');
    o.replaceChildren();
    if (!T || !r || !c) return stats();
    if (x.o != null) o.append(el('i', { text: 'Lần xuất trước: ' + (x.o ? brief(x.o) : 'để trống'), title: x.o }));
    if (x.e != null) o.append(el('i', { text: 'Chữ gốc: ' + brief(x.e), title: x.e }), btn('Về chữ gốc', () => { original(); focus(); }, 'link'));
    else if (r[1] & 1) o.append(el('i', { text: 'Dòng đã bỏ khỏi file' }), btn('Đưa lại', () => { dropRows(false); focus(); }, 'link'));
    else if (!T.open) o.append(el('i', { text: 'Trang JCrawl tự dựng, chỉ xem' }));
    else if (x.p) o.append(el('i', { text: x.p.length + ' ảnh' }), btn('Xem ảnh', () => pictureBox(id, sel.c, 0), 'link'));
    else if (v.readOnly) o.append(el('i', { text: 'JCrawl tự ghi, không gõ được' }));
    else o.append(el('i', { text: r[1] & 2 ? 'Dòng bạn thêm. Bấm đúp hoặc F2 để sửa' : 'Bấm đúp hoặc F2 để sửa' }));
    stats();
  }
  function stats() {
    const s = $('stat');
    if (!T) { s.textContent = ''; return; }
    const b = box(), n = (b.r2 - b.r1 + 1) * (b.c2 - b.c1 + 1);
    let sum = 0, k = 0, t = '';
    if (n > 1 && vr.length) {
      if (n <= CELLS) for (let r = b.r1; r <= b.r2; r++) if (!gone(vr[r])) for (let c = b.c1; c <= b.c2; c++) { const x = at(r, c); if (x.n && isFinite(x.t)) { sum += +x.t; k++; } }
      t = (sel.all === 'r' ? 'Đang chọn ' + n0(b.r2 - b.r1 + 1) + ' dòng' : sel.all === 'c' ? 'Đang chọn ' + (b.c2 - b.c1 + 1) + ' cột' : 'Đang chọn ' + n0(n) + ' ô') + (k > 1 ? ', tổng ' + n0(sum) : '') + '. ';
    }
    const live = num.size, all = T.order.length;
    s.textContent = t + (vr.length < all ? 'Đang xem ' + n0(vr.length) + ' trên ' : '') + n0(all) + ' dòng' + (live < all ? ', bỏ ' + n0(all - live) : '');
  }

  // ---------------------------------------------------------------- what needs to be known, above the table
  function strips() {
    const l = [], add = (text, tone, link, run) => l.push(el('div', { class: 'strip ' + (tone || ''), role: tone === 'bad' ? 'alert' : null }, el('span', { text }), link ? btn(link, run, 'link') : null));
    if (lost) add('Mất kết nối với Burp, đang thử lại. Chưa sửa gì thêm được cho tới khi nối lại.', 'bad');
    if (now && !now.sealed && now.job.state !== 'run') {
      if (now.newer) add('Dự án vừa có số liệu mới, bảng này vẫn là số cũ.', 'blue', 'Lấy số liệu mới', () => act('reread'));
      for (const n of now.notes) {
        if (n.link === 'stale') add(n.text, n.tone, 'Xem từng ô', () => staleBox(0));
        else add(n.text, n.tone, n.link, () => act('note', { text: n.text }));
      }
      if (T && here() && narrowed()) add('Đang lọc để xem. Dòng bị che vẫn có trong file, muốn bỏ thì chọn rồi bấm Bỏ dòng.', 'blue', 'Bỏ lọc', () => { unfilter(); draw(true); focus(); });
    }
    const s = $('strips'), h = s.offsetHeight;
    if (!same([...s.children].map((x) => x.textContent), l.map((x) => x.textContent))) { s.replaceChildren(...l); if (s.offsetHeight !== h) later(); }
  }
  function unfilter() { const v = view(); v.off = {}; v.find = ''; v.show = ''; $('find').value = ''; $('show').value = ''; layout(); }
  function staleBox(i) {
    const l = (now && now.stale) || [], o = l[i];
    if (!o) { if (i) toast('Đã xem hết các ô dự án vừa đổi'); return; }
    const id = T && T.order.find((x) => key(x) === o.row), c = T ? T.cols.findIndex((x) => x.id === o.col) : -1;
    if (id != null && c >= 0) { if (vr.indexOf(id) < 0) unfilter(); pick(vr.indexOf(id), c); }
    const next = (mineToo) => () => act('stale', { r: o.row, c: o.col, mine: mineToo }).then((r) => { if (r.ok) { now.stale.splice(i, 1); staleBox(i < now.stale.length ? i : now.stale.length ? 0 : 1); } });
    dialog('Dự án vừa đổi ô bạn đã sửa' + (l.length > 1 ? ' (' + (i + 1) + ' trên ' + l.length + ')' : ''), [el('div', { class: 'mu', text: (colInfo(o.col).name || o.col) + (id != null ? ', dòng ' + (num.get(id) || '') : '') }), el('div', { text: 'Trong dự án bây giờ: ' + brief(o.now) }), el('div', { text: 'Chữ bạn đã ghi: ' + brief(o.mine) })],
      [['Lấy chữ của dự án', next(false)], ['Giữ chữ của tôi', next(true)]], 'Để sau');
  }

  // ---------------------------------------------------------------- the panel at the right
  function side() {
    const w = $('side');
    if (!now) { w.replaceChildren(); return; }
    const was = document.activeElement && w.contains(document.activeElement) ? document.activeElement.id : '', out = [], stop = !!shut() && !(T && !T.open && here());
    const first = new Map();
    vc.forEach((c, i) => { if (!first.has(c.in)) first.set(c.in, letter(i)); });
    let sec = null;
    const section = (title, note) => { sec = el('section', null, el('h2', { text: title }), note ? el('p', { class: 'mu', text: note }) : null); out.push(sec); return sec; };
    section('Kiểm tra trước khi xuất');
    const kv = (a, b) => { if (b !== '') sec.append(el('div', { class: 'kv' }, el('span', { class: 'mu', text: a }), el('b', { text: b }))); };
    const many = now.tabs.length > 1; kv(many ? 'Sheet này' : 'File', now.size); kv(many ? 'Cả file khoảng' : 'Nặng khoảng', now.bytes); kv('Bạn đã sửa', now.changes); if (now.news) kv('So với lần trước', now.news);
    if (now.bads) {
      const d = el('div', { class: 'box bad' }, el('div', { text: n0(now.bads) + ' chỗ giống email, token, IP hoặc mật khẩu' }));
      for (const f of now.bad.slice(0, 3)) d.append(el('div', { class: 'mu', text: f.kind + (f.head ? ', cột ' + f.head : '') + ': ' + f.says }));
      d.append(btn('Tới ô đầu tiên', firstBad, 'link'), btn('Che hết', () => act('cover', { all: true }), 'link', { disabled: stop }), btn('Để nguyên...', allowBox, 'link', { disabled: stop }));
      sec.append(d);
    } else if (now.safe) sec.append(el('div', { class: 'box', text: now.safe }));
    sec = null;
    for (const [at, c] of now.cols.entries()) {
      if (c.group != null) { if (now.cols[at + 1] && now.cols[at + 1].group == null) section(c.group, c.note); continue; }
      if (!sec) section('Cột');
      const id = 'k:' + c.id, i = el('input', { type: 'checkbox', id, checked: c.stand === 'in', disabled: stop, onchange: (e) => { const on = e.target.checked; e.target.checked = !on; showCols([c.id], on); } });
      sec.append(el('div', { class: 'ck' }, i, el('label', { for: id, text: c.name, title: c.name + (c.tip ? '\n' + c.tip : '') }), c.stand === 'new' ? btn('Bỏ qua', () => showCols([c.id], false), 'link', { title: 'Không xuất cột này và không hỏi lại' }) : el('span', { class: 'mu', text: c.stand === 'in' && first.has(c.id) ? first.get(c.id) : c.hint || '' })));
    }
    if (T && T.open) (sec || section('Cột')).append(btn('Thêm cột...', () => { sel.c2 = sel.c; columnBox(null, vc.length ? { c: vc[vc.length - 1].in } : {}); }, 'link', { disabled: stop }));
    if (now.accounts.length > 1 && now.cols.some((c) => c.id === 'ACCOUNTS' && c.stand === 'in')) {
      section('Tài khoản có trong file');
      for (const a of now.accounts) sec.append(el('div', { class: 'ck' }, el('input', { type: 'checkbox', id: 'a:' + a.letter, checked: a.on, disabled: stop, onchange: (e) => { const on = e.target.checked; e.target.checked = !on; act('account', { letter: a.letter, on }); } }), el('label', { for: 'a:' + a.letter, text: a.name, title: a.name })));
    }
    if (now.cols.some((c) => c.id === 'Q_IMAGES')) {
      section('Ảnh trong file');
      const m = el('select', { id: 'pm', 'aria-label': 'Ảnh nằm ở đâu', disabled: stop, onchange: (e) => act('pictures', { mode: e.target.value }) }, now.pictures.modes.map(([v, t]) => el('option', { value: v, text: t }))), z = el('select', { id: 'pz', 'aria-label': 'Cỡ ảnh', disabled: stop, onchange: (e) => act('pictures', { px: +e.target.value }) }, now.pictures.sizes.map(([t, v]) => el('option', { value: v, text: t })));
      m.value = now.pictures.mode; z.value = now.pictures.px;
      sec.append(m, el('p', { class: 'mu' }), now.pictures.mode === 'OWN_SHEET' || now.pictures.mode === 'IN_ROW' ? z : '');
    }
    w.replaceChildren(...out);
    if (was && $(was)) $(was).focus({ preventScroll: true });
  }
  function firstBad() {
    const f = now.bad[0];
    if (!f) return;
    const l = now.tabs.filter((t) => t.sheet === f.sheet || t.name === f.sheet).map((t) => ({ sheet: t.sheet, nth: t.nth, name: t.name }));
    want = { row: f.row, col: f.col, tabs: l, no: f.kind + ' nằm ở tên cột, tên sheet hoặc trang JCrawl tự dựng, không ở ô nào' };
    const t = now.tab, i = l.findIndex((x) => t && x.sheet === t.sheet && x.nth === t.nth && x.name === t.name);
    if (i >= 0) { l.splice(i, 1); goWant(); } else if (l.length) act('tab', l.shift(), true); else { want = null; toast(f.kind + ' không nằm ở ô nào trong bảng', true); }
    $('side').classList.remove('open');
  }
  function allowBox() {
    const l = now.bad;
    dialog('Để nguyên ' + n0(l.length) + ' chỗ này trong file?', [...l.slice(0, 8).map((f) => el('div', { text: f.kind + (f.head ? ', cột ' + f.head : '') + ': ' + f.says })), l.length > 8 ? el('div', { class: 'mu', text: 'và ' + n0(l.length - 8) + ' chỗ nữa' }) : null, el('div', { class: 'mu', text: now.client ? 'Khách sẽ đọc được nguyên văn. Chỉ chọn khi bạn đã xem từng chỗ.' : 'Người nhận file sẽ đọc được nguyên văn.' })],
      [['Để nguyên', () => act('allow', { marks: l.map((f) => f.mark) })]], 'Hủy', true);
  }

  // ---------------------------------------------------------------- sheets
  function tabs() {
    const w = $('tabs');
    if (!now) { w.replaceChildren(); $('sheets').hidden = true; return; }
    const l = now.tabs.map((t) => {
      const on = now.tab && t.sheet === now.tab.sheet && t.nth === now.tab.nth && t.name === now.tab.name, info = now.sheets.find((s) => s.id === t.sheet);
      return el('button', { class: 'tb' + (on ? ' on' : ''), role: 'tab', 'aria-selected': String(!!on), type: 'button', title: n0(t.rows) + ' dòng' + (info && !now.sealed ? '. Bấm đúp để đổi tên' : ''),
        onclick: () => { if (!on) { stopEdit(true); keepView(); act('tab', { sheet: t.sheet, nth: t.nth, name: t.name }); } },
        ondblclick: () => { if (info) renameSheet(info); }, oncontextmenu: (e) => { e.preventDefault(); if (info) sheetMenu(e.clientX, e.clientY, info); } }, t.name);
    });
    $('sheets').hidden = now.sheets.length < 2;
    if (!same([...w.children].map((x) => x.textContent + x.className + x.title), l.map((x) => x.textContent + x.className + x.title))) {
      const x = w.scrollLeft, had = w.querySelector('.on'), is = l.find((e) => e.classList.contains('on'));
      w.replaceChildren(...l); w.scrollLeft = x;
      if (is && (!had || had.textContent !== is.textContent)) is.scrollIntoView({ block: 'nearest', inline: 'nearest' });
    }
  }
  function keepView() { if (T) Object.assign(view(), { top: $('view').scrollTop, left: $('view').scrollLeft, sel: { ...sel } }); }
  function renameSheet(s) {
    if (now.sealed) return;
    const i = el('input', { type: 'text', value: s.name, maxlength: 31, autocomplete: 'off' });
    dialog('Đổi tên sheet', [el('label', { class: 'fld' }, 'Tên sheet, tối đa 31 chữ. Để trống thì về tên có sẵn.', i)], [['Lưu tên sheet', () => act('sheet', { sheet: s.id, name: i.value.replace(/[\\/?*[\]:\s]+/g, ' ').trim() }).then((r) => r.ok)]], 'Hủy');
    i.focus(); i.select();
  }
  function sheetMenu(x, y, s) {
    if (now.sealed) return;
    const on = now.sheets.filter((k) => k.on), i = on.findIndex((k) => k.id === s.id);
    menu(x, y, [item('Đổi tên...', () => renameSheet(s)), item('Ẩn sheet này', () => act('sheet', { sheet: s.id, on: false })), i > 0 ? item('Đưa sang trái', () => act('sheet', { sheet: s.id, before: on[i - 1].id })) : null,
      i >= 0 && i < on.length - 1 ? item('Đưa sang phải', () => act('sheet', { sheet: s.id, before: on[i + 2] ? on[i + 2].id : '' })) : null]);
  }
  function sheetsMenu(x, y) {
    menu(x, y, [el('div', { class: 'pd mu', text: 'Sheet có trong file' }), ...now.sheets.map((s, n) => el('div', { class: 'pd ck' }, el('input', { type: 'checkbox', id: 's' + n, checked: s.on, disabled: now.sealed, onchange: (e) => { act('sheet', { sheet: s.id, on: e.target.checked }).then((r) => { if (!r.ok) e.target.checked = !e.target.checked; }); } }), el('label', { for: 's' + n, text: s.name })))]);
  }

  // ---------------------------------------------------------------- choosing and typing
  const focus = () => $('view').focus({ preventScroll: true });
  function pick(r, c, r2 = r, c2 = c) { sel = { r: clamp(r, vr.length), c: clamp(c, vc.length), r2: clamp(r2, vr.length), c2: clamp(c2, vc.length), all: '' }; see(sel.r2, sel.c2); draw(); }
  function pickAll(kind, a, b) { sel = kind === 'r' ? { r: a, r2: b, c: 0, c2: 0, all: 'r' } : kind === 'c' ? { r: 0, r2: 0, c: a, c2: b, all: 'c' } : { r: 0, r2: 0, c: 0, c2: 0, all: 'a' }; draw(); }
  function see(r, c) {
    const v = $('view'), head = (LETTERS + (heads ? HEAD : 0)) * zoom;
    size();
    if (r != null && r < vr.length) { const a = tops[r] * zoom, b = tops[r + 1] * zoom; if (a < v.scrollTop) v.scrollTop = a; else if (b + head > v.scrollTop + v.clientHeight - 16) v.scrollTop = Math.min(a, b + head - v.clientHeight + 16); }
    if (c == null || c < fz || !vc[c]) return;
    const x = left[c] * zoom, x2 = left[c + 1] * zoom, f = left[fz] * zoom;
    if (x < v.scrollLeft + f) v.scrollLeft = x - f; else if (x2 > v.scrollLeft + v.clientWidth - 14) v.scrollLeft = Math.min(x - f, x2 - v.clientWidth + 14);
  }
  function placeEdit() {
    const { t, id, col } = ed, r = vr.indexOf(id), c = T.ci.get(col), v = $('view');
    if (r < 0 || c == null) return;                    // out of sight, it stays where it was
    const x = c < fz ? left[c] + v.scrollLeft / zoom : left[c], w = Math.max(px(vc[c]) + 1, Math.min(420, 180));
    t.style.left = x - 1 + 'px'; t.style.top = tops[r] - 1 + 'px'; t.style.width = w + 'px';
    t.style.height = '0'; t.style.height = Math.max(tops[r + 1] - tops[r] + 1, Math.min(300, t.scrollHeight + 4)) + 'px';
  }
  /** @param empty begins with nothing: the key that was pressed comes next */
  function edit(empty) {
    if (ed || !may()) return false;
    const id = vr[sel.r], no = whyNot(id, sel.c), x = at(sel.r, sel.c);
    if (x.p && !empty) { pictureBox(id, sel.c, 0); return false; }
    if (no) { toast(no, true); return false; }
    pick(sel.r, sel.c);
    const t = el('textarea', { id: 'ed', 'aria-label': 'Sửa ô ' + $('ref').textContent, spellcheck: 'false' });
    t.value = empty ? '' : x.t;
    ed = { t, id, col: vc[sel.c].id, was: x.t };
    $('rows').append(t); placeEdit(); t.focus({ preventScroll: true }); t.setSelectionRange(t.value.length, t.value.length);
    t.oninput = () => { placeEdit(); $('val').value = t.value; };
    t.onkeydown = (e) => {
      e.stopPropagation();
      if (e.isComposing || e.keyCode === 229) return;
      if (e.key === 'Escape') { e.preventDefault(); stopEdit(false); focus(); } else if (e.key === 'Enter' && e.altKey) { e.preventDefault(); t.setRangeText('\n', t.selectionStart, t.selectionEnd, 'end'); t.oninput(); } else if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); stopEdit(true); focus(); pick(sel.r + 1, sel.c); } else if (e.key === 'Tab') { e.preventDefault(); stopEdit(true); focus(); pick(sel.r, sel.c + (e.shiftKey ? -1 : 1)); }
    };
    t.onblur = () => stopEdit(true);
    return true;
  }
  function stopEdit(keep) {
    if (!ed) return;
    const { t, id, col, was } = ed, v = t.value;
    ed = null; t.onblur = null; t.remove();
    if (keep && T && T.rows.has(id) && T.ci.has(col)) { if (fits(v) !== was) setCells([[id, T.ci.get(col), v, was]]); } else if (keep && v) toast('Dòng này vừa không còn trong bảng. Chữ bạn gõ: ' + brief(v), true);
    info();
  }

  $('view').addEventListener('keydown', (e) => {
    if (ed || !T || e.target !== $('view')) return;
    const g = e.ctrlKey || e.metaKey, k = e.key.length === 1 ? e.key.toLowerCase() : e.key, page = Math.max(1, Math.floor(($('view').clientHeight / zoom - 60) / ROW) - 1);
    const mv = { ArrowUp: [-1, 0], ArrowDown: [1, 0], ArrowLeft: [0, -1], ArrowRight: [0, 1], PageDown: [page, 0], PageUp: [-page, 0] }[e.key];
    let ok = true;
    if (mv && sel.all) { const b = box(); if (e.shiftKey && (sel.all === 'r' && mv[0] || sel.all === 'c' && mv[1])) { if (sel.all === 'r') { sel.r2 = clamp(sel.r2 + mv[0], vr.length); see(sel.r2, null); } else { sel.c2 = clamp(sel.c2 + mv[1], vc.length); see(null, sel.c2); } draw(); return e.preventDefault(); } sel = { r: b.r1, r2: b.r1, c: b.c1, c2: b.c1, all: '' }; }
    if (mv && g) { const R = e.key === 'ArrowUp' ? 0 : e.key === 'ArrowDown' ? vr.length - 1 : sel.r2, C = e.key === 'ArrowLeft' ? 0 : e.key === 'ArrowRight' ? vc.length - 1 : sel.c2; if (e.shiftKey) pick(sel.r, sel.c, R, C); else pick(R, C); } else if (mv) { if (e.shiftKey) pick(sel.r, sel.c, sel.r2 + mv[0], sel.c2 + mv[1]); else pick(sel.r + mv[0], sel.c + mv[1]); } else if (e.key === 'Tab') { const n = sel.c + (e.shiftKey ? -1 : 1); if (n < 0 || n >= vc.length) ok = false; else pick(sel.r, n); } else if (e.key === 'Enter') pick(sel.r + (e.shiftKey ? -1 : 1), sel.c); else if (e.key === 'F2') edit(); else if (e.key === 'Home') { if (e.shiftKey) pick(sel.r, sel.c, g ? 0 : sel.r2, 0); else pick(g ? 0 : sel.r, 0); } else if (e.key === 'End') { if (e.shiftKey) pick(sel.r, sel.c, g ? vr.length - 1 : sel.r2, vc.length - 1); else pick(g ? vr.length - 1 : sel.r, vc.length - 1); } else if (e.key === 'Delete') clearCells(); else if (g && k === 'z') undo(e.shiftKey); else if (g && k === 'y') undo(true); else if (g && k === 'a') pickAll('a'); else if (g && k === 'b') look({ bold: !every('b') }); else if (e.key === 'Backspace') edit(true); else if (e.key === 'ContextMenu' || e.shiftKey && e.key === 'F10') { const d = $('cur'), p = (d || $('view')).getBoundingClientRect(); cellMenu(p.left + 20, p.bottom); } else if (!g && !e.altKey && (e.key.length === 1 || e.key === 'Process' || e.keyCode === 229)) { edit(true); return; } else ok = false;
    if (ok) e.preventDefault();
  });
  function undo(again) { if (now && !now.sealed && (again ? now.redo : now.undo) || waiting) act(again ? 'redo' : 'undo'); else toast(again ? 'Không còn bước nào để làm lại' : 'Không còn bước nào để hoàn tác'); }
  addEventListener('keydown', (e) => {
    if (e.key === 'Escape') { closePop(); if (drag) { drag = null; $('drop').style.display = 'none'; draw(true); } }
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'f' && !$('dlg').open && !$('pic').open && T) { e.preventDefault(); stopEdit(true); $('find').focus(); $('find').select(); }
  });

  // words typed in the bar above the table
  let bar = null;
  $('val').addEventListener('focus', () => { stopEdit(true); bar = $('val').readOnly || vr[sel.r] == null ? null : { id: vr[sel.r], col: vc[sel.c].id, was: at(sel.r, sel.c).t }; });
  function keepBar(keep) {
    const b = bar, v = $('val').value;
    bar = null;
    if (b && keep && T.rows.has(b.id) && T.ci.has(b.col) && fits(v) !== b.was) setCells([[b.id, T.ci.get(b.col), v, b.was]]);
  }
  $('val').addEventListener('blur', () => { keepBar(true); info(); });
  $('val').addEventListener('keydown', (e) => {
    if (e.isComposing || e.keyCode === 229) return;
    if (e.key === 'Enter' && e.altKey) { e.preventDefault(); if (!$('val').readOnly) $('val').setRangeText('\n', $('val').selectionStart, $('val').selectionEnd, 'end'); } else if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); keepBar(true); focus(); pick(sel.r + 1, sel.c); } else if (e.key === 'Escape') { e.preventDefault(); keepBar(false); focus(); info(); }
  });

  // ---------------------------------------------------------------- to and from Excel
  const onGrid = () => document.activeElement === $('view') && !ed && T && !$('dlg').open;
  function tsv() {
    const b = box(), out = [];
    for (let r = b.r1; r <= b.r2; r++) { const l = []; for (let c = b.c1; c <= b.c2; c++) { const t = at(r, c).t; l.push(/[\t\n"]/.test(t) ? '"' + t.replace(/"/g, '""') + '"' : t); } out.push(l.join('\t')); }
    return out.join('\n');
  }
  /** Excel takes this one: a text that begins with = stays a text there. */
  function rich() {
    const b = box(), safe = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/\n/g, '<br style="mso-data-placement:same-cell">').replace(/ {2}/g, ' &nbsp;');
    let s = '<table>';
    for (let r = b.r1; r <= b.r2; r++) { s += '<tr>'; for (let c = b.c1; c <= b.c2; c++) { const x = at(r, c); s += (x.n ? '<td>' : '<td style="mso-number-format:\'\\@\'">') + safe(x.t) + '</td>'; } s += '</tr>'; }
    return s + '</table>';
  }
  function copy(e, cut) {
    if (!onGrid() || !vr.length) return;
    e.preventDefault();
    e.clipboardData.setData('text/plain', tsv()); e.clipboardData.setData('text/html', rich());
    const b = box();
    if (cut) clearCells(); else toast('Đã chép ' + n0((b.r2 - b.r1 + 1) * (b.c2 - b.c1 + 1)) + ' ô, dán thẳng vào Excel được');
  }
  document.addEventListener('copy', (e) => copy(e, false));
  document.addEventListener('cut', (e) => copy(e, true));
  document.addEventListener('paste', (e) => { if (onGrid()) { e.preventDefault(); paste(e.clipboardData.getData('text/plain')); } });
  /** Rows of cells as Excel copies them: quotes stand around a cell only when it has a tab, a line break or a quote in it. */
  function cellsOf(text) {
    const t = text.replace(/\r\n?/g, '\n'), out = [[]];
    let i = 0;
    while (i < t.length) {
      let s = null;
      if (t[i] === '"') {
        let j = i + 1, x = '', odd = false;
        while (j < t.length) { if (t[j] === '"') { if (t[j + 1] === '"') { x += '"'; j += 2; odd = true; continue; } break; } if (t[j] === '\t' || t[j] === '\n') odd = true; x += t[j++]; }
        if (odd && t[j] === '"' && (j + 1 >= t.length || t[j + 1] === '\t' || t[j + 1] === '\n')) { s = x; i = j + 1; }
      }
      if (s == null) { let j = i; while (j < t.length && t[j] !== '\t' && t[j] !== '\n') j++; s = t.slice(i, j); i = j; }
      out[out.length - 1].push(s);
      if (t[i] === '\t') { i++; if (i >= t.length) out[out.length - 1].push(''); } else if (t[i] === '\n') { i++; if (i < t.length) out.push([]); }
      if (t[i] === '\n' && !out[out.length - 1].length) { /* an empty line is an empty cell */ }
    }
    return out[0].length ? out : [];
  }
  function paste(text) {
    const d = cellsOf(text);
    if (!d.length || !may()) return;
    if (!vc.length) { toast('Sheet này chưa hiện cột nào', true); return; }
    const b = box(), h = d.length, w = Math.max(...d.map((r) => r.length)), rows = b.r2 - b.r1 + 1, cols = b.c2 - b.c1 + 1;
    const whole = vr.length > 0 && rows % h === 0 && cols % w === 0, R = whole ? rows : h, C = whole ? cols : w, l = [], more = [], room = !narrowed();
    let lostRows = 0, lostCols = 0;
    for (let i = 0; i < R; i++) for (let k = 0; k < C; k++) {
      const v = d[i % h][k % w], r = b.r1 + i, c = b.c1 + k;
      if (v === undefined) continue;
      if (c >= vc.length) { lostCols = Math.max(lostCols, c - vc.length + 1); continue; }
      if (r < vr.length) l.push([vr[r], c, v]); else if (!room) lostRows = Math.max(lostRows, r - vr.length + 1); else if (vc[c].can) more.push([r - vr.length, c, v]);
    }
    if (!whole && l.length) { sel = { r: b.r1, c: b.c1, r2: clamp(b.r1 + h - 1, vr.length), c2: clamp(b.c1 + w - 1, vc.length), all: '' }; draw(); }
    setCells(l, more).then(() => {
      if (lostRows) toast('Còn ' + n0(lostRows) + ' dòng chưa dán vì đang lọc. Bỏ lọc rồi dán lại phần còn thiếu.', true);
      else if (lostCols) toast('Còn ' + lostCols + ' cột ở bên phải không có chỗ nên chưa dán', true);
    });
  }

  // ---------------------------------------------------------------- mouse and touch: choose, move, make wider
  let drag = null, last = null, rolling = false;
  const SPOT = '[data-r],[data-c],[data-h],[data-n],[data-all]';
  const spot = (e) => { const h = document.elementFromPoint(e.clientX, e.clientY); return h && $('view').contains(h) ? h.closest(SPOT) : null; };
  $('view').addEventListener('pointerdown', (e) => {
    if (e.target.id === 'ed' || !T) return;
    const d = e.target.dataset, x = e.target.closest(SPOT);
    closePop(); stopEdit(true);
    if (!x) return;
    if (e.button) { e.preventDefault(); return; }
    if (d.f != null || d.p != null) return;
    if (d.g != null) { const i = +d.g, b = box(), l = sel.all === 'c' && i >= b.c1 && i <= b.c2 ? selCols() : [vc[i]]; drag = { k: 'size', i, l, x: e.clientX, w: px(vc[i]), now: vc[i].w }; } else if (x.dataset.all) { pickAll('a'); } else if (x.dataset.r != null) {
      const r = +x.dataset.r, k = +x.dataset.k;
      if (e.shiftKey) pick(sel.r, sel.c, r, k); else pick(r, k);
      if (e.pointerType !== 'touch') drag = { k: 'sel' };
    } else if (x.dataset.n != null) {
      const n = +x.dataset.n, b = box();
      if (e.shiftKey) pickAll('r', sel.r, n); else if (!(sel.all === 'r' && n >= b.r1 && n <= b.r2)) pickAll('r', n, n);
      drag = { k: 'row', y: e.clientY, one: e.shiftKey ? null : n };
    } else {
      const i = +(x.dataset.c ?? x.dataset.h), b = box();
      if (e.shiftKey) pickAll('c', sel.c, i); else if (!(sel.all === 'c' && i >= b.c1 && i <= b.c2)) pickAll('c', i, i);
      drag = { k: 'col', x: e.clientX, one: e.shiftKey ? null : i };
    }
    focus();
    if (x.dataset.r == null) e.preventDefault();
  });
  $('view').addEventListener('mousedown', (e) => { if (e.target.id !== 'ed' && e.target.closest(SPOT)) { e.preventDefault(); } });
  function roll() {                                     // near an edge while dragging: keep scrolling, like Excel
    rolling = false;
    if (!drag || !last || drag.k === 'size') return;
    const v = $('view'), q = v.getBoundingClientRect(), y0 = v.scrollTop, x0 = v.scrollLeft;
    if (drag.k !== 'col') v.scrollTop += last.clientY > q.bottom - 26 ? 16 : last.clientY < q.top + 54 * zoom + 10 ? -16 : 0;
    if (drag.k !== 'row') v.scrollLeft += last.clientX > q.right - 26 ? 14 : last.clientX < q.left + 60 ? -14 : 0;
    if (v.scrollTop !== y0 || v.scrollLeft !== x0) { paint(); onMove(last); }
    rolling = true; requestAnimationFrame(roll);
  }
  addEventListener('pointermove', (e) => { if (!drag) return; last = { clientX: e.clientX, clientY: e.clientY }; onMove(last); if (!rolling && (drag.on || drag.k === 'sel')) { rolling = true; requestAnimationFrame(roll); } });
  function onMove(e) {
    const v = $('view'), q = v.getBoundingClientRect(), m = $('drop');
    if (drag.k === 'size') { const w = Math.max(2, Math.min(255, Math.round((drag.w + (e.clientX - drag.x) / zoom - 5) / 7))); if (w !== vc[drag.i].w) { const inn = new Set(drag.l.map((c) => c.in)); T.cols = vc = vc.map((c) => (inn.has(c.in) ? { ...c, w } : c)); layout(); later(); } return; }
    const h = spot(e);
    if (drag.k === 'sel') { if (h && h.dataset.r != null && (sel.r2 !== +h.dataset.r || sel.c2 !== +h.dataset.k)) { sel.r2 = +h.dataset.r; sel.c2 = +h.dataset.k; paintSel(); info(); } return; }
    if (shut()) return;
    if (drag.k === 'col' && (drag.on || Math.abs(e.clientX - drag.x) > 5)) {
      drag.on = true;
      const i = h && (h.dataset.c ?? h.dataset.h ?? h.dataset.k);
      if (i == null) return;
      const p = h.getBoundingClientRect(), a = e.clientX > p.left + p.width / 2;
      drag.to = +i + (a ? 1 : 0);
      Object.assign(m.style, { display: 'block', width: '3px', height: v.clientHeight + 'px', top: v.scrollTop + 'px', left: (a ? p.right : p.left) - q.left + v.scrollLeft - 2 + 'px' });
    } else if (drag.k === 'row' && (drag.on || Math.abs(e.clientY - drag.y) > 5)) {
      drag.on = true;
      const i = h && (h.dataset.n ?? h.dataset.r);
      if (i == null) return;
      const p = h.getBoundingClientRect(), a = e.clientY > p.top + p.height / 2;
      drag.to = +i + (a ? 1 : 0);
      Object.assign(m.style, { display: 'block', height: '3px', width: v.clientWidth + 'px', left: v.scrollLeft + 'px', top: (a ? p.bottom : p.top) - q.top + v.scrollTop - 2 + 'px' });
    }
  }
  addEventListener('pointerup', () => {
    const d = drag;
    drag = last = null; $('drop').style.display = 'none';
    if (!d) return;
    if (d.k === 'size') { if (vc[d.i] && vc[d.i].w !== d.now) setWidth(d.l, vc[d.i].w); } else if (d.on && d.to != null) { if (d.k === 'col') moveCols(selCols(), d.to); else moveRows(selRows(), d.to); } else if (d.one != null) pickAll(d.k === 'col' ? 'c' : 'r', d.one, d.one);      // only chosen, not dragged
  });
  addEventListener('pointercancel', () => { drag = last = null; $('drop').style.display = 'none'; });
  $('view').addEventListener('dblclick', (e) => {
    const h = document.elementFromPoint(e.clientX, e.clientY);
    if (!h || h.id === 'ed' || !$('view').contains(h) || h.dataset.f != null || h.closest('[data-f]') || h.dataset.p != null) return;
    const x = h.closest(SPOT);
    if (h.dataset.g != null) fitCols([vc[+h.dataset.g]]); else if (x && x.dataset.r != null) edit(); else if (x && x.dataset.h != null) columnBox(vc[+x.dataset.h].in);
  });
  $('view').addEventListener('click', (e) => {
    const f = e.target.closest('[data-f]');
    if (f) { filterBox(+f.dataset.f, f); return; }
    if (e.target.dataset.p != null) { const d = e.target.closest('[data-r]'), id = vr[+d.dataset.r]; pick(+d.dataset.r, +d.dataset.k); pictureBox(id, +d.dataset.k, at(+d.dataset.r, +d.dataset.k).p.findIndex((p) => p[0] === e.target.dataset.p)); }
  });
  $('view').addEventListener('scroll', () => { later(); closePop(); if (ed) placeEdit(); });
  $('view').addEventListener('mouseover', (e) => { const d = e.target.closest('.c'); if (d && !d.title && (d.scrollWidth > d.clientWidth + 1 || d.scrollHeight > d.clientHeight + 1)) d.title = d.textContent.slice(0, 1200); });

  // ---------------------------------------------------------------- menus, filter, dialogs, messages
  let pop = null;
  function closePop() { if (pop) { pop.remove(); pop = null; } }
  function menu(x, y, kids) {
    closePop();
    pop = el('div', { class: 'pop', role: 'menu' }, kids);
    document.body.append(pop);
    pop.style.left = Math.max(4, Math.min(x, innerWidth - pop.offsetWidth - 6)) + 'px'; pop.style.top = Math.max(4, Math.min(y, innerHeight - pop.offsetHeight - 6)) + 'px';
    const p = pop;
    p.addEventListener('keydown', (e) => {
      const l = [...p.querySelectorAll('button.i')], i = l.indexOf(document.activeElement);
      if (e.key === 'Escape') { e.preventDefault(); closePop(); focus(); } else if (l.length && (e.key === 'ArrowDown' || e.key === 'ArrowUp')) { e.preventDefault(); l[(i + (e.key === 'ArrowDown' ? 1 : -1) + l.length) % l.length].focus(); }
    });
    const f = p.querySelector('button.i');
    if (f) f.focus({ preventScroll: true });
  }
  const item = (text, run, keys, cls) => el('button', { class: 'i ' + (cls || ''), role: 'menuitem', type: 'button', onclick: () => { closePop(); focus(); run(); } }, el('span', { text }), keys ? el('span', { class: 'mu', text: keys }) : null);
  const hr = () => el('hr');
  const rowItems = () => { const l = selRows(), n = l.length, out = l.some((id) => gone(id)), inn = l.some((id) => !gone(id)); return [item('Chèn dòng phía trên', () => insRow(false)), item('Chèn dòng phía dưới', () => insRow(true)), inn ? item(n > 1 ? 'Bỏ ' + n0(n) + ' dòng khỏi file' : 'Bỏ dòng khỏi file', () => dropRows(true), '', 'red') : null, out ? item('Đưa lại vào file', () => dropRows(false)) : null]; };
  function colItems() {
    const l = selCols(), m = groups(l), c = l[0], i = colInfo(c.in);
    return [item(i.added ? 'Sửa cột...' : 'Đổi tên cột...', () => columnBox(c.in)), item('Chèn cột bên trái...', () => insCol(false)), item('Chèn cột bên phải...', () => insCol(true)), item(m.length > 1 ? 'Ẩn ' + m.length + ' cột' : 'Ẩn cột', hideCols),
      i.added && m.length === 1 ? item('Xóa cột bạn thêm', () => act('col-del', { c: c.in }).then((r) => { if (r.ok) toast('Đã xóa cột', false, true); }), '', 'red') : null, hr(),
      item(T.frozen === box().c2 + 1 ? 'Bỏ cố định cột' : 'Cố định tới cột này', freeze), item('Vừa độ rộng với chữ', () => fitCols(l)), i.wide ? item('Về độ rộng có sẵn', () => setWidth(l, 0)) : null, hr(), item('Xếp A đến Z', () => sort(1)), item('Xếp Z đến A', () => sort(-1)), now.ordered ? item('Xếp lại như trong dự án', () => act('usual-order')) : null];
  }
  function cellMenu(x, y) {
    if (shut()) { menu(x, y, [item('Chép', () => document.execCommand('copy'), 'Ctrl+C')]); return; }
    const p = at(sel.r, sel.c).p, id = vr[sel.r];
    menu(x, y, [p ? item('Xem ảnh...', () => pictureBox(id, sel.c, 0)) : item('Sửa ô', () => edit(), 'F2'), item('Chép', () => document.execCommand('copy'), 'Ctrl+C'), item('Xóa chữ trong ô', clearCells, 'Delete'), item('Về chữ và màu gốc', original), hr(), ...rowItems()]);
  }
  $('view').addEventListener('contextmenu', (e) => {
    const x = e.target.closest(SPOT);
    if (!x || !T || e.target.id === 'ed') return;
    e.preventDefault();
    const b = box(), d = x.dataset, i = d.c ?? d.h;
    if (i != null) { if (!(sel.all === 'c' && +i >= b.c1 && +i <= b.c2)) pickAll('c', +i, +i); if (!shut()) menu(e.clientX, e.clientY, colItems()); } else if (d.n != null) { if (!(+d.n >= b.r1 && +d.n <= b.r2)) pickAll('r', +d.n, +d.n); if (!shut()) menu(e.clientX, e.clientY, rowItems()); } else if (d.r != null) { if (!(+d.r >= b.r1 && +d.r <= b.r2 && +d.k >= b.c1 && +d.k <= b.c2)) pick(+d.r, +d.k); cellMenu(e.clientX, e.clientY); }
  });
  function filterBox(i, on) {
    const c = vc[i], v = view(), had = v.off[c.id] || new Set(), all = [...new Set(orderOf().map((id) => cellOf(rowOf(id), i).t))].sort((a, b) => ABC.compare(a, b)), keep = new Set(all.filter((x) => !had.has(x)));
    const q = el('input', { type: 'search', placeholder: 'Tìm giá trị', 'aria-label': 'Tìm giá trị' }), list = el('div', { class: 'pd list' }), p = on.getBoundingClientRect();
    const match = () => { const s = low(q.value.trim()), bare = s === plain(s); return !s ? all : all.filter((x) => (bare ? plain(low(x)) : low(x)).includes(s)); };
    const show = () => { const m = match(); list.replaceChildren(...m.slice(0, 200).map((x, k) => el('div', { class: 'ck' }, el('input', { type: 'checkbox', id: 'fv' + k, checked: keep.has(x), onchange: (e) => { if (e.target.checked) keep.add(x); else keep.delete(x); } }), el('label', { for: 'fv' + k, text: x || '(trống)', title: x })))); if (m.length > 200) list.append(el('div', { class: 'mu', text: 'và ' + n0(m.length - 200) + ' giá trị nữa, gõ để tìm' })); if (!m.length) list.append(el('div', { class: 'mu', text: 'Không có giá trị nào khớp' })); };
    const done = () => { const m = new Set(q.value.trim() ? match() : all), off = all.filter((x) => !keep.has(x) || !m.has(x)); if (off.length) v.off[c.id] = new Set(off); else delete v.off[c.id]; closePop(); layout(); draw(true); $('view').scrollTop = 0; focus(); };
    q.oninput = show; q.onkeydown = (e) => { if (e.key === 'Enter') { e.preventDefault(); done(); } };
    show();
    menu(p.right - 230, p.bottom + 4, [el('div', { class: 'pd' }, q), list, el('div', { class: 'ft' }, btn('Lọc', done, 'main'), btn('Chọn hết', () => { match().forEach((x) => keep.add(x)); show(); }), btn('Bỏ chọn hết', () => { match().forEach((x) => keep.delete(x)); show(); })), v.off[c.id] ? el('div', { class: 'ft' }, btn('Bỏ lọc cột này', () => { delete v.off[c.id]; closePop(); layout(); draw(true); focus(); }, 'link')) : null]);
    q.focus();
  }
  addEventListener('pointerdown', (e) => { if (pop && !pop.contains(e.target)) closePop(); if (innerWidth <= 900 && !$('side').contains(e.target) && e.target !== $('sideBtn') && !$('dlg').open) openSide(false); });
  function openSide(on) { $('side').classList.toggle('open', on); $('sideBtn').setAttribute('aria-expanded', String(on)); }

  /** @param acts [label, run]: the box stays when run says false; the first one is the main button */
  function dialog(title, body, acts, no, careful, big) {
    const d = $('dlg');
    hideToast(); closePop();
    const go = async (run, b) => { b.disabled = true; const r = await run(); b.disabled = false; if (r !== false && d.dataset.n === n) d.close(); };
    const n = String(++nr), buttons = (acts || []).map(([t, run], i) => { const b = btn(t, () => go(run, b), i ? null : 'main'); return b; });
    d.dataset.n = n; d.className = big ? 'big' : '';
    d.replaceChildren(el('h3', { id: 'dlgT', text: title }), el('div', { class: 'bd' }, [].concat(body).filter(Boolean).map((x) => (typeof x === 'string' ? el('div', { text: x }) : x))), el('div', { class: 'ft' }, btn(no || 'Đóng', () => d.close()), ...buttons.slice().reverse()));
    if (!d.open) d.showModal();
    d.onkeydown = (e) => { if (e.key === 'Enter' && !e.isComposing && buttons[0] && (e.target.tagName === 'INPUT' && e.target.type === 'text' || e.target.tagName === 'TEXTAREA' && (e.ctrlKey || e.metaKey))) { e.preventDefault(); buttons[0].click(); } };
    (careful || !buttons[0] ? d.querySelector('.ft button') : buttons[0]).focus();
    return d;
  }
  $('dlg').addEventListener('close', () => { if (!$('dlg').open) focus(); });
  const say = (title, text) => dialog(title, [text]);
  let toastEnd = 0;
  function hideToast() { $('toast').className = ''; delete $('toast').dataset.undo; }
  /** @param back true = the last step can be undone here; a function = this undoes it */
  function toast(text, bad, back) {
    const t = $('toast');
    t.replaceChildren(el('span', { text }), back ? btn('Hoàn tác', () => { hideToast(); if (back === true) undo(false); else back(); focus(); }, 'link') : '');
    if (back) t.dataset.undo = '1'; else delete t.dataset.undo;
    t.className = 'show' + (bad ? ' bad' : '');
    clearTimeout(toastEnd); toastEnd = setTimeout(hideToast, bad ? 6500 : 4500);
  }

  // ---------------------------------------------------------------- pictures
  const picUrl = (q, name, more) => '/api/sheet-pic?' + new URLSearchParams({ id: design, q, n: name, ...more });
  const drawer = window.WPicture(el, btn);
  /** The picture as the table has it now: name, in the file, words under it, kind, words in the project, how it goes to the client. */
  const picNow = (id, col, name) => (T && T.rows.has(id) && T.ci.has(col) ? (cellOf(rowOf(id), T.ci.get(col)).p || []).find((p) => p[0] === name) : null);
  function pictureBox(id, c, i) {
    const col = vc[c].id, q = key(id), l = cellOf(rowOf(id), c).p || [];
    if (!l.length) return;
    const k = clamp(i, l.length), [name, on, cap, role, , look] = l[k], inn = el('input', { type: 'checkbox', checked: !!on }), text = el('input', { type: 'text', value: cap || '', autocomplete: 'off' });
    const img = el('img', { class: 'pic', alt: cap || role || 'Ảnh', src: picUrl(q, name, look ? { w: 1600, v: look } : { w: 0 }) }), wrong = el('div', { class: 'wrong' });
    img.onerror = () => { img.hidden = true; wrong.textContent = look ? 'Không vẽ lại được phần đã sửa trên ảnh này nên ảnh không vào file gửi khách. Bấm Sửa ảnh để làm lại.' : 'Không mở được ảnh này. File ảnh có thể chưa đồng bộ về máy.'; };
    const no = !!shut(), save = async () => {
      if (no) return true;
      const x = picNow(id, col, name) || l[k];
      if (text.value.trim() !== (x[2] || '')) { const r = await act('caption', { q, name, text: text.value.trim() }); if (!r.ok) return false; }
      if (inn.checked !== !!x[1]) { const r = await act('picture', { q, name, on: inn.checked }); if (!r.ok) return false; }
      return true;
    };
    inn.disabled = text.disabled = no;
    const go = (n) => async () => { if (await save()) pictureBox(id, T.ci.get(col), n); };
    const toDraw = async () => { if (await save()) { $('dlg').close(); pictureDraw(q, name, () => { const n = T && T.rows.has(id) && T.ci.has(col) ? (cellOf(rowOf(id), T.ci.get(col)).p || []).findIndex((x) => x[0] === name) : -1; if (n >= 0) pictureBox(id, T.ci.get(col), n); }); } };
    dialog('Ảnh kèm câu hỏi' + (l.length > 1 ? ', ' + (k + 1) + ' trên ' + l.length : ''), [img, wrong, look ? el('div', { class: 'box', text: 'Ảnh này đã sửa để gửi khách. Ảnh gốc vẫn còn trong dự án.' }) : null, role ? el('div', { class: 'mu', text: 'Loại ảnh: ' + role }) : null,
      el('div', { class: 'row' }, l.length > 1 ? [btn('Ảnh trước', go(k - 1), null, { disabled: k === 0 }), btn('Ảnh sau', go(k + 1), null, { disabled: k === l.length - 1 })] : null, now.client ? btn('Sửa ảnh', toDraw, null, { disabled: no, title: 'Cắt, khoanh, thêm mũi tên, ghi chữ, che' }) : null, look ? btn('Về ảnh gốc...', () => pictureBare(q, name, look), null, { disabled: no }) : null),
      el('label', { class: 'fld' }, 'Chú thích trong file', text), el('label', { class: 'ck' }, inn, 'Đưa ảnh này vào file')], no ? [] : [['Lưu ảnh', save]], no ? 'Đóng' : 'Hủy', false, true);
  }
  /** The table shows it at once, until Burp sends the rows again; {@code r} what Burp answered. */
  function picIs(q, name, r) {
    if (!T) return;
    const l = [];
    for (const [id, row] of T.rows) if (key(id) === q) for (let c = 0; c < T.cols.length; c++) if ((cellOf(row, c).p || []).some((p) => p[0] === name)) l.push([id, c, (x) => { x.p = x.p.map((p) => (p[0] === name ? [...p.slice(0, 5), r.look] : p)); }]);
    if (l.length) atOnce(l)(r);
  }
  const picLook = (q, name) => get('sheet-look', { id: design, q, n: name });
  /** @param back what to do when the picture is closed again */
  async function pictureDraw(q, name, back) {
    if (!now || !now.client || shut()) { toast(now && !now.client ? 'File nội bộ dùng ảnh gốc, chỉ ảnh gửi khách mới sửa được' : 'Chưa sửa ảnh được lúc này', true); return; }
    let had;
    try { had = await picLook(q, name); } catch (e) { toast('Chưa mở được ảnh: ' + e.message, true); return; }
    if (had.no) { toast(had.no, true); return; }
    drawer.open({ title: 'Sửa ảnh gửi khách' + (had.words ? ': ' + had.words : ''), src: picUrl(q, name, { w: 0, raw: 1 }), look: had.look, caption: had.words, where: 'Mọi file gửi khách có câu này. File nội bộ vẫn dùng ảnh gốc, ảnh gốc trong dự án không đổi.', back,
      save: async (look, words) => {
        const r = await act('pic-look', { q, name, look, was: had.sign }, true);
        if (!r.ok) return r;
        had.sign = r.look;
        picIs(q, name, r);
        if (words !== (had.words || '')) { const s = await act('caption', { q, name, text: words }, true); if (!s.ok) return s; }
        return r;
      } });
  }
  function pictureBare(q, name, look) {
    dialog('Dùng lại ảnh gốc cho file gửi khách?', ['Phần đã cắt, khoanh, ghi chữ và che trên ảnh này sẽ bỏ hết. Khách sẽ thấy nguyên ảnh gốc.'], [['Dùng lại ảnh gốc', async () => {
      const had = await picLook(q, name).catch(() => ({})), r = await act('pic-look', { q, name, look: null, was: look });
      if (!r.ok) return false;
      picIs(q, name, r);
      toast('Đã dùng lại ảnh gốc', false, had.look ? async () => { const b = await act('pic-look', { q, name, look: had.look, was: '' }); if (b.ok) { picIs(q, name, b); toast('Đã lấy lại ảnh đã sửa'); } } : null);
      return true;
    }]], 'Giữ ảnh đã sửa', true);
  }

  // ---------------------------------------------------------------- the file
  const small = (s) => s.charAt(0).toLowerCase() + s.slice(1);
  async function exportFile() {
    stopEdit(true);
    await line;
    for (let i = 0; i < 100 && now && now.busy; i++) { state(); await sleep(100); }
    if (!now || now.sealed) return;
    if (now.why) {
      const l = now.client && now.bads;
      dialog('Chưa xuất được file' + (now.client ? ' gửi khách' : ''), [now.why + (/[.?!]$/.test(now.why) ? '' : '.'), ...(l ? now.bad.slice(0, 6).map((f) => el('div', { class: 'mu', text: f.kind + (f.head ? ', cột ' + f.head : '') + ': ' + f.says })) : [])], l ? [['Che hết', () => act('cover', { all: true })], ['Tới ô đầu tiên', () => { firstBad(); }]] : [], 'Đóng');
      return;
    }
    dialog('Xuất ' + small(now.title || now.name) + '?', [now.size ? 'File có ' + (now.tabs.length > 1 ? now.tabs.length + ' sheet' : now.size) + (now.bytes ? ', nặng khoảng ' + now.bytes : '') + '.' : '', now.changes ? 'Bạn đã sửa: ' + now.changes + '.' : '', now.newer ? 'Dự án vừa có số liệu mới, file này vẫn theo số cũ.' : '',
      now.bads ? n0(now.bads) + ' chỗ giống email, token, IP hoặc mật khẩu còn nguyên trong file nội bộ này.' : '', 'File ghi vào thư mục báo cáo của dự án, chưa gửi đi đâu.'], [['Xuất file', async () => { const r = await act('export', {}, true); if (!r.ok) { say('Chưa xuất được file', r.note); return false; } card = true; now.job = { state: 'run', note: '', files: [] }; frame(); return true; }]], 'Xem lại');
  }
  function saveAs() {
    const i = el('input', { type: 'text', value: now.name + ' 2', autocomplete: 'off' });
    dialog('Lưu thành mẫu khác', [el('label', { class: 'fld' }, 'Tên mẫu', i), el('div', { class: 'mu', text: 'Mẫu giữ cột, tên cột, sheet và những gì bạn đã sửa. Mẫu cũ vẫn còn.' })], [['Lưu mẫu', () => act('save-as', { name: i.value.trim() }).then((r) => r.ok)]], 'Hủy');
    i.focus(); i.select();
  }
  const KEYS = [['Mũi tên, Tab, Enter', 'đi giữa các ô'], ['Shift + mũi tên', 'chọn nhiều ô'], ['F2 hoặc gõ luôn', 'sửa ô'], ['Alt+Enter', 'xuống dòng trong ô'], ['Esc', 'bỏ phần đang gõ'], ['Delete', 'xóa chữ trong ô'], ['Ctrl+C, Ctrl+X, Ctrl+V', 'chép, cắt, dán với Excel'], ['Ctrl+Z, Ctrl+Y', 'hoàn tác, làm lại'], ['Ctrl+B', 'in đậm'], ['Ctrl+F', 'tìm trong sheet'], ['Ctrl+A', 'chọn cả bảng'], ['Ctrl + mũi tên', 'tới đầu hoặc cuối bảng']];
  $('more').onclick = () => {
    if (!now) return;
    const p = $('more').getBoundingClientRect();
    menu(p.left - 60, p.bottom + 4, [item('Lưu thành mẫu khác...', saveAs), now.newer ? item('Lấy số liệu mới', () => act('reread')) : null, now.ordered && T && T.open ? item('Xếp dòng lại như trong dự án', () => act('usual-order')) : null,
      item('Về bảng có sẵn...', () => dialog('Bỏ mọi thay đổi của mẫu này?', ['Cột, tên cột, thứ tự, chữ và màu bạn đã sửa trong mẫu này về như lúc đầu. Bấm Hoàn tác để lấy lại.'], [['Về bảng có sẵn', () => act('reset')]], 'Hủy', true), '', 'red'), hr(),
      item('Phím tắt', () => dialog('Phím tắt', KEYS.map(([a, b]) => el('div', { class: 'kv' }, el('b', { text: a }), el('span', { class: 'mu', text: b }))))), item(document.documentElement.classList.contains('dark') ? 'Nền sáng' : 'Nền tối', () => theme(!document.documentElement.classList.contains('dark')))]);
  };
  function theme(dark) {
    document.documentElement.classList.toggle('dark', dark);
    try { localStorage.setItem('wcrawl-theme', dark ? 'dark' : 'light'); } catch (e) { /* private window */ }
  }

  // ---------------------------------------------------------------- buttons
  const on = (id, run) => { $(id).onclick = () => { stopEdit(true); focus(); run(); }; };
  on('undo', () => undo(false)); on('redo', () => undo(true)); on('insR', () => insRow(true)); on('insC', () => insCol(true)); on('delR', () => dropRows(!(vr.length && gone(vr[sel.r])))); on('hideC', hideCols);
  on('sheets', (e) => { const p = $('sheets').getBoundingClientRect(); sheetsMenu(p.left, p.top); });
  $('tabs').addEventListener('wheel', (e) => { if (!e.deltaX) { $('tabs').scrollLeft += e.deltaY; e.preventDefault(); } }, { passive: false });
  on('asc', () => sort(1)); on('desc', () => sort(-1)); on('freeze', freeze); on('wrap', () => look({ wrap: !every('w') })); on('export', exportFile);
  document.querySelectorAll('[data-tone]').forEach((b) => { b.onclick = () => { stopEdit(true); focus(); look(b.dataset.tone === 'b' ? { bold: !every('b') } : { tone: b.dataset.tone }); }; });
  $('find').oninput = () => { if (!T) return; view().find = $('find').value; layout(); $('view').scrollTop = 0; paint(); strips(); info(); };
  $('find').onkeydown = (e) => { if (e.key === 'Enter' || e.key === 'ArrowDown') { e.preventDefault(); focus(); pick(0, sel.c); } else if (e.key === 'Escape') { e.preventDefault(); $('find').value = ''; $('find').oninput(); focus(); } };
  $('show').onchange = () => { if (!T) return; view().show = $('show').value; layout(); $('view').scrollTop = 0; draw(true); focus(); };
  $('zoom').onchange = () => { zoom = +$('zoom').value; for (const x of ['head', 'rows']) $(x).style.zoom = zoom; gen++; draw(); focus(); try { localStorage.setItem('wcrawl-sheet-zoom', String(zoom)); } catch (e) { /* private window */ } };
  $('design').onchange = () => { stopEdit(true); const id = $('design').value; line.then(() => { location.hash = '#' + encodeURIComponent(id); }); };
  $('lang').onchange = () => { stopEdit(true); act('lang', { lang: $('lang').value }).then((r) => { if (!r.ok) $('lang').value = now.lang; }); };
  $('sideBtn').onclick = () => openSide(!$('side').classList.contains('open'));
  addEventListener('hashchange', start);
  addEventListener('resize', () => { gen++; later(); });
  document.addEventListener('visibilitychange', () => { if (!document.hidden && wake) wake(); });
  addEventListener('beforeunload', (e) => { stopEdit(true); if (waiting) e.preventDefault(); });

  let z = '', dark = null;
  try { z = localStorage.getItem('wcrawl-sheet-zoom'); dark = localStorage.getItem('wcrawl-theme'); } catch (e) { /* private window */ }
  document.documentElement.classList.toggle('dark', dark ? dark === 'dark' : matchMedia('(prefers-color-scheme: dark)').matches);
  if ([...$('zoom').options].some((o) => o.value === z)) { $('zoom').value = z; zoom = +z; for (const x of ['head', 'rows']) $(x).style.zoom = zoom; }
  document.fonts.ready.then(() => { signs[0].clear(); signs[1].clear(); high = new WeakMap(); if (T) { layout(); draw(); } });
  start();
  focus();
})();
