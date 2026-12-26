package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.core.ProxyInterceptQueue;
import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.core.ProxyInterceptQueue.ResolutionKind;

/** V_16.22: the window of the queue on a screen: when it comes, what its keys do, and that closing it decides nothing. */
@ExtendWith(NoHiddenErrors.class)
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class V1622QueueWindowTest {
    @TempDir
    Path dir;
    private ListWorld w;
    private MainPanel ui;
    private ProxyInterceptQueue q;
    private JFrame frame;

    @BeforeEach
    void open() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "a window needs a screen");
        w = new ListWorld();
        w.open(dir);
        ui = w.t.ui;
        q = w.t.engine.proxyQueue();
        act(() -> {
            frame = new JFrame("Burp");
            frame.setContentPane(ui.root());
            frame.setSize(1300, 800);
            frame.setVisible(true);
        });
    }

    @AfterEach
    void close() throws Exception {
        if (w == null || frame == null) {
            return;
        }
        q.releaseAll(ResolutionKind.DROP);
        act(() -> {
            ui.queue.close();
            frame.dispose();
        });
        w.t.close();
    }

    private static void act(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
        SwingUtilities.invokeAndWait(() -> { });
        Thread.sleep(120);
        SwingUtilities.invokeAndWait(() -> { });
    }

    private PendingRequest hold(String path) throws Exception {
        PendingRequest p = q.enqueue(V1622QueueTest.SHOP, "POST", path, "https://shop.example.test" + path, "N", "", "", ("POST " + path + " HTTP/1.1\r\nHost: shop.example.test\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        act(() -> { });
        return p;
    }

    private void key(String k) throws Exception {
        act(() -> {
            JDialog d = ui.queue.dialog();
            KeyStroke s = KeyStroke.getKeyStroke(k);
            d.getRootPane().getActionForKeyStroke(s).actionPerformed(new java.awt.event.ActionEvent(d.getRootPane(), 1, ""));
        });
    }

    @Test
    void itComesByItselfForANewRequestOnly() throws Exception {
        hold("/a");
        assertFalse(ui.queue.open(), "not wanted: it stays away");
        act(() -> q.setAutoOpenWindow(true));
        act(ui::syncHeader);
        assertFalse(ui.queue.open(), "the one that waits is no new one");
        PendingRequest b = hold("/b");
        assertTrue(ui.queue.open());
        assertEquals(2, ui.queue.pane.list.model.size());
        act(() -> ui.queue.close());
        assertFalse(ui.queue.open());
        q.resolve(b.id(), ResolutionKind.DROP, null);
        act(ui::syncHeader);
        assertFalse(ui.queue.open(), "one that goes does not bring it back");
        hold("/c");
        assertTrue(ui.queue.open());
    }

    @Test
    void theKeys() throws Exception {
        PendingRequest a = hold("/a"), b = hold("/b");
        act(ui.queue::show);
        JDialog d = ui.queue.dialog();
        assertSame(frame, d.getOwner());
        act(ui.queue::show);
        assertSame(d, ui.queue.dialog(), "there is one window");
        act(() -> assertTrue(ui.queue.pane.list.isFocusOwner() || !d.isFocused(), "the keyboard is in the list, not in the filter: " + java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner()));
        act(ui.queue.pane::rested);
        key("ctrl ENTER");
        assertTrue(a.isDone());
        assertFalse(b.isDone());
        key("ctrl F");
        JComponent root = d.getRootPane();
        assertNotNull(root.getActionForKeyStroke(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0)));
        key("ESCAPE");
        assertFalse(ui.queue.open());
        assertFalse(b.isDone(), "closing decides nothing");
        assertEquals(1, q.pendingCount());
    }

    @Test
    void sizeAndPinAreKept() throws Exception {
        act(ui.queue::show);
        act(() -> {
            ui.queue.pane.pin.doClick();
            ui.queue.dialog().setSize(1010, 577);
        });
        assertTrue(ui.queue.dialog().isAlwaysOnTop());
        act(ui.queue::close);
        assertNull(ui.queue.dialog());
        act(ui.queue::show);
        assertTrue(ui.queue.dialog().isAlwaysOnTop());
        assertEquals(new Dimension(1010, 577), ui.queue.dialog().getSize());
        act(ui.queue.pane.pin::doClick);
        assertFalse(ui.queue.dialog().isAlwaysOnTop());
        act(ui.queue.pane.edit::doClick);
        assertSame(ui.settings.panel, ui.tabs.getSelectedComponent(), "Sửa thiết lập chặn");
    }
}
