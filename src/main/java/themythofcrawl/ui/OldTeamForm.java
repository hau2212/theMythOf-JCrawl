package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.filechooser.FileNameExtensionFilter;

import themythofcrawl.app.Engine;
import themythofcrawl.collab.ConflictRecord;
import themythofcrawl.collab.ConflictRecord.Resolution;
import themythofcrawl.collab.GoogleSheetsBridge;
import themythofcrawl.collab.InventoryCatalog;
import themythofcrawl.collab.InventoryCatalog.InventoryRow;
import themythofcrawl.collab.InventoryCatalog.ItemStatus;
import themythofcrawl.collab.InventoryCatalog.ViewContext;
import themythofcrawl.collab.TeamSyncService;
import themythofcrawl.collab.TeamWorkbook;
import themythofcrawl.core.Text;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EdgeCard;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21: the way of working together from before the project, in one window: its list of APIs, how the computers are joined, its Google Sheet,
 * its labels, and what two people wrote differently. EDT; files and the network are used away from it.
 */
final class OldTeamForm {
    static final int APIS = 0, LINK = 1, SHEET = 2, LABELS = 3, ODD = 4;
    /** The ways to be joined. */
    static final int FOLDER = 0, EXCEL = 1;                 // the room is what is left
    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_3));
    final SegmentedToggle pages = new SegmentedToggle(option("API", "Danh sách API của cả nhóm"), option("Nối với nhóm", "Thư mục chung, file Excel, phòng trong mạng"),
            option("Google Sheet", "Đẩy lên và kéo về một Sheet chung"), option("Nhãn", "Nhãn dùng chung cả nhóm"), option("Ghi khác nhau", "Hai người ghi khác nhau về cùng một API"));
    final JButton undo = Ui.secondaryBtn("Hoàn tác", t -> Icons.undo(t.fg), () -> back());
    // the APIs
    final SearchField search = new SearchField("Tìm đường dẫn, nhánh, nhãn, người", 22);
    final BarButton by = new BarButton("Nhánh").before("Gom theo"), state = new BarButton("Tất cả").before("Trạng thái"), label = new BarButton("Tất cả").before("Nhãn");
    final JLabel count = Ui.muted(" ");
    final GroupTable table = new GroupTable("API của nhóm", () -> pickedApis());
    final BarButton mark = new BarButton("Đổi trạng thái"), labels = new BarButton("Gắn nhãn");
    final JButton note = Ui.secondaryBtn("Ghi chú...", t -> Icons.edit(t.fg), () -> note());
    final JButton go = Ui.secondaryBtn("Mở trên cây", t -> Icons.branch(t.fg), () -> go(false)), only = Ui.secondaryBtn("Chỉ hiện nhánh này", t -> Icons.focus(t.fg, 14), () -> go(true));
    final JLabel picked = Ui.muted(" ");
    // joined
    final JTextField me = new JTextField(16);
    final SegmentedToggle way = new SegmentedToggle(option("Thư mục chung", "OneDrive, SharePoint, Google Drive, ổ mạng"), option("File Excel", "Không cần mạng"), option("Phòng trong mạng", "Một máy mở cổng, máy khác nối vào"));
    final JTextField folder = new JTextField(30), port = new JTextField("18765", 8), key = new JTextField(18), address = new JTextField(24), joinKey = new JTextField(18);
    final JCheckBox lan = new JCheckBox("Cho máy khác trong mạng nối thẳng vào");
    final JButton readNow = Ui.secondaryBtn("Đọc ngay", t -> Icons.refresh(t.fg), () -> readNow()), stop = Ui.secondaryBtn("Ngắt", t -> Icons.stop(t.fg), () -> leave());
    final JButton copyRoom = Ui.secondaryBtn("Chép địa chỉ", Icons::copy, () -> copyRoom());
    final GroupTable people = new GroupTable("Người đang mở", () -> { });
    // the sheet
    final JTextField url = new JTextField(40);
    final ModernToggleSwitch auto = new ModernToggleSwitch(false);
    // the labels
    final GroupTable labelTable = new GroupTable("Nhãn", () -> pickedLabel());
    final JTextField fresh = new JTextField(20);
    final JButton removeLabel = Ui.dangerBtn("Xóa nhãn", t -> Icons.trash(t.danger.text()), () -> removeLabel());
    // written differently
    final GroupTable odd = new GroupTable("Ghi khác nhau", () -> pickedOdd());
    final Map<Resolution, JButton> settle = new LinkedHashMap<>();

    private record Step(String said, Runnable back) {
    }

    private static final String TABLE = "table", NONE = "none", EMPTY = "empty";
    private final MainPanel ui;
    private final Engine engine;
    private final InventoryCatalog catalog;
    private final TeamSyncService sync;
    private final GoogleSheetsBridge sheets;
    private final TeamForm.Frame frame;
    private final Deque<Step> steps = new ArrayDeque<>();
    private final CardLayout cards = new CardLayout(), listCards = new CardLayout(), oddCards = new CardLayout();
    private final JPanel page = new JPanel(cards), list = new JPanel(listCards), odds = new JPanel(oddCards), ways = new JPanel(new BorderLayout());
    private final List<JComponent> wayBodies = new ArrayList<>();
    private final Pill joined = Pill.badge(" ", t -> t.neutral);
    private final WrappedText joinedSays = WrappedText.body(" ", 600), sheetSays = WrappedText.body(" ", 600), advice = WrappedText.body(" ", 600);
    private final JPanel mine = new JPanel(new BorderLayout()), theirs = new JPanel(new BorderLayout());
    private final EdgeCard mineCard = new EdgeCard("Của tôi", t -> t.accent), theirsCard = new EdgeCard("Của người kia", t -> t.dup);
    private EdgeCard now;
    private JComponent there;
    private final Timer soon = new Timer(250, e -> reload());
    private final Runnable came = () -> SwingUtilities.invokeLater(this::changed), linked = () -> SwingUtilities.invokeLater(this::told);
    private List<InventoryRow> all = List.of();
    private Map<String, InventoryRow> shown = Map.of();
    private Map<String, ConflictRecord> open = Map.of();
    private ViewContext context = ViewContext.BRANCH_SCREEN;
    private ItemStatus status;
    private String tag;
    private boolean reading, again, closed, filling;

    private static SegmentedToggle.Option option(String name, String tip) {
        return new SegmentedToggle.Option(name, tip, t -> t.accent, null);
    }

    OldTeamForm(MainPanel ui, TeamForm.Frame frame) {
        this.ui = ui;
        this.frame = frame;
        engine = ui.engine;
        catalog = engine.inventoryCatalog();
        sync = engine.teamSync();
        sheets = engine.googleSheets();
        page.setOpaque(false);
        page.add(apis(), "0");
        page.add(link(), "1");
        page.add(sheet(), "2");
        page.add(labels(), "3");
        page.add(odd(), "4");
        panel.setOpaque(false);
        JPanel head = TeamForm.flow(pages);
        panel.add(head, BorderLayout.NORTH);
        panel.add(page, BorderLayout.CENTER);
        panel.setPreferredSize(new Dimension(10, Theme.current().scaled(500)));
        pages.onChange(i -> cards.show(page, String.valueOf(i)));
        undo.setVisible(false);
        soon.setRepeats(false);
        catalog.addListener(came);
        sync.addListener(linked);
        told();
        reload();
    }

    void close() {
        closed = true;
        soon.stop();
        catalog.removeListener(came);
        sync.removeListener(linked);
    }

    void open(int at) {
        pages.setSelectedIndex(at, true);
    }

    /** APIs came or changed: read again once for many of them. */
    void changed() {
        if (!closed) {
            soon.start();                                  // not restart: a busy crawl would put it off for ever
        }
    }

    // ------------------------------------------------------------------ what there is
    void reload() {
        if (closed) {
            return;
        }
        if (reading) {
            again = true;
            return;
        }
        reading = true;
        ViewContext of = context;
        ui.background("list-old-team", () -> catalog.synthesize(engine, of, null, null, null), rows -> {
            reading = false;
            if (closed) {
                return;
            }
            all = rows;
            fill();
            fillLabels();
            fillOdd();
            if (again) {
                again = false;
                reload();
            }
        });
    }

    static String words(ItemStatus s) {
        return s == ItemStatus.CONFLICT ? "Ghi khác nhau" : s.vi;
    }

    static Theme.Token tone(Theme t, ItemStatus s) {
        return switch (s) {
            case DONE -> t.success;
            case INFO -> t.warning;
            case MISSING -> t.danger;
            case OOS -> t.neutral;
            case CONFLICT -> t.dup;
            case DOING -> t.info;
        };
    }

    // ------------------------------------------------------------------ the APIs
    private JComponent apis() {
        by.opens(this::byMenu);
        state.opens(this::stateMenu);
        label.opens(this::labelMenu);
        search.onChange(q -> fill());
        Ui.key(search, "ENTER", () -> go(false));
        Ui.key(search, "DOWN", () -> table.table.requestFocusInWindow());
        BarButton export = new BarButton("Xuất Excel...").glyph((c, s) -> Icons.excel(c));
        export.setToolTipText("File Excel 4 sheet có tô màu: mọi API, method theo loại dữ liệu, theo nhánh, tổng hợp cả nhóm");
        export.addActionListener(Ui.safe(e -> export()));
        OneRow top = new OneRow(Theme.BAR_PAGE);
        top.left(search, by, state, label).middle(count).right(export);
        count.setMinimumSize(new Dimension(60, 1));
        top.squeeze("words", by, state, label);
        top.setBorder(BorderFactory.createEmptyBorder());
        table.free().columns(List.of(new Column("STT", 58, 48, 80), new Column("Trạng thái", 118, 104, 150), new Column("Method", 78, 70, 100), new Column("Đường dẫn", 300, 160, 0),
                new Column("Nhánh", 160, 90, 320), new Column("Mã", 62, 54, 80), new Column("Người tìm", 104, 90, 180), new Column("Nhãn", 120, 70, 220), new Column("Ghi chú", 140, 70, 320)));
        Ui.onDoubleClick(table.table, () -> go(false));
        Ui.key(table.table, "ENTER", () -> go(false));
        Ui.key(table.table, "F2", this::note);
        Ui.onPopup(table.table, this::popup);
        list.setOpaque(false);
        list.add(MainPanel.scroll(table.table), TABLE);
        list.add(new EmptyState(t -> Icons.search(t.muted, 28), "Không có API nào khớp", "Đổi chữ tìm, trạng thái hoặc nhãn.", Ui.secondaryBtn("Bỏ lọc", null, this::clear)), NONE);
        list.add(new EmptyState(t -> Icons.users(t.muted, 32), "Chưa có API nào", "API bạn crawl và API nhận từ nhóm hiện ở đây.", Ui.solidPrimary("Nối với nhóm", null, () -> open(LINK))), EMPTY);
        mark.opens(() -> statusLines(ClusterMenu.popup()).menu());
        labels.opens(() -> labelLines(ClusterMenu.popup()).menu());
        OneRow below = new OneRow(Theme.BAR_PAGE);
        below.left(mark, labels, note).middle(picked).right(only, go);
        picked.setMinimumSize(new Dimension(60, 1));
        below.setBorder(BorderFactory.createEmptyBorder());
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.add(top, BorderLayout.NORTH);
        p.add(list, BorderLayout.CENTER);
        p.add(below, BorderLayout.SOUTH);
        pickedApis();
        return p;
    }

    private String group(InventoryRow r) {
        return switch (context) {
            case TIMELINE -> "";
            case PATH_TEMPLATE -> r.pathTemplate();
            case CRUD_RESOURCE -> r.crudResource();
            case BRANCH_SCREEN -> r.primaryBranch().isEmpty() ? "Chưa xếp nhánh" : r.primaryBranch();
            case HOST_PREFIX -> r.groupBucket();
            case STATUS_AUDIT -> words(r.status());
            case OWNER_CONFLICT -> r.status() == ItemStatus.CONFLICT ? words(r.status()) : r.owners().isEmpty() ? "Chưa ai nhận" : r.ownersDisplay();
        };
    }

    private boolean fits(InventoryRow r, boolean withStatus, boolean withLabel) {
        if (withStatus && status != null && r.status() != status || withLabel && tag != null && !r.tags().contains(tag)) {
            return false;
        }
        String q = Text.fold(search.getText().trim());
        return q.isEmpty() || Text.fold(number(r) + " " + words(r.status()) + " " + r.method() + " " + r.host() + " " + r.path() + " " + r.pathTemplate() + " " + r.crudResource() + " "
                + String.join(" ", r.allBranches()) + " " + r.ownersDisplay() + " " + r.tagsDisplay() + " " + r.note()).contains(q);
    }

    /** The number in the standard file, else the one of the project; "" = known only from somebody else. */
    private String number(InventoryRow r) {
        return r.inExcelTarget() ? r.stt() : r.primaryGroup() == null ? "" : Text.nz(engine.numbers().of(r.primaryGroup()));
    }

    void fill() {
        Map<String, InventoryRow> m = new LinkedHashMap<>();
        List<Line> l = new ArrayList<>();
        for (InventoryRow r : all) {
            if (!fits(r, true, true) || m.putIfAbsent(r.key(), r) != null) {
                continue;
            }
            int more = r.allBranches().size() - 1;
            Cell branch = Cell.of(r.primaryBranch().isEmpty() ? "" : ClusterMenu.shortPath(r.primaryBranch(), 34) + (more > 0 ? ", thêm " + more : ""));
            l.add(new Line(r.key(), group(r), List.of(Cell.of(number(r)), Cell.chip(words(r.status()), t -> tone(t, r.status()), says(r.status())), Cell.method(r.method()), Cell.path(r.path()),
                    branch, r.httpStatus() > 0 ? Cell.of(String.valueOf(r.httpStatus())).by((long) r.httpStatus()) : Cell.of(""), Cell.of(r.ownersDisplay()), Cell.of(r.tagsDisplay()), Cell.of(r.note())), tip(r)));
        }
        shown = m;
        table.show(l);
        listCards.show(list, all.isEmpty() ? EMPTY : l.isEmpty() ? NONE : TABLE);
        by.setText(name(context));
        state.setText(status == null ? "Tất cả" : words(status));
        label.setText(tag == null ? "Tất cả" : tag);
        long done = m.values().stream().filter(r -> r.status() == ItemStatus.DONE).count();
        count.setText((m.size() == all.size() ? HistoryPane.number(m.size()) : HistoryPane.number(m.size()) + " trên " + HistoryPane.number(all.size())) + " API, " + HistoryPane.number((int) done) + " đã bắt");
        pickedApis();
    }

    private static String says(ItemStatus s) {
        return switch (s) {
            case DONE -> "Gọi được, mã 2xx";
            case INFO -> "Gọi bị lỗi hoặc cần xem lại";
            case MISSING -> "Có trong file chuẩn, chưa bắt được";
            case OOS -> "Ngoài phạm vi kiểm thử";
            case CONFLICT -> "Hai người ghi khác nhau, chọn ở trang Ghi khác nhau";
            case DOING -> "Đang làm hoặc đang bị giữ lại";
        };
    }

    private static String tip(InventoryRow r) {
        List<String> l = new ArrayList<>(List.of(r.method() + " " + r.host() + r.path(), "Mẫu: " + r.pathTemplate(), "Loại dữ liệu: " + r.crudResource()));
        if (r.variantCount() > 1) {
            l.add(r.variantCount() + " lần bắt");
        }
        if (r.allBranches().size() > 1) {
            l.add("Có ở " + r.allBranches().size() + " nhánh: " + Text.cut(String.join("; ", r.allBranches()), 200));
        }
        return String.join("\n", l);
    }

    private static String name(ViewContext c) {
        return switch (c) {
            case TIMELINE -> "Không gom";
            case PATH_TEMPLATE -> "Mẫu đường dẫn";
            case CRUD_RESOURCE -> "Loại dữ liệu";
            case BRANCH_SCREEN -> "Nhánh";
            case HOST_PREFIX -> "Host";
            case STATUS_AUDIT -> "Trạng thái";
            case OWNER_CONFLICT -> "Người tìm";
        };
    }

    private JPopupMenu byMenu() {
        ClusterMenu m = ClusterMenu.popup();
        for (ViewContext c : ViewContext.values()) {
            m.pick(name(c), c == ViewContext.TIMELINE ? "theo thứ tự crawl" : "", c == context, () -> by(c));
        }
        return m.menu();
    }

    void by(ViewContext c) {
        context = c;
        by.setText(name(c));
        reload();
    }

    private JPopupMenu stateMenu() {
        ClusterMenu m = ClusterMenu.popup();
        m.pick("Tất cả", all.stream().filter(r -> fits(r, false, true)).count() + " API", status == null, () -> only(null));
        m.cluster(Theme.Cluster.VIEW);
        for (ItemStatus s : ItemStatus.values()) {
            long n = all.stream().filter(r -> r.status() == s && fits(r, false, true)).count();
            if (n > 0 || s == status) {
                m.pick(words(s), n + " API", s == status, () -> only(s));
            }
        }
        return m.menu();
    }

    void only(ItemStatus s) {
        status = s;
        fill();
    }

    private JPopupMenu labelMenu() {
        ClusterMenu m = ClusterMenu.popup();
        m.pick("Tất cả", all.stream().filter(r -> fits(r, true, false)).count() + " API", tag == null, () -> labelled(null));
        m.cluster(Theme.Cluster.VIEW);
        List<String> used = catalog.allTags().stream().filter(x -> x.equals(tag) || all.stream().anyMatch(r -> r.tags().contains(x))).toList();
        for (String x : used) {
            m.pick(Text.cut(x, 40), all.stream().filter(r -> r.tags().contains(x) && fits(r, true, false)).count() + " API", x.equals(tag), () -> labelled(x));
        }
        if (used.isEmpty()) {
            m.note("Chưa API nào có nhãn");
        }
        return m.menu();
    }

    void labelled(String x) {
        tag = x;
        fill();
    }

    private void clear() {
        status = null;
        tag = null;
        search.setText("");
        fill();
    }

    List<InventoryRow> pickedRows() {
        return table.pickedIds().stream().map(shown::get).filter(java.util.Objects::nonNull).toList();
    }

    private void pickedApis() {
        if (picked == null || go == null) {
            return;
        }
        List<InventoryRow> l = pickedRows();
        for (JComponent c : List.of(mark, labels)) {
            c.setEnabled(!l.isEmpty());
            c.setToolTipText(l.isEmpty() ? "Bôi API trong bảng trước" : null);
        }
        note.setEnabled(l.size() == 1);
        note.setToolTipText(l.size() == 1 ? "F2" : "Bôi một API trong bảng trước");
        boolean there = l.size() == 1 && (l.get(0).primaryGroup() != null || !l.get(0).primaryBranch().isEmpty());
        for (JButton b : List.of(go, only)) {
            b.setEnabled(there);
            b.setToolTipText(there ? null : l.size() == 1 ? "API này chưa có trên cây" : "Bôi một API trong bảng trước");
        }
        picked.setText(l.isEmpty() ? "Bôi một hay nhiều API để đổi trạng thái, gắn nhãn." : l.size() == 1 ? l.get(0).method() + " " + l.get(0).path() : l.size() + " API đang bôi");
    }

    private void popup(MouseEvent e) {
        List<InventoryRow> l = pickedRows();
        if (l.isEmpty()) {
            return;
        }
        ClusterMenu m = ClusterMenu.popup();
        m.head(l.size() == 1 ? l.get(0).method() + " " + ClusterMenu.shortPath(l.get(0).path(), 48) : l.size() + " API");
        m.cluster(Theme.Cluster.VIEW);
        if (go.isEnabled()) {
            m.item("Mở trên cây", (c, s) -> Icons.branch(c), () -> go(false));
            m.item("Chỉ hiện nhánh này", Icons::focus, () -> go(true));
        } else {
            m.off("Mở trên cây", (c, s) -> Icons.branch(c), go.getToolTipText());
        }
        m.cluster(Theme.Cluster.ARRANGE);
        statusLines(m.sub("Đổi trạng thái", (c, s) -> Icons.check(c)));
        labelLines(m.sub("Gắn nhãn", Icons::tag));
        if (l.size() == 1) {
            m.item("Ghi chú...", (c, s) -> Icons.edit(c), this::note);
        }
        m.menu().show(table.table, e.getX(), e.getY());
    }

    private ClusterMenu statusLines(ClusterMenu m) {
        List<InventoryRow> l = pickedRows();
        for (ItemStatus s : List.of(ItemStatus.DONE, ItemStatus.INFO, ItemStatus.DOING, ItemStatus.OOS)) {
            m.pick(words(s), "", !l.isEmpty() && l.stream().allMatch(r -> r.status() == s && byHand(r)), () -> mark(s));
        }
        m.pick("Theo kết quả bắt được", "", !l.isEmpty() && l.stream().noneMatch(this::byHand), () -> mark(null));
        return m;
    }

    private boolean byHand(InventoryRow r) {
        InventoryCatalog.EndpointMeta m = catalog.metaFor(r.key());
        return m != null && m.manualOverride;
    }

    private ClusterMenu labelLines(ClusterMenu m) {
        List<InventoryRow> l = pickedRows();
        for (String x : catalog.allTags().stream().limit(11).toList()) {
            m.check(Text.cut(x, 40), !l.isEmpty() && l.stream().allMatch(r -> r.tags().contains(x)), on -> label(x, on));
        }
        m.item("Nhãn mới...", (c, s) -> Icons.plus(c), () -> open(LABELS));
        return m;
    }

    /** {@code s} null = as the captures say. */
    void mark(ItemStatus s) {
        List<InventoryRow> l = pickedRows();
        change(l, null, l.size() == 1 ? "Đã đổi trạng thái " + l.get(0).method() + " " + Text.cut(l.get(0).path(), 60) : "Đã đổi trạng thái " + l.size() + " API",
                r -> catalog.setManualStatus(r.key(), r.method(), r.host(), r.pathTemplate(), s, r.primaryBranch(), null));
    }

    void label(String x, boolean on) {
        List<InventoryRow> l = pickedRows().stream().filter(r -> r.tags().contains(x) != on).toList();
        change(l, null, (on ? "Đã gắn nhãn " : "Đã bỏ nhãn ") + Text.cut(x, 40) + (on ? " cho " : " khỏi ") + l.size() + " API",
                r -> catalog.toggleTagOnEndpoint(r.key(), r.method(), r.host(), r.pathTemplate(), x));
    }

    private void note() {
        List<InventoryRow> l = pickedRows();
        if (l.size() == 1) {
            String s = ui.ask("Ghi chú cho " + l.get(0).method() + " " + Text.cut(l.get(0).path(), 80), l.get(0).note());
            if (s != null) {
                note(s);
            }
        }
    }

    void note(String s) {
        change(pickedRows(), null, "Đã lưu ghi chú", r -> catalog.setNote(r.key(), r.method(), r.host(), r.pathTemplate(), s));
    }

    private void change(List<InventoryRow> l, String withLabel, String said, java.util.function.Consumer<InventoryRow> one) {
        if (l.isEmpty()) {
            return;
        }
        InventoryCatalog.Before was = catalog.before(l.stream().map(InventoryRow::key).toList(), withLabel);
        l.forEach(one);
        tell(was.keys());
        did(said + ".", was);
    }

    /** The others hear of it. */
    private void tell(Collection<String> keys) {
        keys.stream().map(catalog::metaFor).filter(java.util.Objects::nonNull).forEach(sync::broadcastEndpoint);
    }

    private void did(String said, InventoryCatalog.Before was) {
        steps.push(new Step(said, () -> {
            catalog.back(was).forEach(sync::broadcastEndpoint);
            engine.saveCollabPrefs();
        }));
        undo.setVisible(true);
        undo.setToolTipText(said);
        frame.say(said, t -> t.success);
        reload();
    }

    void back() {
        Step s = steps.poll();
        if (s != null) {
            s.back.run();
            undo.setVisible(!steps.isEmpty());
            undo.setToolTipText(steps.isEmpty() ? null : steps.peek().said);
            frame.say("Đã hoàn tác: " + s.said, t -> t.success);
            reload();
        }
    }

    private void go(boolean alone) {
        if (table.pickedIds().isEmpty() && !shown.isEmpty()) {
            table.pick(shown.keySet().iterator().next());
        }
        List<InventoryRow> l = pickedRows();
        if (l.size() == 1 && (l.get(0).primaryGroup() != null || !l.get(0).primaryBranch().isEmpty())) {
            ui.jumpToTreeBranchOrApi(l.get(0).primaryGroup(), l.get(0).primaryBranch(), alone);
        }
    }

    private void export() {
        File f = ui.save("theMythOf-JCrawl-Final-Report.xlsx", "Excel (.xlsx)", "xlsx");
        if (f != null) {
            ui.put(f, () -> catalog.exportFinalColoredXlsx(engine), f.getName());
        }
    }

    // ------------------------------------------------------------------ joined
    private JComponent link() {
        me.setText(catalog.memberName());
        String was = engine.teamFolder();
        folder.setText(Text.nz(was));
        key.setText(sync.passcode().isEmpty() ? TeamSyncService.randomPasscode() : sync.passcode());
        address.putClientProperty("JTextField.placeholderText", "http://192.168.1.10:18765");
        lan.setOpaque(false);
        JButton name = Ui.secondaryBtn("Lưu tên", null, this::rename);
        Ui.key(me, "ENTER", this::rename);
        now = new EdgeCard("Đang nối", t -> sync.mode() == TeamSyncService.Mode.OFFLINE ? t.neutral : t.success, joined, readNow, stop);
        now.put(joinedSays);
        wayBodies.add(byFolder());
        wayBodies.add(byExcel());
        wayBodies.add(byRoom());
        ways.setOpaque(false);
        way.onChange(this::way);
        way(FOLDER);
        people.free().columns(List.of(new Column("Người", 160, 100, 240), new Column("Đang ở nhánh", 300, 160, 0), new Column("API đang mở", 260, 120, 400)));
        JScrollPane s = MainPanel.scroll(people.table);
        s.setPreferredSize(new Dimension(10, Theme.current().scaled(120)));
        s.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        there = TeamForm.field("Người khác đang mở", s, "");
        return TeamForm.scroll(TeamForm.stack(Theme.SPACE_4, TeamForm.field("Tên của bạn", TeamForm.flow(Ui.high(me), name), "Người khác thấy tên này ở cột Người tìm."), now,
                TeamForm.field("Nối bằng", TeamForm.flow(way), ""), ways, there));
    }

    void way(int i) {
        ways.removeAll();
        ways.add(wayBodies.get(i), BorderLayout.CENTER);
        ways.revalidate();
        ways.repaint();
    }

    private JComponent byFolder() {
        JButton pick = Ui.secondaryBtn("Chọn...", t -> Icons.folder(t.fg), () -> {
            JFileChooser fc = Ask.fileChooser(folder.getText().isBlank() ? null : new File(folder.getText().trim()));
            fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (fc.showOpenDialog(panel) == JFileChooser.APPROVE_OPTION) {
                folder.setText(fc.getSelectedFile().getAbsolutePath());
            }
        });
        return TeamForm.stack(Theme.SPACE_3, WrappedText.body("Nên dùng cách này. Mỗi người ghi một file trong thư mục con " + TeamSyncService.FOLDER_NAME
                        + ", OneDrive, SharePoint, Google Drive hoặc ổ mạng lo việc chép. JCrawl không mở cổng, không gọi mạng, và không ghi token hay cookie vào đó.", 700),
                TeamForm.field("Thư mục chung", TeamForm.beside(Ui.high(folder), pick), ""), TeamForm.flow(Ui.solidPrimary("Đồng bộ qua thư mục này", null, () -> startFolder())));
    }

    private JComponent byExcel() {
        return TeamForm.stack(Theme.SPACE_3, WrappedText.body("Mỗi người xuất một file rồi gửi cho nhau, một người gộp lại: trạng thái, người tìm, nhãn, ghi chú. Chỗ ghi khác nhau hiện ở trang Ghi khác nhau.", 700),
                TeamForm.flow(Ui.solidPrimary("Xuất phần của tôi...", null, () -> {
                    File f = ui.save("JCrawl_team_" + TeamSyncService.safeMemberFile(catalog.memberName()) + ".xlsx", "Excel (.xlsx)", "xlsx");
                    if (f != null) {
                        mineTo(f.toPath());
                    }
                }), Ui.secondaryBtn("Gộp file của người khác...", null, () -> {
                    JFileChooser fc = Ask.fileChooser();
                    fc.setMultiSelectionEnabled(true);
                    fc.setFileFilter(new FileNameExtensionFilter("Excel (.xlsx)", "xlsx"));
                    if (fc.showOpenDialog(panel) == JFileChooser.APPROVE_OPTION) {
                        merge(List.of(fc.getSelectedFiles()).stream().map(File::toPath).toList());
                    }
                })));
    }

    void mineTo(Path to) {
        frame.work("Đang xuất " + to.getFileName(), () -> {
            ProjectStore.write(to.toAbsolutePath(), TeamWorkbook.export(engine));
            return to.getFileName().toString();
        }, n -> frame.say("Đã xuất " + n + ". Gửi file này cho người gộp.", t -> t.success));
    }

    void merge(List<Path> files) {
        frame.work("Đang gộp " + files.size() + " file", () -> TeamWorkbook.merge(engine, files), r -> {
            frame.say(r.summary() + (r.conflicts() > 0 ? " Xem ở trang Ghi khác nhau." : ""), t -> r.conflicts() > 0 ? t.warning : t.success);
            reload();
        });
    }

    private JComponent byRoom() {
        EdgeCard host = new EdgeCard("Tôi mở phòng", t -> t.accent), guest = new EdgeCard("Vào phòng của người khác", t -> t.dup);
        host.put(TeamForm.stack(Theme.SPACE_3, TeamForm.field("Cổng", TeamForm.flow(Ui.high(port)), ""), TeamForm.field("Mật khẩu phòng", key, "Ít nhất " + TeamSyncService.MIN_PASSCODE + " ký tự. Gửi riêng cho người vào phòng."),
                lan, WrappedText.muted("Không tick thì chỉ máy này nghe, người khác vào qua đường hầm.", 340),
                TeamForm.flow(Ui.solidPrimary("Mở phòng", null, this::room), copyRoom)));
        guest.put(TeamForm.stack(Theme.SPACE_3, TeamForm.field("Địa chỉ phòng", address, "Địa chỉ trong mạng, hoặc địa chỉ đường hầm mà người mở phòng gửi."), TeamForm.field("Mật khẩu phòng", joinKey, ""),
                TeamForm.flow(Ui.secondaryBtn("Vào phòng", null, this::join))));
        JPanel two = new JPanel(new GridLayout(1, 2, Theme.SPACE_3, 0));
        two.setOpaque(false);
        two.add(host);
        two.add(guest);
        return two;
    }

    void rename() {
        String n = me.getText().trim();
        if (n.isEmpty()) {
            frame.say("Gõ tên của bạn trước.", t -> t.warning);
            return;
        }
        catalog.setMemberName(n);
        engine.saveCollabPrefs();
        sync.updateLocalPresence(engine.activeBranch().name(), "");
        frame.say("Đã lưu tên " + n + ".", t -> t.success);
        reload();
    }

    void startFolder() {
        String f = folder.getText().trim();
        if (f.isEmpty()) {
            frame.say("Chọn thư mục chung trước.", t -> t.warning);
            return;
        }
        frame.work("Đang mở thư mục chung", () -> {
            if (!java.nio.file.Files.isDirectory(Path.of(f))) {
                throw new java.io.IOException("Chưa có thư mục này: " + f);
            }
            engine.startTeamFolder(Path.of(f));
            sync.pollFolderNow();
            return true;
        }, ok -> frame.say("Đang đồng bộ qua thư mục chung. Lần sau mở workspace này, JCrawl tự nối lại.", t -> t.success));
    }

    private void room() {
        int p;
        try {
            p = Integer.parseInt(port.getText().trim());
        } catch (NumberFormatException e) {
            p = -1;
        }
        if (p < 0 || p > 65_535) {
            frame.say("Cổng là một số từ 1 đến 65535.", t -> t.warning);
            return;
        }
        if (lan.isSelected() && !ui.confirmDialog("Mở cổng " + p + " cho cả mạng?\n\nBộ phận an ninh có thể coi một cổng lạ mở từ Burp là bất thường. Chỉ mở khi đã được cho phép.")) {
            return;
        }
        int at = p;
        String pass = key.getText();
        boolean wide = lan.isSelected();
        frame.work("Đang mở phòng", () -> {
            catalog.recordAll(engine.groups());
            sync.startHost(at, pass, wide);
            return sync.roomUrl();
        }, u -> frame.say("Phòng đã mở. Gửi địa chỉ và mật khẩu cho người khác.", t -> t.success));
    }

    private void join() {
        String u = address.getText().trim(), pass = joinKey.getText();
        if (!u.matches("https?://[^\\s/]+.*")) {
            frame.say("Địa chỉ phòng bắt đầu bằng http:// hoặc https://.", t -> t.warning);
            return;
        }
        frame.work("Đang vào phòng", () -> {
            catalog.recordAll(engine.groups());
            sync.connectClient(u, pass);
            sync.pollOnceNow();
            return sync.lastStatus();
        }, s -> frame.say(s + ".", t -> s.startsWith("Đang đồng bộ") ? t.success : t.danger));
    }

    private void readNow() {
        frame.work("Đang đọc", () -> {
            sync.pollFolderNow();
            sync.pollOnceNow();
            return sync.lastStatus();
        }, s -> frame.say(s + ".", t -> t.info));
    }

    void leave() {
        frame.work("Đang ngắt", () -> {
            engine.stopTeamSync();
            return true;
        }, ok -> frame.say("Đã ngắt. API và nhãn đã nhận vẫn còn.", t -> t.info));
    }

    private void copyRoom() {
        Ui.copyToClipboard(sync.roomUrl());
        frame.say("Đã chép " + sync.roomUrl() + ".", t -> t.success);
    }

    /** How the computers are joined now. */
    private void told() {
        if (closed) {
            return;
        }
        TeamSyncService.Mode m = sync.mode();
        joined.setText(m.label);
        joined.setToken(t -> m == TeamSyncService.Mode.OFFLINE ? t.neutral : t.success);
        String at = m == TeamSyncService.Mode.FOLDER ? "Thư mục: " + sync.folderDir() : sync.roomUrl().isEmpty() || m == TeamSyncService.Mode.OFFLINE ? "" : "Địa chỉ: " + sync.roomUrl();
        joinedSays.setText(m == TeamSyncService.Mode.OFFLINE ? "Máy này đang làm một mình." : sync.lastStatus() + ".\n" + at);
        now.head().want(readNow, m == TeamSyncService.Mode.FOLDER || m == TeamSyncService.Mode.CLIENT);
        now.head().want(stop, m != TeamSyncService.Mode.OFFLINE);
        there.setVisible(m != TeamSyncService.Mode.OFFLINE);
        copyRoom.setVisible(m == TeamSyncService.Mode.HOST);
        List<TeamSyncService.Presence> l = sync.activePeers();
        people.show(l.stream().map(p -> new Line(p.member(), "", List.of(Cell.of(p.member()), Cell.of(p.branch()), Cell.path(p.activeEndpoint())), null)).toList());
        panel.revalidate();
        panel.repaint();
    }

    // ------------------------------------------------------------------ the sheet
    private JComponent sheet() {
        url.setText(sheets.webAppUrl());
        url.putClientProperty("JTextField.placeholderText", "https://script.google.com/macros/s/.../exec");
        auto.setSelected(sheets.isAutoSync());
        auto.getAccessibleContext().setAccessibleName("Tự đẩy khi có thay đổi");
        auto.onChange(on -> {
            if (filling) {
                return;
            }
            if (!keep()) {
                filling = true;
                auto.setSelected(false);
                filling = false;
            }
        });
        sheetSays.setText(sheets.lastStatus() + ".");
        EdgeCard first = new EdgeCard("Cài lần đầu", t -> t.neutral, Ui.secondaryBtn("Chép mã", Icons::copy, () -> {
            Ui.copyToClipboard(GoogleSheetsBridge.APPS_SCRIPT_TEMPLATE);
            frame.say("Đã chép mã. Dán vào Apps Script của Google Sheet.", t -> t.success);
        }));
        JTextArea code = TeamForm.code("Mã Apps Script");
        code.setText(GoogleSheetsBridge.APPS_SCRIPT_TEMPLATE);
        code.setCaretPosition(0);
        code.setEditable(false);
        first.put(TeamForm.stack(Theme.SPACE_2, SidePane.text("1. Mở Google Sheet, vào Tiện ích mở rộng > Apps Script, dán mã này rồi lưu.", t -> t.baseFont, null),
                SidePane.text("2. Bấm Triển khai > Ứng dụng web, cho người có liên kết truy cập.", t -> t.baseFont, null), SidePane.text("3. Chép địa chỉ kết thúc bằng /exec, dán vào ô ở trên.", t -> t.baseFont, null), TeamForm.framed(code)));
        JPanel line = TeamForm.flow(auto, new JLabel("Tự đẩy khi có thay đổi"));
        return TeamForm.scroll(TeamForm.stack(Theme.SPACE_4, WrappedText.body("Một Google Sheet chung, mỗi API một dòng, tô màu theo trạng thái. Sửa ghi chú, nhãn trong Sheet rồi kéo về được.", 800),
                TeamForm.field("Địa chỉ ứng dụng web", TeamForm.beside(Ui.high(url), Ui.secondaryBtn("Lưu", null, () -> {
                    if (keep()) {
                        frame.say("Đã lưu địa chỉ.", t -> t.success);
                    }
                })), ""), line, TeamForm.flow(Ui.solidSend("Đẩy lên Sheet", t -> Icons.upload(t.send.onSolid()), this::push), Ui.secondaryBtn("Kéo từ Sheet về", Icons::download, this::pull)), sheetSays, first));
    }

    /** Keeps the address typed; false = it cannot be one, and it is said why. */
    boolean keep() {
        String u = url.getText().trim(), wrong = u.isEmpty() ? auto.isOn() ? "Dán địa chỉ ứng dụng web trước." : null : TeamDesk.wrongAddress(u);
        if (wrong != null) {
            frame.say(wrong, t -> t.warning);
            return false;
        }
        sheets.configure(u, auto.isOn(), engine);
        engine.saveCollabPrefs();
        sheetSays.setText(sheets.lastStatus() + ".");
        return true;
    }

    void push() {
        if (url.getText().isBlank()) {
            frame.say("Dán địa chỉ ứng dụng web trước.", t -> t.warning);
        } else if (keep()) {
            frame.work("Đang đẩy lên Sheet", () -> sheets.pushAll(engine), n -> {
                sheetSays.setText(sheets.lastStatus() + ".");
                frame.say("Đã đẩy " + n + " dòng lên Sheet.", t -> t.success);
            });
        }
    }

    void pull() {
        if (url.getText().isBlank()) {
            frame.say("Dán địa chỉ ứng dụng web trước.", t -> t.warning);
        } else if (keep()) {
            int before = catalog.conflictCount();
            frame.work("Đang kéo từ Sheet về", () -> {
                catalog.recordAll(engine.groups());
                return sheets.pullAll();
            }, n -> {
                int more = catalog.conflictCount() - before;
                sheetSays.setText(sheets.lastStatus() + ".");
                frame.say("Đã kéo " + n + " dòng về." + (more > 0 ? " Có " + more + " chỗ ghi khác nhau." : ""), t -> more > 0 ? t.warning : t.success);
                reload();
            });
        }
    }

    // ------------------------------------------------------------------ the labels
    private JComponent labels() {
        labelTable.free().columns(List.of(new Column("Nhãn", 300, 160, 0), new Column("Số API", 90, 80, 120)));
        fresh.putClientProperty("JTextField.placeholderText", "Tên nhãn mới");
        fresh.getAccessibleContext().setAccessibleName("Tên nhãn mới");
        Ui.key(fresh, "ENTER", this::addLabel);
        Ui.key(labelTable.table, "DELETE", this::removeLabel);
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        p.setOpaque(false);
        JScrollPane s = MainPanel.scroll(labelTable.table);
        s.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        p.add(TeamForm.flow(Ui.high(fresh), Ui.solidPrimary("Thêm nhãn", null, this::addLabel), removeLabel), BorderLayout.NORTH);
        p.add(s, BorderLayout.CENTER);
        p.add(WrappedText.muted("Nhãn được chia cho cả nhóm và vào cột Nhãn của file Excel.", 700), BorderLayout.SOUTH);
        pickedLabel();
        return p;
    }

    private void fillLabels() {
        Map<String, Integer> n = new LinkedHashMap<>();
        catalog.allTags().forEach(x -> n.put(x, 0));
        for (InventoryRow r : all) {
            r.tags().forEach(x -> n.merge(x, 1, Integer::sum));
        }
        labelTable.show(new TreeSet<>(n.keySet()).stream().map(x -> new Line(x, "", List.of(Cell.of(x), Cell.of(String.valueOf(n.get(x))).by((long) n.get(x))), null)).toList());
        pickedLabel();
    }

    private void pickedLabel() {
        if (removeLabel != null) {
            boolean one = labelTable.current() != null;
            removeLabel.setEnabled(one);
            removeLabel.setToolTipText(one ? "Gỡ khỏi mọi API, hoàn tác được" : "Bôi một nhãn trong bảng trước");
        }
    }

    void addLabel() {
        String x = fresh.getText().trim();
        if (x.isEmpty()) {
            frame.say("Gõ tên nhãn trước.", t -> t.warning);
            fresh.requestFocusInWindow();
        } else if (!catalog.addCustomTag(x)) {
            frame.say("Đã có nhãn " + x + ".", t -> t.warning);
        } else {
            engine.saveCollabPrefs();
            sync.broadcastCustomTag(x);
            fresh.setText("");
            frame.say("Đã thêm nhãn " + x + ".", t -> t.success);
            reload();
        }
    }

    void removeLabel() {
        String x = labelTable.current();
        if (x == null) {
            return;
        }
        InventoryCatalog.Before was = catalog.before(List.of(), x);
        if (catalog.removeCustomTag(x)) {
            engine.saveCollabPrefs();
            tell(was.keys());
            did("Đã xóa nhãn " + x + (was.keys().isEmpty() ? "" : " khỏi " + was.keys().size() + " API") + ".", was);
        }
    }

    // ------------------------------------------------------------------ written differently
    private JComponent odd() {
        odd.columns(List.of(new Column("Method", 78, 70, 100), new Column("Đường dẫn", 360, 160, 0), new Column("Của tôi", 220, 120, 360), new Column("Của người kia", 220, 120, 360)));
        JScrollPane s = MainPanel.scroll(odd.table);
        s.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        for (Resolution r : Resolution.values()) {
            JButton b = r == Resolution.MERGE_BOTH ? Ui.solidPrimary(r.label, null, () -> settle(r)) : Ui.secondaryBtn(r.label, null, () -> settle(r));
            settle.put(r, b);
        }
        mine.setOpaque(false);
        theirs.setOpaque(false);
        mineCard.put(mine);
        theirsCard.put(theirs);
        JPanel two = new JPanel(new GridLayout(1, 2, Theme.SPACE_3, 0));
        two.setOpaque(false);
        two.add(mineCard);
        two.add(theirsCard);
        JPanel below = TeamForm.stack(Theme.SPACE_3, two, advice, TeamForm.flow(settle.get(Resolution.MERGE_BOTH), settle.get(Resolution.KEEP_LOCAL), settle.get(Resolution.KEEP_REMOTE), settle.get(Resolution.KEEP_BOTH_VARIANTS)));
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_3));
        p.setOpaque(false);
        p.add(s, BorderLayout.CENTER);
        p.add(below, BorderLayout.SOUTH);
        odds.setOpaque(false);
        odds.add(p, TABLE);
        odds.add(new EmptyState(t -> Icons.check(t.success.text()), "Không có chỗ nào ghi khác nhau", "Khi bạn và người khác ghi khác nhau về cùng một API, chỗ đó hiện ở đây."), EMPTY);
        return odds;
    }

    private void fillOdd() {
        Map<String, ConflictRecord> m = new LinkedHashMap<>();
        catalog.openConflicts().forEach(c -> m.put(c.endpointKey(), c));
        open = m;
        odd.show(m.values().stream().map(c -> new Line(c.endpointKey(), "", List.of(Cell.method(c.method()), Cell.path(c.pathTemplate()), Cell.of(side(c.localSide())), Cell.of(side(c.remoteSide()))),
                c.method() + " " + c.host() + c.pathTemplate())).toList());
        pages.setOptionText(ODD, m.isEmpty() ? "Ghi khác nhau" : "Ghi khác nhau " + m.size());
        oddCards.show(odds, m.isEmpty() ? EMPTY : TABLE);
        pickedOdd();
    }

    private static String side(ConflictRecord.Side s) {
        return s.member() + ", " + words(s.status()).toLowerCase(java.util.Locale.ROOT) + (s.httpStatus() > 0 ? ", " + s.httpStatus() : "");
    }

    private void pickedOdd() {
        ConflictRecord c = open == null ? null : open.get(Text.nz(odd.current()));
        if (c == null || theirsCard == null) {
            return;
        }
        theirsCard.name("Của " + c.remoteSide().member());
        show(mine, c.localSide(), c.remoteSide());
        show(theirs, c.remoteSide(), c.localSide());
        advice.setText(c.autoSuggestion());
        panel.revalidate();
    }

    /** What is not the same on both sides stands out. */
    private static void show(JPanel in, ConflictRecord.Side s, ConflictRecord.Side other) {
        SidePane.Grid g = new SidePane.Grid();
        g.line("Trạng thái", words(s.status()), t -> tone(t, s.status()));
        g.line("Mã", s.httpStatus() > 0 ? String.valueOf(s.httpStatus()) : "Chưa gửi", s.httpStatus() == other.httpStatus() ? null : t -> t.dup);
        g.line("Nhánh", s.branch().isEmpty() ? "Chưa xếp nhánh" : s.branch(), s.branch().equalsIgnoreCase(other.branch()) ? null : t -> t.dup);
        g.line("Nhãn", s.tags().isEmpty() ? "Không có" : String.join(", ", new TreeSet<>(s.tags())), s.tags().equals(other.tags()) ? null : t -> t.dup);
        g.line("Ghi chú", s.note().isEmpty() ? "Không có" : s.note(), s.note().equals(other.note()) ? null : t -> t.dup);
        in.removeAll();
        in.add(g, BorderLayout.CENTER);
    }

    void settle(Resolution r) {
        String k = odd.current();
        ConflictRecord c = k == null ? null : open.get(k);
        if (c == null) {
            return;
        }
        InventoryCatalog.Before was = catalog.before(List.of(k), null);
        InventoryCatalog.EndpointMeta now = catalog.resolveConflict(k, r);
        if (now != null) {
            sync.broadcastEndpoint(now);
            did(c.method() + " " + Text.cut(c.pathTemplate(), 60) + ": " + r.label.toLowerCase(java.util.Locale.ROOT) + ".", was);
        }
    }

    /** For tests: the rows the table shows now. */
    List<InventoryRow> rows() {
        return List.copyOf(shown.values());
    }
}
