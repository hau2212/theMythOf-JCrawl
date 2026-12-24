package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;

import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.Timer;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;

import themythofcrawl.excel.ListFile;
import themythofcrawl.excel.TargetList;
import themythofcrawl.excel.XlsxFill;
import themythofcrawl.export.ClientFill;
import themythofcrawl.export.ClientFill.Cell;
import themythofcrawl.export.ClientFill.Design;
import themythofcrawl.export.ClientFill.Line;
import themythofcrawl.export.ClientFill.Plan;
import themythofcrawl.export.ClientFill.Put;
import themythofcrawl.export.ClientFill.State;
import themythofcrawl.export.Labels;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.ui.kit.Drawn;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/** V_16.18 (Q1): what goes into which column of the client's own file, and every row as it will be. The window is {@link FillDialog}. EDT. */
final class FillForm {
    /** Which rows are shown. */
    enum Show {
        WRITTEN("Sẽ điền"), KEPT("Giữ nguyên"), UNKNOWN("Không có trong dự án"), ALL("Tất cả");

        final String say;

        Show(String say) {
            this.say = say;
        }

        boolean has(Line l) {
            return switch (this) {
                case WRITTEN -> l.has(State.NEW, State.OVER);
                case KEPT -> l.has(State.KEPT, State.FORMULA, State.JOINED);
                case UNKNOWN -> !l.known();
                case ALL -> true;
            };
        }
    }

    /** An entry of a list to choose from. */
    record Pick<T>(T is, String text) {
        @Override
        public String toString() {
            return text;
        }
    }

    /** What was read, and when the file was as it was read. */
    private record Read(ListFile file, XlsxFill.Look look, ProjectData data, Design design, long at, long size, String wrong) {
    }

    /** One line: this goes there. */
    final class Row extends JPanel {
        private static final long serialVersionUID = 1L;
        final JComboBox<Pick<String>> what = new JComboBox<>();
        final JComboBox<Pick<Integer>> to = new JComboBox<>();
        final JTextField name = new JTextField(16);
        final JButton away = Ui.secondaryBtn("Bỏ", null, () -> drop(this));

        Row(Put p) {
            super(new FlowLayout(FlowLayout.LEFT, 0, 2));
            setOpaque(false);
            all.forEach(x -> what.addItem(new Pick<>(x, says(x))));
            for (int i = 0; i < what.getItemCount(); i++) {
                if (what.getItemAt(i).is.equals(p.what())) {
                    what.setSelectedIndex(i);
                }
            }
            List<String> cols = file.columns();
            for (int c = 0; c < cols.size(); c++) {
                if (c == p.col() || !file.guess.cols().containsValue(c)) {       // not where the list itself is read from
                    to.addItem(new Pick<>(c, "cột " + cols.get(c)));
                }
            }
            to.addItem(new Pick<>(ClientFill.NEW, "cột mới, bên phải bảng"));
            for (int i = 0; i < to.getItemCount(); i++) {
                if (to.getItemAt(i).is == p.col()) {
                    to.setSelectedIndex(i);
                }
            }
            name.setText(p.heading());
            name.setToolTipText("Tên của cột mới");
            name.getAccessibleContext().setAccessibleName("Tên cột mới");
            what.getAccessibleContext().setAccessibleName("Điền gì");
            to.getAccessibleContext().setAccessibleName("Vào cột");
            what.setPrototypeDisplayValue(new Pick<>("", "Kết luận phân quyền (nội bộ)  "));
            to.setPrototypeDisplayValue(new Pick<>(0, "cột mới, bên phải bảng  "));
            away.setToolTipText("Không điền cột này");
            for (Component c : new Component[] {new JLabel("Điền"), what, new JLabel("vào"), to, name, Ui.tall(away)}) {
                Dimension d = c.getPreferredSize();
                c.setPreferredSize(new Dimension(d.width, Theme.current().scaled(Theme.CONTROL)));
                add(c);
                add(javax.swing.Box.createHorizontalStrut(Theme.SPACE_2));
            }
            looks();
            what.addActionListener(Ui.safe(e -> {
                if (!setting) {
                    if (usual(name.getText())) {                 // a name nobody typed follows what is in the column
                        name.setText(ClientFill.heading(data, what().is, labels()));
                    }
                    touched();
                }
            }));
            to.addActionListener(Ui.safe(e -> {
                if (!setting) {
                    if (col() == ClientFill.NEW) {
                        name.setText(ClientFill.heading(data, what().is, labels()));
                    }
                    looks();
                    touched();
                }
            }));
            Ui.onType(name, () -> {
                if (!setting) {
                    soon.restart();
                }
            });
        }

        private void looks() {
            name.setVisible(col() == ClientFill.NEW && file.guess.headerRow() >= 0);
            revalidate();
        }

        Pick<String> what() {
            return (Pick<String>) what.getItemAt(Math.max(0, what.getSelectedIndex()));
        }

        int col() {
            return to.getItemAt(Math.max(0, to.getSelectedIndex())).is;
        }

        Put put() {
            int c = col();
            List<String> heads = file.guess.headerRow() < 0 ? List.of() : file.guess.headers();
            return new Put(c, c == ClientFill.NEW ? name.getText().strip() : c < heads.size() ? heads.get(c) : "", what().is);
        }
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final JTextField name = new JTextField();
    final JComboBox<String> sheet = new JComboBox<>();
    final JComboBox<Pick<Integer>> path = new JComboBox<>(), method = new JComboBox<>();
    final JButton other = Ui.secondaryBtn("Chọn file khác...", null, this::choose);
    final JButton more = Ui.secondaryBtn("Thêm một cột", null, this::add);
    final SegmentedToggle over = new SegmentedToggle("Giữ nguyên", "Ghi thay"), lang = new SegmentedToggle("Tiếng Việt", "Tiếng Anh"),
            shown = new SegmentedToggle(java.util.Arrays.stream(Show.values()).map(s -> s.say).toArray(String[]::new));
    final JCheckBox cover = new JCheckBox("Che token và mật khẩu");
    final LinkButton said = new LinkButton("Chữ cho từng kết quả...", this::openWords);
    final Table table = new Table();
    final List<Row> rows = new ArrayList<>();
    private final SidePane.Stack puts = new SidePane.Stack(0);
    private final JScrollPane scroll = MainPanel.scroll(table);
    private final MainPanel ui;
    private final Runnable changed;
    private final Timer soon = new Timer(220, Ui.safe(e -> touched()));
    /** Opens the window with the words of each result. */
    Runnable words = () -> { };
    ListFile file;
    XlsxFill.Look look;
    ProjectData data;
    Design design;
    Plan plan;
    private List<String> all = List.of();
    private long at, size;
    private int turn;
    private boolean setting, working;
    private String wrong = "", note = "";

    /** @param changed there is something else to see, to say or to do */
    FillForm(MainPanel ui, Runnable changed) {
        this.ui = ui;
        this.changed = changed;
        soon.setRepeats(false);
        name.setEditable(false);
        name.getAccessibleContext().setAccessibleName("File của khách");
        sheet.getAccessibleContext().setAccessibleName("Sheet");
        path.getAccessibleContext().setAccessibleName("Cột có Path");
        method.getAccessibleContext().setAccessibleName("Cột có Method");
        Theme t = Theme.current();
        JPanel in = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        in.setOpaque(false);
        for (Component c : new Component[] {new JLabel("Sheet"), sheet, new JLabel("Path ở"), path, new JLabel("Method ở"), method}) {
            if (c instanceof JComboBox<?> b) {
                b.setPreferredSize(new Dimension(t.scaled(170), t.scaled(Theme.CONTROL)));
            }
            in.add(c);
            in.add(javax.swing.Box.createHorizontalStrut(c instanceof JLabel ? Theme.SPACE_2 : Theme.SPACE_4));
        }
        JPanel from = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        from.setOpaque(false);
        from.add(name, BorderLayout.CENTER);
        from.add(Ui.tall(other), BorderLayout.EAST);
        JPanel add = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 2));
        add.setOpaque(false);
        add.add(Ui.tall(more));
        SidePane.Stack what = new SidePane.Stack(0);
        what.add(puts);
        what.add(add);
        cover.setOpaque(false);
        cover.setToolTipText("Chữ giống token, mật khẩu, khóa trong ghi chú và câu hỏi được thay bằng [đã che]");
        over.setOptionTooltip(0, "Ô nào khách đã ghi thì để yên");
        over.setOptionTooltip(1, "Thay chữ đang có trong ô bằng kết quả của JCrawl. Ô có công thức và ô gộp vẫn giữ.");
        over.setFixedHeight(Theme.CONTROL);
        lang.setFixedHeight(Theme.CONTROL);
        shown.setFixedHeight(Theme.CONTROL);
        SidePane.Stack north = new SidePane.Stack(0);
        north.add(line("File của khách", from));
        north.add(line("Đọc từ", in));
        north.add(line("Điền gì", what));
        north.add(line("Ô đã có chữ", side(over, cover)));
        north.add(line("Ngôn ngữ", side(lang, said)));
        OneRow head = new OneRow(Theme.BAR_PAGE);
        head.setBorder(javax.swing.BorderFactory.createEmptyBorder());
        head.left(Ui.bold("Xem trước"), shown);
        north.add(head);
        panel.setOpaque(false);
        panel.add(north, BorderLayout.NORTH);
        scroll.setPreferredSize(new Dimension(200, t.scaled(230)));
        scroll.setMinimumSize(new Dimension(200, t.scaled(110)));
        panel.add(scroll, BorderLayout.CENTER);
        sheet.addActionListener(Ui.safe(e -> {
            if (!setting && file != null && sheet.getSelectedIndex() >= 0 && sheet.getSelectedIndex() != file.sheet) {
                ListFile f = file;
                int i = sheet.getSelectedIndex();
                read(f.path, () -> ListFile.sheet(f.path, f.sheets, i, ui.engine.targets()));
            }
        }));
        path.addActionListener(Ui.safe(e -> column("path", path)));
        method.addActionListener(Ui.safe(e -> column("method", method)));
        over.onChange(i -> touched());
        cover.addActionListener(Ui.safe(e -> touched()));
        lang.onChange(i -> language());
        shown.onChange(i -> table.fresh());
        enable();
    }

    private static JPanel side(Component... cs) {
        JPanel p = new JPanel(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_3, 0));
        p.setOpaque(false);
        p.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, -Theme.SPACE_3, 0, 0));
        for (Component c : cs) {
            p.add(c);
        }
        return p;
    }

    private static JPanel line(String title, Component c) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        JLabel l = Ui.bold(title);
        l.setVerticalAlignment(JLabel.TOP);
        l.setBorder(javax.swing.BorderFactory.createEmptyBorder(Theme.current().scaled(7), 0, 0, 0));
        l.setPreferredSize(new Dimension(Theme.current().scaled(112), Theme.current().scaled(Theme.CONTROL)));
        p.add(l, BorderLayout.WEST);
        p.add(c, BorderLayout.CENTER);
        p.setBorder(javax.swing.BorderFactory.createCompoundBorder(javax.swing.BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.current().grid),
                javax.swing.BorderFactory.createEmptyBorder(6, 0, 6, 0)));
        return p;
    }

    /** What can go into a column, in the words of the screen. */
    private String says(String what) {
        return what.equals(ClientFill.EVERY) ? "Kết quả của mọi tài khoản" : ClientFill.heading(data, what, Labels.VI) + (themythofcrawl.project.Columns.internal(what) ? " (nội bộ)" : "");
    }

    private Labels labels() {
        return lang.selectedIndex() == 1 ? Labels.EN : Labels.VI;
    }

    /** One of the names JCrawl gives by itself. */
    private boolean usual(String heading) {
        return heading.isBlank() || all.stream().anyMatch(x -> heading.equals(ClientFill.heading(data, x, Labels.VI)) || heading.equals(ClientFill.heading(data, x, Labels.EN)));
    }

    // ------------------------------------------------------------------ reading
    private void choose() {
        Path p = pick(ui, file == null ? null : file.path);
        if (p != null) {
            start(p);
        }
    }

    static Path pick(MainPanel ui, Path near) {
        javax.swing.JFileChooser fc = Ask.fileChooser(near == null ? null : near.toAbsolutePath().getParent().toFile());
        fc.setDialogTitle("Chọn file Excel của khách");
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Excel (.xlsx, .xlsm)", "xlsx", "xlsm"));
        return fc.showOpenDialog(Ui.ownerWindow(ui.root())) == javax.swing.JFileChooser.APPROVE_OPTION && fc.getSelectedFile() != null ? fc.getSelectedFile().toPath() : null;
    }

    void start(Path p) {
        read(p, () -> ListFile.open(p, ui.engine.targets()));
    }

    private void read(Path from, Callable<ListFile> how) {
        int mine = ++turn;
        working = true;
        wrong = "";
        note = "Đang đọc " + from.getFileName();
        if (file == null) {
            name.setText(from.getFileName().toString());
        }
        ProjectService ps = ui.project;
        ProjectStore store = ps.store();
        ProjectData seen = ps.seen();
        enable();
        ui.background("export-fill-read", () -> {
            try {
                long when = Files.exists(from) ? Files.getLastModifiedTime(from).toMillis() : 0, big = Files.exists(from) ? Files.size(from) : 0;
                ListFile f = how.call();
                XlsxFill.Look l = XlsxFill.look(f.path, f.sheet);
                ProjectData d = seen != null ? seen : ps.buildNow();
                Design x = ClientFill.kept(store.dir(), f.path, f.sheets.get(f.sheet));
                x = x == null ? ClientFill.first(d, f, l) : ClientFill.again(x, d, f);
                return new Read(f, l, d, x, when, big, "");
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                return new Read(null, null, null, null, 0, 0, DialogFrame.message(e));
            }
        }, r -> {
            if (mine != turn) {
                return;
            }
            working = false;
            note = "";
            if (r.file == null) {
                wrong = r.wrong;
                if (file != null) {                          // the one of before is still there
                    setting = true;
                    sheet.setSelectedIndex(file.sheet);
                    setting = false;
                }
                enable();
                return;
            }
            at = r.at;
            size = r.size;
            file = r.file;
            look = r.look;
            data = r.data;
            all = ClientFill.all(data);
            design = r.design;
            fill();
            compute();
        });
    }

    /** Everything on the form says what the file and the design are now. */
    private void fill() {
        setting = true;
        try {
            name.setText(file.path.getFileName().toString());
            name.setToolTipText(file.path.toString());
            sheet.setModel(new DefaultComboBoxModel<>(file.sheets.toArray(new String[0])));
            sheet.setSelectedIndex(file.sheet);
            columns(path, "path");
            columns(method, "method");
            over.setSelectedIndex(design.over() ? 1 : 0, false);
            lang.setSelectedIndex(design.lang().equals("en") ? 1 : 0, false);
            cover.setSelected(design.cover());
            rows.clear();
            puts.removeAll();
            for (Put p : design.puts()) {
                Row r = new Row(p);
                rows.add(r);
                puts.add(r);
            }
            puts.revalidate();
            puts.repaint();
        } finally {
            setting = false;
        }
    }

    private void columns(JComboBox<Pick<Integer>> c, String field) {
        List<String> l = file.columns();
        Integer is = file.guess.cols().get(field);
        c.removeAllItems();
        c.addItem(new Pick<>(-1, "Không có"));
        for (int i = 0; i < l.size(); i++) {
            c.addItem(new Pick<>(i, "cột " + l.get(i)));
        }
        c.setSelectedIndex(is == null || is >= l.size() ? 0 : is + 1);
    }

    /** Another column holds the paths or the methods. */
    private void column(String field, JComboBox<Pick<Integer>> c) {
        if (setting || file == null || c.getSelectedIndex() < 0) {
            return;
        }
        file = file.as(file.with(file.guess, field, c.getItemAt(c.getSelectedIndex()).is));
        design = now();
        design = design.puts(design.puts().stream().filter(p -> !file.guess.cols().containsValue(p.col())).toList());
        fill();
        compute();
    }

    // ------------------------------------------------------------------ choosing
    /** What the form says. */
    private Design now() {
        return new Design(rows.stream().map(Row::put).toList(), over.selectedIndex() == 1, cover.isSelected(), labels() == Labels.EN ? "en" : "vi", design.words());
    }

    private void touched() {
        soon.stop();
        if (setting || file == null) {
            return;
        }
        design = now();
        compute();
    }

    /** The other language: the words and names that were the usual ones become the usual ones of that language. */
    private void language() {
        if (setting || file == null) {
            return;
        }
        Labels was = design.labels(), to = labels();
        Map<AccStatus, String> w = new EnumMap<>(design.words()), before = ClientFill.words(was), after = ClientFill.words(to);
        w.replaceAll((s, x) -> x.equals(before.get(s)) ? after.get(s) : x);
        setting = true;
        rows.forEach(r -> {
            if (r.col() == ClientFill.NEW && usual(r.name.getText())) {
                r.name.setText(ClientFill.heading(data, r.what().is, to));
            }
        });
        setting = false;
        design = design.words(w);
        touched();
    }

    private void openWords() {
        words.run();
    }

    void words(Map<AccStatus, String> w) {
        design = now().words(w);
        compute();
    }

    /** The next thing that is not in a column yet. */
    private void add() {
        if (file == null) {
            return;
        }
        design = now();
        Set<String> has = new HashSet<>();
        design.puts().forEach(p -> has.add(p.what()));
        String what = all.stream().filter(x -> !has.contains(x)).findFirst().orElse(all.get(0));
        List<Put> l = new ArrayList<>(design.puts());
        l.add(new Put(ClientFill.NEW, ClientFill.heading(data, what, labels()), what));
        design = design.puts(l);
        fill();
        compute();
    }

    private void drop(Row r) {
        rows.remove(r);
        design = now();
        fill();
        compute();
    }

    // ------------------------------------------------------------------ working it out
    /** What keeps the file from being made, "" = nothing. */
    String wrong() {
        if (!wrong.isEmpty() || file == null) {
            return wrong;
        }
        if (!file.guess.cols().containsKey("path")) {
            return "Không thấy cột nào chứa đường dẫn API. Chọn ở ô Path, hoặc chọn sheet khác.";
        }
        if (rows.isEmpty()) {
            return "Chưa chọn cột nào để điền. Bấm Thêm một cột.";
        }
        Set<Integer> used = new HashSet<>();
        for (Row r : rows) {
            if (r.col() != ClientFill.NEW && !used.add(r.col())) {
                return "Có hai dòng cùng điền vào " + r.to.getSelectedItem() + ". Đổi một dòng sang cột khác.";
            }
            if (r.col() == ClientFill.NEW && file.guess.headerRow() >= 0 && r.name.getText().isBlank()) {
                return "Đặt tên cho cột mới.";
            }
        }
        return plan != null && !working && plan.written() == 0 ? nothing() : "";
    }

    private String nothing() {
        return plan.lines().isEmpty() ? "Sheet này không có dòng nào là API. Chọn sheet khác hoặc đổi cột Path."
                : plan.unknown() == plan.lines().size() ? "Không dòng nào trong file có trong dự án. Kiểm tra lại file, sheet và cột Path."
                : plan.cells(State.KEPT) > 0 ? "Không còn ô trống nào để điền. Chọn Ghi thay nếu muốn thay chữ đang có." : "Không có gì mới để điền vào file này.";
    }

    /** What the user should know, "" = nothing. */
    String note() {
        if (!note.isEmpty() || plan == null || working) {
            return note;
        }
        List<String> l = new ArrayList<>();
        for (int i = 0; i < plan.puts().size(); i++) {
            String ok = plan.refused(i);
            if (!ok.isEmpty()) {
                l.add("Cột " + table.letter(i) + " chỉ nhận: " + ok + ". Bấm Chữ cho từng kết quả để đổi cho khớp.");
            }
        }
        if (plan.covered() > 0) {
            l.add("Đã che " + plan.covered() + " ô có chữ giống token hoặc mật khẩu.");
        }
        return String.join(" ", l);
    }

    /** What will be in the copy, in a few words. */
    String count() {
        if (plan == null || !wrong().isEmpty()) {
            return "";
        }
        int k = plan.cells(State.KEPT) + plan.cells(State.FORMULA) + plan.cells(State.JOINED), o = plan.cells(State.OVER);
        return "Điền " + plan.written() + " ô" + (o == 0 ? "" : ", " + o + " ô thay chữ cũ") + (k == 0 ? "" : ", giữ nguyên " + k + " ô");
    }

    boolean ready() {
        return plan != null && !working && wrong().isEmpty();
    }

    /** Off the EDT; only the last one asked for is shown. */
    private void compute() {
        int mine = ++turn;
        working = true;
        ProjectData d = data;
        ListFile f = file;
        XlsxFill.Look l = look;
        Design x = design;
        enable();
        ui.background("export-fill-look", () -> {
            try {
                return ClientFill.plan(d, f, l, x);
            } catch (RuntimeException | OutOfMemoryError e) {
                return DialogFrame.message(e);
            }
        }, p -> {
            if (mine != turn) {
                return;
            }
            working = false;
            plan = p instanceof Plan ok ? ok : null;
            wrong = p instanceof String s ? "Không tính được: " + s : "";
            seen();
            enable();
        });
    }

    private void seen() {
        int first = -1;
        for (Show s : Show.values()) {
            int n = plan == null ? 0 : (int) plan.lines().stream().filter(s::has).count();
            shown.setOptionText(s.ordinal(), s.say + " (" + n + ")");
            first = first < 0 && n > 0 ? s.ordinal() : first;
        }
        if (plan != null && first >= 0 && plan.lines().stream().noneMatch(Show.values()[shown.selectedIndex()]::has)) {
            shown.setSelectedIndex(first, false);
        }
        table.columns();
    }

    private void enable() {
        boolean on = file != null;
        for (Component c : new Component[] {path, method, more, over, lang, cover, said, shown}) {
            c.setEnabled(on);
        }
        sheet.setEnabled(on && file.sheets.size() > 1);
        changed.run();
    }

    // ------------------------------------------------------------------ the copy
    /** To be called off the EDT: the file as it was shown, null = the client's file is another one by now. */
    Callable<Path> writing() {
        Plan p = plan;
        ProjectStore store = ui.project.store();
        String by = ui.project.me();
        long when = at, big = size;
        return () -> {
            if (Files.getLastModifiedTime(p.file().path).toMillis() != when || Files.size(p.file().path) != big) {
                return null;
            }
            Path to = ClientFill.target(store, p.file().path, p.design().labels());
            ClientFill.write(p, to);
            ClientFill.keep(store.dir(), p.file().path, p.file().sheets.get(p.file().sheet), p.design());
            store.log(by, "export", "", to.getFileName() + ", " + p.written() + " ô");
            return to;
        };
    }

    // ------------------------------------------------------------------ the rows
    /** Every API of the file and what comes into its cells. */
    final class Table extends ThemedTable {
        private static final long serialVersionUID = 1L;
        private static final int OWN = 3;
        private List<Line> lines = List.of();

        Table() {
            super(null);
            setModel(new AbstractTableModel() {
                private static final long serialVersionUID = 1L;

                @Override
                public int getRowCount() {
                    return lines == null ? 0 : lines.size();
                }

                @Override
                public int getColumnCount() {
                    return OWN + (plan == null ? 0 : plan.puts().size());
                }

                @Override
                public String getColumnName(int c) {
                    return switch (c) {
                        case 0 -> "Dòng";
                        case 1 -> "Method";
                        case 2 -> "Path";
                        default -> {
                            Put p = plan.puts().get(c - OWN);
                            yield letter(c - OWN) + (p.heading().isBlank() ? "" : ": " + p.heading().replaceAll("\\s+", " ")) + (p.col() == ClientFill.NEW ? ", cột mới" : "");
                        }
                    };
                }

                @Override
                public Object getValueAt(int r, int c) {
                    Line l = lines.get(r);
                    return switch (c) {
                        case 0 -> l.api().line();
                        case 1 -> l.api().methodLabel();
                        case 2 -> l.api().path();
                        default -> text(l, c - OWN);
                    };
                }
            });
            getAccessibleContext().setAccessibleName("Các dòng của file sau khi điền");
            setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
            setRowHeight(Theme.current().scaled(Theme.CONTROL));
            getTableHeader().setReorderingAllowed(false);
            setAutoResizeMode(AUTO_RESIZE_LAST_COLUMN);
        }

        /** The letter of the column in the file. */
        String letter(int put) {
            return column(plan.at().get(put));
        }

        /** What stands in the cell of the copy. */
        String text(Line l, int put) {
            Cell c = l.cells().get(put);
            if (c == null) {                                     // nothing comes here: what the file has
                List<Object> r = plan.file().rows.get(l.api().line() - 1);
                int at = plan.at().get(put);
                return at >= r.size() || r.get(at) == null ? "" : String.valueOf(r.get(at)).strip();
            }
            return c.state().written() || c.state() == State.SAME ? c.now() : c.state() == State.FORMULA ? "Công thức" : c.state() == State.JOINED ? c.was().isEmpty() ? "Ô gộp" : c.was() : c.was();
        }

        void columns() {
            ((AbstractTableModel) getModel()).fireTableStructureChanged();
            int[] w = {56, 76, 290};
            Paint p = new Paint();
            for (int i = 0; i < getColumnCount(); i++) {
                getColumnModel().getColumn(i).setCellRenderer(p);
                getColumnModel().getColumn(i).setPreferredWidth(Theme.current().scaled(i < w.length ? w[i] : 210));
                if (i < 2) {
                    getColumnModel().getColumn(i).setMaxWidth(Theme.current().scaled(w[i] + 20));
                }
            }
            fresh();
        }

        void fresh() {
            Show s = Show.values()[Math.max(0, shown.selectedIndex())];
            lines = plan == null ? List.of() : plan.lines().stream().filter(s::has).toList();
            ((AbstractTableModel) getModel()).fireTableDataChanged();
        }

        List<Line> lines() {
            return lines;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return getParent() != null && getPreferredSize().width < getParent().getWidth();      // many columns: they scroll
        }

        @Override
        public String getToolTipText(MouseEvent e) {
            int r = rowAtPoint(e.getPoint()), c = columnAtPoint(e.getPoint());
            if (r < 0 || c < 2) {
                return null;
            }
            Line l = lines.get(r);
            if (c == 2) {
                return l.known() ? l.api().path() : l.api().path() + ": dự án chưa có API này nên để yên";
            }
            Cell x = l.cells().get(c - OWN);
            return x == null ? l.known() ? "JCrawl không có gì để điền ở đây" : "Dự án chưa có API này" : switch (x.state()) {
                case NEW -> x.now();
                case SAME -> "Đã có đúng chữ này";
                case OVER -> "Đang có: " + x.was() + "\nThay bằng: " + x.now();
                case KEPT -> "Giữ chữ đang có. JCrawl có: " + x.now();
                case FORMULA -> "Ô có công thức nên giữ nguyên. JCrawl có: " + x.now();
                case JOINED -> "Ô gộp nhiều dòng nên giữ nguyên. JCrawl có: " + x.now();
            };
        }

        private final class Paint extends Drawn implements TableCellRenderer, ThemedTree.ExtensionRenderer {
            private static final long serialVersionUID = 1L;
            private transient Line line;
            private int col;
            private boolean on;

            Paint() {
                super(javax.accessibility.AccessibleRole.LABEL);
            }

            @Override
            public Component getTableCellRendererComponent(JTable t, Object v, boolean selected, boolean focus, int r, int c) {
                line = lines.get(r);
                col = c;
                on = selected;
                getAccessibleContext().setAccessibleName(String.valueOf(v));
                return this;
            }

            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                Theme t = Theme.of(Table.this.getBackground(), Table.this.getForeground());
                CompareTable.quality(g);
                Cell x = col < OWN ? null : line.cells().get(col - OWN);
                Theme.Token k = x == null ? null : x.state() == State.NEW ? t.success : x.state() == State.OVER ? t.warning : null;
                int w = getWidth(), h = getHeight();
                g.setColor(on ? t.rowPick : t.surface);
                g.fillRect(0, 0, w, h);
                if (k != null) {
                    if (!on) {
                        g.setColor(k.fill());
                        g.fillRect(0, 0, w, h);
                    }
                    g.setColor(k.base());
                    g.fillRect(0, 0, 3, h - 1);
                }
                g.setColor(t.grid);
                g.drawLine(0, h - 1, w, h - 1);
                g.setFont(col == 2 ? t.monoFont : t.baseFont);
                FontMetrics fm = g.getFontMetrics();
                String s = col == 0 ? String.valueOf(line.api().line()) : col == 1 ? line.api().methodLabel() : col == 2 ? line.api().path() : text(line, col - OWN).replaceAll("\\s*\\n\\s*", " / ");
                g.setColor(col < OWN ? line.known() ? t.fg : t.muted : k != null ? t.fg : t.muted);
                g.drawString(col == 2 ? CompareTable.clipLeft(s, fm, w - 16) : themythofcrawl.ui.kit.BarButton.clip(s, fm, w - 16), 9, (h - fm.getHeight()) / 2 + fm.getAscent());
                g.dispose();
            }
        }
    }

    static String column(int c) {
        StringBuilder sb = new StringBuilder();
        for (int n = c + 1; n > 0; n = (n - 1) / 26) {
            sb.insert(0, (char) ('A' + (n - 1) % 26));
        }
        return sb.toString();
    }

    static Path source(TargetList l) {
        return l == null ? null : BaselineDialog.theFile(l);
    }
}
