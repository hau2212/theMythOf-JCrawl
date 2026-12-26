// "So hai vai trò" in a browser: the lines, what is marked, keys, big answers, a bug and a question and taking them back.
// Started by WebSheetRun (test V1621WebPagesTest): node so_vai_tro.js <link of the page> [folder for pictures]
require('./chung')(async ({ p, ok, burp, now, to, again, look, shot, everySize }) => {
  const J = JSON.stringify, R = '02_Manager', N = '01_Admin', order = { id: 88, code: 'DH-0088', status: 'CANCELLED', customer: { name: 'Khách mẫu', phone: '0912345678', address: '12 Đường Mẫu' }, total: 1250000, like: { a: 1, b: 2, c: 3, d: 4, e: 5, f: 6, g: 7, h: 8 }, note: 'Giao giờ hành chính', items: [{ sku: 'AO-01', qty: 2 }, { sku: 'QU-07', qty: 1 }], token: 'SYNTHETIC-one' };
  const other = { ...order, code: 'DH-0091', customer: { ...order.customer, phone: '0912345679' }, items: order.items.slice(0, 1), extra: true, token: 'SYNTHETIC-two' };
  await burp('got', 3, '', 200, J(order)); await burp('got', 3, R, 200, J(other));
  const at = 'so/3/' + R, key = (k) => p.locator('[data-k="' + k + '"]'), tick = async (k) => { await key(k).click(); await p.waitForTimeout(350); }, texts = (i, c) => p.$$eval('.cside:nth-child(' + (i + 1) + ') .ln' + (c || ''), (l) => l.map((e) => e.querySelector('.tx').firstChild ? e.querySelector('.tx').textContent : ''));
  const tops = () => p.$$eval('.pane', (l) => l.map((e) => e.scrollTop)), hash = () => decodeURIComponent(new URL(p.url()).hash), ready = () => p.waitForFunction(() => document.querySelectorAll('.pane .ln').length > 0 && ![...document.querySelectorAll('.pane .tx')].some((e) => e.textContent === '...'));

  await everySize(['so', at, 'so/3/' + N]);

  // the lines
  await to(at); await ready();
  const left = await texts(0), right = await texts(1);
  ok('hai bên cùng số dòng', left.length, right.length);
  ok('chỗ khác được tô, bên trái', (await texts(0, '.df')).map((s) => s.trim()), ['"code": "DH-0088",', '"phone": "***"', '{', '"qty": 1,', '"sku": "QU-07"', '}', '"token": "[đã che]",']);
  ok('chỗ khác được tô, bên phải', (await texts(1, '.df')).map((s) => s.trim()), ['"code": "DH-0091",', '"phone": "***"  khác ở phần bị che', '"extra": true,', '"token": "[đã che]",  khác ở phần bị che']);
  ok('chữ khác trong dòng', await p.$$eval('.pane mark.w', (l) => l.map((e) => e.textContent)), ['88', '91']);
  ok('đếm dòng giống', /^Giống nhau \d+ \/ \d+ dòng$/.test(await p.textContent('.tools .badge')), true);
  ok('token không có trong trang', (await p.content()).includes('SYNTHETIC'), false); ok('số điện thoại không có trong trang', (await p.content()).includes('091234567'), false);
  await tick('bare'); await ready(); ok('bỏ che thì thấy số', (await texts(0)).join('').includes('0912345678'), true); ok('token vẫn che', (await p.content()).includes('SYNTHETIC'), false); await tick('bare'); await ready();

  // from place to place
  const spot = () => p.textContent('#spotNo'), all = Number((await spot()).match(/\d+$/)[0]);
  await p.keyboard.press('F3'); ok('F3 tới chỗ đầu', await spot(), 'Chỗ khác 1 / ' + all); ok('dòng đang xem ở cả hai bên', await p.locator('.ln.at').count(), 2);
  await key('down').click(); ok('chỗ sau', await spot(), 'Chỗ khác 2 / ' + all); await key('up').click(); await key('up').click(); ok('từ chỗ đầu lùi về chỗ cuối', await spot(), 'Chỗ khác ' + all + ' / ' + all);
  await tick('only'); await ready(); ok('chỉ hiện chỗ khác: ít dòng hơn', (await texts(0)).length < left.length, true); ok('có dòng nói đã bỏ bao nhiêu', (await texts(0, '.cutout')).every((s) => /^\d+ dòng giống nhau$/.test(s)), true); ok('chỗ khác vẫn đủ', (await spot()).endsWith(' ' + all), true); await tick('only');

  // the parts
  await tick('seg:Phần so2'); await ready(); ok('gửi đi: chỉ khác token', await p.textContent('.banner.info'), 'Hai bên chỉ khác ở phần bị che: token, cookie hoặc mật khẩu.'); ok('Authorization được che', (await texts(0)).some((s) => s.includes('synthetic.jwt')), false);
  await tick('seg:Phần so1'); await ready(); ok('header', (await texts(0))[0], 'HTTP/1.1 200 X'); await tick('seg:Phần so0'); await ready();

  // other roles, the sides, other APIs
  await key('Vai trò bên phải').focus(); await p.selectOption('[data-k="Vai trò bên phải"]', '03_Auditor'); await p.waitForTimeout(300); ok('đổi vai trò', hash(), '#/so/3/03_Auditor/Tài khoản crawl'); ok('chỗ chọn giữ con trỏ', await p.evaluate(() => document.activeElement.getAttribute('data-k')), 'Vai trò bên phải');
  await key('swap').click(); await p.waitForTimeout(300); ok('đổi bên', hash(), '#/so/3/Tài khoản crawl/03_Auditor'); ok('không chọn được cùng một vai trò', await p.locator('[data-k="Vai trò bên phải"] option[value="03_Auditor"]').isDisabled(), true);
  await to('phan-quyen'); const ids = await p.evaluate(() => WCrawl.order.ids); await p.locator('.cellbtn').first().click(); await ready().catch(() => {}); ok('bấm ô ở Ma trận thì mở trang này', hash().startsWith('#/so/' + ids[0] + '/'), true);
  const which = hash().split('/')[3]; await key('go1').click(); await p.waitForTimeout(300); ok('API sau theo thứ tự ở Ma trận, vẫn vai trò đó', hash().split('/').slice(0, 4).join('/'), '#/so/' + ids[1] + '/' + which); await key('go-1').click(); await p.waitForTimeout(300); ok('API đầu thì không có API trước', await key('go-1').isDisabled(), true);
  await p.keyboard.press('Escape'); await p.waitForTimeout(100); ok('Esc về Ma trận', hash(), '#/phan-quyen');
  await to('so'); ok('mở từ menu thì xem lại được', await p.locator('text=Xem lại API ' + ids[0]).count(), 1);

  // a role that never called it
  await to('so/3/' + N); ok('chưa gọi thì nói', await p.textContent('.cside .empty b'), 'Vai trò này chưa gọi API này'); ok('không có số dòng giống nhau khi chưa có gì để so', await p.locator('.tools .badge').count(), 0);
  await to('so/99999/' + R); ok('API không còn', await p.textContent('.empty b'), 'Không còn API này');

  // sent again in Burp: shown by itself
  await to(at); await ready(); await burp('got', 3, R, 200, J(order)); await p.waitForFunction(() => document.querySelector('.tools .badge').textContent === 'Giống hệt nhau', null, { timeout: 6000 }); ok('gửi lại thì tự cập nhật', await p.locator('.ln.df').count(), 0);
  await tick('only'); ok('không có chỗ khác thì nói', await p.textContent('.cside .empty b'), 'Hai bên giống hệt nhau'); await tick('only'); await burp('got', 3, R, 200, J(other)); await p.waitForFunction(() => document.querySelectorAll('.ln.df').length > 0, null, { timeout: 6000 });

  // a bug and a question, and back
  const marks = async () => JSON.parse(await burp('marks', 3)), was = await marks();
  await key('bug').click(); await p.waitForSelector('#dlg[open]'); await shot('so_loi'); ok('hộp lỗi vừa màn', await p.evaluate(() => { const r = document.getElementById('dlg').getBoundingClientRect(); return r.top >= 0 && r.bottom <= innerHeight; }), true);
  await p.locator('#dlg select').nth(1).selectOption({ index: 0 }); await p.fill('#dlg textarea', 'Thấy đơn của người khác'); await p.keyboard.press('Escape'); await key('bug').click(); ok('đóng rồi mở lại vẫn còn chữ đang gõ', await p.inputValue('#dlg textarea'), 'Thấy đơn của người khác');
  await p.click('#dlg .btn.pri'); await p.waitForSelector('#dlg:not([open])', { state: 'attached' }); let m = await marks(); ok('đã có lỗi', [m.bugs.length - was.bugs.length, m.bugs.at(-1).split('|').slice(1)], [1, ['Nghiêm trọng', 'Nghi ngờ', R, 'Thấy đơn của người khác']]);
  await p.waitForSelector('.verdict >> text=Đã đánh dấu'); await p.click('#toast button'); await p.waitForTimeout(500); ok('hoàn tác lỗi', (await marks()).bugs, was.bugs);
  await key('ask').click(); await p.waitForSelector('#dlg[open]'); await shot('so_hoi'); ok('câu hỏi có sẵn', (await p.inputValue('#dlg textarea')).startsWith('Vai trò ' + R + ' có được dùng POST '), true); await p.fill('#dlg textarea', '  '); await p.click('#dlg .btn.pri'); ok('trống thì không lưu', [await p.textContent('#dlg [role=alert]'), (await marks()).asked.length], ['Câu hỏi còn trống', was.asked.length]);
  await p.fill('#dlg textarea', 'Quản lý có được hủy đơn không?'); await p.click('#dlg .btn.pri'); await p.waitForSelector('#dlg:not([open])', { state: 'attached' }); ok('đã vào Hỏi đáp', (await marks()).asked.at(-1), 'Quản lý có được hủy đơn không?'); await p.click('#toast button'); await p.waitForTimeout(500); ok('hoàn tác câu hỏi', (await marks()).asked, was.asked);

  // a big answer: 24,000 lines, only what is seen is there
  await burp('got', 5, '', 200, '#3000'); await burp('got', 5, R, 200, '#3000'); await to('so/5/' + R); await ready(); await shot('so_lon');
  ok('nhiều dòng', await p.evaluate(() => document.querySelector('.pane').scrollHeight > 400000), true); ok('chỉ vẽ phần đang thấy', await p.locator('.ln').count() < 200, true);
  await p.evaluate(() => { document.querySelector('.pane').scrollTop = 300000; }); await p.waitForTimeout(80); await ready(); const t = await tops(); ok('cuộn cùng nhau', [t[0], t[0]], t); const no = await p.$$eval('.cside', (l) => l.map((s) => s.querySelector('.no').textContent)); ok('hai bên đứng cùng dòng', no[0], no[1]);
  await key('sync').click(); await p.evaluate(() => { document.querySelector('.pane').scrollTop = 0; }); await p.waitForTimeout(100); ok('bỏ chọn thì cuộn riêng', (await tops()).map((x) => x > 0), [false, true]); await key('sync').click();
  await p.fill('#q', 'mẫu 2999'); await p.waitForFunction(() => /^Tìm thấy/.test(document.getElementById('spotNo').textContent)); await p.keyboard.press('F3'); await p.waitForTimeout(100); await ready(); ok('tìm trong cả nội dung', [await spot(), await p.$$eval('mark.f', (l) => l.map((e) => e.textContent))], ['Tìm thấy 1 / 1', ['mẫu 2999', 'mẫu 2999']]); await p.fill('#q', '');
  const got = []; await p.waitForTimeout(600); p.on('response', (r) => { if (r.url().includes('/api/compare')) got.push(r.status()); }); await p.waitForTimeout(4600); ok('không đổi thì không gửi lại', [got.length >= 1, got.every((s) => s === 304)], [true, true]);
});
