package themythofcrawl.ui;

import java.nio.file.Path;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;

import themythofcrawl.export.ClientFill;
import themythofcrawl.project.AccStatus;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.theme.Theme;

/** V_16.18 (Q1): fills the results into a copy of the client's own file: which columns, every row before it is written, then the copy. EDT. */
final class FillDialog {
    final DialogFrame frame;
    final FillForm form;
    final JButton go;
    private final MainPanel ui;
    private final JLabel count = Ui.muted("");
    private Path again;

    /** With the list of the project when its file is there, else a file is asked for. */
    static void open(MainPanel ui) {
        if (!ui.project.ready()) {
            ui.info("Workspace này chưa nằm trên đĩa.");
            return;
        }
        Path p = FillForm.source(ui.engine.targets());
        p = p == null ? FillForm.pick(ui, null) : p;
        if (p != null) {
            new FillDialog(ui).start(p);
        }
    }

    FillDialog(MainPanel ui) {
        this.ui = ui;
        frame = new DialogFrame(ui, "Điền vào file của khách", "Kết quả vào đúng cột của file khách đưa. File gốc không bị sửa, JCrawl xuất một bản sao.", 960);
        go = Ui.solidPrimary("Xuất bản sao", null, this::write);
        form = new FillForm(ui, this::follow);
        form.words = this::words;
        frame.fill(form.panel, Theme.SPACE_1);
        frame.shrinks();
        frame.beside(count).right(frame.closeButton("Hủy"), go);
        go.setEnabled(false);
    }

    void start(Path p) {
        form.start(p);
        frame.show();
    }

    private void follow() {
        if (form == null || frame.busy()) {
            return;
        }
        String no = form.wrong(), note = form.note();
        frame.say(no.isEmpty() ? note : no, no.isEmpty() ? note.isEmpty() || form.plan == null || !form.ready() ? null : t -> t.warning : t -> t.danger);
        go.setEnabled(form.ready());
        count.setText(form.count());
        if (again != null && form.ready()) {
            again = null;
            frame.say("File của khách vừa được sửa nên JCrawl đã đọc lại. Xem lại rồi xuất.", t -> t.warning);
        }
    }

    private void write() {
        if (!form.ready()) {
            return;
        }
        Path from = form.file.path;
        frame.work("Đang ghi file", form.writing(), to -> {
            if (to == null) {
                again = from;
                form.start(from);
                return;
            }
            frame.close();
            ui.exportPage.done(to.toFile(), to.getFileName().toString());
        });
    }

    /** How each result is said in the file. */
    private void words() {
        if (form.plan == null) {
            return;
        }
        Set<String> allowed = new LinkedHashSet<>();
        form.plan.at().forEach(c -> allowed.addAll(form.look.allowed().getOrDefault(c, List.of())));
        new Words(allowed).frame.show();
    }

    private final class Words {
        final DialogFrame frame;
        final Map<AccStatus, JComboBox<String>> of = new EnumMap<>(AccStatus.class);

        Words(Collection<String> allowed) {
            frame = new DialogFrame(ui, FillDialog.this.frame, "Chữ cho từng kết quả", allowed.isEmpty() ? "Để trống thì ô của kết quả đó không điền gì." : "Cột trong file chỉ nhận: " + String.join(", ", allowed), 520);
            JPanel p = new JPanel(new java.awt.GridBagLayout());
            p.setOpaque(false);
            java.awt.GridBagConstraints g = new java.awt.GridBagConstraints();
            g.fill = java.awt.GridBagConstraints.HORIZONTAL;
            g.gridy = 0;
            for (AccStatus s : AccStatus.values()) {
                JComboBox<String> c = new ThemedCombo<>();
                Set<String> l = new LinkedHashSet<>(allowed);
                l.add(ClientFill.words(form.design.labels()).get(s));
                l.forEach(c::addItem);
                c.setEditable(true);
                c.setPreferredSize(new java.awt.Dimension(200, Theme.current().scaled(Theme.CONTROL)));
                c.setSelectedItem(form.design.words().get(s));
                c.getAccessibleContext().setAccessibleName(s.say);
                of.put(s, c);
                JLabel name = Ui.bold(s.say);
                name.setLabelFor(c);
                g.gridx = 0;
                g.weightx = 0;
                g.insets = new java.awt.Insets(0, 0, Theme.SPACE_2, Theme.SPACE_4);
                p.add(name, g);
                g.gridx = 1;
                g.weightx = 1;
                g.insets = new java.awt.Insets(0, 0, Theme.SPACE_2, 0);
                p.add(c, g);
                g.gridy++;
            }
            frame.add(p);
            frame.left(Ui.secondaryBtn("Về chữ có sẵn", null, () -> of.forEach((s, c) -> c.setSelectedItem(ClientFill.words(form.design.labels()).get(s)))));
            frame.right(frame.closeButton("Hủy"), Ui.solidPrimary("Dùng chữ này", null, this::take));
        }

        private void take() {
            Map<AccStatus, String> m = new EnumMap<>(AccStatus.class);
            of.forEach((s, c) -> m.put(s, String.valueOf(c.getEditor().getItem() == null ? "" : c.getEditor().getItem()).strip()));
            frame.close();
            form.words(m);
        }
    }
}
