// node chup.js <thu muc anh> [ti le] [loc]: chup moi ban ve, ca cac trang thai
const { chromium } = require('playwright'), path = require('path'), fs = require('fs');
(async () => {
  const out = process.argv[2], k = +(process.argv[3] || 1), only = process.argv[4]; fs.mkdirSync(out, { recursive: true });
  const b = await chromium.launch(), idx = JSON.parse(fs.readFileSync(path.join(__dirname, 've/canvas.json')));
  const more = {
    GKTrang: { _loc: { f: 'new', at: 1 }, _cap_nhat: { up: true }, _khach_dang_mo: { up: true, busy: true, l: 2 }, _sang: { light: true } }, GKVong: { _sang: { light: true } }, GKLanDau: { _sang: { light: true } },
  };
  const shots = Object.entries(idx.boards).flatMap(([f, s]) => { const n = f.replace('.dc.html', ''); return [[n, f, s, {}], ...Object.entries(more[n] || {}).map(([x, st]) => [n + x, f, s, st])]; }).filter((x) => !only || new RegExp(only).test(x[0]));
  await Promise.all([0, 1, 2].map(async (w) => {
    for (let i = w; i < shots.length; i += 3) {
      const [n, f, s, st] = shots[i], p = await b.newPage({ viewport: { width: s.w, height: s.h }, deviceScaleFactor: k }), err = [];
      p.on('pageerror', (e) => err.push(e.message));
      await p.goto('file://' + path.join(__dirname, 've', f), { waitUntil: 'load' });
      await p.evaluate(async (o) => { if (window.__dc) window.__dc.setState(o); await document.fonts.ready; }, st);
      const bad = await p.evaluate(() => {
        const r = [], de = document.documentElement;
        if (de.scrollWidth > innerWidth + 1) r.push('tran ngang ' + de.scrollWidth); if (de.scrollHeight > innerHeight + 1) r.push('cao ' + de.scrollHeight);
        if (document.body.innerText.includes('{{')) r.push('con {{');
        for (const e of document.querySelectorAll('button,h2,h3,.todo,.ro,.nm,.pg,.chip,.dest')) { const q = e.getBoundingClientRect(); if (q.width && e.scrollWidth > e.clientWidth + 1 && getComputedStyle(e).display !== 'inline' && !e.querySelector('.tip')) r.push('cat: ' + e.className + ' ' + e.textContent.trim().slice(0, 40)); }
        return [...new Set(r)].slice(0, 12);
      });
      await p.screenshot({ path: path.join(out, n + '.png') });
      if (err.length || bad.length) console.log(n, err.join(' | '), bad.join(' ; '));
      await p.close();
    }
  }));
  await b.close(); console.log('chup', shots.length);
})();
