package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.server.WriteLog.Want;
import themythofcrawl.ui.ServerFacts.Kind;
import themythofcrawl.ui.ServerPage.By;
import themythofcrawl.ui.ServerPage.Tab;

/** V_16.17: the page "Server" without a window. */
class V1617ServerPageTest {
    private static final String CANCEL = "/api/v1/orders/88/cancel", ORDER = "/api/v1/orders/88", USER = "/api/v1/users/12";

    private static List<String> paths(ServerWorld w) throws Exception {
        return ListWorld.get(() -> w.page().table.ids().stream().map(i -> w.page().facts().row(i).path()).toList());
    }

    /** What a line of the table says, cell by cell. */
    private static List<String> cells(ServerWorld w, String id) throws Exception {
        return ListWorld.get(() -> {
            var t = w.page().table.table;
            for (int r = 0; r < t.getRowCount(); r++) {
                t.changeSelection(r, 0, false, false);
                if (!w.page().table.head(r) && id.equals(w.page().table.current())) {
                    List<String> l = new ArrayList<>();
                    for (int c = 0; c < t.getColumnCount(); c++) {
                        l.add(String.valueOf(t.getValueAt(r, c)));
                    }
                    return l;
                }
            }
            return List.of();
        });
    }

    private static Set<String> columns(ServerWorld w) throws Exception {
        return ListWorld.get(() -> {
            var t = w.page().table.table;
            return java.util.stream.IntStream.range(0, t.getColumnCount()).mapToObj(t::getColumnName).collect(Collectors.toCollection(java.util.LinkedHashSet::new));
        });
    }

    private static void name(ServerWorld w, String path, String name) throws Exception {
        w.pick(path);
        w.act(() -> w.page().pane.fields.get("name").setText(name));
    }

    private static List<Want> names(ServerWorld w, String word) {
        return w.t.ui.tracking.items().stream().limit(6).map(i -> Want.of(i, Map.of("name", word + i.id()))).toList();
    }

    private static ServerWrites.Outcome write(ServerWorld w, List<Want> l) throws Exception {
        ServerWrites.Outcome o = w.t.end(e -> w.t.ui.tracking.writes.start("Ghi tên", w.t.ui.tracking.place(), l, "", x -> {
            w.page().ended(x);
            e.accept(x);
        }));
        w.idle();
        return o;
    }

    @Test
    void itOpensOnWhatThereIsToDoTheMostUrgentFirst(@TempDir Path dir) throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            ServerPage p = w.page();
            FakeTracking.edt(() -> {
                assertEquals(Tab.TODO, p.tab());
                assertEquals("Cần làm 11", p.tabs.optionText(0));
                assertEquals("Danh sách 15", p.tabs.optionText(1));
                assertEquals("Thay đổi", p.tabs.optionText(2));
                assertEquals("Đẩy 2 API chưa đẩy", p.push.getText());
                assertTrue(p.push.isEnabled());
                assertEquals("Đã nối", p.state.getText());
                assertTrue(p.says.getText().matches("Lấy lúc \\d\\d:\\d\\d, 15 API"), p.says.getText());
                assertFalse(p.source.wanted(p.stopRead));
                assertFalse(p.source.wanted(p.connect));
                assertFalse(p.source.wanted(p.decide));
                for (Kind k : Kind.values()) {
                    boolean want = List.of(Kind.PUSH, Kind.CODE, Kind.VULN, Kind.NAME).contains(k);
                    assertEquals(want, p.bar.wanted(p.chips.get(k)), k.label);
                }
            });
            assertEquals(List.of("/api/v1/coupons/apply", "/api/v1/notifications", "/api/v1/users/12", "/api/v1/payments/refund", CANCEL), paths(w).subList(0, 5));
            assertEquals(List.of("GET", "/api/v1/users/12", "Người dùng: xem hồ sơ", "Bình", "Khác mã trả về 200 / 403"), cells(w, w.id("/api/v1/users/12")));
            assertEquals(List.of("POST", "/api/v1/coupons/apply", "Chưa có trên server", "", "Chưa đẩy"), cells(w, w.id("/api/v1/coupons/apply")));
        }
    }

    @Test
    void chipsSearchAndTheWayBack(@TempDir Path dir) throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            ServerPage p = w.page();
            w.act(p.chips.get(Kind.NAME)::doClick);
            assertEquals(7, p.table.size());
            FakeTracking.edt(() -> {
                p.search.setText("binh cancel");
                assertEquals(7, p.table.size(), "not with every letter");
            });
            Thread.sleep(200);
            w.idle();
            assertEquals(List.of(CANCEL), paths(w), "the owner without his accents");
            w.act(() -> p.search.setText("không có gì như vậy"));
            Thread.sleep(200);
            w.idle();
            FakeTracking.edt(() -> {
                assertEquals("Không có dòng nào khớp", p.empty.title());
                assertEquals("Bỏ lọc", p.emptyMain.getText());
                p.emptyMain.doClick();
            });
            w.idle();
            assertEquals(11, p.table.size());
            w.act(() -> p.tab(Tab.LIST));
            assertEquals(15, p.table.size());
            w.act(p.chips.get(Kind.ALONE)::doClick);
            assertEquals(Set.of("/internal/health", "/api/v1/payments/refund"), new HashSet<>(paths(w)));
            w.act(() -> p.tab(Tab.TODO));
            assertEquals(11, p.table.size(), "each tab has its own chip");
            w.act(() -> p.tab(Tab.LIST));
            assertEquals(2, p.table.size());
            w.act(p.chips.get(Kind.ALONE)::doClick);
            assertEquals(15, p.table.size());
        }
    }

    @Test
    void groupedByWhatIsAskedForAndRemembered(@TempDir Path dir) throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            ServerPage p = w.page();
            w.act(() -> p.tab(Tab.LIST));
            assertFalse(columns(w).contains("Host"), "it is on the group rows");
            FakeTracking.edt(() -> assertTrue(p.table.head(0)));
            w.act(() -> p.by(By.BRANCH));
            assertTrue(columns(w).contains("Host"));
            assertEquals(CANCEL, paths(w).get(0), "Cửa hàng > Đơn hàng is the first of the alphabet");
            w.act(() -> p.by(By.OWNER));
            assertEquals("", ListWorld.get(() -> p.facts().row(p.table.ids().get(14)).owner()), "nobody comes last");
            w.act(() -> p.by(By.NONE));
            FakeTracking.edt(() -> assertFalse(p.table.head(0)));
            assertEquals(15, paths(w).size());
            w.act(() -> p.by(By.USER));
            w.act(() -> p.table.foldAll(true));
            assertEquals(0, paths(w).size());
            assertEquals(15, p.table.size(), "closed, not gone");
            w.act(() -> p.table.foldAll(false));
            assertEquals(15, paths(w).size());
            assertEquals("USER", w.t.ui.uiPrefs.get("tmoc.server.page.by"));
        }
    }

    @Test
    void whatIsTypedStaysUntilItIsWrittenOrDropped(@TempDir Path dir) throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            ServerPage p = w.page();
            String id = w.id(CANCEL);
            w.pick(CANCEL);
            FakeTracking.edt(() -> {
                assertEquals(ListWorld.ORDER, p.pane.fields.get("name").getText(), "a name is proposed");
                assertNull(p.table.pickedIds().size() == 1 ? null : "one line");
                assertFalse(p.bottom.wanted(p.writeAll), "a proposal is no change");
            });
            name(w, CANCEL, "Đơn đã mua: hủy đơn");
            name(w, USER, "tên khác");
            assertEquals("Đơn đã mua: hủy đơn", cells(w, id).get(2));
            assertEquals("Đã sửa, chưa ghi", cells(w, id).get(4));
            FakeTracking.edt(() -> {
                assertEquals("2 dòng đã sửa, chưa ghi", p.left.getText());
                assertEquals("Ghi cả 2 dòng...", p.writeAll.getText());
            });
            assertEquals(0, w.t.writes());
            // neither the round read again, nor another tab, nor another line loses it
            w.fetch();
            w.act(() -> p.tab(Tab.LIST));
            w.pick("/api/v1/cart");
            w.pick(CANCEL);
            FakeTracking.edt(() -> assertEquals("Đơn đã mua: hủy đơn", p.pane.fields.get("name").getText()));
            // typed back to what the server has
            name(w, USER, "Người dùng: xem hồ sơ");
            FakeTracking.edt(() -> assertEquals("1 dòng đã sửa, chưa ghi", p.left.getText()));
            // dropped, and the way back
            w.act(p.dropAll::doClick);
            FakeTracking.edt(() -> assertFalse(p.bottom.wanted(p.writeAll)));
            w.act(w.t.ui.toastPane::triggerAction);
            FakeTracking.edt(() -> assertEquals("1 dòng đã sửa, chưa ghi", p.left.getText()));
            // written: nothing is left to write
            assertNull(FakeTracking.why(write(w, List.of(Want.of(p.facts().row(id).item(), Map.of("name", "Đơn đã mua: hủy đơn"))))));
            FakeTracking.edt(() -> {
                assertFalse(p.bottom.wanted(p.writeAll));
                assertTrue(p.left.getText().contains("1 / 1 đã ghi"), p.left.getText());
                assertTrue(p.bottom.wanted(p.back));
            });
            // another round: nothing of the old one stays
            name(w, ORDER, "x");
            w.t.put("4", V117ServerTest.line("z1", "4", "GET", "https://shop.example.test/api/v1/cart", 200, "an", "", 1));
            w.act(() -> w.t.ui.tracking.setConfig(FakeTracking.cfg("4")));
            w.fetch();
            FakeTracking.edt(() -> {
                assertFalse(p.bottom.wanted(p.writeAll));
                assertFalse(p.bottom.wanted(p.hide));
                assertEquals(1, p.facts().lines);
            });
        }
    }

    @Test
    void whatOthersChangedIsDecidedLineByLine(@TempDir Path dir) throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            ServerPage p = w.page();
            List<Want> l = names(w, "n");
            for (String x : List.of("s1", "s2")) {
                w.t.line(x).put("name", "của Bình " + x);
                w.t.line(x).put("updated_by", "binh");
            }
            write(w, l);
            FakeTracking.edt(() -> {
                assertEquals(2, p.facts().count(Kind.CLASH));
                assertTrue(p.source.wanted(p.decide));
                assertEquals("2 dòng người khác vừa sửa...", p.decide.getText());
                assertTrue(p.left.getText().contains("4 / 6 đã ghi, 2 người khác vừa sửa"), p.left.getText());
                assertEquals(2, w.t.ui.tracking.unseen(), "what Bình did is a change to look at, what I wrote is not");
                w.t.ui.tracking.changes().forEach(c -> assertEquals("binh", c.by()));
            });
            // one stays as it is
            w.act(() -> p.tab(Tab.TODO));
            w.act(() -> p.table.pick("s:s1"));
            w.act(() -> V1617OverviewTest.button(p.pane.panel, "Giữ bản trên server").doClick());
            FakeTracking.edt(() -> assertEquals(1, p.facts().count(Kind.CLASH)));
            assertEquals("của Bình s1", w.t.line("s1").get("name"));
            // the other is written over, and only over what was shown
            Want over = ListWorld.get(() -> ServerDialogs.over(p.facts().row("s:s2")));
            assertEquals(Map.of("name", "của Bình s2"), over.from());
            assertNull(FakeTracking.why(write(w, List.of(over))));
            assertEquals("ns2", w.t.line("s2").get("name"));
            FakeTracking.edt(() -> {
                assertEquals(0, p.facts().count(Kind.CLASH));
                assertFalse(p.source.wanted(p.decide));
            });
        }
    }

    @Test
    void theLogShowsEveryLineAndGoesOn(@TempDir Path dir) throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            ServerPage p = w.page();
            w.act(() -> p.tab(Tab.LOG));
            FakeTracking.edt(() -> assertEquals("Chưa ghi gì lên round này", p.empty.title()));
            w.t.meanwhile = c -> {
                if (c.equals("PATCH 3/path/s2/")) {
                    w.t.ui.tracking.writes.stop();
                }
            };
            write(w, names(w, "n"));
            w.t.meanwhile = c -> { };
            FakeTracking.edt(() -> {
                assertEquals(1, p.table.size());
                assertEquals("Ghi tiếp 4 dòng", p.goOn.getText());
                assertTrue(p.bottom.wanted(p.goOn));
                assertTrue(p.bar.wanted(p.more.get("Còn dòng chưa ghi")));
            });
            String text = String.join("\n", texts(p.pane.panel));
            assertTrue(text.contains("Chưa ghi") && text.contains(CANCEL), text);
            w.act(p.goOn::doClick);
            for (int i = 0; i < 200 && ListWorld.get(() -> p.goOn.isShowing() || w.t.ui.tracking.writes.running() != null); i++) {
                Thread.sleep(10);
            }
            w.idle();
            assertEquals(6, w.t.writes());
            FakeTracking.edt(() -> {
                assertFalse(p.bottom.wanted(p.goOn));
                assertEquals("Ghi tên: 6 / 6 đã ghi", p.left.getText());
                assertFalse(p.bar.wanted(p.more.get("Còn dòng chưa ghi")));
            });
            w.act(p.hide::doClick);
            FakeTracking.edt(() -> assertFalse(p.bottom.wanted(p.hide)));
        }
    }

    @Test
    void changesPileUpUntilTheyWereLookedAt(@TempDir Path dir) throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            ServerPage p = w.page();
            w.act(() -> p.tab(Tab.CHANGES));
            FakeTracking.edt(() -> assertEquals("Chưa thấy thay đổi nào", p.empty.title()));
            w.t.line("s1").put("note", "một");
            w.t.line("s1").put("updated_by", "binh");
            w.fetch();
            w.t.line("s2").put("owner", "Chi");
            w.t.line("s2").put("updated_by", "chi");
            w.line("GET", "https://" + ServerWorld.HOST + "/api/v9/moi", "", "", 200).put("user", "binh");
            w.line("GET", "https://" + ServerWorld.HOST + "/api/v9/cua-toi", "", "", 200).put("user", "an");
            w.fetch();
            FakeTracking.edt(() -> {
                assertEquals("Thay đổi 3", p.tabs.optionText(2));
                assertEquals(3, p.table.size(), "what I pushed myself is no news");
                assertTrue(p.seen.isEnabled());
                p.seen.doClick();
            });
            w.idle();
            FakeTracking.edt(() -> {
                assertEquals("Thay đổi", p.tabs.optionText(2));
                assertEquals("Bạn đã xem hết", p.empty.title());
                p.emptyMain.doClick();
            });
            w.idle();
            FakeTracking.edt(() -> assertEquals(4, p.table.size(), "all of them can be looked at again"));
        }
    }

    @Test
    void theSameLineStaysPickedWhateverIsNew(@TempDir Path dir) throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            ServerPage p = w.page();
            w.act(() -> p.tab(Tab.LIST));
            w.act(() -> {
                p.table.pick("s:s5");
                int r = p.table.table.getSelectedRow();
                p.table.table.addRowSelectionInterval(r + 1, r + 2);
            });
            List<String> three = ListWorld.get(() -> p.table.pickedIds());
            assertEquals(3, three.size());
            w.line("GET", "https://" + ServerWorld.HOST + "/api/v0/dau", "", "", 200).put("round_order", 0.5);
            w.fetch();
            assertEquals(new HashSet<>(three), new HashSet<>(ListWorld.get(() -> p.table.pickedIds())), "a new line above");
            w.act(() -> p.by(By.BRANCH));
            assertEquals(new HashSet<>(three), new HashSet<>(ListWorld.get(() -> p.table.pickedIds())), "other columns");
            w.act(() -> p.table.sort(1));
            assertEquals(new HashSet<>(three), new HashSet<>(ListWorld.get(() -> p.table.pickedIds())), "another order");
            // on a narrow page two columns go, the lines stay picked
            w.act(() -> {
                Container root = (Container) w.t.ui.root();
                root.setSize(1000, 700);
                layout(root);
            });
            w.act(() -> p.panel.validate());
            assertEquals(new HashSet<>(three), new HashSet<>(ListWorld.get(() -> p.table.pickedIds())));
        }
    }

    private static void layout(Container c) {
        c.doLayout();
        for (Component x : c.getComponents()) {
            if (x instanceof Container k) {
                layout(k);
            }
        }
    }

    @Test
    void everyEmptyPageSaysWhyAndWhatNext(@TempDir Path dir) throws Exception {
        try (FakeTracking t = new FakeTracking()) {
            t.down = true;
            t.open(dir, "3");
            ServerPage p = t.ui.server;
            FakeTracking.edt(() -> {
                assertEquals("Chưa lấy round 3", p.empty.title());
                assertEquals("Lấy round", p.emptyMain.getText());
                assertEquals("Chưa lấy", p.state.getText());
            });
            t.fetch();
            FakeTracking.edt(() -> {
                assertEquals("Không lấy được round 3", p.empty.title());
                assertEquals("Thử lại", p.emptyMain.getText());
                assertEquals("Không lấy được", p.state.getText());
            });
            FakeTracking.edt(() -> t.ui.tracking.tokens.set("", true));
            FakeTracking.edt(p::changed);
            FakeTracking.edt(() -> {
                assertEquals("Chưa nhập token", p.empty.title());
                assertEquals("Nhập token...", p.emptyMain.getText());
                assertTrue(p.source.wanted(p.connect));
            });
            FakeTracking.edt(() -> t.ui.tracking.setConfig(new themythofcrawl.server.TrackingConfig("", "", "", "", "", "", 0, 0, "")));
            t.settle();
            FakeTracking.edt(p::changed);
            FakeTracking.edt(() -> {
                assertEquals("Chưa nối server theo dõi", p.empty.title());
                assertEquals("Chưa nối", p.state.getText());
                assertFalse(p.again.isEnabled());
            });
        }
        try (FakeTracking t = new FakeTracking()) {                          // nothing to do
            t.put("3", V117ServerTest.line("a1", "3", "GET", "https://shop.example.test/a", 200, "an", "Có tên", 1));
            t.open(dir.resolve("b"), "3");
            t.fetch();
            ServerPage p = t.ui.server;
            FakeTracking.edt(p::reload);
            for (int i = 0; i < 300 && !ListWorld.get(p::idle); i++) {
                Thread.sleep(10);
            }
            FakeTracking.edt(() -> {
                assertEquals(Tab.LIST, p.tab(), "the first look is not on an empty page");
                p.tab(Tab.TODO);
                assertEquals("Không còn việc nào ở server", p.empty.title());
                p.emptyMain.doClick();
                assertEquals(1, p.table.size());
            });
        }
    }

    @Test
    void theSameNumbersEverywhere(@TempDir Path dir) throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            MainPanel ui = w.t.ui;
            FakeTracking.edt(() -> {
                ServerFacts f = w.page().facts();
                Inbox.Kind k = ui.inbox.kinds().stream().filter(x -> x.hint().startsWith("Dòng trên server chưa có tên")).findFirst().orElseThrow();
                assertEquals(f.count(Kind.NAME), k.count().getAsInt());
                assertEquals(ui.compare.view().count(themythofcrawl.app.Compare.Group.PUSH), f.missing);
                k.open().run();
                assertEquals(Tab.TODO, w.page().tab());
                assertTrue(w.page().table.ids().stream().allMatch(i -> f.row(i).is(Kind.NAME)), "the job opens on just these");
            });
        }
    }

    @Test
    void theMenuOfOneLineOfManyAndOfWhatIsNotThere(@TempDir Path dir) throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            ServerPage p = w.page();
            w.pick(CANCEL);
            Map<String, Boolean> one = menu(p);
            for (String x : List.of("Sửa tên, ghi chú, người làm", "Đặt tên theo nhánh...", "Ghi người làm là an...", "Xem trong Cây", "Chép tên nhánh", "Chép URL")) {
                assertEquals(Boolean.TRUE, one.get(x), x + " in " + one);
            }
            assertEquals(Boolean.FALSE, one.get("Chép tên trên server"), "it has none");
            w.pick("/api/v1/coupons/apply");
            Map<String, Boolean> missing = menu(p);
            assertEquals(Boolean.TRUE, missing.get("Đẩy ở trang Đối chiếu..."));
            assertFalse(missing.containsKey("Sửa tên, ghi chú, người làm"), "there is no line to write on");
            w.act(() -> p.tab(Tab.LIST));
            w.act(p.table.table::selectAll);
            Map<String, Boolean> many = menu(p);
            assertEquals(Boolean.FALSE, many.get("Xem trong Cây"));
            assertFalse(many.containsKey("Sửa tên, ghi chú, người làm"));
            // the button at the top leads to the page that pushes, with nothing pushed yet
            w.act(p.push::doClick);
            FakeTracking.edt(() -> assertTrue(w.t.ui.comparePage.cards.card(themythofcrawl.app.Compare.Group.PUSH).isSelected()));
            assertEquals(0, w.t.writes());
        }
    }

    private static Map<String, Boolean> menu(ServerPage p) throws Exception {
        return ListWorld.get(() -> {
            Map<String, Boolean> m = new java.util.LinkedHashMap<>();
            JPopupMenu x = p.rowMenu();
            assertNotNull(x);
            collect(x, m);
            return m;
        });
    }

    private static void collect(Container c, Map<String, Boolean> into) {
        for (Component x : c.getComponents()) {
            if (x instanceof JMenuItem i) {
                String s = i.getAccessibleContext().getAccessibleName();
                into.put(i.getText() == null || i.getText().isBlank() ? s : i.getText(), i.isEnabled());
            } else if (x instanceof Container k) {
                collect(k, into);
            }
        }
    }

    private static List<String> texts(Container c) throws Exception {
        List<String> l = new ArrayList<>();
        FakeTracking.edt(() -> walk(c, l));
        return l;
    }

    private static void walk(Container c, List<String> into) {
        for (Component x : c.getComponents()) {
            if (x instanceof JLabel k) {
                into.add(k.getText());
            } else if (x instanceof javax.swing.text.JTextComponent k) {
                into.add(k.getText());
            }
            if (x instanceof Container k) {
                walk(k, into);
            }
        }
    }

    @Test
    @Speed
    void aBigRoundStaysQuick(@TempDir Path dir) throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir).large(3_000)) {
            ServerPage p = w.page();
            long[] ms = new long[5];
            FakeTracking.edt(() -> {
                assertEquals(3_015, p.facts().lines);
                for (int k = 0; k < 3; k++) {                              // the third is what the user sees
                    long t0 = System.nanoTime();
                    p.tab(Tab.LIST);
                    ms[0] = (System.nanoTime() - t0) / 1_000_000;
                    t0 = System.nanoTime();
                    p.search.setText("kho don");
                    p.fill();
                    ms[1] = (System.nanoTime() - t0) / 1_000_000;
                    assertTrue(p.table.size() > 10 && p.table.size() < 3_000, p.table.size() + "");
                    p.search.setText("");
                    t0 = System.nanoTime();
                    p.by(k % 2 == 0 ? By.BRANCH : By.HOST);
                    ms[2] = (System.nanoTime() - t0) / 1_000_000;
                    t0 = System.nanoTime();
                    p.table.sort(2);
                    ms[3] = (System.nanoTime() - t0) / 1_000_000;
                }
                long t0 = System.nanoTime();
                p.reload();
                ms[4] = (System.nanoTime() - t0) / 1_000_000;
            });
            System.out.println("3,000 lines: open " + ms[0] + ", filter " + ms[1] + ", group " + ms[2] + ", sort " + ms[3] + ", ask again " + ms[4] + " ms");
            for (long x : ms) {
                assertTrue(x < 200, java.util.Arrays.toString(ms));
            }
            w.idle();
        }
    }
}
