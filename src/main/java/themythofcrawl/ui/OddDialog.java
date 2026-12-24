package themythofcrawl.ui;

import java.awt.FlowLayout;
import java.awt.Font;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JRadioButton;

import themythofcrawl.project.ProjectData;
import themythofcrawl.project.Saved;
import themythofcrawl.project.SyncRecord;
import themythofcrawl.ui.theme.Theme;

/** V_16.17 "Hai người ghi khác nhau": each place with what the two wrote, the one in use chosen; what is chosen here counts for everyone. */
final class OddDialog {
    /** So many places are shown at a time; the rest comes when these are settled. */
    static final int MOST = 30;

    final DialogFrame frame;
    final Map<Saved.Odd, JRadioButton> second = new LinkedHashMap<>();
    final JButton go;
    private final MainPanel ui;

    static void open(MainPanel ui) {
        if (!ui.project.ready()) {
            return;
        }
        ui.background("odd", ui.project::data, d -> {
            List<Saved.Odd> l = d == null ? List.of() : Saved.odd(d, ui.project.store().records());
            if (l.isEmpty()) {
                ui.flash("Không còn chỗ nào hai người ghi khác nhau");
            } else {
                new OddDialog(ui, d, l).frame.show();
            }
        });
    }

    OddDialog(MainPanel ui, ProjectData d, List<Saved.Odd> all) {
        this.ui = ui;
        boolean can = ui.project.canManage();
        List<Saved.Odd> l = all.subList(0, Math.min(MOST, all.size()));
        frame = new DialogFrame(ui, "Hai người ghi khác nhau", all.size() + " chỗ. Chọn bên nào thì cả nhóm dùng bên đó.", 720);
        if (!can) {
            frame.add(DialogFrame.note("Chỉ PIC và PIC phụ chọn được. Bạn xem để biết hai bên ghi gì.", t -> t.warning));
        }
        for (Saved.Odd o : l) {
            frame.add(place(o, d, can), Theme.SPACE_2);
        }
        if (all.size() > l.size()) {
            frame.add(Ui.muted("Còn " + (all.size() - l.size()) + " chỗ nữa, hiện ra sau khi chọn xong các chỗ này."));
        }
        go = Ui.solidPrimary("Giữ như đã chọn", t -> Icons.check(t.accent.onSolid()), this::keep);
        go.setEnabled(can);
        JButton close = frame.closeButton("Để sau");
        frame.right(close, go);
        if (!can) {
            frame.enter(close);
        }
    }

    private javax.swing.JComponent place(Saved.Odd o, ProjectData d, boolean can) {
        SidePane.Stack s = new SidePane.Stack();
        s.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_1, 0, Theme.SPACE_2, 0));
        s.add(SidePane.text(Saved.kind(o.type()) + " của " + Saved.about(o.target(), o.account(), d), t -> t.boldFont, null));
        s.add(Box.createVerticalStrut(Theme.SPACE_1));
        JRadioButton a = side(o.first(), can), b = side(o.second(), can);
        ButtonGroup g = new ButtonGroup();
        g.add(a);
        g.add(b);
        (o.first().inUse() ? a : b).setSelected(true);
        s.add(line(a, o.first()));
        s.add(line(b, o.second()));
        second.put(o, b);
        return s;
    }

    private static JRadioButton side(Saved.Side x, boolean can) {
        JRadioButton r = new JRadioButton((x.by().isEmpty() ? "Không rõ ai" : x.by()) + ": " + themythofcrawl.core.Text.shortPath(x.says(), 80));
        r.setFont(Theme.current().baseFont.deriveFont(Font.PLAIN));
        r.setToolTipText(x.says().length() > 80 ? x.says() : null);
        r.setEnabled(can);
        r.setOpaque(false);
        return r;
    }

    private static javax.swing.JPanel line(JRadioButton r, Saved.Side x) {
        JLabel now = Ui.muted("đang dùng");
        now.setVisible(x.inUse());
        return Ui.flow(FlowLayout.LEFT, r, now);
    }

    private void keep() {
        List<SyncRecord> now = new ArrayList<>();
        Map<String, SyncRecord> have = ui.project.store().records();
        SyncRecord project = null;
        for (Map.Entry<Saved.Odd, JRadioButton> e : second.entrySet()) {
            Saved.Odd o = e.getKey();
            for (SyncRecord r : Saved.settle(o, e.getValue().isSelected() ? o.second() : o.first(), have, ui.project.me())) {
                if (r.type().equals(SyncRecord.PROJECT)) {
                    project = r;
                } else {
                    now.add(r);
                }
            }
        }
        SavesDialog.put(ui, now, project, "Đã chọn xong " + second.size() + " chỗ ghi khác nhau");
        frame.close();
    }
}
