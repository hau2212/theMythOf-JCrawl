#!/usr/bin/env python3
"""V_16.23 - ve cac ban ve trang "Theo nhanh". Du lieu gia. Chay: python3 ve.py  (ghi vao thu muc ve/, mo bang trinh duyet)."""
import json, os, re

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "ve")

# ------------------------------------------------------------------ icon: net 1.6, khung 16
GLYPH = {
    "home": '<path d="M2.5 7.5 8 3l5.5 4.5V13h-4V9.5h-3V13h-4z"/>',
    "page": '<path d="M4 2.5h8v11H4zM6 5.5h4M6 8h4M6 10.5h2.5"/>',
    "menu": '<path d="M3 4.5h10M3 8h10M3 11.5h10"/>',
    "tab": '<path d="M2 12.5v-6h1.5v-3h4.5v3h6v6zM8 6.5v-3h4v3"/>',
    "button": '<path d="M4 2.5 12.5 8 8.7 8.9 6.7 12.5z"/><path d="m9.5 10 2.5 3"/>',
    "popup": '<path d="M2.5 10.5v-7h8"/><path d="M5.5 6h8v7h-8zM5.5 8.2h8"/>',
    "form": '<path d="M2.5 3.5h11v3h-11zM2.5 9.5h11v3h-11z"/>',
    "search": '<circle cx="7" cy="7" r="4"/><path d="m10 10 3.5 3.5"/>',
    "cart": '<path d="M2 3h2l1.6 7h6.6L13.5 5H4.6"/><circle cx="6.5" cy="12.8" r=".9"/><circle cx="11.3" cy="12.8" r=".9"/>',
    "user": '<circle cx="8" cy="5.5" r="2.6"/><path d="M3 13.2c.5-2.7 2.4-4 5-4s4.5 1.3 5 4"/>',
    "users": '<circle cx="6" cy="5.7" r="2.3"/><path d="M1.7 13c.4-2.5 2-3.7 4.3-3.7s3.9 1.2 4.3 3.7M10.3 3.6a2.3 2.3 0 0 1 0 4.2M12 9.7c1.4.5 2.1 1.6 2.3 3.3"/>',
    "lock": '<path d="M3.5 7.5h9v5.5h-9zM5.5 7.5V5.3a2.5 2.5 0 0 1 5 0v2.2"/>',
    "folder": '<path d="M2 12.5v-9h4.3l1.4 1.7H14v7.3z"/>',
    "file": '<path d="M4 2.5h5l3 3v8H4zM9 2.5v3h3"/>',
}
TYPE = {"home": "Trang chủ", "page": "Trang", "menu": "Menu", "tab": "Tab", "button": "Nút", "popup": "Popup", "form": "Form",
        "search": "Tìm kiếm", "cart": "Giỏ hàng", "user": "Tài khoản", "users": "Nhóm quyền", "lock": "Quản trị", "folder": "Thư mục", "file": "File tĩnh"}
UI = {
    "down": '<path d="m4 6 4 4 4-4"/>', "up": '<path d="m4 10 4-4 4 4"/>', "right": '<path d="m6 4 4 4-4 4"/>',
    "send": '<path d="M2.5 3 14 8 2.5 13l1.8-5zM4.3 8H9"/>', "save": '<path d="m3 8.5 3.3 3.2L13 4.5"/>',
    "undo": '<path d="M5.5 3 2.5 6l3 3M2.5 6H10a3.3 3.3 0 0 1 0 6.6H7"/>', "json": '<path d="M6 3c-2 0-1.5 2-1.5 3S4 8 3 8c1 0 1.5 1 1.5 2S4 13 6 13M10 3c2 0 1.5 2 1.5 3S12 8 13 8c-1 0-1.5 1-1.5 2s.5 3-1.5 3"/>',
    "more": '<path d="M3.5 8h.01M8 8h.01M12.5 8h.01" stroke-width="2.4"/>', "plus": '<path d="M8 3v10M3 8h10"/>',
    "find": GLYPH["search"], "tune": '<path d="M2.5 4.5h11M2.5 8h11M2.5 11.5h11"/><circle cx="5.5" cy="4.5" r="1.5" fill="var(--bar)"/><circle cx="10.5" cy="8" r="1.5" fill="var(--bar)"/><circle cx="6.5" cy="11.5" r="1.5" fill="var(--bar)"/>',
    "shield": '<path d="M8 2.5 13 4v4c0 3-2 4.8-5 5.8C5 12.8 3 11 3 8V4z"/>', "pen": '<path d="m3 13 .7-2.9L10.5 3.3l2.2 2.2-6.8 6.8z"/>',
    "open": '<path d="M3 6V3h3M13 10v3h-3M3 3l4 4M13 13 9 9"/>', "move": '<path d="M2.5 12.5v-9h4l1.4 1.7h5.6v7.3zM6 9h4.5M8.8 7.2 10.5 9l-1.7 1.8"/>', "close": '<path d="m4 4 8 8M12 4l-8 8"/>',
    "tree": '<path d="M2.5 2.5h4v3h-4zM9.5 6.5h4v3h-4zM9.5 11h4v3h-4zM4.5 5.5v7h5M4.5 8h5"/>', "gear": '<circle cx="8" cy="8" r="2.2"/><path d="M8 2v2M8 12v2M2 8h2M12 8h2M3.8 3.8l1.4 1.4M10.8 10.8l1.4 1.4M12.2 3.8l-1.4 1.4M5.2 10.8l-1.4 1.4"/>',
    "inbox": '<path d="M2.5 9 4 3.5h8L13.5 9v3.5h-11zM2.5 9h3l1 1.5h3l1-1.5h3"/>',
}


def svg(d, s=16, cls=""):
    return f'<svg class="{cls}" width="{s}" height="{s}" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">{d}</svg>'


def ui(k, s=16):
    return svg(UI[k], s)


def ic(kind, tone):
    return f'<span class="ic t-{tone}">{svg(GLYPH[kind], 14, "g")}<span class="w">{TYPE[kind]}</span></span>'


def ib(k, tip, extra="", cls=""):
    """Nut chi co icon: vuong, co ten va goi y khi re chuot hoac Tab toi."""
    return f'<button type="button" class="ib {cls}" aria-label="{tip}" {extra}>{ui(k)}<span class="tip">{tip}</span></button>'


# ------------------------------------------------------------------ du lieu gia
R5, R4, R2, R0 = (5, 0), (4, 0), (2, 1), (0, 0)  # goi duoc, trong do le ra khong duoc
D = [  # cap, loai, mau, ten, [api]; api = stt, method, path, ma, do dai, vai tro, can lam
    (0, "home", "slate", "Toppage", []),
    (1, "form", "blue", "Đăng nhập", [
        (1, "POST", "/api/v1/login", 200, "512", R5, ""), (2, "GET", "/api/v1/profile", 200, "1.204", R4, "")]),
    (1, "search", "teal", "Tìm kiếm", [
        (3, "GET", "/api/v1/search", 200, "8.420", R5, ""), (4, "GET", "/api/v1/suggest", 200, "640", R5, ""), ("s", 12)]),
    (1, "page", "violet", "Đơn hàng", []),
    (2, "tab", "violet", "Danh sách", [
        (5, "GET", "/api/v1/orders", 200, "18.932", R4, ""), (6, "GET", "/api/v1/orders/summary", 200, "744", R4, "")]),
    (2, "popup", "violet", "Chi tiết", [
        (7, "GET", "/api/v1/orders/{id}", 200, "2.310", R2, "Nghi sai quyền"), (8, "GET", "/api/v1/orders/{id}/items", 200, "4.118", R0, "Xếp chỗ"),
        (9, "POST", "/api/v1/orders/{id}/cancel", 403, "96", R0, ""), (10, "GET", "/api/v1/orders/{id}/invoice", 200, "52.004", R0, "Trùng 2 chỗ")]),
    (1, "cart", "amber", "Giỏ hàng", [
        (11, "GET", "/api/v1/cart", 200, "1.020", R5, ""), (12, "POST", "/api/v1/cart/items", 201, "188", R5, ""), (13, "DELETE", "/api/v1/cart/items/{id}", 204, "0", R4, "")]),
    (0, "lock", "rose", "Quản trị", []),
    (1, "users", "rose", "Người dùng", [
        (14, "GET", "/api/v1/admin/users", 200, "22.610", R2, "Nghi sai quyền"), (15, "PUT", "/api/v1/admin/users/{id}/role", 200, "64", R0, "")]),
]
WORK = "Chi tiết"
PICK = 7


def count(i):
    n = sum(1 for a in D[i][4] if a[0] != "s")
    for x in D[i + 1:]:
        if x[0] <= D[i][0]:
            break
        n += sum(1 for a in x[4] if a[0] != "s")
    return n


def trail(i):
    out, lv = [D[i][3]], D[i][0]
    for j in range(i - 1, -1, -1):
        if D[j][0] < lv:
            out.insert(0, D[j][3]); lv = D[j][0]
    return out


WI = [k for k, x in enumerate(D) if x[3] == WORK][0]


def path(p):
    cut = p.rstrip("/").rfind("/")
    if p.endswith("}"):
        cut = p.rfind("/", 0, cut)
    hot = lambda s: re.sub(r"\{(\w+)\}", r'<span class="id">{\1}</span>', s)
    return f'<span class="p"><span class="d">{hot(p[:cut + 1])}</span>{hot(p[cut + 1:])}</span>'


def roles(r):
    n, bad = r
    if n == 0:
        return '<span class="mut">Chưa gửi</span>'
    sq = "".join(f'<i class="{"no" if n - bad <= k < n else "on" if k < n else ""}"></i>' for k in range(5))
    return f'<span class="ro"><span class="sq" aria-hidden="true">{sq}</span>{n}/5 gọi được</span>'


def todo(t):
    return "<br>" if not t else f'<span class="todo {"bad" if t.startswith("Nghi") else ""}">{t}</span>'


ACTS = '<span class="ra">' + ib("send", "Gửi API này cho các vai trò", cls="s") + ib("move", "Chuyển sang nhánh khác", cls="s") + ib("more", "Thêm thao tác", cls="s") + "</span>"
W = [("STT", 4), ("Method", 6), ("Path", 46), ("Status", 5), ("Length", 7), ("Vai trò", 14), ("Cần làm", 18)]


def cells(a, pad=""):
    if a[0] == "s":
        return ['<br>', '<br>', f'<span class="stat">{ui("right", 14)}{svg(GLYPH["file"], 14)}{a[1]} file tĩnh: ảnh, font, css, js</span>', '<br>', '<br>', '<br>', '<br>']
    s, m, p, st, ln, r, t = a
    return [f'<span class="mut">{s}</span>', f'<span class="m {m}">{m}</span>', path(p), f'<span class="st s{st // 100}">{st}</span>', f'<span class="mut">{ln}</span>', roles(r), f'<span class="last">{todo(t)}{ACTS}</span>']


def row(a, cls="", first=False):
    out, num = [], (0, 4)
    for k, c in enumerate(cells(a)):
        w = f'width: {W[k][1]}%; ' if first else ""
        al = "text-align: right; " if k in num else ""
        tag = 'th scope="row"' if k == 2 else "td"
        out.append(f'<{tag} style="{w}{al}">{c}</{tag.split()[0]}>')
    return f'<tr class="{cls}">' + "".join(out) + "</tr>"


def head():
    return "<thead><tr>" + "".join(f'<th scope="col" style="width: {w}%; {"text-align: right" if k in (0, 4) else ""}">{n}</th>' for k, (n, w) in enumerate(W)) + "</tr></thead>"


# ------------------------------------------------------------------ mau va chu
CSS = """
body{margin:0}a{color:#6ea8ff}a:hover{color:#9cc3ff}
.app{--bg:#292b2e;--bar:#313438;--in:#232528;--ln:#464a50;--l2:#383b40;--fg:#e8eaec;--mut:#aab0b7;--dim:#959ca5;--sel:#26406b;--sb:#4d86e0;--acc:#8ab8ff;--ab:#2f6fd0;--hov:#33373c;--ok:#7fd39a;--bad:#ff9d92;--warn:#f0b95a;--tint:16%;--d1:#4a3a1c;--d2:#5d4614;--a1:#1f3b57;--a2:#27527d;
--slate:#b9c1ca;--blue:#8ab8ff;--teal:#5fd4c4;--violet:#c9a8ff;--amber:#f0b95a;--rose:#ff9db0;--Tslate:#5a636e;--Tblue:#2f6fd0;--Tteal:#12776b;--Tviolet:#7a4bd4;--Tamber:#94580a;--Trose:#b53a57;
font-family:'Be Vietnam Pro',system-ui,sans-serif;font-size:13px;line-height:18px;color:var(--fg);background:var(--bg);width:100%;box-sizing:border-box;display:flex}
.app{color-scheme:dark;scrollbar-width:thin;scrollbar-color:#5b626b transparent}.app.light{color-scheme:light;scrollbar-color:#b4bbc4 transparent;--bg:#ffffff;--bar:#f4f5f7;--in:#fafbfc;--ln:#cfd4da;--l2:#e4e7eb;--fg:#1c1f23;--mut:#565e68;--dim:#646c76;--sel:#dbe8ff;--sb:#2f6fd0;--acc:#1f5fc4;--hov:#f0f3f7;--ok:#1a7a3e;--bad:#b3261e;--warn:#8a5300;--tint:11%;--d1:#fff3d6;--d2:#ffe2a3;--a1:#e2f0ff;--a2:#bfdcff;
--slate:#4d5661;--blue:#1f5fc4;--teal:#0f6b60;--violet:#6a3cc4;--amber:#865008;--rose:#a52f4b}
.app *{box-sizing:border-box}
.app button{font:inherit;color:inherit;cursor:pointer}
.app :focus-visible{outline:2px solid var(--acc);outline-offset:1px}
.mono,.p,.m{font-family:'JetBrains Mono',ui-monospace,monospace}
.mut{color:var(--mut)}.b{font-weight:600}
.col{display:flex;flex-direction:column;min-width:0}.grow{flex:1 1 0;min-width:0;min-height:0}
.t-slate{--c:var(--slate);--t:var(--Tslate)}.t-blue{--c:var(--blue);--t:var(--Tblue)}.t-teal{--c:var(--teal);--t:var(--Tteal)}.t-violet{--c:var(--violet);--t:var(--Tviolet)}.t-amber{--c:var(--amber);--t:var(--Tamber)}.t-rose{--c:var(--rose);--t:var(--Trose)}
.ic{display:inline-flex;align-items:center;justify-content:center;flex:none;width:22px;height:22px;border-radius:5px;color:#fff;background:var(--t)}.ic .w{display:none;font-size:11px;line-height:16px;font-weight:600}
.i-net .ic{background:none;color:var(--c);width:18px}.i-net .ic .g{width:18px;height:18px}
.i-chu .ic{width:auto;padding:0 6px;height:20px}.i-chu .ic .g{display:none}.i-chu .ic .w{display:block}
.ib{position:relative;width:30px;height:30px;display:inline-flex;align-items:center;justify-content:center;border:1px solid var(--ln);border-radius:6px;background:none;padding:0;flex:none}.ib:hover{background:var(--hov)}.ib.s{width:26px;height:26px;border-color:transparent}.ib.s:hover{border-color:var(--ln)}
.tip{position:absolute;top:calc(100% + 6px);right:0;white-space:nowrap;background:#111315;color:#fff;border:1px solid #50555c;border-radius:5px;padding:4px 8px;font-size:12px;line-height:16px;display:none;z-index:30;pointer-events:none}.ib:hover .tip,.ib:focus-visible .tip{display:block}
.bt{height:30px;padding:0 10px;border:1px solid var(--ln);border-radius:6px;background:none;display:inline-flex;align-items:center;gap:6px;white-space:nowrap;flex:none}.bt:hover{background:var(--hov)}.bt.send{background:#c2410c;border-color:#c2410c;color:#fff;font-weight:600}.bt.pri{background:var(--ab);border-color:var(--ab);color:#fff;font-weight:600}.bt.on{border-color:var(--sb);color:var(--acc)}
.seg{display:inline-flex;border:1px solid var(--ln);border-radius:6px;padding:2px;gap:2px;flex:none}.seg button{border:0;background:none;height:24px;padding:0 10px;border-radius:4px;color:var(--mut);white-space:nowrap}.seg button.on{background:var(--sel);color:var(--acc);font-weight:600}.app.light .seg button.on{color:#174a9c}
.bar{display:flex;align-items:center;gap:8px;padding:5px 12px;background:var(--bar);border-bottom:1px solid var(--ln);min-height:40px;position:relative}
.rec{display:inline-flex;align-items:center;gap:7px;height:30px;padding:0 10px;border-radius:6px;border:1px solid #a8483f;background:#5a2b28;color:#ffd9d4;font-weight:600;white-space:nowrap;flex:none}.app.light .rec{background:#fde4e1;color:#96241b;border-color:#e0a29b}.rec i{width:9px;height:9px;border-radius:50%;background:currentColor}
.dest{display:inline-flex;align-items:center;gap:8px;height:30px;padding:0 10px;border:1px solid var(--ln);border-radius:6px;white-space:nowrap;min-width:0;background:none}.dest b{font-weight:600}
.sep{color:var(--dim);margin:0 var(--gap)}
.sp{flex:1 1 0}
.grp{display:inline-flex;align-items:center;gap:8px;height:30px;white-space:nowrap}.grp>.l{color:var(--mut)}
.sw{width:34px;height:20px;border-radius:10px;border:1px solid var(--ln);background:var(--in);position:relative;padding:0}.sw::after{content:"";position:absolute;left:2px;top:2px;width:14px;height:14px;border-radius:50%;background:var(--mut)}
.nav{width:52px;flex:none;background:var(--bar);border-right:1px solid var(--ln);display:flex;flex-direction:column;align-items:center;gap:6px;padding-top:8px}.nav .ib{width:38px;height:38px;border-color:transparent;color:var(--mut)}.nav .ib.on{background:var(--sel);color:var(--acc)}.nav .tip{left:calc(100% + 6px);right:auto;top:8px}
.pop{position:absolute;top:calc(100% + 4px);left:420px;width:364px;background:var(--bar);border:1px solid var(--ln);border-radius:8px;padding:14px;z-index:20;display:flex;flex-direction:column;gap:12px}.pop label{display:grid;grid-template-columns:120px 1fr 44px;align-items:center;gap:8px}.pop input{width:100%;accent-color:#4d86e0}.pop .r{display:flex;align-items:center;gap:8px}.pop .r>span:first-child{width:120px;flex:none}.pop output{text-align:right;color:var(--mut)}
table.t{width:100%;border-collapse:separate;border-spacing:0;overflow:clip;table-layout:fixed}.t td,.t th{height:var(--row);padding:0 10px;font-weight:400;text-align:left;border-bottom:1px solid var(--l2);white-space:nowrap;overflow:hidden}.t thead th{height:28px;color:var(--mut);background:var(--bar);border-bottom:1px solid var(--ln);font-size:12px}.t tbody tr:hover>*{background:var(--hov)}
.t tr.pick>*,.t tbody tr.pick:hover>*{background:var(--sel)}
.p{font-size:13px;display:block;overflow:hidden;text-overflow:ellipsis}.p .d{color:var(--dim)}.p .id{color:var(--warn)}.pick .p .d{color:var(--mut)}
.m{font-size:12px;font-weight:700}.GET{color:var(--ok)}.POST{color:var(--blue)}.PUT{color:var(--amber)}.DELETE{color:var(--bad)}
.st{font-weight:600}.s2{color:var(--ok)}.s4{color:var(--bad)}
.ro{display:inline-flex;align-items:center;gap:8px}.sq{display:inline-flex;gap:2px}.sq i{width:8px;height:12px;border:1px solid var(--dim);border-radius:2px}.sq i.on{background:var(--ok);border-color:var(--ok)}.sq i.no{background:var(--bad);border-color:var(--bad)}
.todo{display:inline-flex;align-items:center;height:20px;padding:0 8px;border-radius:10px;border:1px solid var(--warn);color:var(--warn);font-size:12px}.todo.bad{border-color:var(--bad);color:var(--bad)}
.last{display:flex;align-items:center;justify-content:space-between;min-height:26px}.ra{display:none;gap:2px;margin-left:auto}.t tr:hover .ra,.t tr.pick .ra,.t tr:focus-within .ra{display:inline-flex}.last .tip{top:auto;bottom:calc(100% + 4px)}
.stat{display:inline-flex;align-items:center;gap:6px;color:var(--mut)}
.now{display:inline-flex;align-items:center;height:20px;padding:0 8px;border-radius:10px;background:var(--ab);color:#fff;font-size:12px;font-weight:600}
.r-xam .nw{filter:grayscale(1);opacity:.62}.r-an .nw{display:none}
.rp{flex:none;border-top:1px solid var(--ln);background:var(--bg)}.rt{display:flex;align-items:center;gap:8px;padding:0 12px;height:36px;background:var(--bar);border-bottom:1px solid var(--ln)}.tabs{display:flex;align-self:stretch;gap:2px}.tabs button{border:0;background:none;color:var(--mut);padding:0 10px;border-bottom:2px solid transparent}.tabs button.on{color:var(--fg);border-bottom-color:var(--acc);font-weight:600}
.ed{font-family:'JetBrains Mono',ui-monospace,monospace;font-size:12.5px;line-height:19px;padding:8px 12px;white-space:pre;overflow:hidden;margin:0;background:var(--in)}.ed .k{color:var(--acc)}.ed .v{color:var(--ok)}
.bu{display:flex;align-items:center;gap:14px;height:28px;flex:none;padding:0 12px;border-bottom:1px solid var(--l2);color:var(--mut);font-size:12px}.bu b{color:var(--fg);margin-right:4px}.bu .on{color:var(--fg);align-self:stretch;display:flex;align-items:center;border-bottom:2px solid #d9632f}
.foot{height:24px;flex:none;display:flex;align-items:center;gap:16px;padding:0 12px;border-top:1px solid var(--ln);background:var(--bar);color:var(--mut);font-size:12px}
"""


def page(title, body, state, vals, w, h, extra_css="", props=None):
    p = dict(props or {}); p["$preview"] = {"width": w, "height": h}
    pj = json.dumps(p, ensure_ascii=False).replace("&", "&amp;").replace("'", "&#39;")
    return f"""<!doctype html>
<html lang="vi">
<head>
<meta charset="utf-8">
<title>{title}</title>
<script src="./support.js"></script>
</head>
<body>
<x-dc>
<helmet>
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Be+Vietnam+Pro:wght@400;600;700&amp;family=JetBrains+Mono:wght@400;700&amp;display=swap">
<style>{CSS}{extra_css}</style>
</helmet>
{body}
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{pj}'>
class Component extends DCLogic {{
constructor(p) {{ super(p); this.state = {state}; }}
renderVals() {{
const s = this.state, set = (o) => () => this.setState(o), on = (x) => x ? 'on' : '';
return {{ {vals} }};
}}
}}
</script>
</body>
</html>
"""


# ------------------------------------------------------------------ khung chung cua 4 kieu cay
def btn(txt, hole_on, hole_do):
    return f'<button type="button" class="{{{{{hole_on}}}}}" onClick="{{{{{hole_do}}}}}">{txt}</button>'


def topbar(tuning=True):
    pop = f"""<sc-if value="{{{{tune}}}}" hint-placeholder-val="{{{{false}}}}"><div class="pop" role="dialog" aria-label="Hiển thị">
<div class="r"><span class="b">Giãn cách</span><span class="seg">{btn("Khít", "d0", "setD0")}{btn("Vừa", "d1", "setD1")}{btn("Thoáng", "d2", "setD2")}</span></div>
<label><span>Cao mỗi dòng</span><input type="range" min="24" max="46" value="{{{{row}}}}" onChange="{{{{setRow}}}}"><output>{{{{row}}}} px</output></label>
<label><span>Thụt mỗi cấp</span><input type="range" min="12" max="44" value="{{{{ind}}}}" onChange="{{{{setInd}}}}"><output>{{{{ind}}}} px</output></label>
<label><span>Cách giữa các tên</span><input type="range" min="2" max="20" value="{{{{gap}}}}" onChange="{{{{setGap}}}}"><output>{{{{gap}}}} px</output></label>
<div class="r"><span>Icon nhánh</span><span class="seg">{btn("Ô màu", "i1", "setI1")}{btn("Nét", "i2", "setI2")}{btn("Chữ", "i3", "setI3")}</span></div>
<div class="r"><span>Phần còn lại</span><span class="seg">{btn("Hiện đủ", "x0", "setX0")}{btn("Làm xám", "x1", "setX1")}{btn("Ẩn", "x2", "setX2")}</span></div>
<div class="r"><span>Nền</span><span class="seg">{btn("Tối", "n0", "setN0")}{btn("Sáng", "n1", "setN1")}</span></div>
</div></sc-if>""" if tuning else ""
    crumbs = '<span class="sep">/</span>'.join(["Toppage", "Đơn hàng", "<b>Chi tiết</b>"])
    return f"""<div class="bar">
<button type="button" class="rec" onClick="{{{{setTop}}}}"><i></i>Đang bắt</button>
<button type="button" class="dest" onClick="{{{{setTop}}}}"><span>{crumbs}</span>{ui("down", 14)}</button>
<span class="seg"><button type="button" class="on">Theo nhánh</button><button type="button">Theo thời gian</button><button type="button">Bảng API</button></span>
<button type="button" class="bt {{{{tuneOn}}}}" aria-expanded="{{{{tune}}}}" onClick="{{{{setTune}}}}">{ui("tune")}Hiển thị</button>
{pop}
<span class="sp"></span>
<button type="button" class="bt">15 API</button><button type="button" class="bt" style="color: var(--warn)">4 cần làm</button>
{ib("find", "Tìm API, nhánh, lệnh (Ctrl+K)")}
<button type="button" class="bt send">{ui("send")}Gửi 1 mục</button>
<button type="button" class="ib" aria-label="Mở hoặc thu thanh điều khiển" aria-expanded="{{{{top}}}}" onClick="{{{{setTop}}}}"><sc-if value="{{{{top}}}}" hint-placeholder-val="{{{{false}}}}">{ui("up")}</sc-if><sc-if value="{{{{topOff}}}}" hint-placeholder-val="{{{{true}}}}">{ui("down")}</sc-if><span class="tip">Mở hoặc thu thanh điều khiển (F8)</span></button>
</div>
<sc-if value="{{{{top}}}}" hint-placeholder-val="{{{{false}}}}">{controls()}</sc-if>"""


def controls():
    return f"""<div class="bar" style="gap: 24px">
<span class="grp"><span class="l">Bắt request</span><span class="seg"><button type="button">Tắt</button><button type="button" class="on">Đang bắt</button></span></span>
<span class="grp"><span class="l">Gửi vai trò</span><span class="seg"><button type="button" class="on">Không gửi</button><button type="button">Tự gửi</button></span></span>
<span class="grp"><span class="l">Chặn</span><button type="button" class="sw" aria-label="Bật chặn request"></button></span>
<span class="grp"><span class="l">Crawl bằng</span><button type="button" class="bt">Tự nhận diện {ui("down", 14)}</button></span>
<span class="sp"></span>
<span class="grp"><span class="l">Dự án</span><button type="button" class="bt">Dự án mẫu {ui("down", 14)}</button></span>
<button type="button" class="bt">Thao tác {ui("down", 14)}</button></div>"""


def nav():
    return '<nav class="nav" aria-label="Các phần">' + "".join(ib(k, t, cls="on" if k == "tree" else "") for k, t in
        (("tree", "Thu thập"), ("shield", "Phân quyền"), ("inbox", "Hộp việc"), ("json", "Dự án"), ("gear", "Cài đặt"))) + "</nav>"


REQ = """<span class="k">GET</span> /api/v1/orders/2071 HTTP/2
<span class="k">Host:</span> shop.example.test
<span class="k">Cookie:</span> session=u7Qe41kd90; theme=dark
<span class="k">Accept:</span> application/json"""
RES = """HTTP/2 <span class="v">200 OK</span>
<span class="k">Content-Type:</span> application/json

{ <span class="k">"id"</span>: 2071, <span class="k">"status"</span>: <span class="v">"dang_giao"</span>, <span class="k">"total"</span>: 420000 }"""


def burp(name, tabs):
    """Hang tab cua khung soan thao Burp: cua Burp, khong bo duoc."""
    return f'<div class="bu"><b>{name}</b>' + "".join(f'<span class="{"on" if t == "Raw" else ""}">{t}</span>' for t in tabs) + "</div>"


def reqres(h=216):
    return f"""<section class="rp col" style="height: {h}px" aria-label="Request và response">
<div class="rt"><span class="tabs"><button type="button" class="on">Request, response</button><button type="button">Trong Burp history 5</button><button type="button">Bản cũ 0</button></span>
<span class="p" style="flex: 1 1 0"><span class="d">/api/v1/</span>orders/<span class="id">{{id}}</span></span>
<button type="button" class="bt {{{{actOn}}}}" aria-expanded="{{{{acts}}}}" onClick="{{{{setActs}}}}">Thao tác {ui("down", 14)}</button></div>
<sc-if value="{{{{acts}}}}" hint-placeholder-val="{{{{false}}}}">{actions()}</sc-if>
<div style="display: flex; flex: 1 1 0; min-height: 0"><div class="col grow" style="border-right: 1px solid var(--ln)">{burp("Request", ("Pretty", "Raw", "Hex"))}<pre class="ed grow">{REQ}</pre></div><div class="col grow">{burp("Response", ("Pretty", "Raw", "Hex", "Render"))}<pre class="ed grow">{RES}</pre></div></div>
</section>"""


def actions():
    return f"""<div class="rt" style="height: 40px"><button type="button" class="bt send">{ui("send")}Gửi ngay</button><button type="button" class="bt">{ui("save")}Lưu request</button><button type="button" class="bt">{ui("json")}Định dạng JSON</button><button type="button" class="bt">{ui("undo")}Khôi phục</button><span class="sp"></span><button type="button" class="bt">{ui("pen")}Đánh dấu {{id}}</button><button type="button" class="bt">{ui("shield")}Chặn &amp; gửi lại</button><button type="button" class="bt">{ui("open")}Soạn request</button></div>"""


STATE = "{ row: 32, ind: 24, gap: 8, tune: false, top: false, acts: false, icon: 'o', rest: 0, light: false }"
VALS = """cls: 'app i-' + ({ o: 'o', n: 'net', c: 'chu' })[s.icon] + (s.light ? ' light' : '') + ['', ' r-xam', ' r-an'][s.rest],
x0: on(s.rest === 0), x1: on(s.rest === 1), x2: on(s.rest === 2), setX0: set({ rest: 0 }), setX1: set({ rest: 1 }), setX2: set({ rest: 2 }),
row: s.row, ind: s.ind, gap: s.gap, tune: s.tune, top: s.top, topOff: !s.top, acts: s.acts, tuneOn: on(s.tune), actOn: on(s.acts),
setTune: set({ tune: !s.tune }), setTop: set({ top: !s.top }), setActs: set({ acts: !s.acts }),
setRow: (e) => this.setState({ row: +e.target.value }), setInd: (e) => this.setState({ ind: +e.target.value }), setGap: (e) => this.setState({ gap: +e.target.value }),
d0: on(s.row === 26), d1: on(s.row === 32), d2: on(s.row === 40), setD0: set({ row: 26, ind: 18, gap: 5 }), setD1: set({ row: 32, ind: 24, gap: 8 }), setD2: set({ row: 40, ind: 32, gap: 12 }),
i1: on(s.icon === 'o'), i2: on(s.icon === 'n'), i3: on(s.icon === 'c'), setI1: set({ icon: 'o' }), setI2: set({ icon: 'n' }), setI3: set({ icon: 'c' }),
n0: on(!s.light), n1: on(s.light), setN0: set({ light: false }), setN1: set({ light: true })"""


def screen(title, main, css="", state=None, vals=None):
    foot = '<div class="foot"><span>Đang chọn API 7 trong Toppage / Đơn hàng / Chi tiết</span><span class="sp"></span><span>Không tự gửi vai trò</span><span>Chặn: tắt</span><span>Tự đẩy: tắt</span></div>'
    body = f"""<div class="{{{{cls}}}}" style="height: 100vh; min-height: 900px; --row: {{{{row}}}}px; --ind: {{{{ind}}}}px; --gap: {{{{gap}}}}px">
{nav()}
<div class="col grow">
{topbar()}
{main}
{foot}
</div>
</div>"""
    return page(title, body, state or STATE, vals or VALS, 1600, 900, css)


def crumb(names, tag="b"):
    return '<span class="sep">/</span>'.join([f'<span class="mut">{n}</span>' for n in names[:-1]] + [f"<{tag}>{names[-1]}</{tag}>"])


# ---- A. Muc luc: moi nhanh mot tieu de, API nam thang hang ben duoi
def kieu_a():
    out = ['<div class="hd">' + "".join(f'<span style="width: {w}%; {"text-align: right" if k in (0, 4) else ""}">{n}</span>' for k, (n, w) in enumerate(W)) + "</div>"]
    for i, (lv, kind, tone, name, apis) in enumerate(D):
        if not apis:
            continue
        work = name == WORK
        n = sum(1 for a in apis if a[0] != "s")
        tail = '<span class="now">Đang làm</span>' if work else ""
        out.append(f'<div class="sec t-{tone} {"work" if work else "nw"}">{ui("down", 14)}{ic(kind, tone)}<h2>{crumb(trail(i))}</h2><span class="mut">{n} API</span>{tail}<span class="sp"></span><button type="button" class="bt s">{ui("send", 14)}Gửi nhánh</button>{ib("more", "Thao tác với nhánh", cls="s")}</div>')
        hid = '<thead class="vh"><tr>' + "".join(f'<th scope="col" style="width: {w}%">{t}</th>' for t, w in W) + "</tr></thead>"
        out.append(f'<table class="t {"" if work else "nw"}" aria-label="API của {name}">{hid}<tbody>' + "".join(row(a, "pick" if a[0] == PICK else "") for a in apis) + "</tbody></table>")
    css = """.list{overflow:auto;padding:0 0 12px}.hd{display:flex;position:sticky;top:0;z-index:3;height:28px;align-items:center;background:var(--bar);border-bottom:1px solid var(--ln);color:var(--mut);font-size:12px}.hd span{padding:0 10px}
.sec{display:flex;align-items:center;gap:10px;height:calc(var(--row) + 6px);padding:0 10px;margin-top:calc(var(--gap) + 4px);background:var(--bar);border-top:1px solid var(--ln);border-bottom:1px solid var(--ln);position:sticky;top:28px;z-index:2}.sec h2{margin:0;font-size:14px;line-height:20px;font-weight:400}.sec h2 b{font-weight:700;color:var(--fg)}
.sec.work{background:color-mix(in srgb,var(--t) 38%,var(--bg));border-color:var(--c)}.sec.work h2 .mut,.sec.work .mut{color:var(--fg)}.bt.s{height:26px;font-size:12px}.vh th{height:0!important;padding:0!important;border:0!important;font-size:0!important;line-height:0}"""
    return screen("A. Mục lục", f'<main class="list grow">{"".join(out)}</main>{reqres()}', css)


# ---- B. Cay manh: mot chieu cao dong, duong ke mong, mau chi nam o icon
WB = [("Nhánh / API", 57), ("Status", 5), ("Length", 7), ("Vai trò", 13), ("Cần làm", 18)]


def kieu_b():
    rows, inwork = [], None
    order = "<thead><tr>" + "".join(f'<th scope="col" style="width: {w}%; {"text-align: right" if k == 2 else ""}">{n}</th>' for k, (n, w) in enumerate(WB)) + "</tr></thead>"
    for i, (lv, kind, tone, name, apis) in enumerate(D):
        work = name == WORK
        guides = "".join(f'<i style="left: calc(17px + var(--ind) * {k})"></i>' for k in range(lv))
        tag = '<span class="now">Đang làm</span>' if work else ""
        rows.append(f'<tr class="br t-{tone} {"work" if work else "" if name in trail(WI) else "nw"}"><th scope="row"><span class="n" style="padding-left: calc(var(--ind) * {lv})"><span class="gd">{guides}</span>{ui("down", 14)}{ic(kind, tone)}<b>{name}</b><span class="mut">{count(i)} API</span>{tag}</span></th><td><br></td><td><br></td><td><br></td><td><span class="last">{ACTS.replace("Gửi API này", "Gửi cả nhánh")}</span></td></tr>')
        for a in apis:
            g2 = "".join(f'<i style="left: calc(17px + var(--ind) * {k})"></i>' for k in range(lv + 1))
            c = cells(a)
            lead = c[2] if a[0] == "s" else f'<span class="no mut">{a[0]}</span>{c[1]}{c[2]}'
            rows.append(f'<tr class="{"pick" if a[0] == PICK else ""} {"in" if work else "nw"} t-{tone}"><th scope="row"><span class="n" style="padding-left: calc(var(--ind) * {lv + 1})"><span class="gd">{g2}</span>{lead}</span></th><td>{c[3]}</td><td style="text-align: right">{c[4]}</td><td>{c[5]}</td><td>{c[6]}</td></tr>')
    css = """.list{overflow:auto}.list .t thead th{position:sticky;top:0;z-index:2}.n{display:flex;align-items:center;gap:8px;position:relative;height:var(--row)}.n .m{width:54px;flex:none}.n .no{width:22px;text-align:right;flex:none}.n .p{flex:1 1 0}.gd i{position:absolute;top:0;bottom:0;width:1px;background:var(--ln)}
.br th b{font-weight:600;margin-left:calc(var(--gap) - 6px)}.br th .mut{margin-left:calc(var(--gap) - 6px)}.t .br.work>*{background:color-mix(in srgb,var(--t) 30%,var(--bg))}.t .br.work th,.t .in th{box-shadow:inset 3px 0 0 var(--c)}"""
    return screen("B. Cây mảnh", f'<main class="list grow"><table class="t" aria-label="Cây nhánh và API">{order}<tbody>{"".join(rows)}</tbody></table></main>{reqres()}', css)


# ---- C. Hai khung: cay nhanh dung yen ben trai, ben phai la API cua nhanh dang chon
def under(i):
    out = []
    for k in range(i + 1, len(D)):
        if D[k][0] <= D[i][0]:
            break
        out.append(k)
    return out


def kieu_c():
    left, right = [], []
    for i, (lv, kind, tone, name, apis) in enumerate(D):
        bad = {"Chi tiết": 3, "Người dùng": 1}.get(name)
        rec = '<span class="rd" role="img" aria-label="Request đang bắt sẽ vào nhánh này" title="Request đang bắt sẽ vào nhánh này"><i></i></span>' if name == WORK else ""
        left.append(f'<li><button type="button" class="nb t-{tone} {{{{c{i}}}}}" onClick="{{{{g{i}}}}}" style="padding-left: calc(8px + var(--ind) * {lv})">{ui("down", 14) if under(i) else "<span class=no></span>"}{ic(kind, tone)}<span class="nm">{name}</span>{rec}{f"<span class=wn>{bad}</span>" if bad else ""}<span class="mut ct">{count(i)}</span></button></li>')
        own = sum(1 for a in apis if a[0] != "s")
        tb = lambda k: f'<table class="t" aria-label="API của {D[k][3]}"><tbody>' + "".join(row(a, "pick" if a[0] == PICK else "", first=z == 0) for z, a in enumerate(D[k][4])) + "</tbody></table>"
        kids = "".join(f'<h3>{ic(D[k][1], D[k][2])}<b>{" / ".join(trail(k)[len(trail(i)):])}</b><span class="mut">{sum(1 for a in D[k][4] if a[0] != "s")} API</span></h3>{tb(k)}' for k in under(i) if D[k][4])
        none = "" if apis else f'<sc-if value="{{{{flat}}}}" hint-placeholder-val="{{{{false}}}}"><p class="none">Nhánh {name} không có API riêng. Bấm Cả nhánh con để xem {count(i)} API bên trong.</p></sc-if>'
        sub = f'<sc-if value="{{{{deep}}}}" hint-placeholder-val="{{{{true}}}}">{kids}</sc-if>' if kids else ""
        head_ = '<div class="hd">' + "".join(f'<span style="width: {w}%; {"text-align: right" if k in (0, 4) else ""}">{n}</span>' for k, (n, w) in enumerate(W)) + "</div>"
        right.append(f"""<sc-if value="{{{{v{i}}}}}" hint-placeholder-val="{{{{{"true" if name == "Đơn hàng" else "false"}}}}}"><div class="ti">{ic(kind, tone)}<h2>{crumb(trail(i))}</h2><span class="mut">{count(i)} API</span><span class="sp"></span><span class="seg">{btn("Chỉ nhánh này", "p0", "setP0")}{btn("Cả nhánh con", "p1", "setP1")}</span><button type="button" class="bt">{ui("send", 14)}Gửi cả nhánh</button></div>
<div class="lt grow">{head_}{tb(i) if apis else ""}{none}{sub}</div></sc-if>""")
    css = """.lf{width:300px;flex:none;border-right:1px solid var(--ln);background:var(--bar)}.lf ul{list-style:none;margin:0;padding:4px 6px;overflow:auto}.nb{width:100%;display:flex;align-items:center;gap:var(--gap);height:var(--row);border:1px solid transparent;border-radius:6px;background:none;text-align:left;padding-right:8px}.nb:hover{background:var(--hov)}.nb.on{background:var(--sel);border-color:var(--sb)}.nb.on .nm{font-weight:700}.nb.on .mut{color:var(--fg)}.nb .no{width:14px;flex:none}.nm{flex:1 1 0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.ct{min-width:18px;text-align:right}.wn{border:1px solid var(--warn);color:var(--warn);border-radius:9px;font-size:11px;line-height:16px;padding:0 6px}
.rd{display:inline-flex;align-items:center;gap:5px;color:var(--bad);font-size:11px;line-height:16px;white-space:nowrap}.rd i{width:7px;height:7px;border-radius:50%;background:currentColor}
.fi{display:flex;align-items:center;gap:8px;margin:8px;height:30px;border:1px solid var(--ln);border-radius:6px;padding:0 8px;background:var(--in);color:var(--mut)}.fi input{border:0;background:none;color:var(--fg);font:inherit;width:100%;outline:0}.fi input::placeholder{color:var(--mut)}.fi:focus-within{border-color:var(--sb)}
.ti{display:flex;align-items:center;gap:12px;padding:8px 12px;border-bottom:1px solid var(--ln)}.ti h2{margin:0;font-size:16px;line-height:22px;font-weight:400}.ti h2 b{font-weight:700}.lt{overflow:auto}.lt h3{display:flex;align-items:center;gap:10px;margin:0;height:calc(var(--row) + 6px);padding:0 12px;font-size:13px;line-height:18px;font-weight:400;background:var(--bar);border-bottom:1px solid var(--ln)}.lt table+h3{border-top:1px solid var(--ln);margin-top:var(--gap)}.list{display:flex}.none{padding:20px 12px;margin:0;color:var(--mut)}
.hd{display:flex;height:28px;align-items:center;color:var(--mut);font-size:12px;border-bottom:1px solid var(--ln)}.hd span{padding:0 10px}.tup .tip{top:auto;bottom:calc(100% + 6px)}"""
    main = f"""<main class="list grow"><section class="lf col" aria-label="Nhánh"><div class="fi">{ui("find", 14)}<input type="text" aria-label="Tìm nhánh" placeholder="Tìm nhánh"></div><ul class="grow">{"".join(left)}</ul>
<div style="display: flex; gap: 6px; padding: 8px"><button type="button" class="bt grow">{ui("plus", 14)}Thêm nhánh</button>{ib("up", "Thu gọn hết", cls="tup")}{ib("more", "Thao tác với nhánh", cls="tup")}</div></section>
<section class="col grow">{"".join(right)}
{reqres()}</section></main>"""
    st = STATE.replace("{ row", "{ at: 3, deep: true, row")
    vs = VALS + ",\ndeep: s.deep, flat: !s.deep, p0: on(!s.deep), p1: on(s.deep), setP0: set({ deep: false }), setP1: set({ deep: true }),\n" + ", ".join(f"v{i}: s.at === {i}, c{i}: on(s.at === {i}), g{i}: set({{ at: {i} }})" for i in range(len(D)))
    return screen("C. Hai khung", main, css, st, vs)


# ---- D. Khoi mau: moi cum chuc nang la mot khoi, dau khoi mang mau
def kieu_d():
    blocks, cur = [], None
    for i, (lv, kind, tone, name, apis) in enumerate(D):
        if lv == 0:
            blocks.append(("top", i, [])); continue
        if lv == 1:
            cur = ("cum", i, []); blocks.append(cur)
        cur[2].append(i)
    out = []
    for typ, i, idx in blocks:
        lv, kind, tone, name, apis = D[i]
        if typ == "top":
            out.append(f'<div class="tp {"" if name in trail(WI) else "nw"}">{ic(kind, tone)}<h2>{name}</h2><span class="mut">{count(i)} API</span><span class="ln"></span></div>'); continue
        work = any(D[k][3] == WORK for k in idx)
        body = ""
        for k in idx:
            if D[k][0] == 2:
                w2 = D[k][3] == WORK
                body += f'<div class="sub">{ui("down", 14)}{ic(D[k][1], tone)}<h4>{D[k][3]}</h4><span class="mut">{count(k)} API</span>{"<span class=now>Đang làm</span>" if w2 else ""}</div>'
            if D[k][4]:
                body += f'<table class="t" aria-label="API của {D[k][3]}"><tbody>' + "".join(row(a, "pick" if a[0] == PICK else "", first=z == 0) for z, a in enumerate(D[k][4])) + "</tbody></table>"
        out.append(f'<section class="bl t-{tone} {"work" if work else "nw"}"><div class="bh">{ui("down", 14)}{ic(kind, tone)}<h3>{name}</h3><span class="mut">{count(i)} API</span><span class="sp"></span><button type="button" class="bt s">{ui("send", 14)}Gửi cụm</button>{ib("more", "Thao tác với cụm", cls="s")}</div>{body}</section>')
    css = """.list{overflow:auto;padding:0 12px 12px;background:var(--in)}.hd{display:flex;position:sticky;top:0;z-index:3;height:28px;align-items:center;background:var(--in);color:var(--mut);font-size:12px;border-bottom:1px solid var(--ln);margin:0 -12px;padding:0 17px 0 12px}.hd span{padding:0 10px}
.tp{display:flex;align-items:center;gap:10px;margin-top:calc(var(--gap) + 6px)}.tp h2{margin:0;font-size:15px;line-height:22px}.tp .ln{flex:1 1 0;height:1px;background:var(--ln)}
.bl{margin-top:var(--gap);border:1px solid var(--ln);border-left:4px solid var(--c);border-radius:6px;overflow:clip;background:var(--bg)}.bh,.sub{display:flex;align-items:center;gap:10px;padding:0 10px}.bh{height:calc(var(--row) + 6px);background:color-mix(in srgb,var(--t) 42%,var(--bg))}.app.light .bh{background:color-mix(in srgb,var(--t) 16%,var(--bg))}.bh .mut{color:var(--fg)}.bh h3{margin:0;font-size:14px;line-height:20px;font-weight:700}
.sub{height:var(--row);background:color-mix(in srgb,var(--t) 14%,var(--bg));border-top:1px solid var(--l2);border-bottom:1px solid var(--l2);padding-left:calc(10px + var(--ind))}.sub h4{margin:0;font-size:13px;line-height:18px;font-weight:600}.bt.s{height:26px;font-size:12px}.bl .t tr:last-child>*{border-bottom:0}.bl.work{border-color:var(--c)}"""
    hd = '<div class="hd">' + "".join(f'<span style="width: {w}%; {"text-align: right" if k in (0, 4) else ""}">{n}</span>' for k, (n, w) in enumerate(W)) + "</div>"
    return screen("D. Khối màu", f'<main class="list grow">{hd}{"".join(out)}</main>{reqres()}', css)


exec(open(os.path.join(HERE, "ve2.py"), encoding="utf-8").read())
