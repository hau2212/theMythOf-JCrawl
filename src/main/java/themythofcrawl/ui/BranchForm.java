package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import themythofcrawl.app.BranchEdits;
import themythofcrawl.app.Engine;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.NodeTypeCatalog.NodeType;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.kit.PickGrid;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21: a new branch, or one that is there: its name, the branch it is in, its kind. Below it always stands the whole path it will have, and what
 * goes along or is joined. {@link #add} and {@link #edit} put it into a dialog. EDT.
 */
final class BranchForm {
    static final int SHOWN_PATH_CHARS = 64;
    /** The kind follows from the name, "button ..." is a button. */
    static final String BY_NAME = "";

    /** What would be done; {@code problem} != null: nothing can be. {@code from} null = a new branch. */
    record Plan(String from, String to, int below, int apis, boolean joins, int there, String problem) {
        boolean ok() {
            return problem == null;
        }

        /** The branch stays where it is, under the same name. */
        boolean same() {
            return to.equals(from);
        }
    }

    final JTextField name = new JTextField(30);
    final JButton where = Ui.secondaryBtn(" ", t -> Icons.folder(t.muted), this::whereMenu);
    final PickGrid<String> kinds;
    final ModernToggleSwitch target = new ModernToggleSwitch(true);
    final PathBox box = new PathBox(null);
    final JButton go = Ui.solidPrimary("Lưu", null, this::apply);
    private final MainPanel ui;
    private final Engine engine;
    /** The branch that is changed, null = a new one is made. */
    private final String from;
    /** The kind it began with. */
    private final String kindWas;
    /** The branch it will be in, "" = none. */
    private String parent;
    private Plan plan;
    private DialogFrame frame;

    BranchForm(MainPanel ui, String from, String parent) {
        this.ui = ui;
        this.engine = ui.engine;
        this.from = from == null ? null : Hierarchy.normalize(from);
        this.parent = this.from == null ? Text.nz(parent) : above(this.from);
        kindWas = this.from == null ? BY_NAME : Text.nz(engine.explicitNodeTypeId(this.from));
        kinds = new PickGrid<>("Loại nhánh", 176, 34, true, this::kindName, this::drawKind);
        kinds.onPick(k -> told());
        if (this.from != null) {
            name.setText(Hierarchy.leaf(this.from));
            name.selectAll();
        }
        name.getAccessibleContext().setAccessibleName("Tên nhánh");
        where.setHorizontalAlignment(JButton.LEADING);
        where.setName("where");
        where.setLayout(new BorderLayout());
        where.add(new JLabel(Icons.themed(t -> Icons.chevronDown(t.muted, 12))), BorderLayout.EAST);
        Ui.onType(name, this::told);
        target.onChange(on -> told());
        kindsAgain();
        kinds.show(engine.nodeTypes().contains(kindWas) ? kindWas : BY_NAME);
        told();
    }

    /** The branch above, "" when it is one of the uppermost. */
    static String above(String path) {
        return Hierarchy.depth(path) > 1 ? Hierarchy.parent(path) : "";
    }

    // ------------------------------------------------------------------ what it would do
    /** Pure. {@code name} may name several branches, one inside the other: "Giỏ hàng > Thanh toán". */
    static Plan plan(Engine e, String from, String parent, String name) {
        String old = from == null ? null : Hierarchy.normalize(from), said = Text.nz(name).trim();
        boolean blank = said.replace(">", "").isBlank();
        String to = blank ? "" : parent.isEmpty() ? Hierarchy.normalize(said) : Hierarchy.append(parent, said);
        int below = old == null ? 0 : (int) e.knownPaths().stream().filter(p -> Hierarchy.matchesPrefix(p, old) && !Hierarchy.same(p, old)).count();
        int apis = old == null ? 0 : e.groupsUnder(old).size();
        if (blank) {
            return new Plan(old, "", below, apis, false, 0, "Chưa có tên");
        }
        if (old != null && Hierarchy.matchesPrefix(to, old) && !Hierarchy.same(to, old)) {
            return new Plan(old, to, below, apis, false, 0, "Không chuyển được một nhánh vào bên trong chính nó");
        }
        boolean joins = old == null ? e.knownPaths().stream().anyMatch(p -> Hierarchy.same(p, to)) : e.edits().taken(old, to);
        return new Plan(old, to, below, apis, joins, joins ? e.groupsUnder(to).size() : 0, null);
    }

    Plan plan() {
        return plan;
    }

    private void told() {
        if (kinds == null) {
            return;
        }
        plan = plan(engine, from, parent, name.getText());
        where.setText(parent.isEmpty() ? "Nhánh trên cùng, không nằm trong nhánh nào" : shortPath(parent, SHOWN_PATH_CHARS));
        where.setToolTipText(parent.isEmpty() ? null : parent);
        kinds.repaint();                                     // the one that goes by the name
        boolean other = !kinds.picked().equals(kindWas);
        if (!plan.ok()) {
            boolean blank = plan.to().isEmpty();
            box.set(plan.problem(), blank ? "Gõ tên nhánh ở ô trên cùng" : plan.to(), blank ? "" : "Chọn nhánh khác ở ô Nằm trong.", t -> blank ? t.neutral : t.warning, List.of());
        } else if (from == null) {
            List<String> added = added();
            if (added.isEmpty()) {
                box.set("Nhánh này đã có", plan.to(), "Đang có " + plan.there() + " API.", t -> t.info, List.of());
            } else {
                box.set(added.size() == 1 ? "Sẽ tạo nhánh " + Hierarchy.leaf(plan.to()) : "Sẽ tạo " + added.size() + " nhánh, cái sau nằm trong cái trước", plan.to(),
                        target.isOn() ? "Request mới sẽ vào nhánh này." : "", t -> t.info, List.of());
            }
        } else if (plan.joins()) {
            box.set("Đã có nhánh tên này, hai nhánh sẽ gộp làm một", plan.to(), "Nhánh đó đang có " + plan.there() + " API. " + along(), t -> t.warning, List.of());
        } else if (plan.same()) {
            box.set(other ? "Chỉ đổi loại, tên giữ nguyên" : "Chưa đổi gì", plan.to(), along(), t -> t.neutral, List.of());
        } else {
            box.set("Sẽ thành", plan.to(), along(), t -> t.info, List.of());
        }
        go.setText(from == null ? plan.joins() && target.isOn() ? "Đặt làm nhánh đích" : "Tạo nhánh" : plan.joins() ? "Gộp hai nhánh" : "Lưu");
        go.setEnabled(plan.ok() && (from == null ? !plan.joins() || target.isOn() || !kinds.picked().isEmpty() : !plan.same() || other));
    }

    private String along() {
        return plan.below() + plan.apis() == 0 ? "Nhánh này chưa có gì bên trong."
                : "Đi theo: " + (plan.below() > 0 ? plan.below() + " nhánh con, " : "") + plan.apis() + " API.";
    }

    /** The branches that do not exist yet. */
    private List<String> added() {
        var known = engine.knownPaths();
        return Hierarchy.levels(plan.to()).stream().filter(p -> known.stream().noneMatch(k -> Hierarchy.same(k, p))).toList();
    }

    // ------------------------------------------------------------------ where
    private void whereMenu() {
        menu().below(where);
    }

    ClusterMenu menu() {
        ClusterMenu m = ClusterMenu.popup();
        String at = from != null ? from : Hierarchy.normalize(engine.activeBranch().name());
        List<String> near = new ArrayList<>(Hierarchy.levels(at));
        if (from != null) {
            near.remove(near.size() - 1);
        }
        for (int i = near.size() - 1; i >= Math.max(0, near.size() - 5); i--) {
            String b = near.get(i);
            m.pick(Text.cut(Hierarchy.leaf(b), 50), null, Hierarchy.same(b, parent) && !parent.isEmpty(), () -> parent(b)).setToolTipText(b);
        }
        m.pick("Không nằm trong nhánh nào", null, parent.isEmpty(), () -> parent(""));
        m.cluster(Theme.Cluster.VIEW);
        m.item("Nhánh khác...", Icons::search, this::pickParent);
        return m;
    }

    private void pickParent() {
        BranchPicker.Ask ask = new BranchPicker.Ask("Nằm trong nhánh nào", from == null ? "Nhánh mới sẽ nằm trong nhánh được chọn" : "Chuyển " + Text.cut(Hierarchy.leaf(from), 60),
                "Chọn nhánh này");
        ask.start = parent.isEmpty() ? null : parent;
        BranchPicker.open(ui, frame, ask, p -> parent(p.path()));
    }

    void parent(String path) {
        parent = path.isEmpty() ? "" : Hierarchy.normalize(path);
        told();
    }

    // ------------------------------------------------------------------ kinds
    void kindsAgain() {
        List<String> ids = new ArrayList<>(List.of(BY_NAME));
        engine.nodeTypes().all().forEach(k -> ids.add(k.id()));
        kinds.items(ids);
        if (kinds.picked() == null || !ids.contains(kinds.picked())) {
            kinds.show(BY_NAME);
        }
    }

    private NodeType kind(String id) {
        return id.isEmpty() ? engine.nodeTypes().resolveForPath(null, Hierarchy.leaf(name.getText())) : engine.nodeTypes().byId(id);
    }

    private String kindName(String id) {
        return id.isEmpty() ? "Tự nhận theo tên" : engine.nodeTypes().byId(id).label();
    }

    private void drawKind(Graphics2D g, Theme t, String id, Rectangle in, boolean on) {
        Icon icon = Icons.nodeIcon(kind(id), t, 16);
        icon.paintIcon(kinds, g, t.scaled(8), (in.height - icon.getIconHeight()) / 2);
        words(g, kindName(id), t.scaled(8) + icon.getIconWidth() + t.scaled(8), in, on ? t.boldFont : t.baseFont, t);
    }

    /** One line that ends in "..." where the cell does. */
    static void words(Graphics2D g, String s, int x, Rectangle in, java.awt.Font font, Theme t) {
        g.setFont(font);
        g.setColor(t.fg);
        FontMetrics fm = g.getFontMetrics();
        String shown = SwingUtilities.layoutCompoundLabel(fm, s, null, 0, 0, 0, 0, new Rectangle(x, 0, in.width - x - t.scaled(6), in.height), new Rectangle(), new Rectangle(), 0);
        g.drawString(shown, x, (in.height - fm.getHeight()) / 2 + fm.getAscent());
    }

    // ------------------------------------------------------------------ doing it
    void apply() {
        told();
        if (!go.isEnabled()) {
            return;
        }
        if (frame != null) {
            frame.close();
        }
        if (from == null) {
            make();
        } else {
            change();
        }
    }

    private void make() {
        String to = plan.to();
        int n = added().size();
        if (target.isOn()) {
            engine.setDestination(to);
        } else {
            engine.findOrCreateBranch(to, false);
        }
        if (!kinds.picked().isEmpty()) {
            engine.setPathNodeType(to, kinds.picked());
        }
        ui.pickedBranch(to);
        ui.syncHeader();
        ui.tick(true);
        String leaf = Text.cut(Hierarchy.leaf(to), 50);
        ui.flash((n == 0 ? "" : n == 1 ? "Đã tạo nhánh " + leaf + (target.isOn() ? ". " : "") : "Đã tạo " + n + " nhánh" + (target.isOn() ? ". " : ""))
                + (target.isOn() ? "Request mới vào " + leaf : n == 0 ? "Đã đổi loại nhánh " + leaf : ""));
    }

    private void change() {
        String to = plan.to(), kind = kinds.picked(), leaf = Text.cut(Hierarchy.leaf(to), 50);
        BranchEdits.Done d = plan.same() ? null : engine.edits().rename(from, to);
        if (d != null) {
            ui.branchRenamed(from, to);
        }
        boolean other = !kind.equals(kindWas);
        String had = engine.explicitNodeTypeId(to);
        if (other) {
            engine.setPathNodeType(to, kind);
        }
        ui.syncHeader();
        ui.tick(true);
        String said = d == null ? "Đã đổi loại nhánh " + leaf + " thành " + engine.nodeTypeOf(to).label()
                : d.merged ? "Đã gộp vào nhánh " + leaf
                : Hierarchy.same(above(from), above(to)) ? "Đã đổi tên nhánh thành " + leaf : "Đã chuyển nhánh " + leaf + " sang chỗ mới";
        ui.undoable(said, () -> {
            if (other && Objects.equals(Text.nz(engine.explicitNodeTypeId(to)), kind)) {
                engine.setPathNodeType(to, had);
            }
            if (d != null) {
                engine.edits().undo(d);
                if (!d.merged) {
                    ui.branchRenamed(to, from);
                }
            }
            ui.syncHeader();
            ui.tick(true);
            ui.flash(d == null ? "Đã trả lại loại cũ" : "Đã trả lại nhánh " + Text.cut(Hierarchy.leaf(from), 50));
        });
    }

    // ------------------------------------------------------------------ the dialogs
    /** A new branch inside {@code parent}, "" = one of the uppermost. */
    static void add(MainPanel ui, String parent) {
        BranchForm f = new BranchForm(ui, null, parent);
        f.open("Thêm nhánh", "Đặt tên, chọn chỗ nằm và loại của nhánh mới.");
    }

    /** @param kind start at the kind instead of the name */
    static void edit(MainPanel ui, String path, boolean kind) {
        BranchForm f = new BranchForm(ui, path, null);
        f.open("Sửa nhánh", "Tên, chỗ nằm và loại. Nhánh con và API bên trong đi theo.");
        if (kind) {
            f.frame.begin(f.kinds);
        }
        f.frame.show();
    }

    private void open(String title, String about) {
        frame = new DialogFrame(ui, title, about, 640);
        frame.field("Tên nhánh", name, "Nhiều cấp một lần: gõ dấu > giữa các tên, ví dụ Giỏ hàng > Thanh toán.");
        frame.field("Nằm trong", wide(where), "");
        frame.field("Loại", kinds, "");
        if (from == null) {
            JPanel p = Ui.flow(FlowLayout.LEFT, target, Ui.muted("Đặt làm nhánh đích, request mới sẽ vào đây"));
            p.setOpaque(false);
            p.setBorder(BorderFactory.createEmptyBorder(0, -9, 0, 0));
            target.getAccessibleContext().setAccessibleName("Đặt làm nhánh đích");
            frame.add(p);
        }
        frame.add(box, 0);
        frame.left(Ui.secondaryBtn("Sửa các loại...", t -> Icons.sliders(t.fg), () -> KindsForm.open(ui, frame, () -> {
            kindsAgain();
            told();
        })));
        frame.right(frame.closeButton("Hủy"), go);
        if (from == null) {
            frame.show();
        }
    }

    private static JButton wide(JButton b) {
        Ui.sized(b, d -> new Dimension(10, Theme.current().scaled(Theme.CONTROL)));
        return b;
    }

    /** Long paths keep their first and their last branches: "Toppage > ... > menu > nút". */
    static String shortPath(String path, int max) {
        String p = Text.nz(path);
        if (p.length() <= max) {
            return p;
        }
        List<String> parts = Hierarchy.split(p);
        if (parts.size() > 2) {
            for (int keep = parts.size() - 1; keep >= 1; keep--) {
                String tail = Hierarchy.join(parts.subList(parts.size() - keep, parts.size()));
                String s = parts.get(0) + Hierarchy.SEP + "..." + Hierarchy.SEP + tail;
                if (s.length() <= max) {
                    return s;
                }
            }
        }
        return p.substring(0, Math.max(1, max - 3)) + "...";
    }
}
