package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;

/** V_16.18: cells copied from and into Excel. */
class V1618TsvTest {
    private static void reads(String text, List<List<String>> rows) {
        assertEquals(rows, Tsv.read(text), text.replace("\n", "\\n").replace("\t", "\\t"));
    }

    @Test
    void whatExcelPutsOnTheClipboard() {
        reads("a\tb\r\nc\td\r\n", List.of(List.of("a", "b"), List.of("c", "d")));
        reads("a", List.of(List.of("a")));
        reads("a\rb", List.of(List.of("a"), List.of("b")));
        reads("", List.of(List.of("")));
        reads("\t\n", List.of(List.of("", "")));
        reads("a\n\nb\n", List.of(List.of("a"), List.of(""), List.of("b")));
        reads("a\tb\tc\nd\n", List.of(List.of("a", "b", "c"), List.of("d")));
        reads("\"một\nhai\"\tb\n", List.of(List.of("một\nhai", "b")));
        reads("\"nói \"\"được\"\" rồi\"\n", List.of(List.of("nói \"được\" rồi")));
        reads("\"\"\tb\n", List.of(List.of("", "b")));
        reads("\"a\tb\"\tc\n", List.of(List.of("a\tb", "c")));
    }

    /** What is written in a note or copied from an editor is no cell of Excel. */
    @Test
    void aQuoteThatIsOnlyAQuote() {
        reads("\"Có\" hay không\tb\n", List.of(List.of("\"Có\" hay không", "b")));
        reads("nói \"được\"\tb\n", List.of(List.of("nói \"được\"", "b")));
        reads("\"chưa đóng\nb\n", List.of(List.of("\"chưa đóng"), List.of("b")));
        reads("\"", List.of(List.of("\"")));
        reads("a\t\"", List.of(List.of("a", "\"")));
        reads("{\"id\": 5}\n", List.of(List.of("{\"id\": 5}")));
    }

    @Test
    void anythingWrittenIsReadTheSame() {
        Random r = new Random(16);
        String[] bits = {"a", "\"", "\n", "\t", "đ", " ", "\"\"", "=1+1", "\u00a0", "😀", ""};
        for (int i = 0; i < 20_000; i++) {
            List<List<String>> rows = new ArrayList<>();
            int cols = 1 + r.nextInt(4);
            for (int k = 1 + r.nextInt(4); k > 0; k--) {
                List<String> row = new ArrayList<>();
                for (int c = 0; c < cols; c++) {
                    StringBuilder b = new StringBuilder();
                    for (int n = r.nextInt(5); n > 0; n--) {
                        b.append(bits[r.nextInt(bits.length)]);
                    }
                    row.add(b.toString());
                }
                rows.add(row);
            }
            assertEquals(rows, Tsv.read(Tsv.write(rows)));
        }
        assertEquals("a\t\"b\nc\"\n", Tsv.write(List.of(List.of("a", "b\r\nc"))));
    }

    @Test
    @Speed
    void aWholeSheetAtOnce() {
        List<List<String>> rows = new ArrayList<>();
        for (int i = 0; i < 50_000; i++) {
            rows.add(List.of(String.valueOf(i), "GET", "/api/v1/don-hang/" + i, i % 10 == 0 ? "dòng 1\ndòng \"2\"" : ""));
        }
        long at = System.nanoTime();
        assertEquals(rows, Tsv.read(Tsv.write(rows)));
        long open = (System.nanoTime() - at) / 1_000_000;
        assertEquals(true, open < 3000, open + " ms");
        String quotes = "\"a\n".repeat(20_000);                 // many cells that begin with a quote and never end
        at = System.nanoTime();
        assertEquals(20_000, Tsv.read(quotes).size());
        long slow = (System.nanoTime() - at) / 1_000_000;
        assertEquals(true, slow < 3000, slow + " ms");
    }
}
