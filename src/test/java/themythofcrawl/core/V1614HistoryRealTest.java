package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

import themythofcrawl.app.BurpHistory;
import themythofcrawl.app.Engine;
import themythofcrawl.app.HistorySite;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.V1614LinesTest;
import themythofcrawl.core.V1614ApiMatchRealTest.Site;
import themythofcrawl.model.ApiGroup;

/** V_16.14: paths of real public APIs in Burp's history, half of the addresses never captured: which line are they shown under? */
class V1614HistoryRealTest {
    @Test
    void theHistoryOfRealSites() throws Exception {
        int rows = 0, joined = 0, near = 0, wrong = 0, lines = 0;
        List<String> bad = new ArrayList<>();
        for (Map.Entry<String, Site> x : V1614ApiMatchRealTest.sites().entrySet()) {
            HistorySite burp = new HistorySite();
            Engine e = V1614LinesTest.engine(burp, new MemoryStorage());
            BurpHistory h = new BurpHistory(e);
            try {
                Site s = x.getValue();
                Random r = new Random(x.getKey().hashCode());
                Map<Integer, String> truth = new HashMap<>();
                Map<String, String> of = new HashMap<>();
                Map<String, Boolean> take = new HashMap<>();
                Set<Integer> loose = new HashSet<>();
                long t = System.currentTimeMillis();
                for (int i = 0; i < s.calls().size(); i++) {
                    ApiMatchBench.Raw c = s.calls().get(i);
                    SiteTraffic.Sent q = SiteTraffic.sent(c.method(), "real.test", c.path(), c.status(), c.type(), c.body(), null, c.headers(), "");
                    int id = burp.add(t + i, q);
                    truth.put(id, c.method() + " " + s.truth().get(i));
                    of.putIfAbsent(q.exact(), truth.get(id));
                    if (take.computeIfAbsent(q.exact(), k -> r.nextBoolean())) {
                        V1614LinesTest.capture(e, q);
                    } else {
                        loose.add(id);
                    }
                }
                e.sameApi().settleNow();
                h.again();
                h.await();
                assertEquals(s.calls().size(), h.total());
                Set<Integer> shown = new HashSet<>();
                for (ApiGroup g : e.groups()) {
                    lines++;
                    BurpHistory.Found f = h.of(g);
                    assertEquals(h.times(g), f.times());
                    String mine = of.get(ApiIndex.exact(g.method(), "https://real.test:443", g.path(), g.op()));
                    for (BurpHistory.Line l : f.same()) {
                        int id = l.call().id();
                        if (id >= 0 && loose.contains(id)) {
                            joined++;
                            assertTrue(shown.add(id), "một lần gọi chỉ thuộc một API");
                            if (!truth.get(id).equals(mine)) {
                                wrong++;
                                bad.add(x.getKey() + ": " + l.call().path() + " vào " + g.path());
                            }
                        }
                    }
                    near += (int) f.near().stream().filter(l -> loose.contains(l.call().id()) && truth.get(l.call().id()).equals(mine)).count();
                }
                rows += s.calls().size();
                assertEquals(List.of(), burp.sent);
            } finally {
                h.close();
                e.close();
            }
        }
        System.out.println(rows + " lần gọi thật, " + lines + " API đã bắt, " + joined + " lần chưa bắt vào đúng một API, " + near + " lần đúng API nằm ở \"Gần giống\", " + wrong + " sai");
        assertEquals(List.of(), bad);
        assertTrue(joined > 200, "vào đúng " + joined);
    }
}
