package themythofcrawl.carry;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.carry.TwoMachines.Side;
import themythofcrawl.export.CarriedDesigns;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportSet;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportStore;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectStore;

/** V_16.20 (A4): the designs of files in the .jcrawl file, there and back. */
class V1620CarryDesignsTest {
    private final ProjectConfig cfg = new ProjectConfig();

    private static ExportSpec look(int n) {
        return ExportSpec.ask().sheet(ExportSpec.ask().sheets().get(0).id(), x -> x.named("Bản " + n, ""));
    }

    private static ExportStore store(Path ws) {
        return new ExportStore(ProjectStore.projectDirOf(ws));
    }

    @Test
    void designsGoThereAndComeBack(@TempDir Path tmp) throws Exception {
        try (Side p = new Side(tmp.resolve("cty/cha"), TwoMachines.PC)) {
            p.get("/api/a");
            store(p.dir).put(look(1), ExportEdits.NONE, false, cfg);
            Path cd = TwoMachines.carry(p, tmp, "con");
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                assertEquals(look(1), store(c.dir).get(ExportSpec.ASK, cfg).spec());
                Clones.Waiting w = Clones.all(c.dir, WsDoc.read(c.dir));
                assertTrue(w.nothing(), "it was only opened: " + w);
                assertNull(TwoMachines.giveBack(c, tmp, "khong", false));
                // at home only a design and a set are changed: that is something to give back
                store(c.dir).put(look(2), ExportEdits.NONE, false, cfg);
                store(c.dir).put(ExportSet.usual(ExportSet.WEEKLY).lang("vi"));
                w = Clones.all(c.dir, WsDoc.read(c.dir));
                assertTrue(w.files());
                assertFalse(w.nothing());
                assertEquals(0, w.apis().size());
                try (Pack.Opened b = TwoMachines.giveBack(c, tmp, "ve", false)) {
                    assertNotNull(b);
                    p.merge(b);
                }
                assertEquals(look(2), store(p.dir).get(ExportSpec.ASK, cfg).spec());
                assertTrue(store(p.dir).sets().contains(ExportSet.usual(ExportSet.WEEKLY).lang("vi")));
                assertNull(TwoMachines.giveBack(c, tmp, "khong2", false), "given back: nothing is left");
                assertEquals(1, p.e.groups().size());
                // both change it now
                store(c.dir).put(look(3), ExportEdits.NONE, false, cfg);
                store(p.dir).put(look(4), ExportEdits.NONE, false, cfg);
                c.get("/api/b");
                try (Pack.Opened b = TwoMachines.giveBack(c, tmp, "ve2", false)) {
                    p.merge(b);
                }
                ExportStore s = store(p.dir);
                assertEquals(look(4), s.get(ExportSpec.ASK, cfg).spec());
                assertTrue(s.all(cfg).stream().anyMatch(k -> k.own() && k.spec().sheets().equals(look(3).sheets())));
                assertEquals(new CarriedDesigns.Came(0, 1), s.came());
                assertEquals(2, p.e.groups().size());
            }
        }
    }

    @Test
    void withoutDesignsAnOlderJCrawlOpensIt(@TempDir Path tmp) throws Exception {
        try (Side p = new Side(tmp.resolve("cty/cha"), TwoMachines.PC)) {
            p.get("/api/a");
            store(p.dir).put(ExportSpec.ask(), ExportEdits.NONE, true, cfg);                     // a file was made, nothing was changed
            Path file = tmp.resolve("a" + Pack.EXT);
            p.e.whileStill(() -> Clones.export(file, TwoMachines.PASS, p.dir, TwoMachines.PC, new Clones.Options("", true, null)));
            try (Pack.Opened o = Pack.open(file, TwoMachines.PASS, tmp.resolve("mo"))) {
                assertFalse(Files.exists(o.dir().resolve(CarriedDesigns.FILE)));
            }
            store(p.dir).put(look(1), ExportEdits.NONE, false, cfg);
            Path again = tmp.resolve("b" + Pack.EXT);
            p.e.whileStill(() -> Clones.export(again, TwoMachines.PASS, p.dir, TwoMachines.PC, new Clones.Options("", true, null)));
            try (Pack.Opened o = Pack.open(again, TwoMachines.PASS, tmp.resolve("mo2"))) {
                assertTrue(Files.exists(o.dir().resolve(CarriedDesigns.FILE)));
                Path there = Clones.unpack(o, o.items().get(0), tmp.resolve("nguoi-khac"));
                assertEquals(look(1), store(there).get(ExportSpec.ASK, cfg).spec(), "a workspace for a colleague brings them along");
            }
        }
    }

    /** Another workspace of this computer is put into this one: its designs only where there are none. */
    @Test
    void anotherWorkspaceTakesNothingAway(@TempDir Path tmp) throws Exception {
        try (Side a = new Side(tmp.resolve("a/ws"), TwoMachines.PC); Side b = new Side(tmp.resolve("b/ws"), TwoMachines.PC)) {
            a.get("/api/a");
            b.get("/api/b");
            b.e.flush();
            store(a.dir).put(look(1), ExportEdits.NONE, false, cfg);
            store(b.dir).put(look(2), ExportEdits.NONE, false, cfg);
            ExportSpec own = store(b.dir).copy(ExportSpec.report(), "Của b");
            store(b.dir).put(own, ExportEdits.NONE, false, cfg);
            a.e.whileStill(() -> Clones.mergeOther(a.dir, new Clones.Source(b.dir, "b", TwoMachines.PC.id()), null, true, TwoMachines.PC, a.e.lineUp()), a::reopen);
            assertEquals(look(1), store(a.dir).get(ExportSpec.ASK, cfg).spec());
            assertEquals(own, store(a.dir).get(own.id(), cfg).spec());
            assertEquals(2, a.e.groups().size());
        }
    }
}
