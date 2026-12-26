package themythofcrawl.ui;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;

import themythofcrawl.project.CoverageStats;
import themythofcrawl.project.ProjectConfig.Account;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectData;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17: the web accounts of the project (the logins of the tested site, one column each) and the next one to work with. Everybody of the
 * team may change the list; merging and splitting lose nothing.
 */
final class AccountDialogs {
    private AccountDialogs() {
    }

    /** Folders of this computer by letter of the account. */
    static Map<String, Path> here(ProjectData d) {
        Map<String, Path> out = new LinkedHashMap<>();
        if (d != null) {
            d.locals().forEach(l -> out.putIfAbsent(l.letter(), l.dir()));
        }
        return out;
    }

    /** Who worked with it: "An, Bình". */
    static Map<String, String> people(ProjectData d) {
        Map<String, List<String>> by = new LinkedHashMap<>();
        if (d != null) {
            d.people().forEach(p -> p.letters().forEach(l -> by.computeIfAbsent(l, k -> new ArrayList<>()).add(p.person())));
        }
        return by.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> String.join(", ", e.getValue())));
    }

    static void open(MainPanel ui, Path dir) {
        ui.openWorkspaceFromFamily(ui.workspaces.open(dir));
    }

    // ------------------------------------------------------------------ the list
    /** {@code letter}: the one that is picked at first, null = the one that is open. */
    static void list(MainPanel ui, String letter) {
        ProjectService ps = ui.project;
        if (!ps.ready()) {
            return;
        }
        DialogFrame f = new DialogFrame(ui, "Tài khoản web", "Tài khoản đăng nhập vào trang web, mỗi tài khoản một cột. Nhiều người dùng chung một tài khoản được. Ai sửa cũng tới cả nhóm.", 860);
        ProjectConfig cfg = ps.config();
        ProjectData d = ps.seen();
        CoverageStats st = d == null ? null : CoverageStats.of(d);
        Map<String, Path> here = here(d);
        Map<String, String> who = people(d);
        String mine = ps.myLetter();
        List<Account> all = new ArrayList<>();
        CarryDialogs.Rows m = new CarryDialogs.Rows(List.of("", "Tên", "Tên khác", "Đã gọi", "Người làm", "Trạng thái"), List.of());
        ThemedTable t = new ThemedTable(m);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        t.getAccessibleContext().setAccessibleName("Tài khoản web của dự án");
        JTextField name = new JTextField(20), others = new JTextField(28);
        JButton save = Ui.secondaryBtn("Lưu tên", null);
        BarButton merge = new BarButton("Gộp vào");
        JButton split = Ui.secondaryBtn("Tách ra", null);
        JButton open = Ui.secondaryBtn("Mở workspace", null);
        java.util.function.Supplier<Account> one = () -> t.getSelectedRow() < 0 ? null : all.get(t.convertRowIndexToModel(t.getSelectedRow()));
        Runnable picked = () -> {
            Account a = one.get();
            name.setText(a == null ? "" : a.name());
            others.setText(a == null ? "" : String.join(", ", a.aliases()));
            save.setEnabled(false);
            merge.setEnabled(a != null && !a.merged() && cfg.activeAccounts().size() > 1);
            split.setEnabled(a != null && a.merged());
            open.setEnabled(a != null && here.containsKey(a.letter()) && !a.letter().equals(mine));
        };
        java.util.function.Consumer<String> fill = keep -> {
            all.clear();
            all.addAll(cfg.accounts);
            m.set(all.stream().map(a -> List.<Object>of(a.letter(), a.name(), String.join(", ", a.aliases()), a.merged() || st == null ? "" : called(st, d, a.letter()),
                    who.getOrDefault(a.letter(), ""), state(cfg, a, mine, here))).toList());
            for (int i = 0; i < all.size(); i++) {
                if (all.get(i).letter().equals(keep)) {
                    t.setRowSelectionInterval(t.convertRowIndexToView(i), t.convertRowIndexToView(i));
                }
            }
            picked.run();
            hint(f, cfg);
        };
        CarryDialogs.style(t, 40, 170, 170, 80, 150, 190);
        t.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                picked.run();
            }
        });
        Runnable typed = () -> {
            Account a = one.get();
            save.setEnabled(a != null && !name.getText().isBlank() && !(name.getText().trim().equals(a.name()) && split(others.getText()).equals(a.aliases())));
        };
        Ui.onType(name, typed);
        Ui.onType(others, typed);
        save.addActionListener(Ui.safe(e -> {
            Account a = one.get();
            String n = name.getText().trim();
            if (a == null || n.isEmpty()) {
                return;
            }
            Account same = cfg.activeAccounts().stream().filter(x -> !x.letter().equals(a.letter()) && x.name().equalsIgnoreCase(n)).findFirst().orElse(null);
            if (same != null) {
                f.wrong("Đã có " + same.display() + ". Cùng một tài khoản thì bấm Gộp vào, khác thì đặt tên khác.");
                return;
            }
            ps.nameAccount(a.letter(), n, split(others.getText()));
            fill.accept(a.letter());
            f.say("Đã lưu tên " + n + ".", x -> x.success);
        }));
        merge.opens(() -> {
            Account a = one.get();
            ClusterMenu menu = ClusterMenu.popup();
            if (a != null) {
                menu.head("Gộp " + a.display() + " vào", "Dữ liệu của hai bên hiện chung một cột, tách lại được");
                cfg.activeAccounts().stream().filter(x -> !x.letter().equals(a.letter())).limit(12).forEach(x -> menu.item(x.display(), Icons::folder, () -> {
                    if (ps.mergeAccount(a.letter(), x.letter())) {
                        fill.accept(a.letter());
                        f.say("Đã gộp " + a.display() + " vào " + x.display() + ". Bấm Tách ra nếu gộp nhầm.", th -> th.success);
                    }
                }));
            }
            return menu.menu();
        });
        merge.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        split.addActionListener(Ui.safe(e -> {
            Account a = one.get();
            if (a != null && ps.splitAccount(a.letter())) {
                fill.accept(a.letter());
                f.say(a.display() + " có lại cột riêng.", x -> x.success);
            }
        }));
        open.addActionListener(Ui.safe(e -> {
            Account a = one.get();
            if (a != null) {
                f.close();
                open(ui, here.get(a.letter()));
            }
        }));
        JScrollPane sp = MainPanel.scroll(t);
        sp.setPreferredSize(new Dimension(100, Theme.current().scaled(Math.max(150, Math.min(330, 44 + 26 * Math.max(3, cfg.accounts.size()))))));
        f.fill(sp, Theme.SPACE_3);
        JPanel fields = Ui.flow(FlowLayout.LEFT, labelled("Tên", name), labelled("Tên khác, cách nhau bằng dấu phẩy", others));
        fields.setOpaque(false);
        f.add(fields, Theme.SPACE_2);
        JPanel acts = Ui.flow(FlowLayout.LEFT, save, merge, split, open);
        acts.setOpaque(false);
        f.add(acts, 0);
        f.left(Ui.secondaryBtn("Thêm tài khoản...", x -> Icons.plus(x.success.text()), () -> {
            f.close();
            next(ui);
        }));
        f.right(f.closeButton("Đóng"));
        fill.accept(letter == null ? mine : letter);
        f.show();
    }

    private static Component labelled(String name, JTextField in) {
        JPanel p = new SidePane.Stack();
        p.add(Ui.muted(name));
        p.add(in);
        in.getAccessibleContext().setAccessibleName(name);
        return p;
    }

    private static List<String> split(String typed) {
        return java.util.Arrays.stream(typed.split("[,;]")).map(String::trim).filter(x -> !x.isEmpty()).distinct().toList();
    }

    /** "20/26", or how many it reached while there is no file. */
    static String called(CoverageStats st, ProjectData d, String letter) {
        if (st.listed() > 0) {
            return st.account(letter).text();
        }
        long n = d.rows().stream().filter(r -> !r.excluded && r.cells.get(letter) != null && r.cells.get(letter).status == themythofcrawl.project.AccStatus.DONE).count();
        return n + " API";
    }

    private static String state(ProjectConfig cfg, Account a, String mine, Map<String, Path> here) {
        return a.merged() ? "đã gộp vào " + cfg.accountDisplay(a.mergedInto()) : a.letter().equals(mine) ? "đang mở" : here.containsKey(a.letter()) ? "" : "chưa có trên máy này";
    }

    private static void hint(DialogFrame f, ProjectConfig cfg) {
        List<String[]> l = cfg.similarPairs();
        if (l.isEmpty()) {
            f.say("Cùng một người đăng nhập thì JCrawl tự gộp, tách lại được.", null);
        } else {
            f.say("Tên giống nhau, có thể là một tài khoản: " + l.stream().limit(3).map(p -> cfg.accountDisplay(p[0]) + " và " + cfg.accountDisplay(p[1])).collect(Collectors.joining("; ")) + ".",
                    x -> x.warning);
        }
    }

    // ------------------------------------------------------------------ the next one
    static void next(MainPanel ui) {
        next(ui, null);
    }

    /** A workspace for one more account: the same branches and the same standard file, no API yet. {@code letter}: the account that is picked at first. */
    static void next(MainPanel ui, String letter) {
        ProjectService ps = ui.project;
        Path from = ui.carry.here();
        if (!ps.ready() || from == null) {
            ui.info("Workspace này chưa lưu trên đĩa nên chưa thêm tài khoản được.");
            return;
        }
        DialogFrame f = new DialogFrame(ui, "Thêm tài khoản web", "JCrawl mở một workspace mới cho tài khoản này, giữ cây nhánh và file chuẩn, chưa có API nào.", 560);
        ProjectConfig cfg = ps.config();
        Map<String, Path> here = here(ps.seen());
        ButtonGroup group = new ButtonGroup();
        Map<JRadioButton, String> known = new LinkedHashMap<>();
        for (Account a : cfg.activeAccounts()) {
            if (!here.containsKey(a.letter()) && !a.letter().equals(ps.myLetter())) {
                JRadioButton r = new JRadioButton(a.display() + (a.aliases().isEmpty() ? "" : ", còn gọi là " + String.join(", ", a.aliases())));
                known.put(r, a.letter());
            }
        }
        JRadioButton fresh = new JRadioButton("Tài khoản chưa có trong danh sách");
        JTextField name = new JTextField(24);
        name.putClientProperty("JTextField.placeholderText", "Ví dụ: nhân viên, khách, staff");
        name.getAccessibleContext().setAccessibleName("Tên tài khoản web");
        if (!known.isEmpty()) {
            f.add(SidePane.text("Nhóm đã có các tài khoản sau, máy này chưa có workspace. Trùng thì chọn, đừng tạo mới.", t -> t.baseFont, null), Theme.SPACE_2);
            known.keySet().forEach(r -> {
                r.setOpaque(false);
                group.add(r);
                f.add(r, Theme.SPACE_1);
            });
            fresh.setOpaque(false);
            group.add(fresh);
            f.add(fresh, Theme.SPACE_2);
            JRadioButton first = known.entrySet().stream().filter(e -> e.getValue().equals(letter)).map(Map.Entry::getKey).findFirst()
                    .orElse(known.keySet().iterator().next());
            first.setSelected(true);
        }
        f.field("Tên tài khoản", name, "Tên bạn dùng để đăng nhập trang web, hoặc vai trò của nó.");
        String[] asked = {""};
        JButton go = Ui.solidPrimary("Mở workspace mới", null, () -> {
            String l = known.entrySet().stream().filter(e -> e.getKey().isSelected()).map(Map.Entry::getValue).findFirst().orElse(null);
            String n = l != null ? cfg.account(l).name() : name.getText().trim();
            if (n.isEmpty() && l == null) {
                f.wrong("Nhập tên tài khoản trước.");
                name.requestFocusInWindow();
                return;
            }
            Account same = l != null || asked[0].equals(n) ? null : similarTo(cfg, n);
            if (same != null) {
                asked[0] = n;                                                  // the second time it is meant so
                boolean has = here.containsKey(same.letter()) || same.letter().equals(ps.myLetter());
                f.wrong("Đã có " + same.display() + ", tên gần giống." + (has ? " Workspace của tài khoản đó có trên máy này rồi." : " Cùng một tài khoản thì chọn dòng đó.")
                        + " Khác nhau thật thì bấm lần nữa để tạo.");
                return;
            }
            create(ui, f, from, l, n);
        });
        if (!known.isEmpty()) {
            Runnable which = () -> name.setEnabled(fresh.isSelected());
            known.keySet().forEach(r -> r.addActionListener(e -> which.run()));
            fresh.addActionListener(e -> {
                which.run();
                name.requestFocusInWindow();
            });
            which.run();
        }
        f.right(f.closeButton("Hủy"), go);
        f.show();
    }

    private static void create(MainPanel ui, DialogFrame f, Path from, String letter, String name) {
        ProjectService ps = ui.project;
        f.work("Đang tạo workspace", () -> {
            ui.engine.flush();
            return ui.workspaces.createChild(from, name.isEmpty() ? letter : name, ui.engine.templateStateJson());
        }, (FileStorage child) -> {
            String l = letter;
            if (l == null) {
                l = ps.addAccount(name, here(ps.seen()).keySet()).letter();
            }
            Workspaces.setMeta(child.dir(), "letter", l);
            f.close();
            ui.openWorkspaceFromFamily(child);
            ui.project.syncSoon();
            ui.flash("Đang mở workspace của " + ui.project.config().accountDisplay(l) + ", chưa có API nào");
        });
    }

    /** An existing web account with a similar name / other name, or null. */
    static ProjectConfig.Account similarTo(ProjectConfig cfg, String name) {
        for (ProjectConfig.Account a : cfg.activeAccounts()) {
            if (ProjectConfig.similar(a.name(), name) || a.aliases().stream().anyMatch(x -> ProjectConfig.similar(x, name))) {
                return a;
            }
        }
        return null;
    }
}
