package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * V_16.12 Dự án > Đẩy lên server: one page for everything that writes to the tracking server by hand. Danh sách đẩy (gathered from Burp history),
 * and above it "Tự đẩy đang hỏi", only while Tự đẩy is on or a request is waiting. Both keep their own logic; this class only places them.
 */
final class PushPage {
    final JPanel panel = new JPanel(new BorderLayout());
    private final MainPanel ui;
    private boolean asked;

    PushPage(MainPanel ui) {
        this.ui = ui;
        panel.add(ui.autoPushQueue.panel, BorderLayout.NORTH);
        panel.add(ui.pushListPage.panel, BorderLayout.CENTER);
        ui.autoPush.addListener(this::sync);
        ui.pushList.addListener(() -> SwingUtilities.invokeLater(this::sync));
        sync();
    }

    /** True while the "Tự đẩy đang hỏi" part is on the page. */
    boolean queueShown() {
        return ui.autoPushQueue.panel.isVisible();
    }

    /** Count shown next to the page name: requests ticked in the push list plus requests Tự đẩy is asking about. */
    int count() {
        return ui.pushListPage.count() + ui.autoPushQueue.count();
    }

    /** Makes sure {@code part} is on screen (the queue part may be hidden while Tự đẩy is off and nothing waits). */
    void reveal(Component part) {
        if (part == ui.autoPushQueue.panel && !queueShown()) {
            asked = true;
            sync();
        }
    }

    void sync() {
        ui.autoPushQueue.panel.setVisible(asked || ui.autoPush.settings().enabled() || ui.autoPushQueue.count() > 0);
        if (ui.pushPage == this) {   // not while MainPanel is still being built
            ui.shellChanged();
        }
    }
}
