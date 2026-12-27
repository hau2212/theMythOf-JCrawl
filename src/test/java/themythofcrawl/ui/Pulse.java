package themythofcrawl.ui;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;

import javax.swing.SwingUtilities;

/**
 * Asks the window all the time whether it answers, and keeps the longest it was held. When Java stops every thread to clean up its memory,
 * that is not the work of JCrawl: on the busy machine that builds the release it alone is more than the whole of a click.
 */
final class Pulse implements AutoCloseable {
    private final Thread thread = new Thread(this::run, "test-pulse");
    private volatile boolean stop;
    private volatile long worst;

    private Pulse() {
    }

    static Pulse start() {
        Pulse p = new Pulse();
        p.thread.setDaemon(true);
        p.thread.start();
        return p;
    }

    private void run() {
        while (!stop) {
            long gc = cleaning(), at = System.nanoTime();
            try {
                SwingUtilities.invokeAndWait(() -> { });
                long ms = (System.nanoTime() - at) / 1_000_000;
                worst = Math.max(worst, ms - (cleaning() - gc));
                Thread.sleep(2);
            } catch (InterruptedException | java.lang.reflect.InvocationTargetException e) {
                return;
            }
        }
    }

    private static long cleaning() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(GarbageCollectorMXBean::getCollectionTime).filter(t -> t > 0).sum();
    }

    /** Stops asking. @return the longest the window did not answer, in ms */
    long worst() throws InterruptedException {
        stop = true;
        thread.join(20_000);
        return worst;
    }

    @Override
    public void close() {
        stop = true;
    }
}
