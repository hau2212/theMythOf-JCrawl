// The pages of WCrawl in a browser: every page opens, says what the extension says, nothing is cut, too small or too pale; the buttons do what they say.
// Started by WebSheetRun (test V1621WebPagesTest): node trang_web.js <link of the page> [folder for pictures]
const { chromium } = require('playwright');
const path = require('path'), readline = require('readline');
const [, , url, pics] = process.argv;
const waiting = [];
readline.createInterface({ input: process.stdin }).on('line', (l) => waiting.shift()(l));
const burp = (...a) => new Promise((ok, no) => { waiting.push((l) => (l.startsWith('!') ? no(new Error('Burp: ' + a.join(' ') + ': ' + l)) : ok(l))); process.stdout.write('@' + a.join('\t') + '\n'); });
const PAGES = ['tong-quan', 'api', 'api/1', 'nhanh', 'phan-quyen', 'vai-tro', 'cho-xu-ly', 'loi', 'excel', 'server', 'cai-dat', 'nhat-ky'];

(async () => {
  const b = await chromium.launch(), c = await b.newContext({ viewport: { width: 1440, height: 860 }, deviceScaleFactor: pics ? 2 : 1, colorScheme: 'light' }), p = await c.newPage();
  let bad = 0, n = 0;
  const errs = [], ok = (name, v, w) => { n++; if (JSON.stringify(v) !== JSON.stringify(w)) { bad++; console.log('SAI  ' + name + ': có ' + JSON.stringify(v) + ', cần ' + JSON.stringify(w)); } };
  p.setDefaultTimeout(6000);
  p.on('pageerror', (e) => errs.push(e.stack));
  p.on('console', (m) => { if (m.type() === 'error' && !/Failed to load resource/.test(m.text())) errs.push(m.text()); });
  const now = async () => JSON.parse(await burp('now')), settled = () => p.waitForFunction(() => !document.querySelector('#main [role=status]') && document.querySelector('#main').children.length > 0);
  const to = async (h) => { await p.evaluate((x) => { location.hash = '#/' + x; }, h); await p.waitForTimeout(30); await settled(); await p.waitForTimeout(60); };
  const again = () => p.evaluate(() => WCrawl.refresh(true)), num = async (s) => Number((await p.textContent(s)).replace(/\D/g, ''));
  const nav = async (id) => { const e = p.locator('#nav a[href="#/' + id + '"] .count'); return await e.count() ? Number((await e.textContent()).replace(/\D/g, '')) : 0; };
  /** What is wrong with what one sees: text cut without a tip, too small, too pale; things on top of each other or outside the window. */
  const look = () => p.evaluate(() => {
    const out = [], lum = (c) => { const f = c.map((v) => { v /= 255; return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4; }); return 0.2126 * f[0] + 0.7152 * f[1] + 0.0722 * f[2]; };
    const rgb = (s) => { const m = s.match(/[\d.]+/g).map(Number); return { c: m.slice(0, 3), a: m.length > 3 ? m[3] : 1 }; };
    const under = (e) => { for (; e; e = e.parentElement) { const x = rgb(getComputedStyle(e).backgroundColor); if (x.a > 0.99) return x.c; } return [255, 255, 255]; };
    for (const e of document.querySelectorAll('.wc *')) {
      if (!e.checkVisibility({ visibilityProperty: true }) || e.closest('.sr,svg,select')) continue;
      const own = [...e.childNodes].filter((x) => x.nodeType === 3).map((x) => x.data).join('').trim(), s = getComputedStyle(e), r = e.getBoundingClientRect();
      if (!own || !r.width) continue;
      const say = (w) => out.push(w + ': ' + own.slice(0, 40));
      if (parseFloat(s.fontSize) < 12) say('chữ nhỏ ' + s.fontSize);
      if (!e.closest(':disabled')) {
        const a = lum(rgb(s.color).c), z = lum(under(e)), k = (Math.max(a, z) + 0.05) / (Math.min(a, z) + 0.05);
        if (k < 4.5) say('chữ nhạt ' + k.toFixed(2));
      }
      const cut = e.scrollWidth > e.clientWidth + 1 && s.overflowX !== 'visible' && s.display !== 'inline';
      if (cut && !e.closest('pre') && !e.closest('[title]')) say('chữ bị cắt mà không có chú thích');
      if (!e.closest('.tbox,.scroll,pre') && (r.right > innerWidth + 1 || r.left < -1)) say('ra ngoài màn');
    }
    if (document.documentElement.scrollWidth > innerWidth) out.push('trang cuộn ngang');
    const all = document.querySelector('.wc').textContent;
    for (const w of ['undefined', 'null', 'NaN', '[object', '#1 ', 'Ghi API', 'Cho qua', 'Để sau', 'Status', 'Path']) if (all.includes(w)) out.push('có chữ "' + w + '"');
    return [...new Set(out)];
  });
  const shot = async (name) => { if (pics) await p.screenshot({ path: path.join(pics, name + '.png') }); };

  try {
    await p.goto(url); await p.waitForSelector('.kpi'); await p.evaluate(() => document.fonts.ready);

    // every page, light and dark, wide and narrow
    for (const [w, h, dark] of [[1440, 860, false], [1100, 720, true], [400, 800, false]]) {
      await p.setViewportSize({ width: w, height: h });
      if (dark !== await p.evaluate(() => document.documentElement.classList.contains('dark'))) await p.evaluate(() => document.getElementById('themeBtn').click());
      await p.waitForTimeout(200);
      for (const r of PAGES) {
        await to(r);
        ok(r + ' ' + w + (dark ? ' tối' : ''), await look(), []);
        if (w === 1440 && r !== 'nhat-ky') ok(r + ': bảng không phải cuộn ngang', await p.$$eval('.tbox', (l) => l.filter((e) => e.scrollWidth > e.clientWidth + 1).length), 0);
        await shot(w + (dark ? '_toi_' : '_') + r.replace('/', '_'));
      }
    }
    await p.setViewportSize({ width: 1440, height: 860 }); await p.waitForTimeout(200);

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
    await press(2, 'Gửi riêng'); await press(3, 'Lưu nháp'); await press(4, 'Hủy request'); ok('không còn request nào chờ', (await now()).held, 0);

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
  } catch (e) { bad++; console.log('SAI  ' + e.stack); await shot('hong').catch(() => {}); }
  ok('trang không có lỗi', errs, []);
  await b.close();
  console.log(n + ' điều đã xem, ' + bad + ' sai');
  process.exit(bad ? 1 : 0);
})();
