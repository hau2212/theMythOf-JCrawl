package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.util.List;
import java.util.function.Function;

import javax.swing.JPanel;

import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.theme.Theme;

/** V_16.18: lines above a table that say what is wrong or new, each with what can be done about it. Nothing to say, no room taken. EDT. */
final class Notes extends JPanel {
    private static final long serialVersionUID = 1L;
    static final Function<Theme, Theme.Token> WRONG = t -> t.danger, CARE = t -> t.warning, NEWS = t -> t.info, PLAIN = t -> t.neutral;

    /** @param link "" = there is nothing to do */
    record Note(String text, Function<Theme, Theme.Token> tone, String link, Runnable run) {
    }

    private final SidePane.Stack all = new SidePane.Stack(0);
    private String now = "";

    Notes() {
        super(new BorderLayout());
        setOpaque(false);
        add(all);
    }

    void show(List<Note> l) {
        StringBuilder b = new StringBuilder();
        l.forEach(n -> b.append(n.text).append('\t').append(n.link).append('\n'));
        if (b.toString().equals(now)) {
            return;                                               // its links are the same: where they lead is looked up when they are pressed
        }
        now = b.toString();
        all.removeAll();
        for (Note n : l) {
            JPanel p = new JPanel(new BorderLayout(Theme.SPACE_3, 0));
            p.setOpaque(false);
            p.add(SidePane.text(n.text, t -> t.baseFont, n.tone), BorderLayout.CENTER);
            if (!n.link.isEmpty()) {
                p.add(new LinkButton(n.link, n.run), BorderLayout.EAST);
            }
            all.add(SidePane.bar(p, t -> n.tone.apply(t).fill()));
        }
        revalidate();
        repaint();
    }
}
