// node docs/mockups/giao_dien/mot_api/thu.js [file]: clicks through the model like a user and checks every result
const { chromium } = require('playwright'); const path = require('path');
(async () => {
  const b = await chromium.launch(), p = await b.newPage({ viewport: { width: 1480, height: 860 } }); let n = 0, bad = 0; const errs = [], net = []; p.setDefaultTimeout(4000);
  p.on('pageerror', e => errs.push(e.message)); p.on('request', r => { if (!/^(file|data):/.test(r.url())) net.push(r.url()); });
  await p.goto('file://' + path.resolve(process.argv[2] || path.join(__dirname, 'mot_api.html'))); await p.waitForTimeout(250);
  const ok = (t, c) => { n++; if (!c) { bad++; console.log('SAI ', t); } }, ev = f => p.evaluate(f), a = (x, v) => p.click(`[data-a=${x}]${v == null ? '' : `[data-v="${v}"]`}`), text = s => p.locator(s).innerText();
  const lines = () => ev(() => MA.apis().map(x => x.k)), txt = async () => (await text('.win'));
  /** Drags over the characters [from, to) of segment i, like a hand would. */
  const drag = async (i, from, to) => { const r = await p.evaluate(([i, from, to]) => { const e = document.querySelector(`#path .sg[data-i="${i}"]`), w = document.createTreeWalker(e, 4); let k = 0, a, z, t; while ((t = w.nextNode())) { for (let c = 0; c <= t.length; c++) { if (k + c === from && !a) a = [t, c]; if (k + c === to) z = [t, c]; } k += t.length; } const r = document.createRange(); r.setStart(...a); r.setEnd(...z); const q = r.getBoundingClientRect(); return [q.left, q.right, q.top + q.height / 2]; }, [i, from, to]); await p.mouse.move(r[0] + 1, r[2]); await p.mouse.down(); await p.mouse.move((r[0] + r[1]) / 2, r[2], { steps: 4 }); await p.mouse.move(r[1] - 1, r[2], { steps: 4 }); await p.mouse.up(); await p.waitForTimeout(40); };
  const calls = () => ev(() => MA.apis().reduce((s, x) => s + x.calls.length, 0));
  const start = await lines(), all = await calls(); ok('ban đầu 21 dòng, 7 dòng là một API bị tách', start.length === 21 && start.filter(k => k.includes('/item/')).length === 7);
  // 1. mark by highlighting, three variables in one path
  await a('mark'); ok('hộp mở, chưa đánh dấu gì, nút Gộp tắt', (await txt()).includes('Chưa đánh dấu phần nào') && await p.locator('.df .btn.blue.off').count() === 1);
  await drag(1, 0, 6); ok('bôi đen session', await p.locator('#path .vv').count() === 1 && await p.locator('#path .vv').innerText() === 'kx72ab');
  await drag(3, 0, 4); await p.click('#path .sg[data-i="5"]'); ok('bôi đen danh mục, bấm vào mã sản phẩm', (await p.locator('#path .vv').allInnerTexts()).join() === 'kx72ab,sach,but-chi');
  ok('xem trước: 7 dòng thành 1 API', (await text('.sum')).includes('7 dòng thành 1 API'));
  ok('export đứng cùng chỗ nhưng để riêng', (await p.locator('.mk > div').nth(1).innerText()).includes('export'));
  await p.fill('input[data-n="3"]', 'loai'); await p.press('input[data-n="3"]', 'Tab'); ok('đổi tên biến', (await txt()).includes('{loai}'));
  await a('flip', '/api/mm40vd/shelf/do-choi/item/lego-nho'); ok('bỏ chọn một đường dẫn thì còn 6', (await text('.sum')).includes('6 dòng')); await a('flip', '/api/mm40vd/shelf/do-choi/item/lego-nho');
  await a('save'); let l = await lines(); ok('gộp xong còn 15 dòng', l.length === 15 && l.includes('GET /api/{session}/shelf/{loai}/item/{sanpham}'));
  ok('hàm export và shelf vẫn có dòng riêng', l.some(k => k.endsWith('/shelf/export')) && l.some(k => k.endsWith('/shelf')));
  ok('không mất lượt gọi nào', await calls() === all); ok('history của API mới có 7 lần', (await txt()).includes('Trong Burp history 7'));
  await a('undo'); ok('hoàn tác về đúng 21 dòng cũ', JSON.stringify(await lines()) === JSON.stringify(start));
  // 2. the question bar, and a value that must stay apart
  await a('ask'); ok('câu hỏi mở sẵn ba biến', await p.locator('#path .vv').count() === 3); await a('save');
  await a('ask'); ok('câu tiếp theo là tên người dùng', (await text('#path')).includes('/api/users/binh') && await p.locator('#path .vv').count() === 1);
  let r = await p.locator('.mk > div').nth(1).innerText(); ok('me và search đề nghị để riêng', r.includes('/me') && r.includes('/search') && r.includes('giống tên một chức năng'));
  await a('flip', '/api/users/me'); ok('cố gộp me thì cảnh báo', (await text('.sum')).includes('Gộp nhầm')); await a('flip', '/api/users/me'); await a('save');
  l = await lines(); ok('bốn tên thành một, me và search còn riêng', l.filter(k => k.includes('/users/')).join() === 'GET /api/users/{user},GET /api/users/me,GET /api/users/search'); ok('hết câu hỏi', await p.locator('.ask').count() === 0);
  await a('marks'); ok('danh sách mẫu có 2 mẫu', (await text('.dlg')).includes('/api/users/{user}') && await p.locator('.dlg [data-a=unmark]').count() === 2); await p.locator('.dlg [data-a=unmark]').first().click(); ok('tách lại một mẫu, mẫu kia còn', (await lines()).length === 18 && await calls() === all); await a('undo'); ok('hoàn tác việc tách', (await lines()).length === 12); await a('close');
  // 3. part of a segment
  await a('row', 'GET /api/users/search'); await a('mark'); await drag(2, 0, 3); ok('bôi đen một phần đoạn', (await txt()).includes('/api/users/{user}rch')); await a('close');
  // 4. history of one API, the 200 lost by sending again
  await a('row', 'DELETE /api/orders/{id}'); ok('DELETE hiện 400 do gửi lại, báo còn bản 200', (await text('.two > .lst2 .sel')).includes('Còn bản 200') && (await text('.two > .lst2 .sel')).includes('400'));
  ok('đếm 5 lần trong history, lần do extension gửi lại không tính', (await txt()).includes('Trong Burp history 5') && (await text('.two > .lst2 .sel')).includes('5 lần') && (await text('.hl')).includes('Do gửi lại'));
  await a('ok'); ok('chỉ 2xx còn 4', await p.locator('.hl [data-a=pick]').count() === 4); await p.locator('.hl [data-a=pick]', { hasText: '/orders/1001' }).click();
  ok('so hai bản, chỗ khác được tô', await p.locator('.cmp pre .d').count() > 1); await p.selectOption('[data-c=who]', 'Bản gốc'); await a('use');
  ok('đã thay bằng bản 200', await ev(() => MA.apis().find(x => x.k === 'DELETE /api/orders/{id}').cur.st) === 200); ok('bản 400 còn ở Bản cũ', (await txt()).includes('Bản cũ 1'));
  await p.locator('.hl [data-a=pick]', { hasText: '/orders/1002' }).click(); await p.selectOption('[data-c=who]', 'Bình'); await a('use'); await a('tab', 'acc'); ok('đặt làm kết quả của Bình, bản gốc không đổi', (await text('.low')).includes('Chọn từ Burp history') && await ev(() => MA.apis().find(x => x.k === 'DELETE /api/orders/{id}').cur.p) === '/api/orders/1001'); await a('tab', 'hist'); await p.locator('.hl [data-a=pick]', { hasText: '/orders/1001' }).click();
  await a('push'); ok('hộp đẩy nói rõ không gửi lại', (await text('.dlg')).includes('Không gửi lại tới site') && (await text('.dlg')).includes('/api/orders/1001')); await a('pushok'); ok('đẩy đúng bản 200', (await txt()).includes('Đã đẩy bản 200 lúc 13:20') && (await text('.two > .lst2 .sel')).includes('Đã đẩy bản 200'));
  await a('tab', 'old'); await a('back', 0); ok('dùng lại bản cũ', await ev(() => MA.apis().find(x => x.k === 'DELETE /api/orders/{id}').cur.st) === 400); await a('undo'); ok('hoàn tác trả lại', await ev(() => MA.apis().find(x => x.k === 'DELETE /api/orders/{id}').cur.st) === 200);
  // 5. other method, similar path
  await a('tab', 'hist'); await a('ok'); await a('f', 1); ok('khác method không được thay thẳng', await p.locator('.cmp .ft [data-a=use]').count() === 0 && (await text('.cmp .ft')).includes('Chọn API')); await a('goto'); ok('nhảy sang đúng API', !(await ev(() => MA.ui.sel)).startsWith('DELETE'));
  await a('row', 'GET /api/users/{user}'); await a('f', 2); ok('roster chỉ có trong history nằm ở Gần giống', (await text('.hl')).includes('/api/users/roster'));
  await a('row', 'GET /api/orders/{id}'); await a('rep'); ok('mở Repeater không gửi gì', (await text('.toast')).includes('chưa gửi gì'));
  ok('không lỗi JS', !errs.length); ok('không gọi mạng', !net.length); if (errs.length) console.log(errs);
  console.log(`${n} bước kiểm, ${bad} sai`); await b.close(); process.exit(bad ? 1 : 0);
})();
