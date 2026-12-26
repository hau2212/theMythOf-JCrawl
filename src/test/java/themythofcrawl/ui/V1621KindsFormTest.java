package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import javax.imageio.ImageIO;
import javax.swing.KeyStroke;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.app.Engine;
import themythofcrawl.model.NodeTypeCatalog;
import themythofcrawl.model.NodeTypeCatalog.NodeType;
import themythofcrawl.ui.theme.Theme;

/** V_16.21 (S15): the kinds of branches: every change counts at once, nothing is lost, everything goes back. */
@ExtendWith(NoHiddenErrors.class)
class V1621KindsFormTest {
    @TempDir
    Path dir;
    private ListWorld w;
    private Engine e;
    private String said = "";

    @BeforeEach
    void open() throws Exception {
        w = new ListWorld().bare(dir);
        e = w.t.engine;
    }

    @AfterEach
    void close() throws Exception {
        w.close();
    }

    /** As the dialog does it, only at once: what went wrong is said. */
    private void slow(Callable<String> work, Consumer<String> done) {
        String s;
        try {
            s = work.call();
        } catch (Exception x) {
            said = x.getMessage();
            return;
        }
        done.accept(s);
    }

    private KindsForm form() {
        return new KindsForm(e, () -> { }, s -> said = s, this::slow);
    }

    private String now() {
        return e.nodeTypes().toJson();
    }

    private static void pick(KindsForm f, String id) {
        for (int i = 0; i < f.model.size(); i++) {
            if (f.model.get(i).id().equals(id)) {
                f.list.setSelectedIndex(i);
            }
        }
        assertEquals(id, f.current().id());
    }

    @Test
    void everyStepCountsAtOnceAndGoesBack() throws Exception {
        w.act(() -> {
            KindsForm f = form();
            List<String> states = new ArrayList<>(List.of(now()));
            int n = f.model.size();

            f.add();
            assertEquals("Loại mới", f.current().label());
            assertEquals(n + 1, e.nodeTypes().all().size());
            states.add(now());
            f.name.setText("Trang thanh toán");
            f.name.postActionEvent();
            assertEquals("Trang thanh toán", e.nodeTypes().byId(f.current().id()).label());
            states.add(now());
            f.look.icons.choose(NodeTypeCatalog.VECTOR_META.stream().filter(m -> m.id().equals("cart")).findFirst().orElseThrow());
            assertEquals("cart", f.current().iconKind());
            states.add(now());
            f.look.colours.choose("teal");
            states.add(now());
            f.look.code.setText("0ea5e9");
            f.look.code.postActionEvent();
            assertEquals("#0EA5E9", f.current().customHex());
            assertEquals("#0EA5E9", f.look.code.getText());
            states.add(now());
            f.look.boxed.setOn(true, true);
            assertTrue(f.current().boxed());
            states.add(now());
            f.look.how.setSelectedIndex(1, true);
            assertEquals(states.get(states.size() - 1), now(), "no letters yet: nothing to change");
            f.look.letters.setText("tt");
            f.look.letters.postActionEvent();
            assertEquals("TT", f.current().monogram());
            states.add(now());
            f.look.ground.setSelectedIndex(1, true);
            assertEquals("solid", f.current().monogramStyle());
            states.add(now());
            f.again();
            assertEquals("Trang thanh toán 2", f.current().label());
            states.add(now());
            f.move(-1);
            states.add(now());
            f.remove();
            assertEquals(n + 1, f.model.size());
            states.add(now());
            f.first();
            assertEquals(NodeTypeCatalog.defaults(), e.nodeTypes().all());
            for (int i = states.size() - 1; i >= 0; i--) {
                f.undo();
                assertEquals(states.get(i), now(), "step " + i);
                assertEquals(e.nodeTypes().all(), java.util.Collections.list(f.model.elements()));
            }
            assertFalse(f.undo.isEnabled());
            f.undo();
            assertEquals(states.get(0), now());
        });
    }

    @Test
    void lookingAtEveryKindChangesNone() throws Exception {
        w.act(() -> {
            e.nodeTypes().upsert(new NodeType("cu", "Kiểu cũ", "không có icon này", "không có màu này", "ABC", "", false));
            e.nodeTypes().upsert(new NodeType("mat_anh", "Mất ảnh", "tag", "ok", "", "/khong/co/anh.png", false));
            String was = now();
            KindsForm f = form();
            for (int i = 0; i < f.model.size(); i++) {
                f.list.setSelectedIndex(i);
                f.finish();
            }
            assertEquals(was, now());
            assertFalse(f.undo.isEnabled());
        });
    }

    @Test
    void whatIsTypedBelongsToTheLineItWasTypedFor() throws Exception {
        w.act(() -> {
            KindsForm f = form();
            pick(f, "modal");
            f.name.setText("Hộp nổi");
            pick(f, "tab");                                    // a click on another line, the field is not left yet
            assertEquals("Hộp nổi", e.nodeTypes().byId("modal").label());
            assertEquals(e.nodeTypes().byId("tab").label(), f.name.getText());
            f.name.setText("Thẻ");
            f.look.icons.choose(NodeTypeCatalog.VECTOR_META.get(5));                       // an icon before the field is left
            assertEquals("Thẻ", e.nodeTypes().byId("tab").label());
            assertEquals(NodeTypeCatalog.VECTOR_META.get(5).id(), e.nodeTypes().byId("tab").iconKind());

            f.name.setText("  ");
            f.finish();
            assertEquals("Thẻ", e.nodeTypes().byId("tab").label(), "a kind has a name");
            f.name.setText("Thẻ mới");
            assertTrue(f.finish(), "closing keeps what was typed");
            assertEquals("Thẻ mới", e.nodeTypes().byId("tab").label());

            f.look.code.setText("#12");
            f.look.code.postActionEvent();
            assertEquals("", e.nodeTypes().byId("tab").customHex(), "no such colour");
            assertTrue(ListWorld.texts(f.look).stream().anyMatch(s -> s.startsWith("Chưa đúng")));
            pick(f, "modal");
            assertEquals("", f.look.code.getText());
        });
    }

    @Test
    void theKindEveryOtherBranchHasStays() throws Exception {
        w.act(() -> {
            e.setPathNodeType(ListWorld.CART, "modal");
            KindsForm f = form();
            assertEquals(NodeTypeCatalog.DEFAULT_ID, f.current().id());
            int n = f.model.size();
            f.remove();
            assertEquals(n, f.model.size());
            assertTrue(said.contains("luôn cần có"), said);
            assertTrue(V1615MenuTest.words(f.menu(w.t.ui).menu()).contains("Xóa loại này"));
            pick(f, "modal");
            f.remove();
            assertTrue(said.contains("1 nhánh giờ lấy loại theo tên"), said);
            assertNotNull(e.nodeTypeOf(ListWorld.CART));
            f.undo();
            assertEquals("modal", e.nodeTypeOf(ListWorld.CART).id());
            // the last line of all
            f.list.setSelectedIndex(f.model.size() - 1);
            f.remove();
            assertEquals(f.model.size() - 1, f.list.getSelectedIndex());
        });
    }

    @Test
    void aFileAddsAndChangesButNeverTakesAway() throws Exception {
        Path good = dir.resolve("loai.json");
        NodeTypeCatalog other = new NodeTypeCatalog();
        other.upsert(new NodeType("rieng", "Trang riêng", "globe", "cyan", "", "", false));
        other.upsert(new NodeType("modal", "Hộp của bạn", "window", "ok", "", "", true));
        Files.writeString(good, other.toJson());
        List<Path> bad = new ArrayList<>();
        for (String s : List.of("", "không phải json", "{\"types\":", "[]", "{}", "{\"types\":[]}", "{\"types\":[{\"label\":\"x\"}]}", "{\"types\":\"x\"}", "{\"types\":[1,2,null]}", "\u0000\u0001")) {
            Path p = dir.resolve("hong" + bad.size() + ".json");
            Files.writeString(p, s);
            bad.add(p);
        }
        w.act(() -> {
            e.nodeTypes().upsert(new NodeType("cua_toi", "Của tôi", "star", "pink", "", "", false));
            String was = now();
            KindsForm f = form();
            for (Path p : bad) {
                said = "";
                f.take(p.toFile());
                assertEquals(was, now(), p + "");
                assertTrue(said.contains("file"), p + ": " + said);
            }
            said = "";
            f.take(dir.resolve("khong-co.json").toFile());
            assertEquals(was, now());

            f.take(good.toFile());
            assertEquals("Đã nạp " + other.all().size() + " loại: thêm 1, đổi 1.", said);
            assertEquals("Của tôi", e.nodeTypes().byId("cua_toi").label());
            assertEquals("Hộp của bạn", e.nodeTypes().byId("modal").label());
            assertTrue(e.nodeTypes().contains("rieng"));
            f.take(good.toFile());
            assertTrue(said.contains("không đổi gì"), said);
            f.undo();
            assertEquals(was, now());
        });
    }

    @Test
    void everyIconIsFoundByItsOwnWords() throws Exception {
        w.act(() -> {
            IconForm f = new IconForm(() -> { }, this::slow);
            for (var m : NodeTypeCatalog.VECTOR_META) {
                f.search.setText(m.label());
                assertTrue(f.icons.items().contains(m), m.label());
                f.search.setText(Commands.fold(m.label()).toUpperCase(java.util.Locale.ROOT));
                assertTrue(f.icons.items().contains(m), m.label() + " without accents");
            }
            f.search.setText("chuyện không đâu");
            assertTrue(f.icons.items().isEmpty());
            f.search.setText("");
            assertEquals(42, f.icons.items().size());
            assertEquals(13, NodeTypeCatalog.COLOR_KEYS.stream().map(IconForm::colourName).distinct().count(), "each colour has its own name");
        });
    }

    @Test
    void theIconsCanBePickedWithTheKeyboard() throws Exception {
        w.act(() -> {
            int[] n = {0};
            IconForm f = new IconForm(() -> n[0]++, this::slow);
            f.show(NodeTypeCatalog.defaults().get(0));
            f.icons.setSize(44 * 10, 400);
            f.icons.choose(NodeTypeCatalog.VECTOR_META.get(0));
            press(f.icons, KeyEvent.VK_RIGHT);
            assertEquals(NodeTypeCatalog.VECTOR_META.get(1), f.icons.picked());
            press(f.icons, KeyEvent.VK_DOWN);
            int row = NodeTypeCatalog.VECTOR_META.indexOf(f.icons.picked()) - 1;
            assertTrue(row >= 8 && row <= 11, "one row down: " + row);
            press(f.icons, KeyEvent.VK_UP);
            press(f.icons, KeyEvent.VK_LEFT);
            press(f.icons, KeyEvent.VK_LEFT);
            assertEquals(NodeTypeCatalog.VECTOR_META.get(0), f.icons.picked());
            press(f.icons, KeyEvent.VK_END);
            assertEquals(NodeTypeCatalog.VECTOR_META.get(41), f.icons.picked());
            assertTrue(n[0] >= 5);
            assertEquals(f.icons.picked().id(), f.value().iconKind());
        });
    }

    private static void press(javax.swing.JComponent c, int key) {
        Object a = c.getInputMap(javax.swing.JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(key, 0));
        assertNotNull(a, KeyEvent.getKeyText(key));
        c.getActionMap().get(a).actionPerformed(new java.awt.event.ActionEvent(c, 0, ""));
    }

    // ------------------------------------------------------------------ pictures
    private static BufferedImage read(String uri) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(uri.substring(uri.indexOf(',') + 1))));
    }

    private File picture(String name, int wide, int high, String kind) throws Exception {
        BufferedImage i = new BufferedImage(wide, high, kind.equals("jpg") ? BufferedImage.TYPE_INT_RGB : BufferedImage.TYPE_INT_ARGB);
        var g = i.createGraphics();
        g.setColor(java.awt.Color.RED);
        g.fillRect(0, 0, wide, high);
        g.dispose();
        File f = dir.resolve(name).toFile();
        assertTrue(ImageIO.write(i, kind, f));
        return f;
    }

    @Test
    void aPictureKeepsItsShape() throws Exception {
        BufferedImage wide = read(Icons.encodeImageDataUri(picture("rong.png", 400, 100, "png")));
        assertEquals(48, wide.getWidth());
        assertEquals(48, wide.getHeight());
        assertEquals(0, wide.getRGB(24, 2) >>> 24, "nothing above it");
        assertEquals(0xFFFF0000, wide.getRGB(24, 24));
        assertEquals(0xFFFF0000, wide.getRGB(1, 24), "as wide as it can be");
        for (int[] s : new int[][] {{1, 1}, {1, 3000}, {3000, 1}, {6000, 4000}, {48, 48}, {47, 49}}) {
            for (String kind : List.of("png", "jpg", "gif")) {
                String uri = Icons.encodeImageDataUri(picture(s[0] + "x" + s[1] + "." + kind, s[0], s[1], kind));
                assertTrue(uri.startsWith("data:image/png;base64,") && uri.length() < 8000, s[0] + "x" + s[1] + " " + kind + ": " + uri.length());
                BufferedImage b = read(uri);
                assertTrue((b.getRGB(24, 24) >>> 24) > 0 || s[0] == 1 || s[1] == 1, "in the middle");
                assertNotNull(Icons.imageIcon(uri, 16));
            }
        }
    }

    @Test
    void aFileThatIsNoPictureChangesNothing() throws Exception {
        File text = dir.resolve("chu.png").toFile(), half = dir.resolve("nua.png").toFile(), good = picture("tot.png", 60, 60, "png");
        Files.writeString(text.toPath(), "không phải ảnh", StandardCharsets.UTF_8);
        byte[] all = Files.readAllBytes(good.toPath());
        Files.write(half.toPath(), java.util.Arrays.copyOf(all, 40));
        w.act(() -> {
            KindsForm f = form();
            pick(f, "modal");
            String was = now();
            for (File x : List.of(text, half, dir.resolve("khong-co.png").toFile(), dir.toFile())) {
                said = "";
                f.look.picture(x);
                assertTrue(said.contains("Không đọc được ảnh"), x.getName() + ": " + said);
                assertEquals(was, now());
            }
            f.look.picture(good);
            assertTrue(f.current().imagePath().startsWith("data:image/png"));
            assertEquals(2, f.look.how.selectedIndex());
            f.look.how.setSelectedIndex(0, true);
            assertEquals("", f.current().imagePath(), "the icon again");
            f.undo();
            assertTrue(f.current().imagePath().startsWith("data:image/png"));
            assertEquals(2, f.look.how.selectedIndex());
        });
        assertEquals(0, Theme.normalizeHex("#12").length());
    }

    /** Real pictures of all sorts (the test set of Pillow, not in the project): {@code -Dreal.pictures=<dir>}. */
    @Test
    void realPicturesNeverBreakIt() throws Exception {
        String at = System.getProperty("real.pictures", "");
        Assumptions.assumeTrue(!at.isEmpty());
        int ok = 0, no = 0;
        List<String> lost = new ArrayList<>();
        List<Path> all;
        try (var s = Files.walk(Path.of(at))) {
            all = s.filter(p -> p.toString().matches(".*\\.(png|jpe?g|gif|bmp)")).toList();
        }
        for (Path p : all) {
            String uri = Icons.encodeImageDataUri(p.toFile());
            if (uri.isEmpty()) {
                no++;
                boolean java = false;
                try {
                    java = ImageIO.read(p.toFile()) != null;
                } catch (Exception | Error x) {
                    // Java cannot read it either
                }
                if (java) {
                    lost.add(p.getFileName() + "");
                }
            } else {
                ok++;
                assertEquals(48, read(uri).getWidth(), p + "");
            }
        }
        assertEquals(List.of(), lost, "Java can read these");
        assertTrue(ok > 100, ok + " read, " + no + " refused");
    }
}
