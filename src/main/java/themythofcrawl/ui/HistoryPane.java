package themythofcrawl.ui;

import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;

import themythofcrawl.app.BurpHistory;
import themythofcrawl.app.BurpHistory.Kind;
import themythofcrawl.app.BurpHistory.Line;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiVersion;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.14 "Trong Burp history": how often the browser called this API, each of these calls next to the one in use, and one of them in
 * its place. Reads Burp's Proxy history, never sends anything to the site.
 */
final class HistoryPane extends CallPane<Line> {
    private static final long serialVersionUID = 1L;
    private static final GroupTable.Column[] COLS = {new GroupTable.Column("Giờ", 78, 74, 110), new GroupTable.Column("Method", 74, 70, 90),
            new GroupTable.Column("Đường dẫn", 260, 130, 0), new GroupTable.Column("Mã", 50, 46, 64), new GroupTable.Column("Độ dài", 72, 66, 96),
            new GroupTable.Column("Tài khoản", 104, 86, 180), new GroupTable.Column("Nhận xét", 170, 100, 0)};
    private static final String KEY_OK = "tmoc.ui.history.only2xx";
    private static final int FIND_MAX = 500;

    private final transient BurpHistory history;
    final SegmentedToggle group = new SegmentedToggle(
            new SegmentedToggle.Option("Đúng API này", "Cùng method, cùng mẫu đường dẫn", t -> t.success, null),
            new SegmentedToggle.Option("Khác method", "Cùng đường dẫn, method hoặc lệnh khác", t -> t.info, null),
            new SegmentedToggle.Option("Gần giống", "Cùng method, đường dẫn khác một hai đoạn", t -> t.warning, null));
    final JCheckBox only = new JCheckBox("Chỉ 2xx");
    final SearchField search = new SearchField("Tìm trong cả history", 12);
    final JComboBox<Object> target = new ThemedCombo<>();
    final BarButton kind = new BarButton("Đúng API này");
    final BarButton use = button("Dùng bản này", Icons::check, true, () -> replace(false));
    final BarButton push = button("Đẩy bản này", Icons::arrowUp, false, () -> push(ui, selected() == null ? null : picked, "Burp history"));
    final BarButton repeater = button("Mở trong Repeater", Icons::repeater, false, () -> repeater(ui, api, picked));
    final BarButton open = button("Mở API đó", Icons::arrowRight, true, this::open);
    final BarButton add = button("Thêm làm API riêng", Icons::plus, true, this::add);
    final BarButton same = button("Là cùng API này...", Icons::edit, false, this::same);
    final BarButton replace = button("Dùng bản này...", Icons::check, false, () -> replace(true));
    private final JLabel instead = Ui.muted("Thay cho");
    private transient BurpHistory.Found found;
    private transient List<Line> hits = List.of();
    private int loads;
    private long seen;
    private boolean stale = true;

    HistoryPane(MainPanel ui) {
        super(ui, "Bản chọn", COLS, 2, 2);
        history = ui.burpHistory;
        only.setOpaque(false);
        only.setSelected(!"0".equals(ui.uiPrefs.get(KEY_OK)));
        only.setToolTipText("Ẩn các lần gọi không thành công. Bản đang dùng luôn hiện");
        search.setToolTipText("Tìm mọi request trong history theo method, host, đường dẫn, mã, tài khoản");
        search.getAccessibleContext().setAccessibleName("Tìm trong cả history của Burp");
        group.setFixedHeight(Theme.CONTROL);
        BarButton again = button("Đọc lại", Icons::refresh, false, history::again);
        again.setToolTipText("Đọc lại toàn bộ history của Burp, dùng khi vừa xóa history hoặc vừa sửa vai trò");
        kind.setToolTipText("Xem các lần gọi nào: đúng API này, khác method, hay đường dẫn gần giống");
        kind.opens(() -> {
            ClusterMenu m = ClusterMenu.popup();
            for (int i = 0; i < 3; i++) {
                int at = i;
                m.pick(group.optionText(i), null, group.selectedIndex() == i, () -> group.setSelectedIndex(at, true));
            }
            m.cluster(Theme.Cluster.MINOR).check(only.getText(), only.isSelected(), on -> only.doClick(0));
            return m.menu();
        });
        kind.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        search.least(76);
        kind.glyph(Icons::filter);
        top.left(group, kind, only).middle(search).right(again).squeeze("again", again).foldInto("group", kind, group).fold("only", only).squeeze("kind", kind).fold("search", search);

        use.setToolTipText("Thay bản đang lưu trong JCrawl bằng bản chọn. Bản cũ vào tab \"Bản cũ\". Không gửi gì tới site");
        repeater.setToolTipText("Mở trong Burp Repeater, chưa gửi gì");
        add.setToolTipText("Thêm một dòng vào JCrawl từ bản này, ở cùng nhánh. Không gửi gì tới site");
        same.setToolTipText("Đánh dấu chỗ khác nhau là phần thay đổi {id}, xem trước rồi mới gộp");
        replace.setToolTipText("Thay API đang xem bằng API khác này, hỏi trước khi thay");
        target.setToolTipText("Bản chọn thay cho bản gốc của API, hay cho kết quả của một vai trò");
        target.getAccessibleContext().setAccessibleName("Thay cho");
        target.setPrototypeDisplayValue("Bản gốc của");
        Ui.high(target);
        actions.left(instead, target, use, open, add, same, replace, push, repeater)
                .squeeze("repeater", repeater).squeeze("push", push).squeeze("replace", replace).fold("instead", instead).squeeze("same", same).squeeze("main", use, open, add);
        target.addActionListener(Ui.safe(e -> compareAgain()));
        group.onChange(i -> arrange());
        only.addActionListener(Ui.safe(e -> {
            ui.uiPrefs.set(KEY_OK, only.isSelected() ? "1" : "0");
            arrange();
        }));
        search.onChange(q -> load());
        Ui.key(search, "ESCAPE", () -> search.setText(""));
        Ui.key(search, "DOWN", table::requestFocusInWindow);
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) {
                history.poke();
                if (stale) {
                    load();
                }
            }
        });
        act(null);
    }

    /** A button of the line under the messages: the page has the same words in its list already. */
    static BarButton button(String text, java.util.function.BiFunction<java.awt.Color, Integer, javax.swing.Icon> icon, boolean main, Runnable run) {
        BarButton b = new BarButton(text).glyph(icon);
        if (main) {
            b.look(BarButton.Look.SOLID, t -> t.accent);
        }
        b.addActionListener(Ui.safe(e -> run.run()));
        return b;
    }

    private void open() {
        Line l = selected();
        ApiGroup g = l == null ? null : ui.engine.group(l.gid());
        if (g != null) {
            ui.jumpToGroup(g);
        }
    }

    /** Another API, or the same one again. EDT. */
    void show(ApiGroup g) {
        boolean other = g != api;
        api = g;
        if (other) {
            found = null;
            model.rows = List.of();
            model.fireTableDataChanged();
            picked = null;
            target.removeAllItems();
            if (g != null) {
                target.addItem("Bản gốc");
                g.results().forEach(r -> target.addItem(new Target(r)));
            }
            count(group, 0, "Đúng API này", -1);
            count(group, 1, "Khác method", -1);
            count(group, 2, "Gần giống", -1);
        }
        changed();
    }

    /** The history, the API or the marks changed. EDT. */
    void changed() {
        stale = true;
        if (isShowing()) {
            load();
        }
    }

    record Target(RoleResult row) {
        @Override
        public String toString() {
            return row.roleName();
        }
    }

    private void load() {
        ApiGroup g = api;
        String q = search.getText().trim();
        int mine = ++loads;
        stale = false;
        if (g == null) {
            arrange();
            return;
        }
        boolean finding = !q.isEmpty();
        ui.background("history-api", () -> finding ? history.find(q, FIND_MAX) : history.of(g), x -> {
            if (mine != loads) {
                return;
            }
            if (x instanceof BurpHistory.Found f) {
                found = f;
                hits = List.of();
            } else {
                @SuppressWarnings("unchecked")
                List<Line> l = (List<Line>) x;
                hits = l;
            }
            arrange();
        });
    }

    private static void count(SegmentedToggle t, int i, String name, int n) {
        t.setOptionText(i, n < 0 ? name : name + " " + n);
    }

    private void arrange() {
        boolean finding = !search.getText().isBlank();
        top.want(group, !finding);        // the search looks at the whole history
        top.want(kind, !finding);
        List<Line> all = finding ? hits : found == null ? List.of()
                : switch (group.selectedIndex()) {
                    case 1 -> found.method();
                    case 2 -> found.near();
                    default -> found.same();
                };
        if (found != null) {
            boolean ready = history.state() == BurpHistory.State.READY;
            count(group, 0, "Đúng API này", ready ? found.times() : -1);
            count(group, 1, "Khác method", ready ? found.method().size() : -1);
            count(group, 2, "Gần giống", ready ? found.near().size() : -1);
        }
        kind.setText(group.optionText(group.selectedIndex()));
        List<Line> shown = only.isSelected() ? all.stream().filter(l -> l.call().ok() || l.now() || l.shown() != null).toList() : all;
        say(all, shown, finding);
        rows(shown);
    }

    /** Why the table is empty, and below it what was read. */
    private void say(List<Line> all, List<Line> shown, boolean finding) {
        BurpHistory.State st = history.state();
        long real = shown.stream().filter(l -> l.shown() == null).count();
        String title = "", hint = "";
        if (st == BurpHistory.State.WAITING) {
            title = "Đang đọc history của Burp";
            hint = "Lần đầu có thể mất vài giây với project lớn";
        } else if (st == BurpHistory.State.NONE) {
            title = "Không đọc được history ở đây";
            hint = "History chỉ có khi JCrawl chạy trong Burp";
        } else if (st == BurpHistory.State.FAILED) {
            title = "Không đọc được history của Burp";
            hint = Text.shortPath(history.error(), 90) + ". Bấm Đọc lại để thử lại";
        } else if (real == 0 && !all.isEmpty() && all.stream().anyMatch(l -> l.shown() == null)) {
            title = "Không có lần nào 2xx";
            hint = "Có " + all.stream().filter(l -> l.shown() == null).count() + " lần khác, bỏ tích \"Chỉ 2xx\" để xem";
        } else if (finding) {
            title = "Không tìm thấy";
            hint = "Tìm theo method, host, đường dẫn, mã hoặc tài khoản";
        } else if (group.selectedIndex() == 1) {
            title = "Đường dẫn này chỉ gặp một method";
        } else if (group.selectedIndex() == 2) {
            title = "Không có đường dẫn nào gần giống";
        } else {
            title = "Không thấy trong history của project Burp này";
            hint = "Bản đang lưu trong JCrawl vẫn còn. History chỉ có request đi qua Proxy của project đang mở";
        }
        empty.setMessage(title, hint);
        String read = st == BurpHistory.State.READY ? "Đã đọc " + number(history.total()) + " request trong history lúc " + time(history.readAt()) + ". " : "";
        foot.setText((real == 0 && !shown.isEmpty() ? title + ". " : !finding || shown.isEmpty() ? "" : all.size() == FIND_MAX ? "Chỉ hiện " + FIND_MAX + " dòng mới nhất. " : "Tìm thấy " + shown.size() + " dòng. ") + read
                + "Không gửi gì tới site");
        foot.setToolTipText(foot.getText());
    }

    static String number(int n) {
        return String.format(java.util.Locale.ROOT, "%,d", n).replace(',', '.');
    }

    // ------------------------------------------------------------------ one row
    @Override
    Object value(Line l, int c) {
        BurpHistory.Call x = l.call();
        return switch (c) {
            case 0 -> time(x.timeMs());
            case 1 -> x.method();
            case 3 -> x.status() == 0 ? "" : x.status();
            case 4 -> x.status() == 0 ? "" : number(x.length());
            case 5 -> x.who();
            default -> note(l);
        };
    }

    private String note(Line l) {
        BurpHistory.Call x = l.call();
        List<String> out = new ArrayList<>();
        if (l.now()) {
            out.add(l.shown() == null ? "Đang dùng" : "Đang dùng, không có trong history");
        } else if (l.shown() != null) {
            out.add("Do gửi lại");
        }
        if (x.held()) {
            out.add("Bị giữ, chưa tới site");
        } else if (x.status() == 0) {
            out.add("Chưa có trả lời");
        } else if (x.relayed()) {
            out.add("JCrawl gửi thay");
        }
        if (l.kind() != Kind.SAME) {
            if (!x.op().isEmpty()) {
                out.add(x.op());
            }
            out.add(l.gid() == 0 ? "Chưa có trong JCrawl" : api != null && l.gid() == api.gid() ? "Đúng API này" : Text.apiLabel(l.gid()));
        }
        return String.join(", ", out);
    }

    @Override
    String path(Line l) {
        return l.call().path();
    }

    @Override
    Set<Integer> marked(Line l) {
        return l.at();
    }

    @Override
    Object id(Line l) {
        return l.call().id() >= 0 ? l.call().id() : List.of(l.now(), l.call().timeMs(), l.call().status());
    }

    @Override
    String when(Line l) {
        return time(l.call().timeMs()) + ", " + l.call().who();
    }

    @Override
    boolean inUse(Line l) {
        return l.now();
    }

    @Override
    String tip(Line l) {
        return l.call().method() + " " + l.call().service().hostLabel() + l.call().path();
    }

    @Override
    Card card(Line l) {
        BurpHistory.Call x = l.call();
        String note = note(l);
        note = l.now() ? note.replaceFirst("^Đang dùng(, )?", "") : note;       // a chip says that
        if (!note.isEmpty()) {
            note = note.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + note.substring(1);
        }
        return new Card(time(x.timeMs()), x.status() == 0 ? null : x.status(), x.status() == 0 ? "" : number(x.length()), x.who(),
                api == null || x.method().equalsIgnoreCase(api.method()) ? "" : x.method(), note, l.shown() != null && !l.now() || x.held());
    }

    @Override
    boolean comparable(Line l) {
        return isSame(l);
    }

    @Override
    Exchange read(Line l) {
        Exchange x = history.whole(l);
        if (x != null) {
            return x;
        }
        byte[] req = history.request(l);        // nobody answered it, or JCrawl did in place of the site
        BurpHistory.Call c = l.call();
        return req == null ? null : new Exchange(c.service(), c.method(), c.path(), Blob.of(req), null, null, null, c.timeMs(), null);
    }

    // ------------------------------------------------------------------ what can be done with it
    /** The result of the account the picked one would replace, when it has one. */
    @Override
    Exchange current() {
        RoleResult r = target != null && isSame(selected()) && target.getSelectedItem() instanceof Target t ? t.row() : null;
        return r == null || r.responseBlob() == null || r.status() == null ? super.current()
                : new Exchange(api.service(), api.method(), api.path(), r.sentRequest() == null ? api.origRequest() : r.sentRequest(), r.responseBlob(),
                        r.status(), r.length(), r.at(), r.roleName());
    }

    private boolean isSame(Line l) {
        return l != null && (l.kind() == Kind.SAME || api != null && l.gid() == api.gid());
    }

    @Override
    void act(Line l) {
        if (use == null || instead == null) {
            return;     // while the base class is built
        }
        boolean mine = isSame(l), there = picked != null, whole = there && picked.response() != null;
        actions.want(use, l == null || mine);
        use.setEnabled(whole && !l.now());
        actions.want(push, l == null || mine);
        push.setEnabled(whole && picked.ok());
        push.setToolTipText(whole && !picked.ok() ? "Bản này là " + picked.status() + ", chỉ đẩy bản 2xx" : "Đẩy đúng bản này lên server theo dõi, không gửi gì tới site");
        actions.want(instead, l == null || mine);
        actions.want(target, l == null || mine);
        target.setEnabled(whole);
        actions.want(open, l != null && !mine && l.gid() != 0);
        if (l != null && l.gid() != 0) {
            open.setText("Mở " + Text.apiLabel(l.gid()));
        }
        actions.want(add, l != null && !mine && l.gid() == 0);
        add.setEnabled(there);
        actions.want(same, l != null && !mine && api != null && l.call().method().equalsIgnoreCase(api.method())
                && l.call().op().equals(Text.nz(api.op())) && MarkDialog.sameLength(l.call().path(), api.path()));
        actions.want(replace, l != null && !mine);
        replace.setEnabled(whole);
        repeater.setEnabled(there);
        if (l != null && mine && l.call().id() != seen) {
            seen = l.call().id();
            Object who = "Bản gốc";
            boolean crawl = found != null && found.same().stream().anyMatch(x -> x.now() && x.call().who().equals(l.call().who()));
            for (int i = 1; i < target.getItemCount() && !crawl; i++) {
                if (target.getItemAt(i) instanceof Target t && t.row().roleKey().equals(l.call().who())) {
                    who = t;
                }
            }
            target.setSelectedItem(who);
        }
        actions.revalidate();
        actions.repaint();
    }

    @Override
    void menu(Component on, int x, int y) {
        Line l = selected();
        if (l == null) {
            return;
        }
        JPopupMenu m = new JPopupMenu();
        for (JButton b : new JButton[] {use, open, add, same, push, repeater, replace}) {
            if (actions.wanted(b) && b.isEnabled()) {
                m.add(Ui.item(b.getText(), b::doClick));
            }
        }
        m.addSeparator();
        if (picked != null && picked.response() != null) {
            m.add(Ui.item("Thêm vào Danh sách đẩy", t -> Icons.plus(t.fg), () -> ui.addToPushList(List.of(row(picked, "Burp history")))));
        }
        m.add(Ui.item("Chép đường dẫn", t -> Icons.copy(t.fg), () -> {
            Ui.copyToClipboard(l.call().path());
            ui.flash("Đã chép " + Text.shortPath(l.call().path(), 80));
        }));
        m.show(on, x, y);
    }

    /** {@code other}: the row is another API, the user is asked and told what becomes of this one. */
    private void replace(boolean other) {
        Line l = selected();
        ApiGroup g = api;
        if (l == null || g == null) {
            return;
        }
        RoleResult row = !other && target.getSelectedItem() instanceof Target t ? t.row() : null;
        if (other && !sureOther(ui, this, g, l.call().method(), l.call().path())) {
            return;
        }
        Integer was = row == null ? g.origStatus() : row.status();
        Set<Integer> before = g.versions().stream().map(ApiVersion::id).collect(Collectors.toSet());
        Exchange x = picked;
        ui.background("history-use", () -> history.use(g, row, l), ok -> {
            if (!ok) {
                ui.flash("Không thay được: bản này không còn trong history của Burp");
                history.again();
                return;
            }
            replaced(ui, g, "Đã dùng bản " + (x == null ? "" : x.status() + " ") + "lúc " + time(l.call().timeMs()) + " cho "
                    + (row == null ? Text.apiLabel(g.gid()) : row.roleName()) + ", không gửi gì" + bugs(g, was, x), before);
        });
    }

    static boolean sureOther(MainPanel ui, Component over, ApiGroup g, String method, String path) {
        return Ask.showConfirmDialog(Ui.ownerWindow(over), themythofcrawl.ui.kit.WrappedText.body(
                "Bản chọn là API khác: " + method + " " + Text.shortPath(path, 120) + "\n\n" + Text.apiLabel(g.gid()) + " đang là " + g.method() + " "
                + Text.shortPath(g.path(), 120) + ". Thay thì dòng này thành API kia, API cũ không còn dòng riêng, bản của nó nằm trong tab \"Bản cũ\". "
                + "Muốn giữ cả hai thì bấm Hủy rồi thêm request này vào nhánh như một API mới.", 460), "Thay bằng API khác?", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.WARNING_MESSAGE) == JOptionPane.OK_OPTION;
    }

    /** Says that the API holds another exchange now, with the way back. {@code before}: the ids of its "Bản cũ" until then. */
    static void replaced(MainPanel ui, ApiGroup g, String what, Set<Integer> before) {
        String here = ui.engine.workspaceLocation();
        Integer back = g.versions().stream().filter(v -> !v.call() && !before.contains(v.id())).map(ApiVersion::id).findFirst().orElse(null);
        if (back == null) {
            ui.flash(what);
        } else {
            ui.toastPane.showUndoToast(what, "Hoàn tác", () -> {
                if (!java.util.Objects.equals(here, ui.engine.workspaceLocation())) {
                    ui.flash("Đã mở workspace khác nên không hoàn tác ở đây. Bản cũ vẫn nằm trong workspace trước");
                    return;
                }
                ui.background("history-undo", () -> ui.engine.useVersion(g, back), done -> {
                    ui.flash(done ? "Đã trả lại bản trước" : "Không trả lại được bản trước");
                    ui.shownAgain(g);
                });
            }, "Mở API", () -> ui.jumpToGroup(g));
        }
        ui.shownAgain(g);
    }

    /** Bugs written down for an error that is not the current answer any more. */
    static String bugs(ApiGroup g, Integer was, Exchange now) {
        int n = was == null || was < 400 || now == null || !now.ok() ? 0 : g.openBugCount();
        return n == 0 ? "" : ". API này còn " + n + " lỗi ghi lúc trả " + was + ", xem lại có cần đóng không";
    }

    private void add() {
        Line l = selected();
        ApiGroup g = api;
        if (l == null || g == null) {
            return;
        }
        ui.background("history-add", () -> history.add(l, g.branchId()), n -> {
            if (n == null) {
                ui.flash("Không thêm được: request này không còn trong history của Burp");
                return;
            }
            changed();
            ui.toastPane.showUndoToast("Đã thêm " + Text.apiLabel(n.gid()) + " " + n.method() + " " + Text.shortPath(n.path(), 60) + ", không gửi gì", "Mở",
                    () -> ui.jumpToGroup(n));
        });
    }

    private void same() {
        Line l = selected();
        if (l != null && api != null) {
            MarkDialog.open(ui, api, history.calls(List.of(l)));
        }
    }

    // ------------------------------------------------------------------ shared with "Bản cũ"
    static LoggerExportDialog.Row row(Exchange x, String from) {
        long at = x.timeMs() > 0 ? x.timeMs() : System.currentTimeMillis();
        return new LoggerExportDialog.Row(x.service(), Blob.bytesOf(x.request()), Blob.bytesOf(x.response()), at, at, "PROXY", from);
    }

    static void push(MainPanel ui, Exchange x, String from) {
        if (x != null && x.ok()) {
            ui.pushToServerNow(List.of(row(x, from)));
        }
    }

    static void repeater(MainPanel ui, ApiGroup g, Exchange x) {
        if (x != null && g != null) {
            ui.engine.pushRawToRepeater(x.service(), Blob.bytesOf(x.request()), Text.apiLabel(g.gid()) + " " + Text.shortPath(x.path(), 30));
            ui.flash("Đã mở trong Repeater, chưa gửi gì");
        }
    }
}
