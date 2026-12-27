package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;

/** V_16.15 (M): a branch is found by a few words without accents, and a slip is said to be only near. */
class V1615BranchSearchTest {
    private static final List<String> SHOP = List.of("Cửa hàng", "Cửa hàng > icon \"Giỏ hàng\"", "Cửa hàng > icon \"Giỏ hàng\" > button \"Thanh toán\"",
            "Cửa hàng > icon \"Giỏ hàng\" > button \"Thanh toán\" > \"Thẻ quốc tế\"", "Cửa hàng > icon \"Giỏ hàng\" > button \"Thanh toán\" > \"Ví điện tử\"",
            "Cửa hàng > icon \"Đơn đã mua\"", "Cửa hàng > icon \"Đơn đã mua\" > button \"Hủy đơn\"", "Trang chủ", "Trang chủ > \"Tìm kiếm\"",
            "Quản trị > Bước 1", "Quản trị > Bước 2", "Quản trị > Bước 12");

    private static List<String> whole(String q) {
        return BranchSearch.find(q, SHOP).stream().filter(h -> !h.near()).map(BranchSearch.Hit::path).toList();
    }

    @Test
    void wordsNeedNoAccentsNoCaseNoOrder() {
        assertEquals(List.of(SHOP.get(3)), whole("the quoc te"));
        assertEquals(whole("the quoc te"), whole("THẺ QUỐC TẾ"));
        assertEquals(List.of(SHOP.get(3)), whole("te quoc gio"));
        assertEquals(SHOP.get(5), whole("don da mua").get(0), "the branch itself before what is below it");
        assertEquals(2, whole("don mua").size());
        assertEquals(List.of(SHOP.get(8)), whole("tim kiem"));
        assertEquals(List.of(), whole("khong co dau"));
        assertEquals(List.of(), BranchSearch.find("  > \" ", SHOP), "nothing was asked");
    }

    @Test
    void aSlipIsNearAndNeverBeforeWhatFits() {
        List<BranchSearch.Hit> h = BranchSearch.find("thnah toan", SHOP);
        assertFalse(h.isEmpty());
        assertTrue(h.get(0).near());
        assertEquals(SHOP.get(2), h.get(0).path());
        List<BranchSearch.Hit> all = BranchSearch.find("gio hang the", SHOP);
        int lastWhole = -1;
        int firstNear = all.size();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).near()) {
                firstNear = Math.min(firstNear, i);
            } else {
                lastWhole = i;
            }
        }
        assertTrue(lastWhole >= 0 && lastWhole < firstNear, all.toString());
    }

    @Test
    void marksAreTheLettersThatWereTyped() {
        for (String path : List.of(SHOP.get(4), Normalizer.normalize(SHOP.get(4), Normalizer.Form.NFD))) {
            BranchSearch.Hit h = BranchSearch.find("dien tu", List.of(path)).get(0);
            List<String> said = h.marks().stream().map(m -> Normalizer.normalize(path.substring(m[0], m[1]), Normalizer.Form.NFC)).toList();
            assertEquals(List.of("điện", "tử"), said);
        }
        BranchSearch.Hit one = BranchSearch.find("a", List.of("Trang chủ > A Bảng a")).get(0);
        assertEquals(2, one.marks().size(), "one letter is not marked inside every other word");
    }

    /** Any few words of any branch, typed badly on purpose (no accents, any case, any order), find that branch. */
    @Test
    void whateverIsTypedOfABranchFindsIt() {
        Random r = new Random(1615);
        String[] w = {"Đặt", "hàng", "Thẻ", "ví", "điện", "tử", "Ưu", "đãi", "khách", "Quản", "lý", "đơn", "Xuất", "file", "v2", "API", "Ngày", "nghỉ", "ổn", "ẩn"};
        String[] kind = {"", "button ", "icon ", "menu ", "tab "};
        Set<String> made = new LinkedHashSet<>();
        while (made.size() < 400) {
            StringBuilder sb = new StringBuilder();
            for (int d = 0, n = 1 + r.nextInt(5); d < n; d++) {
                String name = w[r.nextInt(w.length)] + " " + w[r.nextInt(w.length)] + (r.nextInt(3) == 0 ? " " + r.nextInt(30) : "");
                String k = kind[r.nextInt(kind.length)];
                sb.append(d == 0 ? "" : Hierarchy.SEP).append(k.isEmpty() ? name : k + "\"" + name + "\"");
            }
            made.add(Hierarchy.normalize(sb.toString()));
        }
        List<String> all = new ArrayList<>(made);
        for (String p : all) {
            List<String> words = new ArrayList<>(BranchSearch.words(p));
            Collections.shuffle(words, r);
            words = words.subList(0, 1 + r.nextInt(words.size()));
            String q = String.join(" ", words);
            q = r.nextBoolean() ? q.toUpperCase(java.util.Locale.ROOT) : q;
            List<BranchSearch.Hit> hits = BranchSearch.find(q, all);
            BranchSearch.Hit mine = hits.stream().filter(h -> h.path().equals(p)).findFirst().orElseThrow(() -> new AssertionError("not found: " + p));
            assertFalse(mine.near(), q + " in " + p);
            int before = 0;
            for (int[] m : mine.marks()) {
                assertTrue(m[0] >= before && m[0] < m[1] && m[1] <= p.length(), "marks in order, inside the path");
                before = m[1];
            }
            for (String word : words) {
                assertTrue(mine.marks().stream().anyMatch(m -> BranchSearch.fold(p.substring(m[0], m[1])).contains(word)), word + " is not marked in " + p);
            }
        }
    }

    @Test
    void aNewNameThatIsAlreadyThereWithAnotherSpellingIsSaid() {
        assertEquals(List.of(SHOP.get(3)), BranchSearch.alike(SHOP.get(2) + " > button \"The quoc te\"", SHOP));
        assertEquals(List.of(SHOP.get(3)), BranchSearch.alike(SHOP.get(2) + " > thẻ quốc tê", SHOP));
        assertEquals(List.of(), BranchSearch.alike("Trang chủ > Thẻ quốc tế", SHOP), "another parent is another branch");
        assertEquals(List.of(SHOP.get(8)), BranchSearch.alike("tim kiem", SHOP), "only a name: anywhere");
        assertEquals(List.of(), BranchSearch.alike("Quản trị > Bước 3", SHOP), "steps differ by their number");
        assertEquals(List.of(), BranchSearch.alike("Quản trị > Bước 1", SHOP).stream().filter(p -> p.endsWith("2")).toList());
    }

    @Test
    void distanceCountsSlips() {
        assertEquals(0, BranchSearch.distance("the", "the", 1));
        assertEquals(1, BranchSearch.distance("thanh", "thnah", 1));
        assertEquals(1, BranchSearch.distance("thanh", "than", 1));
        assertEquals(2, BranchSearch.distance("thanh", "toan", 1), "more than asked is only more");
    }

    /** Ten thousand branches at every key typed. */
    @Test
    @Speed
    void manyBranchesAreSearchedAtOnce() {
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) {
            many.add("Cửa hàng số " + i % 97 + " > icon \"Giỏ hàng " + i + "\" > button \"Thanh toán\" > \"Thẻ quốc tế " + i + "\"");
        }
        for (int i = 0; i < 5; i++) {
            BranchSearch.find("the quoc te", many);
        }
        long t = System.nanoTime();
        assertEquals(10_000, BranchSearch.find("the quoc te", many).size());
        long ms = (System.nanoTime() - t) / 1_000_000;
        assertTrue(ms < 1500, ms + " ms");
        System.out.println("10,000 branches: " + ms + " ms");
    }
}
