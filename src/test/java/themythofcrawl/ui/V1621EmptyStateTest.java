package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridBagLayout;
import java.awt.Rectangle;
import java.util.Random;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

import org.junit.jupiter.api.Test;

import themythofcrawl.ui.kit.EmptyState;

/** V_16.21: the sentence of an empty page is in one line when there is room and read whole when there is not, whoever holds it. */
class V1621EmptyStateTest {
    private static final String LONG = "Nạp danh sách API của khách để thấy dòng nào đã gặp, dòng nào chưa gặp, dòng nào sai và ai đang làm";

    private static JLabel hint(EmptyState e) {
        JLabel out = null;
        for (Component c : e.getComponents()) {
            out = c instanceof JLabel l && l.getText() != null && l.getText().equals(LONG) ? l : out;
        }
        return out;
    }

    private static void lay(java.awt.Container c) {
        c.doLayout();
        for (Component x : c.getComponents()) {
            if (x instanceof java.awt.Container k) {
                lay(k);
            }
        }
    }

    private static void checked(EmptyState e, String when) {
        JLabel h = hint(e);
        java.awt.FontMetrics fm = h.getFontMetrics(h.getFont());
        int whole = fm.stringWidth(LONG), room = Math.max(160, e.getWidth() - 32);
        if (whole + 1 <= room) {
            assertEquals(fm.getHeight(), h.getHeight(), when + ": one line is enough");
            assertTrue(h.getWidth() > whole, when);
        } else {
            assertTrue(h.getHeight() * (long) h.getWidth() >= (long) whole * fm.getHeight(), when + ": room for every word " + h.getBounds());
            assertEquals(room, h.getWidth(), when + ": as wide as the page lets it");
        }
        int below = -1;
        for (Component c : e.getComponents()) {
            if (c.isVisible()) {
                Rectangle b = c.getBounds();
                assertTrue(b.y >= below, when + ": nothing lies on something else " + b);
                assertTrue(Math.abs(b.x + b.width / 2 - e.getWidth() / 2) <= 1, when + ": in the middle " + b);
                below = b.y + b.height;
            }
        }
        if (e.getHeight() >= e.getPreferredSize().height) {
            assertTrue(below <= e.getHeight(), when + ": nothing is cut at the bottom");
        }
    }

    @Test
    void everyWidthInAnyOrderShowsTheWholeSentence() throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            for (int seed = 0; seed < 60; seed++) {
                Random r = new Random(seed);
                EmptyState e = new EmptyState(null, "Chưa có gì", LONG, seed % 3 == 0 ? null : new JButton("Nạp"));
                JPanel page = new JPanel(seed % 2 == 0 ? new BorderLayout() : new GridBagLayout());
                if (seed % 2 == 0) {
                    page.add(e);
                } else {
                    page.add(e, new java.awt.GridBagConstraints(0, 0, 1, 1, 1, 1, java.awt.GridBagConstraints.CENTER,
                            seed % 4 == 1 ? java.awt.GridBagConstraints.HORIZONTAL : java.awt.GridBagConstraints.BOTH, new java.awt.Insets(0, 0, 0, 0), 0, 0));
                }
                for (int i = 0; i < 12; i++) {
                    if (r.nextInt(3) == 0) {
                        e.getPreferredSize();                       // somebody asked in between
                    }
                    page.setSize(170 + r.nextInt(1100), 200 + r.nextInt(400));
                    lay(page);
                    lay(page);
                    checked(e, "seed " + seed + "." + i + " width " + page.getWidth());
                }
            }
        });
    }

    @Test
    void whoeverGivesItWhatItAsksForGetsOneLineAgainAfterANarrowTime() throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            EmptyState e = new EmptyState(null, "Chưa có gì", LONG);
            Dimension first = e.getPreferredSize();
            e.setSize(240, 300);
            e.doLayout();
            assertTrue(e.getPreferredSize().height > first.height, "higher while it is narrow");
            assertEquals(first.width, e.getPreferredSize().width, "but it still asks for its whole width");
            e.setSize(e.getPreferredSize());
            assertEquals(first, e.getPreferredSize());
            e.doLayout();
            checked(e, "wide again");
        });
    }

    @Test
    void anotherSentenceAndNoneAtAll() throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            EmptyState e = new EmptyState(null, "Chưa có gì", "");
            int without = e.getPreferredSize().height;
            e.setMessage("Có rồi", LONG);
            assertEquals("Có rồi", e.title());
            assertTrue(e.getPreferredSize().height > without, "a sentence that comes later has its place too");
            e.setSize(300, 300);
            e.doLayout();
            checked(e, "said later");
            e.setMessage("Hết", null);
            assertEquals("Hết", e.title());
            assertTrue(e.getPreferredSize().height < 200);
        });
    }
}
