// What the browser checks of the pages of WCrawl have in common: the page, the talk with WebSheetRun, what is wrong with what one sees.
const { chromium } = require('playwright');
const path = require('path'), readline = require('readline');

module.exports = async (run) => {
  const [, , url, pics] = process.argv, waiting = [];
  readline.createInterface({ input: process.stdin }).on('line', (l) => waiting.shift()(l));
  /** Has the extension do something, or say something. */
  const burp = (...a) => new Promise((ok, no) => { waiting.push((l) => (l.startsWith('!') ? no(new Error('Burp: ' + a.join(' ') + ': ' + l)) : ok(l))); process.stdout.write('@' + a.join('\t') + '\n'); });
  const b = await chromium.launch(), c = await b.newContext({ viewport: { width: 1440, height: 860 }, deviceScaleFactor: pics ? 2 : 1, colorScheme: 'light' }), p = await c.newPage();
  let bad = 0, n = 0;
  const errs = [], ok = (name, v, w) => { n++; if (JSON.stringify(v) !== JSON.stringify(w)) { bad++; console.log('SAI  ' + name + ': có ' + JSON.stringify(v) + ', cần ' + JSON.stringify(w)); } };
  p.setDefaultTimeout(6000);
  p.on('pageerror', (e) => errs.push(e.stack));
  p.on('console', (m) => { if (m.type() === 'error' && !/Failed to load resource/.test(m.text())) errs.push(m.text()); });
  const now = async () => JSON.parse(await burp('now')), settled = () => p.waitForFunction(() => !document.querySelector('#main [role=status]') && document.querySelector('#main').children.length > 0);
  const to = async (h) => { await p.evaluate((x) => { location.hash = '#/' + x; }, h); await p.waitForTimeout(30); await settled(); await p.waitForTimeout(60); };
  const again = () => p.evaluate(() => WCrawl.refresh(true));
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
      if (r.width < 44 && r.height > 70 && own.length > 8) say('chữ bị bóp dọc');
      if (e.matches('.badge,.m') && e.scrollWidth > e.clientWidth + 1 && own.length < 8) say('nhãn ngắn mà bị cắt');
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
  /** Every page of the list, light and dark, wide and narrow. */
  const everySize = async (pages, more) => {
    for (const [w, h, dark] of [[1440, 860, false], [1100, 720, true], [400, 800, false]]) {
      await p.setViewportSize({ width: w, height: h });
      if (dark !== await p.evaluate(() => document.documentElement.classList.contains('dark'))) await p.evaluate(() => document.getElementById('themeBtn').click());
      await p.waitForTimeout(200);
      for (const r of pages) {
        await to(r);
        ok(r + ' ' + w + (dark ? ' tối' : ''), await look(), []);
        if (more) await more(r, w);
        await shot(w + (dark ? '_toi_' : '_') + r.replace(/\//g, '_'));
      }
    }
    await p.setViewportSize({ width: 1440, height: 860 }); await p.waitForTimeout(200);
  };

  try {
    await p.goto(url); await p.waitForSelector('.kpi'); await p.evaluate(() => document.fonts.ready);
    await run({ p, ok, burp, now, to, again, look, shot, everySize });
  } catch (e) { bad++; console.log('SAI  ' + e.stack); await shot('hong').catch(() => {}); }
  ok('trang không có lỗi', errs, []);
  await b.close();
  console.log(n + ' điều đã xem, ' + bad + ' sai');
  process.exit(bad ? 1 : 0);
};
