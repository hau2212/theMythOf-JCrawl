package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.project.Numbers;
import themythofcrawl.project.ProjectData;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.16 (D) "Đánh STT": numbers all APIs again, closes the gaps, or takes the numbers of a list somebody sent. What would change is
 * shown first, nothing is stored before the button is pressed, and it can be undone. One number is changed by {@link #typed}.
 */
final class SttDialog {
    static final int ANEW = 0, CLOSE = 1, PASTE = 2;
    private static final String[] COLS = {"STT cũ", "STT mới", "Method", "Đường dẫn", "Nhánh"};
    private static final String[] ORDERS = {"Theo lúc tìm thấy", "Theo thứ tự nhánh trên cây", "Theo đường dẫn"};

    /** One line of the table. {@code key} "" = a pasted line whose API is not known. */
    record Line(String key, int before, int after, String method, String path, String branch, Numbers.Pasted pasted) {
        boolean changed() {
            return key.isEmpty() || before != after;
        }
    }

    final DialogFrame frame;
    final SegmentedToggle way = new SegmentedToggle(new SegmentedToggle.Option("Đánh lại", "Mọi API có số mới từ 1", t -> t.accent, null),
            new SegmentedToggle.Option("Dồn số", "Bỏ các số trống, giữ thứ tự", t -> t.accent, null),
            new SegmentedToggle.Option("Dán danh sách", "Lấy số từ danh sách của khách hay file khác", t -> t.accent, null));
    final JComboBox<String> order = new ThemedCombo<>(ORDERS);
    final JTextArea pasted = new JTextArea(5, 40);
    final ThemedTable table;
    final Rows model = new Rows();
    final JButton go;
    final JButton match;
    final JButton lock;
    final JComboBox<String> fresh = new ThemedCombo<>(new String[] {"Tự lấy số kế tiếp", "Chờ nhập tay"});
    private int inList;
    private final CardLayout cards = new CardLayout();
    private final JPanel options = new JPanel(cards);
    private final JLabel gaps = new JLabel();
    private final MainPanel ui;
    private final ProjectData data;
    private final boolean outside;
    private final Map<String, ProjectData.Row> rows = new LinkedHashMap<>();
    /** Rows of the Excel list: their STT is that of the file. */
    private final Set<String> listed = new HashSet<>();
    /** What the user chose for lines of the list whose API was not found: line to key, "" = left out. */
    private final Map<Integer, String> chosen = new HashMap<>();
    private final javax.swing.Timer later;

    /** Opens it; what cannot be done is said instead. */
    static void open(MainPanel ui, int way) {
        if (ui.project.ready()) {
            ui.background("stt", ui.project::buildNow, d -> {
                if (d == null) {
                    ui.flash("Chưa đọc được dự án");
                } else {
                    new SttDialog(ui, d, way).frame.show();
                }
            });
        } else {
            ui.info(ui.project.numbersFixed());
        }
    }

    SttDialog(MainPanel ui, ProjectData data, int first) {
        this.ui = ui;
        this.data = data;
        outside = data.hasList();
        for (ProjectData.Row r : data.rows()) {
            if (r.source == ProjectData.Source.STANDARD) {
                listed.add(r.key);
            }
            if (r.source != ProjectData.Source.STANDARD && (r.foundAt != Long.MAX_VALUE || data.numbers().shown().containsKey(r.key))) {
                rows.putIfAbsent(r.key, r);
            }
        }
        frame = new DialogFrame(ui, "Đánh STT", outside ? rows.size() + " API ngoài file Excel (+1, +2...). API trong file giữ STT của file"
                : rows.size() + " API của dự án, dùng chung cho mọi tài khoản", 860);
        table = new ThemedTable(model);
        Ui.style(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        for (int i = 0; i < COLS.length; i++) {
            table.getColumnModel().getColumn(i).setCellRenderer(new Cell());
        }
        Ui.widths(table, 64, 68, 70, 380, 220);
        table.getAccessibleContext().setAccessibleName("STT sẽ đổi");
        order.getAccessibleContext().setAccessibleName("Thứ tự đánh số");
        pasted.getAccessibleContext().setAccessibleName("Danh sách dán vào");
        pasted.setFont(Theme.current().monoFont);

        fresh.setSelectedIndex(data.config().sttByHand ? 1 : 0);
        fresh.getAccessibleContext().setAccessibleName("API mới");
        lock = Ui.button("Khóa STT", t -> Icons.lock(t.fg, 13), "Khóa rồi thì số đã đánh không đổi được nữa. API mới vẫn lấy số kế tiếp", this::toggleLock);
        JPanel top = new JPanel(new BorderLayout(Theme.SPACE_3, 0));
        top.setOpaque(false);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.SPACE_2, 0));
        right.setOpaque(false);
        for (Component c : new Component[] {Ui.muted("API mới"), fresh, lock}) {
            right.add(c);
        }
        top.add(way, BorderLayout.WEST);
        top.add(right, BorderLayout.EAST);
        frame.add(top, Theme.SPACE_3);

        options.setOpaque(false);
        JPanel paste = new JPanel(new BorderLayout(0, Theme.SPACE_1));
        paste.setOpaque(false);
        paste.add(Ui.muted("Mỗi dòng: STT, Method, Path. Dán thẳng từ Excel được, tiêu đề và dòng trống tự bỏ qua."), BorderLayout.NORTH);
        paste.add(new JScrollPane(pasted), BorderLayout.CENTER);
        options.add(top(Ui.flow(FlowLayout.LEFT, Ui.muted("Thứ tự"), order)), "0");
        options.add(top(Ui.flow(FlowLayout.LEFT, gaps)), "1");
        options.add(paste, "2");
        frame.add(options, Theme.SPACE_2);
        JScrollPane sp = MainPanel.scroll(table);
        sp.setPreferredSize(new Dimension(10, Theme.current().scaled(280)));
        frame.fill(sp, 0);

        match = Ui.button("Chọn API cho dòng này...", Icons::search, "Dòng trong danh sách không khớp API nào", this::choose);
        go = Ui.solidPrimary("Đổi STT", t -> Icons.check(t.accent.onSolid()), this::apply);
        frame.left(match);
        frame.right(frame.closeButton("Hủy"), go);

        int g = Numbers.gaps(data.numbers().shown().values(), outside);
        gaps.setText(g == 0 ? "Không có số nào trống." : g + " số đang trống vì API đã xóa hoặc đã gộp.");
        way.setSelectedIndex(first);
        way.onChange(i -> show(i));
        order.addActionListener(Ui.safe(e -> fill()));
        fresh.addActionListener(Ui.safe(e -> {
            boolean hand = fresh.getSelectedIndex() == 1;
            if (hand != ui.project.config().sttByHand) {
                ui.project.config().sttByHand = hand;
                ui.project.saveConfig(hand ? "API mới chờ nhập STT" : "API mới tự lấy STT kế tiếp");
            }
        }));
        later = new javax.swing.Timer(250, e -> fill());
        later.setRepeats(false);
        WindowHabits.draft(pasted, "stt-paste");
        pasted.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { again(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { again(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { again(); }
        });
        table.getSelectionModel().addListSelectionListener(e -> match.setEnabled(unknown() != null));
        Ui.onDoubleClick(table, this::choose);
        frame.onClose(later::stop);
        show(first);
    }

    private static JPanel top(Component c) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.add(c, BorderLayout.NORTH);
        return p;
    }

    private void again() {
        chosen.clear();                                      // the numbers of the lines are other ones now
        later.restart();
    }

    private void show(int i) {
        cards.show(options, String.valueOf(i));
        for (Component c : options.getComponents()) {        // as high as what is in it, not as the highest of the three
            c.setPreferredSize(null);
        }
        options.setPreferredSize(new Dimension(10, options.getComponent(i).getPreferredSize().height));
        match.setVisible(i == PASTE);
        fill();
        frame.dialog.getContentPane().revalidate();
        if (i == PASTE) {
            pasted.requestFocusInWindow();
        }
    }

    // ------------------------------------------------------------------ what would change
    void fill() {
        Map<String, Numbers.Num> now = data.numbers().shown();
        List<Line> out = new ArrayList<>();
        int i = way.selectedIndex();
        int read = 0;
        inList = 0;
        if (i == PASTE) {
            List<Numbers.Pasted> l = paste();
            read = l.size();
            Set<Integer> twice = new HashSet<>(), seen = new HashSet<>();
            Map<String, Integer> wanted = new LinkedHashMap<>();
            for (Numbers.Pasted p : l) {
                String key = p.key().isEmpty() ? chosen.getOrDefault(p.line(), "") : p.key();
                if (chosen.containsKey(p.line()) && key.isEmpty()) {
                    continue;                                // the user left it out
                }
                if (listed.contains(key) && !rows.containsKey(key)) {
                    inList++;
                    continue;
                }
                if (!seen.add(p.n())) {
                    twice.add(p.n());
                }
                if (key.isEmpty() || wanted.putIfAbsent(key, p.n()) != null) {
                    out.add(new Line("", 0, p.n(), p.method(), p.path(), "Chưa thấy API này", p));
                }
            }
            if (!twice.isEmpty()) {
                model.set(out);
                go.setEnabled(false);
                frame.say("Danh sách có STT dùng hai lần: " + twice.stream().sorted().limit(8).map(String::valueOf).collect(java.util.stream.Collectors.joining(", "))
                        + ". Sửa trong ô dán rồi xem lại.", t -> t.danger);
                return;
            }
            for (Numbers.Change c : Numbers.place(wanted, now, outside, false, outside ? data.numbers().nextPlus() : data.numbers().next())) {
                out.add(line(c));
            }
        } else {
            for (Numbers.Change c : i == CLOSE ? Numbers.close(rows.keySet(), now, outside) : Numbers.renumber(ordered(), now, outside)) {
                out.add(line(c));
            }
        }
        List<Line> shown = new ArrayList<>(out.stream().filter(Line::changed).toList());
        shown.sort(Comparator.comparing((Line x) -> !x.key.isEmpty()).thenComparingInt(Line::after));
        model.set(shown);
        match.setEnabled(false);
        say(shown, read);
    }

    private List<Numbers.Pasted> paste() {
        Set<String> all = new HashSet<>(rows.keySet());
        all.addAll(listed);
        return Numbers.paste(pasted.getText(), all);
    }

    private Line line(Numbers.Change c) {
        ProjectData.Row r = rows.get(c.key());
        return new Line(c.key(), c.before(), c.after(), r == null ? "" : r.method, r == null ? c.key() : r.path, r == null ? "" : r.branch, null);
    }

    private void say(List<Line> shown, int read) {
        long unknown = shown.stream().filter(x -> x.key.isEmpty()).count();
        long change = shown.size() - unknown;
        long had = shown.stream().filter(x -> x.before > 0).count();
        boolean fixed = data.config().sttLockedAt > 0;
        lock.setText(fixed ? "Mở khóa STT" : "Khóa STT");
        lock.setEnabled(data.config().canManage(ui.project.me()));
        String why = ui.project.numbersFixed();
        go.setText(change == 0 ? "Đổi STT" : "Đổi " + change + " STT");
        go.setEnabled(change > 0 && why == null);
        if (why != null) {
            frame.say(why, t -> t.warning);
        } else if (way.selectedIndex() == PASTE && read == 0) {
            frame.say(pasted.getText().isBlank() ? "Dán danh sách vào ô trên." : "Không đọc được dòng nào. Mỗi dòng cần có STT và Path.", pasted.getText().isBlank() ? null : t -> t.warning);
        } else if (change == 0) {
            frame.say(inList > 0 && unknown == 0 ? inList + " dòng nằm trong file Excel, giữ STT của file. Không có gì để đổi." : unknown > 0 ? unknown + " dòng chưa thấy API. Bôi dòng đó rồi bấm \"Chọn API cho dòng này\"." : "STT đang đúng như vậy, không có gì để đổi.", null);
        } else {
            String rest = rows.size() - change > 0 ? ", " + (rows.size() - change) + " API giữ số cũ" : "";
            String miss = (unknown > 0 ? " " + unknown + " dòng chưa thấy API sẽ bỏ qua." : "")
                    + (inList > 0 ? " " + inList + " dòng nằm trong file Excel, giữ STT của file." : "");
            frame.say("Sẽ đổi " + change + " số" + rest + "." + miss + (had > 0 ? " File đã xuất hoặc đã gửi khách vẫn mang số cũ." : ""), had > 0 || unknown > 0 ? t -> t.warning : null);
        }
    }

    private List<String> ordered() {
        Comparator<ProjectData.Row> found = Comparator.comparingLong((ProjectData.Row r) -> r.foundAt).thenComparing(r -> r.key);
        Comparator<ProjectData.Row> by = found;
        if (order.getSelectedIndex() == 1) {
            Map<String, Integer> place = new HashMap<>();
            for (String b : BranchTree.allBranches(ui.engine, ui.engine.groups())) {
                List<String> parts = Hierarchy.split(b);
                for (int i = 0; i < parts.size(); i++) {
                    place.putIfAbsent(Hierarchy.key(parts.subList(0, i + 1)), place.size());
                }
            }
            Map<ProjectData.Row, List<Integer>> at = new HashMap<>();
            for (ProjectData.Row r : rows.values()) {
                List<String> parts = Hierarchy.split(Hierarchy.normalize(r.branch));
                List<Integer> l = new ArrayList<>();
                for (int i = 0; i < parts.size(); i++) {
                    l.add(place.computeIfAbsent(Hierarchy.key(parts.subList(0, i + 1)), k -> place.size()));
                }
                at.put(r, l);
            }
            by = Comparator.comparing(at::get, SttDialog::along);
        } else if (order.getSelectedIndex() == 2) {
            by = Comparator.comparing((ProjectData.Row r) -> r.path.toLowerCase(java.util.Locale.ROOT)).thenComparing(r -> r.method);
        }
        return rows.values().stream().sorted(by.thenComparing(found)).map(r -> r.key).toList();
    }

    /** Top down as the tree shows it: what is in a branch itself before its sub-branches. */
    private static int along(List<Integer> a, List<Integer> b) {
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
            int c = Integer.compare(a.get(i), b.get(i));
            if (c != 0) {
                return c;
            }
        }
        return Integer.compare(a.size(), b.size());
    }

    // ------------------------------------------------------------------ doing it
    void apply() {
        List<Numbers.Change> l = model.rows.stream().filter(x -> !x.key.isEmpty()).map(x -> new Numbers.Change(x.key, x.before, x.after)).toList();
        if (l.isEmpty() || ui.project.numbersFixed() != null) {
            return;
        }
        int i = way.selectedIndex();
        frame.close();
        change(ui, data, l, i == PASTE, i != PASTE, i == PASTE ? "Lấy STT từ danh sách" : i == CLOSE ? "Dồn STT" : "Đánh lại STT");
    }

    private static void change(MainPanel ui, ProjectData data, List<Numbers.Change> l, boolean hand, boolean all, String what) {
        List<Numbers.Num> before = ui.project.changeNumbers(data, l, hand, all, what);
        Object project = ui.project.store();
        if (ui.listPage != null) {
            ui.listPage.done("Đổi STT của " + l.size() + " API", () -> {
                ui.project.numbersBack(before);
                return "";
            });
        }
        WindowHabits.saved("stt-paste");
        ui.toastPane.showUndoToast("Đã đổi STT của " + l.size() + " API", "Hoàn tác", () -> {
            if (!ui.project.ready() || ui.project.store() != project) {
                ui.flash("Đã mở dự án khác nên không hoàn tác ở đây");
                return;
            }
            ui.project.numbersBack(before);
            ui.flash("Đã trả lại STT cũ");
        });
    }

    private void toggleLock() {
        if (data.config().sttLockedAt > 0) {
            ui.project.unlockNumbers();
        } else {
            ui.project.lockNumbers(ui.project.me() + " khóa");
        }
        fill();
    }

    private Line unknown() {
        int r = table.getSelectedRow();
        Line x = r < 0 || r >= model.rows.size() ? null : model.rows.get(r);
        return x != null && x.key.isEmpty() && x.pasted != null ? x : null;
    }

    private void choose() {
        Line x = unknown();
        if (x == null) {
            return;
        }
        Set<String> used = new HashSet<>(chosen.values());
        paste().forEach(p -> used.add(p.key()));
        List<ProjectData.Row> free = rows.values().stream().filter(r -> !used.contains(r.key)).toList();
        ApiPick.open(ui, frame.dialog, "Chọn API cho STT " + x.after, x.method + " " + x.path, free, x.method, x.path, "Bỏ dòng này", r -> {
            chosen.put(x.pasted.line(), r == null ? "" : r.key);
            fill();
        });
    }

    // ------------------------------------------------------------------ one number
    /** A number typed for one API, in the table or in {@link #ask}. */
    static void typed(MainPanel ui, ApiGroup g, String text) {
        typed(ui, ui.engine.numbers().key(g), text);
    }

    static void typed(MainPanel ui, String key, String text) {
        String why = ui.project.numbersFixed();
        if (why != null) {
            ui.info(why);
            return;
        }
        String s = Text.nz(text).strip().replaceFirst("^\\+", "");
        if (!s.matches("\\d{1,6}") || Integer.parseInt(s) < 1) {
            ui.flash("STT là số từ 1 đến " + Numbers.MAX);
            return;
        }
        int n = Integer.parseInt(s);
        ui.background("stt", ui.project::buildNow, now -> give(ui, now, key, n));    // as it is now: it may have been caught, or changed, just before
    }

    private static void give(MainPanel ui, ProjectData d, String key, int n) {
        Map<String, Numbers.Num> now = d == null ? Map.of() : d.numbers().shown();
        if (d == null || d.rows().stream().noneMatch(r -> r.key.equals(key))) {
            ui.flash("API này chưa vào dự án. Đợi vài giây rồi thử lại");
            return;
        }
        String other = now.values().stream().filter(x -> !x.key().equals(key) && (d.hasList() ? x.plus() : x.n()) == n).map(Numbers.Num::key).findFirst().orElse(null);
        boolean swap = false;
        if (other != null) {
            Numbers.Num mine = now.get(key);
            int was = mine == null ? 0 : d.hasList() ? mine.plus() : mine.n();
            String[] o = was > 0 ? new String[] {"Đổi chỗ hai số", "Cho API kia số kế tiếp", "Hủy"} : new String[] {"Cho API kia số kế tiếp", "Hủy"};
            int a = Ask.showOptionDialog(Ui.ownerWindow(ui.root()), themythofcrawl.ui.kit.WrappedText.body("STT " + n + " đang là của\n" + Text.shortPath(other, 100)
                    + (was > 0 ? "\n\nĐổi chỗ thì API kia lấy số " + was + "." : ""), 420), "STT đã có API dùng", javax.swing.JOptionPane.DEFAULT_OPTION,
                    javax.swing.JOptionPane.QUESTION_MESSAGE, null, o, o[o.length - 1]);
            if (a < 0 || a == o.length - 1) {
                ui.numbersChanged();
                return;
            }
            swap = was > 0 && a == 0;
        }
        change(ui, d, Numbers.place(Map.of(key, n), now, d.hasList(), swap, d.hasList() ? d.numbers().nextPlus() : d.numbers().next()), true, false, "Sửa STT");
    }

    static void ask(MainPanel ui, ProjectData.Row r) {
        String why = ui.project.numbersFixed();
        if (why != null) {
            ui.info(why);
            return;
        }
        String s = ui.ask("STT của " + r.method + " " + Text.shortPath(r.path, 70) + ":", r.stt.replace("+", ""));
        if (s != null) {
            typed(ui, r.key, s);
        }
    }

    static void ask(MainPanel ui, ApiGroup g) {
        String why = ui.engine.numbers().ofList(g) ? "STT này lấy từ file Excel. Muốn đổi thì sửa trong file rồi nạp lại." : ui.project.numbersFixed();
        if (why != null) {
            ui.info(why);
            return;
        }
        String s = ui.ask("STT của " + g.method() + " " + Text.shortPath(g.shownPath(), 70) + ":", ui.engine.numbers().of(g).replace("+", ""));
        if (s != null) {
            typed(ui, g, s);
        }
    }

    // ------------------------------------------------------------------ table
    final class Rows extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        transient List<Line> rows = List.of();

        void set(List<Line> l) {
            rows = l;
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLS.length;
        }

        @Override
        public String getColumnName(int c) {
            return COLS[c];
        }

        @Override
        public Object getValueAt(int r, int c) {
            Line x = rows.get(r);
            return switch (c) {
                case 0 -> x.before == 0 ? "" : (outside ? "+" : "") + x.before;
                case 1 -> (outside ? "+" : "") + x.after;
                case 2 -> x.method;
                case 3 -> x.path;
                default -> x.branch;
            };
        }
    }

    private final class Cell extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int r, int c) {
            super.getTableCellRendererComponent(t, v, sel, false, r, c);
            Theme th = Theme.current();
            Line x = model.rows.get(r);
            setFont(c == 1 ? th.boldFont : th.baseFont);
            setForeground(sel ? t.getSelectionForeground() : c == 0 ? th.muted : x.key.isEmpty() && c == 4 ? th.warning.text() : th.fg);
            setToolTipText(c >= 3 ? String.valueOf(v) : null);
            return this;
        }
    }
}
