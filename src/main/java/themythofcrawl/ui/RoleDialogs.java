package themythofcrawl.ui;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.JTextField;
import javax.swing.filechooser.FileNameExtensionFilter;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Jwt;
import themythofcrawl.core.LoginLook;
import themythofcrawl.core.LoginPaste;
import themythofcrawl.core.Text;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.Roles;
import themythofcrawl.model.RuleMode;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/** V_16.21: the windows of {@link RolesPage}: add a role, paste a login, take one from what was captured, compare two, read and write the list. EDT. */
final class RoleDialogs {
    private RoleDialogs() {
    }

    // ------------------------------------------------------------------ what the site answered, in words
    static String brief(Engine.ProbeResult r) {
        return r.error() != null || r.status() == null ? "Lỗi kết nối" : r.alive() ? "Dùng được" : r.status() == 401 ? "Hết hạn" : r.status() == 403 ? "Bị chặn" : "Mã " + r.status();
    }

    static String said(Engine.ProbeResult r) {
        String b = brief(r);
        return r.error() != null || r.status() == null || b.startsWith("Mã") ? b : b + ", mã " + r.status();
    }

    // ------------------------------------------------------------------ add
    /** What was typed for a new role and closed before it was added; only as long as this window lives. */
    private record Draft(String name, Role.Tier tier, String text) {
    }

    private static final Map<MainPanel, Draft> DRAFTS = new java.util.WeakHashMap<>();

    /** A new role: its name, its group, and what it logs in with. */
    static final class Add {
        final SidePane.Stack panel = new SidePane.Stack(Theme.SPACE_3);
        final JTextField name = Ui.high(new JTextField(24));
        final JComboBox<Role.Tier> tier = Ui.high(new JComboBox<>(Role.Tier.values()));
        final LoginForm login = new LoginForm(() -> told());
        final JCheckBox captured = new JCheckBox("", true);
        final WrappedText bare = WrappedText.muted("Vai trò này gửi request không có token và cookie, như người chưa đăng nhập.", 420);
        private final String start;
        private boolean chosen, guessing;

        Add(int number, int apis) {
            start = String.format("%02d_", number);
            name.setText(start);
            name.putClientProperty("JTextField.selectAllOnFocusPolicy", "never");       // the number stays, the name is typed behind it
            tier.setRenderer(new javax.swing.DefaultListCellRenderer() {
                private static final long serialVersionUID = 1L;

                @Override
                public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> l, Object v, int i, boolean sel, boolean focus) {
                    return super.getListCellRendererComponent(l, v instanceof Role.Tier t ? RoleForm.word(t) : v, i, sel, focus);
                }
            });
            tier.addActionListener(Ui.safe(e -> {
                chosen |= !guessing;
                told();
            }));
            Ui.onType(name, this::guess);
            captured.setText("Thêm vào " + apis + " API đã bắt, chưa gửi gì");
            captured.setToolTipText("Bỏ chọn thì chỉ API bắt từ giờ mới có vai trò này");
            captured.setVisible(apis > 0);
            captured.setSelected(apis > 0);
            captured.setOpaque(false);
            panel.add(SidePane.titled("Tên", name));
            panel.add(SidePane.titled("Nhóm quyền", tier));
            panel.add(SidePane.titled("Đăng nhập bằng", login.panel));
            panel.add(bare);
            panel.add(captured);
            guess();
        }

        /** The group follows the name until one is chosen. */
        private void guess() {
            if (!chosen) {
                guessing = true;
                Role.Tier t = Role.Tier.infer(name.getText(), List.of());
                tier.setSelectedItem(t);
                guessing = false;
            }
            told();
        }

        private boolean guest() {
            return tier.getSelectedItem() == Role.Tier.GUEST && login.rules().isEmpty();
        }

        private void told() {
            if (bare != null && bare.isVisible() != guest()) {
                bare.setVisible(guest());
                panel.revalidate();
            }
        }

        /** What is wrong, null = it can be added. */
        String wrong(Engine engine) {
            String n = name.getText().strip();
            if (n.isEmpty() || n.equals(start)) {
                return "Hãy gõ tên vai trò, ví dụ " + start + "NhanVien.";
            }
            String bad = engine.wrongRoleName(n, null);
            return bad != null ? bad : login.unknown() ? "Chưa nhận ra đăng nhập trong đoạn đã dán. Sửa hoặc xóa đoạn đó rồi thêm lại." : null;
        }

        Role value() {
            List<HeaderRule> rules = guest() ? List.of(new HeaderRule("Authorization", "", RuleMode.REMOVE), new HeaderRule("Cookie", "", RuleMode.REMOVE)) : login.rules();
            return new Role(name.getText().strip(), true, rules, (Role.Tier) tier.getSelectedItem());
        }
    }

    static void add(MainPanel ui, RolesPage page) {
        Add a = new Add(ui.engine.roles().count() + 1, ui.engine.groups().size());
        Draft was = DRAFTS.remove(ui);
        if (was != null) {
            a.name.setText(was.name());
            a.tier.setSelectedItem(was.tier());
            a.login.area.setText(was.text());
        }
        DialogFrame f = new DialogFrame(ui, "Thêm vai trò", "Một tài khoản để gửi lại các API và xem tài khoản đó gọi được gì.", 640);
        f.fill(a.panel, 0);
        boolean[] done = {false};
        JButton ok = Ui.solidPrimary("Thêm vai trò", null, () -> {
            String bad = a.wrong(ui.engine);
            if (bad != null) {
                f.wrong(bad);
                return;
            }
            done[0] = true;
            f.close();
            page.addRole(a.value(), a.captured.isSelected());
        });
        f.onClose(() -> {
            if (!done[0] && !(a.name.getText().equals(a.start) && a.login.area.getText().isBlank())) {
                DRAFTS.put(ui, new Draft(a.name.getText(), (Role.Tier) a.tier.getSelectedItem(), a.login.area.getText()));
            }
        });
        f.right(f.closeButton("Hủy"), ok);
        f.enter(ok);
        f.show();
        a.name.setCaretPosition(a.name.getText().length());
    }

    // ------------------------------------------------------------------ a login for a role that is there
    static void paste(MainPanel ui, RolesPage page, RoleForm.Shown of) {
        String who = of.crawl() ? "tài khoản crawl" : of.role().name();
        DialogFrame f = new DialogFrame(ui, "Dán đăng nhập", "Đăng nhập mới của " + who + ". Token hoặc cookie cũ cùng loại sẽ được thay.", 640);
        JButton[] ok = new JButton[1];
        LoginForm form = new LoginForm(() -> {
            if (ok[0] != null) {
                f.say("", null);
            }
        });
        ok[0] = Ui.solidPrimary("Dùng đăng nhập này", null, () -> {
            List<HeaderRule> give = form.rules();
            if (give.isEmpty()) {
                f.wrong(form.area.getText().isBlank() ? "Dán token hoặc cookie vào ô ở trên trước." : "Chưa có dòng nào được chọn.");
                return;
            }
            f.close();
            use(ui, page, of, give, "Đã đổi đăng nhập");
        });
        f.fill(form.panel, 0);
        Ui.key(form.area, "ctrl ENTER", ok[0]::doClick);
        f.right(f.closeButton("Hủy"), ok[0]);
        f.show();
    }

    private static void use(MainPanel ui, RolesPage page, RoleForm.Shown of, List<HeaderRule> give, String what) {
        List<HeaderRule> had = of.crawl() ? ui.engine.originalProfile().rules()
                : ui.engine.roles().all().stream().filter(r -> r.name().equals(of.role().name())).map(Role::rules).findFirst().orElse(null);
        if (had == null) {
            ui.flash("Vai trò " + of.role().name() + " không còn nữa nên chưa đổi gì");
            return;
        }
        if (page.setRules(of, LoginPaste.into(had, give), what)) {
            ui.flash(what + " của " + (of.crawl() ? "tài khoản crawl" : of.role().name()) + ", dùng cho mọi lần gửi từ giờ");
        } else {
            ui.flash("Đăng nhập này đang được dùng rồi");
        }
    }

    // ------------------------------------------------------------------ out of what was captured
    static void take(MainPanel ui, RolesPage page, RoleForm.Shown of) {
        String who = of.crawl() ? "tài khoản crawl" : of.role().name();
        DialogFrame f = new DialogFrame(ui, "Lấy từ API đã bắt", "Token và cookie có trong các API đã bắt, mới nhất ở trên. Chọn cái của " + who + ".", 1000);
        TickTable<HeaderRule>[] table = new TickTable[1];
        JButton[] ok = new JButton[1];
        JCheckBox only = new JCheckBox("Chỉ gửi các cookie đang chọn, bỏ mọi cookie khác của tài khoản crawl", true);
        only.setOpaque(false);
        table[0] = new TickTable<HeaderRule>("Đăng nhập đã bắt được", new String[] {"Loại", "Tên", "Giá trị", "Tài khoản", "Phiên", "Lấy từ"}, new int[] {70, 130, 200, 150, 110, 260}, () -> {
            if (ok[0] != null) {
                int n = table[0].ticked().size();
                ok[0].setText(n == 0 ? "Dùng dòng đang chọn" : "Dùng " + n + " dòng đang chọn");
                ok[0].setEnabled(n > 0);
                only.setVisible(table[0].ticked().stream().anyMatch(r -> r.mode() == RuleMode.COOKIE_SET));
            }
        }).oneOf(r -> r.mode().cookie() + r.name().toLowerCase(Locale.ROOT));
        List<LoginScan.Found> all = new ArrayList<>();
        ok[0] = Ui.solidPrimary("Dùng dòng đang chọn", null, () -> {
            Set<HeaderRule> on = table[0].ticked();
            List<HeaderRule> give = LoginPaste.rules(all.stream().map(LoginScan.Found::rule).filter(on::contains).toList(), only.isSelected());
            f.close();
            use(ui, page, of, give, "Đã lấy đăng nhập");
        });
        ok[0].setEnabled(false);
        only.setVisible(false);
        Ui.onDoubleClick(table[0].table, () -> {
            if (!table[0].ticked().isEmpty()) {
                ok[0].doClick();
            }
        });
        javax.swing.JScrollPane s = MainPanel.scroll(table[0].table);
        s.setPreferredSize(new java.awt.Dimension(10, Theme.current().scaled(340)));
        f.fill(s, Theme.SPACE_2);
        f.add(only);
        f.right(f.closeButton("Hủy"), ok[0]);
        f.show();
        List<themythofcrawl.model.ApiGroup> groups = ui.engine.groups();
        f.look("Đang đọc " + groups.size() + " API đã bắt...", () -> LoginScan.of(groups), l -> {
            all.addAll(l);
            table[0].show(l.stream().map(RoleDialogs::row).toList());
            ok[0].setEnabled(false);
            if (l.isEmpty()) {
                f.say("Không thấy token hay cookie nào trong " + groups.size() + " API đã bắt. Dùng Dán đăng nhập để đưa vào từ chỗ khác.", null);
            } else if (l.size() >= LoginScan.MOST) {
                f.say("Chỉ hiện " + LoginScan.MOST + " token, cookie mới nhất.", null);
            }
        });
    }

    static TickTable.Row<HeaderRule> row(LoginScan.Found x) {
        HeaderRule r = x.rule();
        LoginLook.Session s = LoginLook.session(List.of(r), System.currentTimeMillis());
        return new TickTable.Row<>(r, true, List.of(TickTable.Cell.of(r.mode().cookie() ? "Cookie" : "Header"), TickTable.Cell.of(r.name()), TickTable.Cell.mono(LoginLook.shown(r)),
                TickTable.Cell.of(LoginForm.who(List.of(r))), s.untilMs() > 0 ? TickTable.Cell.chip(s.words(), RolesPage.tone(s.state())) : TickTable.Cell.of(""), TickTable.Cell.of(x.from())));
    }

    // ------------------------------------------------------------------ what a token says
    static void token(MainPanel ui, Role r) {
        String values = r.rules().stream().filter(x -> !x.mode().removes()).map(HeaderRule::value).collect(Collectors.joining("\n"));
        DialogFrame f = new DialogFrame(ui, "Nội dung token", r.name().equals(Role.ORIGINAL_PROFILE_NAME) ? Role.ORIGINAL_LABEL : r.name(), 640);
        SidePane.Area a = new SidePane.Area(14);
        String text = Jwt.preview(values);
        a.setText(text);
        a.setEditable(false);
        a.setFont(Theme.current().monoFont);
        a.setCaretPosition(0);
        f.fill(a.box(), 0);
        f.left(Ui.secondaryBtn("Chép nội dung", Icons::document, () -> {
            Ui.copyToClipboard(text);
            f.say("Đã chép nội dung đọc được, không kèm chữ ký.", null);
        }));
        f.right(f.closeButton("Đóng"));
        f.show();
    }

    // ------------------------------------------------------------------ two roles side by side
    /** One header or cookie of two roles. */
    record Pair(String name, HeaderRule a, HeaderRule b) {
        boolean same() {
            return a != null && b != null && a.mode() == b.mode() && (a.mode().removes() || a.value().equals(b.value()));
        }

        String said(String an, String bn) {
            return same() ? "Giống nhau" : b == null ? "Chỉ " + an : a == null ? "Chỉ " + bn : a.mode() != b.mode() ? "Khác cách" : "Khác giá trị";
        }
    }

    static List<Pair> pairs(Role a, Role b) {
        Map<String, Pair> out = new LinkedHashMap<>();
        for (HeaderRule r : a.rules()) {
            out.putIfAbsent(r.mode().cookie() + r.name().toLowerCase(Locale.ROOT), new Pair(r.name(), r, null));
        }
        for (HeaderRule r : b.rules()) {
            out.merge(r.mode().cookie() + r.name().toLowerCase(Locale.ROOT), new Pair(r.name(), null, r), (x, y) -> x.b() == null ? new Pair(x.name(), x.a(), y.b()) : x);
        }
        return List.copyOf(out.values());
    }

    static void compare(MainPanel ui, String first) {
        List<Role> all = new ArrayList<>(ui.engine.roles().all());
        all.add(0, ui.engine.originalProfile().withName(Role.ORIGINAL_LABEL));
        if (all.size() < 3) {
            ui.flash("Cần ít nhất hai vai trò để so sánh");
            return;
        }
        String[] names = all.stream().map(Role::name).toArray(String[]::new);
        JComboBox<String> a = new JComboBox<>(names), b = new JComboBox<>(names);
        for (JComboBox<String> c : List.of(a, b)) {
            c.setPreferredSize(new java.awt.Dimension(Theme.current().scaled(260), Theme.current().scaled(Theme.CONTROL)));
        }
        int at = 1;
        for (int i = 1; i < names.length; i++) {
            at = names[i].equals(first) ? i : at;
        }
        a.setSelectedIndex(at);
        b.setSelectedIndex(at == 1 ? 2 : 1);
        JCheckBox diff = new JCheckBox("Chỉ hiện chỗ khác nhau");
        diff.setOpaque(false);
        GroupTable t = new GroupTable("So sánh hai vai trò", () -> {
            // only to be read
        }).free();
        DialogFrame f = new DialogFrame(ui, "So sánh hai vai trò", "Khác nhau ở header và cookie nào. Giá trị đăng nhập được che bớt.", 860);
        Runnable show = () -> {
            Role x = all.get(a.getSelectedIndex()), y = all.get(b.getSelectedIndex());
            t.columns(List.of(new Column("Header hoặc cookie", 190, 100, 0), new Column(x.name(), 230, 100, 0), new Column(y.name(), 230, 100, 0), new Column("So", 160, 120, 220)));
            List<Pair> l = pairs(x, y);
            t.show(l.stream().filter(p -> !diff.isSelected() || !p.same()).map(p -> new Line(p.name() + (p.a() == null ? p.b() : p.a()).mode().cookie(), "",
                    List.of(Cell.of(p.name()), side(p.a()), side(p.b()), p.same() ? Cell.of("Giống nhau") : Cell.chip(p.said(x.name(), y.name()), z -> z.warning, "")), null, null)).toList());
            long other = l.stream().filter(p -> !p.same()).count();
            f.say(l.isEmpty() ? "Cả hai đều không đổi gì, request gửi giống hệt nhau." : other == 0 ? "Hai vai trò gửi request giống hệt nhau." : other + " chỗ khác nhau trong " + l.size() + " dòng.",
                    other == 0 ? z -> z.warning : null);
        };
        for (JComboBox<String> c : List.of(a, b)) {
            c.addActionListener(Ui.safe(e -> show.run()));
        }
        diff.addActionListener(Ui.safe(e -> show.run()));
        a.getAccessibleContext().setAccessibleName("Vai trò thứ nhất");
        b.getAccessibleContext().setAccessibleName("Vai trò thứ hai");
        javax.swing.JPanel top = Ui.flow(java.awt.FlowLayout.LEFT, a, new javax.swing.JLabel("với"), b, diff);
        top.setOpaque(false);
        f.add(top);
        javax.swing.JScrollPane s = MainPanel.scroll(t.table);
        s.setPreferredSize(new java.awt.Dimension(10, Theme.current().scaled(260)));
        f.fill(s, 0);
        f.right(f.closeButton("Đóng"));
        show.run();
        f.show();
    }

    private static Cell side(HeaderRule r) {
        return r == null ? Cell.in("không có", t -> t.neutral) : r.mode().removes() ? Cell.in(RuleRows.word(r.mode()), t -> t.neutral) : Cell.mono(LoginLook.shown(r));
    }

    // ------------------------------------------------------------------ files
    static void importJson(MainPanel ui, RolesPage page) {
        JFileChooser fc = Ask.fileChooser();
        fc.setFileFilter(new FileNameExtensionFilter("File JSON", "json"));
        if (fc.showOpenDialog(Ui.ownerWindow(page.panel)) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File file = fc.getSelectedFile();
        ui.background("list-roles-file", () -> read(file), r -> {
            if (r.wrong() != null) {
                ui.error("Không nạp được " + file.getName() + ": " + r.wrong());
                return;
            }
            put(ui, page, r.roles(), file.getName());
        });
    }

    record FileRead(List<Role> roles, String wrong) {
    }

    static FileRead read(File file) {
        try {
            if (file.length() > 20_000_000) {
                return new FileRead(List.of(), "file quá lớn, không phải danh sách vai trò.");
            }
            List<Role> l = Roles.fromJson(Files.readString(file.toPath(), StandardCharsets.UTF_8));
            return l.isEmpty() ? new FileRead(l, "file không có vai trò nào.") : new FileRead(l, null);
        } catch (java.nio.charset.CharacterCodingException e) {
            return new FileRead(List.of(), "file không phải chữ UTF-8.");
        } catch (Exception e) {
            return new FileRead(List.of(), DialogFrame.message(e));
        }
    }

    private static void put(MainPanel ui, RolesPage page, List<Role> of, String file) {
        List<Role> now = ui.engine.roles().all();
        int how = 0;
        if (!now.isEmpty()) {
            Set<String> names = now.stream().map(r -> r.name().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
            long same = of.stream().filter(r -> names.contains(r.name().toLowerCase(Locale.ROOT))).count();
            Object[] opts = {"Gộp vào danh sách", "Thay toàn bộ", "Hủy"};
            how = Ask.showOptionDialog(Ui.ownerWindow(page.panel), file + " có " + of.size() + " vai trò" + (same == 0 ? "." : ", " + same + " vai trò trùng tên với danh sách đang có.")
                    + "\nGộp thì vai trò trùng tên lấy theo file, vai trò mới thêm vào cuối.\nThay toàn bộ thì bỏ " + now.size() + " vai trò đang có. Cả hai đều hoàn tác được.",
                    "Nạp vai trò từ file", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, opts, opts[0]);
        }
        if (how == 0 || how == 1) {
            take(ui, page, of, how == 1);
        }
    }

    /** The roles of a file; one that has the name of a role that is there takes its place. Names nobody can use get another one. */
    static void take(MainPanel ui, RolesPage page, List<Role> of, boolean instead) {
        int had = of.size();
        page.change("Đã nạp " + had + " vai trò", l -> {
            List<Role> out = instead ? new ArrayList<>() : new ArrayList<>(l);
            for (Role r : of) {
                Role x = r;
                if (r.name().isBlank() || Role.ORIGINAL_LABEL.equalsIgnoreCase(r.name().strip()) || Role.ORIGINAL_PROFILE_NAME.equalsIgnoreCase(r.name().strip())
                        || Engine.CRAWL_ACCOUNT.equalsIgnoreCase(r.name().strip())) {
                    x = r.withName((r.name().isBlank() ? "Vai trò" : r.name().strip()) + " " + (out.size() + 1));
                }
                int at = -1;
                for (int i = 0; i < out.size() && at < 0; i++) {
                    at = out.get(i).name().equalsIgnoreCase(x.name()) ? i : -1;
                }
                if (at < 0) {
                    out.add(x);
                } else {
                    out.set(at, x.withName(out.get(at).name()));
                }
            }
            return out;
        }, true);
    }

    static void exportJson(MainPanel ui) {
        List<Role> all = ui.engine.roles().all();
        Object[] opts = {"Không kèm token, cookie", "Kèm token, cookie", "Hủy"};
        int how = Ask.showOptionDialog(Ui.ownerWindow(ui.root()), "Xuất " + all.size() + " vai trò ra file JSON.\nKèm token, cookie thì ai có file cũng đăng nhập được bằng các tài khoản này.",
                "Xuất vai trò", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, opts, opts[0]);
        if (how != 0 && how != 1) {
            return;
        }
        File f = ui.save(Text.EXT_NAME + "_vai_tro.json", "File JSON", "json");
        if (f != null) {
            List<Role> give = how == 1 ? all : all.stream().map(RoleDialogs::open).toList();
            ui.put(f, () -> Roles.toJson(give).getBytes(StandardCharsets.UTF_8), all.size() + " vai trò" + (how == 1 ? ", kèm token và cookie" : ", không kèm token và cookie"));
        }
    }

    /** Without what somebody could log in with. */
    static Role open(Role r) {
        return r.withRules(new ArrayList<>(new LinkedHashSet<>(r.rules().stream().filter(x -> x.mode().removes() || !x.mode().cookie() && !LoginLook.login(x.name()) && !Jwt.is(x.value())).toList())));
    }
}
