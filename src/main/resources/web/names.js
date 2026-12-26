/* WCrawl (V_16.21): "Đặt tên trên server": many names at once in a wide table. The draft is kept by Burp, and Burp asks before anything is written. */
(() => {
  'use strict';
  const W = window.WCrawl;
  const { S, I, el, icon, fmt, has, dot, method, path, button, empty, chips, tabOf, titleBar, inBurp, table, act, page, go } = W;
  const WRITE = 0, CLASH = 1, LEFT = 2, SAME = 3, NONE = 4;
  let last = Promise.resolve();

  /** One after the other: "Ghi" must not overtake the name that was typed before it. */
  const send = (body) => (last = last.then(() => act('names', body)));
  const tick = (ids, on) => send({ do: 'tick', ids, on });

  // ------------------------------------------------------------------------------------------ typing
  const rowOf = (id) => [...document.querySelectorAll('.tbox tr')].find((t) => t.row && t.row.id === id);
  /** Goes to a line, wherever it stands: only what is seen is there. */
  function reach(i) {
    const box = document.querySelector('.tbox'), r = box && box.rows && box.rows[i];
    if (!r) return null;
    if (!rowOf(r.id)) { box.scrollTop = Math.max(0, i * 30 - box.clientHeight / 2); box.fill(); }
    const tr = rowOf(r.id);
    if (tr) tr.scrollIntoView({ block: 'nearest' });
    return r;
  }
  function edit(of) {
    const tr = rowOf(of.id), td = tr && tr.querySelector('td.edit');
    if (!td || td.querySelector('input')) return;
    let r = tr.row;
    const box = document.querySelector('.tbox'), at = tr.at, was = r.name, hand = r.hand;
    let over = false;
    const end = (save, by) => {
      if (over) return;
      over = true;
      r = tr.row;                                            // it may have been read again meanwhile
      const text = i.value.replace(/\s*[\r\n]+\s*/g, ' ').trim();
      if (save && text !== was) { r.name = text; r.hand = true; }
      td.replaceChildren(...[fresh(r)].flat());
      if (save && text !== was) send({ do: 'type', cells: [[r.id, text]] }).then((done) => { if (!done) { r.name = was; r.hand = hand; if (S.route === 'dat-ten') W.fresh(); } });
      const next = by ? reach(at + by) : null;
      if (next) edit(next); else if (by !== null && tr.isConnected) tr.focus({ preventScroll: true });
    };
    const i = el('input', { type: 'text', value: was, maxlength: 1000, 'aria-label': 'Tên mới của ' + r.method + ' ' + r.path,
      onkeydown: (e) => {
        if (e.key === 'Enter' || e.key === 'Tab') { e.preventDefault(); end(true, e.shiftKey ? -1 : 1); }
        else if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); end(false, 0); }
        e.stopPropagation();
      },
      onblur: () => end(true, null),
      onpaste: (e) => {
        const lines = (e.clipboardData.getData('text/plain') || '').replace(/\r\n?/g, '\n').replace(/\n+$/, '').split('\n');
        if (lines.length < 2) return;
        // a column from Excel: this line and those below it, as they stand here
        e.preventDefault();
        over = true;
        const cells = lines.slice(0, box.rows.length - at).map((t, k) => [box.rows[at + k].id, t.split('\t')[0].replace(/^"([\s\S]*)"$/, '$1').replace(/""/g, '"')]);
        td.replaceChildren(...[fresh(r)].flat());
        tr.focus({ preventScroll: true });
        send({ do: 'type', cells });
      } });
    td.replaceChildren(i);
    i.focus(); i.select();
  }
  const fresh = (r) => (r.name ? (r.st <= CLASH || r.hand && r.st !== SAME ? el('b', { text: r.name }) : el('span', { class: 'mut', text: r.name })) : el('span', { class: 'mut', text: r.note || 'Bấm để đặt tên' }));

  // ------------------------------------------------------------------------------------------ the page
  function strip(d) {
    const r = d.running, l = d.last;
    if (d.waiting) return el('div', { class: 'strip wait', role: 'status' }, el('b', { text: 'Đang chờ bạn đồng ý trong cửa sổ Burp' }), el('span', { text: d.waiting + '. Chưa có gì được ghi lên server.' }));
    if (r) {
      return el('div', { class: 'strip' }, el('b', { text: r.stopping ? 'Đang dừng' : r.what }), el('progress', { max: r.of, value: r.at, 'aria-label': 'Tiến độ ghi' }), el('span', { text: fmt(r.at) + ' / ' + fmt(r.of) + ' dòng, đã ghi ' + fmt(r.there)
        + (r.clash ? ', người khác vừa sửa ' + fmt(r.clash) : '') + (r.failed ? ', không ghi được ' + fmt(r.failed) : '') }), el('span', { class: 'sp' }), button('Dừng', () => act('names', { do: 'stop' }), 'danger', { disabled: r.stopping, 'data-k': 'stop' }));
    }
    return l ? el('div', { class: 'strip' + (l.bad ? ' bad' : '') }, el('span', { class: 'grow', text: l.says }), l.back ? button([icon(I.undo, 14), 'Hoàn tác lần ghi này'], () => act('names', { do: 'takeBack', id: l.id }), null, { title: 'Trả lại tên cũ trên server. Burp hỏi lại trước khi ghi', 'data-k': 'takeBack' }) : null, el('button', { type: 'button', class: 'iconbtn', 'aria-label': 'Cất dòng này', title: 'Cất dòng này', 'data-k': 'hide', onclick: () => act('names', { do: 'hide' }) }, icon(I.close, 14))) : null;
  }

  function names({ names: d }) {
    if (!d.ready) return el('div', { class: 'page' }, titleBar('Đặt tên trên server'), empty('Chưa cài server theo dõi', 'Điền địa chỉ, round và token trong Burp. Token không hiện trên trang này.', inBurp('server', '', 'Cài trong Burp')));
    S.quick = !!(d.running || d.waiting);
    if (!d.rows.length) return el('div', { class: 'page' }, titleBar('Đặt tên trên server', ['Round ', el('b', { text: d.round })]), empty(d.fetched ? 'Round này chưa có dòng nào' : 'Chưa đọc round ' + d.round, 'Đọc round trong Burp, các dòng trên server sẽ hiện ở đây để đặt tên.', inBurp('server', '', 'Đọc trong Burp')));
    const t = tabOf('dt', 'all'), n = d.kinds.map((k) => k.n), idle = !d.running && !d.waiting, tight = W.room(false) < 1020;
    const list = d.rows.filter((r) => (t === 'all' || r.st === Number(t)) && has(r.method, r.path, r.now, r.name, r.who, r.user, r.branch, r.note, r.api ? 'API ' + r.api : ''));
    const free = list.filter((r) => r.st === LEFT), on = list.filter((r) => r.st === WRITE), clash = n[CLASH] > 0;
    const says = (r) => (r.st === WRITE || r.st === LEFT ? [r.note, r.others ? 'của người khác' : ''].filter((x, i) => x && !(i && r.note === 'Của người khác')).join(', ') : '');
    const shown = table({ key: 'dt', all: d.rows.length, rows: list, id: (r) => r.id, open: edit, cols: [
      { t: '', w: 34, c: 'mid', cell: (r) => el('input', { type: 'checkbox', checked: r.st === WRITE, disabled: r.st !== WRITE && r.st !== LEFT, 'aria-label': 'Ghi ' + r.method + ' ' + r.path, 'data-k': 'dt-tick:' + r.id, tabindex: '-1', onchange: (e) => tick([r.id], e.target.checked) }) },
      { t: 'Method', w: 84, by: (r) => r.method, cell: (r) => method(r.method) },
      { t: 'Đường dẫn', w: tight ? 140 : 170, grow: 2, by: (r) => r.path, tip: (r) => r.path + '\n' + r.host + (r.branch ? '\n' + r.branch : ''), cell: (r) => path(r.path) },
      { t: 'Tên đang có', w: tight ? 110 : 130, grow: 2, by: (r) => r.now, tip: (r) => r.now || null, cell: (r) => (!r.now ? el('span', { class: 'mut', text: 'Chưa đặt' }) : r.st <= CLASH ? el('s', { text: r.now }) : r.now) },
      { t: 'Tên mới', w: tight ? 140 : 170, grow: 3, c: 'edit', by: (r) => r.name, tip: (r) => (r.name ? r.name + '\n' : '') + 'Bấm để sửa', cell: fresh },
      tight ? null : { t: 'Người làm', w: 96, by: (r) => r.who, tip: (r) => (r.user ? 'Người đẩy: ' + r.user : null), cell: (r) => (r.who ? r.who : el('span', { class: 'mut', text: 'Chưa có' })) },
      { t: 'Tình trạng', w: clash ? 320 : 215, by: (r) => r.st, tip: (r) => [d.kinds[r.st].label, says(r) || r.note, r.who ? 'Người làm: ' + r.who : ''].filter(Boolean).join('\n'), cell: (r) => [dot(d.kinds[r.st].tone), ' ', r.st === CLASH ? el('span', null, d.kinds[CLASH].label, ' ',
        button('Giữ của họ', () => send({ do: 'theirs', id: r.id }), 'link', { 'data-k': 'theirs:' + r.id }), button('Ghi của tôi', () => send({ do: 'mine', id: r.id }), 'link', { 'data-k': 'mine:' + r.id })) : [d.kinds[r.st].label, el('span', { class: 'mut', text: says(r) ? ', ' + says(r).toLowerCase() : '' })]] }],
    empty: empty('Không có dòng nào như vậy', '', button('Xem tất cả', () => { S.tab.dt = 'all'; W.fresh(); })) });
    shown.addEventListener('keydown', (e) => {
      const tr = e.target.closest('tr');
      if (e.target !== tr || !tr.row) return;
      if (e.key === 'F2') { e.preventDefault(); edit(tr.row); }
      else if (e.key === ' ') { e.preventDefault(); if (tr.row.st === WRITE || tr.row.st === LEFT) tick([tr.row.id], tr.row.st === LEFT); }
      else if (e.key === 'Delete' && tr.row.hand) send({ do: 'type', cells: [[tr.row.id, '']] });
    });
    const usual = d.style === d.usual;
    return el('div', { class: 'page' },
      titleBar('Đặt tên trên server', ['Round ', el('b', { text: d.round }), d.fetched ? ', đọc lúc ' + d.fetched : ''],
        button([icon(I.undo, 14), 'Hoàn tác'], back, null, { disabled: !d.steps, title: 'Bỏ thay đổi vừa rồi trong bản nháp (Ctrl Z)', 'data-k': 'back' }), inBurp('server'),
        button([icon(I.up, 14), 'Ghi ' + fmt(n[WRITE]) + ' tên'], () => send({ do: 'write' }), 'send', { disabled: !n[WRITE] || !idle, title: 'Burp hiện từng dòng để bạn xem lại, đồng ý rồi mới ghi', 'data-k': 'write' })),
      strip(d),
      el('div', { class: 'tools' }, chips('dt', [['all', 'Tất cả', d.rows.length], ...d.kinds.map((k, i) => [String(i), k.label, k.n, k.tone]).filter((x) => x[2] || t === x[0])]), el('span', { class: 'sp' }),
        el('label', { class: 'opt' }, 'Kiểu tên', el('select', { 'data-k': 'style', title: (d.styles.find((s) => s.id === d.style) || {}).label, onchange: (e) => { S.asked = true; send({ do: 'style', style: e.target.value }); } }, d.styles.map((s) => el('option', { value: s.id, selected: s.id === d.style }, s.label)))),
        usual ? null : button('Luôn dùng kiểu này', () => send({ do: 'usual', style: d.style }), null, { title: 'Lần sau mở ra là kiểu này, cả trong Burp', 'data-k': 'usual' }), inBurp('styles', '', 'Thêm kiểu tên')),
      shown,
      el('div', { class: 'pfoot' }, el('span', { text: 'Sẽ ghi ' + fmt(n[WRITE]) + ' trong ' + fmt(d.rows.length) + ' dòng' }),
        free.length ? button('Chọn thêm ' + fmt(free.length) + ' dòng đang hiện', () => tick(free.map((r) => r.id), true), 'link', { 'data-k': 'all' }) : null,
        on.length ? button('Bỏ chọn ' + fmt(on.length) + ' dòng đang hiện', () => tick(on.map((r) => r.id), false), 'link', { 'data-k': 'none' }) : null,
        el('span', { class: 'sp' }), el('span', { text: clash ? 'Dòng "Người khác vừa sửa" không bị ghi đè, bạn chọn giữ bên nào.' : 'Bấm Tên mới để sửa. Dán được cả một cột từ Excel.' })));
  }
  /** While one types from line to line: the numbers, the buttons and the other lines are as they are now. */
  function around() {
    const d = S.data.get('names'), was = document.querySelector('#main>.page'), box = was && was.querySelector('.tbox');
    if (!d || !d.rows || !box || !box.renew) return;
    const now = names({ names: d }), at = now.querySelector('.tbox');
    if (!at) return;
    for (const e of [...was.children]) if (e !== box) e.remove();
    let before = true;
    for (const e of [...now.children]) { if (e === at) before = false; else if (before) box.before(e); else was.append(e); }
    box.renew(new Map(d.rows.map((r) => [r.id, r])));
  }
  const back = () => send({ do: 'back' });

  document.addEventListener('keydown', (e) => {
    if (S.route === 'dat-ten' && (e.ctrlKey || e.metaKey) && !e.shiftKey && (e.key === 'z' || e.key === 'Z') && !e.target.matches('input[type=text],input[type=search],textarea') && !document.getElementById('dlg').open) { e.preventDefault(); back(); }
  });
  page('dat-ten', { area: 'Dự án', at: 4, name: 'Đặt tên trên server', icon: 'name', count: (s) => s.counts.unnamed, draw: names, around, reads: () => [['names', 'names']] });
})();
