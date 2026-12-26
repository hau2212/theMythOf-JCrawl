package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.Audit;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.TickTable.Cell;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "Gửi": the one window before requests go to the tested site or are opened in Repeater: which APIs, by whom, how many. It is opened
 * to choose ("Chọn vai trò..."), or as the question before something that may change data; then all that was asked for is ticked. What has only
 * one API or one account is a line, not a table. Nothing goes out by Enter. EDT.
 */
final class SendForm {
    /** What the user chose the last time, until Burp is closed. */
    record Choice(boolean crawl, Set<String> off, boolean onlyFlagged, boolean shortNames) {
    }

    /** The crawl account in the list of accounts. */
    static final String CRAWL = "\u0000";

    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_3));
    final SegmentedToggle way = new SegmentedToggle(
            SegmentedToggle.Option.of("Gửi tới site", "Gửi lần lượt theo nhịp ở Cài đặt", t -> t.send, null),
            SegmentedToggle.Option.of("Mở trong Repeater", "Mỗi request một tab, chưa gửi gì", t -> t.accent, null));
    final TickTable<String> accounts;
    final TickTable<Integer> apis = new TickTable<>("API sẽ gửi", new String[] {"API", "Method", "Đường dẫn", "Request"}, new int[] {52, 74, 300, 74}, () -> told());
    final ModernToggleSwitch flagged = new ModernToggleSwitch(false);
    final JLabel flaggedWords = new JLabel("Chỉ dòng lỗi hoặc nghi sai quyền");
    final SegmentedToggle names = new SegmentedToggle(
            SegmentedToggle.Option.of("Gọn: G01•01_Admin", "Tên nhóm tab được chép sẵn khi chỉ có một API", t -> t.accent, null),
            SegmentedToggle.Option.of("Đầy đủ: [G01:GET /duong/dan] 01_Admin", "Có cả method và đường dẫn", t -> t.accent, null));
    final WrappedText about = new WrappedText(" ", t -> t.baseFont, t -> this.warns() ? t.warning.text() : t.muted, 520);
    final JLabel count = Ui.muted("");
    final JCheckBox quiet = new JCheckBox("Không hỏi lại tới khi mở lại Burp");
    final JButton go = Ui.solidSend("Gửi", t -> Icons.send(t.send.onSolid()), () -> done());
    final JButton tabs = Ui.solidPrimary("Mở", t -> Icons.repeater(t.accent.onSolid()), () -> done());
    private final JPanel flagLine = Ui.flow(FlowLayout.LEFT, flagged, flaggedWords);
    private final JPanel nameLine = Ui.flow(FlowLayout.LEFT, new JLabel("Tên tab"), names);
    private final MainPanel ui;
    private final Map<ApiGroup, List<RoleResult>> can;
    private final String note;
    private final boolean choose, hosts;
    /** Which columns of the accounts have something to say. */
    private final boolean many, look, login;
    private final Set<RoleResult> bad = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<String, Integer> has = new LinkedHashMap<>();
    /** The role as it is written everywhere, "01_Admin". */
    private final Map<String, String> called = new HashMap<>();
    private final Set<String> expired, on;
    private boolean ready;
    private String shape = "";
    private Runnable changed = () -> { }, close = () -> { };
    private Consumer<SiteSend.Plan> run = p -> { };

    /**
     * @param send where it begins: to the site, or into Repeater
     * @param last null = a question about exactly this plan; else to choose from it, beginning with what was chosen the last time
     */
    SendForm(MainPanel ui, SiteSend.Plan p, boolean send, Choice last) {
        this.ui = ui;
        can = p.rows();
        note = Text.nz(p.note());
        choose = last != null;
        hosts = can.keySet().stream().map(SendForm::host).distinct().limit(2).count() > 1;
        expired = new HashSet<>(ui.roles.expiredEnabledRoles());
        on = ui.engine.roles().all().stream().filter(themythofcrawl.model.Role::enabled).map(themythofcrawl.model.Role::name).collect(java.util.stream.Collectors.toSet());
        way.setSelectedIndex(send ? 0 : 1, false);
        order();
        many = can.size() > 1;
        look = !bad.isEmpty();
        login = has.keySet().stream().anyMatch(n -> !state(n).isEmpty());
        accounts = table();
        build();
        accounts();
        accounts.tick(has.keySet().stream().filter(n -> last == null || (n.equals(CRAWL) ? last.crawl() || has.size() == 1 : !last.off().contains(n))).toList());
        apis.tick(can.keySet().stream().map(ApiGroup::gid).toList());
        if (last != null) {
            flagged.setOn(last.onlyFlagged() && !bad.isEmpty(), false);
            names.setSelectedIndex(last.shortNames() ? 0 : 1, false);
        }
        ready = true;
        told();
    }

    private static String host(ApiGroup g) {
        return g.service() == null ? "" : g.service().hostLabel();
    }

    private static String name(RoleResult r) {
        return r.original() ? CRAWL : Text.nz(r.roleKey());
    }

    private String words(String key) {
        return key.equals(CRAWL) ? "Tài khoản crawl" : called.getOrDefault(key, key);
    }

    /** The crawl account first, then the roles in their order; and what needs a look now. */
    private void order() {
        Map<String, Integer> place = new HashMap<>();
        can.forEach((g, l) -> {
            for (RoleResult r : l) {
                has.merge(name(r), 1, Integer::sum);
                called.putIfAbsent(name(r), r.roleName());
                place.merge(name(r), r.original() ? -1 : r.roleIndex(), Math::min);
                if (!r.original() && Audit.level(g, r).flagged()) {
                    bad.add(r);
                }
            }
        });
        Map<String, Integer> found = new LinkedHashMap<>(has);
        has.clear();
        found.keySet().stream().sorted(java.util.Comparator.comparing(place::get)).forEach(n -> has.put(n, found.get(n)));
    }

    // ------------------------------------------------------------------ how it stands
    private void build() {
        panel.setOpaque(false);
        way.setFixedHeight(Theme.CONTROL);
        way.getAccessibleContext().setAccessibleName("Gửi hay mở trong Repeater");
        way.onChange(i -> told());
        names.setFixedHeight(Theme.CONTROL);
        names.getAccessibleContext().setAccessibleName("Tên tab trong Repeater");
        flagged.getAccessibleContext().setAccessibleName(flaggedWords.getText());
        flagged.onChange(on -> told());
        flagLine.setBorder(BorderFactory.createEmptyBorder(0, -9, 0, 0));
        nameLine.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
        boolean one = !many, alone = has.size() < 2;
        SidePane.Stack top = new SidePane.Stack(Theme.SPACE_2);
        if (choose) {
            JPanel l = Ui.flow(FlowLayout.LEFT, way);
            l.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
            top.add(l);
        }
        if (one) {
            ApiGroup g = can.keySet().iterator().next();
            Pill m = Pill.badge(g.method(), t -> t.method(g.method()));
            WrappedText path = new WrappedText(host(g) + g.path(), t -> t.monoFont, t -> t.fg, 420);
            top.add(line(Text.apiLabel(g.gid()), m, path));
        }
        if (alone) {
            RoleResult r = can.values().iterator().next().get(0);
            top.add(line("Gửi bằng", null, new WrappedText(r.original() ? "Tài khoản crawl" : r.roleName(), t -> t.boldFont, t -> t.fg, 420)));
        }
        if (top.getComponentCount() > 0) {
            panel.add(top, one && alone ? BorderLayout.CENTER : BorderLayout.NORTH);
        }
        JComponent left = alone ? null : table(accounts, has.size(), many ? 5 : 2), right = one ? null : table(apis, can.size(), 7);
        if (left != null && right != null) {
            JPanel both = new JPanel(new BorderLayout(Theme.SPACE_4, 0));
            both.setOpaque(false);
            left.setPreferredSize(new Dimension(Theme.current().scaled(260 + (look ? 74 : 0) + (login ? 96 : 0) + 62), left.getPreferredSize().height));
            both.add(left, BorderLayout.WEST);
            both.add(right, BorderLayout.CENTER);
            panel.add(both, BorderLayout.CENTER);
        } else if (left != null || right != null) {
            panel.add(left == null ? right : left, BorderLayout.CENTER);
        }
        SidePane.Stack low = new SidePane.Stack(Theme.SPACE_2);
        low.add(flagLine);
        low.add(nameLine);
        low.add(about);
        if (!choose) {
            LinkButton push = new LinkButton("Chỉ muốn đưa bản đã có lên server theo dõi? Đẩy, không cần gửi lại", () -> {
                close.run();
                LoggerExportDialog.openGroups(ui, List.copyOf(can.keySet()));
            });
            JPanel l = Ui.flow(FlowLayout.LEFT, push);
            l.setBorder(BorderFactory.createEmptyBorder(-4, -7, 0, 0));
            low.add(l);
        }
        panel.add(low, BorderLayout.SOUTH);
        quiet.setOpaque(false);
        quiet.setToolTipText("Mọi lần gửi sau đi thẳng, kể cả request sửa hoặc xóa dữ liệu. Mở lại Burp thì hỏi lại");
    }

    private TickTable<String> table() {
        List<String> c = new ArrayList<>(List.of("Gửi bằng"));
        List<Integer> w = new ArrayList<>(List.of(190));
        if (many) {
            c.add("Số API");
            w.add(62);
        }
        if (look) {
            c.add("Cần xem");
            w.add(70);
        }
        if (login) {
            c.add("Đăng nhập");
            w.add(92);
        }
        return new TickTable<>("Tài khoản để gửi", c.toArray(new String[0]), w.stream().mapToInt(x -> x).toArray(), this::told);
    }

    /** What is to be known about the login of that account, "" = nothing. */
    private String state(String key) {
        return expired.contains(key) ? "Hết hạn" : !key.equals(CRAWL) && !on.contains(key) ? "Đang tắt" : "";
    }

    private static JComponent table(TickTable<?> t, int rows, int least) {
        JScrollPane s = MainPanel.scroll(t.table);
        s.setPreferredSize(new Dimension(10, Theme.current().scaled(34 + 28 * Math.max(least, Math.min(12, rows)))));
        s.setMinimumSize(new Dimension(10, Theme.current().scaled(120)));
        return s;
    }

    /** "API 18  PUT  host/path": the name as wide as in every line. */
    private static JComponent line(String name, JComponent before, WrappedText words) {
        JLabel n = Ui.muted(name);
        n.setPreferredSize(new Dimension(Theme.current().scaled(64), n.getPreferredSize().height));
        JPanel p = new JPanel(new java.awt.GridBagLayout());
        p.setOpaque(false);
        java.awt.GridBagConstraints c = new java.awt.GridBagConstraints();
        c.anchor = java.awt.GridBagConstraints.NORTHWEST;
        c.insets = new java.awt.Insets(1, 0, 0, Theme.SPACE_2);
        p.add(n, c);
        if (before != null) {
            c.insets = new java.awt.Insets(0, 0, 0, Theme.SPACE_2);
            p.add(before, c);
        }
        c.insets = new java.awt.Insets(1, 0, 0, 0);
        c.weightx = 1;
        c.fill = java.awt.GridBagConstraints.HORIZONTAL;
        p.add(words, c);
        return p;
    }

    private void accounts() {
        Map<String, Integer> see = new HashMap<>();
        can.forEach((g, l) -> l.stream().filter(bad::contains).forEach(r -> see.merge(name(r), 1, Integer::sum)));
        List<TickTable.Row<String>> l = new ArrayList<>();
        has.forEach((n, c) -> {
            List<Cell> cells = new ArrayList<>(List.of(Cell.of(words(n))));
            if (many) {
                cells.add(Cell.of(HistoryPane.number(c)));
            }
            if (look) {
                cells.add(see.containsKey(n) ? Cell.in(HistoryPane.number(see.get(n)), t -> t.danger) : Cell.of(""));
            }
            if (login) {
                cells.add(state(n).isEmpty() ? Cell.of("") : expired.contains(n) ? Cell.chip(state(n), t -> t.danger) : Cell.in(state(n), t -> t.neutral));
            }
            l.add(new TickTable.Row<>(n, true, cells, null));
        });
        accounts.show(l);
    }

    // ------------------------------------------------------------------ what it would do
    boolean send() {
        return !choose || way.selectedIndex() == 0;
    }

    private List<RoleResult> of(ApiGroup g, Set<String> who) {
        boolean only = flagged.isOn();
        return can.get(g).stream().filter(r -> who.contains(name(r)) && (!only || r.original() || bad.contains(r))).toList();
    }

    /** What goes out as it is ticked now. */
    SiteSend.Plan plan() {
        Set<String> who = accounts.ticked();
        Set<Integer> on = apis.ticked();
        return new SiteSend.Plan(SiteSend.Plan.of(can.keySet().stream().filter(g -> on.contains(g.gid())).toList(), g -> of(g, who)).rows(), note);
    }

    Choice choice() {
        Set<String> off = new LinkedHashSet<>(has.keySet());
        off.removeAll(accounts.ticked());
        off.remove(CRAWL);
        return new Choice(accounts.ticked().contains(CRAWL), off, flagged.isOn(), names.selectedIndex() == 0);
    }

    private boolean warns() {
        return ready && send() && !plan().actions().isEmpty();
    }

    /** "12 giây", "3 phút": the queue leaves a gap between two requests to one host. */
    static String about(Collection<Integer> perHost, int gapMs) {
        long s = perHost.stream().mapToLong(n -> (n - 1L) * gapMs).max().orElse(0) / 1000;
        return s < 5 ? "" : s < 60 ? s + " giây" : s < 3600 ? Math.round(s / 60.0) + " phút" : s / 3600 + " giờ" + (s % 3600 < 60 ? "" : " " + s % 3600 / 60 + " phút");
    }

    private void told() {
        if (!ready) {
            return;
        }
        boolean send = send();
        Set<String> who = accounts.ticked();
        List<TickTable.Row<Integer>> l = new ArrayList<>();
        for (ApiGroup g : can.keySet()) {
            int n = of(g, who).size();
            boolean act = ActionEngine.isActionMethod(g.method());
            l.add(new TickTable.Row<>(g.gid(), n > 0, List.of(Cell.of(String.valueOf(g.gid())), Cell.chip(g.method(), t -> t.method(g.method())), Cell.mono((hosts ? host(g) : "") + g.path()),
                    Cell.of(n == 0 ? "" : String.valueOf(n))), send && act ? t -> t.warning : null));
        }
        apis.show(l);
        SiteSend.Plan p = plan();
        int n = p.requests(), a = p.actions().size();
        go.setVisible(send);
        tabs.setVisible(!send);
        go.setEnabled(n > 0);
        tabs.setEnabled(n > 0);
        String many = HistoryPane.number(n);
        go.setText(n == 0 ? "Gửi" : "Gửi " + many + " request");
        tabs.setText(n == 0 ? "Mở" : "Mở " + many + " tab");
        flagLine.setVisible(choose && !bad.isEmpty());
        nameLine.setVisible(!send);
        quiet.setVisible(!choose);
        List<String> dead = who.stream().filter(expired::contains).sorted().toList();
        List<String> s = new ArrayList<>();
        if (!note.isEmpty()) {
            s.add(note + ".");
        }
        if (!send) {
            s.add("Chỉ mở tab trong Repeater, chưa gửi gì tới site.");
        } else {
            s.add(a > 0 ? (can.size() == 1 ? "API này" : HistoryPane.number(a) + " API") + " có thể tạo, sửa hoặc xóa dữ liệu thật trên site." : "Không có API nào sửa dữ liệu.");
            s.add("Bản 200 đang có vẫn được giữ, kết quả mới nằm riêng.");
            if (!dead.isEmpty()) {
                s.add((dead.size() == 1 ? words(dead.get(0)) : dead.size() + " vai trò") + " đã hết hạn đăng nhập, gửi sẽ bị từ chối.");
            }
        }
        about.setText(String.join(" ", s));
        Map<String, Integer> per = new HashMap<>();
        p.rows().forEach((g, r) -> per.merge(host(g), r.size(), Integer::sum));
        String time = send ? about(per.values(), ui.engine.config().sendDelayMs) : "";
        count.setText(n == 0 ? who.isEmpty() && !accounts.rows().isEmpty() ? "Chưa chọn tài khoản nào" : "Không có request nào"
                : can.size() == 1 ? (time.isEmpty() ? "" : "Gửi lần lượt, khoảng " + time)
                : HistoryPane.number(p.rows().size()) + " API" + (time.isEmpty() ? "" : ", gửi lần lượt khoảng " + time));
        count.setVisible(!count.getText().isEmpty());
        String now = about.getText() + send + flagLine.isVisible();
        if (!now.equals(shape)) {
            shape = now;
            changed.run();
        }
    }

    private void done() {
        SiteSend.Plan p = plan().still(ui.engine);
        boolean keep = !choose && quiet.isSelected();
        close.run();
        if (p.rows().isEmpty()) {
            ui.flash("Các API này không còn trong cây, chưa gửi gì");
            return;
        }
        if (keep) {
            SiteSend.remember();
        }
        run.accept(p);
    }

    // ------------------------------------------------------------------ the window
    /** The question before something that may change data; {@code go} hears what is left ticked. */
    static void confirm(MainPanel ui, SiteSend.Plan p, Consumer<SiteSend.Plan> go) {
        asking(ui, p, go).show("Gửi tới site đang test", "");
    }

    static SendForm asking(MainPanel ui, SiteSend.Plan p, Consumer<SiteSend.Plan> go) {
        SendForm f = new SendForm(ui, p, true, null);
        f.run = go;
        return f;
    }

    /** To choose from everything these APIs can be sent with. */
    static void choose(MainPanel ui, List<ApiGroup> gs, String label, boolean send) {
        choosing(ui, gs, label, send).show("Gửi theo vai trò", label);
    }

    static SendForm choosing(MainPanel ui, List<ApiGroup> gs, String label, boolean send) {
        Engine e = ui.engine;
        SiteSend.Plan all = SiteSend.Plan.of(gs, g -> {
            List<RoleResult> l = new ArrayList<>(List.of(g.origResult()));
            l.addAll(g.results());
            return l;
        });
        SendForm f = new SendForm(ui, all, send, ui.sendChoice != null ? ui.sendChoice : new Choice(false, Set.of(), false, true));
        f.run = p -> {
            ui.sendChoice = f.choice();
            boolean out = f.send(), small = ui.sendChoice.shortNames();
            int n = p.requests();
            for (Map.Entry<ApiGroup, List<RoleResult>> x : p.rows().entrySet()) {
                if (out) {
                    e.replay(x.getKey(), x.getValue());
                    continue;
                }
                String title = e.toRepeater(x.getKey(), x.getValue(), small);
                if (small && p.rows().size() == 1) {
                    Ui.copyToClipboard(title);
                }
            }
            List<String> who = f.accounts.ticked().stream().map(f::words).toList();
            e.log(label + ": " + (out ? "gửi " + n + " request" : "mở " + n + " tab trong Repeater") + " cho " + p.rows().size() + " API ("
                    + String.join(", ", who) + (f.flagged.isOn() ? ", chỉ dòng lỗi hoặc nghi sai quyền" : "") + ")", null);
            ui.flash(out ? "Đã xếp hàng gửi " + HistoryPane.number(n) + " request" : "Đã mở " + HistoryPane.number(n) + " tab trong Repeater");
        };
        return f;
    }

    private void show(String title, String under) {
        boolean both = can.size() > 1 && has.size() > 1;
        DialogFrame f = new DialogFrame(ui, title, under, both ? 1040 : can.size() > 1 ? 760 : 640);
        f.fill(panel, 0);
        JButton cancel = f.closeButton("Hủy");
        if (!choose) {
            f.beside(quiet);
        }
        f.beside(count);
        f.right(cancel, tabs, go);
        close = f::close;
        changed = () -> {
            f.enter(send() ? cancel : tabs);                             // what goes to the site cannot be taken back: a stray Enter sends nothing
            f.fit();
        };
        shape = "";
        told();
        f.show();
    }
}
