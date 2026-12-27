// node chup.js <thu muc anh> [ti le]: chup moi ban ve, ca trang thai mo
const { chromium } = require('playwright'), path = require('path'), fs = require('fs');
(async () => {
  const out = process.argv[2], k = +(process.argv[3] || 1), only = process.argv[4]; fs.mkdirSync(out, { recursive: true });
  const b = await chromium.launch(), idx = JSON.parse(fs.readFileSync(path.join(__dirname, 've/canvas.json')));
  const shots = Object.entries(idx.boards).flatMap(([f, s]) => {
    const n = f.replace('.dc.html', ''), l = [[n, f, s, {}]];
    if (/Main|Kieu/.test(n)) l.push([n + '_mo', f, s, { tune: true, top: true, acts: true }], [n + '_sang', f, s, { light: true }]);
    if (n === 'KieuC') l.push(['KieuC_nhanh', f, s, { at: 5 }], ['KieuC_rong', f, s, { at: 0, deep: false }]);
    if (/Main|KieuB|KieuD/.test(n)) l.push([n + '_xam', f, s, { rest: 1 }], [n + '_an', f, s, { rest: 2 }]);
    if (n === 'KieuB') l.push(['KieuB_thoang_net', f, s, { row: 40, ind: 36, gap: 14, icon: 'n' }], ['KieuB_khit_chu', f, s, { row: 26, ind: 18, gap: 5, icon: 'c' }]);
    if (/^So/.test(n)) l.push([n + '_het', f, s, { all: true }], [n + '_sang', f, s, { light: true }]);
    if (/Thanh/.test(n)) l.push([n + '_mo', f, s, { a: true, b: true, c: true }]);
    return l;
  }).filter((x) => !only || new RegExp(only).test(x[0]));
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
        for (const e of document.querySelectorAll('button,h2,h3,h4,.todo,.ro,.stat,.nm,.m,td span,.dest,.r2')) { const b = e.getBoundingClientRect(); if (b.width && e.scrollWidth > e.clientWidth + 1 && getComputedStyle(e).display !== 'inline' && !e.querySelector('.tip')) r.push('cat: ' + e.className + ' ' + e.textContent.trim().slice(0, 40)); }
        return [...new Set(r)].slice(0, 12);
      });
      await p.screenshot({ path: path.join(out, n + '.png') });
      if (err.length || bad.length) console.log(n, err.join(' | '), bad.join(' ; '));
      await p.close();
    }
  }));
  await b.close(); console.log('chup', shots.length);
})();
