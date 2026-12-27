package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.CallDiff;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.Service;
import themythofcrawl.ui.theme.Theme;

/** V_16.23 "So 1": two calls beside each other, from one place that differs to the next, only those or everything. Made-up data. */
class V1623CompareTest {
    private static final Service S = new Service("shop.example.test", 443, true);
    private static final String BODY = "{\"id\":2071,\"status\":\"%s\",\"total\":%d,\"a\":1,\"b\":2,\"c\":3,\"d\":4,\"e\":5,\"f\":6,\"g\":7,\"last\":\"%s\"}";

    private static Exchange ex(String cookie, int code, String body) {
        String q = "GET /api/v1/orders/2071 HTTP/1.1\r\nHost: shop.example.test\r\nAccept: a\r\nAccept-Language: vi\r\nUser-Agent: x\r\nReferer: y\r\nCookie: sid=" + cookie + "; theme=dark\r\n\r\n";
        String a = "HTTP/1.1 " + code + " OK\r\nContent-Type: application/json\r\nServer: s\r\nVary: v\r\nX-A: 1\r\nX-B: 2\r\n\r\n" + body;
        return new Exchange(S, "GET", "/api/v1/orders/2071", Blob.of(q.getBytes(StandardCharsets.UTF_8)), Blob.of(a.getBytes(StandardCharsets.UTF_8)), code, body.length(), 1000L, "01_Admin");
    }

    private static Exchange left() {
        return ex("u7Qe41kd90", 200, String.format(BODY, "dang_giao", 420_000, "x"));
    }

    private static Exchange right() {
        return ex("m3Zt88pa17", 200, String.format(BODY, "cho_lay_hang", 380_000, "y"));
    }

    private static void on(Runnable r) throws Exception {
        try {
            SwingUtilities.invokeAndWait(r);
        } catch (java.lang.reflect.InvocationTargetException e) {
            if (e.getCause() instanceof Error x) {
                throw x;
            }
            throw (Exception) e.getCause();
        }
    }

    private static void layout(Component c) {
        c.doLayout();
        if (c instanceof Container k) {
            for (Component x : k.getComponents()) {
                layout(x);
            }
        }
    }

    private static void size(ComparePane p, int w, int h) throws Exception {
        for (int i = 0; i < 3; i++) {
            on(() -> {
                p.setSize(w, h);
                layout(p);
            });
        }
    }

    private static ComparePane pane(Prefs prefs, Exchange a, Exchange b) throws Exception {
        ComparePane[] p = new ComparePane[1];
        on(() -> p[0] = new ComparePane(prefs, "Đang dùng", "Bản chọn"));
        size(p[0], 900, 300);
        show(p[0], a, b);
        size(p[0], 900, 300);
        return p[0];
    }

    private static void show(ComparePane p, Exchange a, Exchange b) throws Exception {
        CallDiff.Both[] was = new CallDiff.Both[1], now = new CallDiff.Both[1];
        on(() -> {
            p.show(a, "13:07:38", b, "13:06:05");
            was[0] = p.shown();
        });
        long end = System.currentTimeMillis() + 10_000;
        do {
            Thread.sleep(5);
            on(() -> now[0] = p.shown());
        } while (now[0] == was[0] && System.currentTimeMillis() < end);
        assertNotEquals(was[0], now[0], "compared");
    }

    private static List<String> bands(ComparePane p) throws Exception {
        List<List<String>> l = new java.util.ArrayList<>();
        on(() -> l.add(p.view.bands()));
        return l.get(0);
    }

    @Test
    void onlyWhatDiffersAndEverything() throws Exception {
        Prefs prefs = Prefs.memory();
        ComparePane p = pane(prefs, left(), right());
        List<String> few = bands(p);
        assertEquals("Request|1 chỗ khác", few.get(0));
        assertTrue(few.contains("Response|2 chỗ khác"), few::toString);
        assertTrue(few.stream().anyMatch(x -> x.endsWith("dòng giống nhau")), few::toString);
        assertTrue(few.stream().noneMatch(x -> x.contains("\"d\"")), few::toString);
        assertTrue(few.contains("GET /api/v1/orders/2071 HTTP/1.1|GET /api/v1/orders/2071 HTTP/1.1"), "the first line is always there");
        assertTrue(few.contains("Cookie: sid=u7Qe41kd90; theme=dark|Cookie: sid=m3Zt88pa17; theme=dark"), "nothing is hidden");
        assertEquals("Khác 4 dòng, 3 chỗ", p.said());
        on(() -> p.much.setSelectedIndex(1, true));
        List<String> all = bands(p);
        assertTrue(all.stream().noneMatch(x -> x.endsWith("dòng giống nhau")) && all.stream().anyMatch(x -> x.contains("\"d\"")), all::toString);
        assertEquals("1", prefs.get(ComparePane.KEY));
        ComparePane other = pane(prefs, left(), right());
        assertEquals(all, bands(other), "every view of this kind remembers it");
        on(() -> other.much.setSelectedIndex(0, true));
        assertEquals(few, bands(other));
        show(p, left(), right());
        assertEquals(few, bands(p), "also one that is open already, with the next call");
    }

    @Test
    void aFoldedStretchOpensAndClosesWithAClick() throws Exception {
        ComparePane p = pane(Prefs.memory(), left(), right());
        List<String> few = bands(p);
        int at = java.util.stream.IntStream.range(0, few.size()).filter(i -> few.get(i).endsWith("dòng giống nhau")).findFirst().orElseThrow();
        int hidden = Integer.parseInt(few.get(at).split(" ")[0]);
        click(p, at, 1, 0);
        List<String> open = bands(p);
        assertEquals(few.size() + hidden, open.size());
        assertEquals(few.get(at), open.get(at), "the line to close it with stays");
        click(p, at, 1, 0);
        assertEquals(few, bands(p));
    }

    private static void click(ComparePane p, int band, int times, int more) throws Exception {
        on(() -> {
            Rectangle r = p.view.band(band);
            mouse(p.view, MouseEvent.MOUSE_PRESSED, 60, r.y + r.height / 2, times, more);
            mouse(p.view, MouseEvent.MOUSE_RELEASED, 60, r.y + r.height / 2, times, more);
        });
    }

    private static void mouse(DiffView v, int id, int x, int y, int times, int more) {
        v.dispatchEvent(new MouseEvent(v, id, System.currentTimeMillis(), InputEvent.BUTTON1_DOWN_MASK | more, x, y, times, false, MouseEvent.BUTTON1));
    }

    @Test
    void fromPlaceToPlace() throws Exception {
        ComparePane p = pane(Prefs.memory(), left(), right());
        on(() -> {
            assertEquals(3, p.view.places());
            assertEquals(0, p.view.place());
            for (int want : new int[] {1, 2, 3, 1}) {
                p.down.doClick(0);
                assertEquals(want, p.view.place());
                assertTrue(p.view.getVisibleRect().height > 0);
            }
            p.up.doClick(0);
            assertEquals(3, p.view.place());
            assertTrue(p.scroll.getViewport().getViewPosition().y > 0 || p.view.getHeight() <= p.scroll.getViewport().getHeight(), "it is brought into sight");
        });
        on(() -> p.view.everything(true));
        on(() -> {
            p.view.go(1);
            int y = p.scroll.getViewport().getViewPosition().y, h = p.scroll.getViewport().getExtentSize().height;
            assertTrue(p.view.place() >= 1);
            List<String> b = p.view.bands();
            int at = b.indexOf("Cookie: sid=u7Qe41kd90; theme=dark|Cookie: sid=m3Zt88pa17; theme=dark");
            if (p.view.place() == 1) {
                Rectangle r = p.view.band(at);
                assertTrue(r.y >= y && r.y + r.height <= y + h, r + " in " + y + " + " + h);
            }
        });
    }

    @Test
    void nothingToSayWithoutADifference() throws Exception {
        ComparePane p = pane(Prefs.memory(), left(), left());
        assertEquals("Hai bản giống nhau", p.said());
        on(() -> {
            assertFalse(p.bar.wanted(p.up));
            assertFalse(p.bar.wanted(p.much));
            assertTrue(p.view.bands().stream().noneMatch(x -> x.endsWith("dòng giống nhau")), "then everything is shown");
        });
        show(p, left(), null);
        assertEquals("", p.said());
        on(() -> assertTrue(p.leftText().contains("dang_giao") && p.rightText().isEmpty()));
        show(p, null, null);
        on(() -> assertEquals(List.of(), p.view.bands()));
        show(p, left(), right());
        assertEquals("Khác 4 dòng, 3 chỗ", p.said());
    }

    /** Marking and copying is of one side, without what only keeps the sides level. */
    @Test
    void textCanBeMarked() throws Exception {
        ComparePane p = pane(Prefs.memory(), left(), ex("m3Zt88pa17", 403, "{\"loi\":\"khong co quyen\"}"));
        on(() -> p.view.everything(true));
        List<String> b = bands(p);
        int from = java.util.stream.IntStream.range(0, b.size()).filter(i -> b.get(i).contains("\"status\"")).findFirst().orElseThrow();
        on(() -> {
            p.view.mark(false, 0, 0, b.size() - 1, 0);
            String l = p.view.marked();
            assertTrue(l.startsWith("GET /api/v1/orders/2071 HTTP/1.1\nHost:"), l);
            assertFalse(l.contains("null") || l.contains("khong co quyen"), l);
            p.view.mark(true, 0, 0, b.size() - 1, 5);
            assertTrue(p.view.marked().contains("khong co quyen") && !p.view.marked().contains("dang_giao"));
        });
        click(p, from, 3, 0);
        on(() -> assertEquals("  \"status\": \"dang_giao\",", p.view.marked(), "three clicks take the line"));
        on(() -> {
            Rectangle r = p.view.band(from), next = p.view.band(from + 1);
            mouse(p.view, MouseEvent.MOUSE_PRESSED, 1, r.y + 3, 1, 0);
            mouse(p.view, MouseEvent.MOUSE_DRAGGED, p.view.getWidth() / 2 - 4, next.y + 3, 1, 0);
            assertEquals("  \"status\": \"dang_giao\",\n  \"total\": 420000,", p.view.marked());
        });
    }

    /** Whatever the width, the size of letters or the look: nothing leaves its half, and painting never fails. */
    @Test
    void anySizeAndAnyText() throws Exception {
        Random r = new Random(1623);
        ComparePane p = pane(Prefs.memory(), left(), right());
        for (int k = 0; k < 40; k++) {
            StringBuilder a = new StringBuilder("{\"x\":\""), b = new StringBuilder("{\"x\":\"");
            for (int i = r.nextInt(600); i > 0; i--) {
                a.append("ab ắộ漢😀-_/.".charAt(r.nextInt(12)) == ' ' ? " " : r.nextInt(9) == 0 ? "漢" : r.nextInt(9) == 0 ? "ệ" : "q");
                b.append(r.nextInt(9) == 0 ? "😀" : "w ");
            }
            show(p, ex("c" + k, 200, a + "\"}"), ex("d" + k, 200 + r.nextInt(300), b + "\"}"));
            int w = 40 + r.nextInt(1400), h = 30 + r.nextInt(600);
            size(p, w, h);
            on(() -> {
                assertTrue(p.view.inside(), "width " + w);
                BufferedImage im = new BufferedImage(Math.max(1, p.getWidth()), Math.max(1, p.getHeight()), BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = im.createGraphics();
                p.paint(g);
                g.dispose();
            });
        }
    }

    /** A page that came in one line: it goes on below, and only what is seen is painted. */
    @Test
    @Speed
    void aPageInOneLine() throws Exception {
        ComparePane p = pane(Prefs.memory(), left(), right());
        String many = "<a href=\"/x\">chữ</a>".repeat(1_900);
        show(p, ex("one", 200, "<i>1</i>" + many), ex("two", 200, many + "<i>2</i>"));
        size(p, 900, 500);
        on(() -> {
            assertTrue(p.view.inside());
            assertTrue(p.view.getHeight() > 5_000, "nothing is cut: " + p.view.getHeight());
            BufferedImage im = new BufferedImage(p.getWidth(), p.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = im.createGraphics();
            long t0 = System.nanoTime();
            for (int i = 0; i < 20; i++) {
                p.view.scrollRectToVisible(new java.awt.Rectangle(0, i * p.view.getHeight() / 20, 1, 400));
                p.paint(g);
            }
            g.dispose();
            assertTrue((System.nanoTime() - t0) / 1_000_000 < 5_000, "20 pages in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        });
    }

    /** The two sides have their own colours, and the letters that differ are stronger than their line. */
    @Test
    void theColoursSayWhichSide() throws Exception {
        ComparePane p = pane(Prefs.memory(), left(), right());
        int[] at = new int[1];
        on(() -> at[0] = p.view.bands().indexOf("Cookie: sid=u7Qe41kd90; theme=dark|Cookie: sid=m3Zt88pa17; theme=dark"));
        on(() -> {
            Theme t = Theme.current();
            BufferedImage im = new BufferedImage(p.view.getWidth(), p.view.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = im.createGraphics();
            p.view.paint(g);
            g.dispose();
            Rectangle r = p.view.band(at[0]);
            int y = r.y + 1, l = 0, ri = 0;
            java.awt.Color lf = t.warning.fill(), rf = t.accent.fill();
            assertEquals(new java.awt.Color(im.getRGB(p.view.getWidth() / 2 - 6, y)), over(lf, t.surface), "left side");
            assertEquals(new java.awt.Color(im.getRGB(p.view.getWidth() - 6, y)), over(rf, t.surface), "right side");
            for (int x = 0; x < p.view.getWidth(); x++) {
                java.awt.Color c = new java.awt.Color(im.getRGB(x, r.y + r.height - 2));
                l += x < p.view.getWidth() / 2 && c.equals(over(t.warning.base(), t.surface)) ? 1 : 0;
                ri += x > p.view.getWidth() / 2 && c.equals(over(t.accent.base(), t.surface)) ? 1 : 0;
            }
            assertTrue(l > 20 && l < 200 && ri > 20 && ri < 200, "the words are underlined: " + l + ", " + ri);
        });
    }

    private static java.awt.Color over(java.awt.Color c, java.awt.Color under) {
        double a = c.getAlpha() / 255.0;
        BufferedImage im = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        g.setColor(under);
        g.fillRect(0, 0, 1, 1);
        g.setColor(c);
        g.fillRect(0, 0, 1, 1);
        g.dispose();
        return a >= 0 ? new java.awt.Color(im.getRGB(0, 0)) : c;
    }

    /** One that takes longer is not shown over the one that was asked for after it. */
    @Test
    void theLastOneAskedForStays() throws Exception {
        ComparePane p = pane(Prefs.memory(), left(), right());
        StringBuilder big = new StringBuilder("{");
        for (int i = 0; i < 30_000; i++) {
            big.append(i == 0 ? "" : ",").append("\"n").append(i).append("\":").append(i * 7 % 1000);
        }
        for (int k = 0; k < 5; k++) {
            on(() -> {
                p.show(ex("a", 200, big + "}"), "", ex("b", 200, big.toString().replace("7", "8") + "}"), "");
                p.show(left(), "", right(), "");
            });
        }
        long end = System.currentTimeMillis() + 15_000;
        String[] said = {""};
        while (System.currentTimeMillis() < end && !said[0].equals("Khác 4 dòng, 3 chỗ")) {
            Thread.sleep(20);
            on(() -> said[0] = p.said());
        }
        Thread.sleep(600);
        on(() -> assertEquals("Khác 4 dòng, 3 chỗ", p.said()));
    }
}
