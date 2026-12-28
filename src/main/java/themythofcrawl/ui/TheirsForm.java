package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Json;
import themythofcrawl.core.RawHttp;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiTagCatalog.TagDef;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectSync;
import themythofcrawl.project.SyncRecord;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "API của người khác": what the others of the project have captured, their branches at the left, one API at the right. Only to look at:
 * nothing can be sent or changed here, and tokens, cookies and passwords were taken out on their computer. EDT.
 */
final class TheirsForm {
    /** One account of one person. */
    record Who(String letter, String member) {
    }

    private static final String TABLE = "table", NONE = "none";
    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_2));
    final JComboBox<String> who = new ThemedCombo<>();
    final SearchField search = new SearchField("Tìm path, nhánh, số API", 24);
    final GroupTable table = new GroupTable("API của người khác", this::picked);
    final SegmentedToggle part = new SegmentedToggle(new SegmentedToggle.Option("Thông tin", "Nhánh, vai trò, lỗi, nhãn, hỏi đáp", t -> t.accent, null),
            new SegmentedToggle.Option("Request", "Đã che token, cookie, mật khẩu", t -> t.accent, null),
            new SegmentedToggle.Option("Response", "Đã che token, cookie, mật khẩu", t -> t.accent, null));
    final JTextArea request = area("Request"), response = area("Response");
    final JLabel count = Ui.muted(" ");
    final JButton again = Ui.secondaryBtn("Tải lại", t -> Icons.refresh(t.fg), () -> load(true));
    /** Why there is no text at the right, "" = there is. */
    final EmptyState wait = new EmptyState(t -> Icons.document(t.muted, 28), " ", " ", again);
    final SidePane.Column info = new SidePane.Column();
    private final MainPanel ui;
    private final CardLayout leftCards = new CardLayout(), rightCards = new CardLayout();
    private final JPanel left = new JPanel(leftCards), right = new JPanel(rightCards), whole = new JPanel(new CardLayout());
    private final JPanel nothing = new JPanel(new BorderLayout());
    private final Pill method = Pill.badge("GET", t -> t.method("GET"));
    private final MarkField.Line path = new MarkField.Line();
    private final List<Who> people = new ArrayList<>();
    private Map<String, SyncRecord> shown = Map.of();
    /** The file whose text stands at the right, and the one asked for. */
    private String have = "", asked = "";
    private boolean ready;
    /** Reads one file of the others; replaced in tests. */
    Fetch fetch;

    interface Fetch {
        Map<String, Object> get(String file) throws Exception;
    }

    TheirsForm(MainPanel ui) {
        this.ui = ui;
        fetch = f -> {
            ProjectSync s = ui.project.sync();
            return s == null ? null : s.detail(f);
        };
        who.getAccessibleContext().setAccessibleName("Tài khoản");
        table.free().columns(List.of(new Column("API", 58, 48, 80), new Column("Method", 78, 70, 100), new Column("Đường dẫn", 260, 160, 0), new Column("Mã", 84, 78, 96)));
        JScrollPane s = MainPanel.scroll(table.table);
        s.setBorder(BorderFactory.createEmptyBorder());
        left.add(s, TABLE);
        left.add(new EmptyState(t -> Icons.search(t.muted, 28), "Không có API nào khớp", "Đổi chữ tìm, hoặc xem tất cả.", Ui.secondaryBtn("Bỏ lọc", null, () -> search.setText(""))), NONE);
        right.add(MainPanel.scroll(info), "0");
        right.add(MainPanel.scroll(request), "1");
        right.add(MainPanel.scroll(response), "2");
        right.add(wait, NONE);
        for (Component c : right.getComponents()) {
            if (c instanceof JScrollPane p) {
                p.setBorder(BorderFactory.createEmptyBorder());
            }
        }
        JPanel head = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        head.setOpaque(false);
        head.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_3, Theme.SPACE_2, Theme.SPACE_3));
        head.add(method, BorderLayout.WEST);
        path.setOpaque(false);
        head.add(path, BorderLayout.CENTER);
        head.add(part, BorderLayout.EAST);
        JPanel r = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            public void updateUI() {
                super.updateUI();
                setBackground(Theme.current().surface);
            }
        };
        right.setOpaque(false);
        r.add(head, BorderLayout.NORTH);
        r.add(right, BorderLayout.CENTER);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, r);
        split.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        split.setResizeWeight(0.45);
        split.setDividerLocation(Theme.current().scaled(440));
        left.setMinimumSize(new Dimension(Theme.current().scaled(300), 10));
        r.setMinimumSize(new Dimension(Theme.current().scaled(380), 10));
        JPanel top = Ui.flow(FlowLayout.LEFT, Ui.high(who), search, count);
        top.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
        JPanel all = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        all.setOpaque(false);
        all.add(top, BorderLayout.NORTH);
        all.add(split, BorderLayout.CENTER);
        nothing.setOpaque(false);
        whole.setOpaque(false);
        whole.add(all, TABLE);
        whole.add(nothing, NONE);
        panel.setOpaque(false);
        panel.add(whole, BorderLayout.CENTER);
        panel.setPreferredSize(new Dimension(10, Theme.current().scaled(460)));
        who.addActionListener(Ui.safe(e -> {
            if (ready) {
                fill();
            }
        }));
        search.onChange(q -> fill());
        part.onChange(i -> card());
        ready = true;
        people(null);
    }

    private static JTextArea area(String name) {
        JTextArea a = new JTextArea() {
            private static final long serialVersionUID = 1L;

            @Override
            public void updateUI() {
                super.updateUI();
                setBackground(Theme.current().surface);
                setForeground(Theme.current().fg);
                setFont(Theme.current().monoFont);
            }
        };
        a.setEditable(false);
        a.setMargin(new java.awt.Insets(Theme.SPACE_2, Theme.SPACE_3, Theme.SPACE_2, Theme.SPACE_3));
        a.getAccessibleContext().setAccessibleName(name);
        return a;
    }

    // ------------------------------------------------------------------ whose
    /** Every API another person has captured and shows. */
    static List<SyncRecord> apis(ProjectService ps) {
        String me = ps.me();
        return ps.store().records().values().stream().filter(r -> SyncRecord.API.equals(r.type()) && !r.deleted() && !r.owner().equalsIgnoreCase(me) && !Json.bool(r.data(), "hidden", false))
                .sorted(Comparator.comparing((SyncRecord r) -> r.account()).thenComparing(SyncRecord::owner).thenComparingInt(r -> (int) r.num("gid"))).toList();
    }

    /** Reads again who there is. {@code row}: the row of the list to be shown, null = none. */
    void people(String row) {
        ProjectService ps = ui.project;
        if (!ps.ready()) {
            return;
        }
        ProjectConfig cfg = ps.config();
        List<SyncRecord> all = cfg.shareDetails ? apis(ps) : List.of();
        Who was = whose();
        SyncRecord wanted = row == null ? null : all.stream().filter(r -> row.equals(r.str("row"))).findFirst().orElse(null);
        Map<Who, Integer> n = new LinkedHashMap<>();
        all.forEach(r -> n.merge(new Who(r.account(), r.owner()), 1, Integer::sum));
        List<String> names = n.entrySet().stream().map(e -> cfg.accountDisplay(e.getKey().letter) + ", " + e.getKey().member + " (" + HistoryPane.number(e.getValue()) + ")").toList();
        boolean same = names.size() == who.getItemCount();
        for (int i = 0; same && i < names.size(); i++) {
            same = names.get(i).equals(who.getItemAt(i));
        }
        ready = false;
        people.clear();
        people.addAll(n.keySet());
        if (!same) {
            who.removeAllItems();
            names.forEach(who::addItem);
        }
        int at = wanted != null ? people.indexOf(new Who(wanted.account(), wanted.owner())) : people.indexOf(was);
        if (!people.isEmpty()) {
            who.setSelectedIndex(Math.max(0, at));
        }
        ready = true;
        ((CardLayout) whole.getLayout()).show(whole, all.isEmpty() ? NONE : TABLE);
        if (all.isEmpty()) {
            none(cfg);
        }
        if (wanted != null) {
            search.setText("");
        }
        fill();
        if (wanted != null) {
            table.pick(wanted.id());
        }
        if (row != null && wanted == null && !all.isEmpty()) {
            say = "API này chưa có ai khác gửi chi tiết lên.";
            told();
        }
    }

    private String say = "";

    private void none(ProjectConfig cfg) {
        nothing.removeAll();
        boolean pic = cfg.canManage(ui.project.me());
        nothing.add(!cfg.shareDetails
                ? new EmptyState(t -> Icons.users(t.muted, 32), "Nhóm chưa chia sẻ chi tiết từng API", pic ? "Bật ở Làm chung, bước Danh sách chuẩn." : "PIC của dự án bật ở Làm chung thì mới xem được.",
                        pic ? Ui.solidPrimary("Mở Làm chung", null, () -> TeamForm.open(ui)) : null)
                : new EmptyState(t -> Icons.users(t.muted, 32), "Chưa nhận được API nào của người khác", "Máy của họ gửi sau vài phút kể từ khi bật chia sẻ.",
                        ui.project.sync() == null || !ui.project.sync().hubOn() ? null : Ui.secondaryBtn("Đồng bộ ngay", t -> Icons.refresh(t.fg), ui.project::syncSoon)));
        nothing.revalidate();
    }

    Who whose() {
        int i = who.getSelectedIndex();
        return i < 0 || i >= people.size() ? null : people.get(i);
    }

    // ------------------------------------------------------------------ the list
    void fill() {
        if (!ready) {
            return;
        }
        Who w = whose();
        List<SyncRecord> mine = w == null ? List.of() : apis(ui.project).stream().filter(r -> r.account().equals(w.letter) && r.owner().equals(w.member)).toList();
        String q = Text.fold(search.getText().trim());
        Map<String, SyncRecord> m = new LinkedHashMap<>();
        mine.stream().filter(r -> q.isEmpty() || Text.fold(r.str("method") + " " + r.str("path") + " " + branch(r) + " " + r.str("host") + " API " + r.num("gid")).contains(q))
                .sorted(Comparator.comparing((SyncRecord r) -> Text.fold(branch(r))).thenComparingLong(r -> r.num("gid"))).forEach(r -> m.put(r.id(), r));
        shown = m;
        List<Line> l = new ArrayList<>();
        for (SyncRecord r : m.values()) {
            long http = r.num("http");
            l.add(new Line(r.id(), branch(r), List.of(Cell.of(String.valueOf(r.num("gid"))).by(r.num("gid")), Cell.method(r.str("method")), Cell.path(r.str("path")),
                    http <= 0 ? Cell.in("Chưa gửi", t -> t.neutral).by(0L) : Cell.in(String.valueOf(http), t -> status(t, http)).by(http)), null));
        }
        table.show(l);
        leftCards.show(left, m.isEmpty() && !mine.isEmpty() ? NONE : TABLE);
        say = "";
        count.setText(m.size() == mine.size() ? HistoryPane.number(mine.size()) + " API" : HistoryPane.number(m.size()) + " trên " + HistoryPane.number(mine.size()) + " API");
        if (table.pickedIds().isEmpty() && !l.isEmpty()) {
            table.pick(table.ids().get(0));
        }
        picked();
    }

    private static Theme.Token status(Theme t, long http) {
        return http < 300 ? t.success : http < 400 ? t.info : http < 500 ? t.warning : t.danger;
    }

    private static String branch(SyncRecord r) {
        return Text.blank(r.str("branch")) ? "Chưa xếp nhánh" : Hierarchy.normalize(r.str("branch"));
    }

    SyncRecord one() {
        return shown.get(Text.nz(table.current()));
    }

    // ------------------------------------------------------------------ the one at the right
    private void picked() {
        if (!ready || wait == null) {
            return;
        }
        SyncRecord r = one();
        method.setVisible(r != null);
        path.setVisible(r != null);
        part.setVisible(r != null);
        if (r != null) {
            String m = r.str("method");
            method.setText(m);
            method.setToken(t -> t.method(m));
            path.template(Text.stripQuery(r.str("path")));
            path.setToolTipText(r.str("path"));
        }
        about(r);
        load(false);
        told();
    }

    private void told() {
        if (!say.isEmpty()) {
            count.setText(say);
        }
    }

    private void about(SyncRecord r) {
        info.removeAll();
        if (r != null) {
            SidePane.Grid g = new SidePane.Grid();
            long http = r.num("http");
            g.line("Nhánh", branch(r), null);
            g.line("Host", r.str("host"), null);
            g.line("Tài khoản", ui.project.config().accountDisplay(r.account()) + ", " + r.owner() + " bắt", null);
            g.line("Mã", http > 0 ? String.valueOf(http) : "Chưa gửi", http > 0 ? t -> status(t, http) : null);
            List<String> tags = words(r, "tags").stream().map(id -> {
                TagDef d = ui.engine.tagCatalog().byId(id);
                return d == null ? id : d.label();
            }).toList();
            if (!tags.isEmpty()) {
                g.line("Nhãn", String.join(", ", tags), null);
            }
            info.section(g, true);
            if (r.data().get("roles") instanceof List<?> l && !l.isEmpty()) {
                SidePane.Grid v = new SidePane.Grid();
                for (Object o : l) {
                    if (o instanceof Map<?, ?> m) {
                        long st = num(m, "status");
                        v.line(String.valueOf(m.get("role")), st > 0 ? st + ", dài " + HistoryPane.number((int) num(m, "length")) : "Chưa gọi", st > 0 ? t -> status(t, st) : null);
                    }
                }
                info.section(SidePane.titled("Gọi theo vai trò", v), false);
            }
            List<String> bugs = words(r, "bugs");
            if (!bugs.isEmpty()) {
                info.section(SidePane.titled("Lỗi đã đánh dấu", SidePane.text(String.join("\n", bugs).replace(" · ", ", "), t -> t.baseFont, t -> t.danger)), false);
            }
            ProjectData d = ui.project.data();
            ProjectData.Row row = d == null ? null : d.row(r.str("row"));
            if (row != null && !row.qa.isEmpty()) {
                SidePane.Stack l = new SidePane.Stack(Theme.SPACE_2);
                for (ProjectData.QaRef q : row.qa) {
                    l.add(SidePane.text(q.item().code() + ", " + q.item().status().label + ". " + q.item().question()
                            + (q.item().answer().isEmpty() ? "" : "\nTrả lời: " + q.item().answer()), t -> t.baseFont, null));
                }
                info.section(SidePane.titled("Hỏi đáp", l), false);
            }
        }
        info.end();
        info.revalidate();
        info.repaint();
    }

    private static List<String> words(SyncRecord r, String key) {
        return r.data().get(key) instanceof List<?> l ? l.stream().map(String::valueOf).toList() : List.of();
    }

    private static long num(Map<?, ?> m, String key) {
        return m.get(key) instanceof Number n ? n.longValue() : 0;
    }

    private String why = "", more = "";

    /** The text of the picked API; it is asked for only when it is looked at, and an answer that comes too late is not shown. */
    private void load(boolean anew) {
        SyncRecord r = one();
        String file = r == null ? "" : r.str("file");
        if (part.selectedIndex() == 0 && !anew) {
            card();
            return;
        }
        if (r == null) {
            say("Chọn một API ở bên trái", "", false);
        } else if (file.isEmpty()) {
            say("Chưa có request và response của API này", "Máy của " + r.owner() + " gửi ở lần đồng bộ tới.", false);
        } else if (!file.equals(have) && (anew || !file.equals(asked))) {
            asked = file;
            say("Đang tải...", "", false);
            Callable<Object> get = () -> {
                try {
                    Map<String, Object> d = fetch.get(file);
                    if (d == null) {
                        return "Chưa kết nối Google Sheet của nhóm.";
                    }
                    boolean cut = Json.bool(d, "truncated", false);
                    return new String[] {pretty(Json.str(d, "request", ""), cut), pretty(Json.str(d, "response", ""), cut)};
                } catch (Exception e) {
                    ui.engine.log("Không tải được chi tiết API của " + r.owner() + ": " + e, null);
                    return DialogFrame.message(e);
                }
            };
            ui.background("dialog-theirs", get, o -> {
                if (!file.equals(asked)) {
                    return;                                      // another one is looked at by now
                }
                asked = "";
                if (o instanceof String[] s) {
                    have = file;
                    request.setText(s[0]);
                    response.setText(s[1].isBlank() ? "Không có response" : s[1]);
                    request.setCaretPosition(0);
                    response.setCaretPosition(0);
                    say("", "", false);
                } else {
                    say("Không tải được", String.valueOf(o), true);
                }
            });
        } else if (file.equals(have)) {
            asked = "";
            say("", "", false);
        }
    }

    private static String pretty(String s, boolean cut) {
        byte[] p = cut ? null : RawHttp.pretty(s.getBytes(StandardCharsets.UTF_8));
        return (p == null ? s : new String(p, StandardCharsets.UTF_8)).replace("\r\n", "\n") + (cut ? "\n\nChỉ có 256 KB đầu." : "");
    }

    private void say(String what, String then, boolean failed) {
        why = what;
        more = then;
        again.setVisible(failed);
        cardOnly();
    }

    private void card() {
        if (part.selectedIndex() > 0) {
            load(false);
        } else {
            cardOnly();
        }
    }

    private void cardOnly() {
        int i = part.selectedIndex();
        if (i > 0 && !why.isEmpty()) {
            wait.setMessage(why, more);
        }
        rightCards.show(right, i > 0 && !why.isEmpty() ? NONE : String.valueOf(i));
    }

    /** What stands at the right: "0" to "2", or why there is nothing. */
    String standing() {
        return part.selectedIndex() > 0 && !why.isEmpty() ? why : String.valueOf(part.selectedIndex());
    }

    // ------------------------------------------------------------------ the window
    /** {@code row}: the row of the list to be shown, null = none. */
    static TheirsForm open(MainPanel ui, String row) {
        if (!ui.project.ready()) {
            ui.info("Workspace này chưa nằm trong dự án nào.");
            return null;
        }
        TheirsForm t = new TheirsForm(ui);
        t.people(row);
        DialogFrame f = new DialogFrame(ui, "API của người khác", "Chỉ xem. Token, cookie, mật khẩu đã che từ máy của họ.", 1100);
        f.fill(t.panel, 0);
        f.right(f.closeButton("Đóng"));
        Runnable came = () -> t.people(null);
        ui.project.addListener(came);
        f.onClose(() -> ui.project.removeListener(came));
        f.begin(t.search).show();
        return t;
    }
}
