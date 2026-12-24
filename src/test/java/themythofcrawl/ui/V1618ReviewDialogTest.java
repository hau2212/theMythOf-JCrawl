package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportStore;
import themythofcrawl.project.Columns;

/** V_16.18 "Duyệt trước khi xuất" as a window: from the page, on a small screen, closed halfway, while the project changes, to the file. */
class V1618ReviewDialogTest {
    @TempDir
    Path dir;

    @BeforeEach
    void aScreenIsNeeded() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
    }

    @AfterEach
    void nothingStaysOpen() throws Exception {
        if (!GraphicsEnvironment.isHeadless()) {
            FakeTracking.edt(() -> {
                for (Window w : Window.getWindows()) {
                    w.dispose();
                }
            });
        }
    }

    private static ReviewDialog open(ExportDeskWorld x, String design) throws Exception {
        ExportPage p = x.ui.exportPage;
        x.w.act(() -> p.open(design));
        x.w.act(p::show);
        for (int i = 0; i < 500 && !ListWorld.get(x.ui.clientPage::ready); i++) {
            Thread.sleep(10);
        }
        x.w.act(p::show);
        FakeTracking.edt(p::review);
        ReviewDialog r = ListWorld.get(() -> p.review);
        assertNotNull(r);
        x.settle(r.desk);
        assertTrue(ListWorld.get(r.f.dialog::isShowing));
        return r;
    }

    private static <T extends Component> List<T> all(Container c, Class<T> of, Predicate<T> which) {
        List<T> l = new ArrayList<>();
        for (Component k : c.getComponents()) {
            if (of.isInstance(k) && which.test(of.cast(k))) {
                l.add(of.cast(k));
            }
            if (k instanceof Container i) {
                l.addAll(all(i, of, which));
            }
        }
        return l;
    }

    /** Clicks this button of the question that comes up on top of the review. */
    private static void answer(ReviewDialog r, Runnable does, String button) throws Exception {
        SwingUtilities.invokeLater(does);
        JButton[] b = new JButton[1];
        for (int i = 0; i < 400 && b[0] == null; i++) {
            Thread.sleep(10);
            FakeTracking.edt(() -> {
                for (Window w : Window.getWindows()) {
                    if (w instanceof JDialog d && d.isShowing() && d.isModal()) {
                        b[0] = all(d, JButton.class, k -> button.equals(k.getText())).stream().findFirst().orElse(null);
                    }
                }
            });
        }
        assertNotNull(b[0], "no question with the button " + button);
        FakeTracking.edt(() -> b[0].doClick(0));
        for (int i = 0; i < 200 && ListWorld.get(b[0]::isShowing); i++) {
            Thread.sleep(10);
        }
    }

    @Test
    void fromThePageToTheFileForTheClient() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            ReviewDialog r = open(x, "qa-client");
            assertEquals(4, ListWorld.get(r.pane.table::shownRows));
            assertTrue(ListWorld.get(r.go::isEnabled), "" + ListWorld.get(r.go::getToolTipText));
            String gone = r.desk.seen().look().keys().get(1), kept = r.desk.seen().look().keys().get(0);
            String says = x.w.t.engine.qaRows().stream().filter(q -> q.item().id().equals(kept)).findFirst().orElseThrow().item().question();
            long before = x.w.t.engine.qaRows().size();
            FakeTracking.edt(() -> {
                r.desk.draft.edit(e -> e.drop(List.of(gone)));
                r.desk.draft.edit(e -> e.cell(kept, Columns.Q_QUESTION, says, "Token Bearer abcdef0123456789abcdef0123456789 còn dùng?"));
            });
            x.settle(r.desk);
            assertFalse(ListWorld.get(r.go::isEnabled), "a secret is in it");
            assertTrue(ListWorld.get(r.go::getToolTipText).contains("chỗ giống bí mật"), "" + ListWorld.get(r.go::getToolTipText));
            FakeTracking.edt(r.pane::undo);
            x.settle(r.desk);
            FakeTracking.edt(() -> r.go.doClick(0));
            until(() -> !r.f.dialog.isShowing());
            x.w.idle();
            assertNull(ListWorld.get(() -> x.ui.exportPage.review));
            Path base = x.ui.project.store().dir().resolve("bao-cao").resolve("khach-hang");
            List<Path> files;
            try (var s = Files.walk(base)) {
                files = s.filter(f -> f.toString().endsWith(".xlsx") && f.toString().contains("chia-se")).toList();
            }
            assertEquals(1, files.size(), files.toString());
            var sheet = Xlsx.readAll(files.get(0)).stream().filter(k -> k.name().equals("Hỏi đáp")).findFirst().orElseThrow();
            assertEquals(3, sheet.rows().size() - 1, sheet.rows().toString());
            assertTrue(sheet.rows().stream().noneMatch(l -> String.valueOf(l).contains("abcdef")), "it was taken back");
            assertEquals(before, x.w.t.engine.qaRows().size(), "the project has all of them");
            assertEquals(x.ui.clientPage.panel, ListWorld.get(() -> x.ui.tabs.getSelectedComponent()), "what comes next is there");
            assertTrue(new ExportStore(x.ui.project.store().dir()).get(ExportSpec.ASK, x.ui.project.config()).edits().dropped().isEmpty(), "the next round asks anew");
        }
    }

    @Test
    void closingAsksAndTheWindowCanStay() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            ReviewDialog r = open(x, "project");
            String row = x.ui.project.buildNow().rows().get(0).id;
            Path at = x.ui.project.store().dir();
            FakeTracking.edt(() -> r.desk.draft.edit(e -> e.drop(List.of(row))));
            x.settle(r.desk);
            answer(r, r.f::close, "Ở lại");
            assertTrue(ListWorld.get(r.f.dialog::isShowing));
            assertEquals(List.of(row), List.copyOf(r.desk.draft.edits().dropped()));
            answer(r, r.f::close, "Bỏ thay đổi");
            until(() -> !r.f.dialog.isShowing());
            assertTrue(new ExportStore(at).get(ExportSpec.TEAM, x.ui.project.config()).edits().none());

            ReviewDialog again = open(x, "project");
            FakeTracking.edt(() -> again.desk.draft.edit(e -> e.drop(List.of(row))));
            x.settle(again.desk);
            answer(again, () -> again.f.dialog.dispatchEvent(new java.awt.event.WindowEvent(again.f.dialog, java.awt.event.WindowEvent.WINDOW_CLOSING)), "Giữ lại");
            until(() -> !again.f.dialog.isShowing());
            x.w.idle();
            assertEquals(1, new ExportStore(at).get(ExportSpec.TEAM, x.ui.project.config()).edits().dropped().size());

            ReviewDialog third = open(x, "project");                        // nothing new: no question
            assertEquals(1, third.desk.draft.edits().dropped().size());
            FakeTracking.edt(third.f::close);
            until(() -> !third.f.dialog.isShowing());
            assertNull(ListWorld.get(() -> x.ui.exportPage.review));
        }
    }

    @Test
    void onASmallScreenEverythingIsInTheWindow() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            for (String design : List.of("qa-client", "client", "project", "qa")) {
                ReviewDialog r = open(x, design);
                FakeTracking.edt(() -> r.f.dialog.setSize(1000, 620));
                Thread.sleep(150);
                x.settle(r.desk);
                FakeTracking.edt(() -> {
                    r.f.dialog.validate();
                    Rectangle in = new Rectangle(0, 0, r.f.dialog.getContentPane().getWidth(), r.f.dialog.getContentPane().getHeight());
                    List<JButton> l = all(r.f.dialog.getContentPane(), JButton.class, b -> b.isShowing() && List.of("Hủy", "Duyệt và xuất file", "Lưu thành mẫu", "Về như ban đầu").contains(b.getText()));
                    assertEquals(4, l.size(), design);
                    for (JButton b : l) {
                        Rectangle at = SwingUtilities.convertRectangle(b.getParent(), b.getBounds(), r.f.dialog.getContentPane());
                        assertTrue(in.contains(at), design + ": " + b.getText() + " at " + at + " in " + in);
                        assertEquals(30, b.getHeight(), design + ": " + b.getText());
                    }
                    Rectangle v = r.pane.table.table.getVisibleRect();
                    assertTrue(v.height >= 60, design + ": the table keeps " + v.height + " px");
                });
                FakeTracking.edt(r.f::close);
                until(() -> !r.f.dialog.isShowing());
            }
        }
    }

    @Test
    void theProjectGoesOnWhileItIsLookedAt() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            ReviewDialog r = open(x, "project");
            String row = x.ui.project.buildNow().rows().stream().filter(k -> k.path.equals("/api/v1/products")).findFirst().orElseThrow().id;
            FakeTracking.edt(() -> r.desk.draft.edit(e -> e.drop(List.of(row))));
            x.settle(r.desk);
            int shown = ListWorld.get(r.pane.table::shownRows);
            ListWorld.cap(x.w.t.engine, ListWorld.PROD, "GET", "/api/v1/moi/tinh", 200);
            x.w.t.engine.awaitCaptures();
            x.w.t.engine.flush();
            x.w.read();
            FakeTracking.edt(r::changed);
            assertEquals(shown, ListWorld.get(r.pane.table::shownRows), "nothing moves by itself");
            assertTrue(ListWorld.get(r.pane.newer::isVisible));
            FakeTracking.edt(() -> r.pane.newer.doClick(0));
            x.settle(r.desk);
            assertFalse(ListWorld.get(r.pane.newer::isVisible));
            assertEquals(List.of(row), List.copyOf(r.desk.draft.edits().dropped()), "what was done is still there");
            FakeTracking.edt(r::leaveNow);
        }
    }

    @Test
    void anotherWorkspaceKeepsWhatWasDone() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            ReviewDialog r = open(x, "project");
            Path at = x.ui.project.store().dir();
            FakeTracking.edt(() -> r.desk.draft.edit(e -> e.drop(List.of("x"))));
            FakeTracking.edt(() -> {
                x.w.t.engine.open(new themythofcrawl.app.MemoryStorage());
                x.ui.project.workspaceChanged();
                x.ui.exportPage.follow();
            });
            x.w.idle();
            assertFalse(ListWorld.get(r.f.dialog::isShowing));
            assertEquals(1, new ExportStore(at).get(ExportSpec.TEAM, new themythofcrawl.project.ProjectConfig()).edits().dropped().size());
        }
    }

    /** Ctrl+Z in the window takes back the last step, in a cell it is of the cell. */
    @Test
    void theKeys() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            ReviewDialog r = open(x, "qa");
            String a = r.desk.seen().look().keys().get(0);
            FakeTracking.edt(() -> r.desk.draft.edit(e -> e.drop(List.of(a))));
            x.settle(r.desk);
            press(r, KeyEvent.VK_Z, InputEvent.CTRL_DOWN_MASK);
            x.settle(r.desk);
            assertTrue(r.desk.draft.edits().dropped().isEmpty());
            press(r, KeyEvent.VK_Y, InputEvent.CTRL_DOWN_MASK);
            x.settle(r.desk);
            assertEquals(1, r.desk.draft.edits().dropped().size());
            press(r, KeyEvent.VK_ENTER, 0);                                  // a stray Enter makes no file
            x.settle(r.desk);
            assertTrue(ListWorld.get(r.f.dialog::isShowing));
            FakeTracking.edt(r::leaveNow);
        }
    }

    private static void press(ReviewDialog r, int key, int with) throws Exception {
        FakeTracking.edt(() -> {
            Component on = r.pane.table.table;
            on.requestFocusInWindow();
            KeyEvent e = new KeyEvent(on, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), with, key, KeyEvent.CHAR_UNDEFINED);
            assertNotNull(KeyStroke.getKeyStrokeForEvent(e));
            SwingUtilities.processKeyBindings(e);
        });
    }

    private static void until(java.util.function.BooleanSupplier s) throws Exception {
        for (int i = 0; i < 1500; i++) {
            if (ListWorld.get(s::getAsBoolean)) {
                return;
            }
            Thread.sleep(10);
        }
        throw new AssertionError("it did not come to it");
    }
}
