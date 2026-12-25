package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Text;
import themythofcrawl.excel.ListCheck;
import themythofcrawl.excel.ListFile;
import themythofcrawl.excel.ListReload;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17 "Nạp file chuẩn": shows how JCrawl understands the file before it takes it: which column is what, the rows that cannot be right with
 * ready answers, and for a file loaded again what is new, gone or changed. The file itself is never written.
 */
final class BaselineDialog {
    /** One line of the lower table. */
    record Line(int line, String method, String path, String says, Theme.Token tone, ListCheck.Problem problem) {
    }

    /** What a file comes to with the columns as chosen. */
    private record Seen(ListFile.Plan plan, int met, int all) {
    }

    private static final Map<String, String> ASKED = new LinkedHashMap<>();

    static {
        ASKED.put("path", "Path");
        ASKED.put("method", "Method");
        ASKED.put("stt", "STT");
        ASKED.put("position", "Vị trí, tùy chọn");
    }

    final DialogFrame frame;
    private final MainPanel ui;
    private final Engine engine;
    private final TargetList was;
    final JTextField name = new JTextField();
    final JComboBox<String> sheet = new JComboBox<>();
    final Map<String, JComboBox<String>> cols = new LinkedHashMap<>();
    private final Map<String, JLabel> examples = new LinkedHashMap<>();
    final SegmentedToggle parts = new SegmentedToggle("Cần xem lại", "Dòng mới", "Không còn", "Có đổi");
    private final JLabel heading = Ui.bold("");
    final Table table = new Table();
    private final JScrollPane scroll = MainPanel.scroll(table);
    private final JPanel lower = new JPanel(new BorderLayout(0, Theme.SPACE_2));
    final JCheckBox byPosition = new JCheckBox("Xếp API vào nhánh theo cột Vị trí");
    final JCheckBox only = new JCheckBox("Chỉ bắt API có trong file");
    private final JLabel count = Ui.muted("");
    final JButton take;
    private ListFile file;
    private TargetList.Columns map;
    ListFile.Plan plan;
    private boolean setting;
    private int turn;

    /** Loads the list in use again when its file is still there, else asks for one. */
    static void open(MainPanel ui) {
        TargetList t = ui.engine.targets();
        Path again = t == null ? null : theFile(t);
        if (again != null) {
            new BaselineDialog(ui, t).start(again);
            return;
        }
        File f = choose(ui, t);
        if (f != null) {
            new BaselineDialog(ui, t).start(f.toPath());
        }
    }

    /** Where it was read from, or the copy in the project folder. */
    static Path theFile(TargetList t) {
        for (String s : new String[] {t.file(), t.copy()}) {
            try {
                if (!s.isEmpty() && Files.isRegularFile(Path.of(s))) {
                    return Path.of(s);
                }
            } catch (java.nio.file.InvalidPathException e) {
                // written on another system
            }
        }
        return null;
    }

    private static File choose(MainPanel ui, TargetList t) {
        JFileChooser fc = Ask.fileChooser();
        fc.setDialogTitle("Chọn file danh sách API");
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Excel (.xlsx)", "xlsx"));
        if (t != null && !t.file().isEmpty() && new File(t.file()).getParentFile() != null && new File(t.file()).getParentFile().isDirectory()) {
            fc.setCurrentDirectory(new File(t.file()).getParentFile());
        }
        return fc.showOpenDialog(ui.root()) == JFileChooser.APPROVE_OPTION ? fc.getSelectedFile() : null;
    }

    BaselineDialog(MainPanel ui, TargetList was) {
        this.ui = ui;
        this.was = was;
        engine = ui.engine;
        frame = new DialogFrame(ui, was == null ? "Nạp file chuẩn" : "Nạp lại file chuẩn", "Xem JCrawl hiểu file thế nào trước khi nhận. File của bạn không bị sửa.", 860);
        name.setEditable(false);
        name.getAccessibleContext().setAccessibleName("File");
        JButton other = Ui.secondaryBtn("Chọn file khác...", null, () -> {
            File f = choose(ui, was);
            if (f != null) {
                start(f.toPath());
            }
        });
        JLabel sh = new JLabel("Sheet");
        sh.setLabelFor(sheet);
        JPanel top = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        top.setOpaque(false);
        JPanel right = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        right.setOpaque(false);
        right.add(sh, BorderLayout.WEST);
        right.add(sheet, BorderLayout.CENTER);
        right.add(other, BorderLayout.EAST);
        top.add(name, BorderLayout.CENTER);
        top.add(right, BorderLayout.EAST);
        frame.add(top, Theme.SPACE_3);
        frame.add(columnsPart(), Theme.SPACE_3);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(heading, BorderLayout.WEST);
        parts.setFixedHeight(Theme.CONTROL);
        parts.onChange(i -> lines());
        head.add(parts, BorderLayout.CENTER);
        lower.setOpaque(false);
        lower.add(head, BorderLayout.NORTH);
        scroll.setPreferredSize(new Dimension(200, Theme.current().scaled(190)));
        scroll.setMinimumSize(new Dimension(200, Theme.current().scaled(96)));
        lower.add(scroll, BorderLayout.CENTER);
        frame.fill(lower, Theme.SPACE_3);
        byPosition.setSelected(engine.config().targetUsePosition);
        byPosition.setToolTipText("API khớp với dòng nào thì vào nhánh ghi ở cột Vị trí của dòng đó");
        only.setSelected(engine.config().targetOnly);
        only.setToolTipText("Request không có trong file thì không ghi vào cây. Bỏ chọn để bắt mọi API.");
        JPanel ticks = new JPanel(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_3, Theme.SPACE_1));
        ticks.setOpaque(false);
        ticks.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, -Theme.SPACE_3, 0, 0));
        for (JCheckBox b : new JCheckBox[] {byPosition, only}) {
            b.setOpaque(false);
            ticks.add(b);
        }
        frame.add(ticks, Theme.SPACE_1);
        take = Ui.solidPrimary("Nạp file", null, this::take);
        if (was != null) {
            frame.left(Ui.secondaryBtn("Bỏ file chuẩn...", t -> Icons.trash(t.danger.text()), this::drop));
        }
        frame.beside(count).right(frame.closeButton("Hủy"), take);
        sheet.addActionListener(Ui.safe(e -> {
            if (!setting && file != null && sheet.getSelectedIndex() >= 0 && sheet.getSelectedIndex() != file.sheet) {
                Path p = file.path;
                List<String> names = file.sheets;
                int i = sheet.getSelectedIndex();
                read(() -> ListFile.sheet(p, names, i, was));
            }
        }));
        lower.setVisible(false);
        take.setEnabled(false);
    }

    private JPanel columnsPart() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.gridy = 0;
        int gap = Theme.SPACE_2;
        String[] head = {"JCrawl cần", "Cột trong file", "Dòng đầu tiên"};
        for (int i = 0; i < 3; i++) {
            g.gridx = i;
            g.weightx = i == 2 ? 1 : 0;
            g.insets = new Insets(0, 0, gap, i == 2 ? 0 : Theme.SPACE_4);
            p.add(Ui.bold(head[i]), g);
        }
        for (String f : ListFile.FIELDS) {
            g.gridy++;
            JComboBox<String> c = new JComboBox<>();
            JLabel l = new JLabel(ASKED.get(f)), ex = Ui.muted("");
            l.setLabelFor(c);
            c.setPrototypeDisplayValue("A: tên cột trong file này");
            c.addActionListener(Ui.safe(e -> {
                if (!setting && file != null) {
                    map = file.with(map, f, c.getSelectedIndex() - 1);
                    mapped();
                }
            }));
            cols.put(f, c);
            examples.put(f, ex);
            g.gridx = 0;
            g.weightx = 0;
            g.insets = new Insets(0, 0, gap, Theme.SPACE_4);
            p.add(l, g);
            g.gridx = 1;
            p.add(c, g);
            g.gridx = 2;
            g.weightx = 1;
            g.insets = new Insets(0, 0, gap, 0);
            ex.setMinimumSize(new Dimension(0, 0));
            p.add(ex, g);
        }
        return p;
    }

    // ------------------------------------------------------------------ reading
    void start(Path p) {
        if (!frame.dialog.isShowing()) {
            name.setText(p.getFileName().toString());
            frame.show();
        }
        read(() -> ListFile.open(p, was));
    }

    private void read(Callable<ListFile> how) {
        frame.look("Đang đọc file", how, f -> {
            file = f;
            map = f.guess;
            name.setText(f.path.getFileName().toString());
            name.setToolTipText(f.path.toString());
            setting = true;
            sheet.setModel(new DefaultComboBoxModel<>(f.sheets.toArray(new String[0])));
            sheet.setSelectedIndex(f.sheet);
            sheet.setEnabled(f.sheets.size() > 1);
            setting = false;
            mapped();
        });
        if (file != null) {
            setting = true;
            sheet.setSelectedIndex(file.sheet);          // until the other one is read, and when it cannot be
            setting = false;
        }
    }

    /** Which column is what was chosen anew. */
    private void mapped() {
        setting = true;
        List<String> names = new ArrayList<>(file.columns());
        names.add(0, "Không có");
        cols.forEach((f, c) -> {
            c.setModel(new DefaultComboBoxModel<>(names.toArray(new String[0])));
            Integer at = map.cols().get(f);
            c.setSelectedIndex(at == null || at + 1 >= names.size() ? 0 : at + 1);
            String x = file.example(map, f);
            examples.get(f).setText(x.isEmpty() ? switch (f) {
                case "path" -> "Chọn cột có đường dẫn API";
                case "method" -> "Không có thì dòng khớp với mọi method";
                case "stt" -> "Không có thì đánh theo thứ tự dòng";
                default -> "";
            } : "Ví dụ: " + Text.cut(x, 70));
            examples.get(f).setToolTipText(x.isEmpty() ? null : x);
        });
        setting = false;
        byPosition.setEnabled(map.cols().containsKey("position"));
        ListFile f = file;
        TargetList.Columns c = map;
        compute(() -> f.plan(c, was));
    }

    /** Off the EDT; only the last one asked for is shown. */
    private void compute(Callable<ListFile.Plan> how) {
        int mine = ++turn;
        take.setEnabled(false);
        ui.background("list-look", () -> {
            ListFile.Plan p = how.call();
            int met = 0;
            List<ApiGroup> all = engine.groups();
            for (ApiGroup g : all) {
                met += engine.targetMatch(p.list(), g.method(), g.path(), g.host()) != null ? 1 : 0;
            }
            return new Seen(p, met, all.size());
        }, s -> {
            if (mine == turn) {
                show(s);
            }
        });
    }

    private void show(Seen s) {
        plan = s.plan;
        int n = plan.list().size();
        take.setText(n == 0 ? "Nạp file" : "Nạp " + n + " dòng");
        take.setEnabled(n > 0 && !frame.busy());
        count.setText(n == 0 ? "" : s.all == 0 ? "Chưa bắt API nào" : "Đã bắt " + s.all + " API: " + s.met + " khớp với file" + (s.met < s.all ? ", " + (s.all - s.met) + " ngoài file" : ""));
        ListReload.Result r = plan.again();
        boolean again = was != null && !plan.other();
        int[] of = {problems(), again ? r.added().size() : 0, again ? r.removed().size() : 0, again ? r.changed().size() : 0};
        parts.setOptionText(0, "Cần xem lại" + " (" + of[0] + ")");
        parts.setOptionText(1, "Dòng mới" + " (" + of[1] + ")");
        parts.setOptionText(2, "Không còn" + " (" + of[2] + ")");
        parts.setOptionText(3, "Có đổi" + " (" + of[3] + ")");
        parts.setVisible(again);
        heading.setVisible(!again);
        heading.setText(of[0] + " dòng cần xem lại");
        if (again && of[parts.selectedIndex()] == 0) {
            for (int i = 0; i < of.length; i++) {
                if (of[i] > 0) {
                    parts.setSelectedIndex(i, false);
                    break;
                }
            }
        }
        lower.setVisible(of[0] + of[1] + of[2] + of[3] > 0);
        String say = "";
        if (n == 0) {
            say = map.cols().containsKey("path") ? "Cột này không có đường dẫn nào. Chọn cột khác ở dòng Path." : "Không thấy cột nào chứa đường dẫn API. Chọn ở dòng Path, hoặc chọn sheet khác.";
        } else if (plan.other()) {
            say = "File này không có dòng nào giống file đang dùng (" + was.source() + "), nên được coi là danh sách mới: số lần gặp đếm lại từ đầu.";
        } else if (again && r.same()) {
            say = "File không đổi gì so với lần nạp trước.";
        } else if (again && r.again() > 0) {
            say = "Đã sửa lại " + r.again() + " chỗ y như lần trước bạn chọn.";
        }
        String now = say;
        frame.say(now, n == 0 ? t -> t.warning : null);
        lines();
        frame.fit();
    }

    private int problems() {
        return plan.problems().values().stream().mapToInt(List::size).sum();
    }

    private void lines() {
        if (plan == null) {
            return;
        }
        Theme t = Theme.current();
        List<Line> l = new ArrayList<>();
        ListReload.Result r = plan.again();
        switch (was == null || plan.other() ? 0 : parts.selectedIndex()) {
            case 0 -> plan.problems().forEach((row, ps) -> {
                TargetEntry e = plan.list().row(row);
                ps.forEach(p -> l.add(new Line(e.line(), e.wrongMethod().isEmpty() ? e.methodLabel() : e.wrongMethod(), e.path(), p.text(),
                        p.kind() == ListCheck.Kind.STT || p.kind() == ListCheck.Kind.SAME ? t.warning : t.danger, p)));
            });
            case 1 -> r.added().forEach(e -> l.add(new Line(e.line(), e.methodLabel(), e.path(), "STT " + e.sttText() + (Text.blank(e.position()) ? "" : ", " + e.position()), t.success, null)));
            case 2 -> r.removed().forEach(e -> l.add(new Line(0, e.methodLabel(), e.path(), "STT " + e.sttText() + ", API đã bắt vẫn giữ, chuyển sang ngoài file", t.danger, null)));
            default -> r.changed().forEach(c -> l.add(new Line(c.now().line(), c.now().methodLabel(), c.now().path(), changed(c), t.info, null)));
        }
        table.show(l);
    }

    private static String changed(ListReload.Changed c) {
        List<String> l = new ArrayList<>();
        for (String w : c.what().split(", ")) {
            l.add(switch (w) {
                case "path" -> "path trước là " + c.was().path();
                case "method" -> "method trước là " + c.was().methodLabel();
                case "STT" -> "STT " + c.was().sttText() + " thành " + c.now().sttText();
                default -> "vị trí trước là " + (Text.blank(c.was().position()) ? "trống" : c.was().position());
            });
        }
        return String.join("; ", l);
    }

    void fix(ListCheck.Problem p, ListCheck.Fix f) {
        ListFile.Plan now = plan;
        compute(() -> now.fixed(p, f));
    }

    // ------------------------------------------------------------------ taking it
    void take() {
        if (plan == null || plan.list().size() == 0) {
            return;
        }
        ListFile.Plan p = plan;
        Path from = file.path;
        int at = file.sheet;
        java.nio.file.Path dir = ui.project.ready() ? ui.project.store().dir().resolve("excel-chuan") : null;
        frame.work("Đang nạp", () -> copy(from, dir), copy -> {
            frame.close();
            boolean place = byPosition.isSelected(), just = only.isSelected();
            ui.update(c -> {
                if (byPosition.isEnabled()) {
                    c.targetUsePosition = place;
                }
                c.targetOnly = just;
            });
            TargetList now = p.list().withFile(from.toString().equals(copy) && was != null && !was.file().isEmpty() ? was.file() : from.toAbsolutePath().toString(), copy, at)
                    .loadedAt(System.currentTimeMillis());
            String what = "Đã nạp " + now.size() + " dòng từ " + now.source();
            Runnable then = () -> ui.selectTab(ui.listPage.panel);
            if (was == null || p.other()) {
                ui.listPage.useOther(now, what, then);
            } else {
                ui.listPage.use(now, what, then);
            }
        });
    }

    /** The project keeps its own copy, so that a row of the file still opens after a move. */
    static String copy(Path from, Path dir) throws java.io.IOException {
        if (dir == null) {
            return "";
        }
        Files.createDirectories(dir);
        Path to = dir.resolve(from.getFileName().toString());
        if (!to.toAbsolutePath().normalize().equals(from.toAbsolutePath().normalize())) {
            Files.copy(from, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        return to.toAbsolutePath().toString();
    }

    private void drop() {
        if (!ui.confirmDialog("Bỏ file chuẩn " + was.source() + "?\nAPI đã bắt, trạng thái đặt tay và ghi chú vẫn giữ. Hoàn tác được trên trang Danh sách API.")) {
            return;
        }
        frame.close();
        ui.update(c -> c.targetOnly = false);
        ui.listPage.use(null, "Đã bỏ file chuẩn", null);
    }

    // ------------------------------------------------------------------ the lower table
    final class Table extends ThemedTable {
        private static final long serialVersionUID = 1L;
        private List<Line> rows = List.of();
        private int hotRow = -1, hotFix = -1;

        Table() {
            super(null);
            setModel(new AbstractTableModel() {
                private static final long serialVersionUID = 1L;

                @Override
                public int getRowCount() {
                    return rows == null ? 0 : rows.size();
                }

                @Override
                public int getColumnCount() {
                    return 4;
                }

                @Override
                public String getColumnName(int c) {
                    return switch (c) {
                        case 0 -> "Dòng";
                        case 1 -> "Method";
                        case 2 -> "Path";
                        default -> "Vấn đề";
                    };
                }

                @Override
                public Object getValueAt(int r, int c) {
                    Line l = rows.get(r);
                    return switch (c) {
                        case 0 -> l.line == 0 ? "" : l.line;
                        case 1 -> l.method;
                        case 2 -> l.path;
                        default -> l.says;
                    };
                }
            });
            getAccessibleContext().setAccessibleName("Các dòng của file cần xem");
            setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            setRowHeight(Theme.current().scaled(Theme.CONTROL));
            setAutoResizeMode(AUTO_RESIZE_LAST_COLUMN);
            int[] w = {58, 78, 280, 400};
            for (int i = 0; i < w.length; i++) {
                getColumnModel().getColumn(i).setPreferredWidth(Theme.current().scaled(w[i]));
                getColumnModel().getColumn(i).setCellRenderer(new Paint());
            }
            MouseAdapter m = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    hot(e.getPoint());
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hot(new Point(-1, -1));
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (e.getButton() == MouseEvent.BUTTON1) {
                        hot(e.getPoint());
                        if (hotRow >= 0 && hotFix >= 0) {
                            Line l = rows.get(hotRow);
                            Ui.runSafe(Table.this, () -> fix(l.problem, l.problem.fixes().get(hotFix)));
                        }
                    }
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
            Ui.key(this, "ENTER", () -> {                // by keyboard the answers are a menu
                int r = getSelectedRow();
                if (r >= 0 && rows.get(r).problem != null) {
                    ClusterMenu menu = ClusterMenu.popup().head(rows.get(r).says);
                    for (ListCheck.Fix f : rows.get(r).problem.fixes()) {
                        ListCheck.Problem p = rows.get(r).problem;
                        menu.item(f.label(), null, () -> fix(p, f));
                    }
                    java.awt.Rectangle at = getCellRect(r, 3, true);
                    menu.menu().show(this, at.x, at.y + at.height);
                }
            });
        }

        void show(List<Line> l) {
            rows = l;
            hotRow = -1;
            ((AbstractTableModel) getModel()).fireTableDataChanged();
        }

        int lines() {
            return rows.size();
        }

        Line line(int i) {
            return rows.get(i);
        }

        private List<ListCells.Piece> pieces(Line l) {
            List<ListCells.Piece> p = new ArrayList<>();
            p.add(new ListCells.Piece(l.says, ListCells.Look.WORDS, null));
            if (l.problem != null) {
                l.problem.fixes().forEach(f -> p.add(new ListCells.Piece(f.label(), ListCells.Look.LINK, null)));
            }
            return p;
        }

        private int[][] at(Line l) {
            Theme t = Theme.of(getBackground(), getForeground());
            return ListPaint.lay(pieces(l), getFontMetrics(t.baseFont), getFontMetrics(t.smallFont), getColumnModel().getColumn(3).getWidth());
        }

        private void hot(Point p) {
            int r = rowAtPoint(p), c = columnAtPoint(p), f = -1;
            if (r >= 0 && c == 3 && rows.get(r).problem != null) {
                int x = p.x - getCellRect(r, 3, true).x;
                int[][] at = at(rows.get(r));
                for (int i = 1; i < at.length; i++) {
                    f = x >= at[i][0] && x < at[i][0] + at[i][1] ? i - 1 : f;
                }
            }
            if (r != hotRow || f != hotFix) {
                hotRow = f < 0 ? -1 : r;
                hotFix = f;
                setCursor(Cursor.getPredefinedCursor(f >= 0 ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                repaint();
            }
        }

        @Override
        public String getToolTipText(MouseEvent e) {
            int r = rowAtPoint(e.getPoint()), c = columnAtPoint(e.getPoint());
            return r < 0 ? null : c == 2 ? rows.get(r).path : c == 3 && hotFix < 0 ? rows.get(r).says : null;
        }

        private final class Paint extends JComponent implements TableCellRenderer, ThemedTree.ExtensionRenderer {
            private static final long serialVersionUID = 1L;
            private transient Line line;
            private int row, col;
            private boolean on;

            @Override
            public Component getTableCellRendererComponent(JTable t, Object v, boolean selected, boolean focus, int r, int c) {
                line = rows.get(r);
                row = r;
                col = c;
                on = selected;
                return this;
            }

            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                Theme t = Theme.of(Table.this.getBackground(), Table.this.getForeground());
                CompareTable.quality(g);
                g.setColor(on ? t.rowPick : t.surface);
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(t.border);
                g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
                if (col == 0) {
                    g.setColor(line.tone.base());
                    g.fillRect(0, 0, 4, getHeight() - 1);
                }
                if (col < 3) {
                    ListPaint.words(g, t.fg, col == 2 ? t.monoFont : t.baseFont, String.valueOf(getModel().getValueAt(row, col)), col == 0 ? 12 : ListPaint.PAD, getHeight(),
                            getWidth() - ListPaint.PAD - 8);
                } else {
                    int[][] at = at(line);
                    List<ListCells.Piece> ps = pieces(line);
                    for (int i = 0; i < at.length; i++) {
                        if (at[i][1] < 14) {
                            continue;
                        }
                        boolean link = i > 0;
                        ListPaint.words(g, link ? t.accent.text() : t.fg, t.baseFont, ps.get(i).text(), at[i][0], getHeight(), at[i][1] + 1);
                        if (link && hotRow == row && hotFix == i - 1) {
                            int y = (getHeight() + g.getFontMetrics(t.baseFont).getAscent()) / 2 + 1;
                            g.drawLine(at[i][0], y, at[i][0] + at[i][1], y);
                        }
                    }
                }
                g.dispose();
            }
        }
    }
}
