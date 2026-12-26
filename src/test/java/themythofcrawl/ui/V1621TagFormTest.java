package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.app.Engine;
import themythofcrawl.app.TagDesk;
import themythofcrawl.core.Config.RefreshPolicy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiTagCatalog;
import themythofcrawl.model.ApiTagCatalog.TagDef;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.NodeTypeCatalog;
import themythofcrawl.place.PlacementBook;

/** V_16.21 (S15): the tags of APIs, and the captures of one API: every change counts at once, nothing is lost, everything goes back. */
@ExtendWith(NoHiddenErrors.class)
class V1621TagFormTest {
    private static final String REFRESH = ApiTagCatalog.TAG_REFRESH;
    @TempDir
    Path dir;
    private ListWorld w;
    private Engine e;
    private MainPanel ui;
    private String said = "";
    private ApiGroup cart, again, third, order;

    @BeforeEach
    void open() throws Exception {
        w = new ListWorld().bare(dir);
        e = w.t.engine;
        ui = w.t.ui;
        cart = ListWorld.cap(e, ListWorld.CART, "GET", "/api/v1/vouchers", 200);
        again = ListWorld.cap(e, ListWorld.ORDER, "GET", "/api/v1/vouchers", 200);
        third = ListWorld.cap(e, ListWorld.USER, "GET", "/api/v1/vouchers", 200);
        order = ListWorld.cap(e, ListWorld.ORDER, "GET", "/api/v1/invoices", 200);
        ListWorld.cap(e, ListWorld.PROD, "POST", "/api/v1/vouchers/use", 200);
        assertEquals(3, e.copiesOf(cart.bookKey()).size(), "one API at three branches");
    }

    @AfterEach
    void close() throws Exception {
        w.close();
    }

    private TagForm form() {
        return new TagForm(ui, s -> said = s, g -> { });
    }

    private static void lay(java.awt.Container c) {
        c.doLayout();
        for (java.awt.Component x : c.getComponents()) {
            if (x instanceof java.awt.Container k) {
                lay(k);
            }
        }
    }

    private static TagForm.Kind pick(TagForm f, String id) {
        for (int i = 0; i < f.model.size(); i++) {
            if (f.model.get(i).id().equals(id)) {
                f.list.setSelectedIndex(i);
                return f.model.get(i);
            }
        }
        return null;
    }

    /** Everything a tag or a capture can change, as words. */
    private String state() {
        StringBuilder b = new StringBuilder(e.tagCatalog().toJson()).append(e.config().refreshPolicy).append(e.config().autoDetectRefresh).append('\n');
        List<ApiGroup> all = new ArrayList<>(e.groups());
        all.addAll(e.hiddenGroups());
        all.sort(java.util.Comparator.comparingInt(ApiGroup::gid));
        for (ApiGroup g : all) {
            b.append(g.gid()).append(' ').append(g.branch()).append(' ').append(new TreeSet<>(g.tags())).append(' ').append(g.hidden()).append(g.pending()).append(g.dupPending()).append(g.suspectedRefresh())
                    .append(' ').append(g.dupNo()).append(' ').append(e.isOrigin(g)).append(' ').append(g.copyStt()).append('\n');
        }
        TreeMap<String, String> r = new TreeMap<>();
        for (PlacementBook.Record x : e.book().records()) {
            r.put(x.key, x.place + x.placeConfirmed + x.pending + x.originGid + x.originBranch + new TreeSet<>(x.tags));
        }
        return b.append(r).toString();
    }

    // ------------------------------------------------------------------ the tags
    @Test
    void aTagIsMadeRenamedPaintedAndDeletedAndAllOfItGoesBack() throws Exception {
        w.act(() -> {
            TagForm f = form();
            List<String> states = new ArrayList<>(List.of(state()));
            int n = f.model.size();
            f.add("Thanh toán");
            assertEquals("THANH-TOAN", f.current().id(), "the id can be read in Excel");
            assertEquals(n + 1, f.model.size());
            states.add(state());
            f.name.setText("Tiền");
            f.name.postActionEvent();
            assertEquals("Tiền", e.tagCatalog().byId("THANH-TOAN").label());
            states.add(state());
            f.colours.choose("teal");
            assertEquals("teal", e.tagCatalog().byId("THANH-TOAN").colorKey());
            states.add(state());
            f.about.setText("API có tiền");
            f.about.postActionEvent();
            assertEquals("API có tiền", e.tagCatalog().byId("THANH-TOAN").description());
            states.add(state());
            e.setApiTag(List.of(order), "THANH-TOAN", true);
            states.set(states.size() - 1, state());
            f.look();
            assertEquals(1, f.table.ids().size());
            f.remove();
            assertNull(e.tagCatalog().byId("THANH-TOAN"));
            assertFalse(order.hasTag("THANH-TOAN"), "gone from the APIs too");
            assertTrue(said.contains("Tiền") && said.contains("1 API") && said.contains("Hoàn tác"), said);
            f.undo();
            assertEquals(states.get(states.size() - 1), state());
            assertEquals("THANH-TOAN", f.current().id(), "back on the line it was done on");
            e.setApiTag(List.of(order), "THANH-TOAN", false);
            for (int i = states.size() - 2; i >= 0; i--) {
                f.undo();
                assertEquals(states.get(i), state(), "step " + i);
            }
            assertFalse(f.undo.isEnabled());
        });
    }

    @Test
    void aNameThatIsWrongOrTakenChangesNothing() throws Exception {
        w.act(() -> {
            TagForm f = form();
            pick(f, ApiTagCatalog.TAG_INIT);
            String was = state();
            for (String s : List.of("", "   ", "Tải lại", "TẢI LẠI", "x".repeat(41))) {
                f.name.setText(s);
                f.name.postActionEvent();
                assertEquals(was, state(), s);
                assertFalse(f.undo.isEnabled());
            }
            f.name.setText("Khởi động");
            pick(f, REFRESH);                                // another line: what was typed still belongs to the one before
            assertEquals("Khởi động", e.tagCatalog().byId(ApiTagCatalog.TAG_INIT).label());
            assertEquals("Tải lại", e.tagCatalog().byId(REFRESH).label());
            assertEquals(REFRESH, f.current().id());
            f.add("tải lại");
            assertEquals(REFRESH, f.current().id(), "there is one with this name");
            assertTrue(said.contains("đã có sẵn"), said);
        });
    }

    @Test
    void whatJCrawlNeedsStaysAndTheBuiltInOnesComeBack() throws Exception {
        w.act(() -> {
            TagForm f = form();
            for (String id : List.of(REFRESH, ApiTagCatalog.TAG_BUG, "Q-A", ApiTagCatalog.TAG_INFO)) {
                assertNotNull(pick(f, id), id);
                assertNotNull(f.whyNot(f.current()), id);
                f.remove();
                assertNotNull(e.tagCatalog().byId(id), id);
            }
            pick(f, TagForm.ALL);
            assertNotNull(f.whyNot(f.current()));
            f.add("Riêng của tôi");
            pick(f, ApiTagCatalog.TAG_POLLING);
            f.remove();
            assertNull(e.tagCatalog().byId(ApiTagCatalog.TAG_POLLING));
            pick(f, ApiTagCatalog.TAG_INIT);
            f.name.setText("Khác");
            f.name.postActionEvent();
            f.asAtFirst();
            assertEquals("Khởi tạo", e.tagCatalog().byId(ApiTagCatalog.TAG_INIT).label());
            assertNotNull(e.tagCatalog().byId(ApiTagCatalog.TAG_POLLING));
            assertNotNull(e.tagCatalog().byId("RIENG-CUA-TOI"), "one's own tag stays");
            f.undo();
            assertEquals("Khác", e.tagCatalog().byId(ApiTagCatalog.TAG_INIT).label());
            assertNull(e.tagCatalog().byId(ApiTagCatalog.TAG_POLLING));
        });
    }

    @Test
    void aTagNobodyHereMadeIsShownAndCanBeNamed() throws Exception {
        w.act(() -> {
            e.setApiTag(List.of(order), "TU-MAY-KHAC", true);
            TagForm f = form();
            TagForm.Kind k = pick(f, "TU-MAY-KHAC");
            assertNotNull(k);
            assertFalse(k.known());
            assertEquals(1, k.apis());
            f.name.setText("Từ máy khác");
            f.name.postActionEvent();
            assertEquals("Từ máy khác", e.tagCatalog().byId("TU-MAY-KHAC").label());
            assertTrue(f.current().known());
            f.undo();
            assertNull(e.tagCatalog().byId("TU-MAY-KHAC"));
            assertTrue(order.hasTag("TU-MAY-KHAC"));
        });
    }

    @Test
    void theTableIsThereAtOnceAndTheWindowNeverJumps() throws Exception {
        w.act(() -> {
            e.setApiTag(List.of(order), ApiTagCatalog.TAG_INIT, true);
            TagForm f = form();
            assertEquals(6, f.table.table.getColumnCount());
            assertEquals(List.of(order.bookKey()), f.table.ids());
            int high = f.panel.getPreferredSize().height;
            for (int i = 0; i < f.model.size(); i++) {
                f.list.setSelectedIndex(i);
                assertEquals(high, f.panel.getPreferredSize().height);
                assertEquals(i == 1 || i == 2 ? 7 : 6, f.table.table.getColumnCount());
                f.panel.setSize(880, high);
                lay(f.panel);
                lay(f.panel);                                // wrapped words know their height once they have a width
                assertTrue(!f.current().tag() || f.name.getHeight() == 30, f.current() + ": the name is " + f.name.getHeight());
                assertTrue(f.table.table.getParent().getHeight() >= 120, f.current() + ": the table has " + f.table.table.getParent().getHeight());
            }
        });
    }

    // ------------------------------------------------------------------ the APIs of a tag
    @Test
    void whatMayBeCalledAgainIsTaggedOrLeftAloneWithAllItsCaptures() throws Exception {
        w.act(() -> {
            cart.setSuspectedRefresh(true);
            order.setSuspectedRefresh(true);
            TagForm f = form();
            assertEquals(2, pick(f, TagForm.MAYBE).apis());
            assertFalse(f.off.isVisible());
            assertTrue(f.not.isVisible());
            String was = state();
            f.table.pick(cart.bookKey());
            f.isAgain();
            for (ApiGroup g : List.of(cart, again, third)) {
                assertTrue(g.hasTag(REFRESH));
            }
            assertFalse(cart.suspectedRefresh());
            assertTrue(e.book().hasTag(cart.bookKey(), REFRESH));
            assertEquals(1, f.current().apis());
            f.table.pick(order.bookKey());
            f.notAgain();
            assertEquals(0, f.current().apis());
            assertFalse(order.hasTag(REFRESH));
            f.undo();
            f.undo();
            assertEquals(was, state());
            pick(f, REFRESH);
            assertEquals(0, f.current().apis(), "an API whose tag was taken off is no proposal by itself");
        });
    }

    @Test
    void aTagWithAReasonStaysAndOneWithoutGoes() throws Exception {
        w.act(() -> {
            e.putBug(order, BugMark.create(BugMark.Type.values()[0], BugMark.Severity.values()[0], BugMark.Status.values()[0], "Admin", "thấy được đơn của người khác", ""));
            e.setApiTag(List.of(cart), ApiTagCatalog.TAG_BUG, true);
            TagForm f = form();
            assertEquals(2, pick(f, ApiTagCatalog.TAG_BUG).apis());
            f.table.pick(order.bookKey());
            assertFalse(f.off.isEnabled());
            assertTrue(f.off.getToolTipText().contains("tự gắn"), f.off.getToolTipText());
            f.takeOff();
            assertTrue(order.hasTag(ApiTagCatalog.TAG_BUG));
            f.table.pick(cart.bookKey());
            assertTrue(f.off.isEnabled());
            f.takeOff();
            assertFalse(cart.hasTag(ApiTagCatalog.TAG_BUG));
            assertEquals(1, f.current().apis());
        });
    }

    @Test
    void theRuleForApisCalledAgainIsKeptAndGoesBack() throws Exception {
        w.act(() -> {
            TagForm f = form();
            pick(f, REFRESH);
            RefreshPolicy was = e.config().refreshPolicy;
            f.policy.setSelectedItem(RefreshPolicy.AUTO_HIDE);
            assertEquals(RefreshPolicy.AUTO_HIDE, e.config().refreshPolicy);
            f.notice.setOn(false, true);
            assertFalse(e.config().autoDetectRefresh);
            f.undo();
            assertTrue(e.config().autoDetectRefresh);
            assertTrue(f.notice.isOn());
            f.undo();
            assertEquals(was, e.config().refreshPolicy);
            assertEquals(was, f.policy.getSelectedItem());
        });
    }

    @Test
    void theNamesUntilV1620AreReplacedButNotOnesOwn() {
        ApiTagCatalog c = new ApiTagCatalog();
        c.loadJson("{\"version\":1,\"tags\":[{\"id\":\"REFRESH\",\"label\":\"REFRESH\",\"color_key\":\"warn\",\"description\":\"của tôi\",\"built_in\":true},"
                + "{\"id\":\"BUG\",\"label\":\"BUG\",\"color_key\":\"teal\",\"description\":\"API đang có lỗi được đánh dấu (xem tab Lỗi)\",\"built_in\":true},"
                + "{\"id\":\"Q-A\",\"label\":\"Q&A\",\"color_key\":\"info\",\"description\":\"\",\"built_in\":true},"
                + "{\"id\":\"INIT\",\"label\":\"Mở trang\",\"color_key\":\"info\",\"description\":\"x\",\"built_in\":true},{\"id\":\"MINE\",\"label\":\"MINE\",\"color_key\":\"pink\",\"description\":\"\",\"built_in\":false}]}");
        assertEquals("Tải lại", c.byId(REFRESH).label());
        assertEquals("của tôi", c.byId(REFRESH).description());
        assertEquals("Có lỗi", c.byId("BUG").label());
        assertEquals("teal", c.byId("BUG").colorKey(), "the colour somebody chose stays");
        assertEquals("Đang có lỗi chưa xong ở trang Lỗi", c.byId("BUG").description());
        assertEquals("Có câu hỏi", c.byId("Q&A").label());
        assertEquals("Mở trang", c.byId("INIT").label());
        assertEquals("MINE", c.byId("MINE").label());
        assertNull(c.byId("POLLING"), "one that was deleted stays deleted");
        ApiTagCatalog d = new ApiTagCatalog();
        d.loadJson(c.toJson());
        assertEquals(c.all(), d.all());
    }

    @Test
    void anIdIsMadeOfTheNameAndNeverTwice() {
        ApiTagCatalog c = new ApiTagCatalog();
        assertEquals("DON-HANG-MOI", c.idFor("Đơn hàng mới"));
        c.upsert(new TagDef("DON-HANG-MOI", "Đơn hàng cũ", "info", "", false));
        assertEquals("DON-HANG-MOI-2", c.idFor("Đơn hàng mới"));
        assertEquals("DON-HANG-MOI", c.idFor("đơn hàng cũ"), "the one that is called so");
        assertEquals(REFRESH, c.idFor("refresh"));
        for (String odd : List.of("***", "日本", "?", "a b/c")) {
            String id = c.idFor(odd);
            assertEquals(id, ApiTagCatalog.normalizeId(id), odd);
            assertFalse(id.isBlank());
        }
    }

    // ------------------------------------------------------------------ the captures of one API
    private CopiesForm copies(ApiGroup g) {
        CopiesForm f = new CopiesForm(ui, s -> said = s, () -> { });
        f.show(g);
        return f;
    }

    @Test
    void whichCaptureStaysIsChosenAndGoesBack() throws Exception {
        w.act(() -> {
            CopiesForm f = copies(again);
            assertEquals(3, f.table.ids().size());
            assertEquals(List.of(again), f.picks());
            List<String> states = new ArrayList<>(List.of(state()));
            assertEquals(again.dupPending() ? "Giữ thêm lần này" : "Chỉ giữ bản gốc", f.main.getText());
            if (again.dupPending()) {
                f.main();
                assertFalse(again.dupPending());
                states.add(state());
            }
            f.origin();
            assertTrue(e.isOrigin(again));
            assertFalse(e.isOrigin(cart));
            assertEquals(again, f.first());
            states.add(state());
            f.onlyFirst();
            assertTrue(cart.hidden() && third.hidden() && !again.hidden());
            states.add(state());
            f.table.pick("g" + cart.gid());
            assertEquals("Hiện lại", f.main.getText());
            f.main();
            assertFalse(cart.hidden());
            states.add(state());
            f.beside();
            assertEquals(again.branch(), cart.branch());
            states.add(state());
            f.tag();
            assertTrue(cart.hasTag(REFRESH) && third.hasTag(REFRESH));
            for (int i = states.size() - 1; i >= 0; i--) {
                f.undo();
                assertEquals(states.get(i), state(), "step " + i);
            }
            assertTrue(e.isOrigin(cart));
        });
    }

    @Test
    void theFirstOneIsNeverHiddenByItself() throws Exception {
        w.act(() -> {
            CopiesForm f = copies(cart);
            assertFalse(f.hide.isEnabled());
            assertFalse(f.origin.isEnabled());
            f.hide();
            assertFalse(cart.hidden());
            f.table.pickAll(List.of("g" + again.gid(), "g" + third.gid()));
            f.hide();
            assertTrue(again.hidden() && third.hidden() && !cart.hidden());
            f.table.pick("g" + cart.gid());
            assertFalse(f.main.isEnabled(), "nothing else is in sight");
        });
    }

    @Test
    void aCaptureThatWasDeletedComesBackAndTheNextApiHasItsOwnSteps() throws Exception {
        w.act(() -> {
            CopiesForm f = copies(third);
            String was = state();
            f.remove();
            assertEquals(2, f.table.ids().size());
            f.undo();
            assertEquals(3, f.table.ids().size());
            assertEquals(3, e.copiesOf(cart.bookKey()).size());
            assertTrue(e.isOrigin(cart), was);
            f.table.pick("g" + again.gid());
            f.hide();
            assertTrue(f.undo.isEnabled());
            f.show(order);
            assertFalse(f.undo.isEnabled());
            assertEquals(1, f.table.ids().size());
            assertFalse(f.main.isEnabled());
        });
    }

    @Test
    void anApiWithoutARememberedPlaceIsShownToo() throws Exception {
        w.act(() -> {
            String key = order.bookKey();
            assertTrue(e.forgetPlace(key));
            assertEquals(1, copies(order).table.ids().size());
            e.setApiTag(List.of(order), "XEM", true);
            assertEquals(1, form().model.get(0).apis());
        });
    }

    // ------------------------------------------------------------------ anything in any order
    @Test
    void anythingInAnyOrderGoesBackToTheStart() throws Exception {
        int seeds = Integer.getInteger("seeds", 25);
        w.act(() -> {
            for (int seed = 0; seed < seeds; seed++) {
                Random r = new Random(seed);
                TagForm f = form();
                List<String> before = new ArrayList<>();
                StringBuilder did = new StringBuilder("seed " + seed);
                for (int i = 0; i < 25; i++) {
                    String was = state();
                    int what = r.nextInt(13);
                    did.append(' ').append(what);
                    f.list.setSelectedIndex(r.nextInt(f.model.size()));
                    if (!f.table.ids().isEmpty()) {
                        f.table.pick(f.table.ids().get(r.nextInt(f.table.ids().size())));
                    }
                    int steps = steps(f);
                    switch (what) {
                        case 0 -> f.add(List.of("Thanh toán", "Cần hỏi", "Tải lại", "Đơn", "đơn").get(r.nextInt(5)));
                        case 1 -> {
                            f.name.setText(List.of("", "Tên mới", "Tải lại", "Khác " + i).get(r.nextInt(4)));
                            f.name.postActionEvent();
                        }
                        case 2 -> f.colours.choose(NodeTypeCatalog.COLOR_KEYS.get(r.nextInt(NodeTypeCatalog.COLOR_KEYS.size())));
                        case 3 -> f.remove();
                        case 4 -> f.asAtFirst();
                        case 5 -> f.takeOff();
                        case 6 -> f.isAgain();
                        case 7 -> f.notAgain();
                        case 8 -> f.onlyFirst();
                        case 9 -> f.policy.setSelectedItem(RefreshPolicy.values()[r.nextInt(4)]);
                        case 10 -> f.notice.setOn(r.nextBoolean(), true);
                        case 11 -> {
                            f.about.setText("chữ " + r.nextInt(3));
                            f.about.postActionEvent();
                        }
                        default -> f.look();
                    }
                    int more = steps(f) - steps;
                    for (int k = 0; k < more; k++) {
                        before.add(k == 0 ? was : null);     // two steps at once: only where both began is known
                    }
                    if (more == 0) {
                        assertEquals(was, state(), did + ": changed without a way back");
                    }
                }
                for (int i = before.size() - 1; i >= 0; i--) {
                    f.undo();
                    if (before.get(i) != null) {
                        assertEquals(before.get(i), state(), did + ", back to " + i);
                    }
                }
                assertFalse(f.undo.isEnabled());
                // the next round starts from something else
                TagDesk.Done d = e.tagDesk().put(List.of(r.nextBoolean() ? cart.bookKey() : order.bookKey()), List.of(REFRESH, "XEM", ApiTagCatalog.TAG_INIT).get(r.nextInt(3)), r.nextBoolean());
                assertTrue(d == null || d.apis == 1);
                (r.nextBoolean() ? cart : order).setSuspectedRefresh(r.nextBoolean());
            }
        });
    }

    private static int steps(TagForm f) {
        return f.steps();
    }

    @Test
    void capturesInAnyOrderGoBackToTheStart() throws Exception {
        int seeds = Integer.getInteger("seeds", 25);
        w.act(() -> {
            for (int seed = 0; seed < seeds; seed++) {
                Random r = new Random(seed);
                CopiesForm f = copies(cart);
                List<String> before = new ArrayList<>();
                StringBuilder did = new StringBuilder("seed " + seed);
                for (int i = 0; i < 20; i++) {
                    String was = state();
                    int what = r.nextInt(7);
                    did.append(' ').append(what);
                    List<String> ids = f.table.ids();
                    f.table.pick(ids.get(r.nextInt(ids.size())));
                    if (r.nextInt(3) == 0) {
                        f.table.pickAll(List.of(ids.get(r.nextInt(ids.size()))));
                    }
                    int steps = f.steps();
                    switch (what) {
                        case 0 -> f.main();
                        case 1 -> f.origin();
                        case 2 -> f.hide();
                        case 3 -> f.beside();
                        case 4 -> f.tag();
                        case 5 -> f.onlyFirst();
                        default -> f.fill();
                    }
                    if (f.steps() > steps) {
                        before.add(was);
                    } else {
                        assertEquals(was, state(), did + ": changed without a way back");
                    }
                    ApiGroup o = e.originOf(cart.bookKey());
                    assertNotNull(o, did.toString());
                    assertFalse(o.hidden(), did + ": the first one is always in sight");
                }
                for (int i = before.size() - 1; i >= 0; i--) {
                    f.undo();
                    assertEquals(before.get(i), state(), did + ", back to " + i);
                }
            }
        });
        assertNotEquals("", state());
    }
}
