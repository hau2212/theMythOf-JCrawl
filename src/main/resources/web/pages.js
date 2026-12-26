/* WCrawl: the pages that show what the extension has: the same names, columns, colours and numbers as in Burp. */
'use strict';
(() => {
  const W = window.WCrawl;
  const { S, I, el, icon, fmt, share, has, badge, dot, method, path, button, empty, chips, check, heading, tabOf, titleBar, inBurp, room, table, act, page, known, render, fresh, go } = W;

  const mono = (v) => el('span', { class: 'mono', text: v == null || v === '' ? '' : String(v) });
  const apiLink = (id) => el('a', { href: '#/api/' + id, text: 'API ' + id });
  const openApi = (r) => go('api', r.id);
  const shown = (n, all, what) => el('span', { text: n === all ? fmt(all) + ' ' + what : 'Đang hiện ' + fmt(n) + ' trong ' + fmt(all) + ' ' + what });
  const noFilter = (key) => button('Bỏ lọc', () => { delete S.tab[key]; delete S.tab.branch; fresh(); });
  /** Of the API: the two versions side by side; until that page is there, the API itself. */
  const goRole = (id, role) => (known('so') ? go('so', id, role) : go('api', id));

  // ------------------------------------------------------------------------------------------ Tổng quan
  function kpi(value, label, sub, href, warn) {
    return el(href ? 'a' : 'div', { class: 'kpi' + (warn ? ' warn' : ''), href }, el('div', { class: 'v', text: value }), el('div', { class: 'l', text: label }), sub ? el('div', { class: 's', text: sub }) : null);
  }
  const work = (list) => el('div', { class: 'list' }, list.map((k) => el('div', { class: 'li' }, el('span', { class: 'n t-' + k.tone, text: fmt(k.n) }),
    el('div', { class: 'grow' }, el('div', { text: k.title }), el('div', { class: 'h', text: k.says })),
    known(k.to) && k.to !== S.route ? el('a', { class: 'btn', href: '#/' + k.to }, k.action) : inBurp('work', k.title, k.action))));
  const bar = (pct) => { const b = el('span'); b.style.width = pct + '%'; return el('div', { class: 'bar' }, b); };

  function home() {
    const s = S.sum, c = s.counts, sv = s.server, x = s.excel, cells = c.look + c.bad;
    const must = s.work.filter((k) => k.counted), good = s.work.filter((k) => !k.counted);
    return el('div', { class: 'page' }, titleBar('Tổng quan', s.total), el('div', { class: 'scroll', 'data-s': 'home' },
      el('div', { class: 'kpis' },
        kpi(fmt(c.apis), 'API', fmt(c.branches) + ' nhánh', '#/api'),
        kpi(share(c.tested, c.apis) + '%', 'Đã gửi bằng vai trò', fmt(c.tested) + ' trong ' + fmt(c.apis) + ' API', '#/phan-quyen'),
        kpi(fmt(cells), 'Ô cần xem', c.bad ? fmt(c.bad) + ' ô vi phạm quyền mong đợi' : 'trong ma trận vai trò', '#/phan-quyen', cells > 0),
        kpi(fmt(c.bugs), 'Lỗi đang mở', 'chưa sửa hoặc chưa bỏ qua', '#/loi', c.bugs > 0),
        kpi(x.loaded ? share(x.covered, x.rows) + '%' : '-', 'File chuẩn đã gặp', x.loaded ? fmt(x.covered) + ' trong ' + fmt(x.rows) + ' dòng' : 'Chưa nạp file nào', '#/excel'),
        kpi(sv.known ? fmt(sv.missing) : '-', 'Chưa đẩy lên server', !sv.ready ? 'Chưa cài server theo dõi' : sv.known ? 'Khớp ' + fmt(sv.synced) + ', khác mã ' + fmt(sv.mismatch) : 'Chưa đọc round ' + sv.round, '#/server', sv.known && sv.missing > 0)),
      el('div', { class: 'grid2' },
        el('section', null, el('h2', { text: 'Đang chờ bạn' }), must.length ? work(must) : el('div', { class: 'list' }, empty('Không có việc nào đang chờ', 'Có request bị giữ, API chưa xếp chỗ hay lỗi mới thì hiện ở đây.')),
          good.length ? [el('h2', { text: 'Nên xem khi rảnh' }), work(good)] : null),
        el('section', null, el('h2', { text: 'Đang chạy thế nào' }), el('div', { class: 'list' },
          ...[['Bắt request', s.capture ? 'Đang bật, API mới vào nhánh ' + s.branch : 'Đang tắt, API mới không được giữ lại'], ['Đang crawl bằng', s.account], ['Chặn', s.gate.tip], ['Server theo dõi', !sv.ready ? 'Chưa cài' : 'Round ' + sv.round + (sv.fetched ? ', đọc lúc ' + sv.fetched : ', chưa đọc')], ['Tự đẩy', s.autoPush]]
            .map(([a, b]) => el('div', { class: 'li' }, el('div', { class: 'grow' }, el('div', { class: 'h', text: a }), el('div', { text: b })))),
          x.loaded ? el('div', { class: 'li' }, el('div', { class: 'grow' }, el('div', { class: 'h', text: 'File chuẩn' }), el('div', { text: fmt(x.covered) + ' trong ' + fmt(x.rows) + ' dòng đã gặp' }), bar(share(x.covered, x.rows)))) : null)))));
  }

  // ------------------------------------------------------------------------------------------ cells of the roles
  const cellOf = (d, c) => { const w = d.words[c[0]]; return { label: w.label, tone: w.tone, rank: w.rank, status: c[1] || null, why: d.whys[c[2]] }; };
  const tipOf = (role, c) => role + ': ' + c.label + (c.status ? ' ' + c.status : '') + (c.why ? '. ' + c.why : '');
  /** "01_Admin" -> "01", "Nhân viên kho" -> "NVK". */
  const brief = (role) => { const n = /^\d{1,3}/.exec(role); return n ? n[0] : role.split(/[\s_-]+/).filter(Boolean).map((x) => x[0]).join('').slice(0, 4).toUpperCase(); };
  function roleCols(d, how, w) {
    if (!d.roles.length) return [];
    if (how === 'squares') {
      return [{ t: 'Vai trò', w: Math.max(64, d.roles.length * 17 + 14), about: d.roles.join(', '), cell: (r) => el('span', { class: 'sqs' }, r.c.map((c, i) => { const x = cellOf(d, c), t = tipOf(d.roles[i], x); return el('button', { type: 'button', class: 'sq d-' + x.tone, title: t, 'aria-label': t, tabindex: '-1', onclick: () => goRole(r.id, d.roles[i]) }); })) }];
    }
    return d.roles.map((role, i) => ({
      t: how === 'words' ? role : brief(role), about: role + (d.crawls ? d.crawls[role] ? ', đã crawl ' + fmt(d.crawls[role]) + ' API' : ', chưa crawl bằng vai trò này' : ''), w, c: 'mid',
      by: (r) => { const x = cellOf(d, r.c[i]); return -x.rank * 1000 + (x.status || 999); },
      cell: (r) => { const x = cellOf(d, r.c[i]), t = tipOf(role, x);
        return el('button', { type: 'button', class: 'cellbtn', title: t, 'aria-label': t, tabindex: '-1', onclick: () => goRole(r.id, role) }, how === 'words' ? badge({ label: x.label + (x.status ? ' ' + x.status : ''), tone: x.tone }) : badge({ label: x.status || '-', tone: x.tone })); }
    }));
  }
  /** What fits: every role in words, else its number in colour, else a square; before that the columns that can be read elsewhere go. */
  function fit(d, width, base, spare) {
    const words = Math.max(92, 22 + 6.9 * Math.max(...d.words.map((w) => w.label.length + (w.rank === 0 && w.tone === 'na' ? 0 : 4)), 6)), n = d.roles.length;
    const least = base.reduce((a, c) => a + c.w, 0), of = { words: n * words, codes: n * 44, squares: n ? Math.max(64, n * 17 + 14) : 0 };
    for (const [how, gone] of [['words', 0], ['words', 1], ['codes', 0], ['codes', 1], ['codes', 2], ['squares', 0], ['squares', 1], ['squares', 2], ['squares', 3], ['squares', 4]]) {
      const cols = spare.slice(0, Math.max(0, spare.length - gone));
      if (least + of[how] + cols.reduce((a, c) => a + c.w, 0) <= width) return { how, roles: roleCols(d, how, how === 'words' ? words : 44), cols: new Set(cols) };
    }
    return { how: 'squares', roles: roleCols(d, 'squares'), cols: new Set() };
  }
  const legend = (d) => el('span', { class: 'legend' }, d.words.filter((w) => w.label).sort((a, b) => a.rank - b.rank).map((w) => el('span', null, dot(w.tone), w.label)));

  // ------------------------------------------------------------------------------------------ Bảng API
  const inBranch = (name) => !S.tab.branch || name === S.tab.branch || name.startsWith(S.tab.branch + ' > ');
  function apis({ apis: d, one }, [sel]) {
    const s = S.sum, looks = d.looks, push = (r) => r.server.label === 'Chưa đẩy';
    const t = tabOf('api', 'all'), is = (r) => t === 'all' || (t === 'push' ? push(r) : r.k.includes(Number(t)));
    const list = d.rows.filter((r) => is(r) && inBranch(r.branch) && has(r.method, r.path, r.branch, r.host, 'API ' + r.id, r.server.label, r.says));
    order.key = 'api'; order.ids = list.map((r) => r.id);
    const width = room(!!sel);
    const c = {
      stt: { t: 'STT', w: 52, c: 'num mut', by: (r) => Number(r.stt) || r.stt, cell: (r) => mono(r.stt) },
      method: { t: 'Method', w: 84, by: (r) => r.method, cell: (r) => method(r.method) },
      path: { t: 'Đường dẫn', w: sel ? 190 : 250, grow: 3, by: (r) => r.path, tip: (r) => r.path + (r.host ? '\n' + r.host : ''), cell: (r) => [r.isNew ? badge({ label: 'Mới', tone: 'wa' }) : null, r.dup ? badge({ label: 'Trùng', tone: 'du' }) : null, r.isNew || r.dup ? ' ' : null, path(r.path)] },
      code: { t: 'Mã', w: 46, by: (r) => r.status, cell: (r) => mono(r.status) },
      bugs: d.rows.some((r) => r.bugs) ? { t: 'Lỗi', w: 44, c: 'mid', by: (r) => -r.bugs, cell: (r) => (r.bugs ? badge({ label: r.bugs, tone: 'ri' }, r.bugs + ' lỗi đang mở') : null) } : null,
      branch: { t: 'Nhánh', w: 150, grow: 1, by: (r) => r.branch, cell: (r) => r.branch },
      says: { t: 'Kết quả', w: 150, by: (r) => r.says, cell: (r) => r.says },
      server: d.round ? { t: 'Server', w: 128, by: (r) => r.server.label, cell: (r) => badge(r.server) } : null,
      line: d.rows.some((r) => r.line) ? { t: 'Dòng file', w: 70, c: 'num', by: (r) => r.line || null, cell: (r) => (r.line ? fmt(r.line) : '') } : null
    };
    const f = fit(d, width, [c.method, c.path, c.code, c.bugs].filter(Boolean), [c.branch, c.stt, c.server, c.line].filter(Boolean)), on = (x) => (x && f.cols.has(x) ? x : null);
    const main = el('div', { class: 'page' },
      titleBar('Bảng API', 'Bấm một API để xem request, response và từng vai trò gọi được gì.'),
      el('div', { class: 'tools' }, chips('api', [['all', 'Tất cả', d.all, null, 'Mọi API'], ...looks.map((l, i) => [String(i), l.label, l.n, null, l.tip]).filter((x) => x[2] || t === x[0]),
        ...(d.round ? [['push', 'Chưa đẩy', d.rows.filter(push).length, null, 'API có trong extension mà round chưa có']] : [])]),
        S.tab.branch ? button(['Nhánh: ' + S.tab.branch, icon(I.close, 12)], () => { delete S.tab.branch; fresh(); }, 'link', { title: 'Bỏ lọc theo nhánh' }) : null),
      table({ key: 'api', width, all: d.all, sel: sel ? Number(sel) : null, id: (r) => r.id, open: openApi, rows: list,
        cols: [on(c.stt), c.method, c.path, c.code, on(c.branch), ...f.roles, c.bugs, on(c.server), on(c.line)],
        empty: d.all ? empty('Không có API nào như vậy', 'Đang lọc nên không còn dòng nào.', noFilter('api')) : empty('Chưa có API nào', 'Bật bắt request ở thanh trên, rồi dùng web cần test qua Burp. API hiện ở đây ngay.') }),
      el('div', { class: 'pfoot' }, shown(list.length, d.all, 'API'), f.how === 'words' || !d.roles.length ? null : legend(d), el('span', { class: 'sp' }), el('span', { text: s.autoPush })));
    return [main, sel ? detail(one, sel) : null];
  }
  /** The order of the list one came from: "API trước", "API sau". */
  const order = W.order = { key: '', ids: [] };

  function detail(d, id) {
    const shell = (...kids) => el('aside', { class: 'aside', 'aria-label': 'API đang chọn' }, kids);
    const close = el('a', { class: 'iconbtn', href: '#/api', 'aria-label': 'Đóng', title: 'Đóng (Esc)', 'data-k': 'close' }, icon(I.close, 14));
    if (d === undefined) return shell(el('div', { class: 'ptitle' }, el('h1', { text: 'API ' + id }), el('span', { class: 'sp' }), close), el('div', { class: 'empty', role: 'status' }, el('span', { text: 'Đang đọc từ Burp...' })));
    if (!d) return shell(el('div', { class: 'ptitle' }, el('h1', { text: 'API ' + id }), el('span', { class: 'sp' }), close), empty('Không còn API này', 'API đã bị xóa hoặc đã gộp vào API khác trong Burp.'));
    const row = (a, b) => [el('dt', { text: a }), el('dd', null, b)];
    return shell(
      el('div', { class: 'ptitle' }, method(d.method), el('h1', { text: 'API ' + d.id }), el('span', { class: 'sp' }), known('so') ? el('a', { class: 'btn', href: '#/so/' + d.id }, 'So hai vai trò') : null, inBurp('api', d.id), close),
      el('div', { class: 'scroll', 'data-s': 'one' + d.id },
        el('div', { class: 'p big', text: d.path }),
        el('dl', { class: 'kv' }, row('STT', d.stt || 'Chưa có'), row('Nhánh', d.branch), row('Host', mono(d.host)), row('Mã lúc crawl', d.status == null ? 'Chưa có response' : mono(d.status)),
          row('File chuẩn', d.line ? 'Dòng ' + fmt(d.line) : 'Không có trong file'), row('Server', badge(d.server)), row('Bắt lúc', d.created || '')),
        el('h2', { text: 'Vai trò' }), el('div', { class: 'list' }, d.tests.map((t) => el(known('so') && !t.crawl ? 'a' : 'div', { class: 'li', href: known('so') && !t.crawl ? '#/so/' + d.id + '/' + encodeURIComponent(t.role) : null },
          el('div', { class: 'grow' }, el('div', { text: t.role }), t.why ? el('div', { class: 'h', text: t.why }) : null), t.status == null ? null : mono(t.status), badge(t)))),
        d.seen ? el('p', { class: 'note', text: d.seen }) : null,
        d.bugList.length ? [el('h2', { text: 'Lỗi' }), el('div', { class: 'list' }, d.bugList.map((b) => el('div', { class: 'li' }, badge(b.severity),
          el('div', { class: 'grow' }, el('div', { text: b.type + (b.role ? ', ' + b.role : '') }), b.note ? el('div', { class: 'h', text: b.note }) : null), badge(b.status))))] : null,
        el('h2', { text: 'Request' }), el('pre', { class: 'code', 'data-s': 'rq' + d.id, tabindex: '0', text: d.request || 'Chưa có request' }),
        el('h2', { text: 'Response' }), el('pre', { class: 'code', 'data-s': 'rs' + d.id, tabindex: '0', text: d.response || 'Chưa có response' }),
        el('p', { class: 'note', text: 'Token, cookie và mật khẩu được che trên trang này.' }),
        d.log.length ? [el('h2', { text: 'Nhật ký của API' }), el('div', { class: 'list' }, d.log.slice(-30).reverse().map((l) => el('div', { class: 'li' }, el('span', { class: 'mono mut', text: l.time }), el('span', { class: 'grow', text: l.text }))))] : null));
  }

  // ------------------------------------------------------------------------------------------ Theo nhánh
  function branches({ branches: d }) {
    const list = d.list.filter((b) => has(b.name)), flat = !!S.q;
    const see = (b) => { S.tab.branch = b.name; delete S.tab.api; go('api'); };
    return el('div', { class: 'page' }, titleBar('Theo nhánh', [fmt(d.branches) + ' nhánh, đang crawl ', el('b', { text: d.active })], inBurp('list', '', 'Mở danh sách trong Burp')),
      table({ key: 'branches', all: d.list.length, rows: list, id: (b) => b.id, open: see, cols: [
        { t: 'Nhánh', w: 260, grow: 1, by: flat ? (b) => b.name : null, tip: (b) => b.name, cell: (b) => { const e = el('span', null, flat ? b.name : b.levels[b.levels.length - 1] || b.name, b.active ? badge({ label: 'Đang crawl', tone: 'ok' }) : null); if (!flat) e.style.paddingLeft = (b.levels.length - 1) * 18 + 'px'; if (b.active) e.lastChild.classList.add('gap'); return e; } },
        { t: 'Số API', w: 84, c: 'num', cell: (b) => fmt(b.apis) }, { t: 'Cần xem', w: 84, c: 'num', about: 'API có vai trò bị chặn, lỗi, hoặc trả nội dung khác nhau', cell: (b) => (b.look ? fmt(b.look) : '') },
        { t: 'Có lỗi', w: 84, c: 'num', about: 'API có lỗi đang mở', cell: (b) => (b.bugs ? fmt(b.bugs) : '') }, { t: 'Chờ xếp chỗ', w: 100, c: 'num', cell: (b) => (b.waiting ? fmt(b.waiting) : '') }, { t: 'Tạo lúc', w: 150, c: 'mut', cell: (b) => b.created }],
        empty: empty('Chưa có nhánh nào', 'Tạo nhánh trong Burp trước khi crawl.') }),
      el('div', { class: 'pfoot' }, shown(list.length, d.list.length, 'dòng'), el('span', { text: 'Số ở mỗi dòng tính cả các nhánh con. Bấm một dòng để xem các API đó.' })));
  }

  // ------------------------------------------------------------------------------------------ Ma trận
  function matrix({ matrix: d }) {
    const t = tabOf('mx', 'all'), list = d.rows.filter((r) => (t === 'all' || (t === 'look' ? r.look : r.unsent)) && inBranch(r.branch) && has(r.method, r.path, r.branch, 'API ' + r.id)), width = room(false);
    order.key = 'phan-quyen'; order.ids = list.map((r) => r.id);
    const api = { t: 'API', w: 56, c: 'mut', by: (r) => r.id, cell: (r) => String(r.id) }, m = { t: 'Method', w: 84, by: (r) => r.method, cell: (r) => method(r.method) }, p = { t: 'Đường dẫn', w: 250, grow: 2, pin: true, by: (r) => r.path, cell: (r) => path(r.path) }, b = { t: 'Nhánh', w: 130, grow: 1, by: (r) => r.branch, cell: (r) => r.branch };
    const f = fit(d, width, [m, p], [b, api]);
    return el('div', { class: 'page' }, titleBar('Ma trận', d.total),
      el('div', { class: 'tools' }, chips('mx', [['all', 'Tất cả', d.rows.length], ['look', d.parts[0].label, d.parts[0].n, 'ri', d.parts[0].tip], ['unsent', d.parts[1].label, d.parts[1].n, 'no', d.parts[1].tip]]),
        S.tab.branch ? button(['Nhánh: ' + S.tab.branch, icon(I.close, 12)], () => { delete S.tab.branch; fresh(); }, 'link', { title: 'Bỏ lọc theo nhánh' }) : null, el('span', { class: 'sp' }), legend(d)),
      table({ key: 'mx', width, all: d.rows.length, rows: list, id: (r) => r.id, open: openApi, cols: [f.cols.has(api) ? api : null, m, p, f.cols.has(b) ? b : null, ...f.roles],
        empty: d.rows.length ? empty(t === 'look' ? 'Không ô nào cần xem' : 'Không có API nào như vậy', t === 'look' ? 'Chưa thấy vai trò nào gọi được API mà nó không nên gọi được.' : '', noFilter('mx')) : empty('Chưa có API nào', 'Bắt API rồi gửi bằng từng vai trò trong Burp, kết quả hiện ở đây.') }),
      el('div', { class: 'pfoot' }, shown(list.length, d.rows.length, 'API'), el('span', { text: 'Bấm một ô để xem vai trò đó trả về gì. Quyền mong đợi sửa trong Burp.' })));
  }

  // ------------------------------------------------------------------------------------------ Lỗi, Vai trò
  function bugs({ bugs: d }) {
    const t = tabOf('bug', 'open'), list = d.list.filter((b) => (t === 'all' || b.open) && has(b.type, b.path, b.role, b.note, b.branch, b.severity.label, b.status.label, b.by, 'API ' + b.id));
    const wide = room(false) > 1000;
    return el('div', { class: 'page' }, titleBar('Lỗi', d.open ? fmt(d.open) + ' lỗi đang mở' : 'Không có lỗi nào đang mở'),
      el('div', { class: 'tools' }, chips('bug', [['open', 'Đang mở', d.open], ['all', 'Tất cả', d.list.length]])),
      table({ key: 'bug', all: d.list.length, rows: list, id: (b) => b.bugId, open: openApi, cols: [
        { t: 'Mức', w: 116, by: (b) => b.rank, cell: (b) => badge(b.severity) }, { t: 'Lỗi', w: 220, grow: 3, by: (b) => b.type, tip: (b) => b.type + '\n' + (b.note || b.about), cell: (b) => [el('b', { text: b.type }), b.note ? el('span', { class: 'mut', text: '  ' + b.note }) : null] },
        { t: 'API', w: 50, c: 'mut', by: (b) => b.id, cell: (b) => String(b.id) }, { t: 'Method', w: 84, by: (b) => b.method, cell: (b) => method(b.method) }, { t: 'Đường dẫn', w: 180, grow: 2, by: (b) => b.path, cell: (b) => path(b.path) },
        { t: 'Vai trò', w: 120, by: (b) => b.role, cell: (b) => b.role }, { t: 'Tình trạng', w: 124, by: (b) => b.status.label, cell: (b) => badge(b.status) },
        wide ? { t: 'Người', w: 90, by: (b) => b.by, cell: (b) => b.by } : null, wide ? { t: 'Lúc', w: 80, c: 'mut', cell: (b) => b.at } : null],
        empty: d.list.length ? empty('Không có lỗi nào đang mở', 'Lỗi đã sửa hoặc đã bỏ qua nằm ở Tất cả.', noFilter2('bug', 'all', 'Xem tất cả')) : empty('Chưa đánh dấu lỗi nào', 'Đánh dấu lỗi từ trang So hai vai trò, hoặc từ một API trong Burp.') }),
      el('div', { class: 'pfoot' }, shown(list.length, d.list.length, 'lỗi'), el('span', { text: 'Đổi tình trạng và sửa lỗi trong Burp.' })));
  }
  const noFilter2 = (key, id, label) => button(label, () => { S.tab[key] = id; fresh(); });

  function roles({ roles: d }) {
    const list = d.list.filter((r) => has(r.name, r.tier.label, r.with));
    return el('div', { class: 'page' }, titleBar('Vai trò', fmt(d.list.length) + ' vai trò, ' + fmt(d.list.filter((r) => r.enabled).length) + ' đang bật', inBurp('roles', '', 'Sửa trong Burp')),
      table({ key: 'roles', all: d.list.length, rows: list, id: (r) => r.name, cols: [
        { t: 'Số', w: 44, c: 'mut', cell: (r) => r.n }, { t: 'Bật', w: 64, by: (r) => (r.enabled ? 0 : 1), cell: (r) => badge({ label: r.enabled ? 'Bật' : 'Tắt', tone: r.enabled ? 'ok' : 'no' }) },
        { t: 'Vai trò', w: 200, grow: 1, by: (r) => r.name, tip: (r) => r.name + ', ' + r.tier.label, cell: (r) => [el('b', { text: r.name }), ' ', badge(r.tier), d.account === r.name ? badge({ label: 'Đang crawl bằng', tone: 'ok' }) : null] },
        { t: 'Đăng nhập bằng', w: 200, grow: 1, by: (r) => r.with, cell: (r) => el('span', { class: r.bare ? 'mut' : null, text: r.with }) }, { t: 'Phiên', w: 150, tip: (r) => r.until, cell: (r) => (r.session ? badge(r.session) : null) }],
        empty: empty('Chưa có vai trò nào', 'Thêm vai trò trong Burp: Phân quyền > Vai trò.', inBurp('roles', '', 'Thêm trong Burp')) }),
      el('div', { class: 'pfoot' }, el('span', { text: 'Token và cookie không bao giờ hiện trên trang này.' })));
  }

  // ------------------------------------------------------------------------------------------ Đang chờ
  const push = (ids, yes) => act('push', { ids, yes, remember: !!S.tab.remember });
  function heldCard(h) {
    const b = (what, label, look, tip) => button(label, () => act('held', { id: h.id, do: what }), look, { title: tip, 'data-k': 'h' + h.id + what, disabled: S.busy.has('held' + JSON.stringify({ id: h.id, do: what })) });
    return el('div', { class: 'held' },
      el('div', { class: 'row1' }, method(h.method), path(h.path), el('span', { class: 'sp' }), h.timedOut ? badge({ label: 'Hết giờ chờ', tone: 'ri' }) : el('span', { class: 'badge t-wa', 'data-until': h.until })),
      el('div', { class: 'why', text: [h.host, h.branch ? 'nhánh ' + h.branch : '', h.time ? 'lúc ' + h.time : ''].filter(Boolean).join(', ') + (h.reason ? '. ' + h.reason : '') }),
      h.timedOut ? el('div', { class: 'why', text: 'Trình duyệt đã thôi chờ. Gửi bây giờ thì request vẫn tới site, nhưng web không nhận được trả lời.' }) : null,
      el('div', { class: 'btns' }, b('pass', 'Gửi tới site', 'send', 'Gửi nguyên bản request này tới site'), b('pass-quiet', 'Gửi riêng', null, 'Gửi tới site bằng đường riêng, Logger++ không thấy'),
        b('later', 'Giữ trên cây', null, 'Site không nhận gì, trình duyệt nhận 200 giả'), b('cancel', 'Hủy request', 'danger', 'Không gửi và không giữ lại')),
      el('details', { 'data-k': 'held:' + h.id }, el('summary', { text: h.edited ? 'Xem request, bạn đã sửa trong Burp' : 'Xem request' }), el('pre', { class: 'code', 'data-s': 'held' + h.id, tabindex: '0', text: h.request })));
  }
  function inbox({ inbox: d }) {
    const rest = d.work.filter((k) => !['Request chờ bạn duyệt', 'Chờ đẩy lên server', 'API mới chờ xếp chỗ', 'API bắt trùng'].includes(k.title));
    const none = !d.held.length && !d.push.length && !d.waiting.length && !d.work.length, ids = d.push.map((p) => p.id), twice = d.waiting.filter((w) => w.dup), fresh = d.waiting.filter((w) => !w.dup);
    return el('div', { class: 'page' }, titleBar('Đang chờ', none ? 'Không có việc nào' : 'Mọi việc đang chờ bạn'),
      none ? empty('Không có việc nào đang chờ', 'Có request bị giữ, API chưa xếp chỗ hay lỗi mới thì hiện ở đây.') : el('div', { class: 'scroll', 'data-s': 'inbox' },
        d.held.length ? el('section', null, el('h2', { text: 'Request chờ bạn duyệt (' + fmt(d.held.length) + ')' }), d.held.map(heldCard)) : null,
        d.push.length ? el('section', null, heading('Chờ đẩy lên server (' + fmt(d.push.length) + ')'),
          el('div', { class: 'btns' }, button([icon(I.up, 14), 'Đẩy ' + fmt(ids.length) + ' request'], () => push(ids, true), 'send'), button('Bỏ ' + fmt(ids.length) + ' request', () => push(ids, false)),
            check('Nhớ cho các API này, lần sau không hỏi', !!S.tab.remember, (on) => { S.tab.remember = on; }, 'remember')),
          el('div', { class: 'list' }, d.push.map((p) => el('div', { class: 'li' }, method(p.method), el('div', { class: 'grow' }, path(p.path), el('div', { class: 'h', text: [p.reason, p.at].filter(Boolean).join(', ') })), mono(p.status),
            button('Đẩy', () => push([p.id], true), null, { 'data-k': 'push' + p.id }), button('Bỏ', () => push([p.id], false), null, { 'data-k': 'skip' + p.id }))))) : null,
        [['API mới chờ xếp chỗ', fresh, 'Mới', 'wa'], ['API bắt trùng', twice, 'Trùng', 'du']].map(([title, l, word, tone]) => (l.length ? el('section', null, heading(title + ' (' + fmt(l.length) + ')', inBurp('work', title, 'Xử lý trong Burp')),
          el('div', { class: 'list' }, l.slice(0, 200).map((w) => el('a', { class: 'li', href: '#/api/' + w.id }, method(w.method), el('div', { class: 'grow' }, path(w.path), el('div', { class: 'h', text: w.branch })), mono(w.status), badge({ label: word, tone })))),
          l.length > 200 ? el('p', { class: 'note', text: 'Đang hiện 200 trong ' + fmt(l.length) + ' API.' }) : null) : null)),
        rest.length ? el('section', null, el('h2', { text: d.held.length || d.push.length || d.waiting.length ? 'Việc khác' : 'Việc nên làm' }), work(rest)) : null));
  }

  // ------------------------------------------------------------------------------------------ Danh sách API, Server
  function excel({ excel: d }) {
    if (!d.loaded) return el('div', { class: 'page' }, titleBar('Danh sách API'), empty('Chưa nạp file chuẩn', 'Nạp danh sách API của khách trong Burp, trang này sẽ cho thấy dòng nào đã gặp, dòng nào chưa.', inBurp('list', '', 'Nạp trong Burp')));
    const t = tabOf('xl', 'all'), all = d.rows.length, list = d.rows.filter((r) => (t === 'all' || (t === 'hit') === r.found) && has(r.stt, r.method, r.path, r.position, r.branches));
    return el('div', { class: 'page' }, titleBar('Danh sách API', [el('b', { text: d.source }), d.sheet ? ', sheet ' + d.sheet : '', ', đã gặp ' + share(d.covered, all) + '%'], el('a', { class: 'btn', href: '/bang#noi-bo' }, icon(I.excel, 14), 'Mở bảng Excel'), inBurp('list')),
      el('div', { class: 'tools' }, chips('xl', [['all', 'Tất cả', all], ['miss', 'Chưa gặp', all - d.covered, 'wa', 'Dòng trong file mà chưa crawl thấy'], ['hit', 'Đã gặp', d.covered, 'ok']]), el('span', { class: 'sp' }), el('span', { class: 'mut', text: fmt(d.notInExcel) + ' API không có trong file' })),
      table({ key: 'xl', all, rows: list, cols: [{ t: 'STT', w: 56, c: 'num mut', by: (r) => Number(r.stt) || r.stt, cell: (r) => String(r.stt == null ? '' : r.stt) }, { t: 'Method', w: 84, by: (r) => r.method, cell: (r) => method(r.method) },
        { t: 'Đường dẫn', w: 260, grow: 3, by: (r) => r.path, cell: (r) => path(r.path) }, { t: 'Vị trí', w: 130, grow: 1, by: (r) => r.position, cell: (r) => r.position }, { t: 'Tình trạng', w: 104, by: (r) => (r.found ? 1 : 0), cell: (r) => badge(r.found ? { label: 'Đã gặp', tone: 'ok' } : { label: 'Chưa gặp', tone: 'wa' }) },
        { t: 'API', w: 110, by: (r) => r.apis[0], cell: (r) => r.apis.map((id, i) => [i ? ', ' : '', apiLink(id)]) }, { t: 'Nhánh', w: 140, grow: 1, by: (r) => r.branches, cell: (r) => r.branches }],
        empty: empty(t === 'miss' ? 'Đã gặp đủ mọi dòng' : 'Chưa gặp dòng nào', '', noFilter('xl')) }),
      el('div', { class: 'pfoot' }, shown(list.length, all, 'dòng')));
  }

  function server({ server: d }) {
    if (!d.ready) return el('div', { class: 'page' }, titleBar('Server'), empty('Chưa cài server theo dõi', 'Điền địa chỉ, round và token trong Burp. Token không hiện trên trang này.', inBurp('server', '', 'Cài trong Burp')));
    const t = tabOf('sv', 'all'), names = known('dat-ten') ? el('a', { class: 'btn', href: '#/dat-ten' }, icon(I.name, 14), 'Đặt tên') : null, wide = room(false) > 1040;
    const bar = titleBar('Server', ['Round ', el('b', { text: d.round }), d.fetched ? ', đọc lúc ' + d.fetched : '', d.status && !d.status.startsWith('Round ') ? '. ' + d.status : ''], d.known ? names : null, inBurp('server'));
    if (!d.known) return el('div', { class: 'page' }, bar, empty('Chưa đọc round ' + d.round, 'Đọc round trong Burp thì trang này hiện API nào đã lên server, API nào chưa.', inBurp('server', '', 'Đọc trong Burp')));
    const list = d.rows.filter((r) => (t === 'all' || (t === 'todo' ? r.k.some((k) => d.kinds[k].todo) : r.k.includes(Number(t)))) && has(r.method, r.path, r.name, r.owner, r.user, r.branch, r.says, r.api ? 'API ' + r.api : ''));
    const first = (r) => d.kinds[r.k.length ? r.k[0] : 7];
    return el('div', { class: 'page' }, bar,
      el('div', { class: 'tools' }, chips('sv', [['all', 'Tất cả', d.rows.length], ['todo', 'Cần xử lý', d.todo], ...d.kinds.map((k, i) => [String(i), k.label, k.n, k.tone, k.tip]).filter((x) => x[2] || t === x[0])])),
      table({ key: 'sv', all: d.rows.length, rows: list, id: (r) => r.id, open: (r) => { if (r.api) go('api', r.api); else W.toast('API này chỉ có trên server, extension chưa có.'); }, cols: [
        { t: 'Method', w: 84, by: (r) => r.method, cell: (r) => method(r.method) }, { t: 'Đường dẫn', w: 220, grow: 3, by: (r) => r.path, tip: (r) => r.path + (r.host ? '\n' + r.host : ''), cell: (r) => path(r.path) },
        { t: 'Tên trên server', w: 160, grow: 2, by: (r) => r.name, cell: (r) => (r.name ? r.name : el('span', { class: 'mut', text: r.code || r.time ? 'Chưa đặt' : '' })) }, { t: 'Người làm', w: 96, by: (r) => r.owner, cell: (r) => r.owner },
        wide ? { t: 'Mã', w: 50, by: (r) => r.code || null, cell: (r) => mono(r.code || '') } : null, wide ? { t: 'Đẩy lên', w: 130, cell: (r) => [r.user, r.time].filter(Boolean).join(', ') } : null,
        { t: 'Tình trạng', w: 210, grow: 1, by: (r) => (r.k.length ? r.k[0] : 7), tip: (r) => r.says + '\n' + r.k.map((k) => d.kinds[k].tip).join('\n'), cell: (r) => [dot(first(r).tone), ' ', r.says || first(r).label] }],
        empty: d.rows.length ? empty('Không có dòng nào như vậy', '', noFilter('sv')) : empty('Round này chưa có dòng nào', 'Đẩy API lên trong Burp thì chúng hiện ở đây.') }),
      el('div', { class: 'pfoot' }, shown(list.length, d.rows.length, 'dòng'), el('span', { text: d.address }), el('span', { class: 'sp' }), el('span', { text: d.autoPush })));
  }

  // ------------------------------------------------------------------------------------------ Nhật ký, Cài đặt
  function log({ log: d }) {
    const list = d.filter((l) => has(l.text, l.time, l.api ? 'API ' + l.api : ''));
    return el('div', { class: 'page' }, titleBar('Nhật ký', '500 dòng mới nhất, token đã che'),
      table({ key: 'log', flow: true, all: d.length, rows: list, cols: [{ t: 'Lúc', w: 90, cell: (l) => mono(l.time) }, { t: 'Nội dung', w: 300, grow: 1, c: 'wrap', cell: (l) => el('span', { text: l.text }) }, { t: 'API', w: 90, cell: (l) => (l.api ? apiLink(l.api) : null) }], empty: empty('Nhật ký còn trống', '') }));
  }
  function settings({ settings: d }) {
    const long = (i) => typeof i.value === 'string' && i.value.length > 28;
    const line = (i) => el('div', { class: 'li' }, el('div', { class: 'grow' }, el('div', { text: i.label }), i.says ? el('div', { class: 'h', text: i.says }) : null, long(i) ? el('div', { class: 'mono', text: i.value }) : null), i.value === '' || long(i) ? null : typeof i.value === 'boolean' ? badge({ label: i.value ? 'Bật' : 'Tắt', tone: i.value ? 'ok' : 'no' }) : el('b', { text: i.value }));
    const all = d.groups.map((g) => ({ ...g, items: g.items.filter((i) => has(i.label, i.says, g.title, String(i.value))) })).filter((g) => g.items.length);
    return el('div', { class: 'page' }, titleBar('Cài đặt', 'Xem ở đây, sửa trong Burp', inBurp('settings', '', 'Sửa trong Burp')),
      all.length ? el('div', { class: 'scroll', 'data-s': 'settings' }, el('div', { class: 'grid2 even' }, all.map((g) => el('section', null, el('h2', { text: g.title }), el('div', { class: 'list' }, g.items.map(line))))))
        : empty('Không có cài đặt nào khớp', 'Không cài đặt nào có "' + S.q + '".', button('Bỏ tìm', () => W.search(''))));
  }

  // ------------------------------------------------------------------------------------------ the menu
  const one = (key, what) => () => [[key, what || key]];
  page('tong-quan', { area: '', at: 0, name: 'Tổng quan', icon: 'home', draw: home });
  page('api', { area: 'Thu thập', at: 1, name: 'Bảng API', icon: 'api', count: (s) => s.counts.apis, draw: apis, reads: ([id]) => [['apis', 'apis'], ...(id ? [['one', 'api', { id }]] : [])], escape: ([id]) => { if (id) go('api'); } });
  page('nhanh', { area: 'Thu thập', at: 2, name: 'Theo nhánh', icon: 'branch', count: (s) => s.counts.branches, draw: branches, reads: one('branches') });
  page('phan-quyen', { area: 'Phân quyền', at: 1, name: 'Ma trận', icon: 'matrix', count: (s) => s.counts.look + s.counts.bad, draw: matrix, reads: one('matrix') });
  page('vai-tro', { area: 'Phân quyền', at: 3, name: 'Vai trò', icon: 'user', count: (s) => s.counts.roles, draw: roles, reads: one('roles') });
  page('cho-xu-ly', { area: 'Hộp việc', at: 1, name: 'Đang chờ', icon: 'wait', count: (s) => s.counts.inbox, hot: true, draw: inbox, reads: one('inbox') });
  page('loi', { area: 'Hộp việc', at: 2, name: 'Lỗi', icon: 'bug', count: (s) => s.counts.bugs, draw: bugs, reads: one('bugs') });
  page('excel', { area: 'Dự án', at: 1, name: 'Danh sách API', icon: 'list', draw: excel, reads: one('excel') });
  page('bang', { area: 'Dự án', at: 2, name: 'Bảng Excel', icon: 'excel', href: '/bang#noi-bo' });
  page('server', { area: 'Dự án', at: 3, name: 'Server', icon: 'server', draw: server, reads: one('server') });
  page('cai-dat', { area: 'Cài đặt', at: 1, name: 'Cài đặt', icon: 'cog', draw: settings, reads: one('settings') });
  page('nhat-ky', { area: 'Cài đặt', at: 2, name: 'Nhật ký', icon: 'log', draw: log, reads: one('log') });
})();
