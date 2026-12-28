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
import java.awt.datatransfer.DataFlavor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.TransferHandler;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Json;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.ClientRound;
import themythofcrawl.project.Due;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.Questions;
import themythofcrawl.project.RoundAnswers;
import themythofcrawl.project.RoundAnswers.Extra;
import themythofcrawl.project.RoundAnswers.Line;
import themythofcrawl.project.RoundAnswers.Lost;
import themythofcrawl.project.RoundTake;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.PathLine;
import themythofcrawl.ui.kit.ThemedList;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17 "Khách hàng": every round with the client goes through the same four steps, and the main button is always the next one. What the
 * client wrote goes into the project only after somebody has looked at it, and can be taken back. EDT; files are read in the background.
 */
final class RoundsPage {
    /** The page these rounds are shown on. */
    interface Home {
        /** Brings the rounds to the front. */
        void rounds();

        void words(String text);

        /** Shows or hides one of the buttons in the bar of the page. */
        void tool(Component c, boolean on);

        /** The question is asked in the shared file. */
        boolean asked(String id);

        /** The rounds were read. */
        void read();
    }

    private static final String KEY = "tmoc.client.";
    private static final int WATCH_MS = 60_000;
    private static final String DRAFT = "nhap.json";

    /** {@code round} null = the next one, still being put together. */
    record Item(RoundAnswers round, int number) {
        String title() {
            return round == null ? "Vòng " + number : round.title();
        }

        String key() {
            return round == null ? "" : round.name();
        }
    }

    private record Undo(RoundTake.Done done, Object project) {
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final BarButton undo = new BarButton("Hoàn tác").glyph((c, s) -> Icons.undo(c, s));
    final BarButton anew = new BarButton("Vòng mới...").glyph((c, s) -> Icons.plus(c, s));
    final BarButton main = new BarButton("Duyệt và tạo file...").look(BarButton.Look.SOLID, t -> t.accent);
    final BarButton actions = new BarButton("Thao tác");
    final BarButton choose = new BarButton("Chọn file khách gửi lại...").glyph((c, s) -> Icons.folder(c, s));
    final BarButton folder = new BarButton("Mở thư mục").glyph((c, s) -> Icons.folder(c, s));
    final DefaultListModel<Item> model = new DefaultListModel<>();
    final ThemedList<Item> list = new ThemedList<>(model);
    final Steps steps = new Steps();
    final TickTable<Object> table;
    final EmptyState empty = new EmptyState(t -> Icons.chat(t.muted, 28), " ", " ");
    final JButton emptyMain = Ui.secondaryBtn("Viết câu hỏi", null, this::emptyAction);
    private Runnable emptyRun = () -> { };
    private final PathLine fileSays = new PathLine().whole();
    private final javax.swing.JLabel odd = new javax.swing.JLabel();
    private final JPanel oddBox;
    private final OneRow fileRow = new OneRow(Theme.BAR_PAGE);
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    private final JSplitPane split;
    private final Timer timer = new Timer(WATCH_MS, e -> watch());

    private final MainPanel ui;
    private final Engine engine;
    private final Deque<Undo> undos = new ArrayDeque<>();
    /** By name of the round: what its files looked like, and what was read from them. */
    private final Map<String, String> signs = new HashMap<>();
    private final Map<String, RoundAnswers> read = new HashMap<>();
    /** Said by the user: which question an answer belongs to. */
    private final Map<Lost, String> matched = new LinkedHashMap<>();
    private final Set<Object> known = new HashSet<>();
    private final Set<String> off = new HashSet<>();
    private Questions questions = Questions.of(List.of(), null, "", 0);
    private Object project;
    private String open = "";
    private boolean stale = true, reading, again, filling, first = true, draft;
    private int divided;

    private final Home home;

    RoundsPage(MainPanel ui, Home home) {
        this.ui = ui;
        this.home = home;
        engine = ui.engine;
        table = new TickTable<Object>("Câu hỏi của vòng", new String[] {"Câu", "Câu hỏi", "Khách trả lời", "Sau khi nhận"}, new int[] {86, 380, 380, 230}, this::ticked)
                .tall(6, 44, this::link);
        table.table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        undo.setToolTipText("Lấy lại việc vừa làm trên trang này (Ctrl+Z)");
        undo.addActionListener(Ui.safe(e -> undo()));
        anew.setToolTipText("Chọn câu cho lần gửi tiếp theo");
        anew.addActionListener(Ui.safe(e -> prepare()));
        main.addActionListener(Ui.safe(e -> main()));
        actions.opens(this::menu);
        choose.setToolTipText("File khách gửi qua mail hay chat, hoặc kéo file thả vào trang này");
        choose.addActionListener(Ui.safe(e -> choose()));
        folder.addActionListener(Ui.safe(e -> openFolder()));

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.rowHeight(Theme.current().scaled(58));
        list.setCellRenderer(new RoundLine());
        list.getAccessibleContext().setAccessibleName("Các vòng gửi khách");
        list.addListSelectionListener(e -> {
            Item i = list.getSelectedValue();
            if (!filling && !e.getValueIsAdjusting() && i != null) {
                open = i.key();
                matched.clear();
                fill();
            }
        });
        JScrollPane rounds = MainPanel.scroll(list);
        rounds.setBorder(BorderFactory.createEmptyBorder());
        rounds.setMinimumSize(new Dimension(Theme.current().scaled(200), 0));

        JPanel right = new JPanel(new BorderLayout());
        right.setMinimumSize(new Dimension(Theme.current().scaled(360), 0));
        OneRow stepRow = new OneRow(Theme.BAR_PAGE);
        stepRow.left(steps).right(actions);
        fileRow.left(fileSays).right(folder, choose);
        fileRow.squeeze("folder", folder, choose);
        oddBox = SidePane.bar(odd, t -> t.warning.fill());
        JPanel north = new JPanel(new BorderLayout());
        north.add(ListPage.framed(stepRow, t -> t.surface), BorderLayout.NORTH);
        north.add(ListPage.framed(fileRow, t -> t.surface), BorderLayout.CENTER);
        north.add(oddBox, BorderLayout.SOUTH);
        right.add(north, BorderLayout.NORTH);
        JScrollPane lines = MainPanel.scroll(table.table);
        lines.setBorder(BorderFactory.createEmptyBorder());
        middle.add(lines, "table");
        middle.add(centred(empty, emptyMain), "empty");
        right.add(middle, BorderLayout.CENTER);
        split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, rounds, right);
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
        TransferHandler drop = new Dropped();
        for (JComponent c : new JComponent[] {panel, list, table.table}) {
            c.setTransferHandler(drop);
        }
        panel.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("ctrl Z"), "client.undo");
        panel.getActionMap().put("client.undo", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                Ui.runSafe(panel, RoundsPage.this::undo);
            }
        });
        panel.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && panel.isShowing()) {
                read();
            }
        });
        ui.project.addListener(() -> {
            stale = true;
            if (panel.isShowing()) {
                read();
            }
        });
        if (!java.awt.GraphicsEnvironment.isHeadless()) {
            timer.start();
        }
        fill();
    }

    static JPanel centred(EmptyState empty, JButton main) {
        JPanel box = new JPanel(new GridBagLayout());
        JPanel stack = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        stack.setOpaque(false);
        stack.add(empty, BorderLayout.CENTER);
        JPanel cta = Ui.flow(FlowLayout.CENTER, main);
        cta.setOpaque(false);
        stack.add(cta, BorderLayout.SOUTH);
        box.add(stack);
        return box;
    }

    /** Unloading. */
    void stop() {
        timer.stop();
    }

    Component[] tools() {
        return new Component[] {undo, anew, main};
    }

    private void divide() {
        int w = split.getWidth();
        if (w <= 0) {
            return;
        }
        Theme t = Theme.current();
        String own = ui.uiPrefs.get(KEY + "w");
        int want = t.scaled(own != null && own.matches("\\d{2,5}") ? Integer.parseInt(own) : 300);
        divided = 0;
        split.setDividerLocation(Math.max(t.scaled(200), Math.min(want, w * 45 / 100)));
        divided = w;
    }

    // ------------------------------------------------------------------ reading
    void reload() {
        project = null;
        stale = true;
        if (panel.isShowing()) {
            read();
        }
    }

    private record Got(List<Path> rounds, Map<String, String> signs, Map<String, RoundAnswers> read, Set<String> off) {
    }

    private static String sign(Path round) {
        StringBuilder sb = new StringBuilder(ClientRound.signature(round));
        for (String f : new String[] {"vong.json", "da-nhan.json"}) {
            try {
                Path p = round.resolve(f);
                sb.append('|').append(Files.exists(p) ? Files.getLastModifiedTime(p).toMillis() + ":" + Files.size(p) : "");
            } catch (java.io.IOException e) {
                sb.append('|');
            }
        }
        return sb.toString();
    }

    /** Only the rounds whose files changed are read again. */
    private Got look(ProjectStore store, Map<String, String> had) {
        List<Path> l = store.rounds();
        Map<String, String> s = new HashMap<>();
        Map<String, RoundAnswers> r = new HashMap<>();
        for (Path p : l) {
            String n = p.getFileName().toString(), now = sign(p);
            s.put(n, now);
            if (!now.equals(had.get(n))) {
                r.put(n, RoundAnswers.read(p, store.config(), null));
            }
        }
        Set<String> no = new HashSet<>();
        Path f = store.dir().resolve("bao-cao").resolve("khach-hang").resolve(DRAFT);
        try {
            if (Files.isRegularFile(f)) {
                Json.list(Json.parseObject(Files.readString(f, StandardCharsets.UTF_8)), "off").forEach(x -> no.add(String.valueOf(x)));
            }
        } catch (java.io.IOException | RuntimeException e) {
            // everything is ticked then
        }
        return new Got(l, s, r, no);
    }

    void read() {
        ProjectStore store = ui.project.ready() ? ui.project.store() : null;
        if (store != project) {
            project = store;
            signs.clear();
            read.clear();
            undos.clear();
            matched.clear();
            known.clear();
            off.clear();
            open = "";
            draft = false;
            first = true;
        }
        stale = false;
        if (store == null) {
            later.clear();
            fill();
            return;
        }
        if (reading) {
            again = true;
            return;
        }
        reading = true;
        Map<String, String> had = new HashMap<>(signs);
        boolean start = first;
        ui.background("client-rounds", () -> look(store, had), g -> {
            reading = false;
            if (project != store) {
                read();
                return;
            }
            told(g, start);
            signs.clear();
            signs.putAll(g.signs);
            read.keySet().retainAll(g.signs.keySet());
            read.putAll(g.read);
            if (start) {
                off.addAll(g.off);
            }
            first = false;
            adopt();
            fill();
            if (again) {
                again = false;
                read();
            } else {
                home.read();
                List<Runnable> now = List.copyOf(later);
                later.clear();
                now.forEach(Runnable::run);
            }
        });
    }

    /** Every minute: did the client write something? Also while another page is open. */
    void watch() {
        if (ui.project.ready() && !reading) {
            read();
        }
    }

    private void told(Got g, boolean start) {
        for (Map.Entry<String, RoundAnswers> e : g.read.entrySet()) {
            RoundAnswers was = read.get(e.getKey()), now = e.getValue();
            if (!start && was != null && now.waiting() > was.waiting()) {
                String s = "Khách vừa trả lời " + now.title().toLowerCase(java.util.Locale.ROOT) + ": " + now.waiting() + " mục chờ nhận";
                engine.log(s + " (" + now.file.getFileName() + ")", null);
                ui.toastPane.showUndoToast(s, "Xem", () -> open(now.name()));
            }
        }
    }

    /** The file may have been sent from another workspace of this project: questions of this one that went with it wait as well. */
    private void adopt() {
        for (RoundAnswers r : read.values()) {
            if (r.sentAt > 0 && r.step() != RoundAnswers.Step.DONE) {
                for (Line l : r.lines) {
                    Engine.QaRow q = l.taken() ? null : row(l.id());
                    if (q != null && q.item().status() == QaItem.Status.OPEN && q.item().answer().isEmpty() && q.item().updatedAtMs() < r.sentAt) {
                        engine.keepQa(q.group(), q.item().withStatus(QaItem.Status.SENT));
                    }
                }
            }
        }
    }

    private Engine.QaRow row(String id) {
        return engine.qaRows().stream().filter(r -> r.item().id().equals(id)).findFirst().orElse(null);
    }

    // ------------------------------------------------------------------ showing
    private List<RoundAnswers> rounds() {
        return read.values().stream().sorted(java.util.Comparator.comparingInt((RoundAnswers r) -> r.number).thenComparing(RoundAnswers::name).reversed()).toList();
    }

    /** The page "Xuất file" shows what can go out as well: it is read without this page being open. */
    void wake() {
        if ((first || stale) && !reading) {
            read();
        } else {
            questions = ui.qaPage.latest();
        }
    }

    /** The number the next file gets, as far as it is known here. */
    int next() {
        return read.values().stream().mapToInt(r -> r.number).max().orElse(0) + 1;
    }

    /** What has gone out before is known. */
    boolean ready() {
        return project != null && !first && !stale && !reading;
    }

    /** V_16.23: now, or as soon as it is known what has gone out before. */
    void whenReady(Runnable then) {
        if (ready()) {
            then.run();
            return;
        }
        later.add(then);
        wake();
    }

    private final List<Runnable> later = new ArrayList<>();

    int count() {
        return read.size();
    }

    /** The questions as they are now. */
    void latest() {
        questions = ui.qaPage.latest();
    }

    /** Questions that wait for an answer in a file of their own: which one. */
    Map<String, String> asked() {
        Map<String, String> m = new LinkedHashMap<>();
        for (RoundAnswers r : rounds()) {
            if (r.step() != RoundAnswers.Step.DONE) {
                r.lines.stream().filter(l -> !l.taken()).forEach(l -> m.putIfAbsent(l.id(), r.title()));
            }
        }
        return m;
    }

    /** The file of its own a question waits in, null = none. */
    String of(String id) {
        return rounds().stream().filter(r -> r.step() != RoundAnswers.Step.DONE && r.lines.stream().anyMatch(l -> l.id().equals(id) && !l.taken())).map(RoundAnswers::name).findFirst().orElse(null);
    }

    /** What came back in a file of its own and nobody has taken yet, by the name of the round. */
    Map<String, String> waiting() {
        Map<String, String> m = new LinkedHashMap<>();
        for (RoundAnswers r : rounds()) {
            if (r.step() == RoundAnswers.Step.ANSWERS && r.waiting() > 0) {
                m.put(r.name(), r.title() + " còn " + r.waiting() + " mục khách trả lời chưa nhận.");
            }
        }
        return m;
    }

    /** Questions that may go out now: not in a round that is still open, unless they were asked again since. */
    List<Questions.Ask> candidates() {
        Set<String> out = new HashSet<>();
        for (RoundAnswers r : read.values()) {
            if (r.step() != RoundAnswers.Step.DONE) {
                r.lines.stream().filter(l -> !l.taken()).forEach(l -> out.add(l.id()));
            }
        }
        return questions.toSend().stream().filter(a -> !out.contains(a.item().id()) && !home.asked(a.item().id())).toList();
    }

    void fill() {
        questions = ui.qaPage.latest();
        List<RoundAnswers> l = rounds();
        int next = next();
        List<Item> items = new ArrayList<>();
        if (project != null && !first && (draft || !candidates().isEmpty())) {
            items.add(new Item(null, next));
        }
        l.forEach(r -> items.add(new Item(r, r.number)));
        filling = true;
        model.clear();
        items.forEach(model::addElement);
        int at = -1;
        for (int i = 0; i < items.size(); i++) {
            at = at < 0 && items.get(i).key().equals(open) ? i : at;
        }
        if (at < 0 && !items.isEmpty()) {                     // the one where something is to be done
            for (int i = 0; i < items.size(); i++) {
                at = at < 0 && items.get(i).round != null && items.get(i).round.step() == RoundAnswers.Step.ANSWERS ? i : at;
            }
            at = Math.max(0, at);
            open = items.get(at).key();
        }
        if (at >= 0) {
            list.setSelectedIndex(at);
        }
        filling = false;
        show(at < 0 ? null : items.get(at));
        if (ui.exportPage != null) {
            ui.exportPage.asked();
        }
    }

    Item shown() {
        return list.getSelectedValue();
    }

    private void show(Item i) {
        steps.of(i);
        List<TickTable.Row<Object>> rows = i == null ? List.of() : i.round == null ? draftRows() : roundRows(i.round);
        Set<Object> on = new LinkedHashSet<>(table.ticked());
        for (TickTable.Row<Object> r : rows) {
            boolean isNew = known.add(r.key());
            if (!r.can()) {
                on.remove(r.key());
            } else if (i.round == null) {
                if (off.contains(((Questions.Ask) r.key()).item().id())) {
                    on.remove(r.key());
                } else {
                    on.add(r.key());
                }
            } else if (isNew && !(r.key() instanceof Line x && x.say() == RoundAnswers.Say.ASKS_BACK)) {
                on.add(r.key());
            }
        }
        filling = true;
        table.show(rows);
        table.tick(on);
        filling = false;
        head(i);
        controls();
        blank(i, rows.isEmpty());
        words(i);
    }

    private void head(Item i) {
        RoundAnswers r = i == null ? null : i.round;
        String name = r == null || r.file == null ? "" : r.file.getFileName().toString();
        fileRow.getParent().setVisible(r != null);
        if (r != null) {
            fileSays.before("File: ");
            fileSays.path(name.isEmpty() ? "không còn" : name);
            fileSays.setToolTipText(r.file == null ? null : r.file.toString());
        }
        folder.setToolTipText(r != null && r.step() == RoundAnswers.Step.MADE ? "Thư mục có file để gửi khách" : "Thư mục của vòng này");
        odd.setText(r == null ? "" : !r.wrong.isEmpty() ? r.wrong : r.lost.stream().anyMatch(x -> !x.taken() && !matched.containsKey(x))
                ? r.lost.stream().filter(x -> !x.taken() && !matched.containsKey(x)).count() + " câu trả lời không rõ của câu nào. Bấm \"Chọn câu\" ở dòng đỏ." : "");
        oddBox.setVisible(!odd.getText().isEmpty());
    }

    private String numbered(String id, int inFile, String code) {
        Questions.Ask a = questions.byId(id);
        int n = a != null && a.no() > 0 ? a.no() : inFile;
        return n > 0 ? "Câu " + n : code;
    }

    private List<TickTable.Row<Object>> draftRows() {
        List<TickTable.Row<Object>> out = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (Questions.Ask a : candidates()) {
            QaItem q = a.item();
            List<String> about = new ArrayList<>(List.of(a.method() + " " + a.path()));
            if (!q.imgs().isEmpty()) {
                about.add(q.imgs().size() + " ảnh");
            }
            if (!a.member().isEmpty()) {
                about.add("của " + a.member());
            }
            out.add(new TickTable.Row<>(a, true, List.of(TickTable.Cell.of(a.title()), TickTable.Cell.of(q.question()), TickTable.Cell.in(String.join(", ", about), t -> t.neutral),
                    TickTable.Cell.in(q.due().isEmpty() ? "chưa đặt hạn" : (a.over(today) ? "quá hạn " : "hạn ") + Due.brief(q.due(), today), a.over(today) ? t -> t.danger : t -> t.neutral)
                            .link("Sửa")), t -> t.send));
        }
        return out;
    }

    private List<TickTable.Row<Object>> roundRows(RoundAnswers r) {
        List<TickTable.Row<Object>> out = new ArrayList<>();
        for (Lost l : r.lost) {
            if (l.taken()) {
                continue;
            }
            String to = matched.get(l);
            TickTable.Cell how = to != null ? TickTable.Cell.chip("Vào " + numbered(to, 0, "câu đã chọn"), t -> t.success).link("Đổi")
                    : TickTable.Cell.chip("Không rõ câu nào", t -> t.danger).link("Chọn câu");
            out.add(new TickTable.Row<>(l, to != null, List.of(TickTable.Cell.of("Dòng " + l.row()), TickTable.Cell.of(l.question().isEmpty() ? "Không có câu hỏi ở dòng này, sheet " + l.sheet()
                    : l.question()), TickTable.Cell.of(l.answer()), how), to != null ? t -> t.success : t -> t.danger));
        }
        for (int part = 0; part < 3; part++) {
            for (Line l : r.lines) {
                if (part == (l.waits() ? 0 : l.taken() ? 1 : 2)) {
                    out.add(line(l));
                }
            }
        }
        for (Extra e : r.extras) {
            out.add(extra(e));
        }
        return out;
    }

    private TickTable.Row<Object> line(Line l) {
        Questions.Ask a = questions.byId(l.id());
        boolean back = l.say() == RoundAnswers.Say.ASKS_BACK;
        TickTable.Cell how;
        Function<Theme, Theme.Token> edge = t -> t.neutral;
        if (l.taken()) {
            how = TickTable.Cell.in("Đã nhận", t -> t.neutral);
            edge = t -> t.success;
        } else if (l.waits() && a == null) {
            how = TickTable.Cell.chip("Câu này đã xóa", t -> t.danger);
        } else if (back) {
            how = TickTable.Cell.chip("Khách hỏi lại", t -> t.warning).link(a.mine() ? "Hỏi tiếp" : "");
            edge = t -> t.warning;
        } else if (l.waits()) {
            how = TickTable.Cell.chip("Đã trả lời", t -> t.success);
            edge = t -> t.success;
        } else {
            how = TickTable.Cell.in(switch (l.say()) {
                case SAME -> "Có trả lời từ trước";
                case ERASED -> "Khách xóa, giữ câu cũ";
                default -> "Để vòng sau";
            }, t -> t.neutral);
        }
        String said = l.answer().isEmpty() ? l.before().isEmpty() ? "Khách chưa trả lời" : l.before() : l.answer();
        return new TickTable.Row<>(l, l.waits() && a != null, List.of(TickTable.Cell.of(numbered(l.id(), l.no(), l.code())), TickTable.Cell.of(l.question()),
                l.waits() || l.taken() ? TickTable.Cell.of(said) : TickTable.Cell.in(said, t -> t.neutral), how), edge);
    }

    private TickTable.Row<Object> extra(Extra e) {
        ClientRound.Change c = e.change();
        ProjectData.Row r = c.target().isEmpty() || ui.project.seen() == null ? null : ui.project.seen().row(c.target());
        Questions.Ask a = questions.byId(c.target());
        String where = r != null ? r.method + " " + r.path : a != null ? a.title() + ": " + a.item().question() : "Sheet " + c.sheet();
        String kind = switch (c.kind()) {
            case MARK -> "Trạng thái";
            case NOTE -> "Ghi chú";
            case IMAGE -> "Ảnh";
            case NEW_ROW -> "Dòng thêm";
            case DELETED_ROW -> "Dòng bị xóa";
            default -> "Ô khác";
        };
        String after = switch (c.kind()) {
            case MARK -> ui.project.config().accountDisplay(c.letter()) + ": " + say(c.before()) + " thành " + say(c.after());
            case NOTE -> c.after().isEmpty() ? "Xóa ghi chú: " + c.before() : c.after();
            case IMAGE -> "Khách dán một ảnh, " + Math.max(1, c.image().length / 1024) + " KB";
            case NEW_ROW -> c.after();
            case DELETED_ROW -> "Khách xóa dòng này, dự án vẫn giữ";
            default -> c.column() + ": \"" + c.before() + "\" thành \"" + c.after() + "\"";
        };
        TickTable.Cell how = !e.can() ? TickTable.Cell.in("Chỉ để xem", t -> t.neutral) : e.taken() ? TickTable.Cell.in("Đã nhận", t -> t.neutral)
                : TickTable.Cell.in("Ghi vào dự án", t -> t.success);
        return new TickTable.Row<>(e, e.can() && !e.taken(), List.of(TickTable.Cell.in(kind, t -> t.neutral), TickTable.Cell.of(where), TickTable.Cell.of(after),
                c.kind() == ClientRound.Kind.IMAGE ? how.link("Xem ảnh") : how), t -> t.accent);
    }

    private static String say(String word) {
        AccStatus s = AccStatus.parse(word);
        return s == null ? word.isEmpty() ? "trống" : "\"" + word + "\"" : s.say;
    }

    private void ticked() {
        if (filling) {
            return;
        }
        Item i = shown();
        if (i != null && i.round == null) {
            Set<Object> on = table.ticked();
            Set<String> no = new HashSet<>();
            for (TickTable.Row<Object> r : table.rows()) {
                if (!on.contains(r.key())) {
                    no.add(((Questions.Ask) r.key()).item().id());
                }
            }
            if (!no.equals(off)) {
                off.clear();
                off.addAll(no);
                keepDraft();
            }
        }
        controls();
    }

    private void keepDraft() {
        ProjectStore store = ui.project.store();
        List<String> no = List.copyOf(off);
        ui.background("client-draft", () -> {
            ProjectStore.write(store.reportsDir("khach-hang").resolve(DRAFT), Json.pretty(Map.of("off", no)).getBytes(StandardCharsets.UTF_8));
            return "";
        }, x -> { });
    }

    private List<Object> chosen() {
        Set<Object> on = table.ticked();
        return table.rows().stream().filter(r -> r.can() && on.contains(r.key())).map(TickTable.Row::key).toList();
    }

    private void controls() {
        Item i = shown();
        int n = chosen().size();
        boolean show = i != null;
        String text = "";
        java.util.function.BiFunction<java.awt.Color, Integer, javax.swing.Icon> glyph = Icons::check;
        boolean can = true;
        if (i == null) {
            can = false;
        } else if (i.round == null) {
            text = n > 0 ? "Duyệt và tạo file " + n + " câu..." : "Duyệt và tạo file...";
            glyph = Icons::document;
            can = n > 0;
        } else {
            switch (i.round.step()) {
                case MADE -> {
                    text = "Đánh dấu đã gửi";
                    glyph = Icons::send;
                }
                case SENT -> {
                    text = "Đọc lại file khách";
                    glyph = Icons::refresh;
                }
                case ANSWERS -> {
                    boolean only = chosen().stream().allMatch(x -> x instanceof Line || x instanceof Lost);
                    text = n > 0 ? "Nhận " + n + (only ? " câu" : " mục") + " đã chọn" : "Nhận câu đã chọn";
                    can = n > 0;
                }
                default -> show = false;
            }
        }
        main.glyph(glyph);
        main.setText(text);
        home.tool(main, show);
        main.setEnabled(can && !busy);
        undo.setEnabled(!undos.isEmpty() && !busy);
        anew.setEnabled(ui.project.ready());
        actions.setVisible(i != null && i.round != null);
        choose.setVisible(i != null && i.round != null && i.round.step() != RoundAnswers.Step.MADE);
    }

    private void words(Item i) {
        if (i == null) {
            home.words("");
        } else if (i.round == null) {
            home.words(i.title() + ": " + table.rows().size() + " câu có thể gửi, đang chọn " + chosen().size());
        } else {
            int n = i.round.answered(), all = i.round.lines.size();
            home.words(i.title() + ": " + n + " câu có trả lời, " + (all - n) + " câu chưa. Tự kiểm file khách mỗi phút.");
        }
    }

    private void blank(Item i, boolean none) {
        cards.show(middle, none ? "empty" : "table");
        if (!none) {
            return;
        }
        if (project == null) {
            say("Workspace này chưa nằm trên đĩa", "File gửi khách cần một workspace đã lưu.", "Mở cài đặt lưu...", () -> SaveHoldDialog.open(ui));
        } else if (first) {
            say("Đang đọc các vòng", "", null, null);
        } else if (i != null && i.round != null) {
            say("Vòng này không có câu hỏi nào", i.round.wrong.isEmpty() ? "File gửi khách của vòng này không có sheet hỏi đáp." : i.round.wrong, "Mở thư mục", this::openFolder);
        } else {
            say("Không có câu nào để gửi trong file riêng", "Câu đang nằm trong file dùng chung thì không cần gửi thêm file. Muốn hỏi thêm thì viết ở trang Hỏi đáp.", "Viết câu hỏi", () -> ui.selectTab(ui.qaPage.panel));
        }
    }

    private void say(String title, String text, String button, Runnable run) {
        empty.setMessage(title, text);
        emptyMain.setVisible(button != null);
        emptyMain.setText(button == null ? "" : button);
        emptyRun = run == null ? () -> { } : run;
    }

    private void emptyAction() {
        emptyRun.run();
    }

    // ------------------------------------------------------------------ doing
    private boolean busy;

    /** "Vòng mới...", also from the page Hỏi đáp. */
    void prepare() {
        home.rounds();
        draft = true;
        open = "";
        if (first || stale) {
            read();
        }
        fill();
    }

    void open(String round) {
        home.rounds();
        open = round;
        fill();
    }

    private void main() {
        Item i = shown();
        if (i == null || busy) {
            return;
        }
        if (i.round == null) {
            make();
            return;
        }
        switch (i.round.step()) {
            case MADE -> sent(i.round);
            case SENT -> {
                signs.remove(i.round.name());
                int before = i.round.waiting();
                read();
                ui.background("client-look", () -> "", x -> SwingUtilities.invokeLater(() -> {
                    RoundAnswers now = read.get(i.round.name());
                    if (!reading && now != null && now.waiting() == before) {
                        ui.flash("Khách chưa viết gì thêm vào file");
                    }
                }));
            }
            case ANSWERS -> take(i.round);
            default -> { }
        }
    }

    /** The questions of the open workspace, for steps that run in the background. */
    /** Runs a step, keeps the way back, shows what is there now. */
    private void run(String name, String say, Supplier<RoundTake.Done> work) {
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
        read();
        fill();
    }

    private void sent(RoundAnswers r) {
        List<String> ids = r.lines.stream().map(Line::id).toList();
        run("client-sent", r.title() + ": đã ghi là gửi hôm nay", () -> RoundTake.sent(r.round, ids, System.currentTimeMillis(), new QaLocal(ui)));
    }

    private void take(RoundAnswers r) {
        List<Line> lines = new ArrayList<>();
        List<Extra> extras = new ArrayList<>();
        Map<Lost, String> lost = new LinkedHashMap<>();
        for (Object o : chosen()) {
            if (o instanceof Line l) {
                lines.add(l);
            } else if (o instanceof Extra e) {
                extras.add(e);
            } else if (o instanceof Lost l && matched.containsKey(l)) {
                lost.put(l, matched.get(l));
            }
        }
        int n = lines.size() + extras.size() + lost.size();
        if (n == 0) {
            return;
        }
        ProjectStore store = ui.project.store();
        String me = ui.project.me();
        run("client-take", "Đã nhận " + n + (extras.isEmpty() ? " câu trả lời" : " mục của khách"), () -> RoundTake.take(store, r, lines, lost, extras, me, new QaLocal(ui)));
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
        ui.background("client-undo", () -> RoundTake.undo(store, u.done, me, new QaLocal(ui)), left -> {
            busy = false;
            ui.flash("Đã hoàn tác: " + u.done.what + (left > 0 ? ". " + left + " mục đã đổi từ lúc đó nên giữ nguyên" : ""));
            after();
        });
    }

    /** What stands behind a row and is clicked: "Hỏi tiếp", "Chọn câu", "Xem ảnh", "Sửa". */
    void link(Object k) {
        Item i = shown();
        if (i == null || busy) {
            return;
        }
        if (k instanceof Questions.Ask a) {
            ui.qaPage.open(a.item().id());
        } else if (k instanceof Lost l) {
            ClientDialogs.which(ui, this, i.round, l, matched.get(l), id -> {
                known.remove(l);
                if (id == null) {
                    matched.remove(l);
                } else {
                    matched.put(l, id);
                }
                fill();
            });
        } else if (k instanceof Line l && l.say() == RoundAnswers.Say.ASKS_BACK && !l.taken()) {
            ClientDialogs.askAgain(ui, numbered(l.id(), l.no(), l.code()) + ": khách hỏi lại", l.id(), l.question(), l.answer(), false, reply -> {
                String me = ui.project.me();
                run("client-ask", "Đã đưa " + numbered(l.id(), l.no(), l.code()).toLowerCase(java.util.Locale.ROOT) + " vào vòng sau",
                        () -> RoundTake.askAgain(i.round, l, reply, me, new QaLocal(ui)));
            });
        } else if (k instanceof Extra e && e.change().image() != null) {
            ClientDialogs.picture(ui, e.change().image());
        }
    }

    String said(RoundAnswers.Line l) {
        return numbered(l.id(), l.no(), l.code()) + ": " + l.question();
    }

    /** A file for the client was made: its round is shown, what comes next is to send it. */
    void made(String round) {
        home.rounds();
        draft = false;
        open = round;
        after();
    }

    private void make() {
        List<Questions.Ask> l = new ArrayList<>();
        for (Object o : chosen()) {
            l.add((Questions.Ask) o);
        }
        if (!l.isEmpty()) {
            ui.exportPage.ask(l);
        }
    }

    // ------------------------------------------------------------------ files
    private void openFolder() {
        Item i = shown();
        if (i != null && i.round != null) {
            boolean made = i.round.step() == RoundAnswers.Step.MADE;
            Ui.open(ui, made ? i.round.round.resolve(ClientRound.SHARED) : i.round.round);
        } else if (ui.project.ready()) {
            Ui.open(ui, ui.project.store().reportsDir("khach-hang"));
        }
    }

    javax.swing.JPopupMenu menu() {
        ClusterMenu m = ClusterMenu.popup();
        RoundAnswers r = shown() == null ? null : shown().round;
        if (r == null) {
            return m.menu();
        }
        boolean done = r.closedAt > 0;
        m.cluster(Theme.Cluster.VIEW);
        m.item("Mở file đã gửi", Icons::excel, () -> file(r, false));
        m.item("Mở file khách gửi lại", Icons::excel, r.cameBack ? null : "chưa có", () -> file(r, true));
        m.item("Mở thư mục của vòng", Icons::folder, () -> Ui.open(ui, r.round));
        m.item("Chép đường dẫn file gửi khách", (c, s) -> Icons.copy(c), () -> path(r));
        m.item("Cách gửi file cho khách...", Icons::info, () -> ClientDialogs.how(ui, r));
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Chọn file khách gửi lại...", Icons::upload, this::choose);
        if (r.step() == RoundAnswers.Step.MADE) {
            m.item("Đánh dấu đã gửi", Icons::send, () -> sent(r));
        }
        if (done) {
            m.item("Mở lại vòng này", Icons::undo, () -> run("client-reopen", "Đã mở lại " + r.title().toLowerCase(java.util.Locale.ROOT), () -> RoundTake.reopen(r)));
        } else if (r.step() != RoundAnswers.Step.DONE) {
            m.item("Kết thúc vòng này", Icons::check, () -> close(r));
        }
        return m.menu();
    }

    /** Questions nobody has answered may go out again, unless another open round has them as well. */
    private void close(RoundAnswers r) {
        Set<String> elsewhere = new HashSet<>();
        read.values().stream().filter(x -> x != r && x.step() != RoundAnswers.Step.DONE).forEach(x -> x.lines.forEach(l -> elsewhere.add(l.id())));
        List<String> free = r.lines.stream().filter(l -> !l.taken() && !elsewhere.contains(l.id())).map(Line::id).toList();
        int waits = r.waiting();
        if (waits > 0 && !ui.confirmDialog(r.title() + " còn " + waits + " mục khách viết mà bạn chưa nhận.\nKết thúc vòng thì các mục đó không được nhắc nữa.\n\nKết thúc vòng này?")) {
            return;
        }
        run("client-close", "Đã kết thúc " + r.title().toLowerCase(java.util.Locale.ROOT) + (free.isEmpty() ? "" : ", " + free.size() + " câu để vòng sau"),
                () -> RoundTake.close(r, free, new QaLocal(ui)));
    }

    private void file(RoundAnswers r, boolean back) {
        ui.background("client-open", () -> {
            Path p = back ? r.file : ClientRound.sharedFile(r.round);
            return java.util.Optional.ofNullable(p == null ? null : p);
        }, p -> p.ifPresentOrElse(f -> Ui.open(ui, f), () -> ui.flash("Không còn file này")));
    }

    private void path(RoundAnswers r) {
        ui.background("client-open", () -> java.util.Optional.ofNullable(ClientRound.sharedFile(r.round)), p -> p.ifPresentOrElse(f -> {
            Ui.copyToClipboard(f.toAbsolutePath().toString());
            ui.flash("Đã chép đường dẫn " + f.getFileName());
        }, () -> ui.flash("Không còn file này")));
    }

    private void choose() {
        JFileChooser fc = Ask.fileChooser();
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Excel (.xlsx)", "xlsx"));
        if (fc.showOpenDialog(Ui.ownerWindow(panel)) == JFileChooser.APPROVE_OPTION) {
            take(fc.getSelectedFile().toPath());
        }
    }

    /** A file the client sent back: it belongs to the round that is written inside it, else to the one the user says. */
    void take(Path file) {
        if (!ui.project.ready()) {
            return;
        }
        ProjectStore store = ui.project.store();
        ui.background("client-file", () -> {
            Path r = ClientRound.findRound(store, file);
            return new Object[] {r, r == null && themythofcrawl.excel.Xlsx.readTag(file).startsWith(ClientRound.TAG_PREFIX)};
        }, x -> {
            Path r = (Path) x[0];
            Item i = shown();
            if (r != null) {
                keep(r, file);
            } else if (i == null || i.round == null) {
                ui.info("Không thấy trong file này là của vòng nào.\nChọn vòng ở danh sách bên trái rồi chọn lại file.");
            } else if (ui.confirmDialog((Boolean.TRUE.equals(x[1]) ? "File này là của một dự án khác, hoặc của vòng không còn ở máy này." : "Không thấy trong file này là của vòng nào.")
                    + "\n\nĐọc file này cho " + i.round.title().toLowerCase(java.util.Locale.ROOT) + "?")) {
                keep(i.round.round, file);
            }
        });
    }

    private void keep(Path round, Path file) {
        ui.background("client-file", () -> {
            try {
                Path kept = ClientRound.keepReturned(round, file);
                engine.log("Nhận file khách gửi lại cho " + round.getFileName() + ": " + kept.getFileName(), null);
                return "";
            } catch (java.io.IOException e) {
                return DialogFrame.message(e);
            }
        }, bad -> {
            if (!bad.isEmpty()) {
                ui.info("Không chép được file vào dự án: " + bad);
                return;
            }
            open = round.getFileName().toString();
            matched.clear();
            read();
            fill();
        });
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
                for (java.io.File f : l) {
                    if (f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx")) {
                        RoundsPage.this.take(f.toPath());
                        return true;
                    }
                }
                ui.flash("File khách gửi lại phải là .xlsx");
            } catch (java.awt.datatransfer.UnsupportedFlavorException | java.io.IOException e) {
                ui.flash("Không đọc được file vừa thả: " + DialogFrame.message(e));
            }
            return false;
        }
    }

    // ------------------------------------------------------------------ drawing
    private static Function<Theme, Theme.Token> tone(Item i) {
        return i.round == null ? t -> t.send : switch (i.round.step()) {
            case MADE -> t -> t.send;
            case SENT -> t -> t.warning;
            case ANSWERS -> t -> t.accent;
            case DONE -> t -> t.success;
        };
    }

    private static String badge(Item i) {
        if (i.round == null) {
            return "Đang soạn";
        }
        int n = i.round.waiting();
        return switch (i.round.step()) {
            case MADE -> "Chưa gửi";
            case SENT -> "Chờ khách";
            case ANSWERS -> i.round.lines.stream().anyMatch(Line::waits) ? "Có " + n + " trả lời mới" : n + " mục mới";
            case DONE -> "Xong";
        };
    }

    private String below(Item i) {
        if (i.round == null) {
            return candidates().size() + " câu có thể gửi";
        }
        RoundAnswers r = i.round;
        return (r.sentAt > 0 ? "Gửi " + CompareLine.when(r.sentAt) : "Tạo " + CompareLine.when(r.madeAt)) + ", " + r.lines.size() + " câu" + (r.by.isEmpty() ? "" : ", " + r.by);
    }

    private final class RoundLine extends JComponent implements ListCellRenderer<Item> {
        private static final long serialVersionUID = 1L;
        private transient Item i;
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
        public Component getListCellRendererComponent(JList<? extends Item> l, Item v, int at, boolean sel, boolean f) {
            i = v;
            on = sel;
            focus = f && l.isFocusOwner();
            getAccessibleContext().setAccessibleName(v.title() + ", " + badge(v));
            return this;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.current();
            int w = getWidth(), h = getHeight(), x = t.scaled(16), end = w - t.scaled(12);
            Theme.Token k = tone(i).apply(t);
            g.setColor(on ? t.rowPick : t.surface);
            g.fillRect(0, 0, w, h);
            g.setColor(t.grid);
            g.drawLine(0, h - 1, w, h - 1);
            g.setColor(k.base());
            g.fillRect(0, 0, t.scaled(4), h);
            if (focus) {
                g.setColor(t.rowPickEdge);
                g.drawRect(t.scaled(4), 0, w - t.scaled(4) - 1, h - 2);
            }
            g.setFont(t.smallFont);
            FontMetrics small = g.getFontMetrics();
            String b = badge(i);
            int bw = small.stringWidth(b) + 12, bh = small.getHeight() + 2, y = t.scaled(9);
            g.setColor(k.fill());
            g.fillRect(end - bw, y, bw, bh);
            g.setColor(k.border());
            g.drawRect(end - bw, y, bw - 1, bh - 1);
            g.setColor(k.text());
            g.drawString(b, end - bw + 6, y + 1 + small.getAscent());
            g.setFont(t.boldFont);
            FontMetrics fm = g.getFontMetrics();
            g.setColor(t.fg);
            g.drawString(BarButton.clip(i.title(), fm, end - bw - x - 8), x, y + fm.getAscent());
            g.setFont(t.baseFont);
            fm = g.getFontMetrics();
            g.setColor(t.muted);
            g.drawString(BarButton.clip(below(i), fm, end - x), x, y + fm.getHeight() + t.scaled(5) + fm.getAscent());
            g.dispose();
        }
    }

    /** The four steps: done ones with a tick, the one to do now in blue; on a narrow window only that one keeps its words. */
    static final class Steps extends JComponent implements OneRow.Elastic {
        private static final long serialVersionUID = 1L;
        private String[] words = {};
        private int now;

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

        Steps() {
            getAccessibleContext().setAccessibleName("Các bước của vòng");
        }

        void of(Item i) {
            RoundAnswers r = i == null ? null : i.round;
            words = i == null ? new String[0] : new String[] {"Soạn và duyệt", r != null && r.sentAt > 0 ? "Đã gửi " + CompareLine.when(r.sentAt) : "Gửi khách",
                    r == null || r.sentAt == 0 && r.answered() == 0 ? "Khách trả lời" : "Khách trả lời " + r.answered() + "/" + r.lines.size(), "Bạn nhận câu trả lời"};
            now = r == null ? 0 : switch (r.step()) {
                case MADE -> 1;
                case SENT -> 2;
                case ANSWERS -> 3;
                case DONE -> 4;
            };
            getAccessibleContext().setAccessibleDescription(i == null ? "" : now < 4 ? "Bước " + (now + 1) + ": " + words[now] : "Đã xong");
            revalidate();
            repaint();
        }

        int now() {
            return now;
        }

        private int width(boolean all) {
            Theme t = Theme.current();
            int w = 0;
            for (int k = 0; k < words.length; k++) {
                w += t.scaled(22) + (all || k == now ? Theme.SPACE_2 + getFontMetrics(k == now ? t.boldFont : t.baseFont).stringWidth(words[k]) : 0) + (k < 3 ? t.scaled(all ? 56 : 28) : 0);
            }
            return w;
        }

        @Override
        public int leastWidth() {
            return width(false);
        }

        @Override
        public int bestWidth() {
            return width(true);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(width(true), Theme.current().scaled(Theme.CONTROL));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.current();
            boolean all = getWidth() >= width(true);
            int d = t.scaled(22), x = 0, y = (getHeight() - d) / 2;
            for (int k = 0; k < words.length; k++) {
                boolean done = k < now, here = k == now;
                Theme.Token c = done ? t.success : t.accent;
                if (done || here) {
                    g.setColor(c.solidFill());
                    g.fillOval(x, y, d, d);
                } else {
                    g.setColor(t.muted);
                    g.drawOval(x, y, d - 1, d - 1);
                }
                g.setFont(t.smallBoldFont);
                FontMetrics fm = g.getFontMetrics();
                String n = String.valueOf(k + 1);
                if (done) {
                    int s = t.scaled(12);
                    Icons.check(c.onSolid(), s).paintIcon(this, g, x + (d - s) / 2, y + (d - s) / 2);
                } else {
                    g.setColor(here ? c.onSolid() : t.muted);
                    g.drawString(n, x + (d - fm.stringWidth(n)) / 2, y + (d - fm.getHeight()) / 2 + fm.getAscent());
                }
                x += d;
                if (all || here) {
                    g.setFont(here ? t.boldFont : t.baseFont);
                    fm = g.getFontMetrics();
                    g.setColor(here ? t.fg : t.muted);
                    x += Theme.SPACE_2;
                    g.drawString(words[k], x, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
                    x += fm.stringWidth(words[k]);
                }
                if (k < 3) {
                    int line = t.scaled(all ? 56 : 28);
                    g.setColor(done ? t.success.base() : t.border);
                    g.fillRect(x + Theme.SPACE_2, getHeight() / 2 - 1, line - 2 * Theme.SPACE_2, 2);
                    x += line;
                }
            }
            g.dispose();
        }
    }
}
