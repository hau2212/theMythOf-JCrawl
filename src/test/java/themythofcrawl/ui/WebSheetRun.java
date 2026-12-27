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
    /** V_16.20: with a round, findings, lines to push: something for every kind of file. */
    private final ServerWorld whole;

    /** @param rows 0 = the small project with questions and pictures; -1 = the one with something for every file */
    WebSheetRun(Path dir, int rows, int accounts) throws Exception {
        small = rows == 0 ? new ExportDeskWorld(dir) : null;
        large = rows > 0 ? new ListWorld().large(dir, rows, accounts) : null;
        whole = rows < 0 ? V1620ExportSameTest.world(dir) : null;
        ui = small != null ? small.ui : large != null ? large.t.ui : whole.t.ui;
        if (whole != null) {
            V1620MasterWorkbookTest.queue(whole);
            for (int i = 0; i < 3; i++) {
                var g = ui.engine.groups().get(i);
                var q = themythofcrawl.model.QaItem.create(i == 2 ? themythofcrawl.model.QaItem.Kind.INFO : themythofcrawl.model.QaItem.Kind.QA, "Câu hỏi thử số " + (i + 1) + "?", List.of(), "A", "An");
                act(() -> ui.engine.putQa(g, q));
            }
            act(() -> ui.selectTab(ui.listPage.panel));
            for (int i = 0; i < 20 && ui.listPage.asShown() == null; i++) {
                act(ui.listPage::read);                    // the project itself is read first
                whole.idle();
            }
        }
        if (small == null) {
            act(ui.exportPage::reload);
        }
    }

    private long asked;
    private volatile String say = "no";
    private volatile Runnable open;

    private ListWorld world() {
        return large == null ? small.w : large;
    }

    private void act(Runnable r) throws Exception {
        if (whole != null) {
            whole.act(r);
        } else {
            world().act(r);
        }
    }

    /** @param design "" = the pages of the app, else the table of that file */
    String url(String design) throws Exception {
        return ui.web.ensureStarted() + (design.isEmpty() ? "" : "&bang=" + design);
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
            case "news" -> {
                // the file is made as it is, then one cell of it is another one: what is new is shown from now on
                var s = ListWorld.get(() -> ui.exportPage.designs.state(a[1]));
                var made = ExportFiles.write(ui.project, ui.project.store(), s, ui.project.buildNow(), ExportFiles.extra(ui.project.store(), ui.project.sync(), List.of(), ListWorld.get(() -> new HereSheets(ui))),
                        ExportFiles.Target.USUAL);
                act(() -> ui.exportPage.designs.made(s, made));
                act(() -> ui.web.sheets.get(a[1]).draft.look(x -> x.news(true)));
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
            case "shot" -> {
                // a question with a picture as large as a screen, with somebody's data in it
                var g = small.api("GET", "/api/v1/cart");
                String name = ui.engine.addQaImage(g, screen());
                var q = themythofcrawl.model.QaItem.create(themythofcrawl.model.QaItem.Kind.QA, a[1], List.of(), "A", "An")
                        .withImages(List.of(new themythofcrawl.model.QaItem.QaImage(name, themythofcrawl.model.QaItem.QaImage.Role.STEP, 1, "Hồ sơ người dùng", "", "")));
                world().act(() -> ui.engine.putQa(g, q));
                world().read();
                return q.id() + "/" + name;
            }
            case "looks" -> {
                return Json.write(new java.util.TreeMap<>(ui.project.store().looks().entrySet().stream().collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, e -> e.getValue().toMap()))));
            }
            case "cover" -> {
                // somebody else covers something in it, in Burp or on another computer
                var l = themythofcrawl.project.PictureLook.of(Json.parseObject(a[3]));
                world().act(() -> ui.project.edit(List.of(themythofcrawl.project.SyncRecord.of(themythofcrawl.project.PictureLook.id(a[1], a[2]), "", "", l.toMap(), "Bình")), "Sửa ảnh gửi khách"));
                world().idle();
            }
            case "pictures" -> {
                // the sizes of the pictures in the file that was just made, and the colours at some points of the first with that size
                List<Object> l = new ArrayList<>();
                try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(newest().toFile())) {
                    for (var e : z.stream().filter(e -> e.getName().startsWith("xl/media/")).sorted(java.util.Comparator.comparing(java.util.zip.ZipEntry::getName)).toList()) {
                        var i = javax.imageio.ImageIO.read(z.getInputStream(e));
                        List<Object> one = new ArrayList<>(List.of((long) i.getWidth(), (long) i.getHeight()));
                        for (int k = 1; k + 1 < a.length; k += 2) {
                            int x = Integer.parseInt(a[k]), y = Integer.parseInt(a[k + 1]);
                            one.add(x < i.getWidth() && y < i.getHeight() ? String.format("%06x", i.getRGB(x, y) & 0xFFFFFF) : "-");
                        }
                        l.add(one);
                    }
                }
                return Json.write(l);
            }
            case "hold" -> {
                // the Proxy stops a request
                String raw = a[1] + " " + a[2] + " HTTP/1.1\r\nHost: shop.example.test\r\nAuthorization: Bearer synthetic.jwt.value\r\n\r\n{\"id\":1}";
                return "" + ui.engine.proxyQueue().enqueue(new themythofcrawl.model.Service("shop.example.test", 443, true), a[1], a[2], "https://shop.example.test" + a[2], "Cửa hàng > Giỏ hàng", "Chặn mọi " + a[1], null,
                        raw.getBytes(StandardCharsets.UTF_8)).id();
            }
            case "ask" -> {
                // "Tự đẩy" does not know what to do with a request
                byte[] rq = (a[1] + " " + a[2] + " HTTP/1.1\r\nHost: shop.example.test\r\n\r\n").getBytes(StandardCharsets.UTF_8), rs = "HTTP/1.1 200 OK\r\n\r\n{}".getBytes(StandardCharsets.UTF_8);
                long no = ++asked;
                act(() -> ui.autoPush.askAgain(List.of(new AutoPushService.Pending(1000 + no, System.currentTimeMillis(), new themythofcrawl.model.Service("shop.example.test", 443, true), rq, rs, a[1], a[2], 200,
                        "không có trong file chuẩn", a[1] + " shop.example.test:443" + a[2])), false));
            }
            case "cap" -> {
                ListWorld.cap(ui.engine, a[1], a[2], a[3], 200);
                ui.engine.awaitCaptures();
            }
            case "got" -> {
                // what a role ("" = the crawl) sent and got for one API: gid, role, status, body ("#n" = a list of n people), a header more
                var g = ui.engine.group(Integer.parseInt(a[1]));
                String body = a[4].startsWith("#") ? people(Integer.parseInt(a[4].substring(1)), a[2]) : a[4], more = a.length > 5 ? a[5] + "\r\n" : "";
                var rq = themythofcrawl.model.Blob.of((g.method() + " " + g.path() + " HTTP/1.1\r\nHost: shop.example.test\r\nAuthorization: Bearer synthetic.jwt." + a[2] + "\r\n" + more + "\r\n").getBytes(StandardCharsets.UTF_8));
                var rs = themythofcrawl.model.Blob.of(("HTTP/1.1 " + a[3] + " X\r\nContent-Type: application/json\r\nSet-Cookie: sid=synthetic" + a[2] + "\r\n\r\n" + body).getBytes(StandardCharsets.UTF_8));
                if (a[2].isEmpty()) {
                    g.setOriginal(rq, rs);
                    g.setOrigMeta(Integer.valueOf(a[3]), body.length());
                } else {
                    var r = g.results().stream().filter(x -> x.roleKey().equals(a[2])).findFirst().orElseThrow();
                    r.setStatus(Integer.valueOf(a[3]));
                    r.setSentRequest(rq);
                    r.setResponse(rs);
                    r.setLength(body.length());
                    r.setElapsedMs(84L);
                    r.setState(themythofcrawl.model.ResultState.DONE);
                }
                act(() -> { });
            }
            case "marks" -> {
                var g = ui.engine.group(Integer.parseInt(a[1]));
                Map<String, Object> o = new java.util.TreeMap<>();
                o.put("bugs", g.bugs().stream().map(b -> (Object) (b.type() + "|" + b.severity() + "|" + b.status() + "|" + b.role() + "|" + b.note())).toList());
                o.put("asked", g.qa().stream().map(q -> (Object) q.question()).toList());
                return Json.write(o);
            }
            case "says" -> {
                // what is answered from now on when Burp asks before it writes to the server: yes, no, or nothing ("open")
                say = a[1];
                ui.web.reads.names.asker = (title, what, at, wants, back, closed) -> {
                    asked++;
                    Runnable then = () -> {
                        closed.run();
                        if (say.equals("yes")) {
                            ServerEditor.write(ui, what, at, wants, back);
                        }
                    };
                    if (say.equals("open")) {
                        open = then;
                    } else {
                        then.run();
                    }
                    return true;
                };
            }
            case "answer" -> {
                say = a[1];
                act(open);
            }
            case "asked" -> {
                return "" + asked;
            }
            case "slow" -> {
                int ms = Integer.parseInt(a[1]);
                act(() -> ui.tracking.writes.gapMs = ms);
            }
            case "server" -> {
                // somebody names a line: id, name; then the round is read again
                whole.t.line(a[1]).put("name", a[2]);
                whole.fetch();
            }
            case "faster" -> {
                // somebody names it at the moment JCrawl is about to write it
                whole.t.meanwhile = c -> {
                    if (c.equals("GET 3/path/" + a[1] + "/")) {
                        whole.t.line(a[1]).put("name", a[2]);
                    }
                };
            }
            case "many" -> whole.large(Integer.parseInt(a[1]));
            case "names" -> {
                Map<String, Object> o = new java.util.TreeMap<>();
                whole.t.rounds.get("3").forEach(l -> o.put(String.valueOf(l.get("id")), l.get("name")));
                return Json.write(o);
            }
            case "writes" -> {
                return "" + whole.t.writes();
            }
            case "now" -> {
                // what the extension itself says at this moment
                act(() -> ui.inbox.recount(true));
                return Json.write(ListWorld.get(() -> {
                    var m = themythofcrawl.core.AccessMatrix.look(ui.engine, ui.engine.groups());
                    Map<String, Object> o = new java.util.TreeMap<>();
                    o.put("api", (long) ui.engine.groups().size());
                    o.put("matrix", (long) m.findings().size());
                    o.put("total", themythofcrawl.core.AccessLook.total(m));
                    o.put("inbox", (long) ui.inbox.total());
                    o.put("bugs", ui.engine.bugRows().stream().filter(r -> r.bug().status().open()).count());
                    o.put("held", (long) ui.engine.proxyQueue().pendingCount());
                    o.put("push", (long) ui.autoPush.pending().size());
                    o.put("capture", ui.engine.config().captureEnabled);
                    o.put("roles", (long) ui.engine.roles().count());
                    o.put("never", (long) ui.autoPush.always(false).size());
                    o.put("tab", ui.shell == null ? "" : String.valueOf(ui.tabs.getTitleAt(ui.tabs.getSelectedIndex())));
                    return o;
                }));
            }
            case "leave" -> world().act(() -> ui.web.sheets.leave());
            case "stop" -> ui.web.stop();
            default -> throw new IOException("? " + a[0]);
        }
        return "ok";
    }

    /** Made-up people; another role sees the same ones with a few fields of its own. */
    static String people(int n, String role) {
        StringBuilder sb = new StringBuilder("{\"total\":" + n + ",\"items\":[");
        int own = Math.abs(role.hashCode() % 7);
        for (int i = 0; i < n; i++) {
            sb.append(i == 0 ? "" : ",").append("{\"id\":").append(1000 + i).append(",\"fullName\":\"Người dùng mẫu ").append(i).append("\",\"phone\":\"09").append(10_000_000 + i * 37 + (i % 40 == 0 ? own : 0))
                    .append("\",\"address\":\"").append(i).append(" Đường Mẫu, Quận ").append(1 + i % 12).append("\",\"role\":\"").append(i % 25 == own ? role : "USER").append("\",\"token\":\"synthetic-").append(i).append("\"}");
        }
        return sb.append("]}").toString();
    }

    /** Somebody's profile as a site shows it; made up. */
    static byte[] screen() {
        var i = new java.awt.image.BufferedImage(1440, 900, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var g = i.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, 1440, 900);
        g.setColor(new java.awt.Color(0x0F766E));
        g.fillRect(0, 0, 1440, 76);
        g.setColor(java.awt.Color.WHITE);
        g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 24));
        g.drawString("Cửa hàng mẫu", 60, 47);
        g.setColor(new java.awt.Color(0x1F2937));
        g.drawString("Hồ sơ người dùng", 60, 150);
        g.setFont(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 20));
        String[][] l = {{"Họ tên", "Trần Thị Mẫu"}, {"Điện thoại", "0900 000 001"}, {"Email", "mau@example.com"}, {"Địa chỉ", "12 đường Ví Dụ, phường Mẫu"}, {"Hạng", "Vàng"}};
        for (int k = 0; k < l.length; k++) {
            g.setColor(new java.awt.Color(0x64748B));
            g.drawString(l[k][0], 60, 220 + 56 * k);
            g.setColor(new java.awt.Color(0x111827));
            g.drawString(l[k][1], 300, 220 + 56 * k);
        }
        g.dispose();
        return themythofcrawl.project.PictureBytes.png(i);
    }

    /** The file that was exported last. "File tổng" is none: JCrawl writes it again by itself, at any moment. */
    Path newest() throws Exception {
        try (var l = Files.walk(ui.project.store().dir())) {
            return l.filter(f -> f.toString().endsWith(".xlsx") && !f.toString().contains("goc") && !f.equals(ui.project.store().mirrorFile())).max(java.util.Comparator.comparingLong(f -> f.toFile().lastModified())).orElseThrow();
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
        for (AutoCloseable c : new AutoCloseable[] {small, large, whole}) {
            if (c != null) {
                c.close();
            }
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
