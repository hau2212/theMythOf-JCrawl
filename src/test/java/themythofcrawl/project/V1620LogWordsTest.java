package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.Json;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.Labels;
import themythofcrawl.export.SharedDesigns;

/** V_16.20: "Nhật ký thay đổi" says what was done in words. */
class V1620LogWordsTest {
    private static List<List<Object>> rows(ExportWorld w, Labels lb) {
        ProjectWorkbook.Options o = ProjectWorkbook.Options.internal(w.data).withLog(w.store.logTail(500));
        return ProjectWorkbook.tables(w.again(), List.of(new SheetDef("l", "Nhật ký", SheetDef.Type.LOG, "", "", "", true)), lb == Labels.VI ? o : o.as(Labels.EN, null)).get(0).rows();
    }

    private static String line(List<List<Object>> rows, int i) {
        return rows.get(i).get(1) + " | " + rows.get(i).get(2) + " | " + rows.get(i).get(3) + " | " + rows.get(i).get(4);
    }

    @Test
    void everyChangeInWords(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ProjectStore st = w.store;
        ProjectData.Row users = w.data.rows().stream().filter(r -> r.path.equals("/api/users/{id}")).findFirst().orElseThrow();
        st.mark(users.id, "A", AccStatus.DENIED, "đã hỏi \"Bình\"\nhai lần", "An", "JCrawl");
        st.clearMark(users.id, "A", "An");
        st.putLocal(RowEdits.who(users, "Bình", "An"));
        st.putLocal(RowEdits.name(users, "Xem người dùng", "An"));
        st.putLocal(SyncRecord.of("qans:qa-0000000001", "An", "", Map.of("answer", "Đúng ý"), "Khách"));
        st.putAccount(new ProjectConfig.Account("B", "Nhân viên kho", "", List.of(), "", List.of(), "An", 1, ""), "An", null);
        st.log("An", "project", "project", "Sheet và cột của báo cáo dự án");
        st.log("An", "export", "bao-cao", "Xuất bao_cao.xlsx");
        st.log("Hoa", "round", "vong-02", "Nhận 3 thay đổi của khách hàng");
        st.putAll(SharedDesigns.NONE.share(ExportSpec.ask(), ExportEdits.NONE, "An", 5), "An", "Cả nhóm dùng mẫu Hỏi đáp");
        st.rowNote("K:GET /api/khong-con", "x".repeat(900), "An");
        st.mark("R99", "B", AccStatus.OOS, "", "An", "JCrawl");
        st.log("An", "moi-la", "abc", "{\"x\": 1}");
        List<List<Object>> r = rows(w, Labels.VI);
        List<String> l = java.util.stream.IntStream.range(0, 13).mapToObj(i -> line(r, i)).toList();
        assertEquals("An | Khác | abc | Để trống", l.get(0));
        assertEquals("An | Trạng thái | Dòng 99 của file chuẩn, B · Nhân viên kho | " + Labels.VI.of(AccStatus.OOS), l.get(1));
        assertTrue(l.get(2).startsWith("An | Ghi chú | GET /api/khong-con | xxx") && l.get(2).length() < 260, l.get(2));
        assertEquals("An | Mẫu xuất file |  | Cả nhóm dùng mẫu Hỏi đáp", l.get(3));
        assertEquals("Hoa | Gửi khách | vong-02 | Nhận 3 thay đổi của khách hàng", l.get(4));
        assertEquals("An | Xuất file | bao-cao | Xuất bao_cao.xlsx", l.get(5));
        assertEquals("An | Cài đặt dự án |  | Sheet và cột của báo cáo dự án", l.get(6));
        assertEquals("An | Tài khoản web | B · Nhân viên kho | Nhân viên kho", l.get(7));
        assertEquals("Khách | Câu trả lời | Câu " + Questions.numbers(w.again()).get("qa-0000000001") + " | Đúng ý", l.get(8));
        assertEquals("An | Tên chức năng | GET /api/users/{id} | Xem người dùng", l.get(9));
        assertEquals("An | Người làm | GET /api/users/{id} | Bình", l.get(10));
        assertEquals("An | Trạng thái | GET /api/users/{id}, A · Quản lý | Bỏ trạng thái đã đặt", l.get(11));
        assertEquals("An | Trạng thái | GET /api/users/{id}, A · Quản lý | " + Labels.VI.of(AccStatus.DENIED) + ", đã hỏi \"Bình\" hai lần", l.get(12));
        assertTrue(r.stream().noneMatch(x -> x.toString().contains("{\"")), "no data any more: " + r);
        List<List<Object>> en = rows(w, Labels.EN);
        assertEquals("An | Status | Row 99 of the standard file, B · Nhân viên kho | " + Labels.EN.of(AccStatus.OOS), line(en, 1));
        assertEquals("An | Assignee | GET /api/users/{id} | Bình", line(en, 10));
    }

    /** Lines JCrawl wrote before were cut behind 400 signs, in the middle of the data. */
    @Test
    void oldLinesThatWereCut(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("row", "R1");
        m.put("status", "DONE");
        m.put("note", "dòng \"một\"\n" + "dài ".repeat(300));
        m.put("via", "JCrawl");
        String all = Json.write(m);
        LogWords words = new LogWords(w.data, Labels.VI);
        for (int cut = 1; cut <= all.length(); cut++) {
            LogWords.Said s = words.of("mark", "mark:R1:A", all.substring(0, cut));
            assertFalse(s.text().contains("{\"") || s.text().contains("\\"), cut + ": " + s.text());
            assertFalse(s.text().isBlank());
            if (cut > 40) {
                assertTrue(s.text().startsWith(Labels.VI.of(AccStatus.DONE)), cut + ": " + s.text());
            }
        }
        for (String k : List.of("mark", "note", "who", "fn", "qa", "qans", "qaimg", "pic", "acct", "project", "rename", "pattern", "apimark", "stt", "xuat", "conflict", "export", "round", "restore", "row", "cell", "", "?")) {
            for (String id : List.of("", k, k + ":", k + ":x", k + ":x:y", "::", k + ":pic/1", "R1", "K:")) {
                for (String d : List.of("", "{", "{}", "{\"a\"", "{\"pieces\":[]}", "{\"pieces\":[\"a\",\"b\"]}", "{\"n\":7}", "lời", "[1]", "{\"status\":\"LẠ\"}")) {
                    LogWords.Said s = words.of(k, id, d);
                    assertNotNull(s.kind() + s.about() + s.text());
                    assertFalse(s.kind().startsWith("log."), k);
                }
            }
        }
    }

    @Test
    void aLongNoteStaysDataThatCanBeRead() {
        Map<String, Object> m = LogWords.shortened(Map.of("note", "\"\n".repeat(400), "aliases", java.util.stream.IntStream.range(0, 50).boxed().toList(), "n", 3));
        String s = Json.write(m);
        assertEquals(3L, Json.num(Json.parseObject(s), "n", 0));
        assertTrue(s.length() < 700, "" + s.length());
        assertEquals(10, Json.list(Json.parseObject(s), "aliases").size());
    }

    @Test
    void whatIsNewSaysWhoSetADesignForTheTeam(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        long t = System.currentTimeMillis();
        w.store.merge(SharedDesigns.NONE.share(ExportSpec.ask(), ExportEdits.NONE, "Bình", t));
        w.store.merge(SharedDesigns.of(w.store.records().values()).stop(ExportSpec.ASK, "Bình", t + 5000));
        List<Lately.Line> l = Lately.of(w.store.records(), w.store.logTail(100), null, w.store.config(), "An", t - 1);
        assertEquals("thôi dùng chung mẫu xuất file Hỏi đáp", l.get(0).text());
        assertEquals("đặt mẫu xuất file cho cả nhóm dùng: Hỏi đáp", l.get(1).text());
        assertTrue(l.get(0).fresh() && l.get(0).by().equals("Bình"));
        // the one who did it reads it once, not from the log and from the records
        w.store.putAll(SharedDesigns.of(w.store.records().values()).share(ExportSpec.report(), ExportEdits.NONE, "An", t + 9000), "An", "Cả nhóm dùng mẫu Báo cáo cho khách");
        l = Lately.of(w.store.records(), w.store.logTail(100), null, w.store.config(), "An", t - 1);
        assertEquals(1, l.stream().filter(x -> x.text().contains(ExportSpec.report().name())).count(), l.toString());
    }
}
