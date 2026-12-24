package themythofcrawl.ui;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import themythofcrawl.store.FamilyReport;
import themythofcrawl.store.Workspaces;

/** V_16.17: which APIs the account above (the workspace this one was made from) has too: "Có ở ..." and "Mới so với ..." on the tree. */
final class AccountAbove {
    private record Found(String name, Set<String> keys) {
    }

    private AccountAbove() {
    }

    /** Reads the workspaces of the project, so it is done in the background; the tree shows it when it is there. EDT. */
    static void read(MainPanel ui) {
        ui.engine.setReference(null, Set.of());
        String at = ui.engine.workspaceLocation();
        if (!ui.engine.savedOnDisk()) {
            return;
        }
        ui.background("account-above", () -> of(Path.of(at)), f -> {
            if (at.equals(ui.engine.workspaceLocation()) && f.name() != null) {
                ui.engine.setReference(f.name(), f.keys());
                ui.treeTab.tree.tree.repaint();
            }
        });
    }

    private static Found of(Path me) {
        Found none = new Found(null, Set.of());
        try {
            Workspaces.Info info = Workspaces.info(me);
            Workspaces.Info above = info == null || info.parent() == null ? null : Workspaces.info(info.parent());
            if (above == null) {
                return none;
            }
            Path dir = above.dir().toAbsolutePath().normalize();
            Set<String> keys = new HashSet<>();
            for (FamilyReport.Member m : FamilyReport.load(info.parent()).members()) {
                if (m.info().dir().toAbsolutePath().normalize().equals(dir)) {
                    keys.addAll(m.byKey().keySet());
                }
            }
            return new Found(FamilyReport.accountOf(above), keys);
        } catch (RuntimeException e) {
            return none;                                     // a folder that cannot be read: nothing is said about it
        }
    }
}
