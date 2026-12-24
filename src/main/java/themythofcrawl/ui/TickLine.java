package themythofcrawl.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.LayoutManager;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import javax.swing.JCheckBox;
import javax.swing.JPanel;

import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.theme.Theme;

/** V_16.18: names to tick, in one line whatever their number: those that do not fit stand in a list at the end. EDT. */
final class TickLine extends JPanel {
    private static final long serialVersionUID = 1L;

    record Item(String id, String name, String hint, boolean on) {
    }

    private final transient BiConsumer<String, Boolean> flip;
    private final transient Map<String, JCheckBox> boxes = new LinkedHashMap<>();
    private final transient List<Component> after = new ArrayList<>();
    private transient List<Item> items = List.of();
    /** How many of them stand in the line. */
    private int here;
    final BarButton rest = new BarButton("");

    /** @param after stands behind them */
    TickLine(BiConsumer<String, Boolean> flip, Component... after) {
        this.flip = flip;
        this.after.addAll(List.of(after));
        setOpaque(false);
        setLayout(new Lay());
        rest.opens(() -> {
            ClusterMenu m = ClusterMenu.popup();
            for (Item i : items.subList(Math.min(here, items.size()), items.size())) {
                m.check(BarButton.clip(i.name, getFontMetrics(Theme.current().baseFont), Theme.current().scaled(360)), null, i.on, v -> flip.accept(i.id, v));
            }
            return m.menu();
        });
        rest.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        add(rest);
        for (Component c : after) {
            add(c);
        }
    }

    void show(List<Item> now) {
        if (now.equals(items)) {
            items.forEach(i -> boxes.get(i.id).setSelected(i.on));           // a tick that was not taken goes back
            return;
        }
        boolean same = now.stream().map(Item::id).toList().equals(items.stream().map(Item::id).toList()) && now.stream().map(Item::name).toList().equals(items.stream().map(Item::name).toList());
        items = List.copyOf(now);
        if (!same) {
            boxes.values().forEach(this::remove);
            boxes.clear();
            for (Item i : items) {
                JCheckBox b = new JCheckBox(BarButton.clip(i.name, getFontMetrics(Theme.current().baseFont), Theme.current().scaled(220)));
                b.setOpaque(false);
                b.getAccessibleContext().setAccessibleName(i.name);
                b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
                b.addActionListener(Ui.safe(e -> flip.accept(i.id, b.isSelected())));
                boxes.put(i.id, b);
                add(b);
            }
        }
        for (Item i : items) {
            JCheckBox b = boxes.get(i.id);
            b.setSelected(i.on);
            b.setToolTipText(i.hint.isEmpty() ? null : i.hint);
            b.setEnabled(isEnabled());
        }
        revalidate();
        repaint();
    }

    @Override
    public void setEnabled(boolean on) {
        super.setEnabled(on);
        boxes.values().forEach(b -> b.setEnabled(on));
        rest.setEnabled(on);
        after.forEach(c -> c.setEnabled(on));
    }

    /** The box of one of them, null = it is in the list at the end. */
    JCheckBox box(String id) {
        JCheckBox b = boxes.get(id);
        return b != null && b.isVisible() ? b : null;
    }

    List<Item> items() {
        return items;
    }

    private final class Lay implements LayoutManager {
        private int gap() {
            return Theme.current().scaled(Theme.SPACE_4);
        }

        private int tail() {
            int w = 0;
            for (Component c : after) {
                w += c.isVisible() ? c.getPreferredSize().width + gap() : 0;
            }
            return w;
        }

        @Override
        public void layoutContainer(Container p) {
            int room = p.getWidth() - tail(), all = 0;
            List<JCheckBox> l = new ArrayList<>(boxes.values());
            for (JCheckBox b : l) {
                all += b.getPreferredSize().width + gap();
            }
            here = l.size();
            if (all - gap() > room) {
                rest.setText("Thêm " + l.size());                // the widest it can get
                room -= rest.getPreferredSize().width;
                int w = 0;
                here = 0;
                for (JCheckBox b : l) {
                    w += b.getPreferredSize().width + gap();
                    if (w > room) {
                        break;
                    }
                    here++;
                }
                long on = items.subList(here, items.size()).stream().filter(Item::on).count();
                rest.setText(here == 0 ? on + "/" + items.size() + " đã chọn" : "Thêm " + (items.size() - here));
                rest.setToolTipText(here == 0 ? null : on + " trong số này đang được chọn");
            }
            int x = 0;
            for (int i = 0; i < l.size(); i++) {
                l.get(i).setVisible(i < here);
                if (i < here) {
                    x += put(l.get(i), x, p);
                }
            }
            rest.setVisible(here < l.size());
            if (rest.isVisible()) {
                x += put(rest, x, p);
            }
            for (Component c : after) {
                if (c.isVisible()) {
                    x += put(c, x, p);
                }
            }
        }

        private int put(Component c, int x, Container p) {
            Dimension d = c.getPreferredSize();
            int h = Math.min(d.height, p.getHeight());
            c.setBounds(x, (p.getHeight() - h) / 2, d.width, h);
            return d.width + gap();
        }

        @Override
        public Dimension preferredLayoutSize(Container p) {
            return new Dimension(tail() + boxes.values().stream().mapToInt(b -> b.getPreferredSize().width + gap()).sum(), Theme.current().scaled(Theme.CONTROL));
        }

        @Override
        public Dimension minimumLayoutSize(Container p) {
            return new Dimension(Theme.current().scaled(200), Theme.current().scaled(Theme.CONTROL));
        }

        @Override
        public void addLayoutComponent(String name, Component c) {
        }

        @Override
        public void removeLayoutComponent(Component c) {
        }
    }
}
