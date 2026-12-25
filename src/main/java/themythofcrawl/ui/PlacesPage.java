package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.Timer;

import themythofcrawl.app.Engine;
import themythofcrawl.app.PlaceMoves;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiTagCatalog;
import themythofcrawl.place.PlaceAdvice;
import themythofcrawl.place.PlaceAdvice.What;
import themythofcrawl.place.PlacementBook;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.FilterChip;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 Hộp việc > Cần xử lý: the APIs that wait for their place, one after the other: Enter takes what is proposed and goes to the next.
 * Beside it what was found twice, the places that are remembered, and every change of a place. What can be taken back is done at once. EDT.
 */
final class PlacesPage {
    private static final String KEY = "tmoc.places.";

    enum Part {
        WAITING("Xếp chỗ", "API đang chờ bạn xác nhận nhánh"), TWICE("Bắt trùng", "API gặp ở nhiều nhánh, và những lần bắt đang ẩn"),
        KEPT("Giữ chỗ", "Mỗi API nhớ nhánh của nó, kể cả khi đã xóa"), LOG("Lịch sử chỗ", "Mọi lần đổi nhánh, ẩn, xóa, mới nhất ở trên");

        final String label, about;

        Part(String label, String about) {
            this.label = label;
            this.about = about;
        }
    }

    /** Why one waits. */
    enum Wait {
        NEW("API mới", t -> t.accent), MOVE("Nên chuyển", t -> t.warning), BACK("Về chỗ cũ", t -> t.info), AGAIN("Trùng", t -> t.dup);

        final String label;
        final Function<Theme, Theme.Token> tone;

        Wait(String label, Function<Theme, Theme.Token> tone) {
            this.label = label;
            this.tone = tone;
        }
    }

    /** How one of several copies stands. */
    enum Seen {
        CHOOSE("Chờ bạn chọn", t -> t.warning), SHOWN("Đang hiện", t -> t.success), HIDDEN("Đang ẩn", t -> t.neutral);

        final String label;
        final Function<Theme, Theme.Token> tone;

        Seen(String label, Function<Theme, Theme.Token> tone) {
            this.label = label;
            this.tone = tone;
        }
    }

    enum Kept {
        HERE("Đang có API", t -> t.success), WAITS("Chờ xếp chỗ", t -> t.warning), GONE("Đã xóa API", t -> t.neutral), NONE("Chưa có chỗ", t -> t.neutral);

        final String label;
        final Function<Theme, Theme.Token> tone;

        Kept(String label, Function<Theme, Theme.Token> tone) {
            this.label = label;
            this.tone = tone;
        }

        static Kept of(PlacementBook.State s) {
            return switch (s) {
                case LIVE -> HERE;
                case PENDING -> WAITS;
                case DELETED -> GONE;
                case NONE -> NONE;
            };
        }
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final OneRow bar = new OneRow(Theme.BAR_PAGE), foot = new OneRow(Theme.BAR_PAGE);
    final SegmentedToggle parts = new SegmentedToggle(Part.WAITING.label, Part.TWICE.label, Part.KEPT.label, Part.LOG.label);
    final Map<Enum<?>, FilterChip> chips = new LinkedHashMap<>();
    /** The history of one API only. */
    final FilterChip one = new FilterChip("", t -> t.accent).cross();
    final SearchField search = new SearchField("Tìm path, nhánh, host", 20);
    final BarButton beside = BarButton.icon(Icons::sidebar, "Khung chi tiết");
    final BarButton add = new BarButton("Thêm chỗ giữ...").glyph(Icons::plus);
    final BarButton actions = new BarButton("Thao tác");
    final JLabel says = Ui.bold(" ");
    final JLabel hint = Ui.muted("Enter để nhận, mũi tên xuống để qua");
    final BarButton move = new BarButton("Chuyển nhánh...").glyph(Icons::move);
    final BarButton stay = new BarButton("Đúng chỗ").glyph(Icons::check);
    final BarButton first = new BarButton("Đặt làm bản gốc").glyph(Icons::star);
    final BarButton only = new BarButton("Chỉ giữ bản gốc").glyph(Icons::hide);
    final BarButton hide = new BarButton("Ẩn").glyph(Icons::hide);
    final BarButton remove = new BarButton("Xóa").glyph(Icons::trash);
    final BarButton open = new BarButton("Mở API").glyph(Icons::api);
    final BarButton again = new BarButton("Cho bắt lại").glyph(Icons::refresh);
    final BarButton forget = new BarButton("Quên chỗ").glyph(Icons::error);
    final BarButton main = new BarButton("").look(BarButton.Look.SOLID, t -> t.accent);
    final GroupTable table;
    final PlacesSide side;
    final EmptyState empty = new EmptyState(t -> Icons.check(t.muted, 28), " ", " ");
    final JButton emptyMain = Ui.solidPrimary("Bỏ lọc", null, () -> this.emptyRun.run());
    boolean stale = true;

    private final MainPanel ui;
    private final Engine engine;
    private final SideSplit split;
    private final JPanel footer;
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    private final Timer typing = new Timer(140, e -> fill());
    private Runnable emptyRun = () -> { };
    private Part part = Part.WAITING;
    private final Map<Part, Enum<?>> chip = new EnumMap<>(Part.class);
    private final Map<Part, String> typed = new EnumMap<>(Part.class);
    private String logKey;
    private List<ApiGroup> waiting = List.of();
    private Map<Integer, PlaceAdvice.Advice> advice = Map.of();
    private final Map<String, Object> lines = new HashMap<>();

    PlacesPage(MainPanel ui) {
        this.ui = ui;
        this.engine = ui.engine;
        typing.setRepeats(false);
        table = new GroupTable("Chỗ của API", this::picked).heads(this::head);
        side = new PlacesSide(ui, new PlacesSide.Does() {
            @Override
            public void to(ApiGroup g, String branch) {
                send(g, branch);
            }

            @Override
            public void first(ApiGroup g) {
                origin(g);
            }

            @Override
            public void refresh(String key, boolean on) {
                tag(Set.of(key), on);
            }

            @Override
            public void twice(String key) {
                clear(Part.TWICE);
                go(Part.TWICE);
                engine.copiesOf(key).stream().findFirst().ifPresent(g -> table.pick(id(g)));
            }

            @Override
            public void kept(String key) {
                PlacesPage.this.kept(key);
            }

            @Override
            public void log(String key) {
                history(key);
            }

            @Override
            public void close() {
                openSide(false);
            }
        });
        bars();
        footer();
        panel.add(ListPage.framed(bar, t -> t.surface), BorderLayout.NORTH);
        JScrollPane s = MainPanel.scroll(table.table);
        s.setBorder(BorderFactory.createEmptyBorder());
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
        middle.add(s, "table");
        middle.add(box, "empty");
        middle.setMinimumSize(new Dimension(Theme.current().scaled(300), 0));
        split = new SideSplit(ui.uiPrefs, KEY, middle, side.panel);
        panel.add(split.split, BorderLayout.CENTER);
        footer = ListPage.framed(foot, t -> t.surfaceAlt);
        panel.add(footer, BorderLayout.SOUTH);
        middle.addComponentListener(new java.awt.event.ComponentAdapter() {
            private boolean was = true;

            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (was != wide()) {
                    was = wide();
                    fill();
                }
            }
        });
        mouse();
        fill();
    }

    // ------------------------------------------------------------------ bars
    private void bars() {
        parts.setFixedHeight(Theme.CONTROL);
        for (Part p : Part.values()) {
            parts.setOptionTooltip(p.ordinal(), p.about);
        }
        parts.onChange(i -> go(Part.values()[i]));
        chip(Wait.values());
        chip(Seen.CHOOSE, Seen.HIDDEN);
        chip(Kept.HERE, Kept.WAITS, Kept.GONE);
        one.setToolTipText("Bấm để xem lịch sử chỗ của mọi API");
        one.addActionListener(Ui.safe(e -> {
            logKey = null;
            fill();
        }));
        search.setToolTipText("Tìm trong đường dẫn, nhánh, host (Ctrl+F)");
        search.setPreferredSize(new Dimension(Theme.current().scaled(220), Theme.current().scaled(Theme.CONTROL)));
        search.onChange(q -> {
            typed.put(part, search.getText());
            typing.restart();
        });
        Ui.key(search, "DOWN", () -> table.table.requestFocusInWindow());
        Ui.key(search, "ESCAPE", () -> search.setText(""));
        beside.setToolTipText("Mở hoặc đóng khung chi tiết");
        beside.addActionListener(Ui.safe(e -> openSide(!split.on())));
        add.setToolTipText("Chọn trước nhánh cho một API chưa bắt được");
        add.addActionListener(Ui.safe(e -> PlaceForm.open(ui, this::kept)));
        actions.setToolTipText("Việc khác của trang này");
        actions.opens(this::actionsMenu);
        bar.left(parts);
        chips.values().forEach(bar::left);
        bar.left(one).right(search, beside).squeeze("chips", chips.values().toArray(new Component[0]));
        List<JButton> own = new ArrayList<>(chips.values());
        own.addAll(List.of(one, beside));
        own.forEach(b -> b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE));
    }

    private void chip(Enum<?>... of) {
        for (Enum<?> k : of) {
            Function<Theme, Theme.Token> tone = k instanceof Wait w ? w.tone : k instanceof Seen s ? s.tone : ((Kept) k).tone;
            FilterChip c = new FilterChip("", tone);
            c.setToolTipText("Bấm để chỉ xem loại này, bấm lần nữa để xem tất cả");
            c.addActionListener(Ui.safe(e -> only(chip.get(part) == k ? null : k)));
            chips.put(k, c);
        }
    }

    private void footer() {
        on(move, "Chọn nhánh khác cho API đang bôi (F2)", () -> move(groups()));
        on(stay, "Để nguyên ở nhánh hiện tại", () -> stay(groups()));
        on(first, "Các lần khác thành bản trùng của lần này", () -> origin(groups().get(0)));
        on(only, "Ẩn mọi lần khác của API đang bôi, chỉ còn bản gốc", this::onlyFirst);
        on(hide, "Ẩn khỏi Thu thập. Vẫn lưu, hiện lại được ở Bắt trùng", () -> hide(groups()));
        on(remove, "Xóa API đang bôi (Delete). Chỗ của nó vẫn được nhớ", this::remove);
        on(open, "Mở API này ở Bảng API", this::openPicked);
        on(again, "Lần sau gặp API này thì bắt lại, không bỏ qua vì trùng", this::again);
        on(forget, "Lần sau bắt được, API vào nhánh đích lúc đó (Delete)", this::forget);
        on(main, "", this::main);
        foot.left(says, hint).right(move, open, first, only, again, stay, hide, remove, forget, main);
        foot.fold("hint", hint).squeeze("words", move, open, first, only, again, stay, hide, remove, forget);
    }

    private static void on(BarButton b, String tip, Runnable run) {
        b.setToolTipText(tip);
        b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        b.addActionListener(Ui.safe(e -> run.run()));
    }

    /** What stands at the right of the page row while this page is open. */
    Component[] tools() {
        return new Component[] {add, actions};
    }

    private JPopupMenu actionsMenu() {
        ClusterMenu m = ClusterMenu.popup();
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Thêm chỗ giữ...", Icons::plus, () -> PlaceForm.open(ui, this::kept));
        m.item("Quản lý nhãn...", Icons::tag, ui::openTagManager);
        if (!engine.book().log().isEmpty()) {
            m.cluster(Theme.Cluster.DANGER);
            m.item("Xóa lịch sử chỗ...", Icons::trash, () -> {
                if (ui.confirmDialog("Xóa toàn bộ lịch sử chỗ? Các chỗ đang giữ vẫn còn, nhưng không hoàn tác được các dòng cũ nữa.")) {
                    engine.book().clearLog();
                    engine.changes().structure();
                    changed();
                }
            });
        }
        m.cluster(Theme.Cluster.MINOR);
        m.item("Hướng dẫn", Icons::info, () -> Ui.popover(actions, part.label, switch (part) {
            case WAITING -> Help.DECIDE;
            case TWICE -> Help.DUPS;
            case KEPT -> Help.PLACES;
            case LOG -> Help.LOG;
        }));
        return m.menu();
    }

    private boolean wide() {
        return middle.getWidth() <= 0 || middle.getWidth() >= Theme.current().scaled(1000);
    }

    void openSide(boolean on) {
        ui.uiPrefs.set(KEY + "pane", on ? "on" : "off");
        fill();
    }

    // ------------------------------------------------------------------ which part, which rows
    Part part() {
        return part;
    }

    void go(Part p) {
        part = p;
        parts.setSelectedIndex(p.ordinal());
        search.setText(typed.getOrDefault(p, ""));
        typing.stop();
        reload();
        if (p == Part.TWICE) {                                   // the one that asks, not the first of its group
            groupsIn().filter(ApiGroup::dupPending).findFirst().ifPresent(g -> table.pick(id(g)));
        }
    }

    private void clear(Part p) {
        chip.remove(p);
        typed.remove(p);
        if (p == Part.LOG) {
            logKey = null;
        }
    }

    void only(Enum<?> k) {
        chip.put(part, k);
        fill();
    }

    /** From another page: this part, everything of it, or only one kind. */
    void show(Part p, Enum<?> kind) {
        clear(p);
        chip.put(p, kind);
        go(p);
    }

    /** From another page: the place this API has; null = all of them. */
    void kept(String key) {
        clear(Part.KEPT);
        go(Part.KEPT);
        if (key != null) {
            table.pick("k" + key);
        }
    }

    void history(String key) {
        clear(Part.LOG);
        logKey = key;
        go(Part.LOG);
    }

    void refreshIfVisible() {
        if (stale && ui.isShowing(panel)) {
            reload();
        }
    }

    void reload() {
        stale = false;
        waiting = engine.pendingGroups().stream().sorted(Comparator.comparingInt(ApiGroup::gid)).toList();
        Map<Integer, PlaceAdvice.Advice> now = new HashMap<>();
        if (!waiting.isEmpty()) {
            PlaceAdvice p = new PlaceAdvice(engine.groups());
            waiting.forEach(g -> now.put(g.gid(), p.of(g, engine.originOf(g.bookKey()))));
        }
        advice = now;
        fill();
    }

    /** Something was done here. */
    private void changed() {
        reload();
        ui.tick(true);
    }

    static Wait kindOf(ApiGroup g, PlaceAdvice.Advice a) {
        return a.what() == What.TWICE ? Wait.AGAIN : a.what() == What.MOVE ? Wait.MOVE : g.placeHint() != null ? Wait.BACK : Wait.NEW;
    }

    static Seen seen(ApiGroup g) {
        return g.hidden() ? Seen.HIDDEN : g.dupPending() ? Seen.CHOOSE : Seen.SHOWN;
    }

    static String which(Engine e, ApiGroup g) {
        return e.isOrigin(g) ? "Bản gốc" : "Lần " + Math.max(2, g.dupNo());
    }

    private static final java.time.format.DateTimeFormatter DAY = java.time.format.DateTimeFormatter.ofPattern("dd/MM");

    /** "25/12 08:49:12" as the other tables say it. */
    static String time(String stamp) {
        String s = Text.nz(stamp);
        if (!s.matches("\\d\\d/\\d\\d \\d\\d:\\d\\d:\\d\\d")) {
            return s;
        }
        java.time.LocalDate now = java.time.LocalDate.now();
        String day = s.substring(0, 5), at = s.substring(6, 11);
        return at + (day.equals(now.format(DAY)) ? " hôm nay" : day.equals(now.minusDays(1).format(DAY)) ? " hôm qua" : " " + day);
    }

    private static String id(ApiGroup g) {
        return "g" + g.gid();
    }

    private String q = "";

    private boolean says(String... words) {
        return q.isEmpty() || Text.fold(String.join(" ", words)).contains(q);
    }

    void fill() {
        typing.stop();
        q = Text.fold(Text.nz(search.getText()).trim());
        lines.clear();
        Map<Enum<?>, Integer> count = new HashMap<>();
        List<Line> out = switch (part) {
            case WAITING -> waiting(count);
            case TWICE -> twice(count);
            case KEPT -> places(count);
            case LOG -> log();
        };
        parts.setOptionText(0, Part.WAITING.label + (waiting.isEmpty() ? "" : " " + waiting.size()));
        int two = part == Part.TWICE ? doubles : (int) engine.copies().values().stream().filter(PlacesPage::several).count();
        parts.setOptionText(1, Part.TWICE.label + (two == 0 ? "" : " " + two));
        long kinds = count.values().stream().filter(n -> n > 0).count();
        chips.forEach((k, c) -> {
            boolean own = k instanceof Wait ? part == Part.WAITING : k instanceof Seen ? part == Part.TWICE : part == Part.KEPT;
            int n = count.getOrDefault(k, 0);
            String label = k instanceof Wait w ? w.label : k instanceof Seen s ? s.label : ((Kept) k).label;
            c.set(label, String.valueOf(n), chip.get(part) == k);
            bar.want(c, own && (chip.get(part) == k || n > 0 && kinds > 1));
        });
        PlacementBook.Record r = logKey == null ? null : engine.book().get(logKey);
        one.set(logKey == null ? "" : r == null ? "Một API" : r.method + " " + Text.shortPath(Text.nz(r.path), 34), "", true);
        bar.want(one, part == Part.LOG && logKey != null);
        if (ui.shell != null) {
            ui.shell.tool(add, part == Part.KEPT);
        }
        table.show(out);
        blank(out.isEmpty());
        boolean pane = !out.isEmpty() && part != Part.LOG && !"off".equals(ui.uiPrefs.get(KEY + "pane"));
        if (split.on() != pane) {
            split.open(pane);
        }
        bar.want(beside, !out.isEmpty() && part != Part.LOG);
        beside.look(pane ? BarButton.Look.TINT : BarButton.Look.PLAIN, t -> t.accent);
        footer.setVisible(!out.isEmpty());
        picked();
    }

    private int doubles;

    private static boolean several(List<ApiGroup> l) {
        return l.size() > 1 || l.stream().anyMatch(ApiGroup::hidden);
    }

    private List<Line> waiting(Map<Enum<?>, Integer> count) {
        List<Column> cs = new ArrayList<>(List.of(new Column("API", 56, 48, 80), new Column("Method", 84, 70, 110), new Column("Đường dẫn", 300, 140, 0),
                new Column("Đang ở", 200, 110, 0), new Column("Gợi ý", 250, 130, 0)));
        if (wide()) {
            cs.add(new Column("Bắt lúc", 124, 90, 150));
        }
        table.columns(cs);
        List<Line> out = new ArrayList<>();
        for (ApiGroup g : waiting) {
            PlaceAdvice.Advice a = advice.get(g.gid());
            if (a == null || !says(g.path(), g.shownPath(), g.branch(), g.host(), g.method())) {
                continue;
            }
            Wait k = kindOf(g, a);
            count.merge(k, 1, Integer::sum);
            if (chip.get(part) != null && chip.get(part) != k) {
                continue;
            }
            lines.put(id(g), g);
            List<Cell> c = new ArrayList<>(List.of(Cell.of(String.valueOf(g.gid())).by(g.gid()), Cell.method(g.method()), Cell.path(g.shownPath()), branch(g.branch()),
                    new Cell(proposal(a), t -> t.accent, GroupTable.Look.PLAIN, more(g, a), null, tip(a))));
            if (wide()) {
                c.add(Cell.in(CarryDialogs.when(g.createdMillis()), t -> t.neutral).by(g.createdMillis()));
            }
            out.add(new Line(id(g), "", c, null, k.tone));
        }
        return out;
    }

    /** The name, and the whole way to it for whoever asks. */
    private static Cell branch(String b) {
        String n = Hierarchy.normalize(b);
        return new Cell(Hierarchy.leaf(n), null, GroupTable.Look.PLAIN, "", Text.fold(n), n);
    }

    private static String proposal(PlaceAdvice.Advice a) {
        return switch (a.what()) {
            case STAY -> "Đúng chỗ";
            case MOVE -> "Chuyển sang " + Hierarchy.leaf(a.to());
            case TWICE -> a.first() == null ? "Từng bắt được" : "Trùng " + Text.apiLabel(a.first().gid());
        };
    }

    private static String more(ApiGroup g, PlaceAdvice.Advice a) {
        return g.suspectedRefresh() ? "có thể tự tải lại" : a.what() == What.STAY && g.placeHint() != null ? "từng ở đây" : "";
    }

    private static String tip(PlaceAdvice.Advice a) {
        return switch (a.what()) {
            case STAY -> "Bấm để nhận: giữ ở nhánh hiện tại";
            case MOVE -> "Bấm để nhận: chuyển sang " + a.to() + ". " + a.like() + " API cùng " + a.prefix() + " đang ở đó";
            case TWICE -> "Bấm để xem các lần bắt của API này";
        };
    }

    private List<Line> twice(Map<Enum<?>, Integer> count) {
        List<Column> cs = new ArrayList<>(List.of(new Column("Lần", 110, 84, 150), new Column("API", 56, 48, 80), new Column("Nhánh", 330, 140, 0),
                new Column("Tình trạng", 130, 110, 160), new Column("Nhãn", 120, 90, 160)));
        if (wide()) {
            cs.add(new Column("STT", 90, 60, 130));
            cs.add(new Column("Bắt lúc", 124, 90, 150));
        }
        table.columns(cs);
        List<Line> out = new ArrayList<>();
        List<List<ApiGroup>> all = new ArrayList<>(engine.copies().values().stream().filter(PlacesPage::several).toList());
        doubles = all.size();
        all.sort(Comparator.comparing((List<ApiGroup> l) -> l.stream().noneMatch(ApiGroup::dupPending)).thenComparing(l -> l.get(0).endpoint()));
        for (List<ApiGroup> l : all) {
            ApiGroup o = l.get(0);
            if (!says(l.stream().map(g -> g.path() + " " + g.branch() + " " + g.host()).toArray(String[]::new))) {
                continue;
            }
            for (ApiGroup g : l.stream().sorted(Comparator.comparing((ApiGroup g) -> !engine.isOrigin(g)).thenComparingInt(ApiGroup::dupNo)).toList()) {
                Seen s = seen(g);
                count.merge(s, 1, Integer::sum);
                if (chip.get(part) != null && chip.get(part) != s) {
                    continue;
                }
                lines.put(id(g), g);
                boolean org = engine.isOrigin(g);
                String tag = g.hasTag(ApiTagCatalog.TAG_REFRESH) ? "Tải lại" : g.suspectedRefresh() ? "Có thể tải lại" : "";
                List<Cell> c = new ArrayList<>(List.of(new Cell(which(engine, g), org ? t -> t.orig : null, GroupTable.Look.PLAIN, "", org ? 0 : g.dupNo()),
                        Cell.of(String.valueOf(g.gid())).by(g.gid()), branch(g.branch()), Cell.chip(s.label, s.tone, null).by(s.ordinal()), Cell.of(tag)));
                if (wide()) {
                    c.add(Cell.of(Text.nz(engine.numbers().of(g))));
                    c.add(Cell.in(CarryDialogs.when(g.createdMillis()), t -> t.neutral).by(g.createdMillis()));
                }
                out.add(new Line(id(g), Text.nz(o.bookKey()), c, null, s.tone));
            }
        }
        return out;
    }

    private GroupTable.Group head(String key) {
        List<ApiGroup> l = engine.copiesOf(key);
        if (l.isEmpty()) {
            return new GroupTable.Group("", key, "", "", null, null, true);
        }
        long ask = l.stream().filter(ApiGroup::dupPending).count(), gone = l.stream().filter(ApiGroup::hidden).count();
        return new GroupTable.Group(l.get(0).method() + "  ", l.get(0).shownPath(), l.size() + " lần bắt" + (gone > 0 ? ", " + gone + " đang ẩn" : ""),
                ask > 0 ? "Chờ bạn chọn" : "", Theme.current().dup, null, ask == 0);
    }

    private List<Line> places(Map<Enum<?>, Integer> count) {
        List<PlacementBook.Record> all = engine.book().records();
        boolean hosts = all.stream().map(r -> Text.nz(r.host)).distinct().limit(2).count() > 1;
        List<Column> cs = new ArrayList<>(List.of(new Column("Method", 84, 70, 110), new Column("Đường dẫn", 300, 140, 0)));
        if (hosts) {
            cs.add(new Column("Host", 170, 90, 0));
        }
        cs.addAll(List.of(new Column("Nhánh đang giữ", 240, 120, 0), new Column("API", 56, 48, 80), new Column("Tình trạng", 130, 110, 160)));
        if (wide()) {
            cs.add(new Column("Đã gặp", 76, 66, 110));
            cs.add(new Column("Gặp lần cuối", 130, 100, 160));
        }
        table.columns(cs);
        List<Line> out = new ArrayList<>();
        all.sort(Comparator.comparing((PlacementBook.Record r) -> r.place == null ? "~" : Text.fold(r.place)).thenComparing(r -> Text.nz(r.path)).thenComparing(r -> Text.nz(r.method)));
        for (PlacementBook.Record r : all) {
            if (!says(Text.nz(r.method), Text.nz(r.path), Text.nz(r.host), Text.nz(r.place), Text.nz(r.lastFoundAt))) {
                continue;
            }
            Kept k = Kept.of(r.state());
            Kept as = k == Kept.NONE ? Kept.GONE : k;
            count.merge(as, 1, Integer::sum);
            if (chip.get(part) != null && chip.get(part) != as) {
                continue;
            }
            lines.put("k" + r.key, r);
            List<Cell> c = new ArrayList<>(List.of(Cell.method(Text.nz(r.method)), Cell.path(Text.nz(r.path))));
            if (hosts) {
                c.add(Cell.of(Text.nz(r.host)));
            }
            c.addAll(List.of(r.place == null ? Cell.of("") : branch(r.place), r.gid == null ? Cell.of("") : Cell.of(String.valueOf(r.gid)).by(r.gid), Cell.chip(k.label, k.tone, null).by(k.ordinal())));
            if (wide()) {
                c.add(Cell.of(String.valueOf(r.seen)).by(r.seen));
                c.add(Cell.in(time(r.lastSeen), t -> t.neutral).by(Text.nz(r.lastSeen).replaceFirst("^(\\d\\d)/(\\d\\d)", "$2/$1")));
            }
            out.add(new Line("k" + r.key, "", c, null, k == Kept.HERE ? null : k.tone));
        }
        return out;
    }

    /** What the history calls it; the words of {@link PlacementBook.Action#label} are those of the exported files. */
    static String words(PlacementBook.Action a) {
        return switch (a) {
            case CAPTURE -> "Bắt mới";
            case PENDING -> "Bắt mới, chờ xếp chỗ";
            case RETURN -> "Về chỗ cũ, chờ xếp chỗ";
            case CONFIRM -> "Đúng chỗ";
            case MOVE -> "Chuyển nhánh";
            case REVERT -> "Hoàn tác";
            case DELETE -> "Xóa API";
            case RENAME -> "Đổi tên nhánh";
            case EDIT -> "Đổi chỗ giữ";
            case FORGET -> "Quên chỗ";
            case MANUAL -> "Thêm chỗ giữ";
            case RECAPTURE -> "Cho bắt lại";
            case DUP -> "Bắt trùng, chờ chọn";
            case DUP_KEEP -> "Giữ thêm lần này";
            case HIDE -> "Ẩn";
            case SHOW -> "Hiện lại";
            case PROMOTE_ORIGIN -> "Đặt làm bản gốc";
            case TAG_REFRESH -> "Nhãn Tải lại";
            case REFRESH_SKIP -> "Bỏ qua lần tải lại";
        };
    }

    /** What stands in the book was written for the log and the files, some of it by older versions. */
    static String note(String s) {
        String n = Text.nz(s).trim();
        java.util.regex.Matcher m = FIRST.matcher(n);
        if (m.find()) {
            return "bản gốc là " + Text.apiLabel(Integer.parseInt(m.group(1)));
        }
        return n.startsWith("vẫn lưu trong Audit") ? "" : n.replaceAll("^bản trùng #", "lần ").replaceAll(" (?:dòng nhật ký )?#\\d+$", "").replaceAll("#(\\d+)", "$1").replaceAll("[\\[\\]]", "")
                .replaceAll("^\\d+ khóa chống trùng đã xóa", "").replaceAll("^(\\d+) vị trí giữ chỗ cập nhật", "$1 chỗ giữ đổi theo").replace(';', ',');
    }

    private static final java.util.regex.Pattern FIRST = java.util.regex.Pattern.compile("^bản #\\d+; gốc #\\d+ \\(API #(\\d+)\\)");

    private static Function<Theme, Theme.Token> tone(PlacementBook.Action a) {
        return switch (a) {
            case PENDING, RETURN, DUP -> t -> t.warning;
            case CONFIRM, DUP_KEEP, SHOW -> t -> t.success;
            case MOVE, REVERT, EDIT, MANUAL, RENAME, PROMOTE_ORIGIN -> t -> t.info;
            case DELETE, FORGET -> t -> t.danger;
            default -> t -> t.neutral;
        };
    }

    private List<Line> log() {
        boolean wide = wide();
        List<Column> cs = new ArrayList<>(List.of(new Column("Lúc", 124, 100, 150), new Column("Việc", 176, 120, 200), new Column("API", 56, 48, 80), new Column("Method", 84, 70, 110),
                new Column("Đường dẫn", 260, 120, 0), new Column("Từ nhánh", 170, 90, 0), new Column("Sang nhánh", 170, 90, 0)));
        if (wide) {
            cs.add(new Column("Ghi chú", 190, 90, 0));
        }
        table.columns(cs);
        List<Line> out = new ArrayList<>();
        List<PlacementBook.Event> log = engine.book().log();
        for (int i = log.size() - 1; i >= 0; i--) {
            PlacementBook.Event e = log.get(i);
            if (logKey != null && !logKey.equals(e.key()) || !says(e.method(), e.path(), Text.nz(e.src()), Text.nz(e.dst()), words(e.action()), e.note())) {
                continue;
            }
            lines.put("e" + e.id(), e);
            List<Cell> c = new ArrayList<>(List.of(Cell.in(time(e.time()), t -> t.neutral).by(e.id()), Cell.in(words(e.action()), tone(e.action())),
                    e.gid() == null ? Cell.of("") : Cell.of(String.valueOf(e.gid())).by(e.gid()), Cell.method(e.method()), Cell.path(e.path()),
                    Text.blank(e.src()) ? Cell.of("") : branch(e.src()), Text.blank(e.dst()) ? Cell.of("") : branch(e.dst())));
            if (wide) {
                c.add(Cell.in(note(e.note()), t -> t.neutral));
            }
            out.add(new Line("e" + e.id(), "", c, null, null));
        }
        return out;
    }

    private void blank(boolean none) {
        cards.show(middle, none ? "empty" : "table");
        if (!none) {
            return;
        }
        if (chip.get(part) != null || !q.isEmpty() || logKey != null && part == Part.LOG) {
            empty.setMessage("Không có dòng nào khớp", "Bỏ lọc để xem lại tất cả.");
            act("Bỏ lọc", () -> {
                clear(part);
                go(part);
            });
            return;
        }
        switch (part) {
            case WAITING -> {
                boolean asks = engine.config().confirmNewApis;
                empty.setMessage("Không có API nào chờ xếp chỗ", asks ? "API mới bắt được sẽ hiện ở đây để bạn xác nhận nhánh." : "API mới đang vào thẳng nhánh đích, không hỏi lại.");
                act("Mở Thu thập", () -> ui.selectTab(ui.treeTab.panel));
            }
            case TWICE -> {
                empty.setMessage("Chưa có API nào bắt trùng", "API gặp lại ở nhánh khác sẽ hiện ở đây.");
                act("Mở Thu thập", () -> ui.selectTab(ui.treeTab.panel));
            }
            case KEPT -> {
                empty.setMessage("Chưa nhớ chỗ nào", "Bắt được API nào, JCrawl nhớ nhánh của API đó. Bạn cũng có thể chọn trước.");
                act("Thêm chỗ giữ...", () -> PlaceForm.open(ui, this::kept));
            }
            case LOG -> {
                empty.setMessage("Chưa có thay đổi nào", "Mỗi lần API đổi nhánh, bị ẩn hay bị xóa đều được ghi ở đây.");
                act("Mở Thu thập", () -> ui.selectTab(ui.treeTab.panel));
            }
        }
    }

    private void act(String text, Runnable run) {
        emptyMain.setText(text);
        emptyRun = run;
    }

    // ------------------------------------------------------------------ what is picked
    private <T> List<T> picked(Class<T> of) {
        return table.pickedIds().stream().map(lines::get).filter(of::isInstance).map(of::cast).toList();
    }

    List<ApiGroup> groups() {
        return picked(ApiGroup.class);
    }

    private java.util.stream.Stream<ApiGroup> groupsIn() {
        return table.ids().stream().map(lines::get).filter(ApiGroup.class::isInstance).map(ApiGroup.class::cast);
    }

    private void picked() {
        if (footer == null) {
            return;
        }
        List<ApiGroup> gs = groups();
        List<PlacementBook.Record> rs = picked(PlacementBook.Record.class);
        List<PlacementBook.Event> es = picked(PlacementBook.Event.class);
        int n = gs.size() + rs.size() + es.size();
        says.setText(n == 0 ? "Chưa bôi dòng nào" : "Đang bôi " + n + (part == Part.LOG ? " dòng" : " API"));
        boolean w = part == Part.WAITING && n > 0, d = part == Part.TWICE && n > 0, k = part == Part.KEPT && n > 0, l = part == Part.LOG && n == 1;
        Set<What> what = new HashSet<>();
        Set<String> to = new HashSet<>();
        gs.stream().map(g -> advice.get(g.gid())).filter(java.util.Objects::nonNull).forEach(a -> {
            what.add(a.what());
            to.add(Text.nz(a.to()));
        });
        Set<Seen> how = new HashSet<>();
        gs.forEach(g -> how.add(seen(g)));
        boolean others = gs.stream().anyMatch(g -> engine.copiesOf(g.bookKey()).stream().filter(c -> !c.hidden()).count() > 1);
        foot.want(hint, w);
        foot.want(move, (w || d) && !how.equals(Set.of(Seen.HIDDEN)));
        foot.want(open, n == 1 && (k || l) && api(rs, es) != null);
        foot.want(stay, w && what.contains(What.MOVE));
        foot.want(first, d && gs.size() == 1 && !engine.isOrigin(gs.get(0)));
        foot.want(only, d && others && !how.equals(Set.of(Seen.SHOWN)));
        foot.want(hide, w || d && !how.equals(Set.of(Seen.HIDDEN)) && gs.stream().anyMatch(g -> !engine.isOrigin(g)));
        foot.want(remove, w || d);
        foot.want(again, k);
        foot.want(forget, k);
        foot.want(main, w || d && (others || !how.equals(Set.of(Seen.SHOWN))) || k && n == 1 || l);
        main.setEnabled(true);
        main.glyph(Icons::check);
        String tip = "";
        if (w) {
            boolean stays = !what.contains(What.MOVE), twice = what.equals(Set.of(What.TWICE));
            main.setText(twice ? n == 1 ? "Giữ thêm lần này, sang API kế" : "Giữ thêm " + n + " API" : what.size() > 1 && stays ? "Giữ " + n + " API ở chỗ hiện tại" : stays ? n == 1 ? "Đúng chỗ, sang API kế" : "Đúng chỗ " + n + " API"
                    : what.size() == 1 && to.size() == 1 ? (n == 1 ? "Chuyển sang " : "Chuyển " + n + " API sang ") + Text.cut(Hierarchy.leaf(to.iterator().next()), 28) : "Nhận gợi ý cho " + n + " API");
            tip = "Enter";
        } else if (d) {
            main.setText(how.contains(Seen.CHOOSE) ? n == 1 ? "Giữ thêm lần này" : "Giữ thêm " + gs.stream().filter(ApiGroup::dupPending).count() + " lần"
                    : how.contains(Seen.HIDDEN) ? n == 1 ? "Hiện lại" : "Hiện lại " + gs.stream().filter(ApiGroup::hidden).count() + " lần" : "Chỉ giữ bản gốc");
            tip = main.getText().startsWith("Chỉ") ? "Ẩn mọi lần khác của API đang bôi. Hoàn tác được" : "Enter";
        } else if (k) {
            main.setText("Đổi nhánh giữ...");
            main.glyph(Icons::edit);
            tip = "Chọn nhánh API này sẽ vào ở lần bắt sau (F2)";
        } else if (l) {
            String why = why(es.get(0));
            main.setText("Hoàn tác dòng này");
            main.glyph(Icons::undo);
            main.setEnabled(why == null);
            tip = why == null ? "Đưa API về như trước dòng này" : why;
        }
        main.setToolTipText(tip);
        side(gs, rs);
        foot.revalidate();
        foot.repaint();
    }

    private void side(List<ApiGroup> gs, List<PlacementBook.Record> rs) {
        if (!split.on()) {
            return;
        }
        if (rs.size() == 1) {
            side.place(rs.get(0));
        } else if (gs.size() == 1) {
            if (part == Part.WAITING) {
                side.waiting(gs.get(0), advice.get(gs.get(0).gid()));
            } else {
                side.copy(gs.get(0));
            }
        } else if (gs.isEmpty() && rs.isEmpty()) {
            side.none("Bôi một dòng để xem chi tiết.");
        } else {
            side.many(gs, part == Part.WAITING ? plan(gs) : "Nút ở dưới áp dụng cho mọi dòng đang bôi.");
        }
    }

    /** What taking the proposal of all of them does. */
    private String plan(List<ApiGroup> gs) {
        Map<What, Long> n = gs.stream().map(g -> advice.get(g.gid())).filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.groupingBy(PlaceAdvice.Advice::what, () -> new EnumMap<>(What.class), java.util.stream.Collectors.counting()));
        List<String> l = new ArrayList<>();
        n.forEach((w, c) -> l.add(c + switch (w) {
            case STAY -> " API đúng chỗ, ở lại";
            case MOVE -> " API chuyển theo gợi ý";
            case TWICE -> " API trùng, giữ thêm";
        }));
        return "Khi nhận: " + String.join("; ", l) + ".";
    }

    // ------------------------------------------------------------------ mouse and keys
    private void mouse() {
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                popup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                popup(e);
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                table.table.setCursor(Cursor.getPredefinedCursor(link(e) == null ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                ApiGroup g = link(e);
                if (g != null && e.getClickCount() == 1 && javax.swing.SwingUtilities.isLeftMouseButton(e) && !e.isControlDown() && !e.isShiftDown()) {
                    Ui.runSafe(table.table, () -> take(g));
                }
            }

            private void popup(MouseEvent e) {
                int r = table.table.rowAtPoint(e.getPoint());
                if (!e.isPopupTrigger() || r < 0 || table.head(r)) {
                    return;
                }
                if (!table.table.isRowSelected(r)) {
                    table.table.changeSelection(r, 1, false, false);
                }
                Ui.runSafe(table.table, () -> menu().menu().show(table.table, e.getX(), e.getY()));
            }
        };
        table.table.addMouseListener(m);
        table.table.addMouseMotionListener(m);
        Ui.onDoubleClick(table.table, this::openPicked);
        Ui.key(table.table, "ENTER", () -> {
            if (part == Part.LOG) {
                openPicked();
            } else if (foot.wanted(main)) {
                main();
            }
        });
        Ui.key(table.table, "ctrl shift C", () -> ui.copy(groups()));
        Ui.key(table.table, "F2", () -> {
            if (part == Part.KEPT) {
                main();
            } else if (part != Part.LOG) {
                move(groups());
            }
        });
        Ui.key(table.table, "DELETE", () -> {
            if (part == Part.KEPT) {
                forget();
            } else if (part != Part.LOG) {
                remove();
            }
        });
    }

    /** The API whose proposal is under the mouse. */
    private ApiGroup link(MouseEvent e) {
        int r = table.table.rowAtPoint(e.getPoint());
        if (part != Part.WAITING || r < 0 || table.table.columnAtPoint(e.getPoint()) != 4) {
            return null;
        }
        List<String> ids = table.ids();
        return r < ids.size() && lines.get(ids.get(r)) instanceof ApiGroup g ? g : null;
    }

    /** One proposal was clicked. */
    void take(ApiGroup g) {
        PlaceAdvice.Advice a = advice.get(g.gid());
        if (a != null && a.what() == What.TWICE) {
            clear(Part.TWICE);
            go(Part.TWICE);
            table.pick(id(g));
        } else {
            accept(List.of(g));
        }
    }

    ClusterMenu menu() {
        ClusterMenu m = ClusterMenu.popup();
        List<ApiGroup> gs = groups();
        List<PlacementBook.Record> rs = picked(PlacementBook.Record.class);
        List<PlacementBook.Event> es = picked(PlacementBook.Event.class);
        int n = gs.size() + rs.size() + es.size();
        if (n == 0) {
            return m;
        }
        ApiGroup g = gs.size() == 1 ? gs.get(0) : null;
        String key = g != null ? g.bookKey() : rs.size() == 1 ? rs.get(0).key : es.size() == 1 ? es.get(0).key() : null;
        m.head(n > 1 ? n + (part == Part.LOG ? " dòng" : " API") : g != null ? Text.apiLabel(g.gid()) : part == Part.LOG ? words(es.get(0).action()) : "Chỗ đang giữ",
                n > 1 ? "đang bôi" : g != null ? g.method() + " " + Text.shortPath(g.shownPath(), 54) : rs.size() == 1 ? rs.get(0).method + " " + Text.shortPath(Text.nz(rs.get(0).path), 54)
                        : es.get(0).method() + " " + Text.shortPath(es.get(0).path(), 54));
        m.cluster(Theme.Cluster.VIEW);
        if (g != null || api(rs, es) != null) {
            m.item("Mở API", Icons::api, "nhấp đúp", this::openPicked);
        }
        if (!gs.isEmpty()) {
            m.item("Chép STT và đường dẫn", Icons::document, "Ctrl+Shift+C", () -> ui.copy(gs));
        }
        if (part != Part.TWICE && key != null && engine.copiesOf(key).size() > 1) {
            m.item("Xem các lần bắt", Icons::dup, () -> {
                clear(Part.TWICE);
                go(Part.TWICE);
                engine.copiesOf(key).stream().findFirst().ifPresent(c -> table.pick(id(c)));
            });
        }
        if (part == Part.TWICE && g != null) {
            m.item("Xem chuỗi các lần bắt...", Icons::lineageGraph, () -> LineageDialog.show(ui, g));
        }
        if (part != Part.KEPT && key != null && engine.book().get(key) != null) {
            m.item("Xem chỗ đang giữ", Icons::compass, () -> kept(key));
        }
        if (key != null && !(part == Part.LOG && key.equals(logKey))) {
            m.item("Xem lịch sử chỗ", Icons::clock, () -> history(key));
        }
        m.cluster(Theme.Cluster.ARRANGE);
        if (foot.wanted(main) && main.isEnabled()) {
            m.item(main.getText(), Icons::check, part == Part.LOG ? "" : "Enter", this::main);
        }
        if (foot.wanted(stay)) {
            m.item(stay.getText(), Icons::check, () -> stay(gs));
        }
        if (foot.wanted(move)) {
            m.item("Chuyển nhánh...", Icons::move, "F2", () -> move(gs));
        }
        if (g != null && !engine.isOrigin(g)) {
            m.item("Đặt làm bản gốc", Icons::star, () -> origin(g));
        }
        if (foot.wanted(only)) {
            m.item("Chỉ giữ bản gốc", Icons::hide, this::onlyFirst);
        }
        if (foot.wanted(again)) {
            m.item("Cho bắt lại", Icons::refresh, this::again);
        }
        Set<String> keys = new HashSet<>();
        gs.forEach(x -> keys.add(x.bookKey()));
        rs.forEach(x -> keys.add(x.key));
        keys.remove(null);
        if (!keys.isEmpty()) {
            boolean on = keys.stream().allMatch(x -> engine.book().hasTag(x, ApiTagCatalog.TAG_REFRESH));
            m.item(on ? "Gỡ nhãn Tải lại" : "Gắn nhãn Tải lại", Icons::tag, () -> tag(keys, !on));
        }
        m.cluster(Theme.Cluster.DANGER);
        if (foot.wanted(hide)) {
            m.item("Ẩn", Icons::hide, () -> hide(gs));
        }
        if (foot.wanted(remove)) {
            m.item("Xóa...", Icons::trash, "Delete", this::remove);
        }
        if (foot.wanted(forget)) {
            m.item("Quên chỗ", Icons::error, "Delete", this::forget);
        }
        return m;
    }

    // ------------------------------------------------------------------ what can be done
    void main() {
        List<ApiGroup> gs = groups();
        switch (part) {
            case WAITING -> accept(gs);
            case TWICE -> {
                List<ApiGroup> ask = gs.stream().filter(ApiGroup::dupPending).toList(), gone = gs.stream().filter(ApiGroup::hidden).toList();
                if (!ask.isEmpty()) {
                    done(ask.size() == 1 ? Text.apiLabel(ask.get(0).gid()) + ": giữ thêm lần này" : "Đã giữ thêm " + ask.size() + " lần bắt", List.of(engine.moves().keep(ask, "giữ thêm")), null);
                } else if (!gone.isEmpty()) {
                    engine.show(gone);
                    changed();
                    ui.toastPane.showUndoToast("Đã hiện lại " + gone.size() + " lần bắt", "Hoàn tác", () -> {
                        engine.hide(gone, "hoàn tác hiện lại");
                        changed();
                    });
                } else {
                    onlyFirst();
                }
            }
            case KEPT -> picked(PlacementBook.Record.class).stream().findFirst().ifPresent(this::editPlace);
            case LOG -> picked(PlacementBook.Event.class).stream().findFirst().ifPresent(this::revert);
        }
    }

    /** Every one goes where it is proposed; the next one is picked by itself. */
    void accept(List<ApiGroup> gs) {
        Map<String, List<ApiGroup>> to = new LinkedHashMap<>();
        List<ApiGroup> here = new ArrayList<>();
        for (ApiGroup g : gs) {
            PlaceAdvice.Advice a = advice.get(g.gid());
            if (a != null && a.what() == What.MOVE) {
                to.computeIfAbsent(a.to(), k -> new ArrayList<>()).add(g);
            } else {
                here.add(g);
            }
        }
        if (gs.isEmpty()) {
            return;
        }
        List<PlaceMoves.Done> d = new ArrayList<>();
        if (!here.isEmpty()) {
            d.add(engine.moves().keep(here, "đúng chỗ"));
        }
        to.forEach((b, l) -> d.add(engine.moves().move(l, b, null, "theo gợi ý")));
        String goes = to.isEmpty() ? null : to.keySet().iterator().next();
        done(gs.size() > 1 ? "Đã xếp chỗ " + gs.size() + " API" : Text.apiLabel(gs.get(0).gid()) + (goes == null ? ": đúng chỗ" : " đã sang " + Hierarchy.leaf(goes)), d, to.size() == 1 && here.isEmpty() ? goes : null);
    }

    void stay(List<ApiGroup> gs) {
        if (!gs.isEmpty()) {
            done(gs.size() == 1 ? Text.apiLabel(gs.get(0).gid()) + ": đúng chỗ" : "Đã xếp chỗ " + gs.size() + " API", List.of(engine.moves().keep(gs, "đúng chỗ")), null);
        }
    }

    private void send(ApiGroup g, String branch) {
        done(Text.apiLabel(g.gid()) + " đã sang " + Hierarchy.leaf(branch), List.of(engine.moves().move(List.of(g), branch, null, "")), branch);
    }

    void move(List<ApiGroup> gs) {
        if (!gs.isEmpty()) {
            ui.moveDialog(gs, () -> stale = true);              // it says itself what it did, and offers the way back
        }
    }

    void hide(List<ApiGroup> gs) {
        List<ApiGroup> l = gs.stream().filter(g -> !g.hidden() && (part == Part.WAITING || !engine.isOrigin(g))).toList();
        if (!l.isEmpty()) {
            done(l.size() == 1 ? "Đã ẩn " + Text.apiLabel(l.get(0).gid()) : "Đã ẩn " + l.size() + " API", List.of(engine.moves().hide(l, "không giữ")), null);
        }
    }

    /** Of every API that is picked only the first capture stays in sight. */
    void onlyFirst() {
        Set<String> keys = new HashSet<>();
        groups().forEach(g -> keys.add(g.bookKey()));
        keys.remove(null);
        List<ApiGroup> rest = new ArrayList<>(), wait = new ArrayList<>();
        for (String k : keys) {
            ApiGroup o = engine.originOf(k);
            if (o == null) {
                continue;
            }
            if (o.pending()) {
                wait.add(o);
            }
            engine.copiesOf(k).stream().filter(c -> c.gid() != o.gid() && !c.hidden()).forEach(rest::add);
            if (o.hidden()) {
                engine.show(List.of(o));
            }
        }
        if (rest.isEmpty() && wait.isEmpty()) {
            return;
        }
        List<PlaceMoves.Done> d = new ArrayList<>(List.of(engine.moves().hide(rest, "chỉ giữ bản gốc")));
        if (!wait.isEmpty()) {
            d.add(engine.moves().keep(wait, "bản gốc"));
        }
        done("Chỉ giữ bản gốc, đã ẩn " + rest.size() + " lần khác", d, null);
    }

    /** What was done one after the other while its message still stood there is taken back together. */
    private final List<PlaceMoves.Done> chain = new ArrayList<>();
    private String said = "";

    private void done(String text, List<PlaceMoves.Done> d, String branch) {
        boolean goesOn = ui.toastPane.isToastVisible() && said.equals(ui.toastPane.lastMessage()) && !chain.isEmpty();
        if (!goesOn) {
            chain.clear();
        }
        chain.addAll(d);
        said = goesOn ? text + ". Hoàn tác được cả " + chain.size() + " việc vừa làm" : text;
        changed();
        List<PlaceMoves.Done> all = List.copyOf(chain);
        Runnable back = () -> {
            for (int i = all.size() - 1; i >= 0; i--) {
                engine.moves().undo(all.get(i));
            }
            chain.clear();
            changed();
            ui.flash("Đã hoàn tác");
        };
        if (branch == null) {
            ui.toastPane.showUndoToast(said, goesOn ? "Hoàn tác cả" : "Hoàn tác", back);
        } else {
            ui.toastPane.showUndoToast(said, goesOn ? "Hoàn tác cả" : "Hoàn tác", back, "Mở nhánh", () -> ui.jumpToTreeBranchOrApi(null, branch, false));
        }
    }

    void origin(ApiGroup g) {
        ApiGroup was = engine.originOf(g.bookKey());
        if (!engine.promoteToOrigin(g)) {
            return;
        }
        changed();
        if (was != null && was != g) {
            ui.toastPane.showUndoToast(Text.apiLabel(g.gid()) + " là bản gốc", "Hoàn tác", () -> {
                engine.promoteToOrigin(was);
                changed();
            });
        } else {
            ui.flash(Text.apiLabel(g.gid()) + " là bản gốc");
        }
    }

    private void tag(Collection<String> keys, boolean on) {
        long n = keys.stream().filter(k -> engine.toggleEndpointTag(k, ApiTagCatalog.TAG_REFRESH, on)).count();
        changed();
        ui.flash((on ? "Đã gắn nhãn Tải lại cho " : "Đã gỡ nhãn Tải lại của ") + n + " API");
    }

    void remove() {
        List<ApiGroup> gs = groups(), gone = gs.stream().filter(ApiGroup::hidden).toList();
        if (gs.isEmpty()) {
            return;
        }
        if (gone.isEmpty()) {
            ui.delete(gs);
        } else if (ui.confirmDialog("Xóa " + gs.size() + " lần bắt? Request và kết quả của các lần này cũng mất.")) {
            engine.removeSmart(gs, "xóa ở Cần xử lý");
            ui.flash("Đã xóa " + gs.size() + " lần bắt");
        }
        changed();
    }

    private ApiGroup api(List<PlacementBook.Record> rs, List<PlacementBook.Event> es) {
        Integer id = rs.size() == 1 ? rs.get(0).gid : es.size() == 1 ? es.get(0).gid() : null;
        return id == null ? null : engine.group(id);
    }

    private void openPicked() {
        List<ApiGroup> gs = groups();
        ApiGroup g = gs.isEmpty() ? api(picked(PlacementBook.Record.class), picked(PlacementBook.Event.class)) : gs.get(0);
        if (g != null && !g.hidden()) {
            ui.jumpToGroup(g);
        } else if (!table.pickedIds().isEmpty()) {
            ui.flash(g != null ? "Lần bắt này đang ẩn. Bấm Hiện lại trước" : "API này đã xóa, chỉ còn chỗ của nó");
        }
    }

    /** Also from the grey rows of the tree. */
    void editPlace(PlacementBook.Record r) {
        BranchPicker.Ask ask = PlaceForm.keep(r.method + " " + Text.shortPath(Text.nz(r.path), 70));
        if (r.place != null) {
            ask.now(Hierarchy.normalize(r.place), "đang giữ ở đây", "API này đang được giữ ở nhánh này.");
        }
        BranchPicker.open(ui, ask, p -> {
            String was = r.place;
            engine.editPlace(r.key, p.path());
            changed();
            ui.toastPane.showUndoToast("Lần sau vào " + Hierarchy.leaf(p.path()), "Hoàn tác", () -> {
                engine.editPlace(r.key, was);
                changed();
            });
        });
    }

    void forget() {
        List<PlacementBook.Record> rs = picked(PlacementBook.Record.class).stream().filter(r -> engine.forgetPlace(r.key)).toList();
        if (rs.isEmpty()) {
            return;
        }
        changed();
        ui.toastPane.showUndoToast(rs.size() == 1 ? "Đã quên chỗ của " + rs.get(0).method + " " + Text.shortPath(Text.nz(rs.get(0).path), 40) : "Đã quên chỗ của " + rs.size() + " API", "Hoàn tác", () -> {
            rs.forEach(engine.moves()::back);
            changed();
        });
    }

    private void again() {
        List<PlacementBook.Record> rs = picked(PlacementBook.Record.class);
        rs.forEach(r -> engine.allowRecapture(r.key));
        changed();
        ui.flash(rs.size() == 1 ? "Lần sau gặp API này sẽ bắt lại" : "Lần sau gặp " + rs.size() + " API này sẽ bắt lại");
    }

    /** Why a line can not be taken back; null = it can. */
    String why(PlacementBook.Event e) {
        ApiGroup g = e.gid() == null ? null : engine.group(e.gid());
        return switch (e.action()) {
            case EDIT -> e.key() != null && engine.book().get(e.key()) != null ? null : "Chỗ của API này đã bị quên";
            case HIDE -> hidden(e) != null ? null : "Lần bắt này đã hiện lại hoặc đã xóa";
            case SHOW -> g != null ? null : "Lần bắt này đã ẩn hoặc đã xóa";
            case MANUAL, FORGET, RENAME, DELETE, RECAPTURE, PROMOTE_ORIGIN, TAG_REFRESH, REFRESH_SKIP -> "Việc này không hoàn tác được từ lịch sử";
            default -> g == null || e.key() != null && !e.key().equals(g.bookKey()) ? "API của dòng này đã xóa" : e.src() == null ? "Trước dòng này API chưa có nhánh nào" : null;
        };
    }

    private ApiGroup hidden(PlacementBook.Event e) {
        return e.gid() == null ? null : engine.hiddenGroups().stream().filter(g -> g.gid() == e.gid() && g.foldedInto() == 0).findFirst().orElse(null);
    }

    void revert(PlacementBook.Event e) {
        if (why(e) != null) {
            return;
        }
        String text = switch (e.action()) {
            case HIDE -> {
                engine.show(List.of(hidden(e)));
                yield "Đã hiện lại " + Text.apiLabel(e.gid());
            }
            case SHOW -> {
                engine.hide(List.of(engine.group(e.gid())), "hoàn tác hiện lại");
                yield "Đã ẩn " + Text.apiLabel(e.gid());
            }
            default -> engine.revertEvent(e);
        };
        changed();
        ui.flash(text);
    }
}
