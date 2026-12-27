package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.core.Json;
import themythofcrawl.server.NameStyle;
import themythofcrawl.server.WriteLog.Want;
import themythofcrawl.ui.ServerFacts.Row;

/** V_16.21 (W3) "Đặt tên trên server" on the web: the names, what is ticked, what others changed, and that nothing is written before the yes in Burp. */
@SuppressWarnings("unchecked")
class V1621WebNamesTest {
    private static final int WRITE = 0, CLASH = 1, LEFT = 2, SAME = 3, NONE = 4;
    @TempDir
    Path dir;

    /** What was asked in Burp, and how it is answered. */
    private static final class Burp implements WebNameDesk.Asker {
        final List<List<Want>> asked = new ArrayList<>();
        final MainPanel ui;
        /** Null = the window stays open. */
        Boolean yes = true;
        Runnable shut;

        Burp(MainPanel ui) {
            this.ui = ui;
            ui.web.reads.names.asker = this;
        }

        @Override
        public boolean ask(String title, String what, String at, List<Want> wants, String takesBack, Runnable closed) {
            asked.add(wants);
            if (yes == null) {
                shut = closed;
                return true;
            }
            closed.run();
            if (yes) {
                ServerEditor.write(ui, what, at, wants, takesBack);
            }
            return true;
        }
    }

    private static Map<String, Object> read(MainPanel ui) throws Exception {
        return (Map<String, Object>) ui.web.read("names", Map.of());
    }

    private static Map<String, Object> does(MainPanel ui, String what, Object... more) throws Exception {
        Map<String, Object> m = new HashMap<>(Map.of("do", what));
        for (int i = 0; i < more.length; i += 2) {
            m.put((String) more[i], more[i + 1]);
        }
        return ui.web.act("names", m);
    }

    private static boolean ok(Map<String, Object> r) {
        return Boolean.TRUE.equals(r.get("ok"));
    }

    private static List<Map<String, Object>> rows(MainPanel ui) throws Exception {
        return (List<Map<String, Object>>) read(ui).get("rows");
    }

    private static Map<String, Object> row(MainPanel ui, String method, String path) throws Exception {
        return rows(ui).stream().filter(r -> r.get("path").equals(path) && r.get("method").equals(method)).findFirst().orElseThrow();
    }

    private static int st(Map<String, Object> r) {
        return ((Number) r.get("st")).intValue();
    }

    private static List<Integer> counts(Map<String, Object> d) {
        return ((List<Map<String, Object>>) d.get("kinds")).stream().map(k -> ((Number) k.get("n")).intValue()).toList();
    }

    private static List<Object> cells(Object... idAndText) {
        List<Object> l = new ArrayList<>();
        for (int i = 0; i < idAndText.length; i += 2) {
            l.add(List.of(idAndText[i], idAndText[i + 1]));
        }
        return l;
    }

    private static final String ROLE = "/api/v1/users/12/role", STATS = "/api/v1/admin/stats", CANCEL = "/api/v1/orders/88/cancel", CART = "/api/v1/cart", REFUND = "/api/v1/payments/refund";

    /** The rules as the window in Burp had them before they were shared with the web. */
    private static final class AsItWas {
        final List<Row> all;
        final Map<String, String> next = new HashMap<>();
        final Set<String> byHand = new HashSet<>(), on = new HashSet<>();
        final MainPanel ui;

        AsItWas(MainPanel ui, List<Row> of) {
            this.ui = ui;
            all = of.stream().filter(r -> r.item() != null).toList();
        }

        boolean can(Row r) {
            String n = next.getOrDefault(r.id(), "");
            return !n.isEmpty() && !(byHand.contains(r.id()) ? n.equals(r.name().trim()) : NameStyle.sameName(n, r.name()));
        }

        void suggest(NameStyle st) {
            boolean bare = all.stream().anyMatch(r -> r.item().nameEmpty() && r.gid() != 0);
            for (Row r : all) {
                if (byHand.contains(r.id())) {
                    continue;
                }
                var g = r.gid() == 0 ? null : ui.engine.group(r.gid());
                next.put(r.id(), g == null ? "" : ServerFacts.suggest(ui.engine, r.item(), g, st));
                if (can(r) && (r.item().nameEmpty() || !bare && !ServerEditor.othersItem(ui, r.item()))) {
                    on.add(r.id());
                } else {
                    on.remove(r.id());
                }
            }
        }

        void typed(Row r, String name) {
            next.put(r.id(), name.replaceAll("\\s*\\R\\s*", " ").trim());
            byHand.add(r.id());
            if (can(r)) {
                on.add(r.id());
            } else {
                on.remove(r.id());
            }
        }

        List<Want> wants() {
            return all.stream().filter(r -> on.contains(r.id()) && can(r)).map(r -> Want.of(r.item(), Map.of("name", next.get(r.id())))).toList();
        }
    }

    @Test
    void theSharedRulesGiveTheNamesOfBefore() throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            w.large(200);
            MainPanel ui = w.t.ui;
            ServerFacts f = ServerFacts.of(ListWorld.get(() -> ServerFacts.from(ui)));
            List<NameStyle> styles = ListWorld.get(ui.tracking::nameStyles);
            assertTrue(styles.size() > 1);
            Random rnd = new Random(1621);
            // all lines, only those with a name (then nothing is bare), only one
            for (List<Row> of : List.of(f.rows, f.rows.stream().filter(r -> r.item() != null && !r.item().nameEmpty()).toList(), f.rows.subList(0, 1))) {
                AsItWas was = new AsItWas(ui, of);
                NameDraft is = new NameDraft(of, ui.engine, i -> ServerEditor.othersItem(ui, i));
                Set<String> on = new HashSet<>();
                w.act(() -> {
                    for (int step = 0; step < 60; step++) {
                        if (step % 6 == 0) {
                            NameStyle st = styles.get(rnd.nextInt(styles.size()));
                            was.suggest(st);
                            is.style(st, on);
                        } else if (!was.all.isEmpty()) {
                            Row r = was.all.get(rnd.nextInt(was.all.size()));
                            String s = List.of("Tên " + step, "  Hai\ndòng ", r.name().isBlank() ? "x" : r.name(), "Cửa hàng > Giỏ hàng").get(rnd.nextInt(4));
                            was.typed(r, s);
                            is.typed(r, s, on);
                        }
                        assertEquals(was.wants(), is.wants(on));
                    }
                });
            }
        }
    }

    @Test
    void everyLineSaysWhatBecomesOfIt() throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            MainPanel ui = w.t.ui;
            Map<String, Object> d = read(ui);
            List<Map<String, Object>> l = (List<Map<String, Object>>) d.get("rows");
            assertEquals(w.t.ui.tracking.items().size(), l.size(), "every line of the round");
            assertEquals(l.size(), counts(d).stream().mapToInt(i -> i).sum());
            for (int k = 0; k < 5; k++) {
                int kind = k;
                assertEquals(counts(d).get(k), (int) l.stream().filter(r -> st(r) == kind).count());
            }
            assertEquals(List.of(7, 0, 3, 3, 2), counts(d));
            assertEquals(WRITE, st(row(ui, "PATCH", ROLE)));
            assertEquals("Quản trị > Người dùng", row(ui, "PATCH", ROLE).get("name"));
            assertEquals(SAME, st(row(ui, "GET", CART)), "it has the name of its branch");
            assertEquals(NONE, st(row(ui, "POST", REFUND)));
            assertEquals("Chưa có trong extension", row(ui, "POST", REFUND).get("note"));
            assertEquals("3", d.get("round"));
            assertEquals(((Number) ((Map<String, Object>) ((Map<String, Object>) ui.web.read("summary", Map.of())).get("counts")).get("unnamed")).intValue(), counts(d).get(WRITE), "the number in the menu");
            assertFalse(Json.write(d).contains("synthetic-token"));
        }
    }

    @Test
    void whatIsTypedIsKeptAndTakenBackStepByStep() throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            MainPanel ui = w.t.ui;
            String fresh = Json.write(read(ui)), role = (String) row(ui, "PATCH", ROLE).get("id"), refund = (String) row(ui, "POST", REFUND).get("id"), cart = (String) row(ui, "GET", CART).get("id");
            assertFalse(ok(does(ui, "back")), "nothing yet");

            assertTrue(ok(does(ui, "type", "cells", cells(role, "  Đổi\r\n vai trò  "))));
            assertEquals(List.of("Đổi vai trò", WRITE, "Bạn đã sửa"), List.of(row(ui, "PATCH", ROLE).get("name"), st(row(ui, "PATCH", ROLE)), row(ui, "PATCH", ROLE).get("note")));
            // a line the extension does not have can be named by hand, one with a name gets another
            assertTrue(ok(does(ui, "type", "cells", cells(refund, "Hoàn tiền", cart, "Giỏ hàng: xem", "s:gone", "x"))));
            assertEquals(List.of(9, 0, 3, 2, 1), counts(read(ui)));
            // another style leaves alone what was typed
            String other = (String) ((List<Map<String, Object>>) read(ui).get("styles")).stream().map(s -> s.get("id")).filter(s -> !s.equals(read0(ui).get("style"))).findFirst().orElseThrow();
            assertTrue(ok(does(ui, "style", "style", other)));
            assertEquals(other, read(ui).get("style"));
            assertEquals("Đổi vai trò", row(ui, "PATCH", ROLE).get("name"));
            // ticks
            assertTrue(ok(does(ui, "tick", "ids", List.of(role, cart, refund), "on", false)));
            assertEquals(LEFT, st(row(ui, "PATCH", ROLE)));
            // as the branch says again
            assertTrue(ok(does(ui, "type", "cells", cells(role, " "))));
            assertEquals(false, row(ui, "PATCH", ROLE).get("hand"));
            assertEquals(5, ((Number) read(ui).get("steps")).intValue());
            for (int i = 0; i < 5; i++) {
                assertTrue(ok(does(ui, "back")));
            }
            assertEquals(fresh, Json.write(read(ui)), "as in the beginning");
            assertFalse(ok(does(ui, "type", "cells", cells("s:gone", "x"))));
            assertEquals(null, does(ui, "nothing like it"));
            assertEquals(0, w.t.writes(), "nothing went to the server");
        }
    }

    private static Map<String, Object> read0(MainPanel ui) {
        try {
            return read(ui);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void nothingIsWrittenBeforeTheYesInBurp() throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            MainPanel ui = w.t.ui;
            Burp burp = new Burp(ui);
            burp.yes = null;
            Map<String, String> want = rows(ui).stream().filter(r -> st(r) == WRITE).collect(Collectors.toMap(r -> ((String) r.get("id")).substring(2), r -> (String) r.get("name")));
            Map<String, Object> before = new TreeMap<>(w.t.line(want.keySet().iterator().next()));

            assertTrue(ok(does(ui, "write")));
            w.idle();
            assertEquals("Đặt tên trên server", read(ui).get("waiting"));
            assertFalse(ok(does(ui, "write")), "one question at a time");
            w.idle();
            assertEquals(1, burp.asked.size());
            assertEquals(want, burp.asked.get(0).stream().collect(Collectors.toMap(Want::id, x -> x.to().get("name"))));
            assertEquals(0, w.t.writes());
            // no
            w.act(burp.shut);
            assertEquals("", read(ui).get("waiting"));
            assertEquals(0, w.t.writes());

            // yes
            burp.yes = true;
            assertTrue(ok(does(ui, "write")));
            w.idle();
            assertEquals(want.size(), w.t.writes());
            for (var e : want.entrySet()) {
                assertEquals(e.getValue(), w.t.line(e.getKey()).get("name"));
            }
            before.put("name", want.get((String) before.get("id")));
            assertEquals(before, new TreeMap<>(w.t.line((String) before.get("id"))), "only the name");
            Map<String, Object> d = read(ui), last = (Map<String, Object>) d.get("last");
            assertEquals(List.of(0, 0, 3, 10, 2), counts(d), "names that are there are not ticked by themselves, not even now that nothing is without one");
            assertEquals(false, last.get("bad"));
            assertFalse(ok(does(ui, "write")), "nothing more to write");

            // and back: asked as well
            assertEquals(true, last.get("back"));
            burp.yes = false;
            assertTrue(ok(does(ui, "takeBack", "id", last.get("id"))));
            w.idle();
            assertEquals(want.size(), w.t.writes());
            burp.yes = true;
            assertTrue(ok(does(ui, "takeBack", "id", last.get("id"))));
            w.idle();
            assertEquals("", w.t.line((String) before.get("id")).get("name"));
            assertEquals(7, counts(read(ui)).get(WRITE));
            assertTrue(ok(does(ui, "hide")));
            assertFalse(read(ui).containsKey("last"));
            assertTrue(w.t.calls.stream().noneMatch(c -> c.startsWith("PUT") || c.startsWith("DELETE") || c.startsWith("POST")));
        }
    }

    @Test
    void whoWasFasterIsNotWrittenOver() throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            MainPanel ui = w.t.ui;
            Burp burp = new Burp(ui);
            String role = (String) row(ui, "PATCH", ROLE).get("id"), stats = (String) row(ui, "GET", STATS).get("id"), cancel = (String) row(ui, "POST", CANCEL).get("id");
            // while the user types: somebody names the line, the round is read again
            assertTrue(ok(does(ui, "type", "cells", cells(role, "Tên của tui"))));
            w.t.line(role.substring(2)).put("name", "Tên của Bình");
            w.fetch();
            assertEquals(CLASH, st(row(ui, "PATCH", ROLE)));
            assertEquals("Tên của Bình", row(ui, "PATCH", ROLE).get("now"));
            assertEquals("Tên của tui", row(ui, "PATCH", ROLE).get("name"));
            // a tick does not settle it
            does(ui, "tick", "ids", List.of(role), "on", true);
            assertEquals(CLASH, st(row(ui, "PATCH", ROLE)));

            // while it is written: the line is left alone
            w.t.meanwhile = c -> {
                if (c.equals("GET 3/path/" + stats.substring(2) + "/") || c.equals("GET 3/path/" + cancel.substring(2) + "/")) {
                    w.t.line(c.split("/")[2]).put("name", "Nhanh hơn");
                }
            };
            assertTrue(ok(does(ui, "write")));
            w.idle();
            w.t.meanwhile = c -> { };
            assertTrue(burp.asked.get(0).stream().noneMatch(x -> x.id().equals(role.substring(2))), "not asked for what is not settled");
            assertEquals("Nhanh hơn", w.t.line(stats.substring(2)).get("name"));
            assertEquals(3, counts(read(ui)).get(CLASH));
            assertEquals(true, ((Map<String, Object>) read(ui).get("last")).get("bad"));

            assertTrue(ok(does(ui, "theirs", "id", stats)));
            w.idle();
            assertEquals(LEFT, st(row(ui, "GET", STATS)));
            assertTrue(ok(does(ui, "theirs", "id", role)));
            w.idle();
            assertEquals(LEFT, st(row(ui, "PATCH", ROLE)));
            assertFalse(ok(does(ui, "mine", "id", role)), "settled");
            assertTrue(ok(does(ui, "mine", "id", cancel)));
            assertEquals(List.of(1, 0), counts(read(ui)).subList(0, 2));
            assertTrue(ok(does(ui, "write")));
            w.idle();
            assertEquals("Cửa hàng > Đơn hàng", w.t.line(cancel.substring(2)).get("name"));
            assertEquals("Nhanh hơn", w.t.line(stats.substring(2)).get("name"));
            assertEquals("Tên của Bình", w.t.line(role.substring(2)).get("name"));
            assertEquals(List.of(0, 0), counts(read(ui)).subList(0, 2));
        }
    }

    @Test
    void anotherRoundHasItsOwnDraft() throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            MainPanel ui = w.t.ui;
            Burp burp = new Burp(ui);
            String role = (String) row(ui, "PATCH", ROLE).get("id");
            does(ui, "type", "cells", cells(role, "Tên của tui"));
            w.t.put("4", V117ServerTest.line("z1", "4", "PATCH", "https://" + ServerWorld.HOST + ROLE, 200, "an", "", 1));
            w.act(() -> ui.tracking.setConfig(FakeTracking.cfg("4")));
            w.fetch();
            Map<String, Object> d = read(ui);
            assertEquals(List.of("4", 1), List.of(d.get("round"), ((List<Object>) d.get("rows")).size()));
            assertEquals("Quản trị > Người dùng", row(ui, "PATCH", ROLE).get("name"));
            assertEquals(0, ((Number) d.get("steps")).intValue());
            assertFalse(ok(does(ui, "type", "cells", cells(role, "x"))), "a line of the other round");
            w.act(() -> ui.tracking.setConfig(FakeTracking.cfg("3")));
            w.fetch();
            assertEquals("Tên của tui", row(ui, "PATCH", ROLE).get("name"));

            // the question is open, the round is changed: yes writes nothing
            burp.yes = null;
            does(ui, "write");
            w.idle();
            String at = ListWorld.get(ui.tracking::place);
            w.act(() -> ui.tracking.setConfig(FakeTracking.cfg("4")));
            w.fetch();
            w.act(() -> {
                burp.shut.run();
                ServerEditor.write(ui, "Đặt tên theo nhánh", at, burp.asked.get(0), "");
            });
            assertEquals(0, w.t.writes());
        }
    }

    @Test
    void aLongWriteCanBeStopped() throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            w.large(400);
            MainPanel ui = w.t.ui;
            new Burp(ui);
            assertFalse(ok(does(ui, "stop")), "nothing runs");
            int all = counts(read(ui)).get(WRITE);
            assertTrue(all > 100);
            java.util.concurrent.CountDownLatch some = new java.util.concurrent.CountDownLatch(20), go = new java.util.concurrent.CountDownLatch(1);
            w.t.meanwhile = c -> {
                if (c.startsWith("PATCH")) {
                    some.countDown();
                    if (some.getCount() == 0) {
                        try {
                            go.await(20, java.util.concurrent.TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                }
            };
            assertTrue(ok(does(ui, "write")));
            assertTrue(some.await(20, java.util.concurrent.TimeUnit.SECONDS));
            Map<String, Object> run = (Map<String, Object>) read(ui).get("running");
            assertEquals(all, ((Number) run.get("of")).intValue());
            assertFalse(ok(does(ui, "write")), "one at a time");
            assertTrue(ok(does(ui, "stop")));
            assertEquals(true, ((Map<String, Object>) read(ui).get("running")).get("stopping"));
            go.countDown();
            w.idle();
            assertEquals(20, w.t.writes());
            assertEquals(all - 20, counts(read(ui)).get(WRITE), "the rest waits, ticked as before");
        }
    }

    @Test
    @Speed
    void aWholeColumnIsPastedAtOnce() throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            w.large(4000);
            MainPanel ui = w.t.ui;
            List<Map<String, Object>> l = rows(ui);
            assertEquals(4015, l.size());
            Object[] c = new Object[2 * l.size()];
            for (int i = 0; i < l.size(); i++) {
                c[2 * i] = l.get(i).get("id");
                c[2 * i + 1] = "Tên dán số " + i;
            }
            Map<String, Object> body = Map.of("do", "type", "cells", cells(c));
            assertTrue(Json.write(body).length() < ui.web.most("names"));
            long t = System.nanoTime();
            assertTrue(ok(ui.web.act("names", new HashMap<>(body))));
            assertEquals(List.of(4015, 0, 0, 0, 0), counts(read(ui)));
            long ms = (System.nanoTime() - t) / 1_000_000;
            assertTrue(ms < 3000, ms + " ms");
            assertTrue(ok(does(ui, "back")));
            assertEquals(Json.write(l), Json.write(rows(ui)));
        }
    }

    @Test
    @themythofcrawl.NoHiddenErrors.Expected
    void aQuestionThatCannotBeShownIsNotWaitedFor() throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            MainPanel ui = w.t.ui;
            ui.web.reads.names.asker = (title, what, at, wants, back, closed) -> {
                throw new IllegalStateException("no window");
            };
            does(ui, "write");
            w.idle();
            assertEquals("", read(ui).get("waiting"));
            ui.web.reads.names.asker = (title, what, at, wants, back, closed) -> false;
            does(ui, "write");
            w.idle();
            assertEquals("", read(ui).get("waiting"));
            assertEquals(0, w.t.writes());
            // no server at all
            w.act(() -> ui.tracking.setConfig(new themythofcrawl.server.TrackingConfig("", "", "", "", "", "", 0, 0, "")));
            assertEquals(Map.of("ready", false), read(ui));
            assertFalse(ok(does(ui, "write")));
        }
    }
}
