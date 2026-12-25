package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.GridBagLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Timer;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActivityLog;
import themythofcrawl.core.ActivityLog.Event;
import themythofcrawl.core.LogSort;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.FilterChip;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 Cài đặt > Hỗ trợ > Nhật ký: everything that happened since Burp started, the newest first, or by API. What the user clicked is only
 * shown when it is asked for. Nothing is ever deleted here: "bắt đầu lại từ bây giờ" hides what is older. EDT.
 */
final class LogPage {
    private static final String KEY = "tmoc.log.";
    /** So many lines are shown before "Hiện hết". */
    static final int MOST = 2000;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss"), DAY = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss"),
            FILE = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm");

    /** A line with what it costs to find out about it, so that it is found out once. */
    private record Known(Event event, LogSort sort, String text) {
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final OneRow bar = new OneRow(Theme.BAR_PAGE);
    final OneRow foot = new OneRow(Theme.BAR_STATUS);
    final FilterChip all = new FilterChip("", null);
    final Map<LogSort, FilterChip> sorts = new EnumMap<>(LogSort.class);
    final BarButton byApi = new BarButton("Theo API").glyph(Icons::api);
    final SearchField search = new SearchField("Tìm API, path, nội dung", 18);
    final BarButton more = BarButton.icon(Icons::menu, "Việc khác với nhật ký");
    final GroupTable table = new GroupTable("Nhật ký", this::picked).heads(this::head);
    final JLabel count = Ui.muted(" ");
    final LinkButton rest = new LinkButton("Hiện hết", () -> most(true));
    final LinkButton older = new LinkButton("", () -> from(0));
    final Pill kind = Pill.badge(" ", t -> t.neutral);
    final JLabel what = Ui.bold(" ");
    final JTextArea words = new JTextArea() {
        private static final long serialVersionUID = 1L;

        @Override
        public void updateUI() {
            super.updateUI();
            setBackground(Theme.current().surface);
        }
    };
    final EmptyState empty = new EmptyState(t -> Icons.document(t.muted, 28), " ", " ");
    final JButton emptyMain = Ui.tall(Ui.secondaryBtn("Bỏ lọc", null, this::unfilter));
    private final BarButton open = new BarButton("Mở API").glyph(Icons::api), copy = new BarButton("Chép").glyph(Icons::document);
    private final MainPanel ui;
    private final Engine engine;
    private final SideSplit split;
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    private final Timer typing = new Timer(140, Ui.safe(e -> fill()));
    private Map<Long, Known> known = new HashMap<>();
    /** The words of a line, folded, for the search; empty while nothing is searched. */
    private final Map<Long, String> folded = new HashMap<>();
    private List<Known> lines = List.of();
    private final Map<String, Known> shown = new LinkedHashMap<>();
    private LogSort sort;
    private boolean groups, whole;
    private int[] many = new int[LogSort.values().length];
    private long from, seen = -1, next;
    private int world;

    LogPage(MainPanel ui) {
        this.ui = ui;
        this.engine = ui.engine;
        typing.setRepeats(false);
        bars();
        panel.add(ListPage.framed(bar, t -> t.surface), BorderLayout.NORTH);
        JScrollPane s = MainPanel.scroll(table.table);
        s.setBorder(BorderFactory.createEmptyBorder());
        JPanel box = new JPanel(new GridBagLayout());
        box.setOpaque(false);
        JPanel stack = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        stack.setOpaque(false);
        stack.add(empty, BorderLayout.CENTER);
        emptyMain.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        JPanel cta = Ui.flow(java.awt.FlowLayout.CENTER, emptyMain);
        cta.setOpaque(false);
        stack.add(cta, BorderLayout.SOUTH);
        box.add(stack);
        middle.add(s, "table");
        middle.add(box, "empty");
        middle.setMinimumSize(new Dimension(0, Theme.current().scaled(120)));
        split = new SideSplit(ui.uiPrefs, KEY, middle, detail(), true).wide(150, 40);
        split.filled(false);
        panel.add(split.split, BorderLayout.CENTER);
        foot.left(count, rest, older);
        panel.add(foot, BorderLayout.SOUTH);
        table.columns(List.of(new Column("Giờ", 78, 70, 130), new Column("Loại", 104, 90, 130), new Column("API", 56, 48, 90), new Column("Nội dung", 600, 200, 0),
                new Column("Mất", 76, 60, 110)));
        mouse();
        groups = "on".equals(ui.uiPrefs.get(KEY + "api"));
        fill();
    }

    private void bars() {
        all.setToolTipText("Mọi dòng, trừ nút bạn đã bấm (ở ô Thao tác)");
        all.addActionListener(Ui.safe(e -> sort(null)));
        for (LogSort s : LogSort.values()) {
            FilterChip c = new FilterChip("", t -> tone(t, s));
            c.setToolTipText(s.about);
            c.addActionListener(Ui.safe(e -> sort(sort == s ? null : s)));
            c.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
            sorts.put(s, c);
        }
        byApi.setToolTipText("Gom các dòng của một API vào một chỗ");
        byApi.addActionListener(Ui.safe(e -> groups(!groups)));
        search.setToolTipText("Tìm trong nội dung, API, giờ (Ctrl+F)");
        search.setPreferredSize(new Dimension(Theme.current().scaled(220), Theme.current().scaled(Theme.CONTROL)));
        search.onChange(q -> typing.restart());
        Ui.key(search, "DOWN", () -> table.table.requestFocusInWindow());
        Ui.key(search, "ESCAPE", () -> search.setText(""));
        more.opens(() -> pageMenu().menu());
        bar.left(all);
        sorts.values().forEach(bar::left);
        bar.right(byApi, search, more);
        bar.squeeze("words", byApi);
        for (LogSort s : List.of(LogSort.CLICK, LogSort.SYSTEM, LogSort.SETTING, LogSort.MOVE)) {
            bar.fold(s.name(), sorts.get(s));                        // what is asked for least goes first, into the menu
        }
        bar.squeeze("chips", sorts.get(LogSort.CATCH), sorts.get(LogSort.SEND), sorts.get(LogSort.ERROR));
        for (LogSort s : List.of(LogSort.CATCH, LogSort.SEND, LogSort.ERROR)) {
            bar.fold(s.name(), sorts.get(s));
        }
        for (JButton b : List.of(all, byApi, more, open, copy)) {
            b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }
        rest.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        older.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
    }

    private JPanel detail() {
        OneRow head = new OneRow(Theme.BAR_PAGE);
        what.setMinimumSize(new Dimension(60, 1));
        open.setToolTipText("Mở API của dòng này ở Bảng API (Enter)");
        open.addActionListener(Ui.safe(e -> openPicked()));
        copy.setToolTipText("Chép các dòng đang bôi, cả phần chi tiết (Ctrl+C)");
        copy.addActionListener(Ui.safe(e -> copyPicked()));
        BarButton close = BarButton.icon(ListSide::x, "Đóng khung chi tiết");
        close.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        close.addActionListener(Ui.safe(e -> table.table.clearSelection()));
        head.left(kind).middle(what).right(open, copy, close);
        head.squeeze("words", open, copy);
        words.setEditable(false);
        words.setLineWrap(true);
        words.setWrapStyleWord(true);
        words.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_4, Theme.SPACE_2, Theme.SPACE_4));
        words.getAccessibleContext().setAccessibleName("Chi tiết của dòng đang bôi");
        JScrollPane s = MainPanel.scroll(words);
        s.setBorder(BorderFactory.createEmptyBorder());
        JPanel p = new JPanel(new BorderLayout());
        p.add(ListPage.framed(head, t -> t.surfaceAlt), BorderLayout.NORTH);
        p.add(s, BorderLayout.CENTER);
        p.setMinimumSize(new Dimension(0, Theme.current().scaled(100)));
        return p;
    }

    static Theme.Token tone(Theme t, LogSort s) {
        return switch (s) {
            case CATCH -> t.info;
            case SEND -> t.success;
            case ERROR -> t.danger;
            case MOVE -> t.accent;
            case SETTING -> t.indigo;
            case SYSTEM, CLICK -> t.neutral;
        };
    }

    private void mouse() {
        table.table.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                popup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                popup(e);
            }

            private void popup(MouseEvent e) {
                int r = table.table.rowAtPoint(e.getPoint());
                if (!e.isPopupTrigger() || r < 0) {
                    return;
                }
                if (!table.table.isRowSelected(r)) {
                    table.table.changeSelection(r, 1, false, false);
                }
                Ui.runSafe(table.table, () -> menu().menu().show(table.table, e.getX(), e.getY()));
            }
        });
        Ui.onDoubleClick(table.table, this::openPicked);
        Ui.key(table.table, "ENTER", this::openPicked);
        Ui.key(table.table, "ctrl C", this::copyPicked);
        Ui.key(table.table, "ESCAPE", () -> table.table.clearSelection());
    }

    // ------------------------------------------------------------------ what is shown
    /** The page is opened. */
    void shown() {
        next = 0;
        fill();
    }

    /** New lines come in while the page is open; the more lines there are, the less often. */
    void refreshIfVisible() {
        long now = System.currentTimeMillis();
        if (now < next || seen == ActivityLog.last() && world == ActivityLog.world() || !panel.isVisible() || !ui.isShowing(ui.settings.panel) || typing.isRunning()) {
            return;
        }
        fill();
    }

    void sort(LogSort s) {
        sort = s;
        whole = false;
        fill();
    }

    LogSort sort() {
        return sort;
    }

    void groups(boolean on) {
        groups = on;
        ui.uiPrefs.set(KEY + "api", on ? "on" : "off");
        fill();
    }

    void most(boolean everything) {
        whole = everything;
        fill();
    }

    /** Only what is newer than this line; 0 = everything. */
    void from(long no) {
        long was = from;
        from = no;
        fill();
        if (no > 0) {
            ui.toastPane.showUndoToast("Nhật ký bắt đầu lại từ bây giờ, dòng cũ vẫn còn", "Hoàn tác", () -> from(was));
        }
    }

    private void unfilter() {
        sort = null;
        if (search.getText().isEmpty()) {
            fill();
        } else {
            search.setText("");
            fill();
        }
    }

    /** What is new is added; what was there is not looked at again. */
    private void read() {
        world = ActivityLog.world();
        seen = ActivityLog.last();
        List<Event> now = ActivityLog.recent(ActivityLog.ALL);
        Map<Long, Known> keep = new HashMap<>(now.size() * 2);
        List<Known> l = new ArrayList<>(now.size());
        for (Event e : now) {
            Known k = known.get(e.no());
            k = k == null ? new Known(e, LogSort.of(e), words(e)) : k.event == e ? k : new Known(e, k.sort, k.text);
            keep.put(e.no(), k);
            l.add(k);
        }
        Collections.reverse(l);
        known = keep;
        lines = l;
        folded.keySet().retainAll(keep.keySet());
    }

    /** Without the number of the API, which has a column of its own. */
    static String words(Event e) {
        String s = Icons.stripInlineSymbols(e.text()).replace('\n', ' ').strip();
        if (e.api() != null) {
            String api = Text.apiLabel(e.api());
            s = s.startsWith("[" + api + "]") ? s.substring(api.length() + 2) : s.startsWith(api + " ") ? s.substring(api.length()) : s;
        }
        return s.strip();
    }

    private String folded(Known k) {
        return folded.computeIfAbsent(k.event.no(), n -> {
            ApiGroup g = api(k.event);
            return Text.fold(k.text + " " + k.sort.label + " " + time(k.event) + (k.event.api() == null ? "" : " " + Text.apiLabel(k.event.api()))
                    + (g == null ? "" : " " + g.method() + " " + g.path() + " " + g.branch()));
        });
    }

    /** The API of a line; null when it is about none, when that one is gone or belongs to a workspace that was open before. */
    private ApiGroup api(Event e) {
        return e.api() == null || e.world() != world ? null : engine.group(e.api());
    }

    static String time(Event e) {
        LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochMilli(e.atMs()), ZoneId.systemDefault());
        return t.format(t.toLocalDate().equals(LocalDate.now()) ? TIME : DAY);
    }

    void fill() {
        long t0 = System.nanoTime();
        typing.stop();
        read();
        String q = Text.fold(Text.nz(search.getText()).trim());
        if (q.isEmpty()) {
            folded.clear();
        }
        int[] n = new int[LogSort.values().length];
        List<Known> fit = new ArrayList<>();
        int here = 0, hidden = 0;
        for (Known k : lines) {
            if (k.event.no() <= from) {
                hidden++;
                continue;
            }
            here++;
            if (!q.isEmpty() && !folded(k).contains(q)) {
                continue;
            }
            n[k.sort.ordinal()]++;
            if (sort == null ? k.sort != LogSort.CLICK : k.sort == sort) {
                fit.add(k);
            }
        }
        int sum = 0;
        for (LogSort s : LogSort.values()) {
            sum += s == LogSort.CLICK ? 0 : n[s.ordinal()];
            sorts.get(s).set(s.label, HistoryPane.number(n[s.ordinal()]), sort == s);
            bar.want(sorts.get(s), n[s.ordinal()] > 0 || sort == s);
        }
        many = n;
        all.set("Tất cả", HistoryPane.number(sum), sort == null);
        byApi.look(groups ? BarButton.Look.TINT : BarButton.Look.PLAIN, t -> t.accent);
        List<Known> show = whole || fit.size() <= MOST ? fit : fit.subList(0, MOST);
        shown.clear();
        List<Line> out = new ArrayList<>(show.size());
        for (Known k : show) {
            String id = String.valueOf(k.event.no());
            shown.put(id, k);
            out.add(line(id, k));
        }
        table.show(out);
        String only = sort == null ? "" : sort.label + ": ";
        count.setText(fit.isEmpty() ? " " : only + (show.size() < fit.size() ? (sort == null ? "Đang hiện " : "đang hiện ") + HistoryPane.number(show.size()) + " dòng mới nhất trong " + HistoryPane.number(fit.size())
                : HistoryPane.number(fit.size()) + " dòng, từ " + time(fit.get(fit.size() - 1).event)));
        foot.want(rest, show.size() < fit.size());
        foot.want(older, hidden > 0);
        older.setText("Hiện lại " + HistoryPane.number(hidden) + " dòng cũ hơn");
        blank(out.isEmpty(), here, q);
        picked();
        long ms = (System.nanoTime() - t0) / 1_000_000;
        next = System.currentTimeMillis() + Math.min(5000, Math.max(400, ms * 8));
    }

    private void blank(boolean none, int here, String q) {
        cards.show(middle, none ? "empty" : "table");
        if (!none) {
            return;
        }
        boolean filtered = here > 0 && (sort != null || !q.isEmpty());
        empty.setMessage(filtered ? "Không có dòng nào khớp" : "Chưa có gì trong nhật ký",
                filtered ? "Đang lọc " + (sort == null ? "" : "loại " + sort.label + (q.isEmpty() ? "" : " và ")) + (q.isEmpty() ? "" : "chữ \"" + search.getText().trim() + "\"") + "."
                        : "Bắt, gửi, đổi cài đặt, lỗi: việc gì xảy ra cũng có một dòng ở đây.");
        emptyMain.setVisible(filtered);
    }

    private Line line(String id, Known k) {
        Event e = k.event;
        LogSort s = k.sort;
        List<Cell> c = List.of(Cell.in(time(e), t -> t.neutral).by(-e.no()),
                Cell.chip(s.label, t -> tone(t, s), null).by(s.ordinal()),
                e.api() == null ? Cell.of("") : api(e) == null ? Cell.in(String.valueOf(e.api()), t -> t.neutral).by(e.api()) : Cell.of(String.valueOf(e.api())).by(e.api()),
                s == LogSort.ERROR ? Cell.in(k.text, t -> t.danger) : Cell.of(k.text),
                e.ms() <= 0 ? Cell.of("") : Cell.in(span(e.ms()), t -> e.ms() >= 1000 ? t.warning : t.neutral).by(e.ms()));
        return new Line(id, !groups ? "" : e.api() == null ? "-" : e.world() == world ? String.valueOf(e.api()) : "+", c, null, s == LogSort.ERROR ? t -> t.danger : null);
    }

    static String span(long ms) {
        return ms < 10_000 ? HistoryPane.number((int) ms) + " ms" : HistoryPane.number((int) Math.min(Integer.MAX_VALUE, ms / 1000)) + " giây";
    }

    private GroupTable.Group head(String of) {
        if (!groups) {
            return null;
        }
        if ("-".equals(of) || "+".equals(of)) {
            return new GroupTable.Group("", "-".equals(of) ? "Không thuộc API nào" : "Của workspace mở trước đó", "", "", null, null, true);
        }
        ApiGroup g = engine.group(Integer.parseInt(of));
        String name = Text.apiLabel(Integer.parseInt(of));
        return g == null ? new GroupTable.Group("", name, "không còn trong workspace", "", null, null, true)
                : new GroupTable.Group("", name + ": " + g.method() + " " + Text.shortPath(g.shownPath(), 90), roles(g), "", Theme.current().method(g.method()), null, false);
    }

    /** "200: 8 vai trò, 403: 2 vai trò": what the roles got the last time. */
    private static String roles(ApiGroup g) {
        java.util.TreeMap<Integer, Integer> by = new java.util.TreeMap<>();
        for (RoleResult r : g.results()) {
            if (r.status() != null) {
                by.merge(r.status(), 1, Integer::sum);
            }
        }
        StringBuilder sb = new StringBuilder();
        by.forEach((code, n) -> sb.append(sb.length() == 0 ? "" : ", ").append(code).append(": ").append(n).append(" vai trò"));
        return sb.toString();
    }

    // ------------------------------------------------------------------ the picked line
    private Known current() {
        String id = table.current();
        return id == null ? null : shown.get(id);
    }

    /** The newest first, as in the table. */
    private List<Known> marked() {
        return table.pickedIds().stream().map(shown::get).filter(java.util.Objects::nonNull).toList();
    }

    private void picked() {
        List<Known> l = split == null ? List.of() : marked();
        if (split == null) {
            return;
        }
        split.filled(!l.isEmpty());
        if (l.isEmpty()) {
            return;
        }
        Known k = current() == null ? l.get(0) : current();
        Event e = k.event;
        kind.setText(k.sort.label);
        kind.setToken(t -> tone(t, k.sort));
        ApiGroup g = api(e);
        what.setText(l.size() > 1 ? l.size() + " dòng đang bôi" : time(e) + (e.api() == null ? "" : ", " + Text.apiLabel(e.api())
                + (g == null ? "" : " " + g.method() + " " + Text.shortPath(g.shownPath(), 90))) + (e.ms() > 0 ? ", mất " + span(e.ms()) : ""));
        open.setEnabled(g != null);
        String s = l.size() == 1 ? full(k) : String.join("\n", l.stream().map(LogPage::full).toList());
        if (!words.getText().equals(s)) {
            words.setFont(l.size() == 1 && e.detail().isEmpty() ? Theme.current().baseFont : Theme.current().monoSmallFont);
            words.setText(s);
            words.setCaretPosition(0);
        }
    }

    private static String full(Known k) {
        return k.text + (k.event.detail().isEmpty() ? "" : "\n\n" + k.event.detail().strip());
    }

    private void openPicked() {
        Known k = current();
        ApiGroup g = k == null ? null : api(k.event);
        if (g == null) {
            if (k != null && k.event.api() != null) {
                ui.flash(k.event.world() == world ? Text.apiLabel(k.event.api()) + " không còn trong workspace" : "Dòng này của workspace mở trước đó");
            }
            return;
        }
        ui.jumpToGroup(g);
        RoleResult r = k.event.who() == null ? null : g.results().stream().filter(x -> k.event.who().equals(x.roleName())).findFirst().orElse(null);
        if (r != null) {
            ui.api.select(g, r);
        }
    }

    private void copyPicked() {
        List<Known> l = marked();
        if (!l.isEmpty()) {
            Ui.copyToClipboard(String.join("\n", l.stream().map(k -> LogReport.line(k.event) + (l.size() > 1 || k.event.detail().isEmpty() ? "" : "\n" + k.event.detail().strip())).toList()));
            ui.flash("Đã chép " + l.size() + " dòng nhật ký");
        }
    }

    ClusterMenu menu() {
        ClusterMenu m = ClusterMenu.popup();
        List<Known> l = marked();
        if (l.isEmpty()) {
            return m;
        }
        Known k = current() == null ? l.get(0) : current();
        ApiGroup g = l.size() == 1 ? api(k.event) : null;
        m.head(l.size() == 1 ? k.sort.label + ", " + time(k.event) : l.size() + " dòng", g == null ? "" : g.method() + " " + Text.shortPath(g.shownPath(), 54));
        if (g != null) {
            m.cluster(Theme.Cluster.VIEW);
            m.item("Mở API", Icons::api, "Enter", this::openPicked);
            m.item("Chỉ xem dòng của API này", Icons::search, () -> only(g));
            m.cluster(Theme.Cluster.SEND);
            ActionMenus.ids(m.sub("Gửi lại với ID khác", Icons::strategySwap), panel, engine, g, null, this::fill);
            m.also(Theme.Cluster.ROLE);
            ActionMenus.gate(m.sub("Chặn API này", Icons::strategyShield), panel, engine, g, null, this::fill);
        }
        m.cluster(Theme.Cluster.MINOR);
        m.item(l.size() == 1 ? "Chép dòng này" : "Chép " + l.size() + " dòng", Icons::document, "Ctrl+C", this::copyPicked);
        return m;
    }

    /** Every line of one API, whatever its kind. */
    void only(ApiGroup g) {
        sort = null;
        search.setText(Text.apiLabel(g.gid()).toLowerCase(java.util.Locale.ROOT) + " " + g.method().toLowerCase(java.util.Locale.ROOT));
        fill();
    }

    // ------------------------------------------------------------------ the page as a whole
    ClusterMenu pageMenu() {
        ClusterMenu m = ClusterMenu.popup();
        m.cluster(Theme.Cluster.VIEW);
        if (groups && !shown.isEmpty()) {
            m.item("Thu gọn mọi API", Icons::chevronsUp, () -> table.foldAll(true));
            m.item("Mở mọi API", Icons::chevronsDown, () -> table.foldAll(false));
        }
        for (LogSort s : LogSort.values()) {
            if (bar.folded(s.name()) && bar.wanted(sorts.get(s))) {
                m.pick("Chỉ xem " + s.label, HistoryPane.number(many[s.ordinal()]) + " dòng", sort == s, () -> sort(sort == s ? null : s));
            }
        }
        m.item("Bắt đầu lại từ bây giờ", Icons::clock, "giấu dòng cũ", () -> from(ActivityLog.last()));
        m.cluster(Theme.Cluster.PUSH);
        if (shown.isEmpty()) {
            m.off("Lưu các dòng đang hiện...", Icons::download, "chưa có dòng nào");
        } else {
            m.item("Lưu các dòng đang hiện...", Icons::download, HistoryPane.number(shown.size()) + " dòng", this::saveShown);
        }
        m.item("Lưu toàn bộ cho máy đọc...", Icons::codeBraces, "JSONL", this::saveAll);
        m.item("Báo cáo để gửi người sửa...", Icons::alertMark, () -> ui.settings.open(Setting.Part.REPORT));
        return m;
    }

    static String name(String end) {
        return "jcrawl-nhat-ky-" + LocalDateTime.now().format(FILE) + end;
    }

    private void saveShown() {
        File f = ui.save(name(".txt"), "Chữ (.txt)", "txt");
        if (f != null) {
            List<Event> l = new ArrayList<>(shown.values().stream().map(Known::event).toList());
            Collections.reverse(l);                                                                       // a file is read from the top
            ui.put(f, () -> String.join("\n", l.stream().map(e -> LogReport.line(e) + (e.detail().isEmpty() ? "" : "\n" + e.detail().strip().indent(4).stripTrailing())).toList())
                    .concat("\n").getBytes(StandardCharsets.UTF_8), l.size() + " dòng nhật ký");
        }
    }

    private void saveAll() {
        File f = ui.save(name(".jsonl"), "Mỗi dòng một sự kiện JSON (.jsonl)", "jsonl");
        if (f != null) {
            ui.put(f, () -> ActivityLog.jsonl(ActivityLog.ALL).getBytes(StandardCharsets.UTF_8), "nhật ký dạng máy đọc");
        }
    }
}
