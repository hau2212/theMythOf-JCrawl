package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.Due;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.Questions;
import themythofcrawl.project.SyncRecord;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.FilterChip;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.ThemedList;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17 "Hỏi đáp": every question of the project at the left, the one that is picked is written and answered at the right. Everything is
 * saved as it is typed; nothing is asked before it is lost. EDT.
 */
final class QaPage {
    private static final String KEY = "tmoc.qa.";
    private static final long SAME = 20_000;

    /** What a change can be taken back to. {@code after} null = the question was deleted. */
    private record Step(String what, ApiGroup of, QaItem before, QaItem after, long at) {
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final BarButton send = new BarButton("Gửi khách...").glyph((c, s) -> Icons.send(c, s)).look(BarButton.Look.SOLID, t -> t.accent);
    final BarButton undo = new BarButton("Hoàn tác").glyph((c, s) -> Icons.undo(c, s));
    final FilterChip everything = new FilterChip("Tất cả", null);
    final Map<Questions.Group, FilterChip> chips = new EnumMap<>(Questions.Group.class);
    final SearchField search = new SearchField("Tìm câu hỏi, path, câu trả lời", 16);
    final BarButton add = new BarButton("Câu mới").glyph((c, s) -> Icons.plus(c, s));
    final DefaultListModel<Questions.Ask> model = new DefaultListModel<>();
    final ThemedList<Questions.Ask> list = new ThemedList<>(model);
    final QaForm form;
    final EmptyState empty = new EmptyState(t -> Icons.chat(t.muted, 28), " ", " ");
    final JButton emptyMain = Ui.secondaryBtn("Câu mới", null, this::emptyAction);
    final EmptyState nothing = new EmptyState(t -> Icons.chat(t.muted, 28), "Chọn một câu ở danh sách bên trái", "Mũi tên lên xuống để sang câu khác. Mỗi ô tự lưu khi rời ô.");
    private Runnable emptyRun = () -> { };
    private final ChipLines chipRow = new ChipLines();
    private final CardLayout listCards = new CardLayout(), formCards = new CardLayout();
    private final JPanel listBox = new JPanel(listCards), formBox = new JPanel(formCards);
    private final JSplitPane split;

    private final MainPanel ui;
    private final Engine engine;
    private final Deque<Step> steps = new ArrayDeque<>();
    private final Timer typing = new Timer(140, e -> fill());
    private Questions all = Questions.of(List.of(), null, "", 0);
    private ProjectData data;
    private Questions.Group group;
    private String open = "";
    /** Asked for from another page, and not read yet. */
    private String wanted = "";
    /** Only being written: not in the workspace yet. */
    private QaItem fresh;
    private ApiGroup freshOf;
    boolean stale = true;
    private boolean reading, again, filling, unread = true;
    private Object project;
    private int divided;

    QaPage(MainPanel ui) {
        this.ui = ui;
        engine = ui.engine;
        form = new QaForm(new Does());
        typing.setRepeats(false);
        everything.addActionListener(Ui.safe(e -> group(null)));
        everything.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        chipRow.add(everything);
        for (Questions.Group g : Questions.Group.values()) {
            FilterChip c = new FilterChip(g.label, tone(g));
            c.addActionListener(Ui.safe(e -> group(g)));
            c.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
            chips.put(g, c);
            chipRow.add(c);
        }
        search.setToolTipText("Tìm trong câu hỏi, câu trả lời, path, nhánh, STT (Ctrl+F)");
        search.onChange(q -> typing.restart());
        Ui.key(search, "DOWN", () -> list.requestFocusInWindow());
        Ui.key(search, "ESCAPE", () -> search.setText(""));
        add.setToolTipText("Hỏi về một API");
        add.addActionListener(Ui.safe(e -> askAny()));
        undo.setToolTipText("Lấy lại việc vừa làm trên trang này (Ctrl+Z)");
        undo.addActionListener(Ui.safe(e -> undo()));
        send.setToolTipText("Chọn câu, tạo file gửi khách ở trang Khách hàng");
        send.addActionListener(Ui.safe(e -> {
            form.save(true);
            ui.clientPage.prepare();
        }));

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Line());
        list.rowHeight(Theme.current().scaled(58));
        list.getAccessibleContext().setAccessibleName("Danh sách câu hỏi");
        list.addListSelectionListener(e -> {
            Questions.Ask a = list.getSelectedValue();
            if (!filling && !e.getValueIsAdjusting() && a != null) {
                Ui.runSafe(list, () -> show(a.item().id()));
            }
        });
        Ui.key(list, "ENTER", () -> form.question.requestFocusInWindow());
        Ui.key(list, "F2", () -> form.question.requestFocusInWindow());
        Ui.key(list, "DELETE", () -> {
            Questions.Ask a = list.getSelectedValue();
            if (a != null && a.mine()) {
                remove(a);
            }
        });

        JPanel left = new JPanel(new BorderLayout());
        JPanel north = new JPanel(new BorderLayout());
        north.add(ListPage.framed(chipRow, t -> t.surface), BorderLayout.NORTH);
        OneRow find = new OneRow(Theme.BAR_PAGE);
        find.left(search).right(add);
        north.add(ListPage.framed(find, t -> t.surface), BorderLayout.SOUTH);
        left.add(north, BorderLayout.NORTH);
        JScrollPane lines = MainPanel.scroll(list);
        lines.setBorder(BorderFactory.createEmptyBorder());
        listBox.add(lines, "list");
        listBox.add(centred(empty, emptyMain), "empty");
        left.add(listBox, BorderLayout.CENTER);
        left.setMinimumSize(new Dimension(Theme.current().scaled(260), 0));
        formBox.add(form.panel, "form");
        formBox.add(centred(nothing, null), "nothing");
        split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, formBox);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setResizeWeight(0);
        split.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                divide();
            }
        });
        split.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, e -> {
            if (split.getWidth() == divided && divided > 0) {
                ui.uiPrefs.set(KEY + "w", String.valueOf(Math.round(split.getDividerLocation() / Theme.current().scale)));
            }
        });
        panel.add(split, BorderLayout.CENTER);
        panel.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("ctrl Z"), "qa.undo");
        panel.getActionMap().put("qa.undo", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                Ui.runSafe(panel, () -> {
                    if (!form.back()) {
                        undo();
                    }
                });
            }
        });
        panel.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0) {
                if (panel.isShowing()) {
                    refresh();
                    if (unread) {
                        read();
                    }
                } else {
                    leave();
                }
            }
        });
        ui.project.addListener(() -> {
            unread = true;
            if (panel.isShowing()) {
                read();
            }
        });
        fill();
    }

    private static JPanel centred(EmptyState e, JButton b) {
        JPanel box = new JPanel(new GridBagLayout());
        box.setOpaque(false);
        JPanel stack = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        stack.setOpaque(false);
        stack.add(e, BorderLayout.CENTER);
        if (b != null) {
            JPanel p = Ui.flow(FlowLayout.CENTER, b);
            p.setOpaque(false);
            stack.add(p, BorderLayout.SOUTH);
        }
        box.add(stack);
        return box;
    }

    Component[] tools() {
        return new Component[] {undo, send};
    }

    private void divide() {
        int w = split.getWidth();
        if (w <= 0) {
            return;
        }
        Theme t = Theme.current();
        String own = ui.uiPrefs.get(KEY + "w");
        int want = t.scaled(own != null && own.matches("\\d{2,5}") ? Integer.parseInt(own) : 400);
        divided = 0;
        split.setDividerLocation(Math.max(t.scaled(260), Math.min(want, w * 55 / 100)));
        divided = w;
    }

    static Function<Theme, Theme.Token> tone(Questions.Group g) {
        return switch (g) {
            case NEW -> t -> t.send;
            case SENT -> t -> t.accent;
            case ANSWERED -> t -> t.success;
            case NOTE, CLOSED -> t -> t.neutral;
        };
    }

    // ------------------------------------------------------------------ reading
    /** Another workspace. */
    void reload() {
        project = null;
        stale = true;
        unread = true;
        if (panel.isShowing()) {
            refresh();
            read();
        }
    }

    /** The questions of the others, and the numbers that go with them. */
    void read() {
        if (!ui.project.ready()) {
            data = null;
            refresh();
            return;
        }
        if (reading) {
            again = true;
            return;
        }
        reading = true;
        unread = false;
        Object of = ui.project.store();
        ui.background("qa-read", () -> {
            try {
                return java.util.Optional.ofNullable(ui.project.data());
            } catch (RuntimeException e) {
                engine.log("Hỏi đáp: " + e, null);
                return java.util.Optional.<ProjectData>empty();
            }
        }, d -> {
            reading = false;
            if (!ui.project.ready() || ui.project.store() != of) {
                read();
                return;
            }
            if (d.isPresent()) {
                data = d.get();
                refresh();
            } else {
                ui.project.syncSoon();
            }
            if (again) {
                again = false;
                read();
            }
        });
    }

    void refreshIfVisible() {
        if (stale && panel.isShowing()) {
            refresh();
        }
    }

    /** From what the workspace has this moment. */
    void refresh() {
        Object now = ui.project.ready() ? ui.project.store() : engine;
        if (now != project) {
            project = now;
            data = null;
            steps.clear();
            fresh = null;
            freshOf = null;
            open = "";
            wanted = "";
            form.show(null, false);
            group = null;
            search.setText("");
            typing.stop();
            unread = true;
        }
        stale = false;
        all = now();
        fill();
    }

    private String letter() {
        return ui.project.ready() ? ui.project.myLetter() : "A";
    }

    private Questions now() {
        List<Questions.Ask> mine = new ArrayList<>();
        String l = letter();
        if (data == null) {
            data = ui.project.seen();
        }
        for (Engine.QaRow r : engine.qaRows()) {
            mine.add(asked(r.group(), r.item(), l));
        }
        Questions q = Questions.of(mine, data, l, ui.project.ready() ? ui.project.config().qaTop : 0);
        if (data != null || !ui.project.ready()) {               // before that a number of somebody else could be given twice
            for (Questions.Ask a : q.all) {
                if (a.mine() && a.no() > 0 && a.no() != a.item().no()) {
                    ApiGroup g = engine.group(a.gid());
                    if (g != null) {
                        engine.keepQa(g, a.item().withNo(a.no()));
                    }
                }
            }
        }
        return q;
    }

    private Questions.Ask asked(ApiGroup g, QaItem q, String letter) {
        return new Questions.Ask(q, q.no(), g.method(), g.path(), engine.numbers().of(g), g.branch(), letter, "", true, g.gid(), null);
    }

    // ------------------------------------------------------------------ showing
    private void group(Questions.Group g) {
        group = g == group ? null : g;
        fill();
    }

    private void fill() {
        typing.stop();
        everything.set("Tất cả", String.valueOf(all.count(null)), group == null);
        chips.forEach((g, c) -> {
            int n = all.count(g);
            c.set(g.label, String.valueOf(n), g == group);
            c.setVisible(n > 0 || g == group || g != Questions.Group.NOTE && g != Questions.Group.CLOSED);
        });
        List<Questions.Ask> l = all.shown(group, search.getText());
        filling = true;
        boolean same = model.size() == l.size();
        for (int i = 0; same && i < l.size(); i++) {
            same = model.get(i).item().id().equals(l.get(i).item().id());
        }
        if (same) {
            for (int i = 0; i < l.size(); i++) {
                if (!model.get(i).equals(l.get(i))) {
                    model.set(i, l.get(i));
                }
            }
        } else {
            model.clear();
            l.forEach(model::addElement);
        }
        filling = false;
        Questions.Ask a = all.byId(open);
        if (a != null || fresh != null) {
            wanted = "";
        } else if (!wanted.isEmpty() && all.byId(wanted) != null) {
            a = all.byId(wanted);
            open = wanted;
            wanted = "";
        }
        if (fresh == null && a == null) {
            open = "";
            if (!l.isEmpty() && form.ask() == null) {
                a = l.get(0);
                open = a.item().id();
            }
        }
        pick();
        if (fresh != null) {
            form.show(asked(freshOf, fresh, letter()), true);
        } else {
            form.show(a, false);
        }
        formCards.show(formBox, form.ask() == null ? "nothing" : "form");
        controls(l);
    }

    private void pick() {
        filling = true;
        int at = -1;
        for (int i = 0; i < model.size(); i++) {
            at = model.get(i).item().id().equals(open) && fresh == null ? i : at;
        }
        if (at < 0) {
            list.clearSelection();
        } else if (list.getSelectedIndex() != at) {
            list.setSelectedIndex(at);
            list.ensureIndexIsVisible(at);
        }
        filling = false;
    }

    private void controls(List<Questions.Ask> shown) {
        int n = all.toSend().size();
        send.setText(n > 0 ? "Gửi khách " + n + " câu..." : "Gửi khách...");
        send.setEnabled(n > 0 && ui.project.ready());
        undo.setEnabled(!steps.isEmpty());
        boolean none = shown.isEmpty();
        listCards.show(listBox, none ? "empty" : "list");
        if (none && all.all.isEmpty()) {
            say("Chưa có câu hỏi nào", "Hỏi khách hay dev về một API, dán ảnh chụp, rồi gửi cả loạt trong một file Excel.", "Câu mới", this::askAny);
        } else if (none) {
            String s = search.getText().strip();
            say("Không có câu nào khớp", "Đang lọc: " + (group == null ? "" : group.label + (s.isEmpty() ? "" : ", ")) + (s.isEmpty() ? "" : "\"" + s + "\"") + ".", "Bỏ lọc", () -> {
                group = null;
                search.setText("");
                fill();
            });
        }
        List<String> parts = new ArrayList<>();
        String[] word = {" chưa gửi", " chờ khách", " đã trả lời", " ghi chú nội bộ", " đã đóng"};
        for (Questions.Group g : Questions.Group.values()) {
            if (all.count(g) > 0) {
                parts.add(all.count(g) + word[g.ordinal()]);
            }
        }
        long late = all.all.stream().filter(x -> x.over(LocalDate.now())).count();
        if (late > 0) {
            parts.add(late + " quá hạn");
        }
        ui.shell.words(panel, parts.isEmpty() ? "" : all.all.size() + " mục: " + String.join(", ", parts));
    }

    private void say(String title, String text, String button, Runnable run) {
        empty.setMessage(title, text);
        emptyMain.setText(button);
        emptyRun = run;
    }

    private void emptyAction() {
        emptyRun.run();
    }

    // ------------------------------------------------------------------ opening
    /** The page is left, or another question is shown. */
    private void leave() {
        form.save(true);
        String bad = form.unsaved();
        if (!bad.isEmpty()) {
            ui.flash(bad);
        }
        fresh = null;
        freshOf = null;
    }

    /** Another workspace is about to open: what is typed belongs to this one. */
    void keepTyped() {
        leave();
    }

    /** Unloading. */
    void close() {
        typing.stop();
        leave();
        form.stop();
    }

    void show(String id) {
        if (id.equals(open) && fresh == null && form.ask() != null && form.ask().item().id().equals(id)) {
            return;
        }
        leave();
        open = id;
        all = now();
        fill();
    }

    /** From another page. */
    void open(String id) {
        ui.selectTab(panel);
        if (all.byId(id) == null) {
            refresh();
        }
        Questions.Ask a = all.byId(id);
        if (a == null) {
            leave();
            form.show(null, false);
            wanted = id;
            read();
            return;
        }
        if (!all.shown(group, search.getText()).contains(a)) {
            group = null;
            search.setText("");
        }
        show(id);
        fill();
    }

    /** The questions of one API: the first one that still waits, or a new one. */
    void of(ApiGroup g) {
        QaItem q = g.qa().stream().filter(x -> x.status().waiting()).findFirst().orElse(g.qa().isEmpty() ? null : g.qa().get(0));
        if (q == null) {
            ask(g);
        } else {
            open(q.id());
        }
    }

    /** "Câu mới" on the page itself: about the API picked on the tree, else about one that is chosen now. */
    private void askAny() {
        List<ApiGroup> on = ui.treeTab.tree.selectedGroups();
        ApiGroup g = on.size() == 1 ? on.get(0) : null;
        if (g != null) {
            ask(g);
        } else {
            chooseApi();
        }
    }

    private void chooseApi() {
        ApiChoose.open(ui, "Hỏi về API nào", "Câu hỏi nào cũng gắn với một API, để khách biết đang nói về chỗ nào.", "Hỏi về API này", freshOf, g -> {
            if (fresh != null) {
                form.save(false);
                if (fresh != null) {
                    freshOf = g;
                    fill();
                    form.question.requestFocusInWindow();
                    return;
                }
            }
            ask(g);
        });
    }

    /** A new question about this API. It is kept from its first words on. */
    void ask(ApiGroup g) {
        if (g == null) {
            chooseApi();
            return;
        }
        ui.selectTab(panel);
        leave();
        open = "";
        fresh = QaItem.create(QaItem.Kind.QA, "", List.of(), letter(), me());
        freshOf = g;
        fill();
        SwingUtilities.invokeLater(() -> form.question.requestFocusInWindow());
    }

    private String me() {
        return ui.project.ready() ? ui.project.me() : engine.inventoryCatalog().memberName();
    }

    // ------------------------------------------------------------------ changing
    private Engine.QaRow row(String id) {
        return engine.qaRows().stream().filter(r -> r.item().id().equals(id)).findFirst().orElse(null);
    }

    void change(String id, String what, boolean left, UnaryOperator<QaItem.Edit> edit) {
        ApiGroup g;
        QaItem before, after;
        if (fresh != null && fresh.id().equals(id)) {
            g = freshOf;
            before = null;
            after = edit.apply(fresh.edit()).done();
            if (after.question().isEmpty() && after.imgs().isEmpty()) {
                fresh = after;                                 // nothing to keep yet
                form.show(asked(g, after, letter()), true);
                return;
            }
            fresh = null;
            freshOf = null;
            open = id;
            engine.log("Câu hỏi mới: " + Text.cut(after.question(), 60) + ", " + g.method() + " " + g.path(), g.gid());
        } else {
            Engine.QaRow r = row(id);
            if (r == null) {
                ui.flash("Câu này không còn nữa");
                refresh();
                return;
            }
            g = r.group();
            before = r.item();
            after = edit.apply(before.edit()).done();
            if (same(before, after)) {
                return;
            }
            if (left) {
                engine.log(what + ": " + Text.cut(after.question(), 60), g.gid());
            }
        }
        engine.keepQa(g, after);
        remember(what, g, before, after);
        all = now();
        fill();
        form.saved("Đã lưu " + java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(java.time.LocalTime.now()));
        if (left) {
            ui.project.syncSoon();
        }
    }

    private static boolean same(QaItem a, QaItem b) {
        var x = a.toMap();
        var y = b.toMap();
        x.remove("updated_at");
        y.remove("updated_at");
        return x.equals(y);
    }

    /** What is typed in one go is one step. */
    private void remember(String what, ApiGroup g, QaItem before, QaItem after) {
        Step last = steps.peek();
        long at = System.currentTimeMillis();
        if (last != null && last.after != null && last.what.equals(what) && last.after.id().equals(after.id()) && at - last.at < SAME && last.before != null) {
            steps.pop();
            before = last.before;
        }
        steps.push(new Step(what, g, before, after, at));
        while (steps.size() > 100) {
            steps.removeLast();
        }
    }

    void undo() {
        if (steps.isEmpty()) {
            return;
        }
        Step s = steps.pop();
        String id = (s.after == null ? s.before : s.after).id();
        Engine.QaRow now = row(id);
        if (s.after == null) {
            if (now == null) {
                engine.keepQa(s.of, s.before);
            }
        } else if (now == null || !same(now.item().withNo(0), s.after.withNo(0))) {
            ui.flash("Câu này đã đổi từ lúc đó nên giữ nguyên");
            all = now();
            fill();
            return;
        } else if (s.before == null) {
            engine.removeQa(now.group(), id);
        } else {
            engine.keepQa(now.group(), s.before.edit().done().withNo(now.item().no()));
        }
        ui.flash("Đã hoàn tác: " + s.what);
        engine.log("Hoàn tác: " + s.what, s.of.gid());
        fresh = null;
        freshOf = null;
        open = id;
        all = now();
        form.show(null, false);
        fill();
        ui.project.syncSoon();
    }

    void remove(Questions.Ask a) {
        String id = a.item().id();
        if (fresh != null && fresh.id().equals(id)) {
            fresh = null;
            freshOf = null;
            form.show(null, false);
            fill();
            return;
        }
        Engine.QaRow r = row(id);
        if (r == null) {
            refresh();
            return;
        }
        QaItem q = r.item();
        if (q.kind() == QaItem.Kind.QA && q.status() == QaItem.Status.SENT
                && !ui.confirmDialog(a.title() + " đã gửi khách và đang chờ trả lời.\nXóa thì câu trả lời của khách sẽ không có chỗ nhận.\n\nXóa câu này?")) {
            return;
        }
        int at = list.getSelectedIndex();
        engine.removeQa(r.group(), id);
        engine.log("Xóa " + a.title() + ": " + Text.cut(q.question(), 60), r.group().gid());
        steps.push(new Step("Xóa " + a.title(), r.group(), q, null, System.currentTimeMillis()));
        if (a.no() > 0 && ui.project.ready() && ui.project.config().qaTop < a.no() && all.all.stream().noneMatch(x -> x.no() > a.no())) {
            ui.project.config().qaTop = a.no();                 // the number is not given to another question
            ui.background("qa-number", () -> {
                ui.project.saveConfig("Giữ số " + a.title());
                return "";
            }, x -> { });
        }
        open = "";
        form.show(null, false);
        all = now();
        List<Questions.Ask> l = all.shown(group, search.getText());
        if (!l.isEmpty()) {
            open = l.get(Math.max(0, Math.min(at, l.size() - 1))).item().id();
        }
        fill();
        ui.toastPane.showUndoToast("Đã xóa " + a.title(), "Hoàn tác", this::undo);
        ui.project.syncSoon();
    }

    /** For somebody else's question: a record of its own, which wins over what the question itself says. */
    private void answer(Questions.Ask a, String text) {
        if (!ui.project.ready() || text.equals(a.item().answer())) {
            return;
        }
        String by = me();
        ui.background("qa-answer", () -> {
            ui.project.store().putLocal(SyncRecord.of(SyncRecord.QANS + ":" + a.item().id(), by, "", Map.of("answer", text, "via", "Hỏi đáp"), "Hỏi đáp"));
            engine.log("Ghi câu trả lời cho " + a.title() + " của " + a.member(), null);
            return "";
        }, x -> {
            form.saved("Đã lưu, đang gửi cho " + (a.member().isEmpty() ? "nhóm" : a.member()));
            ui.project.syncSoon();
        });
    }

    /** Not for the EDT when it is a question of somebody else. */
    byte[] picture(Questions.Ask a, String name) {
        if (a.mine()) {
            return engine.qaImage(engine.group(a.gid()), name);
        }
        byte[] b = a.ref() == null || a.ref().images() == null ? null : a.ref().images().image(name);
        return b != null || a.ref() == null || ui.project.sync() == null ? b : ui.project.sync().remoteImage(a.ref(), name);
    }

    private final class Does implements QaForm.Does {
        @Override
        public void change(String id, String what, boolean left, UnaryOperator<QaItem.Edit> edit) {
            QaPage.this.change(id, what, left, edit);
        }

        @Override
        public void answer(Questions.Ask a, String text) {
            QaPage.this.answer(a, text);
        }

        @Override
        public String keep(Questions.Ask a, byte[] picture) {
            return engine.addQaImage(engine.group(a.gid()), picture);
        }

        @Override
        public byte[] picture(Questions.Ask a, String name) {
            return QaPage.this.picture(a, name);
        }

        @Override
        public void remove(Questions.Ask a) {
            QaPage.this.remove(a);
        }

        @Override
        public void openTree(Questions.Ask a) {
            ui.jumpToTreeBranchOrApi(engine.group(a.gid()), null, false);
        }

        @Override
        public void otherApi() {
            chooseApi();
        }

        @Override
        public void asClient(Questions.Ask a) {
            QaClientView.open(ui, a);
        }

        @Override
        public String me() {
            return QaPage.this.me();
        }

        @Override
        public MainPanel ui() {
            return ui;
        }
    }

    /** All of them as they are this moment, also when this page was never open. */
    Questions latest() {
        if (project != (ui.project.ready() ? ui.project.store() : engine)) {
            refresh();
        }
        all = now();
        return all;
    }

    // ------------------------------------------------------------------ the lines
    /** "Câu 3 [Mức cao]            hạn 30/12", the question below; a bar in the colour of its state. */
    /** The chips in as many lines as the list is wide: a dot with a number and no word says nothing here. */
    private static final class ChipLines extends JPanel {
        private static final long serialVersionUID = 1L;

        ChipLines() {
            super(null);
        }

        /** Places them for this width when {@code place}, and says how high that is. */
        private int lines(int width, boolean place) {
            Theme t = Theme.current();
            int gap = t.scaled(Theme.SPACE_2), side = t.scaled(Theme.SPACE_3), x = side, y = gap, high = 0;
            for (Component c : getComponents()) {
                if (!c.isVisible()) {
                    continue;
                }
                Dimension d = c.getPreferredSize();
                if (x > side && x + d.width > width - side) {
                    x = side;
                    y += high + gap;
                    high = 0;
                }
                if (place) {
                    c.setBounds(x, y, d.width, d.height);
                }
                x += d.width + gap;
                high = Math.max(high, d.height);
            }
            return y + high + gap;
        }

        @Override
        public Dimension getPreferredSize() {
            int w = getWidth() > 0 ? getWidth() : getParent() != null && getParent().getWidth() > 0 ? getParent().getWidth() : Integer.MAX_VALUE;
            return new Dimension(0, Math.max(Theme.current().scaled(Theme.BAR_PAGE), lines(w, false)));
        }

        @Override
        public void doLayout() {
            if (lines(getWidth(), true) != getHeight() && getPreferredSize().height != getHeight()) {
                javax.swing.SwingUtilities.invokeLater(this::revalidate);
            }
        }
    }

    private static final class Line extends JComponent implements ListCellRenderer<Questions.Ask> {
        private static final long serialVersionUID = 1L;
        private transient Questions.Ask a;
        private boolean on, focus;

        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    private static final long serialVersionUID = 1L;

                    @Override
                    public javax.accessibility.AccessibleRole getAccessibleRole() {
                        return javax.accessibility.AccessibleRole.LABEL;
                    }
                };
            }
            return accessibleContext;
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Questions.Ask> l, Questions.Ask v, int i, boolean sel, boolean f) {
            a = v;
            on = sel;
            focus = f && l.isFocusOwner();
            getAccessibleContext().setAccessibleName(v.title() + ", " + v.group().label + ": " + v.item().question());
            setToolTipText(v.method() + " " + v.path());
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(100, Theme.current().scaled(58));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.current();
            int w = getWidth(), h = getHeight(), x = t.scaled(14), end = w - t.scaled(12);
            LocalDate today = LocalDate.now();
            QaItem q = a.item();
            Questions.Group k = a.group();
            g.setColor(on ? t.rowPick : t.surface);
            g.fillRect(0, 0, w, h);
            g.setColor(t.grid);
            g.drawLine(0, h - 1, w, h - 1);
            g.setColor(tone(k).apply(t).base());
            g.fillRect(0, 0, t.scaled(4), h);
            if (focus) {
                g.setColor(t.rowPickEdge);
                g.drawRect(t.scaled(4), 0, w - t.scaled(4) - 1, h - 2);
            }
            g.setFont(t.baseFont);
            FontMetrics words = g.getFontMetrics();
            int y = t.scaled(9) + words.getAscent();
            boolean late = a.over(today);
            String right = switch (k) {
                case NEW, SENT -> q.due().isEmpty() ? "chưa đặt hạn" : (late ? "quá hạn " : "hạn ") + Due.brief(q.due(), today);
                case ANSWERED -> "trả lời " + CompareLine.when(q.answeredAtMs() > 0 ? q.answeredAtMs() : q.updatedAtMs());
                case NOTE, CLOSED -> (q.by().isEmpty() ? "" : q.by() + ", ") + CompareLine.when(q.atMs());
            };
            int rw = words.stringWidth(right);
            g.setColor(late ? t.danger.text() : t.muted);
            g.drawString(right, end - rw, y);
            g.setFont(t.boldFont);
            g.setColor(t.fg);
            String title = a.title() + (a.mine() || a.member().isEmpty() ? "" : ", " + a.member());
            g.drawString(title, x, y);
            int at = x + g.getFontMetrics().stringWidth(title) + Theme.SPACE_2;
            String mark = switch (k) {
                case NEW, SENT -> q.severity() == QaItem.Severity.HIGH ? "Mức cao" : q.severity() == QaItem.Severity.LOW ? "Mức thấp" : "Trung bình";
                case ANSWERED -> "Đã trả lời";
                case NOTE -> q.status() == QaItem.Status.CLOSED ? "Đã xong" : "Nội bộ";
                case CLOSED -> "Đã đóng";
            };
            at = badge(g, t, mark, k == Questions.Group.ANSWERED ? t.success : q.severity() == QaItem.Severity.HIGH && q.status().waiting() && k != Questions.Group.NOTE ? t.danger : t.neutral,
                    at, y, end - rw - Theme.SPACE_2);
            if (k != Questions.Group.NOTE && q.askTo() != QaItem.AskTo.CUSTOMER) {
                badge(g, t, "Hỏi " + q.askTo().label, t.accent, at, y, end - rw - Theme.SPACE_2);
            }
            g.setFont(t.baseFont);
            boolean blank = q.question().isEmpty();
            g.setColor(blank ? t.muted : t.fg);
            g.drawString(BarButton.clip(blank ? q.imgs().size() + " ảnh, chưa ghi câu hỏi" : q.question().replaceAll("\\s+", " "), words, end - x), x, y + words.getHeight() + t.scaled(5));
            g.dispose();
        }

        private static int badge(Graphics2D g, Theme t, String s, Theme.Token k, int x, int y, int end) {
            g.setFont(t.smallFont);
            FontMetrics m = g.getFontMetrics();
            int w = m.stringWidth(s) + 12;
            if (x + w > end) {
                return x;
            }
            int top = y - m.getAscent() - 2, h = m.getHeight() + 2;
            g.setColor(k.fill());
            g.fillRect(x, top, w, h);
            g.setColor(k.border());
            g.drawRect(x, top, w - 1, h - 1);
            g.setColor(k.text());
            g.drawString(s, x + 6, y);
            return x + w + Theme.SPACE_1;
        }
    }
}
