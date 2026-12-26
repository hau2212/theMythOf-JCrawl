package themythofcrawl.ui;

import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

import themythofcrawl.core.Text;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.22: a list that stands on a page of the settings, with its name, a sentence, a button that adds one and a menu. As high as its rows: the
 * page scrolls, not the table. The first {@link #SHORT} are shown, the others when they are asked for or looked for. EDT.
 */
abstract class ListLine extends GateLines.Line {
    private static final long serialVersionUID = 1L;
    static final int SHORT = 10;

    final GroupTable table;
    final JLabel title;
    final WrappedText about = new WrappedText("", t -> t.smallFont, t -> t.muted, 400);
    final BarButton add, more;
    final SearchField search;
    final LinkButton rest = new LinkButton("", this::flipAll);
    private final JScrollPane scroll;
    private final transient SettingsPage page;
    private boolean all;
    private transient List<Line> shown = List.of();

    ListLine(SettingsPage page, String name, BarButton add, String moreTip, String seek, List<Column> columns) {
        this.page = page;
        this.add = add;
        table = new GroupTable(name, this::picked).free();
        title = Ui.bold(name);
        more = BarButton.icon(Icons::menu, moreTip);
        search = new SearchField(seek, 14);
        table.columns(columns);
        scroll = MainPanel.scroll(table.table);
        scroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        for (var l : scroll.getMouseWheelListeners()) {                          // the wheel moves the page
            scroll.removeMouseWheelListener(l);
        }
        search.onChange(q -> fill());
        Ui.key(search, "ESCAPE", () -> search.setText(""));
        for (JComponent c : List.of(add, more, rest, search)) {
            c.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }
        for (JComponent c : List.of(title, about, add, more, search, scroll, rest)) {
            add(c);
        }
    }

    // ------------------------------------------------------------------ what is shown
    /** What is looked for is in here. */
    boolean found(String words) {
        String in = Text.fold(words).toLowerCase(Locale.ROOT);
        return Arrays.stream(Text.fold(search.getText()).toLowerCase(Locale.ROOT).trim().split("\\s+")).allMatch(in::contains);
    }

    /**
     * Shows these lines of all the {@code many} there are.
     *
     * @param what  one of them, as in "Hiện cả 20 luật"
     * @param says  what the list is, or how it begins when it is empty
     * @param grey  those that do nothing now
     */
    void show(List<Line> lines, int many, String what, String says, Set<String> grey) {
        boolean plenty = many > SHORT, seeking = !search.getText().isBlank();
        search.setVisible(plenty || seeking);
        rest.setVisible(plenty && !seeking);
        rest.setText(all ? "Chỉ hiện " + SHORT + " " + what + " đầu" : "Hiện cả " + HistoryPane.number(many) + " " + what);
        List<Line> now = !all && !seeking && lines.size() > SHORT ? List.copyOf(lines.subList(0, SHORT)) : lines;
        about.setText(many > 0 && lines.isEmpty() ? "Không có " + what + " nào khớp với chữ đang tìm." : says);
        table.grey(grey::contains);
        scroll.setVisible(!now.isEmpty());
        if (!now.equals(shown)) {
            shown = now;
            table.show(now);
        }
        table.table.repaint();
        page.arrange();
    }

    private void flipAll() {
        all = !all;
        fill();
    }

    /** Shows this one and picks it, whatever is hidden. */
    void pick(String id) {
        if (!table.ids().contains(id)) {
            all = true;
            search.setText("");
            fill();
        }
        if (table.pick(id)) {
            picked();
        }
    }

    /** The page brings the picked row into sight: the table has no scroll of its own. */
    private void picked() {
        int r = table == null ? -1 : table.table.getSelectionModel().getLeadSelectionIndex();
        if (r >= 0 && table.table.isFocusOwner()) {
            Rectangle at = table.table.getCellRect(r, 0, true);
            scrollRectToVisible(SwingUtilities.convertRectangle(table.table, at, this));
        }
    }

    // ------------------------------------------------------------------ where things stand
    @Override
    public JComponent first() {
        return shown.isEmpty() ? add : table.table;
    }

    private int rowsHigh() {
        int h = table.table.getTableHeader().getPreferredSize().height + 2;
        for (int r = 0; r < table.table.getRowCount(); r++) {
            h += table.table.getRowHeight(r);
        }
        return h;
    }

    @Override
    public int high(int width, boolean place) {
        Theme t = Theme.current();
        int pad = t.scaled(Theme.SPACE_4), gap = t.scaled(Theme.SPACE_2), row = t.scaled(Theme.CONTROL), in = width - 2 * pad, y = t.scaled(Theme.SPACE_3);
        Dimension a = add.getPreferredSize(), m = more.getPreferredSize(), s = search.getPreferredSize(), n = title.getPreferredSize();
        int right = pad + in - m.width, left = right - gap - a.width, seek = search.isVisible() ? Math.min(s.width, Math.max(0, left - gap - pad - n.width - gap)) : 0;
        if (place) {
            title.setBounds(pad, y, Math.min(n.width, left - pad), row);
            more.setBounds(right, y, m.width, row);
            add.setBounds(left, y, a.width, row);
            search.setBounds(left - gap - seek, y, seek, row);
        }
        y += row;
        int wh = about.heightAt(Math.min(in, t.scaled(760)));
        if (place) {
            about.setBounds(pad, y, Math.min(in, t.scaled(760)), wh);
        }
        y += wh + gap;
        if (scroll.isVisible()) {
            int h = rowsHigh();
            if (place) {
                scroll.setBounds(pad, y, in, h);
            }
            y += h + t.scaled(Theme.SPACE_1);
        }
        if (rest.isVisible()) {
            Dimension d = rest.getPreferredSize();
            if (place) {
                rest.setBounds(pad - 3, y, Math.min(in, d.width), d.height);
            }
            y += d.height;
        }
        return y + t.scaled(Theme.SPACE_3);
    }
}
