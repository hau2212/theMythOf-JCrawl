package themythofcrawl.export;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.export.CarriedDesigns.Way;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.SyncRecord;

/** V_16.20 (A4): the designs of files on two computers of the same user. */
class V1620CarriedDesignsTest {
    private final ProjectConfig cfg = new ProjectConfig();
    @TempDir
    Path dir;

    private ExportStore store(String name) throws Exception {
        Files.createDirectories(dir.resolve(name));
        return new ExportStore(dir.resolve(name));
    }

    /** A file from one to the other, as the .jcrawl file has it. */
    private void carry(String from, String to) {
        byte[] f = CarriedDesigns.of(dir.resolve(from));
        if (f != null) {
            CarriedDesigns.went(dir.resolve(from), f);
            CarriedDesigns.put(dir.resolve(to), f, true);
        }
    }

    private static ExportSpec look(ExportSpec s, int n) {
        return V1620SharedDesignsTest.look(s, n);
    }

    @Test
    void whichOneCounts() {
        List<String> no = List.of();
        assertEquals(Way.KEEP, CarriedDesigns.way("a", "a", "u", no, no, 0, 9));
        assertEquals(Way.TAKE, CarriedDesigns.way("a", "b", "u", List.of("a"), List.of("a", "b"), 9, 0), "changed there after it was carried, whatever the clocks say");
        assertEquals(Way.KEEP, CarriedDesigns.way("b", "a", "u", List.of("a"), List.of("a"), 0, 9), "changed here after it was carried");
        assertEquals(Way.BOTH, CarriedDesigns.way("b", "c", "u", List.of("a"), List.of("a"), 0, 9));
        assertEquals(Way.TAKE, CarriedDesigns.way("u", "c", "u", no, List.of("c"), 0, 9), "nobody changed anything here");
        assertEquals(Way.KEEP, CarriedDesigns.way("u", "c", "u", List.of("c"), List.of("c"), 5, 1), "it was here and was put back");
        assertEquals(Way.KEEP, CarriedDesigns.way("c", "u", "u", no, no, 0, 9));
        assertEquals(Way.TAKE, CarriedDesigns.way("c", "u", "u", List.of("c"), List.of("c", "u"), 0, 9), "it was put back there");
        assertEquals(Way.TAKE, CarriedDesigns.way("b", "a", "u", List.of("a", "b"), List.of("a", "b"), 1, 2), "there it went back to one of before");
        assertEquals(Way.KEEP, CarriedDesigns.way("b", "a", "u", List.of("a", "b"), List.of("a", "b"), 2, 1));
    }

    @Test
    void thereAndBackAgain() throws Exception {
        ExportStore pc = store("pc"), laptop = store("lap");
        assertNull(CarriedDesigns.of(dir.resolve("pc")), "nothing was changed: the file can be opened by an older JCrawl");
        pc.put(look(ExportSpec.ask(), 1), V1620SharedDesignsTest.edit(1), true, cfg);
        ExportSpec own = pc.copy(ExportSpec.report(), "Nộp khách A");
        pc.put(own, ExportEdits.NONE, false, cfg);
        ExportSet set = ExportSet.usual(ExportSet.WEEKLY).designs(List.of(ExportSpec.ASK, own.id())), mine = ExportSet.usual(ExportSet.EACH).copy("Thứ sáu");
        pc.put(set);
        pc.put(mine);
        carry("pc", "lap");
        assertEquals(look(ExportSpec.ask(), 1), laptop.get(ExportSpec.ASK, cfg).spec());
        assertEquals(V1620SharedDesignsTest.edit(1), laptop.get(ExportSpec.ASK, cfg).edits());
        assertEquals(0, laptop.get(ExportSpec.ASK, cfg).used(), "no file was made here yet");
        assertEquals(own, laptop.get(own.id(), cfg).spec());
        assertTrue(laptop.get(own.id(), cfg).own());
        assertEquals(new CarriedDesigns.Came(4, 0), laptop.came());
        assertEquals(CarriedDesigns.Came.NOTHING, laptop.came(), "said once");
        assertTrue(laptop.sets().containsAll(List.of(set, mine)));
        assertEquals(0, files(dir.resolve("lap/.jcrawl-sync/mau-den")));
        // at home: one is changed, one made, one deleted, one put back as it comes
        laptop = new ExportStore(dir.resolve("lap"));
        laptop.put(look(own, 5), ExportEdits.NONE, false, cfg);
        ExportSpec more = laptop.copy(ExportSpec.teamAsk(), "Ở nhà");
        laptop.put(more, ExportEdits.NONE, false, cfg);
        laptop.put(ExportSpec.ask(), ExportEdits.NONE, false, cfg);
        laptop.removeSet(mine.id());
        laptop.put(set.lang("vi"));
        carry("lap", "pc");
        assertEquals(look(own, 5), pc.get(own.id(), cfg).spec());
        assertEquals(more, pc.get(more.id(), cfg).spec());
        assertEquals(ExportSpec.ask(), pc.get(ExportSpec.ASK, cfg).spec());
        assertEquals(ExportEdits.NONE, pc.get(ExportSpec.ASK, cfg).edits());
        assertTrue(pc.sets().contains(set.lang("vi")));
        assertTrue(pc.sets().contains(mine), "what was deleted there is still here");
        assertEquals(0, pc.came().both());
        // the same file once more, and back: nothing changes, the deleted one stays deleted
        int n = pc.all(cfg).size();
        carry("lap", "pc");
        carry("pc", "lap");
        carry("pc", "lap");
        assertEquals(n, pc.all(cfg).size());
        assertEquals(n, laptop.all(cfg).size());
        assertFalse(laptop.sets().contains(mine));
        // changed here after it was deleted there: it comes again
        pc.put(mine.named("Thứ bảy"));
        carry("pc", "lap");
        laptop.all(cfg);
        assertTrue(laptop.sets().contains(mine.named("Thứ bảy")));
    }

    private static int files(Path d) throws Exception {
        try (var s = Files.list(d)) {
            return (int) s.count();
        }
    }

    @Test
    void changedOnBothBothAreThere() throws Exception {
        ExportStore pc = store("pc"), laptop = store("lap");
        ExportSpec own = pc.copy(ExportSpec.report(), "Nộp khách A");
        pc.put(own, ExportEdits.NONE, false, cfg);
        pc.put(look(ExportSpec.ask(), 1), ExportEdits.NONE, false, cfg);
        carry("pc", "lap");
        laptop.all(cfg);
        pc.put(look(own, 2), ExportEdits.NONE, false, cfg);
        pc.put(look(ExportSpec.ask(), 2), ExportEdits.NONE, false, cfg);
        pc.put(ExportSet.usual(ExportSet.WEEKLY).lang("vi"));
        laptop.put(look(own, 3), ExportEdits.NONE, false, cfg);
        laptop.put(look(ExportSpec.ask(), 3), V1620SharedDesignsTest.edit(3), false, cfg);
        laptop.put(ExportSet.usual(ExportSet.WEEKLY).designs(List.of()));
        carry("lap", "pc");
        List<ExportStore.Kept> l = pc.all(cfg);
        assertEquals(new CarriedDesigns.Came(0, 3), pc.came());
        assertEquals(look(own, 2), pc.get(own.id(), cfg).spec(), "the one that is here stays where it is");
        ExportStore.Kept a = l.stream().filter(k -> k.spec().name().equals("Nộp khách A (máy kia)")).findFirst().orElseThrow();
        assertEquals(look(own, 3).sheets(), a.spec().sheets());
        assertTrue(a.own());
        ExportStore.Kept q = l.stream().filter(k -> k.spec().name().equals(ExportSpec.ask().name() + " (máy kia)")).findFirst().orElseThrow();
        assertEquals(V1620SharedDesignsTest.edit(3), q.edits());
        assertTrue(q.own());
        assertEquals(1, pc.sets().stream().filter(s -> s.name().endsWith("(máy kia)")).count());
        // again the same file, then back: no third one, and the laptop has what the PC has
        carry("lap", "pc");
        assertEquals(l.size(), pc.all(cfg).size());
        assertEquals(CarriedDesigns.Came.NOTHING, pc.came());
        carry("pc", "lap");
        assertEquals(l.stream().map(k -> k.spec()).toList(), laptop.all(cfg).stream().map(k -> k.spec()).toList());
        assertEquals(pc.sets(), laptop.sets());
        assertEquals(0, laptop.came().both());
    }

    /** Somebody else's workspace, or another project: only what is not there yet. */
    @Test
    void whatIsThereIsLeftAloneWhenItIsAnotherProject() throws Exception {
        ExportStore a = store("a"), b = store("b");
        ExportSpec own = a.copy(ExportSpec.report(), "Của người khác");
        a.put(own, ExportEdits.NONE, false, cfg);
        a.put(look(ExportSpec.ask(), 1), ExportEdits.NONE, false, cfg);
        a.put(look(ExportSpec.report(), 1), ExportEdits.NONE, false, cfg);
        b.put(look(ExportSpec.ask(), 2), ExportEdits.NONE, false, cfg);
        CarriedDesigns.put(dir.resolve("b"), CarriedDesigns.of(dir.resolve("a")), false);
        assertEquals(look(ExportSpec.ask(), 2), b.get(ExportSpec.ASK, cfg).spec());
        assertEquals(look(ExportSpec.report(), 1), b.get(ExportSpec.REPORT, cfg).spec());
        assertEquals(own, b.get(own.id(), cfg).spec());
        assertEquals(new CarriedDesigns.Came(2, 0), b.came());
        assertEquals(1, b.all(cfg).stream().filter(ExportStore.Kept::own).count());
    }

    @Test
    void whatWasFilledIntoAFileOfTheClientComesToo() throws Exception {
        store("pc");
        store("lap");
        Path pc = dir.resolve("pc"), lap = dir.resolve("lap"), f = dir.resolve("khach.xlsx");
        ClientFill.Design one = new ClientFill.Design(List.of(new ClientFill.Put(3, "Kết quả", "STATUS")), false, true, "en", ClientFill.words(Labels.EN));
        ClientFill.keep(pc, f, "S1", one);
        byte[] was = CarriedDesigns.with(null, pc);
        Files.write(dir.resolve("goc.json"), was);
        assertFalse(CarriedDesigns.changed(pc, dir.resolve("goc.json")));
        carry("pc", "lap");
        new ExportStore(lap).all(cfg);
        assertEquals(one, ClientFill.kept(lap, f, "S1"));
        Thread.sleep(3);
        ClientFill.Design two = new ClientFill.Design(List.of(new ClientFill.Put(4, "Ghi chú", "NOTE")), true, false, "vi", ClientFill.words(Labels.VI));
        ClientFill.keep(lap, f, "S1", two);
        carry("pc", "lap");
        new ExportStore(lap).all(cfg);
        assertEquals(two, ClientFill.kept(lap, f, "S1"), "the one used later");
        carry("lap", "pc");
        new ExportStore(pc).all(cfg);
        assertEquals(two, ClientFill.kept(pc, f, "S1"));
        assertTrue(CarriedDesigns.changed(pc, dir.resolve("goc.json")));
    }

    @Test
    void theDesignsOfTheTeamGoAlongAndDoNotComeTwice() throws Exception {
        Path a = dir.resolve("a"), b = dir.resolve("b");
        Files.createDirectories(a);
        Files.createDirectories(b);
        ProjectStore pic = ProjectStore.open(a), home = ProjectStore.open(b);
        for (int i = 1; i <= 3; i++) {
            pic.putAll(SharedDesigns.of(pic.records().values()).share(look(ExportSpec.ask(), i), ExportEdits.NONE, "An", 1_770_000_000_000L + i), "An", "x");
        }
        pic.saveRecords();
        carry("a", "b");
        carry("a", "b");
        ExportStore x = ExportStore.of(home);
        assertEquals(look(ExportSpec.ask(), 3), x.get(ExportSpec.ASK, cfg).spec());
        assertEquals(1, home.records().values().stream().filter(r -> r.type().equals(SyncRecord.DESIGN)).count());
        assertFalse(ExportStore.mine(x.get(ExportSpec.ASK, cfg)));
        // changed at home, and given back
        x.put(look(ExportSpec.ask(), 50), ExportEdits.NONE, false, cfg);
        home.saveRecords();
        int n = pic.records().size();
        carry("b", "a");
        assertEquals(look(ExportSpec.ask(), 50), ExportStore.of(pic).get(ExportSpec.ASK, cfg).spec());
        assertEquals(n, pic.records().size());
        // the team stopped it meanwhile: that comes along as well
        pic.putAll(SharedDesigns.of(pic.records().values()).stop(ExportSpec.ASK, "An", 1_770_000_000_009L), "An", "x");
        pic.saveRecords();
        carry("a", "b");
        x.all(cfg);
        assertNull(x.shared().now(ExportSpec.ASK));
        assertEquals(look(ExportSpec.ask(), 50), x.get(ExportSpec.ASK, cfg).spec(), "what the user changed is still there");
    }

    @Test
    void aDamagedFileTakesNothingAway() throws Exception {
        ExportStore b = store("b");
        b.put(look(ExportSpec.ask(), 2), ExportEdits.NONE, false, cfg);
        for (String s : List.of("", "{", "[]", "{\"designs\": 3}", "{\"designs\": [1, null, {}, {\"id\": \"x\"}, {\"id\": \"khach-hoi-dap\", \"is\": {\"spec\": {\"id\": \"khac\", \"sheets\": []}}}],"
                + " \"sets\": [{\"id\": \"set a\"}, {\"id\": \"b\", \"is\": {\"id\": \"b\", \"name\": \"B\"}}], \"fills\": {\"a\": 1, \"b\": []}, \"team\": [{\"id\": \"mark:1\"}, {}, 4]}")) {
            CarriedDesigns.put(dir.resolve("b"), s.getBytes(java.nio.charset.StandardCharsets.UTF_8), true);
            assertEquals(look(ExportSpec.ask(), 2), b.get(ExportSpec.ASK, cfg).spec(), s);
            assertEquals(ExportSet.usual(), b.sets(), s);
        }
        assertEquals(CarriedDesigns.Came.NOTHING, b.came());
        assertFalse(Files.exists(dir.resolve("b").resolve(ClientFill.FILE)));
    }

    /** A computer that never had one of these files: all of it counts as new. */
    @Test
    void whatIsLeftToGiveBack() throws Exception {
        ExportStore a = store("a");
        Path was = dir.resolve("mau-0.json");
        assertFalse(CarriedDesigns.changed(dir.resolve("a"), was));
        Files.write(was, CarriedDesigns.with(null, dir.resolve("a")));
        a.put(ExportSpec.ask(), ExportEdits.NONE, true, cfg);
        assertFalse(CarriedDesigns.changed(dir.resolve("a"), was), "only a file was made");
        a.put(look(ExportSpec.ask(), 1), ExportEdits.NONE, false, cfg);
        assertTrue(CarriedDesigns.changed(dir.resolve("a"), was));
        assertTrue(CarriedDesigns.changed(dir.resolve("a"), dir.resolve("none.json")));
        Files.write(was, CarriedDesigns.with(null, dir.resolve("a")));
        assertFalse(CarriedDesigns.changed(dir.resolve("a"), was));
        a.put(ExportSet.usual(ExportSet.WEEKLY).lang("vi"));
        assertTrue(CarriedDesigns.changed(dir.resolve("a"), was));
    }

    /**
     * Any changes on two computers, files going to and fro in any order, some twice, some late: whatever a person made is on both in the end unless that
     * person changed it afterwards, knowing it.
     */
    @Test
    void nothingIsLostWhateverIsCarriedWhen() throws Exception {
        for (int seed = 0; seed < 120; seed++) {
            Random r = new Random(seed);
            String[] pc = {"x" + seed, "y" + seed};
            ExportStore[] s = {store(pc[0]), store(pc[1])};
            ExportSpec own = s[0].copy(ExportSpec.report(), "Riêng");
            List<ExportSpec> from = List.of(ExportSpec.ask(), own);
            Map<Integer, Set<Integer>> before = new HashMap<>();                          // which ones it was made from
            Map<Integer, Integer> of = new HashMap<>();
            List<byte[]> files = new ArrayList<>();
            List<Integer> to = new ArrayList<>();
            int n = 0;
            for (int i = 0; i < 30; i++) {
                int me = r.nextInt(2);
                switch (r.nextInt(4)) {
                    case 0, 1 -> {
                        int which = r.nextInt(2);
                        ExportStore.Kept k = s[me].get(from.get(which).id(), cfg);
                        if (k == null && which == 1 && me == 1) {
                            continue;                                                // it did not come there yet
                        }
                        int now = ++n;
                        Set<Integer> b = new HashSet<>();
                        Integer w = k == null ? null : number(k.spec());
                        if (w != null) {
                            b.add(w);
                            b.addAll(before.getOrDefault(w, Set.of()));
                        }
                        before.put(now, b);
                        of.put(now, which);
                        s[me].put(look(from.get(which), now), ExportEdits.NONE, r.nextBoolean(), cfg);
                    }
                    case 2 -> {
                        byte[] f = CarriedDesigns.of(dir.resolve(pc[me]));
                        if (f != null) {
                            CarriedDesigns.went(dir.resolve(pc[me]), f);
                            files.add(f);
                            to.add(1 - me);
                        }
                    }
                    default -> {
                        if (!files.isEmpty()) {
                            int x = r.nextInt(files.size());
                            CarriedDesigns.put(dir.resolve(pc[to.get(x)]), files.get(x), true);
                            if (r.nextBoolean()) {
                                s[to.get(x)].all(cfg);
                            } else {
                                s[to.get(x)] = new ExportStore(dir.resolve(pc[to.get(x)]));     // JCrawl was closed meanwhile
                            }
                        }
                    }
                }
            }
            for (int k = 0; k < 2; k++) {
                carry(pc[0], pc[1]);
                s[1].all(cfg);
                carry(pc[1], pc[0]);
                s[0].all(cfg);
            }
            for (int me = 0; me < 2; me++) {
                Set<Integer> there = new HashSet<>();
                s[me].all(cfg).forEach(k -> {
                    Integer w = number(k.spec());
                    if (w != null) {
                        there.add(w);
                    }
                });
                for (int x = 1; x <= n; x++) {
                    int y = x;
                    boolean over = there.stream().anyMatch(w -> before.getOrDefault(w, Set.of()).contains(y));
                    assertTrue(there.contains(x) || over || before.values().stream().anyMatch(b -> b.contains(y)), "number " + x + " is lost, seed " + seed + ", computer " + me + ": " + there);
                }
            }
        }
    }

    private static Integer number(ExportSpec s) {
        String t = s.sheets().get(0).vi();
        return t.startsWith("Bản ") ? Integer.valueOf(t.substring(4)) : null;
    }
}
