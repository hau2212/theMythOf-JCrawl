package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;

import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.23: the buttons of one of the three views of the Thu thập page. They stand in the {@link TopBar}, always at the same places: "Gửi N mục"
 * (the one filled button: it is the one that really sends to the site) in the line that is always there, "Thao tác" and the tools in the row that
 * opens. A view in a window of its own has them there once more.
 */
final class PageTools {
    private static final String NONE = "Gửi mục chọn";
    final BarButton send = sender(), more = new BarButton("Thao tác");
    final List<BarButton> tools = new ArrayList<>();
    private final MainPanel ui;
    private final Supplier<JPopupMenu> menu;
    /** Those in the window of the view, null = it has none. */
    private BarButton send2, more2;
    /** Where the user opened the list. */
    private BarButton last = more;

    PageTools(MainPanel ui, Runnable send, String tip, Supplier<JPopupMenu> menu) {
        this.ui = ui;
        this.menu = menu;
        this.send.setToolTipText(tip);
        this.send.addActionListener(Ui.safe(e -> send.run()));
        more.setToolTipText("Mọi việc khác với mục đang chọn");
        lists(more);
    }

    private static BarButton sender() {
        return new BarButton(NONE).look(BarButton.Look.SOLID, t -> t.send).glyph(Icons::send).steady(NONE);
    }

    private void lists(BarButton b) {
        b.addActionListener(e -> last = b);
        b.opens(menu);
    }

    PageTools with(BarButton... bs) {
        tools.addAll(List.of(bs));
        return this;
    }

    static BarButton tool(BiFunction<Color, Integer, Icon> glyph, String name, String tip, Runnable run) {
        BarButton b = BarButton.icon(glyph, name);
        b.setToolTipText(name + ": " + tip);
        b.addActionListener(Ui.safe(e -> run.run()));
        return b;
    }

    /** How many requests the button would send now; the user sees the number before pressing. */
    void count(int n) {
        String s = n > 0 ? "Gửi " + n + " mục" : NONE;
        send.setText(s);
        if (send2 != null) {
            send2.setText(s);
        }
    }

    /** There is no room for the tools that have words: they are lines of the list then. */
    boolean folded() {
        return ui.top.full.folded("tools");
    }

    /** Where something about these buttons opens. */
    Component at() {
        Component at = last.isShowing() ? last : ui.top.at(more);
        return at == null ? more : at;
    }

    /** The row for a window of its own: these buttons again, after {@code first}. */
    JComponent window(Component... first) {
        send2 = sender();
        send2.setText(send.getText());
        send2.setToolTipText(send.getToolTipText());
        send2.addActionListener(e -> send.doClick(0));
        more2 = new BarButton(more.getText());
        more2.setToolTipText(more.getToolTipText());
        lists(more2);
        OneRow row = new OneRow(Theme.BAR_TOP);
        row.left(first).left(LookPanel.button(ui)).right(send2, more2);
        JPanel p = new JPanel(new BorderLayout());
        p.add(ListPage.framed(row, t -> t.surfaceAlt));
        return p;
    }

    void windowClosed() {
        send2 = null;
        more2 = null;
        last = more;
    }
}
