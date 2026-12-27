package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

import themythofcrawl.core.Text;
import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportOut;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSet;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.ProjectSync;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.20: several files with one button: which ones, in which language, into which folder. Those for the team are written one after the other from
 * the numbers of one moment; those for the client are looked through as always, once the others are there. EDT; the files are made in the background.
 */
final class SetForm {
    private static final String[] LANGS = {"", "vi", "en"};

    final JPanel panel = new JPanel(new BorderLayout());
    final TickTable<String> table = new TickTable<>("Các file của bộ này", new String[] {"File", "Dành cho", "Đang có", "Ngôn ngữ"}, new int[] {320, 100, 420, 100}, this::ticked);
    final SegmentedToggle lang = new SegmentedToggle("Theo từng mẫu", "Tiếng Việt", "English").setFixedHeight(Theme.CONTROL);
    final JButton place = Ui.secondaryBtn("Đổi chỗ...", null, this::place);
    final BarButton stop = new BarButton("Dừng");
    final Notes notes = new Notes();
    private final LinkButton home = new LinkButton("Về chỗ có sẵn", () -> place(null));
    private final JLabel where = new JLabel(), says = new JLabel();
    private final JProgressBar bar = new JProgressBar();
    private final OneRow to = new OneRow(Theme.CONTROL), foot = new OneRow(Theme.BAR_PAGE);
    private final MainPanel ui;
    private final ExportPage page;
    private ExportSet set;
    private boolean showing;
    private volatile boolean stopped;
    /** What came of the last time, by the set it is about. */
    private String about = "";
    private List<Notes.Note> came = List.of();

    /** One file that was made, or why not. */
    private record Line(ExportDraft.State state, String name, Object got) {
    }

    private record Came(Path dir, List<Line> lines, String wrong) {
    }

    SetForm(MainPanel ui, ExportPage page) {
        this.ui = ui;
        this.page = page;
        table.tall(2, 30, page::pick);
        for (int c : new int[] {2, 4}) {                                      // on a narrow window the wide ones give way
            var col = table.table.getColumnModel().getColumn(c);
            col.setMinWidth(col.getPreferredWidth());
        }
        JScrollPane s = MainPanel.scroll(table.table);
        s.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        s.setPreferredSize(new Dimension(100, 100));
        lang.onChange(i -> {
            if (set != null) {
                page.designs.keep(set.lang(LANGS[i]));
            }
        });
        lang.setToolTipText("Theo từng mẫu: mỗi file giữ ngôn ngữ của mẫu đó");
        OneRow l = new OneRow(Theme.CONTROL).left(lang);
        l.setBorder(BorderFactory.createEmptyBorder());
        to.left(where, home).right(Ui.tall(place));
        to.setBorder(BorderFactory.createEmptyBorder());
        SidePane.Stack rows = new SidePane.Stack(0);
        rows.add(notes);
        rows.add(ExportForm.row("Ngôn ngữ", l));
        rows.add(ExportForm.row("Lưu vào", to));
        JLabel head = new JLabel("Chọn file");
        head.setFont(Theme.current().boldFont);
        OneRow title = new OneRow(Theme.BAR_PAGE).left(head);
        title.setBorder(BorderFactory.createEmptyBorder());
        rows.add(title);
        bar.setPreferredSize(new Dimension(Theme.current().scaled(180), Theme.current().scaled(8)));
        stop.setToolTipText("Dừng sau file đang làm dở");
        stop.addActionListener(Ui.safe(e -> stop()));
        stop.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        foot.setBorder(BorderFactory.createEmptyBorder());
        foot.left(says).right(bar, stop);
        foot.want(bar, false);
        foot.want(stop, false);
        panel.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_1, Theme.SPACE_4, 0, Theme.SPACE_4));
        panel.add(rows, BorderLayout.NORTH);
        panel.add(s, BorderLayout.CENTER);
        panel.add(foot, BorderLayout.SOUTH);
    }

    ExportSet set() {
        return set;
    }

    // ------------------------------------------------------------------ showing
    void open(ExportSet s) {
        if (set == null || !set.id().equals(s.id())) {
            table.table.clearSelection();
        }
        set = s;
        refresh();
    }

    /** Every file of the project a design is there for, in the order of the list at the left. */
    private List<ExportPage.Kind> kinds() {
        return page.all().stream().filter(k -> !k.design().isEmpty()).toList();
    }

    /** Why this file cannot be made now, "" = it can. */
    String no(ExportPage.Kind k) {
        String no = k.no().get();
        if (!no.isEmpty()) {
            return no;
        }
        if (k.id().equals("qa") && page.asks() == 0) {
            return "Chưa có câu hỏi hay ghi chú nào.";
        }
        List<String> l = page.about(k.design());
        return l == null ? "Đang đọc các vòng đã gửi khách." : l == ExportForm.NOBODY ? "Không còn câu nào chưa gửi." : "";
    }

    void refresh() {
        if (set == null) {
            return;
        }
        List<TickTable.Row<String>> rows = new ArrayList<>();
        for (ExportPage.Kind k : kinds()) {
            var spec = page.designs.state(k.design()).spec();
            boolean client = spec.client();
            String no = no(k), now = k.now().get();
            String in = set.lang().isEmpty() ? spec.lang() : set.lang();
            rows.add(new TickTable.Row<>(k.id(), true, List.of(TickTable.Cell.of(k.name()).link("Sửa mẫu"),
                    TickTable.Cell.chip(client ? "Gửi khách" : "Nội bộ", client ? t -> t.accent : t -> t.teal),
                    no.isEmpty() ? TickTable.Cell.of(now) : TickTable.Cell.in(no, t -> t.warning), TickTable.Cell.of("en".equals(in) ? "English" : "Tiếng Việt")), t -> ExportPage.edge(t, k.group())));
        }
        showing = true;
        try {
            List<List<String>> now = rows.stream().map(r -> java.util.stream.Stream.concat(java.util.stream.Stream.of(r.key()), r.cells().stream().map(TickTable.Cell::text)).toList()).toList();
            if (!now.equals(shown)) {
                shown = now;
                table.show(rows);
            }
            table.tick(rows.stream().map(TickTable.Row::key).filter(id -> set.designs().contains(id(id))).toList());
        } finally {
            showing = false;
        }
        lang.setSelectedIndex(set.lang().isEmpty() ? 0 : set.lang().equals("vi") ? 1 : 2, false);
        Path d = dir();
        where.setText(d == null ? "trong một thư mục mới của bao-cao/" + FOLDER : BarButton.clip("trong " + d, where.getFontMetrics(where.getFont()), Theme.current().scaled(420)));
        where.setToolTipText(d == null ? null : d.toString());
        where.setForeground(Theme.current().muted);
        to.want(home, d != null);
        notes.show(about.equals(set.id()) ? came : List.of());
        says();
        page.buttons();
    }

    /** What the table was filled with, to leave it alone when nothing is different. */
    private List<List<String>> shown = List.of();

    private String id(String kind) {
        return kinds().stream().filter(k -> k.id().equals(kind)).map(ExportPage.Kind::design).findFirst().orElse("");
    }

    private void ticked() {
        if (showing || set == null) {
            return;
        }
        Set<String> on = table.ticked();
        page.designs.keep(set.designs(kinds().stream().filter(k -> on.contains(k.id())).map(ExportPage.Kind::design).toList()));
    }

    /** The files of the set that can be made. What went to the client is read again every minute: a file that waits for that is one of them. */
    List<ExportPage.Kind> can() {
        return set == null ? List.of() : kinds().stream().filter(k -> set.designs().contains(k.design()) && (no(k).isEmpty() || waits(k))).toList();
    }

    /** It is not known yet what has gone out before, only for a moment. */
    private boolean waits(ExportPage.Kind k) {
        return k.no().get().isEmpty() && page.about(k.design()) == null;
    }

    private boolean client(ExportPage.Kind k) {
        return page.designs.state(k.design()).spec().client();
    }

    /** What the button says. */
    String button() {
        List<ExportPage.Kind> l = can();
        long clients = l.stream().filter(this::client).count();
        return running ? "Đang xuất" : clients == l.size() && clients > 0 ? "Duyệt và xuất " + (clients == 1 ? "file..." : clients + " file...") : l.isEmpty() ? "Xuất file" : "Xuất " + l.size() + " file";
    }

    private void says() {
        if (running) {
            return;
        }
        int all = set.designs().isEmpty() ? 0 : (int) kinds().stream().filter(k -> set.designs().contains(k.design())).count(), can = can().size();
        long clients = can().stream().filter(this::client).count();
        String s = all == 0 ? "Chưa chọn file nào" : can == all ? "Đã chọn " + all + " file" : "Đã chọn " + all + " file, " + (all - can) + " file chưa có số liệu nên lần này không có";
        says.setText(s + (clients == 0 ? "" : clients == can ? ". File gửi khách mở cửa sổ duyệt trước khi ra file" : ". File gửi khách mở cửa sổ duyệt sau khi các file khác xong"));
        says.setToolTipText(says.getText());
        says.setForeground(Theme.current().muted);
    }

    // ------------------------------------------------------------------ where they go
    static final String FOLDER = "nhieu-file";

    /** The folder the user chose for this set, null = a new one every time. */
    Path dir() {
        String s = set == null || !page.designs.here() ? null : ui.uiPrefs.get(page.form.key(set.id()));
        try {
            return Text.blank(s) ? null : Path.of(s);
        } catch (java.nio.file.InvalidPathException e) {
            return null;
        }
    }

    private void place() {
        if (set == null || !page.designs.here()) {
            return;
        }
        JFileChooser fc = Ask.fileChooser((dir() == null ? ui.project.store().dir() : dir()).toFile());
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle("Chọn thư mục cho các file của bộ này");
        if (fc.showOpenDialog(Ui.ownerWindow(ui.root())) == JFileChooser.APPROVE_OPTION && fc.getSelectedFile() != null) {
            place(fc.getSelectedFile().toPath().toAbsolutePath());
        }
    }

    void place(Path p) {
        ui.uiPrefs.set(page.form.key(set.id()), p == null ? "" : p.toString());
        refresh();
    }

    // ------------------------------------------------------------------ the files
    private boolean running;
    /** The button was pressed, and the files are made as soon as everything is read. */
    private boolean asked;

    boolean running() {
        return running;
    }

    void stop() {
        stopped = true;
        stop.setEnabled(false);
    }

    /** The files for the team first, all from one look at the project; then one review after the other for the client. */
    void run() {
        List<ExportPage.Kind> l = can();
        if (running || l.isEmpty() || !page.designs.here()) {
            return;
        }
        ExportSet s = set;
        if (l.stream().anyMatch(this::waits)) {
            if (!asked) {
                asked = true;
                ui.clientPage.whenReady(() -> {
                    asked = false;
                    if (set == s) {
                        run();
                    }
                });
            }
            return;
        }
        String as = s.lang();
        List<Line> team = new ArrayList<>();
        Deque<String> clients = new ArrayDeque<>();
        List<ExportFiles.Target> targets = new ArrayList<>();
        Path picked = dir();
        for (ExportPage.Kind k : l) {
            ExportDraft.State st = page.designs.state(k.design());
            if (st.spec().client()) {
                clients.add(k.design());
            } else {
                team.add(new Line(new ExportDraft.State(as.isEmpty() ? st.spec() : st.spec().lang(as), st.edits()), k.name(), null));
                targets.add(page.form.kept(k.design()));
            }
        }
        ProjectService ps = ui.project;
        ProjectStore store = ps.store();
        ProjectSync sync = ps.sync();
        HereSheets here = new HereSheets(ui);
        about = s.id();
        came = List.of();
        notes.show(came);
        stopped = false;
        running(true);
        bar.setMaximum(Math.max(1, team.size()));
        step(0, team);
        ui.background("export-set", () -> {
            List<Line> out = new ArrayList<>();
            Path dir = null;
            try {
                dir = picked != null ? picked : ExportOut.free(store.reportsDir(FOLDER), ProjectStore.safe(s.name()).replaceAll("\\s+", "_") + "_" + LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd")), "");
                ProjectData d = team.isEmpty() ? null : ps.buildNow();
                if (d == null && !team.isEmpty()) {
                    return new Came(dir, out, "Workspace này chưa lưu trên đĩa.");
                }
                ExportRunner.Extra x = team.isEmpty() ? null : ExportFiles.extra(store, sync, List.of(), here);
                for (int i = 0; i < team.size() && !stopped; i++) {
                    int n = i;
                    SwingUtilities.invokeLater(() -> step(n, team));
                    Line t = team.get(i);
                    out.add(new Line(t.state, t.name, ExportFiles.tryWrite(ps, store, t.state, d, x, new ExportFiles.Target("", dir, targets.get(i).each()))));
                }
                return new Came(dir, out, "");
            } catch (RuntimeException | OutOfMemoryError e) {
                return new Came(dir, out, "Không đọc được dự án: " + DialogFrame.message(e));
            }
        }, r -> {
            running(false);
            boolean still = page.designs.here() && ps.store() == store;
            List<Path> made = new ArrayList<>();
            List<Notes.Note> no = new ArrayList<>();
            if (!r.wrong.isEmpty()) {
                no.add(new Notes.Note(r.wrong, Notes.WRONG, "", null));
            }
            for (Line x : r.lines) {
                if (x.got instanceof ExportFiles.Done ok) {
                    made.addAll(ok.out().files());
                    ok.out().files().forEach(f -> page.wrote(f.toFile(), x.state.spec().id()));
                    if (still) {
                        page.designs.keep(page.designs.state(x.state.spec().id()), true);
                    }
                } else {
                    no.add(new Notes.Note(x.name + ": " + x.got, Notes.WRONG, still ? "Xem mẫu này" : "", () -> page.open(kind(x.state.spec().id()))));
                }
            }
            if (stopped && r.lines.size() < team.size()) {
                no.add(new Notes.Note("Đã dừng, còn " + (team.size() - r.lines.size()) + " file chưa xuất.", Notes.CARE, "", null));
            }
            came = no;
            if (!made.isEmpty()) {
                page.done(r.dir, made.size());
            }
            refresh();
            if (still && !stopped) {
                next(clients, as, r.dir, clients.size());
            }
        });
    }

    private String kind(String design) {
        return kinds().stream().filter(k -> k.design().equals(design)).map(ExportPage.Kind::id).findFirst().orElse("");
    }

    /** One file for the client after the other; when the user leaves one without a file, the rest is not opened. */
    private void next(Deque<String> l, String as, Path dir, int of) {
        if (l.isEmpty()) {
            return;
        }
        String design = l.poll();
        page.review(design, as, dir, made -> {
            if (made) {
                next(l, as, dir, of);
            } else {
                List<Notes.Note> no = new ArrayList<>(came);
                no.add(new Notes.Note("Chưa có " + (l.isEmpty() ? "file gửi khách" : l.size() + 1 + " file gửi khách") + " vì bạn đã đóng cửa sổ duyệt.", Notes.CARE, "", null));
                came = no;
                refresh();
            }
        });
    }

    private void running(boolean on) {
        running = on;
        foot.want(bar, on);
        foot.want(stop, on);
        stop.setEnabled(on);
        table.table.setEnabled(!on);
        lang.setEnabled(!on);
        place.setEnabled(!on);
        home.setEnabled(!on);
        page.writing(on);
    }

    private void step(int i, List<Line> of) {
        bar.setValue(i);
        says.setText(of.isEmpty() ? "" : "Đang xuất file " + (i + 1) + " trên " + of.size() + ": " + of.get(i).name);
        says.setForeground(Theme.current().fg);
    }

    /** Another project, or JCrawl goes. */
    void leave() {
        stopped = true;
        came = List.of();
        about = "";
        set = null;
        shown = List.of();
    }
}
