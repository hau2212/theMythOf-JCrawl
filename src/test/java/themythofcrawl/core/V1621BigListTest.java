package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;

/** V_16.21: with a big Excel list every call says something new; that is added to what is known, and must end where reading all again ends. */
class V1621BigListTest {
    private static final int SEEDS = Integer.getInteger("seeds", 3000);
    private static final String[] WORDS = {"api", "users", "orders", "12", "an", "{id}", "{user}", "x"};

    private static ApiMatch.Rule rule(Random r, int rank) {
        StringBuilder prefix = new StringBuilder();
        for (int i = r.nextInt(4); i > 0; i--) {
            prefix.append('/').append(WORDS[r.nextInt(WORDS.length)]);
        }
        Set<String> yes = new TreeSet<>(), keep = new TreeSet<>();
        for (int i = r.nextInt(3); i > 0; i--) {
            (r.nextInt(4) == 0 ? keep : yes).add(WORDS[r.nextInt(WORDS.length)]);
        }
        boolean listed = r.nextInt(3) > 0;
        return new ApiMatch.Rule(r.nextInt(3) == 0 ? "*" : "https://" + (char) ('a' + r.nextInt(2)) + ".test:443", prefix.toString(), r.nextBoolean() ? "id" : "user",
                r.nextInt(4) == 0 ? List.of("ORD-", "") : List.of("", ""), yes, keep, Set.of(r.nextBoolean() ? "*" : "$"), r.nextInt(5) == 0, listed,
                r.nextInt(6) == 0 ? "\\d+" : "", listed ? r.nextInt(3) * rank : 0);
    }

    @Test
    void addingEndsWhereReadingAllAgainEnds() {
        int quick = 0, slow = 0;
        for (long seed = 1; seed <= SEEDS; seed++) {
            Random r = new Random(seed);
            List<ApiMatch.Rule> all = new ArrayList<>();
            ApiMatch m = new ApiMatch(all, Set.of());
            for (int step = 0; step < 8; step++) {
                List<ApiMatch.Rule> more = new ArrayList<>();
                for (int i = 1 + r.nextInt(3); i > 0; i--) {
                    more.add(rule(r, step));
                }
                all.addAll(more);
                if (m.add(more)) {
                    quick++;
                } else {
                    slow++;
                    m = new ApiMatch(all, Set.of());
                }
                assertEquals(new ApiMatch(all, Set.of()).marks(), m.marks(), "seed " + seed + ", step " + step);
            }
        }
        assertTrue(quick > SEEDS && slow > SEEDS / 10, quick + " / " + slow);
    }

    /** The whole way: rows of a list and calls in any order, then the same answers as an index that heard everything at once. */
    @Test
    void theIndexSaysTheSame() {
        for (long seed = 1; seed <= SEEDS / 500; seed++) {
            Random r = new Random(seed);
            ApiIndex x = new ApiIndex();
            String host = "https://a.test:443";
            List<ApiMatch.Rule> said = new ArrayList<>();
            List<ApiMatch.Call> calls = new ArrayList<>();
            for (int i = 0; i < 260; i++) {
                String kind = "loai" + r.nextInt(60);
                ApiMatch.Call c = ApiMatch.Call.line("GET", host, "/api/" + kind + "/" + (r.nextBoolean() ? "ma-" : "") + r.nextInt(40) + (r.nextInt(3) == 0 ? "/xem" : ""));
                calls.add(c);
                ApiMatch.Rule rule = new ApiMatch.Rule(host, "/api/" + kind, "id", List.of("", ""), Set.of(), Set.of(), Set.of("*"), false, true, "", 0);
                if (r.nextInt(4) > 0) {
                    x.list(List.of(rule));
                    said.add(rule);
                }
                x.add(c, Set.of());
                if (r.nextInt(90) == 0) {
                    x.settle();
                }
            }
            x.settle();
            ApiIndex once = new ApiIndex();
            once.list(said);
            calls.forEach(c -> once.add(c, Set.of()));
            once.settle();
            assertEquals(once.keys(), x.keys(), "seed " + seed);
        }
    }

    /** 4,000 rows and a call for each: every one adds a mark. It was 4 ms a call and growing with the list. */
    @Test
    @Speed
    void aBigListStaysQuick() {
        java.lang.management.ThreadMXBean cpu = java.lang.management.ManagementFactory.getThreadMXBean();
        long[] part = new long[2];
        ApiIndex x = new ApiIndex();
        String host = "https://a.test:443";
        for (int i = 0; i < 4000; i++) {
            long t = cpu.getCurrentThreadCpuTime();
            String at = "/api/v1/loai" + i;
            x.list(List.of(new ApiMatch.Rule(host, at, "id", List.of("", ""), Set.of(), Set.of(), Set.of("*"), false, true, "", 0)));
            x.add(ApiMatch.Call.line("GET", host, at + "/" + i), Set.of());
            part[i / 2000] += cpu.getCurrentThreadCpuTime() - t;
        }
        long ms = (part[0] + part[1]) / 1_000_000;
        System.out.println("4000 rows: " + part[0] / 1_000_000 + " + " + part[1] / 1_000_000 + " ms");
        assertTrue(ms < 12_000, ms + " ms");
    }
}
