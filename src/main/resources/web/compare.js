/* WCrawl (V_16.21): "So hai vai trò": what two roles got from one API next to each other. Nothing is sent to the site from here. */
(() => {
  'use strict';
  const W = window.WCrawl;
  const { S, I, el, icon, fmt, badge, method, path, button, empty, seg, check, field, inBurp, act, page, go, get } = W;
  const LINE = 20, PARTS = [['0', 'Trả về', 'Nội dung server trả về'], ['1', 'Header', 'Dòng đầu và header của response'], ['2', 'Gửi đi', 'Request mà mỗi vai trò đã gửi']];
  const view = { part: '0', only: false, bare: false, sync: true };
  /** What was typed and not saved, by API and role. */
  const typed = new Map();
  let last = null, lastQ = null, spot = -1, pieces = new Map(), pieceOf = '';

  const query = ([id, b, a]) => ({ id, a: a || '', b: b || '', part: view.part, only: view.only ? '1' : '0', bare: view.bare ? '1' : '0', ...(S.q ? { find: S.q } : {}) });
  const show = (id, b, a) => go(...['so', id, b, a].slice(0, a ? 4 : b ? 3 : 2));

  /** The text with what differs from the other side, and what is looked for, marked. */
  function marked(text, from, to) {
    const cuts = [];
    if (to > from) cuts.push([from, to, 'w']);
    if (S.q) for (let i = text.toLowerCase().indexOf(S.q), n = 0; i >= 0 && n < 50; i = text.toLowerCase().indexOf(S.q, i + S.q.length), n++) cuts.push([i, i + S.q.length, 'f']);
    if (!cuts.length) return [text];
    const at = [...new Set([0, text.length, ...cuts.flatMap((c) => [c[0], c[1]])])].sort((x, y) => x - y), out = [];
    for (let i = 0; i + 1 < at.length; i++) {
      const c = cuts.filter((x) => x[0] <= at[i] && x[1] >= at[i + 1]).map((x) => x[2]);
      out.push(c.length ? el('mark', { class: c.join(' '), text: text.slice(at[i], at[i + 1]) }) : text.slice(at[i], at[i + 1]));
    }
    return out;
  }
  /** Which part of a line differs: what is the same at both ends is left out. Null when little is the same. */
  function middle(x, y) {
    let a = 0, z = 0;
    const n = Math.min(x.length, y.length);
    while (a < n && x[a] === y[a]) a++;
    while (z < n - a && x[x.length - 1 - z] === y[y.length - 1 - z]) z++;
    return (a + z) * 4 < n ? null : [a, z];
  }

  function line(r, side, at) {
    if (!r) return el('div', { class: 'ln' }, el('span', { class: 'no' }), el('span', { class: 'tx mut', text: '...' }));
    if (r.length === 1) return el('div', { class: 'ln cutout' }, el('span', { class: 'no' }), el('span', { class: 'tx', text: side ? '' : fmt(-r[0]) + ' dòng giống nhau' }));
    const m = r[4], mine = side ? 2 : 1, none = m & (side ? 8 : 4), text = r[side * 2 + 1], other = r[3 - side * 2], hid = m & 16;
    const d = m & mine && !none && !(m & (side ? 4 : 8)) && !hid ? middle(text, other) : null;
    return el('div', { class: 'ln' + (none ? ' none' : m & mine ? ' df' : '') + (at === spot && !none ? ' at' : ''), title: hid ? 'Phần bị che ở dòng này khác nhau' : null },
      el('span', { class: 'no', text: none ? '' : r[side * 2] }), el('span', { class: 'tx' }, none ? '' : marked(text, d ? d[0] : 0, d ? text.length - d[1] : 0), hid && side ? el('i', { text: '  khác ở phần bị che' }) : null));
  }

  /** One side: a window on all its lines; those that are not here yet are asked for. */
  function pane(d, side, q) {
    const holder = el('div', { class: 'vis' }), all = el('div', { class: 'lines' }, holder), box = el('div', { class: 'pane', tabindex: '0', 'data-s': 'cmp' + side, 'data-k': 'cmp' + side, role: 'region', 'aria-label': (side ? d.b : d.a).name }, all);
    all.style.height = d.rows * LINE + 'px';
    all.style.minWidth = 'calc(' + (d.wide + (view.bare ? 0 : 3)) + 'ch + 80px)';
    let from = -1, to = -1;
    const fill = (again) => {
      const a = Math.max(0, Math.floor(box.scrollTop / LINE) - 12), b = Math.min(d.rows, a + Math.ceil((box.clientHeight || 400) / LINE) + 24);
      if (again !== true && a === from && b === to) return;
      from = a; to = b;
      const out = [];
      for (let i = a; i < b; i++) {
        const k = Math.floor(i / d.piece), p = pieces.get(k);
        if (p === undefined) ask(d, k, q);
        out.push(line(p && p[i - k * d.piece], side, i));
      }
      holder.style.transform = 'translateY(' + a * LINE + 'px)';
      holder.replaceChildren(...out);
    };
    box.fill = () => fill(true);
    box.addEventListener('scroll', () => {
      fill();
      if (view.sync) for (const o of document.querySelectorAll('.pane')) if (o !== box) { if (o.scrollTop !== box.scrollTop) o.scrollTop = box.scrollTop; if (o.scrollLeft !== box.scrollLeft) o.scrollLeft = box.scrollLeft; }
    }, { passive: true });
    return box;
  }
  function ask(d, k, q) {
    pieces.set(k, null);
    const of = pieceOf;
    get('compare', { ...q, from: k * d.piece }).then((x) => {
      if (of !== pieceOf) return;
      if (x.pair !== d.pair) { W.refresh(true); return; }                       // sent again meanwhile
      pieces.set(k, x.lines);
      for (const e of document.querySelectorAll('.pane')) e.fill();
    }).catch(() => { if (of === pieceOf) pieces.delete(k); });                   // asked for again at the next scroll
  }

  /** To the next place that differs, or that has what is looked for. */
  function jump(d, by) {
    const l = d.found || d.spots;
    if (!l.length) return;
    const now = l.indexOf(spot), next = now >= 0 ? (now + by + l.length) % l.length : by > 0 ? 0 : l.length - 1;
    spot = l[next];
    for (const e of document.querySelectorAll('.pane')) {
      const top = spot * LINE;
      if (top < e.scrollTop + LINE || top > e.scrollTop + e.clientHeight - 3 * LINE) e.scrollTop = Math.max(0, top - e.clientHeight / 3);
      e.fill();
    }
    const n = document.getElementById('spotNo');
    if (n) n.textContent = spots(d);
  }
  const spots = (d) => {
    const l = d.found || d.spots, at = l.indexOf(spot), more = d.found ? d.found.length >= 2000 : d.places > l.length;
    return (d.found ? 'Tìm thấy ' : 'Chỗ khác ') + (at >= 0 ? fmt(at + 1) + ' / ' : '') + fmt(d.found ? l.length : d.places) + (d.found && more ? ' dòng đầu' : '');
  };

  function same(d) {
    const none = d.a.none || d.b.none, eq = d.total - d.different;
    if (none || !d.total) return null;
    return badge({ label: d.different ? 'Giống nhau ' + fmt(eq) + ' / ' + fmt(d.total) + ' dòng' : 'Giống hệt nhau', tone: d.look ? 'ri' : 'no' }, d.hiddenOnly ? 'Chỉ khác ở phần bị che (token, cookie, mật khẩu)' : null);
  }

  function roles(d, cur, other, pick, name) {
    return el('select', { 'aria-label': name, 'data-k': name, onchange: (e) => pick(e.target.value) }, d.roles.map((r) => el('option', { value: r.key, selected: r.key === cur, disabled: r.key === other },
      r.key + ' (' + r.label + (r.status == null ? '' : ' ' + r.status) + ')')));
  }

  function compare({ one, one2 }, args) {
    if (one2 && !W.order.ids.length) { W.order.key = 'api'; W.order.ids = one2.rows.map((r) => r.id); }
    if (!args[0]) return el('div', { class: 'page' }, W.titleBar('So hai vai trò', 'Cùng một API, hai vai trò nhận được gì'), empty('Chưa chọn API', 'Bấm một ô trong Ma trận, hoặc một vai trò ở chi tiết của API.',
      last ? button('Xem lại API ' + last.id, () => show(last.id, last.b.key, last.a.key), 'pri') : null, el('a', { class: last ? 'btn' : 'btn pri', href: '#/phan-quyen' }, 'Mở Ma trận')));
    let d = one;
    if (d === undefined) {
      if (!S.lost && !S.expired) W.refresh(true);
      if (!last || String(last.id) !== args[0]) return el('div', { class: 'page' }, el('div', { class: 'empty', role: 'status' }, el('span', { text: 'Đang đọc từ Burp...' })));
      d = last;                                                                 // what stands there stays until the new lines are here
    } else if (d && d !== last) {
      const of = [d.pair, view.part, view.only, view.bare].join(' ');
      if (!last || last.id !== d.id || last.a.key !== d.a.key || last.b.key !== d.b.key) spot = -1;
      if (of !== pieceOf) { pieces = new Map(); pieceOf = of; spot = -1; }
      pieces.set(0, d.lines);
      last = d;
      lastQ = query(args);
    }
    if (!d) return el('div', { class: 'page' }, W.titleBar('So hai vai trò'), empty('Không còn API này', 'API đã bị xóa hoặc đã gộp vào API khác trong Burp.', el('a', { class: 'btn', href: '#/api' }, 'Mở Bảng API')));
    const q = lastQ;
    const ids = W.order.ids, i = ids.indexOf(d.id), to = (by) => button(by < 0 ? 'API trước' : 'API sau', () => show(ids[i + by], args[1] ? d.b.key : '', args[2] ? d.a.key : ''), null, { disabled: i < 0 || !ids[i + by], 'data-k': 'go' + by, title: 'Theo thứ tự đang xếp và đang lọc ở ' + (W.order.key === 'phan-quyen' ? 'Ma trận' : 'Bảng API') });
    const set = (k) => (v) => { view[k] = v; if (k === 'bare') { S.asked = true; W.render(); } else { spot = -1; W.fresh(); } };
    const nothing = d.a.none || d.b.none, l = d.found || d.spots, crawl = d.b.key === d.roles[0].key;
    const swap = el('button', { type: 'button', class: 'iconbtn', title: 'Đổi hai bên cho nhau', 'aria-label': 'Đổi hai bên cho nhau', 'data-k': 'swap', onclick: () => show(d.id, d.a.key, d.b.key) }, icon(I.swap, 14));
    const head = (x, n) => el('div', { class: 'chead' }, n ? swap : null, roles(d, x.key, n ? d.a.key : d.b.key, (v) => (n ? show(d.id, v, d.a.key) : show(d.id, d.b.key, v)), n ? 'Vai trò bên phải' : 'Vai trò bên trái'),
      x.status == null ? null : badge({ label: x.status, tone: x.tone }, 'Mã trả về'), el('span', { class: 'mut', text: x.size, title: x.size }));
    const side = (x, n) => el('section', { class: 'cside' }, head(x, n), x.none ? empty(x.none, x.error || (x.key === d.roles[0].key ? '' : 'Chưa có gì để so. Gửi lại API bằng vai trò này trong Burp.'), inBurp('api', d.id, null, x.key === d.roles[0].key ? '' : x.key))
      : !d.rows ? empty(view.only && d.total ? 'Hai bên giống hệt nhau' : 'Không có nội dung', view.only && d.total ? 'Bỏ chọn "Chỉ hiện chỗ khác" để xem cả nội dung.' : '') : pane(d, n, q));
    return el('div', { class: 'page long', 'data-s': 'so' },
      el('div', { class: 'ptitle' }, method(d.method), el('h1', { class: 'mono', text: d.path }), el('span', { class: 'lead grow', text: 'API ' + d.id + ', ' + d.branch }), to(-1), to(1), el('a', { class: 'btn', href: '#/api/' + d.id, 'data-k': 'see' }, 'Chi tiết API'), inBurp('api', d.id, null, crawl ? '' : d.b.key)),
      el('div', { class: 'tools' }, seg(PARTS, view.part, set('part'), 'Phần so'),
        check('Cuộn cùng nhau', view.sync, (v) => { view.sync = v; }, 'sync'), check('Chỉ hiện chỗ khác', view.only, set('only'), 'only'), check('Che số điện thoại, địa chỉ', !view.bare, (v) => set('bare')(!v), 'bare'), el('span', { class: 'sp' }),
        nothing || !l.length && !d.found ? null : el('span', { class: 'jump' }, el('span', { id: 'spotNo', text: spots(d) }), el('button', { type: 'button', class: 'iconbtn', 'aria-label': 'Chỗ trước', title: 'Chỗ trước (Shift F3)', disabled: !l.length, 'data-k': 'up', onclick: () => jump(d, -1) }, icon(I.upper, 14)),
          el('button', { type: 'button', class: 'iconbtn', 'aria-label': 'Chỗ sau', title: 'Chỗ sau (F3)', disabled: !l.length, 'data-k': 'down', onclick: () => jump(d, 1) }, icon(I.down, 14))), same(d)),
      d.cut ? el('div', { class: 'banner info', text: 'Nội dung quá lớn, chỉ so 2 MB đầu.' }) : null,
      d.hiddenOnly && !nothing ? el('div', { class: 'banner info', text: 'Hai bên chỉ khác ở phần bị che: token, cookie hoặc mật khẩu.' }) : null,
      el('div', { class: 'cmp' }, side(d.a, 0), side(d.b, 1)),
      el('div', { class: 'verdict' }, el('div', { class: 'grow' }, el('b', { text: d.ask }), ' ', el('span', { class: 'mut', text: d.why }), d.marked.length ? el('div', { class: 'mut', text: 'Đã đánh dấu: ' + d.marked.join('; ') }) : null),
        el('div', { class: 'btns' }, button('Quyền mong đợi', () => act('open', { what: 'expected' }), null, { title: 'Vai trò này đúng là được dùng: đặt quyền mong đợi cho nhánh trong Burp, ô này thành Đúng', 'data-k': 'expected' }),
          button([icon(I.talk, 14), 'Đưa vào Hỏi đáp'], () => question(d), null, { 'data-k': 'ask' }), button([icon(I.bug, 14), 'Đánh dấu lỗi'], () => mark(d), 'pri', { 'data-k': 'bug' }))));
  }

  // ------------------------------------------------------------------------------------------ what comes of it
  function question(d) {
    const key = 'q' + d.id + ' ' + d.b.key, t = el('textarea', { rows: 4, value: typed.get(key) || d.question, oninput: () => typed.set(key, t.value) }), no = el('small', { class: 'bad', role: 'alert' });
    W.dialog('Đưa vào Hỏi đáp', [el('div', { class: 'mut' }, method(d.method), ' ', path(d.path)), field('Câu hỏi cho khách', t, 'Câu hỏi nằm ở trang Hỏi đáp của dự án. Chưa gửi cho ai.'), no], [['Hủy', null], ['Đưa vào Hỏi đáp', async () => {
      if (!t.value.trim()) { no.textContent = 'Câu hỏi còn trống'; t.focus(); return false; }
      if (!await act('ask', { id: d.id, text: t.value })) return false;
      typed.delete(key);
      return true;
    }, 'pri']]);
  }
  function mark(d) {
    const key = 'b' + d.id + ' ' + d.b.key, b = d.bug, was = typed.get(key) || { type: b.type, severity: b.severity, status: b.status, role: b.role, note: b.note }, now = { ...was };
    const keep = (k, v) => { now[k] = v; typed.set(key, now); }, about = el('small', { text: b.types[now.type].about });
    const pick = (list, k, more) => el('select', { onchange: (e) => { keep(k, e.target.selectedIndex); if (more) more(); } }, list.map((x, i) => el('option', { selected: i === now[k] }, x)));
    const note = el('textarea', { rows: 5, value: now.note, oninput: () => keep('note', note.value) });
    const type = field('Loại lỗi', pick(b.types.map((x) => x.label), 'type', () => { about.textContent = b.types[now.type].about; }));
    type.append(about);
    W.dialog('Đánh dấu lỗi', [el('div', { class: 'mut' }, method(d.method), ' ', path(d.path)), type,
      el('div', { class: 'two' }, field('Mức độ', pick(b.severities, 'severity')), field('Tình trạng', pick(b.statuses, 'status'))),
      field('Vai trò làm lại được lỗi', el('select', { onchange: (e) => keep('role', e.target.value) }, el('option', { value: '', selected: !now.role }, 'Chưa rõ'), d.roles.slice(1).map((r) => el('option', { value: r.key, selected: r.key === now.role }, r.key)))),
      field('Lỗi là gì, làm lại thế nào', note)], [['Hủy', null], ['Đánh dấu lỗi', async () => {
      if (!await act('bug', { id: d.id, ...now })) return false;
      typed.delete(key);
      return true;
    }, 'pri']]);
  }

  document.addEventListener('keydown', (e) => {
    if (e.key === 'F3' && S.route === 'so' && last && !document.getElementById('dlg').open) { e.preventDefault(); jump(last, e.shiftKey ? -1 : 1); }
  });
  page('so', { area: 'Phân quyền', at: 2, name: 'So hai vai trò', icon: 'compare', draw: compare, escape: ([id]) => go(W.order.key === 'phan-quyen' ? 'phan-quyen' : 'api', ...(id && W.order.key !== 'phan-quyen' ? [id] : [])),
    reads: (args) => (args[0] ? [['one', 'compare', query(args)], ...(W.order.ids.length ? [] : [['one2', 'apis']])] : []) });
})();
