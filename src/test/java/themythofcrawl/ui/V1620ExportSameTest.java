package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.core.AccessMatrix;
import themythofcrawl.excel.TargetList;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportStore;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectWorkbook;

/** V_16.20: a file nobody changed anything about is, cell by cell, the one V_16.19 made. */
class V1620ExportSameTest {
    @TempDir
    Path dir;

    /** A shop with a round, a standard file, results of roles, findings, moved and deleted APIs. */
    static ServerWorld world(Path dir) throws Exception {
        ServerWorld w = new ServerWorld().open(dir);
        Engine e = w.t.engine;
        List<List<Object>> rows = new ArrayList<>();
        rows.add(List.of("STT", "METHOD", "PATH", "VỊ TRÍ"));
        rows.add(List.of(1, "GET", "/api/v1/cart", "Giỏ hàng"));
        rows.add(List.of(2, "GET, POST", "/api/v1/payments/cards", ""));
        rows.add(List.of(3, "DELETE", "/api/v1/orders/{id}", ""));
        rows.add(List.of("4a", "GET", "/api/v1/users/{id}", ""));
        rows.add(List.of(5, "GET", "/api/v1/product", ""));
        TargetList tl = TargetList.fromRows(rows, "danh-sach.xlsx", "API");
        FakeTracking.edt(() -> e.setTargets(tl));
        ListWorld.cap(e, ListWorld.CART, "GET", "/api/v1/cart", 200);
        e.awaitCaptures();
        List<ApiGroup> gs = e.groups();
        for (int i = 0; i < gs.size(); i++) {
            ApiGroup g = gs.get(i);
            var first = g.results().get(0).responseBlob();
            byte[] same = first != null ? first.bytes() : "HTTP/1.1 200 OK\r\n\r\n{}".getBytes();
            int no = i;
            FakeTracking.edt(() -> {
                g.addSeenBy(g.results().get(1 + no % (g.results().size() - 1)).roleKey());
                for (int r = 1; r < g.results().size(); r++) {
                    var x = g.results().get(r);
                    int how = (no + r) % 5;
                    x.setState(how == 4 ? themythofcrawl.model.ResultState.ERROR : themythofcrawl.model.ResultState.DONE);
                    x.setStatus(how == 1 ? 403 : how == 2 ? 302 : 200);
                    x.setElapsedMs(20L + no);
                    byte[] back = how == 0 ? same : (how == 1 ? "HTTP/1.1 403 Forbidden\r\n\r\nno" : how == 2 ? "HTTP/1.1 302 Found\r\nLocation: /\r\n\r\n" : "HTTP/1.1 200 OK\r\n\r\nsomething else").getBytes();
                    x.setLength(back.length);
                    x.setResponse(themythofcrawl.model.Blob.of(back));
                }
            });
            if (i % 4 == 0) {
                e.putBug(g, new BugMark("b" + i, BugMark.Type.values()[i % BugMark.Type.values().length], BugMark.Severity.values()[i % 5], BugMark.Status.values()[i % 5], "Nhân viên", "ghi chú " + i, "An",
                        1_766_000_000_000L + i * 60_000L));
            }
        }
        FakeTracking.edt(() -> {
            e.removeSmart(List.of(gs.get(1)), "");
            w.t.ui.tick(true);
        });
        e.flush();
        w.fetch();
        return w;
    }

    static List<ProjectWorkbook.Table> tables(MainPanel ui, String design, String lang) throws Exception {
        ExportDraft.State s = ListWorld.get(() -> ui.exportPage.designs.state(design));
        HereSheets here = ListWorld.get(() -> new HereSheets(ui));
        ProjectData none = ProjectData.build(new ProjectConfig(), List.of(), java.util.Map.of(), "");
        return ExportRunner.make(none, s.spec().lang(lang), ExportEdits.NONE, ExportRunner.Extra.NONE.here(here), true).tables();
    }

    private static String said(Object o) {
        return switch (o) {
            case null -> "";
            case Xlsx.StyledCell s -> said(s.value());
            case Xlsx.Formula f -> "=" + f.expr() + " " + f.cached();
            case String s when s.isEmpty() -> "";
            case Number n -> "#" + n;
            default -> "'" + o;
        };
    }

    private static void same(List<Xlsx.OutSheet> old, List<ProjectWorkbook.Table> now) {
        assertEquals(old.stream().map(Xlsx.OutSheet::name).toList(), now.stream().map(ProjectWorkbook.Table::name).toList());
        for (int i = 0; i < old.size(); i++) {
            Xlsx.OutSheet a = old.get(i);
            ProjectWorkbook.Table b = now.get(i);
            assertEquals(a.header(), b.header(), a.name());
            assertEquals(Arrays.toString(a.widths()), Arrays.toString(b.widths()), a.name());
            assertEquals(a.rows().size(), b.rows().size(), a.name());
            for (int r = 0; r < a.rows().size(); r++) {
                List<String> x = a.rows().get(r).stream().map(V1620ExportSameTest::said).toList(), y = b.rows().get(r).stream().map(V1620ExportSameTest::said).toList();
                assertEquals(x, y, a.name() + " row " + (r + 1));
            }
        }
    }

    @Test
    void everyFileIsAsItWas() throws Exception {
        try (ServerWorld w = world(dir)) {
            Engine e = w.t.engine;
            MainPanel ui = w.t.ui;
            List<ApiGroup> all = new ArrayList<>(e.groups());
            all.addAll(e.hiddenGroups());
            List<Xlsx.OutSheet> old = FilesAsTheyWere.sheets(all, e.targets(), e.config().copyFormat, e.config().excelPositionCopyFormat, g -> e.copyLabel(g, false), e.hits(), e.book(), e.numbers()::of);
            assertEquals(7, old.size(), "the world has something for every sheet");
            old.forEach(s -> assertTrue(!s.rows().isEmpty(), s.name()));
            same(old, tables(ui, ExportSpec.FILES, "vi"));

            assertTrue(e.bugRows().size() > 3);
            same(FilesAsTheyWere.bugs(e), tables(ui, ExportSpec.BUGS, "vi"));

            AccessMatrix m = ListWorld.get(() -> e.accessMatrix(e.groups()));
            assertTrue(m.findings().size() > 1 && m.roles().size() > 1, m.findings().size() + " findings");
            same(FilesAsTheyWere.access(m), tables(ui, ExportSpec.ACCESS, "vi"));

            Path f = dir.resolve("round.xlsx");
            java.nio.file.Files.write(f, RoundAsItWas.build(ui.tracking.config(), ui.tracking.items(), ui.tracking.result(), ui.tracking.changes(), e));
            List<ProjectWorkbook.Table> now = tables(ui, ExportSpec.ROUND, "vi");
            assertEquals(12, now.size());
            Path g = dir.resolve("round-now.xlsx");
            java.nio.file.Files.write(g, ProjectWorkbook.xlsx(now));
            assertEquals(Xlsx.sheetNames(f), Xlsx.sheetNames(g));
            for (int i = 0; i < 12; i++) {
                assertEquals(Xlsx.read(f, i).rows().toString().replaceAll("\\d\\d:\\d\\d(?=[,\\]])", ""), Xlsx.read(g, i).rows().toString().replaceAll("\\d\\d:\\d\\d(?=[,\\]])", ""), Xlsx.sheetNames(f).get(i));
                assertEquals(formulas(f, i), formulas(g, i), Xlsx.sheetNames(f).get(i));
            }
        }
    }

    private static List<String> formulas(Path f, int sheet) throws Exception {
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(f.toFile())) {
            String x = new String(z.getInputStream(z.getEntry("xl/worksheets/sheet" + (sheet + 1) + ".xml")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            return java.util.regex.Pattern.compile("<f>(.*?)</f>").matcher(x).results().map(r -> r.group(1)).toList();
        }
    }

    /** The table of the page: its rows, its columns, their order. */
    @Test
    void theListIsAsOnThePage() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            for (var view : themythofcrawl.project.ApiList.View.values()) {
                w.act(() -> w.page().view(view));
                List<ProjectWorkbook.Table> now = tables(w.t.ui, ExportSpec.LISTED, "vi");
                ListPage.Shown p = ListWorld.get(() -> w.page().asShown());
                assertEquals(1, now.size());
                assertEquals(p.cols().stream().map(c -> ListCells.header(c, p.facts().data, view)).toList(), now.get(0).header(), "" + view);
                assertEquals(p.rows().size(), now.get(0).rows().size(), "" + view);
                for (int i = 0; i < p.rows().size(); i++) {
                    assertEquals(ListPage.cells(p.facts(), p.rows().get(i), p.cols(), p.facts().data.letters(), themythofcrawl.export.Labels.VI).stream().map(V1620ExportSameTest::said).toList(),
                            now.get(0).rows().get(i).stream().map(V1620ExportSameTest::said).toList(), view + " row " + i);
                }
            }
        }
    }

    /** Without a project on disk a file is made of the same design. */
    @Test
    void theDesignsAreThereFromTheStart() {
        for (ExportSpec s : ExportSpec.ofThisComputer()) {
            assertEquals(s, ExportStore.usual(s.id(), new ProjectConfig()));
            assertEquals(s, ExportSpec.fromMap(themythofcrawl.core.Json.parseObject(themythofcrawl.core.Json.write(s.toMap()))), s.id());
            assertEquals(!List.of(ExportSpec.ALL, ExportSpec.DAY).contains(s.id()), s.ofMemory(), s.id());
            assertEquals(s.id(), ExportFiles.nearest(s.named("x", "của tôi")));
        }
    }
}
