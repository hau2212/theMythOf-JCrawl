package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

import javax.accessibility.AccessibleRole;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextField;

import themythofcrawl.core.Text;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.Labels;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.PictureLook;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.SheetDef;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.Drawn;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.theme.Theme;

/** V_16.18: the small windows of the review: a column, the sheets, what looks like a secret, the pictures of a question. What is done there can be taken back in the review. EDT. */
final class ReviewParts {
    private ReviewParts() {
    }

    private static JCheckBox box(String s, boolean on) {
        JCheckBox b = new JCheckBox(s, on);
        b.setOpaque(false);
        return b;
    }

    // ------------------------------------------------------------------ one column
    /**
     * @param col   null = a new one
     * @param after the new one goes behind this one, null = to the end
     */
    static void column(MainPanel ui, DialogFrame over, ExportDesk desk, String sheet, String col, String after) {
        ExportSpec sp = desk.spec();
        ExportSpec.Sheet s = sp.sheet(sheet);
        ExportSpec.Col c = s == null || col == null ? null : s.col(col) == null ? ExportSpec.Col.of(col, false) : s.col(col);
        if (s == null) {
            return;
        }
        boolean own = c == null || c.added();
        String usual = own ? "" : ExportSpec.Col.of(col, true).called(sp.labels());
        DialogFrame f = new DialogFrame(ui, over, c == null ? "Thêm cột" : own ? "Sửa cột" : "Đổi tên cột " + usual,
                own ? "Cột này chỉ có trong file xuất, không vào dữ liệu dự án." : "Tên mới dùng cho file này. Để trống thì lấy tên có sẵn.", 520);
        JTextField vi = new JTextField(c == null ? "" : c.vi()), en = new JTextField(c == null ? "" : c.en());
        vi.getAccessibleContext().setAccessibleName("Tên cột tiếng Việt");
        en.getAccessibleContext().setAccessibleName("Tên cột tiếng Anh");
        f.field("Tên trong file tiếng Việt", vi, own ? "" : "Có sẵn: " + ExportSpec.Col.of(col, true).called(Labels.VI));
        f.field("Tên trong file English", en, own ? "Để trống thì dùng tên tiếng Việt." : "Có sẵn: " + ExportSpec.Col.of(col, true).called(Labels.EN));
        SidePane.Area text = new SidePane.Area(1);
        JCheckBox open = box("Khách ghi vào cột này", c == null || c.open());
        if (own) {
            text.setText(c == null ? "" : c.text());
            text.getAccessibleContext().setAccessibleName("Chữ có sẵn");
            f.field("Chữ có sẵn ở mọi dòng", text.box(), "Để trống thì cột trống. Sửa từng ô được trong bảng.");
            if (sp.client()) {
                f.add(open, 0);
            }
        }
        JButton go = Ui.solidPrimary(c == null ? "Thêm cột" : "Lưu", null, () -> {
            String v = vi.getText().strip(), e = en.getText().strip();
            if (own && v.isEmpty() && e.isEmpty()) {
                f.wrong("Đặt tên cho cột trước đã.");
                vi.requestFocusInWindow();
                return;
            }
            if (c == null) {
                desk.draft.addColumn(sheet, v, e, text.getText().strip(), sp.client() && open.isSelected(), after);
            } else {
                desk.draft.look(x -> x.sheet(sheet, k -> {
                    ExportSpec.Col now = k.col(col) == null ? ExportSpec.Col.of(col, false) : k.col(col);
                    now = now.named(v.equals(ExportSpec.Col.of(col, true).called(Labels.VI)) && !own ? "" : v, e.equals(ExportSpec.Col.of(col, true).called(Labels.EN)) && !own ? "" : e);
                    return k.col(own ? now.holds(text.getText().strip(), sp.client() && open.isSelected()) : now);
                }));
            }
            f.close();
        });
        Ui.key(text, "ctrl ENTER", go::doClick);
        f.right(f.closeButton("Hủy"), go);
        f.show();
    }

    // ------------------------------------------------------------------ which rows a sheet has
    /** @param code as {@link ProjectData#matches} knows it, "missing:" wants an account behind it, "text:" words */
    record What(String code, String vi, String en) {
        boolean ofAccount() {
            return code.endsWith(":") && !code.equals("text:");
        }

        @Override
        public String toString() {
            return ofAccount() ? vi + "..." : code.equals("text:") ? vi + "..." : vi;
        }
    }

    static final List<What> WHAT = List.of(new What("missing:", "Chưa gọi", "Not called"), new What("done:", "Đã gọi", "Called"), new What("denied:", "Bị chặn", "Denied"),
            new What("error:", "Lỗi", "Error"), new What("doing:", "Đang làm", "In progress"), new What("oos:", "Không test", "Out of scope"), new What("diff", "Chênh lệch", "Differences"),
            new What("only", "Ngoài danh sách", "Not in the list"), new What("list", "Trong danh sách", "In the list"), new What("qa", "Có câu hỏi", "With questions"),
            new What("info", "Có ghi chú Info", "With info"), new What("bac", "Cần xem phân quyền", "Access to check"), new What("bug", "Có lỗi đã đánh dấu", "With findings"),
            new What("conflict", "Hai người ghi khác nhau", "Conflicts"), new What("text:", "Có chữ", "Contains"));

    static What what(String filter) {
        return WHAT.stream().filter(w -> w.code.endsWith(":") ? filter.startsWith(w.code) : filter.equals(w.code)).findFirst().orElse(null);
    }

    /** "Chưa gọi, B · Nhân viên" */
    static String takes(ExportSpec.Sheet s, ProjectConfig cfg) {
        if (s.type() == SheetDef.Type.ACCOUNT) {
            return s.account().isEmpty() || s.account().equals("*") ? "Mỗi tài khoản một sheet" : cfg.accountDisplay(s.account());
        }
        if (s.type() != SheetDef.Type.FILTER) {
            return Text.nz(s.type().explain);
        }
        What w = what(s.filter());
        String rest = s.filter().substring(s.filter().indexOf(':') + 1);
        return w == null ? s.filter().isEmpty() ? "Mọi API" : s.filter() : w.ofAccount() ? w.vi + ", " + cfg.accountDisplay(rest) : w.code.equals("text:") ? w.vi + " \"" + rest + "\"" : w.vi;
    }

    /** @param done account, filter, name in both languages */
    private static void rows(MainPanel ui, DialogFrame over, SheetDef.Type type, String account, String filter, List<String> letters, Consumer<String[]> done) {
        ProjectConfig cfg = ExportFiles.config(ui);
        boolean of = type == SheetDef.Type.ACCOUNT;
        DialogFrame f = new DialogFrame(ui, over, of ? "Sheet theo tài khoản" : "Sheet theo bộ lọc", of ? "Mỗi API một dòng, chỉ kết quả của tài khoản này." : "Các dòng của danh sách API đúng với bộ lọc.", 460);
        JComboBox<What> which = new ThemedCombo<>(WHAT.toArray(What[]::new));
        which.setMaximumRowCount(WHAT.size());
        JComboBox<String> who = new ThemedCombo<>();
        if (of) {
            who.addItem("*");
        }
        letters.forEach(who::addItem);
        who.setRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean on, boolean focus) {
                return super.getListCellRendererComponent(l, "*".equals(v) ? "Mỗi tài khoản một sheet" : v == null ? "" : cfg.accountDisplay(String.valueOf(v)), i, on, focus);
            }
        });
        JTextField words = new JTextField();
        String rest = filter.substring(filter.indexOf(':') + 1);
        which.setSelectedItem(what(filter) == null ? WHAT.get(0) : what(filter));
        who.setSelectedItem(of ? account : rest);
        words.setText(filter.startsWith("text:") ? rest : "");
        JPanel account0 = SidePane.titled("Tài khoản", who), words0 = SidePane.titled("Chữ cần có trong path, nhánh hoặc ghi chú", words);
        if (!of) {
            f.add(SidePane.titled("Lấy dòng nào", which), Theme.SPACE_3);
        }
        f.add(account0, Theme.SPACE_3);
        f.add(words0, 0);
        Runnable fit = () -> {
            What w = (What) which.getSelectedItem();
            account0.setVisible(of || w.ofAccount());
            words0.setVisible(!of && w.code.equals("text:"));
        };
        fit.run();
        which.addActionListener(Ui.safe(e -> fit.run()));
        JButton go = Ui.solidPrimary("Dùng", null, () -> {
            What w = (What) which.getSelectedItem();
            String a = Objects.toString(who.getSelectedItem(), ""), said = words.getText().strip();
            if ((of || w.ofAccount()) && a.isEmpty()) {
                f.wrong("Dự án chưa có tài khoản web nào.");
                return;
            }
            if (!of && w.code.equals("text:") && said.isEmpty()) {
                f.wrong("Gõ chữ cần tìm trước đã.");
                words.requestFocusInWindow();
                return;
            }
            f.close();
            if (of) {
                done.accept(new String[] {a, "", a.equals("*") ? "" : cfg.accountDisplay(a), ""});
            } else {
                String more = w.ofAccount() ? " " + a : w.code.equals("text:") ? " " + said : "";
                done.accept(new String[] {"", w.code + (w.ofAccount() ? a : w.code.equals("text:") ? said : ""), w.vi + more, w.en + more});
            }
        });
        f.right(f.closeButton("Hủy"), go);
        f.show();
    }

    // ------------------------------------------------------------------ the sheets
    /** The kinds of sheet a file of this reader can have. */
    static List<SheetDef.Type> kinds(ExportSpec sp) {
        return java.util.Arrays.stream(SheetDef.Type.values()).filter(t -> !sp.client() || !t.teamOnly()).toList();
    }

    /** Why there is nothing to put into such a sheet now, "" = there is. */
    static String none(ExportDesk desk, SheetDef.Type t) {
        if (t == SheetDef.Type.NEWS && desk.made() != null && desk.made().news() != null && desk.made().news().all().isEmpty()) {
            return "Chưa có lần xuất trước để so.";
        }
        return t.shared() ? "" : desk.extra().here().why(t);
    }

    static void sheets(MainPanel ui, DialogFrame over, ExportDesk desk) {
        DialogFrame f = new DialogFrame(ui, over, "Các sheet trong file", "Chọn sheet nào có trong file, đổi tên, đổi thứ tự. Bấm vào tên để sửa.", 860);
        boolean[] filling = {false};
        List<TickTable<String>> t = new ArrayList<>();
        TickTable<String> table = new TickTable<>("Các sheet trong file", new String[] {"Tên sheet", "Loại", "Lấy gì", "Số dòng"}, new int[] {200, 130, 320, 76}, () -> {
            if (!filling[0]) {
                Set<String> on = t.get(0).ticked();
                desk.draft.look(sp -> sp.sheets(sp.sheets().stream().map(s -> s.on(on.contains(s.id()))).toList()));
            }
        });
        t.add(table);
        table.types(0, (id, said) -> {
            ExportSpec sp = desk.spec();
            ExportSpec.Sheet s = sp.sheet(id);
            String name = said.strip();
            if (s != null && !name.equals(s.called(sp.labels()))) {
                boolean en = sp.labels() == Labels.EN;
                desk.draft.look(x -> x.sheet(id, k -> k.named(en ? k.vi() : name, en ? name : k.en())));
            }
        });
        JButton up = Ui.secondaryBtn("Lên", x -> Icons.arrowUp(x.fg, 14)), down = Ui.secondaryBtn("Xuống", x -> Icons.arrowDown(x.fg, 14)), takes = Ui.secondaryBtn("Đổi dòng lấy...", null),
                drop = Ui.secondaryBtn("Xóa sheet", x -> Icons.trash(x.danger.text(), 14));
        java.util.function.Supplier<ExportSpec.Sheet> one = () -> {
            int r = table.table.getSelectedRow();
            return r < 0 || r >= table.rows().size() ? null : desk.spec().sheet(table.rows().get(r).key());
        };
        Runnable buttons = () -> {
            ExportSpec.Sheet s = one.get();
            int i = s == null ? -1 : desk.spec().sheets().indexOf(s);
            up.setEnabled(i > 0);
            down.setEnabled(i >= 0 && i < desk.spec().sheets().size() - 1);
            takes.setEnabled(s != null && (s.type() == SheetDef.Type.FILTER || s.type() == SheetDef.Type.ACCOUNT));
            drop.setEnabled(s != null && desk.spec().sheets().size() > 1);
        };
        Runnable fill = () -> {
            if (table.table.isEditing()) {
                return;
            }
            ExportSpec sp = desk.spec();
            Map<String, Integer> many = new LinkedHashMap<>();
            if (desk.made() != null) {
                desk.made().sizes().forEach(z -> many.merge(z.sheet(), z.rows(), Integer::sum));
            }
            List<TickTable.Row<String>> l = new ArrayList<>();
            for (ExportSpec.Sheet s : sp.sheets()) {
                boolean table0 = !Columns.of(s.type()).isEmpty();
                l.add(new TickTable.Row<>(s.id(), true, List.of(TickTable.Cell.of(s.called(sp.labels())), TickTable.Cell.in(Labels.VI.t("sheet." + s.type().name()), k -> k.neutral),
                        none(desk, s.type()).isEmpty() ? TickTable.Cell.in(takes(s, ExportFiles.config(ui)), k -> k.neutral) : TickTable.Cell.in(none(desk, s.type()), k -> k.warning), TickTable.Cell.of(s.on() && table0 && many.containsKey(s.id()) ? String.valueOf(many.get(s.id())) : "")), null));
            }
            filling[0] = true;
            try {
                table.show(l);
                table.tick(sp.sheets().stream().filter(ExportSpec.Sheet::on).map(ExportSpec.Sheet::id).toList());
            } finally {
                filling[0] = false;
            }
            buttons.run();
        };
        table.table.getSelectionModel().addListSelectionListener(e -> buttons.run());
        up.addActionListener(Ui.safe(e -> move(desk, one.get(), -1)));
        down.addActionListener(Ui.safe(e -> move(desk, one.get(), 1)));
        drop.addActionListener(Ui.safe(e -> {
            ExportSpec.Sheet s = one.get();
            desk.draft.look(sp -> sp.sheets(sp.sheets().stream().filter(x -> !x.id().equals(s.id())).toList()));
        }));
        takes.addActionListener(Ui.safe(e -> {
            ExportSpec.Sheet s = one.get();
            rows(ui, f, s.type(), s.account(), s.filter(), letters(desk), x -> desk.draft.look(sp -> sp.sheet(s.id(), k -> {
                String was = takes(k, ExportFiles.config(ui));
                ExportSpec.Sheet now = new ExportSpec.Sheet(k.id(), k.type(), k.vi(), k.en(), x[0], x[1], k.on(), k.cols(), k.frozen());
                boolean named = !k.vi().isEmpty() && !was.replaceAll("[, \"]", "").startsWith(k.vi().replaceAll("[, \"]", ""));       // a name of the user's own stays
                return named ? now : now.named(x[2], x[3]);
            })));
        }));
        BarButton add = new BarButton("Thêm sheet").glyph(Icons::plus);
        add.opens(() -> {
            ClusterMenu m = ClusterMenu.popup();
            Map<SheetDef.Type.Group, ClusterMenu> groups = new LinkedHashMap<>();
            for (SheetDef.Type k : kinds(desk.spec())) {
                if (!k.shared()) {
                    ClusterMenu in = groups.computeIfAbsent(k.group, g -> m.sub(g.label, Icons::folder));
                    String no = none(desk, k);
                    in.item(Labels.VI.t("sheet." + k.name()), Icons::document, no.replaceFirst("\\.$", ""), () -> add(desk, k, new String[] {"", "", "", ""}));
                } else if (k == SheetDef.Type.FILTER || k == SheetDef.Type.ACCOUNT) {
                    m.item(k == SheetDef.Type.FILTER ? "Theo bộ lọc..." : "Theo tài khoản...", Icons::filter, () -> rows(ui, f, k, "*", "", letters(desk), x -> add(desk, k, x)));
                } else {
                    m.item(Labels.VI.t("sheet." + k.name()), Icons::document, () -> add(desk, k, new String[] {"", "", "", ""}));
                }
            }
            return m.menu();
        });
        add.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        Component grid = MainPanel.scroll(table.table);
        grid.setPreferredSize(new Dimension(100, Theme.current().scaled(330)));
        f.fill(grid, 0);
        desk.onChange(fill);
        fill.run();
        f.left(add, up, down, takes, drop);
        f.onClose(() -> {
            table.done();
            desk.forget(fill);
        });
        f.right(f.closeButton("Đóng"));
        f.show();
    }

    private static List<String> letters(ExportDesk desk) {
        return desk.data() == null ? List.of() : desk.data().letters();
    }

    static void add(ExportDesk desk, SheetDef.Type k, String[] x) {
        ExportSpec.Sheet n = desk.spec().fresh(k, x[0], x[1], x[2], x[3]);
        desk.draft.look(sp -> {
            List<ExportSpec.Sheet> l = new ArrayList<>(sp.sheets());
            l.add(n);
            return sp.sheets(l);
        });
    }

    static void move(ExportDesk desk, ExportSpec.Sheet s, int by) {
        desk.draft.look(sp -> {
            List<ExportSpec.Sheet> l = new ArrayList<>(sp.sheets());
            int i = l.indexOf(s);
            if (i >= 0 && i + by >= 0 && i + by < l.size()) {
                l.remove(i);
                l.add(i + by, s);
            }
            return sp.sheets(l);
        });
    }

    // ------------------------------------------------------------------ what looks like a secret
    /** @param go to the cell it stands in */
    static void secrets(MainPanel ui, DialogFrame over, ExportDesk desk, Consumer<ExportRunner.Found> go) {
        DialogFrame f = new DialogFrame(ui, over, "Chỗ giống token, mật khẩu hoặc địa chỉ nội bộ", "Che thì trong file là " + desk.spec().labels().t("cell.covered") + ", dữ liệu dự án còn nguyên. Mỗi chữ chỉ hiện chỗ thấy đầu tiên.", 820);
        JButton cover = Ui.solidPrimary("Che chỗ đã chọn", null), leave = Ui.secondaryBtn("Để nguyên, tôi đã xem", null);
        List<TickTable<String>> t = new ArrayList<>();
        Map<String, ExportRunner.Found> of = new LinkedHashMap<>();
        Runnable buttons = () -> {
            boolean some = !t.isEmpty() && t.get(0).ticked().stream().anyMatch(of::containsKey);
            cover.setEnabled(some);
            leave.setEnabled(some);
        };
        TickTable<String> table = new TickTable<>("Chỗ giống bí mật", new String[] {"Giống", "Thấy", "Ở đâu"}, new int[] {150, 300, 320}, buttons);
        t.add(table);
        table.tall(2, 30, k -> {
            if (of.containsKey(k)) {
                go.accept(of.get(k));
            }
        });
        Runnable fill = () -> {
            if (desk.made() == null || !desk.current()) {
                return;
            }
            Set<String> before = new LinkedHashSet<>(of.keySet()), on = table.ticked();
            of.clear();
            desk.made().secrets().forEach(x -> of.put(x.hit().mark(), x));
            if (of.isEmpty()) {
                f.close();
                return;
            }
            table.show(of.values().stream().map(x -> new TickTable.Row<>(x.hit().mark(), true, List.of(TickTable.Cell.chip(x.hit().kind().label, k -> k.danger), TickTable.Cell.mono(x.hit().masked()),
                    TickTable.Cell.in("Sheet " + x.sheet() + (x.heading().isEmpty() ? "" : ", cột " + x.heading()) + (x.row().isEmpty() ? "" : "."), k -> k.neutral).link(x.row().isEmpty() ? "" : "Tới ô đó")), null)).toList());
            on.removeIf(k -> !of.containsKey(k));
            of.keySet().stream().filter(k -> !before.contains(k)).forEach(on::add);
            table.tick(on);
        };
        cover.addActionListener(Ui.safe(e -> {
            Set<String> marks = table.ticked();
            ProjectData d = desk.data();
            var s = desk.draft.state();
            f.work("Đang che", () -> ExportRunner.cover(d, s.spec(), s.edits(), desk.extra(), marks), x -> {
                if (desk.draft.state() != s) {
                    f.wrong("File vừa thay đổi, che lại lần nữa.");
                } else if (!desk.draft.edit(was -> x)) {
                    f.wrong("Các chỗ này nằm ở tên cột, tên sheet hoặc trang JCrawl tự dựng nên không che được. Bỏ sheet đó, đổi tên cột, hoặc để nguyên nếu bạn đã xem.");
                }
            });
        }));
        leave.addActionListener(Ui.safe(e -> {
            Set<String> marks = table.ticked();
            desk.draft.edit(x -> x.allow(marks, true));
        }));
        Component grid = MainPanel.scroll(table.table);
        grid.setPreferredSize(new Dimension(100, Theme.current().scaled(300)));
        f.fill(grid, 0);
        desk.onChange(fill);
        f.onClose(() -> desk.forget(fill));
        f.right(f.closeButton("Đóng"), leave, cover);
        fill.run();
        buttons.run();
        if (!of.isEmpty()) {
            f.show();
        }
    }

    // ------------------------------------------------------------------ the pictures of a question
    static void pictures(MainPanel ui, DialogFrame over, ExportDesk desk, String question) {
        ProjectData.QaRef q = desk.data() == null ? null : desk.data().allQa().stream().filter(x -> x.item().id().equals(question)).findFirst().orElse(null);
        if (q == null || q.item().imgs().isEmpty()) {
            Ui.hint(over == null ? ui.root() : over.dialog, "Câu này không có ảnh");
            return;
        }
        DialogFrame f = new DialogFrame(ui, over, "Ảnh của câu này", "Bỏ chọn thì ảnh không vào file. Chú thích sửa ở đây chỉ đổi trong file.", 640);
        Theme t = Theme.current();
        int w = t.scaled(200), h = t.scaled(120);
        SidePane.Stack all = new SidePane.Stack(Theme.SPACE_3);
        Thumbs small = new Thumbs(ui, 2 * w, 2 * h, all::repaint);
        Map<String, JCheckBox> on = new LinkedHashMap<>();
        Map<String, JTextField> words = new LinkedHashMap<>();
        Runnable keep = () -> desk.draft.edit(e -> {
            var x = e;
            for (QaItem.QaImage i : q.item().imgs()) {
                String c = words.get(i.name()).getText().strip();
                x = x.picture(question, i.name(), on.get(i.name()).isSelected()).caption(question, i.name(), c.equals(Text.nz(i.title()).strip()) ? "" : c);
            }
            return x;
        });
        for (QaItem.QaImage i : q.item().imgs()) {
            String key = question + "/" + i.name();
            JCheckBox b = box("Cho ảnh này vào file", !desk.draft.edits().hidden().contains(key));
            JTextField c = new JTextField(desk.draft.edits().captions().getOrDefault(key, Text.nz(i.title())));
            c.getAccessibleContext().setAccessibleName("Chú thích ảnh");
            on.put(i.name(), b);
            words.put(i.name(), c);
            SidePane.Stack right = new SidePane.Stack(Theme.SPACE_2);
            right.add(Ui.muted(i.role().label));
            right.add(b);
            right.add(SidePane.titled("Chú thích", c));
            if (desk.draft.spec().client()) {
                JButton b2 = Ui.secondaryBtn(look(desk, q, i.name()) == null ? "Sửa ảnh trên web" : "Sửa tiếp trên web", null, () -> {
                    keep.run();
                    f.close();
                    ui.web.openPicture(desk.draft.spec().id(), question, i.name());
                });
                b2.setToolTipText("Cắt, khoanh, thêm mũi tên, ghi chữ hoặc che trước khi gửi khách. Ảnh gốc trong dự án không đổi.");
                right.add(b2);
            }
            JPanel top = new JPanel(new BorderLayout());
            top.setOpaque(false);
            top.add(right, BorderLayout.NORTH);
            JPanel line = new JPanel(new BorderLayout(Theme.SPACE_4, 0));
            line.setOpaque(false);
            PictureLook look = look(desk, q, i.name());
            line.add(new Shot(small, look == null ? key : key + "#" + look.sign(), () -> painted(look, picture(ui, q, i.name())), w, h), BorderLayout.WEST);
            line.add(top, BorderLayout.CENTER);
            all.add(line);
        }
        f.add(all, 0);
        JButton go = Ui.solidPrimary("Lưu", null, () -> {
            keep.run();
            f.close();
        });
        f.right(f.closeButton("Hủy"), go);
        f.show();
    }

    /** V_16.19: how this picture goes to the client, null = as it is, or the file is for the team. */
    static PictureLook look(ExportDesk desk, ProjectData.QaRef q, String name) {
        return desk.data() == null || !desk.draft.spec().client() ? null : desk.data().look(q.item().id(), name);
    }

    static byte[] painted(PictureLook look, byte[] picture) {
        return look == null ? picture : look.paint(picture);
    }

    /** Not for the EDT. */
    static byte[] picture(MainPanel ui, ProjectData.QaRef q, String name) {
        byte[] b = q.images() == null ? null : q.images().image(name);
        var sync = b == null && ui.project.ready() ? ui.project.sync() : null;
        return sync == null ? b : sync.remoteImage(q, name);
    }

    static final class Shot extends Drawn {
        private static final long serialVersionUID = 1L;
        private final transient Thumbs small;
        private final transient java.util.function.Supplier<byte[]> read;
        private final String key;

        Shot(Thumbs small, String key, java.util.function.Supplier<byte[]> read, int w, int h) {
            super(AccessibleRole.ICON);
            this.small = small;
            this.key = key;
            this.read = read;
            setPreferredSize(new Dimension(w, h));
            getAccessibleContext().setAccessibleName("Ảnh");
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.current();
            int w = getPreferredSize().width, h = getPreferredSize().height;
            g.setColor(t.surfaceAlt);
            g.fillRect(0, 0, w, h);
            Image i = small.of(key, read);
            if (i != null) {
                double f = Math.min(w / (double) i.getWidth(null), h / (double) i.getHeight(null));
                int pw = (int) (i.getWidth(null) * f), ph = (int) (i.getHeight(null) * f);
                g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(i, (w - pw) / 2, (h - ph) / 2, pw, ph, null);
            } else {
                g.setFont(t.smallFont);
                g.setColor(t.muted);
                String s = small.lost(key) ? "Không còn ảnh này" : "Đang đọc ảnh";
                g.drawString(s, (w - g.getFontMetrics().stringWidth(s)) / 2, h / 2);
            }
            g.setColor(t.border);
            g.drawRect(0, 0, w - 1, h - 1);
            g.dispose();
        }
    }
}
