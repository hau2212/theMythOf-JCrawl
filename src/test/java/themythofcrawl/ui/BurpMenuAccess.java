package themythofcrawl.ui;

import java.util.List;
import java.util.function.Consumer;

import javax.swing.JMenuItem;

import themythofcrawl.model.ApiGroup;

/** What the tests of the burp package need to see of this one. */
public final class BurpMenuAccess {
    private BurpMenuAccess() {
    }

    public static String hint(JMenuItem i) {
        return ClusterMenu.hintOf(i);
    }

    public static String message(MainPanel ui) {
        return String.valueOf(ui.toastPane.lastMessage());
    }

    /** What "Thay request" of {@link ReplaceDialog} does. */
    public static void replace(MainPanel ui, ApiGroup g, List<LoggerExportDialog.Row> past, Consumer<Boolean> done) {
        ui.background("test-replace", () -> {
            ReplaceDialog.Read r = ReplaceDialog.read(ui, past);
            return r != null && r.same().equals(java.util.Set.of(g.gid())) && ui.burpHistory.use(g, null, r.call());
        }, done);
    }
}
