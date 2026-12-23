package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;

import javax.swing.JButton;
import javax.swing.JTable;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Marking.Where;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.MarkDraft.Part;
import themythofcrawl.core.MarkDraft.Row;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;
import themythofcrawl.app.Prefs;

/** V_16.14: the windows about the parts of a path that change, as they are clicked. Those that open a window need a screen. */
class V1614MarkDialogTest {
    @TempDir
    Path tmp;
    private Engine e;
    private MainPanel ui;

    private void open(boolean window) throws Exception {
        Assumptions.assumeTrue(!window || !GraphicsEnvironment.isHeadless(), "cần màn hình");
        e = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), null);
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), null);
        ws.setRoot(tmp);
        e.open(ws.create("Cong thu", "admin"));
        SwingUtilities.invokeAndWait(() -> ui = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "p"));
    }

    @AfterEach
    void close() throws Exception {
        if (ui != null) {
            SwingUtilities.invokeAndWait(() -> {
                for (Window w : Window.getWindows()) {
                    w.dispose();
                }
                ui.dispose();
            });
        }
        if (e != null) {
            e.close();
        }
    }

    private static void on(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    private static void until(String what, BooleanSupplier b) throws Exception {
        long end = System.currentTimeMillis() + 10_000;
        boolean[] ok = new boolean[1];
        while (!ok[0] && System.currentTimeMillis() < end) {
            on(() -> ok[0] = b.getAsBoolean());
            Thread.sleep(15);
        }
        assertTrue(ok[0], what);
    }

    private MarkDialog dialog(String path) throws Exception {
        MarkDialog[] d = new MarkDialog[1];
        on(() -> d[0] = MarkDialog.open(ui, new Where(MarkPreview.SITE, path)));
        until("mở xong", () -> d[0].ready());
        return d[0];
    }

    private Set<String> paths() {
        Set<String> s = new TreeSet<>();
        e.groups().forEach(g -> s.add(e.sameApi().template(g)));
        return s;
    }

    @Test
    void highlightTickSaveAndTakeBack() throws Exception {
        open(true);
        MarkPreview.shop(e);
        Set<String> before = paths();
        MarkDialog d = dialog("/api/users/binh");
        on(() -> assertFalse(d.save.isEnabled(), "chưa chọn gì thì chưa lưu được"));
        on(() -> d.field.click(2));
        until("tính xong", () -> d.ready() && d.save.isEnabled());
        assertEquals(Map.of(2, "user"), d.variables());
        on(() -> {
            assertEquals(List.of("binh", "an.nguyen", "chi_le", "dung"), d.same.rows.stream().map(Row::key).toList());
            assertEquals(Set.of("me", "roster", "search"), new TreeSet<>(d.apart.rows.stream().map(Row::key).toList()));
            assertTrue(d.note.text().startsWith("4 dòng thành 1 API"), d.note.text());
            assertEquals("Gộp thành 1 API", d.save.getText());
            d.same.turn(0);
            assertTrue(d.same.rows.get(0).ticked(), "đường dẫn đang chọn luôn ở trong");
            d.same.turn(3);
        });
        until("bỏ tích dung", () -> d.ready() && d.note.text().startsWith("3 dòng"));
        on(() -> assertEquals("dung", d.same.rows.get(3).key(), "bỏ tích thì vẫn đứng yên một chỗ"));

        // a function among the names: said before it is saved
        int me = d.apart.rows.stream().map(Row::key).toList().indexOf("search");
        on(() -> d.apart.turn(me));
        until("cảnh báo", () -> d.ready() && d.note.text().contains("chức năng khác"));
        on(() -> d.apart.turn(me));
        until("hết cảnh báo", () -> d.ready() && !d.note.text().contains("chức năng khác"));

        on(() -> d.save.doClick());
        until("đóng sau khi lưu", () -> !d.frame().dialog.isDisplayable());
        assertTrue(paths().contains("/api/users/{user}"), paths().toString());
        assertTrue(paths().contains("/api/users/dung"));
        assertTrue(paths().contains("/api/users/me"));
        assertTrue(ui.toastPane.lastMessage().contains("/api/users/{user}"), ui.toastPane.lastMessage());
        on(() -> ui.toastPane.triggerAction());
        until("hoàn tác", () -> paths().equals(before));
    }

    /** The message stays for some seconds: opened another workspace meanwhile, it must not change that one. */
    @Test
    void undoDoesNotReachAnotherWorkspace() throws Exception {
        open(false);
        MarkPreview.shop(e);
        themythofcrawl.app.SameApi.Edit done = e.sameApi().edit(now -> List.of(ApiMatch.Rule.whole("https://api.example.test", "/api/users", "user",
                Set.of("binh", "dung"), Set.of(), Set.of("$"))), "thử");
        on(() -> MarkDialogs.said(ui, "Đã gộp", done));
        java.util.function.Supplier<List<ApiMatch.Rule>> rules = () -> e.sameApi().index().rules();
        e.open(ui.workspaces.create("Cong thu", "khac"));
        MarkPreview.shop(e);
        e.sameApi().edit(now -> done.after(), "thử");
        List<ApiMatch.Rule> there = rules.get();
        on(() -> ui.toastPane.triggerAction());
        Thread.sleep(300);
        assertEquals(there, rules.get());
        assertTrue(ui.toastPane.lastMessage().contains("workspace khác"), ui.toastPane.lastMessage());
    }

    @Test
    void severalLinesPickedInTheTableAreTickedAlready() throws Exception {
        open(true);
        MarkPreview.shop(e);
        List<ApiGroup> gs = e.groups().stream().filter(g -> Set.of("/api/users/roster", "/api/users/binh").contains(g.path())).toList();
        assertEquals(2, gs.size());
        MarkDialog[] d = new MarkDialog[1];
        on(() -> d[0] = MarkDialog.open(ui, gs));
        until("mở xong", () -> d[0].ready() && d[0].save.isEnabled());
        assertEquals(Set.of(2), d[0].variables().keySet());
        on(() -> assertTrue(d[0].apart.rows.stream().filter(r -> r.key().equals("roster")).allMatch(Row::ticked), d[0].apart.rows.toString()));
    }

    @Test
    void whatJCrawlFoundByItselfIsShownAndCanBeTakenApart() throws Exception {
        open(true);
        MarkPreview.shop(e);
        assertTrue(paths().contains("/api/orders/{id}"));
        MarkDialog d = dialog("/api/orders/1041");
        assertTrue(d.note.text().contains("nét đứt"), d.note.text());
        on(() -> d.field.click(2));
        until("xem giá trị", () -> d.ready() && d.same.rows.size() == 5);
        on(() -> d.field.click(2));
        until("tách", () -> d.ready() && d.save.isEnabled() && d.save.getText().equals("Tách thành dòng riêng"));
        on(() -> d.save.doClick());
        until("đã tách", () -> paths().containsAll(Set.of("/api/orders/1041", "/api/orders/1045")));
        assertFalse(paths().contains("/api/orders/{id}"));
    }

    @Test
    void questionsOneAfterTheOther() throws Exception {
        open(true);
        MarkPreview.shop(e);
        int n = ui.marking.asks().size();
        assertTrue(n >= 1);
        on(() -> ui.tick(true));
        on(() -> assertTrue(ui.api.markStrip.isVisible()));
        Set<String> before = paths();
        on(() -> MarkDialog.questions(ui));
        for (int i = 0; i < 12 && !ui.marking.asks().isEmpty(); i++) {
            ApiMatch.Ask first = ui.marking.asks().get(0);
            until("câu hỏi " + i, () -> button("Để riêng tất cả") != null && button("Để riêng tất cả").isEnabled());
            Thread.sleep(150);
            on(() -> button("Để riêng tất cả").doClick());
            until("đã trả lời " + i, () -> !ui.marking.asks().contains(first));
        }
        assertEquals(List.of(), ui.marking.asks());
        assertEquals(before, paths(), "trả lời không thì không gộp gì");
        until("đóng khi hết câu", () -> button("Để riêng tất cả") == null);
        on(() -> ui.tick(true));
        on(() -> assertFalse(ui.api.markStrip.isVisible(), "hết câu hỏi thì hết dòng nhắc"));
    }

    private static JButton button(String text) {
        for (Window w : Window.getWindows()) {
            if (w instanceof javax.swing.JDialog d && d.isVisible()) {
                JButton b = UiPreview.findButton(d.getContentPane(), text);
                if (b != null) {
                    return b;
                }
            }
        }
        return null;
    }

    @Test
    void theStripStaysHiddenUntilThereIsSomethingNew() throws Exception {
        open(false);
        MarkPreview.shop(e);
        MarkDialogs.Strip s = ui.api.markStrip;
        on(() -> ui.tick(true));
        on(() -> {
            assertTrue(s.isVisible());
            UiPreview.findButton(s, "Ẩn").doClick();
            assertFalse(s.isVisible());
            ui.tick(true);
            assertFalse(s.isVisible(), "đã ẩn thì không hiện lại vì cùng câu hỏi đó");
        });
        Set<String> had = e.sameApi().askedAt();
        for (String u : List.of("mai", "lan", "cuc")) {
            MarkPreview.api(e, "GET", "/api/khac/nguoi/" + u, 200, "{\"hoTen\":\"" + u + "x\",\"tuoi\":3,\"noiO\":\"b\"}");
        }
        e.sameApi().settleNow();
        assertFalse(had.containsAll(e.sameApi().askedAt()), "có câu hỏi mới: " + e.sameApi().askedAt());
        on(() -> ui.tick(true));
        on(() -> assertTrue(s.isVisible()));
    }

    /** Clicks and drags in the path itself. */
    @Test
    void theFieldTakesWholePiecesPartsAndMistakes() throws Exception {
        on(() -> {
            MarkField f = new MarkField();
            int[] n = {0};
            f.set(List.of("api", "sp-1042.html", "x"), Map.of(), Map.of(2, Part.whole("id")), i -> "v" + i, () -> n[0]++);
            f.click(0);
            f.click(0);
            assertEquals(Map.of(), f.marks());
            assertEquals(Set.of(), f.off(), "bấm nhầm rồi bỏ thì như chưa bấm");
            f.select(new int[] {1, 3}, new int[] {1, 6});
            assertEquals(new Part("sp-", ".html", "v1"), f.marks().get(1));
            f.select(new int[] {1, 6}, new int[] {1, 3});
            assertEquals(1, f.marks().size(), "kéo từ phải sang trái cũng vậy");
            f.click(2);
            assertEquals("id", f.marks().get(2).name());
            f.click(2);
            assertEquals(Set.of(2), f.off(), "phần JCrawl tự nhận mà bỏ là muốn để riêng");
            f.rename(1, "ma");
            assertEquals("ma", f.marks().get(1).name());
            f.click(9);
            f.click(-1);
            assertEquals(1, f.marks().size());
            assertTrue(n[0] >= 6);
            assertTrue(f.getAccessibleContext().getAccessibleName().contains("sp-1042.html"));
            for (int w : new int[] {40, 300, 1200}) {               // a long path in a narrow window still paints
                f.setSize(w, 60);
                f.doLayout();
                java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, Math.max(1, f.getPreferredSize().height), java.awt.image.BufferedImage.TYPE_INT_RGB);
                f.paint(img.createGraphics());
            }
        });
    }

    @Test
    void theListShowsOneRowPerMarkAndTakesItApart() throws Exception {
        open(true);
        MarkPreview.shop(e);
        MarkDialog d = dialog("/api/kx72ab/shelf/sach/item/but-chi");
        on(() -> List.of(1, 3, 5).forEach(d.field::click));
        until("tính xong", () -> d.ready() && d.save.isEnabled());
        on(() -> d.save.doClick());
        until("đã gộp", () -> !d.frame().dialog.isDisplayable());
        Set<String> after = paths();
        on(() -> MarkDialogs.list(ui));
        until("có một dòng", () -> table() != null && table().getRowCount() == 1);
        on(() -> {
            assertEquals("6 đường dẫn", table().getValueAt(0, 1));
            assertEquals("api.example.test, mọi method", table().getValueAt(0, 2));
            button("Tách lại").doClick();
        });
        until("đã tách", () -> !paths().equals(after) && table() != null && table().getRowCount() == 0);
        assertTrue(paths().contains("/api/kx72ab/shelf/sach/item/but-chi"));
        on(() -> assertFalse(button("Tách lại").isEnabled()));
    }

    private static JTable table() {
        for (Window w : Window.getWindows()) {
            if (w instanceof javax.swing.JDialog d && d.isVisible()) {
                for (java.awt.Component c : MarkDialog.parts(d.getContentPane())) {
                    if (c instanceof JTable t) {
                        return t;
                    }
                }
            }
        }
        return null;
    }

    /** An old workspace: the row says so, nothing changes before the user agrees, and the copy is there. */
    @Test
    void anOldWorkspaceIsShownWhatWillChange() throws Exception {
        open(true);
        MarkPreview.api(e, "GET", "/api/orders/70001", 200, "{\"id\":70001,\"tong\":2}");
        Path at = Path.of(e.workspaceLocation());
        e.flush();
        themythofcrawl.app.V1614LinesTest.asBefore(at);
        e.open(new FileStorage(at, "admin"));
        for (int i = 2; i < 6; i++) {
            MarkPreview.api(e, "GET", "/api/orders/7000" + i, 200, "{\"id\":7000" + i + ",\"tong\":2}");
        }
        assertTrue(e.sameApi().old());
        int n = e.groups().size();
        on(() -> ui.tick(true));
        on(() -> {
            assertTrue(ui.api.markStrip.isVisible());
            assertNull(MarkDialog.open(ui, new Where(MarkPreview.SITE, "/api/orders/70001")), "phải đồng ý đổi trước");
        });
        until("xem trước", () -> button("Đổi sang cách mới") != null && button("Đổi sang cách mới").isEnabled() && table() != null);
        assertEquals(n, e.groups().size());
        on(() -> button("Đổi sang cách mới").doClick());
        until("đã đổi rồi mở tiếp hộp đánh dấu", () -> !e.sameApi().old() && button("Các mẫu đã đánh dấu") != null);
        assertEquals(1, e.groups().size());
        assertEquals(1, themythofcrawl.store.Workspaces.inProject(at.getParent()).stream().filter(i -> i.name().contains("trước khi đổi cách nhận diện")).count());
    }
}
