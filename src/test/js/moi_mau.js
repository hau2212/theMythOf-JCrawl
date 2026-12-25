// The page "Bảng Excel" with every design there is: each sheet opens, says what it has, one cell is typed into, and the file is what the page shows.
// Started by WebSheetRun (test V1619WebBrowserTest): node moi_mau.js <link of the page> [folder for pictures]
const { chromium } = require('playwright');
const path = require('path'), readline = require('readline');
const [, , url, pics] = process.argv;
const waiting = [];
readline.createInterface({ input: process.stdin }).on('line', (l) => waiting.shift()(l));
const burp = (...a) => new Promise((ok, no) => { waiting.push((l) => (l.startsWith('!') ? no(new Error('Burp: ' + a.join(' ') + ': ' + l)) : ok(l))); process.stdout.write('@' + a.join('\t') + '\n'); });
const DESIGNS = (process.env.DESIGNS || 'noi-bo noi-bo-hoi-dap khach-hoi-dap khach-bao-cao api-va-file-chuan phan-quyen loi round-server doi-chieu danh-sach-day danh-sach-dang-xem cuoi-ngay tat-ca').split(' ');

(async () => {
  const b = await chromium.launch(), c = await b.newContext({ viewport: { width: 1440, height: 860 }, deviceScaleFactor: pics ? 2 : 1, colorScheme: 'light' }), p = await c.newPage();
  let bad = 0, n = 0, sheets = 0, typed = 0, empty = 0;
  const errs = [], ok = (name, v, w) => { n++; if (JSON.stringify(v) !== JSON.stringify(w)) { bad++; console.log('SAI  ' + name + ': có ' + JSON.stringify(v) + ', cần ' + JSON.stringify(w)); } };
  p.setDefaultTimeout(8000);
  p.on('pageerror', (e) => errs.push(e.stack)); p.on('console', (m) => { if (m.type() === 'error') errs.push(m.text()); });
  const saved = () => p.waitForFunction(() => document.getElementById('view').getAttribute('aria-busy') === 'false'), done = async () => { await p.waitForTimeout(40); await saved(); };
  const tabs = () => p.$$eval('#tabs .tb', (x) => x.map((e) => e.textContent));
  const cut = () => p.evaluate(() => [...document.querySelectorAll('.bar button,.bar select,.ck label,.kv *,.tb,.st *,.strip span')].filter((e) => e.offsetParent && e.scrollWidth > e.clientWidth + 1 && getComputedStyle(e).display !== 'inline').map((e) => e.textContent));

  /** Every sheet of the file that is open. */
  const walk = async (d, type) => {
    const all = await tabs();
    ok(d + ': có sheet', all.length > 0, true);
    ok(d + ': không hai sheet trùng tên', new Set(all.map((x) => x.toLowerCase())).size, all.length);
    for (let i = 0; i < all.length; i++) {
      const at = d + ' > ' + all[i];
      await p.locator('#tabs .tb').nth(i).click();
      await p.waitForFunction((k) => [...document.querySelectorAll('#tabs .tb')].findIndex((e) => e.classList.contains('on')) === k, i); await done();
      sheets++;
      ok(at + ': có ô để xem, hoặc nói là chưa có dòng nào', await p.locator('.c').count() > 0 || /chưa có dòng nào/.test(await p.textContent('#view')), true); if (!await p.locator('.c').count()) empty++;
      ok(at + ': không chữ nào bị cắt', await cut(), []);
      ok(at + ': không lộ chỗ trống của bản dịch', await p.evaluate(() => [...document.querySelectorAll('.t span,.c,.tb')].map((e) => e.textContent).filter((t) => /\{\d\}|^(col|sheet|say)\.[A-Za-z_]|undefined|\[object/.test(t))), []);
      ok(at + ': đầu mục đọc được hết', await p.$$eval('.c.g-title', (l) => l.filter((e) => e.scrollWidth > e.clientWidth + 1 && getComputedStyle(e).overflowX !== 'visible').map((e) => e.textContent)), []);
      if (!type || await p.isDisabled('#insR')) continue;
      const free = p.locator('.c:not(.lock)').first(); if (!await free.count()) continue;
      const [r, k] = await free.evaluate((e) => [e.dataset.r, e.dataset.k]), here = p.locator(`.c[data-r="${r}"][data-k="${k}"]`), was = await here.textContent();
      await here.click(); await p.keyboard.type('Thử ô này'); await p.keyboard.press('Enter'); await done();
      ok(at + ': sửa được ô', await here.textContent(), 'Thử ô này');
      await p.locator('#view').focus(); await p.keyboard.press('Control+z'); await done();
      ok(at + ': hoàn tác được', await here.textContent(), was); typed++;
    }
  };
  const make = async (d) => {
    await p.click('#export'); await p.waitForFunction(() => document.getElementById('dlg').open);
    const t = await p.textContent('#dlg h3');
    if (!t.startsWith('Xuất file')) { ok(d + ': xuất được', t, 'Xuất file...'); await p.keyboard.press('Escape'); return; }
    await p.click('#dlg .main'); await p.waitForSelector('.card.ok');
    if (await p.locator('.card .main', { hasText: 'Làm file khác' }).count()) { ok(d + ': file cho khách đã khóa', d.startsWith('khach-'), true); return; }
    await p.click('text=Sửa tiếp'); await p.waitForFunction(() => !document.getElementById('view').hidden && document.querySelector('#head').children.length); await done(); await burp('same', d);
  };

  try {
    await p.goto(url); await p.waitForSelector('.c,#cover:not([hidden])'); await p.evaluate(() => document.fonts.ready);
    const base = new URL(p.url()).origin;
    for (const d of DESIGNS) {
      await p.goto('about:blank'); await p.goto(base + '/bang#' + d);
      const what = await p.waitForFunction(() => { const e = document.getElementById('cover'); return !e.hidden ? !/Đang đọc/.test(e.textContent) && e.textContent.trim() ? { no: e.textContent } : false : document.querySelector('.c') || /chưa có dòng nào/.test(document.getElementById('view').textContent) ? { no: '' } : false; }).then((h) => h.jsonValue()).then((x) => x.no);
      if (what) { console.log('     ' + d + ': ' + what); ok(d + ': nói rõ vì sao chưa có bảng', /\S+ \S+/.test(what), true); continue; }
      await done();
      const t0 = Date.now(); await walk(d, true);
      for (const lang of ['en', 'vi']) { await p.selectOption('#lang', lang); await done(); await p.waitForTimeout(60); if (lang === 'en') await walk(d + ' (English)', false); }
      if (pics) await p.screenshot({ path: path.join(pics, 'mau_' + d + '.png') });
      await make(d);
      if (process.env.ALL) console.log('     ' + d + ': ' + (Date.now() - t0) + ' ms');
    }

    // ---- what is new since the last file
    await p.goto('about:blank'); await p.goto(base + '/bang#noi-bo'); await p.waitForSelector('.c'); await done(); await burp('news', 'noi-bo');
    await p.waitForFunction(() => [...document.querySelectorAll('#tabs .tb')].some((e) => e.textContent === 'Có gì mới')); await done();
    ok('bật phần mới thì có thêm sheet', (await tabs()).includes('Có gì mới'), true);
    ok('nói so với lần trước', (await p.textContent('#side')).includes('So với lần trước'), true);
    if (pics) await p.screenshot({ path: path.join(pics, 'mau_phan_moi.png') });
    await make('noi-bo');
    ok('không lỗi nào trong trang', errs, []);
  } catch (e) { bad++; console.log('DỪNG ' + e.stack); if (pics) await p.screenshot({ path: path.join(pics, 'loi.png') }); console.log('trang: ' + JSON.stringify(errs) + ' ' + p.url()); }
  console.log(n + ' bước, ' + sheets + ' sheet (' + empty + ' trống), sửa thử ' + typed + ' ô, ' + (bad ? bad + ' chỗ sai' : 'đúng hết')); await b.close(); process.exit(bad ? 1 : 0);
})();
