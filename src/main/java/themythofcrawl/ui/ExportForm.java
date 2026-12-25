package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;

import themythofcrawl.core.Text;
import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportNews;
import themythofcrawl.export.ExportOut;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.Labels;
import themythofcrawl.export.LastExports;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.ProjectSync;
import themythofcrawl.project.SheetDef;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.18: a file of the project on the page "Xuất file": whose results, which sheets, the language, the pictures, where it goes, and what it will
 * look like. What is picked here is kept with the design. EDT; the rows are read and counted in the background.
 */
final class ExportForm implements ExportFiles.Asks {
    private static final String TO = "tmoc.export.to.";
    /** A question nobody has: "none of them", where an empty list means all. */
    static final List<String> NOBODY = List.of("-");

    final JPanel panel = new JPanel(new BorderLayout());
    final ExportDesk desk;
    final ReviewTable table;
    final SheetTabs tabs;
    final ModernToggleSwitch each = new ModernToggleSwitch(false, true);
    final TickLine accounts, sheets;
    final SegmentedToggle lang = new SegmentedToggle("Tiếng Việt", "English").setFixedHeight(Theme.CONTROL);
    final BarButton pictures = new BarButton("").before("Ảnh:");
    final JTextField name = new JTextField();
    final JButton place = Ui.secondaryBtn("Đổi chỗ...", null, this::place);
    final ReviewPane.Words size = new ReviewPane.Words(), safe = new ReviewPane.Words(), changes = new ReviewPane.Words();
    final ModernToggleSwitch news = new ModernToggleSwitch(false, true);
    final BarButton since = new BarButton("").before("So với:");
    final JLabel newsSays = new JLabel();
    final OneRow newsRow = new OneRow(Theme.CONTROL);
    final BarButton day = new BarButton("");
    final JLabel daySays = new JLabel();
    final Component newsLine, dayLine;
    final LinkButton see = new LinkButton("Xem từng chỗ", t -> t.danger, this::secrets);
    private final JLabel where = new JLabel();
    private final LinkButton home = new LinkButton("Về chỗ có sẵn", this::home);
    private final OneRow to;
    private final OneRow said = new OneRow(32);
    private final Notes notes = new Notes();
    private final CardLayout cards = new CardLayout();
    private final JPanel shown = new JPanel(cards);
    private final EmptyState empty = new EmptyState(t -> Icons.document(t.muted, 28), " ", " ");
    private final JLabel eachSays = new JLabel("Mỗi tài khoản một file");
    private final MainPanel ui;
    private final ExportFiles files;
    private final Runnable changed;
    private ExportFiles.Target target = ExportFiles.Target.USUAL;
    private String usual = "";
    private boolean opening, reading, again;
    /** What the rows were read from, and for which questions. */
    private ProjectData taken;
    private List<String> only = List.of(), took;
    /** What was open here when it was read, see {@link HereSheets#state}. */
    private List<Object> state = List.of();

    /** @param changed what can be done with the file may be different now */
    ExportForm(MainPanel ui, ExportFiles files, Runnable changed) {
        this.ui = ui;
        this.files = files;
        this.changed = changed;
        desk = new ExportDesk(ui, new ExportDraft(ExportSpec.teamAsk(), ExportEdits.NONE));
        table = new ReviewTable(ui, desk, null);
        tabs = new SheetTabs(desk::show);
        each.labels("", "");
        each.getAccessibleContext().setAccessibleName("Mỗi tài khoản một file");
        each.setToolTipText("Bật: mỗi tài khoản web ra một file riêng, cùng sheet và cột");
        each.onChange(on -> to(new ExportFiles.Target(target.name(), target.dir(), on)));
        accounts = new TickLine(this::account, eachSays, each);
        sheets = new TickLine((id, on) -> desk.draft.look(sp -> sp.sheet(id, s -> s.on(on))), new LinkButton("Sửa sheet...", () -> ReviewParts.sheets(ui, null, desk)));
        lang.onChange(i -> desk.draft.look(s -> s.lang(i == 1 ? "en" : "vi")));
        pictures.opens(() -> ReviewPane.pictureMenu(ui, desk.draft));
        pictures.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        name.getAccessibleContext().setAccessibleName("Tên file");
        name.setToolTipText("Xóa hết để lấy tên có sẵn. Trùng tên file đã có thì JCrawl thêm số phía sau, không ghi đè.");
        Ui.onType(name, () -> {
            if (!opening) {
                String s = name.getText().strip();
                keep(new ExportFiles.Target(s.equals(usual) || s.isEmpty() ? "" : s, target.dir(), target.each()));
            }
        });
        name.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
                name();
            }
        });
        SidePane.Stack rows = new SidePane.Stack(0);
        rows.add(row("Tài khoản", accounts));
        rows.add(row("Sheet", sheets));
        OneRow l = new OneRow(Theme.CONTROL).left(lang, pictures);
        l.setBorder(BorderFactory.createEmptyBorder());
        rows.add(row("Ngôn ngữ", l));
        news.labels("", "");
        news.getAccessibleContext().setAccessibleName("Tô màu phần mới");
        news.setToolTipText("Bật: tô màu dòng mới và ô đổi so với lần xuất trước, thêm sheet Có gì mới");
        news.onChange(on -> desk.draft.look(s -> s.news(on)));
        since.opens(this::sinceMenu);
        since.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        newsRow.setBorder(BorderFactory.createEmptyBorder());
        newsRow.left(news, since, newsSays);
        newsLine = rows.add(row("Phần mới", newsRow));
        day.opens(this::dayMenu);
        day.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        OneRow of = new OneRow(Theme.CONTROL).left(day, daySays);
        of.setBorder(BorderFactory.createEmptyBorder());
        dayLine = rows.add(row("Ngày", of));
        name.setMinimumSize(new Dimension(Theme.current().scaled(220), Theme.current().scaled(Theme.CONTROL)));
        name.setPreferredSize(new Dimension(4000, Theme.current().scaled(Theme.CONTROL)));    // all that is left
        to = new OneRow(Theme.CONTROL).middle(name).right(where, home, Ui.tall(place)).fold("where", where);
        to.setBorder(BorderFactory.createEmptyBorder());
        rows.add(row("Lưu vào", to));
        OneRow head = new OneRow(Theme.BAR_PAGE);
        head.setBorder(BorderFactory.createEmptyBorder());
        JLabel see0 = new JLabel("Xem trước");
        see0.setFont(Theme.current().boldFont);
        head.left(see0).middle(tabs).right(size);
        JPanel north = new JPanel(new BorderLayout());
        north.setOpaque(false);
        north.add(notes, BorderLayout.NORTH);
        north.add(rows, BorderLayout.CENTER);
        north.add(head, BorderLayout.SOUTH);
        said.setBorder(BorderFactory.createEmptyBorder());
        said.left(safe, see, changes).fold("changes", changes);
        shown.setOpaque(false);
        JPanel none = new JPanel(new BorderLayout());
        none.setOpaque(false);
        none.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        none.add(empty);
        shown.add(table.pane, "table");
        shown.add(none, "none");
        table.pane.setPreferredSize(new Dimension(100, 100));
        panel.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_1, Theme.SPACE_4, 0, Theme.SPACE_4));
        panel.add(north, BorderLayout.NORTH);
        panel.add(shown, BorderLayout.CENTER);
        panel.add(said, BorderLayout.SOUTH);
        desk.onChange(() -> {
            if (!opening) {
                store();
                refresh();
            }
        });
    }

    static JPanel row(String title, Component c) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        JLabel l = new JLabel(title);
        l.setFont(Theme.current().boldFont);
        l.setPreferredSize(new Dimension(Theme.current().scaled(96), Theme.current().scaled(Theme.CONTROL)));
        p.add(l, BorderLayout.WEST);
        p.add(c, BorderLayout.CENTER);
        p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.current().grid), BorderFactory.createEmptyBorder(6, 0, 6, 0)));
        return p;
    }

    // ------------------------------------------------------------------ which design
    String id() {
        return desk.spec().id();
    }

    /** Another file is picked, or this one was changed in the review. */
    void open(String id) {
        ExportDraft.State now = files.state(id);
        if (now.spec() == null) {
            return;
        }
        if (now.equals(desk.draft.state()) && target.equals(kept(id))) {
            name();                                                          // the number of the round may be another one by now
            return;
        }
        boolean other = !id.equals(id());
        opening = true;
        try {
            target = kept(id);
            desk.draft.open(now);
            if (other) {
                desk.showFirst();
            }
        } finally {
            opening = false;
        }
        name();
        refresh();
    }

    private void store() {
        if (files.here() && !desk.draft.state().equals(files.state(id()))) {
            files.keep(desk.draft.state(), false);
        }
    }

    private void account(String letter, boolean on) {
        List<String> all = desk.data() == null ? List.of() : desk.data().letters(), now = new ArrayList<>(desk.spec().letters().isEmpty() ? all : desk.spec().letters());
        if (on) {
            now.add(letter);
        } else {
            now.remove(letter);
        }
        if (now.stream().noneMatch(all::contains)) {
            Ui.hint(accounts, "Cần ít nhất một tài khoản");
            refresh();
            return;
        }
        List<String> l = all.stream().filter(now::contains).toList();
        desk.draft.look(s -> s.letters(l.size() == all.size() ? List.of() : l));
    }

    // ------------------------------------------------------------------ where it goes
    String key(String id) {
        return TO + Integer.toHexString(ui.project.store().dir().toAbsolutePath().normalize().toString().hashCode()) + "." + id;
    }

    ExportFiles.Target kept(String id) {
        String s = files.here() ? ui.uiPrefs.get(key(id)) : null;
        if (Text.blank(s)) {
            return ExportFiles.Target.USUAL;
        }
        String[] x = s.split("\t", -1);
        try {
            return new ExportFiles.Target(x[0], x.length < 2 || x[1].isEmpty() ? null : Path.of(x[1]), x.length > 2 && x[2].equals("1"));
        } catch (java.nio.file.InvalidPathException e) {
            return ExportFiles.Target.USUAL;
        }
    }

    ExportFiles.Target target() {
        return desk.spec().client() ? new ExportFiles.Target(target.name(), target.dir(), false) : target;
    }

    private void keep(ExportFiles.Target t) {
        if (!t.equals(target) && files.here()) {
            target = t;
            ui.uiPrefs.set(key(id()), t.equals(ExportFiles.Target.USUAL) ? "" : t.name().replace('\t', ' ') + "\t" + (t.dir() == null ? "" : t.dir()) + "\t" + (t.each() ? "1" : ""));
        }
    }

    private void to(ExportFiles.Target t) {
        keep(t);
        name();
        refresh();
    }

    private void home() {
        to(new ExportFiles.Target(target.name(), null, target.each()));
    }

    private void place() {
        if (!files.here()) {
            return;
        }
        JFileChooser fc = Ask.fileChooser((target.dir() == null ? ui.project.store().dir() : target.dir()).toFile());
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle(desk.spec().client() ? "Chọn thư mục để thêm một bản của file" : "Chọn thư mục để lưu file");
        if (fc.showOpenDialog(Ui.ownerWindow(ui.root())) == JFileChooser.APPROVE_OPTION && fc.getSelectedFile() != null) {
            to(new ExportFiles.Target(target.name(), fc.getSelectedFile().toPath().toAbsolutePath(), target.each()));
        }
    }

    /** The name in the field, and the folder behind it. */
    private void name() {
        if (!files.here()) {
            return;
        }
        ExportSpec s = desk.spec();
        ProjectStore st = ui.project.store();
        String was = usual;
        usual = ExportOut.name(s, st.config(), s.client() ? ui.clientPage.next() : 0, ui.tracking.config().round(), ui.exportPage.day()) + ".xlsx";
        String now = target.name().isEmpty() ? usual : target.name();
        opening = true;
        try {
            if (!name.getText().equals(now) && (!name.isFocusOwner() || name.getText().equals(was))) {
                name.setText(now);
                name.setCaretPosition(0);
            }
        } finally {
            opening = false;
        }
        String dir = target.dir() == null ? s.client() ? "trong thư mục của vòng gửi khách" : "trong bao-cao/" + ExportOut.kind(s, target.each()) : (s.client() ? "thêm một bản vào " : "trong ") + target.dir();
        where.setText(BarButton.clip(dir, where.getFontMetrics(where.getFont()), Theme.current().scaled(260)));
        where.setToolTipText(target.dir() == null ? null : target.dir().toString());
        place.setToolTipText("Đang lưu " + dir);                  // the words beside it go first when the window is narrow
        where.setForeground(Theme.current().muted);
        to.want(home, target.dir() != null);
    }

    // ------------------------------------------------------------------ beside the last file
    /** V_16.20: which file of before it is compared with. */
    javax.swing.JPopupMenu sinceMenu() {
        ClusterMenu m = ClusterMenu.popup().cluster(Theme.Cluster.VIEW);
        ExportNews.Sum n = desk.made() == null ? null : desk.made().news();
        if (n == null || n.all().isEmpty() || !files.here()) {
            m.off("Chưa có lần xuất nào", Icons::info, "");
            return m.menu();
        }
        LastExports last = LastExports.of(ui.project.store().dir());
        boolean own = last.picked(id()) != 0;
        m.pick("Lần cuối trước hôm nay", "JCrawl tự chọn", !own, () -> since(last, 0));
        m.cluster(Theme.Cluster.ARRANGE);
        for (long at : n.all()) {
            m.pick(OverviewPage.when(at), "", own && at == n.since(), () -> since(last, at));
        }
        return m.menu();
    }

    private void since(LastExports last, long at) {
        last.pick(id(), at);
        desk.later();
    }

    // ------------------------------------------------------------------ the report of a day
    /** V_16.20: today, and the days before that JCrawl still knows something of. */
    javax.swing.JPopupMenu dayMenu() {
        ClusterMenu m = ClusterMenu.popup().cluster(Theme.Cluster.VIEW);
        java.time.LocalDate now = java.time.LocalDate.now(), is = ui.exportPage.day();
        m.pick("Hôm nay", dayText(now), is.equals(now), () -> ui.exportPage.day(null));
        List<java.time.LocalDate> before = !ui.project.ready() ? List.of() : themythofcrawl.export.DayBook.of(ui.project.store().dir()).days().stream().filter(d -> d.isBefore(now)).limit(14).toList();
        for (java.time.LocalDate d : before) {
            m.pick(d.equals(now.minusDays(1)) ? "Hôm qua" : dayName(d), dayText(d), is.equals(d), () -> ui.exportPage.day(d));
        }
        if (before.isEmpty()) {
            m.note("Từ mai chọn được cả ngày hôm nay");
        }
        return m.menu();
    }

    private static String dayText(java.time.LocalDate d) {
        return java.time.format.DateTimeFormatter.ofPattern("dd/MM").format(d);
    }

    private static String dayName(java.time.LocalDate d) {
        return d.getDayOfWeek() == java.time.DayOfWeek.SUNDAY ? "Chủ nhật" : "Thứ " + (d.getDayOfWeek().getValue() + 1);
    }

    /** The name of the file says the day as well. */
    void dayChanged() {
        name();
        refresh();
    }

    private void days() {
        ExportSpec s = desk.spec();
        java.time.LocalDate now = java.time.LocalDate.now(), is = ui.exportPage.day();
        newsLine.setVisible(s.canHaveNews() || s.news());
        dayLine.setVisible(s.ofDay());
        day.setText(is.equals(now) ? "Hôm nay, " + dayText(is) : is.equals(now.minusDays(1)) ? "Hôm qua, " + dayText(is) : dayName(is) + ", " + dayText(is));
        daySays.setForeground(Theme.current().muted);
        daySays.setText(is.equals(now) ? "Tính từ 0 giờ tới lúc này" : "Việc còn chờ là của lúc này");
    }

    private void news(ExportRunner.Made m) {
        ExportNews.Sum n = m == null ? null : m.news();
        boolean on = desk.spec().news(), before = n != null && !n.all().isEmpty();
        if (news.isSelected() != on) {
            news.setSelected(on);
        }
        newsRow.want(news, on || before);
        newsRow.want(since, on && before);
        since.setText(before && n.since() > 0 ? OverviewPage.when(n.since()) : "không đọc được");
        newsSays.setForeground(Theme.current().muted);
        newsSays.setText(n == null ? "" : !before ? "Lần sau xuất file này, bạn sẽ tô được phần mới so với lần này."
                : !on ? "Tô màu dòng mới và ô đổi, thêm sheet Có gì mới. Lần trước: " + OverviewPage.when(n.all().get(0)).toLowerCase(java.util.Locale.ROOT)
                : n.on() ? capital(ReviewPane.news(n)) : "");
    }

    private static String capital(String s) {
        return s.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + s.substring(1);
    }

    // ------------------------------------------------------------------ the rows
    /** @param ids the questions it is about; empty = there are none, null = everything */
    void about(List<String> ids) {
        only = ids == null ? List.of() : ids.isEmpty() ? NOBODY : ids;
    }

    List<String> only() {
        return only;
    }

    /** The rows as they are in the project now, when they are not those already shown. */
    void read(boolean always) {
        if (!files.here()) {
            return;
        }
        ProjectData seen = ui.project.seen();
        if (reading) {
            again |= always || seen != taken || !only.equals(took) || !HereSheets.state(ui).equals(state);
            return;
        }
        List<Object> now = HereSheets.state(ui);
        if (!always && taken != null && seen == taken && only.equals(took) && now.equals(state)) {
            return;
        }
        reading = true;
        ProjectService ps = ui.project;
        ProjectStore store = ps.store();
        ProjectSync sync = ps.sync();
        List<String> about = only;
        HereSheets here = new HereSheets(ui);
        ui.background("export-read", () -> {
            try {
                ProjectData d = seen != null ? seen : ps.buildNow();
                return new Object[] {d, d == null ? null : ExportFiles.extra(store, sync, about, here), ""};
            } catch (RuntimeException | OutOfMemoryError e) {
                return new Object[] {null, null, DialogFrame.message(e)};
            }
        }, r -> {
            reading = false;
            if (ps.ready() && ps.store() == store && r[0] != null) {
                taken = seen;
                took = about;
                state = now;
                desk.with((ProjectData) r[0], (ExportRunner.Extra) r[1]);
            } else if (!((String) r[2]).isEmpty()) {
                empty.setMessage("Không đọc được dự án", (String) r[2]);
            }
            if (again) {
                again = false;
                read(false);
            }
            refresh();
        });
    }

    /** Another project: nothing of the one before stays. */
    void forget() {
        taken = null;
        took = null;
        desk.clear();
    }

    // ------------------------------------------------------------------ showing
    private boolean usable = true;

    /** While the review of this file is open, that is where it is changed. */
    void enable(boolean on) {
        if (on != usable) {
            usable = on;
            for (Component c : List.of(accounts, sheets, lang, pictures, news, since, day, name, place, see, home)) {
                c.setEnabled(on);
            }
        }
    }

    void refresh() {
        ExportSpec s = desk.spec();
        days();
        ProjectData d = desk.data();
        List<String> letters = d == null ? List.of() : d.letters();
        accounts.show(letters.stream().map(l -> new TickLine.Item(l, d.config().accountDisplay(l), "", s.letters().isEmpty() || s.letters().contains(l))).toList());
        boolean many = !s.client() && letters.size() > 1 && s.ofAccounts();
        each.setVisible(many);
        eachSays.setVisible(many);
        eachSays.setForeground(Theme.current().muted);
        if (each.isSelected() != target.each()) {
            each.setSelected(target.each());
        }
        sheets.show(s.sheets().stream().map(x -> new TickLine.Item(x.id(), x.called(s.labels()), ReviewParts.takes(x, d == null ? ExportFiles.config(ui) : d.config()), x.on())).toList());
        lang.setSelectedIndex(s.labels() == Labels.EN ? 1 : 0, false);
        pictures.setText(ReviewPane.says(s.pictures()));
        pictures.setVisible(s.sheets().stream().anyMatch(x -> x.on() && (x.type() == SheetDef.Type.QA || x.type() == SheetDef.Type.QA_DETAIL || x.type() == SheetDef.Type.INFO)));
        tabs.show(desk.tabs(), desk.tab());
        ExportDesk.Seen seen = desk.seen();
        boolean here = seen != null && seen.tab().same(desk.tab());
        if (here || seen == null) {
            table.look(seen);
        }
        ExportRunner.Made m = desk.made();
        boolean some = here && table.shownRows() > 0;
        cards.show(shown, some ? "table" : "none");
        if (!some) {
            if (!desk.wrong().isEmpty()) {
                empty.setMessage("Không dựng được bảng này", desk.wrong());
            } else if (d == null || !here) {
                empty.setMessage("Đang đọc dự án", "");
            } else if (only == NOBODY) {
                empty.setMessage("Không còn câu nào chưa gửi", "Câu hỏi mới viết ở trang Hỏi đáp hoặc trong chi tiết của từng API.");
            } else {
                empty.setMessage("Sheet này chưa có dòng nào", "Chọn sheet khác, hoặc chọn thêm tài khoản.");
            }
        }
        ExportRunner.Size z = desk.size();
        size.say(m == null || z == null ? List.of() : List.of(ReviewPane.part(ReviewPane.size(z) + (desk.tabs().size() > 1 ? ", cả file khoảng " : ", khoảng ") + CarryDialogs.size(m.bytes()))));
        safe.say(m == null ? List.of() : ReviewPane.safe(m));
        changes.say(m == null ? List.of() : ReviewPane.changes(m));
        news(m);
        said.want(see, m != null && !m.secrets().isEmpty());
        notes.show(ReviewPane.notes(ui, files, desk));
        changed.run();
    }

    private void secrets() {
        ReviewParts.secrets(ui, null, desk, f -> {
            desk.tabs().stream().filter(t -> t.name().equals(f.sheet())).findFirst().ifPresent(desk::show);
            table.go(f.row(), f.col());
        });
    }

    /** "Tổng quan, Tổng hợp, Q&A" */
    String sheetNames() {
        return desk.spec().sheets().stream().filter(ExportSpec.Sheet::on).map(s -> s.called(desk.spec().labels())).collect(Collectors.joining(", "));
    }

    // ------------------------------------------------------------------ questions to the user
    @Override
    public int ask(String title, String body, String... options) {
        int a = Ask.showOptionDialog(ui.root(), body, title, JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
        return a == JOptionPane.CLOSED_OPTION ? -1 : a;
    }

    @Override
    public String name(String question, String now) {
        return ui.ask(question, now);
    }
}
