package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import javax.accessibility.AccessibleRole;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportNews;
import themythofcrawl.export.ExportOut;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportStore;
import themythofcrawl.export.Labels;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectWorkbook.Pictures;
import themythofcrawl.project.RowEdits;
import themythofcrawl.project.SheetDef;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.Drawn;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/** V_16.18: what stands in the review window: which design, the columns at the left, the file as it will be at the right, what it comes to below. EDT. */
final class ReviewPane implements ReviewTable.Does, ReviewColumns.Does {
    /** The window around it. */
    interface Host extends ExportFiles.Asks {
        /** Null = there is no window. */
        DialogFrame frame();

        /** @param why the file cannot be made now, "" = it can */
        void can(String why);

        /** The rows are read from the project again; {@code then} runs with the new ones there. */
        void reread(Runnable then);
    }

    /** Words in one line, the numbers among them bold. */
    static final class Words extends Drawn {
        private static final long serialVersionUID = 1L;

        record Part(String text, boolean bold, Function<Theme, Theme.Token> tone) {
        }

        private transient List<Part> parts = List.of();

        Words() {
            super(AccessibleRole.LABEL);
        }

        void say(List<Part> l) {
            if (!l.equals(parts)) {
                parts = l;
                getAccessibleContext().setAccessibleName(text());
                revalidate();
                repaint();
            }
        }

        String text() {
            StringBuilder b = new StringBuilder();
            parts.forEach(p -> b.append(p.text));
            return b.toString();
        }

        @Override
        public Dimension getPreferredSize() {
            Theme t = Theme.current();
            int w = 0;
            for (Part p : parts) {
                w += getFontMetrics(p.bold ? t.boldFont : t.baseFont).stringWidth(p.text);
            }
            return new Dimension(w + 2, getFontMetrics(t.baseFont).getHeight());
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.current();
            int x = 0;
            for (Part p : parts) {
                g.setFont(p.bold ? t.boldFont : t.baseFont);
                FontMetrics fm = g.getFontMetrics();
                g.setColor(p.tone != null ? p.tone.apply(t).text() : p.bold ? t.fg : t.muted);
                g.drawString(p.text, x, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
                x += fm.stringWidth(p.text);
            }
            g.dispose();
        }
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final ExportDesk desk;
    final ReviewTable table;
    final ReviewColumns columns;
    final SheetTabs tabs;
    final BarButton design = new BarButton("").before("Mẫu:"), undo = new BarButton("Hoàn tác").glyph(Icons::undo), redo = new BarButton("Làm lại").glyph(Icons::redirect),
            addRow = new BarButton("Thêm dòng").glyph(Icons::plus), addColumn = new BarButton("Thêm cột").glyph(Icons::plus), pictures = new BarButton("").before("Ảnh:"),
            sheets = new BarButton("Sửa sheet").glyph(Icons::sliders), rows = new BarButton("").before("Hiện:");
    final SegmentedToggle lang = new SegmentedToggle("Tiếng Việt", "English").setFixedHeight(Theme.CONTROL);
    final SearchField find = new SearchField("Tìm trong bảng", 14);
    final Words out = new Words(), changes = new Words(), safe = new Words();
    final LinkButton see = new LinkButton("Xem từng chỗ", t -> t.danger, this::secrets), newer = new LinkButton("Lấy số liệu mới", this::fresh);
    private final JLabel title = new JLabel();
    private final OneRow top = new OneRow(Theme.BAR_PAGE), second = new OneRow(42), last = new OneRow(34);
    private final Notes strip = new Notes();
    private final CardLayout cards = new CardLayout();
    private final JPanel right = new JPanel(cards), left = new JPanel(new BorderLayout());
    private final JButton does = Ui.secondaryBtn("Bỏ lọc", null, this::unfilter);
    private final EmptyState empty = new EmptyState(t -> Icons.document(t.muted, 32), " ", " ", does);
    private final MainPanel ui;
    private final ExportFiles files;
    private final Host host;

    ReviewPane(MainPanel ui, ExportFiles files, ExportDesk desk, Host host) {
        this.ui = ui;
        this.files = files;
        this.desk = desk;
        this.host = host;
        table = new ReviewTable(ui, desk, this);
        columns = new ReviewColumns(desk, this);
        tabs = new SheetTabs(desk::show);
        title.setFont(Theme.current().boldFont);
        design.opens(this::designs);
        pictures.opens(this::pictureMenu);
        rows.opens(this::rowMenu);
        lang.onChange(i -> desk.draft.look(s -> s.lang(i == 1 ? "en" : "vi")));
        lang.setToolTipText("Ngôn ngữ của tên cột, tên sheet và các chữ JCrawl tự ghi");
        undo.setToolTipText("Hoàn tác (Ctrl+Z)");
        redo.setToolTipText("Làm lại (Ctrl+Y)");
        addRow.setToolTipText("Thêm một dòng chỉ có trong file này (Insert)");
        undo.addActionListener(Ui.safe(e -> undo()));
        redo.addActionListener(Ui.safe(e -> redo()));
        addRow.addActionListener(Ui.safe(e -> table.add()));
        addColumn.addActionListener(Ui.safe(e -> ReviewParts.column(ui, host.frame(), desk, desk.tab().sheet(), null, columns.picked() == null ? null : columns.picked().col())));
        sheets.addActionListener(Ui.safe(e -> ReviewParts.sheets(ui, host.frame(), desk)));
        javax.swing.Timer typing = new javax.swing.Timer(200, e -> {
            table.search(find.getText());
            refresh();
        });
        typing.setRepeats(false);
        find.onChange(q -> typing.restart());
        find.setToolTipText("Tìm trong mọi cột của sheet này (Ctrl+F)");
        find.setPreferredSize(new Dimension(Theme.current().scaled(190), Theme.current().scaled(Theme.CONTROL)));
        Ui.key(find, "DOWN", () -> table.table.requestFocusInWindow());
        top.left(title, design, lang).right(undo, redo, addRow, addColumn).squeeze("undo", undo, redo).squeeze("add", addRow, addColumn);
        second.middle(tabs).right(find, rows, pictures, sheets).fold("pictures", pictures).squeeze("sheets", sheets).fold("rows", rows);
        last.left(out, changes, safe, see).right(newer).fold("changes", changes);
        JPanel north = new JPanel(new BorderLayout());
        north.add(line(top, t -> t.surfaceAlt), BorderLayout.NORTH);
        north.add(line(second, t -> t.surface), BorderLayout.CENTER);
        north.add(strip, BorderLayout.SOUTH);
        left.setPreferredSize(new Dimension(Theme.current().scaled(236), 100));
        left.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.current().border));
        left.add(columns.pane);
        table.pane.setBorder(BorderFactory.createEmptyBorder());
        JPanel none = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            public void updateUI() {
                super.updateUI();
                setBackground(Theme.current().surface);
            }
        };
        none.add(empty);
        right.add(table.pane, "table");
        right.add(none, "empty");
        panel.add(north, BorderLayout.NORTH);
        panel.add(left, BorderLayout.WEST);
        panel.add(right, BorderLayout.CENTER);
        JPanel south = line(last, t -> t.surface);
        south.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.current().border));
        panel.add(south, BorderLayout.SOUTH);
        panel.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        desk.onChange(this::refresh);
        refresh();
    }

    private static JPanel line(OneRow r, Function<Theme, java.awt.Color> ground) {
        JPanel p = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            protected void paintComponent(Graphics g) {
                g.setColor(ground.apply(Theme.current()));
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(Theme.current().border);
                g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
            }
        };
        p.add(r);
        return p;
    }

    static String title(ExportSpec s) {
        return (s.client() ? "File gửi khách: " : "File nội bộ: ") + switch (s.id()) {
            case ExportSpec.ASK, ExportSpec.TEAM_ASK -> "Hỏi đáp";
            case ExportSpec.REPORT -> "Báo cáo";
            case ExportSpec.TEAM -> "Báo cáo dự án";
            default -> s.name();
        };
    }

    // ------------------------------------------------------------------ showing
    void refresh() {
        ExportSpec sp = desk.spec();
        title.setText(title(sp));
        design.setText(sp.name());
        lang.setSelectedIndex(sp.labels() == Labels.EN ? 1 : 0, false);
        undo.setEnabled(desk.draft.canUndo());
        redo.setEnabled(desk.draft.canRedo());
        pictures.setText(says(sp.pictures()));
        rows.setText(table.showing().label);
        second.want(pictures, sp.sheets().stream().anyMatch(s -> s.on() && (s.type() == SheetDef.Type.QA || s.type() == SheetDef.Type.QA_DETAIL || s.type() == SheetDef.Type.INFO)));
        tabs.show(desk.tabs(), desk.tab());
        columns.show();
        ExportDesk.Seen seen = desk.seen();
        boolean here = seen != null && seen.tab().same(desk.tab());
        if (here || seen == null) {
            table.look(seen);
            table.arrived();
        }
        ExportSpec.Sheet s = desk.tab() == null ? null : sp.sheet(desk.tab().sheet());
        left.setVisible(s != null && !Columns.of(s.type()).isEmpty());
        addColumn.setEnabled(left.isVisible());
        addRow.setEnabled(table.open());
        find.setEnabled(here && seen.look() != null);
        nothing(here ? seen : null);
        counts();
        strips(s);
        host.can(why());
    }

    /** Words instead of a table without a row. */
    private void nothing(ExportDesk.Seen seen) {
        boolean some = table.shownRows() > 0;
        does.setVisible(!some && table.narrowed());
        String no = some ? "" : none(desk);
        if (some) {
            // the table says it all
        } else if (!no.isEmpty()) {
            empty.setMessage("Mẫu này chưa có số liệu", no);
        } else if (seen == null || desk.data() == null) {
            empty.setMessage(desk.wrong().isEmpty() ? "Đang đọc dự án" : "Không dựng được bảng này", desk.wrong());
        } else if (table.narrowed()) {
            empty.setMessage("Không có dòng nào khớp", "Sheet này có " + seen.table().rows().size() + " dòng.");
        } else if (allSent(desk)) {
            empty.setMessage("Không còn câu nào chưa gửi", "Câu hỏi mới viết ở trang Hỏi đáp hoặc trong chi tiết của từng API.");
        } else {
            empty.setMessage("Sheet này chưa có dòng nào", table.open() ? "Bấm Thêm dòng để tự ghi, hoặc chọn sheet khác." : "Chọn sheet khác ở hàng trên.");
        }
        cards.show(right, some ? "table" : "empty");
    }

    /** What to do before this file has a sheet at all, "" = it has one, or nobody knows yet. */
    static String none(ExportDesk desk) {
        if (desk.made() == null || !desk.tabs().isEmpty()) {
            return "";
        }
        String why = desk.spec().sheets().stream().filter(ExportSpec.Sheet::on).map(s -> desk.extra().here().why(s.type())).filter(w -> !w.isEmpty()).distinct().collect(Collectors.joining(" "));
        return why.isEmpty() ? "Sheet có dữ liệu thì bảng hiện ở đây." : why;
    }

    /** The sheet of the questions has none because each has gone to the client before. */
    static boolean allSent(ExportDesk desk) {
        return desk.extra() != null && desk.extra().only().equals(java.util.Set.copyOf(ExportForm.NOBODY)) && desk.tab() != null
                && desk.spec().sheet(desk.tab().sheet()) != null && desk.spec().sheet(desk.tab().sheet()).type() == SheetDef.Type.QA;
    }

    private void unfilter() {
        find.setText("");
        table.search("");
        table.show(ReviewTable.Show.ALL);
        refresh();
    }

    static Words.Part part(String s) {
        return new Words.Part(s, false, null);
    }

    static Words.Part bold(String s) {
        return new Words.Part(s, true, null);
    }

    /** "28 dòng, 6 cột, 3 ảnh" */
    static String size(ExportRunner.Size z) {
        return z.rows() + " dòng" + (z.cols() > 0 ? ", " + z.cols() + " cột" : "") + (z.pictures() > 0 ? ", " + z.pictures() + " ảnh" : "");
    }

    private void counts() {
        ExportRunner.Made m = desk.made();
        ExportRunner.Size z = desk.size();
        if (m == null || z == null) {
            out.say(List.of(part("Đang tính")));
            changes.say(List.of());
            safe.say(List.of());
            last.want(see, false);
            return;
        }
        List<Words.Part> l = new ArrayList<>(List.of(part(desk.tabs().size() > 1 ? "Sheet này xuất " : "Sẽ xuất "), bold(size(z))));
        if (desk.tabs().size() > 1) {
            l.add(part(", cả file khoảng " + CarryDialogs.size(m.bytes())));
        }
        out.say(l);
        List<Words.Part> did = new ArrayList<>(changes(m));
        if (m.news() != null && m.news().on() && m.news().since() > 0) {
            did.add(part((did.isEmpty() ? "" : ". ") + "So với lần trước: " + news(m.news())));
        }
        changes.say(did);
        safe.say(safe(m));
        last.want(see, !m.secrets().isEmpty());
    }

    /** "Đã bỏ 1 dòng, sửa 2 ô" */
    static List<Words.Part> changes(ExportRunner.Made m) {
        List<Words.Part> c = new ArrayList<>();
        many(c, "Đã bỏ ", m.dropped(), " dòng");
        many(c, "sửa ", m.edited(), " ô");
        many(c, "thêm ", m.added(), " dòng");
        return c;
    }

    /** "3 dòng mới, 12 ô đổi" */
    static String news(ExportNews.Sum n) {
        List<String> l = new ArrayList<>();
        for (Map.Entry<String, Integer> e : List.of(Map.entry(" dòng mới", n.fresh()), Map.entry(" ô đổi", n.changed()), Map.entry(" dòng không còn", n.gone()), Map.entry(" sheet mới", n.sheets()))) {
            if (e.getValue() > 0) {
                l.add(e.getValue() + e.getKey());
            }
        }
        return l.isEmpty() ? "không có gì đổi" : String.join(", ", l);
    }

    static List<Words.Part> safe(ExportRunner.Made m) {
        int n = m.secrets().size();
        return List.of(new Words.Part(n == 0 ? "Không thấy token, cookie hay email trong file" : "Có " + n + " chỗ giống token, mật khẩu, email hoặc địa chỉ nội bộ", false, n == 0 ? t -> t.success : t -> t.danger));
    }

    private static void many(List<Words.Part> to, String verb, int n, String what) {
        if (n > 0) {
            to.add(part((to.isEmpty() ? verb.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + verb.substring(1) : ", " + verb)));
            to.add(bold(String.valueOf(n)));
            to.add(part(what));
        }
    }

    void newer(boolean yes) {
        last.want(newer, yes);
    }

    String why() {
        return why(desk);
    }

    /** The first thing that stops the file. */
    static String why(ExportDesk desk) {
        ExportRunner.Made m = desk.made();
        if (!desk.wrong().isEmpty()) {
            return desk.wrong();
        }
        if (m == null) {
            return "Đang đọc dự án";
        }
        String no = m.problems().stream().filter(ExportRunner.Problem::stops).map(ExportRunner.Problem::text).findFirst().orElse("");
        return !no.isEmpty() ? no : desk.spec().client() && !m.secrets().isEmpty() ? "Còn " + m.secrets().size() + " chỗ giống bí mật, che đi hoặc xác nhận trước" : "";
    }

    private void strips(ExportSpec.Sheet s) {
        strip.show(strips(ui, files, desk, s, this::stale));
    }

    /** @param stale0 goes to a cell the project changed after the user did */
    static List<Notes.Note> strips(MainPanel ui, ExportFiles files, ExportDesk desk, ExportSpec.Sheet s, Runnable stale0) {
        ExportRunner.Made m = desk.made();
        List<Notes.Note> l = new ArrayList<>(notes(ui, files, desk));
        for (ExportRunner.Problem p : m == null ? List.<ExportRunner.Problem>of() : m.problems()) {
            boolean stale = !m.stale().isEmpty() && p.text().contains("chữ gốc");
            l.add(new Notes.Note(p.text() + ".", p.stops() ? Notes.WRONG : Notes.CARE, stale ? "Xem ô đó" : "", stale0));
        }
        if (desk.tab() != null && s == null || s != null && Columns.of(s.type()).isEmpty()) {
            l.add(new Notes.Note("Sheet này JCrawl dựng từ các sheet kia, muốn đổi thì sửa ở sheet có dòng đó.", Notes.PLAIN, "", null));
        }
        return l;
    }

    /** What is to be said about the file as a whole. */
    static List<Notes.Note> notes(MainPanel ui, ExportFiles files, ExportDesk desk) {
        List<Notes.Note> l = new ArrayList<>();
        if (!desk.wrong().isEmpty()) {
            l.add(new Notes.Note("Không dựng được file: " + desk.wrong(), Notes.WRONG, "Thử lại", desk::later));
        }
        ExportStore.Kept k = files.get(desk.spec().id());
        if (k != null && files.here() && ExportStore.behind(k, ExportFiles.config(ui))) {
            l.add(new Notes.Note("Sheet và cột của dự án đã đổi sau khi bạn chỉnh mẫu này.", Notes.NEWS, "Lấy theo dự án", () -> desk.draft.look(x -> files.usual(x).lang(x.lang()))));
        }
        if (k != null && files.behind(k) && !desk.draft.state().equals(files.begins(desk.spec()))) {
            l.add(new Notes.Note("Nhóm có bản mới của mẫu này, bạn đang giữ bản của mình.", Notes.NEWS, "Lấy bản của nhóm", () -> desk.draft.set(files.begins(desk.spec()))));
        }
        return l;
    }

    // ------------------------------------------------------------------ going to a place
    private String goRow, goCol;

    private void go(String sheet, String row, String col) {
        if (table.narrowed()) {
            unfilter();
        }
        if (sheet != null && !sheet.equals(desk.tab().name())) {
            ExportDesk.Tab t = desk.tabs().stream().filter(x -> x.name().equals(sheet)).findFirst().orElse(null);
            if (t != null) {
                goRow = row;
                goCol = col;
                Runnable[] once = new Runnable[1];
                once[0] = () -> {
                    if (desk.seen() != null && desk.seen().tab().same(desk.tab()) && goRow != null) {
                        desk.forget(once[0]);
                        String r = goRow;
                        goRow = null;
                        table.go(r, goCol);
                    }
                };
                desk.onChange(once[0]);
                desk.show(t);
                return;
            }
        }
        table.go(row, col);
    }

    private void stale() {
        ExportRunner.Stale s = desk.made() == null || desk.made().stale().isEmpty() ? null : desk.made().stale().get(0);
        if (s == null) {
            return;
        }
        if (desk.seen() != null && desk.seen().look() != null && desk.seen().look().keys().contains(s.row())) {
            go(null, s.row(), s.col());
            return;
        }
        String col = s.col().replace("@en", "");
        ExportRunner.Made m = desk.made();                       // somewhere else in the file
        m.tables().stream().filter(t -> t.cols().contains(col) && java.util.stream.IntStream.range(0, t.rows().size()).anyMatch(r -> t.cols().get(0).equals(Columns.KEY) && t.key(r).equals(s.row())))
                .findFirst().ifPresentOrElse(t -> go(t.name(), s.row(), s.col()), () -> desk.draft.edit(e -> e.without(s.row(), s.col())));
    }

    private void secrets() {
        ReviewParts.secrets(ui, host.frame(), desk, f -> go(f.sheet(), f.row(), f.col()));
    }

    private void fresh() {
        host.reread(() -> { });
    }

    // ------------------------------------------------------------------ steps
    void undo() {
        if (table.table.isEditing()) {
            table.table.getCellEditor().cancelCellEditing();
        } else {
            desk.draft.undo();
        }
    }

    void redo() {
        table.stopEdit();
        desk.draft.redo();
    }

    /** Everything as it comes, no change of the user; can be taken back like any other step. */
    void reset() {
        table.stopEdit();
        desk.draft.set(files.begins(desk.spec()));
    }

    /** What was changed is kept, thrown away, or the user stays: false. */
    boolean leave() {
        table.stopEdit();
        if (!desk.draft.changed()) {
            return true;
        }
        int a = host.ask("Giữ những gì vừa sửa?", "Giữ lại thì lần sau mở mẫu " + desk.spec().name() + " vẫn còn. Bỏ thay đổi thì mẫu này như lúc bạn vừa mở.", "Giữ lại", "Bỏ thay đổi", "Ở lại");
        if (a == 0) {
            files.keep(desk.draft.state(), false);
            desk.draft.kept();
        }
        return a == 0 || a == 1;
    }

    // ------------------------------------------------------------------ the designs
    private JPopupMenu designs() {
        ExportSpec sp = desk.spec();
        ClusterMenu m = ClusterMenu.popup().cluster(Theme.Cluster.VIEW);
        for (ExportStore.Kept k : files.kept()) {
            if (k.spec().reader() == sp.reader() && ExportOut.asksOnly(k.spec()) == ExportOut.asksOnly(sp) || k.spec().id().equals(sp.id())) {
                m.pick(k.spec().name(), files.whose(k), k.spec().id().equals(sp.id()), () -> use(k.spec().id()));
            }
        }
        table.stopEdit();
        files.items(m, desk.draft, host);
        return m.menu();
    }

    void use(String id) {
        ExportStore.Kept k = files.get(id);
        if (k != null && !id.equals(desk.spec().id()) && leave()) {
            desk.draft.open(files.state(id));
        }
    }

    void saveAs() {
        table.stopEdit();
        files.saveAs(desk.draft, host);
    }

    // ------------------------------------------------------------------ menus of the bar
    static String says(Pictures p) {
        return switch (p) {
            case OWN_SHEET -> "Sheet ảnh riêng";
            case IN_ROW -> "Trong dòng";
            case LINK -> "Chỉ liên kết";
            case NONE -> "Không có ảnh";
        };
    }

    static final int[] SIZES = {220, 320, 480, 800};
    static final String[] SIZE_NAMES = {"Ảnh nhỏ", "Ảnh vừa", "Ảnh lớn", "Ảnh rất lớn"};

    /** Name and most pixels across, for the page in the browser. */
    static List<Object> sizes() {
        return java.util.stream.IntStream.range(0, SIZES.length).<Object>mapToObj(i -> List.of(SIZE_NAMES[i], SIZES[i])).toList();
    }

    private JPopupMenu pictureMenu() {
        return pictureMenu(ui, desk.draft);
    }

    static JPopupMenu pictureMenu(MainPanel ui, ExportDraft draft) {
        ExportSpec sp = draft.spec();
        ClusterMenu m = ClusterMenu.popup().cluster(Theme.Cluster.VIEW);
        boolean hub = ui.project.ready() && ui.project.sync() != null && ui.project.sync().hubOn();
        for (Pictures p : List.of(Pictures.OWN_SHEET, Pictures.IN_ROW, Pictures.LINK, Pictures.NONE)) {
            if (p == Pictures.LINK && sp.client()) {
                m.off(says(p), Icons::redirect, "Khách không mở được thư mục ảnh của nhóm");
            } else {
                String hint = p == Pictures.OWN_SHEET ? "bấm trong bảng để tới ảnh" : p != Pictures.LINK ? "" : hub ? "file nhẹ, ảnh ở thư mục chung của nhóm" : "file nhẹ, ảnh ở thư mục " + ExportRunner.BESIDE + " cạnh file";
                m.pick(says(p), hint, sp.pictures() == p, () -> draft.look(x -> x.pictures(p, x.px())));
            }
        }
        if (sp.pictures() == Pictures.OWN_SHEET || sp.pictures() == Pictures.IN_ROW) {
            m.cluster(Theme.Cluster.ARRANGE);
            for (int i = 0; i < SIZES.length; i++) {
                int px = SIZES[i];
                m.pick(SIZE_NAMES[i], "rộng tối đa " + px + " px", sp.px() == px, () -> draft.look(x -> x.pictures(x.pictures(), px)));
            }
        }
        return m.menu();
    }

    private JPopupMenu rowMenu() {
        ClusterMenu m = ClusterMenu.popup().cluster(Theme.Cluster.VIEW);
        for (ReviewTable.Show s : ReviewTable.Show.values()) {
            if (s == ReviewTable.Show.NEWS && !desk.spec().news() && table.showing() != s) {
                continue;
            }
            m.pick(s.label, "", table.showing() == s, () -> {
                table.show(s);
                refresh();
            });
        }
        if (table.ordered()) {
            m.cluster(Theme.Cluster.ARRANGE);
            m.item("Xếp dòng lại như trong dự án", Icons::undo, table::usualOrder);
        }
        return m.menu();
    }

    // ------------------------------------------------------------------ a column
    @Override
    public boolean sure(String name) {
        return host.ask("Cho khách thấy cột " + name + "?", "Cột này là của nội bộ. Nếu xuất, khách đọc được mọi chữ trong cột.", "Cho khách thấy", "Hủy") == 0;
    }

    @Override
    public void rename(String col) {
        ReviewParts.column(ui, host.frame(), desk, desk.tab().sheet(), col, null);
    }

    @Override
    public void columnMenu(String col, Component on, Point at) {
        menuOf(col).show(on, at.x, at.y);
    }

    JPopupMenu menuOf(String col) {
        String sheet = desk.tab().sheet();
        ExportSpec sp = desk.spec();
        ExportSpec.Sheet s = sp.sheet(sheet);
        ExportSpec.Col c = s.col(col) == null ? ExportSpec.Col.of(col, false) : s.col(col);
        ExportSpec.Stand stand = sp.stand(s, col);
        ClusterMenu m = ClusterMenu.popup();
        m.head(c.called(sp.labels()), c.added() ? "Cột của bạn" : Columns.explain(col)).cluster(Theme.Cluster.ARRANGE);
        if (stand == ExportSpec.Stand.IN) {
            m.item("Không xuất cột này", Icons::hide, () -> columns.set(col, false));
        } else {
            m.item("Cho xuất hiện trong file", Icons::show, () -> columns.set(col, true));
            if (stand == ExportSpec.Stand.NEW) {
                m.item("Không xuất, đừng hỏi lại", Icons::hide, () -> columns.set(col, false));
            }
        }
        m.item(c.added() ? "Sửa cột..." : "Đổi tên...", Icons::edit, () -> rename(col));
        if (columns.canMove(col, -1)) {
            m.item("Đưa sang trái", Icons::arrowUp, () -> columns.move(col, -1));
        }
        if (columns.canMove(col, 1)) {
            m.item("Đưa sang phải", Icons::arrowDown, () -> columns.move(col, 1));
        }
        if (c.width() > 0) {
            m.item("Về độ rộng có sẵn", Icons::undo, () -> desk.draft.look(x -> x.sheet(sheet, k -> k.col(k.col(col).width(0)))));
        }
        if (stand == ExportSpec.Stand.IN) {
            boolean last = frozen(sp, s, col);
            m.check("Cố định tới cột này", last, on -> desk.draft.look(x -> x.sheet(sheet, k -> k.frozen(on ? col : null))));
        }
        m.item("Thêm cột sau cột này...", Icons::plus, () -> ReviewParts.column(ui, host.frame(), desk, sheet, null, col));
        if (c.added()) {
            m.cluster(Theme.Cluster.DANGER);
            m.item("Xóa cột này", Icons::trash, () -> desk.draft.removeColumn(sheet, col));
        }
        return m.menu();
    }

    /** The last one of those that stay at the left when the file is scrolled. */
    static boolean frozen(ExportSpec sp, ExportSpec.Sheet s, String col) {
        List<ExportSpec.Col> l = sp.shown(s).stream().filter(c -> s.cols().indexOf(c) < s.frozen()).toList();
        return !l.isEmpty() && l.get(l.size() - 1).id().equals(col);
    }

    // ------------------------------------------------------------------ a cell
    @Override
    public void said(String text) {
        ui.flash(text);
        if (host.frame() != null) {
            Ui.hint(tabs, text);
        }
    }

    @Override
    public void pictures(String question) {
        ReviewParts.pictures(ui, host.frame(), desk, question);
    }

    @Override
    public void cellMenu(Component on, Point at) {
        cellMenu().show(on, at.x, at.y);
    }

    JPopupMenu cellMenu() {
        ClusterMenu m = ClusterMenu.popup();
        List<ReviewTable.Spot> cells = table.pickedCells();
        ReviewTable.Spot one = table.current();
        List<String> keys = table.pickedRows();
        ExportEdits e = desk.draft.edits();
        m.cluster(Theme.Cluster.ARRANGE);
        if (!cells.isEmpty()) {
            m.item("Sửa chữ", Icons::edit, "F2", table::edit);
            m.item(cells.size() > 1 ? "Xóa chữ trong " + cells.size() + " ô" : "Xóa chữ", Icons::clean, "Backspace", table::clear);
            long mine = cells.stream().filter(c -> e.cell(c.row(), c.col()) != null).count();
            if (mine > 0) {
                m.item(mine > 1 ? "Về chữ gốc, " + mine + " ô" : "Về chữ gốc", Icons::undo, table::original);
            }
            List<String> dyed = table.dyed();
            if (!dyed.isEmpty()) {
                m.item(dyed.size() > 1 ? "Bỏ màu và chữ đậm, " + dyed.size() + " ô" : "Bỏ màu và chữ đậm", Icons::clean, () -> desk.draft.edit(x -> x.look(dyed, l -> Xlsx.Look.NONE)));
            }
            List<ExportRunner.Stale> old = desk.made() == null ? List.of() : desk.made().stale().stream().filter(x -> cells.contains(new ReviewTable.Spot(x.row(), x.col()))).toList();
            if (!old.isEmpty()) {
                m.cluster(Theme.Cluster.REPLACE);
                m.item("Giữ chữ của bạn", Icons::check, () -> desk.draft.edit(x -> x.cells(old.stream().map(o -> new ExportEdits.Change(o.row(), o.col(), o.now(), o.mine())).toList())));
                m.item("Lấy chữ mới của dự án", Icons::refresh, () -> desk.draft.edit(x -> x.without(old.stream().map(o -> ExportEdits.at(o.row(), o.col())).toList())));
            }
            ReviewTable.Spot at = one == null ? null : new ReviewTable.Spot(one.row(), ExportRunner.in(desk.spec().labels(), one.col()));
            if (cells.size() == 1 && e.cell(at.row(), at.col()) != null && canKeep(one)) {
                m.cluster(Theme.Cluster.REPLACE);
                m.item("Lưu luôn vào dự án", Icons::save, () -> intoProject(one));
            }
        }
        if (one != null && ReviewTable.group(one.col()).equals(Columns.Q_IMAGES)) {
            m.item("Ảnh của câu này...", Icons::show, () -> pictures(one.row()));
        }
        List<ExportRunner.Found> bad = desk.made() == null || one == null ? List.of() : desk.made().secrets().stream().filter(x -> x.row().equals(one.row()) && x.col().equals(one.col())).toList();
        if (!bad.isEmpty()) {
            m.cluster(Theme.Cluster.DANGER);
            m.item("Xem chỗ giống bí mật...", Icons::warn, this::secrets);
        }
        if (!keys.isEmpty()) {
            m.cluster(Theme.Cluster.DANGER);
            boolean out0 = table.pickedAreOut();
            m.item((out0 ? "Lấy lại " : "Bỏ ") + (keys.size() == 1 ? "dòng này" : keys.size() + " dòng"), out0 ? Icons::undo : Icons::hide, out0 ? null : "Delete", table::flipPicked);
        }
        m.cluster(Theme.Cluster.VIEW);
        if (table.open()) {
            m.item("Thêm dòng bên dưới", Icons::plus, "Insert", table::add);
            if (!table.narrowed() && !keys.isEmpty()) {
                m.item("Đưa dòng lên", Icons::arrowUp, "Alt+Lên", () -> table.moveRows(-1));
                m.item("Đưa dòng xuống", Icons::arrowDown, "Alt+Xuống", () -> table.moveRows(1));
            }
        }
        m.item("Chép", (c, s) -> Icons.copy(c), "Ctrl+C", table::copy);
        m.item("Dán", Icons::document, "Ctrl+V", table::paste);
        return m.menu();
    }

    /** Only what the user could write in the project as well. */
    private boolean canKeep(ReviewTable.Spot s) {
        ProjectData d = desk.data();
        return d != null && files.here() && (s.col().equals(Columns.NOTE) || s.col().equals(Columns.FN)) && d.row(s.row()) != null || s.col().equals(Columns.Q_QUESTION) && asked(s.row()) != null;
    }

    private Object[] asked(String id) {
        return ui.engine.qaRows().stream().filter(r -> r.item().id().equals(id)).findFirst().map(r -> new Object[] {r.group(), r.item()}).orElse(null);
    }

    void intoProject(ReviewTable.Spot s) {
        String in = ExportRunner.in(desk.spec().labels(), s.col());
        ExportEdits.Cell c = desk.draft.edits().cell(s.row(), in);
        if (c == null || !canKeep(s)) {
            return;
        }
        if (s.col().equals(Columns.Q_QUESTION)) {
            Object[] q = asked(s.row());
            QaItem it = (QaItem) q[1];
            boolean en = desk.spec().labels() == Labels.EN;
            ui.engine.putQa((themythofcrawl.model.ApiGroup) q[0], en ? it.edit().english(c.now()).done() : it.edit().question(c.now()).done());
            ui.qaPage.refresh();
            ui.project.edited();
        } else {
            ProjectData.Row r = desk.data().row(s.row());
            String me = ui.project.me();
            ui.project.edit(List.of(s.col().equals(Columns.NOTE) ? RowEdits.note(r, c.now(), me) : RowEdits.name(r, c.now(), me)), s.col().equals(Columns.NOTE) ? "Ghi chú" : "Tên chức năng");
        }
        host.reread(() -> {
            desk.draft.edit(e -> Objects.equals(e.cell(s.row(), in), c) ? e.without(s.row(), in) : e);
            ui.flash("Đã lưu vào dự án");
        });
    }
}
