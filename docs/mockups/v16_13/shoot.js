// node shoot.js: draws the V_16.13 mockups (made-up data) into docs/images/
const { chromium } = require('playwright');
const path = require('path');
(async () => {
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 1760, height: 1000 }, deviceScaleFactor: 2 });
  await p.goto('file://' + path.join(__dirname, 'mock.html'));
  await p.evaluate(() => document.fonts.ready);
  await p.waitForTimeout(400);
  for (const [id, out] of [['cay1', 'cay_theo_cum'], ['cay2', 'cay_theo_cap'], ['thanh', 'thanh_tren'], ['menu', 'menu'],
    ['xam', 'lam_xam'], ['chon', 'chuyen_nhanh'], ['man', 'cac_man'],
    ['duyet', 'duyet_truoc_khi_xuat'], ['may', 'hai_may']]) {
    await p.locator('#' + id).screenshot({ path: path.join(__dirname, '../../images/v16_13_' + out + '.png') });
  }
  await b.close();
})();
