/* WCrawl: the frame of the pages in the browser: menu, top bar, reading from Burp, tables, dialogs. The pages themselves are in pages.js.
 * Plain JS, no build step, no outside requests. Every string from the tested site is put on the page with textContent (never as HTML). */
'use strict';
window.WCrawl = (() => {
  const POLL_MS = 2000, NARROW = 900, ROW = 30;
  const S = { route: 'tong-quan', args: [], sum: null, data: new Map(), wrong: null, tab: {}, sort: {}, top: false, q: '', lost: false, expired: false, busy: new Set(), late: false };

  // ------------------------------------------------------------------------------------------ making nodes
  const $ = (s) => document.querySelector(s);
  function el(tag, a, ...kids) {
    const e = document.createElement(tag);
    if (a) {
      for (const k of Object.keys(a)) {
        const v = a[k];
        if (v == null || v === false) continue;
        if (k === 'class') e.className = v;
        else if (k === 'text') e.textContent = String(v);
        else if (k === 'value' || k === 'checked') e[k] = v;
        else if (k.startsWith('on')) e.addEventListener(k.slice(2), v);
        else e.setAttribute(k, v === true ? '' : String(v));
      }
    }
    for (const c of kids.flat(4)) {
      if (c == null || c === false) continue;
      e.append(c instanceof Node ? c : document.createTextNode(String(c)));
    }
    return e;
  }
  const NS = 'http://www.w3.org/2000/svg';
  function icon(d, size) {
    const s = document.createElementNS(NS, 'svg');
    s.setAttribute('width', size || 16); s.setAttribute('height', size || 16); s.setAttribute('viewBox', '0 0 24 24');
    s.setAttribute('aria-hidden', 'true'); s.setAttribute('class', 'i');
    const p = document.createElementNS(NS, 'path'); p.setAttribute('d', d); s.append(p);
    return s;
  }
  const I = {
    home: 'M4 4h7v7H4zM13 4h7v4h-7zM13 10h7v10h-7zM4 13h7v7H4z', api: 'M4 5h16v14H4zM4 10h16M9 10v9',
    branch: 'M6 3v12M18 9a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 21a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM18 9c0 5-12 2-12 6',
    matrix: 'M4 4h16v16H4zM4 9.5h16M4 15h16M9.5 4v16M15 4v16', compare: 'M4 5h7v14H4zM13 5h7v14h-7zM6 9h3M15 9h3M6 13h3M15 13h3',
    bug: 'M12 8v5M12 16h.01M10.3 3.9L2.4 18a2 2 0 0 0 1.7 3h15.8a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z',
    user: 'M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4 21a8 8 0 0 1 16 0', wait: 'M6 3h12M6 21h12M7 3c0 5 10 5 10 9s-10 4-10 9M17 3c0 5-10 5-10 9s10 4 10 9',
    list: 'M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01', excel: 'M4 4h16v16H4zM4 10h16M4 15h16M10 4v16',
    server: 'M4 5h16v6H4zM4 13h16v6H4zM8 8h.01M8 16h.01', name: 'M4 20h4L19 9l-4-4L4 16zM13 7l4 4', log: 'M6 3h9l4 4v14H6zM9 12h7M9 16h7',
    cog: 'M5 6h14M5 12h14M5 18h14M9 4v4M15 10v4M8 16v4', close: 'M6 6l12 12M18 6L6 18', out: 'M14 4h6v6M20 4l-9 9M18 13v7H4V6h7', up: 'M12 20V5M6 11l6-6 6 6',
    swap: 'M7 4L3 8l4 4M3 8h14M17 12l4 4-4 4M21 16H7', down: 'M6 9l6 6 6-6', upper: 'M6 15l6-6 6 6',
    undo: 'M9 5L4 10l5 5M4 10h10a6 6 0 0 1 0 12h-3', talk: 'M4 5h16v11H10l-4 4v-4H4z'
  };
  const n0 = (v) => (typeof v === 'number' ? v : 0);
  const fmt = (v) => n0(v).toLocaleString('vi-VN');
  // the same rule as Text.percent: 100 only when nothing is missing
  const share = (part, all) => !(all > 0) || !(part > 0) ? 0 : part >= all ? 100 : Math.max(1, Math.min(99, Math.round(part * 100 / all)));
  const has = (...xs) => !S.q || xs.some((x) => x != null && String(x).toLowerCase().includes(S.q));
  const badge = (b, tip) => el('span', { class: 'badge t-' + (b.tone || 'no'), title: tip || null, text: b.label });
  const dot = (tone) => el('span', { class: 'dot d-' + tone });
  const METHODS = { GET: 'ok', POST: 'in', PUT: 'wa', PATCH: 'du', DELETE: 'ri' };
  const method = (m) => el('span', { class: 'm t-' + (METHODS[m] || 'no'), text: m || '', title: m && m.length > 7 ? m : null });
  const heading = (text, ...right) => el('div', { class: 'h2' }, el('h2', { text }), right);
  const path = (p) => el('span', { class: 'p', text: p || '' });
  const button = (label, onclick, look, more) => el('button', { type: 'button', class: 'btn' + (look ? ' ' + look : ''), onclick, ...more }, label);
  function empty(title, text, ...actions) {
    return el('div', { class: 'empty' }, el('b', { text: title }), text ? el('span', { text }) : null, actions.length ? el('div', { class: 'btns' }, actions) : null);
  }
  const chip = (label, on, onclick, n, tone, tip) => el('button', { type: 'button', class: 'chip', 'aria-pressed': String(!!on), title: tip || null, onclick, 'data-k': 'chip:' + label },
    tone ? dot(tone) : null, label, n == null ? null : el('b', { text: fmt(n) }));
  /** One of several ways to look: [[id, label, count, tone, tip]]. */
  const chips = (key, list) => list.map(([id, label, n, tone, tip]) => chip(label, tabOf(key, list[0][0]) === id, () => { S.tab[key] = id; fresh(); }, n, tone, tip));
  const seg = (list, cur, pick, name) => el('div', { class: 'seg', role: 'group', 'aria-label': name }, list.map(([id, label, tip]) =>
    el('button', { type: 'button', 'aria-pressed': String(cur === id), title: tip || null, 'data-k': 'seg:' + name + id, onclick: () => pick(id) }, label)));
  const check = (label, on, change, key) => el('label', { class: 'check' }, el('input', { type: 'checkbox', checked: on, 'data-k': key || label, onchange: (e) => change(e.target.checked) }), label);
  /** Other rows, or in another order: from the first one. */
  const fresh = () => { S.top = S.asked = true; render(); };
  const tabOf = (key, def) => S.tab[key] || def;
  const titleBar = (title, lead, ...right) => el('div', { class: 'ptitle' }, el('h1', { text: title }), lead ? el('div', { class: 'lead grow' }, lead) : el('span', { class: 'sp' }), right);
  const inBurp = (what, of, label, role) => button([icon(I.out, 14), label || 'Mở trong Burp'], () => act('open', { what, of: of == null ? '' : String(of), role: role || '' }), null, { 'data-k': 'burp:' + what + of });
  const loading = () => el('div', { class: 'page' }, el('div', { class: 'empty', role: 'status' }, el('span', { text: 'Đang đọc từ Burp...' })));

  // ------------------------------------------------------------------------------------------ tables
  /** The width a table can have: the page without what stands at the right. */
  function room(aside) {
    const w = $('#main').clientWidth;
    return Math.max(320, (aside && window.innerWidth > NARROW ? w - Math.min(480, Math.max(340, w * 0.32)) : w) - 12);
  }
  let later = null;
  /**
   * cols: [{t: title, w: width, grow: share of what is left, c: class, cell: (row) => node or text, by: (row) => what is sorted, tip: (row) => text, pin}].
   * o: {key, cols, rows, id: (row), open: (row), sel, empty, width}. Only what can be seen is made; the rest when one scrolls there.
   */
  function table(o) {
    const cols = o.cols.filter(Boolean);
    if (!o.rows.length) {
      return el('div', { class: 'tbox' }, S.q && !(o.all === 0) ? empty('Không có dòng nào khớp', 'Không dòng nào có "' + S.q + '".', button('Bỏ tìm', () => search(''))) : o.empty);
    }
    let rows = o.rows;
    const s = S.sort[o.key], by = s && cols.find((c) => c.t === s[0] && c.by);
    if (by) {
      rows = [...rows].map((r, i) => [by.by(r), i, r]).sort((a, b) => {
        const x = a[0], y = b[0];
        const d = x == null || x === '' ? (y == null || y === '' ? 0 : 1) : y == null || y === '' ? -1 : (typeof x === 'number' && typeof y === 'number' ? x - y : String(x).localeCompare(String(y), 'vi', { numeric: true })) * s[1];
        return d || a[1] - b[1];
      }).map((x) => x[2]);
    }
    const least = cols.reduce((a, c) => a + c.w, 0), shares = cols.reduce((a, c) => a + (c.grow || 0), 0);
    const width = o.width || room(false), wide = least <= width;
    const group = el('colgroup', null, cols.map((c) => { const e = el('col'); e.style.width = (wide && c.grow ? Math.floor(c.w + (width - least) * c.grow / shares) : c.w) + 'px'; return e; }));
    const head = el('tr', null, cols.map((c) => {
      const on = by === c;
      return el('th', { class: [c.c, !wide && c.pin ? 'pin' : ''].filter(Boolean).join(' ') || null, scope: 'col', title: c.about || null, 'aria-sort': on ? (s[1] > 0 ? 'ascending' : 'descending') : null },
        c.by ? el('button', { type: 'button', 'data-k': 'sort:' + c.t, onclick: () => { S.sort[o.key] = !on ? [c.t, 1] : s[1] > 0 ? [c.t, -1] : null; fresh(); } }, c.t) : c.t);
    }));
    const body = el('tbody'), gap = () => el('tr', { class: 'gap', 'aria-hidden': 'true' }, el('td', { colspan: cols.length })), above = gap(), below = gap();
    let from = 0, to = 0;
    const line = (r, i) => {
      const id = o.id ? o.id(r) : i, on = o.sel != null && o.sel === id, tr = el('tr', { class: [o.open ? 'click' : '', on ? 'sel' : ''].filter(Boolean).join(' ') || null, tabindex: o.open ? '0' : null, 'data-k': o.key + ':' + id, 'aria-selected': on ? 'true' : null, 'aria-rowindex': i + 2 });
      for (const c of cols) {
        const v = c.cell(r);
        tr.append(el('td', { class: [c.c, !wide && c.pin ? 'pin' : ''].filter(Boolean).join(' ') || null, title: c.tip ? c.tip(r) : typeof v === 'string' && v.length > 8 ? v : null }, v));
      }
      tr.row = r; tr.at = i;
      return tr;
    };
    /** The rows a..b are there, as many pixels as the others take stand above and below. */
    const show = (a, b) => {
      if (a >= to || b <= from) { for (let e = above.nextSibling; e !== below;) { const n = e.nextSibling; e.remove(); e = n; } from = to = a; }
      while (from < a) { above.nextSibling.remove(); from++; }
      while (to > b) { below.previousSibling.remove(); to--; }
      if (from > a) { const f = document.createDocumentFragment(); for (let i = a; i < from; i++) f.append(line(rows[i], i)); above.after(f); from = a; }
      if (to < b) { const f = document.createDocumentFragment(); for (let i = to; i < b; i++) f.append(line(rows[i], i)); below.before(f); to = b; }
      above.firstChild.style.height = from * ROW + 'px'; above.hidden = !from;
      below.firstChild.style.height = (rows.length - to) * ROW + 'px'; below.hidden = to === rows.length;
    };
    body.append(above, below);
    show(0, o.flow ? rows.length : Math.min(rows.length, 40));
    const t = el('table', { 'aria-rowcount': rows.length + 1 }, group, el('thead', null, head), body), box = el('div', { class: 'tbox' + (o.flow ? ' flow' : ''), 'data-s': o.key }, t);
    if (!wide) t.style.minWidth = least + 'px';
    const fill = () => { if (!o.flow) { const a = Math.max(0, Math.floor(box.scrollTop / ROW) - 15); show(Math.min(a, Math.max(0, rows.length - 40)), Math.min(rows.length, Math.max(40, a + Math.ceil(box.clientHeight / ROW) + 30))); } };
    box.addEventListener('scroll', fill, { passive: true });
    if (o.open) {
      const go = (e) => { const tr = e.target.closest('tr'); if (tr && tr.row && !e.target.closest('a,button,input')) o.open(tr.row); };
      body.addEventListener('click', (e) => { if (getSelection().isCollapsed) go(e); });
      body.addEventListener('keydown', (e) => {
        const tr = e.target.closest('tr');
        if (e.target !== tr) return;
        if (e.key === 'Enter') go(e);
        else if (['ArrowDown', 'ArrowUp', 'PageDown', 'PageUp', 'Home', 'End'].includes(e.key)) {
          e.preventDefault();
          const page = Math.max(1, Math.floor(box.clientHeight / ROW) - 2), i = Math.max(0, Math.min(rows.length - 1, e.key === 'Home' ? 0 : e.key === 'End' ? rows.length - 1 : tr.at + { ArrowDown: 1, ArrowUp: -1, PageDown: page, PageUp: -page }[e.key]));
          // the row is under the head, which stays
          if (i * ROW < box.scrollTop) box.scrollTop = i * ROW; else if ((i + 2) * ROW > box.scrollTop + box.clientHeight) box.scrollTop = (i + 2) * ROW - box.clientHeight;
          fill();
          const next = [...body.children].find((x) => x.at === i);
          if (next) next.focus({ preventScroll: true });
        }
      });
    }
    box.fill = fill;
    box.rows = rows;                                         // in the order they stand
    /** The same lines, some of them changed: each stays where it is, and one that is typed in is left alone. */
    box.renew = (by) => {
      rows = box.rows = rows.map((r) => by.get(o.id(r)) || r);
      for (const tr of [...body.children]) {
        const r = tr.row && rows[tr.at];
        if (!r || r === tr.row) continue;
        if (tr.contains(document.activeElement) && document.activeElement !== tr) tr.row = r; else { const f = tr === document.activeElement, n = line(r, tr.at); tr.replaceWith(n); if (f) n.focus({ preventScroll: true }); }
      }
    };
    return box;
  }

  // ------------------------------------------------------------------------------------------ messages and dialogs
  /** @param undo null, or what "Hoàn tác" does */
  function toast(text, bad, undo) {
    const t = $('#toast');
    t.replaceChildren(el('span', { text }), undo ? el('button', { type: 'button', onclick: () => { t.classList.remove('show'); undo(); } }, 'Hoàn tác') : '');
    t.className = 'toast show' + (bad ? ' bad' : '');
    clearTimeout(later);
    later = setTimeout(() => t.classList.remove('show'), undo ? 12000 : bad ? 7000 : 3500);
  }
  /** @param buttons the last one is the main one; a function that returns false keeps the dialog open */
  function dialog(title, body, buttons) {
    const d = $('#dlg'), was = document.activeElement;
    const shut = () => { if (d.open) d.close(); };
    d.replaceChildren(el('div', { class: 'dhead' }, el('h2', { id: 'dlgT', text: title }), el('button', { type: 'button', class: 'iconbtn', 'aria-label': 'Đóng', onclick: shut }, icon(I.close, 14))),
      el('form', { class: 'dbody', id: 'dlgF', novalidate: true, onsubmit: (e) => { e.preventDefault(); const m = d.querySelector('.dfoot .btn:last-child'); if (m && !m.disabled) m.click(); } }, body),
      el('div', { class: 'dfoot' }, buttons.map(([label, run, look]) => button(label, async (e) => {
        const b = e.currentTarget;
        b.disabled = true;
        try { if (!run || await run() !== false) shut(); } finally { b.disabled = false; }
      }, look))));
    d.onclose = () => { d.replaceChildren(); if (was && was.isConnected) was.focus(); };
    d.showModal();
    const first = d.querySelector('.dbody input,.dbody select,.dbody textarea');
    if (first) first.focus();
    return { close: shut };
  }
  const field = (label, input, hint) => el('label', { class: 'fld' }, el('span', { text: label }), input, hint ? el('small', { text: hint }) : null);

  // ------------------------------------------------------------------------------------------ talking to Burp
  const have = new Map();
  /** The same object as before when nothing has changed: Burp then sends nothing. */
  async function get(what, q) {
    const key = what + (q ? '?' + new URLSearchParams(q) : ''), old = have.get(key);
    const r = await fetch('/api/' + key, { credentials: 'same-origin', cache: 'no-store', headers: old && old.tag ? { 'If-None-Match': old.tag } : {} });
    if (r.status === 304 && old) return old.v;
    if (r.status === 401) { S.expired = true; throw new Error('401'); }
    const text = await r.text();
    if (!r.ok) { const e = new Error(said(text, r.status)); e.status = r.status; throw e; }
    const v = JSON.parse(text);
    have.delete(key); have.set(key, { tag: r.headers.get('ETag'), v });
    if (have.size > 40) have.delete(have.keys().next().value);
    return v;
  }
  async function post(what, body) {
    let r;
    try {
      r = await fetch('/api/' + what, { method: 'POST', credentials: 'same-origin', cache: 'no-store', headers: { 'Content-Type': 'application/json', 'X-WCrawl': '1' }, body: JSON.stringify(body || {}) });
    } catch (e) { throw new Error('Không nối được với Burp, chưa làm gì cả. Kiểm tra Burp rồi bấm lại.'); }
    if (r.status === 401) { S.expired = true; drawFrame(); throw new Error('Phiên của trang này đã hết. Mở lại từ Burp.'); }
    const text = await r.text();
    if (!r.ok) throw new Error(said(text, r.status));
    return JSON.parse(text);
  }
  function said(text, code) {
    try { return JSON.parse(text).error || ('Lỗi ' + code); } catch (e) { return 'Lỗi ' + code; }
  }
  /** Does it, says how it went, reads again. Null when it went wrong. */
  async function act(what, body) {
    const key = what + JSON.stringify(body);
    if (S.busy.has(key)) return null;
    S.busy.add(key);
    let r = null;
    try {
      r = await post(what, body);
      if (r.note) toast(r.note, !r.ok, r.undo ? () => act('undo', { no: r.undo }) : null);
    } catch (e) { toast(e.message, true); }
    S.busy.delete(key);
    await refresh(true);
    return r && r.ok ? r : null;
  }

  // ------------------------------------------------------------------------------------------ pages
  const AREAS = ['', 'Thu thập', 'Phân quyền', 'Hộp việc', 'Dự án', 'Cài đặt'], pages = new Map();
  /** def: {area, name, icon, at, count, hot, reads: (args) => [[key, what, query]], draw: (data by key, args) => nodes, around: () => draws what is not typed in, tip, href}. */
  function page(id, def) { pages.set(id, def); }
  const known = (id) => pages.has(id) && !pages.get(id).href;

  function drawMenu() {
    const s = S.sum, slim = document.documentElement.classList.contains('slim');
    $('#nav').replaceChildren(...AREAS.map((area) => [area, [...pages].filter(([, d]) => d.area === area).sort((a, b) => a[1].at - b[1].at)]).filter(([, l]) => l.length).map(([area, l]) => el('div', null,
      area ? el('div', { class: 'nav-group', text: area }) : null,
      l.map(([id, d]) => {
        const c = s && d.count ? d.count(s) : null;
        return el('a', { class: 'nav-item', href: d.href || '#/' + id, 'data-k': 'nav:' + id, 'aria-current': S.route === id ? 'page' : null, title: slim ? d.name + (c ? ' (' + fmt(c) + ')' : '') : null, 'aria-label': c ? d.name + ', ' + fmt(c) : null, onclick: () => closeMenu() },
          icon(I[d.icon]), el('span', { class: 'grow', text: d.name }), c && (d.hot || !slim) ? el('span', { class: 'count' + (d.hot ? ' hot' : ''), text: slim && c > 99 ? '99+' : fmt(c) }) : null);
      }))));
  }

  function drawFrame() {
    const s = S.sum, d = pages.get(S.route), banner = $('#banner'), off = S.lost || S.expired;
    document.title = (d ? d.name : 'Tổng quan') + ' - WCrawl';
    banner.hidden = !off;
    banner.textContent = S.expired ? 'Trang này không còn nối với Burp: extension đã được nạp lại. Trong Burp, bấm Mở bản web để mở trang mới.' : S.lost ? 'Mất kết nối với Burp, đang thử lại. Số liệu dưới đây có thể cũ.' : '';
    $('#linkDot').className = 'dot ' + (off ? 'off' : 'on');
    $('#linkText').textContent = off ? 'Mất kết nối Burp' : 'Đã nối với Burp';
    if (!s) return;
    $('#brandSub').textContent = 'Bản ' + s.version;
    $('#crumb').title = s.branch; $('#crumb').replaceChildren('Nhánh đang crawl ', el('b', { text: s.branch }));
    const cap = $('#capBtn');
    cap.setAttribute('aria-checked', String(!!s.capture));
    cap.title = s.capture ? 'API mới vào nhánh ' + s.branch + '. Bấm để tắt.' : 'API mới không được giữ lại. Bấm để bật.';
    $('#capText').textContent = s.capture ? 'Đang bắt' : 'Đã tắt bắt';
    $('#heldText').textContent = s.held ? fmt(s.held) + ' request chờ bạn' : s.gate.on ? s.gate.says : 'Đang tắt';
    $('#heldPill').className = 'pill' + (s.held ? ' alert' : '');
    $('#heldPill').title = s.gate.tip;
    $('#accText').textContent = s.account; $('#accText').title = s.account;
    const f = document.activeElement && document.activeElement.getAttribute('data-k');
    drawMenu();
    if (f && f.startsWith('nav:')) { const again = $('#nav').querySelector('[data-k="' + CSS.escape(f) + '"]'); if (again) again.focus(); }
  }

  /** Somebody is marking text or typing here: a new drawing would take it away. */
  const inUse = () => {
    const main = $('#main'), a = document.activeElement, x = getSelection();
    return x && !x.isCollapsed && main.contains(x.anchorNode) || a && main.contains(a) && a.matches('select,textarea,input:not([type=checkbox])');
  };
  /** @param poll nobody pressed anything: may wait */
  function render(poll) {
    drawFrame();
    if (poll === true && (S.down || !S.asked && inUse())) {
      S.late = true;
      // somebody types from line to line: what stands around it is shown as it is now
      const l = pages.get(S.route);
      if (l && l.around && !S.down && !S.wrong) l.around();
      return;
    }
    S.late = false;
    const main = $('#main'), a = document.activeElement, mine = a && main.contains(a), f = mine ? a.getAttribute('data-k') : null;
    const caret = f && 'selectionStart' in a && a.type !== 'checkbox' ? [a.selectionStart, a.selectionEnd] : null;
    const at = new Map([...main.querySelectorAll(S.top ? '.aside [data-s]' : '[data-s]')].map((e) => [e.dataset.s, [e.scrollTop, e.scrollLeft]])), open = new Set([...main.querySelectorAll('details[open]')].map((e) => e.dataset.k));
    const d = pages.get(S.route), data = {};
    let whole = true, here = true;
    for (const [key, what, q] of d.reads ? d.reads(S.args) : []) {
      data[key] = S.data.get(what + (q ? '?' + new URLSearchParams(q) : ''));
      here = here && data[key] !== undefined;
      whole = whole && (data[key] !== undefined || key.startsWith('one'));
    }
    if (here) S.asked = false;
    let out;
    if (S.wrong) out = el('div', { class: 'page' }, empty('Chưa đọc được trang này', S.wrong, button('Thử lại', () => refresh(true), 'pri')));
    else if (!whole || !S.sum) out = loading();
    else out = d.draw(data, S.args);
    out = [out].flat().filter(Boolean);
    main.classList.toggle('has-aside', out.some((e) => e.classList.contains('aside')));
    main.replaceChildren(...out);
    for (const e of main.querySelectorAll('details')) if (open.has(e.dataset.k)) e.open = true;
    for (const e of main.querySelectorAll('[data-s]')) {
      const p = at.get(e.dataset.s);
      if (p) { e.scrollTop = p[0]; e.scrollLeft = p[1]; }
      if (e.fill) e.fill();
    }
    if (f) {
      const again = main.querySelector('[data-k="' + CSS.escape(f) + '"]');
      if (again) { again.focus({ preventScroll: true }); if (caret && again.setSelectionRange) again.setSelectionRange(...caret); }
    }
    S.top = false;
    ticks();
  }

  // ------------------------------------------------------------------------------------------ reading again and again
  let timer = null, reading = false, again = false;
  async function refresh(force) {
    if (reading) { if (force) again = true; return; }
    reading = true;
    let changed = force === true && S.late, wrong = null;
    try {
      const s = await get('summary');
      if (s !== S.sum) { S.sum = s; changed = true; }
      // the user may go to another page while this one is being read
      const d = pages.get(S.route);
      for (const [, what, q] of d.reads ? d.reads(S.args) : []) {
        const key = what + (q ? '?' + new URLSearchParams(q) : '');
        let v;
        try { v = await get(what, q); } catch (e) {
          if (e.status !== 404) throw e;
          v = null;                                        // it is not there any more
        }
        if (!S.data.has(key) || v !== S.data.get(key)) { S.data.delete(key); S.data.set(key, v); changed = true; if (S.data.size > 40) S.data.delete(S.data.keys().next().value); }
      }
      if (S.lost) { S.lost = false; changed = true; }
    } catch (e) {
      if (e.status) wrong = e.message;
      else if (S.expired || !S.lost) { S.lost = !S.expired; changed = true; }
    }
    if (wrong !== S.wrong) { S.wrong = wrong; changed = true; }
    reading = false;
    if (changed) render(true); else drawFrame();
    if (again) { again = false; await refresh(false); }
  }
  function loop() {
    clearTimeout(timer);
    timer = setTimeout(async () => { if (!document.hidden && !S.expired) await refresh(false); loop(); }, S.quick ? 700 : POLL_MS);
  }

  function route() {
    const [id, ...args] = location.hash.replace(/^#\/?/, '').split('/').map((x) => { try { return decodeURIComponent(x); } catch (e) { return x; } });
    const r = known(id) ? id : 'tong-quan';
    if (r !== S.route) { S.top = true; S.wrong = null; if (!S.keep) search('', true); }
    S.keep = false;
    S.route = r;
    S.quick = false;                                       // a page may ask to be read more often
    S.args = args;
    S.asked = true;                                        // what one went to is shown when it is here, whatever has the focus
    render();
    refresh(true);
  }
  const go = (...parts) => { location.hash = '#/' + parts.map((x) => encodeURIComponent(x)).join('/'); };
  /** @param quiet the page is drawn by the caller */
  function search(text, quiet) {
    $('#q').value = text;
    S.q = text.trim().toLowerCase();
    S.top = true;
    if (!quiet) render();
  }

  /** What counts down is written anew every second, nothing else is drawn. */
  function ticks() {
    for (const e of document.querySelectorAll('[data-until]')) {
      const s = Math.max(0, Math.round((Number(e.dataset.until) - Date.now()) / 1000));
      e.textContent = s ? 'còn ' + Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0') : 'hết giờ chờ';
    }
  }

  // ------------------------------------------------------------------------------------------ frame
  const keep = (k, v) => { try { localStorage.setItem(k, v); } catch (e) { /* private window */ } };
  const kept = (k) => { try { return localStorage.getItem(k); } catch (e) { return null; } };
  const root = document.documentElement;
  function closeMenu() {
    $('#side').classList.remove('open');
    $('#menuBtn').setAttribute('aria-expanded', 'false');
  }
  function slim() {
    const on = kept('wcrawl-slim') === '1' && window.innerWidth > NARROW, b = $('#slimBtn');
    root.classList.toggle('slim', on);
    b.title = on ? 'Mở rộng menu: hiện lại tên' : 'Thu gọn menu: chỉ còn icon, thêm chỗ cho bảng';
    b.setAttribute('aria-label', on ? 'Mở rộng menu' : 'Thu gọn menu');
  }

  function init() {
    const st = kept('wcrawl-theme');
    root.classList.toggle('dark', st ? st === 'dark' : window.matchMedia('(prefers-color-scheme: dark)').matches);
    slim();
    $('#themeBtn').addEventListener('click', () => keep('wcrawl-theme', root.classList.toggle('dark') ? 'dark' : 'light'));
    $('#slimBtn').addEventListener('click', () => { keep('wcrawl-slim', root.classList.contains('slim') ? '0' : '1'); slim(); render(); });
    $('#menuBtn').addEventListener('click', () => $('#menuBtn').setAttribute('aria-expanded', String($('#side').classList.toggle('open'))));
    $('#capBtn').addEventListener('click', () => { if (S.sum) act('capture', { on: !S.sum.capture }); });
    const q = $('#q');
    q.addEventListener('input', () => { S.q = q.value.trim().toLowerCase(); fresh(); });
    document.addEventListener('click', (e) => { if ($('#side').classList.contains('open') && !e.target.closest('#side,#menuBtn')) closeMenu(); });
    document.addEventListener('keydown', (e) => {
      if ((e.ctrlKey || e.metaKey) && !e.altKey && (e.key === 'k' || e.key === 'K' || e.key === 'f' || e.key === 'F') && !$('#dlg').open) { e.preventDefault(); q.focus(); q.select(); }
      else if (e.key === 'Escape' && !$('#dlg').open) {
        const d = pages.get(S.route);
        if ($('#side').classList.contains('open')) closeMenu();
        else if (document.activeElement === q && q.value) search('');
        else if (d && d.escape) d.escape(S.args);
      }
    });
    document.addEventListener('selectionchange', () => { if (S.late && !inUse()) render(); });
    // what is under the mouse stays there until the click is done
    const up = () => { S.down = false; setTimeout(() => { if (S.late && !inUse()) render(); }); };
    document.addEventListener('pointerdown', () => { S.down = true; }, true);
    for (const t of ['pointerup', 'pointercancel', 'dragend']) document.addEventListener(t, up, true);
    window.addEventListener('blur', up);
    document.addEventListener('focusout', () => setTimeout(() => { if (S.late && !S.down && !inUse()) render(); }));
    document.addEventListener('visibilitychange', () => { if (!document.hidden) refresh(true); });
    window.addEventListener('hashchange', route);
    let w = 0;
    new ResizeObserver(() => requestAnimationFrame(() => { const n = $('#main').clientWidth; if (n !== w) { w = n; slim(); if (S.sum) render(); } })).observe($('#main'));
    setInterval(ticks, 1000);
    route();
    loop();
  }
  document.addEventListener('DOMContentLoaded', init);              // the pages are there by then

  return { S, I, $, el, icon, fmt, share, has, badge, dot, method, path, button, empty, chip, chips, seg, check, heading, tabOf, titleBar, inBurp, room, table, toast, dialog, field, get, post, act, page, known, render, fresh, refresh, search, go, kept, keep };
})();
