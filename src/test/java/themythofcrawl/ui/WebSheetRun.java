package themythofcrawl.ui;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.Json;

/**
 * JCrawl with made-up data and its page in a browser: starts a script of {@code src/test/js} with the link of the page and
 * does in Burp what the script asks for ({@code @what tab arguments} on its output, one line back on its input).
 * By hand: {@code java -cp ... themythofcrawl.ui.WebSheetRun <script or "-"> [rows accounts]}.
 */
final class WebSheetRun implements AutoCloseable {
    final MainPanel ui;
    private final ExportDeskWorld small;
    private final ListWorld large;

    /** @param rows 0 = the small project with questions and pictures */
    WebSheetRun(Path dir, int rows, int accounts) throws Exception {
        small = rows > 0 ? null : new ExportDeskWorld(dir);
        large = rows > 0 ? new ListWorld().large(dir, rows, accounts) : null;
        ui = rows > 0 ? large.t.ui : small.ui;
        if (large != null) {
            large.act(ui.exportPage::reload);
        }
    }

    private ListWorld world() {
        return large == null ? small.w : large;
    }

    String url(String design) throws Exception {
        return ui.web.ensureStarted() + "&bang=" + design;
    }

    private String does(String[] a) throws Exception {
        switch (a[0]) {
            case "cell" -> {
                // somebody types into the same draft in Burp
                world().act(() -> ui.web.sheets.get(a[1]).draft.edit(e -> e.cell(a[2], a[3], e.cell(a[2], a[3]) == null ? a[4] : e.cell(a[2], a[3]).was(), a[5].replace("\\n", "\n"))));
            }
            case "note" -> {
                // the project itself changes
                world().act(() -> ui.project.note(a[1], a[2]));
                world().read();
            }
            case "same" -> {
                // the file that was just made is what the page shows
                WebPage p = new WebPage(ui, a[1]).settle();
                for (Object t : Json.list(p.now, "tabs")) {
                    Map<String, Object> m = WebPage.wire(t);
                    p.ok("tab", "sheet", m.get("sheet"), "nth", m.get("nth"), "name", m.get("name"));
                    p.agrees(newest(), Json.list(p.now, "tabs").indexOf(t));
                }
            }
            case "cells" -> {
                WebPage p = new WebPage(ui, a[1]).settle();
                List<Object> l = new ArrayList<>();
                p.order.forEach(r -> l.add(p.text(r, a[2])));
                return Json.write(l);
            }
            case "edits" -> {
                return Json.write(Map.of("n", ListWorld.get(() -> ui.exportPage.designs.state(a[1]).edits().cells().size())));
            }
            case "leave" -> world().act(() -> ui.web.sheets.leave());
            case "stop" -> ui.web.stop();
            default -> throw new IOException("? " + a[0]);
        }
        return "ok";
    }

    Path newest() throws Exception {
        try (var l = Files.walk(ui.project.store().dir())) {
            return l.filter(f -> f.toString().endsWith(".xlsx") && !f.toString().contains("goc")).max(java.util.Comparator.comparingLong(f -> f.toFile().lastModified())).orElseThrow();
        }
    }

    /** Node, which finds Playwright where it is installed for the whole machine. */
    static ProcessBuilder node(String... args) {
        List<String> c = new ArrayList<>(List.of("node"));
        c.addAll(List.of(args));
        ProcessBuilder b = new ProcessBuilder(c).redirectErrorStream(true);
        if (Files.isDirectory(Path.of("/opt/node22/lib/node_modules")) && System.getenv("NODE_PATH") == null) {
            b.environment().put("NODE_PATH", "/opt/node22/lib/node_modules");
        }
        return b;
    }

    /** @return the exit code of the script */
    int script(Path js, String design, PrintStream out, String... more) throws Exception {
        List<String> c = new ArrayList<>(List.of(js.toString(), url(design)));
        c.addAll(List.of(more));
        Process p = node(c.toArray(String[]::new)).start();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8)); var w = p.outputWriter(StandardCharsets.UTF_8)) {
            for (String l; (l = r.readLine()) != null;) {
                if (!l.startsWith("@")) {
                    out.println(l);
                    continue;
                }
                String a;
                try {
                    a = does(l.substring(1).split("\t", -1));
                } catch (Exception | AssertionError e) {
                    a = "!" + String.valueOf(e.getMessage()).replaceAll("\\s+", " ");
                }
                w.write(a + "\n");
                w.flush();
            }
        } finally {
            p.descendants().forEach(ProcessHandle::destroy);
            p.destroy();
        }
        return p.waitFor();
    }

    @Override
    public void close() throws Exception {
        if (small != null) {
            small.close();
        } else {
            large.close();
        }
    }

    public static void main(String[] args) {
        PrintStream out = new PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true, StandardCharsets.UTF_8);
        int code = 1;
        try (WebSheetRun x = new WebSheetRun(Files.createTempDirectory("tmoc-web"), args.length > 1 ? Integer.parseInt(args[1]) : 0, args.length > 2 ? Integer.parseInt(args[2]) : 3)) {
            String design = System.getProperty("design", themythofcrawl.export.ExportSpec.TEAM);
            if (args[0].equals("-")) {
                out.println(x.url(design));
                Thread.sleep(Long.MAX_VALUE);
            }
            code = x.script(Path.of(args[0]), design, out, System.getProperty("more", ""));
        } catch (Throwable e) {
            e.printStackTrace(out);
        }
        System.exit(code);                                        // the threads of JCrawl would keep it running
    }
}
