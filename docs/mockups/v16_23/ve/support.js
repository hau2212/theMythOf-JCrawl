/* Bo chay toi gian de mo cac ban ve nay bang trinh duyet, khong can mang. Chi hieu dung cac the ban ve dung. */
(function () {
  class DCLogic { constructor(p) { this.props = p || {}; this.state = {}; } setState(o) { Object.assign(this.state, typeof o === 'function' ? o(this.state) : o); this.__draw(); } }
  window.DCLogic = DCLogic;
  const HOLE = /\{\{\s*([\w.$]+)\s*\}\}/g;
  addEventListener('DOMContentLoaded', () => {
    const src = document.querySelector('x-dc'), helmet = src.querySelector('helmet');
    if (helmet) { [...helmet.children].forEach((c) => document.head.append(c)); helmet.remove(); }
    const Logic = new Function('DCLogic', document.querySelector('script[data-dc-script]').textContent + '\nreturn Component;')(DCLogic);
    const c = new Logic({}), out = document.createElement('div');
    src.before(out); src.remove();
    const val = (p, v) => p === 'true' ? true : p === 'false' ? false : p.split('.').reduce((o, k) => o == null ? o : o[k], v);
    const build = (n, v) => {
      if (n.nodeType === 3) return [document.createTextNode(n.data.replace(HOLE, (_, p) => val(p, v)))];
      if (n.nodeType !== 1) return [];
      if (n.localName === 'sc-if') return val(n.getAttribute('value').replace(/[{}\s]/g, ''), v) ? [...n.childNodes].flatMap((x) => build(x, v)) : [];
      const e = n.cloneNode(false);
      for (const a of [...e.attributes]) {
        const one = /^\{\{\s*([\w.$]+)\s*\}\}$/.exec(a.value);
        if (/^on[a-z]/.test(a.name)) { e.removeAttribute(a.name); e['on' + (a.name === 'onchange' ? 'input' : a.name.slice(2))] = one && val(one[1], v); }
        else if (a.value.includes('{{')) e.setAttribute(a.name, a.value.replace(HOLE, (_, p) => val(p, v)));
      }
      e.append(...[...n.childNodes].flatMap((x) => build(x, v)));
      return [e];
    };
    const same = (a, b) => a.nodeType === b.nodeType && a.localName === b.localName;
    const patch = (a, b) => {
      if (a.nodeType === 3) { if (a.data !== b.data) a.data = b.data; return; }
      for (const x of [...a.attributes]) if (!b.hasAttribute(x.name)) a.removeAttribute(x.name);
      for (const x of [...b.attributes]) if (a.getAttribute(x.name) !== x.value) a.setAttribute(x.name, x.value);
      a.onclick = b.onclick; a.oninput = b.oninput;
      if (a.localName === 'input' && document.activeElement !== a) a.value = b.getAttribute('value') || '';
      kids(a, [...b.childNodes]);
    };
    const kids = (p, next) => {
      const old = [...p.childNodes];
      next.forEach((n, i) => { const o = old[i]; if (!o) p.append(n); else if (same(o, n)) patch(o, n); else o.replaceWith(n); });
      old.slice(next.length).forEach((o) => o.remove());
    };
    c.__draw = () => kids(out, [...src.childNodes].flatMap((n) => build(n, c.renderVals())));
    window.__dc = c; c.__draw();
  });
})();
