package themythofcrawl.ui;

import java.awt.BorderLayout;

import javax.swing.JPanel;

import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.theme.Theme;

/** The path of an API with the parts that change from call to call marked, in one line. */
final class ApiPathLine extends JPanel implements OneRow.Elastic {
    private static final long serialVersionUID = 1L;
    private final transient MainPanel ui;
    private final MarkField.Line line = new MarkField.Line();
    private transient ApiGroup api;
    private int turn;

    ApiPathLine(MainPanel ui) {
        super(new BorderLayout());
        this.ui = ui;
        setOpaque(false);
        line.setOpaque(false);
        add(line);
    }

    /** Null = none. EDT. */
    void show(ApiGroup g) {
        if (g != api) {
            line.template(g == null ? "" : Text.stripQuery(g.path()));
            line.setToolTipText(null);
        }
        api = g;
        changed();
    }

    String text() {
        return line.text();
    }

    /** Which part of the path changes. Asked for on another thread: it waits while lines are put together. */
    void changed() {
        ApiGroup g = api;
        int mine = ++turn;
        if (g == null) {
            return;
        }
        Thread t = new Thread(() -> {
            String now = ui.engine.sameApi().template(g);
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (mine == turn) {
                    line.template(now);
                    line.setToolTipText(now.contains("{") ? now + "\nPhần tô tím là phần thay đổi: mọi giá trị ở đó là cùng một API" : now);
                    revalidate();
                }
            });
        }, "JCrawl-template");
        t.setDaemon(true);
        t.start();
    }

    @Override
    public int leastWidth() {
        return Theme.current().scaled(120);
    }

    @Override
    public int bestWidth() {
        return line.getPreferredSize().width + Theme.current().scaled(8);
    }
}
