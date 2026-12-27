package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportOut;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportStore;
import themythofcrawl.export.Labels;

/** V_16.18 A6: what was looked at and changed before is what the next file starts from, and a large project with real paths. */
class V1618ReviewExportTest {
    @Test
    void theNextFileStartsWhereTheLastOneWasLeft(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ProjectConfig cfg = w.store.config();
        ExportStore st = new ExportStore(w.store.dir());
        ExportDraft d = new ExportDraft(st.get(ExportSpec.ASK, cfg).spec(), st.get(ExportSpec.ASK, cfg).edits());
        String own = d.addRow("qa");
        d.edit(e -> e.cell(own, Columns.Q_QUESTION, "", "Khi nào có bản mới?").cell("qa-0000000001", Columns.Q_QUESTION, "User thường xem được user khác?\nCó đúng thiết kế không?", "Xem được user khác, đúng không?")
                .cell("qa-0000000001", ExportRunner.in(Labels.EN, Columns.Q_QUESTION), "Can a normal user read another user?", "Is this by design?")
                .drop(List.of("qa-0000000004")));
        d.look(s -> s.lang("en").sheet("qa", x -> x.col(x.col(Columns.Q_DUE).on(true))));
        ExportOut.Out first = ExportOut.write(w.store, w.data, d.spec(), d.edits(), ExportRunner.Extra.NONE, "a.xlsx", null, false, "An");
        st.put(d.spec(), d.edits(), true, cfg);

        ExportStore.Kept k = new ExportStore(w.store.dir()).get(ExportSpec.ASK, cfg);
        ExportOut.Out second = ExportOut.write(w.store, w.data, k.spec(), k.edits(), ExportRunner.Extra.NONE, "a.xlsx", null, false, "An");
        assertEquals(cells(first.file()), cells(second.file()));
        String all = cells(second.file()).toString();
        assertTrue(all.contains("Khi nào có bản mới?") && all.contains("Is this by design?") && all.contains("Due"), all);
        ExportOut.Out third = ExportOut.write(w.store, w.data, k.spec().lang("vi"), k.edits(), ExportRunner.Extra.NONE, "a.xlsx", null, false, "An");
        assertTrue(cells(third.file()).toString().contains("Xem được user khác, đúng không?"), "each language has its own words");
        assertFalse(all.contains("=1+1 có phải công thức không?"));
        assertEquals(List.of("vong-1", "vong-2"), List.of(first.round().dir().getFileName().toString().substring(0, 6), second.round().dir().getFileName().toString().substring(0, 6)));
        // the project itself says what it always said
        assertTrue(w.data.allQa().stream().anyMatch(q -> q.item().question().startsWith("User thường xem được")));
    }

    private static List<String> cells(Path f) throws Exception {
        List<String> l = new ArrayList<>();
        for (Xlsx.Sheet s : Xlsx.readAll(f)) {
            s.rows().forEach(r -> l.add(s.name() + "|" + r));
        }
        return l;
    }

    /** What is on the screen and what is in the file are the same words. */
    @Test
    void whatIsWrittenIsWhatWasShown(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        for (ExportSpec s : List.of(ExportSpec.ask(), ExportSpec.ask().lang("en"), ExportSpec.report(), ExportSpec.team(w.store.config()), ExportSpec.teamAsk())) {
            ExportRunner.Made shown = ExportRunner.make(w.data, s, ExportEdits.NONE, ExportRunner.Extra.NONE, false);
            List<Xlsx.Sheet> is = Xlsx.readAll(ExportOut.write(w.store, w.data, s, ExportEdits.NONE, ExportRunner.Extra.NONE, "x.xlsx", dir.resolve(s.id() + s.lang()), false, "An").file());
            assertEquals(shown.tables().stream().map(ProjectWorkbook.Table::name).toList(), is.stream().map(Xlsx.Sheet::name).toList());
            for (int i = 0; i < is.size(); i++) {
                ProjectWorkbook.Table t = shown.tables().get(i);
                int from = t.headerRow() ? 1 : 0;
                for (int r = 0; r < t.rows().size(); r++) {
                    List<Object> row = is.get(i).rows().size() > r + from ? is.get(i).rows().get(r + from) : List.of();
                    for (int c = 0; c < t.rows().get(r).size(); c++) {
                        Object v = t.rows().get(r).get(c);
                        if (v instanceof Xlsx.Formula || v instanceof Xlsx.StyledCell x && x.value() instanceof Xlsx.Formula) {
                            continue;
                        }
                        assertEquals(ExportRunner.text(v).strip(), c < row.size() ? ExportRunner.text(row.get(c)).strip() : "", s.id() + " " + t.name() + " " + r + "," + c);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ large
    /** Rows with the paths of real public APIs (CC0), a result by hand on every third one. */
    private static ProjectData large(ExportWorld w, int rows) throws Exception {
        List<String> paths = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(V1618ReviewExportTest.class.getResourceAsStream("/nhan_dien_that.tsv.gz")), StandardCharsets.UTF_8))) {
            r.lines().flatMap(l -> List.of(l.split("\t")).stream()).filter(x -> x.startsWith("/")).distinct().forEach(paths::add);
        }
        assertTrue(paths.size() > 1000);
        List<List<Object>> list = new ArrayList<>();
        list.add(List.of("STT", "PROTOCOL", "PATH", "VỊ TRÍ"));
        for (int i = 0; i < rows; i++) {
            list.add(List.of(String.valueOf(i + 1), i % 7 == 3 ? "POST" : "GET", (i < paths.size() ? "" : "/v" + i / paths.size()) + paths.get(i % paths.size()), "Nhóm " + i % 40));
        }
        List<ProjectData.LocalAccount> one = List.of(new ProjectData.LocalAccount("A", "Quản lý", w.store.dir(), null, List.of(),
                themythofcrawl.excel.TargetList.fromRows(list, "lon.xlsx", "S").loadedAt(ExportWorld.AT)));
        List<ProjectData.Row> all = ProjectData.build(w.store.config(), one, w.store.records(), "An").visibleRows();
        for (int i = 0; i < all.size(); i += 3) {
            w.store.mark(all.get(i).id, i % 2 == 0 ? "A" : "B", i % 5 == 0 ? AccStatus.DENIED : AccStatus.DONE, "", "An", "JCrawl");
        }
        return ProjectData.build(w.store.config(), one, w.store.records(), "An");
    }

    @Test
    @Speed
    void aLargeProjectIsQuick(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ProjectData d = large(w, 6000);
        ExportSpec s = ExportSpec.team(w.store.config());
        ExportEdits e = ExportEdits.NONE;
        List<String> ids = d.visibleRows().stream().map(r -> r.id).toList();
        assertTrue(ids.size() >= 5000, "rows: " + ids.size());
        for (int i = 0; i < ids.size(); i += 9) {
            e = e.cell(ids.get(i), Columns.NOTE, "", "ghi chú " + i);
        }
        e = e.drop(ids.subList(10, 400)).order("summary", ids.reversed());
        ExportRunner.look(d, s, e, ExportRunner.Extra.NONE, "summary");
        Map<String, Long> took = new LinkedHashMap<>();
        long t = System.nanoTime();
        ExportRunner.Look l = ExportRunner.look(d, s, e, ExportRunner.Extra.NONE, "summary");
        took.put("look", (System.nanoTime() - t) / 1_000_000);
        t = System.nanoTime();
        ExportRunner.Made m = ExportRunner.make(d, s, e, ExportRunner.Extra.NONE, false);
        took.put("make", (System.nanoTime() - t) / 1_000_000);
        t = System.nanoTime();
        ProjectWorkbook.xlsx(m.tables());
        took.put("xlsx", (System.nanoTime() - t) / 1_000_000);
        System.out.println("export of " + ids.size() + " rows, ms: " + took);
        assertEquals(ids.size(), l.keys().size());
        assertEquals(ids.size() - 390, m.size("summary").rows());
        assertTrue(took.get("look") < 3000 && took.get("make") < 8000 && took.get("xlsx") < 15000, took.toString());
    }
}
