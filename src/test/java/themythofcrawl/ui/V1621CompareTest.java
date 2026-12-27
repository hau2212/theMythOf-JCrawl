package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.nio.charset.StandardCharsets;
import java.util.Random;

import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import themythofcrawl.Speed;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.Service;

/** V_16.21: two messages side by side in a narrow window: long lines go on below, and a line still stands next to its counterpart. */
class V1621CompareTest {
    private static Exchange ex(String head, String body) {
        String req = "GET /api/v1/" + head + " HTTP/1.1\r\nHost: shop.example.test\r\n\r\n";
        String resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nX-Trace: " + head + "\r\n\r\n" + body;
        return new Exchange(new Service("shop.example.test", 443, true), "GET", "/api/v1/" + head, Blob.of(req.getBytes(StandardCharsets.UTF_8)), Blob.of(resp.getBytes(StandardCharsets.UTF_8)),
                200, body.length(), 1000L, "01_Admin");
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
        SwingUtilities.invokeAndWait(() -> {
            p.setSize(w, h);
            layout(p);
        });
        SwingUtilities.invokeAndWait(() -> layout(p));
        SwingUtilities.invokeAndWait(() -> { });
    }

    private static ComparePane shown(Exchange a, Exchange b, int w) throws Exception {
        ComparePane[] p = new ComparePane[1];
        SwingUtilities.invokeAndWait(() -> p[0] = new ComparePane("Lúc crawl", "Vai trò"));
        size(p[0], w, 400);
        SwingUtilities.invokeAndWait(() -> p[0].show(a, "", b, ""));
        long end = System.currentTimeMillis() + 10_000;
        String[] said = {""};
        while (said[0].isEmpty() && System.currentTimeMillis() < end) {
            Thread.sleep(10);
            SwingUtilities.invokeAndWait(() -> said[0] = b == null ? p[0].leftText() : p[0].said());
        }
        size(p[0], w, 400);
        return p[0];
    }

    /** V_16.23: both sides of a line are one band: the bands follow each other without a gap, and no letter leaves its half. */
    private static void sideBySide(ComparePane p, String what) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            layout(p);
            p.view.everything(true);
            int y = 0;
            for (int i = 0; i < p.view.bands().size(); i++) {
                Rectangle b = p.view.band(i);
                assertEquals(y, b.y, what + " line " + i);
                assertTrue(b.height > 0, what + " line " + i);
                y += b.height;
            }
            assertTrue(p.view.inside(), what);
            assertEquals(y, p.view.getPreferredSize().height, what);
        });
    }

    @Test
    void linesStaySideBySideAtEveryWidth() throws Exception {
        String longer = "users/" + "a-very-long-piece-".repeat(12);
        ComparePane p = shown(ex("users/1", "{\"name\":\"An\",\"note\":\"ngắn\"}"), ex(longer, "{\"name\":\"" + "Nguyễn Văn Bình ".repeat(20) + "\",\"note\":\"dài\"}"), 700);
        for (int w : new int[] {700, 1400, 420, 260, 900}) {
            size(p, w, 400);
            sideBySide(p, "width " + w);
        }
        assertTrue(p.rightText().contains(longer), "the words themselves are not changed");
        assertTrue(p.marks() > 0);
    }

    /** The one Burp uses breaks lines elsewhere than the plain one of Java. */
    @ParameterizedTest
    @ValueSource(strings = {"javax.swing.plaf.metal.MetalLookAndFeel", "com.formdev.flatlaf.FlatLightLaf", "com.formdev.flatlaf.FlatDarkLaf"})
    void anythingAtAll(String look) throws Exception {
        LookAndFeel was = UIManager.getLookAndFeel();
        SwingUtilities.invokeAndWait(() -> look(look, null));
        try {
            Random r = new Random(1621);
            int[] letters = "abc XYZ 019 {}[]\",:/-_ ắễộư đ \t 漢字 😀".codePoints().toArray();
            for (int k = 0; k < 25; k++) {
                String[] body = new String[2];
                for (int side = 0; side < 2; side++) {
                    StringBuilder s = new StringBuilder();
                    for (int i = r.nextInt(400); i > 0; i--) {
                        s.appendCodePoint(letters[r.nextInt(letters.length)]).append(r.nextInt(25) == 0 ? "\n" : "");
                    }
                    body[side] = s.toString();
                }
                sideBySide(shown(ex("x" + k, body[0]), ex("y" + k, body[1]), 320 + r.nextInt(700)), look + ", run " + k);
            }
        } finally {
            SwingUtilities.invokeAndWait(() -> look(null, was));
        }
    }

    private static void look(String name, LookAndFeel or) {
        try {
            if (name == null) {
                UIManager.setLookAndFeel(or);
            } else {
                UIManager.setLookAndFeel(name);
            }
            themythofcrawl.ui.theme.Theme.clearCache();
        } catch (ReflectiveOperationException | javax.swing.UnsupportedLookAndFeelException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @Speed
    void aLongJsonWithTabsIsLaidOutQuickly() throws Exception {
        StringBuilder a = new StringBuilder("{\n"), b = new StringBuilder("{\n");
        for (int i = 0; i < 8000; i++) {
            a.append("\t\t\"name").append(i).append("\": \"Nguyễn Văn An ").append("dài ".repeat(i % 40)).append("\",\n");
            b.append("\t\t\"name").append(i).append("\": \"Trần Thị Bình ").append("dài ".repeat(i % 31)).append("\",\n");
        }
        ComparePane p = shown(ex("a", a + "}"), ex("b", b + "}"), 900);
        long t = System.nanoTime();
        size(p, 700, 400);
        assertTrue(System.nanoTime() - t < 4_000_000_000L, "a new width takes " + (System.nanoTime() - t) / 1_000_000 + " ms");
        sideBySide(p, "8,000 lines");
    }

    @Test
    void nothingOnOneSide() throws Exception {
        ComparePane p = shown(ex("users/1", "{}"), null, 500);
        assertEquals("", p.said());
        p = shown(ex("a", "x".repeat(250_000)), ex("b", "y".repeat(250_000)), 500);
        sideBySide(p, "one line of 250,000 letters");
    }
}
