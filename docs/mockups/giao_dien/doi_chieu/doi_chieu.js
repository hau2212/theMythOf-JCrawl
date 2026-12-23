// Clickable model of the "Đối chiếu" page (docs/DOI_CHIEU_PLAN.md). Made-up data, nothing leaves the page.
(() => {
const esc = s => String(s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]);
const A = 'api.example.test', W = 'shop.example.test', D = 'admin.example.test';
let id = 0;
const row = (m, host, p, h, e, s, x = {}) => ({ id: ++id, m, host, p, h, e, s, ...x });
const H = (n, st, at, who, more) => ({ n, copies: [[at, st, who], ...(more || [])] });
const E = (b, st = 200) => ({ b, st }), S = (name, who, st = 200) => ({ name, who, st });
const B = { cart: 'Cửa hàng > Giỏ hàng', pay: 'Cửa hàng > Thanh toán', order: 'Tài khoản > Đơn đã mua', user: 'Tài khoản > Hồ sơ', prod: 'Cửa hàng > Sản phẩm', admin: 'Quản trị > Người dùng', rep: 'Quản trị > Báo cáo', noti: 'Tài khoản > Thông báo' };
const R = [
  row('POST', A, '/api/v1/cart/merge', H(2, 200, '14:01', 'An', [['13:22', 409, 'An']]), null, null, { sug: B.cart, near: 'POST /api/v1/cart/items' }),
  row('GET', A, '/api/v1/cart/shipping-fee', H(12, 200, '14:01', 'An', [['13:58', 200, 'Bình'], ['13:40', 422, 'An']]), null, null, { sug: B.cart, near: 'GET /api/v1/cart' }),
  row('POST', A, '/api/v1/coupons/check', H(3, 200, '13:58', 'An', [['13:57', 400, 'An'], ['13:57', 400, 'An']]), null, null, { sug: B.pay, near: 'POST /api/v1/coupons/apply' }),
  row('GET', A, '/api/v1/orders/{id}/invoice', H(4, 200, '13:44', 'Bình', [['13:43', 403, 'An']]), null, null, { sug: B.order, near: 'GET /api/v1/orders/{id}' }),
  row('PUT', A, '/api/v1/orders/{id}', H(1, 200, '13:41', 'Bình'), null, null, { sug: B.order, near: 'GET /api/v1/orders/{id}', diff: 'Cùng đường dẫn, khác method' }),
  row('DELETE', A, '/api/v1/users/me/avatar', H(1, 204, '13:20', 'An'), null, null, { sug: B.user, near: 'PUT /api/v1/users/me' }),
  row('GET', A, '/api/v2/orders', H(7, 200, '13:19', 'An', [['13:02', 200, 'Bình']]), null, null, { sug: B.order, near: 'GET /api/v1/orders', diff: 'Khác phiên bản v1, v2' }),
  row('POST', D, '/admin/api/users/{id}/lock', H(2, 200, '11:36', 'Quản lý', [['11:35', 403, 'Nhân viên']]), null, null, { sug: B.admin, near: 'GET /admin/api/users' }),
  row('GET', D, '/admin/api/export/users.csv', H(1, 200, '11:30', 'Quản lý'), null, null, { sug: B.rep, near: 'GET /admin/api/reports' }),
  row('GET', W, '/internal/health', H(31, 200, '14:02', 'Không rõ'), null, null, {}),
  row('POST', A, '/api/v1/coupons/apply', H(5, 200, '13:59', 'An'), E(B.pay), null),
  row('GET', A, '/api/v1/notifications', H(40, 200, '14:02', 'An'), E(B.noti), null),
  row('POST', A, '/api/v1/orders/{id}/refund', H(1, 403, '13:30', 'An'), E(B.order, 403), null),
  row('DELETE', A, '/api/v1/cart/items/{id}', null, E(B.cart, 200), null, { old: 'Bắt ngày 21/12, history hiện tại không còn' }),
  row('PATCH', D, '/admin/api/users/{id}/role', null, { b: B.admin, st: 0 }, null, { held: 1 }),
  row('GET', A, '/api/v1/wishlist', H(6, 200, '13:12', 'An'), null, S('Yêu thích: xem danh sách', 'Bình'), { sug: B.prod, near: 'GET /api/v1/products' }),
  row('POST', A, '/api/v1/wishlist/{id}', H(2, 201, '13:12', 'An'), null, S('Yêu thích: thêm món', 'Bình', 201), { sug: B.prod, near: 'GET /api/v1/products' }),
  row('GET', D, '/admin/api/audit-log', H(3, 200, '11:28', 'Quản lý'), null, S('', '', 200), { sug: B.rep, near: 'GET /admin/api/reports' }),
  row('POST', A, '/api/v1/payments/refund', null, null, S('Thanh toán: hoàn tiền', 'Bình')),
  row('GET', D, '/admin/api/settings/email', null, null, S('', 'Bình')),
  row('GET', A, '/api/v1/products/{slug}', H(9, 200, '13:55', 'An'), E(B.prod), S('Sản phẩm: chi tiết', 'An'), { sus: 'id', vals: [['ao-thun-den', 1, 1, 0], ['quan-jean-xanh', 1, 0, 1], ['giay-da-nau', 1, 0, 0], ['mu-len-xam', 1, 0, 1], ['tui-vai', 1, 0, 0]] }),
  row('POST', A, '/graphql', H(26, 200, '14:00', 'An'), E(B.cart), S('graphql', 'An'), { sus: 'op', vals: [['GetCart', 1, 1, 1], ['AddToCart', 1, 0, 1], ['UpdateProfile', 1, 0, 0]] }),
];
const words = ['products', 'orders', 'reviews', 'addresses', 'payments', 'banners', 'categories', 'stores', 'vouchers', 'points', 'messages', 'returns', 'invoices', 'brands'];
const bs = [B.prod, B.order, B.prod, B.user, B.pay, B.prod, B.prod, B.prod, B.pay, B.user, B.noti, B.order, B.order, B.prod];
const HO = { reviews: 'm.example.test', payments: 'pay.example.test', invoices: 'files.example.test', categories: 'search.example.test', messages: 'chat.example.test', banners: 'stg-api.example.test', points: 'report.example.test' };
for (let i = 0, n = 0; n < 83; i++) {
  const w = words[i % 14], k = Math.floor(i / 14), [m, t] = [['GET', ''], ['GET', '/{id}'], ['POST', ''], ['PUT', '/{id}'], ['DELETE', '/{id}'], ['GET', '/search']][k];
  if (w === 'products' && k === 1) { R.push(row('GET', A, '/api/v1/cart', H(18, 200, '14:01', 'An'), E(B.cart), S('Giỏ hàng: xem', 'An'))); n++; continue; }
  if (w === 'orders' && k === 3) continue;
  R.push(row(m, HO[w] || A, '/api/v1/' + w + t, i % 5 ? H(1 + i % 9, 200, '13:' + (10 + i % 49), i % 2 ? 'An' : 'Bình') : null, E(bs[i % 14]), S(i % 3 ? bs[i % 14].split(' > ')[1] : '', i % 2 ? 'An' : 'Bình'))); n++;
}
[['GET', W, '/api/time'], ['POST', W, '/api/collect'], ['GET', W, '/sockjs/info'], ['GET', A, '/api/v1/ping'], ['POST', A, '/api/v1/telemetry'], ['GET', A, '/api/v1/feature-flags'], ['GET', W, '/api/i18n/vi'], ['GET', W, '/api/i18n/en'], ['POST', D, '/admin/api/ping'], ['GET', D, '/admin/api/menu'], ['GET', A, '/api/v1/config'], ['GET', W, '/manifest.json']].forEach(x => R.push(row(...x, H(20, 200, '14:02', 'An'), null, null, { off: 'Không phải API cần test' })));
// rows on hosts that are not picked at the start
[['POST', 'track.ads-demo.test', '/v2/event'], ['GET', 'maps.partner-demo.test', '/tiles/{id}'], ['POST', 'sso.example.test', '/oauth/token'], ['GET', 'sso.example.test', '/oauth/userinfo'], ['POST', 'sso.example.test', '/oauth/revoke']].forEach(x => R.push(row(...x, H(4, 200, '10:15', 'An'), null, null)));
const HOSTS = [[W, 1, 412], [A, 1, 1804], [D, 1, 366], ['m.example.test', 1, 120], ['pay.example.test', 1, 64], ['files.example.test', 1, 233], ['search.example.test', 0, 95], ['chat.example.test', 0, 58], ['stg-api.example.test', 0, 31], ['report.example.test', 0, 12], ['sso.example.test', 0, 44], ['maps.partner-demo.test', 0, 390], ['track.ads-demo.test', 0, 2210]].map(([h, s, n]) => ({ h, s, n }));
for (let i = 1; HOSTS.length < 100; i++) HOSTS.push({ h: ['cdn', 'img', 'fonts', 'stat', 'ads'][i % 5] + i + '.' + ['ads-demo', 'cdn-demo', 'social-demo'][i % 3] + '.test', s: 0, n: 3 + (i * 37) % 180 });
const picked = new Set(HOSTS.slice(0, 10).map(x => x.h));

const G3 = [['hist', 'Có trong history', 'chưa có trong extension', '#2563eb'], ['up', 'Có trong extension', 'chưa lên server', '#c2410c'], ['srv', 'Có trên server', 'chưa có trong extension', '#0d9488'], ['nghi', 'Chưa chắc', 'là một hay nhiều API', '#9333ea']];
const G4 = [['ok', 'Khớp', '#16a34a'], ['sau', 'Để sau', '#64748b'], ['bo', 'Bỏ qua', '#94a3b8']];
const kind = r => r.off ? 'bo' : r.sus ? 'nghi' : r.later ? 'sau' : !r.e ? (r.s ? 'srv' : r.h ? 'hist' : 'none') : r.s ? 'ok' : 'up';
const live = r => picked.has(r.host) && kind(r) !== 'none';
const ui = { g: 'hist', sel: 1, chk: new Set(), q: '', dlg: null, toast: null, copy: {}, br: {}, push: null };
const undo = [];
const snap = t => undo.push({ t, rows: R.map(r => ({ ...r })), picked: [...picked] });
const count = k => R.filter(r => live(r) && kind(r) === k).length;
const inG = () => R.filter(r => live(r) && kind(r) === ui.g && (!ui.q || (r.m + ' ' + r.host + r.p + ' ' + (r.e ? r.e.b : '') + (r.s ? r.s.name : '')).toLowerCase().includes(ui.q.toLowerCase())));
const cur = () => R.find(r => r.id === ui.sel);
const act = (a, v = '') => `data-a="${a}" data-v="${esc(v)}"`;
const bt = (t, a, v, c = '', i = '') => btn(t, c, i).replace('<span', `<span ${act(a, v)}`);
const miss = t => `<span class="no">${t}</span>`, mu = t => `<span class="mu">${t}</span>`;
const code = n => n ? (n >= 400 ? `<span style="color:var(--bad)">${n}</span>` : n) : '';
const best = r => { const i = ui.copy[r.id]; if (i != null) return i; const g = r.h.copies.findIndex(c => c[1] < 300); return g < 0 ? 0 : g; };
const cH = r => r.h ? `${r.h.n} lần, ${code(r.h.copies[best(r)][1])}` : mu('Không thấy');
const cE = r => r.e ? r.e.b.split(' > ')[1] + (r.held ? mu(', bị chặn') : '') : miss('Chưa có');
const cS = r => r.s ? (r.s.name || mu('Có, chưa đặt tên')) : miss('Chưa có');
const G = '34px 78px minmax(0,1fr) 122px 160px 186px';
const last = r => r.h ? `${r.h.copies[best(r)][0]}, ${r.h.copies[best(r)][2]}` : '';
const to = r => ui.br[r.id] || r.sug ? (ui.br[r.id] || r.sug).split(' > ').pop() : miss('Chưa có gợi ý');
const COL = {
  hist: [['Burp history', cH], ['Lần cuối', last], ['Đưa vào nhánh', to]],
  up: [['Burp history', cH], ['Nhánh', r => r.e.b.split(' > ')[1]], ['Bản sẽ đẩy', r => r.sent ? chip('Đã đẩy, chờ server', 'info') : r.held ? miss('Chưa có response') : `${code(r.e.st)}, ${r.old ? '21/12' : last(r)}`]],
  srv: [['Burp history', r => r.h ? cH(r) : miss('Không thấy')], ['Đưa vào nhánh', to], ['Tên trên server', cS]],
};
const cols = () => COL[ui.g] || [['Burp history', cH], ['Extension', cE], ['Server', cS]];

const pickable = () => ui.g !== 'nghi' && ui.g !== 'ok';
function table() {
  const l = inG();
  if (!l.length) return `<div class="empty"><div>${ic('ok', '#16a34a', 28)}</div><b>${ui.q ? 'Không có API nào khớp chữ đang tìm' : 'Nhóm này không còn API nào'}</b><span class="mu">${ui.q ? 'Xóa ô tìm để thấy lại cả nhóm' : 'Bấm "Đọc phần mới" sau khi bạn duyệt web thêm'}</span></div>`;
  const by = {}; l.forEach(r => (by[r.host] = by[r.host] || []).push(r));
  const all = l.every(r => ui.chk.has(r.id)), some = l.some(r => ui.chk.has(r.id));
  return tr(G, [pickable() ? `<span ${act('all')}>${bx(all ? 1 : some ? 2 : 0)}</span>` : '', 'Method', 'Đường dẫn', ...cols().map(c => c[0])], { h: 1 }) + Object.entries(by).map(([h, rs]) => {
    const a = rs.every(r => ui.chk.has(r.id)), s = rs.some(r => ui.chk.has(r.id));
    return `<div class="hr">${pickable() ? `<span ${act('host', h)}>${bx(a ? 1 : s ? 2 : 0)}</span>` : ''}<b>${h}</b><span class="mu">${rs.length} API</span></div>` + rs.map(r => tr(G, [pickable() ? `<span ${act('chk', r.id)}>${bx(ui.chk.has(r.id))}</span>` : '', M(r.m), `<span class="p">${esc(r.p)}</span>${r.diff ? ` ${chip(r.diff, 'warn')}` : ''}`, ...cols().map(c => c[1](r))], { sel: r.id === ui.sel }).replace('<div class="tr', `<div ${act('row', r.id)} class="tr`)).join('');
  }).join('');
}
const sideBtns = { hist: r => bt('Thêm vào extension', 'add', r.id, 'blue', 'plus'), up: r => r.held ? btn('Chưa đẩy được', 'off') : bt('Đẩy lên server', 'push', r.id, 'send', 'up'), srv: r => r.h ? bt('Lấy từ history', 'add', r.id, 'blue', 'plus') : bt('Tạo dòng chưa gọi', 'stub', r.id, 'blue', 'plus') };
function side() {
  const r = cur(); if (!r || kind(r) !== ui.g) return `<div class="empty" style="padding:20px"><span class="mu">Chọn một dòng để xem bằng chứng ở ba nơi</span></div>`;
  const k = kind(r), t = `<div class="hd"><div class="row">${M(r.m)}<span class="p el">${esc(r.p)}</span></div><div class="mu" style="margin-top:4px">${r.host}</div></div>`;
  if (k === 'nghi') {
    const id_ = r.sus === 'id';
    return t + `<div class="sec"><b>${id_ ? 'Vì sao nghi là một API' : 'Vì sao nghi là nhiều API'}</b>${id_ ? 'Chỉ khác một đoạn chữ ở cuối, cùng method, cùng host, trả về cùng dạng.' : 'Cùng đường dẫn nhưng mỗi lần gọi làm một việc khác, đọc từ operationName trong body.'}</div>
<div class="sec"><b>${id_ ? r.vals.length + ' giá trị đã thấy' : r.vals.length + ' việc đã thấy'}</b>${r.vals.map(v => `<div class="row" style="height:25px"><span class="p" style="flex:1">${v[0]}</span>${['history', 'extension', 'server'].map((n, i) => v[i + 1] ? chip(n, 'ok') : '').join('')}</div>`).join('')}</div>
<div class="sec" style="border:0"><div class="row acts">${id_ ? bt('Gộp thành một API', 'one', r.id, 'blue', 'ok') + bt('Là ' + r.vals.length + ' API khác nhau', 'many', r.id) : bt('Tách thành ' + r.vals.length + ' API', 'many', r.id, 'blue', 'ok') + bt('Vẫn là một API', 'one', r.id)}</div><div class="mu" style="margin-top:9px">Nhớ cho cả lần đối chiếu sau. Đổi lại được trong Cài đặt.</div></div>`;
  }
  const hist = r.h ? `<div class="sec"><b>Bản trong history (${r.h.n} lần gọi)</b>${r.h.copies.map((c, i) => `<div class="cp" ${act('copy', i)}>${rd(best(r) === i)}<span>${c[0]}</span><span>${code(c[1])}</span><span class="el">${c[2]}</span>${best(r) === i ? chip('Sẽ dùng', 'info') : ''}</div>`).join('')}${r.h.n > r.h.copies.length ? `<div class="mu" style="margin-top:3px">Còn ${r.h.n - r.h.copies.length} lần giống các dòng trên</div>` : ''}</div>` : '';
  const w = `<div class="sec"><b>Ba nơi</b><div class="w3"><span class="mu">History</span><span>${r.h ? cH(r) + ', cuối ' + r.h.copies[0][0] : r.old || 'Không thấy ở ' + picked.size + ' host đang chọn'}</span><span class="mu">Extension</span><span>${r.e ? r.e.b + (r.held ? '<br>' + mu('Bị chặn ở Proxy, chưa có response') : '') : miss('Chưa có')}</span><span class="mu">Server</span><span>${r.s ? (r.s.name || 'Có, chưa đặt tên') + (r.s.who ? mu(', ' + r.s.who + ' làm') : '') : miss('Chưa có')}</span>${r.near ? `<span class="mu">Gần giống</span><span class="p" style="line-height:1.6">${r.near}</span>` : ''}</div>${r.diff ? `<div style="margin-top:7px">${chip(r.diff, 'warn')}</div>` : ''}</div>`;
  const brs = [...new Set(Object.values(B))];
  const where = !r.e && !r.off ? `<div class="sec"><b>Đưa vào nhánh</b><select class="inp" style="width:100%" data-c="br">${[...(r.sug ? [] : ['Từ history (chưa xếp)']), ...brs].map(b => `<option ${(ui.br[r.id] || r.sug) === b ? 'selected' : ''}>${b}</option>`).join('')}</select><div class="mu" style="margin-top:5px">${r.sug ? 'Gợi ý theo API gần giống' : 'Không có API gần giống để gợi ý'}</div></div>` : '';
  const note = k === 'up' ? (r.held ? 'Request này chưa tới site nên chưa có gì để đẩy. Cho đi ở trang Chặn, hoặc bỏ qua.' : 'Đẩy đúng request và response đã lưu, không gửi lại tới site.') : k === 'srv' && !r.h ? 'Server không giữ request, nên chỉ tạo được dòng trống để bạn duyệt tới sau.' : k === 'hist' || k === 'srv' ? 'Chép bản có sẵn, không gửi gì tới site.' : '';
  const b = k === 'ok' || ui.push ? '' : k === 'sau' ? bt('Đưa về cần làm', 'back', r.id, 'blue') : k === 'bo' ? bt('Thôi bỏ qua', 'back', r.id, 'blue') : (sideBtns[k] ? sideBtns[k](r) : '') + bt('Để sau', 'later', r.id) + bt('Bỏ qua', 'ign', r.id);
  return t + w + hist + where + (r.off ? `<div class="sec"><b>Lý do bỏ qua</b>${r.off}</div>` : '') + `<div class="sec" style="border:0">${note ? `<div class="mu" style="margin-bottom:9px">${note}</div>` : ''}<div class="row acts">${b}</div></div>`;
}
function bulk() {
  const p = ui.push;
  if (p) return `<div class="bulk"><b>Đang đẩy: ${p.i} / ${p.ids.length}</b><span class="bar" style="flex:0 0 260px;--c:#c2410c"><i style="width:${100 * p.i / p.ids.length}%"></i></span><span class="mu">Đẩy xong sẽ đọc lại round 3 để chắc là đã lên</span><span class="sp"></span>${bt('Dừng', 'stop', '')}</div>`;
  const l = inG().filter(r => ui.chk.has(r.id)), n = l.length; if (!n) return '';
  const h = l.filter(r => r.h).length, main = ui.g === 'hist' ? bt(`Thêm ${n} API vào extension`, 'add', '', 'blue', 'plus') : ui.g === 'up' ? bt(`Đẩy ${n} API lên server`, 'push', '', 'send', 'up') : ui.g === 'srv' && h ? bt(`Lấy ${h} API từ history`, 'add', '', 'blue', 'plus') : '';
  return `<div class="bulk"><b>Đã chọn ${n} API</b>${main}${ui.g === 'nghi' || ui.g === 'ok' ? '' : ui.g === 'sau' || ui.g === 'bo' ? bt('Đưa về cần làm', 'back', '') : bt('Để sau', 'later', '') + bt('Bỏ qua', 'ign', '')}<span class="sp"></span>${bt('Bỏ chọn', 'none', '')}</div>`;
}
function dlg() {
  const d = ui.dlg; if (!d) return '';
  const box = (w, t, b, f) => `<div class="ov"><div class="dlg" style="width:${w}px"><div class="dt">${t}<span class="sp"></span><span ${act('close')}>${ic('x', '#565f6e')}</span></div><div class="db">${b}</div><div class="df">${f}</div></div></div>`;
  if (d.k === 'host') {
    const q = d.q.trim().toLowerCase(), pat = q.includes('*') ? new RegExp('^' + q.replace(/[.+?^${}()|[\]\\]/g, '\\$&').replace(/\*/g, '.*') + '$') : null;
    const f = HOSTS.filter(x => (!q || (pat ? pat.test(x.h) : x.h.includes(q))) && (d.f === 0 || (d.f === 1 ? x.s : d.set.has(x.h)))), g = '34px minmax(0,1fr) 120px 130px 90px'; d.shown = f.map(x => x.h);
    const api = h => R.filter(r => r.host === h && r.h && !r.off).length || (h.includes('example.test') ? 0 : 1 + h.length % 4), a = f.length && f.every(x => d.set.has(x.h));
    return box(860, 'Chọn host để đối chiếu', `<div class="row" style="margin-bottom:10px"><div class="grp"><div class="seg">${['Tất cả 100', 'Trong scope ' + HOSTS.filter(x => x.s).length, 'Đang chọn ' + d.set.size].map((t, i) => `<span class="${d.f === i ? 'on' : ''}" ${act('hf', i)}>${t}</span>`).join('')}</div></div><input class="inp" id="hq" style="flex:1" placeholder="Tìm host, hoặc gõ mẫu như *.example.test" value="${esc(d.q)}">${bt('Chọn theo scope', 'hscope', '')}</div>
<div class="sc" style="height:330px">${tr(g, [`<span ${act('hall')}>${bx(a ? 1 : f.some(x => d.set.has(x.h)) ? 2 : 0)}</span>`, 'Host', 'Scope', 'Request', 'API'], { h: 1 })}${f.map(x => tr(g, [bx(d.set.has(x.h)), `<span class="p">${x.h}</span>`, x.s ? chip('Trong scope', 'ok') : mu('Ngoài scope'), x.n.toLocaleString('vi'), api(x.h)], { st: 'min-height:31px' }).replace('<div class="tr', `<div ${act('hx', x.h)} class="tr`)).join('') || `<div class="mu" style="padding:18px">Không có host nào khớp</div>`}</div>
<div class="row" style="margin-top:11px;gap:18px"><span class="row" ${act('ho', 'st')}>${bx(d.o.st)}Bỏ ảnh, css, js, font</span><span class="row" ${act('ho', 'op')}>${bx(d.o.op)}Bỏ OPTIONS, HEAD</span><span class="row" ${act('ho', 'nr')}>${bx(d.o.nr)}Bỏ request không có trả lời</span><span class="sp"></span><span class="mu">Từ</span><select class="inp"><option>Toàn bộ history</option><option>Hôm nay</option><option>Lần đối chiếu trước</option></select></div>`,
      `<span class="mu">Đã chọn <b>${d.set.size}</b> / 100 host. Nhớ cho dự án này.</span><span class="sp"></span>${bt('Hủy', 'close', '')}${d.set.size ? bt('Đối chiếu ' + d.set.size + ' host', 'hok', '', 'blue') : btn('Chọn ít nhất 1 host', 'off')}`);
  }
  if (d.k === 'push') {
    const g = '34px 78px minmax(0,1fr) 60px 250px', l = d.ids.map(i => R.find(r => r.id === i)), n = l.filter(r => d.on.has(r.id)).length;
    return box(820, 'Đẩy lên server, round 3', `<p style="margin:0 0 10px">Đẩy đúng request và response đã lưu. Không gửi lại tới site. Nội dung đẩy có cả header và cookie, giống Logger++ vẫn đẩy.</p><div class="sc">${tr(g, ['', 'Method', 'Đường dẫn', 'Mã', 'Lưu ý'], { h: 1 })}${l.map(r => tr(g, [bx(d.on.has(r.id)), M(r.m), `<span class="p">${esc(r.p)}</span>`, code(r.e.st), r.held ? chip('Chưa có response, không đẩy được', 'bad') : r.e.st >= 400 ? chip('Chỉ có bản bị từ chối', 'warn') : r.old ? mu('Bản lưu 21/12') : ''], { st: 'min-height:34px' }).replace('<div class="tr', `<div ${act('px', r.id)} class="tr`)).join('')}</div><p class="mu" style="margin:10px 0 0">Trước khi đẩy, JCrawl đọc lại round 3. API nào đồng đội vừa đẩy thì bỏ ra.</p>`,
      `<span class="mu">Tạo ${n} dòng mới trên server, không xóa được từ JCrawl</span><span class="sp"></span>${bt('Hủy', 'close', '')}${n ? bt(`Đẩy ${n} API`, 'pok', '', 'send', 'up') : btn('Chưa chọn API nào', 'off')}`);
  }
  const l = d.ids.map(i => R.find(r => r.id === i)), one = l.length === 1 ? l[0] : null;
  const o = (i, t, s) => `<div class="opt" ${act('is', i)}>${rd(d.o === i)}<div>${t}<div class="mu">${s}</div></div></div>`;
  const dir = one ? one.p.split('/').slice(0, -1).join('/') + '/*' : '';
  return box(560, one ? 'Bỏ qua API này' : `Bỏ qua ${l.length} API`, `${o(0, one ? 'Chỉ API này' : 'Chỉ các API đã chọn', one ? `<span class="p">${one.m} ${esc(one.p)}</span>` : 'API khác không bị ảnh hưởng')}${one ? o(1, 'Mọi API dạng này', `<span class="p">${esc(dir)}</span>, mọi method, ${R.filter(r => live(r) && !r.off && r.host === one.host && r.p.startsWith(dir.slice(0, -1))).length} API đang có`) : ''}<div style="margin:8px 0 5px;font-weight:600">Lý do</div><div class="row" style="flex-wrap:wrap">${['Không phải API cần test', 'Ngoài phạm vi', 'Đồng đội làm', 'Lý do khác'].map((t, i) => `<span class="fchip ${d.why === i ? 'on' : ''}" ${act('iw', i)}>${t}</span>`).join('')}</div>`,
    `<span class="mu">Chỉ ẩn khỏi trang này, không xóa ở đâu cả</span><span class="sp"></span>${bt('Hủy', 'close', '')}${bt('Bỏ qua', 'iok', '', 'blue')}`);
}
const PG2 = [...PG.slice(0, 6), 'Đối chiếu', PG[6]];
function draw(keep) {
  const sc = keep !== false && document.querySelector('.lst2') ? document.querySelector('.lst2').scrollTop : 0, hs = document.querySelector('.dlg .sc') ? document.querySelector('.dlg .sc').scrollTop : 0, f = document.activeElement && document.activeElement.id, at = f && document.activeElement.selectionStart;
  const nE = R.filter(r => r.e && picked.has(r.host)).length, need = count('hist') + count('up') + count('srv') + count('nghi');
  const pg = `<div class="pagebar"><b>Dự án</b>${seg(PG2, 6)}<span class="sp"></span>${undo.length ? bt('Hoàn tác', 'undo', '', '', 'undo') : ''}${bt('Đọc phần mới', 'read', '', '', 'refresh')}</div>`;
  const body = pg + `<div class="tool" style="background:var(--alt)"><b>Burp history</b>${bt(`${picked.size} / 100 host`, 'hosts', '', 'ok2', 'set')}<span class="mu">đọc lúc 14:02</span><span class="mu">|</span><b>Extension</b><span>${nE} API</span><span class="mu">|</span><b>Server round 3</b>${chip('Đã nối', 'ok')}<span class="mu">lấy lúc 14:02</span><span class="sp"></span><input class="inp" id="q" style="width:240px" placeholder="Tìm path, nhánh, tên" value="${esc(ui.q)}"></div>
<div class="gs">${G3.map(([k, a, b, c]) => `<div class="g3 ${ui.g === k ? 'on' : ''}" style="--c:${c}" ${act('g', k)}><b>${count(k)}</b><div><span class="t">${a}</span><small>${b}</small></div></div>`).join('')}<span class="sp"></span>${G4.map(([k, t, c]) => fch(t, count(k), c, ui.g === k).replace('<span', `<span ${act('g', k)}`)).join('')}</div>
<div class="body"><div class="lst2">${table()}</div><div class="side">${side()}</div></div>${bulk()}`;
  document.getElementById('app').innerHTML = win(820, 3, body, `<span>${need ? `Còn ${need} việc cần quyết định` : 'Ba nơi đã khớp'}</span><span class="sp"></span><span>Trang này không gửi gì tới site đang test</span>`).replace('>24 API<', `>${nE} API<`).replace(/<\/div>$/, (ui.toast ? `<div class="toast">${ui.toast}${undo.length ? `<span ${act('undo')}>Hoàn tác</span>` : ''}</div>` : '') + dlg() + '</div>');
  document.querySelector('.lst2').scrollTop = sc; if (document.querySelector('.dlg .sc')) document.querySelector('.dlg .sc').scrollTop = hs;
  if (f && document.getElementById(f)) { const i = document.getElementById(f); i.focus(); i.setSelectionRange(at, at); }
}
let tt; const say = t => { ui.toast = t; clearTimeout(tt); tt = setTimeout(() => { ui.toast = null; draw(); }, 6000); };
const target = v => v ? [R.find(r => r.id === +v)] : inG().filter(r => ui.chk.has(r.id));
const next = ids => { const l = inG(); if (!l.some(r => r.id === ui.sel)) ui.sel = l.length ? l[0].id : 0; ids.forEach(i => ui.chk.delete(i)); };
const flip = id => ui.chk.has(id) ? ui.chk.delete(id) : ui.chk.add(id);
const DO = {
  g: v => { ui.g = v; ui.chk.clear(); ui.sel = 0; next([]); draw(false); }, row: v => { ui.sel = +v; }, chk: v => flip(+v), none: () => ui.chk.clear(), copy: v => { ui.copy[ui.sel] = +v; },
  all: () => { const l = inG(), a = l.every(r => ui.chk.has(r.id)); l.forEach(r => a ? ui.chk.delete(r.id) : ui.chk.add(r.id)); },
  host: v => { const l = inG().filter(r => r.host === v), a = l.every(r => ui.chk.has(r.id)); l.forEach(r => a ? ui.chk.delete(r.id) : ui.chk.add(r.id)); },
  add: v => { const l = target(v).filter(r => r.h), up = l.filter(r => !r.s).length; snap(); l.forEach(r => { r.e = E(ui.br[r.id] || r.sug || 'Từ history > Chưa xếp', r.h.copies[best(r)][1]); }); next(l.map(r => r.id)); say(`Đã thêm ${l.length} API vào extension${up ? `, ${up} API chuyển sang "chưa lên server"` : ', khớp với server'}`); },
  stub: v => { snap(); const r = target(v)[0]; r.e = { b: ui.br[r.id] || r.sug || 'Từ history > Chưa xếp', st: 0 }; next([r.id]); say('Đã tạo dòng "Chưa gọi" trong extension'); },
  later: v => { const l = target(v); snap(); l.forEach(r => r.later = 1); next(l.map(r => r.id)); say(`Đã để ${l.length} API lại sau`); },
  back: v => { const l = target(v); snap(); l.forEach(r => { delete r.later; delete r.off; }); next(l.map(r => r.id)); say(`Đã đưa ${l.length} API về cần làm`); },
  ign: v => { ui.dlg = { k: 'ign', ids: target(v).map(r => r.id), o: 0, why: 0 }; }, is: v => { ui.dlg.o = +v; }, iw: v => { ui.dlg.why = +v; },
  iok: () => { const d = ui.dlg, why = ['Không phải API cần test', 'Ngoài phạm vi', 'Đồng đội làm', 'Lý do khác'][d.why]; let l = d.ids.map(i => R.find(r => r.id === i)); if (d.o === 1) { const o = l[0], p = o.p.split('/').slice(0, -1).join('/') + '/'; l = R.filter(r => live(r) && !r.off && r.host === o.host && r.p.startsWith(p)); } snap(); l.forEach(r => r.off = why); ui.dlg = null; next(l.map(r => r.id)); say(`Đã bỏ qua ${l.length} API`); },
  one: v => { snap(); const r = target(v)[0]; delete r.sus; next([]); say(`Đã ghi nhớ: ${r.m} ${esc(r.p)} là một API`); },
  many: v => { snap(); const r = target(v)[0]; R.splice(R.indexOf(r), 1, ...r.vals.map(x => row(r.m, r.host, r.sus === 'op' ? r.p + ' [' + x[0] + ']' : r.p.replace('{slug}', x[0]), x[1] ? r.h : null, x[2] ? r.e : null, x[3] ? r.s : null, { sug: r.e.b }))); next([]); say(`Đã tách thành ${r.vals.length} API`); },
  push: v => { const l = target(v); ui.dlg = { k: 'push', ids: l.map(r => r.id), on: new Set(l.filter(r => !r.held && r.e.st < 400).map(r => r.id)) }; },
  px: v => { const r = R.find(x => x.id === +v), s = ui.dlg.on; if (!r.held) s.has(r.id) ? s.delete(r.id) : s.add(r.id); },
  pok: () => { const ids = [...ui.dlg.on]; ui.dlg = null; ui.push = { ids, i: 0 }; undo.length = 0; const step = () => { const p = ui.push; if (!p) return; const r = R.find(x => x.id === p.ids[p.i]); if (!r) { ui.push = null; p.ids.forEach(i => { const x = R.find(y => y.id === i); delete x.sent; x.s = S('', 'An', x.e.st); }); next(p.ids); say(`Đã đẩy ${p.i} API, server xác nhận đủ ${p.i}`); return draw(); } r.sent = 1; p.i++; draw(); setTimeout(step, window.fast || 450); }; setTimeout(step, window.fast || 450); },
  stop: () => { const n = ui.push.i; ui.push.ids.slice(0, n).forEach(i => { const x = R.find(y => y.id === i); delete x.sent; x.s = S('', 'An', x.e.st); }); ui.push = null; next([]); say(`Đã dừng. ${n} API đã lên, phần còn lại vẫn ở nhóm này`); },
  hosts: () => { ui.dlg = { k: 'host', q: '', f: 0, set: new Set(picked), o: { st: 1, op: 1, nr: 0 } }; }, hf: v => { ui.dlg.f = +v; }, hx: v => { const s = ui.dlg.set; s.has(v) ? s.delete(v) : s.add(v); }, ho: v => { ui.dlg.o[v] ^= 1; },
  hall: () => { const s = ui.dlg.set, l = ui.dlg.shown, a = l.every(h => s.has(h)); l.forEach(h => a ? s.delete(h) : s.add(h)); }, hscope: () => { ui.dlg.set = new Set(HOSTS.filter(x => x.s).map(x => x.h)); },
  hok: () => { const s = ui.dlg.set; snap(); picked.clear(); s.forEach(h => picked.add(h)); ui.dlg = null; ui.chk.clear(); next([]); say(`Đã đối chiếu lại với ${picked.size} host`); },
  close: () => { ui.dlg = null; }, read: () => say('Không có request mới từ 14:02'),
  undo: () => { const u = undo.pop(); if (!u) return; R.splice(0, R.length, ...u.rows); picked.clear(); u.picked.forEach(h => picked.add(h)); ui.chk.clear(); next([]); ui.toast = null; },
};
document.addEventListener('click', e => { const t = e.target.closest('[data-a]'); if (!t) return; const a = t.dataset.a; if (ui.push && !['stop', 'g', 'row'].includes(a)) return; DO[a](t.dataset.v); if (a !== 'g') draw(); });
document.addEventListener('input', e => { if (e.target.id === 'q') { ui.q = e.target.value; next([]); draw(); } if (e.target.id === 'hq') { ui.dlg.q = e.target.value; draw(); } if (e.target.dataset.c === 'br') { ui.br[ui.sel] = e.target.value; draw(); } });
document.addEventListener('keydown', e => {
  if (e.key === 'Escape' && ui.dlg) { ui.dlg = null; return draw(); }
  if (ui.dlg || ui.push || /INPUT|SELECT/.test(e.target.tagName)) return;
  const l = inG(), i = l.findIndex(r => r.id === ui.sel);
  if (e.key === 'ArrowDown' || e.key === 'ArrowUp') { const n = l[Math.max(0, Math.min(l.length - 1, i + (e.key === 'ArrowDown' ? 1 : -1)))]; if (n) ui.sel = n.id; e.preventDefault(); draw(); const s = document.querySelector('.lst2 .sel'); if (s) s.scrollIntoView({ block: 'nearest' }); }
  if (e.key === ' ' && i >= 0) { flip(ui.sel); e.preventDefault(); draw(); }
  if ((e.ctrlKey || e.metaKey) && e.key === 'z') { DO.undo(); draw(); }
});
draw();
window.DC = { R, ui, picked, count, kind, live, draw, undo, HOSTS, G3, G4 };
})();
