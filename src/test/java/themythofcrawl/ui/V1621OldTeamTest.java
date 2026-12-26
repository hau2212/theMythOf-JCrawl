package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Container;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.app.Quiet;
import themythofcrawl.collab.ConflictRecord.Resolution;
import themythofcrawl.collab.InventoryCatalog;
import themythofcrawl.collab.InventoryCatalog.InventoryRow;
import themythofcrawl.collab.InventoryCatalog.ItemStatus;
import themythofcrawl.collab.InventoryCatalog.ViewContext;
import themythofcrawl.collab.TeamSyncService;
import themythofcrawl.ui.theme.Theme;

/** V_16.21: the old way of working together in one window. */
@ExtendWith(NoHiddenErrors.class)
class V1621OldTeamTest {
    @TempDir
    Path dir;
    private ListWorld w;
    private OldTeamForm f;
    private InventoryCatalog cat;
    private final List<String> said = new ArrayList<>();

    /** A window that shows nothing and does the work at once. */
    static TeamForm.Frame quiet() {
        return frame(new ArrayList<>());
    }

    private static TeamForm.Frame frame(List<String> said) {
        return new TeamForm.Frame() {
            @Override
            public void say(String text, Function<Theme, Theme.Token> tone) {
                said.add(text);
            }

            @Override
            public <T> void work(String doing, Callable<T> work, Consumer<T> done) {
                try {
                    done.accept(work.call());
                } catch (Exception e) {
                    said.add("Lỗi: " + DialogFrame.message(e));
                }
            }

            @Override
            public void close() {
                // nothing to close
            }
        };
    }

    @BeforeEach
    void open() throws Exception {
        w = new ListWorld().bare(dir);
        cat = w.t.engine.inventoryCatalog();
        w.act(() -> f = new OldTeamForm(w.t.ui, frame(said)));
        w.idle();
    }

    @AfterEach
    void close() throws Exception {
        w.act(f::close);
        w.close();
    }

    private void act(Runnable r) throws Exception {
        w.act(r);
        w.idle();
        w.act(() -> f.reload());
        w.idle();
    }

    private String last() {
        return said.isEmpty() ? "" : said.get(said.size() - 1);
    }

    private InventoryRow row(String path) throws Exception {
        List<InventoryRow> l = new ArrayList<>();
        w.act(() -> l.addAll(f.rows()));
        return l.stream().filter(r -> r.path().equals(path)).findFirst().orElse(null);
    }

    private void pick(String... paths) throws Exception {
        List<String> keys = new ArrayList<>();
        for (String p : paths) {
            keys.add(row(p).key());
        }
        w.act(() -> {
            f.table.table.clearSelection();
            f.table.pickAll(keys);
        });
    }

    @Test
    void theListIsTheOneOfTheWorkspaceAndIsGroupedSevenWays() throws Exception {
        int apis = w.t.engine.groups().size();
        w.act(() -> assertTrue(f.rows().size() > 5 && f.rows().size() <= apis));
        for (ViewContext c : ViewContext.values()) {
            act(() -> f.by(c));
            w.act(() -> {
                assertEquals(f.rows().size(), f.table.ids().size(), "" + c);
                assertEquals(c == ViewContext.TIMELINE, f.table.table.getRowCount() == f.rows().size(), "groups are lines of their own: " + c);
            });
        }
        act(() -> f.search.setText("invoice"));
        w.act(() -> assertEquals(List.of("/api/v1/orders/88/invoice"), f.rows().stream().map(InventoryRow::path).toList()));
        act(() -> f.search.setText("không có gì như vậy"));
        w.act(() -> assertTrue(f.rows().isEmpty()));
    }

    /** O3.1: nobody works this way, so nothing is written a second time for it. */
    @Test
    void whatIsCapturedIsNotWrittenTwiceUntilThisPartIsUsed() throws Exception {
        assertTrue(cat.allMeta().isEmpty(), "nothing was counted while crawling");
        ListWorld.cap(w.t.engine, ListWorld.CART, "GET", "/api/v1/vouchers", 200);
        Quiet.flush(w.t.engine);
        assertTrue(cat.allMeta().isEmpty());
        Path shared = Files.createDirectory(dir.resolve("chung"));
        act(() -> {
            f.folder.setText(shared.toString());
            f.startFolder();
        });
        assertEquals(TeamSyncService.Mode.FOLDER, w.t.engine.teamSync().mode(), last());
        assertNotNull(cat.metaFor(InventoryCatalog.normalizeKey("GET", row("/api/v1/vouchers").host(), "/api/v1/vouchers")), "all there is was counted when it came into use");
        String mine = Files.readString(w.t.engine.teamSync().ownFolderFile(), StandardCharsets.UTF_8);
        assertTrue(mine.contains("/api/v1/vouchers") && mine.contains("/api/v1/orders/{id}/invoice"), mine);
        ListWorld.cap(w.t.engine, ListWorld.CART, "GET", "/api/v1/gifts", 200);
        Quiet.flush(w.t.engine);
        w.t.engine.teamSync().pollFolderNow();
        assertTrue(Files.readString(w.t.engine.teamSync().ownFolderFile(), StandardCharsets.UTF_8).contains("/api/v1/gifts"), "and every one from then on");
        act(f::leave);
        assertEquals(TeamSyncService.Mode.OFFLINE, w.t.engine.teamSync().mode());
        assertNull(w.t.engine.teamFolder());
    }

    @Test
    void statusLabelsAndNotesAreSetForSeveralAndTakenBack() throws Exception {
        InventoryRow one = row("/api/v1/cart"), two = row("/api/v1/users");
        pick("/api/v1/cart", "/api/v1/users");
        act(() -> f.mark(ItemStatus.OOS));
        assertEquals(ItemStatus.OOS, row("/api/v1/cart").status());
        assertEquals(ItemStatus.OOS, row("/api/v1/users").status());
        assertEquals("Đã đổi trạng thái 2 API.", last());
        pick("/api/v1/cart", "/api/v1/users");
        act(() -> f.label("IDOR", true));
        assertEquals(Set.of("IDOR"), row("/api/v1/users").tags());
        pick("/api/v1/cart");
        act(() -> f.note("hỏi lại khách"));
        assertEquals("hỏi lại khách", row("/api/v1/cart").note());
        act(f::back);
        assertEquals("", row("/api/v1/cart").note());
        assertEquals(Set.of("IDOR"), row("/api/v1/cart").tags(), "only the last step was taken back");
        act(f::back);
        assertEquals(Set.of(), row("/api/v1/cart").tags());
        act(f::back);
        assertEquals(one.status(), row("/api/v1/cart").status());
        assertEquals(two.status(), row("/api/v1/users").status());
        w.act(() -> assertFalse(f.undo.isVisible()));
        pick("/api/v1/cart");
        act(() -> f.mark(ItemStatus.DOING));
        pick("/api/v1/cart");
        act(() -> f.mark(null));
        assertEquals(one.status(), row("/api/v1/cart").status(), "as the captures say");
    }

    @Test
    void aLabelLeavesEveryApiAndComesBackWithThem() throws Exception {
        act(() -> {
            f.fresh.setText("Thanh toán");
            f.addLabel();
        });
        assertTrue(cat.allTags().contains("Thanh toán"));
        act(() -> {
            f.fresh.setText("Thanh toán");
            f.addLabel();
        });
        assertEquals("Đã có nhãn Thanh toán.", last());
        pick("/api/v1/cart", "/api/v1/users", "/api/v1/orders");
        act(() -> f.label("Thanh toán", true));
        List<String> before = cat.allTags();
        act(() -> {
            f.labelTable.pick("Thanh toán");
            f.removeLabel();
        });
        assertEquals("Đã xóa nhãn Thanh toán khỏi 3 API.", last());
        assertFalse(cat.allTags().contains("Thanh toán"));
        assertEquals(Set.of(), row("/api/v1/orders").tags());
        act(f::back);
        assertEquals(before, cat.allTags(), "at its old place");
        assertEquals(Set.of("Thanh toán"), row("/api/v1/orders").tags());
    }

    private void theyWrote(String path, ItemStatus s, int http, String branch, String note) {
        InventoryRow r = f.rows().stream().filter(x -> x.path().equals(path)).findFirst().orElseThrow();
        assertNotNull(cat.applyRemoteUpdate("Bình", r.method(), r.host(), r.pathTemplate(), s, http, branch, Set.of("Recheck"), note, 1L));
    }

    @Test
    void whatTwoWroteDifferentlyIsSettledFourWaysAndEachIsTakenBack() throws Exception {
        cat.recordAll(w.t.engine.groups());
        for (Resolution r : Resolution.values()) {
            act(() -> theyWrote("/api/v1/cart", ItemStatus.INFO, 500, "Toppage > Khác", "lỗi bên tôi"));
            String key = row("/api/v1/cart").key();
            w.act(() -> {
                assertEquals("Ghi khác nhau 1", f.pages.optionText(OldTeamForm.ODD));
                assertEquals(ItemStatus.CONFLICT, f.rows().stream().filter(x -> x.key().equals(key)).findFirst().orElseThrow().status());
                f.open(OldTeamForm.ODD);
                String all = String.join("\n", ListWorld.texts(f.panel));
                assertTrue(all.contains("Của Bình") && all.contains("lỗi bên tôi") && all.contains("500"), all);
            });
            int lines = cat.allMeta().size();
            act(() -> f.settle(r));
            w.act(() -> assertEquals("Ghi khác nhau", f.pages.optionText(OldTeamForm.ODD)));
            InventoryCatalog.EndpointMeta m = cat.metaFor(key);
            switch (r) {
                case KEEP_LOCAL -> assertEquals(Set.of(cat.memberName()), m.owners);
                case KEEP_REMOTE -> assertEquals(Set.of("Bình"), m.owners);
                case MERGE_BOTH -> assertTrue(m.status == ItemStatus.DONE && m.owners.size() == 2 && m.note.contains("lỗi bên tôi") && m.branches.contains("Toppage > Khác"), m.note);
                case KEEP_BOTH_VARIANTS -> assertEquals(lines + 1, cat.allMeta().size());
            }
            act(f::back);
            assertEquals(1, cat.conflictCount(), "" + r);
            assertEquals(lines, cat.allMeta().size(), "the second line is gone again");
            act(() -> f.settle(Resolution.KEEP_LOCAL));
            assertEquals(0, cat.conflictCount());
        }
    }

    /** Whatever is done by hand, going all the way back leaves what there was. */
    @Test
    void anyRowOfChangesCanBeTakenBackToTheStart() throws Exception {
        cat.recordAll(w.t.engine.groups());
        for (long seed = 1; seed <= Long.getLong("seeds", 6); seed++) {
            Random r = new Random(seed);
            String start = state();
            int n = 2 + r.nextInt(8);
            for (int i = 0; i < n; i++) {
                List<String> paths = new ArrayList<>(f.rows().stream().map(InventoryRow::path).toList());
                java.util.Collections.shuffle(paths, r);
                pick(paths.subList(0, 1 + r.nextInt(3)).toArray(new String[0]));
                int what = r.nextInt(5);
                String x = cat.allTags().get(r.nextInt(cat.allTags().size()));
                act(() -> {
                    switch (what) {
                        case 0 -> f.mark(ItemStatus.values()[r.nextInt(ItemStatus.values().length)]);
                        case 1 -> f.mark(null);
                        case 2 -> f.label(x, r.nextBoolean());
                        case 3 -> f.note("ghi " + r.nextInt(9));
                        default -> {
                            f.labelTable.pick(x);
                            f.removeLabel();
                        }
                    }
                });
            }
            boolean[] more = {true};
            for (int i = 0; more[0] && i < 40; i++) {
                act(f::back);
                w.act(() -> more[0] = f.undo.isVisible());
            }
            assertEquals(start, state(), "seed " + seed);
        }
    }

    private String state() {
        StringBuilder b = new StringBuilder(cat.allTags() + "\n");
        cat.allMeta().stream().sorted(java.util.Comparator.comparing(m -> m.key)).forEach(m -> b.append(m.key).append(' ').append(m.status).append(m.manualOverride).append(new java.util.TreeSet<>(m.tags)).append(m.note).append(m.owners).append(m.branches).append('\n'));
        return b.toString();
    }

    @Test
    void whatCannotWorkIsSaidAndNothingIsStarted() throws Exception {
        act(f::startFolder);
        assertEquals("Chọn thư mục chung trước.", last());
        act(() -> {
            f.folder.setText(dir.resolve("khong-co").toString());
            f.startFolder();
        });
        assertTrue(last().contains("Chưa có thư mục này"), last());
        act(f::push);
        assertEquals("Dán địa chỉ ứng dụng web trước.", last());
        act(() -> {
            f.url.setText("https://docs.google.com/spreadsheets/d/abc/edit");
            f.push();
        });
        assertTrue(last().contains("/exec"), last());
        act(() -> {
            f.url.setText("");
            f.auto.setOn(true, true);
        });
        w.act(() -> assertFalse(f.auto.isOn(), "nothing to push to"));
        assertEquals(TeamSyncService.Mode.OFFLINE, w.t.engine.teamSync().mode());
        act(() -> {
            f.me.setText("  ");
            f.rename();
        });
        assertEquals("Gõ tên của bạn trước.", last());
    }

    /** Two computers through one folder, the way a team uses it. */
    @Test
    void anotherComputerInTheFolderIsSeenAndItsLinesCome() throws Exception {
        Path shared = Files.createDirectory(dir.resolve("chung"));
        act(() -> {
            f.me.setText("An");
            f.rename();
            f.folder.setText(shared.toString());
            f.startFolder();
        });
        InventoryCatalog other = new InventoryCatalog();
        other.setMemberName("Bình");
        TeamSyncService b = new TeamSyncService(other);
        try {
            b.startFolder(shared);
            b.updateLocalPresence("Toppage > Kho", "GET /api/v1/stock");
            b.broadcastEndpoint(other.setManualStatus(InventoryCatalog.normalizeKey("GET", "shop.example.test", "/api/v1/stock"), "GET", "shop.example.test", "/api/v1/stock", ItemStatus.DONE, "Toppage > Kho", "của Bình"));
            b.pollFolderNow();
            assertTrue(other.allMeta().size() > 5, "An's lines came to Bình");
            w.t.engine.teamSync().pollFolderNow();
            act(() -> { });
            InventoryRow r = row("/api/v1/stock");
            assertNotNull(r, "" + f.rows());
            assertEquals("Bình", r.ownersDisplay());
            w.act(() -> {
                assertEquals(List.of("Bình"), f.people.ids());
                f.open(OldTeamForm.LINK);
                assertTrue(String.join("\n", ListWorld.texts(f.panel)).contains("1 người khác đang mở"));
                f.table.pick(r.key());
                assertTrue(f.go.isEnabled(), "its branch is known");
            });
        } finally {
            b.close();
        }
    }

    /** The script of the old Google Sheet run as Google would, and two people taking turns with it. */
    @Test
    void theSheetGoesThereAndBackWithoutInventingAnything() throws Exception {
        cat.setMemberName("An");
        w.act(() -> themythofcrawl.ui.ListWorld.cap(w.t.engine, ListWorld.ORDER, "GET", "/api/v1/cart", 200));     // at a second branch: "(+1 nhánh)" in the sheet
        w.idle();
        act(() -> { });
        ListWorld o = new ListWorld().bare(Files.createDirectory(dir.resolve("may-khac")));
        try (themythofcrawl.project.RunningHub hub = new themythofcrawl.project.RunningHub(dir.resolve("hub"), themythofcrawl.collab.GoogleSheetsBridge.APPS_SCRIPT_TEMPLATE)) {
            InventoryCatalog his = o.t.engine.inventoryCatalog();
            his.setMemberName("Bình");
            pick("/api/v1/cart");
            act(() -> f.note("=1+1 là lời, không phải công thức"));
            act(() -> {
                f.url.setText(hub.url);
                f.push();
            });
            assertEquals("Đã đẩy " + f.rows().size() + " dòng lên Sheet.", last());
            OldTeamForm[] g = {null};
            List<String> there = new ArrayList<>();
            o.act(() -> g[0] = new OldTeamForm(o.t.ui, frame(there)));
            o.idle();
            for (int round = 0; round < 3; round++) {
                o.act(() -> {
                    g[0].url.setText(hub.url);
                    g[0].pull();
                });
                o.idle();
                assertEquals(0, his.conflictCount(), "both have the same: " + there);
                assertEquals(o.t.engine.groups().stream().map(x -> x.method() + his.normalizeKey("", x.host(), x.path())).distinct().count(), his.allMeta().size(), "no line of its own came");
                o.act(() -> g[0].push());
                o.idle();
                act(f::pull);
                assertEquals(0, cat.conflictCount());
            }
            String key = row("/api/v1/cart").key();
            assertEquals("=1+1 là lời, không phải công thức", his.metaFor(key).note);
            assertEquals(Set.of("An", "Bình"), his.metaFor(key).owners);
            assertFalse(his.metaFor(key).branches.stream().anyMatch(x -> x.contains("nhánh)")), "" + his.metaFor(key).branches);
            o.act(g[0]::close);
        } finally {
            o.close();
        }
    }

    /** The drive of the shared folder went away: working on goes on, and nothing that was to be told is lost. */
    @Test
    void aFolderThatIsGoneForAWhileLosesNothing() throws Exception {
        Path shared = Files.createDirectory(dir.resolve("chung"));
        act(() -> {
            f.folder.setText(shared.toString());
            f.startFolder();
        });
        TeamSyncService s = w.t.engine.teamSync();
        Path team = s.folderDir(), away = shared.resolve("mat");
        Files.move(team, away);
        pick("/api/v1/cart");
        act(() -> f.note("viết lúc mất ổ mạng"));
        assertEquals("viết lúc mất ổ mạng", row("/api/v1/cart").note());
        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class, s::pollFolderNow);
        Files.move(away, team);
        s.pollFolderNow();
        assertTrue(Files.readString(s.ownFolderFile(), StandardCharsets.UTF_8).contains("viết lúc mất ổ mạng"));
    }

    /** Every page is laid out in the smallest window: no line is pushed out of it sideways. */
    @Test
    void everyPageFitsInASmallWindow() throws Exception {
        cat.recordAll(w.t.engine.groups());
        act(() -> theyWrote("/api/v1/cart", ItemStatus.INFO, 500, "Toppage > Khác", "lỗi bên tôi"));
        for (int i = 0; i < 7; i++) {
            int at = i;
            w.act(() -> {
                f.open(Math.min(at, 4));
                if (at > 4) {
                    f.open(OldTeamForm.LINK);
                    f.way(at - 4);
                }
                f.panel.setSize(900, 460);
                lay(f.panel);
                lay(f.panel);
                List<String> out = new ArrayList<>();
                beyond(f.panel, 0, 900, out);
                assertEquals(List.of(), out, "page " + at);
            });
        }
    }

    private static void beyond(Container c, int x, int right, List<String> out) {
        for (java.awt.Component k : c.getComponents()) {
            if (!k.isVisible() || k instanceof javax.swing.JTable) {
                continue;
            }
            int at = x + k.getX();
            if ((k instanceof javax.swing.AbstractButton || k instanceof javax.swing.JTextField || k instanceof themythofcrawl.ui.kit.WrappedText) && at + k.getWidth() > right) {
                out.add(k.getClass().getSimpleName() + " " + (k instanceof javax.swing.AbstractButton b ? b.getText() : "") + " " + at + "+" + k.getWidth());
            }
            if (k instanceof Container n) {
                beyond(n, at, right, out);
            }
        }
    }

    private static void lay(Container c) {
        c.doLayout();
        for (java.awt.Component x : c.getComponents()) {
            if (x instanceof Container k) {
                lay(k);
            }
        }
    }
}
