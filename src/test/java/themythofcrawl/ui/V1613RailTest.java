package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Component;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.theme.Theme;

/** V_16.13: the left menu narrows to icons, gives the width to the page, is remembered, and still shows every count. */
class V1613RailTest {

    private static void layoutAll(Component c) {
        c.doLayout();
        if (c instanceof java.awt.Container k) {
            for (Component x : k.getComponents()) {
                layoutAll(x);
            }
        }
    }

    private static void click(Component c) {
        for (java.awt.event.MouseListener l : c.getMouseListeners()) {
            l.mouseClicked(new MouseEvent(c, MouseEvent.MOUSE_CLICKED, 1, 0, 3, 3, 1, false, MouseEvent.BUTTON1));
        }
    }

    @Test
    void narrowsGivesWidthBackAndIsRemembered(@TempDir java.nio.file.Path dir) throws Exception {
        Prefs prefs = Prefs.memory();
        Workspaces ws = new Workspaces(prefs, Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        Engine e = new Engine(UiSmokeTest.BRIDGE, prefs, null);
        e.open(ws.start("p", "Project"));
        SwingUtilities.invokeAndWait(() -> {
            MainPanel ui = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "p");
            try {
                ui.root().setSize(1400, 860);
                layoutAll(ui.root());
                Theme th = Theme.current();
                assertFalse(ui.shell.railCollapsed(), "names are shown until the user narrows it");
                int wide = ui.shell.rail.getWidth();
                int page = ui.tabs.getWidth();
                click(ui.shell.railToggle);
                layoutAll(ui.root());
                assertTrue(ui.shell.railCollapsed());
                int narrow = ui.shell.rail.getWidth();
                assertTrue(narrow <= th.scaled(46), "narrow rail is " + narrow);
                assertEquals(page + (wide - narrow), ui.tabs.getWidth(), "the page gets all of it");

                // every area still works, says its name, and its icon and count are drawn inside the item
                for (Shell.Area a : Shell.Area.values()) {
                    Shell.RailItem it = ui.shell.railItem(a);
                    assertTrue(it.getToolTipText().startsWith(a.title));
                    assertEquals(a.title, it.getAccessibleContext().getAccessibleName());
                    click(it);
                    assertEquals(a, ui.shell.current());
                    it.set(true, 250);
                    BufferedImage img = new BufferedImage(it.getWidth(), it.getHeight(), BufferedImage.TYPE_INT_ARGB);
                    java.awt.Graphics2D g = img.createGraphics();
                    it.paintComponent(g);
                    g.dispose();
                    int red = th.danger.solidFill().getRGB();
                    int left = img.getWidth();
                    int right = -1;
                    for (int y = 0; y < img.getHeight(); y++) {
                        for (int x = 0; x < img.getWidth(); x++) {
                            if (img.getRGB(x, y) == red) {
                                left = Math.min(left, x);
                                right = Math.max(right, x);
                            }
                        }
                    }
                    assertTrue(right > left, "count is shown on the narrow rail");
                    assertTrue(right < img.getWidth() - 1, "count is not cut at the edge");
                }
                assertTrue(ui.dispatchShortcut("ctrl alt M"));
                assertFalse(ui.shell.railCollapsed());
                layoutAll(ui.root());
                assertEquals(wide, ui.shell.rail.getWidth());
                assertTrue(ui.dispatchShortcut("ctrl alt M"));
                assertTrue(Commands.all(ui).stream().anyMatch(c -> c.title().contains("menu trái") && "Ctrl+Alt+M".equals(c.keys())));
            } finally {
                ui.dispose();
            }
            MainPanel again = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "p");
            try {
                assertTrue(again.shell.railCollapsed(), "remembered next time");
            } finally {
                again.dispose();
            }
        });
        e.close();
    }
}
