package themythofcrawl.ui;

import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.util.List;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/** V_16.15: where something will be, always the whole path; in another colour when that makes a branch or joins two. EDT. */
final class PathBox extends JPanel {
    private static final long serialVersionUID = 1L;
    private final WrappedText head = new WrappedText("", t -> t.boldFont, t -> t.fg, 400);
    private final WrappedText path = new WrappedText("", t -> t.baseFont, t -> t.fg, 400);
    private final WrappedText note = new WrappedText("", t -> t.smallFont, t -> t.muted, 400);
    private final JPanel same = new JPanel(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_1, 0));
    private final transient Function<String, JButton> chip;
    private transient Function<Theme, Theme.Token> colour = t -> t.info;

    /** @param chip a button that picks a branch of nearly the same name, null = none are shown */
    PathBox(Function<String, JButton> chip) {
        this.chip = chip;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_3 + 4, Theme.SPACE_2, Theme.SPACE_3));
        same.setOpaque(false);
        for (JComponent c : List.of(head, path, note, same)) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            add(c);
        }
        head.setName("head");
        path.setName("path");
        note.setName("note");
    }

    void set(String title, String where, String more, Function<Theme, Theme.Token> colour, List<String> alike) {
        this.colour = colour;
        head.setText(title);
        path.setText(where);
        note.setText(more);
        note.setVisible(!more.isEmpty());
        same.removeAll();
        if (!alike.isEmpty() && chip != null) {
            same.add(new JLabel("Tên gần giống đã có:"));
            alike.stream().limit(3).forEach(b -> same.add(chip.apply(b)));
        }
        same.setVisible(same.getComponentCount() > 0);
        revalidate();
        repaint();
    }

    String title() {
        return head.getText();
    }

    String where() {
        return path.getText();
    }

    String more() {
        return note.getText();
    }

    /** Room for a path of three lines from the start: what is above it does not jump with every branch passed. */
    @Override
    public Dimension getPreferredSize() {
        Dimension d = super.getPreferredSize();
        return new Dimension(d.width, Math.max(d.height, least()));
    }

    int least() {
        return Theme.current().scaled(104);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Theme.Token t = colour.apply(Theme.current());
        g.setColor(t.fill());
        g.fillRect(0, 0, getWidth(), getHeight());
        g.setColor(t.base());
        g.fillRect(0, 0, 4, getHeight());
    }
}
