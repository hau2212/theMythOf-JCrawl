package themythofcrawl.core;

import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.stream.IntStream;

import themythofcrawl.Speed;

import static org.junit.jupiter.api.Assertions.*;

/** V_16.14: one call after the other must end where all calls at once end, and nothing in between may hide an API. */
class V1614ApiIndexTest {
    private static String exact(ApiMatchBench.Raw c) {
        ApiMatch.Call x = c.call();
        return ApiIndex.exact(x.method(), x.host(), x.path(), x.op());
    }

    /** Which calls stand together, by the number of the call. */
    private static Set<Set<Integer>> together(List<ApiMatchBench.Raw> calls, java.util.function.Function<String, String> keyOf) {
        Map<String, Set<Integer>> by = new HashMap<>();
        for (int i = 0; i < calls.size(); i++) {
            by.computeIfAbsent(keyOf.apply(exact(calls.get(i))), k -> new TreeSet<>()).add(i);
        }
        return new HashSet<>(by.values());
    }

    /** Pairs of calls of two true APIs that share a key. */
    private static List<String> hidden(List<ApiMatchBench.Raw> calls, List<String> truth, int upTo, ApiIndex x) {
        Map<String, String> first = new HashMap<>();
        List<String> out = new ArrayList<>();
        for (int i = 0; i < upTo; i++) {
            String k = x.keyOf(exact(calls.get(i))), t = first.putIfAbsent(k, truth.get(i));
            if (t != null && !t.equals(truth.get(i)) && !exact(calls.get(i)).equals(k)) {
                out.add(k + ": " + t + " / " + truth.get(i));
            }
        }
        return out;
    }

    private void site(long seed) {
        MadeUpSite t = MadeUpSite.make(seed, false);
        List<Integer> order = new ArrayList<>(IntStream.range(0, t.calls.size()).boxed().toList());
        Collections.shuffle(order, new Random(seed));
        List<ApiMatchBench.Raw> calls = order.stream().map(t.calls::get).toList();
        List<String> truth = order.stream().map(t.truth::get).toList();
        ApiIndex x = new ApiIndex();
        for (int i = 0; i < calls.size(); i++) {
            ApiMatchBench.Raw c = calls.get(i);
            String before = x.place(c.call()), key = x.add(c.call(), ApiMatch.dataOf(c.status(), c.body())).key();
            assertEquals(key, x.keyOf(exact(c)));
            assertEquals(key, x.place(c.call()), "một request đã biết thì giữ nguyên chỗ");
            if (!before.equals(exact(c))) {
                int at = i;
                IntStream.range(0, i).filter(j -> x.keyOf(exact(calls.get(j))).equals(before)).findFirst()
                        .ifPresent(j -> assertEquals(truth.get(j), truth.get(at), "đoán nhầm trước khi có trả lời: " + before + ", trang " + seed));
            }
            if (i % 25 == 0) {
                assertEquals(List.of(), hidden(calls, truth, i + 1, x), "trang " + seed + ", sau " + (i + 1) + " request");
            }
        }
        x.settle();
        assertFalse(x.unsettled());
        List<ApiMatch.Call> all = calls.stream().map(ApiMatchBench.Raw::call).toList();
        ApiMatch.Result once = ApiMatch.run(all, List.of(), ApiMatchBench.dataOf(calls));
        Map<String, String> want = new HashMap<>();
        for (int i = 0; i < all.size(); i++) {
            want.put(exact(calls.get(i)), once.keyOf.get(i));
        }
        assertEquals(together(calls, want::get), together(calls, x::keyOf), "trang " + seed);
        assertEquals(once.asks.stream().map(q -> q.prefix() + q.values()).toList(), x.asks().stream().map(q -> q.prefix() + q.values()).toList(), "trang " + seed);
        // the marks of the user, given later, end the same way too
        List<ApiMatch.Rule> rules = once.asks.stream().map(q -> q.rule("x")).toList();
        x.setRules(rules);
        assertTrue(rules.isEmpty() || x.unsettled());
        x.settle();
        ApiMatch.Result marked = ApiMatch.run(all, rules, ApiMatchBench.dataOf(calls));
        for (int i = 0; i < all.size(); i++) {
            want.put(exact(calls.get(i)), marked.keyOf.get(i));
        }
        assertEquals(together(calls, want::get), together(calls, x::keyOf), "sau khi đánh dấu, trang " + seed);
    }

    @Test
    void oneByOneEndsLikeAllAtOnce() {
        List<String> wrong = Collections.synchronizedList(new ArrayList<>());
        IntStream.range(1, 61).parallel().forEach(seed -> {
            try {
                site(seed);
            } catch (AssertionError | RuntimeException e) {
                wrong.add(e.toString());
            }
        });
        assertEquals(List.of(), wrong);
    }

    @Test
    @Speed
    void bigHostStaysQuick() {
        ApiIndex x = new ApiIndex();
        java.lang.management.ThreadMXBean cpu = java.lang.management.ManagementFactory.getThreadMXBean();   // other tests run beside this one
        long worst = 0, t0 = cpu.getCurrentThreadCpuTime();
        for (int i = 0; i < 6000; i++) {
            ApiMatchBench.Raw c = ApiMatchBench.call("GET", "/api/nhom" + i % 150 + "/" + (100_000 + i) + "/ct", "m" + i % 150, null);
            long t = System.nanoTime();
            x.add(c.call(), Set.of());
            worst = Math.max(worst, System.nanoTime() - t);
        }
        long all = (cpu.getCurrentThreadCpuTime() - t0) / 1_000_000;
        assertTrue(all < 30_000, "6000 request: " + all + " ms, lâu nhất " + worst / 1_000_000 + " ms");
        assertEquals(150, new HashSet<>(x.keys().values()).size());
        x.settle();
        assertEquals(150, new HashSet<>(x.keys().values()).size());
        System.out.println("6000 request, mỗi lần một request: " + all + " ms, lâu nhất " + worst / 1_000_000 + " ms");
    }

    @Test
    void droppedCallsAreNew() {
        ApiIndex x = new ApiIndex();
        for (int i = 1001; i < 1004; i++) {
            x.add(ApiMatchBench.call("GET", "/api/orders/" + i, "order", null).call(), Set.of());
        }
        String host = "shop.example.test", key = ApiIndex.key("GET", host, "/api/orders/{id}", "");
        assertEquals(Set.of(key), new HashSet<>(x.keys().values()));
        x.drop(x.keys().keySet());
        assertTrue(x.keys().isEmpty());
        assertEquals(ApiIndex.exact("GET", host, "/api/orders/1001", ""), x.place(ApiMatch.Call.line("GET", host, "/api/orders/1001")));
    }

    @Test
    void namesOfKeys() {
        String h = ApiIndex.host("HTTPS", "Shop.Example.test", 443);
        String k = ApiIndex.exact("post", h, "/api//a/%7Bx%7D/?q=1", "mutation a|b");
        assertEquals("POST|https://shop.example.test:443|/api//a/%7Bx%7D [mutation a/b]", k);
        assertEquals("/api//a/%7Bx%7D", ApiIndex.template(k));
        assertEquals("mutation a/b", ApiIndex.operation(k));
        assertEquals("", ApiIndex.operation(ApiIndex.exact("GET", h, "/a[1]", "")));
        assertEquals("/", ApiIndex.clean(""));
    }
}
