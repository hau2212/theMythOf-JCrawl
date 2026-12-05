# Builds mock.html: JCrawl V_13.9 redesign mockups (static, for the plan only).
ICONS = {
    "crawl": '<path d="M3 5h6M3 10h10M3 15h7"/><circle cx="15" cy="5" r="2"/><circle cx="17" cy="15" r="2"/>',
    "access": '<rect x="3" y="3" width="6" height="6" rx="1"/><rect x="11" y="3" width="6" height="6" rx="1"/><rect x="3" y="11" width="6" height="6" rx="1"/><path d="M12 14l2 2 3-4"/>',
    "inbox": '<path d="M3 11l2-7h10l2 7v5H3z"/><path d="M3 11h4l1 2h4l1-2h4"/>',
    "project": '<path d="M3 6h5l2 2h7v8H3z"/>',
    "settings": '<circle cx="10" cy="10" r="3"/><path d="M10 2v2M10 16v2M2 10h2M16 10h2M4.3 4.3l1.4 1.4M14.3 14.3l1.4 1.4M4.3 15.7l1.4-1.4M14.3 5.7l1.4-1.4"/>',
    "search": '<circle cx="9" cy="9" r="5"/><path d="M13 13l4 4"/>',
    "more": '<circle cx="5" cy="10" r="1.2"/><circle cx="10" cy="10" r="1.2"/><circle cx="15" cy="10" r="1.2"/>',
    "send": '<path d="M3 10l14-6-5 14-2-6z"/>',
    "shield": '<path d="M10 2l6 3v5c0 4-3 6-6 8-3-2-6-4-6-8V5z"/>',
    "bell": '<path d="M5 14V9a5 5 0 0110 0v5l1 2H4z"/>',
    "chev": '<path d="M7 5l5 5-5 5"/>',
    "down": '<path d="M5 8l5 5 5-5"/>',
    "folder": '<path d="M3 6h5l2 2h7v8H3z"/>',
    "plus": '<path d="M10 4v12M4 10h12"/>',
    "filter": '<path d="M3 5h14l-5 6v5l-4-2v-3z"/>',
    "check": '<path d="M4 10l4 4 8-8"/>',
    "x": '<path d="M5 5l10 10M15 5L5 15"/>',
    "clock": '<circle cx="10" cy="10" r="7"/><path d="M10 6v4l3 2"/>',
    "server": '<rect x="3" y="4" width="14" height="5" rx="1"/><rect x="3" y="11" width="14" height="5" rx="1"/>',
    "doc": '<path d="M5 2h7l4 4v12H5z"/><path d="M12 2v4h4"/>',
}


def ic(name, size=18, color="currentColor"):
    return (f'<svg class="ic" width="{size}" height="{size}" viewBox="0 0 20 20" fill="none" stroke="{color}" '
            f'stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round">{ICONS[name]}</svg>')


def header(inbox=6):
    return f'''
<div class="header">
  <div class="brand"><div class="logo">J</div>JCrawl</div>
  <div class="pill md">{ic("folder",14)} Demo project <span class="muted">/ Default</span> {ic("down",12)}</div>
  <div class="sep"></div>
  <div class="seg"><span>Tắt</span><span class="on">Bắt</span><span>Bắt + tự gửi</span></div>
  <div class="pill"><span class="dot" style="background:var(--accent)"></span>Cổng chặn: Hỏi tôi trước <span class="muted">· 2 chờ</span></div>
  <div class="crumb">Đang crawl: <b>Toppage</b> › <b>Orders</b> › <b>Chi tiết</b> {ic("down",12)}</div>
  <div class="grow"></div>
  <div class="search">{ic("search",14)}<span class="grow">Tìm API, nhánh hoặc gõ lệnh</span><span class="kbd">Ctrl K</span></div>
  <div class="iconbtn">{ic("bell",18)}{f'<span class="badge">{inbox}</span>' if inbox else ''}</div>
  <div class="iconbtn">{ic("more",18)}</div>
</div>'''


def rail(active, inbox=6):
    items = [("crawl", "Thu thập", 0), ("access", "Phân quyền", 0), ("inbox", "Hộp việc", inbox),
             ("project", "Dự án", 0), ("settings", "Cài đặt", 0)]
    out = ['<div class="rail">']
    for key, label, badge in items:
        b = f'<span class="badge">{badge}</span>' if badge else ""
        out.append(f'<div class="navi{" on" if key == active else ""}">{ic(key, 20)}{label}{b}</div>')
    out.append('</div>')
    return "\n".join(out)


def status():
    return '''
<div class="status"><span><span class="dot" style="background:var(--ok)"></span> Bắt: bật</span><span>11 API · 6 nhánh</span>
<span>Hàng đợi gửi: trống</span><span>Gửi qua Burp (Logger++ thấy)</span><span>Server round 4826: 9/11 đã lên</span>
<span class="grow"></span><span>Workspace: Default · V_13.9</span></div>'''


def bar(pattern):
    return '<span class="bar">' + "".join(f'<i class="{c}"></i>' for c in pattern) + '</span>'


ROWS = [
    # kind, depth, name/label, method, path, status, bar, flag, color, selected
    ("f", 0, "Toppage", "", "", "", "", '<span class="flag warn">4 cần xem</span>', "--b1", False, "11"),
    ("f", 1, "menu", "", "", "", "", '<span class="flag warn">1 cần xem</span>', "--b2", False, "4"),
    ("f", 2, 'button "Login"', "", "", "", "", '<span class="flag ok">ổn</span>', "--b4", False, "2"),
    ("a", 3, "API 1", "POST", "/api/v1/login", "200", "oooooooooo", '', "--b4", False, ""),
    ("a", 3, "API 2", "GET", "/api/v1/profile", "200", "oooooooooo", '', "--b4", False, ""),
    ("f", 2, "Users", "", "", "", "", '<span class="flag ok">ổn</span>', "--b3", False, "2"),
    ("a", 3, "API 3", "GET", "/api/v1/users/15", "401", "oooooooxxx", '<span class="flag ok">3 bị chặn (đúng)</span>', "--b3", True, ""),
    ("a", 3, "API 4", "GET", "/api/v1/search?q=a", "200", "oooooooooo", '', "--b3", False, ""),
    ("f", 1, "Orders", "", "", "", "", '<span class="flag warn">3 cần xem · 2 chờ duyệt</span>', "--b5", False, "5"),
    ("h", 2, "Chờ duyệt", "DELETE", "/api/v1/orders/91", "", "", '<span class="tag warn">Hỏi tôi trước</span>', "--b5", False, ""),
    ("a", 2, "API 7", "GET", "/api/v1/orders", "403", "ooxoxxxxxx", '<span class="flag bad">BAC?</span>', "--b5", False, ""),
    ("a", 2, "API 9", "POST", "/api/v1/cart", "200", "oooooooooo", '', "--b5", False, ""),
    ("a", 2, "API 10", "GET", "/api/v1/admin/stats", "200", "nnnnnnnnnn", '<span class="flag ok">chưa gửi</span>', "--b5", False, ""),
]


def tree_table():
    out = ['<table><colgroup><col style="width:4px"><col style="width:300px"><col style="width:70px"><col>'
           '<col style="width:64px"><col style="width:110px"><col style="width:150px"></colgroup>',
           '<tr><th class="strip"></th><th>Nhánh / API</th><th>Method</th><th>Path</th><th>Status</th><th>10 vai trò</th><th>Cần chú ý</th></tr>']
    for kind, depth, name, meth, path, st, pat, flag, col, sel, cnt in ROWS:
        pad = depth * 16
        stc = "bad" if st.startswith("4") or st.startswith("5") else ""
        w = " w" if meth in ("POST", "PUT", "PATCH", "DELETE") else ""
        if kind == "f":
            first = (f'<span class="indent" style="width:{pad}px"></span><span class="tw">▾</span>'
                     f'{ic("folder",14)} {name}<span class="cnt">{cnt} API</span>')
        elif kind == "h":
            first = (f'<span class="indent" style="width:{pad + 14}px"></span>{ic("shield",14,"var(--warn)")} '
                     f'<span style="color:var(--warn)" class="md">{name}</span>')
        else:
            first = f'<span class="indent" style="width:{pad + 14}px"></span><span class="muted">{name}</span>'
        out.append(f'<tr class="{kind}{" sel" if sel else ""}"><td class="strip" style="background:var({col})"></td>'
                   f'<td>{first}</td><td class="meth{w}">{meth}</td><td class="mono">{path}</td>'
                   f'<td class="st {stc}">{st}</td><td>{bar(pat) if pat else ""}</td><td>{flag}</td></tr>')
    out.append('</table>')
    return "\n".join(out)


def inspector():
    roles = [("01_Admin", "200", "ok"), ("02_Manager", "200", "ok"), ("03_Auditor", "200", "ok"),
             ("04_Support", "200", "ok"), ("05_UserA", "200", "ok"), ("06_UserB", "200", "ok"),
             ("07_UserC", "200", "ok"), ("08_TenantSwap", "403", "x"), ("09_Expired", "401", "x"), ("10_Guest", "401", "x")]
    rr = []
    for name, code, s in roles:
        mark = ic("check", 14, "var(--ok)") if s == "ok" else ic("x", 14, "var(--bad)")
        rr.append(f'<div class="rrow">{mark}<span>{name}</span><span class="st {"bad" if s != "ok" else ""}">{code}</span>'
                  f'<span class="muted" style="text-align:right">{"38 B" if s=="ok" else "12 B"}</span></div>')
    return f'''
<div class="insp">
  <div class="ih">
    <div class="t"><span class="meth">GET</span> <span class="mono" style="font-size:13px">/api/v1/users/15</span></div>
    <div style="display:flex;gap:6px;margin-top:8px;align-items:center">
      <span class="tag">API 3</span><span class="tag info">Excel dòng 201</span><span class="tag ok">Đúng như mong đợi</span>
      <span class="grow"></span><span class="btn">{ic("send",14)} Gửi lại</span><span class="btn ghost">{ic("more",16)}</span>
    </div>
  </div>
  <div class="tabs"><span>Tổng quan</span><span class="on">Vai trò (10)</span><span>Request</span><span>Response</span><span>Lịch sử</span></div>
  <div class="ib">
    <div class="callout ok"><b>Không thấy lỗi phân quyền.</b> 3 vai trò bị chặn đúng như mong đợi (hết hạn, khách, đổi tenant).
      <div class="muted" style="margin-top:4px">Đánh giá: 7 gọi được · 3 bị chặn (401, 403)</div></div>
    <div class="sect">Kết quả từng vai trò</div>
    {"".join(rr)}
  </div>
</div>'''


def crawl_screen(dark=False, overlay=""):
    return f'''
<div class="screen{" dark" if dark else ""}" id="{"crawl-dark" if dark else ("palette" if overlay else "crawl")}">
{header()}
{rail("crawl")}
<div class="main">
  <div class="toolbar">
    <span class="title">Thu thập</span>
    <div class="seg"><span class="on">Cây</span><span>Danh sách</span><span>Theo thời gian</span></div>
    <span class="chipf on">{ic("filter",12)} Cần chú ý</span><span class="chipf">Chờ duyệt</span><span class="chipf">+ Bộ lọc</span>
    <div class="grow"></div>
    <span class="btn ghost">Mở hết</span><span class="btn">{ic("plus",14)} Nhánh mới</span>
    <span class="btn primary">{ic("send",14,"#fff")} Gửi nhánh đang chọn</span>
  </div>
  <div class="split"><div class="pane">{tree_table()}</div><div class="pane">{inspector()}</div></div>
</div>
{status()}
{overlay}
</div>'''


def palette_overlay():
    rows = [
        ("Lệnh", None),
        ("send", "Gửi lại API đang chọn (10 vai trò)", "Ctrl Enter", True),
        ("send", "Gửi cả nhánh Orders", "", False),
        ("send", "Gửi riêng (Logger++ không thấy)", "", False),
        ("API", None),
        ("doc", "API 7 · GET /api/v1/orders", "Orders", False),
        ("doc", "API 9 · POST /api/v1/cart", "Orders", False),
        ("Nhánh", None),
        ("folder", "Toppage › Orders › Chi tiết", "chuyển nhánh đang crawl", False),
        ("Cài đặt", None),
        ("settings", "Gửi request › Chờ duyệt tối đa (phút)", "", False),
    ]
    out = ['<div class="scrim"></div><div class="palette">',
           f'<div class="pin">{ic("search",18)}<span>gửi</span><span class="grow"></span><span class="kbd">Esc</span></div>']
    for r in rows:
        if r[1] is None:
            out.append(f'<div class="grp">{r[0]}</div>')
        else:
            icon, text, right, on = r
            out.append(f'<div class="prow{" on" if on else ""}">{ic(icon,15)}<span>{text}</span>'
                       f'<span class="muted">{"<span class=kbd>" + right + "</span>" if right and " " in right and right[0].isupper() and len(right) < 12 else right}</span></div>')
    out.append('<div class="status" style="height:30px">↑↓ chọn · Enter chạy · Tab chuyển nhóm<span class="grow"></span>Mọi nút trên giao diện đều có ở đây</div></div>')
    return "\n".join(out)


def inbox_screen():
    groups = [
        ("Chờ duyệt (Hỏi tôi trước)", "2", [
            ("shield", "DELETE /api/v1/orders/91", "Orders · chặn lúc 14:02 · còn 7 phút", "Gửi lên server", True),
            ("shield", "PUT /api/v1/profile", "Toppage › menu · chặn lúc 14:05 · còn 9 phút", "Gửi lên server", False)]),
        ("API mới chờ xếp chỗ", "3", [
            ("doc", "GET /api/v1/orders/77", "Gợi ý: Orders › Chi tiết (theo Excel dòng 204)", "Đặt vào đây", False),
            ("doc", "POST /api/v1/cart", "Gợi ý: Orders", "Đặt vào đây", False)]),
        ("Server tracking: chưa có trên server", "2", [
            ("server", "GET /api/v1/search?q=a", "Round 4826 · chưa có dòng nào cùng path", "Gửi qua Burp", False)]),
        ("Lỗi đang mở", "1", [
            ("x", "GET /api/v1/orders/78/invoice", "Nghiêm trọng · BAC: UserB xem được hóa đơn của UserA", "Mở", False)]),
    ]
    out = []
    for title, n, items in groups:
        out.append(f'<div class="grp">{title}<span class="faint">{n}</span></div>')
        for icon, t, sub, act, sel in items:
            out.append(f'<div class="item{" sel" if sel else ""}">{ic(icon,16)}<div><div class="mono">{t}</div>'
                       f'<div class="sub">{sub}</div></div><span class="btn">{act}</span></div>')
    detail = f'''
<div class="insp"><div class="ih"><div class="t">{ic("shield",16,"var(--warn)")} Chờ duyệt: DELETE <span class="mono">/api/v1/orders/91</span></div>
<div class="muted" style="margin-top:6px">Luật: "Hỏi tôi trước" cho DELETE · nhánh Orders · trình duyệt đang chờ</div></div>
<div class="tabs"><span class="on">Request (sửa được)</span><span>Vì sao bị chặn</span></div>
<div class="ib"><pre class="mono" style="margin:0;line-height:1.6">DELETE /api/v1/orders/91 HTTP/2
Host: api.example.test
Authorization: Bearer eyJhbGciOi...
Content-Type: application/json

{{"reason": "test"}}</pre>
<div style="display:flex;gap:8px;margin-top:16px"><span class="btn primary">{ic("send",14,"#fff")} Gửi lên server</span>
<span class="btn">Gửi riêng</span><span class="btn">Giữ lại, trả 200 giả</span><span class="grow"></span><span class="btn ghost">Hủy</span></div>
<div class="callout info" style="margin-top:16px">Hết giờ chờ (10 phút) request được giữ trên cây, không gửi. Nhật ký ghi từng bước gửi.</div>
</div></div>'''
    return f'''
<div class="screen" id="inbox">{header()}{rail("inbox")}
<div class="main"><div class="toolbar"><span class="title">Hộp việc</span><span class="muted">Mọi thứ đang chờ bạn quyết định, ở một chỗ</span>
<div class="grow"></div><span class="chipf on">Tất cả 8</span><span class="chipf">Chờ duyệt 2</span><span class="chipf">Xếp chỗ 3</span><span class="chipf">Server 2</span><span class="chipf">Lỗi 1</span></div>
<div class="split"><div class="pane list">{"".join(out)}</div><div class="pane">{detail}</div></div></div>{status()}</div>'''


def matrix_screen():
    roles = ["Admin", "Manager", "Auditor", "Support", "UserA", "UserB", "UserC", "Tenant", "Expired", "Guest"]
    data = [
        ("POST", "/api/v1/login", "oooooooooo"),
        ("GET", "/api/v1/users/15", "ooooooo--+"),
        ("GET", "/api/v1/orders", "oo-o------"),
        ("GET", "/api/v1/orders/78/invoice", "oo---V-.--"),
        ("GET", "/api/v1/admin/stats", "o--V---.-V"),
        ("POST", "/api/v1/cart", "oooo?ooo--"),
    ]
    head = "".join(f"<th>{r}</th>" for r in roles)
    rows = []
    for m, p, pat in data:
        cells = []
        for c in pat:
            if c == "o":
                cells.append('<td class="c-ok">✓</td>')
            elif c == "-":
                cells.append('<td class="c-x">·</td>')
            elif c == "V":
                cells.append('<td><span class="c-v">200 !</span></td>')
            elif c == "?":
                cells.append('<td class="c-u">?</td>')
            elif c == "+":
                cells.append('<td class="c-x">·</td>')
            else:
                cells.append('<td class="faint">chưa gửi</td>')
        rows.append(f'<tr><td class="meth">{m}</td><td class="mono">{p}</td>{"".join(cells)}</tr>')
    legend = ('<span>✓ gọi được, đúng mong đợi</span><span>· bị chặn, đúng mong đợi</span>'
              '<span style="color:var(--bad)" class="md">200 ! gọi được nhưng không được phép (nghi lỗi)</span>'
              '<span style="color:var(--warn)">? chưa có luật mong đợi</span>')
    return f'''
<div class="screen" id="matrix">{header()}{rail("access")}
<div class="main"><div class="toolbar"><span class="title">Phân quyền</span>
<div class="seg"><span class="on">Ma trận</span><span>Lỗi (3)</span><span>Vai trò (10)</span></div>
<span class="chipf on">{ic("filter",12)} Chỉ hiện bất thường</span><div class="grow"></div><span class="btn">Xuất Excel</span><span class="btn primary">Gửi lại các ô nghi lỗi</span></div>
<div style="padding:0 0 0 0;overflow:hidden"><table class="mx"><colgroup><col style="width:70px"><col style="width:300px"></colgroup>
<tr><th>Method</th><th>Path</th>{head}</tr>{"".join(rows)}</table>
<div style="display:flex;gap:22px;padding:14px 16px;color:var(--muted);font-size:12px;border-top:1px solid var(--border)">{legend}</div>
<div class="callout" style="margin:8px 16px;max-width:720px"><b>2 ô nghi lỗi phân quyền.</b> Bấm vào ô để so sánh response của vai trò đó với vai trò được phép, rồi đánh dấu "Lỗi" hoặc "Đúng".</div>
</div></div>{status()}</div>'''


def settings_screen():
    cats = [("Bắt API", ""), ("Trùng lặp & vị trí", ""), ("Gửi request", ""), ("Cổng chặn", "2"), ("File Excel", ""),
            ("Repeater & Copy", ""), ("Server tracking", ""), ("Làm chung", ""), ("Giao diện", ""), ("Workspace", ""),
            ("Nhật ký", "")]
    c = "".join(f'<div class="cat{" on" if n == "Gửi request" else ""}"><span>{n}</span><span class="faint">{b}</span></div>' for n, b in cats)
    rows = [
        ("Chế độ gửi", "Tốc độ và số request song song mỗi host (chống 429 / 503)", '<div class="input">Tùy chỉnh <span class="faint">▾</span></div>'),
        ("Khoảng nghỉ giữa 2 request", "Cộng trừ dao động ngẫu nhiên bên dưới", '<div class="input">50 ms</div>'),
        ("Gửi riêng", "Mọi lần gửi của JCrawl đi thẳng tới server, Logger / Logger++ không ghi", '<div class="sw"></div>'),
        ("Chờ duyệt tối đa", "Hết giờ: không gửi, request được giữ trên cây để gửi sau", '<div class="input">10 phút</div>'),
        ("Gửi lại khi có 200", "Cách xử lý API thao tác (POST / PUT / PATCH / DELETE) đã thành công", '<div class="input">Lấy ID mới <span class="faint">▾</span></div>'),
    ]
    f = "".join(f'<div class="frow"><div><div class="md">{a}</div><div class="h">{b}</div></div>{w}</div>' for a, b, w in rows)
    return f'''
<div class="screen" id="settings">{header()}{rail("settings")}
<div class="main"><div class="toolbar"><span class="title">Cài đặt</span><div class="search" style="width:360px">{ic("search",14)}<span>Tìm cài đặt (vd: 429, Logger, Excel)</span></div>
<div class="grow"></div><span class="muted">Tự lưu</span></div>
<div style="display:grid;grid-template-columns:220px 1fr;min-height:0"><div class="cats">{c}</div>
<div class="form"><div class="title" style="margin-bottom:2px">Gửi request</div><div class="muted">Áp dụng cho mọi lần gửi lại theo vai trò và request được duyệt từ cổng chặn.</div>
{f}<div class="adv">{ic("chev",14)} Nâng cao (5): số luồng, tự gửi lại 429 / 503, ID cho mỗi vai trò...</div>
<div class="callout info" style="margin-top:18px">Kiểm tra Logger++: gửi 1 GET vô hại có <span class="mono">?jcrawl-check=...</span> rồi tìm trong Logger++. <span class="btn" style="margin-left:8px">Kiểm tra</span></div>
</div></div></div>{status()}</div>'''


def project_screen():
    card = lambda t, body: f'<div style="border:1px solid var(--border);border-radius:10px;padding:14px 16px"><div class="sect" style="margin-top:0">{t}</div>{body}</div>'
    prog = '<div style="height:8px;border-radius:4px;background:var(--surface2);overflow:hidden"><div style="width:72%;height:100%;background:var(--ok);opacity:.7"></div></div>'
    return f'''
<div class="screen" id="project">{header()}{rail("project")}
<div class="main"><div class="toolbar"><span class="title">Dự án</span>
<div class="seg"><span class="on">Tổng quan</span><span>Danh sách API (Excel)</span><span>Khách hàng & Q&amp;A</span><span>Server round</span><span>Xuất</span></div>
<div class="grow"></div><span class="btn">Làm chung...</span><span class="btn primary">Xuất báo cáo</span></div>
<div style="padding:18px;display:grid;grid-template-columns:repeat(3,1fr);gap:14px;align-content:start">
{card("Tiến độ crawl", f'<div style="font-size:22px;font-weight:600">72%</div><div class="muted" style="margin-bottom:8px">81 / 112 dòng Excel đã có API</div>{prog}')}
{card("Server round 4826", '<div style="font-size:22px;font-weight:600">9 / 11</div><div class="muted">API đã lên server · 2 chưa lên</div><div style="margin-top:8px"><span class="btn">Đối chiếu</span></div>')}
{card("Việc cần làm", '<div>✓ Tải Excel chuẩn</div><div>✓ Tài khoản web: 2</div><div class="muted">○ Làm chung với nhóm</div><div class="muted">○ Gửi khách hàng vòng 1</div>')}
{card("Nhóm", '<div>Hậu (PIC) · Lan · Minh</div><div class="muted">Đồng bộ Google Sheet: 2 phút trước</div>')}
{card("Lỗi", '<div><span style="color:var(--bad)" class="md">1 nghiêm trọng</span> · 2 cao · 4 trung bình</div><div class="muted">3 đã sửa</div>')}
{card("Nhật ký nhóm", '<div class="muted">14:05 Lan: thêm 3 API vào Orders</div><div class="muted">13:40 Minh: đánh dấu lỗi API 12</div>')}
</div></div>{status()}</div>'''


def empty_screen():
    return f'''
<div class="screen" id="empty">{header(0)}{rail("crawl", 0)}
<div class="main"><div class="toolbar"><span class="title">Thu thập</span><div class="seg"><span class="on">Cây</span><span>Danh sách</span><span>Theo thời gian</span></div></div>
<div class="empty"><div>{ic("crawl",40)}<div class="title" style="margin:10px 0 4px;color:var(--text)">Chưa có API nào</div>
<div style="max-width:460px">Bật <b>Bắt</b> ở trên rồi thao tác trên web qua Proxy của Burp. Request mới vào nhánh đang crawl
<span class="md" style="color:var(--text)">Toppage › menu › button "Search"</span>.</div>
<div style="display:flex;gap:8px;justify-content:center;margin-top:14px"><span class="btn primary">Bật Bắt</span><span class="btn">Nạp danh sách API (Excel)</span><span class="btn ghost">Mở dự án khác...</span></div></div></div>
</div>{status()}</div>'''


html = f'''<!doctype html><html><head><meta charset="utf-8"><link rel="stylesheet" href="mock.css">
<style>body{{margin:0;padding:20px;background:#d4d4d8;display:flex;flex-direction:column;gap:24px}}</style></head><body>
{crawl_screen()}
{crawl_screen(dark=True)}
{crawl_screen(overlay=palette_overlay())}
{inbox_screen()}
{matrix_screen()}
{project_screen()}
{settings_screen()}
{empty_screen()}
</body></html>'''
open("mock.html", "w", encoding="utf-8").write(html)
print("ok")
