const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 1500, height: 900 }, deviceScaleFactor: 1 });
  await p.goto('file://' + process.cwd() + '/mock.html');
  await p.waitForTimeout(600);
  for (const id of ['crawl', 'crawl-dark', 'palette', 'inbox', 'matrix', 'project', 'settings', 'empty']) {
    await p.locator('#' + id).screenshot({ path: 'out-' + id + '.png' });
  }
  await b.close();
})();
