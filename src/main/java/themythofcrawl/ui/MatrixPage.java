package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.GridBagLayout;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import themythofcrawl.app.Engine;
import themythofcrawl.core.AccessLook;
import themythofcrawl.core.AccessMatrix;
import themythofcrawl.core.AccessMatrix.Verdict;
import themythofcrawl.core.Audit;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.FilterChip;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 Phân quyền > Ma trận: one row for each API, one column for each role. Only what is to be looked at has a coloured ground; what the
 * picked cell means stands below the table. Worked out in the background: the answers of the roles are compared with the one of the crawl.
 */
final class MatrixPage {
    final JPanel panel = new JPanel(new BorderLayout());
    final OneRow bar = new OneRow(Theme.BAR_PAGE);
    final FilterChip all = new FilterChip("", null);
    final Map<AccessLook.Part, FilterChip> parts = new java.util.EnumMap<>(AccessLook.Part.class);
    final SearchField search = new SearchField("Tìm số API, path, nhánh", 22);
    final BarButton expected = new BarButton("Quyền mong đợi...").glyph(Icons::sliders);
    final BarButton export = new BarButton("Xuất").glyph(Icons::export);
    final BarButton more = new BarButton("Thao tác");
    final BarButton send = new BarButton("Gửi vai trò chưa gửi").look(BarButton.Look.SOLID, t -> t.send).glyph(Icons::send);
    final GroupTable table = new GroupTable("Ma trận phân quyền", this::picked).free().freeze(3).under(this::crawls);
    final MatrixFoot foot;
    final EmptyState empty = new EmptyState(t -> Icons.role(t.muted, 28), " ", " ");
    final JButton emptyMain = Ui.solidPrimary("Bỏ lọc", null, () -> this.emptyRun.run());
    boolean stale = true;

    private final MainPanel ui;
    private final Engine engine;
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    private final JScrollPane scroll;
    private final Timer typing = new Timer(140, e -> fill());
    private final AccessMatrix.Memory memory = new AccessMatrix.Memory();
    private Runnable emptyRun = () -> { };
    /** Null until it was worked out once. */
    private AccessMatrix matrix;
    private Map<String, Integer> crawls = Map.of();
    private final Map<String, AccessMatrix.Row> lines = new HashMap<>();
    private List<String> roles = List.of();
    /** The columns before those of the roles. */
    private int first = 3;
    private boolean branches;
    private AccessLook.Part part;
    private boolean working;
    private boolean again;
    private long nextOk;

    MatrixPage(MainPanel ui) {
        this.ui = ui;
        this.engine = ui.engine;
        typing.setRepeats(false);
        foot = new MatrixFoot(ui, new MatrixFoot.Does() {
            @Override
            public void compare() {
                openPicked(true);
            }

            @Override
            public void open() {
                openPicked(false);
            }

            @Override
            public void mark() {
                markPicked();
            }

            @Override
            public void send() {
                sendPicked();
            }
        });
        bars();
        panel.add(ListPage.framed(bar, t -> t.surface), BorderLayout.NORTH);
        scroll = table.frame();
        scroll.setBorder(BorderFactory.createEmptyBorder());
        JPanel box = new JPanel(new GridBagLayout());
        box.setOpaque(false);
        JPanel stack = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        stack.setOpaque(false);
        stack.add(empty, BorderLayout.CENTER);
        emptyMain.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        JPanel cta = Ui.flow(FlowLayout.CENTER, emptyMain);
        cta.setOpaque(false);
        stack.add(cta, BorderLayout.SOUTH);
        box.add(stack);
        middle.add(scroll, "table");
        middle.add(box, "empty");
        panel.add(middle, BorderLayout.CENTER);
        panel.add(foot.panel, BorderLayout.SOUTH);
        scroll.addComponentListener(new ComponentAdapter() {
            private int was;

            @Override
            public void componentResized(ComponentEvent e) {
                if (was != scroll.getWidth()) {
                    was = scroll.getWidth();
                    divide();
                }
            }
        });
        mouse(table.table);
        mouse(table.still());
        roleMenus();
        keys();
        fill();
    }

    private void bars() {
        all.setToolTipText("Mọi API đã bắt");
        all.addActionListener(Ui.safe(e -> only(null)));
        bar.left(all);
        for (AccessLook.Part p : AccessLook.Part.values()) {
            FilterChip c = new FilterChip("", p == AccessLook.Part.LOOK ? t -> t.danger : t -> t.warning);
            c.setToolTipText(p.about);
            c.addActionListener(Ui.safe(e -> only(part == p ? null : p)));
            c.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
            parts.put(p, c);
            bar.left(c);
        }
        all.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        search.setToolTipText("Tìm số API, đường dẫn, nhánh, STT, nhãn (Ctrl+F)");
        search.setPreferredSize(new Dimension(Theme.current().scaled(230), Theme.current().scaled(Theme.CONTROL)));
        search.onChange(q -> typing.restart());
        Ui.key(search, "DOWN", () -> table.table.requestFocusInWindow());
        Ui.key(search, "ESCAPE", () -> search.setText(""));
        expected.setToolTipText("Nhánh nào chỉ dành cho vai trò nào. Vai trò khác mà vẫn gọi được thì ô đó ghi Vi phạm");
        expected.addActionListener(Ui.safe(e -> ExpectedForm.open(ui)));
        bar.right(expected, search).squeeze("rules", expected);
        export.setToolTipText("Xuất ma trận và danh sách ô cần xem");
        export.opens(this::exportMenu);
        more.setToolTipText("Việc khác với API đang chọn, hoặc với cả trang");
        more.opens(this::menu);
        send.setToolTipText("Gửi tới site mọi vai trò còn ghi Chưa gửi");
        send.addActionListener(Ui.safe(e -> sendRest()));
    }

    /** What stands at the right of the page row while this page is open. */
    Component[] tools() {
        return new Component[] {export, more, send};
    }

    private void keys() {
        Ui.onDoubleClick(table.table, () -> openPicked(false));
        Ui.onDoubleClick(table.still(), () -> openPicked(false));
        Ui.key(table.table, "ENTER", () -> openPicked(false));
        Ui.key(table.table, "F5", this::again);
        Ui.key(table.table, "ESCAPE", () -> table.table.clearSelection());
        Ui.key(table.table, "ctrl C", () -> {
            List<AccessMatrix.Row> l = pickedRows();
            if (!l.isEmpty()) {
                Ui.copyToClipboard(AccessLook.table(roles, l));
                ui.flash("Đã chép " + l.size() + " dòng, dán vào Excel được");
            }
        });
        Ui.key(table.table, "ctrl shift C", () -> ui.copy(pickedApis()));
    }

    private void mouse(JTable t) {
        t.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                popup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                popup(e);
            }

            private void popup(MouseEvent e) {
                int r = t.rowAtPoint(e.getPoint()), c = t.columnAtPoint(e.getPoint());
                if (!e.isPopupTrigger() || r < 0) {
                    return;
                }
                if (!t.isRowSelected(r)) {
                    t.changeSelection(r, Math.max(0, c), false, false);
                }
                Ui.runSafe(t, () -> forPicked(t, e.getX(), e.getY()).menu().show(t, e.getX(), e.getY()));
            }
        });
    }

    // ------------------------------------------------------------------ worked out in the background
    void refreshIfVisible() {
        if (stale && matrix != null && !matrix.rows().isEmpty() && elsewhere()) {
            matrix = null;                                             // another workspace is open: nothing of the old one stays to be clicked
            nextOk = 0;
            fill();
        }
        if (stale && ui.isShowing(panel) && System.currentTimeMillis() >= nextOk) {
            work();
        }
    }

    private boolean elsewhere() {
        Set<ApiGroup> now = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        now.addAll(engine.groups());
        return matrix.rows().stream().noneMatch(r -> now.contains(r.group()));
    }

    /** Other rules about who may use what: the colours of the tree follow too, so not only when this page is open. */
    void rules() {
        atOnce();
    }

    /** V_16.24: one that is being worked out does not know the change yet, so another one follows right behind it, on whatever page the user is. */
    private void atOnce() {
        nextOk = 0;
        behind = working;
        work();
    }

    private boolean behind;

    /** Tính lại: also when nothing changed. */
    void again() {
        atOnce();
        ui.flash("Đang tính lại ma trận");
    }

    private record Found(AccessMatrix matrix, Map<String, Integer> crawls, List<ApiGroup> changed) {
    }

    /** Any thread: the bodies are read here. */
    private Found look(Collection<ApiGroup> gs) {
        Map<ApiGroup, AuditLevel> was = new HashMap<>();
        gs.forEach(g -> was.put(g, Audit.level(g)));
        AccessMatrix m = AccessMatrix.build(engine, gs, memory);
        Map<String, Integer> by = new HashMap<>();
        gs.forEach(g -> g.seenBy().forEach(r -> by.merge(r, 1, Integer::sum)));
        return new Found(m, by, gs.stream().filter(g -> was.get(g) != Audit.level(g)).toList());
    }

    private void work() {
        if (working) {
            again = true;
            return;
        }
        working = true;
        stale = false;
        List<ApiGroup> gs = engine.groups();
        long t0 = System.nanoTime();
        Thread t = new Thread(() -> {
            Found f = null;
            String wrong = null;
            try {
                f = look(gs);
            } catch (RuntimeException x) {
                wrong = DialogFrame.message(x);
                engine.log("Không tính được ma trận: " + x, null);
            }
            Found got = f;
            String said = wrong;
            SwingUtilities.invokeLater(() -> {
                working = false;
                nextOk = System.currentTimeMillis() + Math.min(5000, (System.nanoTime() - t0) / 1_000_000 * 4);
                if (got != null) {
                    take(got);
                } else {
                    foot.wrong(said);
                }
                if (again) {
                    again = false;
                    stale = true;
                }
                if (behind) {
                    behind = false;
                    nextOk = 0;
                    work();
                }
            });
        }, "JCrawl-list-matrix");
        t.setDaemon(true);
        t.start();
        if (matrix == null) {
            blank(true);
        }
    }

    /** At once, in this thread. Only for few APIs. */
    void rebuild() {
        stale = false;
        take(look(engine.groups()));
    }

    private void take(Found f) {
        matrix = f.matrix;
        crawls = f.crawls;
        f.changed.forEach(engine.changes()::dirty);                    // their colour is another one now, also on the other pages
        fill();
    }

    AccessMatrix matrix() {
        return matrix;
    }

    // ------------------------------------------------------------------ what is shown
    void only(AccessLook.Part p) {
        part = p;
        fill();
    }

    AccessLook.Part only() {
        return part;
    }

    void clear() {
        part = null;
        search.setText("");
        fill();
    }

    private boolean lets(AccessMatrix.Row r, String q) {
        return q.isEmpty() || GroupTableModel.matchesText(engine, r.group(), q);
    }

    void fill() {
        typing.stop();
        List<AccessMatrix.Row> rows = matrix == null ? List.of() : matrix.rows();
        String q = Text.nz(search.getText()).trim().toLowerCase(java.util.Locale.ROOT);
        List<AccessMatrix.Row> here = rows.stream().filter(r -> lets(r, q)).toList();
        all.set("Tất cả", String.valueOf(here.size()), part == null);
        parts.forEach((p, c) -> {
            long n = here.stream().filter(p::is).count();
            c.set(p.label, String.valueOf(n), part == p);
            bar.want(c, n > 0 || part == p);
        });
        String role = pickedRole();
        roles = matrix == null ? List.of() : matrix.roles();
        lines.clear();
        List<AccessMatrix.Row> shown = here.stream().filter(r -> part == null || part.is(r)).toList();
        shown.forEach(r -> lines.put(id(r.group()), r));
        boolean hosts = shown.stream().map(r -> r.group().service().hostLabel()).distinct().limit(2).count() > 1;
        plan(shown, hosts);
        table.show(shown.stream().map(r -> line(r, hosts)).toList());
        table.side(role == null || !roles.contains(role) ? -1 : first + roles.indexOf(role));
        table.widths(widths);
        boolean unsent = rows.stream().anyMatch(AccessLook.Part.UNSENT::is);
        send.setEnabled(unsent);
        send.setToolTipText(unsent ? "Gửi tới site mọi vai trò còn ghi Chưa gửi" : "Không còn vai trò nào chưa gửi");
        int rules = engine.expectedAccess().rules().size();
        expected.setText(rules == 0 ? "Quyền mong đợi..." : "Quyền mong đợi (" + rules + ")");
        foot.total(matrix == null ? "" : (shown.size() < rows.size() ? "Đang xem " + shown.size() + " trong " : "") + AccessLook.total(matrix));
        blank(shown.isEmpty() || roles.isEmpty());
        picked();
    }

    private static String id(ApiGroup g) {
        return String.valueOf(g.gid());
    }

    private Line line(AccessMatrix.Row r, boolean hosts) {
        ApiGroup g = r.group();
        List<Cell> c = new ArrayList<>();
        c.add(Cell.api(g.gid()));
        c.add(Cell.method(g.method()));
        if (hosts) {
            c.add(Cell.in(g.service().hostLabel(), t -> t.neutral));
        }
        c.add(Cell.path(g.shownPath()));
        if (branches) {
            c.add(new Cell(Hierarchy.leaf(g.branch()), t -> t.neutral, GroupTable.Look.PLAIN, "", null, g.branch()));
        }
        boolean ruled = engine.expectedAccess().match(g.branch()) != null;
        for (String role : roles) {
            AccessMatrix.Cell x = r.cells().get(role);
            boolean look = x != null && x.verdict().finding;
            c.add(new Cell(AccessLook.said(x), tone(x), look ? GroupTable.Look.CHIP : GroupTable.Look.PLAIN, "",
                    AccessLook.rank(x) * 1000 + (x == null || x.status() == null ? 0 : x.status()), role + ": " + AccessLook.why(x, ruled)));
        }
        return new Line(id(g), "", c, null, t -> lane(t, g.branch()));
    }

    private Theme.Token lane(Theme t, String branch) {
        Theme.Token k = ui.treeTab == null || ui.treeTab.tree.look() == null ? null : ui.treeTab.tree.look().tokenOf(t, branch);
        return k == null ? t.slate : k;
    }

    /** Null = the plain colour of words. */
    static Function<Theme, Theme.Token> tone(AccessMatrix.Cell c) {
        return c == null ? t -> t.neutral : switch (c.verdict()) {
            case SEEN_OK -> t -> t.success;
            case DENIED_OK -> null;
            case BAC, VIOLATION, SEEN_DENIED, ERROR -> t -> t.danger;
            case DIFF -> t -> t.info;
            case UNKNOWN_OK, STALE_ID -> t -> t.warning;
            case NOT_SENT -> t -> t.neutral;
        };
    }

    /** The grey line under the name of a role. */
    private String crawls(int column) {
        String role = role(column);
        return role == null ? null : crawls.containsKey(role) ? "thấy " + crawls.get(role) + " API" : "chưa crawl";
    }

    private String role(int column) {
        return column < first || column - first >= roles.size() ? null : roles.get(column - first);
    }

    // ------------------------------------------------------------------ how wide the columns are
    private int[] widths = new int[0];
    private int[] best = new int[0], least = new int[0];
    private boolean hosted;

    /** The columns for these rows, in the room there is. */
    private void plan(List<AccessMatrix.Row> rows, boolean hosts) {
        Theme t = Theme.current();
        FontMetrics words = table.table.getFontMetrics(t.baseFont), chip = table.table.getFontMetrics(t.smallBoldFont),
                name = table.table.getFontMetrics(t.boldFont), low = table.table.getFontMetrics(t.smallFont);
        best = new int[roles.size()];
        least = new int[roles.size()];
        for (int i = 0; i < roles.size(); i++) {
            String role = roles.get(i);
            int cell = low.stringWidth(crawls.containsKey(role) ? "thấy " + crawls.get(role) + " API" : "chưa crawl");
            Set<String> said = rows.stream().map(r -> r.cells().get(role)).map(x -> (x != null && x.verdict().finding ? "!" : " ") + AccessLook.said(x))
                    .collect(Collectors.toSet());
            for (String s : said) {
                cell = Math.max(cell, s.charAt(0) == '!' ? chip.stringWidth(s.substring(1)) + 14 : words.stringWidth(s.substring(1)));
            }
            int cut = CellPaint.half(role, name), half = cut == 0 ? name.stringWidth(role)
                    : Math.max(name.stringWidth(role.substring(0, cut).stripTrailing()), name.stringWidth(role.substring(cut)));
            least[i] = Math.max(cell, Math.min(half, t.scaled(150))) + 16;
            best[i] = Math.max(cell, Math.min(name.stringWidth(role), t.scaled(200)) + t.scaled(14)) + 16;
        }
        hosted = hosts;
        measure();
        List<Column> cs = new ArrayList<>(List.of(new Column("API", 56, 44, 0), new Column("Method", 84, 70, 0)));
        if (hosts) {
            cs.add(new Column("Host", 150, 80, 0));
        }
        cs.add(new Column("Đường dẫn", 300, 120, 0));
        if (branches) {
            cs.add(new Column("Nhánh", 180, 100, 0));
        }
        first = cs.size();
        roles.forEach(r -> cs.add(new Column(r, 100, 60, 0)));
        table.freeze(first);
        table.columns(cs);
    }

    /** Whether there is room for the branch, and how wide every column gets. */
    private void measure() {
        Theme t = Theme.current();
        int bars = scroll == null || !scroll.getVerticalScrollBar().isVisible() ? 0 : scroll.getVerticalScrollBar().getPreferredSize().width;
        int room = scroll == null || scroll.getWidth() <= 0 ? t.scaled(1100) : scroll.getWidth() - bars;
        int own = t.scaled(56) + t.scaled(84) + (hosted ? t.scaled(150) : 0), wide = java.util.Arrays.stream(best).sum(), tight = java.util.Arrays.stream(least).sum();
        int path = room - own - wide, usual = t.scaled(270);
        branches = path >= t.scaled(520);
        int branch = branches ? t.scaled(200) : 0;
        int[] role = best.clone();
        if (path < usual && role.length > 0) {
            int less = Math.min(usual - path, wide - tight);                  // the roles give what they can spare
            for (int i = 0; i < role.length; i++) {
                role[i] = wide == tight ? least[i] : best[i] - (int) ((long) less * (best[i] - least[i]) / (wide - tight));
            }
            path = room - own - java.util.Arrays.stream(role).sum();
            if (path < t.scaled(200)) {                                       // they do not all fit: they move sideways, the API stays
                path = Math.max(t.scaled(200), Math.min(usual, room * 45 / 100 - own));
            }
        } else if (role.length > 0) {
            path -= branch;
            int more = Math.max(0, path - t.scaled(480)) / role.length;       // a path does not need half a screen
            for (int i = 0; i < role.length; i++) {
                int d = Math.max(0, Math.min(more, t.scaled(170) - role[i]));
                role[i] += d;
                path -= d;
            }
        }
        List<Integer> w = new ArrayList<>(List.of(t.scaled(56), t.scaled(84)));
        if (hosted) {
            w.add(t.scaled(150));
        }
        w.add(path);
        if (branches) {
            w.add(branch);
        }
        for (int r : role) {
            w.add(r);
        }
        widths = w.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Another width of the window. */
    private void divide() {
        boolean was = branches;
        measure();
        if (was != branches) {
            fill();
        } else {
            table.widths(widths);
        }
    }

    // ------------------------------------------------------------------ nothing to show
    private void blank(boolean none) {
        cards.show(middle, none ? "empty" : "table");
        if (!none) {
            return;
        }
        emptyMain.setVisible(true);
        if (matrix == null) {
            empty.setMessage("Đang tính ma trận", "So response của từng vai trò với lúc crawl.");
            emptyMain.setVisible(false);
        } else if (matrix.rows().isEmpty()) {
            empty.setMessage("Chưa có API nào", "Bắt API ở trang Thu thập trước. Mỗi API là một dòng ở đây, mỗi vai trò là một cột.");
            act("Mở Thu thập", () -> ui.selectTab(ui.treeTab.panel));
        } else if (matrix.roles().isEmpty()) {
            empty.setMessage("Chưa bật vai trò nào", "Mỗi API được gửi lại bằng từng vai trò để xem ai gọi được. Thêm token hoặc cookie của từng vai trò trước.");
            act("Mở Vai trò", () -> ui.selectTab(ui.roles.panel));
        } else if (part == AccessLook.Part.LOOK && search.getText().isBlank()) {
            long unsent = matrix.rows().stream().filter(AccessLook.Part.UNSENT::is).count();
            empty.setMessage("Không có ô nào cần xem", unsent == 0 ? "Mọi vai trò đã gửi, không vai trò nào gọi được thứ không nên gọi."
                    : "Còn " + unsent + " API có vai trò chưa gửi, gửi rồi mới biết hết.");
            act("Xem cả " + matrix.rows().size() + " API", this::clear);
        } else {
            empty.setMessage("Không có API nào khớp", "Đang có " + matrix.rows().size() + " API" + (part == null ? "" : ", đang lọc: " + part.label)
                    + (search.getText().isBlank() ? "" : ", chữ \"" + search.getText().trim() + "\"") + ".");
            act("Bỏ lọc", this::clear);
        }
    }

    private void act(String text, Runnable run) {
        emptyMain.setText(text);
        emptyRun = run;
    }

    // ------------------------------------------------------------------ what is picked
    List<AccessMatrix.Row> pickedRows() {
        return table.pickedIds().stream().map(lines::get).filter(java.util.Objects::nonNull).toList();
    }

    List<ApiGroup> pickedApis() {
        return pickedRows().stream().map(AccessMatrix.Row::group).toList();
    }

    private AccessMatrix.Row current() {
        return lines.get(Text.nz(table.current()));
    }

    /** The role of the picked cell, null = the row as a whole. */
    String pickedRole() {
        return role(table.column());
    }

    /** Also from a test: this API and this role; {@code role} null = the row. */
    boolean pick(ApiGroup g, String role) {
        if (!lines.containsKey(id(g))) {
            clear();
        }
        int i = role == null ? -1 : roles.indexOf(role);
        return table.pick(id(g), i < 0 ? -1 : first + i);
    }

    private RoleResult result(ApiGroup g, String role) {
        return role == null ? null : g.results().stream().filter(r -> role.equals(r.roleKey())).findFirst().orElse(null);
    }

    private void picked() {
        if (foot == null) {
            return;                                                    // the table tells while the page is being built
        }
        List<AccessMatrix.Row> l = pickedRows();
        AccessMatrix.Row r = current();
        String role = pickedRole();
        if (r == null) {
            foot.none();
        } else if (l.size() > 1) {
            foot.many(l.size());
        } else {
            foot.show(r, role, engine.expectedAccess().match(r.group().branch()) != null);
        }
    }

    private void openPicked(boolean compare) {
        AccessMatrix.Row r = current();
        if (r == null) {
            return;
        }
        RoleResult of = result(r.group(), pickedRole());
        ui.jumpToGroup(r.group(), of);
        if (of != null) {
            ui.api.pane.pick(of);
        }
        if (compare && of != null) {
            ui.api.pane.open(ApiPane.View.DIFF);
        }
    }

    private void markPicked() {
        AccessMatrix.Row r = current();
        if (r == null) {
            return;
        }
        String role = pickedRole();
        AccessMatrix.Cell c = role == null ? null : r.cells().get(role);
        BugMark.Type type = c == null ? null : c.verdict() == Verdict.VIOLATION ? BugMark.Type.PRIVILEGE : BugMark.Type.IDOR;
        BugForm.mark(ui, r.group(), type, Text.nz(role), AccessLook.evidence(r.group(), c));
    }

    private void sendPicked() {
        AccessMatrix.Row r = current();
        RoleResult of = r == null ? null : result(r.group(), pickedRole());
        if (of != null) {
            SiteSend.ask(ui, SiteSend.Plan.of(r.group(), List.of(of)), p -> {
                p.rows().forEach(engine::replay);
                ui.flash("Đang gửi " + Text.apiLabel(r.group().gid()) + " bằng " + of.roleName());
            });
        }
    }

    private void sendRest() {
        ui.sendUnsent();
    }

    // ------------------------------------------------------------------ menus
    private ClusterMenu forPicked(Component c, int x, int y) {
        AccessMatrix.Row r = current();
        RoleResult of = r == null || pickedRows().size() > 1 ? null : result(r.group(), pickedRole());
        return ApiMenus.forApis(ui, pickedApis(), new ApiMenus.At(c, x, y, of == null ? List.of() : List.of(of), () -> stale = true));
    }

    JPopupMenu menu() {
        if (pickedRows().isEmpty()) {
            ClusterMenu m = ClusterMenu.popup();
            whole(m);
            return m.menu();
        }
        ClusterMenu m = forPicked(more, 16, 16);
        whole(m.cluster(Theme.Cluster.MINOR).sub("Cả trang", Icons::role));
        return m.menu();
    }

    private void whole(ClusterMenu m) {
        List<ApiGroup> shown = table.ids().stream().map(lines::get).map(AccessMatrix.Row::group).toList();
        m.cluster(Theme.Cluster.SEND);
        m.item("Gửi vai trò chưa gửi", Icons::send, "mọi API", send.isEnabled(), this::sendRest);
        m.item("Gửi lại các API đang hiện", Icons::sendAll, shown.size() + " API", !shown.isEmpty(), () -> ui.send(shown));
        m.cluster(Theme.Cluster.PUSH);
        m.item("Đẩy lên server các API đang hiện...", Icons::upload, shown.size() + " API", !shown.isEmpty(), () -> LoggerExportDialog.openGroups(ui, shown))
                .setToolTipText("Đẩy request, response đang lưu lên server theo dõi. Không gửi lại tới site");
        m.cluster(Theme.Cluster.ROLE);
        CrawlRoleButton.fill(m.sub("Crawl bằng", Icons::role), ui);
        m.item("Quyền mong đợi...", Icons::sliders, () -> ExpectedForm.open(ui));
        m.cluster(Theme.Cluster.MINOR);
        m.item("Tính lại ma trận", Icons::refresh, "F5", this::again);
    }

    /** On the name of a role: what one wants to do about the role itself. */
    private void roleMenus() {
        table.table.getTableHeader().addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                popup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                popup(e);
            }

            private void popup(MouseEvent e) {
                int c = table.table.columnAtPoint(e.getPoint());
                String role = c < 0 ? null : role(table.table.convertColumnIndexToModel(c));
                if (e.isPopupTrigger() && role != null) {
                    Ui.runSafe(table.table, () -> roleMenu(role).menu().show(table.table.getTableHeader(), e.getX(), e.getY()));
                }
            }
        });
    }

    ClusterMenu roleMenu(String role) {
        ClusterMenu m = ClusterMenu.popup();
        int n = crawls.getOrDefault(role, 0);
        m.head(role, n == 0 ? "Chưa crawl bằng vai trò này" : "Thấy " + n + " API khi crawl");
        m.cluster(Theme.Cluster.ROLE);
        boolean now = role.equals(engine.crawlRoleOverride());
        m.check("Đang crawl bằng vai trò này", null, now, on -> {
            engine.setCrawlRoleOverride(on ? role : null);
            ui.syncPicked();
        });
        List<Role> known = engine.roles().all();
        for (int i = 0; i < known.size(); i++) {
            int at = i;
            if (known.get(i).name().equals(role)) {
                m.item("Sửa vai trò này", Icons::edit, () -> ui.jumpToRole(at));
            }
        }
        return m;
    }

    // ------------------------------------------------------------------ files
    private JPopupMenu exportMenu() {
        ClusterMenu m = ClusterMenu.popup();
        m.cluster(Theme.Cluster.PUSH);
        m.item("Xuất Excel (.xlsx)...", Icons::excel, "ma trận và ô cần xem", this::exportExcel);
        m.item("Xuất JSON...", Icons::save, "ô cần xem, cho server quản lý lỗi", this::exportJson);
        return m.menu();
    }

    void exportExcel() {
        ui.exportPage.export(themythofcrawl.export.ExportSpec.ACCESS);
    }

    void exportJson() {
        File f = ui.save("JCrawl_BAC_testcases.json", "JSON", "json");
        if (f != null) {
            ui.put(f, () -> AccessMatrix.build(engine, engine.groups(), memory).findingsJson().getBytes(StandardCharsets.UTF_8), "các ô cần xem ra " + f.getName());
        }
    }
}
