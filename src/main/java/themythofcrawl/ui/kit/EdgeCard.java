package themythofcrawl.ui.kit;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Graphics;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

import themythofcrawl.ui.theme.Theme;

/** V_16.17: one subject of a page: its name and buttons on top, a line, what there is to say below; the colour at the left edge says which it is. */
public final class EdgeCard extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final int EDGE = 4;
    private final transient Function<Theme, Theme.Token> token;
    private final JLabel title = new JLabel();
    private final OneRow head = new OneRow(Theme.BAR_PAGE);
    public final JPanel body = new JPanel(new BorderLayout());

    public EdgeCard(String name, Function<Theme, Theme.Token> token, Component... buttons) {
        super(new BorderLayout());
        this.token = token;
        setOpaque(false);
        title.setText(name);
        head.left(title).right(buttons);
        head.setBorder(BorderFactory.createEmptyBorder(0, 16 + EDGE, 0, Theme.SPACE_3));
        body.setOpaque(false);
        body.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_3, 16 + EDGE, Theme.SPACE_3, Theme.SPACE_3));
        add(head, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
        looks();
    }

    public OneRow head() {
        return head;
    }

    public String title() {
        return title.getText();
    }

    public void name(String s) {
        title.setText(s);
    }

    /** What the card says now. */
    public void put(Component c) {
        body.removeAll();
        body.add(c, BorderLayout.NORTH);
        body.revalidate();
        body.repaint();
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (title != null) {
            looks();
        }
    }

    private void looks() {
        Theme t = Theme.current();
        title.setFont(t.boldFont);
        title.setForeground(t.fg);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Theme t = Theme.current();
        int w = getWidth(), h = getHeight();
        g.setColor(t.surface);
        g.fillRect(0, 0, w, h);
        g.setColor(t.border);
        g.drawRect(0, 0, w - 1, h - 1);
        g.drawLine(0, head.getHeight(), w, head.getHeight());
        g.setColor(token.apply(t).base());
        g.fillRect(0, 0, t.scaled(EDGE), h);
    }
}
