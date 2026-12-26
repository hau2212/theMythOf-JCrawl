// "Đặt tên trên server" in a browser: typing, pasting a column, ticks, keys, what others changed, writing after the yes in Burp, and taking it back.
// Started by WebSheetRun (test V1621WebPagesTest): node dat_ten.js <link of the page> [folder for pictures]
require('./chung')(async ({ p, ok, burp, now, to, again, look, shot, everySize }) => {
  const key = (k) => p.locator('[data-k="' + k + '"]'), wait = (ms) => p.waitForTimeout(ms || 350);
  /** A line as one sees it: [ticked, name now, new name, state]. */
  const line = (id) => p.evaluate((x) => { const r = [...document.querySelectorAll('.tbox tr')].find((t) => t.row && t.row.id === x); return r && [r.cells[0].firstChild.checked, r.cells[3].textContent, r.cells[4].textContent, r.cells[6].textContent.trim()]; }, id);
  const id = (m, path) => p.evaluate(([a, b]) => [...document.querySelectorAll('.tbox tr')].find((t) => t.row && t.row.method === a && t.row.path === b).row.id, [m, path]);
  const cell = (x) => p.locator('[data-k="dt:' + x + '"] td.edit'), row = (x) => p.locator('[data-k="dt:' + x + '"]'), input = p.locator('td.edit input'), chip = (t) => p.locator('.chip', { hasText: t });
  const focus = () => p.evaluate(() => document.activeElement.getAttribute('data-k')), names = async () => JSON.parse(await burp('names')), writes = async () => Number(await burp('writes')), asked = async () => Number(await burp('asked'));
  const send = () => p.textContent('[data-k="write"]'), order = () => p.$$eval('.tbox tbody tr', (l) => l.filter((t) => t.row).map((t) => t.row.id));
  const paste = (text) => p.evaluate((t) => { const d = new DataTransfer(); d.setData('text/plain', t); document.activeElement.dispatchEvent(new ClipboardEvent('paste', { clipboardData: d, bubbles: true, cancelable: true })); }, text);

  await everySize(['dat-ten']);
  await to('dat-ten');
  const role = await id('PATCH', '/api/v1/users/12/role'), stats = await id('GET', '/api/v1/admin/stats'), refund = await id('POST', '/api/v1/payments/refund'), cart = await id('GET', '/api/v1/cart'), order88 = await id('GET', '/api/v1/orders/88'), start = await names();
  ok('nút nói ghi bao nhiêu', (await send()).trim(), 'Ghi 7 tên'); ok('số ở menu', await p.textContent('[data-k="nav:dat-ten"] .count'), '7');
  ok('dòng chưa có tên được chọn sẵn', await line(role), [true, 'Chưa đặt', 'Quản trị > Người dùng', 'Sẽ ghi']);
  ok('dòng giống rồi thì không ghi', (await line(cart)).slice(0, 1).concat((await line(cart))[3]), [false, 'Không đổi']);
  ok('chưa có gì để hoàn tác', await key('back').isDisabled(), true);

  // typing
  await cell(role).click(); ok('bấm vào thì sửa được ngay', await input.inputValue(), 'Quản trị > Người dùng'); await p.keyboard.type('Đổi vai trò'); await p.keyboard.press('Enter'); await wait();
  ok('Enter lưu và xuống dòng dưới', [await line(role), await input.count(), await p.evaluate(() => document.activeElement.closest('tr').row.path)], [[true, 'Chưa đặt', 'Đổi vai trò', 'Sẽ ghi, bạn đã sửa'], 1, '/api/v1/admin/stats']);
  await p.keyboard.type('bỏ đi'); await p.keyboard.press('Escape'); ok('Esc bỏ chữ vừa gõ, vẫn ở dòng đó', [(await line(stats))[2], await focus()], ['Quản trị > Người dùng', 'dt:' + stats]);
  await p.keyboard.press('F2'); await p.keyboard.type('Thống kê'); await p.click('.ptitle h1'); await wait(); ok('bấm ra ngoài cũng lưu', (await line(stats))[2], 'Thống kê');
  await row(stats).focus(); await p.keyboard.press('Space'); await wait(); ok('phím cách bỏ chọn', [(await line(stats))[0], await focus(), (await send()).trim()], [false, 'dt:' + stats, 'Ghi 6 tên']); await p.keyboard.press('Space'); await wait(); ok('phím cách chọn lại', (await line(stats))[0], true);
  await p.keyboard.press('Delete'); await wait(); ok('Delete trả về tên theo nhánh', (await line(stats))[2], 'Quản trị > Người dùng'); await p.keyboard.press('Control+z'); await wait(); ok('Ctrl Z', (await line(stats))[2], 'Thống kê');
  await cell(refund).click(); await p.keyboard.type('Hoàn tiền'); await p.keyboard.press('Shift+Enter'); await wait(); ok('dòng extension chưa có vẫn đặt được', (await line(refund)).slice(2), ['Hoàn tiền', 'Sẽ ghi, bạn đã sửa, của người khác']); await p.keyboard.press('Escape');
  // typing goes on while the page reads again
  await cell(cart).click(); await p.keyboard.type('Đang gõ'); await burp('server', 's2', 'Đơn: xem'); await wait(2600); ok('đang gõ thì trang không vẽ lại', await input.inputValue(), 'Đang gõ'); await p.keyboard.press('Escape'); await wait(200); ok('gõ xong thì thấy tên mới trên server', (await line(order88))[1], 'Đơn: xem');

  // a column from Excel, in the order the lines stand in
  await p.click('[data-k="sort:Đường dẫn"]'); await wait(100); const sorted = await order(), at = 3, was3 = [];
  for (let i = 0; i < 4; i++) was3.push((await line(sorted[at + i]))[2]);
  await cell(sorted[at]).click(); await paste('Tên A\t bỏ cột này\r\n"Tên ""B"""\r\nTên C\r\n'); await wait(); const got3 = []; for (let i = 0; i < 4; i++) got3.push((await line(sorted[at + i]))[2]);
  ok('dán một cột thì vào các dòng bên dưới', got3, ['Tên A', 'Tên "B"', 'Tên C', was3[3]]);
  await key('back').click(); await wait(); ok('dán là một bước hoàn tác', [(await line(sorted[at]))[2], (await line(sorted[at + 2]))[2]], [was3[0], was3[2]]);
  await cell(role).click(); await p.keyboard.press('Control+a'); await paste('một dòng'); ok('dán một dòng thì vào ô đang gõ', await input.count(), 1); await p.keyboard.press('Escape'); await p.click('[data-k="sort:Đường dẫn"]'); await p.click('[data-k="sort:Đường dẫn"]'); await wait(100);

  // chips, search, ticks of what is shown
  await chip('Chưa chọn').click(); await wait(100); const free = (await order()).length; ok('lọc theo tình trạng', await p.textContent('[data-k="all"]'), 'Chọn thêm ' + free + ' dòng đang hiện'); await key('all').click(); await wait(); ok('chọn hết dòng đang hiện', await p.textContent('.empty b'), 'Không có dòng nào như vậy'); await key('back').click(); await wait(); ok('hoàn tác một lần là về', (await order()).length, free); await chip('Tất cả').click();
  await p.fill('#q', 'admin'); await wait(150); ok('tìm theo đường dẫn', (await order()).length, 2); await key('none').click(); await wait(); ok('chỉ bỏ chọn dòng đang hiện', (await send()).trim(), 'Ghi 6 tên'); await key('back').click(); await p.fill('#q', ''); await wait();

  // another style
  const styles = await p.$$eval('[data-k="style"] option', (l) => l.map((o) => o.value)); await p.selectOption('[data-k="style"]', styles[1]); await wait(500);
  ok('đổi kiểu thì chữ tự gõ giữ nguyên', (await line(role))[2], 'Đổi vai trò'); ok('kiểu khác thì hỏi có luôn dùng không', await key('usual').count(), 1); await key('usual').click(); await wait(); ok('đã là kiểu luôn dùng', await key('usual').count(), 0); await p.click('#toast button'); await wait(500); ok('hoàn tác kiểu luôn dùng', await key('usual').count(), 1);
  await p.selectOption('[data-k="style"]', styles[0]); await wait(500);

  // writing: asked in Burp
  await burp('says', 'open'); await key('write').click(); await p.waitForSelector('.strip.wait'); await shot('ten_cho_dong_y'); ok('đang chờ thì nút Ghi khóa', [await key('write').isDisabled(), await writes(), await look()], [true, 0, []]);
  await burp('answer', 'no'); await p.waitForSelector('.strip.wait', { state: 'detached' }); ok('không đồng ý thì không ghi gì', [await writes(), await names()], [0, { ...start, s2: 'Đơn: xem' }]);
  await burp('says', 'yes'); await burp('slow', 500); await burp('faster', stats.slice(2), 'Bình đặt trước'); const count = Number((await send()).match(/\d+/)[0]);
  await key('write').click(); await p.waitForSelector('progress'); await shot('ten_dang_ghi'); ok('đang ghi thì thấy tới đâu', /^\d+ \/ \d+ dòng, đã ghi \d+/.test(await p.textContent('.strip span')), true); ok('có gì sai lúc đang ghi', await look(), []);
  await p.waitForSelector('progress', { state: 'detached', timeout: 20000 }); await wait(); await burp('faster', '-', '');
  ok('tên đã lên server', [(await names())[role.slice(2)], (await names())[refund.slice(2)], (await names())[stats.slice(2)], await writes()], ['Đổi vai trò', 'Hoàn tiền', 'Bình đặt trước', count - 1]);
  ok('dòng người khác vừa sửa', (await line(stats)).slice(0, 3), [false, 'Bình đặt trước', 'Thống kê']); ok('dòng đã ghi', (await line(role)).slice(1), ['Đổi vai trò', 'Đổi vai trò', 'Không đổi']);
  await everySize(['dat-ten']); await to('dat-ten');

  // which side stays
  await key('theirs:' + stats).click(); await wait(600); ok('giữ của họ', [(await line(stats))[1], (await line(stats))[3]], ['Bình đặt trước', 'Chưa chọn']); ok('hết dòng phải chọn', await chip('Người khác vừa sửa').count(), 0);
  await cell(stats).click(); await p.keyboard.type('Của tui'); await p.keyboard.press('Enter'); await p.keyboard.press('Escape'); await wait(); await burp('server', stats.slice(2), 'Lại đổi'); await again(); await wait(1500); ok('tên đổi trong lúc nháp thì phải chọn', (await line(stats))[3].startsWith('Người khác vừa sửa'), true);
  await key('mine:' + stats).click(); await wait(); ok('ghi của tôi', (await line(stats)).slice(0, 3), [true, 'Lại đổi', 'Của tui']); const q = await asked(); await key('write').click(); await p.waitForFunction(() => document.querySelector('.strip') && !document.querySelector('.strip.wait,progress') && /1 dòng|1 \/ 1/.test(document.querySelector('.strip').textContent), null, { timeout: 8000 }).catch(() => {}); await wait(800); ok('đã ghi của tôi, có hỏi', [(await names())[stats.slice(2)], await asked() - q], ['Của tui', 1]);

  // back
  await key('takeBack').click(); await p.waitForTimeout(1800); ok('hoàn tác lần ghi', (await names())[stats.slice(2)], 'Lại đổi'); await key('hide').click(); await wait(); ok('cất được dòng báo', await p.locator('.strip').count(), 0);

  // a round of thousands
  await burp('slow', 1); await burp('many', 3000); await again(); await p.waitForFunction(() => document.querySelector('.pfoot span').textContent.includes('3.015'), null, { timeout: 8000 });
  ok('chỉ vẽ phần đang thấy', await p.locator('.tbox tbody tr').count() < 200, true); await p.click('[data-k="sort:Đường dẫn"]'); await wait(200); const big = await p.evaluate(() => document.querySelector('.tbox').rows.slice(0, 1000).map((r) => r.id));
  await cell(big[0]).click(); const t = Date.now(); await paste(Array.from({ length: 1000 }, (_, i) => 'Dán ' + i).join('\n')); await p.waitForFunction(() => document.querySelector('.tbox').rows[999].name === 'Dán 999', null, { timeout: 8000 }); const ms = Date.now() - t; ok('dán 1.000 tên trong 3 giây (' + ms + ' ms)', ms < 3000, true);
  await p.evaluate(() => { const b = document.querySelector('.tbox'); b.scrollTop = 600 * 30; b.fill(); }); await wait(100); await cell(big[610]).click(); await p.keyboard.type('Giữa bảng'); await p.keyboard.press('Enter'); await wait(500); ok('ở giữa bảng cũng xuống đúng dòng', [(await line(big[610]))[2], await p.evaluate(() => document.activeElement.closest('tr').row.id)], ['Giữa bảng', big[611]]); await p.keyboard.press('Escape');
  await shot('ten_nhieu_dong'); ok('không có token', (await p.content()).includes('synthetic-token'), false);
});
