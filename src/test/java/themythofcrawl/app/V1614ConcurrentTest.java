package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.ApiMarks;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.SiteTraffic;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;
import themythofcrawl.store.FileStorage;

/**
 * Requests are captured, held at the Proxy, marked, shown and saved at the same time. Nothing gets stuck or lost, and a request at
 * the Proxy never waits for the work on the lines.
 */
class V1614ConcurrentTest {

    private static void round(long seed, Path dir, List<Long> waits) throws Exception {
        List<SiteTraffic.Sent> all = new ArrayList<>(SiteTraffic.of(seed));
        all.addAll(SiteTraffic.of(seed + 5000));
        Collections.shuffle(all, new Random(seed));
        Engine e = V1614LinesTest.engine(new FileStorage(dir.resolve("c" + seed), "ws"));
        AtomicBoolean done = new AtomicBoolean();
        List<Throwable> bad = Collections.synchronizedList(new ArrayList<>());
        List<Thread> threads = new ArrayList<>();
        try {
            e.actionEngine().policyLedger().createAtTop(new ActionPolicy(null, "giữ hết", "", true, 100, ActionPolicy.ScopeType.GLOBAL, List.of(), true, "",
                    ActionPolicy.PathMatchType.WILDCARD, "*", null, List.of("POST", "DELETE"), ActionPolicy.Stage.PROXY_GATE, ActionPolicy.ProxyEffect.INTERCEPT_WAIT,
                    ActionEngine.ActionMode.NONE, 200, null, null, "", 0, 0, "", 0L, "", 0));
            for (int t = 0; t < 2; t++) {
                Random r = new Random(seed * 10 + t);
                threads.add(start(bad, done, () -> {                                    // Burp's Proxy threads
                    SiteTraffic.Sent c = all.get(r.nextInt(all.size()));
                    long t0 = System.nanoTime();
                    e.evaluateProxyIntercept(new Service(c.host(), 443, true), c.request(), "https://" + c.host() + c.path());
                    waits.add(System.nanoTime() - t0);
                    Thread.sleep(1);
                }));
            }
            Random r = new Random(seed * 10 + 5);
            threads.add(start(bad, done, () -> {                                        // the user
                List<ApiMatch.Rule> marks = new ArrayList<>(e.sameApi().index().rules());
                if (r.nextInt(3) == 0) {
                    marks.clear();
                } else {
                    e.sameApi().index().asks().stream().filter(q -> r.nextBoolean()).forEach(q -> ApiMarks.join(marks, q.rule("x")));
                }
                e.sameApi().setMarks(marks, "thử");
                Thread.sleep(r.nextInt(20));
            }));
            threads.add(start(bad, done, () -> {                                        // the screen and the saver
                for (ApiGroup g : e.groups()) {
                    e.sameApi().template(g);
                    e.sameApi().explain(g);
                    e.isOrigin(g);
                }
                e.flush();
                Thread.sleep(5);
            }));
            for (SiteTraffic.Sent c : all) {
                e.betweenCaptures(() -> V1614LinesTest.capture(e, c));
            }
            done.set(true);
            for (Thread t : threads) {
                t.join(20_000);
                assertTrue(!t.isAlive(), "đứng: " + java.util.Arrays.toString(t.getStackTrace()));
            }
            assertEquals(List.of(), bad);
            e.sameApi().settleNow();
            Map<String, Set<String>> now = V1614LinesTest.check(e, all, "trang " + seed);
            assertTrue(e.flush());
            e.open(new FileStorage(dir.resolve("c" + seed), "ws"));
            e.sameApi().awaitRead();
            e.sameApi().settleNow();
            assertEquals(now, V1614LinesTest.check(e, all, "trang " + seed + ", mở lại"));
        } finally {
            done.set(true);
            e.close();
        }
    }

    private interface Job {
        void run() throws Exception;
    }

    private static Thread start(List<Throwable> bad, AtomicBoolean done, Job job) {
        Thread t = new Thread(() -> {
            try {
                while (!done.get()) {
                    job.run();
                }
            } catch (Exception | AssertionError x) {
                x.printStackTrace();
                bad.add(x);
            }
        }, "JCrawl-test");
        t.setDaemon(true);
        t.start();
        return t;
    }

    @Test
    void everythingAtOnce(@TempDir Path dir) {
        List<Long> waits = Collections.synchronizedList(new ArrayList<>());
        assertTimeoutPreemptively(Duration.ofSeconds(100), () -> {
            for (int s = Integer.getInteger("from", 1), n = s + Integer.getInteger("sites", 2); s < n; s++) {
                round(s, dir, waits);
            }
        });
        List<Long> w = new ArrayList<>(waits);
        Collections.sort(w);
        String text = w.size() + " request ở cổng, giữa " + w.get(w.size() / 2) / 1000 + " µs, 99% " + w.get(w.size() * 99 / 100) / 1000 + " µs, lâu nhất "
                + w.get(w.size() - 1) / 1000 + " µs";
        System.out.println(text);
        assertTrue(w.get(w.size() * 99 / 100) < 250_000_000L, text);
    }
}
