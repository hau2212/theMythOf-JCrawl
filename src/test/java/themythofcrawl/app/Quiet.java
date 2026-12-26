package themythofcrawl.app;

import java.util.concurrent.TimeUnit;

/** For tests that compare files: waits until the engine has read in the workspace it opened and saves nothing more by itself. */
public final class Quiet {
    private Quiet() {
    }

    public static void flush(Engine e) {
        try {
            e.sameApi().exec().submit(() -> { }).get(60, TimeUnit.SECONDS);
            e.captureExec.submit(() -> { }).get(60, TimeUnit.SECONDS);
        } catch (Exception x) {
            throw new IllegalStateException(x);
        }
        e.removals().expire(true);                           // files of deleted APIs are kept a moment longer; a merge clears them away first
        e.flush();
    }
}
