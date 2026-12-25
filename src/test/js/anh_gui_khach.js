// The pictures of a question are made ready for the client on the page "Bảng Excel": cut, framed, an arrow, words, parts covered.
// Started by WebSheetRun (test V1619WebBrowserTest): node anh_gui_khach.js <link of the page> [folder for pictures]
const { chromium } = require('playwright');
const path = require('path'), readline = require('readline');
const [, , url, pics] = process.argv;
const waiting = [];
readline.createInterface({ input: process.stdin }).on('line', (l) => waiting.shift()(l));
/** Does something in Burp; answers what Burp says. */
const burp = (...a) => new Promise((ok, no) => { waiting.push((l) => (l.startsWith('!') ? no(new Error('Burp: ' + a.join(' ') + ': ' + l)) : ok(l))); process.stdout.write('@' + a.join('\t') + '\n'); });

(async () => {
  const b = await chromium.launch(), c = await b.newContext({ viewport: { width: 1440, height: 860 }, deviceScaleFactor: pics ? 2 : 1, colorScheme: 'light', hasTouch: true }), p = await c.newPage();
  let bad = 0, n = 0;
  const errs = [];
  p.setDefaultTimeout(8000);
  p.on('pageerror', (e) => errs.push(e.stack)); p.on('console', (m) => { if (m.type() === 'error' && !/status of 404/.test(m.text())) errs.push(m.text()); });
  const ok = (name, v, w) => { n++; const y = JSON.stringify(v) === JSON.stringify(w); if (!y) { bad++; console.log('SAI  ' + name + ': có ' + JSON.stringify(v) + ', cần ' + JSON.stringify(w)); } else if (process.env.ALL) console.log('ok   ' + name); };
  const shot = async (name) => { if (pics) await p.screenshot({ path: path.join(pics, name + '.png') }); };
  const done = async () => { await p.waitForTimeout(40); await p.waitForFunction(() => document.getElementById('view').getAttribute('aria-busy') === 'false'); };
  const opened = () => p.waitForFunction(() => document.getElementById('pic').open && !document.querySelector('#pic .main').disabled), shut = () => p.waitForFunction(() => !document.getElementById('pic').open);
  const tool = (name) => p.locator('#pic .seg button', { hasText: name }).click(), press = (name) => p.locator('#pic button', { hasText: name }).first().click();
  const items = () => p.$$eval('#pic .it .who', (l) => l.map((e) => e.textContent)), looks = async () => JSON.parse(await burp('looks'));
  /** Where a point of the picture stands on the screen. */
  const at = async (x, y) => p.evaluate(([a, b2]) => { const s = document.querySelector('#pic .paper svg'), r = s.getBoundingClientRect(), v = s.viewBox.baseVal; return [r.left + a / v.width * r.width, r.top + b2 / v.height * r.height]; }, [x, y]);
  const drag = async (x1, y1, x2, y2) => { const a = await at(x1, y1), z = await at(x2, y2); await p.mouse.move(...a); await p.mouse.down(); await p.mouse.move((a[0] + z[0]) / 2, (a[1] + z[1]) / 2, { steps: 3 }); await p.mouse.move(...z, { steps: 3 }); await p.mouse.up(); };
  const near = (a, w, far) => a.length === w.length && a.every((v, i) => (typeof w[i] === 'number' ? Math.abs(v - w[i]) <= far : v === w[i]));
  const like = (name, a, w, far) => { n++; if (!near(a, w, far)) { bad++; console.log('SAI  ' + name + ': có ' + JSON.stringify(a) + ', cần gần ' + JSON.stringify(w)); } };

  try {
    const name = await burp('shot', 'Nhân viên xem được hồ sơ của khách ở chi nhánh khác. Có đúng ý không?'), [q, file] = name.split('/');
    // Burp opens the page for one picture
    await p.goto(url + '&anh=' + encodeURIComponent(name)); await opened();
    ok('Burp mở thẳng ảnh cần sửa', [await p.textContent('#picT'), new URL(p.url()).hash], ['Sửa ảnh gửi khách: Hồ sơ người dùng', '#khach-hoi-dap']);
    ok('bắt đầu với nút Che', await p.locator('#pic .seg .on').textContent(), 'Che');
    ok('chưa có gì trên ảnh', [await items(), await p.locator('#pic button', { hasText: 'Hoàn tác' }).isDisabled(), await p.locator('#pic button', { hasText: 'Về ảnh gốc' }).isDisabled()], [[], true, true]);

    // ---- drawing
    await drag(290, 254, 470, 290); await drag(290, 310, 520, 346);
    ok('che hai chỗ liền nhau, không phải chọn lại nút', await items(), ['Che 1', 'Che 2']);
    await tool('Khoanh'); await drag(276, 188, 760, 420);
    await tool('Mũi tên'); await drag(1010, 330, 790, 262);
    await tool('Ghi chữ'); await p.mouse.click(...await at(1020, 336)); await p.keyboard.type('Nhân viên thấy hồ sơ này'); await p.keyboard.press('Enter');
    ok('đủ các phần vừa thêm', await items(), ['Che 1', 'Che 2', 'Khoanh 1', 'Mũi tên 1', 'Chữ: Nhân viên thấy hồ sơ này']);
    await shot('web_anh_sua');
    await press('Hoàn tác'); ok('hoàn tác bỏ phần thêm sau cùng', (await items()).length, 4); await press('Làm lại'); ok('làm lại', (await items()).length, 5);

    // ---- keep it: Burp has the points, the page the new picture
    await p.fill('#picCap', 'Đăng nhập bằng tài khoản Nhân viên');
    await press('Lưu ảnh gửi khách'); await shut(); await done();
    const l = (await looks())[name];
    like('Burp giữ đúng chỗ đã che', l.marks[0].slice(1, 5), [290, 254, 470, 290], 2);
    ok('các phần đúng loại, đúng thứ tự', l.marks.map((m) => m[0]), ['COVER', 'COVER', 'FRAME', 'ARROW', 'WORDS']);

    // ---- the table and the box of the picture show the new one
    const thumb = p.locator('.c img[data-p="' + file + '"]').first(), src = () => thumb.getAttribute('src');
    const sign = new URL(await src(), 'http://x').searchParams.get('v');
    ok('ảnh nhỏ trong bảng là bản đã sửa', sign.length > 3, true);
    const size = (e) => e.evaluate((i) => new Promise((k) => (i.complete ? k() : (i.onload = k))).then(() => [i.naturalWidth, i.naturalHeight]));
    /** The colour of a point of a picture on the page, the picture shown whole. */
    const dot = async (e, x, y) => { await size(e); return e.evaluate((i, [a, b2]) => { const c2 = document.createElement('canvas'); c2.width = i.naturalWidth; c2.height = i.naturalHeight; const g = c2.getContext('2d'); g.drawImage(i, 0, 0); return [...g.getImageData(a, b2, 1, 1).data.slice(0, 3)].map((v) => v.toString(16).padStart(2, '0')).join(''); }, [x, y]); };
    await thumb.click();
    const big = p.locator('#dlg img.pic');
    ok('mở ảnh từ bảng: đúng bản đã sửa', [await size(big), await dot(big, 380, 270), await dot(big, 400, 330), await dot(big, 277, 300)], [[1440, 900], '111827', '111827', 'dc2626']);
    ok('nói rõ là đã sửa, ảnh gốc còn', await p.textContent('#dlg .box'), 'Ảnh này đã sửa để gửi khách. Ảnh gốc vẫn còn trong dự án.');
    ok('chú thích ghi ở trang sửa ảnh vào file', await p.inputValue('#dlg input[type=text]'), 'Đăng nhập bằng tài khoản Nhân viên');
    await shot('web_anh_hop');

    // ---- on again: what was drawn can be moved, made larger, taken away
    await p.locator('#dlg button', { hasText: 'Sửa ảnh' }).click(); await opened();
    ok('mở lại: các phần cũ còn sửa được', (await items()).length, 5);
    await tool('Chọn'); await p.mouse.click(...await at(380, 272));
    ok('bấm vào chỗ che thì chọn nó', await p.locator('#pic .who.on').textContent(), 'Che 1');
    await drag(470, 290, 600, 300); await drag(380, 270, 390, 280);
    await p.locator('#pic .who', { hasText: 'Chữ' }).click(); await p.keyboard.press('Tab'); await p.locator('#pic .stage').focus(); await p.keyboard.press('Enter'); await p.keyboard.press('Control+a'); await p.keyboard.type('Đổi lời'); await p.keyboard.press('Enter');
    ok('Enter sửa lại chữ', (await items())[4], 'Chữ: Đổi lời');
    await p.locator('#pic .x[title="Xóa Khoanh 1"]').click(); ok('xóa khoanh', await items(), ['Che 1', 'Che 2', 'Mũi tên 1', 'Chữ: Đổi lời']);
    await press('Hoàn tác'); ok('hoàn tác xóa', (await items()).length, 5);
    await p.locator('#pic .stage').focus(); await p.keyboard.press('Control+y'); ok('Ctrl+Y làm lại', (await items()).length, 4); await p.keyboard.press('Control+z'); ok('Ctrl+Z hoàn tác', (await items()).length, 5);

    // ---- cut
    await tool('Cắt'); await drag(40, 100, 1420, 480); ok('cắt', (await items())[0].startsWith('Cắt còn 13'), true); await shot('web_anh_cat');
    await drag(1420, 480, 1400, 500); await drag(700, 300, 700, 290);
    await press('Lưu ảnh gửi khách'); await shut(); await p.waitForFunction(() => document.getElementById('dlg').open);
    let k = (await looks())[name];
    like('khung cắt sau khi kéo góc và dời', k.crop, [40, 90, 1360, 400], 3);
    like('chỗ che sau khi kéo rộng và dời', k.marks[0].slice(1, 5), [300, 264, 610, 310], 3);
    ok('về lại hộp ảnh, ảnh đã cắt', await size(p.locator('#dlg img.pic')), [k.crop[2], k.crop[3]]);
    ok('điểm đã che nằm đúng chỗ sau khi cắt', await dot(p.locator('#dlg img.pic'), 400 - k.crop[0], 290 - k.crop[1]), '111827');

    // ---- leaving without keeping
    await p.locator('#dlg button', { hasText: 'Sửa ảnh' }).click(); await opened();
    await press('Hủy'); await shut(); await p.waitForFunction(() => document.getElementById('dlg').open); ok('chưa sửa gì thì Hủy đóng ngay, về lại hộp ảnh', await p.locator('#dlg img.pic').count(), 1);
    await p.locator('#dlg button', { hasText: 'Sửa ảnh' }).click(); await opened(); await tool('Che'); await drag(290, 366, 700, 402); await p.keyboard.press('Escape'); await p.keyboard.press('Escape');
    ok('Esc khi chưa lưu thì hỏi', await p.textContent('#pic .strip'), 'Phần vừa sửa trên ảnh này chưa lưu.Sửa tiếpBỏ, không lưu');
    await press('Sửa tiếp'); ok('sửa tiếp thì còn nguyên', (await items()).length, 7);
    await press('Hủy'); await press('Bỏ, không lưu'); await shut(); ok('bỏ thì Burp vẫn giữ bản cũ', (await looks())[name].marks.length, 5);

    // ---- somebody else covers something in it meanwhile: nothing of theirs is lost
    await p.locator('#dlg button', { hasText: 'Sửa ảnh' }).click(); await opened(); await tool('Che'); await drag(290, 366, 700, 402);
    await burp('cover', q, file, JSON.stringify({ w: 1440, h: 900, marks: [['COVER', 0, 0, 1440, 200, '']] }));
    await press('Lưu ảnh gửi khách'); await p.waitForSelector('#pic .strip:not([hidden])');
    ok('hai người cùng sửa: không ghi đè', [(await p.textContent('#pic .strip')).startsWith('Chưa lưu được: Ảnh này vừa được sửa ở chỗ khác'), (await looks())[name].marks.length], [true, 1]);
    await press('Hủy'); await press('Bỏ, không lưu'); await shut(); await done();
    await p.waitForFunction((s) => new URL(document.querySelector('.c img[data-p="' + s[0] + '"]').src).searchParams.get('v') !== s[1], [file, sign]);
    if (await p.evaluate(() => document.getElementById('dlg').open)) await p.click('#dlg .ft button');

    // ---- with the keyboard alone
    await thumb.click(); await p.locator('#dlg button', { hasText: 'Sửa ảnh' }).focus(); await p.keyboard.press('Enter'); await opened();
    await p.locator('#pic .seg button', { hasText: 'Che' }).focus(); await p.keyboard.press('Enter'); await p.keyboard.press('Enter');
    ok('Enter thêm một chỗ che ở giữa', await items(), ['Che 1', 'Che 2']);
    for (let i = 0; i < 3; i++) await p.keyboard.press('ArrowLeft'); await p.keyboard.press('Shift+ArrowDown'); await p.keyboard.press('Delete'); ok('Delete xóa', await items(), ['Che 1']);
    await p.keyboard.press('Control+z'); ok('Ctrl+Z lấy lại', (await items()).length, 2);
    await p.locator('#pic .seg button', { hasText: 'Ghi chữ' }).focus(); await p.keyboard.press('Enter'); await p.keyboard.press('Enter'); await p.keyboard.type('Số nhà'); await p.keyboard.press('Enter'); ok('ghi chữ bằng bàn phím', (await items())[2], 'Chữ: Số nhà');
    await p.locator('#pic .seg button', { hasText: 'Ghi chữ' }).click(); await p.mouse.click(...await at(300, 700)); await p.keyboard.press('Escape'); ok('Esc khi đang ghi thì không thêm', (await items()).length, 3);
    // ---- sizes, a click that is no drag, outside of the picture
    await tool('Che'); await p.mouse.click(...await at(700, 600)); ok('bấm mà không kéo thì không thêm gì', (await items()).length, 3);
    await drag(1200, 700, 2000, 1500); await p.selectOption('#pic select', '2'); const w2 = await p.evaluate(() => document.querySelector('#pic .paper').offsetWidth); ok('phóng 200%', w2, 2880);
    await p.locator('#pic .who', { hasText: 'Che 3' }).click(); ok('bấm trong danh sách thì cuộn tới chỗ đó', await p.evaluate(() => document.querySelector('#pic .stage').scrollLeft > 300), true);
    await p.selectOption('#pic select', 'fit'); await p.keyboard.press('Control+s'); await shut();
    k = (await looks())[name]; ok('kéo ra ngoài thì dừng ở mép ảnh', k.marks[3].slice(3, 5), [1440, 900]);
    ok('Ctrl+S lưu', k.marks.map((m) => m[0]), ['COVER', 'COVER', 'WORDS', 'COVER']);

    // ---- by finger
    await p.locator('#dlg button', { hasText: 'Sửa ảnh' }).click(); await opened(); await tool('Khoanh');
    const cdp = await c.newCDPSession(p), touch = async (type, x, y) => cdp.send('Input.dispatchTouchEvent', { type, touchPoints: type === 'touchEnd' ? [] : [{ x, y }] });
    const [tx, ty] = await at(200, 600), [zx, zy] = await at(500, 800); await touch('touchStart', tx, ty); await touch('touchMove', (tx + zx) / 2, (ty + zy) / 2); await touch('touchMove', zx, zy); await touch('touchEnd');
    ok('kéo bằng ngón tay', (await items()).length, 5); await press('Lưu ảnh gửi khách'); await shut(); like('khoanh đúng chỗ ngón tay kéo', (await looks())[name].marks[4].slice(1, 5), [200, 600, 500, 800], 6);

    // ---- back to the picture of the project, and back again
    await p.waitForFunction(() => document.getElementById('dlg').open); await p.locator('#dlg button', { hasText: 'Về ảnh gốc' }).click(); ok('hỏi trước khi bỏ phần đã che', await p.textContent('#dlg h3'), 'Dùng lại ảnh gốc cho file gửi khách?');
    ok('Enter vô ý không bỏ phần đã che', await p.evaluate(() => document.activeElement.textContent), 'Giữ ảnh đã sửa');
    await p.click('#dlg .main'); await p.waitForFunction(() => document.getElementById('toast').textContent.startsWith('Đã dùng lại ảnh gốc')); ok('Burp cũng bỏ', (await looks())[name], undefined);
    await p.locator('#toast button').click(); await p.waitForFunction(() => document.getElementById('toast').textContent.startsWith('Đã lấy lại')); ok('hoàn tác lấy lại đủ các phần', (await looks())[name].marks.length, 5);

    // ---- a narrow screen and the dark
    await done(); await thumb.click(); await p.locator('#dlg button', { hasText: 'Sửa ảnh' }).click(); await opened();
    const over = () => p.evaluate(() => { const d = document.getElementById('pic'); return [d.scrollWidth <= d.clientWidth, [...d.querySelectorAll('.bar button,.it span,h3')].filter((e) => e.offsetParent && e.scrollWidth > e.clientWidth + 1 && e.tagName !== 'H3').map((e) => e.textContent)]; });
    ok('không tràn, không chữ nào bị cắt', await over(), [true, []]);
    await p.setViewportSize({ width: 420, height: 800 }); await p.waitForTimeout(60); ok('màn hình 420 px không tràn', (await over())[0], true); await shot('web_anh_hep');
    await p.setViewportSize({ width: 1440, height: 860 }); await p.evaluate(() => document.documentElement.classList.add('dark')); await p.waitForTimeout(60); await shot('web_anh_toi');
    await p.evaluate(() => document.documentElement.classList.remove('dark')); await press('Hủy'); await shut();
    // ---- the file for the client has the new picture, the one of the team the picture of the project
    await p.waitForFunction(() => document.getElementById('dlg').open); await p.click('#dlg .ft button'); await done(); await p.click('#export'); await p.waitForSelector('#dlg .main'); await p.click('#dlg .main'); await p.waitForSelector('.card.ok', { timeout: 20000 });
    const AT = [100, 100, 1300, 800, 700, 450, 300, 700], client = JSON.parse(await burp('pictures', ...AT)).find((x) => x[0] === 1440);
    ok('file gửi khách: đã che thì chỉ còn màu đặc', [client[2], client[3], client[4]], ['111827', '111827', '111827']);
    ok('file gửi khách: không ảnh nào còn bản gốc', JSON.parse(await burp('pictures', ...AT)).filter((x) => x[0] === 1440 && x[2] !== '111827').length, 0);
    await shot('web_anh_xuat');
    const base = new URL(url).origin;
    await p.goto(base + '/bang#noi-bo-hoi-dap'); await p.reload(); await p.waitForSelector('.c img'); await done();
    await p.locator('.c img[data-p="' + file + '"]').first().click();
    ok('file nội bộ: ảnh gốc, không có nút Sửa ảnh', [await dot(p.locator('#dlg img.pic'), 100, 100), await p.locator('#dlg button', { hasText: 'Sửa ảnh' }).count()], ['ffffff', 0]);
    await p.click('#dlg .ft button');

  } catch (e) {
    bad++; console.log('DỪNG ' + e.stack.split('\n').slice(0, 14).join('\n')); console.log('trang: ' + JSON.stringify(await p.evaluate(() => ({ toast: document.getElementById('toast').textContent, dlg: document.getElementById('dlg').open && document.getElementById('dlg').textContent, pic: document.getElementById('pic').open && document.getElementById('pic').textContent })).catch(() => ''))); await shot('web_loi');
  }
  for (const e of errs) { bad++; console.log('LỖI TRÊN TRANG: ' + e); }
  console.log(n + ' bước, ' + bad + ' sai');
  await b.close();
  process.exit(bad ? 1 : 0);
})();
