package themythofcrawl.carry;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.carry.TwoMachines.Side;
import themythofcrawl.core.Json;

/** V_16.13 (P3): the .jcrawl file: only with its password, never half, never outside its folder, nothing secret of the team in it. */
class V1613CarryFileTest {
    private static byte[] seal(byte[] data, char[] pass) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (OutputStream o = Sealed.write(b, pass)) {
            o.write(data);
        }
        return b.toByteArray();
    }

    private static byte[] open(byte[] file, char[] pass) throws IOException {
        return Sealed.read(new ByteArrayInputStream(file), pass).readAllBytes();
    }

    @Test
    void everySizeComesBackAndNothingIsReadable() throws IOException {
        Random r = new Random(5);
        for (int n : new int[] {0, 1, 15, 16, 17, Sealed.BLOCK - 1, Sealed.BLOCK, Sealed.BLOCK + 1, 3 * Sealed.BLOCK, 3 * Sealed.BLOCK + 7}) {
            byte[] d = new byte[n];
            r.nextBytes(d);
            assertArrayEquals(d, open(seal(d, TwoMachines.PASS), TwoMachines.PASS), "size " + n);
        }
        byte[] text = "Authorization: Bearer BI-MAT".repeat(50).getBytes(StandardCharsets.US_ASCII);
        assertFalse(new String(seal(text, TwoMachines.PASS), StandardCharsets.ISO_8859_1).contains("BI-MAT"));
        assertFalse(Arrays.equals(seal(text, TwoMachines.PASS), seal(text, TwoMachines.PASS)), "never the same file twice");
        // one keyboard writes the accent into the letter, another behind it
        assertArrayEquals(text, open(seal(text, "m\u1eadt kh\u1ea9u".toCharArray()), "ma\u0323\u0302t kha\u0302\u0309u".toCharArray()));
    }

    @Test
    void aChangedOrCutFileIsNeverReadAsAGoodOne() throws IOException {
        byte[] d = new byte[2 * Sealed.BLOCK + 500];
        new Random(6).nextBytes(d);
        byte[] f = seal(d, TwoMachines.PASS);
        assertThrows(Sealed.WrongPassword.class, () -> open(f, "mat khau 124".toCharArray()));
        assertEquals("Sai mật khẩu.", assertThrows(IOException.class, () -> open(f, "".toCharArray())).getMessage());
        int head = 8 + 16 + 4 + 7 + 8;
        int block = Sealed.BLOCK + Sealed.TAG;
        for (int at : new int[] {0, 7, 8, 23, 28, 34, 35, 42, head, head + 5, head + block - 1, head + block, head + 2 * block + 3, f.length - 1}) {
            byte[] x = f.clone();
            x[at] ^= 1;
            assertThrows(IOException.class, () -> open(x, TwoMachines.PASS), "byte " + at);
        }
        for (int n : new int[] {0, 5, 8, 20, head - 1, head, head + 10, head + block - 1, head + block, head + block + 1, head + 2 * block, f.length - 1}) {
            assertThrows(IOException.class, () -> open(Arrays.copyOf(f, n), TwoMachines.PASS), "cut at " + n);
        }
        assertThrows(IOException.class, () -> open(Arrays.copyOf(f, f.length + 1), TwoMachines.PASS), "something added");
        byte[] turned = f.clone();                           // the first two blocks change places
        System.arraycopy(f, head, turned, head + block, block);
        System.arraycopy(f, head + block, turned, head, block);
        assertThrows(IOException.class, () -> open(turned, TwoMachines.PASS));
        byte[] slow = f.clone();                             // a stranger's file may not keep the computer busy for hours
        slow[24] = 0x7f;
        assertThrows(Sealed.Damaged.class, () -> open(slow, TwoMachines.PASS));
        assertThrows(Sealed.Damaged.class, () -> open("PK a zip file, not one of ours".getBytes(StandardCharsets.US_ASCII), TwoMachines.PASS));
    }

    private static Path pack(Path file, String info, Map<String, String> entries) throws IOException {
        try (ZipOutputStream z = new ZipOutputStream(Sealed.write(Files.newOutputStream(file), TwoMachines.PASS))) {
            z.putNextEntry(new ZipEntry(Pack.INFO));
            z.write(info.getBytes(StandardCharsets.UTF_8));
            for (Map.Entry<String, String> e : entries.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey()));
                z.write(e.getValue().getBytes(StandardCharsets.UTF_8));
            }
        }
        return file;
    }

    private static List<String> below(Path dir) throws IOException {
        try (var s = Files.walk(dir)) {
            return s.filter(p -> !p.equals(dir)).map(p -> dir.relativize(p).toString()).sorted().toList();
        }
    }

    @Test
    void aFileCannotWriteOutsideItsFolder(@TempDir Path tmp) throws IOException {
        String info = "{\"format\":1,\"kind\":\"WORKSPACE\",\"items\":[{\"dir\":\"ws0\"}]}";
        Path in = Files.createDirectories(tmp.resolve("sau/trong"));
        for (String bad : List.of("../x", "../../x", "/etc/x", "ws0/../../x", "ws0/apis/1/..\\..\\x", "ws0/apis/../state.json", "C:\\x", "ws0/apis/1/a:b",
                "ws0/apis/1/META.json", "excel-chuan/..", "excel-chuan/a/b", "anh-qa/../du-an.json", "anh-qa/x/ ", "excel-chuan/con.", "ws0/workspace.json",
                "ws0/lock", "ws0/apis/1", "x")) {
            Path f = pack(tmp.resolve("x.jcrawl"), info, Map.of(bad, "x"));
            assertThrows(IOException.class, () -> Pack.open(f, TwoMachines.PASS, in), bad);
            assertEquals(List.of("sau", "sau/trong", "x.jcrawl"), below(tmp), bad);
        }
        try (Pack.Opened o = Pack.open(pack(tmp.resolve("x.jcrawl"), info, Map.of("ws0/apis/1/orig.req", "x")), TwoMachines.PASS, in)) {
            assertEquals("x", Files.readString(o.dir().resolve("ws0/apis/1/orig.req")));
        }
        assertEquals(List.of("sau", "sau/trong", "x.jcrawl"), below(tmp), "closed: nothing stays behind");
    }

    @Test
    void aFileOfANewerJCrawlSaysWhichComputerToUpdate(@TempDir Path tmp) throws IOException {
        for (String info : List.of("{\"format\":2,\"app\":\"19.1\",\"kind\":\"CLONE\"}", "{\"format\":2,\"app\":\"19.1\",\"kind\":\"LA\"}")) {
            Path f = pack(tmp.resolve("x.jcrawl"), info, Map.of());
            String said = assertThrows(IOException.class, () -> Pack.open(f, TwoMachines.PASS, tmp)).getMessage();
            assertTrue(said.contains("Cập nhật JCrawl ở máy này"), said);
        }
    }

    @Test
    void theSheetLinkAndItsPasswordStayAtHome(@TempDir Path tmp) throws IOException {
        Path project = Files.createDirectories(tmp.resolve("Du an"));
        Files.writeString(project.resolve("du-an.json"),
                "{\"name\":\"Du an\",\"sync\":{\"sheetUrl\":\"https://sheet.example/BI-MAT\",\"sheetPass\":\"BI-MAT\"}}");
        Files.createDirectories(project.resolve("excel-chuan"));
        Files.writeString(project.resolve("excel-chuan/Danh sách.xlsx"), "xlsx");
        try (Side p = new Side(project.resolve("cha"), TwoMachines.PC)) {
            p.get("/api/a");
            Path there = TwoMachines.carry(p, tmp, "con").getParent();
            assertEquals("Du an", Json.parseObject(Files.readString(there.resolve("du-an.json"))).get("name"));
            assertFalse(Files.readString(there.resolve("du-an.json")).contains("BI-MAT"));
            assertEquals("xlsx", Files.readString(there.resolve("excel-chuan/Danh sách.xlsx")));
        }
    }

    /** The parent waits for a child only when there is a file to carry. */
    @Test
    void noFileNoChild(@TempDir Path tmp) {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            p.get("/api/a");
            Clones.Options o = new Clones.Options("Laptop", true, null);
            assertThrows(RuntimeException.class, () -> p.e.whileStill(() -> Clones.carry(tmp.resolve("khong-co/x.jcrawl"), TwoMachines.PASS,
                    List.of(p.dir), TwoMachines.PC, o)));
            assertTrue(Clones.children(p.dir).isEmpty());
        }
    }
}
