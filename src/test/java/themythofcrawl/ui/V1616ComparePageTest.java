package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Compare.Group;
import themythofcrawl.app.Compare.View;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ApiGroup;

/** V_16.16 Dự án > Đối chiếu, driven like docs/mockups/giao_dien/doi_chieu/thu.js. {@link CompareWorld#close} fails when anything went to the site. */
class V1616ComparePageTest extends ComparePageBase {
    @Test
    void theNumbersOfTheStart() throws Exception {
        assertEquals("10/5/5/1/55 0 0", w.counts());
        assertEquals(10, rows(), "Số trên thẻ bằng số dòng");
        View v = w.view();
        assertEquals(10, v.hosts().size());
        assertEquals(100, v.known());
        assertEquals("Còn 21 việc cần quyết định", CompareWorld.get(() -> p.left.getText()));
        assertEquals("10 / 100 host", CompareWorld.get(() -> p.hosts.getText()));
        assertEquals(21, CompareWorld.get(() -> p.todo()));
        assertEquals(Set.of("DELETE SAME", "GET SAME", "PUT HISTORY"), v.groups().values().stream().flatMap(List::stream).filter(x -> x.template().equals("/api/v1/orders/{id}"))
                .map(x -> x.method() + " " + x.group()).collect(Collectors.toSet()), "Cùng đường dẫn, khác method là API riêng");
        for (Group g : Group.values()) {
            group(g);
            assertEquals(v.count(g), rows(), g.toString());
        }
    }

    @Test
    void addedAndTakenBack() throws Exception {
        Entry merge = w.must("POST", "/api/v1/cart/merge"), fee = w.must("GET", "/api/v1/cart/shipping-fee");
        tick(merge, fee);
        assertEquals("Thêm 2 API vào extension", CompareWorld.get(() -> p.main.getText()));
        press(p.main);
        assertEquals("8/7/5/1/55 0 0", w.counts());
        assertEquals("Đã thêm 2 API vào extension, chuyển sang \"chưa lên server\"", w.said());
        ApiGroup g = w.must("POST", "/api/v1/cart/merge").line();
        assertEquals(CompareWorld.CART, g.branch());
        assertEquals(200, g.exchangeToPush().status(), "bản 2xx, không phải bản 409");
        assertTrue(CompareWorld.get(() -> p.undo.isEnabled()));
        press(p.undo);
        assertEquals("10/5/5/1/55 0 0", w.counts());
        assertFalse(CompareWorld.get(() -> p.undo.isEnabled()));
        assertTrue(w.t.engine.groups().stream().noneMatch(o -> o.path().equals("/api/v1/cart/merge")));
    }

    @Test
    void aWholeHostAndEverything() throws Exception {
        w.act(() -> {
            assertEquals(CompareWorld.D, p.table.table.getValueAt(0, CompareTable.METHOD));
            p.table.click(0);
        });
        assertEquals("Đã chọn 2 API", CompareWorld.get(() -> p.left.getText()));
        w.act(() -> p.table.tickAll());
        assertEquals("Đã chọn 10 API", CompareWorld.get(() -> p.left.getText()));
        w.act(() -> p.table.tickAll());
        assertEquals("Còn 21 việc cần quyết định", CompareWorld.get(() -> p.left.getText()));
        // what the search hides is not worked on, whatever is ticked
        w.act(() -> p.table.tickAll());
        w.act(() -> p.search.setText("cart"));
        assertEquals("Thêm 2 API vào extension", CompareWorld.get(() -> p.main.getText()));
        press(p.main);
        assertEquals("8/7/5/1/55 0 0", w.counts());
    }

    @Test
    void theCopyAndTheBranchOfTheUser() throws Exception {
        Entry x = w.must("POST", "/api/v1/coupons/check");
        assertEquals(List.of(200, 400), x.copies().stream().map(c -> c.status()).toList(), "bản 2xx mới nhất trước");
        w.act(() -> {
            p.table.pick(x.key());
            p.copies.put(x.key(), x.copies().get(1).id());
            p.branches.put(x.key(), CompareWorld.REP);
            p.refresh();
        });
        assertEquals("Báo cáo", CompareWorld.get(() -> p.table.table.getValueAt(p.table.table.getSelectedRow(), CompareTable.FIRST + 2)), "bảng đổi theo");
        side(x, "Thêm vào extension");
        ApiGroup g = w.must("POST", "/api/v1/coupons/check").line();
        assertEquals(CompareWorld.REP, g.branch());
        assertEquals(400, g.origStatus());
    }

    @Test
    void whatTheServerAndTheHistoryHaveMatchesAtOnce() throws Exception {
        group(Group.SERVER);
        side(w.must("GET", "/api/v1/wishlist"), "Lấy từ history");
        assertEquals("10/5/4/1/56 0 0", w.counts());
        assertEquals("Đã thêm 1 API vào extension, khớp với server", w.said());
        // only the server has it: an empty line to be walked to later
        side(w.must("POST", "/api/v1/payments/refund"), "Tạo dòng chưa gọi");
        assertEquals("10/5/3/1/57 0 0", w.counts());
        assertNull(w.must("POST", "/api/v1/payments/refund").line().exchangeToPush());
        press(p.undo);
        press(p.undo);
        assertEquals("10/5/5/1/55 0 0", w.counts());
    }

    @Test
    void fiveValuesAreOneApi() throws Exception {
        group(Group.UNSURE);
        Entry q = w.must("GET", "/api/v1/products/{?}");
        assertEquals(5, themythofcrawl.app.Compare.values(q).size());
        assertFalse(CompareWorld.get(() -> p.table.ticks()), "từng câu hỏi trả lời một");
        side(q, "Gộp thành một API");
        assertEquals("10/5/5/0/56 0 0", w.counts());
        assertTrue(w.said().startsWith("Đã ghi nhớ: ao-thun-den, giay-da-nau, mu-len-xam... là một API"), w.said());
        press(p.undo);
        assertEquals("10/5/5/1/55 0 0", w.counts());
        group(Group.UNSURE);
        side(w.must("GET", "/api/v1/products/{?}"), "Là 5 API khác nhau");
        assertEquals("12/6/7/0/55 0 0", w.counts(), "2 chỉ có trong history, 1 ở extension, 2 trên server");
        press(p.undo);
        assertEquals("10/5/5/1/55 0 0", w.counts());
    }

    @Test
    void passedOverAndLater() throws Exception {
        Entry x = w.must("GET", "/internal/health");
        w.act(() -> p.ignore(List.of(x), null, "Không phải API cần test"));
        assertEquals("9/5/5/1/55 0 1", w.counts());
        assertEquals("Không phải API cần test", w.must("GET", "/internal/health").why());
        group(Group.IGNORED);
        side(w.must("GET", "/internal/health"), "Thôi bỏ qua");
        assertEquals("10/5/5/1/55 0 0", w.counts());
        group(Group.HISTORY);
        side(w.must("GET", "/internal/health"), "Để sau");
        assertEquals("9/5/5/1/55 1 0", w.counts());
        press(p.undo);
        assertEquals("10/5/5/1/55 0 0", w.counts());
        press(p.undo);
        assertEquals("9/5/5/1/55 0 1", w.counts());
        press(p.undo);
        assertEquals("10/5/5/1/55 0 0", w.counts());
        // a whole directory, with what comes there later
        w.act(() -> p.ignore(List.of(w.view0().groups().get(Group.HISTORY).stream().filter(o -> o.template().equals("/api/v1/cart/merge")).findFirst().orElseThrow()),
                "/api/v1/cart/", "Ngoài phạm vi"));
        assertEquals("8/4/5/1/55 0 3", w.counts(), "merge, shipping-fee và items/{id}; bản đã khớp ở nguyên chỗ");
        w.past("14:20", "POST", CompareWorld.A, "/api/v1/cart/gift", 200, "An");
        press(p.readNew);
        assertEquals("8/4/5/1/55 0 4", w.counts());
        group(Group.IGNORED);
        side(w.must("POST", "/api/v1/cart/gift"), "Thôi bỏ qua cả thư mục");
        assertEquals("11/5/5/1/55 0 0", w.counts());
    }

    @Test
    void searchArrowsAndSpace() throws Exception {
        w.act(() -> p.search.setText("CART"));
        assertEquals(2, rows());
        w.act(() -> p.search.setText("giỏ hàng post"));
        assertEquals(1, rows(), "mọi chữ đều phải có, theo nhánh cũng được");
        w.act(() -> p.search.setText("không có gì như vậy"));
        assertEquals(0, rows());
        assertEquals("Không có API nào khớp chữ đang tìm", CompareWorld.get(() -> p.empty.title()));
        w.act(() -> p.search.setText(""));
        assertEquals(10, rows());
        w.act(() -> {
            p.table.table.changeSelection(1, 1, false, false);
            int host = 3;                                    // admin: 2 API, then the row of the next host
            for (int i = 0; i < 2; i++) {
                p.table.table.getActionMap().get("selectNextRow").actionPerformed(new java.awt.event.ActionEvent(p.table.table, 0, ""));
            }
            assertEquals(host + 1, p.table.table.getSelectedRow(), "dòng host được nhảy qua");
            p.table.space();
        });
        assertEquals("Đã chọn 1 API", CompareWorld.get(() -> p.left.getText()));
    }

    @Test
    void shortcutsOfOtherPagesDoNothingHere() throws Exception {
        int n = w.t.engine.groups().size();
        w.act(() -> {
            w.t.ui.selectTab(w.t.ui.treeTab.panel);
            w.t.ui.treeTab.tree.rebuild(true);
            w.t.ui.treeTab.tree.expandFolders(true);
            w.t.ui.treeTab.tree.selectGroup(w.t.engine.groups().get(0));
            assertEquals(1, w.t.ui.shortcutTargetGroups().size());
            w.t.ui.selectTab(p.panel);
            for (String k : List.of("DELETE", "ctrl ENTER", "ctrl R", "ctrl shift C")) {
                w.t.ui.dispatchShortcut(k);
            }
            assertTrue(w.t.ui.shortcutTargetGroups().isEmpty());
        });
        assertEquals(n, w.t.engine.groups().size());
        assertTrue(w.t.engine.groups().stream().noneMatch(ApiGroup::hidden));
        FakeTracking.edt(() -> assertSame(p.search, w.t.ui.activeSearchField(), "Ctrl+F"));
    }

    /** Only what the Excel list asks for: missing APIs of the list are found at once. */
    @Test
    void onlyWhatIsInTheExcelList() throws Exception {
        assertFalse(CompareWorld.get(() -> p.source.wanted(p.listed)), "chưa có file Excel thì không có gì để lọc");
        w.t.engine.setTargets(new TargetList(List.of(new TargetEntry(1, List.of("GET"), "/api/v1/cart/shipping-fee", "Giỏ hàng > Phí ship", 7),
                new TargetEntry(2, List.of("GET"), "/api/v1/cart", "Giỏ hàng > Xem", 8)), "chuan.xlsx", "S", null));
        w.act(() -> w.t.ui.compare.look(v -> { }));
        assertTrue(CompareWorld.get(() -> p.source.wanted(p.listed)));
        press(p.listed);
        assertEquals("1/0/0/0/1 0 0", w.counts());
        assertTrue(w.t.engine.decisions().look().listed());
        press(p.listed);
        assertEquals("10/5/5/1/55 0 0", w.counts());
    }

    @Test
    void theMenuOfARow() throws Exception {
        Entry x = w.must("GET", "/api/v1/cart/shipping-fee");
        w.act(() -> {
            String s = words(p.menu(List.of(x)));
            for (String word : List.of("Thêm vào extension", "Đưa vào nhánh...", "Chép URL", "Để sau", "Bỏ qua...", "Đánh dấu {id} trong đường dẫn...")) {
                assertTrue(s.contains(word), word + " / " + s);
            }
            assertFalse(s.contains("Đẩy"), s);
        });
        group(Group.PUSH);
        w.act(() -> assertTrue(words(p.menu(w.view0().groups().get(Group.PUSH))).contains("Đẩy 5 API lên server...")));
        group(Group.SAME);
        w.act(() -> assertFalse(words(p.menu(List.of(w.view0().groups().get(Group.SAME).get(0)))).contains("Bỏ qua")));
        each(g -> assertFalse(CompareCards.title(g).isEmpty()));
    }
}
