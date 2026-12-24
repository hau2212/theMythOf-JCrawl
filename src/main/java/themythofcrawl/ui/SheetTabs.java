package themythofcrawl.ui;

import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.JPanel;

import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/** V_16.18: the sheets of a file beside each other, those that do not fit in a list at the end. The one that is shown is always there. EDT. */
final class SheetTabs extends JPanel implements OneRow.Elastic {
    private static final long serialVersionUID = 1L;
    private static final int LONGEST = 170;

    private final transient Consumer<ExportDesk.Tab> pick;
    private transient List<ExportDesk.Tab> tabs = List.of();
    private transient ExportDesk.Tab on;
    private transient List<ExportDesk.Tab> here = List.of();
    private int fitted = -1;
    private transient SegmentedToggle row;
    final BarButton rest = new BarButton("");

    SheetTabs(Consumer<ExportDesk.Tab> pick) {
        super(new FlowLayout(FlowLayout.LEFT, 0, 0));
        this.pick = pick;
        setOpaque(false);
        rest.opens(() -> {
            ClusterMenu m = ClusterMenu.popup();
            for (ExportDesk.Tab t : tabs) {
                if (!here.contains(t)) {
                    m.item(t.name(), Icons::document, t.rows() + " dòng", () -> pick.accept(t));
                }
            }
            return m.menu();
        });
        rest.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
    }

    void show(List<ExportDesk.Tab> now, ExportDesk.Tab picked) {
        boolean same = now.equals(tabs) && (picked == null ? on == null : picked.same(on));
        tabs = now;
        on = picked;
        if (!same) {
            fitted = -1;
            revalidate();
            repaint();
        }
    }

    /** What stands on the tabs, for a test. */
    List<ExportDesk.Tab> visible() {
        return here;
    }

    private int need(ExportDesk.Tab t, FontMetrics fm) {
        return Math.min(fm.stringWidth(t.name()), Theme.current().scaled(LONGEST)) + 2 * Theme.current().scaled(9) + 2;
    }

    private void fit(int width) {
        if (width == fitted || width <= 0) {
            return;
        }
        fitted = width;
        Theme t = Theme.current();
        FontMetrics fm = getFontMetrics(t.boldFont);
        int more = t.scaled(130), all = 6, room;
        for (ExportDesk.Tab x : tabs) {
            all += need(x, fm);
        }
        List<ExportDesk.Tab> l = new ArrayList<>();
        if (all <= width) {
            l.addAll(tabs);
        } else {
            ExportDesk.Tab picked = tabs.stream().filter(x -> x.same(on)).findFirst().orElse(null);
            room = width - more - 6 - (picked == null ? 0 : need(picked, fm));
            for (ExportDesk.Tab x : tabs) {
                if (x == picked) {
                    l.add(x);
                } else if (room >= need(x, fm)) {
                    room -= need(x, fm);
                    l.add(x);
                } else {
                    room = -1;                                    // the next one, though shorter, would stand in the wrong place
                }
            }
        }
        here = l;
        removeAll();
        if (!l.isEmpty()) {
            row = new SegmentedToggle(l.stream().map(x -> BarButton.clip(x.name(), fm, t.scaled(LONGEST))).toArray(String[]::new)).setFixedHeight(Theme.CONTROL);
            int at = -1;
            for (int i = 0; i < l.size(); i++) {
                row.setOptionTooltip(i, l.get(i).name() + ", " + l.get(i).rows() + " dòng");
                at = l.get(i).same(on) ? i : at;
            }
            row.setSelectedIndex(Math.max(0, at));
            row.onChange(i -> Ui.runSafe(this, () -> pick.accept(l.get(i))));
            add(row);
        }
        if (l.size() < tabs.size()) {
            rest.setText("Thêm " + (tabs.size() - l.size()) + " sheet");
            add(javax.swing.Box.createHorizontalStrut(Theme.SPACE_2));
            add(rest);
        }
    }

    @Override
    public void doLayout() {
        fit(getWidth());
        super.doLayout();
    }

    @Override
    public void updateUI() {
        super.updateUI();
        fitted = -1;
    }

    @Override
    public int leastWidth() {
        return Theme.current().scaled(220);
    }

    @Override
    public int bestWidth() {
        FontMetrics fm = getFontMetrics(Theme.current().boldFont);
        return Math.max(leastWidth(), 8 + tabs.stream().mapToInt(t -> need(t, fm)).sum());
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(bestWidth(), Theme.current().scaled(Theme.CONTROL));
    }
}
