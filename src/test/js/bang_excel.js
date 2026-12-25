// The page "Bảng Excel" against JCrawl with made-up data: clicks, drags and types like a user.
// Started by WebSheetRun (test V1619WebBrowserTest): node bang_excel.js <link of the page> [folder for pictures]
const { chromium } = require('playwright');
const path = require('path'), readline = require('readline');
const [, , url, pics] = process.argv;
const waiting = [];
readline.createInterface({ input: process.stdin }).on('line', (l) => waiting.shift()(l));
/** Does something in Burp; answers what Burp says. */
const burp = (...a) => new Promise((ok, no) => { waiting.push((l) => (l.startsWith('!') ? no(new Error('Burp: ' + a.join(' ') + ': ' + l)) : ok(l))); process.stdout.write('@' + a.join('\t') + '\n'); });

(async () => {
  const b = await chromium.launch(), c = await b.newContext({ viewport: { width: 1440, height: 860 }, deviceScaleFactor: pics ? 2 : 1, permissions: ['clipboard-read', 'clipboard-write'], acceptDownloads: true, colorScheme: 'light' }), p = await c.newPage();
  let bad = 0, n = 0;
  const errs = [];
  p.setDefaultTimeout(8000);
  let stopped = false;                                       // from then on the page asks a server that is gone
  p.on('pageerror', (e) => errs.push(e.stack)); p.on('console', (m) => { if (m.type() === 'error' && !/status of 404/.test(m.text()) && !(stopped && /ERR_(CONNECTION_(REFUSED|RESET|CLOSED|ABORTED)|EMPTY_RESPONSE)/.test(m.text()))) errs.push(m.text()); });
  const ok = (name, v, w) => { n++; const y = JSON.stringify(v) === JSON.stringify(w); if (!y) { bad++; console.log('SAI  ' + name + ': có ' + JSON.stringify(v) + ', cần ' + JSON.stringify(w)); } else if (process.env.ALL) console.log('ok   ' + name); };
  const shot = async (name) => { if (pics) await p.screenshot({ path: path.join(pics, name + '.png') }); };
  const saved = () => p.waitForFunction(() => document.getElementById('view').getAttribute('aria-busy') === 'false');
  const done = async () => { await p.waitForTimeout(40); await saved(); };
  const heads = () => p.$$eval('.t span', (x) => x.map((e) => e.textContent)), col = async (name) => { const i = (await heads()).indexOf(name); if (i < 0) throw new Error('không có cột ' + name + ' trong ' + await heads()); return i; };
  const cell = (r, k) => p.locator(`.c[data-r="${r}"][data-k="${k}"]`), txt = (r, k) => cell(r, k).textContent(), down = async (k, m) => { const l = []; for (let i = 0; i < m; i++) l.push(await txt(i, k)); return l; };
  const L = (i) => p.locator('.l[data-c="' + i + '"]'), N = (i) => p.locator('.n[data-n="' + i + '"]'), sheet = async (name) => { await p.locator('.tb', { hasText: name }).first().click(); await p.waitForFunction((x) => { const t = document.querySelector('.tb.on'); return t && t.textContent === x; }, name); await done(); };
  const undo = async () => { await p.locator('#view').focus(); await p.keyboard.press('Control+z'); await done(); };
  const has = (r, k, cls) => cell(r, k).evaluate((e, x) => e.classList.contains(x), cls), toast = () => p.textContent('#toast'), title = () => p.textContent('#dlg h3');
  const main = async () => { await p.click('#dlg .main'); await p.waitForTimeout(30); }, off = async () => { if (await p.evaluate(() => document.getElementById('dlg').open)) await p.click('#dlg .ft button'); };
  const menu = async (at, text) => { await at.click({ button: 'right' }); await p.locator('.pop button.i', { hasText: text }).first().click(); };
  const dragTo = async (from, to, dx, dy) => { const a = await from.boundingBox(), z = await to.boundingBox(); await p.mouse.move(a.x + 12, a.y + 8); await p.mouse.down(); await p.mouse.move(a.x + 30, a.y + 12, { steps: 3 }); await p.mouse.move(z.x + z.width * dx, z.y + z.height * dy, { steps: 6 }); };
  const open = async (u) => { await p.goto(u); await p.waitForSelector('.c'); await p.evaluate(() => document.fonts.ready); await done(); };

  try {
    await open(url);
    const base = new URL(url).origin, PATH = await col('Path'), NOTE = await col('Ghi chú'), first = await down(PATH, 6);
    ok('trang nói đang mở file nào', [await p.textContent('#name'), await p.locator('.tb.on').textContent()], ['File nội bộ: Báo cáo dự án', 'Tổng hợp']);
    ok('không báo có số liệu mới khi chưa có gì mới', await p.locator('.strip').count(), 0);
    const cut = await p.evaluate(() => [...document.querySelectorAll('.bar button,.bar select,.ck label,.kv *,.tb,.st *')].filter((e) => e.offsetParent && e.scrollWidth > e.clientWidth + 1 && getComputedStyle(e).display !== 'inline').map((e) => e.textContent));
    ok('không chữ nào bị cắt', cut, []);
    await shot('web_excel');

    // ---- columns and rows by dragging
    const h0 = await heads();
    await L(3).click(); await dragTo(L(3), L(1), 0.2, 0.5); await p.mouse.up(); await done();
    ok('kéo cột Nhánh sang trước Method', (await heads()).slice(0, 4), ['STT', 'Nhánh / Chức năng', 'Method', 'Path']);
    ok('cột vừa kéo vẫn đang chọn', await L(1).evaluate((e) => e.classList.contains('s')), true);
    ok('kéo cột không làm nhảy trang', await p.evaluate(() => document.getElementById('view').scrollTop), 0);
    await undo(); ok('hoàn tác kéo cột', await heads(), h0);
    await N(4).click(); await dragTo(N(4), N(1), 0.5, 0.2); await p.mouse.up();
    ok('kéo hàng 5 lên thứ 2, thấy ngay', await down(PATH, 5), [first[0], first[4], first[1], first[2], first[3]]);
    await done(); ok('Burp giữ đúng thứ tự đó', await down(PATH, 5), [first[0], first[4], first[1], first[2], first[3]]);
    await undo(); ok('hoàn tác kéo hàng', await down(PATH, 6), first);
    await N(0).click(); await N(1).click({ modifiers: ['Shift'] }); await dragTo(N(0), N(4), 0.5, 0.9); await p.mouse.up(); await done();
    ok('kéo 2 hàng một lần', await down(PATH, 5), [first[2], first[3], first[4], first[0], first[1]]); await undo();

    // ---- typing
    await cell(0, NOTE).dblclick(); await p.keyboard.type('Vào hệ thống'); await p.keyboard.press('Enter');
    ok('sửa ô thấy ngay', [await txt(0, NOTE), await has(0, NOTE, 'e')], ['Vào hệ thống', true]); await done();
    await cell(1, NOTE).click(); await p.keyboard.type('ghi thẳng'); await p.keyboard.press('Tab'); await done();
    ok('gõ thẳng rồi Tab', [await txt(1, NOTE), await cell(1, NOTE + 1).evaluate((e) => e.classList.contains('a'))], ['ghi thẳng', true]);
    await cell(2, NOTE).click(); await p.keyboard.type('Hồ sơ'); await p.keyboard.press('Escape'); ok('Esc bỏ phần đang gõ', await txt(2, NOTE), '');
    await cell(2, NOTE).click(); await p.keyboard.press('F2'); await p.keyboard.type('dòng một'); await p.keyboard.press('Alt+Enter'); await p.keyboard.type('dòng hai'); await p.keyboard.press('Enter'); await done(); ok('Alt+Enter xuống dòng trong ô', await txt(2, NOTE), 'dòng một\ndòng hai');
    await cell(3, NOTE).click(); await p.fill('#val', 'gõ ở thanh trên'); await p.keyboard.press('Enter'); await done(); ok('gõ ở thanh trên', await txt(3, NOTE), 'gõ ở thanh trên');
    await cell(4, NOTE).click(); await p.keyboard.type('=1+1'); await cell(5, NOTE).click(); await done(); ok('bấm ra ngoài thì giữ, = vẫn là chữ', await txt(4, NOTE), '=1+1');
    await cell(0, NOTE).click(); ok('nhớ chữ gốc', (await p.textContent('#orig')).startsWith('Chữ gốc: (trống)'), true);
    await p.click('#orig button'); await done(); ok('về chữ gốc', [await txt(0, NOTE), await has(0, NOTE, 'e')], ['', false]); await undo(); ok('hoàn tác về chữ gốc', await txt(0, NOTE), 'Vào hệ thống');
    await p.keyboard.press('Control+y'); await done(); ok('làm lại', await txt(0, NOTE), ''); await undo();
    await cell(0, await col('Kết luận phân quyền')).click(); await p.keyboard.type('x'); await p.keyboard.press('Escape');

    // ---- to and from Excel
    await cell(1, 0).click(); await p.keyboard.down('Shift'); await p.keyboard.press('ArrowDown'); await p.keyboard.press('ArrowRight'); await p.keyboard.up('Shift'); await p.keyboard.press('Control+c');
    ok('chép ra dạng bảng Excel', await p.evaluate(() => navigator.clipboard.readText()), '2\tGET\n3\tGET');
    const html = await p.evaluate(async () => { const [i] = await navigator.clipboard.read(); return i.types.includes('text/html') ? await (await i.getType('text/html')).text() : ''; });
    ok('Excel nhận cả dạng bảng', /<table>/.test(html) && /GET/.test(html), true);
    const who = await txt(7, NOTE + 1), paste = async (t) => { await p.evaluate((x) => navigator.clipboard.writeText(x), t); await p.keyboard.press('Control+v'); await p.waitForTimeout(60); };
    await cell(6, NOTE).click(); await paste('Giỏ\t"hai\ndòng"\n"nháy ""kép"""\tba\n'); await done();
    ok('dán nhiều ô từ Excel', [await txt(6, NOTE), await txt(6, NOTE + 1), await txt(7, NOTE), await txt(7, NOTE + 1)], ['Giỏ', 'hai\ndòng', 'nháy "kép"', 'ba']); await undo(); ok('hoàn tác cả lần dán', [await txt(6, NOTE), await txt(7, NOTE + 1)], ['', who]);
    await cell(6, NOTE).click(); await cell(8, NOTE).click({ modifiers: ['Shift'] }); await paste('giống nhau'); await done(); ok('dán 1 ô vào nhiều ô', await Promise.all([6, 7, 8].map((r) => txt(r, NOTE))), ['giống nhau', 'giống nhau', 'giống nhau']);
    await p.keyboard.press('Delete'); await done(); ok('Delete xóa chữ', await Promise.all([6, 7, 8].map((r) => txt(r, NOTE))), ['', '', '']); await undo(); await undo();
    const count = async () => parseInt((await p.textContent('#stat')).replace(/^.*?(\d+) dòng.*$/, '$1'), 10), all = await count();
    await p.locator('#view').focus(); await p.keyboard.press('Control+End'); await cell(all - 1, PATH).click(); await paste('/a\n/b\n/c'); await done();
    ok('dán quá dòng cuối thì thêm dòng', [await count(), (await toast()).includes('thêm 2 dòng mới')], [all + 2, true]); await p.click('#toast button'); await done(); ok('hoàn tác ngay trên thông báo', await count(), all);
    await p.keyboard.press('Control+Home');

    // ---- rows
    await N(2).click(); await p.click('#delR'); await done(); ok('bỏ hàng thì gạch đi và không còn số', [await p.locator('.r.gone').count(), await N(2).textContent()], [1, '']);
    ok('nút đổi thành đưa lại', await p.textContent('#delR'), 'Đưa lại dòng'); await p.click('#delR'); await done(); ok('đưa lại hàng', await p.locator('.r.gone').count(), 0);
    await menu(cell(1, PATH), 'Chèn dòng phía trên'); await done(); await cell(1, PATH).waitFor(); ok('chèn hàng phía trên', [await count(), await txt(1, PATH), await txt(2, PATH)], [all + 1, '', first[1]]);
    await p.keyboard.type('/api/v1/tu-them'); await p.keyboard.press('Enter'); await done(); ok('gõ được ngay vào hàng mới', await txt(1, PATH), '/api/v1/tu-them'); await undo(); await undo(); ok('hoàn tác chèn hàng', await count(), all);

    // ---- order, filter, find
    await L(PATH).click(); await p.click('#desc'); await done(); const z = await down(PATH, 8); ok('xếp Z đến A', z, [...z].sort((x, y) => y.localeCompare(x, 'vi', { numeric: true }))); await undo(); ok('hoàn tác xếp', await down(PATH, 6), first);
    const M = await col('Method'); await p.locator('.t[data-h="' + M + '"]').hover(); await p.locator('.t button[data-f="' + M + '"]').click(); await p.click('text=Bỏ chọn hết'); await p.locator('.pop label', { hasText: 'POST' }).click(); await p.click('.pop .main'); await p.waitForTimeout(50);
    const posts = await p.locator('.n[data-n]').count(); ok('lọc chỉ để xem', [new Set(await down(M, posts)).size, (await p.textContent('#stat')).includes('trên ' + all + ' dòng'), (await p.textContent('#strips')).includes('vẫn có trong file')], [1, true, true]); await p.click('.strip button'); ok('bỏ lọc', await down(PATH, 6), first);
    await p.keyboard.press('Control+f'); await p.keyboard.type('nguoi dung'); await p.waitForTimeout(50); const B = await col('Nhánh / Chức năng'); ok('tìm không cần dấu', [(await txt(0, B)).includes('Người dùng'), await has(0, B, 'hit')], [true, true]); await p.keyboard.press('Escape'); await p.waitForTimeout(40); ok('Esc xóa ô tìm', await down(PATH, 6), first);
    await p.keyboard.press('Control+f'); await p.keyboard.type('không có chữ này'); ok('không có dòng nào khớp', (await p.textContent('#rows')).startsWith('Không có dòng nào khớp'), true); await p.click('.none button'); ok('bỏ lọc từ bảng trống', await down(PATH, 6), first);

    // ---- widths, hidden, new and named columns
    const wide = (i) => L(i).evaluate((e) => e.offsetWidth), w0 = await wide(PATH), g = await L(PATH).locator('i').boundingBox(); await p.mouse.move(g.x + 5, g.y + 6); await p.mouse.down(); await p.mouse.move(g.x + 75, g.y + 6, { steps: 4 }); await p.mouse.up(); await done(); ok('kéo giãn cột', await wide(PATH), w0 + 70); await undo(); ok('hoàn tác độ rộng', await wide(PATH), w0);
    await L(PATH).locator('i').dblclick(); await done(); const fit = await wide(PATH); ok('bấm đúp mép thì vừa chữ', fit < w0 && await p.evaluate((k) => [...document.querySelectorAll('.c[data-k="' + k + '"]')].every((e) => e.scrollWidth <= e.clientWidth), PATH), true); await undo();
    await L(M).click(); await p.click('#hideC'); await done(); ok('ẩn cột', (await heads()).includes('Method'), false); await p.locator('#side label', { hasText: /^Method$/ }).click(); await done(); ok('tích lại thì hiện lại đúng chỗ', await heads(), h0);
    await L(M).click(); await L(M + 1).click({ modifiers: ['Shift'] }); await p.click('#hideC'); await done(); ok('ẩn 2 cột một lần', (await heads()).length, h0.length - 2); await undo(); ok('một lần hoàn tác là đủ', await heads(), h0);
    await L(PATH).click(); await menu(L(PATH), 'Chèn cột bên trái'); await main(); ok('cột không tên thì nhắc', await p.textContent('#dlg .wrong'), 'Đặt tên cho cột trước đã.'); await p.keyboard.type('Mức độ'); await p.locator('#dlg textarea').fill('Vừa'); await main(); await done();
    ok('chèn cột', [(await heads())[PATH], await txt(0, PATH)], ['Mức độ', 'Vừa']); await p.locator('.t[data-h="' + PATH + '"]').dblclick(); await p.keyboard.press('Control+a'); await p.keyboard.type('Độ khó'); await p.keyboard.press('Enter'); await done(); ok('sửa tên cột', (await heads())[PATH], 'Độ khó'); await menu(L(PATH), 'Xóa cột bạn thêm'); await done(); ok('xóa cột', await heads(), h0); await undo(); await undo(); await undo(); ok('hoàn tác từng bước', await heads(), h0);
    await p.locator('.t[data-h="' + PATH + '"]').dblclick(); await p.keyboard.press('Control+a'); await p.keyboard.type('Đường dẫn API'); await p.keyboard.press('Enter'); await done(); ok('đổi tên cột có sẵn', (await heads())[PATH], 'Đường dẫn API'); await undo();

    // ---- looks
    await cell(0, PATH).click(); await cell(1, PATH + 1).click({ modifiers: ['Shift'] }); await p.click('[data-tone="warn"]'); ok('tô vàng thấy ngay', [await has(0, PATH, 'g-warn'), await has(1, PATH + 1, 'g-warn'), await has(2, PATH, 'g-warn')], [true, true, false]); await p.keyboard.press('Control+b'); await done(); ok('in đậm', await has(1, PATH, 'fw'), true);
    await cell(2, NOTE).click(); const hh = await N(2).evaluate((e) => e.offsetHeight); await p.click('#wrap'); await done(); ok('xuống dòng thì hàng cao lên', [await has(2, NOTE, 'wrap'), await N(2).evaluate((e) => e.offsetHeight) > hh], [true, true]);
    ok('không chữ nào bị che trong ô xuống dòng', await p.evaluate(() => [...document.querySelectorAll('.c.wrap')].filter((e) => e.scrollHeight > e.clientHeight + 2).map((e) => e.textContent)), []);
    await cell(0, PATH).click(); await menu(cell(0, PATH), 'Về chữ và màu gốc'); await done(); ok('về màu gốc', await has(0, PATH, 'g-warn'), false);

    // ---- what stays at the left
    await L(PATH).click(); await p.click('#freeze'); await done(); await p.evaluate(() => { document.getElementById('view').scrollLeft = 500; }); await p.waitForTimeout(80); const vb = await p.locator('#view').boundingBox();
    ok('cố định tới cột Path', [await L(PATH).evaluate((e) => e.classList.contains('lastfz')), (await cell(0, 0).boundingBox()).x - vb.x], [true, 50]); await p.evaluate(() => { document.getElementById('view').scrollLeft = 0; }); await L(PATH).click(); ok('nút đổi thành bỏ', await p.textContent('#freeze'), 'Bỏ cố định');
    await shot('web_excel_sua');

    // ---- sheets
    const tabs = () => p.$$eval('#tabs .tb', (x) => x.map((e) => e.textContent)); const t0 = await tabs(); await p.evaluate(() => { document.getElementById('view').scrollTop = 60; }); await cell(5, PATH).click(); const y0 = await p.evaluate(() => document.getElementById('view').scrollTop); await sheet('Phân quyền'); ok('sheet khác', (await heads()).length > 0, true); await sheet('Tổng quan'); ok('trang tự dựng chỉ xem', [await p.isDisabled('#insR'), (await p.textContent('#orig')).includes('chỉ xem')], [true, true]); await shot('web_excel_tong_quan'); await sheet('Tổng hợp'); ok('về sheet cũ thì còn nguyên chỗ', [await p.evaluate(() => document.getElementById('view').scrollTop), await cell(5, PATH).evaluate((e) => e.classList.contains('a'))], [y0, true]);
    await p.locator('.tb', { hasText: 'Chênh lệch' }).click({ button: 'right' }); await p.locator('.pop button.i', { hasText: 'Ẩn sheet này' }).click(); await done(); ok('ẩn sheet', (await tabs()).includes('Chênh lệch'), false); await p.click('.tb:has-text("Sheet...")'); await p.locator('.pop label', { hasText: 'Chênh lệch' }).click(); await done(); ok('hiện lại sheet', await tabs(), t0); await p.keyboard.press('Escape');
    await p.locator('.tb', { hasText: 'Tổng hợp' }).dblclick(); await p.keyboard.press('Control+a'); await p.keyboard.type('Danh sách [API]'); await p.keyboard.press('Enter'); await done(); ok('đổi tên sheet, bỏ dấu Excel không nhận', (await tabs())[1], 'Danh sách API'); await undo(); ok('hoàn tác tên sheet', await tabs(), t0);
    await p.selectOption('#lang', 'en'); await done(); await p.waitForTimeout(80); ok('file tiếng Anh', (await heads()).includes('Ghi chú'), false); await p.selectOption('#lang', 'vi'); await done(); await p.waitForTimeout(80); ok('về tiếng Việt', await heads(), h0);

    // ---- it is all kept: another page, the same draft
    const before = [await down(NOTE, 6), await heads()]; await p.reload(); await p.waitForSelector('.c'); await done(); ok('tải lại trang vẫn còn', [await down(NOTE, 6), await heads()], before);
    const p2 = await c.newPage(); await p2.goto(base + '/bang#noi-bo'); await p2.waitForSelector('.c'); await p2.locator(`.c[data-r="9"][data-k="${NOTE}"]`).click(); await p2.keyboard.type('từ trang thứ hai'); await p2.keyboard.press('Enter'); await p.waitForFunction((k) => { const e = document.querySelector(`.c[data-r="9"][data-k="${k}"]`); return e && e.textContent === 'từ trang thứ hai'; }, NOTE); ok('hai trang cùng thấy một bản', true, true); await p2.close();

    // ---- somebody changes things in Burp
    const id = (await p.evaluate(async () => (await (await fetch('/api/sheet?id=noi-bo&ver=0&have=0')).json()).table.rows[10][0]));
    await cell(10, NOTE).dblclick(); await burp('cell', 'noi-bo', id, 'NOTE', '', 'gõ trong Burp'); await p.waitForTimeout(400); ok('đang gõ thì không bị cướp ô', await p.locator('#ed').count(), 1); await p.keyboard.type('gõ trên web'); await p.keyboard.press('Enter'); await p.waitForTimeout(300);
    const v10 = await txt(10, NOTE); ok('ô vừa đổi trong Burp: hỏi, hoặc theo chữ gõ sau cùng', await p.evaluate(() => document.getElementById('dlg').open) ? (await title()).includes('vừa được sửa trong Burp') : v10 === 'gõ trên web', true); if (await p.evaluate(() => document.getElementById('dlg').open)) await main(); await done(); ok('chữ người dùng chọn được giữ', await txt(10, NOTE), 'gõ trên web');
    await burp('note', id, 'Dự án ghi khác'); await p.waitForSelector('.strip:has-text("số liệu mới")'); await p.click('.strip:has-text("số liệu mới") button'); await p.waitForSelector('.strip:has-text("Xem từng ô")'); await done(); ok('chữ của người dùng vẫn đứng đó', await txt(10, NOTE), 'gõ trên web'); await p.click('.strip:has-text("Xem từng ô") button'); ok('hỏi giữ chữ nào', [await title(), (await p.textContent('#dlg .bd')).includes('Dự án ghi khác')], ['Dự án vừa đổi ô bạn đã sửa', true]); await main(); await done(); await p.waitForTimeout(100); ok('lấy chữ của dự án', await txt(10, NOTE), 'Dự án ghi khác'); await off();

    // ---- secrets, then the file
    await cell(11, NOTE).click(); await p.keyboard.type('Hỏi linh.nguyen@example.com'); await p.keyboard.press('Enter'); await p.waitForSelector('#side .box.bad'); ok('ô có email bị gạch chân đỏ', await has(11, NOTE, 'k'), true); await p.click('#side .box.bad >> text=Tới ô đầu tiên'); await p.waitForTimeout(80); ok('tới đúng ô', await cell(11, NOTE).evaluate((e) => e.classList.contains('a')), true); await p.click('#side .box.bad >> text=Che hết'); await p.waitForSelector('#side .box:not(.bad)'); await done(); ok('che xong', (await txt(11, NOTE)).includes('linh.nguyen'), false);
    await N(3).click(); await p.click('#delR'); await done(); await p.click('#export'); await p.waitForFunction(() => document.getElementById('dlg').open); ok('hỏi trước khi xuất', (await title()).startsWith('Xuất file nội bộ'), true); await shot('web_excel_xuat'); await main(); await p.waitForSelector('.card.ok'); ok('đã tạo file', await p.textContent('.card h2'), 'Đã tạo file'); await shot('web_excel_xong');
    const [d] = await Promise.all([p.waitForEvent('download'), p.click('text=Tải về')]); ok('tải về đúng tên file', d.suggestedFilename().endsWith('.xlsx') && (await d.path()) != null, true); await p.click('text=Sửa tiếp'); await p.waitForSelector('.c'); await done(); await burp('same', 'noi-bo'); ok('file giống hệt bảng, từng sheet', true, true);
    await p.reload(); await p.waitForSelector('.c'); await done(); await p.waitForTimeout(100);

    // ---- the file for the client
    await open(base + '/bang#khach-hoi-dap'); await p.waitForFunction(() => document.getElementById('name').textContent.includes('hách')); await done(); const q0 = await heads();
    ok('ảnh hiện trong ô', await p.$$eval('.c img', (x) => x.length > 0 && x.every((i) => i.getAttribute('src').startsWith('/api/sheet-pic?'))), true); await p.waitForFunction(() => [...document.querySelectorAll('.c img')].every((i) => i.complete && i.naturalWidth > 0)); await shot('web_excel_khach');
    const inn = p.locator('#side section', { hasText: 'nội bộ' }).last().locator('input:not(:checked)').first(); await inn.click(); await p.waitForFunction(() => document.getElementById('dlg').open); ok('cột nội bộ phải hỏi trước', (await title()).startsWith('Cho khách thấy cột'), true); await off(); await done(); ok('không đồng ý thì không hiện', await heads(), q0);
    await p.locator('.c img').first().click(); await p.waitForFunction(() => { const i = document.querySelector('#dlg img'); return i && i.complete && i.naturalWidth > 0; }); await shot('web_excel_anh'); await p.locator('#dlg input[type=text]').fill('Màn giỏ hàng'); await p.locator('#dlg .ck input').uncheck(); await main(); await done(); await p.waitForTimeout(80); ok('ảnh không vào file thì mờ đi, chú thích đã đổi', [await p.locator('.c img.no').count(), await p.locator('.c img').first().getAttribute('alt')], [1, 'Màn giỏ hàng']); await undo(); await undo(); ok('hoàn tác ảnh', await p.locator('.c img.no').count(), 0);
    const Q = await p.evaluate(() => +document.querySelector('.c:not(.lock)').dataset.k); await cell(0, Q).click(); await p.keyboard.type('Gọi admin@example.com'); await p.keyboard.press('Enter'); await p.waitForSelector('#side .box.bad'); await p.click('#export'); await p.waitForFunction(() => document.getElementById('dlg').open); ok('còn email thì không cho xuất cho khách', await title(), 'Chưa xuất được file gửi khách'); await shot('web_excel_chan'); await main(); await p.waitForSelector('#side .box:not(.bad)'); await done(); await undo(); await undo();
    await p.click('#export'); await p.waitForFunction(() => document.getElementById('dlg').open); await main(); await p.waitForSelector('.card.ok'); ok('file khách: chỉ còn tải về hoặc làm file khác', [await p.locator('text=Sửa tiếp').count(), await p.locator('.card .main').textContent(), await p.locator('#view').isVisible()], [0, 'Làm file khác', false]); await p.click('.card .main'); await p.waitForSelector('#view:not([hidden])'); await p.waitForSelector('.none'); ok('câu đã gửi không hỏi lại', (await p.textContent('.none')).startsWith('Không còn câu nào chưa gửi'), true);

    // ---- colours: words can be read, light and dark
    const weak = () => p.evaluate(() => {
      const rgb = (s) => { const m = s.match(/[\d.]+/g).map(Number); return m.length < 4 ? [...m, 1] : m; }, lum = (r) => { const f = (v) => { v /= 255; return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4; }; return 0.2126 * f(r[0]) + 0.7152 * f(r[1]) + 0.0722 * f(r[2]); }, out = new Set();
      for (const e of document.querySelectorAll('body *')) {
        if (!e.offsetParent || ![...e.childNodes].some((x) => x.nodeType === 3 && x.textContent.trim())) continue;
        let g = e, bg = [0, 0, 0, 0]; while (g && bg[3] < 1) { bg = rgb(getComputedStyle(g).backgroundColor); g = g.parentElement; } if (bg[3] < 1) bg = [255, 255, 255, 1];
        const a = lum(rgb(getComputedStyle(e).color)), z = lum(bg), k = (Math.max(a, z) + 0.05) / (Math.min(a, z) + 0.05), dis = e.disabled || e.closest('[inert]'), gone = e.closest('.r.gone');
        if (k < (dis || gone ? 3 : 4.5)) out.add(e.tagName + '.' + e.className + ' ' + k.toFixed(2) + ' "' + e.textContent.slice(0, 20) + '"');
      }
      return [...out].slice(0, 12);
    });
    await open(base + '/bang#noi-bo'); await N(3).click(); ok('chữ đủ rõ, nền sáng', await weak(), []); await p.click('#more'); await p.click('.pop >> text=Nền tối'); await p.waitForTimeout(80); ok('chữ đủ rõ, nền tối', await weak(), []); await shot('web_excel_toi'); await p.click('#more'); await p.click('.pop >> text=Nền sáng');

    // ---- small windows
    await p.setViewportSize({ width: 420, height: 800 }); await p.waitForTimeout(150); ok('màn hẹp không tràn ngang', await p.evaluate(() => document.documentElement.scrollWidth > innerWidth), false); await p.click('#sideBtn'); ok('màn hẹp mở được khung cột', await p.locator('#side').isVisible(), true); await p.mouse.click(20, 400); ok('bấm ra ngoài thì đóng', await p.locator('#side').isVisible(), false);
    await p.setViewportSize({ width: 1024, height: 700 }); await p.waitForTimeout(100); ok('màn 1024 không tràn ngang', await p.evaluate(() => document.documentElement.scrollWidth > innerWidth), false); await p.setViewportSize({ width: 1440, height: 860 });

    // ---- keyboard only: the menu of a cell, a dialog
    await cell(3, PATH).click(); await p.keyboard.press('Shift+F10'); ok('menu mở bằng bàn phím và chọn được', await p.evaluate(() => document.activeElement.getAttribute('role')), 'menuitem'); await p.keyboard.press('Escape'); ok('Esc đóng menu, về lại bảng', await p.evaluate(() => document.activeElement.id), 'view');

    // ---- another workspace; then Burp goes
    await burp('leave'); await p.waitForSelector('.card:has-text("đã đóng")'); ok('nói vì sao đóng', (await p.textContent('.card p')).includes('Workspace trong Burp vừa đổi'), true); await p.click('.card .main'); await p.waitForSelector('.c'); await done(); ok('mở lại được', (await heads()).length, h0.length);
    stopped = true; await burp('stop'); await p.waitForSelector('.strip.bad'); ok('mất kết nối thì báo', (await p.textContent('.strip.bad')).startsWith('Mất kết nối với Burp'), true); await cell(0, NOTE).click(); await p.keyboard.type('không được mất'); await p.keyboard.press('Enter'); await p.waitForFunction(() => document.getElementById('dlg').open); ok('chữ vừa gõ không mất, thử lại được', [await title(), await p.textContent('#dlg .main')], ['Chưa lưu được vào Burp', 'Thử lại']);
  } catch (e) {
    bad++; console.log('DỪNG ' + e.stack.split('\n').slice(0, 14).join('\n')); console.log('trang: ' + JSON.stringify(errs) + " " + JSON.stringify(await p.evaluate(() => ({ state: document.getElementById('state').textContent, toast: document.getElementById('toast').textContent, dlg: document.getElementById('dlg').open && document.getElementById('dlg').textContent, cover: document.getElementById('cover').textContent, strips: document.getElementById('strips').textContent })).catch(() => ''))); if (pics) await p.screenshot({ path: path.join(pics, 'loi.png') }).catch(() => {});
  }
  ok('không có lỗi JavaScript', errs, []);
  await b.close();
  console.log(n + ' bước, ' + (bad ? bad + ' chỗ sai' : 'đúng hết'));
  process.exit(bad ? 1 : 0);
})();
