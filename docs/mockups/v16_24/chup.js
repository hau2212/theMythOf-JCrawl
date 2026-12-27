// node chup.js <thu muc anh> [ti le] [loc]: chup moi ban ve, ca cac trang thai
const { chromium } = require('playwright'), path = require('path'), fs = require('fs');
(async () => {
  const out = process.argv[2], k = +(process.argv[3] || 1), only = process.argv[4]; fs.mkdirSync(out, { recursive: true });
  const b = await chromium.launch(), idx = JSON.parse(fs.readFileSync(path.join(__dirname, 've/canvas.json')));
  const more = {
    V24TheoNhanh: { _sang: { light: true }, _loc: { f: 'unsent' }, _dai_hep: { slim: true }, _ban: { busy: true, at: 5 }, _phong_to: { max: true }, _response: { w: 2 } },
    V24TienDo: { _sang: { light: true } }, V24Khung1: { _request: { w: 0 }, _response: { w: 2 }, _tren_duoi: { lay: 1 }, _sang: { light: true } },
    V24Khung2: { _response: { w: 2 } }, V24Khung3: { _request: { w: 0 }, _response: { w: 2 } },
  };
  const shots = Object.entries(idx.boards).flatMap(([f, s]) => { const n = f.replace('.dc.html', ''); return [[n, f, s, {}], ...Object.entries(more[n] || {}).map(([x, st]) => [n + x, f, s, st])]; }).filter((x) => !only || new RegExp(only).test(x[0]));
  await Promise.all([0, 1, 2].map(async (w) => {
    for (let i = w; i < shots.length; i += 3) {
      const [n, f, s, st] = shots[i], p = await b.newPage({ viewport: { width: s.w, height: s.h }, deviceScaleFactor: k }), err = [];
      p.on('pageerror', (e) => err.push(e.message));
      await p.goto('file://' + path.join(__dirname, 've', f), { waitUntil: 'load' });
      await p.evaluate(async (o) => { window.__dc.setState(o); await document.fonts.ready; }, st);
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
