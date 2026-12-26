package themythofcrawl.core;

import java.nio.file.*;
import java.util.*;

/**
 * Checks of {@link ApiMatch}, shared by the V1614ApiMatch* tests: the table {@code nhan_dien_kho.txt}, marks, random sites with
 * known answers, laws, speed. Run by hand for longer: {@code main(<part> <sites> <seed>)}, parts bang, trang, luat, nhanh.
 */
final class ApiMatchBench {
    /** A call with its messages, as a test writes it. */
    record Raw(String src, String method, String host, String path, int status, String type, String body, String reqBody, Map<String, String> headers) {
        static Raw line(String src, String method, String host, String path) {
            return new Raw(src, method, host, path, 0, null, null, null, Map.of());
        }

        ApiMatch.Call call() {
            return ApiMatch.Call.of(method, host, path, status, type, body, reqBody, headers);
        }
    }

    static ApiMatch.Result run(List<Raw> calls, Collection<ApiMatch.Rule> rules, Set<String> data) {
        return ApiMatch.run(calls.stream().map(Raw::call).toList(), rules, data);
    }

    static Set<String> dataOf(List<Raw> calls) {
        Set<String> out = new HashSet<>();
        calls.forEach(c -> out.addAll(ApiMatch.dataOf(c.status, c.body)));
        return out;
    }

    static ApiMatch.Shape shapeOf(Raw c) {
        return ApiMatch.shape(c.status, c.type, c.body);
    }

    static Map<String, String> fieldsOf(Raw c) {
        return ApiMatch.fields(c.path, c.reqBody);
    }

    static String operation(Raw c) {
        return ApiMatch.operation(c.method, c.path, c.reqBody, c.headers);
    }

    static int checks, bad;
    static final List<String> wrong = new ArrayList<>();

    static void ok(boolean good, String what) {
        checks++;
        if (!good) {
            bad++;
            wrong.add(what);
            System.out.println("  SAI  " + what);
        }
    }

    static final Path TABLE = Path.of("src/test/resources/nhan_dien_kho.txt");

    /** Runs one part and fails with what went wrong. */
    static void check(org.junit.jupiter.api.function.Executable part) throws Exception {     // no lock: laws() reports from many threads
        checks = 0;
        bad = 0;
        wrong.clear();
        try {
            part.execute();
        } catch (Exception | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
        org.junit.jupiter.api.Assertions.assertTrue(checks > 0 && bad == 0, bad + "/" + checks + " sai:\n" + String.join("\n", wrong.subList(0, Math.min(20, wrong.size()))));
    }

    // ------------------------------------------------------------------ fake replies
    static Raw call(String method, String url, String shape, String extra) {
        String host = "shop.example.test", path = url;
        if (url.startsWith("//")) {
            int i = url.indexOf('/', 2);
            host = url.substring(2, i);
            path = url.substring(i);
        }
        Map<String, String> h = new HashMap<>();
        String req = extra;
        if (extra != null && extra.startsWith("H:")) {
            String[] kv = extra.substring(2).split("=", 2);
            h.put(kv[0], kv[1]);
            req = null;
        }
        String type = "application/json", body = null;
        int st = 200;
        switch (shape) {
            case "-" -> { st = 0; type = null; }
            case "204" -> st = 204;
            case "400", "404", "500" -> { st = Integer.parseInt(shape); body = "{\"error\":\"x\",\"detail\":\"y\",\"hint\":\"z\"}"; }
            case "ok" -> body = "{\"code\":0,\"success\":true,\"message\":\"ok\"}";
            case "empty" -> body = "{\"code\":0,\"data\":[]}";
            case "csv" -> { type = "text/csv"; body = "a,b\n1,2"; }
            case "pdf" -> { type = "application/pdf"; body = "%PDF-1.7"; }
            case "excel" -> { type = "application/vnd.ms-excel"; body = "PK"; }
            case "html" -> { type = "text/html"; body = "<html></html>"; }
            default -> body = json(shape);
        }
        return new Raw("H", method, host, path, st, type, body, req, h);
    }

    static String json(String shape) {
        if (shape.contains("=")) {      // user=export: the reply names the value
            String[] w = shape.split("=");
            return json(w[0]).replace("_f1\":1", "_f1\":\"" + w[1] + "\"");
        }
        boolean list = shape.startsWith("list:");
        String n = list ? shape.substring(5) : shape;
        boolean less = n.endsWith("-"), more = n.endsWith("+");
        n = less || more ? n.substring(0, n.length() - 1) : n;
        StringBuilder sb = new StringBuilder("{");
        for (int i = 1; i <= (less ? 4 : more ? 7 : 5); i++) {
            sb.append(i > 1 ? "," : "").append('"').append(n).append("_f").append(i).append("\":").append(i);
        }
        String o = sb.append('}').toString();
        return "{\"code\":0,\"message\":\"ok\",\"data\":" + (list ? "[" + o + "," + o + "]" : o) + "}";
    }

    // ------------------------------------------------------------------ the user who knows the truth
    static int wrongMerges(ApiMatch.Result r, List<String> truth) {
        int n = 0;
        for (ApiMatch.Api a : r.apis.values()) {
            Set<String> t = new HashSet<>();
            a.calls.forEach(i -> t.add(truth.get(i)));
            n += t.size() - 1;
        }
        return n;
    }

    static int extra(ApiMatch.Result r, List<String> truth) {
        Map<String, Set<String>> by = new HashMap<>();
        r.keyOf.forEach((i, k) -> by.computeIfAbsent(truth.get(i), x -> new HashSet<>()).add(k));
        return by.values().stream().mapToInt(s -> s.size() - 1).sum();
    }

    /** Ticks only the values that really fill one variable; the others stay their own API. */
    static ApiMatch.Rule answer(ApiMatch.Ask q, List<Raw> calls, List<String> truth) {
        int d = q.prefix().isEmpty() ? 0 : q.prefix().length() - q.prefix().replace("/", "").length();
        Map<String, Set<String>> same = new TreeMap<>();
        Set<String> all = new TreeSet<>(q.values());
        all.addAll(q.apart().keySet());
        all.addAll(q.others());
        for (int i = 0; i < calls.size(); i++) {
            List<String> s = ApiMatch.segments(calls.get(i).path());
            if (s.size() > d && all.contains(s.get(d)) && ApiMatch.host(calls.get(i).host()).equals(q.host())) {
                same.computeIfAbsent(truth.get(i), k -> new TreeSet<>()).add(s.get(d));
            }
        }
        Set<String> yes = new TreeSet<>();
        for (Map.Entry<String, Set<String>> e : same.entrySet()) {
            String[] t = e.getKey().split("/", -1);     // random sites write their template in the answer
            if (t.length > d + 1 && t[d + 1].startsWith("{")) {
                yes.addAll(e.getValue());
            }
        }
        Set<String> no = new TreeSet<>(all);
        if (!yes.isEmpty()) {
            no.removeAll(yes);
            return new ApiMatch.Rule(q.host(), q.prefix(), q.var().isEmpty() ? "x" : q.var(), q.pieces(), yes, no, q.next(), false);
        }
        for (Set<String> s : same.values()) {
            yes = s.size() > yes.size() ? s : yes;
        }
        yes = new TreeSet<>(yes);
        for (boolean grown = yes.size() > 1; grown;) {
            grown = false;
            for (Set<String> s : same.values()) {
                if (s.size() > 1 && !Collections.disjoint(s, yes)) {
                    grown |= yes.addAll(s);
                }
            }
        }
        if (yes.size() < 2) {
            return ApiMatch.Rule.whole(q.host(), q.prefix(), "x", Set.of(), no, Set.of());
        }
        no.removeAll(yes);
        return new ApiMatch.Rule(q.host(), q.prefix(), q.var().isEmpty() ? "x" : q.var(), q.pieces(), yes, no, q.next(), false);
    }

    static final class Talk {
        ApiMatch.Result last;
        List<ApiMatch.Rule> rules = new ArrayList<>();
        int yes, no;
    }

    static Talk talk(List<Raw> calls, List<String> truth, Set<String> data, int minScore) {
        Talk t = new Talk();
        for (int round = 0; round < 40; round++) {
            t.last = run(calls, t.rules, data);
            List<ApiMatch.Rule> add = new ArrayList<>();
            for (ApiMatch.Ask q : t.last.asks) {
                if (q.score() >= minScore) {
                    ApiMatch.Rule r = answer(q, calls, truth);
                    if (!t.rules.contains(r)) {
                        add.add(r);
                        t.yes += r.yes().isEmpty() ? 0 : 1;
                        t.no += r.yes().isEmpty() ? 1 : 0;
                    }
                }
            }
            if (add.isEmpty()) {
                return t;
            }
            t.rules.addAll(add);
        }
        ok(false, "hỏi mãi không dừng");
        return t;
    }

    // ------------------------------------------------------------------ 1. the table
    record Case(String mode, String name, Set<String> data, List<String> truth, List<Raw> calls) {
    }

    static List<Case> table(Path file) throws Exception {
        List<Case> out = new ArrayList<>();
        for (String line : Files.readAllLines(file)) {
            if (line.startsWith("@")) {
                String[] p = line.substring(1).split("\\|");
                Set<String> data = p.length > 2 ? Set.of(p[2].trim().substring(5).split(",")) : Set.of();
                out.add(new Case(p[0].trim(), p[1].trim(), data, new ArrayList<>(), new ArrayList<>()));
            } else if (!line.isBlank() && !line.startsWith("#")) {
                String[] cut = line.split(" << ", 2), w = cut[0].trim().split(" +");
                Case c = out.get(out.size() - 1);
                c.truth.add(w[0]);
                c.calls.add(call(w[1], w[2], w[3], cut.length > 1 ? cut[1] : null));
            }
        }
        return out;
    }

    static void tableTest(Path file) throws Exception {
        Map<String, int[]> n = new TreeMap<>();
        for (Case c : table(file)) {
            ApiMatch.Result r = run(c.calls, List.of(), c.data);
            Talk t = talk(c.calls, c.truth, c.data, 0);
            String got = wrongMerges(r, c.truth) > 0 ? "GỘP NHẦM" : extra(r, c.truth) == 0 && r.asks.isEmpty() ? "gộp"
                    : extra(t.last, c.truth) == 0 && wrongMerges(t.last, c.truth) == 0 && !r.asks.isEmpty() ? "hỏi" : "tách";
            ok(wrongMerges(r, c.truth) == 0, "gộp nhầm tự động: " + c.name + " " + r.apis.keySet());
            ok(wrongMerges(t.last, c.truth) == 0, "gộp nhầm sau khi trả lời đúng: " + c.name);
            ok(got.equals(c.mode), c.name + ": cần " + c.mode + ", được " + got + "  " + r.apis.keySet() + "  hỏi=" + r.asks + " sau=" + t.last.apis.keySet());
            ok(r.keyOf.size() == c.calls.size() && r.apis.values().stream().mapToInt(a -> a.calls.size()).sum() == c.calls.size(), "mất lượt gọi: " + c.name);
            n.computeIfAbsent(c.mode, k -> new int[1])[0]++;
        }
        n.forEach((k, v) -> System.out.println("bảng khó, " + k + ": " + v[0]));
    }

    // ------------------------------------------------------------------ 2. random sites
    static void sites(int n, long from) {
        TreeMap<Integer, int[]> byScore = new TreeMap<>();
        List<String> notes = Collections.synchronizedList(new ArrayList<>());
        long[] z = java.util.stream.LongStream.range(from, from + n).parallel().mapToObj(seed -> {
            long[] o = new long[24];
            MadeUpSite t = MadeUpSite.make(seed, false);
            ApiMatch.Result r = run(t.calls, List.of(), t.data);
            o[0] = wrongMerges(r, t.truth);
            show("tự gộp nhầm, trang " + seed, r, t.truth, notes);
            o[1] = extra(r, t.truth);
            o[2] = new HashSet<>(t.truth).size();
            o[3] = t.calls.size();
            for (ApiMatch.Ask q : r.asks) {
                boolean no = answer(q, t.calls, t.truth).yes().isEmpty();
                synchronized (byScore) {
                    byScore.computeIfAbsent(q.score(), k -> new int[2])[no ? 1 : 0]++;
                }
            }
            Talk k = talk(t.calls, t.truth, t.data, 0);
            o[4] = wrongMerges(k.last, t.truth);
            show("nhầm sau khi trả lời, trang " + seed, k.last, t.truth, notes);
            o[5] = extra(k.last, t.truth);
            o[6] = k.yes;
            o[7] = k.no;
            // the hasty user: accepts every proposal as it stands
            List<ApiMatch.Rule> all = new ArrayList<>();
            r.asks.stream().filter(q -> q.likely()).forEach(q -> all.add(q.rule("x")));
            ApiMatch.Result hasty = run(t.calls, all, t.data);
            o[8] = wrongMerges(hasty, t.truth);
            later(t, seed, o, notes);
            // function numbers without any telling reply
            MadeUpSite b = MadeUpSite.make(seed, true);
            ApiMatch.Result br = run(b.calls, List.of(), b.data);
            o[9] = wrongMerges(br, b.truth);
            for (int i = 0; i < 3; i++) {
                int[] v = old(t, i > 0, i > 1);
                o[10 + 2 * i] = v[0];
                o[11 + 2 * i] = v[1];
            }
            return o;
        }).reduce(new long[24], (x, y) -> {
            long[] sum = x.clone();
            for (int i = 0; i < sum.length; i++) {
                sum[i] += y[i];
            }
            return sum;
        });
        notes.stream().sorted().limit(12).forEach(System.out::println);
        System.out.printf("%n%d trang ngẫu nhiên, %d API thật, %d lượt gọi%n", n, z[2], z[3]);
        System.out.printf("  V_16.12 mặc định:            gộp nhầm %d, dòng thừa %d%n", z[10], z[11]);
        System.out.printf("  V_16.12 bật nhận số / UUID:  gộp nhầm %d, dòng thừa %d%n", z[12], z[13]);
        System.out.printf("  V_16.12 nhận mọi gợi ý gộp:  gộp nhầm %d, dòng thừa %d%n", z[14], z[15]);
        System.out.printf("  mới, chưa trả lời câu nào:   gộp nhầm %d, dòng thừa %d%n", z[0], z[1]);
        System.out.printf("  mới, đã trả lời:             gộp nhầm %d, dòng thừa %d; %d câu đúng, %d câu thừa (%.1f câu / trang)%n", z[4], z[5], z[6], z[7], (z[6] + z[7]) / (double) n);
        System.out.printf("  mới, bấm Đồng ý không đọc (câu có đề nghị sẵn): gộp nhầm %d%n", z[8]);
        System.out.printf("  giá trị mới sau khi đã đánh dấu: %d giá trị được nhận vào biến, gộp nhầm %d, dòng thừa %d, hỏi thêm %d; bật \"nhận mọi giá trị\": gộp nhầm %d%n", z[18], z[16], z[17], z[19], z[20]);
        System.out.printf("  trang mù (số là hàm, trả lời không nói gì): gộp nhầm %d%n", z[9]);
        System.out.println("  điểm câu hỏi [đúng, thừa]: " + String.join("  ", byScore.entrySet().stream().map(e -> e.getKey() + ":" + Arrays.toString(e.getValue())).toList()));
        ok(z[0] == 0, "trang ngẫu nhiên: gộp nhầm tự động " + z[0]);
        ok(z[4] == 0, "trang ngẫu nhiên: gộp nhầm sau khi trả lời " + z[4]);
        ok(z[9] == 0, "trang mù: gộp nhầm " + z[9]);
        ok(z[16] == 0, "giá trị mới: gộp nhầm " + z[16]);
    }

    static void show(String what, ApiMatch.Result r, List<String> truth, List<String> notes) {
        for (ApiMatch.Api a : r.apis.values()) {
            Set<String> t = new TreeSet<>();
            a.calls.forEach(i -> t.add(truth.get(i)));
            if (t.size() > 1) {
                notes.add("  " + what + ": " + a.key() + "  <-  " + t);
            }
        }
    }

    /** Rules are answered on half of the traffic; then the other half arrives, with values and functions never seen. */
    static void later(MadeUpSite t, long seed, long[] o, List<String> notes) {
        Random r = new Random(seed * 31);
        List<Raw> half = new ArrayList<>();
        List<String> truth = new ArrayList<>();
        for (int i = 0; i < t.calls.size(); i++) {
            if (r.nextBoolean()) {
                half.add(t.calls.get(i));
                truth.add(t.truth.get(i));
            }
        }
        Talk k = talk(half, truth, t.data, 0);
        ApiMatch.Result all = run(t.calls, k.rules, t.data);
        o[16] = wrongMerges(all, t.truth);
        show("giá trị mới bị nuốt, trang " + seed, all, t.truth, notes);
        o[17] = extra(all, t.truth);
        o[18] = all.absorbed.values().stream().mapToInt(Map::size).sum();
        o[19] = all.asks.size() + all.later.size();
        List<ApiMatch.Rule> open = new ArrayList<>();
        k.rules.forEach(x -> open.add(x.yes().isEmpty() ? x : x.everything()));
        o[20] = wrongMerges(run(t.calls, open, t.data), t.truth);
    }

    // ------------------------------------------------------------------ 3. laws that must hold for any input
    static Set<Set<Integer>> partition(ApiMatch.Result r, int[] order) {
        Set<Set<Integer>> out = new HashSet<>();
        r.apis.values().forEach(a -> {
            Set<Integer> s = new TreeSet<>();
            a.calls.forEach(i -> s.add(order[i]));
            out.add(s);
        });
        return out;
    }

    static int[] order(int n, Random r) {
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            l.add(i);
        }
        if (r != null) {
            Collections.shuffle(l, r);
        }
        return l.stream().mapToInt(i -> i).toArray();
    }

    static void laws(int n, long from) {
        String[] bits = {"a", "1", "1001", "{id}", "%2F", "%", "%zz", "..", "", ";x=1", "é", "A-1", "api", "v1", "null", "Orders(1)", "a:b", "1:b", "x.json", "*", "$", "\\E", "0123456789abcdef0123", "2026-01-01", "+", "%20", "🙂", "a,b", "1,2", "step", "{", "}", "a=1", "export"};
        java.util.stream.LongStream.range(from, from + n).parallel().forEach(seed -> {
            Random r = new Random(seed);
            MadeUpSite t = MadeUpSite.make(seed, false);
            for (int i = 0; i < 40; i++) {
                StringBuilder p = new StringBuilder(r.nextInt(9) == 0 ? "" : "/");
                for (int k = r.nextInt(5); k >= 0; k--) {
                    p.append(bits[r.nextInt(bits.length)]).append(r.nextInt(4) > 0 ? "/" : "");
                }
                t.calls.add(call(r.nextBoolean() ? "GET" : "post", p.toString().startsWith("//") ? "/." + p : p.toString(), new String[] {"-", "ok", "m1", "csv", "404", "list:m2"}[r.nextInt(6)],
                        new String[] {null, "{", "a=1&b", "{\"cmd\":1}", "[]", "<a>", "H:SOAPAction=\"\""}[r.nextInt(7)]));
                t.truth.add("rác " + i);
            }
            int size = t.calls.size();
            ApiMatch.Result one = run(t.calls, List.of(), t.data);
            int held = one.apis.values().stream().mapToInt(a -> a.calls.size()).sum();
            synchronized (ApiMatchBench.class) {
                ok(held == size && one.keyOf.size() == size, "luật 1, không mất lượt gọi nào: trang " + seed);
            }
            int[] o = order(size, r);
            List<Raw> mixed = new ArrayList<>();
            for (int i : o) {
                mixed.add(t.calls.get(i));
            }
            Set<Set<Integer>> base = partition(one, order(size, null));
            boolean sameOrder = partition(run(mixed, List.of(), t.data), o).equals(base);
            List<ApiMatch.Rule> rules = new ArrayList<>();
            one.asks.forEach(q -> rules.add(q.rule("x")));
            one.later.forEach(q -> rules.add(q.rule("y")));
            ApiMatch.Result with = run(t.calls, rules, t.data);
            List<ApiMatch.Rule> back = new ArrayList<>(rules);
            Collections.shuffle(back, r);
            boolean ruleOrder = partition(run(mixed, back, t.data), o).equals(partition(with, order(size, null)));
            boolean undo = partition(run(t.calls, List.of(), t.data), order(size, null)).equals(base);
            // twice the same traffic is the same list
            List<Raw> twice = new ArrayList<>(t.calls);
            twice.addAll(t.calls);
            boolean same = run(twice, rules, t.data).apis.keySet().equals(with.apis.keySet());
            boolean method = with.apis.values().stream().allMatch(a -> a.calls.stream().allMatch(i -> t.calls.get(i).method().equalsIgnoreCase(a.method)
                    && ApiMatch.host(t.calls.get(i).host()).equals(a.host)));
            synchronized (ApiMatchBench.class) {
                ok(sameOrder, "luật 2, đảo thứ tự bắt: trang " + seed);
                ok(ruleOrder, "luật 3, đảo thứ tự luật: trang " + seed);
                ok(undo, "luật 4, bỏ luật thì về như cũ: trang " + seed);
                ok(same, "luật 5, bắt lại lần nữa không thêm dòng: trang " + seed);
                ok(method, "luật 6, không gộp khác method hay khác host: trang " + seed);
            }
        });
    }

    // ------------------------------------------------------------------ 4. what the user marks by hand
    static ApiMatch.Rule mark(String prefix, String name, String yes, String keep, String next) {
        return ApiMatch.Rule.whole("shop.example.test", prefix, name, set(yes), set(keep), set(next));
    }

    static Set<String> set(String s) {
        return s.isEmpty() ? Set.of() : new TreeSet<>(Arrays.asList(s.split(" ")));
    }

    static String keys(List<ApiMatch.Rule> rules, String... lines) {
        List<Raw> calls = new ArrayList<>();
        for (String l : lines) {
            String[] w = l.split(" ");
            Raw c = call(w[0], w[1], w.length > 2 ? w[2].split(":khac")[0] : "-", null);
            boolean own = c.body() != null && !w[2].endsWith(":khac");      // a detail names itself
            calls.add(!own ? c : new Raw(c.src(), c.method(), c.host(), c.path(), c.status(), c.type(),
                    c.body().replace("_f1\":1", "_f1\":\"" + w[1].substring(w[1].lastIndexOf('/') + 1) + "\""), null, Map.of()));
        }
        return String.join(" | ", run(calls, rules, Set.of()).apis.keySet()).replace(" shop.example.test", "");
    }

    static void eq(String got, String want, String what) {
        ok(got.equals(want), what + "\n        được " + got + "\n        cần  " + want);
    }

    static void marks() {
        var s = mark("/api", "session", "binh an", "", "a");
        eq(keys(List.of(s), "GET /api/binh/a/x", "GET /api/an/a/x", "GET /api/config/a", "GET /api/users/list"),
                "GET /api/config/a | GET /api/users/list | GET /api/{session}/a/x", "đánh dấu session, hàm khác đứng ngoài");
        var c = mark("/api/{session}/a", "category", "sach but", "", "b");
        eq(keys(List.of(s, c), "GET /api/binh/a/sach/b/1", "GET /api/an/a/but/b/1"), "GET /api/{session}/a/{category}/b/1", "hai biến chồng nhau");
        eq(keys(List.of(c, s), "GET /api/binh/a/sach/b/1", "GET /api/an/a/but/b/1"), "GET /api/{session}/a/{category}/b/1", "hai biến, đảo thứ tự luật");
        var before = mark("/api/binh/a", "category", "sach but", "", "b");
        eq(keys(List.of(before, s), "GET /api/binh/a/sach/b/1", "GET /api/an/a/but/b/1"), "GET /api/{session}/a/{category}/b/1", "luật dưới viết trước khi có luật trên");
        eq(keys(List.of(s), "GET /api/binh/a/x", "GET /api/minh/a/x"), "GET /api/{session}/a/x", "giá trị mới, phía sau quen: nhận");
        eq(keys(List.of(s), "GET /api/binh/a/x", "GET /api/minh/z/x"), "GET /api/minh/z/x | GET /api/{session}/a/x", "giá trị mới, phía sau lạ: không nhận");
        eq(keys(List.of(s), "GET /api/binh/a/x", "GET /api/export/a/x"), "GET /api/export/a/x | GET /api/{session}/a/x", "giá trị mới là tên hàm: không nhận");
        var u = mark("/api/users", "user", "binh an", "me", "$ orders");
        eq(keys(List.of(u), "GET /api/users/binh user", "GET /api/users/an user", "GET /api/users/me user"), "GET /api/users/me | GET /api/users/{user}", "me đã giữ riêng dù trả về y hệt");
        eq(keys(List.of(u), "GET /api/users/binh user", "GET /api/users/minh user"), "GET /api/users/{user}", "giá trị mới, trả về giống và nhắc lại chính nó: nhận");
        eq(keys(List.of(u), "GET /api/users/binh user", "GET /api/users/biggest user:khac"), "GET /api/users/biggest | GET /api/users/{user}", "chữ thường trả về giống nhưng không nhắc lại chính nó: hỏi");
        eq(keys(List.of(u), "GET /api/users/binh user", "GET /api/users/roster"), "GET /api/users/roster | GET /api/users/{user}", "giá trị mới, không có bằng chứng: không nhận");
        eq(keys(List.of(u), "GET /api/users/binh user", "GET /api/users/roster table"), "GET /api/users/roster | GET /api/users/{user}", "giá trị mới, trả về khác: không nhận");
        eq(keys(List.of(u.everything()), "GET /api/users/binh user", "GET /api/users/roster"), "GET /api/users/{user}", "bật nhận mọi giá trị: nhận cả khi chưa có bằng chứng");
        eq(keys(List.of(u.everything()), "GET /api/users/binh user", "GET /api/users/roster table"), "GET /api/users/roster | GET /api/users/{user}", "bật nhận mọi giá trị: trả về khác hẳn vẫn để riêng");
        eq(keys(List.of(u.everything()), "GET /api/users/binh user", "GET /api/users/me user"), "GET /api/users/me | GET /api/users/{user}", "bật nhận mọi giá trị: đã giữ riêng thì vẫn riêng");
        eq(keys(List.of(u), "GET /api/users/binh user", "DELETE /api/users/binh ok", "DELETE /api/users/an ok"), "DELETE /api/users/{user} | GET /api/users/{user}", "một lần đánh dấu dùng cho mọi method");
        eq(keys(List.of(u), "GET //khac.example.test/api/users/binh user"), "GET khac.example.test /api/users/binh", "luật của host này không dùng cho host khác");
        var any = ApiMatch.Rule.whole("*", "/api/users", "user", set("binh an"), Set.of(), set("$"));
        eq(keys(List.of(any), "GET //khac.example.test/api/users/binh user", "GET /api/users/an user"), "GET khac.example.test /api/users/{user} | GET /api/users/{user}", "luật cho mọi host: áp dụng nhưng không gộp hai host");
        eq(keys(List.of(any, mark("/api/users", "x", "", "an", "")), "GET /api/users/binh user", "GET /api/users/an user"), "GET /api/users/an | GET /api/users/{user}", "giữ riêng của host thắng luật chung");
        var part = new ApiMatch.Rule("shop.example.test", "/api/files", "so", List.of("don-", ".json"), set("don-a.json don-b.json"), Set.of(), set("$"), false);
        eq(keys(List.of(part), "GET /api/files/don-a.json f", "GET /api/files/don-b.json f", "GET /api/files/phieu-a.json f"), "GET /api/files/don-{so}.json | GET /api/files/phieu-a.json", "bôi đen một phần của đoạn");
        eq(keys(List.of(part), "GET /api/files/don-a.json f", "GET /api/files/don-c.json f", "GET /api/files/don-c.xml f"), "GET /api/files/don-c.xml | GET /api/files/don-{so}.json", "bôi đen một phần: giá trị mới cùng khuôn");
        eq(keys(List.of(u.everything()), "GET /api/users/binh user", "GET /api/users/minh/la"), "GET /api/users/{user} | GET /api/users/{user}/la", "bật nhận mọi giá trị: nhận cả khi phía sau lạ");
        var head = new ApiMatch.Rule("shop.example.test", "/api/f", "ten", List.of("", ".pdf"), set("a.pdf"), Set.of(), set("$"), false);
        eq(keys(List.of(head), "GET /api/f/a.pdf pdf", "GET /api/f/export.pdf pdf", "GET /api/f/b.xml"), "GET /api/f/b.xml | GET /api/f/export.pdf | GET /api/f/{ten}.pdf", "bôi đen phần đầu của tên file: tên file mới chưa có bằng chứng thì hỏi");
        eq(keys(List.of(mark("/api/u", "x", "p q", "", "$"), mark("/api/u/p-1", "y", "k", "", "$")), "GET /api/u/p", "GET /api/u/p-1/k"), "GET /api/u/p-1/{y} | GET /api/u/{x}", "luật dưới không bị kéo vào biến khi giá trị trên chưa được duyệt");
        var odd = new ApiMatch.Rule("shop.example.test", "/api/x", "q", List.of("a.b(", ")"), set("a.b(k)"), Set.of(), set("$"), false);
        eq(keys(List.of(odd), "GET /api/x/a.b(k)", "GET /api/x/aXb(k)"), "GET /api/x/a.b({q}) | GET /api/x/aXb({id})", "ký tự đặc biệt không thành mẫu regex");
        var two = new ApiMatch.Rule("shop.example.test", "/api/x", "q", List.of("", "-to-", ""), set("vnd-to-usd"), Set.of(), set("$"), false);
        eq(keys(List.of(two), "GET /api/x/vnd-to-usd r", "GET /api/x/eur-to-jpy r", "GET /api/x/tong"), "GET /api/x/tong | GET /api/x/{q}-to-{q}", "hai biến trong một đoạn");
        eq(keys(List.of(two, mark("/api/x", "w", "vnd-to-usd le", "", "$")), "GET /api/x/vnd-to-usd r", "GET /api/x/le r"), "GET /api/x/{q}-to-{q} | GET /api/x/{w}", "luật cụ thể hơn được xét trước");
        eq(keys(List.of(mark("/api/orders", "id", "1001 1002", "", "$")), "GET /api/orders/1001", "GET /api/orders/7", "GET /api/orders/roster"), "GET /api/orders/roster | GET /api/orders/{id}", "đã duyệt số: số mới nhận, chữ mới không");
        ApiMatch.Result r = run(List.of(call("GET", "/api/users/list", "list:user", null), call("GET", "/api/orders/list", "list:order", null)), List.of(mark("/api", "x", "users orders", "", "list")), Set.of());
        ok(r.conflicts.toString().contains("/api/{x}") && r.apis.size() == 1, "người dùng đánh dấu nhầm hai chức năng: phải cảnh báo " + r.conflicts);
        eq(keys(List.of(mark("", "tenant", "congty-a congty-b", "", "api")), "GET /congty-a/api/x", "GET /congty-b/api/x", "GET /health"), "GET /health | GET /{tenant}/api/x", "biến ngay đầu path");
        eq(keys(List.of(mark("/api/a%2Fb", "x", "p q", "", "$")), "GET /api/a%2Fb/p", "GET /api/a%2Fb/q"), "GET /api/a%2Fb/{x}", "luật nằm dưới đoạn có %2F");
        // one address, several functions
        List<Raw> one = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            one.add(call("POST", "/api/gw", i % 2 == 0 ? "balance" : "transfer", "{\"mid\":\"" + (i % 2 == 0 ? "M1" : "M2") + "\",\"n\":" + i + "}"));
        }
        r = run(one, List.of(), Set.of());
        ok(r.splits.size() == 1 && r.splits.get(0).param().equals("mid"), "một địa chỉ nhiều chức năng: phải chỉ ra trường mid " + r.splits);
    }

    // ------------------------------------------------------------------ the small parts, one by one
    static Raw raw(String method, String path, int status, String type, String body, String req, String... header) {
        return new Raw("H", method, "shop.example.test", path, status, type, body, req, header.length == 0 ? Map.of() : Map.of(header[0], header[1]));
    }

    static void op(String want, String path, String req, String... header) {
        eq(operation(raw("POST", path, 200, null, null, req, header)), want, "tên thao tác của " + path + " " + req);
    }

    static void small() {
        String[][] kinds = {{"NUMBER", "1 0 -5 +84901234567 202613 202601 99999999999999999999"}, {"DATE", "2026-01-31 2026-01 20260131 2026.01.31 31-12-2026 2026-01-01T10:20:30Z"},
                {"VERSION", "v1 V2 v1.2 v2beta v3-rc1 2.0 1.10 10.77"}, {"EMAIL", "a@b.vn an.nguyen+1@example.test"}, {"LIST", "1,2 1;2;3 1|2"}, {"COORD", "10.7769 106.7 10.77,106.70 -1.5"},
                {"RANDOM", "550e8400-e29b-41d4-a716-446655440000 {550e8400-e29b-41d4-a716-446655440000} 0x0123456789abcdef 507f1f77bcf86cd799439011 01ARZ3NDEKTSV4RRFFQ69G5FAV"},
                {"MAYBE_RANDOM", "a8Kd92mQ x9Kq2Lm7"}, {"LOCALE", "vi en-US ja_JP"}, {"JUNK", "undefined NULL NaN {id} :id ${id} <id> [object%20Object]"},
                {"TEXT", "áo%20thun a%2Fb ~admin @me"}, {"CODE", "ORD-10234 ipv46 s8k22"}, {"WORD", "export danh-sach getOrderHistoryV2 cafe oauth2 users"}, {"EMPTY", ""}};
        for (String[] k : kinds) {
            for (String v : k[1].split(" ", -1)) {
                eq(ApiMatch.kind(ApiMatch.decode(v)).name(), k[0], "loại của giá trị \"" + v + "\"");
            }
        }
        op("", "/x", null);
        op("graphql GetUser", "/graphql", "{\"operationName\":\"GetUser\"}");
        op("graphql GetUser", "/graphql", "{\"query\":\"query GetUser{user{id}}\"}");
        op("graphql {user}", "/graphql", "{\"query\":\"{ me: user(id:1){id} }\"}");
        op("graphql {user}", "/graphql", "{\"query\":\"GetUser{user{id}}\"}");
        op("", "/x?action=a@b.vn&cmd=2026-01-01", null);
        op("graphql ?", "/graphql", "{\"query\":\"{ \"}");
        op("graphql A + graphql B", "/graphql", "[{\"operationName\":\"B\"},{\"operationName\":\"A\"},5]");
        op("graphql #abc", "/graphql", "{\"operationName\":\"\",\"extensions\":{\"persistedQuery\":{\"sha256Hash\":\"abc\"}}}");
        op("", "/graphql", "{\"extensions\":{\"x\":1}}");
        op("", "/search", "{\"query\":\"ao thun\"}");
        op("rpc user.get", "/rpc", "{\"method\":\"user.get\",\"params\":[]}");
        op("rpc user.get", "/rpc", "{\"jsonrpc\":\"2.0\",\"method\":\"user.get\"}");
        op("method=cash", "/pay", "{\"method\":\"cash\"}");
        op("cmd=1.5", "/gw", "{\"cmd\":1.5,\"x\":true,\"y\":{\"a\":1}}");
        op("", "/gw", "{\"cmd\":\"\"}");
        op("", "/gw", "{\"cmd\":\"undefined\"}");
        op("", "/gw", "{\"cmd\":\"550e8400-e29b-41d4-a716-446655440000\"}");
        op("", "/gw", "{\"cmd\":12345678}");
        op("", "/gw", "{\"cmd\":\"" + "x".repeat(61) + "\"}");
        op("", "/gw", "{ hỏng");
        op("as DELETE", "/x?_method=delete&_method=", null);
        op("", "/x?operationName=&action=", null);
        op("", "/x", null, "X-HTTP-Method-Override", " ");
        op("", "/x", null, "x-http-method-override", "post");
        op("as PUT", "/x", null, "x-http-method-override", "put");
        op("soap GetUser", "/ws", "<Envelope><Body><GetUser/></Body></Envelope>", "SOAPAction", "\"\"");
        op("", "/ws", "<a/>");
        String[][] shapes = {{"", "[]"}, {"text", "[]", "{ hỏng", "application/json"}, {"csv", "[]", "a,b", "text/csv"}, {"", "[]", "abc", "text/plain"}, {"", "[]", "abc", null}, {"json", "[]", "{\"data\":\"x\",\"code\":0}", null},
                {"json", "[a, a.b, a.b.c]", "{\"a\":{\"b\":{\"c\":{\"d\":1}}}}", null}, {"json", "[[].id]", "[{\"id\":1},2]", null}, {"json", "[m, m.{}]", "{\"m\":{\"1001\":1,\"1002\":2}}", null}, {"json", "[[].id]", "{\"data\":{\"items\":[{\"id\":1}],\"total\":3}}", null}};
        for (String[] x : shapes) {
            ApiMatch.Shape got = shapeOf(raw("GET", "/x", 200, x.length > 3 ? x[3] : null, x.length > 2 ? x[2] : null, null));
            eq(got.kind() + " " + got.keys(), x[0] + " " + x[1], "kiểu trả về của " + (x.length > 2 ? x[2] : null));
        }
        for (int st : new int[] {0, 199, 302, 404, 500}) {
            eq(shapeOf(raw("GET", "/x", st, null, "{\"a\":1}", null)).kind(), "", "status " + st + " không phải bằng chứng");
        }
        eq(shapeOf(raw("GET", "/x", 200, null, " ", null)).kind(), "", "thân rỗng không phải bằng chứng");
        String[][] cmp = {{"1", "a b c d", "a b c d"}, {"1", "a b c d e", "a b c d"}, {"0", "a b", "a b"}, {"0", "a b c", "a b c d e f g h i"}, {"0", "a b c d", "a b x y"}, {"0", "a b c d e", "a b c x y"}, {"-1", "a b c d", "a x y z"}, {"-1", "a", "b"}, {"0", "", "a"}, {"0", "a", ""}};
        for (String[] c : cmp) {
            eq("" + ApiMatch.compare(new ApiMatch.Shape("json", set(c[1])), new ApiMatch.Shape("json", set(c[2]))), c[0], "so hai trả lời [" + c[1] + "] và [" + c[2] + "]");
        }
        eq("" + ApiMatch.compare(new ApiMatch.Shape("csv", Set.of()), new ApiMatch.Shape("json", Set.of())), "-1", "csv khác json");
        eq("" + ApiMatch.compare(new ApiMatch.Shape("csv", Set.of()), ApiMatch.Shape.NONE), "0", "không biết thì không kết luận");
        eq("" + ApiMatch.compare(ApiMatch.Shape.NONE, new ApiMatch.Shape("csv", Set.of())), "0", "không biết thì không kết luận");
        String[][] paths = {{"[a, b]", "https://x.example.test/a/b?c=/d#e"}, {"[]", "http://x.example.test"}, {"[a b, c/d]", "/a%20b/c%2Fd/"}, {"[a, , b]", "/a//b"}, {"[a;color;size, b]", "/a;color=red;;size=3/b;PHPSESSID=1"}, {"[%zz]", "/%zz"}, {"[a+b]", "/a+b"}, {"[x]", "x"}, {"[]", "?a=1"}};
        for (String[] x : paths) {
            eq(ApiMatch.segments(x[1]).toString(), x[0], "tách đoạn của " + x[1]);
        }
        String big = "{\"name\":\"binh\",\"menu\":[{\"code\":\"roster\"}],\"roleName\":\"kho\",\"list\":[\"an\",\" \",\"" + "x".repeat(81) + "\",3],\"a\":{\"b\":{\"c\":{\"d\":{\"e\":{\"f\":{\"g\":\"sau\"}}}}}}}";
        eq(new TreeSet<>(dataOf(List.of(raw("GET", "/x", 200, null, big, null), raw("GET", "/x", 404, null, "{\"a\":\"loi\"}", null), raw("GET", "/x", 100, null, "{\"a\":\"loi\"}", null), raw("GET", "/x", 200, null, "{hỏng", null),
                raw("GET", "/x", 200, null, "[\"mang\"]", null), raw("GET", "/x", 200, null, "chu", null), raw("GET", "/x", 200, null, null, null)))).toString(), "[an, binh, mang]", "dữ liệu lấy từ trả lời: không lấy tên trong menu, quyền, lỗi");
        eq(fieldsOf(raw("POST", "/x?a=1&b&=2&long=" + "y".repeat(90), 200, null, null, "{\"c\":true,\"d\":null,\"e\":2,\"f\":[1]}")).toString(), "{a=1, c=true, e=2}", "trường của request JSON");
        eq(fieldsOf(raw("POST", "/x", 200, null, null, "a=1&b=x%20y")).toString(), "{a=1, b=x y}", "trường của form");
        eq(fieldsOf(raw("POST", "/x", 200, null, null, "{hỏng")).toString(), "{}", "thân hỏng không có trường");
        eq(fieldsOf(raw("POST", "/x", 200, null, null, "<a>")).toString() + fieldsOf(raw("POST", "/x", 200, null, null, "[1]")), "{}{}", "XML và mảng không có trường");
        for (String w : "export me danh-sach getList export-excel createOrder order-list tim-kiem tim-kiem-nang-cao thongKe my-orders order-history thong-ke-theo-ngay".split(" ")) {
            ok(ApiMatch.routeWord(w) > 0, "phải coi là tên hàm: " + w);
        }
        for (String w : "binh ao-thun-nam iphone-15 nguyen-van-a hanoi a-b-c-d-export".split(" ")) {
            ok(ApiMatch.routeWord(w) == 0, "không được coi là tên hàm: " + w);
        }
        // the splitting parameter must decide the reply, always be there, and repeat
        String[][] split = {{"1", "a:1:balance a:2:transfer a:1:balance a:2:transfer"}, {"0", "a:1:balance a:2:transfer a:1:transfer a:2:balance"}, {"0", "a:1:balance b:2:transfer a:1:balance b:2:transfer"},
                {"0", "a:1:balance a:2:transfer a:3:balance a:4:transfer a:5:balance"}, {"0", "a:1:balance a:1:balance"}, {"0", "a:1:balance a:2:balance"}, {"1", "a:1:balance a:2:transfer"}, {"0", "a:1:empty a:2:transfer"}, {"0", "a:1:balance a:2:transfer a:3:balance"}, {"0", "a:1:balance a:2:transfer b:1:transfer"}};
        for (String[] x : split) {
            List<Raw> l = new ArrayList<>();
            for (String c : x[1].split(" ")) {
                String[] w = c.split(":");
                l.add(call("POST", "/api/gw?" + w[0] + "=" + w[1], w[2], null));
            }
            eq("" + run(l, List.of(), Set.of()).splits.size(), x[0], "tìm trường quyết định chức năng: " + x[1]);
        }
        List<Raw> sorts = new ArrayList<>();
        for (String v : "1001 1002 2026-01-01 2026-01-02 550e8400-e29b-41d4-a716-446655440000 a@b.vn".split(" ")) {
            sorts.add(call("GET", "/api/x/" + v, v.startsWith("2026") ? "khac" : v.contains("@") ? "-" : "order", null));
        }
        eq(run(sorts, List.of(), Set.of()).apis.keySet().toString().replace(" shop.example.test", ""), "[GET /api/x/{date}, GET /api/x/{email}, GET /api/x/{id}]", "bốn loại ID ở cùng một chỗ");
        ApiMatch.Result lines = run(List.of(Raw.line("S", "GET", "Shop.Example.Test.:443", "/api/orders/1001"), call("GET", "/api/orders/1002", "order", null), call("GET", "/api/orders/1003", "order", null)), List.of(), Set.of());
        ok(lines.apis.size() == 1 && !lines.apis.values().iterator().next().unproven, "dòng server và history về cùng một API " + lines.apis.keySet());
        ApiMatch.Result keyOnly = run(List.of(call("GET", "/api/f/550e8400-e29b-41d4-a716-446655440000", "-", null), call("GET", "/api/f/550e8400-e29b-41d4-a716-446655440001", "-", null)), List.of(), Set.of());
        ok(keyOnly.apis.size() == 1 && keyOnly.apis.values().iterator().next().unproven, "gộp mà chưa có trả lời chứng minh thì phải gắn cờ");
    }

    // ------------------------------------------------------------------ what each question says: found by breaking the code on purpose
    static String asks(Set<String> data, List<ApiMatch.Rule> rules, String... lines) {
        List<Raw> calls = new ArrayList<>();
        for (String l : lines) {
            String[] w = l.split(" ", 4);
            calls.add(w.length > 3 ? raw(w[0], w[1], Integer.parseInt(w[2]), "application/json", w[3], null) : call(w[0], w[1], w.length > 2 ? w[2] : "-", null));
        }
        return String.join(" | ", run(calls, rules, data).asks.stream().map(a -> a.prefix() + "/" + String.join("*", a.pieces()) + " " + a.values() + " riêng" + a.apart().keySet() + " biến=" + a.var() + " vì " + a.why()).toList());
    }

    static void has(String got, String... want) {
        for (String w : want) {
            ok(w.startsWith("!") ? !got.contains(w.substring(1)) : got.contains(w), "câu hỏi phải " + (w.startsWith("!") ? "không có " : "có ") + w + "\n        được " + got);
        }
    }

    static void evidence() {
        for (String[] k : new String[][] {{"CODE", "ab12cd34 Order12Detail34List"}, {"WORD", "aBcDeFgH"}}) {
            for (String v : k[1].split(" ")) {
                eq(ApiMatch.kind(v).name(), k[0], "loại của giá trị \"" + v + "\"");
            }
        }
        for (String[] c : new String[][] {{"1", "a b c", "a b c"}, {"1", "a b c d x", "a b c d y"}, {"1", "a b c d", "a b c d e f g h i j"}}) {
            eq("" + ApiMatch.compare(new ApiMatch.Shape("json", set(c[1])), new ApiMatch.Shape("json", set(c[2]))), c[0], "ngưỡng so hai trả lời [" + c[1] + "] và [" + c[2] + "]");
        }
        eq(ApiMatch.segments("/%6de").toString(), "[me]", "ký tự mã hóa ở ngay đầu đoạn");
        eq("" + dataOf(List.of(raw("GET", "/x", 200, null, "{\"a\":\"" + "y".repeat(80) + "\"}", null))).size(), "1", "giá trị dài đúng 80 ký tự vẫn là dữ liệu");
        eq(fieldsOf(raw("POST", "/x", 200, null, null, "{\"u\":\"a=1&b=2\"}")).toString(), "{u=a=1&b=2}", "JSON có dấu = và & không bị đọc như form");
        eq(fieldsOf(raw("POST", "/x", 200, null, null, "<a b=\"1\" c=\"2\"/>")).toString(), "{}", "XML có dấu = không bị đọc như form");

        // a new value under a mark: what counts as evidence
        var u = mark("/api/users", "user", "binh an", "", "$");
        eq(keys(List.of(u), "GET /api/users/binh", "GET /api/users/roster 404"), "GET /api/users/roster | GET /api/users/{user}", "giá trị mới chỉ có trả lời lỗi: không nhận");
        for (String[] x : new String[][] {{"404", "{\"username\":\"roster\"}", "lời báo lỗi nhắc lại giá trị"}, {"200", "{\"menu\":[{\"code\":\"roster\"}],\"a\":1}", "giá trị chỉ có trong menu"}}) {
            var r = run(List.of(call("GET", "/api/users/binh", "-", null), raw("GET", "/api/users/roster", Integer.parseInt(x[0]), "application/json", x[1], null)), List.of(u), Set.of());
            ok(r.apis.size() == 2, x[2] + " không phải bằng chứng " + r.apis.keySet());
        }
        var r = run(List.of(call("GET", "/api/users/binh", "-", null), call("GET", "/api/users/order-history", "-", null)), List.of(u), Set.of("order-history"));
        ok(r.apis.size() == 2, "tên giống hàm, chưa có trả lời thì phải hỏi dù chữ đó có trong dữ liệu " + r.apis.keySet());
        r = run(List.of(call("GET", "/api/users/binh", "user", null), call("GET", "/api/users/minh", "user", null), call("GET", "/api/users/lan", "-", null)), List.of(u), set("minh lan"));
        eq(r.absorbed.toString(), "{shop.example.test /api/users/{user}={lan=false, minh=true}}", "giá trị mới được nhận phải ghi lại, kèm có trả lời chứng minh hay không");

        // certain IDs
        eq(keys(List.of(), "GET /api/12/x order", "GET /api/13/x order"), "GET /api/12/x | GET /api/13/x", "số hai chữ số ngay sau gốc có thể là phiên bản");
        has(asks(Set.of(), List.of(), "GET /api/shop/orders/11", "GET /api/shop/orders/12"), "số nhỏ, chưa có trả lời");
        has(asks(Set.of(), List.of(), "GET /api/shop/orders/111", "GET /api/shop/orders/112"), "là số nhưng chưa có trả lời", "!số nhỏ");
        r = run(List.of(call("GET", "/api/f/550e8400-e29b-41d4-a716-446655440000", "-", null)), List.of(), Set.of());
        ok(!r.apis.values().iterator().next().unproven, "chỉ có một giá trị thì chưa gộp gì, không gắn cờ");
        String two = asks(Set.of(), List.of(), "POST /api/shop/don/1001:cancel", "POST /api/shop/don/1002:cancel", "POST /api/shop/don/1001:confirm", "POST /api/shop/don/1002:confirm");
        has(two, "/api/shop/don/*:cancel [1001:cancel, 1002:cancel]", "/api/shop/don/*:confirm [1001:confirm, 1002:confirm]");

        // what a question proposes and why
        String me = asks(Set.of(), List.of(), "GET /api/shop/users/binh user", "GET /api/shop/users/an user", "GET /api/shop/users/me user");
        has(me, "[an, binh] riêng[me]", "trả về cùng một kiểu dữ liệu", "!do bạn đánh dấu", "!chỗ này đã có biến", "!giá trị khác nhau ở cùng một chỗ", "!có trong dữ liệu");
        has(asks(set("my-orders"), List.of(), "GET /api/shop/list/an user", "GET /api/shop/list/binh user", "GET /api/shop/list/my-orders user"), "[an, binh] riêng[my-orders]");
        has(asks(Set.of(), List.of(), "GET /api/shop/list/binh 200 {\"name\":\"binh\",\"b\":1,\"c\":2}", "GET /api/shop/list/my-orders 200 {\"name\":\"my-orders\",\"b\":1,\"c\":2}"), "[binh, my-orders] riêng[]", "2 giá trị có trong dữ liệu");
        has(asks(Set.of(), List.of(), "GET /api/shop/t/a user", "GET /api/shop/t/b user", "GET /api/shop/t/c user", "GET /api/shop/t/d user", "GET /api/shop/t/e user", "GET /api/shop/t/f user", "GET /api/shop/t/g user", "GET /api/shop/t/h user"), "8 giá trị khác nhau");
        eq(asks(Set.of(), List.of(), "GET /api/shop/orders/1001 order", "GET /api/shop/orders/1002 order", "GET /api/shop/orders/me order"), "", "cạnh {id} chỉ có một tên hàm: không hỏi");
        eq(asks(Set.of(), List.of(), "GET /api/shop/roster 200 {\"a\":1,\"b\":1,\"c\":1,\"d\":1}", "GET /api/shop/ledger 200 {\"a\":1,\"b\":1,\"x\":1,\"y\":1}"), "", "trả lời chỉ giống một nửa: không coi là cùng kiểu, không hỏi");
        eq(asks(Set.of(), List.of(), "GET /api/shop/x/2026-01-01/a", "GET /api/shop/x/550e8400-e29b-41d4-a716-446655440000/b"), "", "hai loại ID nhưng phía sau khác nhau: không hỏi");
        has(asks(Set.of(), List.of(), "GET /api/shop/x/2026-01-01/a", "GET /api/shop/x/550e8400-e29b-41d4-a716-446655440000/a"), "hai loại ID đứng ở cùng một chỗ");

        has(asks(Set.of(), List.of(), "GET /api/shop/x/1001 order", "GET /api/shop/x/1002 order", "GET /api/shop/x/binh order"), "biến=id", "chỗ này đã có biến {id}", "!hai loại ID");
        has(asks(Set.of(), List.of(), "GET /api/shop/x/550e8400-e29b-41d4-a716-446655440000 order", "GET /api/shop/x/550e8400-e29b-41d4-a716-446655440001 order", "GET /api/shop/x/binh order"), "biến=key");
        eq(asks(Set.of(), List.of(), "GET /api/shop/orders/1001/t", "GET /api/shop/products/2002/t"), "", "chữ đứng ngay trước một ID là tên đối tượng: không hỏi");
        has(asks(Set.of(), List.of(), "GET /api/shop/orders/1001/t order", "GET /api/shop/products/2002/t order"), "[orders, products]", "trừ điểm: đứng ngay trước một ID");
        has(asks(Set.of(), List.of(), "GET /api/shop/x/binh user", "GET /api/shop/x/an user", "GET /api/shop/x/binh/hoa/la", "GET /api/shop/x/an/canh/re"), "[an, binh]", "!phía sau lặp lại", "!phía sau có cùng");
        has(asks(Set.of(), List.of(), "GET /api/shop/x/:id", "GET /api/shop/x/kx72ab"), "[:id, kx72ab]");

        // marks: a new value behind another path, of another sort, or in a partly marked segment
        var s1 = mark("/api", "session", "binh", "", "a");
        eq(asks(Set.of(), List.of(s1), "GET /api/binh/a/x", "GET /api/minh/z/x"), "", "phía sau không liên quan tới chỗ đã đánh dấu: không hỏi");
        eq(keys(List.of(s1), "GET /api/binh/a/x", "GET /api/minh/a/y"), "GET /api/minh/a/y | GET /api/{session}/a/x", "phía sau chỉ giống đoạn đầu: chưa đủ bằng chứng");
        var c1 = mark("/api/t", "ma", "kx72ab", "", "$");
        eq(keys(List.of(c1), "GET /api/t/kx72ab", "GET /api/t/pq19zt"), "GET /api/t/pq19zt | GET /api/t/{ma}", "mã cùng kiểu nhưng không có trả lời: hỏi");
        eq(keys(List.of(c1), "GET /api/t/kx72ab user:khac", "GET /api/t/pq19zt user:khac"), "GET /api/t/{ma}", "mã cùng kiểu, trả về giống: nhận");
        var g1 = new ApiMatch.Rule("shop.example.test", "/api/f", "t", List.of("get-", ""), set("get-a"), Set.of(), set("x"), false);
        eq(keys(List.of(g1), "GET /api/f/get-a/x", "GET /api/f/get-b/x"), "GET /api/f/get-{t}/x", "phần chữ cố định giống tên hàm không cản giá trị mới");
        ok(!keys(List.of(), "GET /api/shop/don/DH-1001 order", "GET /api/shop/don/DH-1002 order").contains("|"), "mã 4 chữ số, trả về giống: tự gộp");
        ok(keys(List.of(), "GET /api/shop/don/DH-101 order", "GET /api/shop/don/DH-102 order").contains("|"), "mã 3 chữ số: chưa tự gộp");
        eq(shapeOf(raw("GET", "/x", 299, null, "{\"a\":1}", null)).kind(), "json", "status 299 vẫn là thành công");

        // the parameter that decides the function
        for (String[] x : new String[][] {{"1", "b:9:empty a:1:balance a:2:transfer"}, {"0", "a:1:balance a:2:balance a:1:balance a:2:balance"}, {"1", "a:1:balance a:2:transfer a:3:balance a:1:balance a:2:transfer a:3:balance"}}) {
            List<Raw> l = new ArrayList<>();
            for (String c : x[1].split(" ")) {
                String[] w = c.split(":");
                l.add(call("POST", "/api/gw?" + w[0] + "=" + w[1], w[2], null));
            }
            eq("" + run(l, List.of(), Set.of()).splits.size(), x[0], "tìm trường quyết định chức năng: " + x[1]);
        }
        eq("" + run(List.of(raw("POST", "/api/gw?a=1", 200, null, "{\"a\":1,\"b\":1,\"c\":1,\"d\":1}", null), raw("POST", "/api/gw?a=2", 200, null, "{\"a\":1,\"b\":1,\"x\":1,\"y\":1}", null)), List.of(), Set.of()).splits.size(), "0", "hai trả lời chưa rõ khác nhau: không đề nghị tách");
    }

    // ------------------------------------------------------------------ 5. speed
    static void speed() {
        List<Raw> calls = new ArrayList<>();
        for (long seed = 9000; calls.size() < 50000; seed++) {
            calls.addAll(MadeUpSite.make(seed, false).calls);
        }
        long t0 = System.nanoTime();
        int apis = run(calls, List.of(), Set.of()).apis.size();
        long t1 = System.nanoTime();
        List<Raw> wide = new ArrayList<>();
        for (int i = 0; i < 20000; i++) {
            wide.add(call("GET", "/api/users/u" + Integer.toString(i * 7919, 36), i % 3 == 0 ? "m" + i : "user", null));
        }
        run(wide, List.of(), Set.of());
        long t2 = System.nanoTime();
        System.out.printf("%ntốc độ: %d lượt gọi, %d API: %d ms; 20.000 giá trị ở cùng một chỗ, 1/3 trả về mỗi cái một kiểu: %d ms%n", calls.size(), apis, (t1 - t0) / 1000000, (t2 - t1) / 1000000);
        ok(t1 - t0 < 20e9 && t2 - t1 < 20e9, "quá chậm");
    }

    /** What V_16.12 does with the same calls: {wrong merges, extra lines}. */
    static int[] old(MadeUpSite t, boolean ids, boolean suggestions) {
        List<String[]> apis = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        for (Raw c : t.calls) {
            String p = themythofcrawl.core.Text.stripQuery(c.path());
            p = ids ? themythofcrawl.core.Text.normalizePathIds(p) : p;
            keys.add(c.method() + " " + c.host() + " " + p);
            apis.add(new String[] {c.method(), p});
        }
        if (suggestions) {
            for (var s : themythofcrawl.excel.PatternSuggest.suggest(apis, 2, Set.of())) {
                Set<String> ps = new HashSet<>(s.paths());
                for (int i = 0; i < keys.size(); i++) {
                    if (apis.get(i)[0].equals(s.method()) && ps.contains(apis.get(i)[1])) {
                        keys.set(i, s.method() + " " + t.calls.get(i).host() + " " + s.pattern());
                    }
                }
            }
        }
        Map<String, Set<String>> a = new HashMap<>(), b = new HashMap<>();
        for (int i = 0; i < keys.size(); i++) {
            a.computeIfAbsent(keys.get(i), k -> new HashSet<>()).add(t.truth.get(i));
            b.computeIfAbsent(t.truth.get(i), k -> new HashSet<>()).add(keys.get(i));
        }
        return new int[] {a.values().stream().mapToInt(x -> x.size() - 1).sum(), b.values().stream().mapToInt(x -> x.size() - 1).sum()};
    }

    public static void main(String[] a) throws Exception {
        String part = a.length > 0 ? a[0] : "";
        int n = a.length > 1 ? Integer.parseInt(a[1]) : 300;
        long from = a.length > 2 ? Long.parseLong(a[2]) : 1;
        if (part.isEmpty() || part.equals("bang")) {
            tableTest(TABLE);
            marks();
            small();
            evidence();
        }
        if (part.isEmpty() || part.equals("trang")) {
            sites(n, from);
        }
        if (part.isEmpty() || part.equals("luat")) {
            laws(n, from);
        }
        if (part.isEmpty() || part.equals("nhanh")) {
            speed();
        }
        System.out.println(checks + " kiểm tra, " + bad + " sai");
        System.exit(bad == 0 ? 0 : 1);
    }
}
