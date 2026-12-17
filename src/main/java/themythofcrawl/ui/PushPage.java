package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;

import themythofcrawl.ui.theme.Theme;

/**
 * V_16.12 Dự án > Đẩy lên server: one page for everything that writes to the tracking server by hand. On top, "Tự đẩy
 * đang hỏi" (the old Chờ đẩy lên server page), shown only while Tự đẩy is on or a request is waiting; below, Danh sách
 * đẩy (gathered from Burp history). Both keep their own panels and logic; this class only places them.
 */
final class PushPage {
    final JPanel panel = new JPanel(new BorderLayout());
    private final MainPanel ui;
    private final JPanel queueBox = new JPanel(new BorderLayout(0, 2));
    private final JLabel queueTitle = new JLabel();
    private final JPanel listBox = new JPanel(new BorderLayout(0, 2));
    private final JLabel listTitle = new JLabel();
    private JSplitPane split;
    private boolean queueShown;
    private boolean forceQueue;

    PushPage(MainPanel ui) {
        this.ui = ui;
        queueTitle.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_1, Theme.SPACE_2, 0, Theme.SPACE_2));
        listTitle.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_1, Theme.SPACE_2, 0, Theme.SPACE_2));
        queueBox.add(queueTitle, BorderLayout.NORTH);
        queueBox.add(ui.autoPushQueue.panel, BorderLayout.CENTER);
        queueBox.setMinimumSize(new Dimension(200, 120));
        listBox.add(listTitle, BorderLayout.NORTH);
        listBox.add(ui.pushListPage.panel, BorderLayout.CENTER);
        ui.autoPush.addListener(this::sync);
        ui.pushList.addListener(() -> javax.swing.SwingUtilities.invokeLater(this::sync));
        sync();
    }

    /** True while the "Tự đẩy đang hỏi" part is on the page. */
    boolean queueShown() {
        return queueShown;
    }

    /** Count shown next to the page name: requests in the push list plus requests Tự đẩy is asking about. */
    int count() {
        return ui.pushListPage.count() + ui.autoPushQueue.count();
    }

    /** Makes sure {@code part} is on screen (the queue part may be hidden while Tự đẩy is off and nothing waits). */
    void reveal(Component part) {
        if (part == ui.autoPushQueue.panel && !queueShown) {
            forceQueue = true;
            sync();
        }
    }

    void sync() {
        int waiting = ui.autoPushQueue.count();
        boolean on = ui.autoPush.settings().enabled();
        boolean show = on || waiting > 0 || forceQueue;
        Theme th = Theme.current();
        queueTitle.setText("Tự đẩy đang hỏi" + (waiting > 0 ? " (" + waiting + ")" : "")
                + (on ? "" : ": Tự đẩy đang tắt"));
        queueTitle.setFont(th.smallBoldFont);
        queueTitle.setForeground(th.fg);
        int n = ui.pushListPage.count();
        listTitle.setText("Danh sách đẩy" + (n > 0 ? " (" + n + ")" : "")
                + ": request đã xảy ra, gom từ Burp history (chuột phải > JCrawl: Thêm vào Danh sách đẩy)");
        listTitle.setFont(th.smallBoldFont);
        listTitle.setForeground(th.fg);
        if (show == queueShown && panel.getComponentCount() > 0) {
            changed();
            return;
        }
        queueShown = show;
        panel.removeAll();
        if (show) {
            split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, queueBox, listBox);
            split.setBorder(BorderFactory.createEmptyBorder());
            split.setResizeWeight(0.3);
            split.setContinuousLayout(true);
            panel.add(split, BorderLayout.CENTER);
        } else {
            split = null;
            panel.add(listBox, BorderLayout.CENTER);
        }
        panel.revalidate();
        panel.repaint();
        changed();
    }

    private void changed() {
        if (ui.pushPage == this) {   // not while MainPanel is still being built
            ui.shellChanged();
        }
    }
}
