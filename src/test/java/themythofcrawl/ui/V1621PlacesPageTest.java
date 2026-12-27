package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.ActionEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.swing.KeyStroke;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.app.Engine;
import themythofcrawl.core.Config;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;
import themythofcrawl.place.PlacementBook;
import themythofcrawl.ui.PlacesPage.Part;
import themythofcrawl.ui.PlacesPage.Wait;

/** V_16.21 Hộp việc > Cần xử lý: one after the other, and every step can be taken back. */
class V1621PlacesPageTest {
    @TempDir
    Path dir;

    private static ApiGroup at(Engine e, String path) {
        return Stream.concat(e.groups().stream(), e.hiddenGroups().stream()).filter(g -> g.path().equals(path)).findFirst().orElseThrow(() -> new AssertionError(path));
    }

    /** What waits: one that is right, one whose family is elsewhere, one that came back, one that is there twice. */
    private ListWorld world() throws Exception {
        ListWorld w = new ListWorld().bare(dir);
        Engine e = w.t.engine;
        ApiGroup gone = at(e, "/api/v1/admin/stats");
        e.confirm(List.of(gone), "");
        e.removeSmart(List.of(gone), "");
        Config c = e.config().copy();
        c.confirmNewApis = true;
        e.applyConfig(c);
        ListWorld.cap(e, ListWorld.CART, "POST", "/api/v1/checkout", 200);
        ListWorld.cap(e, ListWorld.CART, "POST", "/api/v1/users/12/lock", 200);
        ListWorld.cap(e, ListWorld.CART, "GET", "/api/v1/admin/stats", 200);
        ListWorld.cap(e, ListWorld.CART, "GET", "/api/v1/products", 200);
        e.awaitCaptures();
        w.act(() -> w.t.ui.showPlaces(Part.WAITING, null));
        return w;
    }

    private static List<String> col(PlacesPage p, int c) {
        List<String> out = new ArrayList<>();
        for (int r = 0; r < p.table.table.getRowCount(); r++) {
            out.add(String.valueOf(p.table.table.getValueAt(r, c)));
        }
        return out;
    }

    private static void key(PlacesPage p, String k) {
        Object n = p.table.table.getInputMap(javax.swing.JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(k));
        p.table.table.getActionMap().get(n).actionPerformed(new ActionEvent(p.table.table, 1, ""));
    }

    /** Everything a step on this page may change. */
    private static String state(Engine e) {
        String apis = Stream.concat(e.groups().stream(), e.hiddenGroups().stream()).sorted(Comparator.comparingInt(ApiGroup::gid))
                .map(g -> g.gid() + " " + g.branch() + " " + g.pending() + g.dupPending() + g.hidden() + " " + g.placeHint()).collect(Collectors.joining("\n"));
        String places = e.book().records().stream().sorted(Comparator.comparing(r -> r.key)).map(r -> r.key + " " + r.place + " " + r.gid + r.pending + r.placeConfirmed + r.originGid + r.originBranch)
                .collect(Collectors.joining("\n"));
        String branches = e.branches().stream().map(b -> b.name()).sorted().collect(Collectors.joining("|"));
        return apis + "\n\n" + places + "\n\n" + branches;
    }

    @Test
    void eachSaysWhatIsProposedAndWhy() throws Exception {
        ListWorld w = world();
        try {
            PlacesPage p = w.t.ui.places;
            assertEquals(List.of("Đúng chỗ", "Chuyển sang " + themythofcrawl.core.Hierarchy.leaf(ListWorld.USER), "Đúng chỗ từng ở đây", "Trùng " + Text.apiLabel(at(w.t.engine, "/api/v1/products").gid()) + " có thể tự tải lại"), ListWorld.get(() -> col(p, 4)));
            assertEquals("Xếp chỗ 4", ListWorld.get(() -> p.parts.optionText(0)));
            assertEquals("Bắt trùng 1", ListWorld.get(() -> p.parts.optionText(1)));
            for (Wait k : Wait.values()) {
                w.act(() -> p.chips.get(k).doClick(0));
                assertEquals(1, ListWorld.get(() -> p.table.table.getRowCount()), k.label);
                w.act(() -> p.chips.get(k).doClick(0));
            }
            w.act(() -> p.table.table.setRowSelectionInterval(0, 0));
            assertEquals("Đúng chỗ, sang API kế", ListWorld.get(p.main::getText));
            w.act(() -> p.table.table.setRowSelectionInterval(1, 1));
            assertTrue(ListWorld.get(p.main::getText).startsWith("Chuyển sang "));
            assertTrue(ListWorld.get(() -> p.foot.wanted(p.stay)), "one may say no");
            w.act(() -> p.table.table.selectAll());
            assertEquals("Nhận gợi ý cho 4 API", ListWorld.get(p.main::getText));
        } finally {
            w.t.close();
        }
    }

    @Test
    void enterTakesOneAfterTheOtherAndAllAreTakenBackTogether() throws Exception {
        ListWorld w = world();
        try {
            PlacesPage p = w.t.ui.places;
            Engine e = w.t.engine;
            String before = state(e);
            w.act(() -> p.table.table.setRowSelectionInterval(0, 0));
            for (int left = 3; left >= 0; left--) {
                w.act(() -> key(p, "ENTER"));
                assertEquals(left, e.pendingGroups().size());
                if (left > 0) {
                    assertEquals(1, ListWorld.get(() -> p.groups().size()), "the next one is picked");
                }
            }
            assertEquals(ListWorld.USER, at(e, "/api/v1/users/12/lock").branch());
            assertEquals(2, e.copiesOf(at(e, "/api/v1/products").bookKey()).stream().filter(g -> !g.hidden()).count(), "one that is there twice is kept, never dropped by Enter");
            assertTrue(ListWorld.get(() -> ListWorld.texts(p.empty)).contains("Không có API nào chờ xếp chỗ"));
            w.act(() -> w.t.ui.toastPane.triggerAction());
            assertEquals(before, state(e));
            assertEquals(4, ListWorld.get(() -> p.table.table.getRowCount()));
        } finally {
            w.t.close();
        }
    }

    @Test
    void takingAllAtOnceAndOnlyTheFirst() throws Exception {
        ListWorld w = world();
        try {
            PlacesPage p = w.t.ui.places;
            Engine e = w.t.engine;
            String before = state(e);
            w.act(() -> {
                p.table.table.selectAll();
                p.main();
            });
            assertEquals(0, e.pendingGroups().size());
            w.act(() -> w.t.ui.toastPane.triggerAction());
            assertEquals(before, state(e));

            w.act(() -> {
                w.t.ui.showPlaces(Part.TWICE, null);
                p.table.table.selectAll();
                p.onlyFirst();
            });
            assertEquals(1, e.hiddenGroups().size());
            assertEquals(ListWorld.PROD, at(e, "/api/v1/products").branch());
            assertEquals(List.of("Đang hiện", "Đang ẩn"), ListWorld.get(() -> col(p, 3)).stream().filter(s -> s.startsWith("Đang")).toList());
            w.act(() -> w.t.ui.toastPane.triggerAction());
            assertEquals(before, state(e));
        } finally {
            w.t.close();
        }
    }

    /** Hundreds of steps of every kind, each taken back: nothing is left of them. */
    @Test
    void whateverIsDoneIsTakenBackWhole() throws Exception {
        ListWorld w = world();
        try {
            PlacesPage p = w.t.ui.places;
            Engine e = w.t.engine;
            ListWorld.cap(e, ListWorld.ORDER, "GET", "/api/v1/products", 200);
            ListWorld.cap(e, ListWorld.ORDER, "GET", "/api/v1/cart", 200);
            ListWorld.cap(e, ListWorld.PROD, "GET", "/api/v1/cart", 200);
            e.awaitCaptures();
            Random dice = new Random(11);
            for (int i = 0; i < 300; i++) {
                String before = state(e);
                int act = dice.nextInt(8), at = dice.nextInt(1 << 16), more = dice.nextInt(1 << 16);
                String what = ListWorld.get(() -> {
                    w.t.ui.showPlaces(act < 4 ? Part.WAITING : act < 7 ? Part.TWICE : Part.KEPT, null);
                    int n = p.table.table.getRowCount();
                    if (n == 0) {
                        return "";
                    }
                    p.table.table.changeSelection(at % n, 0, false, false);
                    if (act != 6) {
                        p.table.table.addRowSelectionInterval(more % n, more % n);
                    }
                    w.t.ui.toastPane.hideToast();
                    switch (act) {
                        case 0, 1 -> p.accept(p.groups());
                        case 2 -> p.stay(p.groups());
                        case 3, 4 -> p.hide(p.groups());
                        case 5 -> p.onlyFirst();
                        case 6 -> p.main();
                        default -> p.forget();
                    }
                    return act + ": " + w.t.ui.toastPane.lastMessage();
                });
                w.act(() -> {
                    if (w.t.ui.toastPane.hasAction()) {
                        w.t.ui.toastPane.triggerAction();
                    }
                });
                assertEquals(before, state(e), i + " " + what);
            }
            assertTrue(e.hiddenGroups().isEmpty());
        } finally {
            w.t.close();
        }
    }

    @Test
    void theHistorySaysWhatItCanTakeBack() throws Exception {
        ListWorld w = world();
        try {
            PlacesPage p = w.t.ui.places;
            Engine e = w.t.engine;
            ApiGroup lock = at(e, "/api/v1/users/12/lock"), dup = e.pendingGroups().stream().filter(ApiGroup::dupPending).findFirst().orElseThrow();
            w.act(() -> p.accept(List.of(lock)));
            e.editPlace(lock.bookKey(), "Khác > Nhánh");
            e.hide(List.of(dup), "");
            w.act(() -> p.history(null));
            List<PlacementBook.Event> log = e.book().log();
            assertEquals(log.size(), ListWorld.get(() -> p.table.table.getRowCount()));
            int yes = 0;
            for (PlacementBook.Event x : log) {
                String branch = lock.branch();
                if (ListWorld.get(() -> p.why(x)) == null) {
                    yes++;
                    w.act(() -> p.revert(x));
                    switch (x.action()) {
                        case HIDE -> assertFalse(dup.hidden());
                        case EDIT -> assertEquals(x.src(), e.book().get(x.key()).place);
                        case MOVE -> assertEquals(x.src(), lock.branch(), branch);
                        default -> { }
                    }
                } else {
                    int n = e.book().log().size();
                    w.act(() -> p.revert(x));
                    assertEquals(n, e.book().log().size(), "a line that can not be taken back does nothing");
                }
            }
            assertTrue(yes >= 3, "" + yes);
            w.act(() -> p.history(lock.bookKey()));
            assertTrue(ListWorld.get(() -> p.table.table.getRowCount()) < e.book().log().size());
            assertTrue(ListWorld.get(() -> p.bar.wanted(p.one)));
            w.act(() -> p.one.doClick(0));
            assertEquals(e.book().log().size(), ListWorld.get(() -> p.table.table.getRowCount()));
        } finally {
            w.t.close();
        }
    }

    /** Three thousand that wait, a third of them there twice: every part is drawn fast enough to type in the search field. */
    @Test
    @Speed
    void threeThousandThatWait() throws Exception {
        ListWorld w = new ListWorld().bare(dir);
        try {
            Engine e = w.t.engine;
            Config c = e.config().copy();
            c.confirmNewApis = true;
            e.applyConfig(c);
            String[] at = {ListWorld.PROD, ListWorld.CART, ListWorld.ORDER, ListWorld.USER};
            for (int b = 0; b < 4; b++) {
                List<Engine.Message> ms = new ArrayList<>();
                for (int i = b; i < 3000; i += 4) {
                    ms.add(ListWorld.msg("GET", "/api/v" + i % 7 + "/" + ListWorld.word(i % 60) + "/" + ListWorld.word(i), 200));
                    if (i % 3 == 0) {
                        ms.add(ListWorld.msg("GET", "/api/v" + (i + 1) % 7 + "/" + ListWorld.word((i + 1) % 60) + "/" + ListWorld.word(i + 1), 200));
                    }
                }
                e.submitManual(ms, false, e.findOrCreateBranch(at[b], false).id());
                e.awaitCaptures();
            }
            PlacesPage p = w.t.ui.places;
            for (Part part : Part.values()) {
                w.act(() -> w.t.ui.showPlaces(part, null));
                long t = System.nanoTime();
                w.act(p::fill);
                long ms = (System.nanoTime() - t) / 1_000_000;
                int n = ListWorld.get(() -> p.table.table.getRowCount());
                assertTrue(n > 1000, part + " " + n);
                assertTrue(ms < 1500, part + ": " + ms + " ms for " + n + " rows");
            }
            w.act(() -> w.t.ui.showPlaces(Part.WAITING, null));
            int n = e.pendingGroups().size();
            long t = System.nanoTime();
            w.act(() -> {
                p.table.table.selectAll();
                p.main();
            });
            assertEquals(0, e.pendingGroups().size());
            w.act(() -> w.t.ui.toastPane.triggerAction());
            assertEquals(n, e.pendingGroups().size());
            long ms = (System.nanoTime() - t) / 1_000_000;
            assertTrue(ms < 12_000, n + " taken and given back in " + ms + " ms");
        } finally {
            w.t.close();
        }
    }

    /** Also for a site without https and on its own port, where the way before kept a place nobody ever came to. */
    @Test
    void aPlaceKeptBeforeTheFirstCaptureIsWhereItGoes() throws Exception {
        ListWorld w = new ListWorld().bare(dir);
        try {
            Engine e = w.t.engine;
            PlaceForm.Api a = ListWorld.get(() -> {
                PlaceForm f = new PlaceForm(List.of("https://shop.test"));
                f.method.setSelectedItem("PATCH");
                f.path.setText("http://10.0.0.7:8080/v2/things/5?x=1");
                return f.value();
            });
            assertEquals(new Service("10.0.0.7", 8080, false), a.service());
            String key = e.moves().remember(a.method(), a.service(), a.path(), "Kho > Hàng");
            byte[] req = "PATCH /v2/things/5 HTTP/1.1\r\nHost: 10.0.0.7:8080\r\n\r\n".getBytes();
            ApiGroup g = e.process(new Engine.Message(a.service(), req, "HTTP/1.1 200 X\r\n\r\n".getBytes(), "http://10.0.0.7:8080/v2/things/5"), "Proxy", true, null);
            e.awaitCaptures();
            assertEquals(key, g.bookKey());
            assertEquals("Kho > Hàng", g.branch());
            w.act(() -> w.t.ui.showPlaceOf(key));
            assertEquals(Part.KEPT, ListWorld.get(w.t.ui.places::part));
            assertEquals(List.of("k" + key), ListWorld.get(() -> w.t.ui.places.table.pickedIds()));
        } finally {
            w.t.close();
        }
    }

    @Test
    void whatIsTypedForAPlace() throws Exception {
        for (String[] c : new String[][] {{"GET", "shop.test", "/a", "https://shop.test"}, {"get", "http://shop.test", "a", null}, {"GET", "", "/a", null}, {"GET", "không phải", "/a", null},
            {"G T", "shop.test", "/a", null}, {"GET", "", "https://x.test:444", "https://x.test:444"}, {"GET", "shop.test", "/a b", null}, {"GET", "http://x.test:80", "/", "http://x.test"}}) {
            PlaceForm f = ListWorld.get(() -> {
                PlaceForm x = new PlaceForm(List.of());
                x.method.setSelectedItem(c[0]);
                x.host.setSelectedItem(c[1]);
                x.path.setText(c[2]);
                return x;
            });
            if (c[3] == null) {
                String why = ListWorld.get(() -> assertThrows(IllegalArgumentException.class, f::value, String.join(" ", c[0], c[1], c[2])).getMessage());
                assertTrue(why.endsWith("."), why);
            } else {
                assertEquals(c[3], PlaceForm.said(ListWorld.get(f::value).service()));
            }
        }
    }

    @Test
    void timesAreNotCutAndWordsHaveNoSigns() {
        String now = themythofcrawl.model.Clock.stamp();
        assertEquals(now.substring(6, 11) + " hôm nay", PlacesPage.time(now));
        assertEquals("07:05 03/02", PlacesPage.time("03/02 07:05:59").replace(" hôm nay", " 03/02").replace(" hôm qua", " 03/02"));
        assertEquals("", PlacesPage.time(null));
        for (PlacementBook.Action a : PlacementBook.Action.values()) {
            assertTrue(PlacesPage.words(a).matches("[\\p{L}, ]+"), a.name());
        }
        for (String[] n : new String[][] {{"bản #2; gốc #1 (API #3) đang ở A > B", "bản gốc là API 3"}, {"bản trùng #4", "lần 4"}, {"hoàn tác dòng nhật ký #12", "hoàn tác"},
            {"hoàn tác sửa giữ chỗ #12", "hoàn tác sửa giữ chỗ"}, {"Gắn nhãn [Tải lại]", "Gắn nhãn Tải lại"}, {"vẫn lưu trong Audit, bấm Hiện để đưa lại", ""}, {"2 khóa chống trùng đã xóa", ""},
            {"3 vị trí giữ chỗ cập nhật", "3 chỗ giữ đổi theo"}, {"Đặt API #7 làm bản gốc (thay API #3)", "Đặt API 7 làm bản gốc (thay API 3)"}, {null, ""}, {"theo dòng Excel", "theo dòng Excel"}}) {
            assertEquals(n[1], PlacesPage.note(n[0]));
        }
    }
}
