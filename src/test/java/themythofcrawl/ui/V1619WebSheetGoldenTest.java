package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.Json;
import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportStore;

/** V_16.19: what the table on the web shows is what is in the file, whatever was done before in whatever order. */
class V1619WebSheetGoldenTest {
    @TempDir
    Path dir;

    /** The file is made, and every sheet of it is compared with the page. */
    static void all(WebPage p) throws Exception {
        assertEquals("", p.now.get("why"));
        List<WebPage> seen = new ArrayList<>();
        for (Object o : Json.list(p.now, "tabs")) {
            Map<String, Object> t = WebPage.wire(o);
            p.ok("tab", "sheet", t.get("sheet"), "nth", t.get("nth"), "name", t.get("name"));
            seen.add(p.copy());
        }
        p.ok("export");
        assertEquals("done", Json.obj(p.now, "job").get("state"), "" + p.now.get("job"));
        var f = p.file(0);
        assertNotNull(f);
        assertTrue(Files.isRegularFile(f.file()));
        assertEquals(Json.list(Json.obj(p.now, "job"), "files").get(0), f.name());
        assertNull(p.file(Json.list(Json.obj(p.now, "job"), "files").size()));
        assertNull(p.file(-1));
        for (int i = 0; i < seen.size(); i++) {
            seen.get(i).agrees(f.file(), i);
        }
    }

    @Test
    void anythingInAnyOrderAndTheFileIsStillWhatThePageShows() throws Exception {
        for (int seed = Integer.getInteger("from", 0), n = seed + Integer.getInteger("seeds", 4); seed < n; seed++) {
            Path at = Files.createDirectories(dir.resolve("s" + seed));
            Random r = new Random(1619 + seed);
            try (ExportDeskWorld x = new ExportDeskWorld(at)) {
                String design = List.of(ExportSpec.TEAM, ExportSpec.ASK, ExportSpec.REPORT, ExportSpec.TEAM_ASK).get(seed % 4);
                WebPage p = new WebPage(x.ui, design).settle();
                List<String> log = new ArrayList<>(List.of("seed " + seed + ", " + design));
                try {
                    for (int i = 0; i < Integer.getInteger("steps", 30); i++) {
                        log.add(step(p, r));
                        if (r.nextInt(3) == 0) {
                            p.same();
                        }
                    }
                    p.same();
                    x.settle(x.ui.exportPage.form.desk);
                    ExportDraft.State now = ListWorld.get(() -> x.ui.exportPage.designs.state(p.design));
                    ExportStore.Kept disk = new ExportStore(x.ui.project.store().dir()).all(x.ui.project.config()).stream().filter(k -> k.spec().id().equals(p.design)).findFirst().orElseThrow();
                    assertEquals(now, new ExportDraft.State(disk.spec(), disk.edits()), "what is kept on the disk");
                    p.run("allow", "marks", Json.list(p.now, "bad").stream().map(b -> WebPage.wire(b).get("mark")).toList());
                    p.settle();
                    if (!"".equals(p.now.get("why"))) {
                        continue;                                              // nothing left to be in it: that is said, too
                    }
                    all(p);
                } catch (AssertionError | RuntimeException e) {
                    throw new AssertionError(String.join("\n", log) + "\n" + e.getMessage(), e);
                }
            }
        }
    }

    private static final List<String> SAID = List.of("", "=1+1", "+84", "-5", "@tên", " có khoảng trắng ", "hai\ndòng", "<b>&\"'", "123", "Đường dẫn", "\u0001lạ", "x".repeat(400), "1e5", "00123", "😀 chữ");

    private static <T> T any(Random r, List<T> l) {
        return l.get(r.nextInt(l.size()));
    }

    private static List<String> some(Random r, List<String> l) {
        int from = r.nextInt(l.size());
        return l.subList(from, Math.min(l.size(), from + 1 + r.nextInt(5)));
    }

    private static String step(WebPage p, Random r) throws Exception {
        p.settle();
        List<String> cols = p.ids(), open = cols.stream().filter(c -> Boolean.TRUE.equals(p.cols().get(cols.indexOf(c)).get("can"))).toList();
        List<Map<String, Object>> design = Json.list(p.now, "cols").stream().map(WebPage::wire).filter(c -> c.containsKey("id")).toList();
        if (!Json.bool(p.table, "open", false) || p.order.isEmpty() || design.isEmpty() || open.isEmpty()) {
            Map<String, Object> t = WebPage.wire(any(r, Json.list(p.now, "tabs")));
            return "tab " + t.get("name") + p.run("tab", "sheet", t.get("sheet"), "nth", t.get("nth"), "name", t.get("name"));
        }
        String col = String.valueOf(any(r, design).get("id")), sheet = String.valueOf(Json.obj(p.now, "tab").get("sheet"));
        switch (r.nextInt(20)) {
            case 0, 1, 2 -> {
                List<Object> l = new ArrayList<>();
                for (String row : some(r, p.order)) {
                    for (String c : some(r, open)) {
                        l.add(List.of(row, c, any(r, SAID)));
                    }
                }
                return "cells " + l + p.run("cells", "cells", l);
            }
            case 3 -> {
                return "paste more " + p.run("cells", "add", 2, "cells", List.of(List.of("+0", any(r, open), any(r, SAID)), List.of("+1", any(r, open), any(r, SAID))));
            }
            case 4, 5 -> {
                List<String> rows = some(r, p.order), c = some(r, cols);
                return "look " + rows + c + (r.nextBoolean() ? p.run("look", "rows", rows, "cols", c, "tone", any(r, List.of("", "ok", "warn", "bad", "blue")))
                        : p.run("look", "rows", rows, "cols", c, r.nextBoolean() ? "bold" : "wrap", r.nextBoolean()));
            }
            case 6 -> {
                return "clear " + p.run(r.nextBoolean() ? "clear" : "original", "rows", some(r, p.order), "cols", some(r, cols));
            }
            case 7 -> {
                return "drop " + p.run("drop", "rows", some(r, p.order), "out", r.nextInt(3) > 0);
            }
            case 8 -> {
                return "add " + p.run("add", "n", 1 + r.nextInt(3), r.nextBoolean() ? "after" : "before", any(r, p.order));
            }
            case 9 -> {
                List<String> rows = some(r, p.order);
                String before = r.nextInt(4) == 0 ? "" : any(r, p.order);
                return "move " + rows + " before " + before + p.run("move", "rows", rows, "before", before);
            }
            case 10 -> {
                List<String> l = new ArrayList<>(p.order);
                java.util.Collections.shuffle(l, r);
                return "order " + p.run("order", "rows", l);
            }
            case 11 -> {
                boolean on = r.nextInt(3) > 0;
                return "col " + col + on + p.run("col", "c", col, "on", on, "sure", r.nextBoolean());
            }
            case 12 -> {
                return "col-move " + col + p.run("col-move", "c", col, "before", any(r, design).get("id"));
            }
            case 13 -> {
                return "col-width " + col + p.run("col-width", "c", col, "w", r.nextInt(80));
            }
            case 14 -> {
                return "col-name " + col + p.run("col-name", "c", col, "name", any(r, List.of("", "Tên khác", "<&>", "Path")));
            }
            case 15 -> {
                return "col-add " + p.run("col-add", "name", "Cột " + r.nextInt(100), "text", any(r, SAID), "c", r.nextBoolean() ? col : "");
            }
            case 16 -> {
                return "freeze " + col + p.run("freeze", "c", r.nextInt(3) == 0 ? "" : col);
            }
            case 17 -> {
                return "sheet " + (r.nextBoolean() ? p.run("sheet", "sheet", sheet, "name", any(r, List.of("Sheet của tôi", "a/b:c", "", "x".repeat(40)))) : p.run("lang", "lang", any(r, List.of("vi", "en"))));
            }
            case 18 -> {
                Map<String, Object> t = WebPage.wire(any(r, Json.list(p.now, "tabs")));
                return "tab " + t.get("name") + p.run("tab", "sheet", t.get("sheet"), "nth", t.get("nth"), "name", t.get("name"));
            }
            default -> {
                return r.nextInt(3) > 0 ? "undo " + p.run("undo") : "redo " + p.run("redo");
            }
        }
    }
}
