package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Quiet;
import themythofcrawl.excel.PathMatch;
import themythofcrawl.excel.PlaceholderCatalog.MatchKind;
import themythofcrawl.excel.PlaceholderCatalog.PlaceholderDef;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.model.ApiGroup;

/** V_16.21 (e3): "Cách ghép path": the path of a row, the changing parts and what may stand there; everything goes back. */
@ExtendWith(NoHiddenErrors.class)
class V1621PathRuleFormTest {
    @TempDir
    Path dir;
    private ListWorld w;
    private Engine e;
    private MainPanel ui;
    private String said = "";
    private int told;

    @BeforeEach
    void open() throws Exception {
        w = new ListWorld().open(dir);
        e = w.t.engine;
        ui = w.t.ui;
    }

    @AfterEach
    void close() throws Exception {
        w.close();
    }

    private PathRuleForm form(TargetEntry row) {
        return new PathRuleForm(ui, row, s -> said = s, () -> told++);
    }

    private TargetEntry row(String path) {
        return e.targets().entries().stream().filter(x -> x.path().equals(path)).findFirst().orElseThrow();
    }

    private ApiGroup api(String path) {
        Quiet.flush(e);
        return e.groups().stream().filter(g -> g.path().equals(path)).findFirst().orElseThrow();
    }

    private static PlaceholderDef pick(PathRuleForm f, String name) {
        for (int i = 0; i < f.model.size(); i++) {
            if (f.model.get(i).name().equals(name)) {
                f.list.setSelectedIndex(i);
                return f.model.get(i);
            }
        }
        return null;
    }

    /** Which row an API belongs to is worked out on another thread: here it is waited for. */
    private String state() {
        Quiet.flush(e);
        StringBuilder b = new StringBuilder(e.placeholders().toJson()).append(e.config().targetAllowPrefix).append(e.config().targetIdsAsParams).append('\n');
        e.targets().entries().forEach(x -> b.append(x.rowNo()).append(' ').append(x.methodLabel()).append(' ').append(x.path()).append('\n'));
        e.groups().forEach(g -> b.append(g.gid()).append(' ').append(g.target() == null ? "-" : g.target().rowNo()).append('\n'));
        return b.toString();
    }

    // ------------------------------------------------------------------ the path of a row
    @Test
    void aRowGetsAnotherPathAndTheApisFollowAtOnce() throws Exception {
        PathRuleForm[] f = {null};
        w.act(() -> {
            TargetEntry at = row("/api/v1/users/{id}");
            assertEquals(at.rowNo(), api("/api/v1/users/12").target().rowNo());
            f[0] = form(at);
            assertFalse(f[0].save.isEnabled(), "nothing was changed yet");
            assertEquals("Khớp", f[0].verdict.getText());
            assertTrue(f[0].said.getText().contains("{id} là "), f[0].said.getText());
            f[0].part(3, "{num}");
            assertEquals("/api/v1/users/{num}", f[0].path.getText());
            assertTrue(f[0].save.isEnabled());
            f[0].real.setText("/api/v1/users/moi");
            assertEquals("Không khớp", f[0].verdict.getText());
            assertTrue(f[0].said.getText().contains("Đoạn 4 là moi"), f[0].said.getText());
            f[0].part(2, "khach");
        });
        w.idle();
        w.act(() -> {
            String was = state();
            f[0].save();
            assertEquals("/api/v1/khach/{num}", e.targets().row(row("/api/v1/khach/{num}").rowNo()).path());
            assertNull(api("/api/v1/users/12").target(), "no row fits any more");
            assertFalse(f[0].save.isEnabled());
            assertTrue(said.contains("đã đổi path"), said);
            assertEquals(1, told);
            f[0].undo();
            assertEquals(was, state());
            assertEquals("/api/v1/users/{id}", f[0].path.getText());
            assertNotNull(api("/api/v1/users/12").target());
        });
    }

    @Test
    void theHostOfARowStaysAndARowThatIsThereTwiceIsSaid() throws Exception {
        w.act(() -> {
            int no = row("/api/v1/orders/{id}").rowNo();
            assertTrue(e.updateTargetRowPath(no, "https://shop.example.test/api/v1/orders/15?tab=1"));
            PathRuleForm f = form(e.targets().row(no));
            f.part(3, "{id}");
            f.save();
            assertEquals("https://shop.example.test/api/v1/orders/{id}?tab=1", e.targets().row(no).path());
            assertEquals("shop.example.test", e.targets().row(no).host());

            PathRuleForm two = form(row("/api/v1/categories"));
            two.path.setText("/api/v1/products");
            two.save();
            assertTrue(said.contains("trùng với dòng " + row("/api/v1/products").line()) || said.contains("trùng với dòng"), said);
        });
    }

    @Test
    void whatIsHalfTypedComesBackAndAnEmptyPathIsNotKept() throws Exception {
        w.act(() -> {
            TargetEntry at = row("/api/v1/users/{id}/role");
            form(at).path.setText("/api/v1/users/{num}/quyen");
            PathRuleForm f = form(at);
            assertEquals("/api/v1/users/{num}/quyen", f.path.getText());
            f.path.setText("");
            assertFalse(f.save.isEnabled());
            f.save();
            assertEquals("/api/v1/users/{id}/role", e.targets().row(at.rowNo()).path());
            f.path.setText("/api/v1/users/{id}/vai-tro");
            f.save();
            assertEquals("/api/v1/users/{id}/vai-tro", form(e.targets().row(at.rowNo())).path.getText());
        });
    }

    @Test
    void theCapturedApisThatFitAreNamed() throws Exception {
        PathRuleForm[] f = {null};
        w.act(() -> f[0] = form(null));
        assertNull(f[0].save, "no row: the path is only tried");
        w.act(() -> f[0].path.setText("/api/v1/users/{id}"));
        w.idle();
        w.act(() -> {
            assertTrue(f[0].found.getText().startsWith("Khớp 1 trong ") && f[0].found.getText().contains("GET /api/v1/users/12"), f[0].found.getText());
            f[0].path.setText("/khong/co");
        });
        w.idle();
        w.act(() -> assertTrue(f[0].found.getText().startsWith("Không có API nào"), f[0].found.getText()));
        PathRuleForm[] post = {null};
        w.act(() -> post[0] = form(row("/api/v1/cart/voucher")));
        w.act(() -> post[0].path.setText("/api/v1/users/{id}"));
        w.idle();
        w.act(() -> assertTrue(post[0].found.getText().startsWith("Không có API nào"), "the row is for POST only: " + post[0].found.getText()));
    }

    // ------------------------------------------------------------------ the changing parts
    @Test
    void whatMayStandThereCountsAtOnce() throws Exception {
        w.act(() -> {
            PathRuleForm f = form(null);
            assertEquals("id", f.list.getSelectedValue().name(), "the one the path uses is picked");
            assertNotNull(api("/api/v1/users/12").target());
            String was = state();
            f.kind.setSelectedItem(MatchKind.UUID);
            assertEquals(MatchKind.UUID, e.placeholders().byName("id").kind());
            assertNull(api("/api/v1/users/12").target(), "12 is no UUID");
            f.kind.setSelectedItem(MatchKind.NUMERIC);
            assertNotNull(api("/api/v1/users/12").target());
            f.kind.setSelectedItem(MatchKind.CUSTOM_REGEX);
            assertEquals("\\d+", f.regex.getText(), "begins as what it was");
            assertNotNull(api("/api/v1/users/12").target());
            String kept = state();
            for (String bad : List.of("(", "", "(a+)+\\1x")) {
                f.regex.setText(bad);
                f.regex.postActionEvent();
                assertEquals(kept, state(), bad);
                assertEquals(3, f.steps());
            }
            f.regex.setText("[1-9]\\d*");
            f.regex.postActionEvent();
            assertEquals("[1-9]\\d*", e.placeholders().byName("id").customRegex());
            for (int i = 0; i < 4; i++) {
                f.undo();
            }
            assertEquals(was, state());
            assertFalse(f.undo.isEnabled());
        });
    }

    @Test
    void oneIsAddedAndDeletedWithTheRowsThatUseIt() throws Exception {
        w.act(() -> {
            PathRuleForm f = form(row("/api/v1/orders/{id}"));
            String was = state();
            f.add("{orderCode}");
            assertEquals("orderCode", f.list.getSelectedValue().name());
            f.add("ordercode");
            assertTrue(said.contains("đã có sẵn"), said);
            assertEquals(1, f.steps());
            for (String bad : List.of("mã đơn", "a/b", "  ", "{}")) {
                f.add(bad);
                assertEquals(1, f.steps(), bad);
            }
            f.part(3, "{orderCode}");
            f.save();
            pick(f, "orderCode");
            f.kind.setSelectedItem(MatchKind.NUMERIC);
            f.remove();
            assertTrue(said.contains("1 dòng đang dùng"), said);
            assertNull(e.placeholders().byName("orderCode"));
            f.undo();
            assertEquals(MatchKind.NUMERIC, e.placeholders().byName("orderCode").kind());
            f.undo();
            f.undo();
            f.undo();
            assertEquals(was, state());
            pick(f, "uuid");
            f.remove();
            assertNotNull(e.placeholders().byName("uuid"));
            assertTrue(said.contains("có sẵn"), said);
        });
    }

    @Test
    void theTwoSwitchesAreTheOnesOfTheSettings() throws Exception {
        w.act(() -> {
            PathRuleForm f = form(null);
            f.path.setText("/users/{id}");
            f.real.setText("/api/v1/users/12");
            assertEquals("Không khớp", f.verdict.getText());
            f.longer.setOn(true, true);
            assertTrue(e.config().targetAllowPrefix);
            assertEquals("Khớp, dài hơn ở đầu", f.verdict.getText());
            f.path.setText("/api/v1/users/15");
            assertEquals("Khớp", f.verdict.getText(), "a number in the list is a changing part");
            f.ids.setOn(false, true);
            assertFalse(e.config().targetIdsAsParams);
            assertEquals("Không khớp", f.verdict.getText());
            f.undo();
            f.undo();
            assertTrue(e.config().targetIdsAsParams && !e.config().targetAllowPrefix);
            assertFalse(f.longer.isOn());
        });
    }

    @Test
    void theBuiltInOnesComeBackAndOnesOwnStay() throws Exception {
        w.act(() -> {
            PathRuleForm f = form(null);
            f.asAtFirst();
            assertEquals(0, f.steps());
            f.add("rieng");
            pick(f, "num");
            f.about.setText("khác");
            f.about.postActionEvent();
            f.kind.setSelectedItem(MatchKind.UUID);
            f.asAtFirst();
            assertEquals(MatchKind.NUMERIC, e.placeholders().byName("num").kind());
            assertNotNull(e.placeholders().byName("rieng"));
            f.undo();
            assertEquals("khác", e.placeholders().byName("num").description());
        });
    }

    // ------------------------------------------------------------------ menus, layout
    @Test
    void theMenusOfferEveryPartAndStayShort() throws Exception {
        w.act(() -> {
            PathRuleForm f = form(row("/api/v1/users/{id}"));
            List<String> words = V1615MenuTest.words(f.partMenu(2, "users").menu());
            for (String s : List.of("{id}", "{session}", "{uuid}", "Đặt tên khác...", "Ghi chữ cố định...")) {
                assertTrue(words.stream().anyMatch(x -> x.contains(s)), s + " in " + words);
            }
            for (int i = 0; i < 20; i++) {
                e.placeholders().upsert("rieng" + i, MatchKind.ANY_SEGMENT, "", "");
            }
            assertTrue(f.insertMenu().menu().getComponentCount() <= 14, "the rest is one level lower");
            f.path.setText("/api/v1/x");
            f.path.setCaretPosition(8);
            f.path.moveCaretPosition(9);
            f.path.replaceSelection("{id}");
            assertEquals("/api/v1/{id}", f.path.getText());
        });
    }

    @Test
    void theWindowNeverJumpsAndEverythingFits() throws Exception {
        w.act(() -> {
            PathRuleForm f = form(row("/api/v1/users/{id}/role"));
            e.placeholders().upsert("ma", MatchKind.CUSTOM_REGEX, "a+", "");
            f.fill("ma");
            int high = f.panel.getPreferredSize().height;
            for (int i = 0; i < f.model.size(); i++) {
                f.list.setSelectedIndex(i);
                f.panel.setSize(880, high);
                lay(f.panel);
                lay(f.panel);
                assertEquals(high, f.panel.getPreferredSize().height);
                assertEquals(30, f.about.getHeight());
                Component up = f.about.getParent().getParent();
                assertTrue(up.getY() + up.getHeight() <= up.getParent().getHeight(), f.model.get(i) + ": " + (up.getY() + up.getHeight()) + " of " + up.getParent().getHeight());
            }
        });
    }

    private static void lay(Container c) {
        c.doLayout();
        for (Component x : c.getComponents()) {
            if (x instanceof Container k) {
                lay(k);
            }
        }
    }

    // ------------------------------------------------------------------ anything in any order
    @Test
    void anythingInAnyOrderGoesBackToTheStart() throws Exception {
        int seeds = Integer.getInteger("seeds", 20);
        w.act(() -> {
            for (int seed = 0; seed < seeds; seed++) {
                Random r = new Random(seed);
                List<TargetEntry> all = e.targets().entries();
                PathRuleForm f = form(all.get(r.nextInt(all.size())));
                List<String> before = new ArrayList<>();
                StringBuilder did = new StringBuilder("seed " + seed);
                for (int i = 0; i < 20; i++) {
                    String was = state();
                    int what = r.nextInt(10), steps = f.steps();
                    did.append(' ').append(what);
                    f.list.setSelectedIndex(r.nextInt(f.model.size()));
                    switch (what) {
                        case 0 -> f.add(List.of("don", "Don", "khach", "id", "không được").get(r.nextInt(5)));
                        case 1 -> f.kind.setSelectedItem(MatchKind.values()[r.nextInt(MatchKind.values().length)]);
                        case 2 -> {
                            f.regex.setText(List.of("\\d+", "(", "[a-z]+", "").get(r.nextInt(4)));
                            f.regex.postActionEvent();
                        }
                        case 3 -> {
                            f.about.setText("chữ " + r.nextInt(3));
                            f.about.postActionEvent();
                        }
                        case 4 -> f.remove();
                        case 5 -> f.asAtFirst();
                        case 6 -> f.longer.setOn(!f.longer.isOn(), true);
                        case 7 -> f.ids.setOn(!f.ids.isOn(), true);
                        default -> {
                            int n = PathMatch.segments(f.path.getText()).size();
                            f.part(r.nextInt(Math.max(1, n)), List.of("{id}", "{don}", "x", "15").get(r.nextInt(4)));
                            f.save();
                        }
                    }
                    int more = f.steps() - steps;
                    for (int k = 0; k < more; k++) {
                        before.add(k == 0 ? was : null);
                    }
                    if (more == 0) {
                        assertEquals(was, state(), did + ": changed without a way back");
                    }
                }
                for (int i = before.size() - 1; i >= 0; i--) {
                    f.undo();
                    if (before.get(i) != null) {
                        assertEquals(before.get(i), state(), did + ", back to " + i);
                    }
                }
                assertFalse(f.undo.isEnabled());
                f.part(1, "{khach}");                        // the next round starts from something else
                f.save();
            }
        });
    }
}
