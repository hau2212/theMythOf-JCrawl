package themythofcrawl.ui;

import java.util.ArrayDeque;
import java.util.Deque;

import themythofcrawl.ui.kit.ToastPane;

/**
 * V_16.21: what was just done to branches and APIs and can be taken back: the message offers it, and Ctrl+Z goes back step by step, the latest
 * first. EDT.
 */
final class BackSteps {
    private static final int MOST = 30;

    /** One step; a class and not a record: two of the same kind are two. */
    private static final class Step {
        final Runnable back;

        Step(Runnable back) {
            this.back = back;
        }
    }

    private final Deque<Step> steps = new ArrayDeque<>();
    private final ToastPane toast;

    BackSteps(ToastPane toast) {
        this.toast = toast;
    }

    /** @param more a second thing the message offers ("Mở nhánh"), null = none */
    void did(String said, Runnable back, String more, Runnable go) {
        Step s = new Step(back);
        steps.push(s);
        while (steps.size() > MOST) {
            steps.removeLast();
        }
        Runnable undo = () -> {
            if (steps.remove(s)) {                           // not when Ctrl+Z was quicker
                s.back.run();
            }
        };
        if (more == null) {
            toast.showUndoToast(said, "Hoàn tác", undo);
        } else {
            toast.showUndoToast(said, "Hoàn tác", undo, more, go);
        }
    }

    /** Ctrl+Z. False = nothing is left to take back. */
    boolean back() {
        Step s = steps.poll();
        if (s == null) {
            return false;
        }
        toast.hideToast();
        s.back.run();
        return true;
    }

    int size() {
        return steps.size();
    }

    /** Another workspace: nothing of it can be taken back. */
    void forget() {
        steps.clear();
    }
}
