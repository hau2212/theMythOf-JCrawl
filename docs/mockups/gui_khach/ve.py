#!/usr/bin/env python3
"""Ban ve: gui khach bang mot file chung. Du lieu gia. Chay: python3 mau.py . ; python3 ve.py (ghi vao ve/, mo bang trinh duyet)."""
import base64, os, shutil

exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "v16_24", "ve.py"), encoding="utf-8").read().split("\nFILES = {")[0])   # khung, mau, icon chung
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "ve")
os.makedirs(OUT, exist_ok=True)

UI.update({
    "xls": '<path d="M3 2.5h7l3 3v8H3zM10 2.5v3h3"/><path d="m5.6 8 3 4M8.6 8l-3 4"/>', "copy": '<path d="M5.5 5.5h8v8h-8zM10.5 5.5v-3h-8v8h3"/>', "help": '<circle cx="8" cy="8" r="6"/><path d="M6.3 6.3a1.8 1.8 0 1 1 2.6 1.6c-.6.3-.9.7-.9 1.3M8 11.4h.01"/>',
    "img": '<path d="M2.5 3h11v10h-11zM2.5 10.5l3-3 2.6 2.6L10 8.300l3.500 3.200"/><circle cx="10.300" cy="5.800" r="1"/>', "cloud": '<path d="M4.800 12.500a2.800 2.800 0 0 1-.3-5.600 3.800 3.800 0 0 1 7.300.6 2.500 2.500 0 0 1-.3 5z"/>', "mail": '<path d="M2 3.500h12v9H2zM2 4.500l6 4.500 6-4.500"/>',
    "ask": '<path d="M2.500 3h11v8H7l-3 2.500V11H2.500z"/>', "check": '<path d="m3 8.500 3.300 3.200L13 4.500"/>', "crop": '<path d="M4.500 1.500v10h10M1.500 4.500h10v10"/>', "sync": '<path d="M13 6.500A5.200 5.200 0 0 0 3.800 5M3 9.500A5.200 5.200 0 0 0 12.200 11M3.500 2.500V5H6M12.500 13.500V11H10"/>',
    "hist": '<circle cx="8" cy="8" r="6"/><path d="M8 4.500V8l2.500 1.500"/>',
})

# cau, chuc nang, cau hoi, so anh, tra loi, ai, tinh trang
Q = [
    (3, "Khách hàng", "Số điện thoại khách hàng có cần che bớt khi nhân viên xem không?", 1, "Có, chỉ hiện 3 số cuối.", "Chị Hoa, 15:20", "new"),
    (4, "Đơn hàng", "Đơn hàng đã giao thì nhân viên có được sửa ghi chú không?", 0, "Ý bạn là ghi chú nội bộ hay ghi chú khách thấy?", "Chị Hoa, 15:18", "back"),
    (1, "Đơn hàng", "Tài khoản Nhân viên xóa được đơn hàng của người khác. Có đúng thiết kế không?", 2, "", "", "out"),
    (2, "Báo cáo", "Nhân viên có được xem báo cáo doanh thu của mọi chi nhánh không?", 1, "", "", "out"),
    (7, "Giỏ hàng", "Giỏ hàng có cần giữ lại khi khách đăng xuất không?", 8, "", "", "draft"),
    (8, "Tìm kiếm", "Từ khóa tìm kiếm có được lưu theo từng khách không?", 0, "", "", "draft"),
    (5, "Trang chủ", "Khách chưa đăng nhập có được xem giá không?", 0, "Được xem.", "Anh Minh, 20/12", "done"),
    (6, "Cấu hình", "Có cần ghi lại ai đổi cấu hình không?", 1, "Cần, giữ 90 ngày.", "Anh Minh, 21/12", "done"),
]
STATE = {"new": ("Có trả lời mới", "ok"), "back": ("Khách hỏi lại", "warn"), "out": ("Đang hỏi khách", "acc"), "draft": ("Chưa vào file", "mut"), "done": ("Đã xong", "dim")}
CHIPS = [("all", "Tất cả", 8, "mut"), ("draft", "Chưa vào file", 2, "mut"), ("out", "Đang hỏi khách", 2, "acc"), ("new", "Có trả lời mới", 2, "ok"), ("done", "Đã xong", 2, "dim")]

CSSK = """.proj{display:flex;align-items:center;gap:8px;padding:5px 12px;border-bottom:1px solid var(--ln);background:var(--bg);min-height:42px}
.fbox{display:flex;align-items:center;gap:12px;padding:12px;border-bottom:1px solid var(--ln);background:var(--bar)}.fbox .x{width:36px;height:36px;border-radius:7px;background:#1a7a3e;color:#fff;display:flex;align-items:center;justify-content:center;flex:none}
.fl{display:flex;align-items:center;gap:6px;padding:8px 12px;border-bottom:1px solid var(--ln)}.fk{height:30px;padding:0 11px;border-radius:15px;border:1px solid var(--ln);background:none;display:inline-flex;align-items:center;gap:7px;white-space:nowrap}.fk i{width:8px;height:8px;border-radius:50%;background:var(--k)}.fk b{font-weight:600}.fk.on{background:var(--sel);border-color:var(--sb)}
.fl .ar{color:var(--dim);display:inline-flex}
.q td{height:52px!important;vertical-align:middle}.q .two{white-space:normal;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden;line-height:18px}.q tr{cursor:pointer}
.tag{display:inline-flex;align-items:center;gap:6px;height:22px;padding:0 9px;border-radius:11px;border:1px solid var(--k);color:var(--k);font-size:12px;white-space:nowrap}
.sd{width:430px;flex:none;border-left:1px solid var(--ln);background:var(--bar);overflow:auto}.sd h2{margin:0;font-size:15px;line-height:22px;font-weight:600}.sd h3{margin:0 0 6px;font-size:12px;line-height:16px;font-weight:600;color:var(--mut)}
.say{border:1px solid var(--ok);border-left-width:4px;border-radius:6px;padding:10px 12px;background:var(--in);font-size:14px;line-height:21px}
.shot{display:block;width:100%;border:1px solid var(--ln);border-radius:6px}
.veil{position:absolute;inset:0;background:rgba(0,0,0,.5);display:flex;align-items:center;justify-content:center;z-index:40}.dg{width:760px;background:var(--bg);border:1px solid var(--ln);border-radius:10px;overflow:hidden;box-shadow:0 8px 30px rgba(0,0,0,.35)}
.dg>header{padding:16px 20px 12px;border-bottom:1px solid var(--ln)}.dg>footer{padding:12px 20px;border-top:1px solid var(--ln);display:flex;gap:8px;align-items:center;background:var(--bar)}.dg .in{padding:16px 20px;display:flex;flex-direction:column;gap:16px}
.wl{display:grid;grid-template-columns:26px 1fr auto;gap:8px 10px;align-items:center}.wl .n{width:26px;height:22px;border-radius:5px;background:var(--sel);color:var(--acc);display:flex;align-items:center;justify-content:center;font-weight:600}
.lay{display:grid;grid-template-columns:repeat(3,1fr);gap:10px}.lay button{border:1px solid var(--ln);border-radius:8px;background:none;padding:10px;text-align:left;display:flex;flex-direction:column;gap:8px}.lay button.on{border-color:var(--sb);box-shadow:inset 0 0 0 1px var(--sb);background:var(--sel)}
.warnb{border:1px solid var(--warn);border-left-width:4px;border-radius:6px;padding:10px 12px;display:flex;align-items:center;gap:12px}
.mini{height:74px;border-radius:4px;background:#fff;padding:5px;display:flex;gap:4px;flex-direction:column}.mini i{display:block;border-radius:2px}
.h1{font-size:20px;line-height:28px;font-weight:600;margin:0}
.k-ok{--k:var(--ok)}.k-warn{--k:var(--warn)}.k-acc{--k:var(--acc)}.k-mut{--k:var(--mut)}.k-dim{--k:var(--dim)}
.way2{border:1px solid var(--ln);border-radius:10px;padding:20px;background:var(--bar);display:flex;flex-direction:column;gap:12px;flex:1 1 0}.way2 ol{margin:0;padding-left:20px;display:flex;flex-direction:column;gap:6px}
"""


def tone(k):
    return f"--k: var(--{k})"


def tabs(on="Khách hàng", tools=""):
    l = "".join(f'<button type="button" class="{"on" if t == on else ""}">{t}</button>' for t in ("Tổng quan", "Danh sách API", "Hỏi đáp", "Khách hàng", "Xuất file", "Server", "Đối chiếu", "Đẩy lên server"))
    return f'<div class="proj"><b style="font-weight: 600">Dự án</b><span class="seg">{l}</span><span class="sp"></span>{tools}</div>'


def mini(kind):
    y, n, g, l = "background:#FCD34D", "background:#1E293B", "background:#dfe5ec", "background:#c3ccd6"
    top = f'<span style="display:flex;gap:3px;height:15px"><span style="flex:3;display:flex;flex-direction:column;gap:3px"><i style="height:4px;{n}"></i><i style="height:4px;width:75%;{l}"></i></span><i style="flex:2;{y}"></i></span>'
    if kind == 1:
        tab = "".join(f'<i style="width:16px;height:7px;{n if k == 1 else l}"></i>' for k in range(4))
        return f'<span class="mini">{top}<i style="flex:1;{g}"></i><span style="display:flex;gap:3px">{tab}</span></span>'
    if kind == 2:
        return f'<span class="mini">{top}<i style="height:14px;{g}"></i>{top}<i style="flex:1;{g}"></i></span>'
    r = "".join(f'<span style="flex:1;display:flex;gap:3px"><i style="flex:1;{l}"></i><i style="flex:2;{l}"></i><i style="flex:2;{g}"></i><i style="flex:2;{y}"></i></span>' for _ in range(3))
    return f'<span class="mini"><i style="height:7px;{n}"></i>{r}</span>'


def b64(p):
    return "data:image/png;base64," + base64.b64encode(open(os.path.join(HERE, p), "rb").read()).decode()


def khach_hang():
    tools = f'<button type="button" class="bt">{ui("undo")}Hoàn tác</button><button type="button" class="bt" onClick="{{{{openUp}}}}">{ui("sync")}Cập nhật file, thêm 2 câu...</button><button type="button" class="bt pri">{ui("check")}Nhận 1 câu trả lời</button>'
    box = f"""<div class="fbox"><span class="x">{ui("xls", 20)}</span><div class="col" style="flex: 1 1 0"><b style="font-weight: 600; font-size: 14px; line-height: 20px">HoiDap_Cua_hang_ABC.xlsx</b>
<span class="mut">Một file dùng mãi. Bạn cập nhật hôm nay 14:05, khách ghi hôm nay 15:20. JCrawl tự đọc mỗi phút.</span></div>
<button type="button" class="bt">{ui("open")}Mở file</button><button type="button" class="bt">{ui("copy")}Chép đường dẫn</button><button type="button" class="bt">{ui("help")}Cách gửi khách...</button>{ib("hist", "Các lần cập nhật và bản lưu")}</div>"""
    chips = []
    for k, (key, name, n, c) in enumerate(CHIPS):
        arrow = f'<span class="ar">{ui("right", 14)}</span>' if k > 1 else ""
        chips.append(f'{arrow}<button type="button" class="fk {{{{k_{key}}}}}" style="{tone(c)}" onClick="{{{{f_{key}}}}}">' + ("" if key == "all" else "<i></i>") + f"{name} <b>{n}</b></button>")
    flt = f'<div class="fl" role="group" aria-label="Lọc theo tình trạng">{"".join(chips)}<span class="sp"></span>{ib("find", "Tìm câu hỏi")}</div>'
    rows = []
    for k, (no, fn, q, pics, a, who, st) in enumerate(Q):
        say, c = STATE[st]
        tick = f'<input type="checkbox" aria-label="Chọn câu {no}" {"checked" if st in ("new", "draft") else ""}>' if st in ("new", "draft", "back") else ""
        im = f'<span class="stat">{ui("img", 14)}{pics}</span>' if pics else ""
        ans = f'<span class="two">{a}</span>' if a else '<span class="mut">Khách chưa trả lời</span>' if st == "out" else '<span class="mut">Vào file ở lần cập nhật tới</span>'
        rows.append(f'<tr style="display: {{{{v_{st}}}}}" class="{{{{r{k}}}}}" onClick="{{{{o{k}}}}}"><td style="width: 38px">{tick}</td><td style="width: 58px" class="b">{no}</td><td style="width: 120px" class="mut">{fn}</td><td><span class="two">{q}</span></td><td style="width: 56px">{im}</td><td style="width: 29%">{ans}</td><td style="width: 150px"><span class="tag" style="{tone(c)}">{say}</span></td></tr>')
    table = '<div class="grow" style="overflow: auto"><table class="t q"><thead><tr><th style="width: 38px"></th><th style="width: 58px">Câu</th><th style="width: 120px">Chức năng</th><th>Câu hỏi</th><th style="width: 56px">Ảnh</th><th style="width: 29%">Khách trả lời</th><th style="width: 150px">Tình trạng</th></tr></thead><tbody>' + "".join(rows) + "</tbody></table></div>"
    pic = b64("anh_mau/nho_kh.png")
    side = f"""<aside class="sd col" aria-label="Câu đang chọn"><div style="padding: 14px; display: flex; flex-direction: column; gap: 14px">
<div style="display: flex; align-items: center; gap: 8px"><b class="b">Câu {{{{q.no}}}}</b><span class="mut">{{{{q.fn}}}}</span><span class="sp"></span><span class="tag {{{{q.k}}}}">{{{{q.say}}}}</span></div>
<h2>{{{{q.q}}}}</h2>
<sc-if value="{{{{q.has}}}}" hint-placeholder-val="{{{{true}}}}"><div><h3>Khách trả lời, {{{{q.who}}}}</h3><div class="say">{{{{q.a}}}}</div></div></sc-if>
<sc-if value="{{{{q.act}}}}" hint-placeholder-val="{{{{true}}}}"><div style="display: flex; gap: 8px"><button type="button" class="bt pri">{ui("check")}Nhận câu này</button><button type="button" class="bt">{ui("ask")}Hỏi lại...</button><button type="button" class="bt">Để sau</button></div></sc-if>
<sc-if value="{{{{q.back}}}}" hint-placeholder-val="{{{{false}}}}"><div style="display: flex; gap: 8px"><button type="button" class="bt pri">{ui("ask")}Trả lời khách...</button><button type="button" class="bt">{ui("check")}Coi là đã trả lời</button></div></sc-if>
<sc-if value="{{{{q.wait}}}}" hint-placeholder-val="{{{{false}}}}"><span class="mut">Khách chưa ghi gì vào ô vàng của câu này.</span></sc-if>
<sc-if value="{{{{q.pic}}}}" hint-placeholder-val="{{{{true}}}}"><div><h3>Ảnh đã gửi, chữ trong ảnh đủ to</h3><img class="shot" src="{pic}" alt="Ảnh màn hình giả của trang Khách hàng"></div></sc-if></div></aside>"""
    qs = json.dumps([dict(no=n, fn=f, q=q, a=a, who=w, has=bool(a), wait=not a, act=st == "new", back=st == "back", pic=n == 3, say=STATE[st][0], k="k-" + STATE[st][1]) for n, f, q, pc, a, w, st in Q], ensure_ascii=False)
    dg = f"""<sc-if value="{{{{up}}}}" hint-placeholder-val="{{{{false}}}}"><div class="veil"><section class="dg" role="dialog" aria-label="Cập nhật file gửi khách">
<header><h2 class="h1">Cập nhật file gửi khách</h2><span class="mut">Ghi vào đúng file đang dùng, đường dẫn khách đang có vẫn mở được.</span></header>
<div class="in">
<sc-if value="{{{{busy}}}}" hint-placeholder-val="{{{{false}}}}"><div class="warnb"><span class="grow"><b class="b">Khách có thể đang mở file.</b> File vừa đổi 40 giây trước. Đợi khách nghỉ tay 5 phút thì an toàn hơn.</span><button type="button" class="bt">Đợi rồi tự ghi</button></div></sc-if>
<div class="wl"><span class="n">+2</span><span>Thêm câu 7, câu 8, đứng đầu file và có chữ MỚI</span><button type="button" class="bt" style="height: 26px">Xem</button>
<span class="n">2</span><span>Giữ câu 1, câu 2 đang hỏi, kể cả chữ khách đang ghi dở</span><span></span>
<span class="n">2</span><span>Câu 3, câu 4 khách vừa trả lời: đọc về JCrawl trước, trong file vẫn còn</span><span></span>
<span class="n">2</span><span>Câu 5, câu 6 đã xong: nằm ở sheet Đã xong</span><span></span></div>
<div><h3 style="margin: 0 0 8px; font-size: 13px">Cách sắp xếp</h3><div class="lay"><button type="button" class="{{{{l1}}}}" onClick="{{{{s1}}}}">{mini(1)}<b class="b">Mỗi câu một trang</b><span class="mut">Ô vàng đứng yên khi cuộn ảnh</span></button><button type="button" class="{{{{l2}}}}" onClick="{{{{s2}}}}">{mini(2)}<b class="b">Một trang</b><span class="mut">Mọi câu nối nhau, cuộn một mạch</span></button><button type="button" class="{{{{l3}}}}" onClick="{{{{s3}}}}">{mini(3)}<b class="b">Bảng</b><span class="mut">Lọc được, ảnh lớn ở sheet riêng</span></button></div></div>
<span class="mut">Ảnh luôn rộng hết trang và giữ nguyên bản gốc, khách không phải kéo giãn hay kéo ngang.</span>
<div class="warnb"><span class="grow"><b class="b">Câu 7, ảnh 3: chữ sẽ nhỏ.</b> Ảnh rộng 1.920 điểm, chữ vào file còn 61%.</span><button type="button" class="bt">{ui("crop")}Cắt lấy phần chính</button></div>
</div>
<footer><span class="mut">Bản trước được lưu lại, quay về được.</span><span class="sp"></span><button type="button" class="bt" onClick="{{{{shut}}}}">Hủy</button><button type="button" class="bt">Duyệt từng ô...</button><button type="button" class="bt pri" onClick="{{{{shut}}}}">{ui("sync")}Cập nhật file</button></footer></section></div></sc-if>"""
    bar = f"""<div class="bar"><button type="button" class="rec"><i></i>Đang bắt</button><button type="button" class="dest"><span>Toppage<span class="sep">/</span>Đơn hàng<span class="sep">/</span><b>Chi tiết</b></span>{ui("down", 14)}</button><span class="sp"></span><button type="button" class="bt">15 API</button>{ib("find", "Tìm API, nhánh, lệnh (Ctrl+K)")}</div>"""
    nv = nav().replace('class="ib on"', 'class="ib "').replace('class="ib " aria-label="Dự án"', 'class="ib on" aria-label="Dự án"')
    foot = '<div class="foot"><span>2 câu có trả lời mới, 2 câu đang hỏi khách, 2 câu chưa vào file</span><span class="sp"></span><span>Đọc file khách: vừa xong</span></div>'
    body = f'<div class="{{{{cls}}}}" style="position: relative; height: 100vh; min-height: 820px; --row: 32px; --gap: 8px">{nv}<div class="col grow">{bar}{tabs(tools=tools)}{box}{flt}<div style="display: flex; flex: 1 1 0; min-height: 0">{table}{side}</div>{foot}</div>{dg}</div>'
    show = ", ".join(f"v_{k}: s.f === 'all' || s.f === '{k}'" + (" || s.f === 'new'" if k == "back" else "") + " ? 'table-row' : 'none'" for k in STATE)
    vals = "cls: 'app i-net' + (s.light ? ' light' : ''), q: " + qs + "[s.at], up: s.up, busy: s.busy, openUp: set({ up: true }), shut: set({ up: false, busy: false }), " + show + ", " + ", ".join(f"k_{k}: on(s.f === '{k}'), f_{k}: set({{ f: '{k}' }})" for k, *_ in CHIPS) \
        + ", " + ", ".join(f"r{k}: s.at === {k} ? 'pick' : '', o{k}: set({{ at: {k} }})" for k in range(len(Q))) + ", " + ", ".join(f"l{k}: on(s.l === {k}), s{k}: set({{ l: {k} }})" for k in (1, 2, 3))
    return page("Khách hàng, một file chung", body, "{ f: 'all', at: 0, up: false, busy: false, l: 1, light: false }", vals, 1600, 820, CSS4 + CSSK)


def lan_dau():
    card = lambda k, t, d, steps, note, on: f'<section class="way2" style="{"border-color: var(--sb)" if on else ""}"><div style="display: flex; align-items: center; gap: 10px"><span style="color: var(--acc)">{ui(k, 24)}</span><h2 style="margin: 0; font-size: 16px; line-height: 22px">{t}</h2></div><span class="mut">{d}</span><ol>{"".join(f"<li>{s}</li>" for s in steps)}</ol><span class="mut">{note}</span><span class="sp"></span><button type="button" class="bt {"pri" if on else ""}" style="align-self: flex-start">{"Chọn thư mục OneDrive..." if on else "Tạo file rồi gửi"}</button></section>'
    a = card("cloud", "Làm chung qua đường dẫn", "Khách mở đường dẫn bằng trình duyệt, ghi thẳng vào ô vàng.", ("Chọn một thư mục trong OneDrive của công ty.", "Bấm Cập nhật file. JCrawl tạo file ở đó.", "Chuột phải file, chọn Chia sẻ, cho phép sửa, gửi đường dẫn cho khách <b>một lần</b>."), "Từ đó về sau chỉ bấm Cập nhật file. Khách ghi gì JCrawl tự thấy trong vài phút.", True)
    b = card("mail", "Gửi file qua mail hay chat", "Khách tải file về, ghi vào ô vàng rồi gửi lại.", ("Bấm Cập nhật file, JCrawl tạo file trong dự án.", "Kéo file đó vào mail hay chat gửi khách.", "Khách gửi lại thì kéo file thả vào trang này."), "Khách đổi tên file cũng được, trả lời file cũ cũng được: JCrawl ghép theo từng câu.", False)
    body = f'<div class="{{{{cls}}}}" style="min-height: 100vh; padding: 28px 32px; flex-direction: column; gap: 18px"><div><h1 class="h1">Khách trả lời bằng cách nào?</h1><span class="mut">Cả hai cách dùng cùng một file, đổi lúc nào cũng được.</span></div><div style="display: flex; gap: 20px; flex: 1 1 0">{a}{b}</div></div>'
    return page("Lần đầu", body, "{ light: false }", "cls: 'app i-net' + (s.light ? ' light' : '')", 1120, 430, CSS4 + CSSK)


def vong():
    """Vong la gi, va mot file chung khac gi."""
    f = lambda t, d, c="#1a7a3e", w=150: f'<div style="width: {w}px; border: 1px solid var(--ln); border-top: 4px solid {c}; border-radius: 6px; padding: 10px; background: var(--bg)"><b class="b">{t}</b><br><span class="mut">{d}</span></div>'
    ar = lambda t="": f'<span class="mut" style="display: inline-flex; align-items: center; gap: 4px">{t}{ui("right", 18)}</span>'
    box = lambda t, d, inner: f'<section class="way2"><h2 style="margin: 0; font-size: 17px; line-height: 24px">{t}</h2><span class="mut">{d}</span><div style="display: flex; flex-direction: column; gap: 14px; margin-top: 4px">{inner}</div></section>'
    now = box("Bây giờ: mỗi vòng một file", "Vòng là một lần gửi câu hỏi và đợi khách trả lời.",
              "".join(f'<div style="display: flex; align-items: center; gap: 10px"><b class="b" style="width: 56px">{v}</b>{f(a, b, w=190)}{ar()}{f("Khách gửi lại", c, "#b45309", 150)}</div>' for v, a, b, c in
                      (("Vòng 1", "HoiDap_vong1.xlsx", "câu 1 tới 10", "xong 7 câu"), ("Vòng 2", "HoiDap_vong2.xlsx", "3 câu còn lại, 5 câu mới", "xong 6 câu"), ("Vòng 3", "HoiDap_vong3.xlsx", "2 câu còn lại, 1 câu mới", "đang đợi"))) +
              '<span style="color: var(--warn)">Khách có 3 file, 3 đường dẫn, dễ ghi nhầm file cũ.</span>')
    new = box("Mới: một file dùng mãi", "Có câu mới thì bấm Cập nhật file, vẫn đúng file đó.",
              f'<div style="display: flex; align-items: center; gap: 14px">{f("HoiDap_Cua_hang_ABC.xlsx", "Khách giữ một đường dẫn duy nhất", w=250)}</div>' +
              "".join(f'<div style="display: flex; align-items: flex-start; gap: 10px"><span class="now" style="flex: none">{k}</span><span>{t}</span></div>' for k, t in enumerate(("Bạn viết câu hỏi ở trang Hỏi đáp, bấm <b>Cập nhật file</b>.", "Khách mở file, ghi vào <b>ô vàng</b>.", "JCrawl đọc lại, bạn bấm <b>Nhận</b>.", "Câu đã nhận dời sang sheet Đã xong. Câu khách đang ghi dở giữ nguyên."), 1)) +
              '<span style="color: var(--ok)">Không còn phải nhớ đang ở vòng mấy.</span>')
    body = f'<div class="{{{{cls}}}}" style="min-height: 100vh; padding: 24px; gap: 20px">{now}{new}</div>'
    return page("Vòng là gì", body, "{ light: false }", "cls: 'app i-net' + (s.light ? ' light' : '')", 1120, 440, CSS4 + CSSK)


def mau(n, title, say):
    body = f'<div style="background: #fff; color: #1c1f23; font: 15px/22px \'Be Vietnam Pro\', system-ui, sans-serif; min-height: 100vh"><p style="margin: 0; padding: 14px 18px"><b style="font-weight: 600">{title}.</b> {say}</p><img src="{b64(f"anh/mau{n}.png")}" alt="{title}" style="display: block; width: 1540px; border-top: 1px solid #cfd4da"></div>'
    return page(title, body, "{}", "", 1540, 928)


FILES = {
    "GKVong.dc.html": (vong(), "Vòng là gì, và một file chung", 0, 0, 1120, 440, True),
    "GKLanDau.dc.html": (lan_dau(), "Lần đầu: online hay gửi file", 1200, 0, 1120, 430, True),
    "GKTrang.dc.html": (khach_hang(), "Trang Khách hàng mới", 0, 560, 1600, 820, True),
    "GKMauB.dc.html": (mau("B", "Mẫu B. Mỗi câu một trang", "Mở file là thấy danh sách, bấm Mở câu để tới trang của câu đó. Bạn đã chọn mẫu này."), "Mẫu B. Mỗi câu một trang (đã chọn)", 0, 1720, 1540, 928, False),
    "GKMauBcuon.dc.html": (mau("B_cuon", "Mẫu B, câu có 8 ảnh", "Đang xem ảnh thứ 5, câu hỏi và ô vàng vẫn đứng yên ở trên."), "Mẫu B, câu có 8 ảnh", 1620, 1720, 1540, 928, False),
    "GKMauBdienthoai.dc.html": (mau("B_dien_thoai", "Mẫu B, ảnh điện thoại", "Hai ảnh dọc đứng cạnh nhau, dễ so trước và sau."), "Mẫu B, ảnh điện thoại", 3240, 1720, 1540, 928, False),
    "GKMauA.dc.html": (mau("A", "Mẫu A. Một trang", "Mọi câu nối nhau từ trên xuống, trên cùng có cách trả lời và một ví dụ."), "Mẫu A. Một trang", 0, 2740, 1540, 928, False),
    "GKMauA8anh.dc.html": (mau("A_8_anh", "Mẫu A, câu có 8 ảnh", "Ô vàng nằm cạnh câu hỏi, ảnh rộng hết trang ở dưới. Ở mỗi ảnh có nút về lại ô vàng."), "Mẫu A, câu có 8 ảnh", 1620, 2740, 1540, 928, False),
    "GKMauAdatraloi.dc.html": (mau("A_da_tra_loi", "Mẫu A, khách đã ghi", "Ghi xong thì ô vàng tự chuyển xanh, số câu ở trên tự tăng."), "Mẫu A, khách đã ghi", 3240, 2740, 1540, 928, False),
    "GKMauC.dc.html": (mau("C", "Mẫu C. Bảng", "Mỗi câu một dòng, lọc được. Ảnh trong dòng chỉ để nhận ra câu."), "Mẫu C. Bảng", 0, 3760, 1540, 928, False),
    "GKMauCanhlon.dc.html": (mau("C_anh_lon", "Mẫu C, sheet Ảnh", "Bấm Xem 8 ảnh cỡ lớn thì tới đây, có nút về lại ô vàng."), "Mẫu C, sheet Ảnh", 1620, 3760, 1540, 928, False),
}
if __name__ == "__main__":
    idx = {"boards": {}}
    for f, (src, title, x, y, w, h, act) in FILES.items():
        open(os.path.join(OUT, f), "w", encoding="utf-8").write(src)
        idx["boards"][f] = {"x": x, "y": y, "w": w, "h": h, "title": title, "page": "khach", "expand": "fill", **({"is_interactive": True} if act else {})}
    json.dump(idx, open(os.path.join(OUT, "canvas.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print("ghi", len(FILES), "ban ve")
