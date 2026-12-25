/* WCrawl: a picture is made ready for the client: cut, framed, with an arrow or words, parts covered. Plain JS, no library.
 * Only what is drawn goes to Burp, as points on the picture. Burp paints it into a new picture, the one in the project stays.
 * What is seen here has the same sizes and colours as what Burp paints (PictureLook). */
'use strict';
window.WPicture = (el, btn) => {
  const NS = 'http://www.w3.org/2000/svg', MOST = 200, LONGEST = 120, COVER = '#111827', RED = '#dc2626';
  const TOOLS = [['pick', 'Chọn', 'Bấm vào một phần đã thêm để dời, đổi cỡ hoặc xóa'], ['crop', 'Cắt', 'Kéo để chọn phần giữ lại'], ['FRAME', 'Khoanh', 'Kéo để khoanh'], ['ARROW', 'Mũi tên', 'Kéo từ đuôi tới đầu mũi tên'],
    ['WORDS', 'Ghi chữ', 'Bấm vào chỗ muốn ghi'], ['COVER', 'Che', 'Kéo để tô đặc phần không cho khách thấy']];
  const NAMES = { FRAME: 'Khoanh', ARROW: 'Mũi tên', COVER: 'Che' };
  const svg = (tag, a) => { const e = document.createElementNS(NS, tag); for (const k of Object.keys(a || {})) e.setAttribute(k, a[k]); return e; };
  const box = document.getElementById('pic');
  let o = null, W = 0, H = 0, crop = null, marks = [], hist = [], at = 0, first = '', tool = 'COVER', sel = -1, zoom = 'fit', scale = 1, drag = null, writing = null, busy = false, joined = 0, ui = {};

  const u = () => Math.max(1, Math.max(W, H) / 1000);
  const mid = (v, lo, hi) => Math.max(lo, Math.min(hi, v));
  const copy = () => JSON.stringify({ crop, marks });
  const cut = () => crop || { x: 0, y: 0, w: W, h: H };
  const dirty = () => hist.length && (copy() !== first || ui.cap.value.trim() !== (o.caption || '').trim());

  // ---------------------------------------------------------------- steps
  /** @param join with the step before when it was the same kind of small move a moment ago */
  function step(join) {
    const s = copy(), t = Date.now();
    if (s === hist[at]) return;
    if (join && joined && t - joined < 700) hist[at] = s; else { hist = hist.slice(0, at + 1); hist.push(s); at++; }
    joined = join ? t : 0;
    draw();
  }
  function go(n) {
    if (writing) stopWriting(true);
    if (n < 0 || n >= hist.length) return;
    at = n; joined = 0;
    ({ crop, marks } = JSON.parse(hist[at]));
    sel = -1; draw();
  }

  // ---------------------------------------------------------------- how it looks
  let ruler = null;
  /** Where words stand, as Burp works it out. */
  function words(m) {
    ruler = ruler || document.createElement('canvas').getContext('2d');
    const wide = (px) => { ruler.font = '600 ' + px + 'px "Be Vietnam Pro",sans-serif'; return ruler.measureText(m.t).width; };
    const pad = 9 * u(), most = 0.96 * W - 2 * pad;
    let f = 20 * u(), w = wide(f);
    if (w > most) { f *= Math.max(0.2, most / w); w = wide(f); }
    const bw = w + 2 * pad, bh = 1.6 * f;
    return { f, x: mid(m.x1, 0, Math.max(0, W - bw)), y: mid(m.y1, 0, Math.max(0, H - bh)), w: bw, h: bh, pad };
  }
  function paint(m) {
    const line = Math.max(2, Math.round(3 * u())), w = Math.max(1, m.x2 - m.x1), h = Math.max(1, m.y2 - m.y1);
    if (m.k === 'COVER') return [svg('rect', { x: m.x1, y: m.y1, width: w, height: h, fill: COVER, 'shape-rendering': 'crispEdges' })];
    if (m.k === 'FRAME') { const s = Math.max(1, Math.min(line, Math.floor(Math.min(w, h) / 2))); return [svg('rect', { x: m.x1 + s / 2, y: m.y1 + s / 2, width: Math.max(0.1, w - s), height: Math.max(0.1, h - s), fill: 'none', stroke: RED, 'stroke-width': s })]; }
    if (m.k === 'ARROW') {
      const way = Math.atan2(m.y2 - m.y1, m.x2 - m.x1), far = Math.min(16 * u(), Math.max(6, 0.5 * Math.hypot(m.x2 - m.x1, m.y2 - m.y1))), p = (d) => (m.x2 - far * Math.cos(way + d)) + ' ' + (m.y2 - far * Math.sin(way + d));
      return [svg('path', { d: 'M' + m.x1 + ' ' + m.y1 + 'L' + m.x2 + ' ' + m.y2 + 'M' + p(-0.5) + 'L' + m.x2 + ' ' + m.y2 + 'L' + p(0.5), fill: 'none', stroke: RED, 'stroke-width': line, 'stroke-linecap': 'round', 'stroke-linejoin': 'round' })];
    }
    const b = words(m), t = svg('text', { x: b.x + b.pad, y: b.y + 1.15 * b.f, fill: '#fff', 'font-size': b.f, 'font-weight': 600, 'font-family': '"Be Vietnam Pro",sans-serif' });
    t.textContent = m.t;
    return [svg('rect', { x: b.x, y: b.y, width: b.w, height: b.h, fill: RED }), t];
  }
  /** The points a finger or the mouse can take hold of: name, x, y. */
  function grips(i) {
    const m = i === 'crop' ? { x1: cut().x, y1: cut().y, x2: cut().x + cut().w, y2: cut().y + cut().h } : marks[i];
    if (!m || m.k === 'WORDS') return [];
    if (m.k === 'ARROW') return [['a', m.x1, m.y1], ['b', m.x2, m.y2]];
    const cx = (m.x1 + m.x2) / 2, cy = (m.y1 + m.y2) / 2;
    return [['nw', m.x1, m.y1], ['ne', m.x2, m.y1], ['sw', m.x1, m.y2], ['se', m.x2, m.y2], ['n', cx, m.y1], ['s', cx, m.y2], ['w', m.x1, cy], ['e', m.x2, cy]];
  }
  const held = () => (tool === 'crop' ? 'crop' : sel);
  const bounds = (m) => { if (m.k === 'WORDS') { const b = words(m); return [b.x, b.y, b.x + b.w, b.y + b.h]; } return [Math.min(m.x1, m.x2), Math.min(m.y1, m.y2), Math.max(m.x1, m.x2), Math.max(m.y1, m.y2)]; };

  function fit() {
    const s = ui.stage, pad = 32, wide = (s.clientWidth - pad) / W, high = (s.clientHeight - pad) / H;
    scale = zoom === 'fit' ? Math.min(1, wide, high) : zoom === 'wide' ? Math.min(1, wide) : +zoom;
    scale = Math.max(0.02, scale);
    const w = Math.round(W * scale), h = Math.round(H * scale);
    for (const e of [ui.img, ui.svg, ui.paper]) { e.style.width = w + 'px'; e.style.height = h + 'px'; }
  }
  function draw() {
    if (!o || !W) return;
    fit();
    const s = ui.svg, c = cut(), px = 1 / scale;
    s.setAttribute('viewBox', '0 0 ' + W + ' ' + H);
    s.replaceChildren(...marks.flatMap((m, i) => { const g = svg('g', { 'data-i': i }); g.append(...(writing && writing.i === i ? [] : paint(m))); return [g]; }));
    if (crop || tool === 'crop') s.append(svg('path', { d: 'M0 0H' + W + 'V' + H + 'H0ZM' + c.x + ' ' + c.y + 'V' + (c.y + c.h) + 'H' + (c.x + c.w) + 'V' + c.y + 'Z', fill: '#141c2d', 'fill-opacity': tool === 'crop' ? 0.62 : 0.8, 'fill-rule': 'evenodd' }));
    const i = held();
    if (i === 'crop') s.append(svg('rect', { x: c.x, y: c.y, width: c.w, height: c.h, fill: 'none', stroke: '#fff', 'stroke-width': 2 * px }), svg('rect', { x: c.x, y: c.y, width: c.w, height: c.h, fill: 'none', stroke: '#2563eb', 'stroke-width': px }));
    else if (marks[i] && marks[i].k !== 'ARROW') { const [x1, y1, x2, y2] = bounds(marks[i]); s.append(svg('rect', { x: x1 - 3 * px, y: y1 - 3 * px, width: x2 - x1 + 6 * px, height: y2 - y1 + 6 * px, fill: 'none', stroke: '#2563eb', 'stroke-width': 1.5 * px, 'stroke-dasharray': 5 * px + ' ' + 3 * px })); }
    for (const [n, x, y] of grips(i)) { const r = svg('rect', { x: x - 5 * px, y: y - 5 * px, width: 10 * px, height: 10 * px, rx: 2 * px, fill: '#fff', stroke: '#2563eb', 'stroke-width': 1.6 * px }); r.dataset.g = n; s.append(r); }
    frame();
  }
  function called(m, i) { return m.k === 'WORDS' ? 'Chữ: ' + m.t : NAMES[m.k] + ' ' + marks.slice(0, i + 1).filter((x) => x.k === m.k).length; }
  const SIGNS = { crop: 'M4 1v9h9M1 4h9v9', FRAME: 'M2 2h10v10H2z', ARROW: 'M12 12L2 2M2 7V2h5', WORDS: 'M3 3h8M7 3v8', COVER: 'M2 4h10v6H2z' };
  function swatch(k) { const s = svg('svg', { width: 14, height: 14, viewBox: '0 0 14 14', 'aria-hidden': 'true', class: 'sq ' + k }); s.append(svg('path', { d: SIGNS[k] })); return s; }
  function frame() {
    for (const [k] of TOOLS) { const b = ui.tools[k]; b.classList.toggle('on', k === tool); b.setAttribute('aria-pressed', String(k === tool)); }
    ui.undo.disabled = at < 1 || busy; ui.redo.disabled = at >= hist.length - 1 || busy;
    ui.bare.disabled = !crop && !marks.length || busy; ui.save.disabled = busy; ui.no.disabled = busy;
    ui.hint.textContent = marks.length >= MOST ? 'Đã đủ ' + MOST + ' phần trên một ảnh' : TOOLS.find((t) => t[0] === tool)[2];
    ui.stage.dataset.tool = tool;
    const was = ui.list.contains(document.activeElement) ? [...ui.list.querySelectorAll('button')].indexOf(document.activeElement) : -1, l = [];
    if (crop) l.push(el('div', { class: 'it' }, btn([swatch('crop'), el('span', { text: 'Cắt còn ' + crop.w + ' x ' + crop.h })], () => { pickTool('crop'); }, tool === 'crop' ? 'who on' : 'who'), x('Bỏ cắt', () => { crop = null; step(); })));
    marks.forEach((m, i) => { const n = called(m, i); l.push(el('div', { class: 'it' }, btn([swatch(m.k), el('span', { text: n })], () => { pickTool('pick'); sel = i; draw(); see(m); }, i === held() ? 'who on' : 'who', { title: n }), x('Xóa ' + n, () => drop(i)))); });
    ui.list.replaceChildren(...(l.length ? l : [el('p', { class: 'mu', text: 'Chưa có gì. Chọn một nút ở trên rồi kéo trên ảnh.' })]));
    if (was >= 0) { const b = ui.list.querySelectorAll('button'); (b[Math.min(was, b.length - 1)] || ui.stage).focus(); }
  }
  const x = (label, run) => btn('×', run, 'x', { 'aria-label': label, title: label });
  function drop(i) { if (!marks[i]) return; marks.splice(i, 1); sel = -1; step(); }
  function see(m) { const [x1, y1, x2, y2] = bounds(m), s = ui.stage, p = ui.paper; s.scrollTo({ left: p.offsetLeft + (x1 + x2) / 2 * scale - s.clientWidth / 2, top: p.offsetTop + (y1 + y2) / 2 * scale - s.clientHeight / 2 }); }
  function pickTool(k) { if (writing) stopWriting(true); tool = k; if (k !== 'pick') sel = -1; draw(); }

  // ---------------------------------------------------------------- the mouse, a pen, a finger
  const spot = (e) => { const r = ui.svg.getBoundingClientRect(); return { x: Math.round((e.clientX - r.left) / r.width * W), y: Math.round((e.clientY - r.top) / r.height * H) }; };
  /** The part under a point. A frame is taken by its line, by its inside only when nothing else is there. */
  function hit(p, far) {
    let inside = -1;
    for (let i = marks.length - 1; i >= 0; i--) {
      const m = marks[i], [x1, y1, x2, y2] = bounds(m);
      if (p.x < x1 - far || p.x > x2 + far || p.y < y1 - far || p.y > y2 + far) continue;
      if (m.k === 'ARROW') { const l = Math.hypot(m.x2 - m.x1, m.y2 - m.y1) || 1, t = mid(((p.x - m.x1) * (m.x2 - m.x1) + (p.y - m.y1) * (m.y2 - m.y1)) / l / l, 0, 1); if (Math.hypot(p.x - m.x1 - t * (m.x2 - m.x1), p.y - m.y1 - t * (m.y2 - m.y1)) > far + 2 * u()) continue; }
      const near = far + 3 * u();
      if (m.k === 'FRAME' && p.x > x1 + near && p.x < x2 - near && p.y > y1 + near && p.y < y2 - near) { if (inside < 0) inside = i; continue; }
      return i;
    }
    return inside;
  }
  function down(e) {
    if (e.button || busy || !W || drag) return;
    if (writing) { stopWriting(true); e.preventDefault(); return; }
    const p = spot(e), far = (e.pointerType === 'touch' ? 20 : 8) / scale, i = held();
    ui.stage.focus({ preventScroll: true });
    const g = grips(i).map(([n, gx, gy]) => [n, Math.hypot(p.x - gx, p.y - gy)]).filter((a) => a[1] <= far).sort((a, b) => a[1] - b[1])[0];
    const from = copy();
    if (g && (i !== 'crop' || crop)) drag = { how: g[0], i, p, from, was: i === 'crop' ? { x1: crop.x, y1: crop.y, x2: crop.x + crop.w, y2: crop.y + crop.h } : { ...marks[i] } };
    else if (tool === 'crop') { const c = crop; drag = c && p.x > c.x && p.x < c.x + c.w && p.y > c.y && p.y < c.y + c.h ? { how: 'move', i: 'crop', p, from, was: { x1: c.x, y1: c.y, x2: c.x + c.w, y2: c.y + c.h } } : { how: 'new', i: 'crop', p, from }; }
    else if (tool === 'pick') { const n = hit(p, far / 2); if (n !== sel) { sel = n; draw(); } if (n < 0) return; drag = { how: 'move', i: n, p, from, was: { ...marks[n] } }; }
    else if (marks.length >= MOST) return;
    else if (tool === 'WORDS') { const n = hit(p, 0); e.preventDefault(); if (n >= 0 && marks[n].k === 'WORDS') write(n); else { marks.push({ k: 'WORDS', x1: mid(p.x, 0, W), y1: mid(p.y - Math.round(16 * u()), 0, H), x2: 0, y2: 0, t: '' }); write(marks.length - 1, true); } return; }
    else drag = { how: 'new', i: -1, p, from };
    drag.id = e.pointerId;
    try { ui.svg.setPointerCapture(e.pointerId); } catch (x2) { /* a click made by a program */ }
    e.preventDefault();
  }
  function move(e) {
    const d = drag;
    if (!d || e.pointerId !== d.id) return;
    const p = spot(e), q = { x: mid(p.x, 0, W), y: mid(p.y, 0, H) }, a = { x: mid(d.p.x, 0, W), y: mid(d.p.y, 0, H) }, dx = p.x - d.p.x, dy = p.y - d.p.y;
    if (!d.on && Math.hypot(dx, dy) * scale < 3) return;
    d.on = true;
    if (d.how === 'new') {
      if (d.i === -1) { d.i = marks.length; marks.push({ k: tool, x1: a.x, y1: a.y, x2: q.x, y2: q.y, t: '' }); sel = d.i; }
      if (d.i === 'crop') setCrop(a.x, a.y, q.x, q.y); else place(marks[d.i], a.x, a.y, q.x, q.y);
    } else {
      const w = { ...d.was };
      if (d.how === 'move') { const [bx1, by1, bx2, by2] = d.i === 'crop' ? [w.x1, w.y1, w.x2, w.y2] : bounds(w), mx = mid(dx, -bx1, W - bx2), my = mid(dy, -by1, H - by2); w.x1 += mx; w.x2 += mx; w.y1 += my; w.y2 += my; if (w.k === 'WORDS') { w.x1 = Math.round(bx1 + mx); w.y1 = Math.round(by1 + my); w.x2 = w.y2 = 0; } } else if (d.how === 'a') { w.x1 = q.x; w.y1 = q.y; } else if (d.how === 'b') { w.x2 = q.x; w.y2 = q.y; } else {
        if (d.how.includes('w')) w.x1 = q.x; if (d.how.includes('e')) w.x2 = q.x; if (d.how.includes('n')) w.y1 = q.y; if (d.how.includes('s')) w.y2 = q.y;
      }
      if (d.i === 'crop') setCrop(w.x1, w.y1, w.x2, w.y2); else if (w.k === 'WORDS') marks[d.i] = w; else place(marks[d.i], w.x1, w.y1, w.x2, w.y2);
    }
    draw();
  }
  function place(m, x1, y1, x2, y2) { if (m.k === 'ARROW') Object.assign(m, { x1, y1, x2, y2 }); else Object.assign(m, { x1: Math.min(x1, x2), y1: Math.min(y1, y2), x2: Math.max(x1, x2), y2: Math.max(y1, y2) }); }
  function setCrop(x1, y1, x2, y2) { crop = { x: Math.min(x1, x2), y: Math.min(y1, y2), w: Math.abs(x2 - x1), h: Math.abs(y2 - y1) }; }
  function up(e) {
    const d = drag;
    if (!d || e.pointerId !== d.id) return;
    drag = null;
    if (e.type === 'pointercancel') { ({ crop, marks } = JSON.parse(d.from)); sel = -1; draw(); return; }
    if (!d.on) { if (d.how === 'new' && tool !== 'crop') ui.hint.textContent = TOOLS.find((t) => t[0] === tool)[2]; return; }
    const least = 4 / scale;                                                      // too small to be meant
    if (d.i === 'crop') { if (crop.w < Math.max(8, least) || crop.h < Math.max(8, least)) crop = JSON.parse(d.from).crop; else if (crop.w === W && crop.h === H) crop = null; } else { const m = marks[d.i]; if (d.how === 'new' && (m.k === 'ARROW' ? Math.hypot(m.x2 - m.x1, m.y2 - m.y1) < 2 * least : m.x2 - m.x1 < 1 || m.y2 - m.y1 < 1)) { marks.splice(d.i, 1); sel = -1; } }
    step(); draw();
  }

  // ---------------------------------------------------------------- words
  function write(i, fresh) {
    if (writing) stopWriting(true);
    const m = marks[i], b = words(m.t ? m : { ...m, t: 'Ghi chữ' }), t = el('input', { type: 'text', class: 'ink', 'aria-label': 'Chữ ghi trên ảnh', maxlength: LONGEST, autocomplete: 'off', spellcheck: 'false' });
    writing = { i, t, fresh, was: m.t };
    t.value = m.t;
    t.style.left = b.x * scale + 'px'; t.style.top = b.y * scale + 'px'; t.style.fontSize = Math.max(13, b.f * scale) + 'px';
    const wide = () => { t.style.width = Math.min(ui.paper.clientWidth, Math.max(120, t.scrollWidth + 4)) + 'px'; };
    t.oninput = wide;
    t.onkeydown = (e) => { e.stopPropagation(); if (e.isComposing || e.keyCode === 229) return; if (e.key === 'Enter') { e.preventDefault(); stopWriting(true); ui.stage.focus(); } else if (e.key === 'Escape') { e.preventDefault(); stopWriting(false); ui.stage.focus(); } };
    t.onblur = () => stopWriting(true);
    ui.paper.append(t);
    sel = i; draw(); wide(); t.focus(); t.select();
  }
  function stopWriting(keep) {
    const w = writing;
    if (!w) return;
    writing = null; w.t.onblur = null; w.t.remove();
    const s = w.t.value.replace(/\s+/g, ' ').trim();
    if (keep && s) marks[w.i].t = s; else if (w.fresh || keep) { marks.splice(w.i, 1); sel = -1; }
    step(); draw();
  }

  // ---------------------------------------------------------------- the keyboard
  function keys(e) {
    const g = e.ctrlKey || e.metaKey, k = e.key.toLowerCase(), typing = /^(INPUT|TEXTAREA|SELECT)$/.test(e.target.tagName);
    if (e.key === 'Escape') { e.preventDefault(); if (drag) up({ pointerId: drag.id, type: 'pointercancel' }); else if (sel >= 0) { sel = -1; draw(); } else leave(); return; }
    if (g && !typing && (k === 'z' || k === 'y')) { e.preventDefault(); go(k === 'y' || e.shiftKey ? at + 1 : at - 1); return; }
    if (g && k === 's') { e.preventDefault(); save(); return; }
    if (e.target !== ui.stage || busy) return;
    const i = held(), n = e.altKey ? 1 : Math.max(1, Math.round(5 / scale)), d = { ArrowLeft: [-n, 0], ArrowRight: [n, 0], ArrowUp: [0, -n], ArrowDown: [0, n] }[e.key];
    if (d && (i === 'crop' ? crop : marks[i])) {
      e.preventDefault();
      const m = i === 'crop' ? { x1: crop.x, y1: crop.y, x2: crop.x + crop.w, y2: crop.y + crop.h } : marks[i];
      if (e.shiftKey && m.k !== 'WORDS') { const arrow = m.k === 'ARROW'; m.x2 = mid(m.x2 + d[0], arrow ? 0 : m.x1 + 1, W); m.y2 = mid(m.y2 + d[1], arrow ? 0 : m.y1 + 1, H); } else { const [x1, y1, x2, y2] = i === 'crop' ? [m.x1, m.y1, m.x2, m.y2] : bounds(m), mx = mid(d[0], -x1, W - x2), my = mid(d[1], -y1, H - y2); if (m.k === 'WORDS') { m.x1 = Math.round(x1 + mx); m.y1 = Math.round(y1 + my); } else { m.x1 += mx; m.x2 += mx; m.y1 += my; m.y2 += my; } }
      if (i === 'crop') setCrop(m.x1, m.y1, m.x2, m.y2);
      step(true);
    } else if ((e.key === 'Delete' || e.key === 'Backspace') && (i === 'crop' ? crop : marks[i])) { e.preventDefault(); if (i === 'crop') { crop = null; step(); } else drop(i); } else if (e.key === 'Enter') {
      e.preventDefault();
      if (tool === 'pick') { if (marks[sel] && marks[sel].k === 'WORDS') write(sel); return; }
      const s = ui.stage, p = ui.paper, cx = Math.round(mid((s.scrollLeft + s.clientWidth / 2 - p.offsetLeft) / scale, 0, W)), cy = Math.round(mid((s.scrollTop + s.clientHeight / 2 - p.offsetTop) / scale, 0, H)), hw = Math.round(Math.min(W / 4, 120 * u())), hh = Math.round(Math.min(H / 4, 30 * u()));
      const l = [mid(cx - hw, 0, W), mid(cy - hh, 0, H), mid(cx + hw, 0, W), mid(cy + hh, 0, H)];
      if (tool === 'crop') { if (!crop) { crop = { x: Math.round(W * 0.1), y: Math.round(H * 0.1), w: Math.round(W * 0.8), h: Math.round(H * 0.8) }; step(); } return; }
      if (marks.length >= MOST) return;
      marks.push({ k: tool, x1: l[0], y1: l[1], x2: l[2], y2: l[3], t: '' });
      sel = marks.length - 1;
      if (tool === 'WORDS') write(sel, true); else step();
    }
  }

  // ---------------------------------------------------------------- open, keep, leave
  const look = () => (crop || marks.length ? { w: W, h: H, crop: crop ? [crop.x, crop.y, crop.w, crop.h] : null, marks: marks.map((m) => [m.k, m.x1, m.y1, m.x2, m.y2, m.t || '']) } : null);
  function tell(text, ...links) { ui.say.replaceChildren(...(text ? [el('span', { text }), ...links] : [])); ui.say.hidden = !text; }
  async function save() {
    if (busy || !W) return;
    if (writing) stopWriting(true);
    if (!dirty()) { box.close(); return; }
    busy = true; tell(''); frame(); ui.save.textContent = 'Đang lưu';
    const r = await o.save(look(), ui.cap.value.trim());
    busy = false; ui.save.textContent = 'Lưu ảnh gửi khách'; frame();
    if (r && r.ok) { first = copy(); box.close(); } else tell('Chưa lưu được: ' + (r && r.note || 'Burp không trả lời'));
  }
  function leave() {
    if (busy) return;
    if (writing) stopWriting(true);
    if (!dirty()) { box.close(); return; }
    tell('Phần vừa sửa trên ảnh này chưa lưu.', btn('Sửa tiếp', () => { tell(''); ui.stage.focus(); }, 'link'), btn('Bỏ, không lưu', () => box.close(), 'link'));
    ui.say.querySelector('button').focus();
  }
  function build() {
    const t = (k, name, tip) => { const b = btn(name, () => { pickTool(k); ui.stage.focus({ preventScroll: true }); }, null, { title: tip }); ui.tools[k] = b; return b; };
    ui = { tools: {}, no: btn('Hủy', leave), save: btn('Lưu ảnh gửi khách', save, 'main', { title: 'Ctrl+S' }), undo: btn('Hoàn tác', () => go(at - 1), null, { title: 'Hoàn tác (Ctrl+Z)' }), redo: btn('Làm lại', () => go(at + 1), null, { title: 'Làm lại (Ctrl+Y)' }),
      bare: btn('Về ảnh gốc', () => { crop = null; marks = []; sel = -1; step(); }, null, { title: 'Bỏ hết phần đã thêm trên ảnh này, hoàn tác được' }), hint: el('span', { class: 'mu', id: 'picHint' }), list: el('div', { class: 'its' }), say: el('div', { class: 'strip warn', role: 'alert', hidden: true }),
      cap: el('textarea', { rows: 2, id: 'picCap', maxlength: 500 }), img: el('img', { alt: '', draggable: 'false' }), svg: svg('svg', {}), wrong: el('p', { class: 'mu', hidden: true }) };
    ui.zoom = el('select', { 'aria-label': 'Thu phóng ảnh', onchange: () => { if (writing) stopWriting(true); zoom = ui.zoom.value; draw(); } }, [['fit', 'Vừa màn hình'], ['wide', 'Vừa bề ngang'], ['0.5', '50%'], ['1', '100%'], ['2', '200%']].map(([v, n]) => el('option', { value: v, text: n })));
    ui.paper = el('div', { class: 'paper' }, ui.img, ui.svg);
    ui.stage = el('div', { class: 'stage', tabindex: '0', role: 'group', 'aria-label': 'Ảnh. Enter thêm một phần bằng nút đang chọn, phím mũi tên dời, Shift và phím mũi tên đổi cỡ, Delete xóa', 'aria-describedby': 'picHint' }, ui.wrong, ui.paper);
    ui.name = el('h3', { id: 'picT' });
    box.setAttribute('aria-labelledby', 'picT');
    box.replaceChildren(el('div', { class: 'bar' }, ui.name, el('span', { class: 'sp' }), ui.no, ui.save),
      el('div', { class: 'bar tools', role: 'toolbar', 'aria-label': 'Công cụ sửa ảnh' }, el('div', { class: 'seg', role: 'group', 'aria-label': 'Thêm vào ảnh' }, TOOLS.map(([k, n, tip]) => t(k, n, tip))), ui.undo, ui.redo, ui.bare, ui.hint, el('span', { class: 'sp' }), ui.zoom), ui.say,
      el('div', { class: 'work' }, ui.stage, el('aside', { 'aria-label': 'Đã thêm và chú thích' }, el('section', null, el('h2', { text: 'Đã thêm' }), ui.list), el('section', null, el('h2', null, el('label', { for: 'picCap', text: 'Chú thích trong file' })), ui.cap), el('section', null, el('h2', { text: 'Dùng ở' }), ui.where = el('p', { class: 'mu' })))));
    ui.svg.addEventListener('pointerdown', down); ui.svg.addEventListener('pointermove', move); ui.svg.addEventListener('pointerup', up); ui.svg.addEventListener('pointercancel', up);
    ui.svg.addEventListener('dblclick', (e) => { const n = hit(spot(e), 4 / scale); if (tool === 'pick' && n >= 0 && marks[n].k === 'WORDS') write(n); });
    ui.stage.addEventListener('wheel', (e) => { if (!e.ctrlKey) return; e.preventDefault(); const l = ['0.5', '1', '2'], n = l.findIndex((v) => +v > scale + 0.01), k = e.deltaY < 0 ? (n < 0 ? 2 : n) : (n < 0 ? 1 : n - 2); zoom = k < 0 ? 'fit' : l[k]; ui.zoom.value = zoom; draw(); }, { passive: false });
  }
  box.addEventListener('keydown', keys);
  box.addEventListener('cancel', (e) => { e.preventDefault(); });
  box.addEventListener('close', () => { const back = o && o.back; o = null; W = 0; hist = []; writing = null; drag = null; if (back) back(); });
  addEventListener('resize', () => { if (o && W) draw(); });

  return {
    /** @param p title, src, look as Burp gave it or null, caption, where, save(look, caption) which answers {ok, note}, back when it is closed */
    async open(p) {
      o = p; W = H = 0; crop = null; marks = []; hist = []; at = 0; sel = -1; tool = 'COVER'; busy = false;
      build();
      ui.name.textContent = p.title; ui.cap.value = p.caption || ''; ui.where.textContent = p.where; ui.save.disabled = true;
      box.showModal();
      const fine = await new Promise((ok) => { ui.img.onload = () => ok(true); ui.img.onerror = () => ok(false); ui.img.src = p.src; });
      if (o !== p) return;
      if (!fine) { ui.paper.hidden = true; ui.wrong.hidden = false; ui.wrong.textContent = 'Không mở được ảnh này. File ảnh có thể chưa đồng bộ về máy.'; ui.no.focus(); return; }
      try { await document.fonts.load('600 20px "Be Vietnam Pro"', 'Ghi chữ'); } catch (e) { /* another letter shape then */ }
      if (o !== p) return;
      W = ui.img.naturalWidth; H = ui.img.naturalHeight;
      if (p.look) { const c = p.look.crop; crop = c ? { x: c[0], y: c[1], w: c[2], h: c[3] } : null; marks = p.look.marks.map(([k, x1, y1, x2, y2, t]) => ({ k, x1, y1, x2, y2, t })); }
      zoom = H > 2.2 * W ? 'wide' : 'fit'; ui.zoom.value = zoom;
      first = copy(); hist = [first]; at = 0;
      draw(); ui.stage.focus({ preventScroll: true });
    }
  };
};
