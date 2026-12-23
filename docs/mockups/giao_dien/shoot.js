// node docs/mockups/giao_dien/shoot.js [excel|khac|web_server]: draws the screens of docs/GIAO_DIEN_PLAN.md (made-up data)
const { chromium } = require('playwright');
const path = require('path');
const SETS = { excel: { ds: 'excel_danh_sach', ds2: 'excel_so_voi_file', qa: 'excel_hoi_dap', kh: 'excel_khach_hang', xf: 'excel_xuat_file',
  tq: 'excel_tong_quan', tt: 'excel_trang_thai', hop: 'excel_hop_thoai' }, khac: { cho: 'hang_cho', bang: 'bang_api', vai: 'vai_tro', chan: 'chan',
  day: 'day_len_server', con: 'man_con_lai', khung: 'khung_hop_thoai' }, web_server: { may: 'server', dat: 'web_dat_ten',
  so: 'web_so_vai_tro', anh: 'web_sua_anh' } };
(async () => {
  const b = await chromium.launch();
  await Promise.all(Object.keys(SETS).filter(k => !process.argv[2] || process.argv[2] === k).map(async k => {
    const p = await b.newPage({ viewport: { width: 1760, height: 1000 }, deviceScaleFactor: 2 });
    p.on('pageerror', e => { console.error(k, e.message); process.exitCode = 1; });
    await p.goto('file://' + path.join(__dirname, k + '.html'));
    await p.evaluate(() => document.fonts.ready);
    await p.waitForTimeout(300);
    // self-check: nothing may be cut off or stick out of its box
    const bad = await p.evaluate(() => [...document.querySelectorAll('.shot *')].filter(e => {
      const s = getComputedStyle(e); if (!e.clientWidth || s.display === 'inline' || e.classList.contains('el')) return false;
      return e.scrollWidth > e.clientWidth + 1 || (e.scrollHeight > e.clientHeight + 2 && s.overflowY !== 'visible');
    }).map(e => e.closest('.shot').id + ': ' + e.className + ' "' + e.textContent.trim().slice(0, 50) + '" ' + e.scrollWidth + '/' + e.clientWidth));
    bad.forEach(x => console.log('CUT', x));
    // self-check: text against its real background must reach 4.5:1
    const weak = await p.evaluate(() => {
      const rgb = c => (c.match(/[\d.]+/g) || []).map(Number), lum = c => c.slice(0, 3).map(v => (v /= 255) <= .03928 ? v / 12.92 : ((v + .055) / 1.055) ** 2.4).reduce((a, v, i) => a + v * [.2126, .7152, .0722][i], 0);
      const out = {};
      document.querySelectorAll('.shot *').forEach(e => {
        if (![...e.childNodes].some(n => n.nodeType === 3 && n.textContent.trim())) return;
        let b = e, bg = [0, 0, 0, 0];
        while (b && (bg = rgb(getComputedStyle(b).backgroundColor), bg.length > 3 && bg[3] === 0)) b = b.parentElement;
        const f = lum(rgb(getComputedStyle(e).color)), g = lum(b ? bg : [255, 255, 255]), r = (Math.max(f, g) + .05) / (Math.min(f, g) + .05);
        if (r < 4.5) out[r.toFixed(1) + ' ' + getComputedStyle(e).color + ' on ' + bg.join(',')] = e.textContent.trim().slice(0, 30);
      });
      return Object.entries(out).map(x => x.join(' "') + '"');
    });
    weak.forEach(x => console.log('WEAK', k, x));
    for (const [id, out] of Object.entries(SETS[k])) if (await p.locator('#' + id).count()) await p.locator('#' + id).screenshot({ path: path.join(__dirname, '../../images/gd_' + out + '.png') });
  }));
  await b.close();
})();
