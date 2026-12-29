package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.datatransfer.DataFlavor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import javax.swing.TransferHandler;

import themythofcrawl.app.Engine;
import themythofcrawl.client.Asks;
import themythofcrawl.client.Shared;
import themythofcrawl.client.SharedFile;
import themythofcrawl.project.ClientBoard;
import themythofcrawl.project.ClientBoard.Group;
import themythofcrawl.project.ClientBoard.Line;
import themythofcrawl.project.ClientBoard.Say;
import themythofcrawl.project.ClientRound;
import themythofcrawl.project.PictureLook;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.Questions;
import themythofcrawl.project.RoundTake;
import themythofcrawl.project.SharedTake;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.FilterChip;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.25 "Khách hàng": one file with the client that is always the same one, and every question with how far it is. The files that went out one by one
 * are still here, see {@link RoundsPage}. EDT; the file is read and written in the background.
 */
final class ClientPage {
    private static final String KEY = "tmoc.ask.", SHARED = "chung", ROUNDS = "vong";
    private static final int WATCH_MS = 60_000;

    private record Undo(RoundTake.Done done, Object project) {
    }

    private record Got(SharedFile file, SharedFile.Seen seen, Set<String> edited, Map<String, PictureLook> looks, String wrong) {
    }

    private record Later(ClientUpdate.Job job, Object project) {
    }

    private final CardLayout which = new CardLayout();
    final JPanel panel = new JPanel(which);
    final RoundsPage rounds;
    final BarButton undo = new BarButton("Hoàn tác").glyph((c, s) -> Icons.undo(c, s));
    final BarButton update = new BarButton("Cập nhật file...").glyph((c, s) -> Icons.refresh(c, s));
    final BarButton take = new BarButton("Nhận câu trả lời").glyph((c, s) -> Icons.check(c, s)).look(BarButton.Look.SOLID, t -> t.accent);
    final BarButton back = new BarButton("File dùng chung").glyph((c, s) -> Icons.chevronLeft(c, s));

    final ClientParts.FileLine says = new ClientParts.FileLine();
    final BarButton open = new BarButton("Mở file").glyph((c, s) -> Icons.excel(c, s));
    final BarButton folder = new BarButton("Mở thư mục").glyph((c, s) -> Icons.folder(c, s));
    final BarButton how = new BarButton("Cách gửi khách...").glyph((c, s) -> Icons.info(c, s));
    final BarButton more = BarButton.icon((c, s) -> Icons.clock(c, s), "Các lần đã cập nhật, các vòng cũ");
    private final OneRow fileRow = new OneRow(58);
    private final OneRow chipRow = new OneRow(Theme.BAR_PAGE);
    private final JPanel fileBox, chipBox;
    final JPanel notices = ClientUpdate.one();
    final Map<Group, FilterChip> chips = new EnumMap<>(Group.class);
    final FilterChip every = new FilterChip("Tất cả", null);
    final SearchField search = new SearchField("Tìm câu hỏi, câu trả lời", 18);
    final TickTable<String> table;
    final ClientSide side;
    private final SideSplit split;
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    final ClientStart start = new ClientStart(this::share, this::mail);
    final EmptyState empty = new EmptyState(t -> Icons.chat(t.muted, 28), " ", " ");
    final JButton emptyMain = Ui.secondaryBtn("Viết câu hỏi", null, this::emptyAction);
    private Runnable emptyRun = () -> { };
    private final Timer timer = new Timer(WATCH_MS, e -> watch());

    private final MainPanel ui;
    private final Engine engine;
    private final Deque<Undo> undos = new ArrayDeque<>();
    private Object project;
    private SharedFile file;
    private SharedFile.Seen seen;
    private String wrong = "";
    private Set<String> edited = Set.of();
    private Map<String, PictureLook> looks = Map.of();
    private Questions questions = Questions.of(List.of(), null, "", 0);
    private ClientBoard board = ClientBoard.of(questions, null, null, Set.of(), Map.of());
    /** What the user has ticked or not, where that is not the usual. */
    private final Map<String, Boolean> own = new HashMap<>();
    private Group group;
    private boolean first = true, reading, again, busy, filling, old;
    private Later later;
    /** The row the page has picked itself. */
    private String mine = "";
    private final List<Runnable> waiting = new ArrayList<>();

    ClientPage(MainPanel ui) {
        this.ui = ui;
        engine = ui.engine;
        table = new TickTable<String>("Câu hỏi cho khách", new String[] {"Câu", "Chức năng", "Câu hỏi", "Ảnh", "Khách trả lời", "Tình trạng"}, new int[] {56, 130, 360, 50, 300, 146}, this::ticked)
                .tall(3, 46, this::link).page(this::picked);
        table.keep(5).table.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        side = new ClientSide(this);
        rounds = new RoundsPage(ui, new Home());

        undo.setToolTipText("Lấy lại việc vừa làm trên trang này (Ctrl+Z)");
        undo.addActionListener(Ui.safe(e -> undo()));
        update.addActionListener(Ui.safe(e -> prepare()));
        take.setToolTipText("Ghi câu trả lời của các câu đã tích vào dự án");
        take.addActionListener(Ui.safe(e -> take(ticks().stream().filter(x -> x.say().group == Group.NEWS).toList())));
        back.setToolTipText("Về trang file dùng chung với khách");
        back.addActionListener(Ui.safe(e -> show(false)));

        open.addActionListener(Ui.safe(e -> Ui.open(ui, Path.of(state().path))));
        folder.setToolTipText("Thư mục có file, để chia sẻ hay kéo vào mail");
        folder.addActionListener(Ui.safe(e -> Ui.open(ui, Path.of(state().path).getParent())));
        how.addActionListener(Ui.safe(e -> ClientFileDialogs.how(this)));
        more.opens(this::menu);
        fileRow.left(says).right(open, folder, how, more);
        fileRow.squeeze("file", open, folder).squeeze("how", how);
        fileBox = ListPage.framed(fileRow, t -> t.surface);

        every.addActionListener(Ui.safe(e -> pick(null)));
        List<Component> row = new ArrayList<>(List.of(every)), slim = new ArrayList<>(List.of(every)), marks = new ArrayList<>();
        for (Group g : Group.values()) {
            FilterChip c = new FilterChip(g.label, dot(g));
            c.addActionListener(Ui.safe(e -> pick(g)));
            chips.put(g, c);
            if (g != Group.OUT) {
                JLabel m = new JLabel(Icons.themed(t -> Icons.chevronRight(t.muted, 12)));
                row.add(m);
                marks.add(m);
            }
            row.add(c);
            slim.add(c);
        }
        search.least(120);
        search.onChange(s -> fill());
        chipRow.left(row.toArray(Component[]::new)).right(search);
        chipRow.fold("marks", marks.toArray(Component[]::new)).squeeze("chips", slim.subList(1, slim.size()).toArray(Component[]::new));
        chipBox = ListPage.framed(chipRow, t -> t.surface);

        JPanel north = new JPanel(new BorderLayout());
        north.setOpaque(false);
        JPanel under = new JPanel(new BorderLayout());
        under.setOpaque(false);
        under.add(notices, BorderLayout.NORTH);
        under.add(chipBox, BorderLayout.CENTER);
        north.add(fileBox, BorderLayout.NORTH);
        north.add(under, BorderLayout.CENTER);

        JScrollPane lines = MainPanel.scroll(table.table);
        lines.setBorder(BorderFactory.createEmptyBorder());
        lines.setMinimumSize(new Dimension(Theme.current().scaled(320), 0));
        lines.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                boolean room = lines.getWidth() >= Theme.current().scaled(640);              // the question and the answer need it more; both are at the right
                table.want(1, room).want(3, room);
            }
        });
        split = new SideSplit(ui.uiPrefs, KEY, lines, side).wide(420, 45);
        middle.add(split.split, "table");
        middle.add(start, "start");
        middle.add(RoundsPage.centred(empty, emptyMain), "empty");
        JPanel shared = new JPanel(new BorderLayout());
        shared.add(north, BorderLayout.NORTH);
        shared.add(middle, BorderLayout.CENTER);
        panel.add(shared, SHARED);
        panel.add(rounds.panel, ROUNDS);

        TransferHandler drop = new Dropped();
        for (JComponent c : new JComponent[] {shared, table.table, side}) {
            c.setTransferHandler(drop);
        }
        shared.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("ctrl Z"), "ask.undo");
        shared.getActionMap().put("ask.undo", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                Ui.runSafe(panel, ClientPage.this::undo);
            }
        });
        panel.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && panel.isShowing()) {
                rounds.wake();
                read();
            }
        });
        ui.project.addListener(() -> {
            if (panel.isShowing()) {
                read();
            }
        });
        if (!java.awt.GraphicsEnvironment.isHeadless()) {
            timer.start();
        }
        fill();
    }

    /** What the rounds need of the page they are on. */
    private final class Home implements RoundsPage.Home {
        @Override
        public void rounds() {
            show(true);
        }

        @Override
        public void words(String text) {
            if (old) {
                ui.shell.words(panel, text);
            }
        }

        @Override
        public void tool(Component c, boolean on) {
            wants.put(c, on);
            tools2();
        }

        @Override
        public boolean asked(String id) {
            Shared.Talk t = state() == null ? null : state().talks.get(id);
            return t != null && t.in && !t.gone;
        }

        @Override
        public void read() {
            settle();
            fill();
            called();
        }
    }

    /** Unloading. */
    void stop() {
        timer.stop();
        rounds.stop();
    }

    private static java.util.function.Function<Theme, Theme.Token> dot(Group g) {
        return switch (g) {
            case OUT -> t -> t.neutral;
            case ASKED -> t -> t.accent;
            case NEWS -> t -> t.success;
            case DONE -> t -> t.neutral;
        };
    }

    MainPanel ui() {
        return ui;
    }

    SharedFile file() {
        return file;
    }

    ClientBoard board() {
        return board;
    }

    private Shared state() {
        return file == null ? null : file.state();
    }

    private boolean made() {
        return file != null && file.made();
    }

    // ------------------------------------------------------------------ the two views
    private final Map<Component, Boolean> wants = new HashMap<>();

    Component[] tools() {
        List<Component> l = new ArrayList<>(List.of(back, undo, update, take));
        l.addAll(List.of(rounds.tools()));
        return l.toArray(Component[]::new);
    }

    /** After the buttons are in the bar: those of the other view go. */
    void tools2() {
        if (rounds == null) {
            return;
        }
        for (Component c : new Component[] {undo, update, take}) {
            ui.shell.tool(c, !old && wants.getOrDefault(c, true));
        }
        ui.shell.tool(back, old);
        for (Component c : rounds.tools()) {
            ui.shell.tool(c, old && wants.getOrDefault(c, true));
        }
    }

    /** @param old the files that went out one by one, else the shared one. */
    private void show(boolean old) {
        this.old = old;
        which.show(panel, old ? ROUNDS : SHARED);
        tools2();
        ui.selectTab(panel);
        if (old) {
            rounds.fill();
        } else {
            read();
            fill();
        }
    }

    boolean onRounds() {
        return old;
    }

    // ------------------------------------------------------------------ for the other pages
    /** Another workspace. */
    void reload() {
        rounds.reload();
        project = null;
        file = null;
        read();
    }

    /** Questions that may go out in a file of their own: neither in the shared file nor in another one that is still open. */
    List<Questions.Ask> candidates() {
        rounds.latest();
        return rounds.candidates();
    }

    int next() {
        return rounds.next();
    }

    /** What has gone out before is known. */
    boolean ready() {
        return rounds.ready() && project != null && !first;
    }

    void wake() {
        rounds.wake();
        if (first && !reading) {
            read();
        }
    }

    void whenReady(Runnable then) {
        if (ready()) {
            then.run();
            return;
        }
        waiting.add(then);
        wake();
    }

    private void called() {
        if (ready() && !waiting.isEmpty()) {
            List<Runnable> l = List.copyOf(waiting);
            waiting.clear();
            l.forEach(Runnable::run);
        }
    }

    void made(String round) {
        rounds.made(round);
    }

    void open(String round) {
        rounds.open(round);
    }

    /** "Cập nhật file...", also from the page Hỏi đáp: what will be written; the first time the question how the client answers. */
    void prepare() {
        if (old || ui.tabs.getSelectedComponent() != panel) {
            show(false);
        }
        whenReady(() -> {
            if (made() && ui.project.ready() && !busy) {
                fill();
                update(target(state().each), !Boolean.FALSE.equals(state().online), state().each);
            }
        });
    }

    // ------------------------------------------------------------------ reading
    void read() {
        ProjectStore store = ui.project.ready() ? ui.project.store() : null;
        if (store != project) {
            project = store;
            file = null;
            seen = null;
            wrong = "";
            edited = Set.of();
            looks = Map.of();
            undos.clear();
            own.clear();
            group = null;
            later = null;
            first = true;
        }
        if (store == null) {
            fill();
            return;
        }
        if (reading || busy) {
            again = true;
            return;
        }
        reading = true;
        questions = ui.qaPage.latest();
        Questions q = questions;
        ProjectData d = ui.project.seen();
        SharedFile f = file;
        ui.background("client-file", () -> look(store, f, q, d), g -> {
            reading = false;
            if (project != store) {
                read();
                return;
            }
            file = g.file;
            seen = g.seen;
            wrong = g.wrong;
            edited = g.edited;
            looks = g.looks;
            first = false;
            told();
            settle();
            fill();
            called();
            if (again) {
                again = false;
                read();
            } else {
                resume();
            }
        });
    }

    private Got look(ProjectStore store, SharedFile had, Questions q, ProjectData d) {
        SharedFile f = had == null ? SharedFile.of(store) : had;
        SharedFile.Seen s = null;
        String bad = "";
        try {
            s = f.look(false);
        } catch (IOException | RuntimeException e) {
            bad = DialogFrame.message(e);
        }
        Set<String> other = Set.of();
        Map<String, PictureLook> l = Map.of();
        try {
            l = store.looks();
            other = Asks.edited(f.state(), ClientBoard.asks(q, d), new ClientAlbum(ui, store, f, q));
        } catch (RuntimeException e) {
            engine.log("Khách hàng: " + e, null);
        }
        return new Got(f, s, other, l, bad);
    }

    /** Every minute: did the client write something? Also while another page is open. */
    void watch() {
        if (ui.project.ready() && !reading && !busy && (made() || panel.isShowing())) {
            read();
        }
    }

    private void told() {
        Shared.Found n = seen == null ? null : seen.found();
        if (n == null || n.nothing()) {
            return;
        }
        List<Integer> no = n.answers().stream().map(id -> state().talks.get(id)).filter(t -> t != null && t.news() != Shared.New.NONE).map(t -> t.no).sorted().toList();
        int also = n.strays().size() + n.gifts().size();
        String s = !no.isEmpty() ? "Khách vừa trả lời " + ClientUpdate.names(no, false) : also > 0 ? "Khách vừa ghi thêm vào file" : "";
        if (!s.isEmpty()) {
            engine.log(s + " (" + state().name + ")", null);
            ui.toastPane.showUndoToast(s, "Xem", () -> {
                show(false);
                pick(Group.NEWS);
            });
        }
    }

    /** What is in the file waits for the client. Not before it is known what lies in files of its own. */
    private void settle() {
        if (file == null) {
            return;
        }
        if (!rounds.ready()) {
            rounds.wake();                              // the project was read again meanwhile: this comes back when the rounds are known
        } else if (SharedTake.settle(state(), rounds.asked().keySet(), new QaLocal(ui)) > 0) {
            ui.qaPage.refresh();
        }
    }

    // ------------------------------------------------------------------ showing
    void fill() {
        if (table == null || rounds == null) {
            return;
        }
        questions = ui.qaPage.latest();
        ProjectData d = ui.project.ready() ? ui.project.seen() : null;
        board = ClientBoard.of(questions, d, state(), edited, rounds.asked());
        List<Line> l = board.shown(group, search.getText());
        filling = true;
        try {
            table.show(l.stream().map(this::row).toList());
            table.tick(board.all.stream().filter(this::on).map(Line::id).toList());
            if (!l.isEmpty() && (table.picked().isEmpty() || table.picked().get(0).equals(mine))) {
                table.table.setRowSelectionInterval(0, 0);                                   // nobody has picked a row: the first is what comes next
                mine = l.get(0).id();
            }
        } finally {
            filling = false;
        }
        every.set("Tất cả", String.valueOf(board.count(null)), group == null);
        chips.forEach((g, c) -> c.set(g.label, String.valueOf(board.count(g)), group == g));
        notices();
        fileSays();
        blank(l);
        controls();
        picked();
        words();
        if (ui.exportPage != null) {
            ui.exportPage.asked();
        }
    }

    private boolean on(Line l) {
        if (!l.can()) {
            return false;
        }
        Boolean b = own.get(l.id() + l.say().group);
        if (b != null) {
            return b;
        }
        return switch (l.say()) {
            case FRESH -> state() == null || !state().held.contains(l.id());
            case ANSWER, CHANGED, PICTURE -> true;
            default -> false;
        };
    }

    boolean ticked(String id) {
        Line l = board.byId(id);
        return l != null && on(l);
    }

    private List<Line> ticks() {
        return board.all.stream().filter(this::on).toList();
    }

    private TickTable.Row<String> row(Line l) {
        int n = l.ask() == null ? 0 : l.ask().item().images().size();
        String a = l.answer();
        TickTable.Cell said = switch (l.say()) {
            case WAITS, EDITED, GONE, LEAVES -> TickTable.Cell.in("Khách chưa trả lời", t -> t.neutral);
            case FRESH -> TickTable.Cell.in(on(l) ? "Vào file ở lần cập nhật tới" : "Để sau", t -> t.neutral);
            case ROUND -> TickTable.Cell.in("Đang chờ trong file " + l.round(), t -> t.neutral);
            case DELETED -> TickTable.Cell.in("Câu này đã xóa trong dự án", t -> t.neutral);
            case PICTURE -> TickTable.Cell.in("Khách dán ảnh vào file", t -> t.neutral);
            case OUTSIDE -> TickTable.Cell.of(state().strays(l.id()).stream().map(x -> x.text).findFirst().orElse(""));
            case LOST -> l.gift() != null ? TickTable.Cell.in("Khách dán một ảnh", t -> t.neutral) : TickTable.Cell.of(a);
            case ERASED -> TickTable.Cell.in("Đã xóa: " + a, t -> t.neutral);
            case TWO -> TickTable.Cell.of(a);
            default -> a.isBlank() ? TickTable.Cell.in(l.say() == Say.DONE ? "Đã đóng" : "", t -> t.neutral) : TickTable.Cell.of(a);
        };
        return new TickTable.Row<>(l.id(), l.can(), List.of(TickTable.Cell.of(l.no() > 0 ? String.valueOf(l.no()) : ""), TickTable.Cell.in(l.topic(), t -> t.neutral),
                l.question().isEmpty() ? TickTable.Cell.in("Chọn xem của câu nào", t -> t.neutral) : TickTable.Cell.of(l.question()), TickTable.Cell.in(n > 0 ? String.valueOf(n) : "", t -> t.neutral), said,
                TickTable.Cell.chip(l.say().label, ClientSide.tone(l.say()))), l.say().group == Group.NEWS ? ClientSide.tone(l.say()) : null);
    }

    private void pick(Group g) {
        group = g == group ? null : g;
        fill();
    }

    private void picked() {
        if (filling) {
            return;
        }
        Line l = table.picked().isEmpty() ? null : board.byId(table.picked().get(0));
        if (l != null && !l.id().equals(mine)) {
            mine = "";
        }
        side.show(l, state(), looks);
    }

    private void link(String id) {
        // every row says what can be done with it at the right
    }

    /** What the user ticks is kept as long as the question is where it is; what he wants to send later is kept with the file. */
    private void ticked() {
        if (filling) {
            return;
        }
        Set<String> on = table.ticked();
        boolean other = false;
        for (TickTable.Row<String> r : table.rows()) {
            Line l = board.byId(r.key());
            if (l != null && l.can() && on(l) != on.contains(l.id())) {
                own.put(l.id() + l.say().group, on.contains(l.id()));
                other |= l.say() == Say.FRESH;
            }
        }
        if (other && file != null) {
            Set<String> held = new LinkedHashSet<>(state().held);
            board.all.stream().filter(l -> l.say() == Say.FRESH).forEach(l -> {
                if (on(l)) {
                    held.remove(l.id());
                } else {
                    held.add(l.id());
                }
            });
            keep(s -> {
                s.held.clear();
                s.held.addAll(held);
            });
        }
        filling = true;
        try {
            table.show(board.shown(group, search.getText()).stream().map(this::row).toList());
        } finally {
            filling = false;
        }
        controls();
        picked();
    }

    /** A setting of the file. */
    void keep(Consumer<Shared> change) {
        SharedFile f = file;
        ui.background("client-keep", () -> {
            try {
                f.change(change);
                return "";
            } catch (IOException | RuntimeException e) {
                return DialogFrame.message(e);
            }
        }, bad -> {
            if (!bad.isEmpty()) {
                ui.flash("Chưa lưu được: " + bad);
            }
            fill();
        });
    }

    /** Takes a question out of the file with the next update, or leaves it in after all. */
    void hold(String id, boolean out) {
        keep(s -> {
            if (out) {
                s.held.add(id);
            } else {
                s.held.remove(id);
            }
        });
    }

    boolean canAct() {
        return !busy;
    }

    private void controls() {
        List<Line> t = ticks();
        long news = t.stream().filter(l -> l.say().group == Group.NEWS).count(), fresh = t.stream().filter(l -> l.say() == Say.FRESH || l.say() == Say.ROUND).count();
        boolean made = made();
        boolean due = made && (fresh > 0 || board.all.stream().anyMatch(l -> l.say() == Say.EDITED || l.say() == Say.GONE || l.say() == Say.LEAVES || l.say() == Say.DELETED || moved(l)));
        take.setText(news == 0 ? "Nhận câu trả lời" : "Nhận " + news + " câu trả lời");
        take.setEnabled(news > 0 && !busy);
        update.setText(fresh > 0 ? "Cập nhật file, thêm " + fresh + " câu..." : "Cập nhật file...");
        update.look(news == 0 && due ? BarButton.Look.SOLID : BarButton.Look.PLAIN, x -> x.accent);
        update.setToolTipText(due ? "Xem trước rồi ghi vào file của khách" : "Không có gì mới để ghi. Vẫn đổi được cách sắp xếp hoặc ngôn ngữ của file.");
        update.setEnabled(made && !busy);
        undo.setEnabled(!undos.isEmpty() && !busy);
        wants.put(take, news > 0);
        wants.put(update, made);
        wants.put(undo, made || !undos.isEmpty());
        for (JButton b : new JButton[] {open, folder, how}) {
            b.setEnabled(made);
        }
        tools2();
    }

    /** Our words were put into the conversation and the cell in the file still has the old answer. */
    private static boolean moved(Line l) {
        return l.talk() != null && l.talk().in && l.talk().answer.isBlank() && !l.talk().cell.isBlank();
    }

    private void fileSays() {
        boolean made = made();
        fileBox.setVisible(made);
        chipBox.setVisible(made);
        if (!made) {
            return;
        }
        Shared s = state();
        boolean online = !Boolean.FALSE.equals(s.online);
        String who = seen == null || seen.open() == null ? "" : (seen.open().isBlank() ? "Có người" : seen.open()) + " đang mở file. ";
        says.set(s.name, who + (s.each ? "Mỗi lần một file mới. " : "Một file dùng mãi. ") + "Bạn cập nhật " + ClientFileDialogs.when(s.wroteAt) + ", "
                + (s.clientAt > 0 ? "khách ghi " + ClientFileDialogs.when(s.clientAt) : "khách chưa ghi gì") + ". " + (online ? "JCrawl tự đọc mỗi phút." : "Khách gửi file lại thì thả vào trang này."), s.path);
    }

    private void notices() {
        notices.removeAll();
        if (made()) {
            if (!wrong.isEmpty()) {
                notices.add(ClientParts.notice(wrong, t -> t.danger, small("Đọc lại", this::read)));
            } else if (seen != null && seen.at() == SharedFile.At.GONE) {
                notices.add(ClientParts.notice("Không thấy file " + state().name + " ở chỗ cũ. File có thể đã chuyển thư mục, đổi tên, hoặc OneDrive chưa đồng bộ xong.", t -> t.danger,
                        small("Chọn file...", this::find), small("Tạo lại ở chỗ cũ", () -> update(null, !Boolean.FALSE.equals(state().online), state().each))));
            } else if (seen != null && seen.at() == SharedFile.At.BROKEN) {
                notices.add(ClientParts.notice(seen.wrong(), t -> t.warning, small("Đọc lại", this::read)));
            }
        } else if (!wrong.isEmpty()) {
            notices.add(ClientParts.notice(wrong, t -> t.danger, small("Đọc lại", this::read)));
        }
        if (later != null) {
            notices.add(ClientParts.notice("Đang đợi khách nghỉ tay để ghi file. JCrawl thử lại mỗi phút, bạn làm việc khác được.", t -> t.accent, small("Ghi ngay", () -> run(later.job, true)), small("Thôi, chưa ghi", () -> {
                later = null;
                fill();
            })));
        }
        rounds.waiting().forEach((name, says) -> notices.add(ClientParts.notice(says, t -> t.accent, small("Xem", () -> rounds.open(name)))));
        notices.setBorder(notices.getComponentCount() == 0 ? null : BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_3, Theme.SPACE_2, Theme.SPACE_3));
        notices.revalidate();
        notices.repaint();
    }

    private static JButton small(String text, Runnable run) {
        JButton b = Ui.secondaryBtn(text, null, run);
        return Ui.tall(b);
    }

    private void blank(List<Line> l) {
        if (project == null) {
            say("Workspace này chưa nằm trên đĩa", "File gửi khách cần một workspace đã lưu.", "Mở cài đặt lưu...", () -> SaveHoldDialog.open(ui));
        } else if (first) {
            say("Đang đọc file của khách", "", null, null);
        } else if (!made() && board.all.isEmpty()) {
            say("Chưa có câu nào để gửi khách", "Viết câu hỏi ở trang Hỏi đáp, chọn \"Ai trả lời\" là khách hàng, rồi quay lại đây tạo file.", "Viết câu hỏi", () -> ui.selectTab(ui.qaPage.panel));
        } else if (!made()) {
            cards.show(middle, "start");
        } else if (l.isEmpty() && !search.getText().isBlank()) {
            say("Không thấy câu nào có \"" + search.getText().strip() + "\"", group == null ? "" : "Đang chỉ xem các câu " + group.label.toLowerCase(java.util.Locale.ROOT) + ".", "Bỏ tìm", () -> {
                group = null;
                search.setText("");
            });
        } else if (l.isEmpty()) {
            say(board.all.isEmpty() ? "Chưa có câu nào để gửi khách" : "Không có câu nào " + group.label.toLowerCase(java.util.Locale.ROOT), "", board.all.isEmpty() ? "Viết câu hỏi" : "Xem tất cả",
                    board.all.isEmpty() ? () -> ui.selectTab(ui.qaPage.panel) : () -> pick(null));
        } else {
            cards.show(middle, "table");
        }
    }

    private void say(String title, String text, String button, Runnable run) {
        empty.setMessage(title, text);
        emptyMain.setVisible(button != null);
        emptyMain.setText(button == null ? "" : button);
        emptyRun = run == null ? () -> { } : run;
        cards.show(middle, "empty");
    }

    private void emptyAction() {
        emptyRun.run();
    }

    private void words() {
        if (old) {
            return;
        }
        if (project == null || first || board.all.isEmpty()) {
            ui.shell.words(panel, "");
            return;
        }
        List<String> l = new ArrayList<>();
        if (board.count(Group.NEWS) > 0) {
            l.add(board.count(Group.NEWS) + " câu có trả lời mới");
        }
        if (board.count(Group.ASKED) > 0) {
            l.add(board.count(Group.ASKED) + " câu đang hỏi khách");
        }
        if (board.count(Group.OUT) > 0) {
            l.add(board.count(Group.OUT) + " câu chưa vào file");
        }
        ui.shell.words(panel, (l.isEmpty() ? "Mọi câu đã xong" : String.join(", ", l)) + (made() && state().readAt > 0 ? ". Đọc được chữ mới của khách lúc " + CompareLine.when(state().readAt) : ""));
    }

    // ------------------------------------------------------------------ doing
    void openQuestion(String id) {
        ui.qaPage.open(id);
    }

    ClientAlbum album() {
        return new ClientAlbum(ui, (ProjectStore) project, file, questions);
    }

    ClientUpdate.Desk desk() {
        questions = ui.qaPage.latest();
        return new ClientUpdate.Desk(ui, file, questions, ui.project.seen(), album(), ui.project.config().name, ui.project.me());
    }

    /** Runs a step, keeps the way back, shows what is there now. */
    private void run(String name, String say, Supplier<RoundTake.Done> work) {
        if (busy) {
            return;
        }
        busy = true;
        controls();
        Object of = project;
        ui.background(name, () -> {
            try {
                return new Object[] {work.get(), null};
            } catch (RuntimeException e) {
                engine.log("Khách hàng: " + e, null);
                return new Object[] {null, DialogFrame.message(e)};
            }
        }, r -> {
            busy = false;
            RoundTake.Done d = (RoundTake.Done) r[0];
            if (d == null) {
                ui.info("Chưa làm được: " + r[1]);
            } else if (project == of) {
                undos.push(new Undo(d, of));
                engine.log(d.what, null);
                ui.toastPane.showUndoToast(say, "Hoàn tác", this::undo);
            }
            after();
        });
    }

    private void after() {
        ui.qaPage.refresh();
        ui.project.syncSoon();
        rounds.wake();
        read();
        fill();
    }

    void undo() {
        if (undos.isEmpty() || busy) {
            return;
        }
        Undo u = undos.pop();
        ProjectStore store = ui.project.store();
        if (u.project != store) {
            return;
        }
        String me = ui.project.me();
        busy = true;
        controls();
        ui.background("client-undo", () -> {
            try {
                return new Object[] {RoundTake.undo(store, u.done, me, new QaLocal(ui)), ""};
            } catch (RuntimeException e) {
                return new Object[] {0, DialogFrame.message(e)};
            }
        }, r -> {
            busy = false;
            int left = (Integer) r[0];
            ui.flash(!"".equals(r[1]) ? "Chưa hoàn tác được: " + r[1] : "Đã hoàn tác: " + u.done.what + (left > 0 ? ". " + left + " mục đã đổi từ lúc đó nên giữ nguyên" : ""));
            after();
        });
    }

    void take(List<Line> l) {
        if (l.isEmpty() || file == null || !ui.project.ready()) {
            return;
        }
        List<SharedTake.Answer> a = new ArrayList<>();
        List<Shared.Gift> g = new ArrayList<>();
        for (Line x : l) {
            if (x.talk() == null || x.ask() == null) {
                continue;
            }
            if (x.say() != Say.PICTURE) {
                a.add(SharedTake.Answer.of(x.talk()));
            }
            state().gifts(x.id()).stream().filter(y -> y.state == Shared.State.WAITS).forEach(g::add);
        }
        run("client-take", a.isEmpty() ? "Đã nhận " + g.size() + " ảnh của khách" : "Đã nhận " + a.size() + " câu trả lời" + (g.isEmpty() ? "" : ", " + g.size() + " ảnh"), a, g);
    }

    void gifts(String id, List<Shared.Gift> l) {
        run("client-take", "Đã nhận " + l.size() + " ảnh của khách", List.of(), l);
    }

    private void run(String name, String say, List<SharedTake.Answer> a, List<Shared.Gift> g) {
        ProjectStore store = ui.project.store();
        SharedFile f = file;
        String me = ui.project.me();
        run(name, say, () -> SharedTake.take(store, f, a, g, me, new QaLocal(ui)));
    }

    void reply(Line l) {
        SharedTake.Answer a = l.say() == Say.ERASED ? new SharedTake.Answer(l.id(), "", l.talk().by) : SharedTake.Answer.of(l.talk());
        SharedFile f = file;
        ClientDialogs.askAgain(ui, ClientUpdate.name(l.no()) + (l.say() == Say.ASKS_BACK ? ": khách hỏi lại" : ": hỏi lại khách"), l.id(), l.question(), l.answer(), true, text -> {
            String me = ui.project.me();
            run("client-ask", "Lời bạn viết cho " + ClientUpdate.name(l.no()).toLowerCase(java.util.Locale.ROOT) + " vào file ở lần cập nhật tới", () -> SharedTake.reply(f, a, text, me, new QaLocal(ui)));
        });
    }

    /** Something only the file has to know. */
    void note(String what, String id, Consumer<Shared> change) {
        SharedFile f = file;
        run("client-note", what, () -> SharedTake.note(f, what, List.of(id), change));
    }

    void belongs(Shared.Stray x, String id) {
        long now = System.currentTimeMillis();
        note("Gắn chữ khách ghi vào câu hỏi", id, s -> s.belongs(x.key, id, now));
    }

    void which(Shared.Stray x) {
        List<ClientDialogs.Choice> l = board.all.stream().filter(b -> b.ask() != null && b.talk() != null && b.talk().since > 0)
                .map(b -> new ClientDialogs.Choice(b.id(), ClientUpdate.name(b.no()) + ": " + b.question())).toList();
        ClientDialogs.which(ui, x.where.isBlank() ? "Khách ghi ở ngoài ô vàng" : "Khách ghi ở " + x.where, x.text, l, x.id, false, id -> belongs(x, id));
    }

    /** The round a question lies in. */
    void round(String id) {
        String r = rounds.of(id);
        if (r != null) {
            rounds.open(r);
        }
    }

    // ------------------------------------------------------------------ the file
    private void share() {
        Path d = ClientFileDialogs.folder(this, "Thư mục trong OneDrive để đặt file gửi khách");
        if (d != null) {
            update(d.resolve(name(false)), true, false);
        }
    }

    private void mail() {
        update(mailed().resolve(name(false)), false, false);
    }

    private Path mailed() {
        return ui.project.store().reportsDir("khach-hang").resolve("gui-khach");
    }

    private String name(boolean each) {
        String p = ProjectStore.safe(ui.project.config().name).replaceAll("\\s+", "_");
        return "HoiDap_" + p + (each ? "_lan" + (state().turn + 1) : "") + ".xlsx";
    }

    /** Null = the file that is there. */
    private Path target(boolean each) {
        return each ? Path.of(state().path).resolveSibling(name(true)) : null;
    }

    private void update(Path to, boolean online, boolean each) {
        Shared s = state();
        Set<String> in = new LinkedHashSet<>();
        Map<String, String> elsewhere = new LinkedHashMap<>();
        for (Line l : board.all) {
            if (l.ask() == null || !Asks.open(l.ask().item())) {
                continue;
            }
            boolean there = l.talk() != null && l.talk().in;
            if (there ? !s.held.contains(l.id()) : on(l)) {
                in.add(l.id());
            } else if (l.say() == Say.ROUND) {
                elsewhere.put(l.id(), l.round());
            }
        }
        ClientUpdate.open(this, desk(), to, online, each, in, elsewhere);
    }

    /** It was written. */
    void written(ClientUpdate.Job j, SharedFile.Written w) {
        later = null;
        String say = "Đã ghi " + w.file().getFileName() + ": " + w.plan().asked() + " câu đang hỏi" + (w.plan().fresh().isEmpty() || !j.back().isEmpty() ? "" : ", " + w.plan().fresh().size() + " câu mới");
        engine.log(say + " (" + w.file() + ")", null);
        ui.toastPane.showUndoToast(say, j.online() ? "Mở file" : "Mở thư mục", () -> Ui.open(ui, j.online() ? w.file() : w.file().getParent()));
        boolean begins = state().turn == 1;
        after();
        if (begins && !java.awt.GraphicsEnvironment.isHeadless()) {
            ClientFileDialogs.how(this);
        }
    }

    /** Waits until nobody writes. */
    void later(ClientUpdate.Job j) {
        later = new Later(j, project);
        fill();
    }

    /** After every reading: is it quiet now? */
    private void resume() {
        if (later != null && later.project == project && !busy) {
            run(later.job, false);
        }
    }

    private void run(ClientUpdate.Job j, boolean anyway) {
        if (busy || !ui.project.ready()) {
            return;
        }
        busy = true;
        controls();
        ClientUpdate.Desk d = desk();
        Object of = project;
        ui.background("client-write", () -> {
            try {
                return new Object[] {d.write(j, anyway, x -> { }, () -> false), null};
            } catch (SharedFile.Busy e) {
                return new Object[] {null, null};
            } catch (IOException | RuntimeException e) {
                return new Object[] {null, DialogFrame.message(e)};
            }
        }, r -> {
            busy = false;
            if (project != of) {
                return;
            }
            if (r[0] != null) {
                written(j, (SharedFile.Written) r[0]);
            } else if (r[1] != null) {
                later = null;
                ui.info("Chưa ghi được file gửi khách: " + r[1]);
                fill();
            } else {
                if (later == null) {
                    later(j);
                }
                if (anyway) {
                    ui.flash("Excel đang giữ file, chưa ghi được");
                }
                fill();
            }
        });
    }

    /** One of the older ones again: what was asked then, with what the client says now. */
    void goBack(Shared.Update u, String asked) {
        if (!ui.confirmDialog("Ghi lại file như lần " + u.turn() + "?\n\nLần đó, " + ClientFileDialogs.when(u.at()) + ", file có " + u.asked() + " câu đang hỏi. Chữ khách đã ghi còn nguyên. Câu thêm sau lần đó sẽ rời file, lần cập nhật tới có thể đưa vào lại.")) {
            return;
        }
        Shared s = state();
        run(new ClientUpdate.Job(null, Set.of(), s.layout, s.lang, !Boolean.FALSE.equals(s.online), s.each, asked), false);
    }

    /** Another folder: the file is written there, the old one stays where it is. */
    void move() {
        Path d = ClientFileDialogs.folder(this, "Thư mục mới cho file gửi khách");
        if (d != null) {
            fill();
            update(d.resolve(state().name), !Boolean.FALSE.equals(state().online), state().each);
        }
    }

    private void find() {
        JFileChooser fc = excel();
        if (fc.showOpenDialog(Ui.ownerWindow(panel)) == JFileChooser.APPROVE_OPTION) {
            adopt(fc.getSelectedFile().toPath());
        }
    }

    private static JFileChooser excel() {
        JFileChooser fc = Ask.fileChooser();
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Excel (.xlsx)", "xlsx"));
        return fc;
    }

    private void adopt(Path p) {
        SharedFile f = file;
        ui.background("client-find", () -> {
            try {
                f.adopt(p);
                return "";
            } catch (IOException | RuntimeException e) {
                return DialogFrame.message(e);
            }
        }, bad -> {
            if (!bad.isEmpty()) {
                ui.info("Không dùng file này được: " + bad);
            } else {
                ui.flash("Từ giờ dùng file " + p.getFileName());
            }
            read();
        });
    }

    void choose() {
        JFileChooser fc = excel();
        if (fc.showOpenDialog(Ui.ownerWindow(panel)) == JFileChooser.APPROVE_OPTION) {
            take(fc.getSelectedFile().toPath());
        }
    }

    private enum What {
        READ, KNOWN, ROUND, TEAM, WRONG
    }

    /** A file the client sent back: a copy of the shared one, or one of a round. */
    void take(Path p) {
        if (!ui.project.ready() || file == null) {
            return;
        }
        ProjectStore store = ui.project.store();
        SharedFile f = file;
        ui.background("client-copy", () -> {
            try {
                String[] tag = Shared.tag(themythofcrawl.excel.Xlsx.readTag(p));
                if (tag == null && (ClientRound.findRound(store, p) != null || !f.made())) {
                    return new Object[] {What.ROUND, null, ""};
                }
                if (tag != null && !tag[0].equals(f.state().id) && f.state().turn == 0) {
                    return new Object[] {What.TEAM, null, ""};
                }
                Shared.Found n = f.copy(p);
                return new Object[] {n == null || n.nothing() ? What.KNOWN : What.READ, n, ""};
            } catch (IOException | RuntimeException e) {
                return new Object[] {What.WRONG, null, DialogFrame.message(e)};
            }
        }, r -> {
            switch ((What) r[0]) {
                case ROUND -> {
                    show(true);
                    rounds.whenReady(() -> rounds.take(p));
                }
                case TEAM -> {
                    if (ui.confirmDialog("Dùng file này làm file chung với khách?\n\nFile do một máy khác trong nhóm tạo. Từ giờ cả nhóm cùng hỏi khách trong một file.")) {
                        adopt(p);
                    }
                }
                case KNOWN -> ui.flash("File này không có gì mới, các câu trong đó đã đọc rồi");
                case WRONG -> ui.info("Chưa đọc được file này: " + r[2]);
                default -> {
                    Shared.Found n = (Shared.Found) r[1];
                    engine.log("Nhận file khách gửi lại: " + p.getFileName() + ", " + n.answers().size() + " câu có chữ mới", null);
                    ui.flash("Đọc xong " + p.getFileName() + ": " + n.answers().size() + " câu có chữ mới");
                    group = Group.NEWS;
                    read();
                    fill();
                    if (board.count(Group.NEWS) == 0) {
                        pick(null);
                    }
                }
            }
        });
    }

    javax.swing.JPopupMenu menu() {
        ClusterMenu m = ClusterMenu.popup();
        int n = made() ? state().updates.size() : 0, r = rounds.count();
        m.cluster(Theme.Cluster.VIEW);
        m.item("Các lần đã cập nhật file...", Icons::clock, n + " lần", () -> ClientFileDialogs.versions(this));
        m.item("Các vòng gửi file riêng", Icons::document, r == 0 ? "chưa có" : r + " vòng", () -> show(true));
        m.item("Chép đường dẫn file trên máy này", (c, s) -> Icons.copy(c), () -> {
            Ui.copyToClipboard(state().path);
            ui.flash("Đã chép đường dẫn trên máy này. Khách cần đường dẫn chia sẻ của OneDrive, không phải đường dẫn này.");
        });
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Đọc lại file ngay", Icons::refresh, this::read);
        m.item("Chọn file khách gửi lại...", Icons::upload, this::choose);
        m.item("Đổi chỗ để file...", Icons::move, this::move);
        return m.menu();
    }

    private final class Dropped extends TransferHandler {
        private static final long serialVersionUID = 1L;

        @Override
        public boolean canImport(TransferSupport s) {
            return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
        }

        @Override
        @SuppressWarnings("unchecked")
        public boolean importData(TransferSupport s) {
            try {
                Collection<java.io.File> l = (Collection<java.io.File>) s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                boolean one = false;
                for (java.io.File f : l) {
                    if (f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx") && Files.isRegularFile(f.toPath())) {
                        ClientPage.this.take(f.toPath());
                        one = true;
                    }
                }
                if (!one) {
                    ui.flash("File khách gửi lại phải là .xlsx");
                }
                return one;
            } catch (java.awt.datatransfer.UnsupportedFlavorException | IOException e) {
                ui.flash("Không đọc được file vừa thả: " + DialogFrame.message(e));
                return false;
            }
        }
    }
}
