package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.Timer;

import themythofcrawl.app.Adopt;
import themythofcrawl.app.BurpHistory;
import themythofcrawl.app.Compare;
import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Compare.Group;
import themythofcrawl.app.Compare.Remote;
import themythofcrawl.app.Compare.View;
import themythofcrawl.app.Marking;
import themythofcrawl.app.SameApi;
import themythofcrawl.core.Decisions;
import themythofcrawl.core.Decisions.Form;
import themythofcrawl.core.Decisions.Look;
import themythofcrawl.core.Decisions.Mark;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;
import themythofcrawl.server.ServerItem;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.16 Dự án > Đối chiếu: which APIs only Burp's history, only the extension or only the tracking server has, and what to do with
 * each. Nothing here is ever sent to the site under test. Everything but a push can be taken back.
 */
final class ComparePage {
    /** One step that can be taken back; {@code back} is slow and not on the EDT. */
    private record Step(String what, Runnable back) {
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final BarButton undo = new BarButton("Hoàn tác").glyph((c, s) -> Icons.undo(c, s));
    final BarButton readNew = new BarButton("Đọc phần mới").glyph(Icons::refresh);
    final OneRow source = new OneRow(Theme.BAR_PAGE);
    final BarButton hosts = new BarButton("Chọn host").glyph(Icons::globe);
    final BarButton fresh = new BarButton("").look(BarButton.Look.TINT, t -> t.warning);
    final BarButton server = new BarButton("Nối server...").look(BarButton.Look.TINT, t -> t.warning);
    final BarButton listed = new BarButton("Chỉ API có trong Excel").glyph(Icons::filter);
    final SearchField search = new SearchField("Tìm đường dẫn, nhánh, tên", 22);
    final CompareCards cards = new CompareCards(this::group);
    final CompareTable table = new CompareTable(this::bottom, this::picked);
    final CompareSide side;
    final BarButton export = new BarButton("Xuất Excel...").glyph(Icons::excel);
    final OneRow bottom = new OneRow(Theme.BAR_PAGE);
    final BarButton main = new BarButton("").look(BarButton.Look.SOLID, t -> t.accent);
    final BarButton branch = new BarButton("Đưa vào nhánh...").glyph(Icons::branch);
    final BarButton later = new BarButton("Để sau");
    final BarButton ignore = new BarButton("Bỏ qua...");
    final BarButton stop = new BarButton("Dừng");
    private final BarButton none = new BarButton("Bỏ chọn");
    private final JLabel historyWords = new JLabel("Burp history"), historySays = Ui.muted("");
    private final JLabel hereWords = new JLabel("Extension"), hereSays = Ui.muted("");
    private final JLabel serverWords = new JLabel("Server"), serverSays = Ui.muted("");
    final JLabel left = new JLabel(" ");
    private final JLabel right = Ui.muted("Trang này không gửi gì tới site đang test");
    private final JProgressBar bar = new JProgressBar();
    private final CardLayout cardsOf = new CardLayout();
    private final JPanel middle = new JPanel(cardsOf);
    final EmptyState empty = new EmptyState(t -> Icons.check(t.success.text(), 28), " ", " ");
    final JButton retry = Ui.secondaryBtn("Đọc lại", null, () -> service().readNew(v -> { }));
    private final JPanel foot = framed(bottom, true);
    private final JPanel emptyBox = new JPanel(new java.awt.GridBagLayout());

    private final MainPanel ui;
    private final CompareService service;
    private final Deque<Step> steps = new ArrayDeque<>();
    /** What the user chose for an API that is not in the extension yet, by its key. */
    final Map<String, String> branches = new HashMap<>();
    final Map<String, Integer> copies = new HashMap<>();
    /** Pushed, and the round has not been seen with them yet. */
    private final Set<String> awaited = new HashSet<>();
    private boolean first = true;
    /** What runs now, "" = nothing; the ticks and buttons wait for it. */
    private String running = "";
    private volatile int done;
    private int of;
    private volatile boolean stopped;
    /** Another one with every workspace: what still runs for the old one ends without a word. */
    private int turn;
    private AutoPushService.Job job;
    private final Timer watch = new Timer(150, e -> progress());

    ComparePage(MainPanel ui) {
        this.ui = ui;
        service = ui.compare;
        side = new CompareSide(new Does());
        undo.setToolTipText("Lấy lại việc vừa làm trên trang này (Ctrl+Z). Đã đẩy lên server thì không lấy lại được");
        undo.addActionListener(Ui.safe(e -> undo()));
        readNew.setToolTipText("Đọc request mới trong Burp history và đọc lại round trên server");
        readNew.addActionListener(Ui.safe(e -> readNew()));
        bars();
        middle();
        panel.add(north(), BorderLayout.NORTH);
        panel.add(foot, BorderLayout.SOUTH);
        search.onChange(q -> {
            table.search(q);
            blank();
        });
        Ui.key(search, "DOWN", () -> table.table.requestFocusInWindow());
        Ui.key(search, "ESCAPE", () -> search.setText(""));
        var in = panel.getInputMap(javax.swing.JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        in.put(javax.swing.KeyStroke.getKeyStroke("ctrl Z"), "compare.undo");
        panel.getActionMap().put("compare.undo", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                Ui.runSafe(panel, ComparePage.this::undo);
            }
        });
        panel.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && panel.isShowing()) {
                service.shown();
            }
        });
        service.shownBy(panel::isShowing);
        service.onChange(this::refresh);
        refresh();
    }

    private CompareService service() {
        return service;
    }

    // ------------------------------------------------------------------ parts
    private JPanel north() {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.add(framed(source, false), BorderLayout.NORTH);
        p.add(cards, BorderLayout.CENTER);
        return p;
    }

    /** A bar on the grey ground with a line to the page. */
    private JPanel framed(OneRow row, boolean above) {
        JPanel p = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            public void updateUI() {
                super.updateUI();
                Theme t = Theme.current();
                setBackground(t.surfaceAlt);
                setBorder(BorderFactory.createMatteBorder(above ? 1 : 0, 0, above ? 0 : 1, 0, t.border));
            }

            /** Blue while something is ticked: the buttons are about that. */
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                super.paintComponent(g);
                if (above && none.isVisible()) {
                    g.setColor(Theme.current().accent.fill());
                    g.fillRect(0, 0, getWidth(), getHeight());
                }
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
        for (JLabel l : new JLabel[] {historyWords, hereWords, serverWords}) {
            l.setFont(Theme.current().boldFont);
        }
        hosts.addActionListener(Ui.safe(e -> chooseHosts()));
        fresh.addActionListener(Ui.safe(e -> chooseHosts()));
        server.addActionListener(Ui.safe(e -> TrackingDialog.open(ui, ui.tracking)));
        listed.setToolTipText("Chỉ hiện API có trong danh sách của file Excel đang dùng");
        listed.addActionListener(Ui.safe(e -> onlyListed()));
        export.setToolTipText("Mọi nhóm của bảng này ra file Excel. Chọn cột, bỏ dòng trước khi ra file");
        export.addActionListener(Ui.safe(e -> ui.exportPage.export(themythofcrawl.export.ExportSpec.COMPARE)));
        export.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        search.setToolTipText("Tìm trong nhóm đang xem (Ctrl+F)");
        search.setPreferredSize(new Dimension(Theme.current().scaled(280), Theme.current().scaled(Theme.CONTROL)));
        for (JLabel l : new JLabel[] {hereWords, serverWords}) {
            l.setBorder(BorderFactory.createEmptyBorder(0, Theme.SPACE_4, 0, 0));    // three places, not one sentence
        }
        source.left(historyWords, hosts, fresh, historySays, hereWords, hereSays, serverWords, server, serverSays).right(listed, export, search);
        source.squeeze("listed", listed).squeeze("export", export).fold("server time", serverSays).fold("history time", historySays).fold("here", hereWords, hereSays);

        main.addActionListener(Ui.safe(e -> mainAction(table.ticked())));
        branch.setToolTipText("Chọn một nhánh cho mọi API đang chọn");
        branch.addActionListener(Ui.safe(e -> chooseBranch(table.ticked())));
        later.setToolTipText("Để lại, không tính vào việc cần làm. Tắt Burp mở lại vẫn còn");
        later.addActionListener(Ui.safe(e -> later(table.ticked())));
        ignore.setToolTipText("Không cần làm gì với các API này, kèm lý do");
        ignore.addActionListener(Ui.safe(e -> askIgnore(table.ticked())));
        none.addActionListener(Ui.safe(e -> table.untick()));
        stop.setToolTipText("Dừng sau API đang làm dở");
        stop.addActionListener(Ui.safe(e -> stopNow()));
        bar.setPreferredSize(new Dimension(Theme.current().scaled(180), Theme.current().scaled(8)));
        bottom.left(left, bar, main, branch, later, ignore).right(right, stop, none);
        bottom.fold("words", right);
        for (BarButton b : new BarButton[] {main, branch, later, ignore, none, stop, fresh, server}) {
            b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);     // there only when there is something to use them on
        }
    }

    private void middle() {
        JScrollPane s = MainPanel.scroll(table.table);
        s.setBorder(BorderFactory.createEmptyBorder());
        table.table.setFillsViewportHeight(true);
        emptyBox.setOpaque(false);
        JPanel stack = new JPanel(new BorderLayout(0, Theme.SPACE_1));
        stack.setOpaque(false);
        stack.add(empty, BorderLayout.CENTER);
        JPanel again = Ui.flow(java.awt.FlowLayout.CENTER, retry);
        again.setOpaque(false);
        stack.add(again, BorderLayout.SOUTH);
        emptyBox.add(stack);
        middle.add(s, "table");
        middle.add(emptyBox, "empty");
        middle.setMinimumSize(new Dimension(Theme.current().scaled(300), 0));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, middle, side.panel);
        split.setResizeWeight(1);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.addComponentListener(new java.awt.event.ComponentAdapter() {
            private int was;

            /** The table keeps two thirds of a narrow window; a width the user dragged to stays as long as the window does. */
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                int w = split.getWidth(), wide = Theme.current().scaled(350);
                if (w > 0 && w != was) {
                    was = w;
                    split.setDividerLocation(w - split.getDividerSize() - Math.max(Theme.current().scaled(260), Math.min(wide, w * 32 / 100)));
                }
            }
        });
        panel.add(split, BorderLayout.CENTER);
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
                if (e.isPopupTrigger()) {
                    Ui.runSafe(table.table, () -> menuAt(e));
                }
            }
        });
        Ui.onDoubleClick(table.table, () -> {
            Entry x = table.current();
            if (x != null && x.line() != null && !x.line().hidden()) {
                ui.jumpToTreeBranchOrApi(x.line(), null, false);
            }
        });
    }

    // ------------------------------------------------------------------ what is shown
    /** The service has something new to show. EDT. */
    void refresh() {
        View v = service.view();
        if (v != null && first) {
            first = false;
            // the first look opens on something to do
            for (Group g : Group.values()) {
                if (v.count(g) > 0) {
                    cards.choose(g);
                    break;
                }
            }
        }
        cards.show(v);
        fill();
        sources();
        arrived(v);
        if (service.busy() && !watch.isRunning()) {
            watch.start();
        }
    }

    private void group(Group g) {
        table.group(g);
        fill();
    }

    private void fill() {
        View v = service.view();
        List<CompareLine> l = new ArrayList<>();
        if (v != null) {
            v.groups().get(table.group()).forEach(x -> l.add(CompareLine.of(x, branches.get(x.key()))));
        }
        table.show(l);
        blank();
        bottom();
    }

    /** Words in place of an empty table. */
    private void blank() {
        View v = service.view();
        retry.setVisible(v == null && !service.busy() && !service.wrong().isEmpty());
        cardsOf.show(middle, table.empty() ? "empty" : "table");
        if (!table.empty()) {
            return;
        }
        if (v == null) {
            int n = service.history.looked();
            empty.setMessage(service.wrong().isEmpty() || service.busy() ? "Đang đọc Burp history" + (n > 0 ? ": " + count(n) + " request" : "") : "Chưa đối chiếu được",
                    service.wrong().isEmpty() || service.busy() ? "Chỉ đọc, không gửi gì" : service.wrong());
        } else if (table.searching() && v.count(table.group()) > 0) {
            empty.setMessage("Không có API nào khớp chữ đang tìm", "Xóa ô tìm để thấy lại cả nhóm");
        } else if (v.hosts().isEmpty()) {
            empty.setMessage("Chưa chọn host nào", "Bấm \"" + hosts.getText() + "\" để chọn host cần đối chiếu");
        } else if (table.group() == Group.HISTORY && !v.history()) {
            empty.setMessage("Chưa đọc được Burp history", service.history.state() == BurpHistory.State.FAILED ? service.history.error() : "Burp này không cho extension đọc history");
        } else if ((table.group() == Group.PUSH || table.group() == Group.SERVER) && !v.server()) {
            empty.setMessage("Chưa lấy round nên chưa biết server có gì", ui.tracking.ready() ? "Bấm \"Đọc phần mới\" để lấy round" : "Bấm \"Nối server...\" ở trên để nhập địa chỉ, round và token");
        } else {
            empty.setMessage(v.todo() == 0 && v.apis() > 0 ? "Ba nơi đã khớp" : "Nhóm này không còn API nào", "Bấm \"Đọc phần mới\" sau khi bạn duyệt web thêm");
        }
    }

    private static String count(int n) {
        return java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("vi")).format(n);
    }

    private void sources() {
        View v = service.view();
        boolean idle = running.isEmpty();
        readNew.setText(v != null && v.later() > 0 ? "Đọc phần mới (" + v.later() + " API)" : "Đọc phần mới");
        readNew.look(v != null && v.later() > 0 ? BarButton.Look.TINT : BarButton.Look.PLAIN, t -> t.info);
        readNew.setEnabled(idle && !service.busy());
        undo.setEnabled(idle && !steps.isEmpty());
        undo.setToolTipText(steps.isEmpty() ? "Chưa làm gì để lấy lại" : "Lấy lại: " + steps.peek().what + " (Ctrl+Z)");
        hosts.setText(v == null ? "Chọn host" : v.hosts().size() + " / " + v.known() + " host" + (v.chosen() ? "" : " (gợi ý)"));
        hosts.setToolTipText(v == null || v.hosts().isEmpty() ? "Chọn host để đối chiếu" : "Đang đối chiếu: " + String.join(", ", v.hosts().stream().limit(12).toList())
                + (v.hosts().size() > 12 ? "..." : ""));
        hosts.setEnabled(idle);
        int n = v == null ? 0 : v.fresh().size();
        fresh.setText(n + " host mới");
        fresh.setToolTipText(n == 0 ? null : "Xuất hiện sau lần chọn trước, chưa được tính: " + String.join(", ", v.fresh().stream().limit(12).toList()));
        source.want(fresh, n > 0);
        BurpHistory h = service.history;
        historySays.setText(service.busy() ? "đang đọc" : h.state() == BurpHistory.State.READY ? "đọc lúc " + CompareLine.when(h.readAt()) : h.state() == BurpHistory.State.WAITING ? "đang đọc" : "không đọc được");
        historySays.setToolTipText(h.state() == BurpHistory.State.FAILED ? h.error() : count(h.total()) + " request");
        hereSays.setText(v == null ? "" : v.lines() + " API");
        boolean known = v != null && v.server();
        source.want(server, !ui.tracking.ready());
        serverWords.setText(ui.tracking.config().ready() ? "Server round " + ui.tracking.config().round() : "Server");
        serverSays.setText(!ui.tracking.ready() ? "" : ui.tracking.error() ? "không lấy được round" : ui.tracking.fetchedAt() > 0 ? "lấy lúc " + CompareLine.when(ui.tracking.fetchedAt())
                : known ? "bản lưu lần trước" : "chưa lấy round");
        serverSays.setToolTipText(ui.tracking.status());
        boolean excel = ui.engine.targets() != null, only = ui.engine.decisions().look().listed();
        source.want(listed, excel || only);
        listed.look(only ? BarButton.Look.TINT : BarButton.Look.PLAIN, t -> t.accent);
        listed.setEnabled(idle);
        listed.getAccessibleContext().setAccessibleName("Chỉ API có trong Excel: " + (only ? "đang bật" : "đang tắt"));
    }

    /** The line under the table: what is ticked and what can be done with it, or what runs, or what is left to do. */
    void bottom() {
        boolean run = !running.isEmpty();
        List<Entry> on = run ? List.of() : table.ticked();
        Group g = table.group();
        View v = service.view();
        int n = on.size();
        foot.repaint();
        boolean aside = g == Group.LATER || g == Group.IGNORED;
        bottom.want(bar, run);
        bottom.want(stop, run);
        bottom.want(right, n == 0);
        bottom.want(none, n > 0);
        bottom.want(main, n > 0);
        bottom.want(branch, n > 0 && (g == Group.HISTORY || g == Group.SERVER));
        bottom.want(later, n > 0 && !aside);
        bottom.want(ignore, n > 0 && !aside);
        if (run) {
            progress();
            return;
        }
        right.setText("Trang này không gửi gì tới site đang test");
        if (n == 0) {
            int todo = v == null ? 0 : v.todo(), waits = v == null ? 0 : service.waiting().size();
            left.setText(v == null ? " " : (todo > 0 ? "Còn " + todo + " việc cần quyết định" : v.apis() == 0 ? "Chưa có API nào ở các host đang chọn" : "Ba nơi đã khớp")
                    + (waits > 0 ? ", " + waits + " API đã đẩy đang chờ server" : ""));
            return;
        }
        left.setText("Đã chọn " + n + " API");
        switch (g) {
            case PUSH -> main.look(BarButton.Look.SOLID, t -> t.send).glyph(Icons::upload).setText("Đẩy " + n + " API lên server...");
            case LATER, IGNORED -> main.look(BarButton.Look.SOLID, t -> t.accent).glyph((c, s) -> Icons.undo(c, s)).setText("Đưa " + n + " API về cần làm");
            case SERVER -> {
                long has = on.stream().filter(x -> x.best() != null).count();
                main.look(BarButton.Look.SOLID, t -> t.accent).glyph(Icons::plus)
                        .setText(has == n ? "Lấy " + n + " API từ history" : has == 0 ? "Tạo " + n + " dòng chưa gọi" : "Thêm " + n + " API (" + has + " có trong history)");
            }
            default -> main.look(BarButton.Look.SOLID, t -> t.accent).glyph(Icons::plus).setText("Thêm " + n + " API vào extension");
        }
        bottom.revalidate();
        bottom.repaint();
    }

    private void picked(Entry x) {
        if (side != null) {
            side.show(x, x == null ? null : new CompareSide.Choice(copy(x), branches.get(x.key()), ui.engine.targets() != null, !running.isEmpty()));
        }
    }

    private BurpHistory.Call copy(Entry x) {
        Integer id = copies.get(x.key());
        return id == null ? x.best() : x.copies().stream().filter(c -> c.id() == id).findFirst().orElse(x.best());
    }

    // ------------------------------------------------------------------ running something
    private void start(String what, int n) {
        running = what;
        done = 0;
        of = n;
        stopped = false;
        table.lock(true);
        stop.setEnabled(true);
        sources();
        bottom();
        picked(table.current());
        watch.start();
    }

    private void end() {
        running = "";
        job = null;
        table.lock(false);
        sources();
        bottom();
        picked(table.current());
    }

    boolean running() {
        return !running.isEmpty();
    }

    private void progress() {
        if (running.isEmpty()) {
            if (service.busy()) {
                blank();
            } else {
                watch.stop();
            }
            return;
        }
        boolean reading = done >= of && job != null;
        bar.setIndeterminate(reading || of <= 1);
        bar.setMaximum(Math.max(1, of));
        bar.setValue(done);
        left.setText(reading ? "Đang đọc lại round để biết bản nào đã lên" : running + ": " + Math.min(done, of) + " / " + of);
        if (job != null) {
            right.setText("Đẩy xong sẽ đọc lại round " + ui.autoPush.index() + " để chắc là đã lên");
            bottom.want(right, true);
        }
        bottom.revalidate();
        bottom.repaint();
    }

    private void stopNow() {
        stopped = true;
        stop.setEnabled(false);
        if (job != null) {
            job.stop();
        }
    }

    /** Work that changes the workspace, one thing after the other, then a new look. */
    private <T> void work(String what, int n, java.util.concurrent.Callable<T> work, Consumer<T> then) {
        if (!running.isEmpty()) {
            return;
        }
        start(what, n);
        int at = turn;
        service.run(work, v -> {
            if (at != turn) {
                return;
            }
            end();
            then.accept(v);
            ui.tick(true);
            service.look(w -> { });
        }, why -> {
            if (at != turn) {
                return;
            }
            end();
            ui.flash(why.startsWith("Không ") ? why : what + " không được: " + why);
            service.look(w -> { });
        });
    }

    private void remember(String what, Runnable back) {
        steps.push(new Step(what, back));
        while (steps.size() > 50) {
            steps.removeLast();
        }
        undo.setEnabled(true);
    }

    private void undo() {
        if (steps.isEmpty() || !running.isEmpty()) {
            return;
        }
        Step s = steps.pop();
        work("Hoàn tác", 1, () -> {
            s.back.run();
            return s;
        }, x -> ui.flash("Đã hoàn tác: " + s.what));
    }

    /** Says what was done, with the way back at hand. */
    private void said(String what) {
        ui.toastPane.showUndoToast(what, "Hoàn tác", this::undo);
    }

    // ------------------------------------------------------------------ the actions
    private void mainAction(List<Entry> of) {
        switch (table.group()) {
            case PUSH -> push(of);
            case LATER, IGNORED -> back(of);
            default -> add(of);
        }
    }

    void add(List<Entry> of) {
        if (of.isEmpty()) {
            return;
        }
        List<Adopt.Take> takes = new ArrayList<>();
        List<Adopt.Line> lines = new ArrayList<>();
        for (Entry x : of) {
            String to = branches.getOrDefault(x.key(), x.branch());
            BurpHistory.Call c = copy(x);
            if (c != null) {
                takes.add(new Adopt.Take(c.id(), Set.copyOf(x.addresses()), to));
            } else {
                lines.add(new Adopt.Line(x.method(), x.service(), x.path(), to));
            }
        }
        boolean there = of.get(0).group() == Group.SERVER, known = service.view() != null && service.view().server();
        String home = ui.engine.workspaceLocation();
        work("Đang thêm", of.size(), () -> {
            Adopt.Done a = service.adopt.take(takes, () -> stopped || !java.util.Objects.equals(home, ui.engine.workspaceLocation()), n -> done = n);
            Adopt.Done b = stopped ? new Adopt.Done(List.of(), 0, 0, Set.of()) : service.adopt.lines(lines);
            return List.of(a, b);
        }, d -> {
            int taken = d.get(0).added().size(), made = d.get(1).added().size(), had = d.get(0).had() + d.get(1).had(), gone = d.get(0).gone();
            String what = made > 0 && taken == 0 ? made == 1 ? "Đã tạo dòng \"Chưa gọi\" trong extension" : "Đã tạo " + made + " dòng \"Chưa gọi\" trong extension"
                    : "Đã thêm " + (taken + made) + " API vào extension" + (made > 0 ? ", " + made + " là dòng \"Chưa gọi\"" : "");
            what += taken + made == 0 || !known ? "" : there ? ", khớp với server" : ", chuyển sang \"chưa lên server\"";
            what += (had > 0 ? ". " + had + " API đã có sẵn" : "") + (gone > 0 ? ". " + gone + " request không còn trong Burp history" : "")
                    + (stopped ? ". Đã dừng, phần còn lại vẫn ở nhóm này" : "");
            if (taken + made > 0) {
                remember("thêm " + (taken + made) + " API", () -> d.forEach(service.adopt::undo));
                said(what);
            } else {
                ui.flash(what);
            }
        });
    }

    /** Decisions are kept in memory and saved with the workspace: no waiting. */
    private void decide(String what, String step, Runnable now, Runnable back) {
        now.run();
        remember(step, back);
        table.untick();
        said(what);
        service.look(v -> { });
    }

    void later(List<Entry> of) {
        if (of.isEmpty()) {
            return;
        }
        Decisions d = ui.engine.decisions();
        long at = System.currentTimeMillis();
        Map<String, Mark> now = new LinkedHashMap<>();
        of.forEach(x -> each(x).forEach(m -> now.put(m.address(), new Mark(null, at, m.key()))));
        Map<String, Mark>[] was = box();
        decide("Đã để " + of.size() + " API lại sau", "để " + of.size() + " API lại sau", () -> was[0] = d.mark(now), () -> d.mark(was[0]));
    }

    /** A question stands for its APIs. */
    private static List<Entry> each(Entry x) {
        return x.ask() == null ? List.of(x) : x.members();
    }

    @SuppressWarnings("unchecked")
    private static <T> Map<String, T>[] box() {
        return new Map[1];
    }

    void askIgnore(List<Entry> of) {
        if (!of.isEmpty() && service.view() != null) {
            new CompareDialogs.Ignore(ui, service.view(), of, (dir, why) -> ignore(of, dir, why)).frame.show();
        }
    }

    void ignore(List<Entry> of, String dir, String why) {
        Decisions d = ui.engine.decisions();
        long at = System.currentTimeMillis();
        if (dir != null) {
            Form f = new Form(of.get(0).host(), dir, why, at);
            Map<String, Form>[] was = box();
            decide("Đã bỏ qua mọi API trong " + dir, "bỏ qua " + dir + "*", () -> was[0] = d.form(Map.of(f.id(), f)), () -> d.form(was[0]));
            return;
        }
        Map<String, Mark> now = new LinkedHashMap<>();
        of.forEach(x -> each(x).forEach(m -> now.put(m.address(), new Mark(why, at, m.key()))));
        Map<String, Mark>[] was = box();
        decide("Đã bỏ qua " + of.size() + " API", "bỏ qua " + of.size() + " API", () -> was[0] = d.mark(now), () -> d.mark(was[0]));
    }

    void back(List<Entry> of) {
        if (of.isEmpty()) {
            return;
        }
        Decisions d = ui.engine.decisions();
        Map<String, Mark> marks = new LinkedHashMap<>();
        Map<String, Form> forms = new LinkedHashMap<>();
        List<ApiGroup> hidden = new ArrayList<>();
        for (Entry x : of) {
            if (Compare.HIDDEN.equals(x.why())) {
                hidden.add(x.line());
            } else if (x.byDir()) {
                x.decided().stream().filter(id -> d.forms().containsKey(id)).forEach(id -> forms.put(id, null));
            } else {
                x.decided().forEach(id -> marks.put(id, null));
            }
        }
        Map<String, Mark>[] wasMarks = box();
        Map<String, Form>[] wasForms = box();
        String dirs = forms.isEmpty() ? "" : ". Thôi bỏ qua cả " + String.join(", ", forms.keySet().stream().map(id -> id.substring(id.indexOf(' ') + 1) + "*").toList());
        decide("Đã đưa " + of.size() + " API về cần làm" + dirs, "đưa " + of.size() + " API về cần làm", () -> {
            wasMarks[0] = d.mark(marks);
            wasForms[0] = d.form(forms);
            if (!hidden.isEmpty()) {
                ui.engine.show(hidden);
                ui.tick(true);
            }
        }, () -> {
            d.mark(wasMarks[0]);
            d.form(wasForms[0]);
            if (!hidden.isEmpty()) {
                ui.engine.hide(hidden, "Hoàn tác ở trang Đối chiếu");
            }
        });
    }

    private void chooseBranch(List<Entry> of) {
        if (of.isEmpty()) {
            return;
        }
        Entry one = of.get(0);
        String now = branches.getOrDefault(one.key(), one.branch());
        BranchPicker.Ask ask = new BranchPicker.Ask("Đưa vào nhánh", (of.size() == 1 ? one.method() + " " + Text.shortPath(one.template(), 70) : of.size() + " API đang chọn")
                + ". Chỉ chọn chỗ, chưa thêm vào extension", "Chọn nhánh này");
        ask.start = Hierarchy.normalize(now);
        BranchPicker.open(ui, ask, p -> {
            of.forEach(x -> branches.put(x.key(), p.path()));
            fill();
        });
    }

    // ------------------------------------------------------------------ one API or several
    private void answer(Entry x, boolean one) {
        var q = x.ask();
        int n = Compare.values(x).size();
        String name = q.var().isEmpty() ? "id" : q.var().replace("{", "").replace("}", "");
        String values = String.join(", ", Compare.values(x).stream().limit(3).map(Compare.Seen::value).toList()) + (n > 3 ? "..." : "");
        work(one ? "Đang gộp" : "Đang tách", 1, () -> one ? service.marking.accept(q, name) : service.marking.refuse(q), (SameApi.Edit e) -> {
            remember(one ? "gộp " + n + " giá trị thành một API" : "tách thành " + n + " API", () -> {
                if (Marking.kept(e, service.marking.undo(e))) {
                    throw new IllegalStateException(MarkDialogs.KEPT);
                }
            });
            ui.project.syncSoon();
            said(one ? "Đã ghi nhớ: " + values + " là một API" : "Đã tách thành " + n + " API");
        });
    }

    // ------------------------------------------------------------------ pushing
    void push(List<Entry> of) {
        if (!of.isEmpty() && running.isEmpty()) {
            new CompareDialogs.Send(ui, of, this::send).frame.show();
        }
    }

    void send(CompareDialogs.Push p) {
        String gone = p.gone().isEmpty() ? "" : p.gone().size() + " API người khác vừa đẩy nên đã bỏ ra";
        if (p.rows().isEmpty()) {
            ui.flash(gone.isEmpty() ? "Không còn gì để đẩy" : "Không cần đẩy nữa: " + gone);
            service.look(v -> { });
            return;
        }
        if (!running.isEmpty()) {
            return;
        }
        steps.clear();                                       // what is on the server stays there: steps before it would not fit any more
        table.untick();
        Map<LoggerExportDialog.Row, String> keys = new java.util.IdentityHashMap<>();
        p.rows().forEach((x, r) -> keys.put(r, x.key()));
        start("Đang đẩy", p.rows().size());
        job = ui.autoPush.push(List.copyOf(p.rows().values()), p.again(), new AutoPushService.Steps() {
            @Override
            public void there(LoggerExportDialog.Row r, String round) {
                awaited.add(keys.get(r));
                done++;
            }

            @Override
            public void not(LoggerExportDialog.Row r, String why) {
                done++;
            }

            @Override
            public void at(int n, LoggerExportDialog.Row r) {
                if (r == null) {
                    done = of;
                }
            }

            @Override
            public void end(AutoPushService.Sum s) {
                ComparePage.this.end();
                ui.flash(s.cut() ? "Đã dừng. " + s.pushed() + " API đã lên, phần còn lại vẫn ở nhóm này" + (stopped ? "" : ": " + s.why())
                        : s.say().replace(" request ", " API ") + (gone.isEmpty() ? "" : ". " + gone));
                service.look(v -> { });
                service.lookForPushed();
            }
        });
    }

    /** What was pushed is in the round now: the last step of a push, and the time to give the lines their names. */
    private void arrived(View v) {
        if (awaited.isEmpty() || v == null || !running.isEmpty()) {
            return;
        }
        List<ServerItem> items = new ArrayList<>();
        int n = 0;
        for (String key : List.copyOf(awaited)) {
            Entry x = v.find(key);
            if (x == null) {
                awaited.remove(key);
            } else if (x.group() == Group.SAME) {
                n++;
                for (Remote r : x.remote()) {
                    if (r.item() instanceof ServerItem i && i.nameEmpty()) {
                        items.add(i);
                    }
                }
            }
        }
        if (n == 0 || n < awaited.size()) {
            return;                                          // some are still on their way; each row says so
        }
        awaited.clear();
        String what = "Server xác nhận đủ " + n + " API vừa đẩy";
        if (items.isEmpty()) {
            ui.flash(what);
        } else {
            ui.toastPane.showUndoToast(what, "Ghi tên theo nhánh...", () -> ServerEditor.nameMany(ui, items));
        }
    }

    // ------------------------------------------------------------------ what counts
    private void onlyListed() {
        Decisions d = ui.engine.decisions();
        Look l = d.look();
        d.look(new Look(l.byScope(), l.files(), l.options(), l.silent(), l.since(), !l.listed()));
        service.look(v -> { });
    }

    void chooseHosts() {
        if (!hosts.isEnabled()) {
            return;
        }
        hosts.setEnabled(false);
        service.run(() -> {
            List<Remote> round = CompareService.round(ui);
            Decisions d = ui.engine.decisions();
            List<Compare.Host> all = service.compare.hosts(round);
            return Map.entry(all, d.chosen() ? d.picked() : service.compare.proposal(round));
        }, a -> {
            hosts.setEnabled(running.isEmpty());
            View v = service.view();
            Decisions d = ui.engine.decisions();
            new CompareDialogs.Hosts(ui, a.getKey(), a.getValue(), v == null ? List.of() : v.fresh(), d.look(), (picked, how) -> {
                Map<String, Boolean> was = d.hosts();
                Look old = d.look();
                d.choose(picked, a.getKey().stream().map(Compare.Host::name).toList(), how);
                remember("chọn host", () -> d.restore(was, old));
                table.untick();
                service.look(now -> ui.flash("Đã đối chiếu lại với " + now.hosts().size() + " host"));
            }).frame.show();
        }, why -> {
            hosts.setEnabled(true);
            ui.flash("Chưa đọc được danh sách host: " + why);
        });
    }

    private void readNew() {
        View v = service.view();
        int before = v == null ? 0 : v.apis();
        long at = service.history.readAt();
        service.readNew(now -> {
            int more = now.apis() - before;
            ui.flash(before == 0 ? "Đã đối chiếu " + now.apis() + " API" : more > 0 ? "Có thêm " + more + " API" : "Không có API mới từ " + CompareLine.when(at));
        });
        sources();
        blank();
    }

    /** Another workspace: nothing chosen or done in the old one is offered here. */
    void follow() {
        steps.clear();
        branches.clear();
        copies.clear();
        awaited.clear();
        stopped = true;
        first = true;
        turn++;
        search.setText("");
        if (!running.isEmpty()) {
            end();
        }
        cards.choose(Group.HISTORY);
    }

    /** V_16.16 (C3, Burp right-click "Xem trong Đối chiếu"): the API of this request, whatever group it is in. EDT. */
    void reveal(Service s, String method, String path, byte[] request) {
        ui.selectTab(panel);
        String address = SameApi.address(method, s, path, request);
        service.lookAtAll(v -> {
            first = false;
            for (List<Entry> l : v.groups().values()) {
                for (Entry x : l) {
                    if (x.addresses().contains(address)) {
                        search.setText("");
                        cards.choose(x.group());
                        table.pick(x.key());
                        table.table.requestFocusInWindow();
                        return;
                    }
                }
            }
            String host = s.hostLabel().toLowerCase(java.util.Locale.ROOT);
            if (!v.hosts().contains(host)) {
                ui.toastPane.showUndoToast("Host " + host + " chưa được chọn để đối chiếu", "Chọn host", this::chooseHosts);
            } else {
                ui.toastPane.showUndoToast("Request này đang bị lọc ra (ảnh, css, js, font, OPTIONS, ngoài scope hoặc quá cũ)", "Xem bộ lọc", this::chooseHosts);
            }
        });
    }

    /** "Còn n việc" beside the name of the page. */
    int todo() {
        return service.todo();
    }

    // ------------------------------------------------------------------ right click
    private void menuAt(MouseEvent e) {
        int r = table.table.rowAtPoint(e.getPoint());
        if (r < 0) {
            return;
        }
        if (!table.table.isRowSelected(r)) {
            table.table.changeSelection(r, 1, false, false);
        }
        List<Entry> of = table.highlighted();
        if (!of.isEmpty()) {
            menu(of).show(table.table, e.getX(), e.getY());
        }
    }

    javax.swing.JPopupMenu menu(List<Entry> of) {
        Entry x = of.get(0);
        Group g = table.group();
        int n = of.size();
        boolean one = n == 1, idle = running.isEmpty();
        ClusterMenu m = ClusterMenu.popup().head(one ? String.join(", ", x.methods()) + " " + Text.shortPath(x.template(), 60) : n + " API đang bôi", one ? x.host() : CompareCards.title(g))
                .full(one ? x.template() : null);
        if (g == Group.HISTORY || g == Group.SERVER) {
            m.cluster(Theme.Cluster.ARRANGE);
            m.item(g == Group.SERVER && one && x.best() == null ? "Tạo dòng chưa gọi" : one ? "Thêm vào extension" : "Thêm " + n + " API vào extension", Icons::plus, null, idle, () -> add(of));
            m.item("Đưa vào nhánh...", Icons::branch, null, idle, () -> chooseBranch(of));
        }
        if (g == Group.UNSURE && one) {
            m.cluster(Theme.Cluster.REPLACE);
            m.item("Gộp thành một API", (c, s) -> Icons.check(c, s), null, idle, () -> answer(x, true));
            m.item("Là " + Compare.values(x).size() + " API khác nhau", Icons::dup, null, idle, () -> answer(x, false));
        }
        if (g == Group.PUSH) {
            m.cluster(Theme.Cluster.PUSH);
            m.item(one ? "Đẩy lên server..." : "Đẩy " + n + " API lên server...", Icons::upload, null, idle, () -> push(of));
        }
        m.cluster(Theme.Cluster.VIEW);
        boolean here = one && x.ask() == null && x.line() != null && !x.line().hidden();
        m.item("Xem trong Cây", Icons::branch, here ? null : one ? "chưa có trong extension" : "bôi 1 dòng", here, () -> ui.jumpToTreeBranchOrApi(x.line(), null, false));
        m.item("Chép URL", (c, s) -> Icons.copy(c), () -> {
            Ui.copyToClipboard(String.join("\n", of.stream().map(Entry::url).toList()));
            ui.flash("Đã chép " + n + " URL");
        });
        m.item("Đánh dấu {id} trong đường dẫn...", Icons::codeBraces, one ? null : "bôi 1 dòng", one && idle, () -> ui.markPath(x.service(), x.path()));
        if (g != Group.SAME) {
            m.cluster(Theme.Cluster.MINOR);
            if (g == Group.LATER || g == Group.IGNORED) {
                m.item("Đưa về cần làm", (c, s) -> Icons.undo(c, s), null, idle, () -> back(of));
            } else {
                m.item("Để sau", Icons::hourglass, null, idle, () -> later(of));
                m.item("Bỏ qua...", Icons::hide, null, idle, () -> askIgnore(of));
            }
        }
        return m.menu();
    }

    /** The buttons of the pane on the right. */
    private final class Does implements CompareSide.Does {
        @Override
        public void add(Entry x) {
            ComparePage.this.add(List.of(x));
        }

        @Override
        public void push(Entry x) {
            ComparePage.this.push(List.of(x));
        }

        @Override
        public void later(Entry x) {
            ComparePage.this.later(List.of(x));
        }

        @Override
        public void ignore(Entry x) {
            askIgnore(List.of(x));
        }

        @Override
        public void back(Entry x) {
            ComparePage.this.back(List.of(x));
        }

        @Override
        public void one(Entry x) {
            answer(x, true);
        }

        @Override
        public void several(Entry x) {
            answer(x, false);
        }

        @Override
        public void mark(Entry x) {
            MarkDialog.open(ui, Marking.Where.of(x.service(), x.path()));
        }

        @Override
        public void open(Entry x) {
            ui.jumpToTreeBranchOrApi(x.line(), null, false);
        }

        @Override
        public void branch(Entry x) {
            chooseBranch(List.of(x));
        }

        @Override
        public void copy(Entry x, BurpHistory.Call c) {
            copies.put(x.key(), c.id());
            picked(x);
        }
    }
}
