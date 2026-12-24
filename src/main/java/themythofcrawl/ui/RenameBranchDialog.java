package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.KeyEvent;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.ui.theme.Theme;

/**
 * V_12.8 "Đổi tên nhánh": a fixed-width dialog that edits only the last name of the branch. The parent path is a
 * short breadcrumb (full path on hover), the effect is previewed (how many sub-branches and APIs follow), and the
 * whole path is only edited when "Sửa cả đường dẫn" is ticked. A branch with hundreds of children no longer makes
 * the dialog as wide as its longest path.
 */
final class RenameBranchDialog {
    /** Longest text shown for a path before its middle is shortened. */
    static final int SHOWN_PATH_CHARS = 64;

    private RenameBranchDialog() {
    }

    /** What a rename would do; {@code problem} != null means it cannot be applied. */
    record Plan(String oldPath, String parent, String oldLeaf, String newPath, int subBranches, int apis,
                boolean mergesIntoExisting, String problem) {
        boolean ok() {
            return problem == null;
        }
    }

    /** Pure: the plan for renaming {@code oldPath} to {@code leafInput} (or to {@code fullInput} in full mode). */
    static Plan plan(Engine engine, String oldPath, String leafInput, String fullInput, boolean fullMode) {
        String old = Hierarchy.normalize(oldPath);
        String parent = Hierarchy.depth(old) > 1 ? Hierarchy.parent(old) : "";
        String oldLeaf = Hierarchy.leaf(old);
        int sub = 0;
        boolean exists = false;
        String newPath;
        String problem = null;
        if (fullMode) {
            newPath = Hierarchy.normalize(Text.nz(fullInput));
        } else {
            String leaf = Text.nz(leafInput).trim();
            if (leaf.contains(">")) {
                problem = "Tên không được có dấu '>'. Muốn chuyển sang nhánh khác: tích \"Sửa cả đường dẫn\".";
            }
            newPath = leaf.isEmpty() ? "" : parent.isEmpty() ? Hierarchy.normalize(leaf) : Hierarchy.append(parent, leaf);
        }
        for (String p : engine.knownPaths()) {
            if (Hierarchy.matchesPrefix(p, old) && !Hierarchy.same(p, old)) {
                sub++;
            }
            if (!newPath.isEmpty() && Hierarchy.same(p, newPath) && !Hierarchy.same(newPath, old)) {
                exists = true;
            }
        }
        int apis = engine.groupsUnder(old).size();
        if (problem == null) {
            if (newPath.isBlank()) {
                problem = "Nhập tên mới.";
            } else if (newPath.equals(old)) {
                problem = "Tên chưa đổi.";
            } else if (Hierarchy.matchesPrefix(newPath, old) && !Hierarchy.same(newPath, old)) {
                problem = "Không thể chuyển nhánh vào bên trong chính nó.";
            }
        }
        return new Plan(old, parent, oldLeaf, newPath, sub, apis, exists, problem);
    }

    /** Long hierarchy paths keep their first level and their last levels: "Toppage > ... > menu > nút". */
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

    /** Opens the dialog; returns the new path when the user confirmed, else null. Applies nothing itself. */
    static String ask(MainPanel ui, String prefix) {
        Theme th = Theme.current();
        String old = Hierarchy.normalize(prefix);
        JDialog dlg = new JDialog(Ui.ownerWindow(ui.root()), "Đổi tên nhánh", java.awt.Dialog.ModalityType.APPLICATION_MODAL);
        JPanel root = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        root.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_3, Theme.SPACE_2, Theme.SPACE_3));
        root.add(Ui.dialogHeader("Đổi tên nhánh", "Chỉ sửa tên của mục này; các nhánh con và API bên trong đi theo."),
                BorderLayout.NORTH);

        Plan first = plan(ui.engine, old, Hierarchy.leaf(old), old, false);
        JLabel where = Ui.muted(first.parent().isEmpty() ? "(cấp đầu)" : shortPath(first.parent(), SHOWN_PATH_CHARS));
        where.setToolTipText(first.parent().isEmpty() ? null : first.parent());
        JTextField leaf = new JTextField(Hierarchy.leaf(old), 28);
        JCheckBox fullBox = new JCheckBox("Sửa cả đường dẫn (chuyển sang nhánh cha khác)");
        JTextField full = new JTextField(old, 28);
        full.setVisible(false);
        JLabel impact = Ui.muted(" ");
        JLabel result = Ui.bold(" ");
        JLabel problem = new JLabel(" ");
        problem.setForeground(th.warning.text());
        for (JComponent c : new JComponent[] {leaf, full}) {
            // the field scrolls inside a fixed width instead of widening the dialog
            c.setPreferredSize(new Dimension(th.scaled(360), th.scaled(26)));
            c.setMinimumSize(new Dimension(th.scaled(200), th.scaled(26)));
        }

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(3, 0, 3, Theme.SPACE_2);
        g.anchor = GridBagConstraints.WEST;
        g.gridx = 0;
        g.gridy = 0;
        form.add(Ui.muted("Nằm trong:"), g);
        g.gridx = 1;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        form.add(where, g);
        g.gridx = 0;
        g.gridy = 1;
        g.weightx = 0;
        g.fill = GridBagConstraints.NONE;
        form.add(Ui.bold("Tên mới:"), g);
        g.gridx = 1;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        form.add(leaf, g);
        g.gridy = 2;
        form.add(fullBox, g);
        g.gridy = 3;
        form.add(full, g);
        g.gridx = 0;
        g.gridy = 4;
        g.gridwidth = 2;
        form.add(result, g);
        g.gridy = 5;
        form.add(impact, g);
        g.gridy = 6;
        form.add(problem, g);
        root.add(form, BorderLayout.CENTER);

        String[] chosen = new String[1];
        JButton okBtn = Ui.accent("Đổi tên", t -> Icons.check(t.accent.onSolid()), t -> t.accent, () -> { });
        Plan[] current = {first};
        Runnable refresh = () -> {
            Plan p = plan(ui.engine, old, leaf.getText(), full.getText(), fullBox.isSelected());
            current[0] = p;
            String np = p.newPath().isBlank() ? "..." : p.newPath();
            result.setText("Thành: " + shortPath(np, SHOWN_PATH_CHARS));
            result.setToolTipText(np);
            impact.setText("Đi theo: " + p.subBranches() + " nhánh con · " + p.apis() + " API"
                    + (p.mergesIntoExisting() ? " · gộp vào nhánh đã có cùng tên" : ""));
            problem.setText(p.ok() ? " " : p.problem());
            okBtn.setEnabled(p.ok());
        };
        DocumentListener dl = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                refresh.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                refresh.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                refresh.run();
            }
        };
        leaf.getDocument().addDocumentListener(dl);
        full.getDocument().addDocumentListener(dl);
        fullBox.addActionListener(Ui.safe(e -> {
            boolean on = fullBox.isSelected();
            if (on) {
                Plan p = current[0];
                full.setText(p.newPath().isBlank() ? old : p.newPath());
            }
            full.setVisible(on);
            leaf.setEnabled(!on);
            refresh.run();
            dlg.pack();
            (on ? full : leaf).requestFocusInWindow();
        }));
        Runnable confirm = () -> {
            Plan p = current[0];
            if (p.ok()) {
                chosen[0] = p.newPath();
                dlg.dispose();
            } else {
                Ui.hint(problem, p.problem());
            }
        };
        okBtn.addActionListener(Ui.safe(e -> confirm.run()));
        leaf.addActionListener(Ui.safe(e -> confirm.run()));
        full.addActionListener(Ui.safe(e -> confirm.run()));
        root.add(Ui.flow(FlowLayout.RIGHT, Ui.secondaryBtn("Hủy", null, dlg::dispose), okBtn), BorderLayout.SOUTH);
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        root.getActionMap().put("close", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                dlg.dispose();
            }
        });
        refresh.run();

        dlg.setContentPane(root);
        dlg.pack();
        // fixed width: never as wide as the longest path of the branch
        dlg.setSize(new Dimension(th.scaled(560), dlg.getHeight()));
        dlg.setResizable(true);
        dlg.setLocationRelativeTo(ui.root());
        leaf.selectAll();
        leaf.requestFocusInWindow();
        WindowHabits.show(dlg, null);
        return chosen[0];
    }
}
