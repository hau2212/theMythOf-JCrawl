/* WCrawl web UI (beta). Plain JS, no build step, no external requests.
 * Every string from the tested site is put on the page with textContent (never innerHTML). */
'use strict';
(() => {
  const POLL_MS = 2000;
  const S = { route: 'tong-quan', arg: null, sum: null, data: {}, raw: {}, tab: {}, q: '', detail: null, detailRaw: '',
    lost: false, expired: false, remember: false, busy: new Set() };

  // ------------------------------------------------------------------------------------------ helpers
  const $ = (s) => document.querySelector(s);
  function el(tag, a, ...kids) {
    const e = document.createElement(tag);
    if (a) {
      for (const k of Object.keys(a)) {
        const v = a[k];
        if (v == null || v === false) continue;
        if (k === 'class') e.className = v;
        else if (k === 'text') e.textContent = String(v);
        else if (k.startsWith('on')) e.addEventListener(k.slice(2), v);
        else e.setAttribute(k, v === true ? '' : String(v));
      }
    }
    for (const c of kids.flat(3)) {
      if (c == null || c === false) continue;
      e.append(c instanceof Node ? c : document.createTextNode(String(c)));
    }
    return e;
  }
  const NS = 'http://www.w3.org/2000/svg';
  function icon(d) {
    const s = document.createElementNS(NS, 'svg');
    s.setAttribute('width', '16'); s.setAttribute('height', '16'); s.setAttribute('viewBox', '0 0 24 24');
    s.setAttribute('aria-hidden', 'true');
    const p = document.createElementNS(NS, 'path'); p.setAttribute('d', d); s.append(p);
    return s;
  }
  const n0 = (v) => (typeof v === 'number' ? v : 0);
  // the same rule as Text.percent: 100 only when nothing is missing
  const share = (part, all) => !(all > 0) || !(part > 0) ? 0 : part >= all ? 100 : Math.max(1, Math.min(99, Math.round(part * 100 / all)));
  const fmt = (v) => n0(v).toLocaleString('vi-VN');
  const has = (q, ...xs) => !q || xs.some((x) => x != null && String(x).toLowerCase().includes(q));
  const badge = (b) => el('span', { class: 'badge t-' + (b && b.tone ? b.tone : 'na'), title: b && b.hint ? b.hint : null, text: b ? b.label : 'Chưa test' });
  const method = (m) => el('span', { class: 'm', text: m || '' });
  const path = (p) => el('span', { class: 'p', title: p || null, text: p || '' });
  function time(ms) {
    if (!ms) return '';
    const d = new Date(ms);
    const p2 = (x) => String(x).padStart(2, '0');
    return p2(d.getHours()) + ':' + p2(d.getMinutes()) + ' ' + p2(d.getDate()) + '/' + p2(d.getMonth() + 1);
  }
  function empty(title, text, action) {
    return el('div', { class: 'empty' }, el('b', { text: title }), text, action ? el('div', { class: 'btns' }, action) : null);
  }
  function tabs(key, list) {
    const cur = S.tab[key] || list[0][0];
    return el('div', { class: 'tabs', role: 'tablist' }, list.map(([id, name, count]) =>
      el('button', { class: 'tab', role: 'tab', 'aria-selected': String(cur === id), 'data-k': key + ':' + id,
        onclick: () => { S.tab[key] = id; render(); } }, name, count == null ? null : el('span', { class: 'c', text: fmt(count) }))));
  }
  const tabOf = (key, def) => S.tab[key] || def;
  function table(head, rows, opts = {}) {
    if (!rows.length) return el('div', { class: 'card tablewrap' }, opts.empty || empty('Không có dòng nào', S.q ? 'Không dòng nào khớp "' + S.q + '". Xóa ô tìm để xem tất cả.' : ''));
    return el('div', { class: 'card tablewrap' },
      el('table', null,
        el('thead', null, el('tr', null, head.map((h) => el('th', { class: h.c || null, text: h.t || h })))),
        el('tbody', null, rows)),
      opts.foot ? el('div', { class: 'foot' }, opts.foot) : null);
  }
  function toast(text, bad) {
    const t = $('#toast');
    t.textContent = text;
    t.className = 'toast show' + (bad ? ' bad' : '');
    clearTimeout(toast.h);
    toast.h = setTimeout(() => { t.className = 'toast' + (bad ? ' bad' : ''); }, 3200);
  }

  // ------------------------------------------------------------------------------------------ network
  async function get(what, q) {
    const r = await fetch('/api/' + what + (q ? '?' + new URLSearchParams(q) : ''), { credentials: 'same-origin', cache: 'no-store' });
    if (r.status === 401) { S.expired = true; throw new Error('401'); }
    const text = await r.text();
    if (!r.ok) throw new Error(safeError(text, r.status));
    return text;
  }
  async function post(what, body) {
    const r = await fetch('/api/' + what, { method: 'POST', credentials: 'same-origin', cache: 'no-store',
      headers: { 'Content-Type': 'application/json', 'X-WCrawl': '1' }, body: JSON.stringify(body || {}) });
    if (r.status === 401) { S.expired = true; throw new Error('Phiên đã hết. Mở lại từ Burp.'); }
    const text = await r.text();
    if (!r.ok) throw new Error(safeError(text, r.status));
    return JSON.parse(text);
  }
  function safeError(text, code) {
    try { return JSON.parse(text).error || ('Lỗi ' + code); } catch (e) { return 'Lỗi ' + code; }
  }

  // ------------------------------------------------------------------------------------------ navigation
  const I = {
    home: 'M4 4h7v7H4zM13 4h7v4h-7zM13 10h7v10h-7zM4 13h7v7H4z',
    api: 'M8 6l-5 6 5 6M16 6l5 6-5 6',
    branch: 'M6 3v12M18 9a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 21a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM18 9c0 5-12 2-12 6',
    shield: 'M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z',
    bug: 'M12 8v5M12 16h.01M10.3 3.9L2.4 18a2 2 0 0 0 1.7 3h15.8a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z',
    user: 'M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4 21a8 8 0 0 1 16 0',
    inbox: 'M4 13l3-8h10l3 8v6H4zM4 13h5l1 2h4l1-2h5',
    excel: 'M4 4h16v16H4zM4 10h16M4 15h16M10 4v16',
    server: 'M4 5h16v6H4zM4 13h16v6H4zM8 8h.01M8 16h.01',
    log: 'M6 3h9l4 4v14H6zM9 12h7M9 16h7',
    cog: 'M5 6h14M5 12h14M5 18h14M9 4v4M15 10v4M8 16v4'
  };
  const PAGES = [
    ['', [['tong-quan', 'Tổng quan', I.home, null]]],
    ['Crawl', [['api', 'API', I.api, (s) => s.counts.apis], ['nhanh', 'Nhánh', I.branch, (s) => s.counts.branches]]],
    ['Kiểm tra', [['phan-quyen', 'Phân quyền', I.shield, (s) => s.counts.risk + s.counts.bad || null],
      ['loi', 'Lỗi', I.bug, (s) => s.counts.bugs || null], ['vai-tro', 'Vai trò', I.user, (s) => s.counts.roles]]],
    ['Việc', [['cho-xu-ly', 'Chờ xử lý', I.inbox, (s) => s.counts.inbox || null, true]]],
    ['Dự án', [['excel', 'Excel', I.excel, null], ['server', 'Server', I.server, null]]],
    ['Hệ thống', [['nhat-ky', 'Nhật ký', I.log, null], ['cai-dat', 'Cài đặt', I.cog, null]]]
  ];
  const DATA = { 'tong-quan': null, api: 'apis', nhanh: 'branches', 'phan-quyen': 'matrix', loi: 'bugs', 'vai-tro': 'roles',
    'cho-xu-ly': 'inbox', excel: 'excel', server: 'server', 'nhat-ky': 'log', 'cai-dat': 'settings' };
  function pageInfo(id) {
    for (const [group, items] of PAGES) for (const it of items) if (it[0] === id) return { group, name: it[1] };
    return { group: '', name: 'Tổng quan' };
  }

  function drawNav() {
    const box = $('#nav');
    const s = S.sum;
    box.replaceChildren(...PAGES.map(([group, items]) => el('div', null,
      group ? el('div', { class: 'nav-group', text: group }) : null,
      items.map(([id, name, ic, count, hot]) => {
        const c = s && count ? count(s) : null;
        return el('a', { class: 'nav-item', href: '#/' + id, 'aria-current': S.route === id ? 'page' : null,
          onclick: () => closeMenu() }, icon(ic), el('span', { class: 'grow', text: name }),
          c ? el('span', { class: 'count' + (hot ? ' hot' : ''), text: fmt(c) }) : null);
      }))));
  }

  function drawChrome() {
    const s = S.sum;
    const info = pageInfo(S.route);
    const crumb = $('#crumb');
    crumb.replaceChildren(...(info.group ? [info.group, el('span', { class: 'sep', text: '/' })] : []), el('b', { text: info.name }));
    document.title = info.name + ' - WCrawl';
    const banner = $('#banner');
    if (S.expired) {
      banner.hidden = false;
      banner.textContent = 'Phiên đã hết hoặc Burp đã mở lại extension. Trong Burp bấm "Mở bản web (beta)" để mở lại trang này.';
    } else if (S.lost) {
      banner.hidden = false;
      banner.textContent = 'Mất kết nối với Burp. Đang thử lại, dữ liệu dưới đây có thể cũ.';
    } else {
      banner.hidden = true;
    }
    $('#linkDot').className = 'dot ' + (S.lost || S.expired ? 'off' : 'on');
    $('#linkText').textContent = S.lost || S.expired ? 'Mất kết nối Burp' : 'Burp đã kết nối';
    if (!s) return;
    $('#brandSub').textContent = 'Bản web beta ' + s.version;
    const cap = $('#capBtn');
    cap.setAttribute('aria-checked', String(!!s.capture));
    cap.title = s.capture ? 'Đang ghi API mới vào nhánh: ' + s.branch : 'Đang tắt: API mới không được ghi';
    $('#heldText').textContent = s.held ? s.held + ' đang chờ' : 'Hỏi trước';
    $('#heldPill').className = 'pill' + (s.held ? ' alert' : '');
    $('#accText').textContent = s.account;
    drawNav();
  }

  // ------------------------------------------------------------------------------------------ pages
  function kpi(value, label, sub, href, warn) {
    const kids = [el('div', { class: 'v', text: value }), el('div', { class: 'l', text: label }), sub ? el('div', { class: 's', text: sub }) : null];
    const cls = 'card kpi' + (warn ? ' warn' : '');
    return href ? el('a', { class: cls, href }, kids) : el('div', { class: cls }, kids);
  }
  function todo(n, title, hint, href, action) {
    return el('div', { class: 'todo' }, el('span', { class: 'n' + (n ? '' : ' zero'), text: fmt(n) }),
      el('div', { class: 'grow' }, el('div', { text: title }), el('div', { class: 'h', text: hint })),
      el('a', { class: 'btn sm', href }, action));
  }

  function pageHome() {
    const s = S.sum;
    if (!s) return [el('h1', { text: 'Tổng quan' }), el('p', { class: 'lead', text: 'Đang tải...' })];
    const c = s.counts;
    const pct = share(s.excel.covered, s.excel.rows);
    return [
      el('div', { class: 'head' }, el('div', { class: 't' }, el('h1', { text: 'Tổng quan' }),
        el('div', { class: 'lead' }, 'Nhánh hiện tại: ', el('b', { text: s.branch }), s.capture ? '. Đang ghi API mới vào nhánh này.' : '. Ghi API đang tắt.'))),
      el('div', { class: 'kpis' },
        kpi(fmt(c.apis), 'API đã ghi', fmt(c.branches) + ' nhánh', '#/api'),
        kpi(fmt(c.tested) + ' / ' + fmt(c.apis), 'Đã test quyền', c.apis ? share(c.tested, c.apis) + '% số API' : null, '#/api'),
        kpi(fmt(c.risk), 'Nghi lỗi', 'Vai trò không thấy nhưng gọi được', '#/phan-quyen', c.risk > 0),
        kpi(fmt(c.bad), 'Lỗi quyền', 'Sai với quyền mong đợi', '#/phan-quyen', c.bad > 0),
        kpi(fmt(c.bugs), 'Lỗi mở', 'Đã ghi, chưa đóng', '#/loi', c.bugs > 0),
        kpi(s.excel.loaded ? fmt(s.excel.covered) + ' / ' + fmt(s.excel.rows) : 'Chưa nạp', 'Dòng Excel đã gặp', s.excel.loaded ? pct + '%' : null, '#/excel')),
      el('div', { class: 'grid2' },
        el('div', null, el('h2', { text: 'Cần làm ngay' }), el('div', { class: 'card' },
          todo(s.held, 'Đang chặn', 'Request đang chờ bạn ở Proxy (tối đa ' + s.heldWait + ' phút)', '#/cho-xu-ly', 'Xử lý'),
          todo(c.newApis, 'Chưa xếp nhánh', 'API mới chờ xác nhận nhánh', '#/cho-xu-ly', 'Xem'),
          todo(s.pushWaiting, 'Chờ đẩy', 'Tự đẩy đang hỏi bạn: Đẩy hay Bỏ qua', '#/cho-xu-ly', 'Xem'),
          todo(s.server.missing, 'Thiếu trên server', 'API có ở đây mà round trên server chưa có', '#/server', 'Mở Server'),
          todo(c.bugs, 'Lỗi mở', 'Lỗi đã ghi, chưa sửa hoặc chưa đóng', '#/loi', 'Mở Lỗi'))),
        el('div', null, el('h2', { text: 'Trạng thái' }), el('div', { class: 'card kpi' },
          el('dl', { class: 'kv' },
            el('dt', { text: 'Ghi API' }), el('dd', null, badge({ label: s.capture ? 'Đang bật' : 'Đang tắt', tone: s.capture ? 'ok' : 'no' })),
            el('dt', { text: 'Tài khoản' }), el('dd', { text: s.account }),
            el('dt', { text: 'Server' }), el('dd', { text: s.server.ready ? s.server.line : 'Chưa cấu hình' }),
            el('dt', { text: 'Tự đẩy' }), el('dd', { text: s.autoPush }),
            el('dt', { text: 'Excel' }), el('dd', null, s.excel.loaded ? fmt(s.excel.covered) + ' / ' + fmt(s.excel.rows) + ' dòng đã gặp' : 'Chưa nạp file',
              s.excel.loaded ? el('div', { class: 'bar' }, (() => { const b = el('span'); b.style.width = pct + '%'; return b; })()) : null)))))
    ];
  }

  function pageApis(rows) {
    const s = S.sum;
    const q = S.q;
    const all = rows || [];
    const t = tabOf('api', 'all');
    const tests = { all: () => true, new: (r) => r.isNew || r.dup, risk: (r) => r.risk, missing: (r) => r.server && r.server.label === 'Thiếu trên server' };
    const count = (k) => all.filter(tests[k]).length;
    const shown = all.filter(tests[t]).filter((r) => has(q, r.method, r.path, r.branch, r.host, '#' + r.id));
    const roles = all.length ? all[0].cells.map((c) => c.role) : [];
    const sel = S.arg ? Number(S.arg) : null;
    const tr = shown.slice(0, 1500).map((r) => el('tr', { class: 'click' + (r.id === sel ? ' sel' : ''), tabindex: '0', 'data-k': 'api:' + r.id,
      onclick: () => { location.hash = '#/api/' + r.id; },
      onkeydown: (e) => { if (e.key === 'Enter') location.hash = '#/api/' + r.id; } },
      el('td', { class: 'mono mut nowrap', text: r.stt || '' }),
      el('td', { class: 'api' }, method(r.method), path(r.path), r.isNew ? el('span', { class: 'badge t-new', text: 'Mới' }) : null,
        r.dup ? el('span', { class: 'badge t-new', text: 'Trùng' }) : null, r.bugs ? el('span', { class: 'badge t-ri gap', text: r.bugs + ' lỗi' }) : null),
      el('td', { class: 'mut nowrap', text: r.branch }),
      el('td', { class: 'mono', text: r.status == null ? '-' : r.status }),
      r.cells.map((c) => el('td', { class: 'nowrap' }, badge(c))),
      el('td', { class: 'mut nowrap', text: r.excel || 'Chưa có' }),
      el('td', { class: 'nowrap' }, badge(r.server))));
    const main = el('div', { class: 'page' },
      el('div', { class: 'head' }, el('div', { class: 't' }, el('h1', { text: 'API' }),
        el('div', { class: 'lead' }, 'Nhánh hiện tại: ', el('b', { text: s ? s.branch : '' }), '. Mọi API mới sẽ vào nhánh này.'))),
      tabs('api', [['all', 'Tất cả', all.length], ['new', 'Mới', count('new')], ['risk', 'Nghi lỗi', count('risk')], ['missing', 'Thiếu trên server', count('missing')]]),
      table([{ t: 'STT', c: 'nowrap' }, { t: 'API' }, { t: 'Nhánh' }, { t: 'Status' }, ...roles.map((r) => ({ t: r, c: 'nowrap' })), { t: 'Excel' }, { t: 'Server' }], tr, {
        empty: all.length ? null : empty('Chưa có API nào', 'Bật Ghi API ở thanh trên rồi dùng web cần test qua Burp. API sẽ hiện ở đây.'),
        foot: [el('span', { text: 'Đang xem ' + fmt(Math.min(shown.length, 1500)) + ' / ' + fmt(all.length) + ' API' }), el('span', { text: s ? s.autoPush : '' })]
      }));
    return sel ? [main, detail()] : [main];
  }

  function detail() {
    const d = S.detail;
    if (!d) return el('aside', { class: 'aside', 'aria-label': 'Chi tiết API' }, el('p', { class: 'mut', text: 'Đang tải chi tiết...' }));
    if (d.gone) return el('aside', { class: 'aside', 'aria-label': 'Chi tiết API' }, empty('Không mở được API này', 'API có thể đã bị xóa trong Burp.'), el('a', { class: 'btn', href: '#/api' }, 'Đóng'));
    return el('aside', { class: 'aside', 'aria-label': 'Chi tiết API' },
      el('div', { class: 'btns' }, el('span', { class: 'm', text: d.method + '  #' + d.id }),
        el('a', { class: 'btn sm', href: '#/api', 'data-k': 'close' }, 'Đóng')),
      el('span', { class: 'p', text: d.path }),
      el('dl', { class: 'kv' },
        el('dt', { text: 'STT' }), el('dd', { class: 'mono', text: d.stt || 'Chưa có' }),
        el('dt', { text: 'Nhánh' }), el('dd', { text: d.branch }),
        el('dt', { text: 'Host' }), el('dd', { class: 'mono', text: d.host }),
        el('dt', { text: 'Status' }), el('dd', { class: 'mono', text: d.status == null ? '-' : d.status }),
        el('dt', { text: 'Excel' }), el('dd', { text: d.excel || 'Chưa có' }),
        el('dt', { text: 'Server' }), el('dd', null, badge(d.server)),
        el('dt', { text: 'Ghi lúc' }), el('dd', { text: d.created || '' })),
      el('h2', { text: 'Test quyền' }),
      d.tests.length ? el('div', { class: 'list' }, d.tests.map((t) => el('div', { class: 'li' },
        el('span', { class: 'grow', text: t.role + (t.crawl ? ' (tài khoản crawl)' : '') }),
        el('span', { class: 'mono mut', text: t.status == null ? '-' : t.status }), badge(t))))
        : el('p', { class: 'mut', text: 'Chưa test quyền.' }),
      d.bugList.length ? [el('h2', { text: 'Lỗi đã ghi' }), el('div', { class: 'list' }, d.bugList.map((b) => el('div', { class: 'li' },
        el('div', { class: 'grow' }, el('div', { text: b.type + (b.role ? ' (' + b.role + ')' : '') }), el('div', { class: 'mut', text: b.note })),
        badge({ label: b.status, tone: b.open ? 'ri' : 'no' }))))] : null,
      el('p', { class: 'note', text: 'Test lại, Soạn request và Ghi lỗi làm trong Burp. Bản web beta chỉ xem chi tiết API.' }),
      el('h2', { text: 'Request' }), el('pre', { class: 'code', text: d.request || '(không có)' }),
      el('h2', { text: 'Response' }), el('pre', { class: 'code', text: d.response || '(không có)' }),
      d.log.length ? [el('h2', { text: 'Nhật ký API' }), el('div', { class: 'list' }, d.log.slice(-30).reverse().map((l) =>
        el('div', { class: 'li' }, el('span', { class: 'mono mut', text: l.time }), el('span', { class: 'grow', text: l.text }))))] : null);
  }

  function pageBranches(d) {
    const q = S.q;
    const list = (d ? d.list : []).filter((b) => has(q, b.name));
    return [el('div', { class: 'page' },
      el('div', { class: 'head' }, el('div', { class: 't' }, el('h1', { text: 'Nhánh' }),
        el('div', { class: 'lead' }, 'Nhánh hiện tại: ', el('b', { text: d ? d.active : '' }), '. Đổi nhánh trong Burp.'))),
      table(['Nhánh', { t: 'API', c: 'nowrap' }, { t: 'Lỗi mở', c: 'nowrap' }, { t: 'Chưa xếp', c: 'nowrap' }, { t: 'Tạo lúc', c: 'nowrap' }],
        list.map((b) => el('tr', { class: 'click', tabindex: '0', 'data-k': 'br:' + b.id,
          onclick: () => openBranch(b.name), onkeydown: (e) => { if (e.key === 'Enter') openBranch(b.name); } },
          el('td', null, b.name, b.active ? el('span', { class: 'badge t-ok gap', text: 'Đang ghi' }) : null),
          el('td', { class: 'num', text: fmt(b.apis) }), el('td', { class: 'num', text: b.bugs ? fmt(b.bugs) : '' }),
          el('td', { class: 'num', text: b.waiting ? fmt(b.waiting) : '' }), el('td', { class: 'mut', text: b.created }))),
        { empty: empty('Chưa có nhánh', 'Tạo nhánh trong Burp trước khi crawl.') }))];
  }
  function openBranch(name) {
    S.q = name.toLowerCase();
    $('#q').value = name;
    location.hash = '#/api';
  }

  function pageMatrix(d) {
    const q = S.q;
    const t = tabOf('pq', 'find');
    const finds = (d ? d.findings : []).filter((f) => has(q, f.method, f.path, f.branch, f.role));
    const rows = (d ? d.rows : []).filter((r) => has(q, r.method, r.path, r.branch));
    const roles = d ? d.roles : [];
    let body;
    if (t === 'find') {
      body = table(['Mã', 'API', 'Nhánh', 'Vai trò', 'Kết luận', { t: 'Status', c: 'nowrap' }, { t: 'Giống', c: 'nowrap' }],
        finds.map((f) => el('tr', { class: 'click', tabindex: '0', title: f.evidence, onclick: () => { location.hash = '#/api/' + f.id; } },
          el('td', { class: 'mono mut nowrap', text: f.case }), el('td', { class: 'api' }, method(f.method), path(f.path)),
          el('td', { class: 'mut', text: f.branch }), el('td', { text: f.role }), el('td', null, badge(f.verdict)),
          el('td', { class: 'mono', text: f.status == null ? '-' : f.status }), el('td', { class: 'num', text: f.similar + '%' }))),
        { empty: empty('Chưa có nghi lỗi', 'Khi Test quyền thấy vai trò gọi được API mà nó không được thấy, dòng đó hiện ở đây.') });
    } else {
      body = table([{ t: 'API' }, { t: 'Nhánh' }, ...roles.map((r) => ({ t: r, c: 'nowrap' }))],
        rows.slice(0, 1500).map((r) => el('tr', { class: 'click', tabindex: '0', onclick: () => { location.hash = '#/api/' + r.id; } },
          el('td', { class: 'api' }, method(r.method), path(r.path)), el('td', { class: 'mut nowrap', text: r.branch }),
          r.cells.map((c) => el('td', { class: 'nowrap' }, badge(c))))),
        { empty: empty('Chưa có API', 'Ghi API rồi Test quyền để thấy bảng này.') });
    }
    return [el('div', { class: 'page' },
      el('div', { class: 'head' }, el('div', { class: 't' }, el('h1', { text: 'Phân quyền' }),
        el('div', { class: 'lead', text: 'Mỗi vai trò gọi lại từng API. OK, Chặn là đúng mong đợi; Nghi lỗi, Lỗi quyền cần xem.' }))),
      tabs('pq', [['find', 'Có vấn đề', finds.length], ['all', 'Ma trận', rows.length]]), body,
      el('p', { class: 'note', text: 'Vai trò đã crawl: ' + ((d && d.crawled.length) ? d.crawled.join(', ') : 'chưa có') + '. Vai trò chưa crawl hiện "Chưa crawl" khi gọi được.' }))];
  }

  const SEV = { critical: 'ba', high: 'ri', medium: 'wa', low: 'no', info: 'na' };
  function pageBugs(d) {
    const q = S.q;
    const t = tabOf('bug', 'open');
    const all = d ? d.list : [];
    const list = all.filter((b) => t === 'all' || b.open).filter((b) => has(q, b.type, b.path, b.role, b.note, b.branch));
    return [el('div', { class: 'page' },
      el('div', { class: 'head' }, el('div', { class: 't' }, el('h1', { text: 'Lỗi' }),
        el('div', { class: 'lead', text: 'Lỗi đã ghi trên API. Ghi lỗi mới và đổi trạng thái trong Burp.' }))),
      tabs('bug', [['open', 'Đang mở', all.filter((b) => b.open).length], ['all', 'Tất cả', all.length]]),
      table([{ t: 'Mức', c: 'nowrap' }, 'Loại', 'API', 'Vai trò', 'Trạng thái', 'Ghi chú', 'Người ghi'],
        list.map((b) => el('tr', { class: 'click', tabindex: '0', onclick: () => { location.hash = '#/api/' + b.id; } },
          el('td', null, badge({ label: b.severity, tone: SEV[b.sevKey] || 'no' })),
          el('td', null, b.type, el('div', { class: 'mut', text: b.code })),
          el('td', { class: 'api' }, method(b.method), path(b.path)), el('td', { text: b.role }),
          el('td', null, badge({ label: b.status, tone: b.open ? 'ri' : 'no' })), el('td', { text: b.note }),
          el('td', { class: 'mut nowrap', text: b.by }))),
        { empty: empty(t === 'open' ? 'Không có lỗi đang mở' : 'Chưa ghi lỗi nào', 'Ghi lỗi từ chi tiết API trong Burp.') }))];
  }

  function pageRoles(d) {
    const q = S.q;
    const list = (d ? d.list : []).filter((r) => has(q, r.name, r.tier));
    return [el('div', { class: 'page' },
      el('div', { class: 'head' }, el('div', { class: 't' }, el('h1', { text: 'Vai trò' }),
        el('div', { class: 'lead', text: 'Tài khoản dùng để Test quyền. Token và cookie không hiện ở bản web, sửa trong Burp.' }))),
      table(['Vai trò', 'Nhóm', 'Header dùng', 'Trạng thái'], list.map((r) => el('tr', null,
        el('td', null, r.name, d && d.account === r.name ? el('span', { class: 'badge t-ok gap', text: 'Tài khoản' }) : null),
        el('td', { class: 'mut', text: r.tier }),
        el('td', { class: 'mono mut', text: r.noAuth ? 'Bỏ đăng nhập' : (r.headers.map((h) => h.name).filter(Boolean).join(', ') || '-') }),
        el('td', null, badge({ label: r.enabled ? 'Bật' : 'Tắt', tone: r.enabled ? 'ok' : 'no' })))),
        { empty: empty('Chưa có vai trò', 'Thêm vai trò trong Burp: Kiểm tra > Vai trò.') }))];
  }

  async function heldDo(id, what, label) {
    const key = 'held:' + id;
    if (S.busy.has(key)) return;
    S.busy.add(key); render();
    try {
      const r = await post('held', { id, do: what });
      toast(r.note || label, !r.ok);
    } catch (e) { toast(e.message, true); }
    S.busy.delete(key);
    await refresh(true);
  }
  async function pushDo(ids, yes) {
    if (!ids.length) return;
    try {
      const r = await post('push', { ids, yes, remember: S.remember });
      toast(r.note, !r.ok);
    } catch (e) { toast(e.message, true); }
    await refresh(true);
  }
  function pageInbox(d) {
    const held = d ? d.held : [];
    const push = d ? d.push : [];
    const waiting = d ? d.waiting : [];
    const c = d ? d.counts : { missing: 0, unnamed: 0, bugs: 0 };
    const heldCards = held.map((h) => {
      const busy = S.busy.has('held:' + h.id);
      const b = (what, label, cls) => el('button', { class: 'btn' + (cls ? ' ' + cls : ''), disabled: busy, 'data-k': 'h' + h.id + what,
        onclick: () => heldDo(h.id, what, label) }, label);
      return el('div', { class: 'card held' },
        el('div', { class: 'row1' }, el('span', { class: 'mono mut', text: '#' + h.id }), method(h.method), path(h.path)),
        el('div', { class: 'why', text: [h.host, h.branch ? 'nhánh ' + h.branch : '', h.time ? 'lúc ' + h.time : ''].filter(Boolean).join(', ') }),
        h.reason ? el('div', { class: 'why', text: 'Lý do chặn: ' + h.reason }) : null,
        h.timedOut ? el('div', { class: 'why' }, badge({ label: 'Đã hết giờ chờ', tone: 'wa' }), ' Trình duyệt đã bỏ kết nối; Cho qua sẽ gửi muộn.') : null,
        el('div', { class: 'btns' }, b('pass', 'Cho qua', 'pri'), b('pass-quiet', 'Cho qua, không lưu'), b('later', 'Để sau'), b('cancel', 'Hủy request', 'danger')),
        el('details', null, el('summary', { text: 'Xem request (đã che token)' }), el('pre', { class: 'code', text: h.request })));
    });
    return [el('div', { class: 'page' },
      el('div', { class: 'head' }, el('div', { class: 't' }, el('h1', { text: 'Chờ xử lý' }),
        el('div', { class: 'lead', text: 'Mọi việc đang chờ bạn. Request đang chặn được giữ tối đa ' + (d ? d.heldWait : 10) + ' phút.' }))),
      el('h2', { text: 'Đang chặn (' + held.length + ')' }),
      held.length ? heldCards : el('div', { class: 'card' }, empty('Không có request nào đang chặn', 'Khi Chặn: Hỏi trước giữ một request, nó hiện ở đây để bạn Cho qua, Để sau hoặc Hủy.')),
      el('p', { class: 'note', text: 'Cho qua: gửi tới site qua Burp. Cho qua, không lưu: gửi riêng, Logger++ không thấy. Để sau: giữ trên cây, trả 200 giả cho trình duyệt. Hủy request: không gửi.' }),
      el('h2', { text: 'Chờ đẩy (' + push.length + ')' }),
      push.length ? [el('div', { class: 'btns' },
        el('button', { class: 'btn pri', onclick: () => pushDo(push.map((p) => p.id), true) }, 'Đẩy tất cả'),
        el('button', { class: 'btn', onclick: () => pushDo(push.map((p) => p.id), false) }, 'Bỏ qua tất cả'),
        el('label', { class: 'check' }, (() => { const i = el('input', { type: 'checkbox', 'data-k': 'remember' }); i.checked = S.remember;
          i.addEventListener('change', () => { S.remember = i.checked; }); return i; })(), 'Nhớ cho API này (Đẩy luôn / Không đẩy API này)')),
      table(['API', { t: 'Status', c: 'nowrap' }, 'Lý do hỏi', { t: 'Lúc', c: 'nowrap' }, ''], push.map((p) => el('tr', null,
        el('td', { class: 'api' }, method(p.method), path(p.path)), el('td', { class: 'mono', text: p.status }),
        el('td', { class: 'mut', text: p.reason }), el('td', { class: 'mut nowrap', text: time(p.at) }),
        el('td', { class: 'nowrap' }, el('div', { class: 'btns' },
          el('button', { class: 'btn sm pri', onclick: () => pushDo([p.id], true) }, 'Đẩy'),
          el('button', { class: 'btn sm', onclick: () => pushDo([p.id], false) }, 'Bỏ qua'))))))]
        : el('div', { class: 'card' }, empty('Không có gì chờ đẩy', 'Tự đẩy hỏi bạn khi API trùng hoặc không có trong Excel.')),
      el('h2', { text: 'Chưa xếp nhánh (' + waiting.length + ')' }),
      table(['API', 'Nhánh đề xuất', { t: 'Status', c: 'nowrap' }, ''], waiting.map((w) => el('tr', { class: 'click', tabindex: '0', onclick: () => { location.hash = '#/api/' + w.id; } },
        el('td', { class: 'api' }, method(w.method), path(w.path)), el('td', { class: 'mut', text: w.branch }),
        el('td', { class: 'mono', text: w.status == null ? '-' : w.status }),
        el('td', null, badge({ label: w.dup ? 'Trùng' : 'Mới', tone: 'wa' })))),
        { empty: empty('Không có API chờ xếp nhánh', ''), foot: el('span', { text: 'Vào nhánh hiện tại, Đổi nhánh và Bỏ làm trong Burp: Việc > Chờ xử lý.' }) }),
      el('h2', { text: 'Việc khác' }),
      el('div', { class: 'card' },
        todo(c.missing, 'Thiếu trên server', 'API có ở đây mà round trên server chưa có', '#/server', 'Mở Server'),
        todo(c.unnamed, 'Chưa đặt tên', 'Dòng trên server có tên trống', '#/server', 'Mở Server'),
        todo(c.bugs, 'Lỗi mở', 'Lỗi đã ghi, chưa đóng', '#/loi', 'Mở Lỗi')))];
  }

  function pageExcel(d) {
    if (d && !d.loaded) {
      return [el('div', { class: 'page' }, el('h1', { text: 'Excel' }), el('div', { class: 'card tablewrap' },
        empty('Chưa nạp file Excel', 'Nạp danh sách API của khách trong Burp: Dự án > Danh sách API. Sau đó trang này cho thấy dòng nào đã gặp.')))];
    }
    const q = S.q;
    const rows = d ? d.rows : [];
    const t = tabOf('xl', 'miss');
    const list = rows.filter((r) => t === 'all' || (t === 'miss' ? !r.found : r.found)).filter((r) => has(q, r.stt, r.method, r.path, r.position, r.branches));
    const pct = share(d.covered, rows.length);
    return [el('div', { class: 'page' },
      el('div', { class: 'head' }, el('div', { class: 't' }, el('h1', { text: 'Excel' }),
        el('div', { class: 'lead' }, 'File ', el('b', { text: d ? d.source : '' }), d && d.sheet ? ', sheet ' + d.sheet : ''))),
      el('div', { class: 'kpis' },
        kpi(fmt(rows.length), 'Dòng trong file', null),
        kpi(fmt(d ? d.covered : 0), 'Đã gặp', pct + '%'),
        kpi(fmt(rows.length - (d ? d.covered : 0)), 'Chưa gặp', 'Cần crawl thêm'),
        kpi(fmt(d ? d.notInExcel : 0), 'API ngoài Excel', 'Đã ghi mà file không có')),
      tabs('xl', [['miss', 'Chưa gặp', rows.length - (d ? d.covered : 0)], ['hit', 'Đã gặp', d ? d.covered : 0], ['all', 'Tất cả', rows.length]]),
      table([{ t: 'STT', c: 'nowrap' }, { t: 'Method', c: 'nowrap' }, 'Path', 'Vị trí', 'Trạng thái', 'API', 'Nhánh'],
        list.map((r) => el('tr', null, el('td', { class: 'num', text: r.stt }), el('td', null, method(r.method)),
          el('td', { class: 'wrap' }, path(r.path)), el('td', { class: 'mut', text: r.position }),
          el('td', null, badge({ label: r.found ? 'Đã gặp' : 'Chưa gặp', tone: r.found ? 'ok' : 'wa' })),
          el('td', { class: 'nowrap' }, r.apis.map((id, i) => [i ? ', ' : '', el('a', { href: '#/api/' + id, text: '#' + id })])),
          el('td', { class: 'mut', text: r.branches }))),
        { empty: empty(t === 'miss' ? 'Đã gặp đủ mọi dòng' : 'Không có dòng nào', '') }))];
  }

  function pageServer(d) {
    const q = S.q;
    const t = tabOf('sv', 'todo');
    const c = d ? d.counts : { synced: 0, mismatch: 0, missing: 0, serverOnly: 0 };
    const items = (d ? d.items : []).filter((i) => has(q, i.method, i.path, i.name, i.status, i.user, i.owner));
    const todoRows = (d ? d.todo : []).filter((r) => has(q, r.method, r.path, r.branch));
    let body;
    if (t === 'todo') {
      body = table(['API', 'Nhánh', 'Server', 'Ghi chú'], todoRows.map((r) => el('tr', { class: 'click', tabindex: '0', onclick: () => { location.hash = '#/api/' + r.id; } },
        el('td', { class: 'api' }, method(r.method), path(r.path)), el('td', { class: 'mut', text: r.branch }),
        el('td', null, badge(r.server)), el('td', { class: 'mut', text: r.note }))),
        { empty: empty('Không có gì cần xử lý', d && d.ready ? 'Mọi API đã có trên server.' : 'Đọc round từ server trong Burp để đối chiếu.') });
    } else {
      body = table(['API', 'Tên', 'Trạng thái', { t: 'Code', c: 'nowrap' }, 'Người', { t: 'Ở đây', c: 'nowrap' }],
        items.map((i) => el('tr', null, el('td', { class: 'api' }, method(i.method), path(i.path)),
          el('td', null, i.name ? i.name : badge({ label: 'Chưa đặt tên', tone: 'wa' })),
          el('td', null, i.vuln ? badge({ label: 'Có lỗi', tone: 'ri' }) : null, ' ', i.status),
          el('td', { class: 'mono', text: i.code || '' }), el('td', { class: 'mut', text: i.owner || i.user }),
          el('td', null, i.api ? el('a', { href: '#/api/' + i.api, text: '#' + i.api }) : el('span', { class: 'mut', text: 'Chỉ trên server' })))),
        { empty: empty('Chưa có dòng nào trên server', 'Đọc round từ server trong Burp: Dự án > Server.') });
    }
    return [el('div', { class: 'page' },
      el('div', { class: 'head' }, el('div', { class: 't' }, el('h1', { text: 'Server' }),
        el('div', { class: 'lead' }, d && d.ready ? ['Round ', el('b', { text: d.round }), ', ', d.address, '. ', d.status] : 'Chưa cấu hình server theo dõi. Cài trong Burp: Dự án > Server.'))),
      el('div', { class: 'kpis' },
        kpi(fmt(c.synced), 'Đã có', null), kpi(fmt(c.mismatch), 'Khác', 'Có trên server nhưng khác thông tin'),
        kpi(fmt(c.missing), 'Thiếu trên server', 'Chưa được tính', null, c.missing > 0), kpi(fmt(c.serverOnly), 'Chỉ trên server', 'Ở đây không có')),
      tabs('sv', [['todo', 'Cần xử lý', todoRows.length], ['items', 'Trên server', items.length]]), body,
      el('p', { class: 'note', text: (d ? d.autoPush : '') + '. Sửa tên, ghi chú, người phụ trách làm trong Burp (có hỏi trước khi ghi).' }))];
  }

  function pageLog(d) {
    const q = S.q;
    const list = (d || []).filter((l) => has(q, l.text));
    return [el('div', { class: 'page' }, el('h1', { text: 'Nhật ký' }), el('div', { class: 'lead', text: '500 dòng mới nhất, token đã che.' }),
      table([{ t: 'Lúc', c: 'nowrap' }, 'Nội dung', { t: 'API', c: 'nowrap' }], list.map((l) => el('tr', null,
        el('td', { class: 'mono mut nowrap', text: l.time }), el('td', { class: 'wrap', text: l.text }),
        el('td', null, l.api ? el('a', { href: '#/api/' + l.api, text: '#' + l.api }) : null))),
        { empty: empty('Nhật ký trống', '') }))];
  }

  function pageSettings(d) {
    const v = (x) => (typeof x === 'boolean' ? badge({ label: x ? 'Bật' : 'Tắt', tone: x ? 'ok' : 'no' }) : el('span', { text: x === '' ? '-' : x }));
    return [el('div', { class: 'page' }, el('h1', { text: 'Cài đặt' }), el('div', { class: 'lead', text: d ? d.note : '' }),
      el('div', { class: 'grid2' }, (d ? d.groups : []).map((g) => el('div', null, el('h2', { text: g.title }),
        el('div', { class: 'card kpi' }, el('dl', { class: 'kv' }, g.items.map((i) => [el('dt', { text: i.label }), el('dd', null, v(i.value))])))))))];
  }

  const RENDER = { 'tong-quan': pageHome, api: pageApis, nhanh: pageBranches, 'phan-quyen': pageMatrix, loi: pageBugs, 'vai-tro': pageRoles,
    'cho-xu-ly': pageInbox, excel: pageExcel, server: pageServer, 'nhat-ky': pageLog, 'cai-dat': pageSettings };

  function render() {
    const main = $('#main');
    const focusKey = document.activeElement && document.activeElement.getAttribute && document.activeElement.getAttribute('data-k');
    const fn = RENDER[S.route] || pageHome;
    const out = fn(S.data[S.route]);
    // pageHome returns loose nodes (wrapped in one page); the others return their page (+ detail aside)
    if (fn === pageHome) main.replaceChildren(el('div', { class: 'page' }, out));
    else main.replaceChildren(...out);
    if (focusKey) {
      const again = main.querySelector('[data-k="' + CSS.escape(focusKey) + '"]');
      if (again) again.focus({ preventScroll: true });
    }
    drawChrome();
  }

  // ------------------------------------------------------------------------------------------ data loop
  let timer = null;
  let loading = false;
  let again = false;
  async function refresh(force) {
    if (loading) { if (force) again = true; return; }
    loading = true;
    let changed = false;
    try {
      const sumText = await get('summary');
      if (sumText !== S.raw.summary) { S.raw.summary = sumText; S.sum = JSON.parse(sumText); changed = true; }
      // remember which page this load is for: the user may switch page while it is in flight
      const page = S.route;
      const arg = S.arg;
      const what = DATA[page];
      if (what) {
        const t = await get(what);
        if (t !== S.raw[page]) { S.raw[page] = t; S.data[page] = JSON.parse(t); changed = true; }
      }
      if (page === 'api' && arg) {
        let t;
        try { t = await get('api', { id: arg }); } catch (e) {
          if (S.expired) throw e;
          t = JSON.stringify({ gone: true, error: e.message });
        }
        if (arg === S.arg && t !== S.detailRaw) { S.detailRaw = t; S.detail = JSON.parse(t); changed = true; }
      }
      if (S.lost) { S.lost = false; changed = true; }
    } catch (e) {
      if (!S.expired && !S.lost) { S.lost = true; changed = true; }
      if (S.expired) changed = true;
    }
    loading = false;
    if (changed) render(); else drawChrome();
    if (again) { again = false; refresh(false); }
  }
  function loop() {
    clearTimeout(timer);
    timer = setTimeout(async () => {
      if (!document.hidden && !S.expired) await refresh(false);
      loop();
    }, POLL_MS);
  }

  function route() {
    const h = location.hash.replace(/^#\/?/, '');
    const [id, arg] = h.split('/');
    const r = RENDER[id] ? id : 'tong-quan';
    const pageChanged = r !== S.route;
    S.route = r;
    if (arg !== S.arg) { S.arg = arg && /^\d+$/.test(arg) ? arg : null; S.detail = null; S.detailRaw = ''; }
    if (pageChanged) { window.scrollTo(0, 0); }
    render();
    refresh(true);
  }

  // ------------------------------------------------------------------------------------------ chrome events
  function applyTheme(dark) {
    document.documentElement.classList.toggle('dark', dark);
  }
  function savedTheme() {
    try { return localStorage.getItem('wcrawl-theme'); } catch (e) { return null; }
  }
  function closeMenu() {
    $('#side').classList.remove('open');
    $('#menuBtn').setAttribute('aria-expanded', 'false');
  }

  function init() {
    const st = savedTheme();
    applyTheme(st ? st === 'dark' : window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches);
    $('#themeBtn').addEventListener('click', () => {
      const dark = !document.documentElement.classList.contains('dark');
      applyTheme(dark);
      try { localStorage.setItem('wcrawl-theme', dark ? 'dark' : 'light'); } catch (e) { /* private window */ }
    });
    $('#menuBtn').addEventListener('click', () => {
      const open = !$('#side').classList.contains('open');
      $('#side').classList.toggle('open', open);
      $('#menuBtn').setAttribute('aria-expanded', String(open));
    });
    $('#capBtn').addEventListener('click', async () => {
      if (!S.sum) return;
      const on = !S.sum.capture;
      try {
        const r = await post('capture', { on });
        toast(r.note, !r.ok);
      } catch (e) { toast(e.message, true); }
      refresh(true);
    });
    const q = $('#q');
    q.addEventListener('input', () => { S.q = q.value.trim().toLowerCase(); render(); });
    document.addEventListener('keydown', (e) => {
      if ((e.ctrlKey || e.metaKey) && (e.key === 'k' || e.key === 'K')) { e.preventDefault(); q.focus(); q.select(); }
      else if (e.key === 'Escape') {
        if ($('#side').classList.contains('open')) closeMenu();
        else if (document.activeElement === q && q.value) { q.value = ''; S.q = ''; render(); }
      }
    });
    document.addEventListener('visibilitychange', () => { if (!document.hidden) refresh(true); });
    window.addEventListener('hashchange', route);
    route();
    loop();
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init); else init();
})();
