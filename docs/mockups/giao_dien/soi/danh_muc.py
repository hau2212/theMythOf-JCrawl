#!/usr/bin/env python3
"""Lists every place of the code that shows something, each with the screen it belongs to. Fails if a UI file has no screen.
   python3 danh_muc.py > docs/GIAO_DIEN_DANH_MUC.md"""
import os, re, subprocess, sys
ROOT = 'src/main/java/themythofcrawl'
SCREEN = {
 'S1': 'Khung chung: thanh trên, thanh trái, thanh trạng thái, tìm nhanh, menu', 'S2': 'Thu thập > Theo nhánh (cây)',
 'S3': 'Thu thập > Theo thời gian', 'S4': 'Thu thập > Bảng API', 'S5': 'Phân quyền > Ma trận', 'S6': 'Phân quyền > Vai trò',
 'S7': 'Hộp việc > Đang chờ', 'S8': 'Hộp việc > Cần xử lý', 'S9': 'Hộp việc > Lỗi', 'E1': 'Dự án > Tổng quan',
 'E2': 'Dự án > Danh sách API', 'E3': 'Dự án > Hỏi đáp', 'E4': 'Dự án > Khách hàng', 'E5': 'Dự án > Xuất file', 'E6': 'Dự án > Đối chiếu',
 'E7': 'Dự án > Nhóm, tài khoản, workspace, chép sang máy khác',
 'S10': 'Dự án > Server', 'S11': 'Dự án > Đẩy lên server', 'S12': 'Cài đặt', 'S13': 'Cài đặt > Nhật ký, tự kiểm tra, báo lỗi',
 'S14': 'Chặn: hàng chờ, thiết lập, luật', 'S15': 'Hộp thoại về nhánh', 'S16': 'Gửi và soạn request',
 'S17': 'Chuột phải trong Burp', 'S18': 'Bản web WCrawl (beta)', 'K': 'Linh kiện dùng chung, không phải màn'}
FILES = {
 'S1': 'Shell TopBar TopMenus MainPanel Commands Reachable SpotlightDialog Help Resume PageTools LookPanel CrawlRoleButton CompareLine',
 'S2': 'TreeTab BranchSide BranchHead BranchTree TreeRenderer TreeColumns TreeMenus Node BranchColorPainter ApiMenus ReplaceDialog MarkField MarkDialog MarkDialogs VersionsPane HistoryPane CallTabs CallPane CallBar DiffView MessagePair ApiBlank',
 'S3': 'TimePage', 'S4': 'ApiTab ApiTabMenus ApiPane ApiCells ApiChips ApiPathLine GroupTableModel RoleStrip',
 'S5': 'MatrixPage MatrixFoot ExpectedForm ComparePane', 'S6': 'RolesPage RoleForm RuleRows LoginForm LoginScan RoleDialogs RoleCheck ScopeForm', 'S7': 'Inbox InboxRow HeldBar AutoPushQueue',
 'S8': 'PlacesPage PlacesSide PlaceForm ApiChoose AuditRenderer AuditRows', 'S9': 'BugsPage BugSide BugForm',
 'E1': 'OverviewPage ProjectService HandDialog HandForm',
 'E2': 'ListPage ListTable ListCells ListFacts ListPaint ListSide ListColumnsDialog SttDialog BaselineDialog PathRuleForm ExcelJump',
 'E3': 'QaPage QaForm QaPictures QaClientView Thumbs', 'E4': 'ClientPage ClientDialogs',
 'E5': 'ExportPage ExportForm ExportDesk ExportFiles SetForm FillDialog FillForm ReviewDialog ReviewPane ReviewTable ReviewColumns ReviewParts SheetTabs RoundSheets ServerSheets HereSheets HarForm',
 'E6': 'ComparePage CompareTable CompareSide CompareCards CompareDialogs CompareService',
 'E7': 'TeamForm TeamDesk TheirsForm OldTeam OldTeamForm AccountDialogs AccountAbove MergeDialog Carry CarryDialogs OddDialog WorkspacesForm NewProjectForm SaveHoldDialog SavesDialog',
 'S10': 'ServerPage ServerSide ServerFacts ServerDialogs ServerWrites ServerEditor TrackingDialog TrackingService',
 'S11': 'PushPage PushListPage PushForm PushLook LoggerExportDialog AutoPushDialog AutoPushService',
 'S12': 'SettingsPage Setting SettingRow SettingLines UiPrefs UiDisplayMode',
 'S13': 'LogPage LogReport CheckPage ReportPage IssueForm Diagnostics',
 'S14': 'QueueWindow QueuePane QueueList HeldSend GateLines GateList ListLine GateRuleForm GateBoard GateTryForm GateLogForm GateWords ResendList ResendForm IdsForm ActionMenus TypedViewer burp/ProxyGateHandler',
 'S15': 'BranchForm BranchDelete BranchPicker BranchTicks KindsForm IconForm TagForm CopiesForm MoveForm PathBox ApiPick',
 'S16': 'SiteSend SendForm ComposerForm SendMenus SwapIdForm RestoreOkForm', 'S17': 'burp/CloneMenuProvider BurpMenu', 'S18': 'WebBridge WebReads WebCompare WebNameDesk NameDraft WebSheet WebSheets',
 'K': 'Ask DialogFrame WindowHabits OneEnter Ui UiHost Icons Notes BackSteps ColumnMemory RowsModel GroupTable TickTable TickLine CardStack CellPaint ClusterMenu DayPicker RowSize HeadPaint PathPaint Glyphs SideLine SidePane SideSplit WrapLayout '
      'kit/BarButton kit/BarGroup kit/Card kit/Drawn kit/EdgeCard kit/EmptyState kit/FilterChip kit/FocusRing kit/KeepRow kit/LinkButton kit/ModernToggleSwitch kit/OneRow kit/PathLine kit/PickGrid kit/Pill kit/RichHoverCard '
      'kit/SearchField kit/SectionHeader kit/SegmentedToggle kit/Sentence kit/Slide kit/ThemedTable kit/ThemedTree kit/ToastPane kit/ToolbarGroup kit/WrappedText theme/FontManager theme/Theme'}
KIND = [('Hộp thoại', r'new JDialog\(|new DialogFrame\('), ('Hỏi, báo', r'(?:JOptionPane|Ask)\.show\w+'), ('Chọn file', r'new JFileChooser\(|Ask\.fileChooser\('),
        ('Menu', r'new (?:javax\.swing\.)?JPopupMenu\(|ClusterMenu\.(?:popup|loose)\('), ('Bảng', r'new (?:javax\.swing\.)?JTable\(|new (?:ThemedTable|GroupTable|TickTable)(?:<[^>]*>)?\(')]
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
VERSION = re.search(r'^releaseTag=(\S+)', open('version.properties', encoding='utf-8').read(), re.M).group(1)
print('''# Danh mục giao diện (sinh tự động)

Đi kèm [GIAO_DIEN_PLAN.md](GIAO_DIEN_PLAN.md). Sinh bằng `docs/mockups/giao_dien/soi/danh_muc.py` từ code ''' + VERSION + ''', không gõ tay.
File giao diện nào chưa xếp vào màn thì script báo lỗi, nên không sót được màn. Số trong bảng là số dòng trong file.

Tổng: ''' + '%d hộp thoại, %d chỗ hỏi hoặc báo, %d chỗ chọn file, %d menu, %d bảng' % tuple(total.values()) + ''', trong %d file giao diện.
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
