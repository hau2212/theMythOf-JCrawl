// Clickable model of docs/NHAN_DIEN_API_PLAN.md: mark {id} by highlighting, the history of one API, replace. Made-up data, nothing leaves the page.
(() => {
const esc = s => String(s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]);
const act = (a, v = '') => `data-a="${a}" data-v="${esc(v)}"`, bt = (t, a, v, c = '', i = '') => btn(t, c, i).replace('<span', `<span ${act(a, v)}`), mu = t => `<span class="mu">${t}</span>`;
const code = n => n ? (n >= 400 ? `<span style="color:var(--bad)">${n}</span>` : n) : mu('Không có');
// ---------------------------------------------------------------- calls seen in Burp history: [method, path, status, time, who, kind of reply]
let no = 4100; const C = [];
const add = (m, p, st, at, who, k, x = {}) => C.push({ no: no += 7, m, p, st, at, who, k, len: st >= 400 ? 84 : 900 + (p.length * 137 + no) % 2600, ...x });
[['kx72ab', 'sach', 'but-chi'], ['kx72ab', 'sach', 'vo-ghi'], ['kx72ab', 'do-choi', 'xe-go'], ['pq19zt', 'sach', 'tu-dien'], ['pq19zt', 'nha-bep', 'noi-inox'], ['mm40vd', 'nha-bep', 'dao-thai'], ['mm40vd', 'do-choi', 'lego-nho']].forEach(([a, b, c], i) => add('GET', `/api/${a}/shelf/${b}/item/${c}`, i === 4 ? 404 : 200, `13:${10 + i * 4}`, i % 2 ? 'Bình' : 'An', 'item'));
add('GET', '/api/kx72ab/shelf/export', 200, '13:42', 'An', 'csv'); add('GET', '/api/kx72ab/shelf', 200, '13:43', 'An', 'shelves');
['binh', 'an.nguyen', 'chi_le', 'dung'].forEach((u, i) => add('GET', '/api/users/' + u, 200, `13:${45 + i}`, 'Quản lý', 'user'));
add('GET', '/api/users/me', 200, '13:50', 'An', 'user'); add('GET', '/api/users/search', 200, '13:51', 'Quản lý', 'users'); add('GET', '/api/users/roster', 204, '13:52', 'Quản lý', '');
[[1001, 200, 'An', '13:20'], [1002, 200, 'Bình', '13:26'], [1003, 200, 'An', '13:28'], [1003, 403, 'Bình', '13:29'], [1004, 200, 'An', '13:55']].forEach(([i, s, w, t]) => add('DELETE', '/api/orders/' + i, s, t, w, s < 300 ? 'gone' : 'err'));
[[1001, 200, 'An', '13:12'], [1002, 200, 'Bình', '13:15'], [1002, 403, 'An', '13:16'], [1003, 200, 'An', '13:18'], [1004, 200, 'An', '13:54'], [1001, 404, 'An', '13:21']].forEach(([i, s, w, t]) => add('GET', '/api/orders/' + i, s, t, w, s < 300 ? 'order' : 'err'));
add('GET', '/api/orders', 200, '13:11', 'An', 'orders'); add('GET', '/api/orders/count', 200, '13:11', 'An', 'count'); add('POST', '/api/orders/1003/cancel', 200, '13:27', 'An', 'gone'); add('PUT', '/api/orders/1004', 200, '13:54', 'An', 'order');
// what the extension keeps: the DELETE was sent again by "Gửi lại lên server" and its 200 became a 400
const resent = { no: 0, m: 'DELETE', p: '/api/orders/1001', st: 400, at: '14:06', who: 'An', k: 'err', len: 84, re: 1 };
const RULES = [], over = {}, old = {}, acc = {}, pushed = new Set();
const isId = s => /^\d{2,}$/.test(s), segs = p => p.split('/').slice(1);
/** The path with the variables marked so far: automatic numbers, then the answers of the user. */
function tpl(p, rules = RULES) {
  const out = [];
  for (const s of segs(p)) {
    const at = '/' + out.join('/'), r = rules.find(r => r.at === at && r.yes.has(s));
    out.push(r ? r.pre + '{' + r.name + '}' + r.post : isId(s) ? '{id}' : s);
  }
  return '/' + out.join('/');
}
const HIDE = new Set(['/api/users/roster']);    // seen in history only: shown as "gần giống", not yet in the extension
function apis(rules = RULES) {
  const g = new Map();
  C.forEach(c => { if (HIDE.has(c.p)) return; const t = tpl(c.p, rules), k = c.m + ' ' + t; if (!g.has(k)) g.set(k, { k, m: c.m, t, calls: [] }); g.get(k).calls.push(c); });
  return [...g.values()].map((a, i) => ({ ...a, i: i + 1, cur: over[a.k] || (a.k === 'DELETE /api/orders/{id}' ? resent : a.calls.find(c => c.st < 300) || a.calls[0]) }));
}
const BR = t => t.includes('/shelf') ? 'Kho hàng > Kệ' : t.includes('/users') ? 'Quản trị > Người dùng' : 'Tài khoản > Đơn đã mua';
const show = t => esc(t).replace(/\{[^}]+\}/g, x => `<span class="v">${x}</span>`);
const ui = { sel: 'GET /api/kx72ab/shelf/sach/item/but-chi', tab: 'hist', f: 0, ok: 0, pick: null, dlg: null, toast: null, who: 'Bản gốc' };
const undo = [];
const snap = t => undo.push({ t, rules: RULES.map(r => ({ ...r, yes: new Set(r.yes) })), over: { ...over }, acc: { ...acc }, old: JSON.parse(JSON.stringify(old)), pushed: [...pushed], sel: ui.sel });
const ASK = () => [['/api', [0, 2, 4], '/api/kx72ab/shelf/sach/item/but-chi', 'Nằm giữa /api và /shelf, phía sau lặp lại cùng một khuôn'], ['/api/users', [2], '/api/users/binh', 'Trả về cùng một kiểu dữ liệu, trả lời nhắc lại chính tên đó']].filter(([at, , p]) => tpl(p) === p);

// ---------------------------------------------------------------- the dialog: highlight = variable
const same = (a, b) => a && b && a === b;
/** Values standing where the marks stand: the template decides which paths are concerned, the reply decides which are ticked. */
function reach(d) {
  const s = segs(d.p), vars = [...d.v.entries()].sort((a, b) => a[0] - b[0]), home = C.find(c => c.p === d.p), hits = [], off = [], short = [];
  if (!vars.length) return { hits, off };
  C.forEach(c => {
    const q = segs(c.p); let ok = true, fits = q.length === s.length;
    for (let i = 0; i < Math.min(q.length, s.length); i++) {
      const v = d.v.get(i);
      if (v ? !(q[i].startsWith(v.pre) && q[i].endsWith(v.post) && q[i].length > v.pre.length + v.post.length) : q[i] !== s[i] && !(isId(q[i]) && isId(s[i]))) ok = false;
    }
    if (!ok) return;
    const first = vars[0][0]; if (q.length <= first) return;
    const word = /^(me|search|export|count|list|login)$/.test(q[vars[vars.length - 1][0]] || '');
    const e = { c, fits, why: !fits ? 'phía sau khác' : word ? 'giống tên một chức năng' : c.st >= 400 ? 'lần gọi lỗi, không tính' : same(c.k, home.k) ? 'trả về cùng kiểu' : c.k ? 'trả về khác hẳn' : 'chưa có gì chứng minh' };
    if (!fits) { if (q.length < s.length && d.v.has(q.length - 1) && segs(d.p)[q.length - 1] !== q[q.length - 1] && !hits.some(h => segs(h.c.p)[q.length - 1] === q[q.length - 1])) short.push(e); return; }
    (word || (c.st < 400 && c.k !== home.k) ? off : hits).push(e);
  });
  return { hits, off: [...off, ...short.filter(e => { const i = segs(e.c.p).length - 1; return !hits.some(h => segs(h.c.p)[i] === segs(e.c.p)[i]); })] };
}
const chosen = d => { const { hits, off } = reach(d); return [...hits, ...off].filter(e => e.fits).filter(e => d.flip.has(e.c.p) ? !hits.includes(e) : hits.includes(e)); };
/** The rules the dialog would save, from the ticked paths. */
function rulesOf(d) {
  const l = chosen(d), s = segs(d.p), out = [], map = [];
  s.forEach((x, i) => {
    const v = d.v.get(i), at = '/' + map.join('/');
    if (v) { out.push({ at, name: v.name || 'id', pre: v.pre, post: v.post, yes: new Set(l.map(e => segs(e.c.p)[i])), all: d.all }); map.push(v.pre + '{' + (v.name || 'id') + '}' + v.post); }
    else map.push(isId(x) ? '{id}' : x);
  });
  return { rules: out, t: '/' + map.join('/') };
}
const NAMES = { 1: 'session', 3: 'danhmuc', 5: 'sanpham' };
const guess = (p, i) => p.includes('/users/') ? 'user' : NAMES[i] || 'id' + (i || '');
const openMark = (p, v) => { ui.dlg = { k: 'mark', p, v: new Map(v.map(i => [i, { pre: '', post: '', name: guess(p, i) }])), flip: new Set(), all: 0, host: 0 }; };
function markDlg(d) {
  const s = segs(d.p), { hits, off } = reach(d), on = new Set(chosen(d).map(e => e.c.p)), r = rulesOf(d);
  const next = [...RULES, ...r.rules], before = new Set([...on].map(p => tpl(p))).size, meth = new Set(C.filter(c => on.has(c.p)).map(c => c.m)).size, after = new Set(C.filter(c => on.has(c.p)).map(c => c.m + tpl(c.p, next))).size;
  const uniq = l => [...new Map(l.map(e => [e.c.p, e])).values()], g = '36px minmax(0,1fr) 186px';
  const line = e => tr(g, [e.fits ? bx(on.has(e.c.p)) : '', `<span class="p">${segs(e.c.p).map((x, i) => d.v.has(i) ? `<span class="v">${esc(x)}</span>` : esc(x)).join('/').replace(/^/, '/')}</span>`, `<span class="why">${e.why}</span>`]).replace('<div class="tr', `<div ${act('flip', e.c.p)} class="tr`);
  const bad = uniq(off).filter(e => on.has(e.c.p)).length;
  return box(1240, 'Đánh dấu phần thay đổi trong đường dẫn', `<div class="row" style="margin-bottom:8px"><span>Bôi đen phần thay đổi (session, tên, mã, danh mục), hoặc bấm vào một đoạn để chọn cả đoạn. Bấm lại để bỏ.</span></div>
<div class="path" id="path">${s.map((x, i) => { const v = d.v.get(i); return `<span class="sl">/</span><span class="sg" data-i="${i}">${v ? `${esc(v.pre)}<span class="vv">${esc(x.slice(v.pre.length, x.length - v.post.length))}</span>${esc(v.post)}` : esc(x)}</span>`; }).join('')}</div>
<div class="vars">${d.v.size ? '<span class="mu">Tên biến</span>' + [...d.v.entries()].sort((a, b) => a[0] - b[0]).map(([i, v]) => `<span class="one"><span class="p">${esc(s[i])}</span>${ic('right', '#7a22ce', 11)}<input data-n="${i}" aria-label="Tên biến của ${esc(s[i])}" value="${esc(v.name)}"><span ${act('unvar', i)} title="Bỏ biến này" style="padding:4px;display:inline-flex">${ic('x', '#7a22ce', 12)}</span></span>`).join('') : '<span class="mu">Chưa đánh dấu phần nào</span>'}</div>
<div class="row" style="margin-top:9px"><span class="mu" style="width:58px">Mẫu</span><span class="p" style="font-size:13px">${show(r.t)}</span></div>
<div class="mk"><div><div class="hd2">Là cùng một API ${mu(uniq(hits).length + ' đường dẫn')}</div><div class="sc">${uniq(hits).map(line).join('') || `<div class="mu" style="padding:14px">Đánh dấu ít nhất một phần để thấy các đường dẫn sẽ gộp</div>`}</div></div>
<div><div class="hd2">Để riêng, đứng cùng chỗ ${mu(uniq(off).length + ' đường dẫn')}</div><div class="sc">${uniq(off).map(line).join('') || `<div class="mu" style="padding:14px">Không có đường dẫn nào khác ở chỗ này</div>`}</div></div></div>
${bad ? `<div class="sum w">${ic('warn', '#9a5605')}<span>Bạn đang gộp ${bad} đường dẫn mà JCrawl thấy là chức năng khác. Gộp nhầm thì API đó sẽ không còn dòng riêng.</span></div>` : on.size ? `<div class="sum">${ic('ok', '#0f6b31')}<span><b>${before} dòng thành ${after / meth === 1 ? 1 : after} API</b>, áp dụng cho mọi method. ${uniq(off).length ? uniq(off).length + ' đường dẫn cùng chỗ vẫn có dòng riêng.' : ''}</span></div>` : ''}
<div class="row" style="margin-top:12px;gap:16px"><b>Gặp giá trị mới</b><span class="row" ${act('all', 0)}>${rd(!d.all)}Tự gộp khi có bằng chứng, chưa chắc thì hỏi</span><span class="row" ${act('all', 1)}>${rd(d.all)}Luôn gộp</span><span class="sp"></span><select class="inp" style="width:226px"><option>Chỉ api.example.test</option><option>Mọi host của dự án</option></select></div>`,
    `<span class="mu">Đổi lại được bất cứ lúc nào, không mất lượt gọi nào</span><span class="sp"></span>${bt('Hủy', 'close')}${on.size > 1 ? bt(`Gộp thành ${after / meth === 1 ? 1 : after} API`, 'save', '', 'blue', 'ok') : btn('Gộp', 'blue off')}`);
}
const box = (w, t, b, f) => `<div class="ov"><div class="dlg" style="width:${w}px"><div class="dt">${t}<span class="sp"></span><span ${act('close')}>${ic('x', '#565f6e')}</span></div><div class="db">${b}</div><div class="df">${f}</div></div></div>`;
const marks = () => [...new Map(RULES.map(r => [r.g, r])).values()];
function marksDlg() {
  const g = 'minmax(0,1fr) 130px 240px 130px', l = marks();
  return box(980, 'Các mẫu đã đánh dấu', `<div class="sc" style="height:260px">${tr(g, ['Mẫu', 'Đang gộp', 'Áp dụng cho', ''], { h: 1 })}${l.map(r => { const n = new Set(C.filter(c => tpl(c.p) === r.t).map(c => c.p)).size; return tr(g, [`<span class="p">${show(r.t)}</span>`, n + ' đường dẫn', 'api.example.test, mọi method', `<span class="row">${bt('Tách lại', 'unmark', r.g, 'red', 'undo').replace('class="btn', 'style="height:26px" class="btn')}</span>`], { st: 'min-height:38px' }); }).join('') || '<div class="mu" style="padding:16px">Chưa đánh dấu mẫu nào. Chọn một API rồi bấm "Đánh dấu {id}".</div>'}</div><p class="mu" style="margin:10px 0 0">Tách lại thì mỗi đường dẫn có dòng riêng như trước, vì mọi lượt gọi đều được giữ.</p>`,
    `<span class="sp"></span>${bt('Đóng', 'close')}`);
}
function pushDlg(d) {
  const c = d.c;
  return box(560, 'Đẩy bản này lên server, round 3', `<div class="kv" style="grid-template-columns:120px 1fr;gap:8px 10px"><span class="mu">API</span><span>${M(c.m)} <span class="p">${show(tpl(c.p))}</span></span><span class="mu">Đẩy đúng bản</span><span class="p">${esc(c.p)}</span><span class="mu">Mã, giờ, người</span><span>${code(c.st)}, ${c.at}, ${c.who}</span></div><p style="margin:12px 0 0">Đẩy request và response đã lưu. <b>Không gửi lại tới site</b>, nên bản ${c.st} vẫn là ${c.st}.</p>`,
    `<span class="mu">Tạo 1 dòng mới trên server</span><span class="sp"></span>${bt('Hủy', 'close')}${bt('Đẩy bản ' + c.st, 'pushok', '', 'send', 'up')}`);
}
// ---------------------------------------------------------------- history of one API
function level(a, c) {
  const t = tpl(c.p);
  if (c.m === a.m && t === a.t) return 0;
  if (t === a.t) return 1;
  const x = segs(a.t), y = segs(t); let d = Math.abs(x.length - y.length); for (let i = 0; i < Math.min(x.length, y.length); i++) d += x[i] !== y[i];
  return x[0] === y[0] && d <= (x.length > 4 ? 2 : 1) ? 2 : 3;
}
const LV = [['Đúng API này', 'ok'], ['Khác method', 'info'], ['Gần giống', 'warn']];
const hist = a => { const l = C.map(c => ({ c, l: level(a, c) })).filter(x => x.l < 3); return l.sort((x, y) => y.c.at.localeCompare(x.c.at)); };
const seen = (a, l) => l.filter(x => ui.f === x.l && (!ui.ok || x.c.st < 300 && x.c.st));
const bodyOf = c => ({ item: { ma: segs(c.p)[5], ten: 'Sản phẩm mẫu', gia: 25000 }, user: { username: segs(c.p)[2] === 'me' ? 'an.nguyen' : segs(c.p)[2], vaiTro: 'Nhân viên' }, order: { id: +segs(c.p)[2], trangThai: 'Mới', tong: 180000 }, gone: { ketQua: 'Đã xóa đơn', id: +segs(c.p)[2] }, err: { loi: c.st === 403 ? 'Không có quyền' : 'Đơn không còn tồn tại' } })[c.k] || (c.k ? { du_lieu: c.k } : null);
function msg(c, other) {
  const line = (t, o) => `<span class="${other && t !== o ? 'd' : ''}">${esc(t)}</span>`, b = JSON.stringify(bodyOf(c), null, 1), ob = other && JSON.stringify(bodyOf(other), null, 1);
  return `<pre>${line(c.m + ' ' + c.p, other && other.m + ' ' + other.p)}\nHost: api.example.test\nCookie: ${line('(đang ẩn, ' + c.who + ')', other && '(đang ẩn, ' + other.who + ')')}\n\n${line('HTTP/1.1 ' + c.st, other && 'HTTP/1.1 ' + other.st)}\n${b ? b.split('\n').map((x, i) => line(x, ob ? ob.split('\n')[i] : null)).join('\n') : '(không có nội dung)'}</pre>`;
}
function low(a) {
  const l = hist(a), n = [0, 1, 2].map(k => l.filter(x => x.l === k).length), rows = seen(a, l), inUse = a.cur, olds = old[a.k] || [];
  const p = rows.find(x => x.c.no === ui.pick) || rows.find(x => x.c !== inUse && x.c.st < 300) || rows[0], pc = p && p.c;
  const g = '58px minmax(0,1fr) 50px 72px 94px 118px', good = l.find(x => !x.l && x.c.st < 300);
  const tabs = [['req', 'Request, response'], ['acc', 'Theo tài khoản'], ['hist', `Trong Burp history ${n[0]}`], ['old', `Bản cũ ${olds.length}`]];
  const top = `<div class="lowh">${M(a.m)}<span class="p el" style="font-size:13px">${show(a.t)}</span><div class="grp"><div class="seg">${tabs.map(([k, t]) => `<span class="${ui.tab === k ? 'on' : ''}" ${act('tab', k)}>${t}</span>`).join('')}</div></div><span class="sp"></span>${bt('Đánh dấu {id}', 'mark', a.calls[0].p, '', 'edit')}</div>`;
  if (ui.tab === 'old') return top + `<div class="lst2" style="flex:1">${olds.length ? tr('62px minmax(0,1fr) 50px 94px 230px 130px', ['Giờ', 'Đường dẫn', 'Mã', 'Tài khoản', 'Vì sao thay', ''], { h: 1 }) + olds.map((o, i) => tr('62px minmax(0,1fr) 50px 94px 230px 130px', [o.c.at, `<span class="p">${esc(o.c.p)}</span>`, code(o.c.st), o.c.who, o.why, bt('Dùng lại', 'back', i, '', 'undo').replace('class="btn', 'style="height:26px" class="btn')], { st: 'min-height:36px' })).join('') : `<div class="empty"><b>Chưa có bản cũ nào</b><span class="mu">Khi bạn thay bản khác, bản đang dùng được giữ ở đây</span></div>`}</div>`;
  if (ui.tab === 'acc') return top + `<div class="lst2" style="flex:1">${tr('150px 70px 90px minmax(0,1fr) 220px', ['Tài khoản', 'Mã', 'Giờ', 'Đường dẫn thật', 'Lấy từ'], { h: 1 })}${['An', 'Bình', 'Quản lý'].map(w => { const m = acc[a.k + w], c = m || (inUse.who === w ? inUse : null); return tr('150px 70px 90px minmax(0,1fr) 220px', [w, c ? code(c.st) : '', c ? c.at : '', c ? `<span class="p">${esc(c.p)}</span>` : mu('Chưa có kết quả'), m ? chip('Chọn từ Burp history', 'info') : c ? chip('Bản gốc') : ''], { st: 'min-height:34px' }); }).join('')}</div>`;
  if (ui.tab !== 'hist') return top + `<div class="empty"><span class="mu">Phần này giữ như hiện nay</span></div>`;
  // a request sent by the extension is not in Proxy history: shown on top when it is the one in use, never counted
  const own = !l.some(x => x.c.no === inUse.no) && ui.f === 0 ? tr(g, [inUse.at, `<span class="p">${esc(inUse.p)}</span>`, code(inUse.st), inUse.len, inUse.who, chip('Do gửi lại', 'warn')], { st: 'min-height:31px;background:#fdf9f1' }) : '';
  const list = own + rows.map(x => tr(g, [x.c.at, `<span class="p">${segs(x.c.p).map((s, i) => /\{/.test(segs(a.t)[i] || '') && !x.l ? `<span class="v">${esc(s)}</span>` : esc(s)).join('/').replace(/^/, '/')}</span>`, code(x.c.st), x.c.len.toLocaleString('vi'), x.c.who, x.c === inUse || x.c.no && x.c.no === inUse.no ? chip('Đang dùng', 'info') : pushed.has(x.c.no) ? chip('Đã đẩy', 'ok') : x.l ? `<span class="mu">${x.c.m}</span>` : ''], { sel: pc === x.c, st: 'min-height:31px' }).replace('<div class="tr', `<div ${act('pick', x.c.no)} class="tr`)).join('');
  const isCur = pc && pc.no === inUse.no;
  return top + `<div class="lowb"><div class="hl"><div class="hf">${LV.map((x, i) => fch(x[0], n[i], ['#16a34a', '#2563eb', '#d08a1c'][i], ui.f === i).replace('<span', `<span ${act('f', i)}`)).join('')}<span class="row" style="margin-left:6px" ${act('ok')}>${bx(ui.ok)}Chỉ 2xx</span><span class="sp"></span><span class="mu">Đọc lúc 14:08</span></div>
<div class="lst2" style="flex:1">${tr(g, ['Giờ', 'Đường dẫn thật', 'Mã', 'Độ dài', 'Tài khoản', ''], { h: 1 })}${list || `<div class="mu" style="padding:16px">Không có lần gọi nào ở nhóm này</div>`}</div></div>
<div class="cmp">${pc ? `<div class="cols"><div><b>Đang dùng</b> ${mu(inUse.at + ', ' + inUse.who)}${msg(inUse)}</div><div><b>Bản chọn</b> ${mu(pc.at + ', ' + pc.who)}${isCur ? `<div class="mu" style="margin-top:9px">Đây là bản đang dùng.${good && inUse.st >= 400 ? ' Chọn một bản 200 ở bảng bên trái để thay.' : ''}</div>` : msg(pc, inUse)}</div></div>
<div class="ft">${isCur ? (inUse.st < 300 ? bt('Đẩy bản này', 'push', pc.no, '', 'up') : '') : p.l === 0 ? bt('Dùng bản này', 'use', pc.no, 'blue', 'swap') + (pc.st < 300 ? bt('Đẩy bản này', 'push', pc.no, '', 'up') : '') : p.l === 1 ? bt('Chọn API ' + pc.m, 'goto', pc.no, 'blue', 'right') : bt('Đánh dấu là cùng API', 'mark', pc.p, 'blue', 'edit')}${bt('Repeater', 'rep', pc.no)}<span class="sp"></span>${isCur || p.l ? '' : `<span class="mu nw">Thay cho</span><select class="inp" style="width:104px" data-c="who">${['Bản gốc', 'An', 'Bình', 'Quản lý'].map(w => `<option ${ui.who === w ? 'selected' : ''}>${w}</option>`).join('')}</select>`}</div>` : `<div class="empty"><span class="mu">Chọn một lần gọi để so với bản đang dùng</span></div>`}</div></div>`;
}
function draw() {
  const L = apis(), a = L.find(x => x.k === ui.sel) || L[0], sc = document.querySelector('.two .lst2'), keep = sc ? sc.scrollTop : 0, asks = ASK(), g = '54px 84px minmax(0,1fr) 92px 70px 216px 170px'; ui.sel = a.k;
  const t = tr(g, ['STT', 'Method', 'Đường dẫn', 'Số lần', 'Mã', 'Nhánh', 'Ghi chú'], { h: 1 }) + L.map(x => { const n = C.filter(c => c.m === x.m && tpl(c.p) === x.t).length, v = x.calls.filter((c, i, l) => l.findIndex(d => d.p === c.p) === i).length;
    return tr(g, [x.i, M(x.m), `<span class="p">${show(x.t)}</span>`, n + ' lần', code(x.cur.st), BR(x.t), x.cur.re ? chip('Còn bản 200', 'warn') : pushed.has(x.cur.no) ? chip('Đã đẩy bản ' + x.cur.st, 'ok') : v > 1 ? mu(v + ' giá trị') : ''], { sel: x.k === a.k, st: 'min-height:31px' }).replace('<div class="tr', `<div ${act('row', x.k)} class="tr`); }).join('');
  const body = `<div class="pagebar"><b>Thu thập</b>${seg(['Cây', 'Bảng API', 'Nhật ký'], 1)}<span class="sp"></span><span class="mu">${C.length} lần gọi trong history</span>${bt('Các mẫu đã đánh dấu ' + marks().length, 'marks', '', '', 'list')}</div>
${asks.length ? `<div class="ask"><b style="color:#6b1fb8">${asks.length} chỗ có thể là phần thay đổi</b><span class="mu el">${asks[0][3]}: <span class="p">${esc(asks[0][2])}</span></span><span class="sp"></span>${bt('Xem và quyết định', 'ask', '', '', 'right')}</div>` : ''}
<div class="two"><div class="lst2">${t}</div><div class="low">${low(a)}</div></div>`;
  const html = win(820, 0, body, `<span>${L.length} API</span><span class="sp"></span><span>Trang này không gửi gì tới site đang test</span>`).replace('24 API', L.length + ' API');
  $('app').innerHTML = html; const w = document.querySelector('.win');
  if (ui.dlg) w.insertAdjacentHTML('beforeend', ({ mark: markDlg, push: pushDlg, marks: marksDlg })[ui.dlg.k](ui.dlg));
  if (ui.toast) w.insertAdjacentHTML('beforeend', `<div class="toast"><span>${ui.toast}</span>${undo.length ? `<span ${act('undo')}>Hoàn tác</span>` : ''}</div>`);
  const s2 = document.querySelector('.two .lst2'), sel = s2.querySelector('.sel'); s2.scrollTop = keep;
  if (sel && (sel.offsetTop < s2.scrollTop + 30 || sel.offsetTop + 31 > s2.scrollTop + s2.clientHeight)) s2.scrollTop = Math.max(0, sel.offsetTop - 60);
}
/** The highlighted text of one segment: whole segment, or the part between fixed letters. */
function highlight() {
  const s = getSelection(), d = ui.dlg; if (!d || d.k !== 'mark' || !s.rangeCount || s.isCollapsed) return false;
  const r = s.getRangeAt(0); let done = false;
  document.querySelectorAll('#path .sg').forEach(e => {
    if (!r.intersectsNode(e)) return;
    const text = e.textContent, one = document.createRange(); one.selectNodeContents(e);
    if (r.compareBoundaryPoints(Range.START_TO_START, one) > 0) one.setStart(r.startContainer, r.startOffset);
    if (r.compareBoundaryPoints(Range.END_TO_END, one) < 0) one.setEnd(r.endContainer, r.endOffset);
    const part = one.toString(); if (!part) return;
    const lead = document.createRange(); lead.selectNodeContents(e); lead.setEnd(one.startContainer, one.startOffset);
    const at = lead.toString().length, i = +e.dataset.i;
    d.v.set(i, { pre: text.slice(0, at), post: text.slice(at + part.length), name: d.v.get(i) ? d.v.get(i).name : guess(d.p, i) }); d.flip.clear(); done = true;
  });
  s.removeAllRanges(); return done;
}
const go = {
  row: v => { ui.sel = v; ui.pick = null; ui.f = 0; }, tab: v => { ui.tab = v; }, f: v => { ui.f = +v; ui.pick = null; }, ok: () => { ui.ok = !ui.ok; ui.pick = null; }, pick: v => { ui.pick = +v; }, marks: () => { ui.dlg = { k: 'marks' }; },
  unmark: g => { const t = RULES.find(r => r.g === g).t; snap(); RULES.splice(0, RULES.length, ...RULES.filter(r => r.g !== g)); ui.pick = null; ui.toast = 'Đã tách lại ' + esc(t); },
  mark: p => { const a = apis().find(x => x.k === ui.sel), s = segs(p), t = segs(a.t), near = s.length === t.length && tpl(p) !== a.t; openMark(p, near ? s.map((x, i) => x !== t[i] && !t[i].includes('{') ? i : -1).filter(i => i >= 0) : []); },
  ask: () => { const [, , p] = ASK()[0]; openMark(p, p.includes('/users/') ? [2] : [1, 3, 5]); },
  unvar: i => { ui.dlg.v.delete(+i); ui.dlg.flip.clear(); }, flip: p => { if (![...reach(ui.dlg).hits, ...reach(ui.dlg).off].some(e => e.fits && e.c.p === p)) return; const f = ui.dlg.flip; f.has(p) ? f.delete(p) : f.add(p); }, all: v => { ui.dlg.all = +v; }, close: () => { ui.dlg = null; },
  save: () => { const d = ui.dlg, r = rulesOf(d), n = new Set(chosen(d).map(e => e.c.p)).size, m = (C.find(c => c.p === d.p) || {}).m; snap(); const g = (undo.length + 1) + r.t; RULES.push(...r.rules.map(x => ({ ...x, g, t: r.t, p: d.p }))); ui.dlg = null; ui.sel = m + ' ' + r.t; ui.pick = null; ui.f = 0; ui.toast = `Đã gộp ${n} đường dẫn vào ${esc(r.t)}`; },
  use: v => { const c = C.find(x => x.no === +v), a = apis().find(x => x.k === ui.sel); snap(); if (ui.who !== 'Bản gốc') { acc[a.k + ui.who] = c; ui.toast = `Đã đặt bản ${c.st} lúc ${c.at} làm kết quả của ${ui.who}`; return; } (old[a.k] = old[a.k] || []).unshift({ c: a.cur, why: 'Thay bằng bản ' + c.st + ' lúc ' + c.at }); over[a.k] = c; ui.pick = c.no; ui.toast = `Đã dùng bản ${c.st} lúc ${c.at}, bản ${a.cur.st} vẫn giữ ở "Bản cũ"`; },
  back: i => { const o = old[ui.sel][+i], a = apis().find(x => x.k === ui.sel); snap(); old[ui.sel].splice(+i, 1, { c: a.cur, why: 'Trả lại bản ' + o.c.st + ' lúc ' + o.c.at }); over[ui.sel] = o.c; ui.toast = `Đã trả lại bản ${o.c.st} lúc ${o.c.at}`; },
  push: v => { ui.dlg = { k: 'push', c: C.find(x => x.no === +v) }; }, pushok: () => { const c = ui.dlg.c; pushed.add(c.no); ui.dlg = null; undo.length = 0; ui.toast = `Đã đẩy bản ${c.st} lúc ${c.at}. Site không nhận thêm request nào.`; },
  goto: v => { const c = C.find(x => x.no === +v); ui.sel = c.m + ' ' + tpl(c.p); ui.f = 0; ui.pick = c.no; }, rep: () => { ui.toast = 'Đã mở trong Repeater, chưa gửi gì'; },
  undo: () => { const u = undo.pop(); RULES.splice(0, RULES.length, ...u.rules); [over, old, acc].forEach(o => Object.keys(o).forEach(k => delete o[k])); Object.assign(over, u.over); Object.assign(acc, u.acc); Object.assign(old, u.old); pushed.clear(); u.pushed.forEach(x => pushed.add(x)); ui.sel = u.sel; ui.pick = null; ui.toast = null; },
};
document.addEventListener('mouseup', () => { if (highlight()) { draw(); window.justMarked = 1; setTimeout(() => { window.justMarked = 0; }, 0); } });
document.addEventListener('click', e => {
  if (window.justMarked) return;
  const s = e.target.closest('#path .sg');
  if (s) { const i = +s.dataset.i, d = ui.dlg; d.v.has(i) ? d.v.delete(i) : d.v.set(i, { pre: '', post: '', name: guess(d.p, i) }); d.flip.clear(); return draw(); }
  const t = e.target.closest('[data-a]'); if (!t) return; if (t.dataset.a !== 'undo') ui.toast = null; go[t.dataset.a](t.dataset.v); draw();
});
document.addEventListener('change', e => { if (e.target.dataset.n) { ui.dlg.v.get(+e.target.dataset.n).name = e.target.value.replace(/[^\w]/g, '') || 'id'; draw(); } if (e.target.dataset.c === 'who') ui.who = e.target.value; });
document.addEventListener('keydown', e => { if (e.key === 'Escape' && ui.dlg) { ui.dlg = null; draw(); } });
window.MA = { marks, acc, C, RULES, apis, tpl, ui, draw, old, over, pushed, undo, chosen, reach };
draw();
})();
