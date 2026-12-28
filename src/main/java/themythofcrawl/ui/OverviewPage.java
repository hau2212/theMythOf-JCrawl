package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Text;
import themythofcrawl.excel.ListCheck;
import themythofcrawl.excel.TargetList;
import themythofcrawl.project.ApiList;
import themythofcrawl.project.CoverageStats;
import themythofcrawl.project.Lately;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.ProjectSync;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EdgeCard;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17 "Tổng quan": the project on one page: its web accounts, the standard file, the people, other machines and backups, and what was
 * done lately. Everything about the project as such is one press away from here. EDT; what is on disk is read in the background.
 */
final class OverviewPage {
    /** How many lines of the log of the project are looked at. */
    private static final int LOG_LINES = 400;
    static final String PREF_SEEN = "tmoc.team.seen.";
    private static final String PREF_STEPS = "tmoc.steps.off.";
    private static final int ACCOUNTS = 8, LINES = 6;

    /** What the page shows; read off the EDT. */
    record Facts(ProjectData data, CoverageStats stats, TargetList list, int wrong, List<ProjectStore.Snapshot> saves, List<Lately.Line> lately, boolean rounds) {
        int fresh() {
            return OverviewPage.fresh(lately);
        }
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final BarButton folder = new BarButton("Mở thư mục dự án").glyph((c, s) -> Icons.folder(c, s));
    final BarButton actions = new BarButton("Thao tác");
    final EdgeCard steps, accounts, file, people, machines, lately;
    private final JButton load = Ui.secondaryBtn("Nạp file chuẩn...", t -> Icons.upload(t.fg), this::loadFile);
    private final JButton child = Ui.secondaryBtn("Tạo bản con...", t -> Icons.strategySwap(t.fg, 14), this::child);
    private final JButton restore = Ui.secondaryBtn("Bản lưu...", t -> Icons.undo(t.fg, 14), () -> SavesDialog.open(ui()));
    private final LinkButton seen = new LinkButton("Đánh dấu đã xem", this::markSeen);
    private final CardStack stack = new CardStack();
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    private final EmptyState empty = new EmptyState(t -> Icons.folder(t.muted, 28), " ", " ");
    private final JButton emptyMain = Ui.secondaryBtn("Mở cài đặt lưu...", null, this::emptyAction);
    private Runnable emptyRun = () -> { };

    private final MainPanel ui;
    private final Engine engine;
    private Facts facts;
    private Object project;
    private String wrong, shown = "";
    private boolean reading, again, counting;
    boolean stale = true;
    private volatile int fresh;

    OverviewPage(MainPanel ui) {
        this.ui = ui;
        engine = ui.engine;
        folder.setToolTipText("Workspace, báo cáo, bản lưu của dự án nằm trong đó");
        folder.addActionListener(Ui.safe(e -> {
            if (ui.project.ready()) {
                Ui.open(ui, ui.project.store().dir());
            }
        }));
        actions.opens(this::menu);
        steps = new EdgeCard("Việc cần làm", t -> t.warning, new LinkButton("Ẩn phần này", this::hideSteps));
        accounts = new EdgeCard("Tài khoản web", t -> t.accent, Ui.secondaryBtn("Thêm tài khoản...", t -> Icons.plus(t.success.text()), () -> AccountDialogs.next(ui)));
        file = new EdgeCard("File chuẩn", t -> t.teal, load);
        people = new EdgeCard("Người và nhóm", t -> t.dup, Ui.secondaryBtn("Làm chung...", t -> Icons.users(t.fg, 14), () -> TeamForm.open(ui)));
        machines = new EdgeCard("Máy khác và bản lưu", t -> t.send, child, restore);
        lately = new EdgeCard("Vừa thay đổi", t -> t.slate, seen, new LinkButton("Xem tất cả", this::showAll));
        stack.add(steps, CardStack.WIDE);
        stack.add(accounts);
        stack.add(file);
        stack.add(people);
        stack.add(machines);
        stack.add(lately, CardStack.WIDE);
        JScrollPane sp = MainPanel.scroll(stack);
        sp.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setBorder(BorderFactory.createEmptyBorder());
        middle.add(sp, "cards");
        JPanel box = new JPanel(new GridBagLayout());
        JPanel says = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        says.setOpaque(false);
        says.add(empty, BorderLayout.CENTER);
        JPanel cta = Ui.flow(FlowLayout.CENTER, emptyMain);
        says.add(cta, BorderLayout.SOUTH);
        box.add(says);
        middle.add(box, "empty");
        panel.add(middle, BorderLayout.CENTER);
        panel.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && panel.isShowing()) {
                read();
            }
        });
        ui.project.addListener(() -> {
            stale = true;
            if (panel.isShowing()) {
                read();
            } else {
                count();
            }
        });
        fill();
    }

    private MainPanel ui() {
        return ui;
    }

    Component[] tools() {
        return new Component[] {folder, actions};
    }

    /** Changes others made since the user last looked; cheap, for the menu of the project. */
    int unseen() {
        return fresh;
    }

    Facts facts() {
        return facts;
    }

    // ------------------------------------------------------------------ reading
    void reload() {
        stale = true;
        if (panel.isShowing()) {
            read();
        }
    }

    void refreshIfVisible() {
        if (stale && panel.isShowing()) {
            read();
        }
    }

    long seenAt() {
        String v = ui.project.ready() && ui.uiPrefs != null ? ui.uiPrefs.get(PREF_SEEN + ui.project.config().id) : null;
        return v != null && v.matches("\\d{1,18}") ? Long.parseLong(v) : 0;
    }

    /** Only how much is new, for the name of the project in the bar at the top. */
    private void count() {
        ProjectStore store = ui.project.ready() ? ui.project.store() : null;
        if (store == null || counting) {
            return;
        }
        counting = true;
        long since = seenAt();
        String me = ui.project.me();
        ui.background("overview-new", () -> fresh(Lately.of(store.records(), store.logTail(LOG_LINES), ui.project.data(), store.config(), me, since)), n -> {
            counting = false;
            if (ui.project.ready() && ui.project.store() == store && n != fresh) {
                fresh = n;
                ui.syncHeader();
            }
        });
    }

    private static int fresh(List<Lately.Line> l) {
        return (int) l.stream().filter(Lately.Line::fresh).count();
    }

    /** What the other computers of this workspace did is known now. */
    void machinesChanged() {
        if (panel.isShowing() && facts != null) {
            fill();
        }
    }

    void markSeen() {
        if (ui.project.ready() && ui.uiPrefs != null) {
            ui.uiPrefs.set(PREF_SEEN + ui.project.config().id, Long.toString(System.currentTimeMillis()));
            read();
        }
    }

    void read() {
        ProjectStore store = ui.project.ready() ? ui.project.store() : null;
        if (store != project) {
            project = store;
            facts = null;
            wrong = null;
            fresh = 0;
            fill();
        }
        stale = false;
        if (store == null) {
            fill();
            return;
        }
        if (reading) {
            again = true;
            return;
        }
        reading = true;
        long since = seenAt();
        String me = ui.project.me();
        ui.background("overview", () -> {
            try {
                return look(store, ui.project.data(), me, since);
            } catch (RuntimeException e) {
                engine.log("Tổng quan: " + e, null);
                return DialogFrame.message(e);
            }
        }, x -> {
            reading = false;
            if (project != store) {
                read();
                return;
            }
            if (x instanceof Facts f) {
                facts = f;
                wrong = null;
                fresh = f.fresh();
            } else {
                wrong = String.valueOf(x);
            }
            fill();
            if (again) {
                again = false;
                read();
            }
        });
    }

    /** Not for the EDT. */
    static Facts look(ProjectStore store, ProjectData d, String me, long since) {
        TargetList l = d == null ? null : d.list();
        return new Facts(d, d == null ? null : CoverageStats.of(d), l, l == null ? 0 : ListCheck.of(l).size(), store.snapshots(),
                Lately.of(store.records(), store.logTail(LOG_LINES), d, store.config(), me, since), !store.rounds().isEmpty() || themythofcrawl.client.SharedFile.any(store));
    }

    // ------------------------------------------------------------------ showing
    void fill() {
        load.setText(facts != null && facts.list() != null ? "Nạp lại..." : "Nạp file chuẩn...");
        folder.setEnabled(project != null);
        actions.setEnabled(true);
        if (project == null) {
            say("Workspace này chưa nằm trên đĩa", "Tổng quan cần một workspace đã lưu.", "Mở cài đặt lưu...", () -> SaveHoldDialog.open(ui));
        } else if (facts == null || facts.data() == null) {
            if (wrong == null) {
                say("Đang đọc dự án", "", null, null);
            } else {
                say("Không đọc được dự án", wrong, "Đọc lại", this::read);
            }
        } else {
            cards.show(middle, "cards");
            String now = sign();
            if (!now.equals(shown)) {
                shown = now;
                steps();
                accounts();
                file();
                people();
                machines();
                lately();
                stack.revalidate();
                stack.repaint();
            }
        }
        ui.shell.words(panel, facts == null || facts.data() == null ? "" : words());
    }

    private void say(String title, String more, String button, Runnable run) {
        shown = "";
        empty.setMessage(title, more);
        emptyMain.setVisible(button != null);
        emptyMain.setText(button == null ? "" : button);
        emptyRun = run == null ? () -> { } : run;
        cards.show(middle, "empty");
    }

    private void emptyAction() {
        emptyRun.run();
    }

    private ProjectConfig cfg() {
        return facts.data().config();
    }

    String words() {
        int a = cfg().activeAccounts().size(), p = names().size();
        return cfg().name + ", " + a + " tài khoản web, " + p + " người";
    }

    /** Everything that is on the page, to leave it alone while nothing changed: a button keeps the focus. */
    private String sign() {
        StringBuilder sb = new StringBuilder();
        ProjectConfig c = cfg();
        c.accounts.forEach(a -> sb.append(a.letter()).append(a.name()).append(a.aliases()).append(a.mergedInto()).append(AccountDialogs.called(facts.stats(), facts.data(), a.letter())));
        sb.append(AccountDialogs.here(facts.data())).append(AccountDialogs.people(facts.data())).append(ui.project.myLetter()).append(ui.project.me()).append(names());
        TargetList t = facts.list();
        sb.append(t == null ? "" : t.source() + t.sheet() + t.size() + "," + t.loadedAt()).append(facts.wrong()).append(c.sttLockedAt).append(c.name).append(c.shareDetails);
        ProjectSync s = ui.project.sync();
        sb.append(s == null ? "" : s.status() + s.accountNotice()).append(facts.data().conflicts().size());
        facts.saves().stream().limit(1).forEach(x -> sb.append(x.at()));
        Carry.State k = ui.carry.state;
        sb.append(k.parent()).append(k.waiting()).append(k.out().size()).append(k.out().stream().mapToLong(themythofcrawl.carry.Clones.Child::heard).sum());
        facts.lately().stream().limit(LINES).forEach(sb::append);
        return sb.append(facts.fresh()).append(stepsOff()).append(facts.rounds()).append(LocalDate.now()).append(Theme.current().dark).toString();
    }

    // ---- to do
    private boolean stepsOff() {
        return ui.uiPrefs != null && "1".equals(ui.uiPrefs.get(PREF_STEPS + cfg().id));
    }

    private void hideSteps() {
        if (facts != null && facts.data() != null && ui.uiPrefs != null) {
            ui.uiPrefs.set(PREF_STEPS + cfg().id, "1");
            fill();
            ui.toastPane.showUndoToast("Đã ẩn Việc cần làm", "Hiện lại", () -> {
                ui.uiPrefs.set(PREF_STEPS + cfg().id, "");
                fill();
            });
        }
    }

    record Step(String what, boolean done, boolean needed, String button, Runnable run) {
    }

    List<Step> todo() {
        ProjectConfig c = cfg();
        boolean named = c.activeAccounts().stream().anyMatch(a -> !a.name().isEmpty() && !a.name().equalsIgnoreCase(a.letter()));
        boolean hub = ui.project.sync() != null && ui.project.sync().hubOn();
        return List.of(new Step("Đặt tên của bạn, hiện ở cột Người làm", !Text.blank(c.me), true, "Đặt tên...", this::rename),
                new Step("Nạp file chuẩn, danh sách API khách đưa", facts.list() != null, true, "Nạp file chuẩn...", this::loadFile),
                new Step("Đặt tên tài khoản web đang dùng", named, true, "Đặt tên...", () -> AccountDialogs.list(ui, null)),
                new Step("Làm chung với nhóm, nếu có nhiều người", hub, false, "Làm chung...", () -> TeamForm.open(ui)),
                new Step("Gửi khách những câu cần hỏi, nếu có", facts.rounds(), false, "Mở Khách hàng", () -> ui.selectTab(ui.clientPage.panel)));
    }

    private void steps() {
        List<Step> l = todo();
        steps.setVisible(!stepsOff() && l.stream().anyMatch(s -> s.needed() && !s.done()));
        Lines g = new Lines(1);
        for (Step s : l) {
            JLabel what = new JLabel(s.what());
            what.setIcon(Icons.themed(t -> s.done() ? Icons.check(t.success.text(), 14) : Icons.clock(t.muted, 14)));
            what.setIconTextGap(Theme.SPACE_2);
            what.setForeground(s.done() ? Theme.current().muted : Theme.current().fg);
            g.row(what, s.done() ? new JLabel("Xong") : new LinkButton(s.button(), s.run()));
        }
        steps.put(g);
    }

    // ---- web accounts
    private void accounts() {
        ProjectConfig c = cfg();
        Map<String, Path> here = AccountDialogs.here(facts.data());
        Map<String, String> who = AccountDialogs.people(facts.data());
        String mine = ui.project.myLetter();
        List<ProjectConfig.Account> all = c.activeAccounts();
        Lines g = new Lines(1);
        g.head("", "Tên", "Đã gọi", "Người làm", "");
        for (ProjectConfig.Account a : all.stream().limit(ACCOUNTS).toList()) {
            boolean open = a.letter().equals(mine);
            JLabel l = Ui.bold(a.letter());
            Component name = name(a.name().isEmpty() ? a.letter() : a.name(), open ? "đang mở" : here.containsKey(a.letter()) ? "" : "chưa có trên máy này", open);
            Component acts = links(open ? null : here.containsKey(a.letter()) ? new LinkButton("Mở", () -> AccountDialogs.open(ui, here.get(a.letter())))
                    : new LinkButton("Bắt đầu...", () -> AccountDialogs.next(ui, a.letter())), new LinkButton("Sửa", () -> AccountDialogs.list(ui, a.letter())));
            CoverageStats.Account n = facts.stats().account(a.letter());
            JLabel called = new JLabel(AccountDialogs.called(facts.stats(), facts.data(), a.letter()));
            called.setToolTipText(n.of() > 0 ? "Gọi được " + n.called() + " trong " + n.of() + " API của danh sách, " + n.percent() + "%" : null);
            g.row(l, name, called, cut(who.getOrDefault(a.letter(), "")), acts);
        }
        SidePane.Stack s = new SidePane.Stack();
        s.add(g);
        if (all.size() > ACCOUNTS) {
            s.add(SidePane.row(new LinkButton("Xem cả " + all.size() + " tài khoản", () -> AccountDialogs.list(ui, null))));
        }
        List<String[]> twins = c.similarPairs();
        ProjectSync sync = ui.project.sync();
        String did = sync == null ? "" : sync.accountNotice();
        if (!twins.isEmpty()) {
            s.add(line("Có thể là một tài khoản: " + c.accountDisplay(twins.get(0)[0]) + " và " + c.accountDisplay(twins.get(0)[1]) + ".", t -> t.warning,
                    new LinkButton("Gộp...", () -> AccountDialogs.list(ui, twins.get(0)[1]))));
        } else {
            s.add(SidePane.text(did.isEmpty() ? "Cùng một người đăng nhập thì JCrawl tự gộp, tách lại được." : did, t -> t.smallFont, t -> t.neutral));
        }
        accounts.put(s);
    }

    private static Component name(String name, String tag, boolean open) {
        JPanel p = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        p.setOpaque(false);
        p.add(cut(name), BorderLayout.CENTER);
        if (!tag.isEmpty()) {
            JPanel x = new JPanel(new GridBagLayout());
            x.setOpaque(false);
            x.add(new Pill(tag, open ? t -> t.accent : t -> t.neutral));
            p.add(x, BorderLayout.EAST);
        }
        JPanel left = new JPanel(new BorderLayout());
        left.setOpaque(false);
        left.add(p, BorderLayout.WEST);
        return left;
    }

    private static JLabel cut(String s) {
        JLabel l = new JLabel(s);
        l.setToolTipText(s.length() > 18 ? s : null);
        return l;
    }

    private static Component links(Component... cs) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.SPACE_1, 0));
        p.setOpaque(false);
        for (Component c : cs) {
            if (c != null) {
                p.add(c);
            }
        }
        return p;
    }

    private static Component line(String text, Function<Theme, Theme.Token> tone, Component link) {
        JPanel p = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        p.setOpaque(false);
        p.add(SidePane.text(text, t -> t.baseFont, tone), BorderLayout.CENTER);
        if (link != null) {
            JPanel r = new JPanel(new BorderLayout());
            r.setOpaque(false);
            r.add(link, BorderLayout.NORTH);
            p.add(r, BorderLayout.EAST);
        }
        return p;
    }

    // ---- the standard file
    private void loadFile() {
        BaselineDialog.open(ui);
    }

    private void file() {
        TargetList l = facts.list();
        Says g = new Says();
        ProjectConfig c = cfg();
        String locked = c.sttLockedAt > 0 ? ", đang khóa" : "";
        LinkButton number = new LinkButton("Đánh lại...", () -> SttDialog.open(ui, SttDialog.ANEW));
        if (l == null) {
            g.line("File", "Chưa có. Vẫn làm việc bình thường, nạp sau cũng được.", null);
            g.line("API đã thấy", facts.stats().rows() + " API", link("Mở Danh sách API", () -> openList(null)));
            g.line("Đánh số", "Theo thứ tự tìm thấy" + locked, number);
        } else {
            g.line("File", l.source() + (l.sheet().isEmpty() ? "" : ", sheet " + l.sheet()), null);
            g.line("Số dòng", l.size() + " dòng", facts.wrong() == 0 ? null : link(facts.wrong() + " dòng cần sửa", () -> openList(ApiList.WRONG)));
            g.line("Đã gặp", facts.stats().met() + "/" + facts.stats().listed() + " API, " + facts.stats().percent() + "%", link("Xem dòng chưa gặp", () -> openList(ApiList.NEVER)));
            g.line("Nạp lúc", l.loadedAt() > 0 ? when(l.loadedAt()) : "Không rõ, file nạp từ bản cũ", null);
            g.line("Đánh số", "Theo file, API ngoài file là +1, +2" + locked, number);
        }
        file.put(g);
    }

    private static LinkButton link(String s, Runnable r) {
        return new LinkButton(s, r);
    }

    /** The list; {@code chip}: only these rows of the file. */
    private void openList(String chip) {
        ui.selectTab(ui.listPage.panel);
        if (chip != null) {
            ui.listPage.ask(ApiList.Ask.START.view(ApiList.View.FILE).chip(chip));
        }
    }

    // ---- people
    /** Everybody: the team list and whoever has done something. The user first. */
    Set<String> names() {
        ProjectConfig c = cfg();
        Set<String> out = new LinkedHashSet<>();
        out.add(ui.project.me());
        c.members.forEach(m -> out.add(c.canonical(m.name())));
        facts.data().people().forEach(p -> out.add(p.person()));
        List<String> once = new ArrayList<>();
        for (String s : out) {
            if (!Text.blank(s) && once.stream().noneMatch(s::equalsIgnoreCase)) {
                once.add(s);
            }
        }
        return new LinkedHashSet<>(once);
    }

    static String role(ProjectConfig.Role r) {
        return switch (r) {
            case PIC -> "quản lý dự án (PIC)";
            case DEPUTY -> "phó quản lý (PIC phụ)";
            case MEMBER -> "thành viên";
        };
    }

    private void people() {
        ProjectConfig c = cfg();
        String me = ui.project.me();
        Says g = new Says();
        g.line("Bạn là", me + ", " + role(c.roleOf(me)), link("Đổi tên", this::rename));
        List<String> rest = names().stream().filter(n -> !n.equalsIgnoreCase(me)).toList();
        Map<String, Set<String>> did = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        facts.data().people().forEach(p -> did.put(p.person(), p.letters()));
        List<String> l = new ArrayList<>();
        for (String n : rest.stream().limit(3).toList()) {
            Set<String> a = did.getOrDefault(n, Set.of());
            l.add(n + (a.isEmpty() ? "" : " làm tài khoản " + String.join(", ", a)));
        }
        if (rest.size() > 3) {
            l.add("và " + (rest.size() - 3) + " người nữa");
        }
        boolean others = c.shareDetails && !rest.isEmpty();
        g.line("Thành viên", l.isEmpty() ? "Chưa có ai khác" : String.join(", ", l), others ? link("Xem API của họ...", () -> TheirsForm.open(ui, null)) : null);
        ProjectSync s = ui.project.sync();
        ProjectSync.Status st = s == null ? null : s.status();
        if (st == null || st.state() == ProjectSync.State.OFF) {
            g.line("Google Sheet", "Chưa bật", null);
        } else {
            String wait = st.pending() > 0 ? ", chờ gửi " + st.pending() : "";
            g.line("Google Sheet", switch (st.state()) {
                case OK -> "Đang chạy" + (st.lastOkMs() > 0 ? ", cập nhật " + when(st.lastOkMs()).toLowerCase(Locale.ROOT) : "") + wait;
                case WAIT -> "Đang chờ mạng" + wait;
                default -> "Lỗi: " + st.text() + wait;
            }, st.state() == ProjectSync.State.ERROR ? t -> t.danger : st.state() == ProjectSync.State.WAIT ? t -> t.warning : null,
                    st.state() == ProjectSync.State.OK ? null : link("Kiểm tra...", () -> TeamForm.open(ui)));
        }
        int odd = facts.data().conflicts().size();
        if (odd > 0) {
            g.line("Ghi khác nhau", odd + " chỗ hai người ghi khác nhau", t -> t.warning, link("Chọn bản đúng...", () -> OddDialog.open(ui)));
        }
        people.put(g);
    }

    /** The user's own name; the machines of the team follow. */
    void rename() {
        String was = ui.project.me();
        String n = ui.ask("Tên của bạn, hiện ở cột Người làm. Máy khác trong nhóm tự đổi theo:", was);
        if (n == null || n.isBlank() || n.trim().equals(was)) {
            return;
        }
        String no = ui.project.rename(was, n);
        ui.flash(no != null ? no : "Từ giờ bạn là " + n.trim());
        read();
    }

    // ---- other machines, backups
    private void child() {
        if (ui.carry.state.child()) {
            CarryDialogs.giveBack(ui);
        } else {
            CarryDialogs.makeChild(ui);
        }
    }

    private void machines() {
        Carry.State k = ui.carry.state;
        child.setText(k.child() ? "Trả về bản cha..." : "Tạo bản con...");
        child.setToolTipText(k.child() ? "Xuất phần làm trên máy này thành file, mang về máy có bản cha" : "Một file mang sang máy khác làm tiếp, xong thì mang về gộp lại");
        Says g = new Says();
        if (k.child()) {
            g.line("Máy này", "Bản con của " + k.parent().name() + (k.parent().machine().isEmpty() ? "" : ", bản cha ở máy " + k.parent().machine()), null);
            g.line("Chưa trả về", k.waiting().nothing() ? "Không còn gì" : CarryDialogs.left(k.waiting()), null);
        } else {
            List<themythofcrawl.carry.Clones.Child> out = k.out();
            var last = out.isEmpty() ? null : out.get(out.size() - 1);
            g.line("Bản con", last == null ? "Chưa có bản nào đang ở máy khác" : (last.machine().isEmpty() ? "Máy khác" : last.machine()) + ", tạo " + day(last.at())
                    + (last.merged().isEmpty() ? ", chưa đem về" : ", đem về lần cuối " + day(last.heard())) + (out.size() > 1 ? ", và " + (out.size() - 1) + " bản nữa" : ""),
                    last != null && CarryDialogs.late(last) ? t -> t.warning : null, k.children().isEmpty() ? null : link("Xem...", () -> CarryDialogs.children(ui)));
        }
        ProjectStore.Snapshot s = facts.saves().isEmpty() ? null : facts.saves().get(0);
        g.line("Bản lưu mới nhất", s == null ? "Chưa có, JCrawl tự lưu mỗi giờ" : when(s.at()) + ", giữ 30 ngày", link("Lưu ngay", this::saveNow));
        g.line("Đem về", null, link(k.child() ? "Nhận file từ máy khác..." : "Nhận bản con gửi về...", () -> CarryDialogs.add(ui)));
        machines.put(g);
        restore.setEnabled(s != null);
    }

    private void saveNow() {
        ProjectStore store = ui.project.ready() ? ui.project.store() : null;
        if (store != null) {
            ui.background("snapshot", () -> {
                store.snapshot(true);
                return true;
            }, x -> {
                ui.flash("Đã lưu một bản của dự án");
                read();
            });
        }
    }

    // ---- lately
    private void lately() {
        List<Lately.Line> l = facts.lately();
        lately.head().want(seen, facts.fresh() > 0);
        if (l.isEmpty()) {
            lately.put(SidePane.text("Chưa có gì. Mỗi lần nạp file, thêm tài khoản, đặt trạng thái hay hỏi khách sẽ hiện ở đây.", t -> t.baseFont, t -> t.neutral));
            return;
        }
        Says g = new Says();
        for (Lately.Line x : l.stream().limit(LINES).toList()) {
            g.line(when(x.at()), says(x), null, x.fresh() ? new Pill("mới", t -> t.accent) : null);
        }
        lately.put(g);
    }

    static String says(Lately.Line x) {
        return x.by().isEmpty() ? x.text() : x.by() + " " + x.text();
    }

    void showAll() {
        if (facts == null) {
            return;
        }
        List<Lately.Line> all = facts.lately();
        DialogFrame f = new DialogFrame(ui, "Vừa thay đổi", all.size() + " việc gần đây của cả nhóm trong dự án " + cfg().name + ".", 760);
        java.util.function.Function<String, List<List<Object>>> rows = q -> all.stream().filter(x -> (says(x)).toLowerCase(Locale.ROOT).contains(q))
                .map(x -> List.<Object>of(when(x.at()), x.by(), x.text() + (x.fresh() ? " (mới)" : ""))).toList();
        CarryDialogs.Rows m = new CarryDialogs.Rows(List.of("Lúc", "Người", "Việc"), rows.apply(""));
        var t = new themythofcrawl.ui.kit.ThemedTable(m);
        CarryDialogs.style(t, 130, 110, 480);
        javax.swing.JTextField find = new javax.swing.JTextField();
        find.putClientProperty("JTextField.placeholderText", "Tìm người hoặc việc");
        find.getAccessibleContext().setAccessibleName("Tìm người hoặc việc");
        Ui.onType(find, () -> m.set(rows.apply(find.getText().trim().toLowerCase(Locale.ROOT))));
        f.add(find, Theme.SPACE_2);
        JScrollPane sp = MainPanel.scroll(t);
        sp.setPreferredSize(new java.awt.Dimension(100, Theme.current().scaled(380)));
        f.fill(sp, 0);
        f.right(f.closeButton("Đóng"));
        f.onClose(this::markSeen);
        f.show();
    }

    // ------------------------------------------------------------------ menu
    JPopupMenu menu() {
        ClusterMenu m = ClusterMenu.popup();
        boolean on = ui.project.ready();                     // the search asks before the page was ever open
        m.cluster(Theme.Cluster.VIEW);
        m.item("Báo cáo cuối ngày...", Icons::excel, "", ui.project.ready(), () -> ui.exportPage.openReview("day"));
        m.item("Dự án mới...", Icons::plus, ui::newProject);
        m.item("Mở dự án khác...", Icons::folder, ui::openProjectDialog);
        if (on) {
            m.cluster(Theme.Cluster.ARRANGE);
            m.item("Danh sách tài khoản web...", Icons::users, () -> AccountDialogs.list(ui, null));
            m.item("Đánh lại STT...", Icons::edit, () -> SttDialog.open(ui, SttDialog.ANEW));
            m.item("Chuyển dự án sang thư mục khác...", Icons::move, "ví dụ OneDrive", () -> MoveForm.open(ui));
            boolean share = ui.project.config().shareDetails, rest = ui.project.config().members.size() > 1;
            m.item("Xem API của người khác...", (c, n) -> Icons.users(c, n), !rest ? "chưa có ai khác" : share ? null : "nhóm chưa chia sẻ chi tiết", share && rest, () -> TheirsForm.open(ui, null));
            m.cluster(Theme.Cluster.MINOR);
            m.item("Lưu một bản ngay", Icons::save, this::saveNow);
            m.item("Làm chung kiểu cũ, phòng LAN...", Icons::users, "trước khi có dự án", ui::openOldTeam);
            if (facts != null && facts.data() != null && stepsOff()) {
                m.item("Hiện lại Việc cần làm", Icons::check, () -> {
                    ui.uiPrefs.set(PREF_STEPS + cfg().id, "");
                    fill();
                });
            }
        }
        return m.menu();
    }

    // ------------------------------------------------------------------ words
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm"), DAY = DateTimeFormatter.ofPattern("dd/MM"), LONG = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** "Hôm nay 03:59", "Hôm qua 17:20", "21/12 17:20", "21/12/2025". */
    static String when(long ms) {
        return when(ms, LocalDate.now());
    }

    static String when(long ms, LocalDate today) {
        ZonedDateTime t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault());
        LocalDate d = t.toLocalDate();
        return d.equals(today) ? "Hôm nay " + TIME.format(t) : d.equals(today.minusDays(1)) ? "Hôm qua " + TIME.format(t)
                : d.getYear() == today.getYear() ? DAY.format(t) + " " + TIME.format(t) : LONG.format(t);
    }

    private static String day(long ms) {
        LocalDate d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate();
        return d.equals(LocalDate.now()) ? "hôm nay" : (d.getYear() == LocalDate.now().getYear() ? DAY : LONG).format(d);
    }

    // ------------------------------------------------------------------ building blocks
    /** "File    danh_sach.xlsx, sheet Sheet1    Đổi..." below each other. */
    private static final class Says extends JPanel {
        private static final long serialVersionUID = 1L;
        private int n;

        Says() {
            super(new GridBagLayout());
            setOpaque(false);
        }

        void line(String name, String value, Component link) {
            line(name, value, null, link);
        }

        void line(String name, String value, Function<Theme, Theme.Token> tone, Component link) {
            GridBagConstraints g = new GridBagConstraints();
            g.gridy = n++;
            g.anchor = GridBagConstraints.NORTHWEST;
            g.insets = new Insets(5, 0, 5, Theme.SPACE_3);
            JLabel l = new JLabel(name);
            l.setForeground(Theme.current().muted);
            Ui.sized(l, d -> new java.awt.Dimension(Math.max(d.width, Theme.current().scaled(120)), d.height));
            add(l, g);
            g.weightx = 1;
            g.fill = GridBagConstraints.HORIZONTAL;
            boolean only = value == null;
            if (!only) {
                add(SidePane.text(value, t -> t.baseFont, tone), g);
                g.weightx = 0;
                g.fill = GridBagConstraints.NONE;
                g.anchor = GridBagConstraints.NORTHEAST;
            } else {
                g.fill = GridBagConstraints.NONE;
            }
            if (link != null) {
                g.insets = new Insets(2, only ? -3 : 0, 2, 0);
                add(link, g);
            }
        }
    }

    /** Rows with a line between them; the column {@code wide} takes the room. */
    private static final class Lines extends JPanel {
        private static final long serialVersionUID = 1L;
        private final int wide;
        private int n;

        Lines(int wide) {
            super(new GridBagLayout());
            this.wide = wide;
            setOpaque(false);
        }

        void head(String... names) {
            Component[] cs = new Component[names.length];
            for (int i = 0; i < names.length; i++) {
                JLabel l = new JLabel(names[i]);
                l.setFont(Theme.current().smallFont);
                l.setForeground(Theme.current().muted);
                cs[i] = l;
            }
            row(cs);
        }

        void row(Component... cs) {
            Theme t = Theme.current();
            int col = Math.min(wide, cs.length - 1);
            if (cs.length == 2) {
                col = 0;
            }
            for (int i = 0; i < cs.length; i++) {
                JPanel cell = new JPanel(new BorderLayout());
                cell.setOpaque(false);
                cell.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(n == 0 ? 0 : 1, 0, 0, 0, t.grid),
                        BorderFactory.createEmptyBorder(0, 0, 0, i == cs.length - 1 ? 0 : Theme.SPACE_4)));
                JPanel mid = new JPanel(new GridBagLayout());
                mid.setOpaque(false);
                GridBagConstraints in = new GridBagConstraints();
                in.weightx = 1;
                in.fill = GridBagConstraints.HORIZONTAL;
                mid.add(cs[i], in);
                cell.add(mid);
                int h = t.scaled(n == 0 && cs[i] instanceof JLabel l && l.getFont().equals(t.smallFont) ? 26 : 36);
                boolean open = i == col;
                Ui.sized(cell, d -> {
                    java.awt.Dimension now = new java.awt.Dimension(open ? 60 : d.width, h);
                    cell.setMinimumSize(now);
                    return now;
                });
                GridBagConstraints g = new GridBagConstraints();
                g.gridy = n;
                g.gridx = i;
                g.weightx = i == col ? 1 : 0;
                g.fill = GridBagConstraints.BOTH;
                add(cell, g);
            }
            n++;
        }
    }
}
