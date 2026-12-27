package themythofcrawl.ui;

import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActionPolicyLedger;
import themythofcrawl.core.ProxyGate;
import themythofcrawl.core.Text;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.22 (S14, O3.4): the rules for branches, paths and single APIs, in the order they are asked. The first one that takes a request decides; the
 * general setting comes after them. Every change can be taken back on the page. EDT.
 */
final class GateList extends ListLine {
    private static final long serialVersionUID = 1L;
    static final String KEY = "gate_rules";
    private static final String LATER = "Đọc sau thiết lập chung (từ bản trước)";
    private static final int NO = 0, ON = 1;
    private static final List<Column> COLUMNS = List.of(new Column("Thứ tự", 56, 50, 64), new Column("Bật", 56, 50, 60), new Column("Method", 196, 76, 220),
            new Column("Ở đâu", 380, 140, 0), new Column("Làm gì", 170, 100, 210), new Column("Đã khớp", 76, 60, 90), new Column("", 30, 28, 32));

    private final transient MainPanel ui;
    private final transient Engine engine;
    private final transient SettingsPage page;

    GateList(MainPanel ui, SettingsPage page) {
        super(page, "Luật riêng", new BarButton("Thêm luật...").glyph(Icons::plus).look(BarButton.Look.TINT, t -> t.accent),
                "Mẫu có sẵn, nhập, xuất, lấy lại luật đã xóa", "Tìm luật", COLUMNS);
        this.ui = ui;
        this.engine = ui.engine;
        this.page = page;
        table.movable(this::dropped);
        add.addActionListener(Ui.safe(e -> GateRuleForm.create(ui, this::added)));
        more.opens(() -> menu().menu());
        keys();
    }

    /** What the list is about: every rule that is asked at the Proxy but the general one. */
    static List<ActionPolicy> rules(Engine e) {
        return e.actionPolicyLedger().all().stream().filter(p -> p.stage().appliesToProxy() && !ProxyGate.ID.equals(p.id())).toList();
    }

    /** The number it has in the list, 0 = it is not there. */
    static int number(Engine e, String id) {
        List<ActionPolicy> l = rules(e);
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id().equals(id)) {
                return i + 1;
            }
        }
        return 0;
    }

    // ------------------------------------------------------------------ what is shown
    @Override
    public void fill() {
        List<ActionPolicy> rules = rules(engine);
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < rules.size(); i++) {
            Line l = line(i + 1, rules.get(i));
            if (found(words(rules.get(i)))) {
                lines.add(l);
            }
        }
        show(lines, rules.size(), "luật", rules.isEmpty() ? "Chưa có luật nào, mọi request theo thiết lập chung ở trên. Thêm luật khi một nhánh, một đường dẫn hay một API cần làm khác."
                : "Luật thắng thiết lập chung. Đọc từ trên xuống, luật đầu tiên khớp thì được dùng.",
                new HashSet<>(rules.stream().filter(p -> !p.enabled()).map(ActionPolicy::id).toList()));
    }

    private static Line line(int no, ActionPolicy p) {
        List<String> ms = ProxyGate.ordered(p.methods());
        boolean every = ms.isEmpty() || ms.containsAll(ActionPolicy.ALL_METHODS);
        String where = p.captured() ? "mọi API thao tác được đưa lên cây" : p.targetSummary(), name = p.rawName().trim();
        int cut = where.indexOf(" ở nhánh ");
        String at = cut < 0 ? where : where.substring(0, cut), in = cut < 0 ? "" : where.substring(cut + 1);
        String tip = p.name() + "\n" + (every ? "Mọi method" : String.join(", ", ms)) + " " + where
                + (p.stage().appliesToReplay() ? "\nCũng nói cách gửi lại: " + p.replayMode().shortTitle() : "")
                + (p.createdAt() <= 0 ? "" : "\nTạo lúc " + ActionPolicy.formatTimestamp(p.createdAt()) + (p.createdFrom().isEmpty() ? "" : ", từ " + p.createdFrom()))
                + (p.updatedAt() <= p.createdAt() ? "" : "\nSửa lúc " + ActionPolicy.formatTimestamp(p.updatedAt()));
        String hit = p.hitCount() == 0 ? "Chưa khớp request nào" : "Lần gần nhất " + ActionPolicy.formatTimestamp(p.lastHitAt()) + ": " + Text.cut(p.lastHitSummary(), 120);
        return new Line(p.id(), p.afterGate() ? LATER : "", List.of(Cell.of(String.valueOf(no)),
                Cell.flip(p.enabled(), p.paused() ? "Đang nghỉ cùng với Chặn. Bấm để chỉ bật luật này" : "Bấm để bật hoặc tắt"),
                ms.size() == 1 ? Cell.method(ms.get(0)) : Cell.of(every ? "Mọi method" : String.join(", ", ms)),
                new Cell(name.isEmpty() ? at : name, null, GroupTable.Look.PLAIN, name.isEmpty() ? in : where, null, tip),
                Cell.in(p.proxyEffect().label, t -> GateWords.tone(t, p.proxyEffect())), new Cell(p.hitCount() == 0 ? "" : HistoryPane.number(p.hitCount()), null, GroupTable.Look.NUMBER, "", null, hit),
                Cell.grip()), tip, t -> GateWords.tone(t, p.proxyEffect()));
    }

    private static String words(ActionPolicy p) {
        return p.name() + " " + p.methodsLabel() + " " + p.targetSummary() + " " + p.proxyEffect().label + " " + String.join(" ", p.targetBranches());
    }

    // ------------------------------------------------------------------ what can be done
    List<ActionPolicy> picks() {
        Set<String> ids = new HashSet<>(table.pickedIds());
        return rules(engine).stream().filter(p -> ids.contains(p.id())).toList();
    }

    /** One change of the list that the page can take back. */
    void change(String what, Consumer<ActionPolicyLedger> how) {
        Runnable back = SettingLines.back(ui, engine.gate().change(how, what));
        if (back != null) {
            page.did(what, back);
        }
    }

    private static String some(List<ActionPolicy> l) {
        return l.size() == 1 ? "luật \"" + Text.cut(l.get(0).name(), 60) + "\"" : l.size() + " luật";
    }

    void turn(List<ActionPolicy> of, boolean on) {
        if (!of.isEmpty()) {
            change((on ? "bật " : "tắt ") + some(of), r -> r.bulkSetEnabled(of.stream().map(ActionPolicy::id).toList(), on));
        }
    }

    private void turnPicked() {
        List<ActionPolicy> l = picks();
        turn(l, !l.stream().allMatch(ActionPolicy::enabled));
    }

    void remove() {
        List<ActionPolicy> l = picks();
        if (!l.isEmpty()) {
            change("xóa " + some(l), r -> r.bulkDelete(l.stream().map(ActionPolicy::id).toList(), "Xóa ở Cài đặt"));
        }
    }

    void copy() {
        List<ActionPolicy> l = picks();
        List<String> made = new ArrayList<>();
        change("nhân bản " + some(l), r -> l.forEach(p -> made.add(r.duplicate(p.id()).id())));
        table.table.clearSelection();
        table.pickAll(made);
    }

    private void added(ActionPolicy p) {
        change("thêm " + some(List.of(p)), r -> r.place(p));
        pick(p.id());
    }

    void edit() {
        List<ActionPolicy> l = picks();
        if (l.size() == 1) {
            GateRuleForm.edit(ui, l.get(0), p -> edited(l.get(0).id(), p));
        }
    }

    /** Stands where the old one stood, under its own number when it is about something else now. */
    void edited(String was, ActionPolicy p) {
        change("sửa " + some(List.of(p)), r -> put(r, was, p));
        pick(p.id());
    }

    private static void put(ActionPolicyLedger r, String was, ActionPolicy p) {
        List<ActionPolicy> l = new ArrayList<>(r.all());
        int at = l.stream().map(ActionPolicy::id).toList().indexOf(was);
        if (at < 0) {
            r.place(p);                                                         // deleted meanwhile, or new
            return;
        }
        p.setTimestamps(p.createdAt(), System.currentTimeMillis());
        l.set(at, p.hits(l.get(at)));
        l.removeIf(x -> x != p && x.id().equals(p.id()));
        r.put(l);
    }

    /** What the form gives when it was not opened from this list. {@code was} null = a new rule. */
    static void keep(MainPanel ui, ActionPolicy was, ActionPolicy p, Runnable after) {
        String what = (was == null ? "thêm " : "sửa ") + some(List.of(p));
        ActionMenus.did(ui, "Đã " + what, ui.engine.gate().change(r -> put(r, was == null ? "" : was.id(), p), what), after);
    }

    /** One line up or down with what is picked, {@code by} below or above every line: to the end. */
    void move(int by) {
        List<ActionPolicy> l = picks();
        List<String> ids = rules(engine).stream().map(ActionPolicy::id).toList();
        if (l.isEmpty()) {
            return;
        }
        int first = ids.indexOf(l.get(0).id()), last = ids.indexOf(l.get(l.size() - 1).id());
        int to = Math.max(0, Math.min(ids.size(), by < 0 ? first + by : last + 1 + by));
        put(l.stream().map(ActionPolicy::id).toList(), to < ids.size() ? ids.get(to) : null);
    }

    private void dropped(String id, String before) {
        put(List.of(id), before == null && table.ids().size() < rules(engine).size() ? after() : before);
    }

    /** The rule after the last one that is shown. */
    private String after() {
        List<String> ids = rules(engine).stream().map(ActionPolicy::id).toList(), here = table.ids();
        int i = ids.indexOf(here.get(here.size() - 1)) + 1;
        return i < ids.size() ? ids.get(i) : null;
    }

    /** These stand before that one from now on; null = after all of them. */
    void put(List<String> ids, String before) {
        List<ActionPolicy> was = rules(engine), stay = new ArrayList<>(was), go = new ArrayList<>();
        stay.removeIf(p -> ids.contains(p.id()) && go.add(p));
        int at = before == null ? stay.size() : 0;
        while (at < stay.size() && !stay.get(at).id().equals(before)) {
            at++;
        }
        while (before != null && at == stay.size() && !ids.isEmpty()) {           // before one of those that go: where the first of them was
            at = Math.min(stay.size(), was.stream().map(ActionPolicy::id).toList().indexOf(ids.get(0)));
            break;
        }
        int own = (int) stay.stream().filter(p -> !p.afterGate()).count();
        boolean early = at <= own;
        go.forEach(p -> {
            if (early) {
                p.marked(p.oldWay(), false, p.captured());                       // asked before the general setting from now on
            }
        });
        stay.addAll(go.stream().anyMatch(p -> !p.afterGate()) ? Math.min(at, own) : at, go);
        if (stay.stream().map(ActionPolicy::id).toList().equals(was.stream().map(ActionPolicy::id).toList())) {
            return;
        }
        change("đổi chỗ " + some(go), r -> {
            var next = stay.iterator();
            Set<String> mine = new HashSet<>(was.stream().map(ActionPolicy::id).toList());
            r.put(r.all().stream().map(p -> mine.contains(p.id()) ? next.next() : p).toList());
        });
    }

    // ------------------------------------------------------------------ menus
    private void keys() {
        Ui.key(table.table, "SPACE", this::turnPicked);
        Ui.key(table.table, "ENTER", this::edit);
        Ui.key(table.table, "F2", this::edit);
        Ui.key(table.table, "DELETE", this::remove);
        Ui.key(table.table, "alt UP", () -> move(-1));
        Ui.key(table.table, "alt DOWN", () -> move(1));
        Ui.onPopup(table.table, e -> Ui.runSafe(table.table, () -> ruleMenu().menu().show(table.table, e.getX(), e.getY())));
        table.table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int c = table.table.columnAtPoint(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && c == ON) {
                    if (table.table.rowAtPoint(e.getPoint()) >= 0) {
                        Ui.runSafe(table.table, GateList.this::turnPicked);
                    }
                } else if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    Ui.runSafe(table.table, GateList.this::edit);
                }
            }
        });
    }

    ClusterMenu ruleMenu() {
        ClusterMenu m = ClusterMenu.popup();
        List<ActionPolicy> l = picks();
        if (l.isEmpty()) {
            return m.head("Chưa chọn luật nào", "");
        }
        boolean on = l.stream().allMatch(ActionPolicy::enabled);
        m.head(l.size() == 1 ? Text.cut(l.get(0).name(), 60) : l.size() + " luật", l.size() == 1 ? "luật " + number(engine, l.get(0).id()) : "đang chọn");
        m.cluster(Theme.Cluster.ARRANGE);
        if (l.size() == 1) {
            m.item("Sửa luật...", Icons::edit, "Enter", this::edit);
        }
        m.item(on ? "Tắt" : "Bật", Icons::sliders, "Space", () -> turn(l, !on));
        m.item("Nhân bản", Icons::document, this::copy);
        m.item("Đưa lên", Icons::arrowUp, "Alt+Lên", () -> move(-1));
        m.item("Đưa xuống", Icons::arrowDown, "Alt+Xuống", () -> move(1));
        m.item("Đưa lên đầu", Icons::arrowUp, () -> put(l.stream().map(ActionPolicy::id).toList(), rules(engine).get(0).id()));
        m.cluster(Theme.Cluster.DANGER);
        m.item(l.size() == 1 ? "Xóa luật" : "Xóa " + l.size() + " luật", Icons::trash, "Delete", this::remove);
        return m;
    }

    ClusterMenu menu() {
        ClusterMenu m = ClusterMenu.popup();
        ActionPolicyLedger rules = engine.actionPolicyLedger();
        int n = rules(engine).size();
        m.cluster(Theme.Cluster.VIEW);
        ClusterMenu ready = m.sub("Thêm mẫu có sẵn", Icons::strategyShield);
        for (ActionPolicyLedger.Preset p : ActionPolicyLedger.Preset.values()) {
            ready.item(p.label, Icons::plus, () -> {
                String[] id = new String[1];
                change("thêm mẫu \"" + p.label + "\"", r -> id[0] = r.applyPreset(p).id());
                pick(id[0]);
            });
        }
        List<ActionPolicyLedger.DeletedEntry> bin = rules.trash();
        if (bin.isEmpty()) {
            m.off("Lấy lại luật đã xóa", Icons::undo, "chưa xóa luật nào");
        } else {
            ClusterMenu gone = m.sub("Lấy lại luật đã xóa", Icons::undo);
            bin.stream().limit(10).forEach(d -> gone.item(Text.cut(d.policy().name(), 60), Icons::undo, ActionPolicy.formatTimestamp(d.deletedAt()), () -> {
                change("lấy lại " + some(List.of(d.policy())), r -> r.restoreFromTrash(d.policy().id()));
                pick(d.policy().id());
            }));
            if (bin.size() > 1) {
                gone.item("Lấy lại cả " + bin.size() + " luật", Icons::undo, () -> change("lấy lại " + bin.size() + " luật",
                        r -> bin.forEach(d -> r.restoreFromTrash(d.policy().id()))));
            }
        }
        m.cluster(Theme.Cluster.MINOR);
        m.item("Nhập luật từ file...", Icons::download, this::load);
        if (n > 0) {
            List<ActionPolicy> l = picks();
            m.item(l.isEmpty() ? "Xuất luật ra file..." : "Xuất " + l.size() + " luật đang chọn ra file...", Icons::export, this::save);
            m.item("Đếm lại số lần khớp", Icons::refresh, () -> {
                rules.resetAllHitCounts();
                engine.saveActionPolicies();
                fill();
            });
            m.cluster(Theme.Cluster.DANGER);
            m.item("Xóa cả " + n + " luật riêng", Icons::trash, () -> change("xóa cả " + n + " luật riêng",
                    r -> r.bulkDelete(rules(engine).stream().map(ActionPolicy::id).toList(), "Xóa ở Cài đặt")));
        }
        return m;
    }

    // ------------------------------------------------------------------ files
    private void save() {
        List<String> ids = picks().stream().map(ActionPolicy::id).toList();
        File f = ui.save("luat-chan.json", "Luật chặn (*.json)", "json");
        if (f != null) {
            byte[] out = engine.actionPolicyLedger().exportJson(ids).getBytes(StandardCharsets.UTF_8);
            ui.put(f, () -> out, (ids.isEmpty() ? "mọi" : String.valueOf(ids.size())) + " luật chặn");
        }
    }

    private void load() {
        JFileChooser fc = Ask.fileChooser();
        fc.setFileFilter(new FileNameExtensionFilter("Luật chặn (*.json)", "json"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File f = fc.getSelectedFile();
        ui.background("dialog-rules", () -> f.length() > 20_000_000 ? "" : Files.readString(f.toPath(), StandardCharsets.UTF_8), json -> {
            List<ActionPolicy> got = ActionPolicy.listFromJson(json);
            if (got.isEmpty()) {
                ui.error("File " + f.getName() + " không có luật chặn nào. Cần file do nút Xuất luật ra file tạo.");
                return;
            }
            int here = rules(engine).size();
            int how = here == 0 ? 0 : Ask.showOptionDialog(Ui.ownerWindow(this), "File có " + got.size() + " luật, ở đây đang có " + here + " luật.\nCả hai cách đều hoàn tác được.",
                    "Nhập luật từ file", JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE, null, new String[] {"Thêm vào", "Thay hết", "Hủy"}, "Thêm vào");
            if (how == 0 || how == 1) {
                take(got, how == 1);
            }
        });
    }

    /** Rules from a file: beside those that are here (the general setting stays), or in their place. */
    void take(List<ActionPolicy> got, boolean instead) {
        change("nhập " + got.size() + " luật từ file", r -> {
            List<ActionPolicy> now = new ArrayList<>(r.all());
            boolean main = instead && got.stream().anyMatch(p -> ProxyGate.ID.equals(p.id()));
            if (instead) {
                r.bulkDelete(rules(engine).stream().map(ActionPolicy::id).toList(), "Thay bằng luật từ file");
                now = new ArrayList<>(r.all());
            }
            List<ActionPolicy> next = now;
            for (ActionPolicy p : got) {
                if (ProxyGate.ID.equals(p.id()) && !main) {
                    continue;
                }
                int at = next.stream().map(ActionPolicy::id).toList().indexOf(p.id());
                if (at >= 0) {
                    next.set(at, p);
                } else {
                    next.add(p);
                }
            }
            r.put(next);
        });
    }
}
