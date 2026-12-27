# -*- coding: utf-8 -*-
"""Ba cách trình bày file hỏi đáp gửi khách. Dữ liệu giả, chỉ là bản vẽ cho plan, không phải code của JCrawl.
Chạy: python3 mau.py [thư mục ra]. Không ô nào bị gộp: ô gộp hay từ chối dán chữ, và Excel không tự giãn dòng được."""
import datetime
from copy import copy
import os
import sys

from openpyxl import Workbook
from openpyxl.cell.rich_text import CellRichText, TextBlock
from openpyxl.cell.text import InlineFont
from openpyxl.drawing.image import Image
from openpyxl.drawing.line import LineProperties
from openpyxl.drawing.spreadsheet_drawing import AnchorMarker, OneCellAnchor, SpreadsheetDrawing
from openpyxl.drawing.xdr import XDRPositiveSize2D
from openpyxl.formatting.rule import FormulaRule
from openpyxl.styles import Alignment, Border, Font, PatternFill, Protection, Side
from openpyxl.worksheet.datavalidation import DataValidation
from openpyxl.worksheet.dimensions import ColumnDimension
from openpyxl.worksheet.hyperlink import Hyperlink
from openpyxl.worksheet.pagebreak import Break
from PIL import Image as Pil, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = sys.argv[1] if len(sys.argv) > 1 else HERE
PIC = os.path.join(HERE, 'anh_mau')

# Nền xám nhạt, thẻ trắng, một màu đậm cho khung. Vàng CHỈ dùng cho ô trả lời, xanh lá CHỈ dùng cho câu đã trả lời.
PAGE, CARD, LINE, SOFT = 'EEF1F5', 'FFFFFF', 'CBD5E1', 'F8FAFC'
INK, TEXT, MUTE, LINK = '1E293B', '0F172A', '475569', '1D4ED8'
ASK, ASK2, ASKT = 'FEF3C7', 'FCD34D', '713F12'
BTN = 'DBEAFE'
OK, OK2, OKT, OKD = 'DCFCE7', '86EFAC', '14532D', '15803D'
PROJECT = 'Cửa hàng ABC'
MARK = '#tra-loi'      # cột A ẩn: dòng mang dấu này thì cột G là câu trả lời, cột H là người trả lời, ở cả ba mẫu

Q = [
    dict(id='qa-0000000001', no=1, fn='Đơn hàng', new=True, q='Tài khoản Nhân viên xóa được đơn hàng của người khác. Có đúng thiết kế không?',
         pics=[('Đăng nhập nhanvien01, bấm Xóa ở đơn DH-1004', 'don.png'), ('Đơn bị xóa, không báo lỗi quyền', 'hop.png')]),
    dict(id='qa-0000000002', no=2, fn='Báo cáo', new=True, q='Nhân viên có được xem báo cáo doanh thu của mọi chi nhánh không?',
         pics=[('Nhân viên thấy doanh thu của cả 9 chi nhánh', 'bc_cat.png', 'bc_1920.png')]),
    dict(id='qa-0000000007', no=7, fn='Giỏ hàng', new=True, q='Giỏ hàng có cần giữ lại khi khách đăng xuất không? Hiện tại đăng xuất rồi đăng nhập lại thì giỏ trống.',
         pics=[('Thêm hàng vào giỏ', 'gio1.png'), ('Giỏ có 3 món', 'gio2.png'), ('Bấm Đăng xuất', 'gio3.png'), ('Đăng nhập lại', 'gio4.png'), ('Giỏ trống', 'gio5.png'),
               ('Trên điện thoại, trước khi đăng xuất', 'gio6.png'), ('Trên điện thoại, sau khi đăng nhập lại', 'gio7.png'), ('Đơn hàng cũ thì vẫn còn đủ', 'gio8.png')]),
    dict(id='qa-0000000003', no=3, fn='Khách hàng', new=False, q='Số điện thoại khách hàng có cần che bớt khi nhân viên xem không?',
         pics=[('Trên điện thoại, số hiện đầy đủ', 'kh_dienthoai.png')]),
    dict(id='qa-0000000004', no=4, fn='Đơn hàng', new=False, q='Đơn hàng đã giao thì nhân viên có được sửa ghi chú không?', pics=[],
         talk=[('Chị Hoa, 26/12', 'Ý bạn là ghi chú nội bộ hay ghi chú khách thấy?'), ('Chúng tôi, 27/12', 'Ghi chú nội bộ, chỉ nhân viên thấy.')]),
    dict(id='qa-0000000008', no=8, fn='Tìm kiếm', new=False, q='Từ khóa tìm kiếm có được lưu theo từng khách không?', pics=[], a='Không lưu. Chỉ đếm số lần tìm của cả hệ thống.', by='Chị Hoa'),
]
DONE = [(5, 'Trang chủ', 'Khách chưa đăng nhập có được xem giá không?', 'Được xem.', 'Anh Minh', datetime.date(2026, 12, 20)),
        (6, 'Cấu hình', 'Có cần ghi lại ai đổi cấu hình không?', 'Cần, giữ 90 ngày.', 'Anh Minh', datetime.date(2026, 12, 21))]

# Cột của mẫu A, B: mã ẩn | lề | số câu | câu hỏi | khe | khung | TRẢ LỜI | người | khung | lề.
# Cộng lại 1.238 điểm: vừa màn 1366, và màn 1920 đặt cỡ chữ 150% (còn 1.280).
COLS = dict(B=20, C=52, D=600, E=14, F=6, G=400, H=120, I=6, J=20)
CARDW = 52 + 600 + 14 + 6 + 400 + 120 + 6
PICW, PICH, PAD = CARDW - 24, 800, 12


# ------------------------------------------------------------------ đồ dùng chung
def fill(c):
    return PatternFill('solid', fgColor=c)


def F(size=11, bold=False, color=TEXT, **k):
    return Font(name='Arial', size=size, bold=bold, color=color, **k)


def rich(*parts):
    """(chữ, cỡ, đậm, màu) ghép trong một ô."""
    return CellRichText(*[TextBlock(InlineFont(rFont='Arial', sz=s, b=b, color=c), t) for t, s, b, c in parts])


def al(h='left', v='center', wrap=False, i=0):
    return Alignment(horizontal=h, vertical=v, wrap_text=wrap, indent=i)


def put(ws, ref, v=None, f=None, bg=None, a=None, lock=True):
    c = ws[ref]
    if v is not None:
        c.value = v
    if f:
        c.font = f
    if bg:
        c.fill = fill(bg)
    if a:
        c.alignment = a
    c.protection = Protection(locked=lock)
    return c


def go(ws, ref, sheet, cell, text=None, tip=None, f=None, bg=None, a=None):
    c = put(ws, ref, text, f or F(10, False, LINK, underline='single'), bg, a or al())
    keep = copy(c.font)
    c.hyperlink = Hyperlink(ref=ref, location=f"'{sheet}'!{cell}", tooltip=tip)
    c.font = keep
    return c


def button(ws, ref, sheet, cell, text, tip=None):
    return go(ws, ref, sheet, cell, text, tip, F(10, True, LINK), BTN, al('center'))


def px(ws, r, h):
    ws.row_dimensions[r].height = h * .75


FONT = {b: ImageFont.truetype(f"/usr/share/fonts/truetype/liberation/LiberationSans-{'Bold' if b else 'Regular'}.ttf", 100) for b in (0, 1)}


def tall(text, size, width, bold=0):
    """Chữ này cao bao nhiêu điểm khi xuống dòng trong ô rộng chừng đó."""
    k, n = size * 4 / 3 / 100, 0
    for line in str(text).split('\n'):
        w, n = 0, n + 1
        for word in line.split(' '):
            x = FONT[bold].getlength(word + ' ') * k
            if w and w + x > width:
                n, w = n + 1, 0
            w += x
    return round(n * size * 4 / 3 * 1.22)


def sheet(wb, name, cols, tab=None):
    ws = wb.create_sheet(name)
    ws.sheet_view.showGridLines = False
    ws.sheet_view.showRowColHeaders = False
    ws.sheet_view.zoomScale = 100
    ws.column_dimensions['A'].hidden = True
    last = 'A'
    for c, w in cols.items():
        d = ws.column_dimensions[c]
        d.width, d.fill, last = w / 7, fill(PAGE), c
    n = ord(last) - 64
    rest = ColumnDimension(ws, index=chr(ord(last) + 1), min=n + 1, max=16384, width=10, customWidth=True)
    rest.fill = fill(PAGE)
    ws.column_dimensions[chr(ord(last) + 1)] = rest
    if tab:
        ws.sheet_properties.tabColor = tab
    p = ws.protection
    p.sheet, p.objects, p.formatColumns, p.formatRows, p.autoFilter, p.sort = True, False, False, False, False, False
    ws.page_setup.orientation, ws.page_setup.paperSize = 'landscape', 9
    ws.page_setup.fitToWidth, ws.page_setup.fitToHeight = 1, 0
    ws.sheet_properties.pageSetUpPr.fitToPage = True
    ws.page_margins.left = ws.page_margins.right = .4
    ws.page_margins.top = ws.page_margins.bottom = .5
    ws.oddFooter.center.text = 'Trang &P / &N'
    return ws


def band(ws, r, height=44):
    """Một dòng đậm chạy hết bề ngang, đứng yên khi cuộn."""
    px(ws, r, height)
    ws.row_dimensions[r].fill = fill(INK)
    for c in list(ws.column_dimensions)[:-1]:
        put(ws, f'{c}{r}', bg=INK)


def paint(ws, r1, r2, c1, c2, bg=CARD, line=LINE, top=True, bottom=True):
    """Một thẻ: nền và viền ngoài, các ô bên trong không có viền."""
    s = Side(style='thin', color=line)
    for r in range(r1, r2 + 1):
        for k in range(ord(c1), ord(c2) + 1):
            c = ws[f'{chr(k)}{r}']
            c.fill = fill(bg)
            c.border = Border(left=s if k == ord(c1) else None, right=s if k == ord(c2) else None, top=s if top and r == r1 else None, bottom=s if bottom and r == r2 else None)


def turns(ws, rng, ans, bg, color=None):
    """Ghi vào ô vàng xong thì những ô này đổi màu."""
    ws.conditional_formatting.add(rng, FormulaRule(formula=[f'LEN(TRIM({ans}))>0'], fill=PatternFill('solid', bgColor=bg, fgColor=bg), font=Font(color=color) if color else None))


def picture(ws, q, k, name, cap, col, r, w, h, dx=PAD, dy=0):
    im = Image(os.path.join(PIC, name))
    im.anchor = OneCellAnchor(_from=AnchorMarker(col=ord(col) - 65, colOff=dx * 9525, row=r - 1, rowOff=dy * 9525), ext=XDRPositiveSize2D(w * 9525, h * 9525))
    im.alt = (f"{q['id']}:{k}", f"Câu {q['no']}, ảnh {k}: {cap}")
    ws.add_image(im)


def _frame(self, idx, real=SpreadsheetDrawing._picture_frame):
    """Tên và lời tả của ảnh (JCrawl nhận ra ảnh của mình, người dùng trình đọc màn hình nghe được), và viền mảnh."""
    p = real(self, idx)
    im = self.images[idx - 1]
    if hasattr(im, 'alt'):
        p.nvPicPr.cNvPr.name, p.nvPicPr.cNvPr.descr = im.alt
    p.spPr.ln = LineProperties(w=9525, solidFill=LINE)
    return p


SpreadsheetDrawing._picture_frame = _frame


def size(name, maxw=PICW, maxh=PICH):
    with Pil.open(os.path.join(PIC, name)) as im:
        w, h = im.size
    s = min(1, maxw / w, maxh / h)
    return round(w * s), round(h * s)


def ask_cell(ws, ref, no, what='Ghi câu trả lời vào ô này. Muốn xuống dòng thì bấm Alt+Enter.'):
    d = DataValidation(allow_blank=True, showInputMessage=True, promptTitle=f'Trả lời câu {no}', prompt=what)
    d.add(ref)
    ws.add_data_validation(d)


# ------------------------------------------------------------------ phần dùng chung của mẫu A và B
def top_of_card(ws, r, q, low=112):
    """Dòng tiêu đề và dòng câu hỏi | ô vàng. Trả về dòng của ô trả lời."""
    a = f'$G${r + 1}'
    px(ws, r, 30)
    put(ws, f'C{r}', q['no'], F(13, True, 'FFFFFF'), INK, al('center'))
    put(ws, f'D{r}', rich(*[(q['fn'], 10.5, True, MUTE)] + ([('     CÂU MỚI', 9, True, 'B45309')] if q.get('new') else [])), None, None, al(i=1))
    put(ws, f'G{r}', f'=IF(LEN(TRIM({a}))=0,"Trả lời câu {q["no"]} vào ô vàng bên dưới","Câu {q["no"]} đã trả lời")', F(10.5, True, ASKT), None, al(i=1))
    put(ws, f'H{r}', 'Người trả lời', F(10, True, ASKT), None, al(i=1))
    px(ws, r + 1, max(low, tall(q['q'], 13, COLS['D'] - 34, 1) + 24, tall(q.get('a') or '', 11, COLS['G'] - 24) + 24))
    put(ws, f'D{r + 1}', q['q'], F(13, True), None, al(v='top', wrap=True, i=1))
    for c in 'FGHI':
        ws[f'{c}{r}'].fill = ws[f'{c}{r + 1}'].fill = ws[f'{c}{r + 2}'].fill = fill(ASK2)
    s = Side(style='thin', color='F59E0B')
    put(ws, f'G{r + 1}', q.get('a'), F(11), ASK, al(v='top', wrap=True, i=1), lock=False).border = Border(right=s)
    put(ws, f'H{r + 1}', q.get('by'), F(11), ASK, al(v='top', wrap=True, i=1), lock=False)
    px(ws, r + 2, 6)
    ask_cell(ws, f'G{r + 1}', q['no'])
    turns(ws, f'G{r + 1}:H{r + 1}', a, OK)
    turns(ws, f'F{r}:I{r + 2}', a, OK2, OKT)
    turns(ws, f'C{r}', a, OKD)
    return r + 1


def talk(ws, r, q):
    for who, what in q.get('talk', []):
        px(ws, r, tall(what, 10.5, COLS['D'] - 40 - FONT[1].getlength(who) * .14) + 10)
        put(ws, f'D{r}', rich((who + '   ', 10, True, MUTE), (what, 10.5, False, TEXT)), None, None, al(wrap=True, i=1))
        r += 1
    return r


def pictures(ws, r, q, back):
    """Ảnh rộng hết thẻ, giữ nguyên bản gốc. Hai ảnh điện thoại liền nhau thì đứng cạnh nhau. Trả về dòng kế tiếp."""
    ps, k, n = q['pics'], 0, len(q['pics'])
    small = lambda x: size(x[1])[0] <= 520
    while k < n:
        row = [(k, 'C')] + ([(k + 1, 'G')] if k + 1 < n and small(ps[k]) and small(ps[k + 1]) else [])
        px(ws, r, 8)
        r += 1
        px(ws, r, 26)
        high = 0
        for i, col in row:
            cap, name = ps[i][:2]
            put(ws, f'{col}{r}', rich((f'Ảnh {i + 1}/{n}   ', 10, True, TEXT), (cap, 10.5, False, MUTE)), None, None, al(i=1))
            w, h = size(name)
            picture(ws, q, i + 1, name, cap, col, r + 1, w, h)
            high = max(high, h)
        if len(ps[k]) > 2:
            button(ws, f'H{r}', 'Ảnh gốc', 'C3', 'Xem ảnh gốc', 'Ảnh chưa cắt, đúng cỡ thật')
        elif back and k:
            back(f'H{r}')
        r += 1
        left = high + 10
        while left > 0:                       # nhiều dòng thấp: Excel không cho một dòng cao quá 409 điểm, và cuộn êm hơn
            px(ws, r, min(48, left) if left - 48 > 8 or left <= 48 else left)
            left = left - 48 if left - 48 > 8 else 0
            r += 1
        k += len(row)
    return r


def guide(ws, r, on_line):
    """Cách trả lời, và một câu mẫu đã trả lời để thấy phải ghi như thế nào."""
    paint(ws, r, r + 2, 'C', 'I')
    px(ws, r, 30)
    put(ws, f'C{r}', 'Cách trả lời', F(11, True), None, al(i=1))
    put(ws, f'G{r}', 'Ví dụ một câu đã trả lời', F(10.5, True, OKT), None, al(i=1))
    put(ws, f'H{r}', 'Người trả lời', F(10, True, OKT), None, al(i=1))
    px(ws, r + 1, 66)
    put(ws, f'D{r + 1}', on_line, F(10.5, False, MUTE), None, al(v='top', wrap=True, i=1))
    put(ws, f'C{r + 1}', '1\n2\n3', F(10.5, True, MUTE), None, al('center', 'top', True))
    put(ws, f'G{r + 1}', 'Đúng thiết kế. Nhân viên được xóa đơn trong ngày, qua ngày sau thì chỉ quản lý.', F(11), None, al(v='top', wrap=True, i=1))
    put(ws, f'H{r + 1}', 'Chị Hoa', F(11), None, al(v='top', i=1))
    px(ws, r + 2, 6)
    for x in (r, r + 1, r + 2):
        for c in 'FGHI':
            ws[f'{c}{x}'].fill = fill(OK2)
    ws[f'G{r + 1}'].fill = ws[f'H{r + 1}'].fill = fill(OK)
    return r + 3


HOW = 'Đọc câu hỏi và xem ảnh.\nGhi câu trả lời vào ô vàng. Muốn xuống dòng thì bấm Alt+Enter.\nLưu file. Nếu nhận file qua mail thì gửi lại chính file này.'


def count(cells, n):
    """Đếm trên một vùng, không cộng từng ô: 300 câu mà cộng từng ô thì công thức dài hơn 8.192 chữ, Excel không nhận."""
    return f'="Đã trả lời "&SUMPRODUCT(--({cells}="Đã trả lời"))&" trong {n} câu"'


# ------------------------------------------------------------------ mẫu A: một trang
def one_page(wb):
    ws = sheet(wb, 'Hỏi đáp', COLS)
    listing = sheet(wb, 'Danh sách', LIST)
    band(ws, 1)
    put(ws, 'C1', f'{PROJECT}, câu hỏi cần trả lời', F(14, True, 'FFFFFF'), INK, al(i=1))
    px(ws, 2, 14)
    r = guide(ws, 3, HOW)
    spots = []
    for q in Q:
        px(ws, r, 18)
        r += 1
        top = r
        a = top_of_card(ws, r, q)
        end = talk(ws, r + 3, q)
        back = lambda ref, q=q, top=top, a=a: (go(ws, ref, 'Hỏi đáp', f'G{a}', f"Trả lời câu {q['no']}", 'Về ô vàng của câu này', F(10, True, ASKT), ASK2, al('center')), turns(ws, ref, f'$G${a}', OK2, OKT))
        end = pictures(ws, end, q, back)
        px(ws, end, 10)
        keep = {(c.row, c.column_letter): copy(c.fill) for row in ws[f'C{top}:I{end}'] for c in row if c.fill.fgColor.rgb[2:] not in ('000000', PAGE)}
        paint(ws, top, end, 'C', 'I')
        for (x, c), f in keep.items():
            ws[f'{c}{x}'].fill = f
        ws[f'G{a}'].border = Border(right=Side(style='thin', color='F59E0B'))
        for k in range(top, end + 1):
            ws[f'A{k}'] = q['id'] + (MARK if k == a else '')
        spots.append((q, 'Hỏi đáp', f'$G${a}', f'C{top}'))
        ws.row_breaks.append(Break(id=end))
        r = end + 1
    put(ws, 'G1', count(f"'Danh sách'!$G$4:$G${3 + len(spots)}", len(spots)), F(11, True, 'FFFFFF'), INK, al(i=1))
    button(ws, 'H1', 'Danh sách', 'C1', 'Xem danh sách', 'Mọi câu hỏi trong một bảng')
    ws.freeze_panes = 'A2'
    ws.print_title_rows = '1:1'
    fill_list(listing, spots, 'Hỏi đáp')
    return 'Hỏi đáp'


# ------------------------------------------------------------------ mẫu B: mỗi câu một trang
def pages(wb):
    listing = sheet(wb, 'Danh sách', LIST)
    spots = []
    for n, q in enumerate(Q):
        name = f"Câu {q['no']}"
        ws = sheet(wb, name, COLS)
        band(ws, 1, 38)
        put(ws, 'C1', f'{PROJECT}, câu hỏi cần trả lời', F(12, True, 'FFFFFF'), INK, al(i=1))
        button(ws, 'H1', 'Danh sách', 'C1', 'Về danh sách')
        if n + 1 < len(Q):
            button(ws, 'G1', f"Câu {Q[n + 1]['no']}", 'G3', f"Sang câu kế tiếp: câu {Q[n + 1]['no']}")
        a = top_of_card(ws, 2, q, 104)
        s = Side(style='thin', color=LINE)
        for r in (2, 3, 4):
            for c in 'CDE':
                if ws[f'{c}{r}'].fill.fgColor.rgb[2:] != INK:
                    ws[f'{c}{r}'].fill = fill(CARD)
        for c in 'BCDEFGHIJ':
            ws[f'{c}4'].border = Border(bottom=s)
        ws['B4'].fill = ws['J4'].fill = fill(PAGE)      # ô đã có định dạng thì không lấy nền của cột nữa
        ws.freeze_panes = 'A5'
        for c in 'GH':
            ws[f'{c}1'].border = Border(left=Side(style='medium', color=INK), top=Side(style='medium', color=INK), bottom=Side(style='medium', color=INK))
        end = pictures(ws, talk(ws, 5, q), q, None)
        px(ws, end, 12)
        for x in range(5, end + 1):
            for c in 'BCDEFGHIJ':
                if ws[f'{c}{x}'].fill.fgColor.rgb[2:] in ('000000', PAGE):
                    ws[f'{c}{x}'].fill = fill(PAGE)
        if not q['pics']:
            px(ws, end + 1, 26)
            put(ws, f'C{end + 1}', 'Câu này không có ảnh.', F(10.5, False, MUTE), PAGE, al(i=1))
        for k in range(2, end + 1):
            ws[f'A{k}'] = q['id'] + (MARK if k == a else '')
        ws.sheet_view.selection[0].activeCell = ws.sheet_view.selection[0].sqref = f'G{a}'
        spots.append((q, name, f'$G${a}', 'C1'))
    fill_list(listing, spots, None, guided=True)
    return 'Danh sách'


# ------------------------------------------------------------------ danh sách câu hỏi (mẫu A, B)
LIST = dict(B=20, C=52, D=112, E=430, F=348, G=112, H=116, I=20)


def fill_list(ws, spots, back, guided=False):
    band(ws, 1)
    put(ws, 'C1', f'{PROJECT}, câu hỏi cần trả lời', F(14, True, 'FFFFFF'), INK, al(i=1))
    put(ws, 'F1', count(f'$G${8 if guided else 4}:$G${(7 if guided else 3) + len(spots)}', len(spots)), F(11, True, 'FFFFFF'), INK, al(i=1))
    if back:
        button(ws, 'H1', back, 'C1', 'Về trang hỏi đáp')
    ws.freeze_panes = 'A2'
    px(ws, 2, 14)
    r = 3
    if guided:                                # không gộp ô: mỗi ý một dòng, chữ dài tràn sang ô trống bên phải
        for i, (t, e) in enumerate((('Bấm "Mở câu" ở bảng bên dưới để tới trang của câu đó.', 'Ví dụ một câu đã trả lời'),
                                    ('Xem ảnh, ghi vào ô vàng ở trên cùng. Muốn xuống dòng thì bấm Alt+Enter.', 'Đúng thiết kế. Nhân viên được xóa đơn trong ngày,'),
                                    ('Lưu file. Nếu nhận file qua mail thì gửi lại chính file này.', 'qua ngày sau thì chỉ quản lý.'))):
            px(ws, 3 + i, 27)
            put(ws, f'C{3 + i}', i + 1, F(10.5, True, MUTE), None, al('center'))
            put(ws, f'D{3 + i}', t, F(10.5, False, TEXT), None, al(i=1))
            put(ws, f'F{3 + i}', e, F(10.5, not i, OKT if not i else TEXT), None, al(i=1))
        paint(ws, 3, 5, 'C', 'H')
        for i in (3, 4, 5):
            for c in 'FGH':
                ws[f'{c}{i}'].fill = fill(OK2 if i == 3 else OK)
        px(ws, 6, 14)
        r = 7
    px(ws, r, 32)
    for c, t in dict(C='Câu', D='Chức năng', E='Câu hỏi', F='Câu trả lời đã ghi', G='Tình trạng').items():
        put(ws, f'{c}{r}', t, F(10, True, MUTE), None, al('center' if c in 'CG' else 'left', i=0 if c in 'CG' else 1))
    head = r
    for q, name, a, at in spots:
        r += 1
        ref = f"'{name}'!{a}"
        px(ws, r, max(42, tall(q['q'], 11, LIST['E'] - 30) + 18, tall(q.get('a') or '', 11, LIST['F'] - 30) + 18))
        put(ws, f'C{r}', q['no'], F(11, True), None, al('center'))
        put(ws, f'D{r}', q['fn'], F(10.5, False, MUTE), None, al(i=1))
        put(ws, f'E{r}', q['q'], F(11), None, al(wrap=True, i=1))
        put(ws, f'F{r}', f'=IF(LEN(TRIM({ref}))=0,"",{ref})', F(11), None, al(wrap=True, i=1))
        put(ws, f'G{r}', f'=IF(LEN(TRIM({ref}))=0,"Chờ trả lời","Đã trả lời")', F(10.5, True, ASKT), None, al('center'))
        ws[f'A{r}'] = q['id']
    paint(ws, head, r, 'C', 'H')
    s, o = Side(style='thin', color=LINE), Side(style='thin', color='E2E8F0')
    for x in range(head, r + 1):
        for c in 'CDEFGH':
            ws[f'{c}{x}'].border = Border(left=s if c == 'C' else None, right=s if c == 'H' else None, top=s if x == head else None, bottom=s if x in (head, r) else o)
            if x == head:
                ws[f'{c}{x}'].fill = fill('E2E8F0')
    for x, (q, name, a, at) in zip(range(head + 1, r + 1), spots):
        button(ws, f'H{x}', name, at, f"Mở câu {q['no']}")
        ws[f'G{x}'].fill = fill(ASK)
        ws.conditional_formatting.add(f'G{x}', FormulaRule(formula=[f'$G{x}="Đã trả lời"'], fill=PatternFill('solid', bgColor=OK, fgColor=OK), font=Font(color=OKT)))
    ws.print_title_rows = f'{head}:{head}'


# ------------------------------------------------------------------ mẫu C: bảng
TABLE = dict(B=20, C=56, D=104, E=240, F=424, G=262, H=130)


def table(wb):
    ws = sheet(wb, 'Hỏi đáp', TABLE)
    big = sheet(wb, 'Ảnh', COLS)
    band(ws, 1)
    put(ws, 'C1', f'{PROJECT}, câu hỏi cần trả lời', F(14, True, 'FFFFFF'), INK, al(i=1))
    px(ws, 2, 34)
    for c, t in dict(C='Câu', D='Chức năng', E='Câu hỏi', F='Ảnh', G='Trả lời vào cột vàng này', H='Người trả lời').items():
        x = c in 'GH'
        put(ws, f'{c}2', t, F(10.5, True, ASKT if x else MUTE), ASK2 if x else 'E2E8F0', al(i=1))
    ws.freeze_panes = 'A3'
    band(big, 1, 38)
    put(big, 'C1', f'{PROJECT}, ảnh cỡ lớn', F(12, True, 'FFFFFF'), INK, al(i=1))
    button(big, 'H1', 'Hỏi đáp', 'C1', 'Về bảng câu hỏi')
    big.freeze_panes = 'A2'
    line = Side(style='thin', color=LINE)
    r, b, answers = 3, 2, []
    rows = [dict(no='Ví dụ', fn='Đơn hàng', q='Nhân viên có được xóa đơn hàng không?', pics=[], a='Được xóa trong ngày, qua ngày sau thì chỉ quản lý.', by='Chị Hoa', sample=True)] + Q
    for q in rows:
        h = max(60, tall(q['q'], 11.5, TABLE['E'] - 26, 1) + 22, tall(q.get('a') or '', 11, TABLE['G'] - 26) + 22)
        for c in 'CDEFGH':
            ws[f'{c}{r}'].fill = fill(CARD)
            ws[f'{c}{r}'].border = Border(left=line, right=line, top=line, bottom=line)
        put(ws, f'C{r}', q['no'], F(10 if q.get('sample') else 12, True, OKT if q.get('sample') else TEXT), None, al('center', 'top'))
        put(ws, f'D{r}', rich(*[(q['fn'], 10.5, False, MUTE)] + ([('\nCÂU MỚI', 9, True, 'B45309')] if q.get('new') else [])), None, None, al(v='top', wrap=True, i=1))
        ask = f'{q["q"]}' + ''.join(f'\n\n{w}: {t}' for w, t in q.get('talk', []))
        put(ws, f'E{r}', rich(*[(q['q'], 11.5, True, TEXT)] + [(f'\n\n{w}: {t}', 10, False, MUTE) for w, t in q.get('talk', [])]), None, None, al(v='top', wrap=True, i=1))
        h = max(h, tall(ask, 11.5, TABLE['E'] - 26, 1) + 22)
        put(ws, f'G{r}', q.get('a'), F(11), OK if q.get('sample') else ASK, al(v='top', wrap=True, i=1), lock=bool(q.get('sample')))
        put(ws, f'H{r}', q.get('by'), F(11), OK if q.get('sample') else ASK, al(v='top', wrap=True, i=1), lock=bool(q.get('sample')))
        if not q.get('sample'):
            ask_cell(ws, f'G{r}', q['no'])
            turns(ws, f'G{r}:H{r}', f'$G${r}', OK)
            turns(ws, f'C{r}', f'$G${r}', OK, OKT)
            answers.append((None, f'$G${r}'))
            ws[f'A{r}'] = q['id'] + MARK
        if q['pics']:
            w, hh = size(q['pics'][0][1], 400, 340)
            picture(ws, q, 1, q['pics'][0][1], q['pics'][0][0], 'F', r, w, hh, 12, 30)
            h = max(h, hh + 42)
            px(big, b, 16)
            b += 1
            px(big, b, max(32, tall(q['q'], 12, COLS['D'] - 34, 1) + 14))
            put(big, f'C{b}', q['no'], F(13, True, 'FFFFFF'), INK, al('center'))
            put(big, f'D{b}', q['q'], F(12, True), None, al(wrap=True, i=1))
            # Màu tự đổi chỉ được dựa vào ô cùng sheet: Excel cũ không nhận công thức màu trỏ sang sheet khác
            put(big, f'G{b}', f"=IF(LEN(TRIM('Hỏi đáp'!$G${r}))>0,\"Đã trả lời\",\"Chờ trả lời\")", F(10.5, True, ASKT), None, al('right', i=1))
            seen = f'$G${b}="Đã trả lời"'
            big.conditional_formatting.add(f'G{b}', FormulaRule(formula=[seen], font=Font(color=OKT)))
            def back(ref, r=r, q=q, seen=seen):
                go(big, ref, 'Hỏi đáp', f'G{r}', f"Trả lời câu {q['no']}", 'Về ô vàng của câu này', F(10, True, ASKT), ASK2, al('center'))
                big.conditional_formatting.add(ref, FormulaRule(formula=[seen], fill=PatternFill('solid', bgColor=OK2, fgColor=OK2), font=Font(color=OKT)))
            back(f'H{b}')
            n = len(q['pics'])
            go(ws, f'F{r}', 'Ảnh', f'C{b}', 'Bấm để xem ảnh cỡ lớn' if n == 1 else f'Bấm để xem {n} ảnh cỡ lớn', None, F(10.5, True, LINK, underline='single'), None, al(v='top', i=1))
            e = pictures(big, b + 1, q, back)
            keep = {c.coordinate: copy(c.fill) for row in big[f'C{b}:I{e}'] for c in row if c.fill.fgColor.rgb[2:] not in ('000000', PAGE)}
            paint(big, b, e, 'C', 'I')
            for k, f in keep.items():
                big[k].fill = f
            for k in range(b, e + 1):
                big[f'A{k}'] = q['id']
            b = e + 1
        else:
            put(ws, f'F{r}', 'Không có ảnh', F(10.5, False, MUTE), None, al(v='top', i=1))
        px(ws, r, min(h, 545))
        r += 1
    put(ws, 'G1', f'="Đã trả lời "&SUMPRODUCT(--(LEN(TRIM($G$4:$G${r - 1}))>0))&" trong {len(answers)} câu"', F(11, True, 'FFFFFF'), INK, al(i=1))
    ws.auto_filter.ref = f'C2:H{r - 1}'
    ws.print_title_rows = '1:2'
    return 'Hỏi đáp'


# ------------------------------------------------------------------ sheet phụ
def done(wb):
    cols = dict(B=20, C=52, D=120, E=420, F=380, G=126, H=100, I=20)
    ws = sheet(wb, 'Đã xong', cols, '94A3B8')
    band(ws, 1)
    put(ws, 'C1', 'Các câu đã xong, để xem lại', F(14, True, 'FFFFFF'), INK, al(i=1))
    px(ws, 2, 32)
    ws.freeze_panes = 'A3'
    s = Side(style='thin', color=LINE)
    for r, x in enumerate([('Câu', 'Chức năng', 'Câu hỏi', 'Quý khách đã trả lời', 'Người trả lời', 'Ngày')] + DONE, 2):
        if r > 2:
            px(ws, r, 40)
        for c, v in zip('CDEFGH', x):
            put(ws, f'{c}{r}', v, F(10, True, MUTE) if r == 2 else F(10.5, c == 'C'), 'E2E8F0' if r == 2 else CARD, al('center' if c == 'C' else 'left', wrap=r > 2, i=0 if c == 'C' else 1)).border = Border(left=s, right=s, top=s, bottom=s)
        if r > 2:
            ws[f'H{r}'].number_format = 'dd/mm/yyyy'


def raw(wb):
    ws = sheet(wb, 'Ảnh gốc', COLS, '94A3B8')
    band(ws, 1, 38)
    put(ws, 'C1', 'Ảnh gốc của những ảnh đã cắt, đúng cỡ thật', F(12, True, 'FFFFFF'), INK, al(i=1))
    ws.freeze_panes = 'A2'
    r = 3
    for q in Q:
        for k, p in enumerate(q['pics'], 1):
            if len(p) > 2:
                px(ws, r, 28)
                put(ws, f'C{r}', f"Câu {q['no']}, ảnh {k}: {p[0]}", F(10.5, True), PAGE, al())
                w, h = size(p[2], 9999, 9999)
                picture(ws, q, k, p[2], p[0], 'C', r + 1, w, h, 0)
                r += 2 + h // 20


def crop():
    """Như nút "Cắt lấy phần chính" của JCrawl sẽ làm: bỏ menu và khoảng trống, giữ nguyên từng điểm ảnh còn lại."""
    Pil.open(os.path.join(PIC, 'bc_1920.png')).crop((200, 48, 1205, 440)).save(os.path.join(PIC, 'bc_cat.png'), optimize=True)


def make(name, how):
    wb = Workbook()
    wb.remove(wb.active)
    first = how(wb)
    done(wb)
    raw(wb)
    wb.active = wb.sheetnames.index(first)
    for ws in wb:
        ws.sheet_view.tabSelected = ws.title == first
    wb.properties.title, wb.properties.creator = f'{PROJECT}, hỏi đáp', PROJECT
    f = os.path.join(OUT, name)
    wb.save(f)
    print(name, os.path.getsize(f) // 1024, 'KB', wb.sheetnames, 'ô gộp:', sum(len(ws.merged_cells.ranges) for ws in wb))


if __name__ == '__main__':
    crop()
    make('mau_A_mot_trang.xlsx', one_page)
    make('mau_B_moi_cau_mot_trang.xlsx', pages)
    make('mau_C_bang.xlsx', table)
