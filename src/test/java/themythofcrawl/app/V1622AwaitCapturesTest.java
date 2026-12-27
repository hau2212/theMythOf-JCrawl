package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

import org.junit.jupiter.api.Test;

/** V_16.22: thousands of requests from Burp's history are counted when all are in, not when half a minute is over. */
class V1622AwaitCapturesTest {
    @Test
    void itWaitsAsLongAsTheyComeIn() {
        Engine e = V1614LinesTest.engine(new MemoryStorage());
        try {
            AtomicInteger done = new AtomicInteger();
            for (int i = 0; i < 40; i++) {
                e.captureExec.execute(() -> {
                    LockSupport.parkNanos(50_000_000L);
                    done.incrementAndGet();
                });
            }
            assertTrue(e.awaitCaptures(1000), "two seconds of work, and never one without something that is done");
            assertEquals(40, done.get());
        } finally {
            e.close();
        }
    }

    @Test
    void itGivesUpWhenNothingMoves() {
        Engine e = V1614LinesTest.engine(new MemoryStorage());
        CountDownLatch go = new CountDownLatch(1);
        try {
            e.captureExec.execute(() -> {
                try {
                    go.await();
                } catch (InterruptedException x) {
                    Thread.currentThread().interrupt();
                }
            });
            assertFalse(e.awaitCaptures(200));
            go.countDown();
            assertTrue(e.awaitCaptures());
        } finally {
            go.countDown();
            e.close();
        }
        assertFalse(e.awaitCaptures(), "closed: said at once");
    }
}
