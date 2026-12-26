// The pages of WCrawl in a browser: every page opens, says what the extension says, nothing is cut, too small or too pale; the buttons do what they say.
// Started by WebSheetRun (test V1621WebPagesTest): node trang_web.js <link of the page> [folder for pictures]
const PAGES = ['tong-quan', 'api', 'api/1', 'nhanh', 'phan-quyen', 'vai-tro', 'cho-xu-ly', 'loi', 'excel', 'server', 'cai-dat', 'nhat-ky'];

require('./chung')(async ({ p, ok, burp, now, to, again, look, shot, everySize }) => {
  const nav = async (id) => { const e = p.locator('#nav a[href="#/' + id + '"] .count'); return await e.count() ? Number((await e.textContent()).replace(/\D/g, '')) : 0; };
  // every page, light and dark, wide and narrow
  await everySize(PAGES, async (r, w) => { if (w === 1440 && r !== 'nhat-ky') ok(r + ': bảng không phải cuộn ngang', await p.$$eval('.tbox', (l) => l.filter((e) => e.scrollWidth > e.clientWidth + 1).length), 0); });

  // the same numbers as in Burp
  await to('tong-quan'); await again();
  let x = await now();
  const kpis = () => p.$$eval('.kpi', (l) => Object.fromEntries(l.map((e) => [e.querySelector('.l').textContent, e.querySelector('.v').textContent])));
  let k = await kpis();
  ok('số API', Number(k.API), x.api); ok('ô cần xem', Number(k['Ô cần xem']), x.matrix); ok('lỗi', Number(k['Lỗi đang mở']), x.bugs);
  ok('câu tổng', await p.textContent('.lead'), x.total);
  for (const [id, w] of [['api', x.api], ['phan-quyen', x.matrix], ['cho-xu-ly', x.inbox], ['loi', x.bugs], ['vai-tro', x.roles]]) ok('số ở menu ' + id, await nav(id), w);

  // a new API shows by itself, and nothing one does is taken away meanwhile
  await to('api/3'); await p.waitForSelector('.aside pre');
  await p.evaluate(() => { document.querySelector('.aside .scroll').scrollTop = 260; });
  await p.click('th button:has-text("Đường dẫn")'); await p.waitForTimeout(50);
  const first = () => p.$$eval('tbody tr:not(.gap)', (l) => l.map((e) => e.children[2].textContent));
  let rows = await first(); ok('xếp theo đường dẫn', rows, [...rows].sort((a, z) => a.replace(/^(Mới|Trùng) /, '').localeCompare(z.replace(/^(Mới|Trùng) /, ''), 'vi', { numeric: true })));
  await burp('cap', 'Cửa hàng > Giỏ hàng', 'GET', '/api/v1/aaa-moi');
  await p.waitForFunction(() => document.querySelector('tbody').textContent.includes('aaa-moi'), null, { timeout: 6000 });
  ok('API mới đứng đúng chỗ khi đang xếp', (await first())[0].includes('aaa-moi'), true);
  ok('khung bên phải không nhảy', await p.evaluate(() => document.querySelector('.aside .scroll').scrollTop), 260);
  await p.click('th button:has-text("Đường dẫn")'); await p.waitForTimeout(50); ok('xếp ngược', (await first()).at(-1).includes('aaa-moi'), true);
  await p.click('th button:has-text("Đường dẫn")'); await p.waitForTimeout(50);
  // text that is being marked stays marked
  await p.evaluate(() => { const r = document.createRange(); r.selectNodeContents(document.querySelector('.aside .big')); getSelection().removeAllRanges(); getSelection().addRange(r); });
  const marked = await p.evaluate(() => String(getSelection()));
  await burp('cap', 'Cửa hàng > Giỏ hàng', 'GET', '/api/v1/bbb-moi'); await p.waitForTimeout(2600);
  ok('chữ đang bôi còn nguyên', await p.evaluate(() => String(getSelection())), marked);
  ok('số ở menu vẫn mới', await nav('api'), (await now()).api);
  await p.evaluate(() => getSelection().removeAllRanges());
  await p.waitForFunction(() => document.querySelector('tbody').textContent.includes('bbb-moi'));

  // keys, finding, filters
  await p.keyboard.press('Escape'); await p.waitForFunction(() => !document.querySelector('.aside')); ok('Esc đóng khung', new URL(p.url()).hash, '#/api');
  await p.locator('tbody tr:not(.gap)').first().focus(); await p.keyboard.press('ArrowDown'); await p.keyboard.press('ArrowDown');
  const at = await p.evaluate(() => document.activeElement.at); ok('mũi tên xuống', at, 2);
  await p.keyboard.press('Enter'); await p.waitForSelector('.aside dl'); ok('Enter mở API', await p.locator('tr.sel').count(), 1);
  await p.keyboard.press('Escape');
  await p.keyboard.press('Control+f'); await p.keyboard.type('orders'); await p.waitForTimeout(60);
  ok('tìm', (await first()).every((t) => t.includes('orders')), true); ok('nói đang hiện mấy dòng', /^Đang hiện \d+ trong \d+ API$/.test(await p.textContent('.pfoot span')), true);
  await p.fill('#q', 'khong-co-dau'); await p.waitForTimeout(60); ok('không thấy thì nói', await p.textContent('.empty b'), 'Không có dòng nào khớp');
  await p.click('text=Bỏ tìm'); await p.waitForTimeout(60); ok('bỏ tìm', (await first()).length > 5, true);
  for (const e of await p.$$eval('.tools .chip', (l) => l.map((y) => y.textContent.replace(/[\d.]+$/, '')))) {
    const ch = p.locator('.tools .chip', { hasText: e }).first(); await ch.click(); await p.waitForTimeout(40);
    ok('lọc ' + e + ': số ở nút là số dòng', await p.locator('tbody tr:not(.gap)').count(), Number((await ch.locator('b').textContent()).replace(/\D/g, '')));
  }
  await to('nhanh'); const top = p.locator('tbody tr', { hasText: 'Cửa hàng' }).first(), of = Number(await top.locator('td').nth(1).textContent()); ok('nhánh cha có dòng, đếm cả con', of > 5, true); await top.click(); await p.waitForSelector('text=Nhánh: Cửa hàng');
  ok('nhánh gồm cả nhánh con', await p.locator('tbody tr:not(.gap)').count(), of);
  await p.click('text=Nhánh: Cửa hàng'); await p.waitForTimeout(60);
  await to('server'); for (const e of await p.$$eval('.tools .chip', (l) => l.map((y) => y.textContent.replace(/[\d.]+$/, '')))) {
    const ch = p.locator('.tools .chip', { hasText: e }).first(); await ch.click(); await p.waitForTimeout(40);
    ok('Server, ' + e, await p.locator('tbody tr:not(.gap)').count(), Number((await ch.locator('b').textContent()).replace(/\D/g, '')));
  }

  // a request that waits: the four buttons, what is open stays open, the time runs
  const ids = []; for (const a of [['POST', '/api/v1/hold/1'], ['PUT', '/api/v1/hold/2'], ['PATCH', '/api/v1/hold/3'], ['DELETE', '/api/v1/hold/4']]) ids.push(await burp('hold', ...a));
  await to('cho-xu-ly'); await p.waitForSelector('.held >> nth=3'); await shot('cho');
  const waits = (await now()).inbox; await p.waitForFunction((v) => document.querySelector('#nav a[href="#/cho-xu-ly"] .count').textContent === String(v), waits); ok('số ở menu gồm request đang chờ', waits >= 4, true);
  ok('thanh trên báo có request chờ', await p.textContent('#heldText'), '4 request chờ bạn');
  ok('đếm ngược', /^còn \d+:\d\d$/.test(await p.textContent('.held [data-until]')), true);
  await p.locator('.held summary').nth(1).click(); ok('token được che', /synthetic\.jwt/.test(await p.textContent('.held:nth-of-type(2) pre')), false);
  ok('đang chờ', await look(), []);
  const press = async (i, label) => { await p.locator('.held', { hasText: '/hold/' + i }).getByRole('button', { name: label, exact: true }).click(); await p.waitForFunction((t) => ![...document.querySelectorAll('.held')].some((e) => e.textContent.includes(t)), '/hold/' + i); };
  await press(1, 'Gửi tới site'); ok('phần đang mở còn mở', await p.locator('.held', { hasText: '/hold/2' }).locator('details').evaluate((e) => e.open), true);
  ok('nói đã làm gì', (await p.textContent('#toast')).startsWith('Đã gửi POST /api/v1/hold/1 tới site'), true);
  await press(2, 'Gửi riêng'); await press(3, 'Giữ trên cây'); await press(4, 'Hủy request'); ok('không còn request nào chờ', (await now()).held, 0);

  // what "Tự đẩy" asks
  await burp('ask', 'GET', '/api/v1/hoi/1'); await burp('ask', 'GET', '/api/v1/hoi/2'); await again();
  const line = (t) => p.locator('.li', { hasText: t }); await line('/hoi/1').waitFor();
  await line('/hoi/1').getByRole('button', { name: 'Bỏ', exact: true }).click(); await line('/hoi/1').waitFor({ state: 'detached' }); ok('bỏ một dòng', (await now()).push, 1);
  await p.click('#toast button'); await line('/hoi/1').waitFor(); ok('hoàn tác thì hỏi lại', (await now()).push, 2);
  await p.check('text=Nhớ cho các API này'); await p.click('text=Bỏ 2 request'); await line('/hoi/2').waitFor({ state: 'detached' }); ok('nhớ là không đẩy', (await now()).never, 2);
  await p.click('#toast button'); await line('/hoi/2').waitFor(); ok('hoàn tác thì quên', (await now()).never, 0); await p.click('text=Bỏ 2 request'); await line('/hoi/2').waitFor({ state: 'detached' });

  // the switch above, the menu, the theme, opening things in Burp
  const was = (await now()).capture; await p.click('#capBtn'); await p.waitForFunction((v) => document.getElementById('capBtn').getAttribute('aria-checked') === String(v), !was); ok('bật tắt bắt', (await now()).capture, !was); await p.click('#capBtn'); await p.waitForFunction((v) => document.getElementById('capBtn').getAttribute('aria-checked') === String(v), was);
  await p.click('#slimBtn'); await p.waitForTimeout(100); ok('menu còn icon', await p.evaluate(() => document.getElementById('side').offsetWidth), 49); ok('icon có tên khi rê chuột', await p.getAttribute('#nav a[href="#/api"]', 'title'), 'Bảng API (' + (await now()).api + ')'); ok('menu thu gọn chỉ giữ số đang chờ', await p.locator('#nav .count').count(), await p.locator('#nav .count.hot').count()); await shot('menu_gon');
  await p.reload(); await p.waitForSelector('.page'); ok('nhớ menu thu gọn', await p.evaluate(() => document.getElementById('side').offsetWidth), 49); await p.click('#slimBtn');
  await to('vai-tro'); await p.click('text=Sửa trong Burp'); await p.waitForSelector('#toast.show'); ok('mở trang trong Burp', await p.textContent('#toast span'), 'Đã mở trong Burp');
  await to('api/1'); await p.click('.aside >> text=Mở trong Burp'); await p.waitForTimeout(300); ok('mở API trong Burp', await p.textContent('#toast span'), 'Đã mở trong Burp');
  await to('api/99999'); await p.waitForSelector('text=Không còn API này');

  // nothing new = nothing sent
  await to('api'); const got = []; p.on('response', (r) => { if (r.url().includes('/api/')) got.push(r.status()); });
  await p.waitForTimeout(4600); ok('không đổi thì không gửi lại', [got.length >= 4, got.every((s) => s === 304)], [true, true]);

  // Burp goes away and is said to be away
  await burp('stop'); await p.waitForSelector('#banner:not([hidden])', { timeout: 9000 }); ok('mất kết nối thì nói', /Mất kết nối với Burp/.test(await p.textContent('#banner')), true); ok('dữ liệu cũ còn đó', await p.locator('tbody tr').count() > 3, true); await shot('mat_ket_noi');
  await p.click('#capBtn'); await p.waitForSelector('#toast.bad'); ok('nói là chưa làm', /chưa làm gì cả/.test(await p.textContent('#toast')), true);
});
