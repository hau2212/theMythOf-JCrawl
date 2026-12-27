# -*- coding: utf-8 -*-
"""File mẫu gửi khách, mỗi cách sắp xếp một file. Dữ liệu giả. Chạy: python3 mau.py <thư mục ra>
Chỉ là bản vẽ cho plan, không phải code của JCrawl."""
import os
import sys

from openpyxl import Workbook
from openpyxl.drawing.image import Image
from openpyxl.drawing.spreadsheet_drawing import AnchorMarker, OneCellAnchor
from openpyxl.drawing.xdr import XDRPositiveSize2D
from openpyxl.formatting.rule import FormulaRule
from openpyxl.styles import Alignment, Border, Font, PatternFill, Protection, Side
from openpyxl.worksheet.datavalidation import DataValidation

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = sys.argv[1] if len(sys.argv) > 1 else HERE
PIC = os.path.join(HERE, 'anh_mau')

NAVY, INK, GREY, LINE, SOFT = '1F3A5F', '1F2933', '5B6773', 'C9D1D9', 'EEF2F6'
YELLOW, AMBER, GREEN, DONEBG = 'FFF6C2', 'B45309', 'DDF3E4', '15803D'

QS = [
    dict(id='qa-0000000001', no=1, fn='Đơn hàng', new=True,
         q='Tài khoản Nhân viên xóa được đơn hàng của người khác. Có đúng thiết kế không?',
         pics=[('Bước 1: đăng nhập nhanvien01, bấm Xóa ở đơn DH-1004', 'don.png'), ('Kết quả: đơn bị xóa, không báo lỗi quyền', 'hop.png')]),
    dict(id='qa-0000000002', no=2, fn='Báo cáo', new=True,
         q='Nhân viên có được xem báo cáo doanh thu của mọi chi nhánh không?',
         pics=[('Nhân viên thấy doanh thu của cả 9 chi nhánh', 'bc_cat.png', 'bc_1920.png')]),
    dict(id='qa-0000000007', no=7, fn='Giỏ hàng', new=True,
         q='Giỏ hàng có cần giữ lại khi khách đăng xuất không?',
         pics=[(f'Câu 7, ảnh {k} trong 8: {t}', f) for k, (t, f) in enumerate((
             ('thêm hàng vào giỏ', 'don.png'), ('giỏ có 3 món', 'hop.png'), ('trên điện thoại', 'kh_dienthoai.png'), ('bấm Đăng xuất', 'don.png'),
             ('đăng nhập lại', 'bc.png'), ('giỏ trống', 'hop.png'), ('trên điện thoại cũng trống', 'kh_dienthoai.png'), ('đơn cũ vẫn còn', 'don.png')), 1)]),
    dict(id='qa-0000000003', no=3, fn='Khách hàng', new=False,
         q='Số điện thoại khách hàng có cần che bớt khi nhân viên xem không?',
         pics=[('Màn hình điện thoại, số hiện đầy đủ', 'kh_dienthoai.png')]),
    dict(id='qa-0000000004', no=4, fn='Đơn hàng', new=False,
         q='Đơn hàng đã giao thì nhân viên có được sửa ghi chú không?', pics=[],
         a='Có, trong 24 giờ sau khi giao.', by='Chị Hoa'),
]
DONE = [(5, 'Trang chủ', 'Khách chưa đăng nhập có được xem giá không?', 'Được xem.', 'Anh Minh', '20/12/2026'),
        (6, 'Cấu hình', 'Có cần ghi lại ai đổi cấu hình không?', 'Cần, giữ 90 ngày.', 'Anh Minh', '21/12/2026')]


def crop():
    """Như nút "Cắt lấy phần chính" của JCrawl sẽ làm: bỏ menu và khoảng trống, giữ nguyên từng điểm ảnh còn lại."""
    from PIL import Image as P
    P.open(os.path.join(PIC, 'bc_1920.png')).crop((200, 48, 1205, 440)).save(os.path.join(PIC, 'bc_cat.png'), optimize=True)


def fill(c):
    return PatternFill('solid', fgColor=c)


def font(size=11, bold=False, color=INK, **k):
    return Font(name='Calibri', size=size, bold=bold, color=color, **k)


def wrap(v='top', h='left', i=0):
    return Alignment(wrap_text=True, vertical=v, horizontal=h, indent=i)


def edge(color, style='thin'):
    s = Side(style=style, color=color)
    return Border(left=s, right=s, top=s, bottom=s)


def px2w(px):
    return round((px - 5) / 7, 2)


def put(ws, ref, v, f=None, bg=None, al=None, b=None, lock=True):
    c = ws[ref]
    c.value = v
    if f:
        c.font = f
    if bg:
        c.fill = fill(bg)
    if al:
        c.alignment = al
    if b:
        c.border = b
    c.protection = Protection(locked=lock)
    return c


def box(ws, rng, v, f, bg, al, b, lock=True):
    """Một ô gộp: viền phải có ở mọi ô nằm dưới, không thì Excel vẽ thiếu cạnh."""
    ws.merge_cells(rng)
    first = True
    for row in ws[rng]:
        for c in row:
            c.fill = fill(bg)
            c.border = b
            c.protection = Protection(locked=lock)
            if first:
                c.value, c.font, c.alignment, first = v, f, al, False


def picture(ws, name, row, col, w, h, dx=0, dy=6):
    """Bytes gốc của ảnh được giữ nguyên, chỉ cỡ hiển thị là w x h."""
    im = Image(os.path.join(PIC, name))
    im.anchor = OneCellAnchor(_from=AnchorMarker(col=col - 1, colOff=dx * 9525, row=row - 1, rowOff=dy * 9525), ext=XDRPositiveSize2D(w * 9525, h * 9525))
    ws.add_image(im)


def size(name, maxw, maxh):
    im = Image(os.path.join(PIC, name))
    s = min(1.0, maxw / im.width, maxh / im.height)
    return round(im.width * s), round(im.height * s), s


def prompt(ws, ref):
    d = DataValidation(allow_blank=True, showInputMessage=True, promptTitle='Trả lời ở đây', prompt='Ghi câu trả lời vào ô này. Xuống dòng: Alt+Enter.')
    d.add(ref)
    ws.add_data_validation(d)


def filled(ws, rng, first):
    """Trống thì vàng, ghi rồi thì xanh lá: khách nhìn là biết còn câu nào."""
    ws.conditional_formatting.add(rng, FormulaRule(formula=[f'LEN(TRIM({first}))>0'], fill=PatternFill('solid', bgColor=GREEN, fgColor=GREEN)))


def said(ws, ref, no, row, col):
    a = f'${col}${row}'
    ws[ref] = f'=IF(LEN(TRIM({a}))=0,"TRẢ LỜI CÂU {no} VÀO Ô VÀNG","CÂU {no} ĐÃ TRẢ LỜI")'
    ws.conditional_formatting.add(ref, FormulaRule(formula=[f'LEN(TRIM({a}))>0'], fill=PatternFill('solid', bgColor=DONEBG, fgColor=DONEBG)))


def whole(ws, ref, name):
    c = put(ws, ref, 'Xem ảnh đầy đủ', font(11, False, '1D4ED8', underline='single'), None, Alignment(horizontal='left', vertical='bottom', indent=1))
    c.hyperlink = "#'Ảnh đầy đủ'!A1"
    c.font = font(11, False, '1D4ED8', underline='single')


def light(ws):
    ws.protection.sheet = True
    ws.protection.objects = False          # khách vẫn dán được ảnh
    ws.protection.formatColumns = False
    ws.protection.formatRows = False
    ws.sheet_view.showGridLines = False


def band(ws, rng_title, title, rng_note, note, left):
    """Dòng trên cùng, luôn đứng yên khi cuộn."""
    ws.row_dimensions[1].height = 30
    box(ws, rng_title, title, font(13, True, 'FFFFFF'), NAVY, Alignment(horizontal='left', vertical='center', indent=1), Border())
    box(ws, rng_note, note, font(12, True, INK), YELLOW, Alignment(vertical='center', horizontal='center'), edge(AMBER, 'medium'))
    ws.freeze_panes = left


def two_sides(wb, picw=860, maxh=700):
    """Mẫu 1: câu hỏi và ảnh bên trái, ô trả lời chạy dọc bên phải, đứng cạnh mọi ảnh của câu đó."""
    ws = wb.create_sheet('Hỏi đáp')
    for c, w in zip('ABCDEF', (4, 2, px2w(picw + 14), 2, 14, 33)):
        ws.column_dimensions[c].width = w
    ws.column_dimensions['A'].hidden = True
    answers, first = [], []
    r = 3
    ws.row_dimensions[2].height = 8
    for q in QS:
        top = r
        ws.row_dimensions[r].height = 24
        put(ws, f'C{r}', f"Câu {q['no']}   {q['fn']}" + ('   MỚI' if q['new'] else ''), font(12, True, 'FFFFFF'), NAVY, Alignment(horizontal='left', vertical='center', indent=1))
        box(ws, f'E{r}:F{r}', f"TRẢ LỜI CÂU {q['no']} VÀO Ô VÀNG", font(12, True, 'FFFFFF'), AMBER, Alignment(vertical='center', horizontal='center'), Border())
        r += 1
        ws.row_dimensions[r].height = 22
        ws.merge_cells(f'C{r}:C{r + 1}')
        put(ws, f'C{r}', q['q'], font(14, True), None, wrap('center', i=1))
        put(ws, f'E{r}', 'Người trả lời', font(11, False, GREY), SOFT, Alignment(horizontal='left', vertical='center', indent=1), edge(LINE))
        put(ws, f'F{r}', q.get('by'), font(11), YELLOW, Alignment(horizontal='left', vertical='center', indent=1), edge(AMBER), lock=False)
        filled(ws, f'F{r}', f'$F${r}')
        r += 1
        ans = r
        ws.row_dimensions[r].height = 26
        r += 1
        for cap, name, *full in q['pics']:
            w, h, s = size(name, picw, maxh)
            ws.row_dimensions[r].height = 20
            put(ws, f'C{r}', cap, font(11, False, GREY), None, Alignment(horizontal='left', vertical='bottom', indent=1))
            r += 1
            picture(ws, name, r, 3, w, h, 6)
            n = -(-(h + 14) // 64)          # nhiều dòng thấp: Excel không cho dòng cao quá 409 điểm, và cuộn êm hơn
            for _ in range(n):
                ws.row_dimensions[r].height = 48
                r += 1
            if full:
                whole(ws, f'C{r}', full[0])
                ws.row_dimensions[r].height = 20
                r += 1
        if not q['pics']:
            for _ in range(2):
                ws.row_dimensions[r].height = 30
                r += 1
        said(ws, f'E{top}', q['no'], ans, 'E')
        box(ws, f'E{ans}:F{r - 1}', q.get('a'), font(12), YELLOW, wrap(i=1), edge(AMBER, 'medium'), lock=False)
        filled(ws, f'E{ans}:F{r - 1}', f'$E${ans}')
        prompt(ws, f'E{ans}')
        for k in range(top, r):
            ws[f'A{k}'] = q['id']
        for k in range(top + 1, r):
            ws[f'C{k}'].border = Border(left=Side(style='thin', color=LINE), right=Side(style='thin', color=LINE), bottom=Side(style='thin', color=LINE) if k == r - 1 else None)
        answers.append(f'$E${ans}')
        first.append((q, top))
        ws.row_dimensions[r].height = 18
        r += 1
    left = '+'.join(f'(LEN(TRIM({a}))=0)' for a in answers)
    band(ws, 'B1:C1', 'Cửa hàng ABC, hỏi đáp', 'E1:F1', f'="Còn "&({left})&" câu chưa trả lời"', 'A3')
    light(ws)
    return ws, first, answers


def cards(wb, picw=1200, maxh=900):
    """Mẫu 2: từng câu một khối dọc: câu hỏi, ô vàng ngay dưới, rồi ảnh thật to."""
    ws = wb.create_sheet('Hỏi đáp')
    for c, w in zip('ABCDE', (4, 2, 16, px2w(picw - 330), 30)):
        ws.column_dimensions[c].width = w
    ws.column_dimensions['A'].hidden = True
    answers, first = [], []
    r = 3
    ws.row_dimensions[2].height = 8
    for q in QS:
        top = r
        ws.row_dimensions[r].height = 24
        box(ws, f'C{r}:E{r}', f"Câu {q['no']}   {q['fn']}" + ('   MỚI' if q['new'] else ''), font(12, True, 'FFFFFF'), NAVY, Alignment(horizontal='left', vertical='center', indent=1), Border())
        r += 1
        ws.row_dimensions[r].height = 40
        box(ws, f'C{r}:E{r}', q['q'], font(14, True), 'FFFFFF', wrap('center', i=1), edge(LINE))
        r += 1
        ws.row_dimensions[r].height = 22
        ws.row_dimensions[r + 1].height = 62
        box(ws, f'C{r}:C{r + 1}', 'TRẢ LỜI\nVÀO Ô VÀNG', font(11, True, 'FFFFFF'), AMBER, wrap('center', 'center'), Border())
        box(ws, f'D{r}:D{r + 1}', q.get('a'), font(12), YELLOW, wrap(i=1), edge(AMBER, 'medium'), lock=False)
        put(ws, f'E{r}', 'Người trả lời', font(11, False, GREY), SOFT, Alignment(horizontal='left', vertical='center', indent=1), edge(LINE))
        put(ws, f'E{r + 1}', q.get('by'), font(11), YELLOW, wrap(i=1), edge(AMBER), lock=False)
        filled(ws, f'D{r}:D{r + 1}', f'$D${r}')
        filled(ws, f'E{r + 1}', f'$E${r + 1}')
        prompt(ws, f'D{r}')
        answers.append(f'$D${r}')
        r += 2
        for cap, name, *full in q['pics']:
            w, h, s = size(name, picw, maxh)
            ws.row_dimensions[r].height = 20
            put(ws, f'C{r}', cap, font(11, False, GREY), None, Alignment(vertical='bottom'))
            r += 1
            picture(ws, name, r, 3, w, h, 0)
            for _ in range(-(-(h + 14) // 64)):
                ws.row_dimensions[r].height = 48
                r += 1
            if full:
                whole(ws, f'C{r}', full[0])
                ws.row_dimensions[r].height = 20
                r += 1
        for k in range(top, r):
            ws[f'A{k}'] = q['id']
        first.append((q, top))
        ws.row_dimensions[r].height = 22
        r += 1
    left = '+'.join(f'(LEN(TRIM({a}))=0)' for a in answers)
    band(ws, 'B1:D1', 'Cửa hàng ABC, hỏi đáp', 'E1:E1', f'="Còn "&({left})&" câu chưa trả lời"', 'A3')
    light(ws)
    return ws, first, answers


def table(wb, picw=600, maxh=480):
    """Mẫu 3: vẫn là bảng ngang, một câu một dòng, ảnh đầu to hơn, cột trả lời vàng. Lọc và sắp xếp được."""
    ws = wb.create_sheet('Hỏi đáp')
    for c, w in zip('ABCDEFG', (4, 8, 15, 30, px2w(picw + 14), 42, 18)):
        ws.column_dimensions[c].width = w
    ws.column_dimensions['A'].hidden = True
    ws.row_dimensions[1].height = 28
    for c, t in zip('ABCDEFG', ('Mã', 'Câu', 'Chức năng', 'Câu hỏi', 'Ảnh', 'TRẢ LỜI VÀO CỘT VÀNG NÀY', 'Người trả lời')):
        yes = c in 'FG'
        put(ws, f'{c}1', t, font(11, True, 'FFFFFF'), AMBER if yes else NAVY, Alignment(vertical='center', horizontal='center' if yes else 'left', indent=0 if yes else 1))
    answers, first = [], []
    for r, q in enumerate(QS, 2):
        put(ws, f'A{r}', q['id'])
        put(ws, f'B{r}', q['no'], font(12, True), None, wrap(h='center'), edge(LINE))
        put(ws, f'C{r}', q['fn'] + ('\nMỚI' if q['new'] else ''), font(11), None, wrap(i=1), edge(LINE))
        put(ws, f'D{r}', q['q'], font(12, True), None, wrap(i=1), edge(LINE))
        more = len(q['pics']) - 1
        put(ws, f'E{r}', (q['pics'][0][0] + (f'   (còn {more} ảnh ở sheet Ảnh)' if more > 0 else '')) if q['pics'] else '', font(10, False, GREY), None, wrap(i=1), edge(LINE))
        put(ws, f'F{r}', q.get('a'), font(12), YELLOW, wrap(i=1), edge(AMBER, 'medium'), lock=False)
        put(ws, f'G{r}', q.get('by'), font(11), YELLOW, wrap(i=1), edge(AMBER), lock=False)
        h = 60
        if q['pics']:
            w, ph, s = size(q['pics'][0][1], picw, maxh)
            picture(ws, q['pics'][0][1], r, 5, w, ph, 6, 24)
            h = ph + 34
        ws.row_dimensions[r].height = h * 0.75
        prompt(ws, f'F{r}')
        answers.append(f'$F${r}')
        first.append((q, r))
    filled(ws, f'F2:G{len(QS) + 1}', '$F2')
    ws.auto_filter.ref = f'A1:G{len(QS) + 1}'
    ws.protection.sort = False
    ws.protection.autoFilter = False
    ws.freeze_panes = 'A2'
    light(ws)
    return ws, first, answers


def contents(wb, first, answers):
    ws = wb.create_sheet('Mục lục')
    for c, w in zip('ABCDE', (8, 16, 78, 18, 12)):
        ws.column_dimensions[c].width = w
    ws['A1'] = 'Bấm số câu để tới câu đó'
    ws['A1'].font = font(12, True)
    for c, t in zip('ABCD', ('Câu', 'Chức năng', 'Câu hỏi', 'Trạng thái')):
        put(ws, f'{c}3', t, font(11, True, 'FFFFFF'), NAVY, Alignment(horizontal='left', vertical='center', indent=1))
    for r, ((q, row), a) in enumerate(zip(first, answers), 4):
        c = put(ws, f'A{r}', q['no'], font(11, True, '1D4ED8', underline='single'), None, wrap(h='center'), edge(LINE))
        c.hyperlink = f"#'Hỏi đáp'!C{row}"
        c.font = font(11, True, '1D4ED8', underline='single')
        put(ws, f'B{r}', q['fn'], font(), None, wrap(i=1), edge(LINE))
        put(ws, f'C{r}', q['q'], font(), None, wrap(i=1), edge(LINE))
        put(ws, f'D{r}', f"=IF(LEN(TRIM('Hỏi đáp'!{a}))=0,\"Chưa trả lời\",\"Đã trả lời\")", font(), YELLOW, wrap(h='center'), edge(LINE))
        ws.conditional_formatting.add(f'D{r}', FormulaRule(formula=[f'$D${r}="Đã trả lời"'], fill=PatternFill('solid', bgColor=GREEN, fgColor=GREEN)))
    light(ws)


def done(wb):
    ws = wb.create_sheet('Đã xong')
    for c, w in zip('ABCDEF', (8, 16, 60, 60, 18, 14)):
        ws.column_dimensions[c].width = w
    for c, t in zip('ABCDEF', ('Câu', 'Chức năng', 'Câu hỏi', 'Quý khách đã trả lời', 'Người trả lời', 'Ngày')):
        put(ws, f'{c}1', t, font(11, True, 'FFFFFF'), NAVY, Alignment(horizontal='left', vertical='center', indent=1))
    for r, x in enumerate(DONE, 2):
        for c, v in zip('ABCDEF', x):
            put(ws, f'{c}{r}', v, font(), None, wrap(i=0 if c == 'A' else 1, h='center' if c == 'A' else 'left'), edge(LINE))
    light(ws)


def full(wb):
    """Cỡ thật, từng điểm ảnh một: dành cho ảnh đã cắt hoặc đã thu nhỏ."""
    ws = wb.create_sheet('Ảnh đầy đủ')
    ws['A1'] = 'Câu 2: Nhân viên thấy doanh thu của cả 9 chi nhánh'
    ws['A1'].font = font(12, True)
    w, h, _ = size('bc_1920.png', 1920, 1080)
    picture(ws, 'bc_1920.png', 2, 1, w, h, 6)
    light(ws)


def others(wb):
    """Mẫu 3: dòng chỉ chứa ảnh đầu, các ảnh còn lại nằm ở đây."""
    ws = wb.create_sheet('Ảnh')
    ws.column_dimensions['A'].width = 140
    r = 1
    for q in QS:
        for k, (cap, name, *_) in enumerate(q['pics'][1:], 2):
            w, h, _ = size(name, 900, 700)
            put(ws, f'A{r}', cap if cap.startswith('Câu') else f"Câu {q['no']}, ảnh {k} trong {len(q['pics'])}: {cap}", font(12, True), None, wrap('center'))
            picture(ws, name, r + 1, 1, w, h, 6)
            r += 2 + -(-(h + 14) // 20)
    light(ws)


def make(name, how):
    wb = Workbook()
    wb.remove(wb.active)
    ws, first, answers = how(wb)
    contents(wb, first, answers)
    done(wb)
    if how is table:
        others(wb)
    full(wb)
    for s in wb:
        s.page_setup.orientation = 'landscape'
        s.page_setup.fitToWidth, s.page_setup.fitToHeight = 1, 0
        s.sheet_properties.pageSetUpPr.fitToPage = True
    wb.save(os.path.join(OUT, name))
    print(name, os.path.getsize(os.path.join(OUT, name)) // 1024, 'KB')


if __name__ == '__main__':
    crop()
    make('mau1_hai_ben.xlsx', two_sides)
    make('mau2_the_doc.xlsx', cards)
    make('mau3_bang_ngang.xlsx', table)
