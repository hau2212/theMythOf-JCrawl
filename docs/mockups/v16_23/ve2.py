# phan 2 cua ve.py: bang icon, thanh thu gon, so request va response, ghi file

def bang_icon():
    tones = {"home": "slate", "page": "violet", "menu": "slate", "tab": "violet", "button": "blue", "popup": "violet", "form": "blue", "search": "teal", "cart": "amber", "user": "blue", "users": "rose", "lock": "rose", "folder": "slate", "file": "slate"}
    names = {"home": "Toppage", "page": "Đơn hàng", "menu": "Menu chính", "tab": "Danh sách", "button": "Lưu", "popup": "Chi tiết", "form": "Đăng nhập", "search": "Tìm kiếm", "cart": "Giỏ hàng", "user": "Hồ sơ", "users": "Người dùng", "lock": "Quản trị", "folder": "Khác", "file": "Ảnh, font, css"}
    cols = []
    for key, cls, title, say in (("1", "i-o", "Icon 1. Ô màu", "Nền màu, hình trắng. Nhìn màu biết cụm, nhìn hình biết loại."),
                                 ("2", "i-net", "Icon 2. Nét", "Chỉ có nét, không nền. Nhẹ mắt nhất khi cây dài."),
                                 ("3", "i-chu", "Icon 3. Chữ", "Ghi thẳng loại nhánh, không phải nhớ hình nào là gì.")):
        rows = "".join(f'<li>{ic(k, tones[k])}<span class="nm">{names[k]}</span><span class="mut">{TYPE[k]}</span></li>' for k in GLYPH)
        cols.append(f'<section class="{cls} card"><h2>{title}</h2><p class="mut">{say}</p><ul>{rows}</ul></section>')
    css = """.card{flex:1 1 0;min-width:0;background:var(--bar);border:1px solid var(--ln);border-radius:8px;padding:20px}.card h2{margin:0 0 4px;font-size:18px;line-height:24px}.card p{margin:0 0 12px;min-height:36px}.card ul{list-style:none;margin:0;padding:0}.card li{display:flex;align-items:center;gap:12px;height:36px;border-top:1px solid var(--l2)}.card .nm{font-weight:600;flex:1 1 0}.i-chu .ic{min-width:86px}"""
    body = f'<div class="app" style="min-height: 720px; padding: 32px; gap: 24px; align-items: flex-start">{"".join(cols)}</div>'
    return page("Bộ icon nhánh", body, "{}", "", 1320, 720, css)


def bang_thanh():
    strip = f"""<button type="button" class="strip" aria-expanded="{{{{b}}}}" onClick="{{{{setB}}}}"><span class="dotr"></span><b>Đang bắt</b><span>Toppage / Đơn hàng / <b>Chi tiết</b></span><span class="mut">Không gửi vai trò</span><span class="mut">Chặn: tắt</span><span class="sp"></span><span class="mut">15 API</span><span style="color: var(--warn)">4 cần làm</span>{ui("down", 14)}</button>"""
    one = topbar(False).replace("{{top}}", "{{a}}").replace("{{topOff}}", "{{aOff}}").replace("{{setTop}}", "{{setA}}").replace("{{setTune}}", "{{setA}}").replace("{{tuneOn}}", "").replace("{{tune}}", "{{a}}")
    tabs = '<span class="tabs"><button type="button" class="on">Request, response</button><button type="button">Trong Burp history 5</button><button type="button">Bản cũ 0</button></span>'
    pth = '<span class="p" style="flex: 1 1 0"><span class="d">/api/v1/</span>orders/<span class="id">{id}</span></span>'
    panes = f'<div style="display: flex; height: 100px"><pre class="ed grow" style="border-right: 1px solid var(--ln)">{REQ}</pre><pre class="ed grow">{RES}</pre></div>'
    g2 = f"""<div class="rt">{tabs}{pth}</div><div style="display: flex"><div class="col grow" style="border-right: 1px solid var(--ln)"><div class="mini"><b>Request</b><span class="mut">Tài khoản crawl</span><span class="sp"></span>{ib("send", "Gửi ngay (Ctrl+Enter)", cls="s o")}{ib("save", "Lưu request (Ctrl+S)", cls="s")}{ib("json", "Định dạng JSON", cls="s")}{ib("undo", "Khôi phục", cls="s")}{ib("pen", "Đánh dấu {id}", cls="s")}{ib("more", "Chặn, gửi lại, soạn request", cls="s")}</div><pre class="ed" style="height: 100px">{REQ}</pre></div><div class="col grow"><div class="mini"><b>Response</b><span class="st s2">200</span><span class="mut">2.310 byte, 84 ms</span></div><pre class="ed" style="height: 100px">{RES}</pre></div></div>"""
    css = """.wrap{display:flex;flex-direction:column;gap:36px;padding:32px;width:100%}.wrap h2{margin:0 0 4px;font-size:18px;line-height:24px}.wrap p{margin:0 0 12px;max-width:90ch}.fr{border:1px solid var(--ln);border-radius:8px;overflow:visible}.fr>*:first-child{border-radius:7px 7px 0 0}.fr .last{border-radius:0 0 7px 7px}
.strip{display:flex;align-items:center;gap:16px;width:100%;height:26px;border:0;border-bottom:1px solid var(--ln);background:var(--bar);padding:0 12px;text-align:left;border-radius:7px 7px 0 0}.strip:hover{background:var(--hov)}.dotr{width:9px;height:9px;border-radius:50%;background:#ff8478}.strip b{font-weight:600}
.fake{height:44px;display:flex;align-items:center;padding:0 16px;color:var(--mut)}.mini{display:flex;align-items:center;gap:8px;height:32px;padding:0 8px 0 12px;background:var(--bar);border-bottom:1px solid var(--ln)}.ib.o{color:#ff9d6b}.app.light .ib.o{color:#b23a08}"""
    body = f"""<div class="app i-o" style="--row: 32px; --ind: 24px; --gap: 8px; min-height: 1040px"><div class="wrap">
<section><h2>Thanh 1. Một dòng, bấm mũi tên thì mở thanh đầy đủ</h2><p class="mut">Còn 40 px. Trong hình bạn gửi, ba hàng trên cây đang chiếm 128 px, có thông báo thì 165 px. Đang bắt, nhánh đích, kiểu xem và nút gửi luôn thấy.</p><div class="fr">{one}<div class="fake">Cây bắt đầu ngay ở đây</div></div></section>
<section><h2>Thanh 2. Dải mỏng, bấm vào dải thì mở</h2><p class="mut">Còn 26 px. Chỉ có trạng thái, mọi nút nằm trong phần mở ra. Rộng chỗ nhất nhưng thêm một lần bấm.</p><div class="fr">{strip}<sc-if value="{{{{b}}}}" hint-placeholder-val="{{{{false}}}}">{controls()}</sc-if><div class="fake">Cây bắt đầu ngay ở đây</div></div></section>
<section><h2>Gửi 1. Nút Thao tác, bấm mới hiện dòng nút</h2><p class="mut">Bớt 41 px. Dòng nút ẩn sẵn, mở ra vẫn đủ chữ như hiện tại. JCrawl nhớ bạn để mở hay đóng.</p><div class="fr"><div class="rt">{tabs}{pth}<button type="button" class="bt {{{{cOn}}}}" aria-expanded="{{{{c}}}}" onClick="{{{{setC}}}}">Thao tác {ui("down", 14)}</button></div><sc-if value="{{{{c}}}}" hint-placeholder-val="{{{{false}}}}">{actions()}</sc-if>{panes}</div></section>
<section><h2>Gửi 2. Nút icon nằm ngay dòng tên Request</h2><p class="mut">Bớt khoảng 9 px. Không cần bấm mở. Đổi lại chỉ có icon, rê chuột mới thấy tên nút.</p><div class="fr">{g2}</div></section>
</div></div>"""
    vals = """a: s.a, aOff: !s.a, b: s.b, c: s.c, cOn: on(s.c), setA: set({ a: !s.a }), setB: set({ b: !s.b }), setC: set({ c: !s.c })"""
    return page("Thanh thu gọn", body, "{ a: false, b: false, c: false }", vals, 1600, 1040, css)


# ------------------------------------------------------------------ so request va response
CALLS = [("13:08:29", 200, "2.310", "Tài khoản crawl", "cookie"), ("13:07:38", 200, "2.310", "Tài khoản crawl", None), ("13:06:05", 200, "2.298", "Tài khoản crawl", "cookie, 2 chỗ trong nội dung"),
         ("13:05:40", 403, "96", "02_NhanVien", "cookie, mã 403, cả nội dung"), ("13:03:40", 401, "64", "10_Khach", "không có cookie, mã 401")]
SEL = "13:06:05"


def hl(s, c):
    return f'<mark class="m{c}">{s}</mark>'


def callcss():
    return """.cl{width:330px;flex:none;border-right:1px solid var(--ln);background:var(--bar)}.cl ul{list-style:none;margin:0;padding:6px}.ca{width:100%;border:1px solid transparent;border-radius:6px;background:none;text-align:left;padding:8px 10px;display:block}.ca:hover{background:var(--hov)}.ca.on{background:var(--sel);border-color:var(--sb)}.ca .r1{display:flex;gap:10px;align-items:baseline}.ca .r1 b{font-weight:700}.ca .r2{display:block;color:var(--mut);margin-top:2px}.ca.on .r2,.ca.on .mut{color:var(--fg)}
.use{border:1px solid var(--ok);color:var(--ok);border-radius:9px;font-size:11px;line-height:16px;padding:0 7px;margin-left:auto}
.ch{display:flex;align-items:center;gap:10px;padding:8px 12px;border-bottom:1px solid var(--ln);background:var(--bar)}
mark{color:inherit;border-radius:3px;padding:1px 2px;margin:0 -2px}mark.ma{background:var(--d2)}mark.mb{background:var(--a2)}
.sc{overflow:auto}.sh{display:flex;align-items:center;gap:10px;height:32px;padding:0 12px;background:var(--bar);border-bottom:1px solid var(--ln);border-top:1px solid var(--ln);position:sticky;top:0;z-index:2}.sh h3{margin:0;font-size:14px;line-height:20px}
.x{width:100%;border-collapse:separate;border-spacing:0;overflow:clip;table-layout:fixed}.x td,.x th{font-family:'JetBrains Mono',ui-monospace,monospace;font-size:13px;line-height:20px;font-weight:400;text-align:left;vertical-align:top;padding:4px 12px;overflow-wrap:anywhere;white-space:pre-wrap}.x .q{color:var(--acc)}.x .no{color:var(--dim);text-align:right;padding:4px 8px}.x .L{background:var(--d1)}.x .R{background:var(--a1)}.x .lb{border-left:1px solid var(--ln)}
.fold{display:flex;width:100%;align-items:center;gap:8px;height:28px;border:0;border-top:1px solid var(--l2);border-bottom:1px solid var(--l2);background:var(--bar);color:var(--mut)!important;padding:0 12px;text-align:left}.fold:hover{color:var(--fg)!important}
.ap{font-size:15px}"""


def compare(title, body, state="{ all: false, part: 2 }", css=""):
    items = ""
    for t, code, ln, who, diff in CALLS:
        extra = '<span class="use">Đang dùng</span>' if diff is None else ""
        items += f'<li><button type="button" class="ca {"on" if t == SEL else ""}"><span class="r1"><b class="mono">{t}</b><span class="st s{code // 100}">{code}</span><span class="mut">{ln}</span>{extra}</span><span class="r2">{who}</span><span class="r2">{"Bản JCrawl đang giữ" if diff is None else "Khác: " + diff}</span></button></li>'
    inner = f"""<div class="{{{{cls}}}}" style="height: 100vh; min-height: 760px; --row: 32px; --ind: 24px; --gap: 8px"><div class="col grow">
<div class="rt" style="height: 40px"><span class="tabs"><button type="button">Request, response</button><button type="button" class="on">Trong Burp history 5</button><button type="button">Bản cũ 0</button></span><span class="p ap" style="flex: 1 1 0"><span class="m GET">GET</span> <span class="d">/api/v1/</span>orders/<span class="id">{{id}}</span></span><span class="seg">{btn("Tối", "n0", "setN0")}{btn("Sáng", "n1", "setN1")}</span></div>
<div style="display: flex; flex: 1 1 0; min-height: 0"><section class="cl col" aria-label="Các lần gọi"><div class="ch"><b>5 lần gọi</b><span class="sp"></span><button type="button" class="bt">Đúng API này {ui("down", 14)}</button></div><ul class="grow">{items}</ul></section>
<section class="col grow">{body}
<div class="ch" style="border-top: 1px solid var(--ln); border-bottom: 0"><button type="button" class="bt pri">Dùng bản 13:06:05</button><button type="button" class="bt">Đẩy bản này lên server</button><button type="button" class="bt">Mở trong Repeater</button><span class="sp"></span><span class="mut">Không gửi gì tới site khi bấm Dùng bản</span></div></section></div></div></div>"""
    vals = """cls: 'app i-o' + (s.light ? ' light' : ''), n0: on(!s.light), n1: on(s.light), setN0: set({ light: false }), setN1: set({ light: true }),
all: s.all, few: !s.all, o0: on(!s.all), o1: on(s.all), setO0: set({ all: false }), setO1: set({ all: true })"""
    return page(title, inner, state, vals, 1600, 760, callcss() + css)


SAME_REQ = [("Host", "shop.example.test"), ("Accept", "application/json"), ("Accept-Language", "vi-VN,vi;q=0.9"), ("Referer", "https://shop.example.test/don-hang"), ("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/159.0")]
OPT = '<span class="seg">' + btn("Chỉ chỗ khác", "o0", "setO0") + btn("Tất cả", "o1", "setO1") + "</span>"
SA, SB = "u7Qe41kd90", "m3Zt88pa17"


def bar_so(extra=""):
    return f'<div class="ch"><b>4 chỗ khác</b>{ib("up", "Chỗ khác trước (Shift+F3)", cls="s")}{ib("down", "Chỗ khác sau (F3)", cls="s")}<span class="sp"></span>{extra}{OPT}</div>'


def so1():
    def tr(n, a, b, diff):
        l, r = ("L", "R") if diff else ("", "")
        return f'<tr><td class="no {l}">{n}</td><td class="{l}">{a}</td><td class="no lb {r}">{n}</td><td class="{r}">{b}</td></tr>'
    kv = lambda k, v: f'<span class="q">{k}:</span> {v}'
    w = '<colgroup><col style="width: 3%"><col style="width: 47%"><col style="width: 3%"><col style="width: 47%"></colgroup>'
    ck = lambda v, c: f"session={hl(v, c)}; theme=dark"
    same = "".join(tr(i + 3, kv(k, v), kv(k, v), False) for i, (k, v) in enumerate(SAME_REQ))
    J = lambda st, tt, c: [f'{{', f'  <span class="q">"id"</span>: 2071,', f'  <span class="q">"status"</span>: "{hl(st, c)}",', f'  <span class="q">"total"</span>: {hl(tt, c)},', '  <span class="q">"items"</span>: 3', "}"]
    ja, jb = J("dang_giao", "420000", "a"), J("cho_lay_hang", "380000", "b")
    body = "".join(tr(k + 6, ja[k], jb[k], k in (2, 3)) for k in range(6))
    t = lambda rows, name: f'<table class="x" aria-label="{name}">{w}<tbody>{rows}</tbody></table>'
    fold = lambda txt: f'<sc-if value="{{{{few}}}}" hint-placeholder-val="{{{{true}}}}"><button type="button" class="fold" onClick="{{{{setO1}}}}">{ui("right", 14)}{txt}</button></sc-if>'
    unf = lambda rows, name: f'<sc-if value="{{{{all}}}}" hint-placeholder-val="{{{{false}}}}">{t(rows, name)}</sc-if>'
    two = '<div class="two"><div><b>13:07:38</b> <span class="use" style="margin: 0 0 0 8px">Đang dùng</span></div><div><b>13:06:05</b> <span class="mut">Bản chọn</span></div></div>'
    rsame = tr(3, kv("Content-Type", "application/json"), kv("Content-Type", "application/json"), False) + tr(4, kv("Cache-Control", "no-store"), kv("Cache-Control", "no-store"), False)
    b = f"""{bar_so()}{two}<div class="sc grow"><div class="sh" style="border-top: 0"><h3>Request</h3><span class="mut">1 chỗ khác</span></div>
{t(tr(1, '<span class="m GET">GET</span> /api/v1/orders/2071 HTTP/2', '<span class="m GET">GET</span> /api/v1/orders/2071 HTTP/2', False) + tr(2, kv("Cookie", ck(SA, "a")), kv("Cookie", ck(SB, "b")), True), "Request")}{fold("5 dòng giống nhau")}{unf(same, "Các dòng giống nhau")}
<div class="sh"><h3>Response</h3><span class="mut">3 chỗ khác</span></div>
{t(tr(1, 'HTTP/2 <span class="st s2">200 OK</span>', 'HTTP/2 <span class="st s2">200 OK</span>', False) + tr(2, kv("Date", "Sun, 27 Dec 2026 " + hl("06:07:34", "a") + " GMT"), kv("Date", "Sun, 27 Dec 2026 " + hl("06:06:01", "b") + " GMT"), True), "Response")}{fold("2 dòng giống nhau")}{unf(rsame, "Các dòng giống nhau")}{t(body, "Nội dung trả về")}</div>"""
    return compare("So 1. Hai cột", b, css=".two{display:flex;border-bottom:1px solid var(--ln)}.two>div{flex:1 1 0;padding:7px 12px;display:flex;align-items:center;gap:8px}.two>div+div{border-left:1px solid var(--ln)}")


def so2():
    def tb(rows, name):
        return f'<table class="x k" aria-label="{name}"><tbody>' + "".join(f'<tr><th scope="row" style="width: 22%"><span class="q">{k}</span></th><td class="{"L" if d else ""}" style="width: 39%">{a}</td><td class="{"R" if d else ""}" style="width: 39%">{b}</td></tr>' for k, a, b, d in rows) + "</tbody></table>"
    gr = lambda t, n: f'<div class="sh"><h3>{t}</h3><span class="mut">{n}</span></div>'
    al = lambda rows, name: f'<sc-if value="{{{{all}}}}" hint-placeholder-val="{{{{false}}}}">{tb(rows, name)}</sc-if>'
    hd = '<div class="two"><div style="flex: 22 1 0" class="mut">Tên</div><div style="flex: 39 1 0"><b>13:07:38</b><span class="use" style="margin: 0">Đang dùng</span></div><div style="flex: 39 1 0"><b>13:06:05</b><span class="mut">Bản chọn</span></div></div>'
    b = f"""{bar_so()}{hd}<div class="sc grow">
{gr("Cookie", "1 khác, 1 giống")}{tb([("session", hl(SA, "a"), hl(SB, "b"), True)], "Cookie khác")}{al([("theme", "dark", "dark", False)], "Cookie giống")}
{gr("Header gửi đi", "0 khác, 5 giống")}{al([(k, v, v, False) for k, v in SAME_REQ], "Header giống")}
{gr("Header trả về", "1 khác, 2 giống")}{tb([("Date", "Sun, 27 Dec 2026 " + hl("06:07:34", "a") + " GMT", "Sun, 27 Dec 2026 " + hl("06:06:01", "b") + " GMT", True)], "Header trả về khác")}{al([("Content-Type", "application/json", "application/json", False), ("Cache-Control", "no-store", "no-store", False)], "Header trả về giống")}
{gr("Nội dung trả về", "2 khác, 2 giống")}{tb([("status", '"' + hl("dang_giao", "a") + '"', '"' + hl("cho_lay_hang", "b") + '"', True), ("total", hl("420000", "a"), hl("380000", "b"), True)], "Nội dung khác")}{al([("id", "2071", "2071", False), ("items", "3", "3", False)], "Nội dung giống")}</div>"""
    return compare("So 2. Bảng theo tên", b, css=".two{display:flex;border-bottom:1px solid var(--ln)}.two>div{padding:7px 12px;display:flex;align-items:center;gap:8px;min-width:0}.x.k td{border-left:1px solid var(--ln)}.x.k td,.x.k th{border-bottom:1px solid var(--l2);padding:7px 12px}")


def so3():
    def ln(sign, t):
        c = {"-": "L", "+": "R", " ": ""}[sign]
        who = {"-": "Đang dùng", "+": "Bản chọn", " ": ""}[sign]
        return f'<tr><td class="who {c}">{who or "<br>"}</td><td class="{c}">{t}</td></tr>'
    kv = lambda k, v: f'<span class="q">{k}:</span> {v}'
    t = lambda rows, name: f'<table class="x" aria-label="{name}"><colgroup><col style="width: 9%"><col style="width: 91%"></colgroup><tbody>{rows}</tbody></table>'
    al = lambda rows, name: f'<sc-if value="{{{{all}}}}" hint-placeholder-val="{{{{false}}}}">{t(rows, name)}</sc-if>'
    b = f"""{bar_so()}<div class="sc grow"><div class="sh" style="border-top: 0"><h3>Request</h3><span class="mut">1 chỗ khác</span></div>
{t(ln(" ", '<span class="m GET">GET</span> /api/v1/orders/2071 HTTP/2') + ln("-", kv("Cookie", f"session={hl(SA, 'a')}; theme=dark")) + ln("+", kv("Cookie", f"session={hl(SB, 'b')}; theme=dark")), "Request")}{al("".join(ln(" ", kv(k, v)) for k, v in SAME_REQ), "Các dòng giống nhau")}
<div class="sh"><h3>Response</h3><span class="mut">3 chỗ khác</span></div>
{t(ln(" ", 'HTTP/2 <span class="st s2">200 OK</span>') + ln("-", kv("Date", "Sun, 27 Dec 2026 " + hl("06:07:34", "a") + " GMT")) + ln("+", kv("Date", "Sun, 27 Dec 2026 " + hl("06:06:01", "b") + " GMT")), "Response")}{al(ln(" ", kv("Content-Type", "application/json")) + ln(" ", kv("Cache-Control", "no-store")), "Các dòng giống nhau")}
{t(ln(" ", "{") + ln(" ", '  <span class="q">"id"</span>: 2071,') + ln("-", '  <span class="q">"status"</span>: "' + hl("dang_giao", "a") + '",') + ln("+", '  <span class="q">"status"</span>: "' + hl("cho_lay_hang", "b") + '",') + ln("-", '  <span class="q">"total"</span>: ' + hl("420000", "a") + ",") + ln("+", '  <span class="q">"total"</span>: ' + hl("380000", "b") + ",") + ln(" ", '  <span class="q">"items"</span>: 3') + ln(" ", "}"), "Nội dung trả về")}</div>"""
    return compare("So 3. Một cột", b, css=".x .who{font-family:'Be Vietnam Pro',sans-serif;font-size:12px;color:var(--mut);border-right:1px solid var(--ln)}.x .who.L,.x .who.R{color:var(--fg)}")


# ------------------------------------------------------------------ ghi file
FILES = {
    "Main.dc.html": (kieu_a(), "A. Mục lục", "cay", 0, 0, 1600, 900, True),
    "KieuB.dc.html": (kieu_b(), "B. Cây mảnh", "cay", 1680, 0, 1600, 900, True),
    "KieuC.dc.html": (kieu_c(), "C. Hai khung", "cay", 0, 1020, 1600, 900, True),
    "KieuD.dc.html": (kieu_d(), "D. Khối màu", "cay", 1680, 1020, 1600, 900, True),
    "BangIcon.dc.html": (bang_icon(), "Bộ icon nhánh", "icon", 0, 0, 1320, 720, False),
    "ThanhThuGon.dc.html": (bang_thanh(), "Thanh thu gọn", "thanh", 0, 0, 1600, 1040, True),
    "So1.dc.html": (so1(), "So 1. Hai cột", "so", 0, 0, 1600, 760, True),
    "So2.dc.html": (so2(), "So 2. Bảng theo tên", "so", 1680, 0, 1600, 760, True),
    "So3.dc.html": (so3(), "So 3. Một cột", "so", 0, 880, 1600, 760, True),
}
os.makedirs(OUT, exist_ok=True)
idx = {"v": 3, "createdOnFiles": {"v": 1, "at": "2026-12-27T06:32:47Z"}, "title": "Trang Theo nhánh, các bản vẽ để chọn", "launch": {"view": "canvas", "page": "cay"},
       "pages": [{"id": "cay", "name": "1. Kiểu cây"}, {"id": "icon", "name": "2. Icon"}, {"id": "thanh", "name": "3. Thanh thu gọn"}, {"id": "so", "name": "4. So request, response"}],
       "boards": {}, "order": list(FILES),
       "notes": {"t1": {"x": 0, "y": -300, "text": "Chọn kiểu cây: A, B, C hoặc D", "kind": "title1", "maxW": 3280, "page": "cay"},
                 "t4": {"x": 0, "y": -300, "text": "Chọn cách so request, response: 1, 2 hoặc 3", "kind": "title1", "maxW": 3280, "page": "so"}}, "designSystems": []}
for f, (src, title, pg, x, y, w, h, act) in FILES.items():
    open(os.path.join(OUT, f), "w", encoding="utf-8").write(src)
    b = {"x": x, "y": y, "w": w, "h": h, "title": title, "page": pg, "expand": "fill"}
    if act:
        b["is_interactive"] = True
    idx["boards"][f] = b
json.dump(idx, open(os.path.join(OUT, "canvas.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
print("ghi", len(FILES), "ban ve vao", OUT)
