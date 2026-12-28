package themythofcrawl.ui;

import java.util.Arrays;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JComboBox;

import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.Role;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.kit.WrappedText;

/**
 * V_16.21 "Đánh dấu lỗi": what kind, how bad, how sure, with which role, and how to do it again. The same form marks a new bug and changes
 * one. What is typed for an API and not saved is there again when the form is opened for it the next time.
 */
final class BugForm {
    final SidePane.Stack panel = new SidePane.Stack(10);
    final JComboBox<BugMark.Type> type = new ThemedCombo<>(BugMark.Type.values());
    final WrappedText explain = SidePane.text(" ", t -> t.smallFont, t -> t.neutral);
    final SegmentedToggle severity = new SegmentedToggle(Arrays.stream(BugMark.Severity.values()).map(s -> s.label).toArray(String[]::new));
    final SegmentedToggle status = new SegmentedToggle(Arrays.stream(BugMark.Status.values()).map(s -> s.label).toArray(String[]::new));
    final JComboBox<String> role = new ThemedCombo<>();
    final SidePane.Area note = new SidePane.Area(4);
    private final BugMark was;

    BugForm(List<String> roles, BugMark of) {
        was = of;
        type.setSelectedItem(of.type());
        type.addActionListener(Ui.safe(e -> explain()));
        type.getAccessibleContext().setAccessibleName("Loại lỗi");
        severity.setFixedHeight(themythofcrawl.ui.theme.Theme.CONTROL);
        status.setFixedHeight(themythofcrawl.ui.theme.Theme.CONTROL);
        severity.setSelectedIndex(of.severity().ordinal());
        status.setSelectedIndex(of.status().ordinal());
        severity.getAccessibleContext().setAccessibleName("Mức độ");
        status.getAccessibleContext().setAccessibleName("Tình trạng");
        role.addItem("");
        roles.forEach(role::addItem);
        role.setEditable(true);
        role.setSelectedItem(of.role());
        role.getAccessibleContext().setAccessibleName("Vai trò làm lại được lỗi");
        note.setText(of.note());
        note.getAccessibleContext().setAccessibleName("Cách làm lại");
        SidePane.Stack kind = new SidePane.Stack(4);
        kind.add(type);
        kind.add(explain);
        panel.add(SidePane.titled("Loại lỗi", kind));
        panel.add(SidePane.titled("Mức độ", SidePane.row(severity)));
        panel.add(SidePane.titled("Tình trạng", SidePane.row(status)));
        panel.add(SidePane.titled("Vai trò làm lại được lỗi", role));
        panel.add(SidePane.titled("Lỗi là gì, làm lại thế nào", note.box()));
        explain();
    }

    private void explain() {
        BugMark.Type t = (BugMark.Type) type.getSelectedItem();
        explain.setText(t == null ? " " : t.explain + ("-".equals(t.code) ? "" : " (" + t.code.replace(" · ", ", ") + ")"));
    }

    /** As it is typed now. */
    BugMark value() {
        Object r = role.isEditable() ? role.getEditor().getItem() : role.getSelectedItem();
        return was.with((BugMark.Type) type.getSelectedItem(), BugMark.Severity.values()[severity.selectedIndex()], BugMark.Status.values()[status.selectedIndex()],
                r == null ? "" : r.toString(), note.getText());
    }

    boolean changed() {
        return !value().equals(was);
    }

    // ------------------------------------------------------------------ the window
    /** What was typed for a new bug and closed without saving, by API. */
    private static final java.util.Map<ApiGroup, BugMark> DRAFTS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** Marks a new bug on {@code g}; the kind, the role and the note may be known already (from the matrix). */
    static void mark(MainPanel ui, ApiGroup g, BugMark.Type type, String role, String note) {
        if (g == null) {
            Ui.hint(ui.root(), "Chọn một API trước rồi mới đánh dấu lỗi");
            return;
        }
        BugMark kept = DRAFTS.get(g);
        boolean asked = type != null || !Text.blank(role) || !Text.blank(note);
        open(ui, g, kept != null && !asked ? kept : fresh(ui, type, role, note), true);
    }

    static BugMark fresh(MainPanel ui, BugMark.Type type, String role, String note) {
        return BugMark.create(type == null ? BugMark.Type.IDOR : type, BugMark.Severity.HIGH, BugMark.Status.SUSPECT, role, note,
                ui.engine.inventoryCatalog().memberName());
    }

    static void edit(MainPanel ui, ApiGroup g, BugMark b) {
        open(ui, g, b, false);
    }

    private static void open(MainPanel ui, ApiGroup g, BugMark b, boolean fresh) {
        BugForm form = new BugForm(ui.engine.roles().all().stream().map(Role::name).toList(), b);
        DialogFrame f = new DialogFrame(ui, fresh ? "Đánh dấu lỗi" : "Sửa lỗi", Text.apiLabel(g.gid()) + ", " + g.method() + " " + Text.shortPath(g.path(), 90), 640);
        f.fill(form.panel, 0);
        boolean[] saved = {false};
        JButton save = Ui.solidPrimary(fresh ? "Đánh dấu lỗi" : "Lưu", null, () -> {
            saved[0] = true;
            DRAFTS.remove(g);
            save(ui, g, form.value(), fresh);
            f.close();
        });
        Ui.key(form.note, "ctrl ENTER", save::doClick);
        f.onClose(() -> {
            if (fresh && !saved[0] && form.changed()) {
                DRAFTS.put(g, form.value());
            }
        });
        f.right(f.closeButton("Hủy"), save);
        f.show();
    }

    static void save(MainPanel ui, ApiGroup g, BugMark b, boolean fresh) {
        ui.engine.putBug(g, b);
        ui.flash((fresh ? "Đã đánh dấu lỗi: " : "Đã sửa lỗi: ") + words(b));
        ui.bugs.changed();
    }

    static String words(BugMark b) {
        return b.type().label + ", " + b.severity().label.toLowerCase(java.util.Locale.ROOT) + ", " + b.status().label.toLowerCase(java.util.Locale.ROOT);
    }
}
