package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.Config;
import themythofcrawl.rolereq.RoleRules;
import themythofcrawl.excel.TargetList;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.QaItem;
import themythofcrawl.model.Service;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/** V_11.4: project list x accounts, marks, the project workbook (formulas, chart, Q&A pictures). */
public class V110ProjectTest {
    static final Service SVC = new Service("shop.test", 443, true);

    public static Engine engine() {
        Engine e = new Engine(new themythofcrawl.ui.V70MultiRoleTeamTest.Server(), Prefs.memory(), RoleRules.INSTANCE);
        Config c = e.config().copy();
        c.captureEnabled = true;
        c.autoSend = false;
        c.confirmNewApis = false;
        c.ignoreStatic = false;
        c.apiRegexEnabled = false;
        e.applyConfig(c);
        return e;
    }

    public static Engine.Message msg(String method, String path, int status) {
        String req = method + " " + path + " HTTP/1.1\r\nHost: shop.test\r\nAuthorization: Bearer T\r\n\r\n";
        return new Engine.Message(SVC, req.getBytes(StandardCharsets.ISO_8859_1),
                ("HTTP/1.1 " + status + " X\r\n\r\n{}").getBytes(StandardCharsets.ISO_8859_1), "https://shop.test" + path);
    }

    public static ApiGroup cap(Engine e, String method, String path, int status) {
        return e.process(msg(method, path, status), "Proxy", true, e.activeBranch().id());
    }

    public static byte[] png(int w, int h) throws Exception {
        java.awt.image.BufferedImage bi = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(bi, "png", bo);
        return bo.toByteArray();
    }

    /** A (admin) with an Excel list of 3 rows, B (staff) as a child workspace. Returns B's workspace dir. */
    public static Path family(Path dir) throws Exception {
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        Engine a = engine();
        FileStorage admin = ws.start("p", "Shop");
        a.open(admin);
        a.setTargets(TargetList.fromRows(List.of(List.of("STT", "PROTOCOL", "PATH", "VỊ TRÍ"),
                List.of("1", "GET", "/api/users/{id}", "Users"), List.of("2", "GET", "/api/admin/stats", "Admin"),
                List.of("3", "GET", "/api/orders", "Orders")), "chuan.xlsx", "S"));
        a.setDestination("Users");
        ApiGroup users = cap(a, "GET", "/api/users/15", 200);
        cap(a, "GET", "/api/admin/stats", 200);
        cap(a, "GET", "/api/profile", 200);
        String img = a.addQaImage(users, png(600, 400));
        String img2 = a.addQaImage(users, png(300, 200));
        QaItem q = QaItem.create(QaItem.Kind.QA, "User thường xem được user khác?", List.of(img, img2), "A", "PIC");
        q = q.withImages(List.of(new QaItem.QaImage(img, QaItem.QaImage.Role.STEP, 1, "Đăng nhập bằng B", "Tài khoản staff", ""),
                new QaItem.QaImage(img2, QaItem.QaImage.Role.ACTUAL, 0, "Thấy dữ liệu user 15", "", "")));
        a.putQa(users, q);
        a.flush();
        FileStorage child = ws.createChild(admin.dir(), "staff", a.templateStateJson());
        Workspaces.setMeta(child.dir(), "letter", "B");
        Engine b = engine();
        b.open(child);
        b.setDestination("Users");
        cap(b, "GET", "/api/users/99", 200);
        cap(b, "GET", "/api/admin/stats", 403);
        cap(b, "GET", "/api/staff/only", 200);
        b.flush();
        a.close();
        b.close();
        return child.dir();
    }

    static ProjectData.Row row(ProjectData d, String path) {
        return d.rows().stream().filter(r -> r.path.equals(path)).findFirst().orElseThrow(() -> new AssertionError(path + " in "
                + d.rows().stream().map(r -> r.path).toList()));
    }

    @Test
    void listCellsMarksAndWorkbook(@TempDir Path dir) throws Exception {
        Path bDir = family(dir);
        ProjectStore store = ProjectStore.open(ProjectStore.projectDirOf(bDir));
        List<ProjectData.LocalAccount> locals = ProjectData.loadLocal(bDir);
        assertEquals(List.of("A", "B"), locals.stream().map(ProjectData.LocalAccount::letter).toList());
        ProjectData d = ProjectData.build(store.config(), locals, store.records(), "An");

        ProjectData.Row users = row(d, "/api/users/{id}");
        assertEquals(ProjectData.Source.STANDARD, users.source);
        assertEquals(AccStatus.DONE, users.cell("A").status);
        assertEquals(AccStatus.DONE, users.cell("B").status, "B's /api/users/99 falls on the same Excel row");
        ProjectData.Row stats = row(d, "/api/admin/stats");
        assertEquals(AccStatus.DONE, stats.cell("A").status);
        assertEquals(AccStatus.DENIED, stats.cell("B").status);
        ProjectData.Row orders = row(d, "/api/orders");
        assertEquals(AccStatus.MISSING, orders.cell("A").status, "an Excel row nobody called still shows");
        assertEquals(AccStatus.MISSING, orders.cell("B").status);
        assertEquals(ProjectData.Source.OUTSIDE, row(d, "/api/profile").source, "A found it, the standard list does not have it");
        ProjectData.Row only = row(d, "/api/staff/only");
        assertEquals(ProjectData.Source.ONLY, only.source);
        assertEquals("Chỉ B có", only.sourceLabel());
        assertTrue(users.cell("A").qaOpen);

        ProjectData.Stats sa = d.stats("A");
        assertEquals(3, sa.list());
        assertEquals(2, sa.done());
        assertEquals(1, sa.missing());
        assertEquals(1, sa.qaOpen());
        ProjectData.Stats sb = d.stats("B");
        assertEquals(1, sb.done());
        assertEquals(1, sb.denied());
        assertEquals(1, d.countDone(List.of("A"), List.of("B")), "stats: A yes, B no");

        // hand-set marks win; PIC approves "Chỉ B có" into the list
        store.mark(orders.id, "B", AccStatus.OOS, "không có quyền theo thiết kế", "An", "JCrawl");
        store.mark(users.id, "A", AccStatus.DENIED, "", "An", "JCrawl");
        store.config().added.add(new ProjectConfig.Added(only.id, only.method, only.path, only.branch, only.host));
        d = ProjectData.build(store.config(), locals, store.records(), "An");
        assertEquals(AccStatus.OOS, row(d, "/api/orders").cell("B").status);
        assertTrue(row(d, "/api/orders").cell("B").manual);
        assertEquals(ProjectData.Source.ADDED, row(d, "/api/staff/only").source);
        assertTrue(row(d, "/api/users/{id}").bac.contains("B gọi được, A bị chặn"));
        assertEquals(2, store.pending().size(), "two marks wait to be pushed");

        // workbook
        ProjectWorkbook.Options o = ProjectWorkbook.Options.internal(d);
        List<ProjectWorkbook.Table> tables = ProjectWorkbook.tables(d, store.config().sheets, o);
        List<String> names = tables.stream().map(ProjectWorkbook.Table::name).toList();
        assertTrue(names.containsAll(List.of("Tổng quan", "Tổng hợp", "A · Default", "B · staff", "Chênh lệch", "Q&A", "Chi tiết Q&A")),
                names.toString());
        byte[] x = ProjectWorkbook.xlsx(tables);
        Path f = dir.resolve("r.xlsx");
        Files.write(f, x);
        Map<String, String> parts = unzip(x);
        assertTrue(parts.keySet().stream().anyMatch(k -> k.startsWith("xl/charts/chart")), parts.keySet().toString());
        String overview = parts.get("xl/worksheets/sheet1.xml");
        assertTrue(overview.contains("<f>COUNTIFS('Tổng hợp'!$"), overview.substring(0, Math.min(2000, overview.length())));
        assertTrue(parts.get("xl/workbook.xml").contains("fullCalcOnLoad"));
        List<Xlsx.Sheet> back = Xlsx.readAll(f);
        Xlsx.Sheet sum = back.stream().filter(s -> s.name().equals("Tổng hợp")).findFirst().orElseThrow();
        assertEquals("Mã", sum.rows().get(0).get(0));
        assertTrue(sum.rows().stream().anyMatch(r -> r.stream().anyMatch(v -> String.valueOf(v).equals("Denied (An) 403"))),
                sum.rows().toString());
        List<Xlsx.InPicture> pics = Xlsx.readPictures(f);
        assertTrue(pics.stream().filter(p -> p.sheet().equals("Q&A")).count() >= 2);
        assertTrue(pics.stream().anyMatch(p -> p.sheet().equals("Chi tiết Q&A")));
        // cached COUNTIF value of Done for A is 1 after the hand-set Denied on users (stats Done)
        Xlsx.Sheet ov = back.stream().filter(s -> s.name().equals("Tổng quan")).findFirst().orElseThrow();
        List<Object> doneRow = ov.rows().stream().filter(r -> !r.isEmpty() && String.valueOf(r.get(0)).startsWith("Done")).findFirst()
                .orElseThrow();
        assertEquals(1L, doneRow.get(1));
        assertEquals(2L, doneRow.get(2), "B: users + the approved \"Chỉ B có\" API");
    }

    static Map<String, String> unzip(byte[] x) throws Exception {
        Map<String, String> out = new java.util.LinkedHashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(x))) {
            for (ZipEntry en; (en = z.getNextEntry()) != null; ) {
                out.put(en.getName(), en.getName().endsWith(".xml") || en.getName().endsWith(".rels")
                        ? new String(z.readAllBytes(), StandardCharsets.UTF_8) : "");
            }
        }
        return out;
    }

    @Test
    void qaItemReadsOldFormat() {
        QaItem old = QaItem.fromMap(themythofcrawl.core.Json.parseObject(
                "{\"id\":\"qa-1234abcd\",\"kind\":\"QA\",\"question\":\"x\",\"images\":[\"a.png\"],\"status\":\"OPEN\"}"));
        assertEquals(List.of("a.png"), old.images());
        assertEquals(QaItem.QaImage.Role.EXTRA, old.imgs().get(0).role());
        assertEquals("QA-1234AB", old.code());
        QaItem ans = old.withMessage(new QaItem.Msg("Khách hàng", 5L, "Đúng thiết kế", true));
        assertEquals(QaItem.Status.ANSWERED, ans.status());
        assertEquals("Đúng thiết kế", ans.answer());
        QaItem again = QaItem.fromMap(ans.toMap());
        assertEquals(1, again.thread().size());
        assertEquals(ans.answer(), again.answer());
        List<String> none = new ArrayList<>();
        assertTrue(none.isEmpty());
    }

    @Test
    void clientRoundSendAndImport(@TempDir Path dir) throws Exception {
        Path bDir = family(dir);
        ProjectStore store = ProjectStore.open(ProjectStore.projectDirOf(bDir));
        ProjectData d = ProjectData.build(store.config(), ProjectData.loadLocal(bDir), store.records(), "PIC");
        ProjectWorkbook.Options o = new ProjectWorkbook.Options(d.letters(), "Nộp khách hàng", true, 320, true, List.of(), null, "Shop");
        byte[] x = ProjectWorkbook.xlsx(d, store.config().sheets, o);
        ClientRound.Sent sent = ClientRound.send(store, x, "BaoCao_Shop.xlsx", "PIC", Map.of());
        assertTrue(sent.dir().getFileName().toString().startsWith("vong-1_"));
        assertEquals(sent.shared(), ClientRound.sharedFile(sent.dir()));

        // the client edits the shared copy: answers the question, changes B's status, deletes a row, pastes a screenshot
        List<Xlsx.Sheet> sheets = Xlsx.readAll(sent.shared());
        List<Xlsx.OutSheet> out = new ArrayList<>();
        List<List<Xlsx.Picture>> pics = new ArrayList<>();
        String qaId = null;
        for (Xlsx.Sheet s : sheets) {
            List<List<Object>> rows = new ArrayList<>();
            for (List<Object> r : s.rows()) {
                rows.add(new ArrayList<>(r));
            }
            List<Xlsx.Picture> sp = new ArrayList<>();
            if (s.name().equals("Q&A")) {
                int col = rows.get(0).indexOf(ProjectWorkbook.ANSWER_HEADER);
                while (rows.get(1).size() <= col) {
                    rows.get(1).add(null);
                }
                rows.get(1).set(col, "Đúng thiết kế");
                qaId = String.valueOf(rows.get(1).get(0));
                sp.add(new Xlsx.Picture(0, col, png(50, 40), "png", 50, 40));
            }
            if (s.name().equals("Tổng hợp")) {
                int bcol = -1;
                for (int i = 0; i < rows.get(0).size(); i++) {
                    if (String.valueOf(rows.get(0).get(i)).startsWith("B ·")) {
                        bcol = i;
                    }
                }
                for (List<Object> r : rows) {
                    if (r.contains("/api/orders")) {
                        r.set(bcol, "OOS (B)");
                    }
                }
                rows.removeIf(r -> r.contains("/api/profile"));
            }
            List<String> header = new ArrayList<>();
            for (Object h : rows.get(0)) {
                header.add(h == null ? "" : String.valueOf(h));
            }
            boolean table = "Mã".equals(header.isEmpty() ? "" : header.get(0));
            out.add(new Xlsx.OutSheet(s.name(), table ? header : List.of(), table ? rows.subList(1, rows.size()) : rows, new int[] {10},
                    new Xlsx.Layout(table, java.util.Set.of(), Map.of(), null)));
            pics.add(sp);
        }
        Files.write(sent.shared(), Xlsx.write(out, pics));

        List<ClientRound.Change> ch = ClientRound.diff(sent.original(), sent.shared(), store.config());
        assertTrue(ch.stream().anyMatch(c -> c.kind() == ClientRound.Kind.ANSWER && c.after().equals("Đúng thiết kế")), ch.toString());
        ClientRound.Change mark = ch.stream().filter(c -> c.kind() == ClientRound.Kind.MARK).findFirst().orElseThrow();
        assertEquals("B", mark.letter());
        assertTrue(ch.stream().anyMatch(c -> c.kind() == ClientRound.Kind.DELETED_ROW));
        String fqa = qaId;
        assertTrue(ch.stream().anyMatch(c -> c.kind() == ClientRound.Kind.IMAGE && c.target().equals(fqa)), ch.toString());

        List<ClientRound.Change> chosen = ch.stream().filter(c -> c.kind() != ClientRound.Kind.DELETED_ROW).toList();
        List<String> sunk = new ArrayList<>();
        ClientRound.apply(store, chosen, "vong-1", "PIC", (id, img) -> sunk.add(id));
        assertEquals(List.of(qaId), sunk);
        d = ProjectData.build(store.config(), ProjectData.loadLocal(bDir), store.records(), "PIC");
        assertEquals(AccStatus.OOS, row(d, "/api/orders").cell("B").status);
        assertTrue(row(d, "/api/orders").cell("B").manualVia.startsWith("Khách hàng"));
        assertEquals("Đúng thiết kế", d.allQa().get(0).item().answer(), "the client's answer shows on the Q&A");

        // V_11.6: the file opens on a guide sheet; the round tag is hidden in the original
        assertEquals(ProjectWorkbook.GUIDE_SHEET, Xlsx.sheetNames(sent.original()).get(0));
        assertTrue(Xlsx.readTag(sent.original()).startsWith(ClientRound.TAG_PREFIX + store.config().id + "/vong-1_"),
                Xlsx.readTag(sent.original()));
        // mailed back under another name: recognised by the tag
        Path mailed = sent.dir().getParent().getParent().resolve("traloi_khach_final.xlsx");
        Files.write(mailed, Xlsx.withTag(Files.readAllBytes(sent.shared()), Xlsx.readTag(sent.original())));
        assertEquals(sent.dir(), ClientRound.findRound(store, mailed));
        // no tag (an app that dropped it) but the round's file name -> still found
        Path sameName = Files.createDirectories(sent.dir().getParent().getParent().resolve("mail")).resolve("BaoCao_Shop.xlsx");
        Files.write(sameName, Files.readAllBytes(sent.shared()));
        assertEquals(sent.dir(), ClientRound.findRound(store, sameName));
        // the board: answered, waiting; after accepting, nothing waits
        ClientRound.Status st = ClientRound.status(sent.dir(), store.config());
        assertEquals("", st.error());
        assertTrue(st.answered() >= 1 && st.waiting() >= 2, st.toString());
        assertTrue(st.state().contains("chờ nhận"), st.state());
        Path kept = ClientRound.keepReturned(sent.dir(), mailed);
        assertTrue(kept.startsWith(sent.dir().resolve(ClientRound.RETURNED)));
        List<ClientRound.Change> again = ClientRound.diff(sent.original(), ClientRound.latestAnswer(sent.dir()), store.config());
        ClientRound.apply(store, again.stream().filter(c -> c.kind() != ClientRound.Kind.DELETED_ROW).toList(),
                sent.dir().getFileName().toString(), "PIC", (id, img) -> true);
        ClientRound.Status after = ClientRound.status(sent.dir(), store.config());
        assertEquals(0, after.waiting(), after.toString());
        assertTrue(ClientRound.pending(sent.dir(), again).stream().allMatch(c -> c.kind() == ClientRound.Kind.DELETED_ROW
                || c.kind() == ClientRound.Kind.NEW_ROW || c.kind() == ClientRound.Kind.OTHER));
        assertFalse(ClientRound.signature(sent.dir()).isEmpty());
    }

    @Test
    void inviteRoundTrip() {
        Invite i = new Invite("prj-1", "Shop", "https://script.google.com/macros/s/X/exec", "pw", "Bình", ProjectConfig.Role.DEPUTY,
                List.of("B", "C"), "{\"rows\":[]}", 7L);
        Invite back = Invite.decode(i.encode());
        assertEquals(i, back);
        assertThrows(IllegalArgumentException.class, () -> Invite.decode("abc"));
    }
}
