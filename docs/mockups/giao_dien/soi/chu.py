#!/usr/bin/env python3
"""Scans every Vietnamese UI string in src/main/java for wording and punctuation problems. Reads only.
   python3 chu.py            counts per rule
   python3 chu.py --list     every hit as Markdown (used for docs/GIAO_DIEN_DANH_MUC.md)"""
import collections, os, re, sys
ROOT = 'src/main/java/themythofcrawl'
LIT = re.compile(r'"((?:[^"\\]|\\.)*)"')
VI = re.compile(r'[àáảãạăằắẳẵặâầấẩẫậèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵđ]', re.I)
W = r'[^\W\d_]+'
# address-like or account-like samples in hints: only the place is listed, never the value
HIDE = re.compile(r'://|\d+\.\d+\.\d+\.\d+|Trường user')
OKDUP = {'song', 'dần', 'luôn', 'từ', 'xanh'}
def dup(s):
    return any(m.group(1).lower() not in OKDUP for m in re.finditer(r'\b(%s) \1\b' % W, s, re.I))
RULES = [
    ('Lặp từ', dup),
    ('Cách trước dấu câu', lambda s: re.search(r'\w [,;:!?](\s|$)', s)),
    ('Thiếu cách sau dấu phẩy', lambda s: re.search(r'[^\W\d_],[^\W\d_]', s)),
    ('Dấu cộng hay chữ trong nút thay cho icon', lambda s: re.match(r'(\+|−|— ?L|\[[x ]?\]) ?\S', s)),
    ('Hai dấu cách liền nhau', lambda s: re.search(r'\S  +\S', s)),
    ('Dấu chấm than', lambda s: re.search(r'[^\W\d_][.…]?!', s)),
    ('Gạch dài', lambda s: '—' in s),
    ('Mũi tên gõ bằng chữ', lambda s: '->' in s or '=>' in s),
    ('Viết hoa cả chữ để nhấn', lambda s: re.search(r'\b(KHÔNG|CHƯA|CHÍNH XÁC|TÍNH|THÀNH CÔNG|CÙNG|KHÁC|DỪNG|BẬT|TẮT|THẬT|LỖI|ĐÃ|MỌI|TẤT CẢ|MỚI|TỔNG|THEO)\b', s)),
    ('"Vd", "VD" thay cho "Ví dụ"', lambda s: re.search(r'\b(VD|Vd|vd)\b', s)),
]
def strings():
    for d, _, fs in os.walk(ROOT):
        for f in sorted(fs):
            if not f.endswith('.java'):
                continue
            p, block = os.path.join(d, f), False
            for n, l in enumerate(open(p, encoding='utf-8'), 1):
                s = l.strip()
                if s.startswith(('//', '*', '/*')):
                    continue
                if s.count('"""') == 1:
                    block = not block
                    continue
                for m in ([s] if block else LIT.findall(l)):
                    if VI.search(m):
                        yield os.path.relpath(p, ROOT), n, m
if __name__ == '__main__':
    rows = sorted(set(strings()))
    print('%d chuỗi tiếng Việt trong %d file' % (len(rows), len({r[0] for r in rows})))
    for name, test in RULES:
        hit = [r for r in rows if test(r[2])]
        print('\n#### %s: %d\n' % (name, len(hit)) if '--list' in sys.argv else '%4d  %s' % (len(hit), name))
        if '--list' in sys.argv and len(hit) <= 45:
            for p, n, s in hit:
                s = '(có địa chỉ hoặc tên mẫu, đổi sang dữ liệu bịa: O1.7)' if HIDE.search(s) else s
                print('- `%s:%d` %s' % (p, n, s[:110].replace('|', '/').replace('`', "'").replace('<', '&lt;')))
        elif '--list' in sys.argv:
            by = collections.OrderedDict()
            for p, n, _ in hit:
                by.setdefault(p, []).append(str(n))
            for p, v in by.items():
                print('- `%s`: %s' % (p, ', '.join(dict.fromkeys(v))))
