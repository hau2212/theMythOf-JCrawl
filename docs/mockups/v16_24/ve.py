#!/usr/bin/env python3
"""V_16.24 - ban ve: khung Request / Response va 5 nang cap cua trang "Theo nhanh". Du lieu gia. Chay: python3 ve.py (ghi vao ve/, mo bang trinh duyet)."""
import os, shutil

OLD = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "v16_23")
exec(open(os.path.join(OLD, "ve.py"), encoding="utf-8").read().split("\nexec(open(")[0])     # khung, mau, icon va du lieu gia cua V_16.23
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "ve")
os.makedirs(OUT, exist_ok=True)
shutil.copy(os.path.join(OLD, "ve", "support.js"), OUT)

UI.update({
    "pin": '<path d="M6 2.5h4l-.6 4 2.1 2v1.2h-7V8.5l2.1-2zM8 9.7v4"/>', "narrow": '<path d="M2.5 3h11v10h-11zM6 3v10M11.5 6 9.5 8l2 2"/>', "widen": '<path d="M2.5 3h11v10h-11zM6 3v10M9 6l2 2-2 2"/>',
    "aim": '<circle cx="8" cy="8" r="4.5"/><circle cx="8" cy="8" r="1" fill="currentColor"/><path d="M8 1.5v2M8 12.5v2M1.5 8h2M12.5 8h2"/>', "layers": '<path d="m8 2.5 6 3-6 3-6-3zM2.5 8.5 8 11.2l5.5-2.7M2.5 11.2 8 14l5.5-2.8"/>',
    "onlyl": '<path d="M2 3h12v10H2zM9.5 3v10"/><path d="M4 6h3.5M4 8.5h3.5"/>', "both": '<path d="M2 3h12v10H2zM8 3v10"/>', "onlyr": '<path d="M2 3h12v10H2zM6.5 3v10"/><path d="M8.5 6H12M8.5 8.5H12"/>',
    "side": '<path d="M2 3h12v10H2zM8 3v10"/>', "down2": '<path d="M2 3h12v10H2zM2 8h12"/>', "max": '<path d="M9.5 2.5h4v4M6.5 13.5h-4v-4M13.5 2.5 9 7M2.5 13.5 7 9"/>', "min": '<path d="M13 6.5H9.5V3M3 9.5h3.5V13M9.5 6.5 13.5 2.5M6.5 9.5l-4 4"/>',
})

# ------------------------------------------------------------------ da test, dang do, chua gui
PART = {6}                       # moi gui bang vai vai tro
D[[k for k, x in enumerate(D) if x[3] == "Chi tiết"][0]][4][2] = (9, "POST", "/api/v1/orders/{id}/cancel", 200, "96", (3, 1), "Lỗi server")


def kinds(a):
    s, t, n = a[0], a[6], a[5][0]
    k = ["unsent"] if n == 0 else []
    k += ["look", "access"] if t.startswith("Nghi") else ["look", "broken"] if t.startswith("Lỗi") else ["wait"] if t == "Xếp chỗ" else ["twice"] if t.startswith("Trùng") else []
    return k + (["fine"] if n and not t else [])


KEYS = ("look", "access", "broken", "unsent", "wait", "twice", "fine")


def below(i):
    return [a for k in [i] + under(i) for a in D[k][4] if a[0] != "s"]


def score(i):
    l = below(i)
    return sum(1 for a in l if a[5][0] and a[0] not in PART), sum(1 for a in l if a[0] in PART), len(l)


def bar(i):
    d, p, n = score(i)
    return f'<span class="pb" aria-hidden="true"><i style="width: {100 * d / n:.0f}%"></i><i class="h" style="width: {100 * p / n:.0f}%"></i></span>'


def ring(d, n):
    c = 2 * 3.14159 * 6
    return f'<svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true"><circle cx="8" cy="8" r="6" fill="none" stroke="var(--ln)" stroke-width="2.5"/><circle cx="8" cy="8" r="6" fill="none" stroke="var(--ok)" stroke-width="2.5" stroke-dasharray="{c * d / n:.1f} {c:.1f}" transform="rotate(-90 8 8)"/></svg>'


def prog(i, style="2"):
    d, p, n = score(i)
    full = d == n
    say = f"{d} trong {n} API đã gửi bằng mọi vai trò đang bật" + (f", {p} API mới gửi bằng vài vai trò" if p else "")
    if style == "3":
        rg = ring(d, n)
        return f'<span class="pg" title="{say}">{rg}<span class="mut">{n}</span></span>'
    num = f'<span class="{"okk" if full else "mut"}">{d}/{n}</span>'
    return f'<span class="pg s{style}" title="{say}">{num}{bar(i) if style == "2" else ""}</span>'


BAD = {x[3]: sum(1 for a in x[4] if a[6:] and a[6]) for x in D if any(a[6:] and a[6] for a in x[4])}
PIN = ["Chi tiết", "Người dùng"]


def nrow(i, style="2", pinned=False, hole=True):
    lv, kind, tone, name, _ = D[i]
    rec = '<span class="rd" role="img" aria-label="Đang bắt vào nhánh này" title="Đang bắt vào nhánh này"><i></i></span>' if name == WORK else ""
    wn = f'<span class="wn" title="{BAD[name]} API cần xử lý">{BAD[name]}</span>' if name in BAD else ""
    way = f'<span class="way">{" / ".join(trail(i)[1:-1] or trail(i)[:-1])} /</span>' if pinned else ""
    pad = "8px" if pinned else f"calc(8px + var(--ind) * {lv + 1})"
    arrow = "" if pinned else ui("down", 14) if under(i) else '<span class="no"></span>'
    act = f'class="nb t-{tone} {{{{c{i}}}}}" onClick="{{{{g{i}}}}}"' if hole else f'class="nb t-{tone}"'
    return f'<li><button type="button" {act} style="padding-left: {pad}">{arrow}{ic(kind, tone)}<span class="nm">{way}{name}</span>{rec}{wn}{prog(i, style)}</button></li>'


def allrow(hole=True, style="2"):
    top = [k for k in range(len(D)) if D[k][0] == 0]
    d, p, n = (sum(score(k)[z] for k in top) for z in range(3))
    b = f'<span class="pb" aria-hidden="true"><i style="width: {100 * d / n:.0f}%"></i><i class="h" style="width: {100 * p / n:.0f}%"></i></span>' if style == "2" else ""
    num = f'{ring(d, n)}<span class="mut">{n}</span>' if style == "3" else f'<span class="mut">{d}/{n}</span>'
    act = 'class="nb {{ca}}" onClick="{{ga}}"' if hole else 'class="nb"'
    return f'<li><button type="button" {act} style="padding-left: 8px"><span class="no"></span><span class="ic t-slate">{ui("layers", 18)}</span><span class="nm b">Tất cả nhánh</span><span class="pg s{style}">{num}{b}</span></button></li>'


CSS4 = """.lf{width:300px;flex:none;border-right:1px solid var(--ln);background:var(--bar)}.lf ul{list-style:none;margin:0;padding:4px 6px;overflow:auto}
.nb{width:100%;display:flex;align-items:center;gap:var(--gap);height:var(--row);border:1px solid transparent;border-radius:6px;background:none;text-align:left;padding-right:8px}.nb:hover{background:var(--hov)}.nb.on{background:var(--sel);border-color:var(--sb)}.nb.on .nm{font-weight:700}.nb.on .mut{color:var(--fg)}
.nb .no{width:14px;flex:none}.nb .nm{flex:1 1 0;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.way{color:var(--mut);font-weight:400;margin-right:5px}
.wn{min-width:20px;height:18px;padding:0 5px;border-radius:9px;border:1px solid var(--warn);color:var(--warn);font-size:11px;line-height:16px;text-align:center;flex:none}
.rd{display:inline-flex;color:var(--bad)}.rd i{width:8px;height:8px;border-radius:50%;background:currentColor}
.pg{display:inline-flex;flex-direction:column;align-items:flex-end;gap:3px;width:44px;flex:none;font-size:12px;line-height:14px;font-variant-numeric:tabular-nums}.pg.s1{font-size:13px}.pg:not(.s1):not(.s2){flex-direction:row;align-items:center;justify-content:flex-end;gap:6px;width:44px}
.pb{display:flex;width:44px;height:3px;border-radius:2px;background:var(--ln);overflow:hidden}.pb i{background:var(--ok)}.pb i.h{background:var(--warn)}.okk{color:var(--ok);font-weight:600}
.lh{display:flex;align-items:center;gap:6px;margin:0;padding:8px 14px 2px;color:var(--mut);font-size:12px;line-height:16px;font-weight:400}.lf ul+.lh{border-top:1px solid var(--l2)}
.fi{display:flex;align-items:center;gap:8px;height:30px;border:1px solid var(--ln);border-radius:6px;padding:0 8px;background:var(--in);color:var(--mut)}.fi input{border:0;background:none;color:var(--fg);font:inherit;width:100%;outline:0}.fi input::placeholder{color:var(--mut)}.fi:focus-within{border-color:var(--sb)}
.ti{display:flex;align-items:center;gap:12px;padding:6px 12px;border-bottom:1px solid var(--ln);min-height:42px}.ti h2{margin:0;font-size:16px;line-height:22px;font-weight:400;white-space:nowrap}.ti h2 b{font-weight:700}
.ch{display:flex;align-items:center;gap:6px;height:38px;padding:0 12px;border-bottom:1px solid var(--ln);background:var(--bar)}.chip{height:26px;padding:0 10px;border:1px solid var(--ln);border-radius:13px;background:none;display:inline-flex;align-items:center;gap:7px;white-space:nowrap}.chip:hover{background:var(--hov)}.chip i{width:8px;height:8px;border-radius:50%;background:var(--k)}.chip b{font-weight:600;color:var(--mut)}.chip.on{background:var(--sel);border-color:var(--sb)}.chip.on b{color:var(--fg)}
.lt{overflow:auto}.lt h3{display:flex;align-items:center;gap:10px;margin:0;height:calc(var(--row) + 6px);padding:0 12px;font-size:13px;line-height:18px;font-weight:400;background:var(--bar);border-bottom:1px solid var(--ln)}
.hd{display:flex;height:28px;align-items:center;color:var(--mut);font-size:12px;border-bottom:1px solid var(--ln)}.hd span{padding:0 10px}.list{display:flex}.tup .tip{top:auto;bottom:calc(100% + 6px)}
.f-look .fk:not(.look),.f-access .fk:not(.access),.f-broken .fk:not(.broken),.f-unsent .fk:not(.unsent),.f-wait .fk:not(.wait),.f-twice .fk:not(.twice),.f-fine .fk:not(.fine){display:none}
.t tr.new>*{background:color-mix(in srgb,var(--acc) 15%,transparent)}.t tr.new>:first-child{box-shadow:inset 3px 0 0 var(--acc)}.vb{display:inline-flex;align-items:center;gap:5px;height:20px;padding:0 8px;border-radius:10px;border:1px solid var(--acc);color:var(--acc);font-size:12px}
.st1{width:48px;flex:none;border-right:1px solid var(--ln);background:var(--bar);align-items:center;gap:4px;padding:6px 0}.st1 .ib{width:36px;height:36px;border-color:transparent}.st1 .ib.on{background:var(--sel);border-color:var(--sb)}.st1 .tip{left:calc(100% + 6px);right:auto;top:8px}.st1 hr{width:28px;border:0;border-top:1px solid var(--ln);margin:4px 0}.st1 .ib .wn{position:absolute;top:-2px;right:-3px;background:var(--bar);min-width:16px;height:16px;line-height:14px;padding:0 3px}.st1 .ib .rd{position:absolute;bottom:3px;right:3px}.st1 .ic{background:none;color:var(--c)}
.ib.on{background:var(--sel);color:var(--acc);border-color:var(--sb)}
/* khung request, response */
.pair{display:flex;flex:1 1 0;min-height:0}.pn{flex:1 1 0;min-width:0;min-height:0;display:flex;flex-direction:column}.dv{flex:none;width:7px;cursor:col-resize;background:var(--bar);border-left:1px solid var(--ln);border-right:1px solid var(--ln);display:flex;align-items:center;justify-content:center;color:var(--mut)}.dv::after{content:"";width:3px;height:22px;border-left:1px dotted;border-right:1px dotted}
.pair.down{flex-direction:column}.pair.down .dv{width:auto;height:7px;cursor:row-resize;border:0;border-top:1px solid var(--ln);border-bottom:1px solid var(--ln)}.pair.down .dv::after{width:22px;height:3px;border:0;border-top:1px dotted;border-bottom:1px dotted}
.pair.rq .rs,.pair.rq .dv,.pair.rs1 .rq1,.pair.rs1 .dv{display:none}
.ln{display:flex;align-items:center;gap:8px;height:34px;flex:none;padding:0 6px 0 12px;border-bottom:1px solid var(--l2);white-space:nowrap;background:var(--bg)}.ln .say{color:var(--mut);overflow:hidden;text-overflow:ellipsis;flex:1 1 0;min-width:0}.ln .seg button{height:22px;padding:0 9px;display:inline-flex;align-items:center;gap:5px}.ln .ib{width:28px;height:28px}
.tl{display:contents}.pair:not(.rq):not(.down) .rq1 .tl{display:none}.pair.down .rs .tl{display:none}
.vt{width:34px;flex:none;border:0;border-left:1px solid var(--ln);border-right:1px solid var(--ln);background:var(--bar);display:flex;flex-direction:column;align-items:center;gap:10px;padding:10px 0}.vt:hover{background:var(--hov)}.vt span{writing-mode:vertical-rl;font-weight:600}
.pair.rq .rq1 .cl,.pair.rs1 .rs .cl{display:none}.last{justify-content:flex-start;gap:6px}.s5{color:var(--bad)}"""

RQ = """<span class="k">GET</span> /api/v1/orders/2071 HTTP/2
<span class="k">Host:</span> shop.example.test
<span class="k">Cookie:</span> session=u7Qe41kd90; theme=dark; lang=vi
<span class="k">User-Agent:</span> Mozilla/5.0 (X11; Linux x86_64)
<span class="k">Accept:</span> application/json
<span class="k">Accept-Language:</span> vi-VN,vi;q=0.9
<span class="k">Referer:</span> https://shop.example.test/orders
<span class="k">Sec-Fetch-Mode:</span> cors"""
RS = """HTTP/2 <span class="v">200 OK</span>
<span class="k">Content-Type:</span> application/json
<span class="k">Cache-Control:</span> no-store

{
  <span class="k">"id"</span>: 2071,
  <span class="k">"status"</span>: <span class="v">"dang_giao"</span>,
  <span class="k">"total"</span>: 420000,
  <span class="k">"items"</span>: [ { <span class="k">"sku"</span>: <span class="v">"A-19"</span>, <span class="k">"qty"</span>: 2 } ]
}"""
CODE = '<span class="st s2">200</span>'


def tools():
    """Khung 1: ba kieu xem, canh nhau hay tren duoi, phong to. Luon o goc phai tren cung cua khung."""
    b = lambda g, t, on, do: f'<button type="button" class="{{{{{on}}}}}" aria-pressed="{{{{{on}p}}}}" onClick="{{{{{do}}}}}">{ui(g, 14)}{t}</button>'
    flip = '<button type="button" class="ib" aria-label="Đổi cạnh nhau hoặc trên dưới" onClick="{{setLay}}"><sc-if value="{{side}}" hint-placeholder-val="{{true}}">' + ui("down2") + '</sc-if><sc-if value="{{down}}" hint-placeholder-val="{{false}}">' + ui("side") + '</sc-if><span class="tip">Đổi cạnh nhau hoặc trên dưới</span></button>'
    big = '<button type="button" class="ib" aria-label="Phóng to khung này" onClick="{{setMax}}">' + ui("max") + '<span class="tip">Phóng to, bấm lại để thu (Ctrl+Alt+4)</span></button>'
    return f'<span class="tl"><span class="seg">{b("onlyl", "Request", "w0", "setW0")}{b("both", "Cả hai", "w1", "setW1")}{b("onlyr", "Response", "w2", "setW2")}</span>{flip}{big}</span>'


def burp2(tabs):
    return '<div class="bu">' + "".join(f'<span class="{"on" if t == "Pretty" else ""}">{t}</span>' for t in tabs) + "</div>"


def side(name, say, tl, tabs, text, cls):
    return f'<div class="pn {cls}"><div class="ln"><b>{name}</b>{say}{tl}</div>{burp2(tabs)}<pre class="ed grow">{text}</pre></div>'


def pair(tl=None, lead=("", "")):
    t = tools() if tl is None else tl
    return f"""<div class="{{{{pair}}}}">{side("Request", '<span class="say">lúc crawl, sửa ở đây được</span>', t + lead[0], ("Pretty", "Raw", "Hex"), RQ, "rq1")}
<div class="dv" role="separator" aria-label="Kéo để đổi độ rộng, bấm hai lần để chia đôi"></div>
{side("Response", f'{CODE}<span class="say">Gọi được, 2.310 byte, 48 ms</span>', t + lead[1], ("Pretty", "Raw", "Hex", "Render"), RS, "rs")}</div>"""


def callbar(views=None):
    v = views or '<span class="seg"><button type="button" class="on">Request, response</button><button type="button">Burp history 5</button><button type="button">Bản cũ</button></span>'
    return f"""<div class="rt" style="height: 40px">{v}<b>API 7</b><span class="m GET">GET</span><span class="p" style="flex: 1 1 0"><span class="d">/api/v1/</span>orders/<span class="id">{{id}}</span></span><button type="button" class="bt">Thao tác {ui("down", 14)}</button>{ib("close", "Đóng khung chi tiết", cls="tup")}</div>"""


PANE_ST = "w: 1, lay: 0, max: false"
PANE_VL = """w0: on(s.w === 0), w1: on(s.w === 1), w2: on(s.w === 2), w0p: String(s.w === 0), w1p: String(s.w === 1), w2p: String(s.w === 2),
setW0: set({ w: 0 }), setW1: set({ w: 1 }), setW2: set({ w: 2 }), setLay: set({ lay: 1 - s.lay }), side: !s.lay, down: !!s.lay, setMax: set({ max: !s.max }),
shutL: s.w === 2, shutR: s.w === 0, pair: 'pair' + ['  rq', '', ' rs1'][s.w] + (s.lay ? ' down' : '')"""


# ------------------------------------------------------------------ trang Theo nhanh du 5 nang cap
def theo_nhanh():
    left = allrow() + "".join(nrow(i) for i in range(len(D)))
    pins = "".join(nrow([k for k, x in enumerate(D) if x[3] == p][0], pinned=True) for p in PIN)
    strip = ""
    for p in PIN + [None] + ["Tìm kiếm", "Đơn hàng", "Giỏ hàng"]:
        if p is None:
            strip += "<hr>"; continue
        i = [k for k, x in enumerate(D) if x[3] == p][0]
        d, _, n = score(i)
        strip += f'<button type="button" class="ib t-{D[i][2]} {{{{c{i}}}}}" aria-label="{p}" onClick="{{{{g{i}}}}}">{ic(D[i][1], D[i][2])}{f"<span class=wn>{BAD[p]}</span>" if p in BAD else ""}{"<span class=rd><i></i></span>" if p == WORK else ""}<span class="tip">{" / ".join(trail(i))}, {d}/{n} đã test</span></button>'
    right = []
    for i, (lv, kind, tone, name, apis) in enumerate(D):
        def tb(k):
            rows = ""
            for z, a in enumerate(D[k][4]):
                ks = [] if a[0] == "s" else kinds(a)
                r = row(a, ("pick " if a[0] == PICK else "") + ("new " if a[0] == 10 else "") + "fk " + " ".join(ks), first=True)
                if a[0] == 10:
                    r = r.replace('<span class="last">', '<span class="last"><span class="vb">Vừa bắt</span>')
                rows += r
            return f'<table class="t" aria-label="API của {D[k][3]}"><tbody>{rows}</tbody></table>'

        def block(k, h):
            ks = sorted({x for a in D[k][4] if a[0] != "s" for x in kinds(a)})
            return f'<div class="fk {" ".join(ks)}">{h}{tb(k)}</div>'
        kids = "".join(block(k, f'<h3>{ic(D[k][1], D[k][2])}<b>{" / ".join(trail(k)[len(trail(i)):])}</b><span class="mut">{score(k)[2]} API, {score(k)[0]} đã test</span></h3>') for k in under(i) if D[k][4])
        l = below(i)
        cnt = {x: sum(1 for a in l if x in kinds(a)) for x in KEYS}
        chips = f'<button type="button" class="chip {{{{f}}}}" onClick="{{{{setF}}}}">Tất cả <b>{len(l)}</b></button>' + "".join(
            f'<button type="button" class="chip {{{{f{x}}}}}" style="--k: var(--{tok})" onClick="{{{{setF{x}}}}}"><i></i>{t} <b>{cnt[x]}</b></button>' for x, t, tok in
            (("look", "Cần xem", "warn"), ("access", "Nghi sai phân quyền", "rose"), ("broken", "Lỗi server", "bad"), ("unsent", "Chưa gửi", "dim"), ("wait", "Chờ xác nhận", "violet"), ("twice", "Trùng", "teal"), ("fine", "Đúng hết", "ok")) if cnt[x])
        head_ = '<div class="hd">' + "".join(f'<span style="width: {w}%; {"text-align: right" if k in (0, 4) else ""}">{n}</span>' for k, (n, w) in enumerate(W)) + "</div>"
        wait = f'<sc-if value="{{{{busy}}}}" hint-placeholder-val="{{{{false}}}}"><button type="button" class="bt on">{ui("aim", 14)}2 API mới ở Giỏ hàng</button></sc-if>'
        right.append(f"""<sc-if value="{{{{v{i}}}}}" hint-placeholder-val="{{{{{"true" if name == "Đơn hàng" else "false"}}}}}"><div class="ti">{ic(kind, tone)}<h2>{crumb(trail(i))}</h2><span class="mut">{len(l)} API, {score(i)[0]} đã test</span><span class="sp"></span>{wait}<span class="seg">{btn("Chỉ nhánh này", "p0", "setP0")}{btn("Cả nhánh con", "p1", "setP1")}</span><button type="button" class="bt">{ui("send", 14)}Gửi cả nhánh</button></div>
<sc-if value="{{{{small}}}}" hint-placeholder-val="{{{{true}}}}"><div class="ch" role="group" aria-label="Lọc nhanh">{chips}</div><div class="lt grow">{head_}{block(i, "") if apis else ""}<sc-if value="{{{{deep}}}}" hint-placeholder-val="{{{{true}}}}">{kids}</sc-if></div></sc-if></sc-if>""")
    foot = f'<div style="display: flex; gap: 6px; padding: 8px; border-top: 1px solid var(--ln)"><button type="button" class="bt grow">{ui("plus", 14)}Thêm nhánh</button><button type="button" class="ib tup {{{{fol}}}}" aria-label="Đi theo nhánh đang bắt" aria-pressed="{{{{folp}}}}" onClick="{{{{setFol}}}}">{ui("aim")}<span class="tip">Đi theo nhánh đang bắt: đang bật</span></button>{ib("up", "Thu gọn hết", cls="tup")}{ib("more", "Thao tác với nhánh", cls="tup")}</div>'
    main = f"""<main class="list grow">
<sc-if value="{{{{wide}}}}" hint-placeholder-val="{{{{true}}}}"><section class="lf col" aria-label="Nhánh"><div style="display: flex; gap: 6px; padding: 8px"><div class="fi grow">{ui("find", 14)}<input type="text" aria-label="Tìm nhánh" placeholder="Tìm nhánh"></div><button type="button" class="ib" aria-label="Thu thành dải hẹp" onClick="{{{{setSlim}}}}">{ui("narrow")}<span class="tip">Thu thành dải hẹp (Ctrl+Alt+1)</span></button></div>
<h3 class="lh">{ui("pin", 14)}Đã ghim</h3><ul>{pins}</ul><h3 class="lh" style="border-top: 1px solid var(--l2)">Các nhánh</h3><ul class="grow">{left}</ul>{foot}</section></sc-if>
<sc-if value="{{{{slim}}}}" hint-placeholder-val="{{{{false}}}}"><section class="st1 col" aria-label="Nhánh, dải hẹp"><button type="button" class="ib" aria-label="Mở danh sách nhánh" onClick="{{{{setSlim}}}}">{ui("widen")}<span class="tip">Mở danh sách nhánh (Ctrl+Alt+1)</span></button><button type="button" class="ib {{{{ca}}}}" aria-label="Tất cả nhánh" onClick="{{{{ga}}}}">{ui("layers")}<span class="tip">Tất cả nhánh</span></button><hr>{strip}</section></sc-if>
<section class="col grow {{{{flt}}}}">{"".join(right)}
<section class="{{{{rp}}}}" aria-label="Request và response">{callbar()}{pair()}</section></section></main>"""
    n = len(D)
    st = "{ at: 3, deep: true, slim: false, follow: true, busy: false, f: '', " + PANE_ST + ", row: 32, ind: 20, gap: 8, tune: false, top: false, icon: 'n', rest: 0, light: false }"
    keys = KEYS
    vs = VALS + ",\n" + PANE_VL + ",\ndeep: s.deep, p0: on(!s.deep), p1: on(s.deep), setP0: set({ deep: false }), setP1: set({ deep: true }), slim: s.slim, wide: !s.slim, setSlim: set({ slim: !s.slim }), fol: on(s.follow), folp: String(s.follow), setFol: set({ follow: !s.follow }), busy: s.busy, small: !s.max, rp: 'rp col ' + (s.max ? 'big' : 'half'),\nflt: s.f ? 'f-' + s.f : '', f: on(!s.f), setF: set({ f: '' }), " + ", ".join(f"f{k}: on(s.f === '{k}'), setF{k}: set({{ f: s.f === '{k}' ? '' : '{k}' }})" for k in keys) + ",\nca: '', ga: set({ at: 0 }), " + ", ".join(f"v{i}: s.at === {i}, c{i}: on(s.at === {i}), g{i}: set({{ at: {i} }})" for i in range(n))
    todo_ = sum(BAD.values())
    return screen("Theo nhánh V_16.24", main, CSS4 + ".half{height:318px}.big{flex:1 1 0}", st, vs).replace("4 cần làm", f"{todo_} cần làm")


# ------------------------------------------------------------------ ba kieu khung
def only(title, inner, vals=PANE_VL, state=PANE_ST, h=460):
    body = f'<div class="{{{{cls}}}} i-net" style="height: 100vh; min-height: {h}px; --row: 32px; --gap: 8px"><section class="col grow" aria-label="{title}">{inner}</section></div>'
    return page(title, body, "{ " + state + ", light: false }", "cls: 'app' + (s.light ? ' light' : ''),\n" + vals, 1400, h, CSS4)


def khung1():
    return only("Khung 1. Nút ở góc khung", callbar() + pair())


def khung2():
    b = lambda t, on, do: f'<button type="button" class="{{{{{on}}}}}" onClick="{{{{{do}}}}}">{t}</button>'
    v = f'<span class="seg">{b("Cả hai", "w1", "setW1")}{b("Request", "w0", "setW0")}{b(f"Response {CODE}", "w2", "setW2")}<button type="button">Burp history 5</button><button type="button">Bản cũ</button></span>'
    big = ib("down2", "Đổi cạnh nhau hoặc trên dưới", 'onClick="{{setLay}}"', "tup")
    return only("Khung 2. Gộp vào hàng tab", callbar(v).replace('<button type="button" class="bt">Thao tác', big + '<button type="button" class="bt">Thao tác') + pair(tl=""))


def khung3():
    shut = lambda t, g, do, flip: f'<button type="button" class="ib cl" aria-label="{t}" onClick="{{{{{do}}}}}">{ui(g)}<span class="tip">{t}</span></button>'
    UI["left"] = '<path d="m10 4-4 4 4 4"/>'
    p = pair(tl="", lead=(shut("Thu khung Request", "left", "setW2", 0), shut("Thu khung Response", "right", "setW0", 0)))
    p = p.replace('<div class="{{pair}}">', '<div class="{{pair}}"><sc-if value="{{shutL}}" hint-placeholder-val="{{false}}"><button type="button" class="vt" aria-label="Mở khung Request" onClick="{{setW1}}">' + ui("right") + '<span>Request</span></button></sc-if>', 1)
    p = p[:p.rfind("</div>")] + '<sc-if value="{{shutR}}" hint-placeholder-val="{{false}}"><button type="button" class="vt" aria-label="Mở khung Response" onClick="{{setW1}}">' + ui("left") + f"<span>Response {CODE}</span></button></sc-if></div>"
    return only("Khung 3. Thu thành dải dọc", callbar() + p)


# ------------------------------------------------------------------ ba kieu tien do
def tien_do():
    col = lambda s, t, d: f'<section class="col" style="flex: 1 1 0; border: 1px solid var(--ln); border-radius: 8px; overflow: hidden; background: var(--bar)"><h2 style="margin: 0; font-size: 15px; line-height: 20px; padding: 12px 14px 2px">{t}</h2><p class="mut" style="margin: 0; padding: 0 14px 8px; min-height: 44px">{d}</p><ul style="list-style: none; margin: 0; padding: 4px 6px 10px">{allrow(False, s)}{"".join(nrow(i, s, hole=False) for i in range(len(D)))}</ul></section>'
    body = f'<div class="{{{{cls}}}} i-net" style="min-height: 100vh; --row: 32px; --ind: 20px; --gap: 8px; padding: 20px; gap: 20px">{col("1", "Tiến độ 1. Chỉ số", "Gọn nhất. Đủ hết thì số chuyển xanh.")}{col("2", "Tiến độ 2. Số và vạch", "Liếc là biết nhánh nào còn nhiều. Phần vàng là API mới gửi bằng vài vai trò.")}{col("3", "Tiến độ 3. Vòng tròn", "Nhẹ mắt, vẫn thấy tổng số API. Muốn biết số đã test thì rê chuột.")}</div>'
    return page("Tiến độ từng nhánh", body, "{ light: false }", "cls: 'app' + (s.light ? ' light' : '')", 1320, 540, CSS4)


FILES = {
    "V24TheoNhanh.dc.html": (theo_nhanh(), "Theo nhánh, đủ 5 nâng cấp", "v24", 0, 0, 1600, 900, True),
    "V24TienDo.dc.html": (tien_do(), "Tiến độ 1, 2, 3", "v24", 0, 1240, 1320, 540, False),
    "V24Khung1.dc.html": (khung1(), "Khung 1. Nút ở góc khung", "v24k", 0, 0, 1400, 460, True),
    "V24Khung2.dc.html": (khung2(), "Khung 2. Gộp vào hàng tab", "v24k", 0, 580, 1400, 460, True),
    "V24Khung3.dc.html": (khung3(), "Khung 3. Thu thành dải dọc", "v24k", 0, 1160, 1400, 460, True),
}
idx = {"boards": {}}
for f, (src, title, pg, x, y, w, h, act) in FILES.items():
    open(os.path.join(OUT, f), "w", encoding="utf-8").write(src)
    idx["boards"][f] = {"x": x, "y": y, "w": w, "h": h, "title": title, "page": pg, "expand": "fill", **({"is_interactive": True} if act else {})}
json.dump(idx, open(os.path.join(OUT, "canvas.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
print("ghi", len(FILES), "ban ve vao", OUT)
