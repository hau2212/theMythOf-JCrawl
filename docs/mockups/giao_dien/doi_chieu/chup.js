// node docs/mockups/giao_dien/doi_chieu/chup.js : draws the pictures of docs/DOI_CHIEU_PLAN.md from the clickable model, and checks cut or weak text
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
  const page = async () => { const p = await b.newPage({ viewport: { width: 1480, height: 860 }, deviceScaleFactor: 2 }); await p.goto('file://' + path.join(__dirname, 'doi_chieu.html')); await p.evaluate(() => { window.fast = 4000; return document.fonts.ready; }); await p.waitForTimeout(250); return p; };
  const shot = async (n, f) => { const p = await page(); await f(p, v => p.click(`[data-a=g][data-v=${v}]`)); await p.mouse.move(2, 2); (await p.evaluate(check)).forEach(x => console.log(n, x)); await p.locator('.win').screenshot({ path: path.join(__dirname, '../../../images/gd_doi_chieu_' + n + '.png') }); await p.close(); };
  await Promise.all([
    shot('chinh', async p => { await p.click('[data-a=chk] >> nth=0'); await p.click('[data-a=chk] >> nth=1'); }),
    shot('host', async p => { await p.click('[data-a=hosts]'); }),
    shot('day', async (p, g) => { await g('up'); await p.click('[data-a=all]'); await p.click('.bulk [data-a=push]'); }),
    shot('dang_day', async (p, g) => { await g('up'); await p.evaluate(() => { const l = DC.R.filter(r => DC.live(r) && DC.kind(r) === 'up' && !r.held && r.e.st < 400); DC.ui.push = { ids: l.map(r => r.id), i: 2 }; l.slice(0, 2).forEach(r => { r.sent = 1; }); DC.draw(); }); }),
    shot('server', async (p, g) => { await g('srv'); }),
    shot('chua_chac', async (p, g) => { await g('nghi'); }),
    shot('bo_qua', async p => { await p.click('[data-a=row] >> nth=9'); await p.click('.side [data-a=ign]'); }),
  ]); await b.close();
})();
