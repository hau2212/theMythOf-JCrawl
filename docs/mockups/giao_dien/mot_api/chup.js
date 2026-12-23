// node docs/mockups/giao_dien/mot_api/chup.js : draws the pictures of docs/NHAN_DIEN_API_PLAN.md from the clickable model, and checks cut or weak text
const { chromium } = require('playwright'); const path = require('path');
const check = () => {
  const out = [], rgb = c => (c.match(/[\d.]+/g) || []).map(Number), lum = c => c.slice(0, 3).map(v => (v /= 255) <= .03928 ? v / 12.92 : ((v + .055) / 1.055) ** 2.4).reduce((a, v, i) => a + v * [.2126, .7152, .0722][i], 0);
  document.querySelectorAll('.win *').forEach(e => {
    const s = getComputedStyle(e);
    if (e.clientWidth && s.display !== 'inline' && !e.classList.contains('el') && !/auto|scroll/.test(s.overflowY) && e.scrollWidth > e.clientWidth + 1) out.push('CUT ' + e.className + ' "' + e.textContent.trim().slice(0, 50) + '"');
    if (![...e.childNodes].some(n => n.nodeType === 3 && n.textContent.trim())) return;
    let b = e, bg = [0, 0, 0, 0]; while (b && (bg = rgb(getComputedStyle(b).backgroundColor), bg.length > 3 && bg[3] < 1)) b = b.parentElement;
    const f = lum(rgb(s.color)), g = lum(b ? bg : [255, 255, 255]), r = (Math.max(f, g) + .05) / (Math.min(f, g) + .05); if (r < 4.5) out.push('WEAK ' + r.toFixed(1) + ' "' + e.textContent.trim().slice(0, 40) + '"');
    if (parseFloat(s.fontSize) < 12 && !e.classList.contains('m') && e.tagName !== 'EM') out.push('SMALL ' + s.fontSize + ' "' + e.textContent.trim().slice(0, 40) + '"');
  });
  return [...new Set(out)];
};
(async () => {
  const b = await chromium.launch();
  const page = async () => { const p = await b.newPage({ viewport: { width: 1480, height: 860 }, deviceScaleFactor: 2 }); await p.goto('file://' + path.join(__dirname, 'mot_api.html')); await p.evaluate(() => document.fonts.ready); await p.waitForTimeout(250); return p; };
  const shot = async (n, f) => { const p = await page(); await f(p, (x, v) => p.click(`[data-a=${x}]${v == null ? '' : `[data-v="${v}"]`}`)); await p.mouse.move(2, 2); (await p.evaluate(check)).forEach(x => console.log(n, x)); await p.locator('.win').screenshot({ path: path.join(__dirname, '../../../images/gd_mot_api_' + n + '.png') }); await p.close(); };
  await Promise.all([
    shot('truoc', async () => {}),
    shot('danh_dau', async (p, a) => { await a('mark'); for (const i of [1, 3, 5]) await p.click(`#path .sg[data-i="${i}"]`); }),
    shot('ten', async (p, a) => { await a('ask'); await a('save'); await a('ask'); }),
    shot('gop_xong', async (p, a) => { await a('ask'); await a('save'); }),
    shot('mau', async (p, a) => { await a('ask'); await a('save'); await a('ask'); await a('save'); await a('marks'); }),
    shot('history', async (p, a) => { await a('row', 'DELETE /api/orders/{id}'); await a('ok'); await p.locator('.hl [data-a=pick]', { hasText: '/orders/1001' }).click(); }),
    shot('day', async (p, a) => { await a('row', 'DELETE /api/orders/{id}'); await a('ok'); await p.locator('.hl [data-a=pick]', { hasText: '/orders/1001' }).click(); await a('push'); }),
    shot('ban_cu', async (p, a) => { await a('row', 'DELETE /api/orders/{id}'); await a('ok'); await p.locator('.hl [data-a=pick]', { hasText: '/orders/1001' }).click(); await a('use'); await a('tab', 'old'); }),
  ]); await b.close();
})();
