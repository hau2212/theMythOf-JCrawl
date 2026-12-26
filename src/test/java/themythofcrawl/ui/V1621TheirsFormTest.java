package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.project.SyncRecord;

/** V_16.21: "API của người khác". */
@ExtendWith(NoHiddenErrors.class)
class V1621TheirsFormTest {
    @TempDir
    Path dir;
    private ListWorld w;

    @BeforeEach
    void open() throws Exception {
        w = new ListWorld().open(dir);
    }

    @AfterEach
    void close() throws Exception {
        w.close();
    }

    private void theirs(String who, String letter, int gid, String branch, String method, String path, int http, String file, Map<String, Object> more) throws Exception {
        Map<String, Object> m = new LinkedHashMap<>(more);
        m.put("row", "K:" + method + " " + path);
        m.put("gid", gid);
        m.put("method", method);
        m.put("path", path);
        m.put("host", "https://shop.example.test");
        m.put("branch", branch);
        m.put("http", http);
        m.put("file", file);
        String id = SyncRecord.API + ":" + letter + ":" + who + ":" + gid;
        w.act(() -> w.t.ui.project.store().putLocal(new SyncRecord(id, SyncRecord.API, who, letter, m, System.currentTimeMillis(), who, false, 0L)));
    }

    private void some() throws Exception {
        w.act(() -> w.t.ui.project.config().shareDetails = true);
        theirs("Bình", "B", 1, ListWorld.CART, "GET", "/api/v1/cart", 200, "f1", Map.of("tags", List.of("BUG", "LA"), "bugs", List.of("Dữ liệu người khác · Cao · Đã xác nhận"),
                "roles", List.of(Map.of("role", "Khách", "status", 403L, "length", 1234L), Map.of("role", "Admin", "status", 0L, "length", 0L))));
        theirs("Bình", "B", 2, ListWorld.CART, "DELETE", "/api/v1/cart/items/9", 500, "f2", Map.of());
        theirs("Bình", "B", 3, "", "GET", "/api/v1/shift/today", 0, "", Map.of());
        theirs("Bình", "B", 4, ListWorld.USER, "GET", "/an", 200, "f4", Map.of("hidden", true));
        theirs("Chi", "C", 1, ListWorld.USER, "GET", "/api/v1/users", 200, "f5", Map.of());
        theirs("An", "A", 1, ListWorld.USER, "GET", "/cua-toi", 200, "f6", Map.of());
    }

    private TheirsForm form() throws Exception {
        TheirsForm[] f = {null};
        w.act(() -> f[0] = new TheirsForm(w.t.ui));
        return f[0];
    }

    private static void until(BooleanSupplier ok) throws Exception {
        boolean[] b = {false};
        for (long end = System.currentTimeMillis() + 10_000; !b[0]; Thread.sleep(3)) {
            assertTrue(System.currentTimeMillis() < end, "takes too long");
            FakeTracking.edt(() -> b[0] = ok.getAsBoolean());
        }
    }

    private static List<String> seen(Container c) {
        List<String> out = new ArrayList<>();
        for (Component x : c.getComponents()) {
            if (x.isVisible()) {
                if (x instanceof javax.swing.JLabel l && l.getText() != null) {
                    out.add(l.getText());
                } else if (x instanceof javax.swing.text.JTextComponent t) {
                    out.add(t.getText());
                } else if (x instanceof javax.swing.AbstractButton b) {
                    out.add(b.getText());
                }
                if (x instanceof Container k) {
                    out.addAll(seen(k));
                }
            }
        }
        return out;
    }

    @Test
    void nothingToSeeSaysWhyAndWhatToDo() throws Exception {
        TheirsForm f = form();
        w.act(() -> {
            assertTrue(seen(f.panel).contains("Nhóm chưa chia sẻ chi tiết từng API"), seen(f.panel).toString());
            assertTrue(seen(f.panel).contains("Mở Làm chung"), "the PIC can turn it on");
            w.t.ui.project.config().shareDetails = true;
            f.people(null);
            assertTrue(seen(f.panel).contains("Chưa nhận được API nào của người khác"));
        });
        some();
        w.act(() -> {
            f.people(null);
            assertEquals(2, f.who.getItemCount(), "comes in while the window is open");
            assertFalse(seen(f.panel).contains("Chưa nhận được API nào của người khác"));
        });
    }

    @Test
    void onlyWhatOthersShow() throws Exception {
        some();
        TheirsForm f = form();
        w.act(() -> {
            assertEquals("B · Nhân viên, Bình (3)", f.who.getItemAt(0));
            assertTrue(f.who.getItemAt(1).endsWith(", Chi (1)"), f.who.getItemAt(1));
            assertEquals("3 API", f.count.getText());
            assertEquals(3, f.table.ids().size(), "neither a hidden one nor my own");
            f.search.setText("DELETE");
            assertEquals(List.of("api:B:Bình:2"), f.table.ids());
            assertEquals("1 trên 3 API", f.count.getText());
            f.search.setText("gio hang");
            f.search.setText("khong co");
            assertTrue(f.table.ids().isEmpty());
            assertTrue(seen(f.panel).contains("Bỏ lọc"), seen(f.panel).toString());
            f.search.setText("");
            assertEquals(3, f.table.ids().size());
            f.who.setSelectedIndex(1);
            assertEquals(List.of("api:C:Chi:1"), f.table.ids());
            assertEquals("api:C:Chi:1", f.table.current(), "the first one is picked");
        });
    }

    @Test
    void aRowOfTheListIsFoundAtWhoeverHasIt() throws Exception {
        some();
        TheirsForm f = form();
        w.act(() -> {
            f.search.setText("xyz");
            f.people("K:GET /api/v1/users");
            assertEquals(1, f.who.getSelectedIndex());
            assertEquals("api:C:Chi:1", f.table.current());
            f.people("K:GET /chua/ai/goi");
            assertEquals("API này chưa có ai khác gửi chi tiết lên.", f.count.getText());
        });
    }

    @Test
    void whatIsSaidOfOne() throws Exception {
        some();
        TheirsForm f = form();
        w.act(() -> {
            f.table.pick("api:B:Bình:1");
            String all = String.join("|", seen(f.info));
            for (String s : List.of(ListWorld.CART, "https://shop.example.test", "Bình bắt", "200", "403, dài 1.234", "Chưa gọi", "Dữ liệu người khác, Cao, Đã xác nhận", "LA")) {
                assertTrue(all.contains(s), s + " in " + all);
            }
            f.table.pick("api:B:Bình:3");
            all = String.join("|", seen(f.info));
            assertTrue(all.contains("Chưa gửi"), all);
            assertFalse(all.contains("Lỗi đã đánh dấu"), all);
            f.part.setSelectedIndex(1, true);
            assertEquals("Chưa có request và response của API này", f.standing());
        });
    }

    @Test
    void theTextIsReadWhenItIsLookedAt() throws Exception {
        some();
        TheirsForm f = form();
        List<String> asked = java.util.Collections.synchronizedList(new ArrayList<>());
        w.act(() -> {
            f.fetch = file -> {
                asked.add(file);
                return Map.of("request", "POST /a HTTP/1.1\r\nHost: x\r\n\r\n{\"a\":1}", "response", "", "truncated", false);
            };
            f.table.pick("api:B:Bình:1");
        });
        assertEquals(List.of(), asked, "not before the user looks at it");
        w.act(() -> {
            f.part.setSelectedIndex(1, true);
            assertEquals("Đang tải...", f.standing());
        });
        until(() -> f.standing().equals("1"));
        w.act(() -> {
            assertTrue(f.request.getText().contains("  \"a\": 1"), f.request.getText());
            assertFalse(f.request.getText().contains("\r"));
            f.part.setSelectedIndex(2, true);
            assertEquals("Không có response", f.response.getText());
            f.part.setSelectedIndex(0, true);
            f.part.setSelectedIndex(1, true);
        });
        assertEquals(List.of("f1"), asked, "once");
    }

    @Test
    @NoHiddenErrors.Expected
    void failedCanBeTriedAgain() throws Exception {
        some();
        TheirsForm f = form();
        int[] n = {0};
        w.act(() -> {
            f.fetch = file -> {
                if (n[0]++ == 0) {
                    throw new java.io.IOException("Mất mạng");
                }
                return Map.of("request", "GET /b HTTP/1.1", "response", "HTTP/1.1 200 OK", "truncated", true);
            };
            f.table.pick("api:B:Bình:1");
            f.part.setSelectedIndex(2, true);
        });
        until(() -> f.standing().equals("Không tải được"));
        w.act(() -> {
            assertTrue(f.again.isVisible());
            assertTrue(seen(f.panel).contains("Mất mạng"));
            f.again.doClick(0);
        });
        until(() -> f.standing().equals("2"));
        w.act(() -> assertTrue(f.response.getText().endsWith("Chỉ có 256 KB đầu."), f.response.getText()));
    }

    /** The answer for the first comes after the second was picked. */
    @Test
    void aLateAnswerIsNotShownForAnotherApi() throws Exception {
        some();
        TheirsForm f = form();
        CountDownLatch late = new CountDownLatch(1);
        FakeTracking.edt(() -> {
            f.fetch = file -> {
                if (file.equals("f1")) {
                    late.await();
                }
                return Map.of("request", "của " + file, "response", "");
            };
            f.table.pick("api:B:Bình:1");
            f.part.setSelectedIndex(1, true);
            f.table.pick("api:B:Bình:2");
        });
        until(() -> f.standing().equals("1"));
        late.countDown();
        w.idle();
        w.act(() -> {
            assertEquals("của f2", f.request.getText());
            f.table.pick("api:B:Bình:1");
        });
        until(() -> f.standing().equals("1") && f.request.getText().equals("của f1"));
    }
}
