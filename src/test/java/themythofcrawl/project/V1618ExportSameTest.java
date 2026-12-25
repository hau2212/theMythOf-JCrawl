package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** V_16.18: a file that nobody has changed anything about is, to the letter, the file of V_16.17 (written down before the change).
 * Since V_16.19 the column "Ngày test" is 20 wide instead of 17: the day has seconds. */
class V1618ExportSameTest {
    /**
     * The two numbers V_16.17 wrote wrongly when only some of the accounts are in the file: it counted all accounts, the formula in the same cell
     * only those in the file, so the number changed as soon as Excel counted again.
     */
    private static final Map<String, String> CORRECTED = Map.of(
            "12 | [BOLD]Chỉ tài khoản này gọi được | =COUNTIFS('Tổng hợp'!$H$2:$H$8,\"Done*\",'Tổng hợp'!$C$2:$C$8,1,'Tổng hợp'!$B$2:$B$8,1) -> 1 DEFAULT", " -> 2 DEFAULT",
            "18 | [BOLD]Ít nhất 1 tài khoản gọi được (hợp) | =COUNTIFS('Tổng hợp'!$C$2:$C$8,\">0\",'Tổng hợp'!$B$2:$B$8,1) -> 3 DEFAULT", " -> 2 DEFAULT",
            "xl/worksheets/sheet1.xml vDJABbnks8qg7AzJ", " TFlm9mRSsMR-f67s");
    private static final Path KEPT = Path.of("src/test/resources/xuat_file_v16_17.txt");

    static Map<String, ProjectWorkbook.Options> ways(ProjectData d) {
        Map<String, ProjectWorkbook.Options> w = new LinkedHashMap<>();
        ProjectWorkbook.Options in = ProjectWorkbook.Options.internal(d).withLog(ExportWorld.log());
        w.put("nội bộ", in);
        w.put("khách", new ProjectWorkbook.Options(d.letters(), "Nộp khách hàng", true, 320, true, List.of(), null, d.config().name));
        w.put("khách, không ảnh, một câu", new ProjectWorkbook.Options(d.letters(), "Q&A", false, 220, true, List.of(), null, d.config().name).only(List.of("qa-0000000002")));
        w.put("chỉ tài khoản B", new ProjectWorkbook.Options(List.of("B"), "Nội bộ", true, 480, false, List.of(), null, "Dự án"));
        w.put("Google Sheet", in.forSheet((q, n) -> "https://drive.test/" + q.item().id()));
        return w;
    }

    @Test
    void theFileIsWhatItWas(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        StringBuilder x = new StringBuilder();
        for (Map.Entry<String, ProjectWorkbook.Options> e : ways(w.data).entrySet()) {
            List<ProjectWorkbook.Table> t = ProjectWorkbook.tables(w.data, ExportWorld.everySheet(), e.getValue());
            x.append("######## ").append(e.getKey()).append('\n').append(ExportWorld.text(t)).append(ExportWorld.parts(ProjectWorkbook.xlsx(t)));
        }
        if (Boolean.getBoolean("keep")) {
            Files.writeString(KEPT, x);
        }
        String was = Files.readString(KEPT, StandardCharsets.UTF_8);
        String[] a = was.split("\n"), b = x.toString().split("\n");
        String way = "";
        for (int i = 0; i < Math.min(a.length, b.length); i++) {
            way = a[i].startsWith("########") ? a[i] : way;
            String right = way.endsWith("chỉ tài khoản B") ? CORRECTED.get(a[i]) : null;
            assertEquals(right == null ? a[i] : a[i].replaceAll("( -> \\d+ DEFAULT| [^ ]+)$", "") + right, b[i], "line " + (i + 1));
        }
        assertEquals(a.length, b.length);
    }
}
