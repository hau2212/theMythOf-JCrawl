package themythofcrawl.place;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.ApiIndex;
import themythofcrawl.model.Blob;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.PlaceHint;
import themythofcrawl.model.Service;
import themythofcrawl.place.PlaceAdvice.Advice;
import themythofcrawl.place.PlaceAdvice.What;

/** V_16.21: the branch proposed for an API that waits for its place. Enter takes the proposal, so a wrong one is worse than none. */
class V1621PlaceAdviceTest {
    private int no;

    private ApiGroup api(String host, String method, String template, String branch) {
        Service s = new Service(host, 443, true);
        ApiGroup g = new ApiGroup(++no, s, method, template, s.protocol() + "://" + host + template, "Proxy", 1, branch, Blob.of(new byte[1]), Blob.of(new byte[1]), "10:00:00", 0L);
        g.setBookKey(ApiIndex.key(method, ApiIndex.host(s.protocol(), host, 443), template, null));
        return g;
    }

    private ApiGroup api(String method, String template, String branch) {
        return api("a.test", method, template, branch);
    }

    private static ApiGroup waits(ApiGroup g) {
        g.setPending(true);
        return g;
    }

    private static Advice advice(List<ApiGroup> all, ApiGroup g) {
        return new PlaceAdvice(all).of(g, null);
    }

    @Test
    void onlyWhenAllThatAreLikeItSayTheSame() {
        List<ApiGroup> all = new ArrayList<>(List.of(api("GET", "/api/v1/search", "Trang chủ > Search"), api("GET", "/api/v1/search/{id}", "Trang chủ > Search"),
                api("GET", "/api/v1/orders", "Trang chủ > Đơn đã mua")));
        ApiGroup g = waits(api("POST", "/api/v1/search/history", "Trang chủ > Đơn đã mua"));
        all.add(g);
        Advice a = advice(all, g);
        assertEquals(new Advice(What.MOVE, "Trang chủ > Search", 2, "/api/v1/search", null), a);

        all.add(api("PUT", "/api/v1/search/x", "Quản trị"));
        assertEquals(What.STAY, advice(all, g).what(), "two branches: nobody knows");
    }

    @Test
    void whatIsHereAlreadyOutweighsTheOthers() {
        List<ApiGroup> all = new ArrayList<>(List.of(api("GET", "/api/v1/users/{id}/orders", "Người dùng"), api("GET", "/api/v1/users", "Đơn hàng")));
        ApiGroup g = waits(api("POST", "/api/v1/users/{id}/orders", "Đơn hàng"));
        all.add(g);
        assertEquals(What.STAY, advice(all, g).what());
    }

    @Test
    void whatEveryPathBeginsWithProvesNothing() {
        List<ApiGroup> all = new ArrayList<>(List.of(api("GET", "/api/v1/users", "Người dùng"), api("GET", "/api/v1/roles", "Người dùng")));
        ApiGroup g = waits(api("GET", "/api/v1/cart", "Giỏ hàng"));
        all.add(g);
        assertEquals(What.STAY, advice(all, g).what());
    }

    @Test
    void anotherHostABranchBelowAndThoseThatWaitProveNothing() {
        ApiGroup g = waits(api("GET", "/api/cart/items", "Giỏ hàng"));
        assertEquals(What.STAY, advice(List.of(g, api("b.test", "GET", "/api/cart", "Khác")), g).what());
        assertEquals(What.STAY, advice(List.of(g, api("GET", "/api/cart", "Giỏ hàng > nút \"Mua\"")), g).what());
        assertEquals(What.STAY, advice(List.of(g, waits(api("GET", "/api/cart", "Khác"))), g).what());
        ApiGroup h = api("GET", "/api/cart", "Khác");
        h.setHidden(true);
        assertEquals(What.STAY, advice(List.of(g, h), g).what());
        assertEquals(What.MOVE, advice(List.of(g, api("GET", "/api/cart", "Khác")), g).what());
    }

    @Test
    void oneThatWasHereBeforeStaysAndOneThatIsThereTwiceNamesTheFirst() {
        ApiGroup first = api("GET", "/api/cart", "Khác"), back = waits(api("POST", "/api/cart", "Giỏ hàng")), twice = waits(api("GET", "/api/cart", "Giỏ hàng"));
        back.setPlaceHint(new PlaceHint("Giỏ hàng", "Khác", false, 1));
        twice.setDupPending(true);
        PlaceAdvice p = new PlaceAdvice(List.of(first, back, twice));
        assertEquals(What.STAY, p.of(back, null).what());
        assertSame(first, p.of(twice, first).first());
        assertNull(p.of(twice, twice).first());
        ApiGroup bare = waits(api("GET", "/api/cart/x", "Giỏ hàng"));
        bare.setBookKey(null);
        assertEquals(What.STAY, p.of(bare, null).what());
    }

    private record Op(String tag, String method, String path) {
    }

    private static Map<String, List<Op>> real() throws Exception {
        Map<String, List<Op>> out = new LinkedHashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(V1621PlaceAdviceTest.class.getResourceAsStream("/nhanh_that.tsv.gz")), StandardCharsets.UTF_8))) {
            r.lines().map(l -> l.split("\t")).forEach(c -> out.computeIfAbsent(c[0], k -> new ArrayList<>()).add(new Op(c[1], c[2], c[3].split("\\?")[0])));
        }
        return out;
    }

    /** 60 real APIs (APIs-guru, CC0), their tags are the branches: every one of the 3,775 calls waits once where it belongs and once somewhere else. */
    @Test
    void realApis() throws Exception {
        int right = 0, away = 0, found = 0, wrong = 0, silent = 0, all = 0;
        Random dice = new Random(3);
        for (Map.Entry<String, List<Op>> spec : real().entrySet()) {
            List<ApiGroup> gs = new ArrayList<>();
            for (Op o : spec.getValue()) {
                gs.add(api("a.test", o.method, ApiIndex.common(o.path), o.tag));
            }
            List<String> tags = spec.getValue().stream().map(Op::tag).distinct().toList();
            for (int i = 0; i < gs.size(); i++) {
                ApiGroup g = gs.get(i);
                String own = g.branch();
                g.setPending(true);
                PlaceAdvice p = new PlaceAdvice(gs);
                all++;
                if (p.of(g, null).what() == What.STAY) {
                    right++;
                } else {
                    away++;
                }
                String other = tags.get(dice.nextInt(tags.size()));
                while (other.equals(own)) {
                    other = tags.get(dice.nextInt(tags.size()));
                }
                g.setBranch(1, other);
                Advice a = p.of(g, null);
                if (a.what() == What.STAY) {
                    silent++;
                } else if (themythofcrawl.core.Hierarchy.same(a.to(), own)) {
                    found++;
                } else {
                    wrong++;
                }
                g.setBranch(1, own);
                g.setPending(false);
            }
        }
        String all4 = all + " calls: right place left alone " + right + ", sent away " + away + "; wrong place: led home " + found + ", led elsewhere " + wrong + ", silent " + silent;
        assertTrue(all > 3700 && away * 1000 < all * 15 && wrong * 1000 < all * 15 && found * 100 > all * 45, all4);
        if (Boolean.getBoolean("say")) {
            throw new AssertionError(all4);
        }
    }
}
