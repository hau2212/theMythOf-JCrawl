package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.GridBagLayout;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ExpectedAccess;
import themythofcrawl.core.ExpectedAccess.Rule;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Role;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "Quyền mong đợi": which branch is only for which roles. Every change counts at once and can be taken back; the matrix is worked
 * out again by itself. {@link #open} puts it into a dialog. EDT.
 */
final class ExpectedForm {
    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_2));
    final GroupTable table = new GroupTable("Quyền mong đợi theo nhánh", this::picked);
    final TickLine roles = new TickLine(this::tick);
    final LinkButton remove = new LinkButton("Xóa luật này", this::remove);
    final JButton undo = Ui.secondaryBtn("Hoàn tác", t -> Icons.undo(t.fg), this::undo);
    private final MainPanel ui;
    private final Engine engine;
    private final Consumer<String> say;
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards), low = new JPanel(new BorderLayout(Theme.SPACE_3, Theme.SPACE_1));
    /** The rules before each change, the latest first. */
    private final Deque<List<Rule>> before = new ArrayDeque<>();

    /** {@code say}: a line of the dialog that says what went wrong, "" = nothing. */
    ExpectedForm(MainPanel ui, Consumer<String> say) {
        this.ui = ui;
        this.engine = ui.engine;
        this.say = say;
        table.columns(List.of(new Column("Nhánh", 330, 160, 0), new Column("Chỉ dành cho", 270, 120, 0), new Column("API", 60, 48, 80)));
        JScrollPane s = MainPanel.scroll(table.table);
        s.setBorder(BorderFactory.createEmptyBorder());
        JPanel none = new JPanel(new GridBagLayout());
        none.setOpaque(false);
        none.add(new EmptyState(t -> Icons.sliders(t.muted, 26), "Chưa có luật nào",
                "Khi đó ma trận dựa vào vai trò nào thấy chức năng lúc crawl. Bấm Thêm luật để nói rõ nhánh nào chỉ dành cho ai."));
        middle.add(s, "table");
        middle.add(none, "none");
        middle.setPreferredSize(new Dimension(10, Theme.current().scaled(230)));
        middle.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        low.setOpaque(false);
        low.add(Ui.bold("Chỉ những vai trò này được dùng"), BorderLayout.WEST);
        JPanel right = Ui.flow(java.awt.FlowLayout.RIGHT, remove);
        right.setOpaque(false);
        low.add(right, BorderLayout.EAST);
        low.add(roles, BorderLayout.SOUTH);
        panel.setOpaque(false);
        panel.add(middle, BorderLayout.CENTER);
        panel.add(low, BorderLayout.SOUTH);
        Ui.key(table.table, "DELETE", this::remove);
        for (javax.swing.JComponent c : List.of(table.table, panel)) {
            c.getInputMap(javax.swing.JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(javax.swing.KeyStroke.getKeyStroke("ctrl Z"), "undo");
        }
        panel.getActionMap().put("undo", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                Ui.runSafe(panel, ExpectedForm.this::undo);
            }
        });
        fill();
    }

    // ------------------------------------------------------------------ what is shown
    private ExpectedAccess book() {
        return engine.expectedAccess();
    }

    void fill() {
        Set<String> known = engine.knownPaths().stream().map(Hierarchy::key).collect(Collectors.toSet());
        List<ApiGroup> all = engine.groups();
        List<Rule> rules = book().rules();
        List<Line> out = new ArrayList<>();
        for (Rule r : rules) {
            long n = all.stream().filter(g -> r.equals(book().match(g.branch()))).count();
            boolean there = n > 0 || known.contains(Hierarchy.key(r.branchPrefix()));
            out.add(new Line(id(r), "", List.of(
                    new Cell(r.branchPrefix(), null, GroupTable.Look.PLAIN, there ? "" : "không còn trong cây", null, r.branchPrefix()),
                    Cell.of(names(r)), Cell.of(String.valueOf(n)).by(n)), null));
        }
        table.show(out);
        cards.show(middle, rules.isEmpty() ? "none" : "table");
        low.setVisible(!rules.isEmpty());
        undo.setEnabled(!before.isEmpty());
        picked();
    }

    private static String id(Rule r) {
        return Hierarchy.key(r.branchPrefix());
    }

    /** In the order the roles stand in everywhere else. */
    private String names(Rule r) {
        return String.join(", ", everyone(r).stream().filter(r::allows).toList());
    }

    /** The roles there are, and those only the rule still knows. */
    private Set<String> everyone(Rule r) {
        Set<String> out = engine.roles().all().stream().map(Role::name).collect(Collectors.toCollection(LinkedHashSet::new));
        r.allowedRoles().stream().sorted().forEach(out::add);
        return out;
    }

    Rule current() {
        String id = table.current();
        return id == null ? null : book().rules().stream().filter(r -> id(r).equals(id)).findFirst().orElse(null);
    }

    private void picked() {
        if (low == null) {
            return;
        }
        Rule r = current();
        remove.setEnabled(r != null);
        Set<String> known = engine.roles().all().stream().map(Role::name).collect(Collectors.toSet());
        roles.show(r == null ? List.of() : everyone(r).stream().map(x -> new TickLine.Item(x, x, known.contains(x) ? "" : "Vai trò này không còn", r.allows(x))).toList());
    }

    // ------------------------------------------------------------------ changes
    private void keep() {
        before.push(book().rules());
        say.accept("");
    }

    private void saved() {
        engine.saveExpectedAccess();
        fill();
        ui.matrix.rules();
    }

    private void tick(String role, boolean on) {
        Rule r = current();
        if (r == null) {
            return;
        }
        Set<String> now = new LinkedHashSet<>(r.allowedRoles());
        if (on ? !now.add(role) : !now.remove(role)) {
            return;
        }
        if (now.isEmpty()) {
            say.accept("Cần ít nhất một vai trò. Muốn bỏ luật của nhánh này thì bấm Xóa luật này.");
            picked();
            return;
        }
        keep();
        change(r, new Rule(r.branchPrefix(), now, r.note()));
        saved();
    }

    /** At the same place in the list. */
    private void change(Rule old, Rule now) {
        List<Rule> l = new ArrayList<>(book().rules());
        l.replaceAll(r -> r.equals(old) ? now : r);
        put(l);
    }

    private void put(List<Rule> l) {
        book().clear();
        l.forEach(book()::put);
    }

    /** A new rule for this branch, or the one it has. It begins with the roles that saw something there while crawling. */
    void add(String branch) {
        String path = Hierarchy.normalize(branch);
        Rule has = book().rules().stream().filter(r -> Hierarchy.same(r.branchPrefix(), path)).findFirst().orElse(null);
        if (has == null) {
            List<String> all = engine.roles().all().stream().map(Role::name).toList();
            Set<String> saw = engine.groupsUnder(path).stream().flatMap(g -> g.seenBy().stream()).filter(all::contains).collect(Collectors.toCollection(LinkedHashSet::new));
            keep();
            has = new Rule(path, saw.isEmpty() ? new LinkedHashSet<>(all) : saw, "");
            book().put(has);
            saved();
        }
        table.pick(id(has));
    }

    void remove() {
        Rule r = current();
        if (r != null) {
            keep();
            book().remove(r.branchPrefix());
            saved();
            say.accept("Đã xóa luật của " + Text.cut(Hierarchy.leaf(r.branchPrefix()), 40) + ". Bấm Hoàn tác để lấy lại.");
        }
    }

    void undo() {
        if (!before.isEmpty()) {
            put(before.pop());
            say.accept("");
            saved();
        }
    }

    // ------------------------------------------------------------------ the dialog
    static void open(MainPanel ui) {
        DialogFrame d = new DialogFrame(ui, "Quyền mong đợi", "Nhánh nào chỉ dành cho vai trò nào. Vai trò khác mà vẫn gọi được thì ô đó ghi Vi phạm.", 760);
        ExpectedForm f = new ExpectedForm(ui, s -> d.say(s, null));
        d.fill(f.panel, Theme.SPACE_3);
        d.add(DialogFrame.note("Luật tính cho cả nhánh con, trừ nhánh con có luật riêng. Đổi là lưu ngay, ma trận tự tính lại.", t -> t.info));
        JButton more = Ui.secondaryBtn("Thêm luật...", t -> Icons.plus(t.fg), () -> BranchPicker.open(ui,
                new BranchPicker.Ask("Luật cho nhánh nào", "Luật tính cho nhánh này và mọi nhánh con", "Thêm luật cho nhánh này"), p -> f.add(p.path())));
        JButton close = d.closeButton("Đóng");
        d.left(more, f.undo);
        d.right(close);
        d.show();
    }
}
