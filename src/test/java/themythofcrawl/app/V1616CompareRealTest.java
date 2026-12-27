package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;
import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Compare.Group;
import themythofcrawl.app.Compare.View;
import themythofcrawl.app.Compare.Want;
import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.Decisions;
import themythofcrawl.core.Decisions.Look;
import themythofcrawl.core.SiteTraffic;

/** V_16.16: the paths of 16 real, public APIs (APIs.guru, CC0; see V1614ApiMatchRealTest), split over the three places; and many rows. */
class V1616CompareRealTest extends CompareBase {
    private static List<SiteTraffic.Sent> real() throws Exception {
        List<SiteTraffic.Sent> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(
                V1616CompareRealTest.class.getResourceAsStream("/nhan_dien_that.tsv.gz")), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) {
                String[] w = l.split("\t", 9);
                String host = w[0].replaceAll("[^a-z]", "-") + ".example.test";
                out.add(SiteTraffic.sent(w[2], host, w[4], Integer.parseInt(w[5]), w[6], null, w[8].isEmpty() ? null : w[8],
                        w[7].isEmpty() ? Map.of() : Map.of(w[7].split("=", 2)[0], w[7].split("=", 2)[1]), w[1]));
            }
        }
        return out;
    }

    @Test
    void sixteenRealApisInThreePlaces() throws Exception {
        open();
        List<SiteTraffic.Sent> all = real();
        assertEquals(4171, all.size());
        Random rnd = new Random(7);
        Set<String> here = new HashSet<>(), round = new HashSet<>();
        for (SiteTraffic.Sent x : all) {
            int at = rnd.nextInt(10);
            site.add(T, x);
            if (at < 6 && !here.contains(x.exact())) {
                V1614LinesTest.capture(e, x);
                here.add(x.exact());
            }
            if (at < 5) {
                onServer(new themythofcrawl.model.Service(x.host(), 443, true), x.method(), x.path(), "");
                round.add(x.exact());
            }
        }
        e.decisions().look(new Look(false, true, true, true, Decisions.Since.ALL, false));
        View v = look();
        // two templates that an example value turns into the same address are one
        Map<String, Set<String>> truth = new HashMap<>();
        members(v).forEach(x -> x.calls().forEach(k -> truth.computeIfAbsent(address(k), a -> new HashSet<>()).add(all.get(k.id() - 1).truth())));
        int extra = 0, seen = 0;
        for (Entry x : members(v)) {
            Set<String> of = new HashSet<>();
            for (BurpHistory.Call k : x.calls()) {
                seen++;
                if (truth.get(address(k)).size() == 1) {
                    of.addAll(truth.get(address(k)));
                }
            }
            assertTrue(of.size() < 2, "giấu một API: " + x + " " + of);
            // never said to be in order without a line and a row of the round about it
            if (x.group() == Group.SAME) {
                assertTrue(x.addresses().stream().anyMatch(here::contains), x.toString());
            }
            if (x.group() == Group.HISTORY) {
                assertTrue(x.addresses().stream().noneMatch(here::contains), x.toString());
                assertTrue(x.addresses().stream().noneMatch(round::contains), x.toString());
            }
            extra += x.group() == Group.HISTORY ? 1 : 0;
        }
        assertEquals(all.size(), seen, "mọi lượt gọi");
        assertTrue(extra > 1000, "" + extra);
    }

    private static String address(BurpHistory.Call k) {
        return ApiIndex.exact(k.method(), ApiIndex.host("https", k.service().host(), 443), k.path(), k.op());
    }

    /** 50,000 rows of the history, 4,000 lines. The numbers are far above what it takes, so that a slow computer passes. */
    @Test
    @Speed
    void fiftyThousandRows() throws Exception {
        open();
        List<SiteTraffic.Sent> all = real();
        Random rnd = new Random(3);
        for (int i = 0; i < 50_000; i++) {
            site.add(T + i, all.get(i % all.size()));
        }
        for (SiteTraffic.Sent x : all) {
            if (rnd.nextInt(10) < 4) {
                V1614LinesTest.capture(e, x);
            }
            if (rnd.nextInt(10) < 4) {
                onServer(new themythofcrawl.model.Service(x.host(), 443, true), x.method(), x.path(), "");
            }
        }
        e.decisions().look(new Look(false, true, true, true, Decisions.Since.ALL, false));
        h.again();
        h.await();
        Want w = new Want(server, Want.NOTHING, Integer.MAX_VALUE);
        c.look(w);
        h.again();
        h.await();
        long t0 = System.nanoTime();
        View v = c.look(w);
        long first = (System.nanoTime() - t0) / 1_000_000;
        t0 = System.nanoTime();
        for (int i = 0; i < 5; i++) {
            c.look(w);
        }
        long again = (System.nanoTime() - t0) / 5_000_000;
        assertEquals(50_000, h.total());
        assertTrue(v.apis() > 3000);
        assertTrue(first < 8_000, "lần đầu " + first + " ms");
        assertTrue(again < 1_500, "sau khi quyết định một việc " + again + " ms");
    }
}
