package themythofcrawl.ui;

import java.util.List;
import java.util.function.Consumer;

import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.core.BranchProgress;
import themythofcrawl.model.ApiGroup;

/**
 * V_16.24: how far every branch is, for the list of branches and the names of branches on both pages. Counted on a thread of its own after
 * something changed, and kept until it is counted again; what changes meanwhile is counted right behind it. EDT.
 */
final class Progress {
    private final Engine engine;
    private final Consumer<BranchProgress> counted;
    private BranchProgress now = BranchProgress.NOTHING;
    private boolean working, behind, gone;

    /** {@code counted}: something is different now. */
    Progress(Engine engine, Consumer<BranchProgress> counted) {
        this.engine = engine;
        this.counted = counted;
    }

    BranchProgress now() {
        return now;
    }

    /** An API, a role or a branch changed. */
    void changed() {
        if (gone) {
            return;
        }
        if (working) {
            behind = true;
            return;
        }
        working = true;
        Thread t = new Thread(() -> {
            BranchProgress p = null;
            try {
                List<ApiGroup> all = engine.groups();
                p = BranchProgress.count(all, engine.roles().all(), engine.branchRules(), engine::isStaticPath);
            } catch (RuntimeException e) {
                engine.log("Không đếm được tiến độ của các nhánh: " + e, null);
            }
            BranchProgress got = p;
            SwingUtilities.invokeLater(() -> done(got));
        }, "JCrawl-progress");
        t.setDaemon(true);
        t.start();
    }

    private void done(BranchProgress p) {
        working = false;
        if (behind) {
            behind = false;
            changed();
        }
        if (p != null && !gone && !p.equals(now)) {
            now = p;
            counted.accept(p);
        }
    }

    /** Nothing is being counted. */
    boolean idle() {
        return !working;
    }

    void dispose() {
        gone = true;
    }
}
