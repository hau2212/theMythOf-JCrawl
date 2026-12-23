package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.ApiMatch.Rule;
import themythofcrawl.core.MarkDraft.Look;
import themythofcrawl.core.MarkDraft.Part;
import themythofcrawl.core.MarkDraft.Row;

/** V_16.14: what the dialog "Đánh dấu phần thay đổi" proposes and saves. */
class V1614MarkDraftTest {
    private static final String H = "https://shop.test:443", HOST = "https://shop.test";

    private static void call(ApiIndex x, String method, String path, int status, String body) {
        ApiMatch.Reply r = ApiMatch.reply(status, "application/json", body);
        Set<String> echoes = new HashSet<>(r.said());
        echoes.retainAll(ApiMatch.segments(path));
        x.add(new ApiMatch.Call(method, H, path, "", r.shape(), echoes, Map.of()), r.said());
    }

    private static Row row(Look l, String path) {
        return l.rows().stream().filter(r -> r.path().equals(path)).findFirst().orElseThrow(() -> new AssertionError(path + " không có trong " + l.rows()));
    }

    private static ApiIndex shop() {
        ApiIndex x = new ApiIndex();
        String item = "{\"ma\":\"x\",\"ten\":\"Sản phẩm mẫu\",\"gia\":1,\"kho\":2}";
        for (String p : List.of("kx72ab/shelf/sach/item/but-chi", "kx72ab/shelf/sach/item/vo-ghi", "kx72ab/shelf/do-choi/item/xe-go", "pq19zt/shelf/sach/item/tu-dien",
                "mm40vd/shelf/nha-bep/item/dao-thai")) {
            call(x, "GET", "/api/" + p, 200, item);
        }
        call(x, "GET", "/api/pq19zt/shelf/nha-bep/item/noi-inox", 404, "{\"error\":\"het\"}");
        call(x, "GET", "/api/kx72ab/shelf/export", 200, "{\"file\":\"a\",\"size2\":1,\"kieu\":\"csv\"}");
        call(x, "GET", "/api/orders", 200, "[{\"don\":1,\"tong\":2,\"ngay\":3}]");
        String user = "{\"username\":\"%s\",\"vaiTro\":\"a\",\"phong\":\"b\"}";
        for (String u : List.of("binh", "an.nguyen", "chi_le", "dung")) {
            call(x, "GET", "/api/users/" + u, 200, user.formatted(u));
        }
        call(x, "GET", "/api/users/me", 200, user.formatted("binh"));
        call(x, "GET", "/api/users/roster", 204, "");
        call(x, "GET", "/api/users/search", 200, "[{\"username\":\"a\",\"vaiTro\":\"b\",\"phong\":\"c\"}]");
        x.settle();
        return x;
    }

    @Test
    void threePartsAtOnce() {
        ApiIndex x = shop();
        MarkDraft d = x.draft(HOST, "/api/kx72ab/shelf/sach/item/but-chi");
        Map<Integer, Part> m = new TreeMap<>(Map.of(1, Part.whole("session"), 3, Part.whole("danhmuc"), 5, Part.whole("sanpham")));
        Look l = d.look(m, Map.of(), false, false);
        assertEquals("/api/{session}/shelf/{danhmuc}/item/{sanpham}", l.template());
        assertEquals(6, l.rows().stream().filter(Row::choice).count() + 1, l.rows().toString());
        assertEquals(5, l.together(), l.rows().toString());
        assertFalse(row(l, "/api/pq19zt/shelf/nha-bep/item/noi-inox").ticked(), "lỗi 404 không chứng minh được gì");
        assertFalse(row(l, "/api/orders").choice());
        assertEquals("phía sau khác", row(l, "/api/kx72ab/shelf/export").why());
        MarkDraft.Effect e = MarkDraft.Effect.of(x.keys(), x.preview(l.all(x.rules()), null));
        assertEquals(5, e.before());
        assertEquals(1, e.after());

        // ticked by hand: it goes along; the user sees everything before saving
        Look all = d.look(m, Map.of("pq19zt\nnha-bep\nnoi-inox", true), false, false);
        x.setRules(all.all(x.rules()));
        x.settle();
        long lines = new HashSet<>(x.keys().values()).size();
        assertEquals("GET|" + H + "|/api/{session}/shelf/{danhmuc}/item/{sanpham}", x.keys().get("GET|" + H + "|/api/pq19zt/shelf/nha-bep/item/noi-inox"));
        assertEquals("GET|" + H + "|/api/{session}/shelf/export", x.keys().get("GET|" + H + "|/api/kx72ab/shelf/export"));
        assertEquals("GET|" + H + "|/api/orders", x.keys().get("GET|" + H + "|/api/orders"));

        // opened again: highlighted as saved, nothing changes when saved as it is
        MarkDraft again = x.draft(HOST, "/api/mm40vd/shelf/nha-bep/item/dao-thai");
        assertEquals(m, again.marked());
        Look same = again.look(again.marked(), Map.of(), again.everyHost(), again.everything());
        assertEquals(6, same.together());
        x.setRules(same.all(x.rules()));
        x.settle();
        assertEquals(lines, new HashSet<>(x.keys().values()).size());
        assertEquals(3, x.rules().size());

        // one part less, then nothing highlighted: the marks go
        Map<Integer, Part> two = new TreeMap<>(m);
        two.remove(5);
        x.setRules(again.look(two, Map.of(), false, false).all(x.rules()));
        x.settle();
        assertEquals(2, x.rules().stream().filter(r -> !r.yes().isEmpty()).count());
        for (String p : List.of("kx72ab/shelf/sach/item/but-chi", "mm40vd/shelf/nha-bep/item/dao-thai")) {
            assertEquals("GET|" + H + "|/api/{session}/shelf/{danhmuc}/item/" + p.substring(p.lastIndexOf('/') + 1), x.keys().get("GET|" + H + "|/api/" + p));
        }
        for (String p : List.of("mm40vd/shelf/nha-bep/item/dao-thai", "kx72ab/shelf/do-choi/item/xe-go")) {     // the last one still has marks above
            MarkDraft all3 = x.draft(HOST, "/api/" + p);
            x.setRules(all3.look(Map.of(), Map.of(), false, false).all(x.rules()));
            x.settle();
            assertEquals("GET|" + H + "|/api/" + p, x.keys().get("GET|" + H + "|/api/" + p));
        }
        assertTrue(x.rules().stream().allMatch(r -> r.yes().isEmpty()), x.rules().toString());
    }

    /** /zeta/7001 and /zeta/7002 are two functions although they look like IDs: the user takes them apart, others go on. */
    @Test
    void whatJCrawlFoundByItselfCanBeTakenApart() {
        ApiIndex x = new ApiIndex();
        for (int i = 7001; i < 7005; i++) {
            call(x, "GET", "/zeta/" + i, 200, "{\"a\":1,\"b\":2,\"c\":" + i + "}");
            call(x, "GET", "/orders/" + i, 200, "{\"id\":" + i + ",\"ten\":2,\"tong\":3}");
        }
        x.settle();
        MarkDraft d = x.draft(HOST, "/zeta/7001");
        assertEquals(Map.of(), d.marked());
        assertEquals(Set.of(1), d.auto().keySet(), x.keys().toString());
        Look look = d.look(d.auto(), Map.of(), false, false);
        assertEquals(4, look.together());

        Look one = d.look(d.auto(), Map.of("7004", false), false, false);
        Map<String, String> k = x.preview(one.all(x.rules()), null);
        assertEquals("GET|" + H + "|/zeta/7004", k.get("GET|" + H + "|/zeta/7004"));
        assertNotEquals("GET|" + H + "|/zeta/7003", k.get("GET|" + H + "|/zeta/7003"));

        Look none = d.look(new MarkDraft.Choice(Map.of(), Set.of(1), Map.of(), false, false, false));
        assertEquals("/zeta/7001", none.template());
        x.setRules(none.all(x.rules()));
        x.settle();
        for (int i = 7001; i < 7005; i++) {
            assertEquals("GET|" + H + "|/zeta/" + i, x.keys().get("GET|" + H + "|/zeta/" + i));
        }
        assertEquals(1, x.keys().entrySet().stream().filter(e -> e.getKey().contains("/orders/")).map(Map.Entry::getValue).distinct().count());
        assertFalse(x.asks().stream().anyMatch(q -> q.prefix().equals("/zeta")), "đã trả lời thì không hỏi lại");
    }

    /** What was captured while the dialog was open is neither merged nor kept apart: nobody saw it. */
    @Test
    void whatCameMeanwhileStaysOpen() {
        ApiIndex x = shop();
        MarkDraft d = x.draft(HOST, "/api/users/binh");
        Map<Integer, Part> m = Map.of(2, Part.whole("user"));
        Map<String, Boolean> seen = new HashMap<>();
        d.look(m, Map.of(), false, false).rows().forEach(r -> seen.put(r.key(), r.ticked()));
        call(x, "GET", "/api/users/moi", 500, "");
        call(x, "GET", "/api/users/loan", 200, "{\"username\":\"loan\",\"vaiTro\":\"a\",\"phong\":\"b\"}");
        Look l = x.draft(HOST, "/api/users/binh").look(new MarkDraft.Choice(m, Set.of(), seen, false, false, true));
        assertEquals(Set.of("binh", "an.nguyen", "chi_le", "dung"), l.marks().get(0).yes());
        assertEquals(Set.of("me", "search", "roster"), l.marks().get(0).keep());
        x.setRules(l.all(x.rules()));
        x.settle();
        assertEquals("GET|" + H + "|/api/users/moi", x.keys().get("GET|" + H + "|/api/users/moi"));
        assertEquals("GET|" + H + "|/api/users/{user}", x.keys().get("GET|" + H + "|/api/users/loan"), "có bằng chứng thì tự vào mẫu");
    }

    @Test
    void namesAmongFunctions() {
        ApiIndex x = shop();
        MarkDraft d = x.draft(HOST, "/api/users/binh");
        assertEquals("user", d.name(Map.of(), 2));
        Map<Integer, Part> m = Map.of(2, Part.whole("user"));
        Look l = d.look(m, Map.of(), false, false);
        assertEquals(4, l.together(), l.rows().toString());
        assertEquals("giống tên một chức năng", row(l, "/api/users/me").why());
        assertFalse(row(l, "/api/users/search").proposed());
        assertFalse(row(l, "/api/users/roster").proposed());
        assertTrue(row(l, "/api/users/roster").choice());
        assertEquals(1, l.marks().size());
        assertEquals(Set.of("me", "search", "roster"), l.marks().get(0).keep());

        // one more person later, highlighted from another path: goes into the mark that is there
        x.setRules(l.all(x.rules()));
        call(x, "GET", "/api/users/hoa", 200, "{\"username\":\"hoa\",\"vaiTro\":\"a\",\"phong\":\"b\"}");
        x.settle();
        MarkDraft h = x.draft(HOST, "/api/users/me");
        assertEquals(Map.of(), h.marked());
        Look more = h.look(Map.of(2, Part.whole(h.name(Map.of(), 2))), Map.of(), false, false);
        assertEquals("user", more.marks().get(0).name());
        assertTrue(more.marks().get(0).yes().containsAll(Set.of("me", "binh", "hoa")), more.toString());
        assertEquals(1, more.all(x.rules()).size());
        assertEquals("bạn đã để riêng", row(more, "/api/users/roster").why());
    }

    /** A part of a piece: don-7a.json and don-8b.json, not mau.json. */
    @Test
    void partOfAPiece() {
        ApiIndex x = new ApiIndex();
        for (String v : List.of("don-binh.json", "don-chi.json", "mau.json")) {
            call(x, "GET", "/files/" + v, 200, "{\"a\":1,\"b\":2,\"c\":3}");
        }
        MarkDraft d = x.draft(HOST, "/files/don-binh.json");
        Look l = d.look(Map.of(1, new Part("don-", ".json", "so")), Map.of(), false, false);
        assertEquals("/files/don-{so}.json", l.template());
        assertEquals(2, l.together());
        assertFalse(l.rows().stream().anyMatch(r -> r.path().equals("/files/mau.json") && (r.ticked() || r.choice())));
        x.setRules(l.all(x.rules()));
        x.settle();
        assertEquals(Set.of("GET|" + H + "|/files/don-{so}.json", "GET|" + H + "|/files/mau.json"), new HashSet<>(x.keys().values()));
    }

    /** "Luôn gộp" takes in new values, not what is another function at the same place. */
    @Test
    void everyNewValue() {
        ApiIndex x = shop();
        Look l = x.draft(HOST, "/api/kx72ab/shelf/sach/item/but-chi").look(Map.of(1, Part.whole("session")), Map.of(), false, true);
        x.setRules(l.all(x.rules()));
        call(x, "GET", "/api/zz/shelf/sach/item/but-chi", 200, "{\"ma\":\"x\",\"ten\":\"b\",\"gia\":1,\"kho\":2}");
        call(x, "GET", "/api/reports", 200, "{\"bc\":1}");
        x.settle();
        assertEquals("GET|" + H + "|/api/{session}/shelf/sach/item/but-chi", x.keys().get("GET|" + H + "|/api/zz/shelf/sach/item/but-chi"));
        assertEquals("GET|" + H + "|/api/reports", x.keys().get("GET|" + H + "|/api/reports"));
        assertEquals("GET|" + H + "|/api/orders", x.keys().get("GET|" + H + "|/api/orders"));
        assertEquals("GET|" + H + "|/api/users/binh", x.keys().get("GET|" + H + "|/api/users/binh"));
    }

    @Test
    void aQuestionOpensWithItsPartsHighlighted() {
        ApiIndex x = shop();
        List<ApiMatch.Ask> asks = x.asks();
        assertFalse(asks.isEmpty());
        for (ApiMatch.Ask q : asks) {
            ApiIndex.Question o = x.open(q);
            assertNotNull(o, q.toString());
            assertTrue(o.places().contains(ApiMatch.depth(q.prefix())));
            MarkDraft d = x.draft(o.host(), o.path());
            Map<Integer, Part> m = new TreeMap<>();
            o.places().forEach(i -> m.put(i, Part.whole(d.name(m, i))));
            assertTrue(d.look(m, Map.of(), false, false).together() > 1 || !q.likely(), q + " mở ra không có gì để gộp");
        }
    }

    // ------------------------------------------------------------------ sites whose true APIs are known
    private static final AtomicInteger RIGHT = new AtomicInteger(), WRONG = new AtomicInteger(), MISSED = new AtomicInteger();

    /** The user highlights exactly what changes: hardly ever is another API proposed, and what is saved does what the dialog said. */
    @Test
    void whatIsProposedIsTheSameApi() {
        int from = Integer.getInteger("from", 1), sites = Integer.getInteger("sites", 16);
        List<String> bad = Collections.synchronizedList(new ArrayList<>());
        RIGHT.set(0);
        WRONG.set(0);
        MISSED.set(0);
        LongStream.range(from, from + sites).parallel().forEach(seed -> {
            try {
                site(seed, bad);
            } catch (Throwable t) {
                bad.add("trang " + seed + ": " + t);
            }
        });
        String said = "đúng " + RIGHT + ", nhầm " + WRONG + ", bỏ sót " + MISSED;
        assertTrue(bad.isEmpty(), said + "; " + bad.size() + " lỗi: " + bad.stream().limit(6).toList());
        assertTrue(WRONG.get() * 500 < RIGHT.get(), said);
        assertTrue(MISSED.get() * 4 < RIGHT.get(), said);
    }

    private static void site(long seed, List<String> bad) {
        MadeUpSite t = MadeUpSite.make(seed, false);
        Random rnd = new Random(seed);
        ApiIndex x = new ApiIndex();
        List<List<String>> segs = t.calls.stream().map(c -> ApiMatch.segments(c.path())).toList();
        List<List<String>> real = t.truth.stream().map(s -> ApiMatch.segments(s.substring(s.indexOf('/')))).toList();
        Map<String, String> truth = new HashMap<>();
        for (int i = 0; i < t.calls.size(); i++) {
            ApiMatchBench.Raw c = t.calls.get(i);
            x.add(c.call(), ApiMatch.dataOf(c.status(), c.body()));
            truth.put(ApiIndex.exact(c.call().method(), c.call().host(), c.call().path(), c.call().op()), t.truth.get(i));
        }
        x.settle();
        List<Integer> pick = new ArrayList<>();
        for (int i = 0; i < t.calls.size(); i++) {
            if (t.truth.get(i).contains("{")) {
                pick.add(i);
            }
        }
        Collections.shuffle(pick, rnd);
        int no = 0;
        for (int i : pick.subList(0, Math.min(6, pick.size()))) {
            ApiMatchBench.Raw c = t.calls.get(i);
            String id = t.truth.get(i), tpl = id.substring(id.indexOf('/'));
            List<String> want = ApiMatch.segments(tpl);
            MarkDraft d = x.draft(c.call().host(), c.path());
            Map<Integer, Part> m = new TreeMap<>();
            for (int k = 0; k < want.size(); k++) {
                if (want.get(k).contains("{")) {
                    m.put(k, Part.whole(d.name(m, k)));
                }
            }
            Look l = d.look(m, Map.of(), false, false);
            for (Row r : l.rows()) {
                List<String> p = r.pieces();
                if (!r.choice()) {
                    continue;
                }
                // the same function with other values: every call that goes through these pieces belongs to a template with a variable there
                List<String> way = p.subList(0, Collections.max(m.keySet()) + 1);
                boolean same = true;
                for (int k = 0; k < segs.size(); k++) {
                    if (t.calls.get(k).host().equals(c.host()) && segs.get(k).size() >= way.size() && segs.get(k).subList(0, way.size()).equals(way)) {
                        for (int n : m.keySet()) {
                            same &= real.get(k).size() > n && real.get(k).get(n).contains("{");
                        }
                    }
                }
                if (Boolean.getBoolean("noi") && r.proposed() != same) {
                    System.out.println((same ? "SOT " : "NHAM ") + seed + " " + tpl + " tu " + c.path() + " : " + r.path() + " = " + r.why());
                }
                (r.proposed() ? same ? RIGHT : WRONG : same ? MISSED : new AtomicInteger()).incrementAndGet();
            }
            // what is saved does what was shown
            Map<String, String> then = x.preview(l.all(x.rules()), null);
            if (no++ == 0) {
                ApiIndex y = new ApiIndex();
                y.setRules(l.all(x.rules()));
                t.calls.forEach(k -> y.add(k.call(), ApiMatch.dataOf(k.status(), k.body())));
                y.settle();
                if (!then.equals(y.keys())) {
                    bad.add("trang " + seed + ", " + c.path() + ": xem trước khác khi lưu");
                }
            }
            Map<String, Set<String>> lines = new HashMap<>();
            for (Row r : l.rows()) {
                if (r.choice() || r.ticked()) {
                    boolean in = r.ticked() || r.follows();
                    then.forEach((exact, key) -> {
                        List<String> p = ApiMatch.segments(ApiIndex.template(exact)), at = List.of(ApiIndex.template(key).substring(1).split("/", -1));
                        int last = Collections.max(m.keySet());
                        if (exact.contains("|" + ApiIndex.host("https", c.host(), 443) + "|") && p.size() > last && r.pieces().subList(0, last + 1).equals(p.subList(0, last + 1))) {
                            boolean all = m.keySet().stream().allMatch(k -> at.get(k).contains("{" + m.get(k).name() + "}"));
                            if (in != all) {
                                bad.add("trang " + seed + ", " + r.path() + (in ? " đã tích mà không gộp: " : " không tích mà vẫn gộp: ") + key);
                            }
                            if (in) {
                                lines.computeIfAbsent(exact.substring(0, exact.indexOf('|')) + p.subList(last + 1, p.size()), k -> new TreeSet<>()).add(key);
                            }
                        }
                    });
                }
            }
        }
    }
}
