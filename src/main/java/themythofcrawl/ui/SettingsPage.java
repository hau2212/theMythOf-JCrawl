package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.HierarchyEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListSelectionModel;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.Scrollable;
import javax.swing.Timer;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActivityLog;
import themythofcrawl.core.Config;
import themythofcrawl.core.ConfigWords;
import themythofcrawl.core.PatternTry;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Clock;
import themythofcrawl.ui.Setting.Part;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.ThemedList;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 (S12, S13): Cài đặt. The kinds of settings at the left, one setting a line at the right. A change is kept at once and can be taken back;
 * what cannot be used is said and not kept. Below the settings the three pages of Hỗ trợ. EDT.
 */
final class SettingsPage {
    /** Prefs key of "Hiện thêm ... tùy chọn ít dùng" (this machine). */
    static final String KEY_SHOW_ADVANCED = "tmoc.ui.settings.advanced";
    private static final String CAPTION = "Hỗ trợ", LINES = "lines", NOTHING = "nothing";
    private static final int UNDO_MOST = 100, NARROW = 700;
    /** The numbers that belong to a speed: another number is a speed of one's own. */
    private static final Set<String> PACE = Set.of("send_delay_ms", "send_jitter_pct", "host_concurrency");

    /** One change that can be taken back. {@code before}, {@code after}: by the key of the setting; {@code more}: what else comes back with it. */
    private record Step(String what, Map<String, Object> before, Map<String, Object> after, Runnable more) {
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final SearchField search = new SearchField("Tìm cài đặt", 12);
    final Parts list = new Parts();
    final JLabel title = Ui.bold(" ");
    final BarButton usual = new BarButton("Khôi phục mặc định").glyph(Icons::undo);
    final Lines lines = new Lines();
    final LinkButton more = new LinkButton("", this::flipRare);
    final JLabel saved = Ui.muted("");
    final LinkButton undo = new LinkButton("Hoàn tác", this::undo);
    final CheckPage check;
    final LogPage log;
    final ReportPage report;
    private final MainPanel ui;
    private final Engine engine;
    private final List<Setting> all;
    private final Map<String, Setting> byKey = new LinkedHashMap<>();
    private final Map<Setting, String> words = new LinkedHashMap<>();
    private final Map<Setting, SettingRow> made = new LinkedHashMap<>();
    private final WrappedText about = WrappedText.muted("", 500);
    private final CardLayout cards = new CardLayout();
    private final JPanel shown = new JPanel(cards);
    private final JScrollPane scroll = MainPanel.scroll(lines);
    private final EmptyState nothing = new EmptyState(t -> Icons.search(t.muted), "Không có cài đặt nào như vậy", "Thử từ khác, hoặc bỏ tìm để xem theo mục.",
            Ui.secondaryBtn("Bỏ tìm", null, () -> search.setText("")));
    private final OneRow head = new OneRow(Theme.BAR_PAGE), foot = new OneRow(Theme.BAR_STATUS);
    private final JComponent top;
    private final JPanel side = new JPanel(new BorderLayout()) {
        private static final long serialVersionUID = 1L;

        @Override
        public void updateUI() {
            super.updateUI();
            Theme t = Theme.current();
            setBackground(t.surfaceAlt);
            setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, t.border));
        }
    };
    private final JPanel searchPlace = new JPanel(new BorderLayout());
    private final Deque<Step> steps = new ArrayDeque<>();
    private final Timer ask = new Timer(250, Ui.safe(e -> askPattern()));
    private final Timer gate = new Timer(200, Ui.safe(e -> load()));
    private final Timer dark = new Timer(2500, Ui.safe(e -> light(null)));
    /** What {@link Config} held when it was read last, by key. */
    private Map<String, Object> now;
    private Part part = Part.CATCH;
    /** Lines the search or a command led to, that stay although they are seldom used. */
    private final Set<Setting> led = new HashSet<>();
    private boolean rare, keeping;
    private String patternSays = "", patternAsked;

    SettingsPage(MainPanel ui) {
        this.ui = ui;
        this.engine = ui.engine;
        now = engine.config().toMap();
        all = SettingLines.all(ui, this);
        for (Setting s : all) {
            byKey.put(s.key, s);
            words.put(s, s.text());
        }
        rare = ui.uiPrefs != null && "true".equalsIgnoreCase(ui.uiPrefs.get(KEY_SHOW_ADVANCED));
        check = new CheckPage(ui);
        log = new LogPage(ui);
        report = new ReportPage(ui);

        searchPlace.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_2, Theme.SPACE_2, Theme.SPACE_2));
        searchPlace.setOpaque(false);
        searchPlace.add(Ui.high(search));
        side.add(searchPlace, BorderLayout.NORTH);
        side.add(list, BorderLayout.CENTER);
        panel.add(side, BorderLayout.WEST);

        title.setMinimumSize(new Dimension(60, 1));
        head.middle(title).right(check.tools()).right(usual);
        usual.opens(() -> usualMenu().menu());
        head.squeeze("words", usual, check.copy, check.again);
        undo.setVisible(true);
        foot.left(saved, undo);
        foot.want(undo, false);
        for (JComponent c : List.of(undo, more, usual, check.copy, check.again)) {
            c.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        shown.add(scroll, LINES);
        shown.add(nothing, NOTHING);
        shown.add(check.panel, Part.CHECK.name());
        shown.add(log.panel, Part.LOG.name());
        shown.add(report.panel, Part.REPORT.name());
        JPanel right = new JPanel(new BorderLayout());
        top = ListPage.framed(head, t -> t.surface);
        right.add(top, BorderLayout.NORTH);
        right.add(shown, BorderLayout.CENTER);
        right.add(foot, BorderLayout.SOUTH);
        panel.add(right, BorderLayout.CENTER);

        search.onChange(q -> build());
        Ui.key(search, "ESCAPE", () -> search.setText(""));
        Ui.key(search, "DOWN", list::requestFocusInWindow);
        Ui.key(search, "ENTER", () -> {
            lines.rows.stream().filter(r -> r.control != null).findFirst().ifPresent(SettingsPage::focus);
        });
        list.addListSelectionListener(e -> {
            if (list.getSelectedValue() instanceof Part p && !list.filling && (p != part || !search.getText().isBlank())) {
                Ui.runSafe(list, () -> open(p));
            }
        });
        panel.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("ctrl Z"), "undo setting");
        panel.getActionMap().put("undo setting", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                undo();
            }
        });
        panel.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                slim(panel.getWidth() < Theme.current().scaled(NARROW));
            }
        });
        panel.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) {
                Ui.runSafe(null, panel.isShowing() ? this::load : this::keepTyped);
            }
        });
        gate.setRepeats(false);
        ask.setRepeats(false);
        dark.setRepeats(false);
        say(null);
        list.setSelectedValue(part, false);
        build();
    }

    // ------------------------------------------------------------------ what is shown
    Part part() {
        return part;
    }

    /** The lines on screen now. */
    List<SettingRow> rows() {
        return lines.rows;
    }

    List<Setting> settings() {
        return all;
    }

    Setting setting(String key) {
        return byKey.get(key);
    }

    SettingRow row(String key) {
        return lines.rows.stream().filter(r -> r.of.key.equals(key)).findFirst().orElse(null);
    }

    void open(Part p) {
        keepTyped();
        part = p;
        led.clear();
        if (!search.getText().isEmpty()) {
            search.setText("");                                     // builds as well
        } else {
            build();
        }
        scroll.getVerticalScrollBar().setValue(0);
    }

    /** Opens this part from anywhere. */
    void go(Part p) {
        ui.selectTab(panel);
        open(p);
    }

    /** Opens the page on this setting: from the quick search and from a hint elsewhere. */
    void show(String key) {
        Setting s = byKey.get(key);
        if (s == null) {
            return;
        }
        ui.selectTab(panel);
        if (s.sought) {
            s.run.run();
            return;
        }
        open(s.part);
        led.add(s);
        build();
        SettingRow r = row(key);
        light(r);
        lines.validate();
        javax.swing.SwingUtilities.invokeLater(() -> {
            r.scrollRectToVisible(new Rectangle(0, 0, r.getWidth(), r.getHeight()));
            focus(r);
        });
    }

    /** The words of this line are other ones now. */
    void look(String key) {
        SettingRow r = row(key);
        if (r != null) {
            r.look();
        }
        arrange();
    }

    /** Something on the page is higher or lower than before. */
    void arrange() {
        lines.revalidate();
        lines.repaint();
    }

    private static void focus(SettingRow r) {
        JComponent c = r.control instanceof Setting.Own o ? o.first() : r.control;
        if (c != null) {
            c.requestFocusInWindow();
        }
    }

    private void light(SettingRow on) {
        made.values().forEach(r -> r.light(r == on));
        if (on != null) {
            dark.restart();
        }
    }

    private boolean stays(Setting s) {
        return !s.rare || rare || led.contains(s) || s.stays.getAsBoolean();
    }

    private void flipRare() {
        rare(!rare);
    }

    /** Shows the settings that are seldom used too; remembered on this computer. */
    void rare(boolean on) {
        rare = on;
        if (ui.uiPrefs != null) {
            ui.uiPrefs.set(KEY_SHOW_ADVANCED, Boolean.toString(rare));
        }
        led.clear();
        build();
    }

    /** Hits by part, in the order of the parts. */
    private Map<Part, List<Setting>> found(String q) {
        String[] w = Commands.fold(q).trim().split("\\s+");
        Map<Part, List<Setting>> out = new EnumMap<>(Part.class);
        for (Setting s : all) {
            String in = words.get(s);
            if (s.kind != Setting.Kind.HEAD && java.util.Arrays.stream(w).allMatch(in::contains)) {
                out.computeIfAbsent(s.part, k -> new ArrayList<>()).add(s);
            }
        }
        return out;
    }

    /** Puts the lines together that belong here now. */
    private void build() {
        String q = search.getText().trim();
        boolean seeking = !q.isEmpty();
        if (!seeking && part.support()) {
            list.show(null, part);
            title.setText(part.title);
            head.want(usual, false);
            tools(part == Part.CHECK);
            top.setVisible(part != Part.LOG);                       // it has a bar of its own
            foot.setVisible(false);
            cards.show(shown, part.name());
            switch (part) {
                case CHECK -> check.shown();
                case LOG -> log.shown();
                default -> report.shown();
            }
            return;
        }
        head.want(usual, !seeking && all.stream().anyMatch(s -> s.part == part && s.holds()));
        tools(false);
        top.setVisible(true);
        foot.setVisible(true);
        now = engine.config().toMap();
        List<Component> parts = new ArrayList<>();
        if (seeking) {
            Map<Part, List<Setting>> hits = found(q);
            list.show(hits, null);
            int n = hits.values().stream().mapToInt(List::size).sum();
            title.setText(n == 0 ? "Không tìm thấy" : n + " cài đặt khớp");
            hits.forEach((p, l) -> {
                parts.add(new SettingRow(Setting.head(p, p.title), this::keep));
                l.forEach(s -> parts.add(row(s)));
            });
        } else {
            list.show(null, part);
            title.setText(part.title);
            about.setText(part.about);
            parts.add(about);
            int hidden = 0;
            for (Setting s : all) {
                if (s.part == part && !s.sought) {
                    if (stays(s)) {
                        parts.add(row(s));
                    } else {
                        hidden++;
                    }
                }
            }
            int seldom = (int) all.stream().filter(s -> s.part == part && s.rare).count();
            if (hidden > 0 || rare && seldom > 0) {
                more.setText(rare ? "Ẩn bớt tùy chọn ít dùng" : "Hiện thêm " + hidden + " tùy chọn ít dùng");
                parts.add(more);
            }
        }
        lines.put(parts);
        cards.show(shown, parts.isEmpty() ? NOTHING : LINES);
        lines.rows.forEach(r -> r.refill(true));
        askPatternSoon();
    }

    private void tools(boolean on) {
        for (Component c : check.tools()) {
            head.want(c, on);
        }
    }

    private SettingRow row(Setting s) {
        return made.computeIfAbsent(s, x -> {
            SettingRow r = new SettingRow(x, this::keep);
            if ("api_regex".equals(x.key)) {
                Ui.onType((javax.swing.JTextField) r.control, this::askPatternSoon);
            }
            return r;
        });
    }

    /** Shows what is stored now; what somebody is typing just now stays. */
    void load() {
        if (keeping) {
            return;
        }
        now = engine.config().toMap();
        if (part.support() && search.getText().isBlank()) {
            return;
        }
        lines.rows.forEach(r -> r.refill(true));
        lines.revalidate();
        askPatternSoon();
    }

    /** V_16.22: a rule, what it took or the queue changed elsewhere. With many requests a second it is shown five times a second. */
    void gateChanged() {
        if (panel.isShowing() && !gate.isRunning() && row(GateLines.ON) != null) {
            gate.start();
        }
    }

    /** Keeps what was typed and not confirmed: the page is left. */
    private void keepTyped() {
        for (SettingRow r : List.copyOf(made.values())) {
            r.keepTyped();
        }
    }

    // ------------------------------------------------------------------ keeping
    /** What is stored under this key of {@link Config}. */
    Object value(String key) {
        return now.get(key);
    }

    /** Null when it is kept, else why not. */
    String keep(Setting s, Object value) {
        if (Setting.same(s.get.get(), value)) {
            s.get.get();
            row(s).fill();
            return null;
        }
        if (s.how != null) {
            Runnable back = s.how.apply(value);
            ui.syncHeader();
            if (back != null) {
                did(s.name, back);
            }
            return null;
        }
        if ("api_regex_enabled".equals(s.key) && Boolean.TRUE.equals(value)) {
            String wrong = ConfigWords.wrongPattern(String.valueOf(value("api_regex")));
            if (wrong != null) {
                ui.flash("Chưa bật được: mẫu của đường dẫn đang sai, " + wrong);
                return wrong;
            }
        }
        Map<String, Object> put = new LinkedHashMap<>();
        put.put(s.key, value);
        if (PACE.contains(s.key)) {
            put.put("send_profile", Config.SendProfile.CUSTOM.name());
        }
        change(s.name, put, null);
        return null;
    }

    /** Keeps these values as one step that can be taken back. */
    private void change(String what, Map<String, Object> put, Runnable more) {
        Map<String, Object> before = values();
        apply(put);
        Map<String, Object> after = values(), was = new LinkedHashMap<>(), is = new LinkedHashMap<>();
        before.forEach((k, v) -> {
            if (!Setting.same(v, after.get(k))) {
                was.put(k, v);
                is.put(k, after.get(k));
            }
        });
        if (!was.isEmpty() || more != null) {
            steps.push(new Step(what, was, is, more));
            while (steps.size() > UNDO_MOST) {
                steps.removeLast();
            }
        }
        say("Đã lưu " + Clock.hms() + ": " + what);
    }

    /** Everything that is set here, by key. */
    private Map<String, Object> values() {
        Map<String, Object> m = new LinkedHashMap<>(engine.config().toMap());
        for (Setting s : all) {
            if (s.holds() && s.set != null) {
                m.put(s.key, s.get.get());
            }
        }
        return m;
    }

    private void apply(Map<String, Object> put) {
        keeping = true;
        try {
            Map<String, Object> c = new LinkedHashMap<>(engine.config().toMap());
            boolean other = false;
            for (Map.Entry<String, Object> e : put.entrySet()) {
                Setting s = byKey.get(e.getKey());
                if (c.containsKey(e.getKey())) {
                    other |= !Setting.same(c.put(e.getKey(), e.getValue()), e.getValue());
                } else if (s != null && s.set != null && !Setting.same(s.get.get(), e.getValue())) {
                    s.set.accept(e.getValue());
                    ActivityLog.add(ActivityLog.Kind.CONFIG, "Đổi cài đặt: " + s.name + " thành " + s.shown(e.getValue()), "");
                }
            }
            if (other) {
                engine.applyConfig(Config.fromMap(c));
            }
        } finally {
            keeping = false;
        }
        now = engine.config().toMap();
        lines.rows.forEach(r -> r.refill(true));
        lines.revalidate();
        askPatternSoon();
        ui.syncHeader();
        if (ui.project.ready()) {
            ui.project.syncSoon();                                  // which row of the file an API is may be another one now
        }
        ui.root().repaint();                                        // the colours of the tree are read while painting
    }

    /** Takes the last change back; a value that was changed again elsewhere since then stays. */
    void undo() {
        for (SettingRow r : lines.rows) {
            if (r.edited() && r.control.isFocusOwner()) {
                r.fill();
                return;
            }
        }
        if (steps.isEmpty()) {
            return;
        }
        Step s = steps.pop();
        Map<String, Object> put = new LinkedHashMap<>(), here = values();
        s.before.forEach((k, v) -> {
            if (Setting.same(here.get(k), s.after.get(k))) {
                put.put(k, v);
            }
        });
        apply(put);
        if (s.more != null) {
            s.more.run();
            load();
        }
        say(put.size() < s.before.size() ? "Đã hoàn tác: " + s.what + ". Chỗ đã đổi lại ở nơi khác thì giữ nguyên" : "Đã hoàn tác: " + s.what);
    }

    int undoable() {
        return steps.size();
    }

    private void say(String what) {
        saved.setText(what == null ? "Thay đổi được lưu ngay, không cần bấm Áp dụng." : what);
        foot.want(undo, !steps.isEmpty());
        if (!steps.isEmpty()) {
            undo.setToolTipText("Hoàn tác: " + steps.peek().what + " (Ctrl+Z)");
        }
    }

    // ------------------------------------------------------------------ back to the usual values
    private ClusterMenu usualMenu() {
        ClusterMenu m = ClusterMenu.popup();
        int here = other(part).size(), sum = other(null).size();
        String none = "đang là mặc định";
        if (here > 0) {
            m.item("Mục " + part.title, part.icon, here + " tùy chọn", () -> usual(part));
        } else {
            m.off("Mục " + part.title, part.icon, none);
        }
        if (sum > 0) {
            m.item("Mọi mục", Icons::gear, sum + " tùy chọn", () -> usual(null));
        } else {
            m.off("Mọi mục", Icons::gear, none);
        }
        m.note("Vai trò, luật chặn, server và nhãn giữ nguyên");
        return m;
    }

    /** The settings that are not as on a new machine. */
    private Collection<Setting> other(Part only) {
        return all.stream().filter(s -> (only == null || s.part == only) && s.changed()).toList();
    }

    void usual(Part only) {
        Map<String, Object> put = new LinkedHashMap<>();
        other(only).forEach(s -> put.put(s.key, s.usual));
        if (!put.isEmpty()) {
            change("mặc định cho " + (only == null ? "mọi mục" : "mục " + only.title) + ", " + put.size() + " tùy chọn", put, null);
            build();
        }
    }

    void countAgain() {
        Map<ApiGroup, Integer> had = new LinkedHashMap<>();
        for (ApiGroup g : engine.groups()) {
            if (g.copyStt() != null) {
                had.put(g, g.copyStt());
            }
        }
        int next = engine.config().copyCounter;
        if (next == 1 && had.isEmpty()) {
            say("Bộ đếm đang ở số 1");
            return;
        }
        engine.resetCopyCounter();
        now = engine.config().toMap();
        did("đếm lại từ 1", () -> {
            had.forEach((g, n) -> {
                g.setCopyStt(n);
                engine.touch(g);
            });
            ui.update(c -> c.copyCounter = Math.max(next, c.copyCounter));
        });
    }

    /** Something was changed that is more than a value: {@code back} takes it back. What is returned does so before its turn, once. */
    Runnable did(String what, Runnable back) {
        Step s = new Step(what, Map.of(), Map.of(), back);
        steps.push(s);
        while (steps.size() > UNDO_MOST) {
            steps.removeLast();
        }
        load();
        say("Đã lưu " + Clock.hms() + ": " + what);
        return () -> {
            if (steps.remove(s)) {
                back.run();
                load();
                say("Đã hoàn tác: " + what);
            }
        };
    }

    // ------------------------------------------------------------------ what a line tells or does
    String patternSays() {
        return patternSays;
    }

    private void askPatternSoon() {
        if (row("api_regex") != null) {
            ask.restart();
        }
    }

    /** How many of the captured APIs the pattern lets through: tried off the EDT, for a limited time. */
    private void askPattern() {
        SettingRow r = row("api_regex");
        if (r == null) {
            return;
        }
        String typed = ((javax.swing.JTextField) r.control).getText().trim();
        List<String> paths = engine.groups().stream().map(ApiGroup::path).toList();
        String key = typed + "\n" + paths.size();
        if (Objects.equals(key, patternAsked)) {
            return;
        }
        patternAsked = key;
        Thread t = new Thread(() -> {
            PatternTry.Result got = PatternTry.on(typed, paths, 500);
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (key.equals(patternAsked)) {
                    patternSays = got == null || typed.isEmpty() || got.of() == 0 ? "" : got.slow() ? "Mẫu này chạy rất chậm, có thể làm Burp bị đứng. Nên viết đơn giản hơn"
                            : "Khớp " + HistoryPane.number(got.hits()) + " trong " + HistoryPane.number(got.of()) + " API đang có";
                    r.look();
                    lines.revalidate();
                }
            });
        }, "JCrawl-pattern");
        t.setDaemon(true);
        t.start();
    }

    /** No request of its own: tells how to find one that was just sent. */
    void checkLogger() {
        ApiGroup g = ui.api != null ? ui.api.currentGroup() : null;
        String path = g == null ? "" : g.path().replaceAll("[?#].*$", "");
        String filter = path.isEmpty() ? "" : "Request.Path CONTAINS \"" + path + "\"";
        if (!filter.isEmpty()) {
            Ui.copyToClipboard(filter);
        }
        ui.info("Xem Logger++ có ghi request JCrawl gửi hay không:\n\n"
                + "1. Chọn một API GET rồi bấm Gửi. Đó là request thật của bạn, JCrawl không gửi gì thêm.\n"
                + "2. Mở Logger++, dán vào ô lọc: " + (filter.isEmpty() ? "Request.Path CONTAINS \"đường dẫn của API đó\"" : filter + " (đã chép)")
                + "\n3. Có dòng mới, cột Tool là Extensions: Logger++ thấy được.\n\n"
                + "Không có: vào Logger++, Options, bật ghi tool Extensions."
                + (engine.config().quietSend ? "\nBạn đang bật Gửi riêng nên Logger++ chắc chắn không thấy. Tắt nó rồi thử lại." : ""));
    }

    void openFolder() {
        String at = engine.workspaceLocation();
        ui.background("open-folder", () -> {
            try {
                java.awt.Desktop.getDesktop().open(new java.io.File(at));
                return true;
            } catch (java.io.IOException | RuntimeException e) {
                return false;
            }
        }, ok -> {
            if (!ok) {
                Ui.copyToClipboard(at);
                ui.flash("Không mở được thư mục, đã chép đường dẫn: " + at);
            }
        });
    }

    /** The search field Ctrl+F goes to. */
    SearchField searchField() {
        return part == Part.LOG && search.getText().isBlank() ? log.search : search;
    }

    /** Every line that can be reached with the quick search. {@code opens}: those with a button of their own, which stands on another page too and goes first there. */
    void commands(List<Commands.Command> out, Set<String> seen, boolean opens) {
        for (Setting s : all) {
            if (s.kind == Setting.Kind.HEAD || (s.kind == Setting.Kind.DO) != opens || !seen.add(Commands.plain(s.name))) {
                continue;
            }
            out.add(new Commands.Command(s.name, "Cài đặt > " + s.part.title, s.old + " " + s.hint + " " + s.button + " " + Commands.fold(s.old + " " + s.hint + " " + s.button), null,
                    () -> show(s.key)));
        }
    }

    // ------------------------------------------------------------------ the list at the left
    private void slim(boolean on) {
        if (list.slim != on) {
            list.slim = on;
            searchPlace.setVisible(!on || !search.getText().isEmpty());
            list.remeasure();                    // forgets the old width
            side.revalidate();
            side.repaint();
        }
    }

    /** The parts, then the pages of Hỗ trợ below their caption. The caption cannot be picked. */
    final class Parts extends ThemedList<Object> {
        private static final long serialVersionUID = 1L;
        private transient Map<Part, List<Setting>> hits;
        private boolean slim, filling;

        Parts() {
            super(names());
            setSelectionModel(new DefaultListSelectionModel() {
                private static final long serialVersionUID = 1L;

                @Override
                public void setSelectionInterval(int a, int b) {
                    int i = b;
                    if (i >= 0 && i < getModel().getSize() && !(getModel().getElementAt(i) instanceof Part)) {
                        i += getMinSelectionIndex() > i ? -1 : 1;
                    }
                    super.setSelectionInterval(i, i);
                }
            });
            setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            getAccessibleContext().setAccessibleName("Mục của Cài đặt");
            setCellRenderer(new Cell());
            fonts();
        }

        private void fonts() {
            Theme t = Theme.current();
            setBackground(t.surfaceAlt);
            rowHeight(t.scaled(34));
        }

        @Override
        public void updateUI() {
            super.updateUI();
            fonts();
        }

        @Override
        public Dimension getPreferredSize() {
            Theme t = Theme.current();
            return new Dimension(t.scaled(slim ? 48 : 190), super.getPreferredSize().height);
        }

        /** {@code hits}: only how many there are of each; {@code p}: the one that is open. */
        void show(Map<Part, List<Setting>> hits, Part p) {
            this.hits = hits;
            filling = true;
            try {
                if (p == null) {
                    clearSelection();
                } else if (getSelectedValue() != p) {
                    setSelectedValue(p, true);
                }
            } finally {
                filling = false;
            }
            repaint();
        }

        int hits(Part p) {
            return hits == null ? -1 : hits.getOrDefault(p, List.of()).size();
        }

        @Override
        public String getToolTipText(java.awt.event.MouseEvent e) {
            int i = locationToIndex(e.getPoint());
            return slim && i >= 0 && getModel().getElementAt(i) instanceof Part p ? p.title : null;
        }

        private static Object[] names() {
            List<Object> l = new ArrayList<>(List.of(Part.values()));
            l.add(Part.CHECK.ordinal(), CAPTION);
            return l.toArray();
        }

        private final class Cell extends DefaultListCellRenderer {
            private static final long serialVersionUID = 1L;
            private boolean picked, caption;
            private String count = "";

            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean focus) {
                Theme t = Theme.current();
                super.getListCellRendererComponent(l, v, i, false, false);
                picked = sel;
                caption = !(v instanceof Part);
                int n = v instanceof Part p ? hits(p) : -1;
                count = n > 0 ? String.valueOf(n) : "";
                Color fg = caption || n == 0 ? t.muted : t.fg;
                setOpaque(false);
                setText(slim ? "" : v instanceof Part p ? p.title : String.valueOf(v));
                setIcon(v instanceof Part p ? p.icon.apply(sel ? t.accent.text() : t.muted, 16) : null);
                setIconTextGap(t.scaled(Theme.SPACE_2));
                setFont(caption ? t.smallBoldFont : sel ? t.boldFont : t.baseFont);
                setForeground(fg);
                setBorder(BorderFactory.createEmptyBorder(caption ? t.scaled(Theme.SPACE_2) : 0, t.scaled(caption ? Theme.SPACE_3 : 16), 0, t.scaled(Theme.SPACE_2)));
                return this;
            }

            @Override
            protected void paintComponent(Graphics g) {
                Theme t = Theme.current();
                if (picked) {
                    g.setColor(t.rowPick);
                    g.fillRect(0, 0, getWidth(), getHeight());
                    g.setColor(t.rowPickEdge);
                    g.fillRect(0, 0, t.scaled(4), getHeight());
                }
                super.paintComponent(g);
                if (!count.isEmpty() && !slim) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setFont(t.smallBoldFont);
                    g2.setColor(t.accent.text());
                    java.awt.FontMetrics fm = g2.getFontMetrics();
                    g2.drawString(count, getWidth() - fm.stringWidth(count) - t.scaled(Theme.SPACE_3), (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
                    g2.dispose();
                }
            }
        }
    }

    // ------------------------------------------------------------------ the lines at the right
    /** Something as high as it needs to be for a width. */
    interface Fits {
        int high(int width, boolean place);
    }

    /** The lines below each other. How high each is depends on the width, so the width comes first. */
    static final class Lines extends JPanel implements Scrollable {
        private static final long serialVersionUID = 1L;
        final transient List<SettingRow> rows = new ArrayList<>();

        Lines() {
            super(null);
        }

        @Override
        public void updateUI() {
            super.updateUI();
            setBackground(Theme.current().surface);
        }

        void put(List<Component> parts) {
            if (!List.of(getComponents()).equals(parts)) {
                removeAll();
                rows.clear();
                for (Component c : parts) {
                    add(c);
                    if (c instanceof SettingRow r) {
                        rows.add(r);
                    }
                }
            }
            revalidate();
            repaint();
        }

        private int arrange(int width, boolean place) {
            Theme t = Theme.current();
            int y = 0, pad = t.scaled(Theme.SPACE_4), name = SettingRow.nameWidth(rows);
            for (Component c : getComponents()) {
                int h;
                if (c instanceof SettingRow r) {
                    h = r.arrange(width, name, false);
                    if (place) {
                        r.setBounds(0, y, width, h);
                        r.arrange(width, name, true);
                    }
                } else if (c instanceof Fits f) {
                    h = f.high(width, false);
                    if (place) {
                        c.setBounds(0, y, width, h);
                        f.high(width, true);
                    }
                } else if (c instanceof WrappedText w) {
                    int wide = Math.max(60, Math.min(width - 2 * pad, t.scaled(760)));
                    h = w.heightAt(wide) + 2 * t.scaled(Theme.SPACE_3);
                    if (place) {
                        w.setBounds(pad, y + t.scaled(Theme.SPACE_3), wide, h - 2 * t.scaled(Theme.SPACE_3));
                    }
                } else {
                    Dimension d = c.getPreferredSize();
                    h = d.height + 2 * t.scaled(Theme.SPACE_2);
                    if (place) {
                        c.setBounds(pad - 3, y + t.scaled(Theme.SPACE_2), Math.min(d.width, width - 2 * pad), d.height);
                    }
                }
                y += h;
            }
            return y + t.scaled(Theme.SPACE_4);
        }

        @Override
        public void doLayout() {
            arrange(getWidth(), true);
        }

        @Override
        public Dimension getPreferredSize() {
            Container p = getParent();
            int w = p != null && p.getWidth() > 0 ? p.getWidth() : 700;
            return new Dimension(w, arrange(w, false));
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return new Dimension(600, 400);
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
            return Theme.current().scaled(22);
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return Math.max(40, r.height - Theme.current().scaled(44));
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
    }
}
