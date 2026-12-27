package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;

import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.15: the second row of the Thu thập page, built the same way for its three views, so nothing moves when the view
 * changes: the view switch first, the view's own tools, and on the right "Gửi N mục chọn" (the one filled button: it is the
 * one that really sends to the site) and "Thao tác".
 */
final class PageRow {
    final OneRow row = new OneRow(Theme.BAR_PAGE);
    final BarButton send = new BarButton("Gửi mục chọn").look(BarButton.Look.SOLID, t -> t.send).glyph(Icons::send);
    final BarButton more = new BarButton("Thao tác");
    final JPanel panel = new JPanel(new BorderLayout()) {
        @Override
        public void updateUI() {
            super.updateUI();
            Theme t = Theme.current();
            setBackground(t.surface);
            setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, t.border));
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(0, getPreferredSize().height);
        }
    };

    PageRow(MainPanel ui, Runnable send, String tip, Supplier<JPopupMenu> menu) {
        this.send.setToolTipText(tip);
        this.send.addActionListener(Ui.safe(e -> send.run()));
        more.setToolTipText("Mọi việc khác với mục đang chọn");
        more.opens(menu);
        row.left(ui.newTreeViewSwitch(), LookPanel.button(ui));
        panel.add(row, BorderLayout.CENTER);
    }

    static BarButton tool(BiFunction<Color, Integer, Icon> glyph, String name, String tip, Runnable run) {
        BarButton b = BarButton.icon(glyph, name);
        b.setToolTipText(name + ": " + tip);
        b.addActionListener(Ui.safe(e -> run.run()));
        return b;
    }

    /** How many requests the button would send now; the user sees the number before pressing. */
    void count(int n) {
        send.setText(n > 0 ? "Gửi " + n + " mục chọn" : "Gửi mục chọn");
    }
}
