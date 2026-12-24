package themythofcrawl.carry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.carry.TwoMachines.Side;
import themythofcrawl.core.Decisions;
import themythofcrawl.core.Decisions.Form;
import themythofcrawl.core.Decisions.Look;
import themythofcrawl.core.Decisions.Mark;

/** V_16.16: what was decided on "Đối chiếu" goes to the other computer and comes back. */
class V1616CarryDecisionsTest {
    private static void mark(Side s, String api, String why, long at) {
        Map<String, Mark> m = new LinkedHashMap<>();
        m.put(api, at == 0 ? null : new Mark(why, at, api));
        s.e.decisions().mark(m);
    }

    private static void form(Side s, String dir, long at) {
        Form f = new Form("a.test", dir, "Người khác làm", at);
        Map<String, Form> m = new LinkedHashMap<>();
        m.put(f.id(), at == 0 ? null : f);
        s.e.decisions().form(m);
    }

    private static Merge.Result back(Side p, Side c, Path tmp, String name) throws IOException {
        try (Pack.Opened b = TwoMachines.giveBack(c, tmp, name, false)) {
            assertNotNull(b);
            return p.merge(b).result();
        }
    }

    @Test
    void bothSidesDecide(@TempDir Path tmp) throws IOException {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            p.get("/api/a");
            p.e.decisions().choose(Set.of("a.test"), Set.of("a.test", "b.test", "c.test"), Look.FIRST);
            mark(p, "A", "Ngoài phạm vi", 10);
            mark(p, "B", null, 10);
            mark(p, "C", "Ngoài phạm vi", 10);
            form(p, "/noi-bo/", 10);
            form(p, "/cu/", 10);
            Path cd = TwoMachines.carry(p, tmp, "con");
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                assertEquals(p.e.decisions().marks(), c.e.decisions().marks(), "mang theo");
                assertEquals(Map.of("a.test", true, "b.test", false, "c.test", false), c.e.decisions().hosts());
                assertNull(TwoMachines.giveBack(c, tmp, "khong", false), "mở ra rồi đóng: không có gì để trả");
                // laptop
                c.e.decisions().choose(Set.of("a.test", "b.test"), Set.of("a.test", "b.test", "c.test", "d.test"), new Look(false, true, false, true, Decisions.Since.ALL, false));
                mark(c, "A", null, 0);                       // taken back
                mark(c, "B", "Người khác làm", 30);
                mark(c, "D", null, 25);
                form(c, "/noi-bo/", 0);
                form(c, "/moi/", 26);
                // company, meanwhile
                mark(p, "B", "Ngoài phạm vi", 20);
                mark(p, "E", "Ngoài phạm vi", 21);
                form(p, "/cu/", 0);
                back(p, c, tmp, "ve");
                Decisions d = p.e.decisions();
                assertEquals(Set.of("B", "C", "D", "E"), d.marks().keySet());
                assertEquals("Người khác làm", d.marks().get("B").why(), "quyết định mới hơn");
                assertTrue(d.marks().get("D").later());
                assertEquals(Set.of("a.test /moi/"), d.forms().keySet());
                assertEquals(Map.of("a.test", true, "b.test", true, "c.test", false, "d.test", false), d.hosts());
                assertTrue(d.look().files());
                // undo gives back what was there
                p.undo();
                assertEquals(Set.of("A", "B", "C", "E"), p.e.decisions().marks().keySet());
                assertEquals("Ngoài phạm vi", p.e.decisions().marks().get("B").why());
            }
        }
    }

    @Test
    void aPartDoesNotTellAboutTheRest(@TempDir Path tmp) throws IOException {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            p.e.setDestination("Kho");
            p.get("/api/kho");
            p.e.setDestination("Đơn");
            p.get("/api/don");
            p.e.decisions().choose(Set.of("bi-mat.test"), Set.of("bi-mat.test"), Look.FIRST);
            mark(p, "A", "Ngoài phạm vi", 10);
            Path cd = V1616PartTest.carry(p, tmp, "con", V1616PartTest.branches("Kho"));
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                assertFalse(c.e.decisions().chosen());
                assertEquals(Map.of(), c.e.decisions().marks());
                mark(c, "B", null, 12);
                c.get("/api/kho/moi");
                back(p, c, tmp, "ve");
                assertEquals(Set.of("A", "B"), p.e.decisions().marks().keySet(), "của bản chính vẫn còn");
                assertEquals(Set.of("bi-mat.test"), p.e.decisions().picked());
            }
        }
    }

    /** Whatever both did: each API has what the side that changed it said, the newer one when both did. */
    @Test
    void anyOrder(@TempDir Path tmp) throws IOException {
        for (int seed = Integer.getInteger("gop.tu", 1), to = seed + Integer.getInteger("gop.luot", 6); seed < to; seed++) {
            Random r = new Random(seed);
            Path at = tmp.resolve("s" + seed);
            try (Side p = new Side(at.resolve("cha"), TwoMachines.PC)) {
                p.get("/api/a");
                Map<String, Long> base = new TreeMap<>();
                for (int i = 0; i < 12; i++) {
                    if (r.nextBoolean()) {
                        base.put("X" + i, 1L + i);
                        mark(p, "X" + i, "w" + (1 + i), 1L + i);
                    }
                }
                Path cd = TwoMachines.carry(p, at, "con");
                try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                    c.get("/api/b");
                    Map<String, Long> mine = new TreeMap<>(base), theirs = new TreeMap<>(base), want = new TreeMap<>();
                    long now = 100;
                    for (int k = 0; k < 14; k++) {
                        boolean left = r.nextBoolean();
                        String x = "X" + r.nextInt(12);
                        long t = r.nextInt(3) == 0 ? 0 : now++;
                        mark(left ? p : c, x, "w" + t, t);
                        Map<String, Long> in = left ? mine : theirs;
                        if (t == 0) {
                            in.remove(x);
                        } else {
                            in.put(x, t);
                        }
                    }
                    for (int i = 0; i < 12; i++) {
                        String x = "X" + i;
                        Long b = base.get(x), m = mine.get(x), o = theirs.get(x);
                        boolean cm = !java.util.Objects.equals(b, m), co = !java.util.Objects.equals(b, o);
                        Long v = !co ? m : !cm ? o : m == null ? o : o == null ? m : Long.valueOf(Math.max(m, o));
                        if (v != null) {
                            want.put(x, v);
                        }
                    }
                    back(p, c, at, "ve");
                    Map<String, Long> got = new TreeMap<>();
                    p.e.decisions().marks().forEach((k, v) -> got.put(k, v.at()));
                    assertEquals(want, got, "seed " + seed);
                }
            }
        }
    }
}
