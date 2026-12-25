package themythofcrawl.export;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.RowEdits;
import themythofcrawl.project.SyncRecord;

/** V_16.20 (A4): designs of files the whole team uses, their earlier versions, and what the user changed about them. */
class V1620SharedDesignsTest {
    private static final long T = 1_770_000_000_000L;

    static ExportSpec look(ExportSpec s, int n) {
        return s.sheet(s.sheets().get(0).id(), x -> x.named("Bản " + n, "Version " + n));
    }

    static ExportEdits edit(int n) {
        return ExportEdits.NONE.cell("qa-1", Columns.Q_QUESTION, "gốc", "sửa " + n);
    }

    private static SharedDesigns of(Map<String, SyncRecord> m) {
        return SharedDesigns.of(m.values());
    }

    private static void put(Map<String, SyncRecord> m, Collection<SyncRecord> l) {
        l.forEach(r -> m.put(r.id(), SyncRecord.fromMap(themythofcrawl.core.Json.parseObject(themythofcrawl.core.Json.write(r.toMap())))));
    }

    @Test
    void theLastOneIsUsedAndFiveOfBeforeAreKept() {
        Map<String, SyncRecord> m = new LinkedHashMap<>();
        assertNull(of(m).now(ExportSpec.ASK));
        for (int i = 1; i <= 9; i++) {
            put(m, of(m).share(look(ExportSpec.ask(), i), i % 2 == 0 ? edit(i) : ExportEdits.NONE, "An", T + i));
        }
        SharedDesigns s = of(m);
        assertEquals(look(ExportSpec.ask(), 9), s.now(ExportSpec.ASK).spec());
        assertEquals(ExportEdits.NONE, s.now(ExportSpec.ASK).edits());
        assertEquals("An", s.now(ExportSpec.ASK).by());
        assertEquals(List.of(8, 7, 6, 5, 4).stream().map(i -> look(ExportSpec.ask(), i)).toList(), s.before(ExportSpec.ASK).stream().map(SharedDesigns.Version::spec).toList());
        assertEquals(edit(8), s.before(ExportSpec.ASK).get(0).edits());
        assertEquals(3, m.values().stream().filter(SyncRecord::deleted).count(), "the older ones are gone");
        assertTrue(m.values().stream().filter(SyncRecord::deleted).allMatch(r -> r.data().isEmpty()), "and take no room");
        // the same once more is no new version
        assertEquals(List.of(), s.share(look(ExportSpec.ask(), 9), ExportEdits.NONE, "Bình", T + 99));
        // one of before again: it is put on top, and the one that was used can be taken back
        put(m, s.share(s.before(ExportSpec.ASK).get(3).spec(), s.before(ExportSpec.ASK).get(3).edits(), "Bình", T + 100));
        assertEquals(look(ExportSpec.ask(), 5), of(m).now(ExportSpec.ASK).spec());
        assertEquals(look(ExportSpec.ask(), 9), of(m).before(ExportSpec.ASK).get(0).spec());
        // nobody gets it any more
        put(m, of(m).stop(ExportSpec.ASK, "An", T + 200));
        assertNull(of(m).now(ExportSpec.ASK));
        assertEquals(List.of(), of(m).now());
        assertEquals(look(ExportSpec.ask(), 5), of(m).before(ExportSpec.ASK).get(0).spec(), "what was used until then can be taken back");
        assertEquals(5, of(m).before(ExportSpec.ASK).size());
        assertEquals(List.of(), of(m).stop(ExportSpec.ASK, "An", T + 201));
        put(m, of(m).share(look(ExportSpec.ask(), 5), ExportEdits.NONE, "An", T + 300));
        assertEquals(look(ExportSpec.ask(), 5), of(m).now(ExportSpec.ASK).spec());
        // others stand beside it
        assertNull(of(m).now(ExportSpec.REPORT));
        // these are never shared like that
        put(m, of(m).share(ExportSpec.team(new ProjectConfig()), ExportEdits.NONE, "An", T + 400));
        assertNull(of(m).now(ExportSpec.TEAM));
    }

    @Test
    void twoWhoShareAtTheSameMomentAreBothThereAndEverybodyUsesTheSame() {
        for (int seed = 0; seed < 300; seed++) {
            Random r = new Random(seed);
            List<Map<String, SyncRecord>> pc = List.of(new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
            Map<String, SyncRecord> hub = new LinkedHashMap<>();
            int n = 0;
            for (int step = 0; step < 14; step++) {
                int i = r.nextInt(3);
                long clock = T + step * 1000 + (i - 1) * 60_000L;                           // one is a minute late, one a minute early
                switch (r.nextInt(5)) {
                    case 0, 1 -> put(pc.get(i), of(pc.get(i)).share(look(ExportSpec.ask(), ++n), r.nextBoolean() ? edit(n) : ExportEdits.NONE, "P" + i, clock));
                    case 2 -> put(pc.get(i), of(pc.get(i)).stop(ExportSpec.ASK, "P" + i, clock));
                    default -> sync(pc.get(i), hub, T + 5_000_000L + step);
                }
            }
            for (int k = 0; k < 2; k++) {
                for (Map<String, SyncRecord> m : pc) {
                    sync(m, hub, T + 6_000_000L);
                }
            }
            SharedDesigns.Version v = of(hub).now(ExportSpec.ASK);
            for (Map<String, SyncRecord> m : pc) {
                assertEquals(of(hub), of(m), "seed " + seed);
                assertEquals(v, of(m).now(ExportSpec.ASK), "seed " + seed);
                assertEquals(of(hub).before(ExportSpec.ASK), of(m).before(ExportSpec.ASK), "seed " + seed);
            }
            if (n > 0) {
                assertTrue(v != null || !of(hub).before(ExportSpec.ASK).isEmpty(), "something can always be taken back, seed " + seed);
            }
        }
    }

    /** The sheet gives every record a time of its own. */
    private static void sync(Map<String, SyncRecord> pc, Map<String, SyncRecord> hub, long now) {
        pc.values().forEach(r -> {
            SyncRecord h = hub.get(r.id());
            if (h == null || !h.sameContent(r) && r.deleted()) {
                hub.put(r.id(), r.stamped(now));
            }
        });
        hub.forEach((id, r) -> {
            if (!pc.containsKey(id) || r.deleted()) {
                pc.put(id, r);
            }
        });
    }

    private static ProjectStore store(Path dir) throws Exception {
        Files.createDirectories(dir);
        return ProjectStore.open(dir);
    }

    @Test
    void takingItBackBringsNoOldOneToTheTop(@TempDir Path dir) throws Exception {
        ProjectStore st = store(dir);
        for (int i = 1; i <= 6; i++) {
            st.putAll(SharedDesigns.of(st.records().values()).share(look(ExportSpec.ask(), i), ExportEdits.NONE, "An", T + i), "An", "x");
        }
        SharedDesigns was = SharedDesigns.of(st.records().values());
        RowEdits.Step step = RowEdits.put(st, was.share(look(ExportSpec.ask(), 7), ExportEdits.NONE, "An", T + 7), "An", "Cả nhóm dùng");
        assertEquals(look(ExportSpec.ask(), 7), SharedDesigns.of(st.records().values()).now(ExportSpec.ASK).spec());
        assertEquals(0, RowEdits.undo(st, step, "An"));
        SharedDesigns now = SharedDesigns.of(st.records().values());
        assertEquals(look(ExportSpec.ask(), 6), now.now(ExportSpec.ASK).spec());
        assertEquals(List.of(5, 4, 3, 2, 1).stream().map(i -> look(ExportSpec.ask(), i)).toList(), now.before(ExportSpec.ASK).stream().map(SharedDesigns.Version::spec).toList());
        // also after JCrawl was closed
        st.saveRecords();
        assertEquals(now, SharedDesigns.of(ProjectStore.stored(dir).values()));
        // taking back that it is shared no more
        step = RowEdits.put(st, now.stop(ExportSpec.ASK, "An", T + 8), "An", "Thôi");
        assertNull(SharedDesigns.of(st.records().values()).now(ExportSpec.ASK));
        RowEdits.undo(st, step, "An");
        assertEquals(look(ExportSpec.ask(), 6), SharedDesigns.of(st.records().values()).now(ExportSpec.ASK).spec());
    }

    private static void share(ProjectStore st, ExportSpec s, ExportEdits e, long at) {
        st.putAll(SharedDesigns.of(st.records().values()).share(s, e, "PIC", at), "PIC", "x");
    }

    @Test
    void whoChangedNothingFollowsAndWhoChangedItIsAsked(@TempDir Path dir) throws Exception {
        ProjectConfig cfg = new ProjectConfig();
        ProjectStore st = store(dir);
        ExportStore x = ExportStore.of(st);
        assertEquals(ExportSpec.ask(), x.get(ExportSpec.ASK, cfg).spec());
        share(st, look(ExportSpec.ask(), 1), ExportEdits.NONE, T + 1);
        ExportStore.Kept k = x.get(ExportSpec.ASK, cfg);
        assertEquals(look(ExportSpec.ask(), 1), k.spec());
        assertFalse(ExportStore.mine(k));
        assertFalse(ExportStore.behind(k, x.shared()));
        assertFalse(Files.exists(dir.resolve(ExportStore.FILE)), "following writes nothing");
        // a file is made with it: still following
        x.put(k.spec(), k.edits(), true, cfg);
        share(st, look(ExportSpec.ask(), 2), edit(2), T + 2);
        k = x.get(ExportSpec.ASK, cfg);
        assertEquals(look(ExportSpec.ask(), 2), k.spec());
        assertEquals(edit(2), k.edits(), "what was changed by hand comes along");
        assertTrue(k.used() > 0);
        // the user has another column: kept, and asked when the team has a newer one
        ExportSpec mine = look(ExportSpec.ask(), 77);
        x.put(mine, k.edits(), false, cfg);
        k = x.get(ExportSpec.ASK, cfg);
        assertEquals(mine, k.spec());
        assertTrue(ExportStore.mine(k));
        assertFalse(ExportStore.behind(k, x.shared()));
        share(st, look(ExportSpec.ask(), 3), ExportEdits.NONE, T + 3);
        k = ExportStore.of(st).get(ExportSpec.ASK, cfg);
        assertEquals(mine, k.spec());
        assertTrue(ExportStore.behind(k, SharedDesigns.of(st.records().values())));
        assertTrue(ExportStore.behind(x.get(ExportSpec.ASK, cfg), x.shared()));
        // making a file with the own one does not make the question go away
        x.put(mine, k.edits(), true, cfg);
        assertTrue(ExportStore.behind(x.get(ExportSpec.ASK, cfg), x.shared()));
        // the user takes the one of the team
        ExportDraft.State team = x.begins(ExportSpec.ASK, cfg);
        x.put(team.spec(), team.edits(), false, cfg);
        k = x.get(ExportSpec.ASK, cfg);
        assertFalse(ExportStore.mine(k));
        share(st, look(ExportSpec.ask(), 4), ExportEdits.NONE, T + 4);
        assertEquals(look(ExportSpec.ask(), 4), x.get(ExportSpec.ASK, cfg).spec());
        // nobody shares it any more
        st.putAll(SharedDesigns.of(st.records().values()).stop(ExportSpec.ASK, "PIC", T + 5), "PIC", "x");
        assertEquals(ExportSpec.ask(), x.get(ExportSpec.ASK, cfg).spec());
        assertEquals(ExportEdits.NONE, x.get(ExportSpec.ASK, cfg).edits());
    }

    @Test
    void whoOnlyChangedCellsGoesOnFollowingTheColumns(@TempDir Path dir) throws Exception {
        ProjectConfig cfg = new ProjectConfig();
        ProjectStore st = store(dir);
        ExportStore x = ExportStore.of(st);
        ExportEdits mine = edit(9).drop(List.of("qa-3"));
        x.put(x.get(ExportSpec.ASK, cfg).spec(), mine, false, cfg);                  // before there was one of the team
        share(st, look(ExportSpec.ask(), 1), ExportEdits.NONE, T + 1);
        ExportStore.Kept k = x.get(ExportSpec.ASK, cfg);
        assertEquals(look(ExportSpec.ask(), 1), k.spec());
        assertEquals(mine, k.edits());
        assertFalse(ExportStore.behind(k, x.shared()), "nothing of the team is missing here");
        x.put(k.spec(), mine.cell("qa-2", Columns.Q_QUESTION, "a", "b"), false, cfg);
        share(st, look(ExportSpec.ask(), 2), ExportEdits.NONE, T + 2);
        k = ExportStore.of(st).get(ExportSpec.ASK, cfg);
        assertEquals(look(ExportSpec.ask(), 2), k.spec(), "columns follow");
        assertEquals(mine.cell("qa-2", Columns.Q_QUESTION, "a", "b"), k.edits(), "cells stay");
        share(st, look(ExportSpec.ask(), 2), edit(5), T + 3);
        k = x.get(ExportSpec.ASK, cfg);
        assertTrue(ExportStore.behind(k, x.shared()), "the team has cells of its own now");
        assertEquals(mine.cell("qa-2", Columns.Q_QUESTION, "a", "b"), k.edits());
        // the team stops: the cells are still there
        st.putAll(SharedDesigns.of(st.records().values()).stop(ExportSpec.ASK, "PIC", T + 5), "PIC", "x");
        k = x.get(ExportSpec.ASK, cfg);
        assertEquals(ExportSpec.ask(), k.spec());
        assertEquals(mine.cell("qa-2", Columns.Q_QUESTION, "a", "b"), k.edits());
    }

    @Test
    void aDesignOfOnePersonBecomesOneOfTheTeam(@TempDir Path dir) throws Exception {
        ProjectConfig cfg = new ProjectConfig();
        ProjectStore pic = store(dir.resolve("a")), other = store(dir.resolve("b"));
        ExportStore a = ExportStore.of(pic), b = ExportStore.of(other);
        ExportSpec s = a.copy(ExportSpec.report(), "Nộp khách A");
        a.put(s, ExportEdits.NONE, false, cfg);
        share(pic, s, ExportEdits.NONE, T + 1);
        other.merge(pic.records().values());
        ExportStore.Kept k = b.get(s.id(), cfg);
        assertEquals(s, k.spec());
        assertFalse(k.own(), "it is not for this one to delete");
        assertTrue(a.get(s.id(), cfg).own());
        // changed there: kept there when the team stops
        ExportSpec mine = look(s, 5);
        b.put(mine, ExportEdits.NONE, false, cfg);
        assertTrue(ExportStore.mine(b.get(s.id(), cfg)));
        assertFalse(b.get(s.id(), cfg).own());
        pic.putAll(SharedDesigns.of(pic.records().values()).stop(s.id(), "PIC", T + 2), "PIC", "x");
        other.merge(pic.records().values());
        k = b.get(s.id(), cfg);
        assertEquals(mine, k.spec());
        assertTrue(k.own(), "it is this user's own from now on");
        assertEquals(s, a.get(s.id(), cfg).spec(), "who made it still has it");
        // a third one who changed nothing has it no more, unless it was made the own one before
        ProjectStore third = store(dir.resolve("c"));
        share(pic, s, ExportEdits.NONE, T + 3);
        third.merge(pic.records().values());
        ExportStore c = ExportStore.of(third);
        assertNotNull(c.get(s.id(), cfg));
        c.put(s, ExportEdits.NONE, true, cfg);                                       // only a file was made
        List<SyncRecord> off = SharedDesigns.of(pic.records().values()).stop(s.id(), "PIC", T + 4);
        third.merge(off);
        assertNull(c.get(s.id(), cfg));
        third.merge(SharedDesigns.of(third.records().values()).share(s, ExportEdits.NONE, "PIC", T + 5));
        c.get(s.id(), cfg);
        c.mine(s.id(), cfg);
        third.merge(SharedDesigns.of(third.records().values()).stop(s.id(), "PIC", T + 6));
        assertEquals(s, ExportStore.of(third).get(s.id(), cfg).spec());
        assertTrue(ExportStore.of(third).get(s.id(), cfg).own());
    }

    /** Whatever happens in whatever order: what a person changed is there until that person changes it again. */
    @Test
    void nothingAPersonChangedIsEverLost(@TempDir Path dir) throws Exception {
        ProjectConfig cfg = new ProjectConfig();
        for (int seed = 0; seed < 60; seed++) {
            Random r = new Random(seed);
            ProjectStore st = store(dir.resolve("s" + seed));
            ExportStore x = ExportStore.of(st);
            ExportSpec own = x.copy(ExportSpec.report(), "Riêng");
            List<ExportSpec> from = List.of(ExportSpec.ask(), ExportSpec.teamAsk(), own);
            Map<String, ExportDraft.State> mine = new LinkedHashMap<>();
            for (int i = 0; i < 40; i++) {
                ExportSpec s = from.get(r.nextInt(3));
                x.all(cfg);
                switch (r.nextInt(7)) {
                    case 0, 1 -> share(st, look(s, r.nextInt(6)), r.nextInt(3) == 0 ? edit(r.nextInt(4)) : ExportEdits.NONE, T + i);
                    case 2 -> st.putAll(SharedDesigns.of(st.records().values()).stop(s.id(), "PIC", T + i), "PIC", "x");
                    case 3 -> {
                        ExportDraft.State now = new ExportDraft.State(look(s, 100 + i), r.nextBoolean() ? edit(100 + i) : ExportEdits.NONE);
                        x.put(now.spec(), now.edits(), r.nextBoolean(), cfg);
                        mine.put(s.id(), now);
                    }
                    case 4 -> {
                        ExportStore.Kept k = x.get(s.id(), cfg);
                        if (k != null) {                                             // cells only
                            ExportDraft.State now = new ExportDraft.State(mine.containsKey(s.id()) ? mine.get(s.id()).spec() : null, edit(200 + i));
                            x.put(k.spec(), now.edits(), false, cfg);
                            mine.put(s.id(), now);
                        }
                    }
                    case 5 -> x = ExportStore.of(st);                               // JCrawl was closed and opened
                    default -> {
                        ExportStore.Kept k = x.get(s.id(), cfg);
                        if (k != null) {
                            x.put(k.spec(), k.edits(), true, cfg);                       // a file is made with what is shown
                        }
                    }
                }
                x.all(cfg);
                for (Map.Entry<String, ExportDraft.State> m : mine.entrySet()) {
                    ExportStore.Kept k = x.get(m.getKey(), cfg);
                    assertNotNull(k, "seed " + seed + " step " + i);
                    assertEquals(m.getValue().edits(), k.edits(), "seed " + seed + " step " + i);
                    if (m.getValue().spec() != null) {
                        assertEquals(m.getValue().spec(), k.spec(), "seed " + seed + " step " + i);
                    }
                }
            }
        }
    }

    @Test
    void theReportOfTheProjectHasItsEarlierVersionsToo() {
        ProjectConfig cfg = new ProjectConfig();
        Map<String, SyncRecord> m = new LinkedHashMap<>();
        List<ExportSpec> was = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            ExportSpec a = ExportSpec.team(cfg);
            was.add(0, a);
            int n = i;
            a.sheet(a.sheets().get(1).id(), x -> x.named("Danh sách " + n, "")).into(cfg);
            put(m, of(m).project(a, ExportSpec.team(cfg), "An", T + i * 10));
        }
        ExportSpec now = ExportSpec.team(cfg);
        assertEquals(List.of(), of(m).project(now, now, "An", T + 99));
        assertNull(of(m).now(ExportSpec.TEAM), "it goes with the settings of the project");
        assertEquals(was, of(m).project(now).stream().map(SharedDesigns.Version::spec).toList());
        // changed somewhere else in the meantime: that one is kept as well
        ExportSpec.team(cfg).sheet(now.sheets().get(1).id(), x -> x.on(false)).into(cfg);
        ExportSpec elsewhere = ExportSpec.team(cfg);
        assertNotEquals(now, elsewhere);
        of(m).project(elsewhere).get(2).spec().into(cfg);                              // the user takes an old one back
        ExportSpec back = ExportSpec.team(cfg);
        put(m, of(m).project(elsewhere, back, "An", T + 100));
        assertEquals(was.get(1), back, "it is just what it was");
        assertEquals(elsewhere, of(m).project(back).get(0).spec());
        assertTrue(of(m).project(back).size() <= SharedDesigns.BEFORE);
    }

    @Test
    void whatLooksLikeAPasswordAndWhatIsForOneRoundStaysHere() {
        ExportEdits e = edit(1).drop(List.of("qa-9")).allow(List.of("x"), true);
        assertFalse(SharedDesigns.secret(e));
        assertTrue(SharedDesigns.secret(e.cell("qa-2", Columns.Q_QUESTION, "", "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U")));
        ExportEdits ask = SharedDesigns.own(ExportSpec.ask(), e);
        assertEquals(java.util.Set.of(), ask.dropped(), "the next round asks anew");
        assertEquals(java.util.Set.of(), ask.allowed(), "everybody looks at that themselves");
        assertEquals(1, ask.cells().size());
        assertEquals(java.util.Set.of("qa-9"), SharedDesigns.own(ExportSpec.teamAsk(), e).dropped());
        assertEquals("", SharedDesigns.why(ExportSpec.ask(), e));
        ExportEdits big = ExportEdits.NONE;
        for (int i = 0; i < 20; i++) {
            big = big.cell("qa-" + i, Columns.Q_QUESTION, "a", "x".repeat(30_000));
        }
        assertNotEquals("", SharedDesigns.why(ExportSpec.ask(), big));
    }

    @Test
    void damagedOrUnknownRecordsAreLeftOut() {
        Map<String, SyncRecord> m = new LinkedHashMap<>();
        put(m, of(m).share(look(ExportSpec.ask(), 1), ExportEdits.NONE, "An", T));
        List<SyncRecord> l = new ArrayList<>(m.values());
        l.add(SyncRecord.of("xuat:", "a", "", Map.of(), "a"));
        l.add(SyncRecord.of("xuat:hoi-dap/zzz", "a", "", Map.of("spec", "x"), "a"));
        l.add(SyncRecord.of("xuat:" + ExportSpec.ASK + "/!!", "a", "", Map.of("spec", Map.of("id", "khac", "sheets", List.of())), "a"));
        l.add(SyncRecord.of("mark:R1:A", "a", "A", Map.of("status", "DONE"), "a"));
        assertEquals(look(ExportSpec.ask(), 1), SharedDesigns.of(l).now(ExportSpec.ASK).spec());
        assertEquals(1, SharedDesigns.of(l).now().size());
    }

    /** The team changes the columns while somebody types: what was typed can still be taken back, step by step, and the columns are those of the team. */
    @Test
    void stepsOfTheUserStayOnTopOfWhatTheTeamChanged() {
        ExportDraft d = new ExportDraft(ExportSpec.ask(), ExportEdits.NONE);
        d.edit(e -> edit(1));
        d.edit(e -> edit(2));
        d.undo();
        d.onto(new ExportDraft.State(look(ExportSpec.ask(), 5), edit(1)));
        assertEquals(new ExportDraft.State(look(ExportSpec.ask(), 5), edit(1)), d.state());
        d.redo();
        assertEquals(new ExportDraft.State(look(ExportSpec.ask(), 5), edit(2)), d.state());
        assertFalse(d.canRedo());
        d.undo();
        d.undo();
        assertEquals(new ExportDraft.State(look(ExportSpec.ask(), 5), ExportEdits.NONE), d.state());
        assertFalse(d.canUndo());
        assertFalse(d.changed(), "as it was opened, with the columns of the team");
        // nothing of the user: nothing to take back
        d = new ExportDraft(ExportSpec.ask(), ExportEdits.NONE);
        d.onto(new ExportDraft.State(look(ExportSpec.ask(), 5), edit(1)));
        assertFalse(d.canUndo() || d.canRedo() || d.changed());
        // a column the user had changed stays in the steps as it was
        d.look(x -> look(x, 7));
        d.edit(e -> edit(3));
        d.onto(new ExportDraft.State(look(ExportSpec.ask(), 7), edit(4)));
        d.undo();
        assertEquals(new ExportDraft.State(look(ExportSpec.ask(), 7), edit(1)), d.state());
        d.undo();
        assertEquals(new ExportDraft.State(look(ExportSpec.ask(), 5), edit(1)), d.state());
    }
}
