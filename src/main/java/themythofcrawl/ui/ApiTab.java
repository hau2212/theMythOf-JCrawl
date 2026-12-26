package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableColumnModel;
import javax.swing.table.TableRowSorter;

import themythofcrawl.app.ApiNumbers;
import themythofcrawl.app.Changes;
import themythofcrawl.app.Engine;
import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.core.Text;
import themythofcrawl.core.WorkScope;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.theme.Theme;

/**
 * Thu thập > Bảng API. V_16.21: a click on a branch of the tree filters the table, the chips and the search field filter further, and what
 * is known about the API that is picked stands below. Nothing is picked before the user picks it: "Gửi" and "Thao tác" are about what is
 * picked and nothing else. EDT.
 */
final class ApiTab {
    static final String API_COLUMNS_ID = "api.v21";
    static final String KEY_LAYOUT = "tmoc.ui.layout.v7";
    static final String KEY_TREE_SHOW_APIS = "tmoc.ui.tree.showApis.v7";
    private static final String KEY_TREE_WIDTH = "tmoc.ui.api.tree.w";

    enum Pane { TREE, DETAIL, TOOLBAR }

    final JPanel panel = new JPanel(new BorderLayout());
    final PageRow barRow;
    final OneRow filters = new OneRow(Theme.BAR_PAGE), where = new OneRow(36);
    final SearchField search = new SearchField("Tìm số API, path, host", 22);
    final ApiChips chips = new ApiChips(() -> setKind(this.chips.on()));
    final BarButton filter = new BarButton("Lọc").glyph(Icons::filter), layout = new BarButton("Bố cục").glyph(Icons::window),
            columns = new BarButton("Cột").glyph(Icons::sliders);
    final JCheckBox subs = new JCheckBox("Kèm nhánh con", true);
    final LinkButton everything = new LinkButton("Xem cả 0 API", this::showAll);
    final BranchTree tree;
    final GroupTableModel groupModel;
    final JTable table;
    final ApiPane pane;
    final ApiTabMenus menus;
    final MarkDialogs.Strip markStrip;
    final EmptyState empty = new EmptyState(t -> Icons.api(t.muted, 28), " ", " ");
    final JButton emptyMain = Ui.tall(Ui.solidPrimary("Bỏ lọc", null, () -> this.emptyRun.run()));

    private final MainPanel ui;
    private final Engine engine;
    private final ColumnMemory memory;
    private final SideSplit lower;
    private final JSplitPane topSplit;
    private final JPanel leftPane = new JPanel(new BorderLayout());
    private final JComponent toolbarPane, wherePane;
    private final JScrollPane treeScroll;
    private final JLabel whereName;
    private final JLabel whereWord = new JLabel("Đang xem nhánh");
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    private final JComboBox<String> pathEditor = new JComboBox<>();
    private final Timer typing = new Timer(140, e -> type());
    private Runnable emptyRun = () -> { };
    /** The width when the tree was given its part of it, and how much that was. */
    private int divided, put;
    private int heldBefore;
    private boolean treeStale = true, wordsStale = true, selecting;
    /** Set while the filter changes the tree, so that the tree does not change the filter. */
    private boolean arranging;

    ApiTab(MainPanel ui) {
        this.ui = ui;
        this.engine = ui.engine;
        menus = new ApiTabMenus(this, ui);
        markStrip = new MarkDialogs.Strip(ui);
        typing.setRepeats(false);
        tree = new BranchTree(engine);
        groupModel = new GroupTableModel(engine, g -> engine.hits().count(g.target()));
        groupModel.setLook(tree.look());
        groupModel.times(ui.burpHistory::times);
        groupModel.editStt((g, text) -> SttDialog.typed(ui, g, text));

        // the two bars
        barRow = new PageRow(ui, () -> ui.send(selectedGroups()), "Gửi tới site các API đang chọn, bằng mọi vai trò đang bật", () -> menus.page());
        CrawlRoleButton role = new CrawlRoleButton(ui, true), roleShort = new CrawlRoleButton(ui, false);
        BarButton export = new BarButton("Xuất").glyph(Icons::export).opens(() -> menus.export());
        export.setToolTipText("Xuất Excel, báo cáo hoặc ma trận");
        barRow.row.right(role, roleShort, export, barRow.send, barRow.more)
                .fold("export", export).foldInto("role", roleShort, role).fold("roleShort", roleShort);
        search.setToolTipText("Tìm số API, đường dẫn, nhánh, STT, nhãn (Ctrl+F)");
        search.setPreferredSize(new Dimension(Theme.current().scaled(230), Theme.current().scaled(Theme.CONTROL)));
        search.onChange(q -> typing.restart());
        filter.setToolTipText("Lọc theo nhãn, theo máy đã làm");
        filter.opens(() -> menus.filter());
        layout.setToolTipText("Ẩn hiện cây, khung chi tiết, các thanh; bố cục có sẵn");
        layout.opens(() -> menus.layout());
        columns.setToolTipText("Chọn cột hiện trong bảng");
        columns.opens(() -> menus.columns());
        filters.left(search).squeeze("words", layout, columns);
        chips.put(filters);
        filters.left(filter).right(layout, columns).squeeze("filter", filter);
        toolbarPane = ListPage.framed(filters, t -> t.surface);

        // the tree on the left: which branch the table shows
        tree.onMove(ui::moveViaDragDrop);
        tree.onChip((c, g, t, x, y) -> ui.chip(c, g, t, x, y));
        tree.tree.addTreeSelectionListener(e -> onTreeSelected());
        tree.tree.addMouseListener(treePopup(tree.tree, e -> {
            ui.useSource(tree);
            TreeMenus.show(ui, tree, e.getComponent(), e.getX(), e.getY());
        }));
        Ui.key(tree.tree, "ctrl shift C", () -> {
            ui.useSource(tree);
            ui.copy(ui.scope().groups());
        });
        Ui.key(tree.tree, "ESCAPE", this::showAll);
        TreeColumns.enable(tree.tree);
        treeScroll = MainPanel.scroll(tree.tree);
        treeScroll.setBorder(BorderFactory.createEmptyBorder());
        leftPane.add(treeScroll);
        leftPane.setMinimumSize(new Dimension(Theme.current().scaled(150), 0));

        // the table
        table = new ThemedTable(groupModel) {
            private static final long serialVersionUID = 1L;

            @Override
            public String getToolTipText(MouseEvent e) {
                return cells == null ? null : cells.tip(this, e);
            }
        };
        cells = new ApiCells(groupModel, g -> t -> {
            Theme.Token k = tree.look().tokenOf(t, g.branch());
            return k == null ? t.slate : k;
        });
        memory = columns();
        editors();
        listen();

        whereName = new Name();
        subs.setOpaque(false);
        subs.setToolTipText("Hiện cả API của các nhánh nằm dưới nhánh này");
        subs.addActionListener(Ui.safe(e -> keeping(() -> groupModel.setBranches(groupModel.branches(), !subs.isSelected()))));
        everything.setToolTipText("Bỏ lọc nhánh (Esc trong cây)");
        where.left(whereWord).middle(whereName).right(everything, subs).fold("subs", subs);
        wherePane = ListPage.framed(where, t -> t.surface);
        wherePane.setVisible(false);
        JScrollPane s = MainPanel.scroll(table);
        s.setBorder(BorderFactory.createEmptyBorder());
        JPanel box = new JPanel(new GridBagLayout());
        JPanel stack = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        stack.setOpaque(false);
        stack.add(empty, BorderLayout.CENTER);
        emptyMain.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        JPanel cta = Ui.flow(FlowLayout.CENTER, emptyMain);
        cta.setOpaque(false);
        stack.add(cta, BorderLayout.SOUTH);
        box.add(stack);
        middle.add(s, "table");
        middle.add(box, "empty");
        JPanel main = new JPanel(new BorderLayout());
        main.add(wherePane, BorderLayout.NORTH);
        main.add(middle, BorderLayout.CENTER);
        main.setMinimumSize(new Dimension(Theme.current().scaled(200), Theme.current().scaled(90)));

        pane = new ApiPane(ui, () -> setPaneVisible(Pane.DETAIL, false));
        lower = new SideSplit(ui.uiPrefs, "tmoc.ui.api.", main, pane.panel, true);
        topSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPane, lower.split);
        topSplit.setBorder(BorderFactory.createEmptyBorder());
        topSplit.setDividerSize(6);
        topSplit.setResizeWeight(0);
        topSplit.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                divide();
            }
        });
        leftPane.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                int w = leftPane.getWidth();
                if (leftPane.isVisible() && w > 0 && topSplit.getWidth() == divided && w != put && topSplit.getDividerLocation() == w) {
                    put = w;
                    ui.uiPrefs.set(KEY_TREE_WIDTH, String.valueOf(Math.round(w / Theme.current().scale)));
                }
            }
        });
        JPanel north = new JPanel(new BorderLayout());
        north.add(barRow.panel, BorderLayout.NORTH);
        north.add(toolbarPane, BorderLayout.CENTER);
        north.add(markStrip, BorderLayout.SOUTH);
        panel.add(north, BorderLayout.NORTH);
        panel.add(topSplit, BorderLayout.CENTER);
        tree.filterLook("1".equals(ui.uiPrefs.get(KEY_TREE_SHOW_APIS)));
        restoreLayout();
        words();
    }

    private final ApiCells cells;

    /** The branch that is looked at; its end is what tells it apart, so it is cut in the middle by the words themselves. */
    private static final class Name extends JLabel implements OneRow.Elastic {
        private static final long serialVersionUID = 1L;

        @Override
        public void updateUI() {
            super.updateUI();
            setFont(Theme.current().boldFont);
            setForeground(Theme.current().fg);
        }

        @Override
        public int leastWidth() {
            return Theme.current().scaled(60);
        }

        @Override
        public int bestWidth() {
            return getPreferredSize().width;
        }
    }

    // =================================================================== the table
    private ColumnMemory columns() {
        Ui.style(table);
        table.setRowHeight(Theme.current().scaled(30));
        table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        table.setFillsViewportHeight(true);
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        table.setAutoCreateRowSorter(true);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.getAccessibleContext().setAccessibleName("Các API");
        ((ThemedTable) table).setExtensionHeaderRenderer(new ApiCells.Top());
        TableRowSorter<?> sorter = (TableRowSorter<?>) table.getRowSorter();
        sorter.setComparator(GroupTableModel.EXCEL_COL, ApiNumbers.ORDER);
        Theme t = Theme.current();
        TableColumnModel cm = table.getColumnModel();
        ApiCells.Paint paint = cells.new Paint();
        for (ApiCells.Col c : ApiCells.COLUMNS) {
            TableColumn col = cm.getColumn(c.model());              // still in the order of the model
            col.setCellRenderer(paint);
            col.setMinWidth(t.scaled(c.least()));
            if (c.most() > 0) {
                col.setMaxWidth(t.scaled(c.most()));
            }
            col.setPreferredWidth(t.scaled(c.width()));
        }
        applyViewOrder(cm, ApiCells.COLUMNS.stream().mapToInt(ApiCells.Col::model).toArray());
        ColumnMemory m = ColumnMemory.install(table, API_COLUMNS_ID, ui.uiPrefs, ApiCells.HIDDEN);
        m.menu(() -> menus.columns());
        m.onReset(this::autoColumns);
        table.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                autoColumns();
            }
        });
        return m;
    }

    ColumnMemory memory() {
        return memory;
    }

    /** The columns that come by themselves: only while they say something, and the branch only where there is room for it. */
    private void autoColumns() {
        if (memory == null) {
            return;
        }
        memory.auto(GroupTableModel.HOST_COL, groupModel.hosts() > 1);
        memory.auto(GroupTableModel.EXCEL_COL, engine.targets() != null && engine.targets().size() > 0);
        int w = table.getParent() == null ? 0 : table.getParent().getWidth();
        memory.auto(GroupTableModel.PATH_COL, groupModel.branches().isEmpty() && w >= Theme.current().scaled(1080));
        // more columns than there is room for: they keep a width one can read, and the table scrolls sideways
        int least = 0;
        for (int i = 0; i < table.getColumnCount(); i++) {
            least += table.getColumnModel().getColumn(i).getMinWidth();
        }
        int mode = w > 0 && least > w ? JTable.AUTO_RESIZE_OFF : JTable.AUTO_RESIZE_ALL_COLUMNS;
        if (table.getAutoResizeMode() != mode) {
            table.setAutoResizeMode(mode);
        }
    }

    private void editors() {
        DefaultCellEditor stt = new DefaultCellEditor(new JTextField());
        stt.setClickCountToStart(Integer.MAX_VALUE);       // F2 or the menu: a click opens the row of the list, a double click the API
        pathEditor.setEditable(true);
        DefaultCellEditor branch = new DefaultCellEditor(pathEditor);
        branch.setClickCountToStart(Integer.MAX_VALUE);
        for (TableColumn c : allColumns()) {
            if (c.getModelIndex() == GroupTableModel.EXCEL_COL) {
                c.setCellEditor(stt);
            } else if (c.getModelIndex() == GroupTableModel.PATH_COL) {
                c.setCellEditor(branch);
            }
        }
    }

    private List<TableColumn> allColumns() {
        return memory.columns().stream().map(memory::column).toList();
    }

    /** F2: the branch when it is that cell, else the number. */
    private void edit() {
        int v = table.getSelectionModel().getLeadSelectionIndex(), c = table.getColumnModel().getSelectionModel().getLeadSelectionIndex();
        ApiGroup g = current();
        if (g == null) {
            return;
        }
        int stt = table.convertColumnIndexToView(GroupTableModel.EXCEL_COL);
        if (c >= 0 && table.convertColumnIndexToModel(c) == GroupTableModel.PATH_COL) {
            table.editCellAt(v, c);
        } else if (stt >= 0 && groupModel.isCellEditable(table.convertRowIndexToModel(v), GroupTableModel.EXCEL_COL)) {
            table.editCellAt(v, stt);
        } else if (!engine.numbers().ofList(g)) {
            SttDialog.ask(ui, g);
            return;
        } else {
            ui.flash("STT của API này lấy từ file danh sách, không sửa ở đây");
            return;
        }
        if (table.getEditorComponent() != null) {
            table.getEditorComponent().requestFocusInWindow();
        }
    }

    private void listen() {
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !selecting) {
                ui.useSource(table);
                picked();
            }
        });
        Ui.onPopup(table, e -> {
            ui.useSource(table);
            pickedMenu(e.getX(), e.getY()).menu().show(e.getComponent(), e.getX(), e.getY());
        });
        Ui.onDoubleClick(table, this::open);
        Ui.key(table, "ENTER", this::open);
        Ui.key(table, "F2", this::edit);
        Ui.key(table, "ESCAPE", table::clearSelection);
        Ui.key(table, "DELETE", () -> {
            if (!selectedGroups().isEmpty()) {
                ui.delete(selectedGroups());
            }
        });
        Ui.key(table, "ctrl shift C", () -> {
            ui.useSource(table);
            ui.copy(selectedGroups());
        });
        Ui.key(search, "DOWN", () -> table.requestFocusInWindow());
        Ui.key(search, "ESCAPE", () -> search.setText(""));
        MouseAdapter mouse = new MouseAdapter() {
            private BranchTree.Chip chip(MouseEvent e) {
                ApiGroup g = at(e);
                int c = table.columnAtPoint(e.getPoint());
                return g == null || c < 0 ? null : switch (table.convertColumnIndexToModel(c)) {
                    case GroupTableModel.COPY_COL -> BranchTree.Chip.COPY;
                    case GroupTableModel.EXCEL_COL -> engine.numbers().ofList(g) ? BranchTree.Chip.EXCEL : null;
                    case GroupTableModel.DUP_COL -> g.dupTotal() > 1 ? BranchTree.Chip.DUP : null;
                    default -> null;
                };
            }

            private ApiGroup at(MouseEvent e) {
                int v = table.rowAtPoint(e.getPoint());
                return v < 0 ? null : groupModel.at(table.convertRowIndexToModel(v));
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                BranchTree.Chip c = chip(e);
                if (c != null && e.getClickCount() == 1 && SwingUtilities.isLeftMouseButton(e)) {
                    Ui.runSafe(table, () -> ui.chip(c, at(e), table, e.getX(), e.getY()));
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                table.setCursor(Cursor.getPredefinedCursor(chip(e) != null ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            }
        };
        table.addMouseListener(mouse);
        table.addMouseMotionListener(mouse);
        // rows can be dragged onto a branch of the tree
        table.setTransferHandler(new javax.swing.TransferHandler() {
            private static final long serialVersionUID = 1L;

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

    // =================================================================== what is picked
    /** From the top down. */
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

    /** The one that leads among the picked ones: what stands below is about it. */
    private ApiGroup current() {
        int lead = table.getSelectionModel().getLeadSelectionIndex();
        if (lead < 0 || lead >= table.getRowCount() || !table.isRowSelected(lead)) {
            lead = table.getSelectedRow();
        }
        return lead < 0 ? null : groupModel.at(table.convertRowIndexToModel(lead));
    }

    ApiGroup currentGroup() {
        return pane.shown();
    }

    private void picked() {
        ApiGroup g = current();
        if (g != null && g != pane.shown()) {
            ui.project.setDoing(g);
        }
        if (g != null && pane.held() != null) {
            pane.held(null);
        }
        if (g != pane.shown()) {
            pane.show(g);
        }
        work();
        syncPicked();
    }

    /** Like on the other pages: while something is worked on, the other branches step back. */
    private void work() {
        List<String> of = selectedGroups().stream().map(ApiGroup::branch).distinct().toList();
        if (of.isEmpty()) {
            of = groupModel.branches();
        }
        WorkScope w = of.isEmpty() || WorkScope.Mode.of(engine.config().treeWorkMode) == WorkScope.Mode.NONE ? null : WorkScope.of(of);
        groupModel.setWork(w);
        tree.setWork(w);
        table.repaint();
    }

    /** The number on the send button and the path in the status bar. */
    void syncPicked() {
        barRow.count(table.getSelectedRowCount());
        ui.syncPicked();
    }

    /** Something changes which rows there are: what is picked stays picked as far as it is still there. */
    private void keeping(Runnable change) {
        List<ApiGroup> was = selectedGroups();
        ApiGroup lead = current();
        selecting = true;
        ListSelectionModel sel = table.getSelectionModel();
        try {
            change.run();
            sel.setValueIsAdjusting(true);
            sel.clearSelection();
            for (ApiGroup g : was) {
                int r = groupModel.rowOf(g);
                if (r >= 0 && g != lead) {
                    int v = table.convertRowIndexToView(r);
                    sel.addSelectionInterval(v, v);
                }
            }
            int r = lead == null ? -1 : groupModel.rowOf(lead);
            if (r >= 0) {
                int v = table.convertRowIndexToView(r);
                sel.addSelectionInterval(v, v);
            }
        } finally {
            sel.setValueIsAdjusting(false);
            selecting = false;
        }
        words();
        picked();
    }

    /** Shows the API in the table and what is known about it. A filter it does not pass is taken away. */
    void select(ApiGroup g, RoleResult r) {
        if (g == null) {
            return;
        }
        if (groupModel.rowOf(g) < 0) {
            clearFilters();
        }
        MainPanel.selectRow(table, groupModel.rowOf(g));
        if (r != null) {
            pane.pick(r);
        }
    }

    /** Null = nothing. */
    void showGroup(ApiGroup g) {
        if (g == null) {
            table.clearSelection();
            pane.show(null);
        } else {
            select(g, null);
        }
    }

    /** Enter, a double click: what is known about the API, also when that part is closed. */
    private void open() {
        if (current() == null) {
            return;
        }
        setPaneVisible(Pane.DETAIL, true);
        pane.roles.table.requestFocusInWindow();
        SwingUtilities.invokeLater(this::seen);
    }

    private void seen() {
        int v = table.getSelectionModel().getLeadSelectionIndex();
        if (v >= 0 && v < table.getRowCount()) {
            table.scrollRectToVisible(table.getCellRect(v, 0, true));
        }
    }

    /** The request of the crawl account of the API that is picked. */
    void showOriginal() {
        if (pane.shown() != null) {
            setPaneVisible(Pane.DETAIL, true);
            pane.open(ApiPane.View.MESSAGES);
            pane.pick(pane.shown().origResult());
        }
    }

    // =================================================================== filters
    private void type() {
        typing.stop();
        String q = Text.nz(search.getText()).trim();
        keeping(() -> groupModel.setTextFilter(q));
    }

    /** Tests: without waiting for the user to stop typing. */
    void find(String q) {
        search.setText(q);
        type();
    }

    void setKind(ApiLook k) {
        if (chips.on() != k) {
            chips.choose(k);                    // comes back here
            return;
        }
        keeping(() -> groupModel.setKind(k));
    }

    void filterTag(String id) {
        keeping(() -> groupModel.setTagFilter(id));
    }

    void filterMachine(String id) {
        keeping(() -> groupModel.setMachineFilter(id));
    }

    private void onTreeSelected() {
        if (tree.restoring() || arranging) {
            return;
        }
        ui.useSource(tree);
        Node n = tree.selectedNode();
        PendingRequest held = n == null ? null : BranchTree.heldOf(n);
        if (held != null) {
            table.clearSelection();
            ui.useSource(tree);
            pane.held(held);
            return;
        }
        pane.held(null);
        ApiGroup g = n == null ? null : BranchTree.groupOf(n);
        if (g != null && tree.selectionCount() == 1) {          // the tree shows the APIs too
            select(g, n.payload instanceof Object[] arr && arr.length > 1 && arr[1] instanceof RoleResult r ? r : null);
            ui.useSource(tree);
            syncPicked();
            return;
        }
        List<String> of = tree.selectedBranches();
        keeping(() -> groupModel.setBranches(of, !subs.isSelected()));
        if (table.getSelectedRow() < 0) {
            table.scrollRectToVisible(new java.awt.Rectangle(0, 0, 1, 1));
        }
        ui.useSource(tree);
        syncPicked();
    }

    /** Only this branch: the same as a click on it in the tree. */
    void setFocusBranch(String path, boolean withSubs) {
        if (Text.blank(path)) {
            showAll();
            return;
        }
        subs.setSelected(withSubs);
        rebuildTree();
        arranging = true;
        try {
            tree.selectBranchPath(path);
        } finally {
            arranging = false;
        }
        ui.useSource(tree);
        keeping(() -> groupModel.setBranches(List.of(Hierarchy.normalize(path)), !withSubs));
    }

    void selectBranch(String path) {
        if (!Text.blank(path)) {
            setFocusBranch(path, subs.isSelected());
        }
    }

    void clearFocusBranch() {
        showAll();
    }

    /** The branches the table shows, empty = all. */
    List<String> branches() {
        return groupModel.branches();
    }

    /** V_16.21: a branch has another name now: the table goes on showing the same rows. */
    void renamed(String from, String to) {
        tree.renamed(from, to);
        List<String> now = groupModel.branches().stream().map(b -> Hierarchy.matchesPrefix(b, from) ? Hierarchy.replacePrefix(b, from, to) : b).distinct().toList();
        keeping(() -> groupModel.setBranches(now, !subs.isSelected()));
    }

    /** Every branch again; the other filters stay. */
    void showAll() {
        arranging = true;
        try {
            tree.tree.clearSelection();
        } finally {
            arranging = false;
        }
        ui.useSource(table);
        keeping(() -> groupModel.setBranches(List.of(), false));
    }

    /** Every filter goes. */
    void clearFilters() {
        search.setText("");
        typing.stop();
        arranging = true;
        try {
            tree.tree.clearSelection();
        } finally {
            arranging = false;
        }
        chips.choose(null);
        keeping(() -> {
            groupModel.setTextFilter("");
            groupModel.setTagFilter(null);
            groupModel.setMachineFilter(null);
            groupModel.setBranches(List.of(), false);
        });
    }

    SearchField searchField() {
        return search;
    }

    // =================================================================== the words around the table
    private void words() {
        wordsStale = false;
        chips.show(filters, groupModel.counted());
        List<String> on = new ArrayList<>();
        String tag = groupModel.tagFilter(), machine = groupModel.machineFilter();
        if (tag != null) {
            on.add(GroupTableModel.TAG_FILTER_SUSPECTED.equals(tag) ? "có thể là tải lại" : tag);
        }
        if (machine != null) {
            on.add(engine.machineName(machine));
        }
        filter.setText(on.isEmpty() ? "Lọc" : "Lọc: " + Text.cut(String.join(", ", on), 30));
        filter.look(on.isEmpty() ? BarButton.Look.PLAIN : BarButton.Look.TINT, t -> t.accent);
        filters.revalidate();
        List<String> of = groupModel.branches();
        wherePane.setVisible(!of.isEmpty());
        if (!of.isEmpty()) {
            whereWord.setText(of.size() == 1 ? "Đang xem nhánh" : "Đang xem " + of.size() + " nhánh:");
            whereName.setText(of.size() == 1 ? ClusterMenu.shortPath(of.get(0), 90) : String.join(", ", of.stream().map(Hierarchy::leaf).toList()));
            whereName.setToolTipText(String.join("\n", of.subList(0, Math.min(12, of.size()))));
            everything.setText("Xem cả " + groupModel.size() + " API");
            where.want(subs, !subs.isSelected() || groupModel.deeper());
            where.revalidate();
        }
        boolean none = groupModel.getRowCount() == 0;
        if (none) {
            blank(on);
        }
        cards.show(middle, none ? "empty" : "table");
        lower.filled(groupModel.size() > 0 || pane.held() != null);
        autoColumns();
    }

    private void blank(List<String> on) {
        List<String> by = new ArrayList<>();
        if (chips.on() != null) {
            by.add(chips.on().label);
        }
        by.addAll(on);
        if (!Text.blank(search.getText())) {
            by.add("chữ \"" + Text.cut(search.getText().trim(), 40) + "\"");
        }
        List<String> of = groupModel.branches();
        if (groupModel.size() > 0 && by.isEmpty()) {
            empty.setMessage(of.size() == 1 ? "Nhánh này chưa có API" : "Các nhánh này chưa có API",
                    subs.isSelected() || !groupModel.deeper() ? "API bắt được khi nhánh này là nhánh đích sẽ nằm ở đây." : "Các nhánh con có API, đang không hiện vì chưa chọn Kèm nhánh con.");
            act("Xem cả " + groupModel.size() + " API", this::showAll);
        } else if (groupModel.size() > 0) {
            empty.setMessage("Không có API nào khớp", "Đang lọc: " + String.join(", ", by) + (of.isEmpty() ? "" : of.size() == 1 ? ", nhánh " + Hierarchy.leaf(of.get(0)) : ", " + of.size() + " nhánh") + ".");
            act("Bỏ lọc", this::clearFilters);
        } else if (!engine.config().captureEnabled) {
            empty.setMessage("Chưa bắt API nào", "Bật bắt rồi duyệt web trong trình duyệt của Burp. API bắt được nằm ở đây.");
            act("Bật bắt request", () -> ui.update(c -> c.captureEnabled = true));
        } else {
            empty.setMessage("Đang bắt, chưa có API nào", "Duyệt web trong trình duyệt của Burp. Nếu vẫn trống, xem host đã nằm trong Target > Scope chưa.");
            act("Chọn nhánh đích...", ui::pickDestination);
        }
    }

    private void act(String text, Runnable run) {
        emptyMain.setText(text);
        emptyRun = run;
    }

    // =================================================================== what comes in
    /** The colours of the table come from every branch, also while the tree on the left is not shown. */
    private void colours() {
        tree.look().colours(BranchTree.allBranches(engine, engine.groups()));
    }

    void reloadAll() {
        colours();
        keeping(() -> groupModel.setAll(engine.groups()));
        treeStale = true;
        followBranches();
        refreshVisible(true);
    }

    /** The branches that are looked at may have been renamed or deleted, also while the tree is hidden. */
    private void followBranches() {
        if (!groupModel.branches().isEmpty()) {
            rebuildTree();
        }
    }

    void apply(Changes.Batch b) {
        if (b.structure()) {
            colours();
            keeping(() -> groupModel.setAll(engine.groups()));
            treeStale = true;
            followBranches();
        } else if (!b.added().isEmpty()) {
            colours();
            groupModel.addAll(b.added());                  // what is picked stays, and nothing gets picked by itself
            treeStale = true;
            wordsStale = true;
        }
        if (!b.dirty().isEmpty()) {
            groupModel.updated(b.dirty());
            List<ApiGroup> mine = selectedGroups();
            if (groupModel.stale(mine)) {
                keeping(() -> groupModel.again(mine));
            }
            treeStale = true;
            wordsStale = true;
            if (pane.shown() != null && b.dirty().contains(pane.shown())) {
                pane.changed();
            }
        }
        if (wordsStale && ui.isShowing(panel)) {
            words();
        }
    }

    /**
     * Called on the EDT whenever {@link themythofcrawl.core.ProxyInterceptQueue} changes: the tree shows what waits at once, and a request
     * that is no longer held goes from the lower part without waiting for the next tick.
     */
    void onProxyQueueChanged(boolean activeTab) {
        List<PendingRequest> pending = engine.proxyQueue().pending();
        boolean grew = pending.size() > heldBefore;
        heldBefore = pending.size();
        PendingRequest shown = pane.held();
        if (shown != null && pending.stream().noneMatch(p -> p.id() == shown.id())) {
            pane.held(null);
        }
        treeStale = true;
        if (tree.tree.isShowing() || activeTab) {
            rebuildTree();
            if (grew && pane.held() == null && !pending.isEmpty() && table.getSelectedRowCount() == 0) {
                tree.revealHeldNode(pending.get(pending.size() - 1).id());
            }
            tree.tree.revalidate();
            tree.tree.repaint();
        }
    }

    /** A held request is shown in the lower part now, or no longer. */
    void heldShown(PendingRequest pr) {
        if (pr != null) {
            setPaneVisible(Pane.DETAIL, true);
        }
        lower.filled(groupModel.size() > 0 || pr != null);
    }

    private void rebuildTree() {
        if (!treeStale) {
            return;
        }
        treeStale = false;
        tree.rebuild(engine.config().showGhosts);
        // a branch that was renamed or deleted cannot be looked at any more
        List<String> was = groupModel.branches();
        List<String> there = was.stream().filter(b -> tree.rowOfBranch(Hierarchy.key(b)) != null).toList();
        if (there.size() < was.size()) {
            List<String> now = there.isEmpty() ? tree.selectedBranches() : there;
            keeping(() -> groupModel.setBranches(now, !subs.isSelected()));
        }
    }

    void refreshVisible(boolean force) {
        if (tree.tree.isShowing()) {
            rebuildTree();
        }
        if (wordsStale && (force || ui.isShowing(panel))) {
            words();
        }
        if (force) {
            List<String> paths = new ArrayList<>(engine.knownPaths());
            if (paths.size() != pathEditor.getItemCount() && !table.isEditing()) {
                pathEditor.removeAllItems();
                paths.forEach(pathEditor::addItem);
            }
        }
    }

    /** V_16.16 */
    void numbersChanged() {
        autoColumns();
        if (groupModel.getRowCount() > 0) {
            groupModel.fireTableRowsUpdated(0, groupModel.getRowCount() - 1);
        }
    }

    /** Burp's history was read again. */
    void timesChanged() {
        groupModel.timesChanged();
        pane.changed();
    }

    // =================================================================== layout
    boolean paneVisible(Pane p) {
        return switch (p) {
            case TREE -> leftPane.isVisible();
            case DETAIL -> lower.on();
            case TOOLBAR -> toolbarPane.isVisible();
        };
    }

    void togglePane(Pane p) {
        setPaneVisible(p, !paneVisible(p));
    }

    void setPaneVisible(Pane p, boolean on) {
        if (paneVisible(p) != on) {
            put(p, on);
            saveLayout();
        }
    }

    private void put(Pane p, boolean on) {
        if (paneVisible(p) == on) {
            return;
        }
        switch (p) {
            case TREE -> {
                leftPane.setVisible(on);
                topSplit.setDividerSize(on ? 6 : 0);
                divide();
            }
            case DETAIL -> {
                lower.open(on);
                SwingUtilities.invokeLater(this::seen);
            }
            case TOOLBAR -> toolbarPane.setVisible(on);
        }
        panel.revalidate();
        panel.repaint();
    }

    /** The tree is as wide as the user made it, at first about a quarter; the table always keeps the larger part. */
    private void divide() {
        int w = topSplit.getWidth();
        if (w <= 0 || !leftPane.isVisible()) {
            return;
        }
        Theme t = Theme.current();
        String own = ui.uiPrefs.get(KEY_TREE_WIDTH);
        boolean has = own != null && own.matches("\\d{2,4}");
        divided = w;
        put = Math.max(t.scaled(150), Math.min(t.scaled(has ? Integer.parseInt(own) : 290), w * (has ? 50 : 24) / 100));
        topSplit.setDividerLocation(put);
    }

    /** Bố cục sẵn: crawl (cây + bảng), analyze (bảng + chi tiết), max (chỉ bảng), all (hiện hết). */
    void applyPreset(String preset) {
        boolean max = "max".equals(preset);
        put(Pane.TREE, !max && !"analyze".equals(preset));
        put(Pane.DETAIL, !max && !"crawl".equals(preset));
        put(Pane.TOOLBAR, !max);
        if (max || "all".equals(preset)) {
            ui.setHeaderVisible(!max);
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
        ui.uiPrefs.set(KEY_LAYOUT, "tree=" + (paneVisible(Pane.TREE) ? 1 : 0) + ";detail=" + (paneVisible(Pane.DETAIL) ? 1 : 0)
                + ";toolbar=" + (paneVisible(Pane.TOOLBAR) ? 1 : 0) + ";header=" + (ui.headerVisible() ? 1 : 0));
    }

    private void restoreLayout() {
        for (String part : Text.nz(ui.uiPrefs.get(KEY_LAYOUT)).split(";")) {
            String[] kv = part.split("=", 2);
            if (kv.length == 2) {
                boolean on = !"0".equals(kv[1].trim());
                switch (kv[0].trim()) {
                    case "tree" -> put(Pane.TREE, on);
                    case "detail" -> put(Pane.DETAIL, on);
                    case "toolbar" -> put(Pane.TOOLBAR, on);
                    default -> { }
                }
            }
        }
    }

    void setTreeShowsApis(boolean on) {
        tree.filterLook(on);
        ui.uiPrefs.set(KEY_TREE_SHOW_APIS, on ? "1" : "0");
        treeStale = true;
        rebuildTree();
    }

    boolean isLayoutFolded() {
        return !paneVisible(Pane.TOOLBAR);
    }

    /** Decides what stands on the bar at this window width, also before it is on screen. */
    void applyResponsiveChrome(int width) {
        barRow.row.fit(width);
    }

    JPopupMenu layoutMenu() {
        return menus.layout();
    }

    /** Right click in the table: the picked APIs. */
    ClusterMenu pickedMenu(int x, int y) {
        return ApiMenus.forApis(ui, selectedGroups(), new ApiMenus.At(table, x, y, List.of(), this::afterAction));
    }

    void afterAction() {
        pane.changed();
        syncPicked();
    }

    // =================================================================== for other pages
    static MouseAdapter treePopup(javax.swing.JTree t, Consumer<MouseEvent> show) {
        return new MouseAdapter() {
            private void trigger(MouseEvent e) {
                int row = t.getClosestRowForLocation(e.getX(), e.getY());
                if (row >= 0 && !t.isRowSelected(row)) {
                    t.setSelectionRow(row);
                }
                show.accept(e);
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                    trigger(e);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    trigger(e);
                }
            }
        };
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
