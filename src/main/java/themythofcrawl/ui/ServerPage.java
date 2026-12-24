package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.Timer;

import themythofcrawl.app.Compare;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.server.NameStyle;
import themythofcrawl.server.RoundStore;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.TrackingClient;
import themythofcrawl.server.TrackingConfig;
import themythofcrawl.server.WriteLog;
import themythofcrawl.server.WriteLog.Want;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.ServerFacts.Kind;
import themythofcrawl.ui.ServerFacts.Row;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.FilterChip;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17 "Server": the round on the tracking server. What is left to do, every line of it, what others changed, and what was written from
 * here. Reads the round and writes only names, notes and owners, after asking. EDT; the rows are worked out in the background.
 */
final class ServerPage {
    private static final String KEY = "tmoc.server.page.";

    enum Tab {
        TODO("Cần làm"), LIST("Danh sách"), CHANGES("Thay đổi"), LOG("Lịch sử ghi");

        final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    /** Under which heads the lines stand. */
    enum By {
        HOST("Host"), BRANCH("Nhánh"), OWNER("Người làm"), USER("Người đẩy"), NONE("Không gom");

        final String label;

        By(String label) {
            this.label = label;
        }
    }

    /** What the chips of a tab leave: a kind of row; changes seen before; writes that have something left. */
    private static final String SEEN = "Cả phần đã xem", REST = "Còn dòng chưa ghi", PASSED = "Có dòng bỏ qua";

    /** One filter that no chip has. */
    private record Only(String label, Predicate<Row> is) {
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final BarButton push = new BarButton("Đẩy API chưa đẩy").glyph(Icons::upload).look(BarButton.Look.SOLID, t -> t.send);
    final BarButton again = new BarButton("Lấy lại").glyph(Icons::refresh);
    final BarButton actions = new BarButton("Thao tác");
    final BarButton help = BarButton.icon((c, s) -> Icons.info(c, s), "Trang này đọc thế nào");
    // where it comes from
    final OneRow source = new OneRow(Theme.BAR_PAGE);
    private final JLabel round = new JLabel(" ");
    final Pill state = Pill.badge(" ", t -> t.neutral);
    final JLabel says = Ui.muted(" ");
    final JLabel reading = new JLabel(" ");
    private final JProgressBar readBar = new JProgressBar();
    final BarButton stopRead = new BarButton("Dừng");
    final BarButton connect = new BarButton("Nối server...").look(BarButton.Look.SOLID, t -> t.accent);
    // what is shown
    final OneRow bar = new OneRow(Theme.BAR_PAGE);
    final SegmentedToggle tabs = new SegmentedToggle(java.util.Arrays.stream(Tab.values()).map(t -> t.label).toArray(String[]::new));
    /** In place of the tabs on a narrow window. */
    final BarButton view = new BarButton("").before("Xem:");
    final Map<Kind, FilterChip> chips = new EnumMap<>(Kind.class);
    final Map<String, FilterChip> more = new LinkedHashMap<>();
    final FilterChip extra = new FilterChip("", t -> t.accent).cross();
    final BarButton group = new BarButton("Host").before("Gom theo:").glyph((c, s) -> Icons.folder(c, s));
    final BarButton decide = new BarButton("").look(BarButton.Look.TINT, t -> t.orange);
    final BarButton seen = new BarButton("Đã xem hết").glyph((c, s) -> Icons.check(c, s));
    final BarButton side = BarButton.icon((c, s) -> Icons.sidebar(c, s), "Khung chi tiết");
    final SearchField search = new SearchField("Tìm path, tên, người làm", 20);
    final GroupTable table;
    final ServerSide pane = new ServerSide(new Does());
    private final SideSplit split;
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    final EmptyState empty = new EmptyState(t -> Icons.server(t.muted, 28), " ", " ");
    final JButton emptyMain = Ui.secondaryBtn("Bỏ lọc", null, () -> this.emptyRun.run());
    private Runnable emptyRun = () -> { };
    // what runs, or waits to be written
    final OneRow bottom = new OneRow(Theme.BAR_PAGE);
    private final JPanel foot;
    final JLabel left = new JLabel(" ");
    private final JProgressBar bar2 = new JProgressBar();
    final JLabel right = Ui.muted("");
    final BarButton stopWrite = new BarButton("Dừng sau dòng này");
    final BarButton detail = new BarButton("Xem chi tiết");
    final BarButton writeAll = new BarButton("").look(BarButton.Look.SOLID, t -> t.accent).glyph((c, s) -> Icons.arrowUp(c, s));
    final BarButton dropAll = new BarButton("Bỏ hết");
    final BarButton goOn = new BarButton("").look(BarButton.Look.TINT, t -> t.accent);
    final BarButton back = new BarButton("Hoàn tác...").glyph((c, s) -> Icons.undo(c, s));
    final BarButton hide = BarButton.icon((c, s) -> Icons.error(c, s), "Ẩn dòng này");

    private final MainPanel ui;
    private final TrackingService svc;
    private ServerFacts facts;
    private Tab tab = Tab.TODO;
    private By by = By.HOST;
    /** The chip that is on, of every tab; null = none. */
    private final Map<Tab, Object> chip = new EnumMap<>(Tab.class);
    private Only only;
    private boolean stale = true, working, once, tabChosen;
    private String place = "";
    /** Typed and not written, by the id of the row. */
    private final Map<String, ServerSide.Draft> drafts = new LinkedHashMap<>();
    /** How the last write ended, until it is put away. */
    private ServerWrites.Outcome last;
    private final Timer typing = new Timer(140, e -> fill());
    /** While something is written the log of it is drawn twice a second, not with every line. */
    private final Timer drawLog = new Timer(500, e -> {
        if (tab == Tab.LOG) {
            fill();
        }
    });

    ServerPage(MainPanel ui, TrackingService svc) {
        this.ui = ui;
        this.svc = svc;
        table = new GroupTable("Round trên server", this::picked);
        typing.setRepeats(false);
        drawLog.setRepeats(false);
        for (By b : By.values()) {
            by = b.name().equals(ui.uiPrefs.get(KEY + "by")) ? b : by;
        }
        bars();
        JPanel north = new JPanel(new BorderLayout());
        north.setOpaque(false);
        north.add(ListPage.framed(source, t -> t.surfaceAlt), BorderLayout.NORTH);
        north.add(ListPage.framed(bar, t -> t.surface), BorderLayout.SOUTH);
        panel.add(north, BorderLayout.NORTH);
        JScrollPane s = MainPanel.scroll(table.table);
        s.setBorder(BorderFactory.createEmptyBorder());
        JPanel box = new JPanel(new GridBagLayout());
        box.setOpaque(false);
        JPanel stack = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        stack.setOpaque(false);
        stack.add(empty, BorderLayout.CENTER);
        JPanel cta = Ui.flow(FlowLayout.CENTER, emptyMain);
        cta.setOpaque(false);
        stack.add(cta, BorderLayout.SOUTH);
        box.add(stack);
        middle.add(s, "table");
        middle.add(box, "empty");
        middle.setMinimumSize(new Dimension(Theme.current().scaled(300), 0));
        split = new SideSplit(ui.uiPrefs, KEY, middle, pane.panel);
        panel.add(split.split, BorderLayout.CENTER);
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
        foot = ListPage.framed(bottom, t -> t.accent.fill());
        panel.add(foot, BorderLayout.SOUTH);
        mouse();
        svc.addListener(this::changed);
        svc.onReading(this::source);
        svc.writes.onProgress(this::progress);
        ui.compare.shownBy(panel::isShowing);
        ui.compare.onChange(this::changed);
        panel.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && panel.isShowing()) {
                ui.compare.shown();
                if (stale) {
                    reload();
                }
            }
        });
        openSide(split.on());
        source();
        fill();
        bottom();
    }

    // ------------------------------------------------------------------ parts
    private void bars() {
        push.setToolTipText("Mở trang Đối chiếu ở nhóm chưa lên server. Đẩy bản đã lưu, không gửi lại tới site");
        push.addActionListener(Ui.safe(e -> toPush()));
        again.setToolTipText("Đọc lại round từ server (chỉ đọc)");
        again.addActionListener(Ui.safe(e -> svc.refresh(true)));
        actions.opens(this::actionsMenu);
        help.addActionListener(Ui.safe(e -> Ui.popover(help, "Server", Help.SERVER)));
        round.setFont(Theme.current().boldFont);
        stopRead.setToolTipText("Dừng đọc, giữ dữ liệu đang hiện");
        stopRead.addActionListener(Ui.safe(e -> svc.stopReading()));
        connect.addActionListener(Ui.safe(e -> TrackingDialog.open(ui, svc)));
        readBar.setPreferredSize(new Dimension(Theme.current().scaled(150), Theme.current().scaled(8)));
        bar2.setPreferredSize(new Dimension(Theme.current().scaled(180), Theme.current().scaled(8)));
        source.left(round, state, says).right(decide, reading, readBar, stopRead, connect);
        source.squeeze("decide", decide).fold("bar", readBar);

        tabs.setFixedHeight(Theme.CONTROL);
        tabs.onChange(i -> tab(Tab.values()[i]));
        tabs.setOptionTooltip(0, "Dòng chưa đẩy, chưa có tên, bị người khác đổi, khác mã trả về hoặc server báo lỗ hổng");
        tabs.setOptionTooltip(1, "Mọi dòng của round trên server");
        tabs.setOptionTooltip(2, "Server khác gì so với lần lấy trước, cộng dồn tới khi bạn bấm Đã xem hết");
        tabs.setOptionTooltip(3, "Những lần bạn ghi tên, ghi chú, người làm từ máy này");
        view.opens(() -> {
            ClusterMenu m = ClusterMenu.popup();
            for (Tab t : Tab.values()) {
                m.pick(tabs.optionText(t.ordinal()), null, tab == t, () -> tab(t));
            }
            return m.menu();
        });
        for (Kind k : Kind.values()) {
            FilterChip c = new FilterChip("", k.tone);
            c.setToolTipText(k.tip);
            c.addActionListener(Ui.safe(e -> choose(k)));
            chips.put(k, c);
        }
        for (String x : List.of(SEEN, REST, PASSED)) {
            FilterChip c = new FilterChip("", x.equals(SEEN) ? null : x.equals(REST) ? t -> t.pending : t -> t.orange);
            c.addActionListener(Ui.safe(e -> choose(x)));
            more.put(x, c);
        }
        extra.setToolTipText("Bấm để bỏ điều kiện này");
        extra.addActionListener(Ui.safe(e -> only(null)));
        group.setToolTipText("Gom các dòng theo host, nhánh hoặc người. Bấm vào tên nhóm để thu gọn");
        group.opens(this::groupMenu);
        decide.setToolTipText("Lần ghi của bạn đã bỏ qua các dòng này. Chọn giữ bản nào");
        decide.addActionListener(Ui.safe(e -> decide(facts.rows.stream().filter(r -> r.is(Kind.CLASH)).toList())));
        seen.setToolTipText("Danh sách này cộng dồn cho tới khi bạn bấm đây, lấy lại nhiều lần cũng không mất");
        seen.addActionListener(Ui.safe(e -> svc.markSeen()));
        side.setToolTipText("Mở hoặc đóng khung chi tiết của dòng đang bôi");
        side.addActionListener(Ui.safe(e -> openSide(!split.on())));
        search.setToolTipText("Tìm trong mọi cột (Ctrl+F)");
        search.setPreferredSize(new Dimension(Theme.current().scaled(230), Theme.current().scaled(Theme.CONTROL)));
        search.onChange(q -> typing.restart());
        Ui.key(search, "DOWN", () -> table.table.requestFocusInWindow());
        Ui.key(search, "ESCAPE", () -> search.setText(""));
        bar.left(tabs, view);
        chips.values().forEach(bar::left);
        more.values().forEach(bar::left);
        bar.left(extra).right(seen, group, search, side);
        List<Component> slim = new ArrayList<>(chips.values());
        slim.addAll(more.values());
        bar.squeeze("tools", seen).squeeze("group", group).squeeze("chips", slim.toArray(new Component[0])).foldInto("tabs", view, tabs);

        stopWrite.setToolTipText("Dừng sau dòng đang ghi. Phần còn lại ghi tiếp được sau");
        stopWrite.addActionListener(Ui.safe(e -> svc.writes.stop()));
        detail.addActionListener(Ui.safe(e -> showBatch(last != null && last.batch() != null ? last.batch().id() : running())));
        writeAll.addActionListener(Ui.safe(e -> writeDrafts()));
        dropAll.setToolTipText("Bỏ mọi chỗ đã sửa mà chưa ghi");
        dropAll.addActionListener(Ui.safe(e -> dropDrafts()));
        goOn.addActionListener(Ui.safe(e -> goOn()));
        back.setToolTipText("Trả lại như trước lần ghi này. Dòng người khác đã đổi sau đó thì giữ nguyên");
        back.addActionListener(Ui.safe(e -> ServerEditor.undo(ui, svc.writes.log().of(last.batch().id()))));
        hide.addActionListener(Ui.safe(e -> {
            last = null;
            bottom();
        }));
        bottom.left(left, bar2, right).right(goOn, back, detail, dropAll, writeAll, stopWrite, hide);
        bottom.fold("words", right);
        List<JButton> own = new ArrayList<>(List.of(stopRead, connect, extra, decide, seen, stopWrite, detail, writeAll, dropAll, goOn, back, hide));
        own.addAll(chips.values());
        own.addAll(more.values());
        own.forEach(b -> b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE));      // there only when there is something to use them on
    }

    /** What stands at the right of the page row while this page is open. */
    Component[] tools() {
        return new Component[] {help, actions, push, again};
    }

    void openSide(boolean on) {
        split.open(on);
        side.look(on ? BarButton.Look.TINT : BarButton.Look.PLAIN, t -> t.accent);
        picked();
    }

    private void mouse() {
        table.table.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                menu(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                menu(e);
            }

            private void menu(MouseEvent e) {
                int r = table.table.rowAtPoint(e.getPoint());
                if (!e.isPopupTrigger() || r < 0 || table.head(r)) {
                    return;
                }
                if (!table.table.isRowSelected(r)) {
                    table.table.changeSelection(r, 1, false, false);
                }
                Ui.runSafe(table.table, () -> {
                    JPopupMenu m = rowMenu();
                    if (m != null) {
                        m.show(table.table, e.getX(), e.getY());
                    }
                });
            }
        });
        Ui.onDoubleClick(table.table, this::open);
        Ui.key(table.table, "ENTER", this::open);
        Ui.key(table.table, "F2", this::edit);
    }

    // ------------------------------------------------------------------ working it out
    boolean isStale() {
        return stale;
    }

    /** Lines in the table. */
    int rows() {
        return table.size();
    }

    ServerFacts facts() {
        return facts;
    }

    /** Nothing is being worked out. */
    boolean idle() {
        return !working && !typing.isRunning();
    }

    /** The round, the extension or the workspace has something new. */
    void changed() {
        if (!svc.place().equals(place)) {                    // another round, or another server: nothing of the old one stays
            place = svc.place();
            facts = null;
            drafts.clear();
            chip.clear();
            only = null;
            last = null;
            tabChosen = false;
        }
        stale = true;
        source();
        if (panel.isShowing()) {
            reload();
        }
    }

    void reload() {
        stale = false;
        if (working) {
            once = true;
            return;
        }
        working = true;
        ServerFacts.From from = ServerFacts.from(ui);
        ui.background("server-page", () -> {
            try {
                return ServerFacts.of(from);
            } catch (RuntimeException e) {
                ui.engine.log("Trang Server: " + e, null);
                return null;
            }
        }, f -> {
            working = false;
            if (f != null && f.place.equals(svc.place())) {
                facts = f;
                drafts.keySet().removeIf(id -> facts.row(id) == null);
                if (!tabChosen && !svc.items().isEmpty()) {                 // the first look opens on what there is to do
                    tabChosen = true;
                    tab = f.todo > 0 ? Tab.TODO : Tab.LIST;
                }
                fill();
                bottom();
            } else {
                stale = true;
            }
            if (once || stale && panel.isShowing()) {
                once = false;
                reload();
            }
        });
    }

    // ------------------------------------------------------------------ what is asked for
    void tab(Tab t) {
        tabChosen = true;
        tab = t;
        fill();
    }

    Tab tab() {
        return tab;
    }

    private void choose(Object k) {
        chip.merge(tab, k, (a, b) -> a.equals(b) ? null : b);
        fill();
    }

    /** From another page: this tab with this chip on, null = none. */
    void show(Tab t, Kind k) {
        search.setText("");
        typing.stop();
        only = null;
        if (k == null) {
            chip.remove(t);
        } else {
            chip.put(t, k);
        }
        ui.selectTab(panel);
        tab(t);
    }

    private void only(Only o) {
        only = o;
        fill();
    }

    void by(By b) {
        by = b;
        ui.uiPrefs.set(KEY + "by", b.name());
        fill();
    }

    private boolean filtered() {
        return !search.getText().isBlank() || chip.get(tab) != null || only != null && list();
    }

    private void unfilter() {
        search.setText("");
        typing.stop();
        chip.remove(tab);
        only = null;
        fill();
    }

    /** Lines of the round, not changes or writes. */
    private boolean list() {
        return tab == Tab.TODO || tab == Tab.LIST;
    }

    // ------------------------------------------------------------------ the lines
    private static final Collator WORDS = Collator.getInstance(Locale.forLanguageTag("vi"));
    private final Map<String, RoundStore.Change> changes = new HashMap<>();

    void fill() {
        typing.stop();
        String[] words = ServerFacts.search(search.getText());
        List<Line> l = switch (tab) {
            case TODO, LIST -> lines(words);
            case CHANGES -> changed(words);
            case LOG -> written(words);
        };
        table.show(l);
        controls();
        blank(l.isEmpty());
        picked();
    }

    private List<Line> lines(String[] words) {
        boolean hosts = facts != null && facts.rows.stream().map(Row::host).distinct().limit(2).count() > 1;
        List<Column> cs = new ArrayList<>(List.of(new Column("Method", 76, 62, 110)));
        if (hosts && by != By.HOST) {
            cs.add(new Column("Host", 120, 80, 260));
        }
        boolean whole = tab == Tab.LIST, wide = wide();
        cs.add(new Column("Đường dẫn", whole ? 220 : 310, 130, 0));
        cs.add(new Column("Tên trên server", whole ? 170 : 220, 100, 0));
        cs.add(new Column("Người làm", 90, 82, 220));
        if (whole && wide) {
            cs.add(new Column("Mã", 50, 40, 70));
            cs.add(new Column("Đẩy lên", 110, 60, 200));
        }
        cs.add(new Column("Tình trạng", whole ? 170 : 220, 150, 320));
        table.columns(cs);
        if (facts == null) {
            return List.of();
        }
        Object on = chip.get(tab);
        List<Row> rows = new ArrayList<>();
        for (Row r : facts.rows) {
            if ((tab == Tab.TODO ? r.todo() : r.item() != null) && (on == null || r.is((Kind) on)) && (only == null || only.is.test(r)) && r.has(words)) {
                rows.add(r);
            }
        }
        if (tab == Tab.TODO) {
            rows.sort(Comparator.comparing(Row::kind));                      // the most urgent first; else as on the server
        }
        Map<Row, String> of = new IdentityHashMap<>();
        rows.forEach(r -> of.put(r, head(r, hosts)));
        if (by != By.HOST && by != By.NONE) {
            Map<String, java.text.CollationKey> keys = new HashMap<>();
            of.values().forEach(g -> keys.computeIfAbsent(g, WORDS::getCollationKey));
            rows.sort(Comparator.comparing((Row r) -> of.get(r).startsWith("Chưa ") || of.get(r).equals("Không rõ")).thenComparing(r -> keys.get(of.get(r))));
        }
        List<Line> out = new ArrayList<>(rows.size());
        rows.forEach(r -> out.add(line(r, of.get(r), hosts)));
        return out;
    }

    /** Room for the columns that the pane on the right tells too. */
    private boolean wide() {
        return middle.getWidth() == 0 || middle.getWidth() >= Theme.current().scaled(720);
    }

    private String head(Row r, boolean hosts) {
        return switch (by) {
            case HOST -> hosts ? r.host() : "";
            case BRANCH -> !r.branch().isEmpty() ? r.branch() : r.item() != null && !r.item().nameEmpty() ? r.item().branchPath() : "Chưa vào nhánh nào";
            case OWNER -> r.owner().isBlank() ? "Chưa có người làm" : r.owner();
            case USER -> r.item() == null ? "Chưa đẩy" : Text.blank(r.item().user()) ? "Không rõ" : r.item().user();
            case NONE -> "";
        };
    }

    private Line line(Row r, String group, boolean hosts) {
        ServerItem i = r.item();
        List<Cell> c = new ArrayList<>();
        c.add(Cell.method(r.method()));
        if (hosts && by != By.HOST) {
            c.add(Cell.of(r.host()));
        }
        c.add(Cell.mono(r.path()));
        ServerSide.Draft d = drafts.get(r.id());
        String name = d == null ? null : d.to().get("name");
        c.add(name != null ? Cell.in(name.isEmpty() ? "Để trống" : name, t -> t.accent) : i == null ? Cell.in("Chưa có trên server", t -> t.neutral).by("")
                : i.nameEmpty() ? Cell.in("Chưa đặt tên", t -> t.neutral).by("") : Cell.of(i.name()));
        c.add(i == null ? Cell.of("") : r.owner().isBlank() ? Cell.in("Chưa có", t -> t.neutral).by("") : Cell.of(r.owner()));
        if (tab == Tab.LIST && wide()) {
            c.add(new Cell(i.statusCode() == 0 ? "" : String.valueOf(i.statusCode()), i.statusCode() >= 400 ? t -> t.danger : null, GroupTable.Look.PLAIN, "", i.statusCode()));
            c.add(new Cell(ServerFacts.when(i.time()), null, GroupTable.Look.PLAIN, Text.nz(i.user()), ServerFacts.ms(i.time())));
        }
        String others = String.join(", ", r.kinds().stream().skip(1).map(k -> k.label.toLowerCase(Locale.ROOT)).toList());
        c.add(d != null ? Cell.dot("Đã sửa, chưa ghi", t -> t.accent, "") : Cell.dot(r.says(), r.kind().tone, r.codes()));
        return new Line(r.id(), group, c, r.kind().tip + (others.isEmpty() ? "" : ". Còn: " + others));
    }

    private static Function<Theme, Theme.Token> tone(RoundStore.ChangeKind k) {
        return switch (k) {
            case NEW -> t -> t.success;
            case VULN, GONE -> t -> t.danger;
            case NAME, NOTE, OWNER -> t -> t.accent;
            case STATUS, UNVULN -> t -> t.info;
            case MORE -> t -> t.slate;
        };
    }

    private List<Line> changed(String[] words) {
        table.columns(List.of(new Column("Thay đổi", 170, 110, 260), new Column("Method", 76, 62, 110), new Column("Đường dẫn", 270, 120, 0), new Column("Trước", 170, 60, 0),
                new Column("Sau", 170, 60, 0), new Column("Ai", 90, 50, 180), new Column("Lúc", 100, 60, 190)));
        changes.clear();
        List<Line> out = new ArrayList<>();
        boolean all = SEEN.equals(chip.get(tab));
        for (RoundStore.Change c : svc.changes()) {
            if (c.seen() && !all) {
                continue;
            }
            ServerItem i = c.item();
            if (words.length > 0) {
                String s = ServerFacts.words(c.kind().label, i.method(), i.url(), i.name(), c.by(), c.before(), c.after());
                if (!java.util.Arrays.stream(words).allMatch(s::contains)) {
                    continue;
                }
            }
            String id = c.kind() + "|" + i.id() + "|" + c.foundMs();
            if (changes.putIfAbsent(id, c) != null) {
                continue;
            }
            long at = ServerFacts.ms(c.when());
            out.add(new Line(id, "", List.of(Cell.dot(c.kind().label, tone(c.kind()), c.seen() ? "đã xem" : ""), Cell.method(i.method()), Cell.mono(i.pathWithQuery()),
                    Cell.in(c.before(), t -> t.neutral), Cell.of(c.after()), Cell.of(c.by()), Cell.of(at == 0 ? "thấy " + ServerFacts.brief(c.foundMs()) : ServerFacts.brief(at)).by(at == 0 ? c.foundMs() : at)),
                    at == 0 ? "Server không nói lúc nào, đây là lúc JCrawl thấy" : null));
        }
        return out;
    }

    static Function<Theme, Theme.Token> tone(WriteLog.State s) {
        return switch (s) {
            case DONE, SAME -> t -> t.success;
            case CLASH, KEPT -> t -> t.orange;
            case FAILED -> t -> t.danger;
            case LEFT, SENDING -> t -> t.pending;
        };
    }

    /** "36 đã ghi, 1 người khác vừa sửa": the states of a write that has any. */
    private static String told(WriteLog.Batch b) {
        List<String> l = new ArrayList<>();
        l.add(b.there() + " / " + b.lines().size() + " đã ghi");
        for (WriteLog.State s : List.of(WriteLog.State.CLASH, WriteLog.State.KEPT, WriteLog.State.FAILED, WriteLog.State.SENDING, WriteLog.State.LEFT)) {
            if (b.count(s) > 0) {
                l.add(b.count(s) + " " + s.label.toLowerCase(Locale.ROOT));
            }
        }
        return String.join(", ", l);
    }

    private static WriteLog.State worst(WriteLog.Batch b) {
        for (WriteLog.State s : List.of(WriteLog.State.FAILED, WriteLog.State.CLASH, WriteLog.State.SENDING, WriteLog.State.LEFT)) {
            if (b.count(s) > 0) {
                return s;
            }
        }
        return WriteLog.State.DONE;
    }

    private static boolean passed(WriteLog.Batch b) {
        return b.count(WriteLog.State.CLASH, WriteLog.State.FAILED, WriteLog.State.KEPT) > 0;
    }

    private List<Line> written(String[] words) {
        table.columns(List.of(new Column("Lúc", 165, 110, 200), new Column("Việc", 220, 120, 0), new Column("Ai ghi", 110, 60, 200), new Column("Dòng", 60, 46, 90), new Column("Kết quả", 340, 160, 0)));
        List<Line> out = new ArrayList<>();
        List<WriteLog.Batch> all = svc.writes.log().all();
        ServerWrites.Running run = svc.writes.running();
        for (int k = all.size() - 1; k >= 0; k--) {
            WriteLog.Batch b = all.get(k);
            Object on = chip.get(tab);
            if (REST.equals(on) && b.rest().isEmpty() || PASSED.equals(on) && !passed(b)) {
                continue;
            }
            if (words.length > 0) {
                StringBuilder s = new StringBuilder(b.what() + " " + b.by());
                b.lines().forEach(x -> s.append(' ').append(x.want().method()).append(' ').append(x.want().path()).append(' ').append(String.join(" ", x.want().to().values())));
                String w = ServerFacts.words(s.toString());
                if (!java.util.Arrays.stream(words).allMatch(w::contains)) {
                    continue;
                }
            }
            boolean now = run != null && run.batch().equals(b.id());
            WriteLog.State s = worst(b);
            out.add(new Line(b.id(), "", List.of(Cell.of(themythofcrawl.project.ProjectStore.time(b.at())).by(b.at()), Cell.of(b.what()), Cell.of(b.by()),
                    Cell.of(String.valueOf(b.lines().size())).by(b.lines().size()), Cell.dot(now ? "Đang ghi" : told(b), now ? t -> t.info : tone(s), now ? told(b) : "")), null));
        }
        return out;
    }

    // ------------------------------------------------------------------ the bars
    private static String count(int n) {
        return java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi")).format(n);
    }

    private void controls() {
        int unseen = svc.unseen(), all = svc.changes().size();
        tabs.setSelectedIndex(tab.ordinal(), false);
        tabs.setOptionText(0, Tab.TODO.label + (facts == null ? "" : " " + count(facts.todo)));
        tabs.setOptionText(1, Tab.LIST.label + (facts == null ? "" : " " + count(facts.lines)));
        tabs.setOptionText(2, Tab.CHANGES.label + (unseen == 0 ? "" : " " + count(unseen)));
        view.setText(tabs.optionText(tab.ordinal()));
        Object on = chip.get(tab);
        chips.forEach((k, c) -> {
            int n = facts == null ? 0 : facts.count(k);
            boolean here = tab == (k.todo ? Tab.TODO : Tab.LIST);
            bar.want(c, here && (n > 0 || k == on));
            c.set(k.label, count(n), k == on);
        });
        List<WriteLog.Batch> log = svc.writes.log().all();
        Map<String, Integer> n = Map.of(SEEN, all - unseen, REST, (int) log.stream().filter(b -> !b.rest().isEmpty()).count(), PASSED, (int) log.stream().filter(ServerPage::passed).count());
        more.forEach((k, c) -> {
            bar.want(c, tab == (k.equals(SEEN) ? Tab.CHANGES : Tab.LOG) && (n.get(k) > 0 || k.equals(on)));
            c.set(k, count(n.get(k)), k.equals(on));
        });
        bar.want(extra, only != null && list());
        extra.set(only == null ? "" : only.label, "", only != null);
        bar.want(group, list());
        group.setText(by.label);
        int clash = facts == null ? 0 : facts.count(Kind.CLASH);
        source.want(decide, clash > 0);
        decide.setText(clash + " dòng người khác vừa sửa...");
        decide.setEnabled(svc.writes.running() == null);
        bar.want(seen, tab == Tab.CHANGES);
        seen.setEnabled(unseen > 0);
        Integer m = facts == null ? null : facts.missing;
        push.setText(m == null || m == 0 ? "Đẩy API chưa đẩy" : "Đẩy " + count(m) + " API chưa đẩy");
        push.look(m != null && m > 0 ? BarButton.Look.SOLID : BarButton.Look.PLAIN, t -> t.send);
        push.setEnabled(m == null || m > 0);
        words();
    }

    private void words() {
        long at = ui.engine.pushes().lastAt(svc.config().round().toLowerCase(Locale.ROOT));
        ui.shell.words(panel, "Chỉ đọc và sửa tên, ghi chú, người làm" + (at > 0 ? ". Đẩy gần nhất " + CompareLine.when(at) : ""));
    }

    /** The round, how it was read, and how far the reading is. */
    private void source() {
        TrackingConfig c = svc.config();
        TrackingService.Reading r = svc.reading();
        boolean token = svc.tokens.present();
        round.setText(c.ready() ? "Round " + c.round() : "Server theo dõi");
        boolean bad = c.ready() && token && svc.error();
        state.setText(!c.ready() ? "Chưa nối" : !token ? "Chưa có token" : bad ? "Không lấy được" : svc.fetchedAt() > 0 ? "Đã nối" : "Chưa lấy");
        state.setToken(!c.ready() || !token ? t -> t.warning : bad ? t -> t.danger : svc.fetchedAt() > 0 ? t -> t.success : t -> t.neutral);
        int n = facts == null ? (int) svc.items().stream().filter(i -> !i.deleted()).count() : facts.lines;
        String had = svc.fetchedAt() > 0 ? "Lấy lúc " + CompareLine.when(svc.fetchedAt()) + ", " + count(n) + " API"
                + (facts != null && facts.deleted > 0 ? ", " + facts.deleted + " dòng đã xóa" : "") : svc.items().isEmpty() ? "" : "Bản lưu lần trước, " + count(n) + " API";
        String s = !c.ready() ? "Chưa có địa chỉ hoặc round" : !token ? had.isEmpty() ? "Nhập token để đọc round" : had : bad ? svc.status() + (had.isEmpty() ? "" : ". Đang hiện: " + had.toLowerCase(Locale.ROOT))
                : svc.moved() && svc.fetchedAt() > 0 ? had + ". Danh sách đổi trong lúc đọc, bấm Lấy lại cho đủ" : had.isEmpty() ? svc.status() : had;
        says.setText(s);
        says.setToolTipText(svc.status());
        source.want(connect, r == null && (!c.ready() || !token));
        connect.setText(c.ready() ? "Nhập token..." : "Nối server...");
        source.want(reading, r != null);
        source.want(readBar, r != null);
        source.want(stopRead, r != null);
        if (r != null) {
            reading.setText(r.stopping() ? "Đang dừng" : !r.trying().isEmpty() ? r.trying() : "Đang đọc trang " + r.page() + (r.of() > 0 ? " / " + r.of() : ""));
            readBar.setIndeterminate(r.of() <= 0);
            readBar.setMaximum(Math.max(1, r.of()));
            readBar.setValue(Math.max(0, r.page() - 1));
            stopRead.setEnabled(!r.stopping());
        }
        again.setEnabled(r == null && c.ready());
        source.revalidate();
        source.repaint();
        if (table != null && table.size() == 0) {
            blank(true);
        }
    }

    /** Words in place of an empty table: why it is empty and the one thing to do. */
    private void blank(boolean none) {
        cards.show(middle, none ? "empty" : "table");
        if (!none) {
            return;
        }
        TrackingConfig c = svc.config();
        boolean nothing = svc.items().isEmpty();
        if (tab == Tab.LOG) {
            if (filtered()) {
                say("Không có lần ghi nào khớp", "Bỏ lọc để thấy lại cả danh sách.", "Bỏ lọc", this::unfilter);
            } else {
                say("Chưa ghi gì lên round này", "Mỗi lần ghi tên, ghi chú, người làm sẽ có ở đây và hoàn tác được.", null, null);
            }
        } else if (!c.ready()) {
            say("Chưa nối server theo dõi", "Nhập địa chỉ server, round và token. JCrawl đọc round về để biết API nào đã được tính.", "Nối server...", () -> TrackingDialog.open(ui, svc));
        } else if (nothing && svc.reading() != null) {
            say("Đang đọc round " + c.round(), "Chỉ đọc, chưa đổi gì trên server.", null, null);
        } else if (nothing && !svc.tokens.present()) {
            say("Chưa nhập token", "Token chỉ nằm trong bộ nhớ, không lưu ra file.", "Nhập token...", () -> TrackingDialog.open(ui, svc));
        } else if (nothing && svc.error()) {
            say("Không lấy được round " + c.round(), svc.status(), "Thử lại", () -> svc.refresh(true));
        } else if (nothing && svc.fetchedAt() == 0) {
            say("Chưa lấy round " + c.round(), "Đọc round từ server để thấy còn thiếu gì.", "Lấy round", () -> svc.refresh(true));
        } else if (tab == Tab.CHANGES) {
            if (!search.getText().isBlank()) {
                say("Không có thay đổi nào khớp", "Đang tìm \"" + search.getText().strip() + "\".", "Bỏ lọc", this::unfilter);
            } else if (svc.changes().isEmpty()) {
                say("Chưa thấy thay đổi nào", "Mỗi lần lấy lại, chỗ khác so với lần trước sẽ có ở đây.", null, null);
            } else {
                say("Bạn đã xem hết", svc.changes().size() + " thay đổi cũ vẫn còn đó.", "Xem lại phần đã xem", () -> choose(SEEN));
            }
        } else if (facts == null) {
            say("Đang đối chiếu với extension", "", null, null);
        } else if (filtered()) {
            List<String> l = new ArrayList<>();
            if (chip.get(tab) instanceof Kind k) {
                l.add(k.label.toLowerCase(Locale.ROOT));
            }
            if (only != null) {
                l.add(only.label.toLowerCase(Locale.ROOT));
            }
            if (!search.getText().isBlank()) {
                l.add("chữ \"" + search.getText().strip() + "\"");
            }
            say("Không có dòng nào khớp", "Đang lọc: " + String.join(", ", l) + ".", "Bỏ lọc", this::unfilter);
        } else if (tab == Tab.TODO && facts.lines > 0) {
            say("Không còn việc nào ở server", count(facts.lines) + " API trên server, tất cả đã có tên và khớp với extension.", "Xem cả danh sách", () -> tab(Tab.LIST));
        } else {
            say("Round " + c.round() + " chưa có API nào", "Server trả lời nhưng round còn trống. Kiểm tra lại số round nếu thấy lạ.", "Cài đặt server...", () -> TrackingDialog.open(ui, svc));
        }
    }

    private void say(String title, String more, String button, Runnable run) {
        empty.setMessage(title, more);
        emptyMain.setVisible(button != null);
        emptyMain.setText(button == null ? "" : button);
        emptyRun = run == null ? () -> { } : run;
    }

    // ------------------------------------------------------------------ the pane on the right
    private List<Row> pickedRows() {
        return facts == null || !list() ? List.of() : table.pickedIds().stream().map(facts::row).filter(java.util.Objects::nonNull).toList();
    }

    private void picked() {
        if (split == null || !split.on()) {
            return;
        }
        pane.lock(svc.writes.running() != null);
        List<String> people = facts == null ? List.of() : facts.people;
        String id = table.current();
        if (id == null) {
            pane.nothing(tab == Tab.LOG ? "Bôi một lần ghi để xem từng dòng của nó." : tab == Tab.CHANGES ? "Bôi một thay đổi để xem dòng đó trên server." : "Bôi một dòng để xem và sửa tên, ghi chú, người làm trên server.");
            return;
        }
        switch (tab) {
            case LOG -> {
                WriteLog.Batch b = svc.writes.log().of(id);
                if (b != null) {
                    ServerWrites.Running run = svc.writes.running();
                    if (run == null || !run.batch().equals(id) || !drawLog.isRunning()) {
                        pane.batch(b, svc.writes.log(), b.place().equals(WriteLog.mark(svc.place())));
                    }
                }
            }
            case CHANGES -> {
                RoundStore.Change c = changes.get(id);
                Row r = c == null || facts == null ? null : facts.row(ServerFacts.id(c.item()));
                if (r != null) {
                    pane.show(r, drafts.get(r.id()), c, people);
                } else if (c != null) {
                    pane.gone(c);
                }
            }
            default -> {
                List<Row> l = pickedRows();
                if (l.size() > 1) {
                    pane.several(l, people);
                } else if (facts != null && facts.row(id) != null) {
                    pane.show(facts.row(id), drafts.get(id), null, people);
                }
            }
        }
    }

    /** F2: types into the name. */
    private void edit() {
        if (!split.on()) {
            openSide(true);
        }
        pane.focus();
    }

    private void open() {
        List<Row> l = pickedRows();
        if (l.size() == 1) {
            open(l.get(0));
        } else if (tab == Tab.CHANGES && changes.get(table.current()) != null && facts != null) {
            Row r = facts.row(ServerFacts.id(changes.get(table.current()).item()));
            if (r != null) {
                open(r);
            }
        }
    }

    private void open(Row r) {
        ApiGroup g = r.gid() == 0 ? null : ui.engine.group(r.gid());
        if (g != null) {
            ui.jumpToGroup(g);
        } else {
            ui.flash("Extension chưa có API này");
        }
    }

    private final class Does implements ServerSide.Does {
        @Override
        public void typed(Row r, Map<String, String> to) {
            ServerSide.Draft had = drafts.get(r.id());
            if (to.isEmpty()) {
                drafts.remove(r.id());
            } else {
                Map<String, String> from = new HashMap<>();
                ServerEditor.FIELDS.forEach(k -> from.put(k, WriteLog.field(r.item(), k)));
                drafts.put(r.id(), new ServerSide.Draft(had == null ? from : had.from(), Map.copyOf(to)));
            }
            if (had == null != to.isEmpty() || had != null && !to.isEmpty()) {
                redraw(r);
            }
            if (to.isEmpty()) {
                picked();
            }
            bottom();
        }

        @Override
        public void write(Row r, Map<String, String> to) {
            if (!to.isEmpty()) {
                List<Want> l = List.of(Want.of(r.item(), to));
                ServerEditor.ask(ui, "Ghi lên server", ServerEditor.what(l), facts.place, l, "");
            }
        }

        @Override
        public void owner(List<Row> of, String who) {
            List<Want> l = of.stream().filter(r -> !who.equals(r.owner().trim())).map(r -> Want.of(r.item(), Map.of("owner", who))).toList();
            if (l.isEmpty()) {
                ui.flash(who.isEmpty() ? "Các dòng này chưa có người làm" : "Các dòng này đã là của " + who);
                return;
            }
            ServerEditor.ask(ui, who.isEmpty() ? "Bỏ trống người làm" : "Ghi người làm: " + who, "Ghi người làm", facts.place, l, "");
        }

        @Override
        public void nameMany(List<Row> of) {
            ServerEditor.names(ui, facts.place, of);
        }

        @Override
        public void keepServer(Row r) {
            keep(List.of(r));
        }

        @Override
        public void takeMine(Row r) {
            List<Want> l = List.of(ServerDialogs.over(r));
            ServerEditor.ask(ui, "Ghi đè bằng bản của tôi", ServerEditor.what(l), facts.place, l, "");
        }

        @Override
        public void open(Row r) {
            ServerPage.this.open(r);
        }

        @Override
        public void compare(Row r) {
            if (r.api() != null) {
                toPush();
                ui.comparePage.table.pick(r.api().key());
            } else {
                ui.selectTab(ui.comparePage.panel);
                ui.comparePage.cards.choose(Compare.Group.SERVER);
            }
        }

        @Override
        public void styles() {
            ServerEditor.manageStyles(ui, ServerPage.this::changed);
        }

        @Override
        public Map<String, String> names(Row r) {
            ApiGroup g = r.gid() == 0 ? null : ui.engine.group(r.gid());
            Map<String, String> out = new LinkedHashMap<>();
            if (g != null && r.item() != null) {
                List<NameStyle> l = new ArrayList<>(svc.nameStyles());
                String first = svc.defaultNameStyle();
                l.sort(Comparator.comparing((NameStyle s) -> !s.id().equals(first)));
                for (NameStyle s : l) {
                    String n = ServerFacts.suggest(ui.engine, r.item(), g, s);
                    if (!n.isEmpty()) {
                        out.put(s.label(), n);
                    }
                }
            }
            return out;
        }

        @Override
        public void undo(WriteLog.Batch b) {
            ServerEditor.undo(ui, b);
        }

        @Override
        public void resume(WriteLog.Batch b, boolean failed) {
            goOn(b, failed);
        }
    }

    /** One line of the table says what is typed for it. */
    private void redraw(Row r) {
        boolean hosts = facts.rows.stream().map(Row::host).distinct().limit(2).count() > 1;
        if (list()) {
            table.change(line(r, head(r, hosts), hosts));
        }
    }

    // ------------------------------------------------------------------ writing
    private String running() {
        ServerWrites.Running r = svc.writes.running();
        return r == null ? "" : r.batch();
    }

    /** A line was written, or something began or ended. */
    private void progress() {
        if (svc.writes.running() != null) {
            last = null;
            if (tab == Tab.LOG && panel.isShowing() && !drawLog.isRunning()) {
                drawLog.start();
            }
        }
        if (panel.isShowing()) {
            bottom();
            pane.lock(svc.writes.running() != null);
            decide.setEnabled(svc.writes.running() == null);
        }
    }

    /** Hears how every write from here ends. */
    void ended(ServerWrites.Outcome o) {
        last = o;
        WriteLog.Batch b = o.batch();
        if (b != null) {
            Set<String> there = new HashSet<>();
            b.lines().stream().filter(l -> l.state().there()).forEach(l -> there.add("s:" + l.want().id()));
            drafts.keySet().removeAll(there);
        }
        changed();
        if (panel.isShowing()) {
            fill();
            bottom();
            return;
        }
        String s = summary(o);
        if (b != null) {
            ui.toastPane.showUndoToast(s, "Xem chi tiết", () -> showBatch(b.id()));
        } else {
            ui.flash(s);
        }
    }

    private static String summary(ServerWrites.Outcome o) {
        return o.batch() == null ? o.why() : o.batch().what() + ": " + told(o.batch()) + (o.why().isEmpty() ? "" : ". Đã dừng: " + o.why().substring(0, 1).toLowerCase(Locale.ROOT) + o.why().substring(1));
    }

    private void showBatch(String id) {
        ui.selectTab(panel);
        search.setText("");
        chip.remove(Tab.LOG);
        tab(Tab.LOG);
        table.pick(id);
        if (!split.on()) {
            openSide(true);
        }
    }

    private void goOn() {
        WriteLog.Batch b = last == null || last.batch() == null ? null : svc.writes.log().of(last.batch().id());
        if (b != null) {
            goOn(b, b.rest().isEmpty());
        }
    }

    /** These lines were shown and agreed to when the write began. */
    private void goOn(WriteLog.Batch b, boolean failed) {
        if (!ServerEditor.busy(ui) && !svc.writes.resume(b, failed, this::ended)) {
            ui.flash("Lần ghi này không còn gì để ghi tiếp");
        }
    }

    private void writeDrafts() {
        List<Want> l = new ArrayList<>();
        drafts.forEach((id, d) -> {
            Row r = facts == null ? null : facts.row(id);
            if (r != null && r.item() != null) {
                l.add(Want.of(r.item(), d.to()));
            }
        });
        ServerEditor.ask(ui, "Ghi các dòng đã sửa", ServerEditor.what(l), svc.place(), l, "");
    }

    private void dropDrafts() {
        Map<String, ServerSide.Draft> had = new LinkedHashMap<>(drafts);
        drafts.clear();
        fill();
        bottom();
        ui.toastPane.showUndoToast("Đã bỏ " + had.size() + " dòng chưa ghi", "Hoàn tác", () -> {
            had.forEach(drafts::putIfAbsent);
            fill();
            bottom();
        });
    }

    private void keep(List<Row> of) {
        svc.writes.keep(of.stream().map(Row::clash).filter(java.util.Objects::nonNull).toList(), this::changed);
    }

    private void decide(List<Row> of) {
        if (!of.isEmpty() && !ServerEditor.busy(ui)) {
            String at = facts.place;
            new ServerDialogs.Clashes(ui, of, this::keep, l -> ServerEditor.write(ui, ServerEditor.what(l), at, l, "")).frame.show();
        }
    }

    /** The line under the table: what is written now, what waits to be, or how the last write ended. */
    void bottom() {
        ServerWrites.Running r = svc.writes.running();
        boolean run = r != null, some = !run && !drafts.isEmpty(), over = !run && !some && last != null;
        WriteLog.Batch b = over && last.batch() != null ? svc.writes.log().of(last.batch().id()) : null;
        int rest = b == null ? 0 : b.rest().size(), failed = b == null ? 0 : b.failed().size();
        bottom.want(bar2, run);
        bottom.want(right, run || some);
        bottom.want(stopWrite, run);
        bottom.want(detail, run && !r.batch().isEmpty() || b != null);
        bottom.want(writeAll, some);
        bottom.want(dropAll, some);
        bottom.want(goOn, rest > 0 || failed > 0);
        bottom.want(back, b != null && b.of().isEmpty() && !svc.writes.log().back(b).isEmpty());
        bottom.want(hide, over);
        foot.setVisible(run || some || over);
        if (run) {
            left.setFont(Theme.current().boldFont);
            left.setText((r.stopping() ? "Đang dừng: " : "Đang " + (r.what().isEmpty() ? "ghi" : r.what().substring(0, 1).toLowerCase(Locale.ROOT) + r.what().substring(1)) + ": ") + r.at() + " / " + r.of());
            bar2.setMaximum(Math.max(1, r.of()));
            bar2.setValue(r.at());
            right.setText(r.there() + " xong" + (r.clash() > 0 ? ", " + r.clash() + " bỏ qua vì người khác vừa sửa" : "") + (r.failed() > 0 ? ", " + r.failed() + " không ghi được" : ""));
            stopWrite.setEnabled(!r.stopping());
        } else if (some) {
            left.setFont(Theme.current().boldFont);
            left.setText(drafts.size() + " dòng đã sửa, chưa ghi");
            right.setText("Đóng Burp là mất phần chưa ghi");
            writeAll.setText(drafts.size() == 1 ? "Ghi dòng này..." : "Ghi cả " + drafts.size() + " dòng...");
        } else if (over) {
            left.setFont(Theme.current().baseFont);
            left.setText(summary(b == null ? last : new ServerWrites.Outcome(b, last.why())));
            goOn.setText(rest > 0 ? "Ghi tiếp " + rest + " dòng" : "Thử lại " + failed + " dòng");
        }
        foot.revalidate();
        foot.repaint();
    }

    // ------------------------------------------------------------------ menus and what they do
    private JPopupMenu groupMenu() {
        ClusterMenu m = ClusterMenu.popup();
        for (By b : By.values()) {
            m.pick(b.label, null, by == b, () -> by(b));
        }
        m.cluster(Theme.Cluster.MINOR);
        boolean any = by != By.NONE && !table.empty();
        m.item("Thu gọn mọi nhóm", (c, s) -> Icons.chevronsUp(c, s), null, any, () -> table.foldAll(true));
        m.item("Mở mọi nhóm", (c, s) -> Icons.chevronsDown(c, s), null, any, () -> table.foldAll(false));
        return m.menu();
    }

    private JPopupMenu actionsMenu() {
        boolean has = !svc.items().isEmpty(), idle = svc.writes.running() == null;
        List<Row> on = pickedRows().stream().filter(r -> r.item() != null).toList();
        ClusterMenu m = ClusterMenu.popup().cluster(Theme.Cluster.ARRANGE);
        m.item("Đặt tên theo nhánh...", Icons::branch, on.size() > 1 ? on.size() + " dòng đang bôi" : "cả round", has && idle,
                () -> ServerEditor.nameMany(ui, on.size() > 1 ? on.stream().map(Row::item).toList() : svc.items()));
        m.item("Kiểu tên...", Icons::sliders, () -> ServerEditor.manageStyles(ui, this::changed));
        boolean back = svc.writes.log().last(svc.place()) != null;
        m.item("Hoàn tác lần ghi cuối...", (c, s) -> Icons.undo(c, s), back ? null : "chưa ghi gì", back && idle, () -> ServerEditor.undoLast(ui));
        m.cluster(Theme.Cluster.VIEW);
        m.item("Thống kê round...", (c, s) -> Icons.chart(c, s), null, has, this::stats);
        m.item("Xuất Excel round", (c, s) -> Icons.excel(c, s), null, has, this::exportExcel);
        m.cluster(Theme.Cluster.MINOR);
        m.item("Tự đẩy lên server...", Icons::send, () -> AutoPushDialog.open(ui));
        m.item("Cài đặt server...", Icons::gear, () -> TrackingDialog.open(ui, svc));
        return m.menu();
    }

    JPopupMenu rowMenu() {
        List<Row> of = pickedRows();
        if (of.isEmpty()) {
            return null;
        }
        Row x = of.get(0);
        int n = of.size();
        boolean one = n == 1, idle = svc.writes.running() == null;
        List<Row> on = of.stream().filter(r -> r.item() != null).toList();
        ClusterMenu m = ClusterMenu.popup().head(one ? x.method() + " " + Text.shortPath(x.path(), 60) : n + " dòng đang bôi", one ? x.host() : tab.label).full(one ? x.path() : null);
        Does does = new Does();
        if (!on.isEmpty()) {
            m.cluster(Theme.Cluster.ARRANGE);
            if (one) {
                m.item("Sửa tên, ghi chú, người làm", Icons::edit, "F2", this::edit);
            }
            boolean known = on.stream().anyMatch(r -> r.gid() != 0);
            m.item("Đặt tên theo nhánh...", Icons::branch, known ? null : "extension chưa có", known && idle, () -> does.nameMany(on));
            if (!Text.blank(svc.config().myServerUser())) {
                String me = svc.config().myServerUser();
                m.item("Ghi người làm là " + me + "...", (c, s) -> Icons.users(c, s), null, idle, () -> does.owner(on, me));
            }
        }
        List<Row> clash = of.stream().filter(r -> r.clash() != null).toList();
        if (!clash.isEmpty()) {
            m.item("Chọn giữ bản nào...", Icons::strategySwap, null, idle, () -> decide(clash));
        }
        if (of.stream().anyMatch(r -> r.is(Kind.PUSH))) {
            m.cluster(Theme.Cluster.PUSH);
            m.item("Đẩy ở trang Đối chiếu...", Icons::upload, () -> does.compare(of.stream().filter(r -> r.is(Kind.PUSH)).findFirst().orElseThrow()));
        }
        m.cluster(Theme.Cluster.VIEW);
        boolean here = one && x.gid() != 0;
        m.item("Xem trong Cây", Icons::branch, here ? null : one ? "extension chưa có" : "bôi 1 dòng", here, () -> open(x));
        List<String> names = on.stream().map(Row::name).filter(s -> !s.isBlank()).toList();
        m.item("Chép tên trên server", (c, s) -> Icons.copy(c), names.isEmpty() ? "chưa đặt tên" : null, !names.isEmpty(), () -> copy(names, "tên"));
        List<String> branches = of.stream().map(Row::branch).filter(s -> !s.isBlank()).toList();
        m.item("Chép tên nhánh", (c, s) -> Icons.copy(c), branches.isEmpty() ? "chưa vào nhánh nào" : null, !branches.isEmpty(), () -> copy(branches, "tên nhánh"));
        m.item("Chép URL", (c, s) -> Icons.copy(c), () -> copy(of.stream().map(r -> r.item() == null ? r.api().url() : r.item().url()).toList(), "URL"));
        return m.menu();
    }

    private void copy(List<String> l, String what) {
        Ui.copyToClipboard(String.join("\n", l));
        ui.flash("Đã chép " + l.size() + " " + what);
    }

    /** What the round lacks is pushed from one place: the page that knows every copy of it. */
    void toPush() {
        ui.selectTab(ui.comparePage.panel);
        ui.comparePage.cards.choose(Compare.Group.PUSH);
    }

    void stats() {
        List<ServerItem> l = svc.items();
        if (l.isEmpty()) {
            ui.flash("Chưa lấy round nào từ server");
            return;
        }
        ui.background("server-stats", () -> java.util.Optional.ofNullable(ServerFacts.uncovered(l, ui.engine)), u -> new ServerDialogs.Stats(ui, l, u.orElse(null), (label, is) -> {
            unfilter();
            ui.selectTab(panel);
            only = new Only(label, is);
            tab(Tab.LIST);
        }).frame.show());
    }

    void exportExcel() {
        if (svc.items().isEmpty()) {
            ui.info("Chưa có dữ liệu round. Bấm Lấy lại ở trang Server trước.");
            return;
        }
        // V_12.8: the workbook is built and written off the EDT
        var cfg = svc.config();
        var items = svc.items();
        var result = svc.result();
        var log = svc.changes();
        boolean inProject = ui.project.ready();
        ui.flash("Đang xuất Excel round " + cfg.round() + "...");
        ui.background("round-excel", () -> {
            byte[] x = RoundWorkbook.build(cfg, items, result, log, ui.engine);
            String day = java.time.LocalDate.now().toString();
            Path dir = inProject ? ui.project.store().folder("bao-cao", "server") : ui.outDir();
            Files.createDirectories(dir);
            Path f = dir.resolve("Round_" + cfg.round() + "_" + day + ".xlsx");
            Files.write(f, x);
            try {
                java.awt.Desktop.getDesktop().open(f.toFile());
            } catch (Exception ignored) {
                // headless / no Excel
            }
            return f;
        }, f -> ui.flash("Đã xuất " + f));
    }
}
