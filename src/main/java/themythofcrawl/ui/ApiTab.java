package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JComponent;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import javax.swing.SwingUtilities;
import javax.swing.event.RowSorterEvent;
import javax.swing.event.RowSorterListener;
import javax.swing.table.TableColumnModel;
import javax.swing.table.TableRowSorter;

import themythofcrawl.app.ApiNumbers;
import themythofcrawl.app.Changes;
import themythofcrawl.app.Engine;
import themythofcrawl.core.Audit;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.ProxyInterceptQueue;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Branch;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.theme.Theme;

/** 'API' tab: branch tree / table, API list, the selected API's rows (API gốc + roles), grouped Repeater, viewers. */
final class ApiTab {
    /** Column-layout key of the flat API table; V_7.0 bumped it so every user gets the Burp-style layout once. */
    static final String API_COLUMNS_ID = "api.v7";
    final JPanel panel = new JPanel(new BorderLayout());
    private final MainPanel ui;
    private final Engine engine;
    final BranchTree tree;
    final GroupTableModel groupModel;
    final JTable table;
    final BranchTableModel branchModel;
    final JTable branchTable;
    final ResultTableModel resultModel = new ResultTableModel();
    final JTable results;
    private final JTabbedPane leftTabs = new JTabbedPane();
    final JComboBox<String> viewMode = new JComboBox<>(new String[] {"Tất cả API (Mặc định)", "Theo Nhánh đang chọn"});
    final EnumSet<AuditLevel> activeFilters = EnumSet.noneOf(AuditLevel.class);
    private final Pill filterAll = new Pill("Tất cả", t -> t.accent).setSolidWhenActive(true).setActive(true);
    private final Map<AuditLevel, Pill> filterPills = new EnumMap<>(AuditLevel.class);
    private final SearchField search = new SearchField("Tìm API", 16);
    private final JLabel filterCount = Ui.muted("0 API");
    private final Pill resOkPill = new Pill("OK 0", t -> t.success, t -> Icons.check(t.success.text(), 12));
    private final Pill resInfoPill = new Pill("Lệch 0", t -> t.warning, t -> Icons.alertMark(t.warning.text(), 12));
    private final Pill resWarnPill = new Pill("Bypass 0", t -> t.critical, t -> Icons.warn(t.critical.text(), 12));
    private final Pill resErrPill = new Pill("Lỗi 0", t -> t.danger, t -> Icons.error(t.danger.text(), 12));
    private final JLabel resMetaLabel = Ui.muted("Chưa chọn API");
    private final JButton pill = new JButton("Chưa chọn API") {
        @Override
        public void updateUI() {
            super.updateUI();
            Theme t = Theme.current();
            setBackground(t.surfaceAlt);
            setForeground(t.fg);
            setFont(t.boldFont);
        }
    };
    private final JPanel roleTabs = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 1)) {
        @Override
        public void updateUI() {
            super.updateUI();
            if (ApiTab.this.ui != null) {
                refreshBar();
            }
        }
    };
    private final JLabel reqHeader = Ui.bold(" Request");
    private final JLabel respHeader = Ui.bold(" Response");
    private final UiHost.Viewer reqViewer;
    private final UiHost.Viewer respViewer;
    private final JComboBox<String> pathEditor = new JComboBox<>();
    private JButton filterDropdownBtn;
    final WorkBar work;
    final ApiTabMenus menus;
    private String focusPath;
    private boolean focusRecursive;
    private boolean expandedTabs = false;
    PageRow barRow;
    private boolean inspectorExpanded = false;
    private JPanel inspectorHostBar;
    private JPanel compactInspectorBar;
    private JPanel fullInspectorBar;
    private JPanel heldStrip;
    private JLabel heldStripLabel;
    private ProxyInterceptQueue.PendingRequest shownHeld;
    private int lastKnownHeldCount;
    private JButton compactSummaryBtn;
    private JLabel compactMiniStats;
    private JSplitPane topSplit;
    private JSplitPane masterSplit;
    private JPanel leftPane;
    private JComponent detailPane;
    private JComponent toolbarPane;
    private JPanel restoreStrip;
    final MarkDialogs.Strip markStrip;
    final CallTabs callTabs;
    private javax.swing.JScrollPane treeScroll;
    private final java.util.EnumMap<Pane, Integer> lastDivider = new java.util.EnumMap<>(Pane.class);
    private boolean treeStale = true;
    private boolean branchStale = true;
    private boolean selecting;

    ApiTab(MainPanel ui) {
        this.ui = ui;
        this.engine = ui.engine;
        this.menus = new ApiTabMenus(this, ui);
        markStrip = new MarkDialogs.Strip(ui);
        tree = new BranchTree(engine);
        tree.onMove(ui::moveViaDragDrop);
        groupModel = new GroupTableModel(engine, g -> engine.hits().count(g.target()));
        table = new ThemedTable(groupModel);
        branchModel = new BranchTableModel(engine);
        branchTable = new ThemedTable(branchModel);
        results = new ThemedTable(resultModel);
        reqViewer = ui.host.requestViewer(true);
        respViewer = ui.host.responseViewer();
        initFilterPills();
        JPanel northWrap = new JPanel(new BorderLayout(0, 0));
        toolbarPane = actionBar();
        JPanel toolbarHost = new JPanel(new BorderLayout(0, 0));
        toolbarHost.add(toolbarPane, BorderLayout.NORTH);
        restoreStrip = buildRestoreStrip();
        toolbarHost.add(restoreStrip, BorderLayout.CENTER);
        toolbarHost.add(markStrip, BorderLayout.SOUTH);
        northWrap.add(toolbarHost, BorderLayout.NORTH);
        groupModel.setLook(tree.look());
        work = new WorkBar(engine, tree, new WorkBar.Page() {
            @Override
            public List<String> picked() {
                List<ApiGroup> rows = ui.source == tree ? List.of() : selectedGroups();
                return rows.isEmpty() ? tree.selectedBranches() : rows.stream().map(ApiGroup::branch).distinct().toList();
            }

            @Override
            public void colours(themythofcrawl.core.WorkScope scope) {
                tree.setWork(scope);
                groupModel.setWork(scope);
                table.repaint();
            }

            @Override
            public String only() {
                return focusPath;
            }

            @Override
            public boolean onlyWithSubs() {
                return focusRecursive;
            }

            @Override
            public void showOnly(String branch, boolean withSubs) {
                setFocusBranch(branch, withSubs);
            }

            @Override
            public void showEverything() {
                clearFocusBranch();
            }
        });
        northWrap.add(work.panel, BorderLayout.SOUTH);
        panel.add(northWrap, BorderLayout.NORTH);

        // left: branch tree + branch table (compact, no redundant bottom bar)
        tree.onChip((c, g, t, x, y) -> ui.chip(c, g, t, x, y));
        tree.tree.addTreeSelectionListener(e -> onTreeSelected());
        tree.tree.addMouseListener(popup(tree.tree, this::treePopup));
        Ui.key(tree.tree, "ctrl shift C", () -> {
            ui.useSource(tree);
            ui.copy(ui.scope().groups());
        });
        Ui.style(branchTable);
        branchTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        branchTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                onBranchRowSelected();
            }
        });
        AuditRenderer br = new AuditRenderer(branchModel, null, 3, null).numberCols(2);
        for (int i = 0; i < branchTable.getColumnCount(); i++) {
            branchTable.getColumnModel().getColumn(i).setCellRenderer(br);
        }
        Ui.widths(branchTable, 64, 165, 54, 165, 115);
        ColumnMemory.install(branchTable, "branches", ui.uiPrefs);
        Ui.onPopup(branchTable, e -> menus.branch().show(e.getComponent(), e.getX(), e.getY()));
        TreeColumns.enable(tree.tree);
        treeScroll = MainPanel.scroll(tree.tree);
        leftTabs.addTab("Cây nhánh", treeScroll);
        leftTabs.addTab("Danh sách nhánh", MainPanel.scroll(branchTable));
        leftTabs.addChangeListener(e -> refreshVisible(true));
        JPanel left = new JPanel(new BorderLayout(0, 0));
        left.add(leftTabs, BorderLayout.CENTER);
        leftPane = left;
        left.setPreferredSize(new Dimension(Theme.current().scaled(300), 0));
        left.setMinimumSize(new Dimension(Theme.current().scaled(160), 0));
        // V_7.0: the tree is a branch filter (Site-map style) by default; API rows live in the flat table.
        tree.setShowApis("1".equals(ui.uiPrefs.get(KEY_TREE_SHOW_APIS)));
        if (tree.showApis()) {
            TreeColumns.installHeader(tree.tree, treeScroll);
        }

        // right: the API table (filter & search merged into top actionBar)
        Ui.style(table);
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        table.setAutoCreateRowSorter(true);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !selecting) {
                ui.useSource(table);
                work.selectionChanged();
                List<ApiGroup> sel = selectedGroups();
                showGroup(sel.isEmpty() ? null : sel.get(0));
                syncPicked();
            }
        });
        Ui.onPopup(table, e -> pickedMenu(e.getX(), e.getY()).menu().show(e.getComponent(), e.getX(), e.getY()));
        Ui.key(table, "ctrl shift C", () -> {
            ui.useSource(table);
            ui.copy(selectedGroups());
        });
        AuditRenderer gr = new AuditRenderer(groupModel, 7, 3, 4, 0)
                .pathCol(6, r -> {
                    ApiGroup g = groupModel.at(r);
                    return g == null ? null : g.url();
                })
                .numberCols(0, 8, GroupTableModel.TIMES_COL)
                .timeCols(12);
        groupModel.times(ui.burpHistory::times);
        int[] widths = {56, 62, 190, 210, 70, 150, 340, 58, 72, 95, 62, 62, 68, 220, 56, 96, 70, 150, 220, 66};
        TableColumnModel cm = table.getColumnModel();
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);   // keep readable widths, scroll sideways
        for (int i = 0; i < GroupTableModel.COLS.length; i++) {
            cm.getColumn(i).setPreferredWidth(widths[i]);
            cm.getColumn(i).setCellRenderer(gr);
        }
        cm.getColumn(GroupTableModel.COPY_COL).setMinWidth(52);
        cm.getColumn(GroupTableModel.COPY_COL).setMaxWidth(60);
        cm.getColumn(GroupTableModel.COPY_COL).setCellRenderer(new AuditRenderer(groupModel, null, null, null, AuditRenderer.Mode.COPY)
                .tooltip(r -> "Bấm để chép: " + engine.copyLabel(groupModel.at(r), false)));
        cm.getColumn(GroupTableModel.EXCEL_COL).setMinWidth(84);
        cm.getColumn(GroupTableModel.EXCEL_COL).setCellRenderer(new AuditRenderer(groupModel, null, null, null, AuditRenderer.Mode.LINK)
                .linkOnly(r -> engine.numbers().ofList(groupModel.at(r))).tooltip(r -> excelTip(groupModel.at(r))));
        ((TableRowSorter<?>) table.getRowSorter()).setComparator(GroupTableModel.EXCEL_COL, ApiNumbers.ORDER);
        DefaultCellEditor sttEditor = new DefaultCellEditor(new JTextField());
        sttEditor.setClickCountToStart(Integer.MAX_VALUE);       // F2 or the menu: a click opens the row, a double click the API
        cm.getColumn(GroupTableModel.EXCEL_COL).setCellEditor(sttEditor);
        groupModel.editStt((g, text) -> SttDialog.typed(ui, g, text));
        cm.getColumn(GroupTableModel.DUP_COL).setMinWidth(62);
        cm.getColumn(GroupTableModel.DUP_COL).setCellRenderer(new AuditRenderer(groupModel, null, null, null, AuditRenderer.Mode.DUP)
                .tooltip(r -> groupModel.at(r) != null && groupModel.at(r).dupTotal() > 1 ? "API trùng: bấm để xem nhanh các bản" : null));
        pathEditor.setEditable(true);
        cm.getColumn(GroupTableModel.PATH_COL).setCellEditor(new DefaultCellEditor(pathEditor));
        cm.getColumn(GroupTableModel.ROLES_COL).setCellRenderer(new RoleStripRenderer(groupModel));
        // V_7.0: Burp HTTP History column order (model indexes unchanged):
        //   # | Method | Host | Path | Status | Length | Kết quả Role | Nhánh | Đánh giá | Time | Excel | Trùng | (ẩn ...)
        applyViewOrder(cm, GroupTableModel.GID_COL, GroupTableModel.METHOD_COL, GroupTableModel.HOST_COL,
                GroupTableModel.URL_COL, GroupTableModel.STATUS_COL, GroupTableModel.LENGTH_COL,
                GroupTableModel.ROLES_COL, GroupTableModel.TIMES_COL, GroupTableModel.PATH_COL, GroupTableModel.AUDIT_COL,
                GroupTableModel.RESEND_COL, GroupTableModel.TIME_COL, GroupTableModel.EXCEL_COL, GroupTableModel.DUP_COL);
        ColumnMemory.install(table, API_COLUMNS_ID, ui.uiPrefs,
                GroupTableModel.COPY_COL, GroupTableModel.GROUP_COL, GroupTableModel.ROLES_TEXT_COL,
                GroupTableModel.SENT_COL, GroupTableModel.SOURCE_COL, GroupTableModel.COPIED_COL);
        MouseAdapter cells = new MouseAdapter() {
            private int[] cell(MouseEvent e) {
                int vr = table.rowAtPoint(e.getPoint());
                int vc = table.columnAtPoint(e.getPoint());
                if (vr < 0 || vc < 0) {
                    return null;
                }
                int mc = table.convertColumnIndexToModel(vc);
                return mc == GroupTableModel.COPY_COL || mc == GroupTableModel.EXCEL_COL && engine.numbers().ofList(groupModel.at(table.convertRowIndexToModel(vr)))
                        || mc == GroupTableModel.DUP_COL
                        ? new int[] {table.convertRowIndexToModel(vr), mc} : null;
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int[] c = cell(e);
                if (c == null || e.getClickCount() != 1 || !SwingUtilities.isLeftMouseButton(e)) {
                    return;
                }
                ApiGroup g = groupModel.at(c[0]);
                BranchTree.Chip chip = c[1] == GroupTableModel.COPY_COL ? BranchTree.Chip.COPY
                        : c[1] == GroupTableModel.EXCEL_COL ? BranchTree.Chip.EXCEL : BranchTree.Chip.DUP;
                ui.chip(chip, g, table, e.getX(), e.getY());
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                table.setCursor(Cursor.getPredefinedCursor(cell(e) != null ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            }
        };
        table.addMouseListener(cells);
        table.addMouseMotionListener(cells);
        JPanel groupPanel = new JPanel(new BorderLayout(0, 0));
        groupPanel.add(MainPanel.scroll(table), BorderLayout.CENTER);
        JSplitPane top = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, groupPanel);
        top.setResizeWeight(0.22);
        topSplit = top;
        installTableDrag();

        // bottom: API gốc + roles, single compact Repeater/summary bar, viewers
        Ui.style(results);
        results.setRowSorter(new PinnedOrigRowSorter(resultModel));
        results.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        results.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showResult(selectedResult());
                refreshBar();
            }
        });
        Ui.onDoubleClick(results, this::pushSelectedRoles);
        Ui.onPopup(results, e -> rowMenu().menu().show(e.getComponent(), e.getX(), e.getY()));
        AuditRenderer rr = new AuditRenderer(resultModel, 4, 2, null).numberCols(5, 7, 8).deltaCol(6);
        for (int i = 0; i < results.getColumnCount(); i++) {
            results.getColumnModel().getColumn(i).setCellRenderer(rr);
        }
        Ui.widths(results, 56, 150, 185, 68, 68, 92, 74, 94, 68, 250);
        ColumnMemory.install(results, "results", ui.uiPrefs);
        JPanel resPanel = new JPanel(new BorderLayout());
        resPanel.add(MainPanel.scroll(results), BorderLayout.CENTER);

        for (Pill p : new Pill[] {resOkPill, resInfoPill, resWarnPill, resErrPill}) {
            p.setPadding(1, 6, 1, 6);
        }
        pill.setIcon(Icons.themed(t -> Icons.pair(Icons.folder(t.fg),
                Icons.chevronDown(t.fg, 10), 4)));
        pill.addActionListener(Ui.safe(e -> menus.roles().below(pill)));
        JScrollPane tabsScroll = new JScrollPane(roleTabs, JScrollPane.VERTICAL_SCROLLBAR_NEVER, JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        tabsScroll.setBorder(BorderFactory.createEmptyBorder());
        tabsScroll.setPreferredSize(new Dimension(240, 26));
        tabsScroll.getHorizontalScrollBar().setPreferredSize(new Dimension(0, 6));
        tabsScroll.getHorizontalScrollBar().setUnitIncrement(40);
        JButton sendOne = Ui.solidSend("Gửi tab này", t -> Icons.send(t.send.onSolid()), this::sendCurrentTab);
        JButton composerBtn = Ui.button("Sửa & Gửi", t -> Icons.edit(t.info.text()), () -> {
            ApiGroup cur = currentGroup();
            if (cur != null) {
                RequestComposerDialog.showFloating(panel, engine, cur, selectedResult(), () -> {
                    resultModel.refresh();
                    refreshBar();
                });
            }
        });
        composerBtn.setToolTipText("Mở trình soạn thảo Request để chỉnh sửa Raw HTTP và gửi lại trực tiếp");
        JButton[] repActionRef = new JButton[1];
        JButton repActionBtn = Ui.dropdown("Chặn & gửi lại", t -> Icons.withChevron(Icons.workbench(t.accent.text(), 14), t.fg),
                "Chặn & gửi lại: chặn / hỏi trước / giữ lại khi crawl, cách gửi lại khi ID đã bị xóa, Thử luật", () -> {
                    ApiGroup cur = currentGroup();
                    if (cur != null) {
                        ActionMenus.forApi(panel, engine, cur, selectedResults(), this::afterAction).below(repActionRef[0]);
                    } else {
                        BarButton.drop(menus.gate(), repActionRef[0]);
                    }
                });
        repActionRef[0] = repActionBtn;
        JButton[] barMoreRef = new JButton[1];
        JButton barMore = Ui.dropdown("Thao tác", null, "Mọi việc với API đang xem", () -> {
            menus.detail().below(barMoreRef[0]);
        });
        barMoreRef[0] = barMore;
        JPanel barLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 1));
        barLeft.setOpaque(false);
        JButton collapseInspectorBtn = new JButton();
        collapseInspectorBtn.setIcon(Icons.themed(t -> Icons.chevronUp(t.fg, 12)));
        collapseInspectorBtn.setMargin(new Insets(0, 0, 0, 0));
        collapseInspectorBtn.setPreferredSize(new Dimension(22, 22));
        collapseInspectorBtn.setToolTipText("Thu gọn thanh Request / Response thành 1 đường ngang tối giản");
        collapseInspectorBtn.addActionListener(Ui.safe(e -> setInspectorExpanded(false)));
        barLeft.add(collapseInspectorBtn);
        barLeft.add(pill);
        barLeft.add(resOkPill);
        barLeft.add(resInfoPill);
        barLeft.add(resWarnPill);
        barLeft.add(resErrPill);
        barLeft.add(resMetaLabel);
        JPanel barRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 1));
        barRight.setOpaque(false);
        barRight.add(sendOne);
        barRight.add(composerBtn);
        barRight.add(repActionBtn);
        barRight.add(barMore);

        fullInspectorBar = new JPanel(new BorderLayout(4, 0));
        fullInspectorBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.current().border),
                BorderFactory.createEmptyBorder(2, 4, 2, 4)));
        fullInspectorBar.add(barLeft, BorderLayout.CENTER);
        fullInspectorBar.add(barRight, BorderLayout.EAST);

        // Ultra-slim 24px collapsed Request/Response Inspector bar (default state)
        JButton expandInspectorBtn = new JButton();
        expandInspectorBtn.setIcon(Icons.themed(t -> Icons.chevronRight(t.fg, 12)));
        expandInspectorBtn.setMargin(new Insets(0, 0, 0, 0));
        expandInspectorBtn.setPreferredSize(new Dimension(20, 20));
        expandInspectorBtn.setToolTipText("Mở rộng đầy đủ thanh Request / Response & tab vai trò");
        expandInspectorBtn.addActionListener(Ui.safe(e -> setInspectorExpanded(true)));

        compactSummaryBtn = new JButton("Chưa chọn API") {
            @Override
            public void updateUI() {
                super.updateUI();
                Theme t = Theme.current();
                setFont(t.smallBoldFont);
                setForeground(t.fg);
            }
        };
        compactSummaryBtn.setContentAreaFilled(false);
        compactSummaryBtn.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 6));
        compactSummaryBtn.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        compactSummaryBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        compactSummaryBtn.setToolTipText("Bấm để chọn nhanh vai trò / chuyển API");
        compactSummaryBtn.addActionListener(Ui.safe(e -> menus.roles().below(compactSummaryBtn)));

        compactMiniStats = Ui.muted("");
        compactMiniStats.setFont(Theme.current().smallFont);

        JButton compactSendBtn = Ui.solidSend("Gửi", t -> Icons.send(t.send.onSolid(), 11), this::sendCurrentTab);
        compactSendBtn.setMargin(new Insets(0, 6, 0, 6));
        compactSendBtn.setPreferredSize(new Dimension(Theme.current().scaled(54), 20));
        compactSendBtn.setToolTipText("Gửi lại tab vai trò đang chọn");

        JButton[] compactMoreRef = new JButton[1];
        JButton compactMoreBtn = new JButton();
        compactMoreBtn.setIcon(Icons.themed(t -> Icons.withChevron(Icons.menu(t.fg, 12), t.fg)));
        compactMoreBtn.setMargin(new Insets(0, 4, 0, 4));
        compactMoreBtn.setPreferredSize(new Dimension(Theme.current().scaled(32), 20));
        compactMoreBtn.setToolTipText("Mở menu đầy đủ (Action/ID, Gửi cả API, Repeater, tab vai trò, Khôi phục)");
        compactMoreBtn.addActionListener(Ui.safe(e -> menus.detail().below(compactMoreRef[0])));
        compactMoreRef[0] = compactMoreBtn;

        JPanel compactLeft = new JPanel(new BorderLayout(2, 0));
        compactLeft.setOpaque(false);
        compactLeft.add(expandInspectorBtn, BorderLayout.WEST);
        compactLeft.add(compactSummaryBtn, BorderLayout.CENTER);

        JPanel compactRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        compactRight.setOpaque(false);
        compactRight.add(compactMiniStats);
        compactRight.add(compactSendBtn);
        compactRight.add(compactMoreBtn);

        compactInspectorBar = new JPanel(new BorderLayout(6, 0)) {
            @Override
            public void updateUI() {
                super.updateUI();
                Theme t = Theme.current();
                setBackground(t.surfaceAlt);
                setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, 0, t.border),
                        BorderFactory.createEmptyBorder(1, 4, 1, 4)));
            }
        };
        compactInspectorBar.setOpaque(true);
        compactInspectorBar.setBackground(Theme.current().surfaceAlt);
        compactInspectorBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.current().border),
                BorderFactory.createEmptyBorder(1, 4, 1, 4)));
        compactInspectorBar.setPreferredSize(new Dimension(0, Theme.current().scaled(24)));
        compactInspectorBar.add(compactLeft, BorderLayout.CENTER);
        compactInspectorBar.add(compactRight, BorderLayout.EAST);

        inspectorHostBar = new JPanel(new BorderLayout(0, 0));
        inspectorHostBar.setOpaque(false);

        heldStrip = buildHeldStrip();

        JButton inlineSaveEditBtn = Ui.secondaryBtn("Lưu sửa", Icons::save, this::saveInlineRequestEdit);
        inlineSaveEditBtn.setToolTipText("Lưu nội dung Request vừa chỉnh sửa vào vai trò đang chọn (không gửi ngay)");
        JButton inlineFmtJsonBtn = Ui.secondaryBtn("Format JSON", Icons::codeBraces, this::formatInlineRequestJson);
        inlineFmtJsonBtn.setToolTipText("Định dạng lại phần thân JSON trong khung Request cho dễ đọc");
        JPanel reqHeaderBar = new JPanel(new BorderLayout(6, 0));
        reqHeaderBar.setOpaque(false);
        reqHeaderBar.setBorder(BorderFactory.createEmptyBorder(1, 2, 1, 2));
        reqHeaderBar.add(reqHeader, BorderLayout.CENTER);
        JPanel reqQuickRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 3, 0));
        reqQuickRight.setOpaque(false);
        reqQuickRight.add(inlineSaveEditBtn);
        reqQuickRight.add(inlineFmtJsonBtn);
        reqHeaderBar.add(reqQuickRight, BorderLayout.EAST);

        JPanel reqPanel = new JPanel(new BorderLayout());
        reqPanel.add(reqHeaderBar, BorderLayout.NORTH);
        reqPanel.add(reqViewer.component(), BorderLayout.CENTER);
        JPanel respPanel = new JPanel(new BorderLayout());
        respPanel.add(respHeader, BorderLayout.NORTH);
        respPanel.add(respViewer.component(), BorderLayout.CENTER);
        JSplitPane viewers = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, reqPanel, respPanel);
        viewers.setResizeWeight(0.5);
        JPanel repeaterTop = new JPanel(new BorderLayout(0, 0));
        repeaterTop.setOpaque(false);
        repeaterTop.add(heldStrip, BorderLayout.NORTH);
        repeaterTop.add(inspectorHostBar, BorderLayout.SOUTH);
        JPanel repeater = new JPanel(new BorderLayout(0, 0));
        repeater.add(repeaterTop, BorderLayout.NORTH);
        callTabs = new CallTabs(ui, viewers);
        repeater.add(callTabs, BorderLayout.CENTER);

        // Apply saved (default collapsed) inspector state
        this.inspectorExpanded = UiPrefs.inspectorExpanded(ui.uiPrefs);
        applyInspectorBarState(false);

        JSplitPane detail = new JSplitPane(JSplitPane.VERTICAL_SPLIT, resPanel, repeater);
        detail.setResizeWeight(0.30);
        JSplitPane master = new JSplitPane(JSplitPane.VERTICAL_SPLIT, top, detail);
        master.setResizeWeight(0.55);
        masterSplit = master;
        detailPane = detail;
        panel.add(master, BorderLayout.CENTER);
        restoreLayout();
    }

    // =================================================================== V_7.0 hideable layout
    /** Parts of the API tab that can be hidden to give the table the whole screen. */
    enum Pane { TREE, DETAIL, TOOLBAR }

    static final String KEY_LAYOUT = "tmoc.ui.layout.v7";
    static final String KEY_TREE_SHOW_APIS = "tmoc.ui.tree.showApis.v7";

    boolean paneVisible(Pane p) {
        JComponent c = paneComponent(p);
        return c != null && c.isVisible();
    }

    private JComponent paneComponent(Pane p) {
        return switch (p) {
            case TREE -> leftPane;
            case DETAIL -> detailPane;
            case TOOLBAR -> toolbarPane;
        };
    }

    private JSplitPane paneSplit(Pane p) {
        return switch (p) {
            case TREE -> topSplit;
            case DETAIL -> masterSplit;
            case TOOLBAR -> null;
        };
    }

    void togglePane(Pane p) {
        setPaneVisible(p, !paneVisible(p));
    }

    void setPaneVisible(Pane p, boolean on) {
        setPaneVisible(p, on, true);
    }

    private void setPaneVisible(Pane p, boolean on, boolean persist) {
        JComponent c = paneComponent(p);
        if (c == null || c.isVisible() == on) {
            return;
        }
        JSplitPane sp = paneSplit(p);
        if (sp != null && !on && sp.getDividerLocation() > 0) {
            lastDivider.put(p, sp.getDividerLocation());
        }
        c.setVisible(on);
        if (p == Pane.TOOLBAR && restoreStrip != null) {
            restoreStrip.setVisible(!on);
        }
        if (sp != null && on) {
            Integer loc = lastDivider.get(p);
            if (loc != null && loc > 0) {
                sp.setDividerLocation(loc);
            } else {
                sp.resetToPreferredSizes();
            }
        }
        panel.revalidate();
        panel.repaint();
        if (persist) {
            saveLayout();
        }
    }

    /** Bố cục sẵn: crawl (cây + bảng), analyze (bảng + chi tiết), max (chỉ bảng), all (hiện hết). */
    void applyPreset(String preset) {
        switch (preset) {
            case "crawl" -> {
                setPaneVisible(Pane.TREE, true, false);
                setPaneVisible(Pane.DETAIL, false, false);
                setPaneVisible(Pane.TOOLBAR, true, false);
            }
            case "analyze" -> {
                setPaneVisible(Pane.TREE, false, false);
                setPaneVisible(Pane.DETAIL, true, false);
                setPaneVisible(Pane.TOOLBAR, true, false);
            }
            case "max" -> {
                setPaneVisible(Pane.TREE, false, false);
                setPaneVisible(Pane.DETAIL, false, false);
                setPaneVisible(Pane.TOOLBAR, false, false);
                ui.setHeaderVisible(false);
            }
            default -> {
                setPaneVisible(Pane.TREE, true, false);
                setPaneVisible(Pane.DETAIL, true, false);
                setPaneVisible(Pane.TOOLBAR, true, false);
                ui.setHeaderVisible(true);
            }
        }
        saveLayout();
    }

    /** True when everything but the API table is hidden. */
    boolean maximized() {
        return !paneVisible(Pane.TREE) && !paneVisible(Pane.DETAIL) && !paneVisible(Pane.TOOLBAR) && !ui.headerVisible();
    }

    void toggleMaximized() {
        applyPreset(maximized() ? "all" : "max");
    }

    void saveLayout() {
        ui.uiPrefs.set(KEY_LAYOUT, "tree=" + (paneVisible(Pane.TREE) ? 1 : 0)
                + ";detail=" + (paneVisible(Pane.DETAIL) ? 1 : 0)
                + ";toolbar=" + (paneVisible(Pane.TOOLBAR) ? 1 : 0)
                + ";header=" + (ui.headerVisible() ? 1 : 0));
    }

    private void restoreLayout() {
        String raw = ui.uiPrefs.get(KEY_LAYOUT);
        if (raw == null || raw.isBlank()) {
            return;
        }
        for (String part : raw.split(";")) {
            String[] kv = part.split("=", 2);
            if (kv.length != 2) {
                continue;
            }
            boolean on = !"0".equals(kv[1].trim());
            switch (kv[0].trim()) {
                case "tree" -> setPaneVisible(Pane.TREE, on, false);
                case "detail" -> setPaneVisible(Pane.DETAIL, on, false);
                case "toolbar" -> setPaneVisible(Pane.TOOLBAR, on, false);
                default -> { }
            }
        }
    }

    void setTreeShowsApis(boolean on) {
        tree.setShowApis(on);
        if (treeScroll != null) {
            if (on) {
                TreeColumns.installHeader(tree.tree, treeScroll);
            } else {
                treeScroll.setColumnHeaderView(null);
            }
        }
        ui.uiPrefs.set(KEY_TREE_SHOW_APIS, on ? "1" : "0");
        treeStale = true;
        refreshVisible(true);
    }

    /** Slim strip shown only while the toolbar is hidden, so the layout can always be restored with the mouse. */
    private JPanel buildRestoreStrip() {
        JPanel strip = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        JButton[] ref = new JButton[1];
        JButton layout = Ui.dropdown("Bố cục", t -> Icons.withChevron(Icons.window(t.fg, 12), t.fg),
                "Đang ẩn thanh công cụ, bấm để hiện lại hoặc đổi bố cục (Ctrl+Alt+0 để thoát chế độ Tối đa)",
                () -> layoutMenu().show(ref[0], 0, ref[0].getHeight()));
        ref[0] = layout;
        layout.setMargin(new Insets(0, 4, 0, 4));
        strip.add(layout);
        strip.add(Ui.muted("Ctrl+Alt+0: thoát Tối đa · Ctrl+Alt+1/2/3/H: ẩn/hiện Cây / Chi tiết / Công cụ / Thanh trên"));
        strip.setVisible(false);
        return strip;
    }

    /** Drag API rows from the flat table onto a branch of the tree to move them (Undo toast as before). */
    private void installTableDrag() {
        table.setTransferHandler(new javax.swing.TransferHandler() {
            @Override
            public int getSourceActions(JComponent c) {
                return COPY_OR_MOVE;
            }

            @Override
            protected java.awt.datatransfer.Transferable createTransferable(JComponent c) {
                return BranchTree.transferableFor(selectedGroups());
            }
        });
        if (!java.awt.GraphicsEnvironment.isHeadless()) {
            table.setDragEnabled(true);
        }
    }

    private JPanel buildHeldStrip() {
        heldStripLabel = new JLabel("Chờ duyệt");
        heldStripLabel.setIcon(Icons.themed(t -> Icons.strategyShield(t.danger.text(), 13)));
        heldStripLabel.setIconTextGap(6);

        JButton fwdBtn = Ui.solidSend("Gửi tới site", t -> Icons.send(t.send.onSolid()),
                () -> resolveShownHeld(ProxyInterceptQueue.ResolutionKind.FORWARD));
        JButton draftBtn = Ui.tonalBtn("Lưu nháp", t -> Icons.strategyShield(t.warning.text(), 13), t -> t.warning,
                () -> resolveShownHeld(ProxyInterceptQueue.ResolutionKind.HOLD_AND_SPOOF));
        JButton dropBtn = Ui.dangerBtn("Hủy request", t -> Icons.stop(t.danger.text()),
                () -> resolveShownHeld(ProxyInterceptQueue.ResolutionKind.DROP));
        JButton fmtBtn = Ui.secondaryBtn("Format JSON", Icons::codeBraces, this::formatInlineRequestJson);
        JButton queueBtn = Ui.secondaryBtn("Hàng chờ chi tiết...", Icons::sliders, () -> ProxyInterceptDialog.showFloating(ui));

        JPanel strip = new JPanel(new BorderLayout(8, 0)) {
            @Override
            public void updateUI() {
                super.updateUI();
                Theme t = Theme.current();
                setBackground(t.danger.fill());
                setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(1, 0, 1, 0, t.danger.border()),
                        BorderFactory.createEmptyBorder(3, 8, 3, 6)));
                if (heldStripLabel != null) {
                    heldStripLabel.setFont(t.smallBoldFont);
                    heldStripLabel.setForeground(t.danger.text());
                }
            }
        };
        strip.setOpaque(true);
        strip.setBackground(Theme.current().danger.fill());
        strip.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 1, 0, Theme.current().danger.border()),
                BorderFactory.createEmptyBorder(3, 8, 3, 6)));
        heldStripLabel.setFont(Theme.current().smallBoldFont);
        heldStripLabel.setForeground(Theme.current().danger.text());
        heldStripLabel.setMinimumSize(new Dimension(0, 18));
        strip.add(heldStripLabel, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        actions.setOpaque(false);
        actions.add(fwdBtn);
        actions.add(draftBtn);
        actions.add(dropBtn);
        actions.add(fmtBtn);
        actions.add(queueBtn);
        strip.add(actions, BorderLayout.EAST);
        strip.setVisible(false);
        return strip;
    }

    private void showHeldRequest(ProxyInterceptQueue.PendingRequest pr) {
        shownHeld = pr;
        callTabs.show(pr != null ? null : currentGroup());
        if (pr == null) {
            if (heldStrip != null) {
                heldStrip.setVisible(false);
            }
            return;
        }
        String host = pr.service() != null ? pr.service().hostLabel() : "";
        heldStripLabel.setText("[Chờ duyệt · Chưa gửi] #" + pr.id() + "  " + pr.method() + " "
                + Text.shortPath(pr.path(), 42)
                + (host.isEmpty() ? "" : " (" + host + ")")
                + " · Nhánh: " + pr.branchName());
        heldStripLabel.setToolTipText(pr.reason());
        heldStrip.setVisible(true);
        reqHeader.setText(" Request [Chờ duyệt #" + pr.id() + "], sửa trực tiếp rồi bấm Gửi tới site");
        respHeader.setText(" Response · Chưa gửi tới site");
        reqViewer.show(pr.service(), pr.originalRequest());
        respViewer.show(pr.service(), TreeTab.heldPreviewBytes(pr));
        panel.revalidate();
        panel.repaint();
    }

    private void resolveShownHeld(ProxyInterceptQueue.ResolutionKind kind) {
        ProxyInterceptQueue.PendingRequest pr = shownHeld;
        if (pr == null) {
            return;
        }
        byte[] payload = pr.originalRequest();
        byte[] edited = reqViewer.edited();
        if (edited != null && edited.length > 0) {
            payload = ProxyInterceptDialog.normalizeRawHttpRequest(
                    new String(edited, java.nio.charset.StandardCharsets.ISO_8859_1));
        }
        shownHeld = null;
        heldStrip.setVisible(false);
        // V_12.8: say what really happened (a card left open after the wait ran out used to report a send that never went)
        Engine.HeldRelease r = engine.releaseHeld(pr, kind, payload);
        ui.syncHeader();
        String msg = r != Engine.HeldRelease.RELEASED ? Engine.releaseNote(r, kind, pr) : switch (kind) {
            case FORWARD -> "Đã gửi request #" + pr.id() + " (" + pr.method() + " " + pr.path() + ") lên Server.";
            case HOLD_AND_SPOOF -> "Đã lưu nháp request #" + pr.id() + " vào cây (không gửi đi).";
            case DROP -> "Đã hủy request #" + pr.id() + ".";
            default -> "Đã xử lý request #" + pr.id() + ".";
        };
        ui.flash(msg);
    }

    private void saveInlineRequestEdit() {
        if (shownHeld != null) {
            ui.flash("Request đang ở trạng thái chờ duyệt, hãy bấm 'Gửi tới site' hoặc 'Lưu nháp'.");
            return;
        }
        ApiGroup g = currentGroup();
        RoleResult r = selectedResult();
        if (g == null || r == null) {
            ui.info("Chọn một API / vai trò trước khi lưu chỉnh sửa.");
            return;
        }
        byte[] edited = reqViewer.edited();
        if (edited == null || edited.length == 0) {
            ui.info("Khung Request đang trống.");
            return;
        }
        byte[] wire = ProxyInterceptDialog.normalizeRawHttpRequest(
                new String(edited, java.nio.charset.StandardCharsets.ISO_8859_1));
        engine.setCustomRequest(g, r, wire);
        reqViewer.show(g.service(), wire);
        ui.flash("Đã lưu chỉnh sửa Request cho " + Text.groupId(g.gid()) + " · " + r.roleName());
    }

    private void formatInlineRequestJson() {
        byte[] cur = reqViewer.edited();
        if (cur == null || cur.length == 0) {
            ui.flash("Chọn 1 API / vai trò để hiện Request trước rồi bấm Format JSON.");
            return;
        }
        String raw = new String(cur, java.nio.charset.StandardCharsets.ISO_8859_1);
        String formatted = RequestComposerDialog.formatJsonBodyInRawHttp(raw);
        if (formatted != null) {
            byte[] out = ProxyInterceptDialog.normalizeRawHttpRequest(formatted);
            var svc = shownHeld != null ? shownHeld.service() : (currentGroup() != null ? currentGroup().service() : null);
            reqViewer.show(svc, out);
            ui.flash("Đã format JSON trong khung Request.");
        } else {
            ui.flash("Request này không có body JSON hợp lệ để format.");
        }
    }

    private JPanel actionBar() {
        PageRow bar = new PageRow(ui, () -> ui.send(selectedOrScope()),
                "Gửi tới site các API đang chọn, bằng mọi vai trò đang bật (Ctrl+Enter)", menus::folded);
        barRow = bar;
        BarButton sendMenu = menuButton("Tùy chọn gửi", Icons::sliders, "Chọn vai trò, gửi những gì chưa gửi, hủy hàng đợi", menus::send);
        BarButton gate = menuButton("Chặn và gửi lại", Icons::strategyShield, "Thiết lập chặn, luật, Kho ID, nhật ký chặn", menus::gate);
        BarButton repeater = menuButton("Repeater", Icons::repeater, "Mở request trong Repeater của Burp (Ctrl+R)", menus::repeater);
        BarButton branch = menuButton("Nhánh", Icons::folder, "Thêm nhánh, đặt đích, đổi tên, xóa nhánh, xem tất cả", menus::branch);
        BarButton tools = menuButton("Công cụ", Icons::gear, "Chép STT và đường dẫn, đổi nhánh, xuất file, xóa, trợ giúp", menus::tools);
        BarButton layout = menuButton("Bố cục", Icons::window, "Ẩn, hiện cây, khung chi tiết, thanh công cụ, thanh trên", menus::layout);

        search.setToolTipText("Lọc nhanh theo số API, method, đường dẫn, nhánh, nhãn hoặc STT Excel (Ctrl+F)");
        search.onChange(q -> {
            groupModel.setTextFilter(q);
            updateFilterStrip();
        });
        SearchBox find = new SearchBox(search);
        filterDropdownBtn = menuButton("Lọc: Tất cả", Icons::filter, "Lọc theo trạng thái, nhãn và phạm vi nhánh", menus::filter);

        viewMode.setToolTipText("Bảng hiện tất cả API hay chỉ nhánh đang chọn");
        viewMode.addActionListener(Ui.safe(e -> applyViewMode()));

        // V_16.15: the menus go into "Thao tác" when they have no room, by the real widths
        bar.row.left(find, filterDropdownBtn, filterCount).right(sendMenu, gate, repeater, branch, tools, layout, bar.send, bar.more)
                .foldInto("tools", bar.more, sendMenu, gate, repeater, branch, tools).fold("layout", layout).fold("count", filterCount)
                .squeeze("filter", filterDropdownBtn);
        return bar.panel;
    }

    /** The search field as high as the buttons beside it; it gives way on a narrow window. */
    private static final class SearchBox extends JPanel implements OneRow.Elastic {
        SearchBox(SearchField f) {
            super(new BorderLayout());
            setOpaque(false);
            add(f);
        }

        @Override
        public int leastWidth() {
            return Theme.current().scaled(90);
        }

        @Override
        public int bestWidth() {
            return Theme.current().scaled(200);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(bestWidth(), Theme.current().scaled(Theme.CONTROL));
        }
    }

    JPopupMenu layoutMenu() {
        return menus.layout();
    }

    /** Right click in the table: the picked APIs. */
    ClusterMenu pickedMenu(int x, int y) {
        ui.useSource(table);
        List<ApiGroup> gs = selectedGroups();
        return ApiMenus.forApis(ui, gs.isEmpty() ? listOf(currentGroup()) : gs, new ApiMenus.At(table, x, y, List.of(), this::afterAction));
    }

    /** Right click on role rows: this API with the picked roles. */
    ClusterMenu rowMenu() {
        return ApiMenus.forApis(ui, listOf(currentGroup()), new ApiMenus.At(results, 16, 16, selectedResults(), this::afterAction));
    }

    void afterAction() {
        resultModel.refresh();
        refreshBar();
    }

    boolean roleTabsShown() {
        return expandedTabs;
    }

    void showRoleTabs(boolean on) {
        expandedTabs = on;
        applyInspectorBarState(true);
        refreshBar();
    }

    boolean isLayoutFolded() {
        return barRow.row.folded("layout");
    }

    private static BarButton menuButton(String text, java.util.function.BiFunction<java.awt.Color, Integer, javax.swing.Icon> glyph,
            String tip, java.util.function.Supplier<JPopupMenu> menu) {
        BarButton b = new BarButton(text).glyph(glyph).opens(menu);
        b.setToolTipText(tip);
        return b;
    }

    /** Decides what stands on the bar at this window width, also before it is on screen. */
    void applyResponsiveChrome(int width) {
        barRow.row.fit(width);
    }

    /** The number on the send button and the path in the status bar. */
    void syncPicked() {
        barRow.count(selectedOrScope().size());
        ui.syncPicked();
    }

    boolean isToolbarCompact() {
        return barRow.row.folded("tools");
    }

    boolean isInspectorExpanded() {
        return inspectorExpanded;
    }

    void setInspectorExpanded(boolean expanded) {
        this.inspectorExpanded = expanded;
        UiPrefs.setInspectorExpanded(ui.uiPrefs, expanded);
        applyInspectorBarState(true);
    }

    int inspectorBarHeight() {
        if (inspectorHostBar == null) {
            return 0;
        }
        return inspectorHostBar.getHeight() > 0 ? inspectorHostBar.getHeight() : inspectorHostBar.getPreferredSize().height;
    }

    private void applyInspectorBarState(boolean revalidate) {
        if (inspectorHostBar == null) {
            return;
        }
        inspectorHostBar.removeAll();
        if (inspectorExpanded) {
            inspectorHostBar.add(fullInspectorBar, BorderLayout.NORTH);
            if (expandedTabs) {
                JScrollPane ts = new JScrollPane(roleTabs, JScrollPane.VERTICAL_SCROLLBAR_NEVER, JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
                ts.setBorder(BorderFactory.createEmptyBorder());
                ts.setPreferredSize(new Dimension(240, 26));
                ts.getHorizontalScrollBar().setPreferredSize(new Dimension(0, 6));
                inspectorHostBar.add(ts, BorderLayout.SOUTH);
            }
            reqHeader.setVisible(true);
            respHeader.setVisible(true);
        } else {
            inspectorHostBar.add(compactInspectorBar, BorderLayout.CENTER);
            reqHeader.setVisible(false);
            respHeader.setVisible(false);
        }
        if (revalidate) {
            inspectorHostBar.revalidate();
            inspectorHostBar.repaint();
            panel.revalidate();
            panel.repaint();
        }
    }

    private void initFilterPills() {
        filterAll.setPadding(1, 6, 1, 6);
        filterAll.setToolTipText("Hiển thị tất cả API (bỏ lọc trạng thái)");
        filterAll.onClick(this::clearAuditFilters);

        registerFilterPill(AuditLevel.OK, "Đúng hết", "API mà mọi vai trò cho kết quả đúng mong đợi", t -> t.success, t -> Icons.check(t.success.text(), 11));
        registerFilterPill(AuditLevel.INFO, "Cần xem", "API có vai trò lỗi, bị chặn hoặc nội dung khác nhau", t -> t.warning, t -> Icons.alertMark(t.warning.text(), 11));
        registerFilterPill(AuditLevel.WARN, "Nghi BAC", "API có vai trò nghi lỗi phân quyền", t -> t.critical, t -> Icons.warn(t.critical.text(), 11));
        registerFilterPill(AuditLevel.ERROR, "Lỗi", "API có lỗi server 5xx hoặc lỗi kết nối", t -> t.danger, t -> Icons.error(t.danger.text(), 11));
        registerFilterPill(AuditLevel.NONE, "Chưa gửi", "API chưa gửi bằng vai trò nào", t -> t.neutral, t -> Icons.statusDot(t.dotNone, 9));
        registerFilterPill(AuditLevel.PENDING, "Chờ xác nhận", "API chờ xác nhận chỗ trên Cây", t -> t.pending, t -> Icons.hourglass(t.pending.text(), 10));
    }

    SearchField searchField() {
        return search;
    }

    private void registerFilterPill(AuditLevel lvl, String label, String tip,
                                    java.util.function.Function<Theme, Theme.Token> token,
                                    java.util.function.Function<Theme, javax.swing.Icon> icon) {
        Pill p = new Pill(label, token, icon);
        p.setPadding(1, 7, 1, 7);
        p.setToolTipText(tip);
        p.onClick(() -> toggleAuditFilter(lvl));
        filterPills.put(lvl, p);
    }

    // =================================================================== refresh
    /** The colour strips of the table come from every branch, also while the tree on the left is not shown. */
    private void colours() {
        tree.look().colours(BranchTree.allBranches(engine, engine.groups()));
    }

    void reloadAll() {
        colours();
        groupModel.setAll(engine.groups());
        updateFilterStrip();
        updateResultSummary(currentGroup());
        treeStale = true;
        branchStale = true;
        refreshVisible(true);
    }

    void apply(Changes.Batch b) {
        if (b.structure()) {
            List<ApiGroup> sel = selectedGroups();
            colours();
            selecting = true;
            try {
                groupModel.setAll(engine.groups());
                for (ApiGroup g : sel) {
                    int r = groupModel.rowOf(g);
                    if (r >= 0) {
                        int v = table.convertRowIndexToView(r);
                        table.addRowSelectionInterval(v, v);
                    }
                }
            } finally {
                selecting = false;
            }
            updateFilterStrip();
            treeStale = true;
            branchStale = true;
            if (resultModel.group() != null && engine.group(resultModel.group().gid()) == null) {
                showGroup(null);
            }
        } else if (!b.added().isEmpty()) {
            colours();
            groupModel.addAll(b.added());
            updateFilterStrip();
            treeStale = true;
            branchStale = true;
            if (table.getSelectedRow() < 0 && table.getRowCount() > 0) {
                table.setRowSelectionInterval(0, 0);
            }
        }
        if (!b.dirty().isEmpty()) {
            groupModel.updated(b.dirty());
            treeStale = true;
            branchStale = true;
            ApiGroup cur = resultModel.group();
            if (cur != null && b.dirty().contains(cur)) {
                RoleResult keep = selectedResult();
                resultModel.refresh();
                updateResultSummary(cur);
                if (keep != null && results.getSelectedRow() < 0) {
                    MainPanel.selectRow(results, resultModel.rowOf(keep));
                }
                refreshBar();
                if (keep != null) {
                    showResponse(keep);
                }
                if (shownHeld == null) {
                    callTabs.changed();
                }
            }
        }
    }

    /**
     * Real-time push callback fired directly on the EDT whenever {@link ProxyInterceptQueue} changes.
     * Rebuilds the visible API-tab tree and clears stale held preview bars immediately without waiting for timer tick.
     */
    void onProxyQueueChanged(boolean activeTab) {
        List<ProxyInterceptQueue.PendingRequest> pending = engine.proxyQueue().pending();
        int curCount = pending.size();
        boolean grew = curCount > lastKnownHeldCount;
        lastKnownHeldCount = curCount;

        if (shownHeld != null) {
            long id = shownHeld.id();
            boolean stillPending = pending.stream().anyMatch(p -> p.id() == id);
            if (!stillPending) {
                showHeldRequest(null);
            }
        }

        treeStale = true;
        branchStale = true;
        if (tree.tree.isShowing() || activeTab) {
            treeStale = false;
            tree.rebuild(engine.config().showGhosts);
            if (grew && shownHeld == null && !pending.isEmpty()) {
                tree.revealHeldNode(pending.get(pending.size() - 1).id());
            }
            tree.tree.revalidate();
            tree.tree.repaint();
        }
        if (branchTable.isShowing()) {
            branchStale = false;
            branchModel.reload();
        }
    }

    void refreshVisible(boolean force) {
        if (treeStale && tree.tree.isShowing()) {
            treeStale = false;
            tree.rebuild(engine.config().showGhosts);
        }
        if (branchStale && branchTable.isShowing()) {
            branchStale = false;
            branchModel.reload();
        }
        if (force || treeStale) {
            List<String> paths = new ArrayList<>(engine.knownPaths());
            if (paths.size() != pathEditor.getItemCount()) {
                pathEditor.removeAllItems();
                for (String p : paths) {
                    pathEditor.addItem(p);
                }
            }
        }
    }

    // =================================================================== selection
    List<ApiGroup> selectedGroups() {
        List<ApiGroup> out = new ArrayList<>();
        for (int v : table.getSelectedRows()) {
            ApiGroup g = groupModel.at(table.convertRowIndexToModel(v));
            if (g != null) {
                out.add(g);
            }
        }
        return out;
    }

    List<ApiGroup> selectedOrScope() {
        List<ApiGroup> s = selectedGroups();
        return !s.isEmpty() ? s : ui.scope().groups();
    }

    Branch selectedBranchRow() {
        int v = branchTable.getSelectedRow();
        return v < 0 ? null : branchModel.at(branchTable.convertRowIndexToModel(v));
    }

    ApiGroup currentGroup() {
        return resultModel.group();
    }

    RoleResult selectedResult() {
        int v = results.getSelectedRow();
        return v < 0 ? null : resultModel.at(results.convertRowIndexToModel(v));
    }

    List<RoleResult> selectedResults() {
        List<RoleResult> out = new ArrayList<>();
        for (int v : results.getSelectedRows()) {
            out.add(resultModel.at(results.convertRowIndexToModel(v)));
        }
        return out;
    }

    void select(ApiGroup g, RoleResult r) {
        if (groupModel.rowOf(g) < 0) {
            if (focusPath != null) {
                clearFocusBranch();
            }
            groupModel.setBranchFilter(null);
            groupModel.setTagFilter(null);
            groupModel.setMachineFilter(null);
            clearAuditFilters();
            viewMode.setSelectedIndex(0);
        }
        MainPanel.selectRow(table, groupModel.rowOf(g));
        if (r != null) {
            MainPanel.selectRow(results, resultModel.rowOf(r));
        }
    }

    void selectBranch(String branchPath) {
        if (branchPath == null || branchPath.isBlank()) {
            return;
        }
        leftTabs.setSelectedIndex(0);
        if (focusPath != null && !Hierarchy.matchesPrefix(branchPath, focusPath)) {
            clearFocusBranch();
        }
        if (treeStale) {
            treeStale = false;
            tree.rebuild(engine.config().showGhosts);
        }
        tree.selectBranchPath(branchPath);
        if (focusPath == null && viewMode.getSelectedIndex() == 1) {
            groupModel.setBranchFilter(branchPath);
            updateFilterStrip();
        }
    }

    void showGroup(ApiGroup g) {
        if (g != null) {
            ui.project.setDoing(g);
        }
        if (g != resultModel.group()) {
            resultModel.setGroup(g);
            if (resultModel.getRowCount() > 0) {
                results.setRowSelectionInterval(0, 0);
            } else {
                showResult(null);
            }
        }
        updateResultSummary(g);
        refreshBar();
    }

    private void updateResultSummary(ApiGroup g) {
        if (g == null) {
            resOkPill.setText("OK 0");
            resInfoPill.setText("Lệch 0");
            resWarnPill.setText("Bypass 0");
            resErrPill.setText("Lỗi 0");
            resMetaLabel.setText("Chưa chọn API");
            return;
        }
        int ok = 0;
        int info = 0;
        int warn = 0;
        int err = 0;
        for (RoleResult r : g.results()) {
            if (ResultState.ERROR.equals(r.state()) || (r.status() != null && r.status() >= 500)) {
                err++;
            } else {
                AuditLevel lvl = Audit.level(g, r);
                if (lvl == AuditLevel.WARN) {
                    warn++;
                } else if (lvl == AuditLevel.OK) {
                    ok++;
                } else if (lvl == AuditLevel.INFO || lvl == AuditLevel.REDIRECT) {
                    info++;
                }
            }
        }
        resOkPill.setText("OK " + ok);
        resInfoPill.setText("Lệch " + info);
        resWarnPill.setText("Bypass " + warn);
        resErrPill.setText("Lỗi " + err);
        resMetaLabel.setText(Text.groupId(g.gid()) + " · " + BranchTree.rolesLabel(g));
    }

    void filterPending() {
        selectSingleFilter(AuditLevel.PENDING);
    }

    void filterLevel(AuditLevel lvl) {
        if (lvl == null) {
            clearAuditFilters();
        } else {
            selectSingleFilter(lvl);
        }
    }

    void toggleAuditFilter(AuditLevel lvl) {
        if (lvl == null) {
            clearAuditFilters();
            return;
        }
        if (!activeFilters.add(lvl)) {
            activeFilters.remove(lvl);
        }
        applyFilters();
    }

    void clearAuditFilters() {
        activeFilters.clear();
        applyFilters();
    }

    private void selectSingleFilter(AuditLevel lvl) {
        activeFilters.clear();
        if (lvl != null) {
            activeFilters.add(lvl);
        }
        applyFilters();
    }

    Set<AuditLevel> activeAuditFilters() {
        return Collections.unmodifiableSet(EnumSet.copyOf(activeFilters));
    }

    private void applyFilters() {
        groupModel.setAuditFilters(activeFilters);
        updateFilterStrip();
    }

    void setFocusBranch(String path, boolean recursive) {
        String clean = path == null || path.isBlank() ? null : Hierarchy.normalize(path);
        if (clean == null) {
            clearFocusBranch();
            return;
        }
        focusPath = clean;
        focusRecursive = recursive;
        tree.setFocus(clean, recursive);
        groupModel.setBranchFilter(clean, !recursive);
        work.sync();
        updateFilterStrip();
        ui.flash("Chỉ hiện nhánh: " + clean + (recursive ? " (kèm nhánh con)" : " (không kèm nhánh con)"));
    }

    void clearFocusBranch() {
        if (focusPath == null && tree.focusPath() == null) {
            return;
        }
        focusPath = null;
        focusRecursive = false;
        tree.clearFocus();
        if (viewMode.getSelectedIndex() == 0) {
            groupModel.setBranchFilter(null, false);
        } else {
            groupModel.setBranchFilter(ui.selectedBranch(), false);
        }
        work.sync();
        updateFilterStrip();
    }

    String focusPath() {
        return focusPath;
    }

    boolean focusRecursive() {
        return focusRecursive;
    }

    void filterMachine(String id) {
        groupModel.setMachineFilter(id);
        updateFilterStrip();
    }

    void updateFilterStrip() {
        filterAll.setActive(activeFilters.isEmpty());
        for (Map.Entry<AuditLevel, Pill> en : filterPills.entrySet()) {
            en.getValue().setActive(activeFilters.contains(en.getKey()));
        }
        if (filterDropdownBtn != null) {
            List<String> parts = new ArrayList<>();
            if (!activeFilters.isEmpty()) {
                parts.add(activeFilters.size() + " trạng thái");
            }
            String tf = groupModel.tagFilter();
            if (tf != null) {
                parts.add(GroupTableModel.TAG_FILTER_SUSPECTED.equals(tf) ? "Nhãn: có thể là Tải lại" : "Nhãn: " + tf);
            }
            if (groupModel.machineFilter() != null) {
                parts.add("Làm ở " + engine.machineName(groupModel.machineFilter()));
            }
            if (focusPath != null) {
                parts.add("Một nhánh");
            } else if (viewMode.getSelectedIndex() == 1) {
                parts.add("Theo Nhánh");
            }
            filterDropdownBtn.setText(parts.isEmpty() ? "Lọc: Tất cả" : "Lọc: " + String.join(" · ", parts));
        }
        int shown = groupModel.getRowCount();
        int total = groupModel.total();
        filterCount.setText(shown == total ? total + " API" : shown + " / " + total + " API");
    }

    void showAll() {
        if (focusPath != null) {
            clearFocusBranch();
        }
        viewMode.setSelectedIndex(0);
        groupModel.setBranchFilter(null);
        groupModel.setTagFilter(null);
        groupModel.setMachineFilter(null);
        branchTable.clearSelection();
        updateFilterStrip();
    }

    private void applyViewMode() {
        if (focusPath != null) {
            return;
        }
        if (viewMode.getSelectedIndex() == 0) {
            groupModel.setBranchFilter(null);
        } else {
            groupModel.setBranchFilter(ui.selectedBranch());
        }
        updateFilterStrip();
    }

    /** RowSorter wrapping {@link TableRowSorter} so model row 0 (API gốc) always stays pinned at view row 0. */
    private static final class PinnedOrigRowSorter extends RowSorter<ResultTableModel> {
        private final TableRowSorter<ResultTableModel> delegate;
        private int origView;

        PinnedOrigRowSorter(ResultTableModel model) {
            this.delegate = new TableRowSorter<>(model);
            this.delegate.addRowSorterListener(new RowSorterListener() {
                @Override
                public void sorterChanged(RowSorterEvent e) {
                    recomputeOrig();
                    if (e.getType() == RowSorterEvent.Type.SORT_ORDER_CHANGED) {
                        fireSortOrderChanged();
                    } else {
                        fireRowSorterChanged(null);
                    }
                }
            });
            recomputeOrig();
        }

        private void recomputeOrig() {
            int n = delegate.getViewRowCount();
            origView = n > 0 ? delegate.convertRowIndexToView(0) : -1;
        }

        private boolean hasActiveSort() {
            for (SortKey k : delegate.getSortKeys()) {
                if (k.getSortOrder() != SortOrder.UNSORTED) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public ResultTableModel getModel() {
            return delegate.getModel();
        }

        @Override
        public void toggleSortOrder(int column) {
            delegate.toggleSortOrder(column);
        }

        @Override
        public int convertRowIndexToModel(int index) {
            if (index <= 0 || !hasActiveSort() || origView < 0) {
                return delegate.getViewRowCount() > 0 && index == 0 ? 0 : index;
            }
            int dv = index - 1 < origView ? index - 1 : index;
            return delegate.convertRowIndexToModel(dv);
        }

        @Override
        public int convertRowIndexToView(int index) {
            if (index <= 0 || !hasActiveSort() || origView < 0) {
                return index;
            }
            int dv = delegate.convertRowIndexToView(index);
            if (dv < 0) {
                return dv;
            }
            return dv < origView ? dv + 1 : dv;
        }

        @Override
        public void setSortKeys(List<? extends SortKey> keys) {
            delegate.setSortKeys(keys);
        }

        @Override
        public List<? extends SortKey> getSortKeys() {
            return delegate.getSortKeys();
        }

        @Override
        public int getViewRowCount() {
            return delegate.getViewRowCount();
        }

        @Override
        public int getModelRowCount() {
            return delegate.getModelRowCount();
        }

        @Override
        public void modelStructureChanged() {
            delegate.modelStructureChanged();
            recomputeOrig();
        }

        @Override
        public void allRowsChanged() {
            delegate.allRowsChanged();
            recomputeOrig();
        }

        @Override
        public void rowsInserted(int firstRow, int endRow) {
            delegate.rowsInserted(firstRow, endRow);
            recomputeOrig();
        }

        @Override
        public void rowsDeleted(int firstRow, int endRow) {
            delegate.rowsDeleted(firstRow, endRow);
            recomputeOrig();
        }

        @Override
        public void rowsUpdated(int firstRow, int endRow) {
            delegate.rowsUpdated(firstRow, endRow);
            recomputeOrig();
        }

        @Override
        public void rowsUpdated(int firstRow, int endRow, int column) {
            delegate.rowsUpdated(firstRow, endRow, column);
            recomputeOrig();
        }
    }

    private void onTreeSelected() {
        if (tree.restoring()) {
            return;
        }
        ui.useSource(tree);
        work.selectionChanged();
        syncPicked();
        if (tree.selectionCount() > 1) {
            ui.flash("Đang chọn " + tree.selectionCount() + " mục trong cây = " + tree.selectedGroups().size()
                    + " API (Ctrl / Shift + click để thêm bớt)");
        }
        Node n = tree.selectedNode();
        if (n == null) {
            return;
        }
        switch (n.kind) {
            case ROOT -> {
                showHeldRequest(null);
                if (focusPath == null && viewMode.getSelectedIndex() == 1) {
                    groupModel.setBranchFilter(null);
                }
            }
            case FOLDER -> {
                showHeldRequest(null);
                String p = n.branch();
                if (focusPath == null && viewMode.getSelectedIndex() == 1) {
                    groupModel.setBranchFilter(p);
                }
            }
            case CLUSTER -> {
                showHeldRequest(null);
            }
            case HELD_PENDING -> {
                ProxyInterceptQueue.PendingRequest pr = BranchTree.heldOf(n);
                if (pr != null) {
                    showHeldRequest(pr);
                    ui.useSource(tree);
                }
            }
            default -> {
                showHeldRequest(null);
                ApiGroup g = BranchTree.groupOf(n);
                if (g != null) {
                    selecting = true;
                    try {
                        select(g, null);
                    } finally {
                        selecting = false;
                    }
                    showGroup(g);
                    if (n.payload instanceof Object[] arr && arr.length > 1 && arr[1] instanceof RoleResult r) {
                        MainPanel.selectRow(results, resultModel.rowOf(r));
                    }
                    ui.useSource(tree);
                }
            }
        }
    }

    private void onBranchRowSelected() {
        Branch b = selectedBranchRow();
        ui.useSource(branchTable);
        if (b == null) {
            if (branchTable.getSelectedRow() == 0) {
                groupModel.setBranchFilter(null);
            }
            return;
        }
        groupModel.setBranchFilter(b.name());
    }

    void sendBranchSelection() {
        MainPanel.Scope s = ui.scope();
        if (s.groups().isEmpty()) {
            ui.info("Chọn một nhánh trong cây hoặc bảng nhánh trước.");
            return;
        }
        ui.send(s.groups());
    }

    // =================================================================== viewers + grouped repeater
    private void showResult(RoleResult r) {
        showHeldRequest(null);
        ApiGroup g = currentGroup();
        if (g == null || r == null) {
            reqHeader.setText(" Request");
            respHeader.setText(" Response");
            reqViewer.show(null, new byte[0]);
            respViewer.show(null, new byte[0]);
            return;
        }
        reqHeader.setText(" Request · " + (g.bare() ? Engine.NO_REQUEST : Text.groupId(g.gid()) + " · " + r.roleName()));
        reqViewer.show(g.service(), engine.shownRequestOf(g, r));
        showResponse(r);
    }

    private void showResponse(RoleResult r) {
        ApiGroup g = currentGroup();
        if (g == null) {
            return;
        }
        Object st = r.status() != null ? r.status() : r.state();
        respHeader.setText(" Response · " + r.roleName() + " · Status: " + st + " · Length: " + (r.length() != null ? r.length() : "-"));
        respViewer.show(g.service(), engine.responseOf(g, r));
    }

    private void sendCurrentTab() {
        ApiGroup g = currentGroup();
        RoleResult r = selectedResult();
        if (g == null || r == null) {
            ui.info("Chọn một API trước.");
            return;
        }
        if (!SiteSend.ok(panel, List.of(g), 1)) {
            return;
        }
        byte[] edited = reqViewer.edited();
        if (edited != null && edited.length > 0) {
            engine.setCustomRequest(g, r, edited);
        }
        engine.replay(g, List.of(r));
    }

    void resetRequest() {
        ApiGroup g = currentGroup();
        RoleResult r = selectedResult();
        if (g != null && r != null && r.original() && g.originalEdited()) {
            if (ui.confirmDialog("Khôi phục request lúc bắt cho " + Text.apiLabel(g.gid())
                    + "?\nBản đã sửa của tài khoản crawl sẽ bị thay bằng bản lúc bắt.")) {
                engine.restoreCapturedRequest(g);
                showResult(r);
                ui.flash("Đã khôi phục request lúc bắt của " + Text.apiLabel(g.gid()) + ".");
            }
        } else if (g != null && r != null) {
            engine.setCustomRequest(g, r, null);
            showResult(r);
            ui.flash("Đã khôi phục request ban đầu của " + r.roleName() + ".");
        } else {
            ui.flash("Chọn 1 API và 1 vai trò trước rồi bấm Khôi phục.");
        }
    }

    void pushSelectedRoles() {
        ApiGroup g = currentGroup();
        List<RoleResult> rs = selectedResults();
        if (g == null || rs.isEmpty()) {
            return;
        }
        engine.toRepeater(g, rs, false);
    }

    void refreshBar() {
        syncPicked();
        ApiGroup g = currentGroup();
        roleTabs.removeAll();
        if (g == null) {
            pill.setText("Chưa chọn API");
            if (compactSummaryBtn != null) {
                compactSummaryBtn.setText("Chưa chọn API. Bấm biểu tượng mũi tên để mở rộng");
            }
            if (compactMiniStats != null) {
                compactMiniStats.setText("");
            }
        } else {
            List<RoleResult> entries = g.entries();
            RoleResult cur = selectedResult();
            pill.setText(Text.groupId(g.gid()) + ": " + g.method() + " " + Text.shortPath(g.path(), 26) + " (" + entries.size() + ")");
            if (compactSummaryBtn != null) {
                String curRole = cur == null ? "" : (" · " + (cur.original() ? "Gốc" : cur.roleName())
                        + (cur.status() != null ? " [" + cur.status() + "]" : ""));
                compactSummaryBtn.setText(Text.groupId(g.gid()) + " · " + g.method() + " " + Text.shortPath(g.path(), 34) + curRole);
            }
            if (compactMiniStats != null) {
                compactMiniStats.setText(resOkPill.getText() + " · " + resInfoPill.getText()
                        + (resWarnPill.getText().endsWith(" 0") ? "" : " · " + resWarnPill.getText())
                        + (resErrPill.getText().endsWith(" 0") ? "" : " · " + resErrPill.getText()));
            }
            if (expandedTabs) {
                Theme th = Theme.current();
                for (RoleResult r : entries) {
                    String lbl = (r.original() ? "Gốc" : r.roleName()) + (r.status() != null ? " (" + r.status() + ")" : "");
                    JButton b = new JButton(lbl);
                    b.setMargin(new Insets(2, 7, 2, 7));
                    b.setFont(r == cur ? th.smallBoldFont : th.smallFont);
                    AuditLevel lvl = Audit.level(g, r);
                    if (r == cur) {
                        b.setBackground(th.critical.solidFill());
                        b.setForeground(th.critical.onSolid());
                    } else if (r.original()) {
                        b.setBackground(th.orig.fillStrong());
                        b.setForeground(th.orig.text());
                    } else if (th.tinted(lvl)) {
                        Theme.Token tok = th.audit(lvl);
                        b.setBackground(tok.fill());
                        b.setForeground(tok.text());
                    }
                    if (r.original()) {
                        Color pinCol = r == cur ? th.critical.onSolid() : th.orig.text();
                        b.setIcon(Icons.pin(pinCol, 12));
                    }
                    b.addActionListener(Ui.safe(e -> MainPanel.selectRow(results, resultModel.rowOf(r))));
                    roleTabs.add(b);
                }
            }
        }
        roleTabs.revalidate();
        roleTabs.repaint();
    }

    // =================================================================== menus
    private static MouseAdapter popup(javax.swing.JTree t, java.util.function.Consumer<MouseEvent> show) {
        return new MouseAdapter() {
            private void trigger(MouseEvent e) {
                if (e.isPopupTrigger() || (SwingUtilities.isRightMouseButton(e) && e.getID() == MouseEvent.MOUSE_PRESSED)) {
                    int row = t.getClosestRowForLocation(e.getX(), e.getY());
                    if (row >= 0 && !t.isRowSelected(row)) {
                        t.setSelectionRow(row);
                    }
                    show.accept(e);
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                trigger(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    trigger(e);
                }
            }
        };
    }

    static MouseAdapter treePopup(javax.swing.JTree t, java.util.function.Consumer<MouseEvent> show) {
        return popup(t, show);
    }

    private void treePopup(MouseEvent e) {
        ui.useSource(tree);
        TreeMenus.show(ui, tree, e.getComponent(), e.getX(), e.getY());
    }

    void showOriginal() {
        if (currentGroup() != null) {
            results.setRowSelectionInterval(0, 0);
        }
    }

    /** V_16.16 */
    void numbersChanged() {
        if (groupModel.getRowCount() > 0) {
            groupModel.fireTableRowsUpdated(0, groupModel.getRowCount() - 1);
        }
    }

    private String excelTip(ApiGroup g) {
        if (g == null) {
            return null;
        }
        if (!engine.numbers().ofList(g)) {
            return engine.numbers().about(g);
        }
        return "Bấm để mở dòng STT " + g.target().sttText() + " trên Danh sách API (" + g.target().methodLabel() + " "
                + g.target().path() + ") · đã gặp " + engine.hits().count(g.target()) + " lần";
    }

    /** Moves the given model columns to the front, in that order; the remaining columns keep their order. */
    static void applyViewOrder(TableColumnModel cm, int... modelOrder) {
        int pos = 0;
        for (int mi : modelOrder) {
            for (int v = pos; v < cm.getColumnCount(); v++) {
                if (cm.getColumn(v).getModelIndex() == mi) {
                    if (v != pos) {
                        cm.moveColumn(v, pos);
                    }
                    pos++;
                    break;
                }
            }
        }
    }

    static List<ApiGroup> listOf(ApiGroup g) {
        return g == null ? List.of() : List.of(g);
    }
}
