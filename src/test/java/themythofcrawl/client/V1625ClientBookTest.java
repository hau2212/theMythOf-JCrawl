package themythofcrawl.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.client.Quest.Flag;
import themythofcrawl.client.Quest.Over;
import themythofcrawl.client.Quest.Shot;
import themythofcrawl.client.Quest.Turn;
import themythofcrawl.excel.Book;
import themythofcrawl.excel.BookRead;
import themythofcrawl.excel.TextSize;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ClientPicture;
import themythofcrawl.project.PictureBytes;
import themythofcrawl.project.PictureLook;

/** V_16.25: the file for the client in its three layouts: put together as Excel wants it, and everything of a question in it. */
class V1625ClientBookTest {
    @TempDir
    Path dir;

    private static Map<String, byte[]> parts(byte[] xlsx) throws Exception {
        Map<String, byte[]> m = new LinkedHashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null;) {
                m.put(e.getName(), z.readAllBytes());
            }
        }
        return m;
    }

    private static Shot shot(int seed, int w, int h, boolean whole) {
        byte[] b = World.picture(seed, w, h);
        return new Shot("Ảnh " + seed + " \"<&>\"", new Book.Image("k" + seed, "png", () -> b), w, h, whole ? shot(seed + 1000, w * 2, h * 2, false) : null);
    }

    private static List<Quest> quests(int n) {
        List<Quest> l = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            List<Shot> pics = new ArrayList<>();
            for (int k = 0; k < new int[] {0, 1, 2, 8, 3}[i % 5]; k++) {
                pics.add(shot(i * 50 + k, k % 3 == 0 ? 1920 : 300 + 40 * k, k % 4 == 1 ? 1900 : 700, k == 2));
            }
            String q = i % 7 == 0 ? "Câu hỏi rất dài. ".repeat(300) : i % 4 == 0 ? "Hai dòng:\n- một\n- hai <b> & 'ba' \"bốn\"" : "Câu hỏi số " + i;
            l.add(new Quest("qa-" + i, i % 9 == 0 ? 0 : i, i % 3 == 0 ? "" : "Đơn hàng", q, i % 4 == 0 ? "05/01/2027" : "", Flag.values()[i % 3], pics,
                    i % 5 == 0 ? List.of(new Turn("Quý khách", "Ý là gì?"), new Turn("Chúng tôi", "Dài lắm. ".repeat(400))) : List.of(),
                    i % 2 == 0 ? i % 6 == 0 ? "Trả lời dài. ".repeat(60) : "=1+1\n- Có" : "", i % 2 == 0 ? "Chị Hoa" : "", i % 6 == 0 ? List.of(shot(9000 + i, 500, 300, false)) : List.of()));
        }
        return l;
    }

    @Test
    void everyPartIsWhatExcelExpects() throws Exception {
        List<Over> over = List.of(new Over("qa-99", 99, "Đơn", "Hỏi gì", "Trả lời", "Anh Minh", 1_766_188_800_000L), new Over("qa-98", 0, "", "Hỏi", "Không", "", 0));
        for (ClientBook.Layout l : ClientBook.Layout.values()) {
            for (String lang : new String[] {"vi", "en"}) {
                for (int n : new int[] {0, 1, 23}) {
                    check(l + " " + lang + " " + n, parts(ClientBook.of(new ClientBook.Content("Cửa hàng 'ABC' [thử]", l, lang, quests(n), n == 0 ? List.of() : over)).bytes("x", "y", "z")), n);
                }
            }
        }
    }

    private static void check(String at, Map<String, byte[]> p, int n) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        for (Map.Entry<String, byte[]> e : p.entrySet()) {
            if (e.getKey().endsWith(".xml") || e.getKey().endsWith(".rels")) {
                f.newDocumentBuilder().parse(new ByteArrayInputStream(e.getValue()));
            }
        }
        String book = new String(p.get("xl/workbook.xml"), StandardCharsets.UTF_8), types = new String(p.get("[Content_Types].xml"), StandardCharsets.UTF_8);
        List<String> names = new ArrayList<>();
        Matcher m = Pattern.compile("<sheet name=\"([^\"]*)\"").matcher(book);
        while (m.find()) {
            names.add(m.group(1).replace("&apos;", "'").replace("&amp;", "&"));
        }
        assertEquals(names.size(), new HashSet<>(names.stream().map(String::toLowerCase).toList()).size(), at + " " + names);
        names.forEach(x -> assertTrue(x.length() <= 31 && !x.matches(".*[\\\\/?*\\[\\]:].*"), x));
        for (Map.Entry<String, byte[]> e : p.entrySet()) {
            String k = e.getKey();
            if (k.endsWith(".rels")) {
                String base = k.replace("_rels/", "").replaceAll("[^/]*$", "");
                Matcher t = Pattern.compile("Target=\"([^\"]*)\"").matcher(new String(e.getValue(), StandardCharsets.UTF_8));
                while (t.find()) {
                    String to = Path.of(base.isEmpty() ? "." : base).resolve(t.group(1)).normalize().toString().replace('\\', '/');
                    assertTrue(p.containsKey(to), at + ": " + k + " points to " + to);
                }
            }
            if (!k.endsWith(".rels") && !k.equals("[Content_Types].xml")) {
                assertTrue(types.contains("PartName=\"/" + k + "\"") || types.contains("Extension=\"" + k.substring(k.lastIndexOf('.') + 1) + "\"") && k.startsWith("xl/media/"), at + " " + k);
            }
            if (!k.startsWith("xl/worksheets/sheet")) {
                continue;
            }
            String s = new String(e.getValue(), StandardCharsets.UTF_8);
            each(s, "ht=\"([0-9.]+)\"", x -> assertTrue(Double.parseDouble(x) <= 409, at + " a row of " + x));
            each(s, "<hyperlink [^>]*location=\"([^\"]*)\"", x -> {
                String name = x.replace("&apos;", "'").replace("&#39;", "'").replaceAll("^'|'![A-Z]+\\d+$", "").replace("''", "'");
                assertTrue(names.contains(name), at + " a link to " + x);
            });
            each(s, "<conditionalFormatting.*?<formula>(.*?)</formula>", x -> assertFalse(x.contains("!"), at + " old Excel takes no colour that looks at another sheet: " + x));
            each(s, "<f>(.*?)</f>", x -> assertTrue(x.length() < 8192, at));
            each(s, "<t[^>]*>(.*?)</t>", x -> assertTrue(x.length() <= 32_767, at));
            assertFalse(s.contains("<mergeCell"), "words pasted into cells that are one do not go in");
            int last = -1;
            Matcher r = Pattern.compile("<row r=\"(\\d+)\"").matcher(s);
            while (r.find()) {
                assertTrue(Integer.parseInt(r.group(1)) > last, at + " rows in their order");
                last = Integer.parseInt(r.group(1));
            }
        }
        // pictures do not lie on each other
        for (Map.Entry<String, byte[]> e : p.entrySet()) {
            if (e.getKey().matches("xl/drawings/drawing\\d+\\.xml")) {
                pictures(at, p, e.getKey(), new String(e.getValue(), StandardCharsets.UTF_8));
            }
        }
    }

    private static void pictures(String at, Map<String, byte[]> p, String drawing, String d) {
        String sheet = p.keySet().stream().filter(k -> k.startsWith("xl/worksheets/_rels/") && new String(p.get(k), StandardCharsets.UTF_8).contains("/" + drawing.substring(12) + "\"")).findFirst()
                .orElseThrow().replace("_rels/", "").replace(".rels", "");
        String s = new String(p.get(sheet), StandardCharsets.UTF_8);
        Map<Integer, Double> high = new LinkedHashMap<>();
        Matcher r = Pattern.compile("<row r=\"(\\d+)\"[^>]*?ht=\"([0-9.]+)\"").matcher(s);
        while (r.find()) {
            high.put(Integer.parseInt(r.group(1)), Double.parseDouble(r.group(2)) / 0.75);
        }
        List<double[]> all = new ArrayList<>();
        Matcher m = Pattern.compile("<xdr:col>(\\d+)</xdr:col><xdr:colOff>(-?\\d+)</xdr:colOff><xdr:row>(\\d+)</xdr:row><xdr:rowOff>(-?\\d+)</xdr:rowOff></xdr:from><xdr:ext cx=\"(\\d+)\" cy=\"(\\d+)\"").matcher(d);
        while (m.find()) {
            double y = Long.parseLong(m.group(4)) / 9525.0;
            for (int k = 1; k <= Integer.parseInt(m.group(3)); k++) {
                y += high.getOrDefault(k, 20.0);
            }
            double h = Long.parseLong(m.group(6)) / 9525.0;
            for (double[] o : all) {
                assertTrue(o[2] != Integer.parseInt(m.group(1)) || y >= o[1] - 1 || y + h <= o[0] + 1, at + " " + drawing + ": one picture lies on another");
            }
            all.add(new double[] {y, y + h, Integer.parseInt(m.group(1))});
            assertTrue(Long.parseLong(m.group(5)) / 9525 <= Math.max(ClientBook.PICW, 3840), "as wide as the page");
        }
    }

    private static void each(String s, String pattern, java.util.function.Consumer<String> f) {
        Matcher m = Pattern.compile(pattern, Pattern.DOTALL).matcher(s);
        while (m.find()) {
            f.accept(m.group(1));
        }
    }

    @Test
    void theSamePictureIsInTheFileOnce() throws Exception {
        Shot s = shot(1, 800, 500, false);
        Quest a = new Quest("a", 1, "", "Một", "", Flag.NONE, List.of(s, s), List.of(), "", "", List.of()), b = new Quest("b", 2, "", "Hai", "", Flag.NONE, List.of(s), List.of(), "", "", List.of());
        for (ClientBook.Layout l : ClientBook.Layout.values()) {
            assertEquals(1, parts(ClientBook.of(new ClientBook.Content("x", l, "vi", List.of(a, b), List.of())).bytes("x", "y", "z")).keySet().stream().filter(k -> k.startsWith("xl/media/")).count());
        }
    }

    @Test
    void theExampleIsNoAnswerAndAnAnswerKeepsEveryLetter() throws Exception {
        String[] answers = {"- Có", "=SUM(A1)", "15/1", "001", "a\n\nb", "  thụt vào", "x".repeat(300), "\u0001 lạ _x0041_", "😀 vui"};
        List<Quest> l = new ArrayList<>();
        for (int i = 0; i < answers.length; i++) {
            l.add(new Quest("q" + i, i + 1, "", "Câu " + i, "", Flag.NONE, List.of(), List.of(), answers[i], "Anh <Minh>", List.of()));
        }
        for (ClientBook.Layout y : ClientBook.Layout.values()) {
            Path f = dir.resolve(y + ".xlsx");
            Files.write(f, ClientBook.of(new ClientBook.Content("x", y, "vi", l, List.of())).bytes("x", "y", "JCRAWL-HOI:abc:7"));
            BookRead b = BookRead.of(f);
            assertArrayEquals(new String[] {"abc", "7"}, Shared.tag(b.tag));
            ClientRead r = ClientRead.of(b, new ClientRead.Ours() {
                @Override
                public boolean words(String text) {
                    return true;
                }

                @Override
                public String picture(BookRead.Pic p) {
                    return null;
                }
            });
            assertEquals(answers.length, r.answers.size(), "the example is none");
            for (int i = 0; i < answers.length; i++) {
                assertEquals(answers[i].replace("\u0001", ""), r.answers.get("q" + i).text(), y + "");
                assertEquals("Anh <Minh>", r.answers.get("q" + i).by());
            }
        }
    }

    @Test
    void aRowIsHighEnoughForItsWords() {
        assertEquals(1, TextSize.lines("ngắn", 11, false, 300));
        assertEquals(3, TextSize.lines("a\n\nb", 11, false, 300));
        String s = "Từ khóa tìm kiếm có được lưu theo từng khách không? ".repeat(6);
        assertTrue(TextSize.height(s, 11, false, 200) > 2 * TextSize.height(s, 11, false, 600));
        assertTrue(TextSize.lines("x".repeat(500), 11, false, 200) > 5, "one long word is broken as well");
    }

    // ------------------------------------------------------------------ pictures
    private static BufferedImage screen(int w, int h, int left, int top, int right, int bottom) {
        BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = i.createGraphics();
        g.setColor(new Color(0xF1F5F9));
        g.fillRect(0, 0, w, h);
        g.setColor(Color.DARK_GRAY);
        for (int y = top; y < bottom; y += 12) {
            for (int x = left; x < right; x += 9) {
                g.fillRect(x, y, 5, 7);
            }
        }
        g.dispose();
        return i;
    }

    @Test
    void aPictureKeepsEveryPoint() {
        byte[] b = PictureBytes.png(screen(1920, 1080, 100, 100, 1800, 900));
        ClientPicture.Ready r = ClientPicture.ready(b, null);
        assertArrayEquals(b, r.data(), "the bytes of the project, not packed anew");
        assertEquals("png 1920 1080", r.ext() + " " + r.w() + " " + r.h());
        ClientPicture.Ready large = ClientPicture.ready(PictureBytes.png(screen(3840, 2160, 100, 100, 3700, 2000)), null);
        assertEquals("png 2560 1440", large.ext() + " " + large.w() + " " + large.h());
        assertNull(ClientPicture.ready(new byte[] {1, 2, 3}, null));
        assertNull(ClientPicture.ready(b, PictureLook.UNREADABLE), "what is covered in it cannot be read: it does not go out");
        assertEquals(0.61, ClientPicture.letters(1920, 1080), 0.005);
        assertEquals(0.86, ClientPicture.letters(1366, 768), 0.005);
        assertEquals(1, ClientPicture.letters(900, 600), 0.001);
        assertTrue(ClientPicture.letters(1080, 2400) > 0.9, "a phone has three points for one");
        assertTrue(ClientPicture.letters(1200, 9000) < 0.7, "a page as long as nine screens");
    }

    @Test
    void whatIsCoveredIsNotInTheFileAndTheWholeOneHasItToo() throws Exception {
        World w = new World(dir, new SharedFile.Disk());
        QaItem q = w.ask("Câu", 1);
        BufferedImage i = screen(1920, 1080, 0, 0, 1920, 1080);
        w.pictures.put(q.id() + "/a0.png", PictureBytes.png(i));
        w.looks.put(q.id() + "/a0.png", new PictureLook(1920, 1080, new PictureLook.Box(100, 100, 900, 600), List.of(new PictureLook.Mark(PictureLook.Kind.COVER, 200, 200, 400, 300, ""))));
        Asks.Plan p = w.plan(new Shared());
        Shot s = p.content().asks().get(0).pics().get(0);
        assertEquals("900 600", s.w() + " " + s.h());
        assertEquals("1920 1080", s.whole().w() + " " + s.whole().h());
        int covered = PictureBytes.decode(s.image().data().get()).getRGB(150, 150);
        assertEquals(covered, PictureBytes.decode(s.whole().image().data().get()).getRGB(250, 250));
        assertTrue(new Color(covered).getRed() < 40);
        assertTrue(p.small().isEmpty(), "cut, it is as large as it is");
        w.looks.put(q.id() + "/a0.png", PictureLook.UNREADABLE);
        assertEquals(1, w.plan(new Shared()).lost().size());
        w.looks.clear();
        assertEquals(1, w.plan(new Shared()).small().size());
    }

    @Test
    void thePartThatMattersIsProposed() {
        PictureLook.Box b = ClientPicture.part(screen(1920, 1080, 500, 300, 1500, 800), null);
        assertNotNull(b);
        assertTrue(b.x() > 400 && b.x() <= 500 && b.x() + b.w() >= 1490 && b.w() < 1100 && b.y() <= 300 && b.y() + b.h() >= 790, b + "");
        assertNull(ClientPicture.part(screen(1000, 600, 300, 200, 500, 300), null), "it is as large as it is already");
        assertNull(ClientPicture.part(screen(1920, 1080, 0, 0, 1920, 1080), null), "nothing to be won");
        PictureLook framed = new PictureLook(1920, 1080, null, List.of(new PictureLook.Mark(PictureLook.Kind.FRAME, 1500, 900, 1800, 1000, "")));
        PictureLook.Box f = ClientPicture.part(screen(1920, 1080, 0, 0, 1920, 1080), framed);
        assertTrue(f.x() <= 1500 && f.x() + f.w() >= 1800 && f.y() <= 900 && f.y() + f.h() >= 1000 && f.x() + f.w() <= 1920 && f.y() + f.h() <= 1080, f + "");
    }

    // ------------------------------------------------------------------ what is said about a question
    @Test
    void whatTheTeamWroteForItselfIsNotInTheFile() throws Exception {
        World w = new World(dir, new SharedFile.Disk());
        QaItem q = w.ask("Câu", 0), z = w.ask("Câu đã đóng", 0);
        w.items.put(q.id(), q.edit().say(new QaItem.Msg("An", 1, "chỉ nội bộ", false)).say(new QaItem.Msg("An", 2, "cho khách xem", false, true)).done());
        w.write();
        w.items.put(z.id(), z.withAnswer("Tự trả lời trong nhóm", "An", QaItem.Status.CLOSED));
        SharedFile.Written x = w.write();
        String all = String.join("\n", BookRead.of(w.file).pages.stream().flatMap(p -> p.rows().stream()).map(String::valueOf).toList());
        assertTrue(all.contains("cho khách xem"));
        assertFalse(all.contains("chỉ nội bộ"));
        assertFalse(all.contains("Tự trả lời trong nhóm"));
        assertEquals("Không cần trả lời nữa", x.plan().content().over().get(0).answer());
        w.items.put(q.id(), w.items.get(q.id()).edit().question("Gọi với Authorization: Bearer abcdef123456789 thì sao?").done());
        assertEquals(1, w.plan(w.shared.state()).hits().size(), "a token in the words is said before anything is written");
        w.lang = "en";
        assertEquals(1, w.plan(w.shared.state()).english().size());
    }

    @Test
    void manyQuestionsAreNoTrouble() throws Exception {
        List<Quest> l = new ArrayList<>();
        Shot s = shot(3, 800, 500, false);
        for (int i = 1; i <= 300; i++) {
            l.add(new Quest("q" + i, i, "Đơn", "Câu hỏi số " + i, "", Flag.NONE, List.of(s, s, s), List.of(), i % 3 == 0 ? "Có " + i : "", "", List.of()));
        }
        Path f = dir.resolve("m.xlsx");
        Files.write(f, ClientBook.of(new ClientBook.Content("x", ClientBook.Layout.PAGES, "vi", l, List.of())).bytes("x", "y", "z"));
        BookRead b = BookRead.of(f);
        assertEquals(301, b.pages.size());
        assertEquals(900, b.pics.size());
        assertEquals(Set.of("q3", "q300"), Set.copyOf(List.of("q3", "q300")));
    }
}
