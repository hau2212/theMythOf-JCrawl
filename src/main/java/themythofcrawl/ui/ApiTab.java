package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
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
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.ThemedCombo;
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

    enum Pane { TREE, DETAIL, TOOLBAR }

    final JPanel panel = new JPanel(new BorderLayout());
    final PageTools barRow;
    final OneRow filters = new OneRow(Theme.BAR_PAGE);
    final SearchField search = new SearchField("Tìm số API, path, host", 22);
    final ApiChips chips = new ApiChips(() -> setKind(this.chips.on()));
    final BarButton filter = new BarButton("Lọc").glyph(Icons::filter), layout = new BarButton("Bố cục").glyph(Icons::window),
            columns = new BarButton("Cột").glyph(Icons::sliders);
    final BranchHead head;
    /** V_16.23: the branches on the left, the same list as on "Theo nhánh". */
    final BranchSide side;
    final BranchTree tree;
    final GroupTableModel groupModel;
    final ThemedTable table;
    final ApiPane pane;
    final ApiTabMenus menus;
    final MarkDialogs.Strip markStrip;
    final ApiBlank blank;

    private final MainPanel ui;
    private final Engine engine;
    private final ColumnMemory memory;
    final SideSplit lower;
    private final JComponent toolbarPane;
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    private final JComboBox<String> pathEditor = new ThemedCombo<>();
    private final Timer typing = new Timer(140, e -> type());
    private int heldBefore;
    private boolean treeStale = true, wordsStale = true, selecting;
    /** V_16.24: the table went to another branch by itself: what is open below it stays, though its row is not in the table. */
    private boolean apart;

    ApiTab(MainPanel ui) {
        this.ui = ui;
        this.engine = ui.engine;
        menus = new ApiTabMenus(this, ui);
        markStrip = new MarkDialogs.Strip(ui);
        typing.setRepeats(false);
        blank = new ApiBlank(ui);
        head = new BranchHead(ui, this::look).reveal(this::reveal);
        JPanel main = new JPanel(new BorderLayout());
        pane = new ApiPane(ui, () -> setPaneVisible(Pane.DETAIL, false));
        lower = new SideSplit(ui.uiPrefs, "tmoc.ui.api.", main, pane.panel, true).reopen("Request / Response", "Ctrl+Alt+2", () -> setPaneVisible(Pane.DETAIL, true));
        pane.grows(lower);
        JPanel right = new JPanel(new BorderLayout());
        right.add(head.panel, BorderLayout.NORTH);
        right.add(lower.split, BorderLayout.CENTER);
        // held requests are in the list here: the table shows only what was captured
        side = new BranchSide(ui, "1".equals(ui.uiPrefs.get(KEY_TREE_SHOW_APIS)), true, right).onPick(this::onTreeSelected).onEverything(this::showAll)
                .onGone(this::left);
        tree = side.tree;
        groupModel = new GroupTableModel(engine, g -> engine.hits().count(g.target()));
        groupModel.setLook(tree.look());
        groupModel.times(ui.burpHistory::times);
        groupModel.editStt((g, text) -> SttDialog.typed(ui, g, text));

        // its buttons in the bar at the top, and the bar for looking things up
        barRow = new PageTools(ui, () -> ui.send(selectedGroups()), "Gửi tới site các API đang chọn, bằng mọi vai trò đang bật", () -> menus.page());
        BarButton export = new BarButton("Xuất").glyph(Icons::export).opens(() -> menus.export());
        export.setToolTipText("Xuất Excel, báo cáo hoặc ma trận");
        barRow.with(export);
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

        side.lines(m -> m.check("Hiện từng API trong danh sách nhánh", tree.showApis(), this::setTreeShowsApis));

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
        }).lights(ui::justCalled);
        tree.look().lights(ui::justCalled);
        memory = columns();
        editors();
        listen();

        JScrollPane s = MainPanel.scroll(table);
        s.setBorder(BorderFactory.createEmptyBorder());
        middle.add(s, "table");
        middle.add(blank.panel, "empty");
        main.add(middle, BorderLayout.CENTER);
        main.setMinimumSize(new Dimension(Theme.current().scaled(200), Theme.current().scaled(90)));

        JPanel north = new JPanel(new BorderLayout());
        north.add(toolbarPane, BorderLayout.CENTER);
        north.add(markStrip, BorderLayout.SOUTH);
        panel.add(north, BorderLayout.NORTH);
        panel.add(side.split, BorderLayout.CENTER);
        restoreLayout();
        words();
    }

    final ApiCells cells;

    // =================================================================== the table
    private ColumnMemory columns() {
        Ui.style(table);
        RowSize.follow(table);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        table.setFillsViewportHeight(true);
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        table.setAutoCreateRowSorter(true);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.getAccessibleContext().setAccessibleName("Các API");
        ((ThemedTable) table).setExtensionHeaderRenderer(new ApiCells.Top(c -> ApiCells.NUMBERS.contains(table.convertColumnIndexToModel(c))));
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
        if (g == null && apart && pane.shown() != null && engine.group(pane.shown().gid()) == pane.shown()) {
            work();
            syncPicked();
            return;
        }
        apart = false;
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
            if (lead == null && apart) {
                lead = pane.shown();                    // the table came back to where it stands
            }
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
        side.shows(of);
        keeping(() -> groupModel.setBranches(of, !head.deep()));
        settled();
        if (table.getSelectedRow() < 0) {
            table.scrollRectToVisible(new java.awt.Rectangle(0, 0, 1, 1));
        }
        ui.useSource(tree);
        syncPicked();
    }

    /** These branches, none = all, with the ones below them or without: the same as a click on them in the list. */
    void look(List<String> branches, boolean withSubs) {
        head.deep(withSubs);
        rebuildTree();
        side.choose(branches);
        ui.useSource(branches.isEmpty() ? table : tree);
        keeping(() -> groupModel.setBranches(side.chosen(), !withSubs));
        settled();
    }

    /** The user went somewhere himself: what stands below the table is about the table again. */
    private void settled() {
        if (apart) {
            apart = false;
            picked();
        }
    }

    /** V_16.24, see {@link Follow}. */
    Follow.Page following() {
        return new Follow.Page() {
            @Override
            public boolean showing() {
                return table.isShowing() || blank.panel.isShowing();
            }

            @Override
            public BranchHead head() {
                return head;
            }

            @Override
            public List<String> branches() {
                return groupModel.branches();
            }

            @Override
            public boolean passes(ApiGroup g) {
                return groupModel.passes(g);
            }

            @Override
            public void unfilter() {
                clear(false);
            }

            @Override
            public void follow(String branch) {
                apart = pane.shown() != null;
                rebuildTree();
                side.follow(branch);
                keeping(() -> groupModel.setBranches(side.chosen(), !head.deep()));
            }

            @Override
            public void reveal(ApiGroup g) {
                int r = groupModel.rowOf(g);
                if (r >= 0) {
                    table.scrollRectToVisible(table.getCellRect(table.convertRowIndexToView(r), 0, true));
                }
            }

            @Override
            public boolean seen(ApiGroup g) {
                int r = table.isShowing() ? groupModel.rowOf(g) : -1;
                return r >= 0 && table.getVisibleRect().intersects(table.getCellRect(table.convertRowIndexToView(r), 0, true));
            }

            @Override
            public boolean typing() {
                return table.isEditing() || pane.typing() || tree.wants();
            }

            @Override
            public void repaintRows() {
                table.repaint();
                tree.tree.repaint();
            }
        };
    }

    void setFocusBranch(String path, boolean withSubs) {
        look(Text.blank(path) ? List.of() : List.of(path), withSubs);
    }

    void selectBranch(String path) {
        if (!Text.blank(path)) {
            setFocusBranch(path, head.deep());
        }
    }

    /** The branches the table shows, empty = all. */
    List<String> branches() {
        return groupModel.branches();
    }

    /** V_16.21: a branch has another name now: the table goes on showing the same rows. */
    void renamed(String from, String to) {
        side.renamed(from, to);
        keeping(() -> groupModel.setBranches(side.chosen(), !head.deep()));
    }

    /** Every branch again; the other filters stay. */
    void showAll() {
        look(List.of(), head.deep());
    }

    /** A branch that was looked at is no more. */
    private void left(List<String> branches) {
        keeping(() -> groupModel.setBranches(branches, !head.deep()));
    }

    /** A request that waits: its row in the list. */
    private void reveal(PendingRequest p) {
        tree.selectHeld(p.id());
    }

    /** Every filter goes. */
    void clearFilters() {
        clear(true);
    }

    private void clear(boolean branches) {
        search.setText("");
        typing.stop();
        if (branches) {
            side.choose(List.of());
        }
        chips.choose(null);
        keeping(() -> {
            groupModel.setTextFilter("");
            groupModel.setTagFilter(null);
            groupModel.setMachineFilter(null);
            if (branches) {
                groupModel.setBranches(List.of(), false);
            }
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
        head.show(groupModel.branches());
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
            blank.branch(of.size(), !head.deep() && groupModel.deeper(), groupModel.size(), this::showAll);
        } else if (groupModel.size() > 0) {
            blank.filtered(by, of, this::clearFilters);
        } else {
            blank.nothing();
        }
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
        side.rebuild();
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
            case TREE -> side.shown();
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
            case TREE -> side.show(on);
            case DETAIL -> {
                lower.open(on);
                SwingUtilities.invokeLater(this::seen);
            }
            case TOOLBAR -> toolbarPane.setVisible(on);
        }
        panel.revalidate();
        panel.repaint();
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
        tree.side(on, true);
        ui.uiPrefs.set(KEY_TREE_SHOW_APIS, on ? "1" : "0");
        treeStale = true;
        rebuildTree();
    }

    boolean isLayoutFolded() {
        return !paneVisible(Pane.TOOLBAR);
    }

    /** There is no room for "Xuất" in the bar at the top. */
    boolean exportFolded() {
        return barRow.folded();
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
