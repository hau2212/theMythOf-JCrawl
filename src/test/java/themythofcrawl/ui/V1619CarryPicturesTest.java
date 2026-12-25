package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.carry.Pack;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.PictureLook;
import themythofcrawl.project.SyncRecord;

/** V_16.19 (W4): what is covered in the pictures goes to the other computer and back: a file for the client made there covers it too. */
class V1619CarryPicturesTest {
    private static final char[] PASS = "mat khau 123".toCharArray();
    @TempDir
    Path tmp;
    private V1613TwoComputersUiTest.Computer pc, laptop;
    private int files;
    private QaItem a, b;

    @BeforeEach
    void open() throws Exception {
        pc = new V1613TwoComputersUiTest.Computer(tmp.resolve("pc"), "PC công ty");
        laptop = new V1613TwoComputersUiTest.Computer(tmp.resolve("laptop"), "Laptop");
        a = ask("/api/apple");
        b = ask("/api/pear");
        settle(pc);
    }

    @AfterEach
    void close() throws Exception {
        pc.close();
        laptop.close();
    }

    private QaItem ask(String path) throws Exception {
        var g = pc.get(path);
        String name = pc.engine.addQaImage(g, ExportDeskWorld.picture(100, 60, java.awt.Color.BLUE));
        QaItem q = QaItem.create(QaItem.Kind.QA, "Hỏi " + path, List.of(), "A", "An").withImages(List.of(new QaItem.QaImage(name, QaItem.QaImage.Role.STEP, 1, "", "", "")));
        SwingUtilities.invokeAndWait(() -> pc.engine.putQa(g, q));
        return q;
    }

    private static void settle(V1613TwoComputersUiTest.Computer c) throws Exception {
        SwingUtilities.invokeAndWait(() -> c.ui.tick(true));
        c.ui.project.sync().cycle();
        SwingUtilities.invokeAndWait(() -> { });
    }

    private Path file() {
        return tmp.resolve("f" + files++ + Pack.EXT);
    }

    private static void bring(V1613TwoComputersUiTest.Computer c, Path file) throws Exception {
        try (Pack.Opened p = c.ui.carry.open(file, PASS.clone())) {
            for (Carry.Item i : c.ui.carry.look(p)) {
                if (i.what() == Carry.What.RETURN) {
                    c.ui.carry.merge(p, i);
                } else {
                    c.ui.carry.add(p, List.of(i), true);
                }
            }
        }
        Path ws = Path.of(c.engine.workspaceLocation());
        SwingUtilities.invokeAndWait(() -> c.ui.workspaceOpened(c.ws.open(ws)));
        settle(c);
    }

    private Path home() throws Exception {
        Path f = file();
        pc.ui.carry.makeChild(f, PASS.clone(), List.of(pc.ui.carry.here()), "Laptop", true, false);
        bring(laptop, f);
        return f;
    }

    /** False = nothing to give back. */
    private boolean back() throws Exception {
        Path f = file();
        if (laptop.ui.carry.giveBack(f, PASS.clone(), false, true) == null) {
            return false;
        }
        bring(pc, f);
        return true;
    }

    private static String key(QaItem q) {
        return PictureLook.key(q.id(), q.imgs().get(0).name());
    }

    private static PictureLook cover(int x) {
        return PictureLook.of(WebPage.wire(Map.of("w", 100, "h", 60, "marks", List.of(List.of("COVER", 0, 0, x, 60, "")))));
    }

    /** As it is done on the page; null = back to the picture as it is. */
    private static void look(V1613TwoComputersUiTest.Computer c, QaItem q, PictureLook l) throws Exception {
        Thread.sleep(3);                                              // of two the later one counts
        SwingUtilities.invokeAndWait(() -> c.ui.project.edit(List.of(new SyncRecord("pic:" + key(q), SyncRecord.PICTURE, "", "", l == null ? Map.of() : l.toMap(), System.currentTimeMillis(), c.ui.carry.me().name(), l == null, 0L)), "Sửa ảnh gửi khách"));
        settle(c);
    }

    private static PictureLook is(V1613TwoComputersUiTest.Computer c, QaItem q) {
        return c.ui.project.store().looks().get(key(q));
    }

    @Test
    void homeAndBack() throws Exception {
        look(pc, a, cover(10));
        home();
        assertEquals(cover(10), is(laptop, a), "covered here, covered there");
        assertNull(is(laptop, b));
        assertFalse(back(), "opened and closed: nothing to give back");
        look(laptop, b, cover(20));
        assertEquals(true, back(), "covering something is work too");
        assertEquals(cover(20), is(pc, b));
        assertEquals(cover(10), is(pc, a));
        assertFalse(back());
        // taken back there
        look(laptop, b, null);
        back();
        assertNull(is(pc, b), "the picture as it is again");
        // changed on both: the later one
        look(laptop, a, cover(30));
        look(pc, a, cover(40));
        back();
        assertEquals(cover(40), is(pc, a));
        look(pc, a, cover(50));
        look(laptop, a, cover(60));
        back();
        assertEquals(cover(60), is(pc, a));
        try (var s = Files.list(pc.ui.project.store().syncDir().resolve("anh-den"))) {
            assertEquals(0, s.count(), "taken in");
        }
    }

    @Test
    void aFileWithoutAnyOpensInAnOlderJCrawl() throws Exception {
        Path f = home();
        try (Pack.Opened p = pc.ui.carry.open(f, PASS.clone())) {
            assertFalse(Files.exists(p.dir().resolve("anh-gui-khach.json")), "a name an older one refuses");
        }
        look(pc, a, cover(10));
        Path g = file();
        pc.ui.carry.makeChild(g, PASS.clone(), List.of(pc.ui.carry.here()), "Laptop", true, false);
        try (Pack.Opened p = pc.ui.carry.open(g, PASS.clone())) {
            String s = Files.readString(p.dir().resolve("anh-gui-khach.json"));
            assertEquals(true, s.contains("pic:" + key(a)) && !s.contains("pic:" + key(b)), s);
        }
    }
}
