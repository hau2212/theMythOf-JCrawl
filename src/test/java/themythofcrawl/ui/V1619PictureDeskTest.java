package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.Json;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.PictureLook;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.SyncRecord;
import themythofcrawl.web.WebModel.WebFile;

/** V_16.19 (W4): what is covered on the page is covered in every file for a client, from then on and for everybody; the project keeps its picture. */
class V1619PictureDeskTest {
    private static final int COVER = 0x111827;
    @TempDir
    Path dir;
    private ExportDeskWorld x;
    private QaItem q;
    private String name;

    @BeforeEach
    void open() throws Exception {
        x = new ExportDeskWorld(dir);
        var g = x.api("GET", "/api/v1/cart");
        name = x.ui.engine.addQaImage(g, WebSheetRun.screen());
        QaItem i = QaItem.create(QaItem.Kind.QA, "Ai xem được hồ sơ này?", List.of(), "A", "An").withImages(List.of(new QaItem.QaImage(name, QaItem.QaImage.Role.STEP, 1, "Hồ sơ", "", "")));
        x.w.act(() -> x.ui.engine.putQa(g, i));
        x.w.read();
        q = i;
    }

    @AfterEach
    void close() throws Exception {
        x.close();
    }

    private static Map<String, Object> cover(int x1, int y1, int x2, int y2) {
        return Map.of("w", 1440, "h", 900, "marks", List.of(List.of("COVER", x1, y1, x2, y2, "")));
    }

    private Map<String, Object> look(WebPage p, Map<String, Object> look, String was) throws Exception {
        Map<String, Object> b = new java.util.LinkedHashMap<>();
        b.put("id", p.design);
        b.put("do", "pic-look");
        b.put("q", q.id());
        b.put("name", name);
        b.put("look", look);
        b.put("was", was);
        return WebPage.wire(x.ui.web.act("sheet-do", WebPage.wire(b)));
    }

    private Map<String, Object> opened(WebPage p) throws Exception {
        return WebPage.wire(x.ui.web.read("sheet-look", Map.of("id", p.design, "q", q.id(), "n", name)));
    }

    private static BufferedImage read(byte[] b) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(b));
    }

    /** The pictures of the screen in this file: the colour at 460,285, where the number stands. */
    private static List<Integer> at(Path f) throws Exception {
        List<Integer> l = new ArrayList<>();
        try (ZipFile z = new ZipFile(f.toFile())) {
            for (var e : z.stream().filter(e -> e.getName().startsWith("xl/media/")).toList()) {
                BufferedImage i = read(z.getInputStream(e).readAllBytes());
                if (i.getWidth() == 1440) {
                    l.add(i.getRGB(460, 285) & 0xFFFFFF);
                }
            }
        }
        return l;
    }

    private Path export(String design) throws Exception {
        WebPage p = new WebPage(x.ui, design).settle();
        p.ok("export");
        assertEquals("done", Json.obj(p.now, "job").get("state"), "" + p.now.get("job"));
        try (var l = Files.walk(x.dir())) {
            return l.filter(f -> f.toString().endsWith(".xlsx") && f.getFileName().toString().equals(String.valueOf(Json.list(Json.obj(p.now, "job"), "files").get(0)))).findFirst().orElseThrow();
        }
    }

    /** At the sheet with the questions. */
    private WebPage asks(String design) throws Exception {
        WebPage p = new WebPage(x.ui, design).settle();
        for (Object t : Json.list(p.now, "tabs")) {
            Map<String, Object> m = WebPage.wire(t);
            p.ok("tab", "sheet", m.get("sheet"), "nth", m.get("nth"), "name", m.get("name"));
            if (p.order.stream().anyMatch(r -> java.util.stream.IntStream.range(0, p.cols().size()).anyMatch(c -> p.mark(r, c, "p") != null))) {
                return p;
            }
        }
        throw new AssertionError("no pictures in " + design + ": " + p.now.get("tabs"));
    }

    private String sign(WebPage p) {
        for (String r : p.order) {
            for (int c = 0; c < p.cols().size(); c++) {
                if (p.mark(r, c, "p") instanceof List<?> l) {
                    for (Object o : l) {
                        if (((List<?>) o).get(0).equals(name)) {
                            return String.valueOf(((List<?>) o).get(5));
                        }
                    }
                }
            }
        }
        throw new AssertionError("the picture is not in the table");
    }

    @Test
    void whatIsCoveredOnThePageIsCoveredInEveryFileForAClient() throws Exception {
        var api = x.api("GET", "/api/v1/cart");
        byte[] whole = x.ui.engine.qaImage(api, name);
        WebPage p = asks(ExportSpec.ASK), other = asks(ExportSpec.REPORT), team = asks(ExportSpec.TEAM_ASK);
        assertEquals("", sign(p));
        assertEquals("Hồ sơ", opened(p).get("words"));
        Map<String, Object> a = look(p, cover(290, 254, 470, 290), "");
        assertEquals(true, a.get("ok"), "" + a);
        p.settle();
        String s = String.valueOf(a.get("look"));
        assertEquals(s, sign(p));
        assertEquals(s, opened(p).get("sign"));
        other.settle();
        assertEquals(s, sign(other), "it counts for the other files for a client");
        assertEquals("", sign(team.settle()));
        assertEquals(COVER, read(p.picture(q.id(), name, 0).body()).getRGB(460, 285) & 0xFFFFFF);
        assertNotEquals(COVER, read(((WebFile) x.ui.web.read("sheet-pic", Map.of("id", p.design, "q", q.id(), "n", name, "w", "0", "raw", "1"))).body()).getRGB(460, 285) & 0xFFFFFF, "to go on drawing");
        assertNotEquals(COVER, read(team.picture(q.id(), name, 0).body()).getRGB(460, 285) & 0xFFFFFF);
        p.same();
        org.junit.jupiter.api.Assertions.assertArrayEquals(whole, x.ui.engine.qaImage(api, name), "the project keeps its picture");

        List<Integer> ask = at(export(ExportSpec.ASK)), report = at(export(ExportSpec.REPORT)), own = at(export(ExportSpec.TEAM_ASK));
        assertFalse(ask.isEmpty() || report.isEmpty() || own.isEmpty(), ask + " " + report + " " + own);
        assertTrue(ask.stream().allMatch(c -> c == COVER) && report.stream().allMatch(c -> c == COVER), ask + " " + report);
        assertTrue(own.stream().noneMatch(c -> c == COVER), "" + own);
    }

    @Test
    void nobodyWritesOverWhatAnotherOneCovered() throws Exception {
        WebPage p = new WebPage(x.ui, ExportSpec.ASK).settle();
        String had = String.valueOf(opened(p).get("sign"));
        PictureLook theirs = PictureLook.of(WebPage.wire(cover(0, 0, 700, 400)));
        x.w.act(() -> x.ui.project.edit(List.of(SyncRecord.of(PictureLook.id(q.id(), name), "", "", theirs.toMap(), "Bình")), "Sửa ảnh gửi khách"));
        Map<String, Object> a = look(p, cover(1, 1, 5, 5), had);
        assertEquals(false, a.get("ok"));
        assertEquals("Ảnh này vừa được sửa ở chỗ khác. Đóng lại rồi mở lần nữa để thấy bản mới.", a.get("note"));
        assertEquals(theirs, x.ui.project.store().looks().get(q.id() + "/" + name));
        p.settle();
        assertEquals(theirs.sign(), sign(p), "the page is told");
        assertEquals(true, look(p, null, theirs.sign()).get("ok"), "back to the picture as it is");
        assertNull(x.ui.project.store().looks().get(q.id() + "/" + name));
        assertTrue(x.ui.project.store().record(PictureLook.id(q.id(), name)).deleted(), "the others are told that it was taken back");
        assertEquals("", sign(p.settle()));
        assertEquals(true, look(p, null, "").get("ok"), "nothing to take back");
    }

    @Test
    void whatCannotBeDoneIsSaidAndNotKept() throws Exception {
        WebPage p = new WebPage(x.ui, ExportSpec.ASK).settle(), team = new WebPage(x.ui, ExportSpec.TEAM_ASK).settle();
        assertEquals("File nội bộ dùng ảnh gốc, chỉ ảnh gửi khách mới sửa được", look(team, cover(1, 1, 9, 9), "").get("note"));
        for (Map<String, Object> bad : List.<Map<String, Object>>of(Map.of("w", 10, "h", 10, "marks", List.of()), Map.of("w", 1440, "h", 900), Map.of("w", 1440, "h", 900, "marks", List.of(List.of("BLUR", 1, 1, 9, 9, ""))),
                Map.of("w", 1439, "h", 900, "marks", List.of(List.of("COVER", 1, 1, 9, 9, ""))))) {
            Map<String, Object> a = look(p, bad, "");
            assertEquals(false, a.get("ok"), Json.write(bad) + " " + a);
            assertNull(x.ui.project.store().record(PictureLook.id(q.id(), name)), Json.write(bad));
        }
        String real = name;
        name = "khong-co.png";
        assertEquals("Ảnh này không còn trong câu hỏi", look(p, cover(1, 1, 9, 9), "").get("note"));
        assertEquals("Ảnh này không còn trong câu hỏi", opened(p).get("no"));
        name = real;
    }

    /** A record of a later JCrawl, or a broken one: somebody covered something, nobody knows what. */
    @Test
    void whatIsNotUnderstoodKeepsThePictureOutOfTheFile() throws Exception {
        x.w.act(() -> x.ui.project.edit(List.of(SyncRecord.of(PictureLook.id(q.id(), name), "", "", Map.of("w", 1440L, "h", 900L, "marks", List.of(List.of("BLUR", 1L, 1L, 9L, 9L, ""))), "Bình")), "Sửa ảnh gửi khách"));
        WebPage p = new WebPage(x.ui, ExportSpec.ASK).settle();
        assertNotEquals("", sign(p));
        assertNull(p.picture(q.id(), name, 0), "not even on the page");
        assertNull(opened(p).get("look"));
        assertTrue(at(export(ExportSpec.ASK)).isEmpty());
        assertFalse(at(export(ExportSpec.TEAM_ASK)).isEmpty());
    }

    /** The review was opened before something was covered, the file is made after it. */
    @Test
    void aReviewThatIsOpenUsesWhatIsCoveredNow() throws Exception {
        x.review(ExportSpec.ASK);
        var before = ListWorld.get(() -> x.desk.data());
        assertNull(before.look(q.id(), name));
        x.w.act(() -> x.ui.project.edit(List.of(SyncRecord.of(PictureLook.id(q.id(), name), "", "", WebPage.wire(cover(290, 254, 470, 290)), "An")), "Sửa ảnh gửi khách"));
        assertNotNull(before.look(q.id(), name), "the numbers are those from before, what is covered is not");
        assertNotNull(ReviewParts.painted(before.look(q.id(), name), WebSheetRun.screen()));
    }

    @Test
    void aFileForAClientHasNoWayToThePictureAsItWasTaken() throws Exception {
        ExportSpec s = ListWorld.get(() -> x.ui.exportPage.designs.state(ExportSpec.ASK).spec());
        assertEquals(ProjectWorkbook.Pictures.OWN_SHEET, s.pictures(ProjectWorkbook.Pictures.LINK, 480).pictures(), "links lead to the folder of the team");
        ExportSpec t = ListWorld.get(() -> x.ui.exportPage.designs.state(ExportSpec.TEAM_ASK).spec());
        assertEquals(ProjectWorkbook.Pictures.LINK, t.pictures(ProjectWorkbook.Pictures.LINK, 480).pictures());
        String modes = Json.write(new WebPage(x.ui, ExportSpec.ASK).settle().now.get("pictures"));
        assertFalse(modes.contains("LINK"), modes);
    }
}
