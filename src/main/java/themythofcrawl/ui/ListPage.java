package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.awt.Point;
import java.awt.Rectangle;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.Timer;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.excel.ListCheck;
import themythofcrawl.excel.ListFile;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.export.Given;
import themythofcrawl.export.Labels;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.RoleResult;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.ApiList;
import themythofcrawl.project.Columns;
import themythofcrawl.project.CoverageStats;
import themythofcrawl.project.ListMembers;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectData.Row;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.RowEdits;
import themythofcrawl.project.SyncRecord;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.FilterChip;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17 "Danh sách API": the one table of the project in place of two. The same rows seen as the progress of each account, against
 * the standard file, or for who may call what. EDT; what takes long is read in the background.
 */
final class ListPage {
    private static final String KEY = "tmoc.list.";
    /** In the order of every view. */
    private static final List<String> CHIPS = List.of(ApiList.ALL, ApiList.WRONG, ApiList.NEVER, ApiList.LOOK, ApiList.DIFF, ApiList.DENIED, ApiList.ASKED, ApiList.OUTSIDE);

    /** {@code facts} null = the project is not read yet. */
    private record Read(ListFacts facts, String wrong) {
    }

    /** The way back; says what could not be taken back, "" = everything was. */
    private record Step(String what, Object project, Callable<String> back) {
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final BarButton load = new BarButton("Nạp file chuẩn...").glyph((c, s) -> Icons.upload(c, s));
    final BarButton export = new BarButton("Xuất bảng này...").glyph((c, s) -> Icons.download(c, s)).look(BarButton.Look.SOLID, t -> t.accent);
    final BarButton undo = new BarButton("Hoàn tác").glyph((c, s) -> Icons.undo(c, s));
    final BarButton actions = new BarButton("Thao tác");
    final BarButton help = BarButton.icon((c, s) -> Icons.info(c, s), "Trang này đọc thế nào");
    final JLabel fileSays = Ui.muted("");
    final OneRow bar = new OneRow(Theme.BAR_PAGE);
    final SegmentedToggle views = new SegmentedToggle(ApiList.View.PROGRESS.label, ApiList.View.FILE.label, ApiList.View.ACCESS.label);
    final SearchField search = new SearchField("Tìm path, nhánh, STT, ghi chú", 20);
    final Map<String, FilterChip> chips = new LinkedHashMap<>();
    final FilterChip extra = new FilterChip("", t -> t.accent).cross();
    final BarButton more = new BarButton("Lọc thêm").glyph((c, s) -> Icons.filter(c, s));
    final BarButton group = new BarButton("Nhánh").before("Nhóm:").glyph((c, s) -> Icons.folder(c, s));
    /** In place of the switch on a narrow window. */
    final BarButton view = new BarButton("").before("Xem:");
    final BarButton columns = new BarButton("Cột...").glyph((c, s) -> Icons.sliders(c, s));
    final BarButton side = BarButton.icon((c, s) -> Icons.sidebar(c, s), "Khung chi tiết");
    final OneRow strip = new OneRow(Theme.BAR_PAGE);
    private final JPanel stripBox;
    final BarButton asList = new BarButton("Lấy danh sách này làm file chuẩn").look(BarButton.Look.TINT, t -> t.accent);
    private final JLabel stripSays = new JLabel();
    /** This account goes by another list than the project, or by none. */
    final BarButton takeList = new BarButton("Dùng file chuẩn của dự án").look(BarButton.Look.SOLID, t -> t.accent);
    final BarButton loadFirst = new BarButton("Nạp file chuẩn...").look(BarButton.Look.SOLID, t -> t.accent).glyph((c, s) -> Icons.upload(c, s));
    final ListTable table;
    final ListSide pane;
    private final SideSplit split;
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    final EmptyState empty = new EmptyState(t -> Icons.document(t.muted, 28), " ", " ");
    final JButton emptyMain = Ui.tall(Ui.secondaryBtn("Bỏ lọc", null, this::emptyAction));
    private Runnable emptyRun = () -> { };

    private final MainPanel ui;
    private final Engine engine;
    private final Deque<Step> steps = new ArrayDeque<>();
    ApiList.Ask ask = ApiList.Ask.START;
    private ListFacts facts;
    private boolean loading, again, stale = true;
    /** The row to show when the project is read. */
    private String wanted;
    /** Why it could not be read, null = it was. */
    private String wrong;
    /** Another one with every workspace: what is still read for the old one is not shown. */
    private int turn;
    private Object project;
    private final Timer typing = new Timer(140, e -> fill());

    ListPage(MainPanel ui) {
        this.ui = ui;
        engine = ui.engine;
        Does does = new Does();
        table = new ListTable(does, new Tones(), c -> number(ui.uiPrefs.get(KEY + "w." + c)), (c, w) -> ui.uiPrefs.set(KEY + "w." + c, String.valueOf(w)));
        pane = new ListSide(does);
        typing.setRepeats(false);
        for (String id : CHIPS) {
            FilterChip c = new FilterChip("", id.equals(ApiList.ALL) ? null : ListPaint.tone(id));
            c.addActionListener(Ui.safe(e -> ask(ask.chip(id))));
            c.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
            chips.put(id, c);
        }
        bars();
        stripBox = framed(strip, t -> t.accent.fill());
        JPanel north = new JPanel(new BorderLayout());
        north.setOpaque(false);
        north.add(framed(bar, t -> t.surfaceAlt), BorderLayout.NORTH);
        north.add(stripBox, BorderLayout.SOUTH);
        panel.add(north, BorderLayout.NORTH);
        JPanel box = new JPanel(new GridBagLayout());
        box.setOpaque(false);
        JPanel stack = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        stack.setOpaque(false);
        stack.add(empty, BorderLayout.CENTER);
        JPanel cta = Ui.flow(FlowLayout.CENTER, emptyMain);
        cta.setOpaque(false);
        stack.add(cta, BorderLayout.SOUTH);
        box.add(stack);
        middle.add(table.pane, "table");
        middle.add(box, "empty");
        middle.setMinimumSize(new Dimension(Theme.current().scaled(300), 0));
        split = new SideSplit(ui.uiPrefs, KEY, middle, pane.panel);
        panel.add(split.split, BorderLayout.CENTER);
        var in = panel.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        in.put(KeyStroke.getKeyStroke("ctrl Z"), "list.undo");
        panel.getActionMap().put("list.undo", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                Ui.runSafe(panel, ListPage.this::undo);
            }
        });
        panel.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0) {
                if (panel.isShowing()) {
                    shown();
                } else {
                    pane.save();
                }
            }
        });
        ui.project.addListener(this::changed);
        openSide(split.on());
        controls();
        blank();
    }

    private static Integer number(String s) {
        return s != null && s.matches("\\d{1,5}") ? Integer.valueOf(s) : null;
    }

    // ------------------------------------------------------------------ parts
    static JPanel framed(JComponent row, Function<Theme, java.awt.Color> ground) {
        JPanel p = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            public void updateUI() {
                super.updateUI();
                Theme t = Theme.current();
                setBackground(ground.apply(t));
                setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, t.border));
            }

            @Override
            public Dimension getMinimumSize() {
                return new Dimension(0, getPreferredSize().height);
            }
        };
        p.add(row, BorderLayout.CENTER);
        return p;
    }

    private void bars() {
        load.addActionListener(Ui.safe(e -> loadFile()));
        load.setToolTipText("Đọc danh sách API từ file Excel, xem trước rồi mới nạp");
        loadFirst.addActionListener(Ui.safe(e -> loadFile()));
        loadFirst.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        export.setToolTipText("Ghi ra file Excel đúng các dòng và cột đang hiện");
        export.addActionListener(Ui.safe(e -> export(null)));
        undo.setToolTipText("Lấy lại việc vừa làm trên trang này (Ctrl+Z)");
        undo.addActionListener(Ui.safe(e -> undo()));
        actions.opens(this::actionsMenu);
        help.addActionListener(Ui.safe(e -> Ui.popover(help, "Danh sách API", Help.LIST)));
        asList.setToolTipText("Tạo file Excel chuẩn từ các API đang có, giữ nguyên STT");
        asList.addActionListener(Ui.safe(e -> asStandard()));
        views.setFixedHeight(Theme.CONTROL);
        views.onChange(i -> ask(ask.view(ApiList.View.values()[i])));
        search.setToolTipText("Tìm trong mọi cột chữ của bảng (Ctrl+F)");
        search.setPreferredSize(new Dimension(Theme.current().scaled(230), Theme.current().scaled(Theme.CONTROL)));
        search.onChange(q -> typing.restart());
        Ui.key(search, "DOWN", () -> table.fixed.requestFocusInWindow());
        Ui.key(search, "ESCAPE", () -> search.setText(""));
        extra.setToolTipText("Bấm để bỏ điều kiện này");
        extra.addActionListener(Ui.safe(e -> ask(ask.more(""))));
        extra.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        more.setToolTipText("Lọc theo tài khoản, người làm, lỗi, dòng đã loại");
        more.opens(this::moreMenu);
        group.opens(this::groupMenu);
        columns.setToolTipText("Chọn cột nào hiện, đổi thứ tự cột");
        columns.addActionListener(Ui.safe(e -> ListColumnsDialog.open(this)));
        side.setToolTipText("Mở hoặc đóng khung chi tiết của dòng đang chọn");
        side.addActionListener(Ui.safe(e -> openSide(!split.on())));
        bar.left(views, view, search);
        chips.values().forEach(bar::left);
        bar.left(extra).right(more, group, columns, side);
        view.opens(() -> {
            ClusterMenu m = ClusterMenu.popup();
            for (ApiList.View v : ApiList.View.values()) {
                m.pick(v.label, null, ask.view() == v, () -> ask(ask.view(v)));
            }
            return m.menu();
        });
        // the words of the filters go last: a dot with a number is the hardest to read
        bar.squeeze("tools", more, columns).foldInto("views", view, views).squeeze("group", group).squeeze("chips", chips.values().toArray(new FilterChip[0]));
        takeList.setToolTipText("Cây và chế độ chỉ bắt API có trong file sẽ theo cùng file với bảng này");
        takeList.addActionListener(Ui.safe(e -> use(facts.data.list(), "Đã dùng file chuẩn " + facts.data.list().source(), null)));
        strip.left(stripSays).right(asList, loadFirst, takeList);
        strip.fold("own", asList);
    }

    /** What stands at the right of the page row while this page is open. */
    Component[] tools() {
        return new Component[] {help, fileSays, undo, actions, load, export};
    }

    void openSide(boolean on) {
        pane.save();
        split.open(on);
        side.look(on ? BarButton.Look.TINT : BarButton.Look.PLAIN, t -> t.accent);
        picked();
    }

    // ------------------------------------------------------------------ reading
    /** The project has something new. */
    private void changed() {
        if (panel.isShowing()) {
            read();
        } else {
            stale = true;
        }
    }

    private void shown() {
        if (stale) {
            read();
        }
    }

    /** Another workspace, or everything anew. */
    void reload() {
        stale = true;
        if (panel.isShowing()) {
            read();
        }
    }

    void read() {
        Object now = ui.project.ready() ? ui.project.store() : null;
        if (now != project) {                          // what was done in the other one is not taken back here
            project = now;
            turn++;
            steps.clear();
            facts = null;
            wanted = null;
            ask = ApiList.Ask.START.view(ask.view()).by(ask.by());
            search.setText("");
            typing.stop();
            loading = false;
        }
        if (now == null) {
            fill();
            return;
        }
        if (loading) {
            again = true;
            return;
        }
        if (table.editing()) {                         // after the cell is done, see edited()
            stale = true;
            return;
        }
        stale = false;
        loading = true;
        int mine = turn;
        ui.background("list", () -> {
            try {
                ProjectData d = ui.project.sync().data();
                return new Read(d == null ? null : new ListFacts(d, BranchTree.allBranches(engine, engine.groups()), engine, ui.project.myColumn()), null);
            } catch (Exception e) {
                engine.log("Danh sách API: " + e, null);
                return new Read(null, DialogFrame.message(e));
            }
        }, r -> {
            if (mine != turn) {
                return;
            }
            ListFacts f = r.facts;
            loading = false;
            TargetList own = engine.targets();
            if (f != null && own != null && ui.project.config().noListUntil > 0 && own.loadedAt() <= ui.project.config().noListUntil) {
                engine.log("Dự án đã bỏ file chuẩn nên tài khoản này cũng không dùng " + own.source() + " nữa.", null);
                ui.background("list-file", () -> {
                    engine.setTargets(null);
                    return "";
                }, x -> { });
            }
            wrong = r.wrong;
            if (wrong != null) {
                fill();
            } else if (f == null) {
                ui.project.syncSoon();                 // tells when it is there
            } else if (table.editing()) {
                stale = true;
            } else {
                facts = f;
                if (ui.treeTab.tree.look() != null) {
                    ui.treeTab.tree.look().colours(f.tree);         // also before the tree was ever shown
                }
                fill();
            }
            if (again) {
                again = false;
                read();
            }
        });
    }

    /** A cell is no longer typed in: what came in the meantime can be shown. */
    void edited() {
        if (stale && panel.isShowing()) {
            javax.swing.SwingUtilities.invokeLater(this::read);
        }
    }

    ListFacts facts() {
        return facts;
    }

    // ------------------------------------------------------------------ showing
    void ask(ApiList.Ask a) {
        ask = a;
        fill();
    }

    /** The question as it is asked: against the file there are no groups. */
    private ApiList.Ask asked() {
        ApiList.Ask a = ask.text(search.getText());
        return a.view() == ApiList.View.FILE ? a.by(ApiList.By.FILE) : a;
    }

    void fill() {
        typing.stop();
        if (facts != null) {
            ApiList.Ask a = asked();
            table.show(facts, a, noFile() ? new ApiList.Shown(facts.list.show(a).chips(), List.of(), 0) : facts.list.show(a), columnsOf(a.view()),
                    ui.project.numbersFixed() == null, ui.project.canManage());
        } else {
            table.show(null, asked(), new ApiList.Shown(List.of(), List.of(), 0), List.of(), false, false);
        }
        controls();
        blank();
        if (wanted != null && facts != null) {
            String id = wanted;
            wanted = null;                             // show() may fill once more
            show(id);
        }
        if (ui.exportPage != null) {
            ui.exportPage.elsewhere();
        }
    }

    private boolean noFile() {
        return ask.view() == ApiList.View.FILE && !facts.data.hasList();
    }

    private void controls() {
        ApiList.Ask a = asked();
        views.setSelectedIndex(a.view().ordinal(), false);
        view.setText(a.view().label);
        Map<String, ApiList.Chip> now = new LinkedHashMap<>();
        if (facts != null && !noFile()) {
            table.shown().chips().forEach(c -> now.put(c.id(), c));
        }
        chips.forEach((id, c) -> {
            ApiList.Chip x = now.get(id);
            bar.want(c, x != null);
            if (x != null) {
                c.set(x.label(), String.valueOf(x.count()), a.chip().equals(id));
            }
        });
        bar.want(extra, !a.more().isEmpty());
        extra.set(say(a.more()), "", !a.more().isEmpty());
        group.setText(a.by().label);
        bar.want(group, a.view() != ApiList.View.FILE);
        boolean file = facts != null && facts.data.hasList();
        load.setText(file ? "Nạp lại..." : "Nạp file chuẩn...");
        TargetList t = file ? facts.data.list() : null;
        fileSays.setText(t == null ? "" : Text.cut(t.source(), 40) + ", " + t.size() + " dòng" + (t.loadedAt() > 0 ? ", nạp " + CompareLine.when(t.loadedAt()) : ""));
        fileSays.setToolTipText(t == null || t.file().isEmpty() ? null : t.file());
        load.setEnabled(project != null);
        export.setEnabled(facts != null && table.shown().rows() > 0);
        undo.setEnabled(!steps.isEmpty());
        asList.setEnabled(facts != null && ui.project.canManage());
        boolean other = file && !facts.same;
        stripSays.setText(other ? facts.own == null ? "Tài khoản đang mở chưa dùng file chuẩn của dự án." : "Tài khoản đang mở dùng một file chuẩn khác: " + facts.own.source() + "."
                : "Dự án này chưa có file chuẩn. STT bên dưới là thứ tự tìm thấy.");
        strip.want(asList, !file);
        strip.want(loadFirst, !file);
        strip.want(takeList, other);
        stripBox.setVisible(facts != null && (other || !file && !facts.data.rows().isEmpty() && a.view() != ApiList.View.FILE));
        words();
    }

    private void words() {
        String s = "";
        if (facts != null) {
            CoverageStats st = facts.list.stats();
            s = facts.data.hasList() ? st.listed() + " API trong danh sách, " + st.outside() + " API ngoài file" : st.rows() + " API";
            int n = table.picked().size();
            s += n > 1 ? ", đang chọn " + n : "";
            int none = facts.data.config().excluded.size();
            s += none > 0 ? ", đã loại " + none : "";
        }
        ui.shell.words(panel, s);
    }

    /** Words in place of an empty table: why it is empty and the one thing to do. */
    private void blank() {
        boolean none = facts == null || table.shown().rows() == 0;
        cards.show(middle, none ? "empty" : "table");
        if (!none) {
            return;
        }
        ApiList.Ask a = asked();
        if (project == null) {
            say("Workspace này chưa nằm trên đĩa", "Danh sách API cần một workspace đã lưu.", "Mở cài đặt lưu...", () -> SaveHoldDialog.open(ui));
        } else if (facts == null && wrong != null) {
            say("Không đọc được danh sách API", wrong, "Đọc lại", this::read);
        } else if (facts == null) {
            say("Đang đọc danh sách API", "", null, null);
        } else if (noFile()) {
            say("Dự án này chưa có file chuẩn", "Nạp danh sách API của khách để thấy dòng nào đã gặp, dòng nào chưa, dòng nào sai.", "Nạp file chuẩn...", this::loadFile);
        } else if (a.filtered()) {
            say("Không có API nào khớp", "Đang lọc: " + filters(a) + ".", "Bỏ lọc", this::open);
        } else {
            say("Chưa có API nào", "Bật Bắt rồi duyệt web, hoặc nạp danh sách API của khách.", "Nạp file chuẩn...", this::loadFile);
        }
    }

    private void say(String title, String more, String button, Runnable run) {
        empty.setMessage(title, more);
        emptyMain.setVisible(button != null);
        emptyMain.setText(button == null ? "" : button);
        emptyRun = run == null ? () -> { } : run;
    }

    private void emptyAction() {
        emptyRun.run();
    }

    private String filters(ApiList.Ask a) {
        List<String> l = new ArrayList<>();
        if (!a.chip().equals(ApiList.ALL)) {
            l.add(chips.get(a.chip()).getText().toLowerCase(Locale.ROOT));
        }
        if (!a.more().isEmpty()) {
            l.add(say(a.more()).toLowerCase(Locale.ROOT));
        }
        if (!Text.blank(a.text())) {
            l.add("chữ \"" + a.text().strip() + "\"");
        }
        return String.join(", ", l);
    }

    /** Everything again. */
    void open() {
        ask = ask.open();
        search.setText("");
        fill();
    }

    private void picked() {
        if (table == null || !split.on()) {
            return;
        }
        pane.show(table.picked(), facts, facts != null && ui.project.canManage());
        if (facts != null) {
            words();
        }
    }

    // ------------------------------------------------------------------ for the other pages
    /** Shows this row, whatever is filtered now. False = the project does not have it. */
    boolean show(String rowId) {
        if (facts == null || facts.data.rows().stream().noneMatch(r -> r.id.equals(rowId))) {
            return false;
        }
        if (!table.pick(rowId)) {
            open();
            if (!table.pick(rowId) && ask.view() != ApiList.View.PROGRESS) {
                ask(ask.view(ApiList.View.PROGRESS).open());
                table.pick(rowId);
            }
        }
        return true;
    }

    void view(ApiList.View v) {
        ask(ask.view(v));
    }

    /** Opens the page at this row, now or as soon as the project is read. */
    void reveal(String rowId) {
        if (rowId.startsWith("R") && ask.view() != ApiList.View.FILE) {
            ask(ask.view(ApiList.View.FILE));
        }
        ui.selectTab(panel);
        wanted = facts != null && show(rowId) ? null : rowId;
    }

    // ------------------------------------------------------------------ columns
    private String colsKey(ApiList.View v) {
        return KEY + "cols." + v.name().toLowerCase(Locale.ROOT);
    }

    /** The columns chosen for a view, or the usual ones; "ACCOUNTS" is not opened yet. */
    List<String> chosen(ApiList.View v) {
        String s = ui.uiPrefs.get(colsKey(v));
        List<String> all = ListCells.possible(), out = new ArrayList<>();
        for (String c : s == null ? new String[0] : s.split(",")) {
            if ((all.contains(c) || ListCells.letter(c) != null) && !out.contains(c)) {
                out.add(c);
            }
        }
        return out.isEmpty() ? ListCells.usual(v, v == ApiList.View.PROGRESS && ask.by() != ApiList.By.BRANCH) : out;
    }

    /** Null = the usual ones. */
    void choose(ApiList.View v, List<String> cols) {
        ui.uiPrefs.set(colsKey(v), cols == null || cols.equals(ListCells.usual(v, false)) ? "" : String.join(",", cols));
        fill();
    }

    private List<String> columnsOf(ApiList.View v) {
        return ListCells.open(chosen(v), facts.data.letters());
    }

    MainPanel ui() {
        return ui;
    }

    // ------------------------------------------------------------------ menus
    private String account(String letter) {
        return facts.data.config().accountDisplay(letter);
    }

    /** A condition of {@link ProjectData#matches} in words. */
    private String say(String spec) {
        int c = spec.indexOf(':');
        String k = c < 0 ? spec : spec.substring(0, c), v = c < 0 ? "" : spec.substring(c + 1);
        for (AccStatus s : AccStatus.values()) {
            if (k.equalsIgnoreCase(s.name())) {
                return (facts == null ? v : account(v)) + ": " + s.say.toLowerCase(Locale.ROOT);
            }
        }
        return switch (k) {
            case "who" -> "Giao cho " + v;
            case "person" -> v + " đã làm";
            case "list" -> "Trong danh sách";
            case "diff" -> "Có tài khoản chưa gọi được";
            case "bug" -> "Có lỗi";
            case "info" -> "Có ghi chú nội bộ";
            case "conflict" -> "Chưa thống nhất";
            case "excluded" -> "Đã loại";
            default -> spec;
        };
    }

    private JPopupMenu moreMenu() {
        ClusterMenu m = ClusterMenu.popup();
        if (facts == null) {
            m.note("Chưa có dữ liệu");
            return m.menu();
        }
        m.cluster(Theme.Cluster.ROLE);
        for (String l : facts.data.letters()) {
            ClusterMenu s = m.sub(account(l), (c, n) -> Icons.role(c, n));
            for (AccStatus st : AccStatus.values()) {
                line(s, st.name().toLowerCase(Locale.ROOT) + ":" + l, st.say);
            }
        }
        Set<String> given = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER), did = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        facts.data.rows().stream().map(r -> r.who).filter(w -> !w.isEmpty()).forEach(given::add);
        facts.data.people().forEach(p -> did.add(p.person()));
        if (!given.isEmpty()) {
            ClusterMenu s = m.sub("Giao cho", (c, n) -> Icons.users(c, n));
            given.forEach(w -> line(s, "who:" + w, w));
        }
        if (!did.isEmpty()) {
            ClusterMenu s = m.sub("Người đã làm", (c, n) -> Icons.users(c, n));
            did.forEach(w -> line(s, "person:" + w, w));
        }
        m.cluster(Theme.Cluster.MINOR);
        for (String s : List.of("list", "diff", "bug", "info", "conflict", "excluded")) {
            line(m, s, say(s));
        }
        return m.menu();
    }

    private void line(ClusterMenu m, String spec, String text) {
        long n = facts.data.rows().stream().filter(r -> facts.data.matches(r, spec)).count();
        m.pick(text, String.valueOf(n), ask.more().equals(spec), () -> ask(ask.more(ask.more().equals(spec) ? "" : spec)));
    }

    /** What is done with the whole list. */
    private JPopupMenu actionsMenu() {
        ClusterMenu m = ClusterMenu.popup();
        boolean has = engine.targets() != null, on = facts != null;
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Cách ghép path...", (c, n) -> Icons.codeBraces(c, n), "{id}, {session}, kiểm thử khớp", this::paths);
        m.item("Gợi ý gộp API...", (c, n) -> Icons.dup(c), "path chỉ khác một đoạn", on, () -> MergeDialog.open(ui));
        m.item("Đánh lại STT...", (c, n) -> Icons.edit(c, n), null, on, () -> SttDialog.open(ui, SttDialog.ANEW));
        m.cluster(Theme.Cluster.SEND);
        int left = unsent().size();
        m.item("Gửi API trong file chưa gửi...", (c, n) -> Icons.sendAll(c, n), has ? left + " API" : "chưa có file chuẩn", left > 0, this::sendListed);
        m.cluster(Theme.Cluster.MINOR);
        m.item("Đọc lại dữ liệu nhóm", (c, n) -> Icons.refresh(c, n), null, ui.project.ready(), () -> {
            ui.project.syncSoon();
            ui.flash("Đang đọc lại workspace và dữ liệu nhóm");
        });
        m.cluster(Theme.Cluster.DANGER);
        m.item("Đếm lại số lần gặp từ 0...", (c, n) -> Icons.refresh(c, n), null, has, this::countAgain);
        return m.menu();
    }

    /** {id}, {session}, ... in the paths of the file, and a try-out of which call goes to which row. */
    private void paths() {
        List<Row> of = table.picked();
        TargetEntry at = of.size() == 1 && facts != null ? facts.data.entry(of.get(0)) : null;
        ExcelPlaceholderDialog.show(panel, engine, at, () -> {
            ui.tick(true);
            if (ui.project.ready()) {
                ui.project.syncSoon();
            }
        });
    }

    /** APIs of the open account that are in the file and have roles that never sent them. */
    private Map<ApiGroup, List<RoleResult>> unsent() {
        Map<ApiGroup, List<RoleResult>> plan = new java.util.LinkedHashMap<>();
        for (ApiGroup g : engine.groups()) {
            List<RoleResult> rs = g.target() == null ? List.of() : g.results().stream().filter(r -> ResultState.NOT_SENT.equals(r.state())).toList();
            if (!rs.isEmpty()) {
                plan.put(g, rs);
            }
        }
        return plan;
    }

    private void sendListed() {
        Map<ApiGroup, List<RoleResult>> plan = unsent();
        if (plan.isEmpty()) {
            ui.info("Mọi API trong file đã gửi đủ các vai trò.");
            return;
        }
        SiteSend.ask(ui, new SiteSend.Plan(plan, ""), p -> {
            p.rows().forEach(engine::replay);
            engine.log("Xếp hàng gửi " + p.rows().size() + " API có trong file chuẩn.", null);
            ui.flash("Đã xếp hàng gửi " + p.requests() + " request của " + p.rows().size() + " API trong file");
        });
    }

    private void countAgain() {
        if (engine.targets() != null && ui.confirmDialog("Đếm lại từ 0 số lần gặp của mọi dòng trong file chuẩn?\nDanh sách các lần đã gặp cũng xóa theo. API đã bắt không đổi.")) {
            engine.resetHits();
            reload();
            ui.flash("Số lần gặp đếm lại từ 0");
        }
    }

    private JPopupMenu groupMenu() {
        ClusterMenu m = ClusterMenu.popup();
        for (ApiList.By b : ApiList.By.values()) {
            m.pick(b.label, null, ask.by() == b, () -> ask(ask.by(b)));
        }
        m.cluster(Theme.Cluster.MINOR);
        m.item("Mở hết các nhóm", (c, n) -> Icons.chevronsDown(c, n), () -> table.closeAll(false));
        m.item("Thu hết các nhóm", (c, n) -> Icons.chevronsUp(c, n), () -> table.closeAll(true));
        return m.menu();
    }

    /** The people of the project, oneself first. */
    private List<String> people() {
        Set<String> s = new LinkedHashSet<>();
        s.add(ui.project.me());
        ProjectConfig c = ui.project.config();
        c.members.forEach(p -> s.add(p.name()));
        facts.data.people().forEach(p -> s.add(p.person()));
        s.removeIf(Text::blank);
        return List.copyOf(s);
    }

    private void statusLines(ClusterMenu m, String letter, List<Row> of) {
        boolean one = of.size() == 1;
        for (AccStatus st : List.of(AccStatus.DONE, AccStatus.DOING, AccStatus.OOS, AccStatus.DENIED, AccStatus.ERROR, AccStatus.MISSING)) {
            m.pick(st.say, null, one && of.get(0).cell(letter).manual && of.get(0).cell(letter).status == st, () -> status(of, letter, st));
        }
        ProjectData.Cell c = of.get(0).cell(letter);
        long hand = of.stream().filter(r -> r.cell(letter).manual).count();
        m.cluster(Theme.Cluster.MINOR);
        m.item("Về tự động", (k, n) -> Icons.undo(k, n), one && c.found != null ? c.found.status().say.toLowerCase(Locale.ROOT) : hand == 0 ? "chưa đặt tay" : hand + " dòng",
                hand > 0, () -> status(of, letter, null));
    }

    private void whoLines(ClusterMenu m, List<Row> of) {
        for (String p : people()) {
            m.pick(p, null, of.stream().allMatch(r -> r.who.equalsIgnoreCase(p)), () -> give(of, p));
        }
        m.cluster(Theme.Cluster.MINOR);
        m.item("Người khác...", (c, n) -> Icons.plus(c, n), () -> {
            String s = ui.ask("Giao " + count(of) + " cho ai:", "");
            if (!Text.blank(s)) {
                give(of, s.strip());
            }
        });
        m.item("Bỏ giao", (c, n) -> Icons.undo(c, n), null, of.stream().anyMatch(r -> !r.who.isEmpty()), () -> give(of, ""));
    }

    private static String count(List<Row> of) {
        return of.size() == 1 ? of.get(0).method + " " + Text.shortPath(of.get(0).path, 50) : of.size() + " API";
    }

    private List<ApiGroup> local(List<Row> of) {
        return of.stream().flatMap(r -> facts.apis(r).stream()).distinct().toList();
    }

    JPopupMenu menu(String col) {
        List<Row> of = table.picked();
        ClusterMenu m = ClusterMenu.popup();
        if (of.isEmpty()) {
            return m.menu();
        }
        Row one = of.size() == 1 ? of.get(0) : null;
        boolean manage = ui.project.canManage();
        List<ApiGroup> here = local(of);
        if (one != null) {
            m.head(count(of), "STT " + (one.stt.isEmpty() ? "chưa có" : one.stt) + (one.branch.isEmpty() ? "" : ", " + facts.list.shortBranch(one.branch))).full(one.method + " " + one.path);
        } else {
            m.head(of.size() + " API đang chọn");
        }
        m.cluster(Theme.Cluster.VIEW);
        if (one != null) {
            m.item("Mở trên cây", (c, n) -> Icons.branch(c, n), here.isEmpty() ? "tài khoản này chưa gọi" : "Enter", !here.isEmpty(), () -> openTree(here.get(0)));
            if (ui.project.config().shareDetails) {
                m.item("Xem của người khác...", (c, n) -> Icons.users(c, n), () -> TeammateDialog.open(ui, one.id));
            }
        }
        m.cluster(Theme.Cluster.ARRANGE);
        String l = ListCells.letter(col == null ? "" : col);
        for (String x : l != null ? List.of(l) : facts.data.letters().size() == 1 ? facts.data.letters() : List.<String>of()) {
            statusLines(m.sub("Đặt trạng thái " + account(x), (c, n) -> Icons.check(c, n)), x, of);
        }
        if (l == null && facts.data.letters().size() > 1) {
            ClusterMenu s = m.sub("Đặt trạng thái", (c, n) -> Icons.check(c, n));
            facts.data.letters().forEach(x -> statusLines(s.sub(account(x), (c, n) -> Icons.role(c, n)), x, of));
        }
        whoLines(m.sub("Giao cho", (c, n) -> Icons.users(c, n)), of);
        m.item("Ghi chú...", (c, n) -> Icons.edit(c, n), () -> askNote(of));
        if (here.isEmpty()) {
            m.off("Nhãn", (c, n) -> Icons.tag(c, n), "tài khoản này chưa gọi");
        } else {
            ApiMenus.tags(m.sub("Nhãn", (c, n) -> Icons.tag(c, n)), ui, here);
        }
        if (one != null) {
            m.item("Đặt câu hỏi...", (c, n) -> Icons.chat(c, n), () -> question(one, null));
        }
        m.cluster(Theme.Cluster.ARRANGE);
        if (one != null && one.source != ProjectData.Source.STANDARD) {
            String why = ui.project.numbersFixed();
            m.item("Sửa STT...", (c, n) -> Icons.edit(c, n), why == null ? "đang là " + one.stt : "không đổi được lúc này", why == null, () -> SttDialog.ask(ui, one));
        }
        List<Row> out = of.stream().filter(r -> r.excluded).toList(), in = of.stream().filter(r -> !r.excluded).toList(), beside = in.stream().filter(r -> !r.source.inList()).toList();
        String may = manage ? null : "chỉ PIC và PIC phụ";
        if (!beside.isEmpty()) {
            m.item("Thêm vào danh sách", (c, n) -> Icons.plus(c, n), may, manage, () -> add(beside));
        }
        if (!in.isEmpty()) {
            m.item("Loại khỏi danh sách", (c, n) -> Icons.hide(c, n), may, manage, () -> leaveOut(in));
        }
        if (!out.isEmpty()) {
            m.item("Đưa lại vào danh sách", (c, n) -> Icons.undo(c, n), may, manage, () -> takeBack(out));
        }
        m.cluster(Theme.Cluster.MINOR);
        ClusterMenu copy = m.sub("Chép", (c, n) -> Icons.copy(c));
        copy.item(one != null ? "Chép path" : "Chép " + of.size() + " path", (c, n) -> Icons.copy(c), () -> Ui.copyToClipboard(String.join("\n", of.stream().map(r -> r.path).toList())));
        copy.item("Chép dòng để dán vào Excel", (c, n) -> Icons.copy(c), "Ctrl+C", () -> Ui.copyToClipboard(table.copy(false)));
        copy.item("Chép dòng kèm tên cột", (c, n) -> Icons.copy(c), () -> Ui.copyToClipboard(table.copy(true)));
        if (of.size() > 1) {
            m.item("Xuất " + of.size() + " dòng này...", (c, n) -> Icons.download(c, n), () -> export(of));
        }
        return m.menu();
    }

    // ------------------------------------------------------------------ setting things
    /** Something that can be taken back was done. */
    void done(String what, Callable<String> back) {
        steps.push(new Step(what, ui.project.store(), back));
        while (steps.size() > 50) {
            steps.removeLast();
        }
        undo.setEnabled(true);
        undo.setToolTipText("Hoàn tác: " + what + " (Ctrl+Z)");
    }

    void undo() {
        table.stopEdit();
        Step s = steps.poll();
        undo.setEnabled(!steps.isEmpty());
        undo.setToolTipText(steps.isEmpty() ? "Lấy lại việc vừa làm trên trang này (Ctrl+Z)" : "Hoàn tác: " + steps.peek().what() + " (Ctrl+Z)");
        if (s == null || !ui.project.ready() || ui.project.store() != s.project()) {
            return;
        }
        String left;
        try {
            left = s.back().call();
        } catch (Exception e) {
            left = "Không hoàn tác được: " + DialogFrame.message(e);
        }
        ui.flash(left.isEmpty() ? "Đã hoàn tác: " + s.what() : left);
    }

    private void put(Collection<SyncRecord> now, String what) {
        if (now.isEmpty()) {
            return;
        }
        RowEdits.Step s = ui.project.edit(now, what);
        done(what, () -> {
            int left = ui.project.undo(s);
            return left == 0 ? "" : left == s.back().size() ? "Người khác đã sửa lại sau bạn nên giữ nguyên" : "Đã hoàn tác, trừ " + left + " chỗ người khác đã sửa sau bạn";
        });
        ui.toastPane.showUndoToast(what, "Hoàn tác", this::undo);
    }

    void status(List<Row> of, String letter, AccStatus st) {
        String me = ui.project.me();
        List<Row> to = st == null ? of.stream().filter(r -> r.cell(letter).manual).toList() : of;
        put(to.stream().map(r -> RowEdits.status(r, letter, st, me)).toList(),
                (st == null ? "Đã đưa " + count(to) + " về tự động" : "Đã đặt " + count(to) + " thành " + st.say.toLowerCase(Locale.ROOT)) + " (" + account(letter) + ")");
    }

    void give(List<Row> of, String person) {
        String me = ui.project.me();
        put(of.stream().filter(r -> !r.who.equals(person)).map(r -> RowEdits.who(r, person, me)).toList(),
                person.isEmpty() ? "Đã bỏ giao " + count(of) : "Đã giao " + count(of) + " cho " + person);
    }

    private void askNote(List<Row> of) {
        long had = of.stream().filter(r -> !r.note.isEmpty()).count();
        boolean one = of.size() == 1;
        String s = ui.ask("Ghi chú cho " + count(of) + ":" + (one || had == 0 ? "" : "\n" + had + " API đã có ghi chú sẽ được thay bằng ghi chú này."), one ? of.get(0).note : "");
        if (s != null) {
            note(of, s.strip());
        }
    }

    void note(List<Row> of, String text) {
        String me = ui.project.me();
        put(of.stream().filter(r -> !r.note.equals(text)).map(r -> RowEdits.note(r, text, me)).toList(), (text.isEmpty() ? "Đã xóa ghi chú của " : "Đã ghi chú cho ") + count(of));
    }

    private void list(java.util.function.Function<ProjectConfig, ListMembers.Step> change, String what) {
        ProjectConfig c = ui.project.config();
        ListMembers.Step s = change.apply(c);
        if (s.nothing()) {
            return;
        }
        ui.project.saveConfig(what);
        ui.project.edited();
        done(what, () -> {
            ListMembers.undo(ui.project.config(), s);
            ui.project.saveConfig("Hoàn tác: " + what);
            ui.project.edited();
            return "";
        });
        ui.toastPane.showUndoToast(what, "Hoàn tác", this::undo);
    }

    void add(List<Row> of) {
        list(c -> ListMembers.add(c, of), "Đã thêm " + count(of) + " vào danh sách");
    }

    void leaveOut(List<Row> of) {
        list(c -> ListMembers.leaveOut(c, of), "Đã loại " + count(of) + " khỏi danh sách");
    }

    void takeBack(List<Row> of) {
        list(c -> ListMembers.takeBack(c, facts.data, of), "Đã đưa lại " + count(of) + " vào danh sách");
    }

    /**
     * Puts a list in use, null = none any more; the APIs are matched again off the EDT. Without a list, what was said about its rows goes on for
     * the same APIs.
     */
    void use(TargetList now, String what, Runnable after) {
        use(now, what, false, false, after);
    }

    /** V_16.20: a file that has nothing to do with the list until now. */
    void useOther(TargetList now, String what, Runnable after) {
        use(now, what, true, false, after);
    }

    /**
     * @param other its rows are not known by the numbers of the list until now, see {@link themythofcrawl.project.ListsBefore}
     * @param share also for the rest of the team when they had no list until now
     */
    private void use(TargetList file, String what, boolean other, boolean share, Runnable after) {
        TargetList before = engine.targets();
        Object of = ui.project.ready() ? ui.project.store() : null;
        ListUse was = of == null ? null : ListUse.of(ui.project.config());
        ProjectData d = facts == null ? null : facts.data;
        ui.background("list-file", () -> {
            TargetList now = file;
            if (of != null && other) {
                now = themythofcrawl.project.ListsBefore.numbered(ui.project.store(), before, file);
            }
            if (of != null && (other || file == null)) {
                themythofcrawl.project.ListsBefore.keep(ui.project.store(), before);
            }
            List<SyncRecord> said = d == null || !d.hasList() || of == null ? List.of() : RowEdits.withoutList(d, now, ui.project.store(), ui.project.me());
            RowEdits.Step kept = said.isEmpty() ? null : RowEdits.put(ui.project.store(), said, ui.project.me(), what);
            give(now, was == null ? null : was.with(now, ui.project.canManage(), share));
            return new Used(now, kept);
        }, x -> {
            TargetList now = x.list;
            RowEdits.Step kept = x.kept;
            if (of == null || !ui.project.ready() || ui.project.store() != of) {
                return;
            }
            done(what, () -> {
                if (engine.targets() != now) {
                    return "File chuẩn đã đổi từ lúc đó nên giữ nguyên";
                }
                ui.background("list-file", () -> {
                    if (kept != null) {
                        RowEdits.undo(ui.project.store(), kept, ui.project.me());
                    }
                    give(before, was);
                    return "";
                }, y -> { });
                return "";
            });
            ui.toastPane.showUndoToast(what, "Hoàn tác", this::undo);
            if (after != null) {
                after.run();
            }
        });
    }

    private record Used(TargetList list, RowEdits.Step kept) {
    }

    /** What the project says about its list: the shared one, since when there is none, and whether rows come from a file at all. */
    private record ListUse(String shared, long none, ProjectConfig.BaselineMode from) {
        static ListUse of(ProjectConfig c) {
            return new ListUse(c.targetsJson, c.noListUntil, c.baseline);
        }

        /** With {@code t} in use, null = none: the other accounts of this machine still have the old one, so it is said here that it does not count. */
        ListUse with(TargetList t, boolean manage, boolean share) {
            return t == null ? new ListUse(shared, System.currentTimeMillis(), from)
                    : new ListUse((shared != null || share) && manage ? t.toJson() : shared, none, from == ProjectConfig.BaselineMode.FROM_A ? ProjectConfig.BaselineMode.BOTH : from);
        }

        void put(ProjectConfig c) {
            c.targetsJson = shared;
            c.noListUntil = none;
            c.baseline = from;
        }
    }

    /** Off the EDT. Everybody in the project uses the same list when it is shared. */
    private void give(TargetList t, ListUse use) {
        engine.setTargets(t);
        if (use == null || !ui.project.ready()) {
            return;
        }
        use.put(ui.project.config());
        ui.project.saveConfig(t == null ? "Bỏ file chuẩn" : "Dùng file chuẩn " + t.source() + " (" + t.size() + " API)");
    }

    /** The list as it stands becomes the standard file, with the numbers it has. */
    void asStandard() {
        ProjectData d = facts == null ? ui.project.data() : facts.data;
        if (d == null || !ui.project.canManage()) {
            ui.flash("Chỉ PIC và PIC phụ làm được việc này");
            return;
        }
        int n = ListMembers.forFile(d).size();
        if (n == 0) {
            ui.flash("Danh sách chưa có API nào");
            return;
        }
        if (!ui.confirmDialog("Tạo file chuẩn từ " + n + " API đang có trong danh sách?\nFile nằm trong thư mục excel-chuan của dự án. Hoàn tác được trên trang Danh sách API.")) {
            return;
        }
        java.nio.file.Path to = ui.project.store().dir().resolve("excel-chuan").resolve("Danh_sach_chuan_" + themythofcrawl.project.ProjectStore.safe(ui.project.config().name) + ".xlsx");
        ui.background("list-own", () -> {
            themythofcrawl.project.ProjectStore.write(to, ListMembers.asFile(d));
            ListFile f = ListFile.open(to, null);
            return f.plan(f.guess, null).raw().withFile(to.toString(), to.toString(), 0).loadedAt(System.currentTimeMillis());
        }, t -> use(t, "Đã lấy " + t.size() + " API làm file chuẩn", true, true, null));
    }

    void loadFile() {
        BaselineDialog.open(ui);
    }

    // ------------------------------------------------------------------ going elsewhere
    private void openTree(ApiGroup g) {
        ui.jumpToTreeBranchOrApi(g, null, false);
    }

    private void question(Row r, ProjectData.QaRef q) {
        List<ApiGroup> here = facts.apis(r);
        ApiGroup g = q != null && q.local() ? here.stream().filter(x -> x.gid() == q.gid()).findFirst().orElse(here.isEmpty() ? null : here.get(0)) : here.isEmpty() ? null : here.get(0);
        if (q != null) {
            ui.qaPage.open(q.item().id());
        } else if (g == null) {
            ui.info("Tài khoản đang mở chưa gọi API này nên chưa gắn câu hỏi vào được.");
        } else {
            ui.qaPage.ask(g);
        }
    }

    /** V_16.20: the table as it stood at one moment. */
    record Shown(ListFacts facts, List<Row> rows, List<String> cols, ApiList.View view) {
        /** What the files call the columns the page shows, in its order. */
        List<String> ids() {
            return cols.stream().map(c -> ListCells.letter(c) != null ? Columns.ACCOUNTS : COLS.getOrDefault(c, c)).distinct().toList();
        }

        /** Every column there is, those of the page first: the user can also take one the page does not show. Not for the EDT. */
        Given given(Labels words) {
            List<String> letters = facts.data.letters(), cols = new ArrayList<>(this.cols);
            for (String c : Columns.ALL) {
                if (!c.equals(Columns.ACCOUNTS) && !cols.contains(c)) {
                    cols.add(c);
                } else if (c.equals(Columns.ACCOUNTS) && cols.stream().noneMatch(x -> ListCells.letter(x) != null)) {
                    letters.forEach(l -> cols.add(Columns.ACC_PREFIX + l));
                }
            }
            COLS.keySet().stream().sorted().filter(c -> !cols.contains(c)).forEach(cols::add);
            List<String> heads = cols.stream().map(c -> ListCells.letter(c) != null ? ListCells.header(c, facts.data, view)
                    : c.equals(Columns.PATH) && view == ApiList.View.FILE ? "@list.FILE" : OWN.contains(c) ? "@list." + c : "").toList();
            Given.Rows out = new Given.Rows();
            for (Row r : rows) {
                out.row(r.id, cells(facts, r, cols, letters, words));
            }
            return out.of(cols.stream().map(c -> COLS.getOrDefault(c, c)).toList(), heads, widths(cols));
        }
    }

    /** The columns only this page has, as the files call them. */
    private static final java.util.Map<String, String> COLS = java.util.Map.of(ListCells.POS, "F_PLACE", ListCells.STATE, "STATE_FILE", ApiList.MET, "MET", ListCells.APIS, "APIS_HERE");

    /** Headings of this page that are other words than those of the reports. */
    private static final Set<String> OWN = Set.of(Columns.QA, Columns.BUGS, Columns.BRANCH, Columns.TAGS, Columns.INFO, ListCells.APIS);

    /** The rows the user picked for a file, empty = all that are shown. */
    private Set<String> picked = Set.of();

    /** Null = the page was not opened yet. */
    Shown asShown() {
        if (facts == null) {
            return null;
        }
        List<Row> all = table.shown().all(), l = all.stream().filter(r -> picked.contains(r.id)).toList();
        return new Shown(facts, l.isEmpty() ? List.copyOf(all) : l, columns(), ask.view());
    }

    /** Changes when {@link #asShown} does. */
    Object sign() {
        return facts == null ? "" : List.of(System.identityHashCode(facts), System.identityHashCode(table.shown()), columns(), ask.view(), picked);
    }

    /** The file with the picked rows is done, the next one has them all again. */
    void exported() {
        picked = Set.of();
    }

    private List<String> columns() {
        List<String> cols = new ArrayList<>(ListCells.FROZEN);
        if (ask.by() == ApiList.By.BRANCH && !table.columns().contains(Columns.BRANCH) && ask.view() != ApiList.View.FILE) {
            cols.add(Columns.BRANCH);
        }
        cols.addAll(table.columns());
        return cols;
    }

    static List<Object> cells(ListFacts f, Row r, List<String> cols, List<String> letters, Labels words) {
        List<Object> line = new ArrayList<>();
        for (String c : cols) {
            line.add(ListCells.letter(c) != null || Columns.ALL.contains(c) && !c.equals(Columns.QA) ? ProjectWorkbook.value(f.data, r, c, letters, words, false)
                    : c.equals(ListCells.STATE) ? ListCells.said(r, f, words) : words.say(ListCells.text(r, c, f)));
        }
        return line;
    }

    private static int[] widths(List<String> cols) {
        return cols.stream().mapToInt(c -> c.equals(Columns.PATH) ? 60 : Math.max(8, ListCells.width(c) / 7)).toArray();
    }

    /** The rows and columns as they stand, or only {@code of}, as an Excel file. */
    void export(List<Row> of) {
        if (facts != null) {
            picked = of == null ? Set.of() : of.stream().map(r -> r.id).collect(java.util.stream.Collectors.toSet());
            ui.exportPage.export(themythofcrawl.export.ExportSpec.LISTED);
        }
    }

    /** Branch colours and signs of the tree. */
    private final class Tones implements ListTable.Branches {
        @Override
        public Theme.Token tone(Theme t, String branch) {
            return ui.treeTab.tree.look() == null ? null : ui.treeTab.tree.look().tokenOf(t, branch);
        }

        @Override
        public Icon icon(Theme t, String branch, int size) {
            return Icons.nodeIcon(engine.nodeTypeOf(Hierarchy.normalize(branch)), t, size, tone(t, branch));
        }
    }

    // ------------------------------------------------------------------ what the table and the pane ask for
    private final class Does implements ListTable.Does, ListSide.Does {
        @Override
        public void picked() {
            ListPage.this.picked();
        }

        @Override
        public void open(Row r, String col) {
            List<ApiGroup> here = facts.apis(r);
            if (Columns.QA.equals(col) && !r.qa.isEmpty()) {
                question(r, r.qa.get(0));
            } else if (Columns.BUGS.equals(col) && ListCells.bugs(r) > 0) {
                openBugs(r);
            } else if (!here.isEmpty()) {
                ListPage.this.openTree(here.get(0));
            } else if (ui.project.config().shareDetails && r.cells.values().stream().anyMatch(c -> c.apis > 0)) {
                TeammateDialog.open(ui, r.id);
            } else {
                Ui.hint(table.fixed, "Tài khoản đang mở chưa gọi API này nên không có trên cây");
            }
        }

        @Override
        public void status(String letter, Component on, Rectangle at) {
            List<Row> of = table.picked();
            if (of.isEmpty()) {
                return;
            }
            ClusterMenu m = ClusterMenu.popup().head(account(letter), count(of));
            statusLines(m, letter, of);
            m.menu().show(on, at.x, at.y + at.height);
        }

        @Override
        public void status(String letter, Component on) {
            status(letter, on, new Rectangle(0, 0, 0, on.getHeight()));
        }

        @Override
        public void who(Component on) {
            ClusterMenu m = ClusterMenu.popup();
            whoLines(m, table.picked());
            m.menu().show(on, 0, on.getHeight() + 2);
        }

        @Override
        public void write(Row r, String col, String text) {
            String me = ui.project.me();
            switch (col) {
                case Columns.NOTE -> note(List.of(r), text);
                case Columns.FN -> put(List.of(RowEdits.name(r, text, me)), "Đã đổi tên chức năng của " + count(List.of(r)));
                case Columns.WHO -> give(List.of(r), text);
                case Columns.STT -> SttDialog.typed(ui, r.key, text);
                default -> throw new IllegalArgumentException(col);
            }
        }

        @Override
        public void sort(String col) {
            ask(ask.sorted(col));
        }

        @Override
        public void menu(Component on, Point at, String col) {
            ListPage.this.menu(col).show(on, at.x, at.y);
        }

        @Override
        public void arranged(List<String> cols) {
            choose(ask.view(), cols);
        }

        @Override
        public void edited() {
            ListPage.this.edited();
        }

        @Override
        public void fix(Row r, ListCheck.Problem p, ListCheck.Fix f) {
            TargetList t = engine.targets();
            if (t == null) {
                return;
            }
            TargetList now = ListCheck.fix(t, p, f);
            if (now != t) {
                use(now, f == ListCheck.Fix.KEEP ? "Giữ nguyên STT " + r.stt : f == ListCheck.Fix.DROP ? "Đã bỏ STT " + r.stt + " khỏi danh sách" : "Đã sửa STT " + r.stt + " (" + f.label().toLowerCase(Locale.ROOT) + ")", null);
            }
        }

        @Override
        public void addToFile(Row r) {
            add(List.of(r));
        }

        @Override
        public void takeBack(Row r) {
            ListPage.this.takeBack(List.of(r));
        }

        @Override
        public void close() {
            openSide(false);
        }

        @Override
        public void openTree(int gid) {
            ApiGroup g = engine.group(gid);
            if (g != null) {
                ListPage.this.openTree(g);
            }
        }

        @Override
        public void openOthers(Row r) {
            TeammateDialog.open(ui, r.id);
        }

        @Override
        public void question(Row r, ProjectData.QaRef q) {
            ListPage.this.question(r, q);
        }

        @Override
        public void openBugs(Row r) {
            ui.selectTab(ui.bugs.panel);
        }

        @Override
        public List<JButton> many() {
            List<Row> of = table.picked();
            List<JButton> out = new ArrayList<>();
            for (String l : facts.data.letters()) {
                BarButton b = new BarButton("Đặt trạng thái " + account(l)).glyph((c, n) -> Icons.check(c, n)).opens();
                b.addActionListener(Ui.safe(e -> status(l, b)));
                out.add(b);
            }
            BarButton who = new BarButton("Giao cho").glyph((c, n) -> Icons.users(c, n)).opens();
            who.addActionListener(Ui.safe(e -> who(who)));
            out.add(who);
            BarButton note = new BarButton("Ghi chú...").glyph((c, n) -> Icons.edit(c, n));
            note.addActionListener(Ui.safe(e -> askNote(table.picked())));
            out.add(note);
            if (!local(of).isEmpty()) {
                BarButton tag = new BarButton("Gắn nhãn").glyph((c, n) -> Icons.tag(c, n)).opens();
                tag.addActionListener(Ui.safe(e -> {
                    ClusterMenu m = ClusterMenu.popup();
                    ApiMenus.tags(m, ui, local(table.picked()));
                    m.menu().show(tag, 0, tag.getHeight() + 2);
                }));
                out.add(tag);
            }
            BarButton xl = new BarButton("Xuất " + of.size() + " dòng này...").glyph((c, n) -> Icons.download(c, n));
            xl.addActionListener(Ui.safe(e -> ListPage.this.export(table.picked())));
            out.add(xl);
            return out;
        }
    }
}
