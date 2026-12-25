#!/usr/bin/env python3
"""Lists every place of the code that shows something, each with the screen it belongs to. Fails if a UI file has no screen.
   python3 danh_muc.py > docs/GIAO_DIEN_DANH_MUC.md"""
import os, re, subprocess, sys
ROOT = 'src/main/java/themythofcrawl'
SCREEN = {
 'S1': 'Khung chung: thanh trên, thanh trái, thanh trạng thái, tìm nhanh, menu', 'S2': 'Thu thập > Theo nhánh (cây)',
 'S3': 'Thu thập > Theo thời gian', 'S4': 'Thu thập > Bảng API', 'S5': 'Phân quyền > Ma trận', 'S6': 'Phân quyền > Vai trò',
 'S7': 'Hộp việc > Đang chờ', 'S8': 'Hộp việc > Cần xử lý', 'S9': 'Hộp việc > Lỗi', 'E1': 'Dự án > Tổng quan',
 'E2': 'Dự án > Danh sách API', 'E3': 'Dự án > Hỏi đáp', 'E4': 'Dự án > Khách hàng', 'E5': 'Dự án > Xuất file',
 'S10': 'Dự án > Server', 'S11': 'Dự án > Đẩy lên server', 'S12': 'Cài đặt', 'S13': 'Cài đặt > Nhật ký, tự kiểm tra, báo lỗi',
 'S14': 'Chặn: hàng chờ, thiết lập, luật', 'S15': 'Hộp thoại về nhánh', 'S16': 'Gửi và soạn request',
 'S17': 'Chuột phải trong Burp', 'S18': 'Bản web WCrawl (beta)', 'K': 'Linh kiện dùng chung, không phải màn'}
FILES = {
 'S1': 'Shell MainPanel Commands SpotlightDialog kit/Breadcrumb Help', 'S2': 'TreeTab BranchTree TreeRenderer TreeColumns TreeMenus Node BranchColorPainter',
 'S3': 'TimePage HistoryReportView', 'S4': 'ApiTab ApiTabMenus ApiPane ApiCells ApiChips ApiPathLine GroupTableModel RoleStrip DupPopup LineageDialog',
 'S5': 'MatrixPage MatrixFoot ExpectedForm', 'S6': 'RolesTab RoleScopeDialog', 'S7': 'Inbox AutoPushQueue', 'S8': 'AuditTab AuditRenderer AuditRows', 'S9': 'BugsTab',
 'E1': 'ProjectOverview TeamWizard TeammateDialog TeamCollabDialog', 'E2': 'ExcelTab ProjectTab ProjectDialogs ProjectService ExcelPlaceholderDialog PathPatternDialog ExcelJump',
 'E3': 'QaTab QaDialog', 'E4': 'ClientRoundsPanel', 'E5': 'FamilyTab RoundWorkbook', 'S10': 'ServerTab ServerEditor TrackingDialog TrackingService',
 'S11': 'PushPage PushListPage LoggerExportDialog LoggerPushDialog AutoPushDialog AutoPushService', 'S12': 'SettingsTab UiPrefs UiDisplayMode',
 'S13': 'LogTab ClaudeLogDialog SelfCheckDialog ReportIssueDialog Diagnostics',
 'S14': 'ProxyInterceptDialog ProxyGateDialog ProxyFlowDiagram ActionWorkbenchDialog ActionGuideTabBuilder ActionLedgerTabBuilder ActionMenus ActionProtocolAuditTabBuilder DataProtectionDialog InventoryBoardPanel burp/ProxyGateHandler',
 'S15': 'PathPicker RenameBranchDialog NodeEditorDialog NodeTypeManagerDialog LevelsDialog TagManagerDialog kit/IconPickerPanel',
 'S16': 'PushDialog RequestComposerDialog SendMenus', 'S17': 'burp/CloneMenuProvider', 'S18': 'WebBridge',
 'K': 'CheckList ColumnMemory RowsModel Terms Ui UiHost WrapLayout Icons Palette kit/Card kit/EmptyState kit/MethodChipBar kit/ModernToggleSwitch kit/Pill kit/RichHoverCard kit/SearchField kit/SectionBorder kit/SectionHeader kit/SegmentedToggle kit/StatCard kit/StatusDot kit/StructuredAdviceCard kit/ThemedTable kit/ThemedTree kit/ToastPane kit/ToolbarGroup kit/WrappedText theme/FontManager theme/Theme'}
KIND = [('Hộp thoại', r'new JDialog\('), ('Hỏi, báo', r'JOptionPane\.show\w+'), ('Chọn file', r'new JFileChooser\('),
        ('Menu', r'new (?:javax\.swing\.)?JPopupMenu\('), ('Bảng', r'new (?:javax\.swing\.)?JTable\(|new ThemedTable\(')]
NOUI = {'Extension', 'MontoyaBridge', 'MontoyaGateActions', 'MontoyaPrefs', 'MontoyaUiHost', 'ProxyCaptureHandler', 'SpoofBridge', 'SpoofHttpHandler'}
where = {}
for s, names in FILES.items():
    for n in names.split():
        assert n not in where, n
        where[n] = s
rows, missing, total = {}, [], dict.fromkeys([k for k, _ in KIND], 0)
for pkg in ('ui', 'burp'):
    for d, _, fs in os.walk(os.path.join(ROOT, pkg)):
        for f in fs:
            rel = os.path.relpath(os.path.join(d, f), os.path.join(ROOT, 'ui')).replace('../', '')[:-5]
            if rel.split('/')[-1] in NOUI and pkg == 'burp':
                continue
            if rel not in where:
                missing.append(rel)
                continue
            hit = {}
            src = open(os.path.join(d, f), encoding='utf-8').read().split('\n')
            for n, l in enumerate(src, 1):
                if l.strip().startswith(('*', '//', '/*', 'import')):
                    continue
                for k, rx in KIND:
                    c = len(re.findall(rx, l))
                    total[k] += c
                    if c:
                        hit.setdefault(k, []).append(str(n) + (' (%d)' % c if c > 1 else ''))
            rows.setdefault(where[rel], []).append((rel, len(src) - 1, hit))
gone = [n for n in where if not any(n == r[0] for v in rows.values() for r in v)]
if missing or gone:
    sys.exit('Chưa xếp vào màn nào: %s. Không còn trong code: %s' % (missing, gone))
print('''# Danh mục giao diện (sinh tự động)

Đi kèm [GIAO_DIEN_PLAN.md](GIAO_DIEN_PLAN.md). Sinh bằng `docs/mockups/giao_dien/soi/danh_muc.py` từ code V_16.12, không gõ tay.
File giao diện nào chưa xếp vào màn thì script báo lỗi, nên không sót được màn. Số trong bảng là số dòng trong file.

Tổng: ''' + '%d hộp thoại tự dựng, %d chỗ hỏi hoặc báo (`JOptionPane`), %d chỗ chọn file, %d menu, %d bảng' % tuple(total.values()) + ''', trong %d file giao diện.
''' % sum(len(v) for v in rows.values()))
for s, name in SCREEN.items():
    print('## %s. %s\n' % (s, name))
    print('| File | Số dòng | %s |\n|---|---|%s|' % (' | '.join(k for k, _ in KIND), '---|' * (len(KIND) - 1) + '---'))
    for rel, n, hit in sorted(rows[s]):
        print('| `%s` | %d | %s |' % (rel, n, ' | '.join(', '.join(hit.get(k, [])) for k, _ in KIND)))
    print()
print('## Chữ và dấu câu cần sửa\n\nSinh bằng `docs/mockups/giao_dien/soi/chu.py --list`. Loại nhiều chỗ chỉ ghi số dòng.\n')
out = subprocess.run([sys.executable, os.path.join(os.path.dirname(os.path.abspath(__file__)), 'chu.py'), '--list'], capture_output=True, text=True, check=True).stdout
print('\n'.join(l for l in out.replace('#### ', '### ').split('\n')).rstrip())
