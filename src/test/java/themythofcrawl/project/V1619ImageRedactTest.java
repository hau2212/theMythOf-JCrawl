package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;
import themythofcrawl.core.Json;
import themythofcrawl.project.PictureLook.Kind;
import themythofcrawl.project.PictureLook.Mark;

/** V_16.19 (W4): what is covered in a picture for the client is not in the file at all, nor is anything else that is not seen in it. */
class V1619ImageRedactTest {
    private static final int COVER = 0x111827, RED = 0xDC2626;

    /** Every point another colour, so that nothing of the old picture can be taken for something else. */
    private static BufferedImage noise(int w, int h, int type) {
        BufferedImage i = new BufferedImage(w, h, type);
        Random r = new Random(w * 31L + h);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                i.setRGB(x, y, 0xFF000000 | r.nextInt(0x1000000) | 0x010101);
            }
        }
        return i;
    }

    private static byte[] file(BufferedImage i, String kind) {
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            assertTrue(ImageIO.write(i, kind, o), kind);
            return o.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static BufferedImage read(byte[] b) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(b));
    }

    private static PictureLook look(int w, int h, PictureLook.Box crop, Mark... m) {
        return new PictureLook(w, h, crop, List.of(m));
    }

    private static Mark cover(int x1, int y1, int x2, int y2) {
        return new Mark(Kind.COVER, x1, y1, x2, y2, "");
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] p : parts) {
            o.writeBytes(p);
        }
        return o.toByteArray();
    }

    private static byte[] cut(byte[] b, int from, int to) {
        return java.util.Arrays.copyOfRange(b, from, to);
    }

    private static boolean holds(byte[] b, String word) {
        return new String(b, StandardCharsets.ISO_8859_1).contains(word);
    }

    @Test
    void whatIsCoveredIsOneColourToTheLastPointAndTheRestIsAsItWas() throws Exception {
        for (int type : new int[] {BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_INT_ARGB, BufferedImage.TYPE_3BYTE_BGR, BufferedImage.TYPE_4BYTE_ABGR}) {
            BufferedImage was = noise(160, 90, type);
            BufferedImage now = read(look(160, 90, null, cover(20, 10, 70, 40), cover(100, 60, 160, 90), cover(5, 5, 5, 5)).paint(file(was, "png")));
            assertEquals(160, now.getWidth());
            assertEquals(90, now.getHeight());
            for (int y = 0; y < 90; y++) {
                for (int x = 0; x < 160; x++) {
                    boolean in = x >= 20 && x < 70 && y >= 10 && y < 40 || x >= 100 && y >= 60 || x == 5 && y == 5;
                    assertEquals(in ? COVER : was.getRGB(x, y) & 0xFFFFFF, now.getRGB(x, y) & 0xFFFFFF, type + ": " + x + "," + y);
                }
            }
        }
    }

    @Test
    void whatWasUnderTheCoverOrCutOffIsNowhereInTheBytes() throws Exception {
        // the same picture with another secret under the cover gives the same file
        BufferedImage a = noise(300, 200, BufferedImage.TYPE_INT_RGB), b = noise(300, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.setColor(Color.PINK);
        g.fillRect(50, 60, 100, 30);
        g.fillRect(0, 150, 300, 50);
        g.dispose();
        PictureLook l = look(300, 200, new PictureLook.Box(0, 0, 300, 150), cover(50, 60, 150, 90), new Mark(Kind.FRAME, 40, 50, 200, 120, ""), new Mark(Kind.ARROW, 280, 20, 160, 70, ""), new Mark(Kind.WORDS, 200, 10, 0, 0, "Xem ở đây"));
        byte[] x = l.paint(file(a, "png")), y = l.paint(file(b, "png"));
        assertArrayEquals(x, y);
        assertEquals(150, read(x).getHeight());
        assertSame(x, PictureBytes.clean(x), "nothing but the picture is in it");
    }

    @Test
    void seeThroughPartsAreFilledSoThatNothingCanBeMadeVisibleAgain() throws Exception {
        BufferedImage i = new BufferedImage(60, 40, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 40; y++) {
            for (int x = 0; x < 60; x++) {
                i.setRGB(x, y, x < 30 ? 0x00123456 : 0x80FF0000);
            }
        }
        BufferedImage now = read(look(60, 40, null, cover(50, 30, 60, 40)).paint(file(i, "png")));
        assertFalse(now.getColorModel().hasAlpha());
        assertEquals(0xFFFFFF, now.getRGB(5, 5) & 0xFFFFFF);
        assertEquals(COVER, now.getRGB(55, 35) & 0xFFFFFF);
    }

    @Test
    void aPhotoOnItsSideIsCoveredWhereTheUserSawIt() throws Exception {
        for (int how = 1; how <= 8; how++) {
            // blocks of colour, as they lie in the file
            BufferedImage lies = new BufferedImage(96, 64, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = lies.createGraphics();
            for (int k = 0; k < 6; k++) {
                g.setColor(new Color(40 * k, 200 - 30 * k, k % 2 * 200));
                g.fillRect(k % 3 * 32, k / 3 * 32, 32, 32);
            }
            g.dispose();
            byte[] jpeg = turned(file(lies, "jpeg"), how, how % 2 == 0);
            assertEquals(how, PictureBytes.orientation(jpeg));
            BufferedImage up = PictureBytes.decode(jpeg), clean = read(PictureBytes.clean(jpeg));
            assertEquals(how > 4 ? 64 : 96, up.getWidth(), "" + how);
            assertEquals(up.getWidth(), clean.getWidth());
            assertEquals(1, PictureBytes.orientation(PictureBytes.clean(jpeg)));
            // the camera's rule, worked out by hand: where the first block of the file is seen
            int[] at = switch (how) {
                case 1 -> new int[] {16, 16};
                case 2 -> new int[] {80, 16};
                case 3 -> new int[] {80, 48};
                case 4 -> new int[] {16, 48};
                case 5 -> new int[] {16, 16};
                case 6 -> new int[] {48, 16};
                case 7 -> new int[] {48, 80};
                default -> new int[] {16, 80};
            };
            close(lies.getRGB(16, 16), up.getRGB(at[0], at[1]), "decode " + how);
            close(lies.getRGB(16, 16), clean.getRGB(at[0], at[1]), "clean " + how);
            BufferedImage now = read(look(up.getWidth(), up.getHeight(), null, cover(at[0] - 10, at[1] - 10, at[0] + 10, at[1] + 10)).paint(jpeg));
            assertEquals(COVER, now.getRGB(at[0], at[1]) & 0xFFFFFF);
            assertNull(how > 4 ? look(96, 64, null, cover(0, 0, 10, 10)).paint(jpeg) : null, "made for the picture as it lies, not as it is seen");
        }
    }

    private static void close(int a, int b, String what) {
        for (int k = 0; k < 24; k += 8) {
            assertTrue(Math.abs((a >> k & 255) - (b >> k & 255)) < 24, what + ": " + Integer.toHexString(a) + " " + Integer.toHexString(b));
        }
    }

    /** As a camera writes it, with a place and a name in it. */
    private static byte[] turned(byte[] jpeg, int how, boolean small) throws IOException {
        ByteArrayOutputStream t = new ByteArrayOutputStream();
        int[][] e = {{0x010F, 2, 8, 26}, {0x0112, 3, 1, how}};
        t.writeBytes((small ? "II" : "MM").getBytes(StandardCharsets.US_ASCII));
        two(t, 42, small);
        four(t, 8, small);
        two(t, e.length, small);
        for (int[] x : e) {
            two(t, x[0], small);
            two(t, x[1], small);
            four(t, x[2], small);
            if (x[1] == 3) {
                two(t, x[3], small);
                two(t, 0, small);
            } else {
                four(t, 38, small);
            }
        }
        four(t, 0, small);
        t.writeBytes("CAMERA9\0".getBytes(StandardCharsets.US_ASCII));
        return join(cut(jpeg, 0, 2), segment(0xE1, join("Exif\0\0".getBytes(StandardCharsets.US_ASCII), t.toByteArray())), cut(jpeg, 2, jpeg.length));
    }

    private static void two(ByteArrayOutputStream o, int v, boolean small) {
        o.write(small ? v : v >> 8);
        o.write(small ? v >> 8 : v);
    }

    private static void four(ByteArrayOutputStream o, int v, boolean small) {
        two(o, small ? v & 0xFFFF : v >>> 16, small);
        two(o, small ? v >>> 16 : v & 0xFFFF, small);
    }

    private static byte[] segment(int m, byte[] in) {
        return join(new byte[] {(byte) 0xFF, (byte) m, (byte) (in.length + 2 >> 8), (byte) (in.length + 2)}, in);
    }

    private static byte[] chunk(String kind, byte[] in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(o);
        d.writeInt(in.length);
        byte[] b = join(kind.getBytes(StandardCharsets.US_ASCII), in);
        d.write(b);
        CRC32 c = new CRC32();
        c.update(b);
        d.writeInt((int) c.getValue());
        return o.toByteArray();
    }

    @Test
    void nothingThatIsNotSeenGoesAlongWithAPicture() throws Exception {
        BufferedImage i = noise(48, 32, BufferedImage.TYPE_INT_RGB);
        byte[] png = file(i, "png"), end = cut(png, png.length - 12, png.length), before = cut(png, 0, png.length - 12), secret = "secret-MARK".getBytes(StandardCharsets.US_ASCII);
        // what other programs leave in a PNG, and the rest of the old picture after its end, as a tool for screenshots once did
        byte[] full = join(cut(before, 0, 33), chunk("tEXt", secret), chunk("iTXt", secret), chunk("zTXt", secret), chunk("eXIf", secret), chunk("tIME", new byte[7]), chunk("prVt", secret), chunk("acTL", secret), cut(before, 33, before.length),
                chunk("fdAT", secret), end, secret, png);
        byte[] c = PictureBytes.clean(full);
        assertFalse(holds(c, "MARK"));
        assertEquals(png.length, c.length);
        assertPoints(i, read(c));
        assertSame(png, PictureBytes.clean(png), "a picture with nothing else in it is left as it is");

        BufferedImage soft = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = soft.createGraphics();
        g.setColor(new Color(30, 120, 200));
        g.fillRect(8, 8, 40, 30);
        g.dispose();
        byte[] jpeg = file(soft, "jpeg");
        byte[] j = join(cut(jpeg, 0, 2), segment(0xE1, join("http://ns.adobe.com/xap/1.0/\0".getBytes(StandardCharsets.US_ASCII), secret)), segment(0xED, secret), segment(0xFE, secret), segment(0xE2, secret), cut(jpeg, 2, jpeg.length), secret, jpeg);
        byte[] k = PictureBytes.clean(j);
        assertFalse(holds(k, "MARK"));
        assertEquals(jpeg.length, k.length);
        assertPoints(read(jpeg), read(k));

        // a small copy of the picture in its beginning: the old one often stays there when a picture is changed
        byte[] jfif = join("JFIF\0".getBytes(StandardCharsets.US_ASCII), new byte[] {1, 1, 0, 0, 1, 0, 1, 2, 2}, "MARKMARKMARK".getBytes(StandardCharsets.US_ASCII));
        int first = 4 + ((jpeg[4] & 0xFF) << 8 | jpeg[5] & 0xFF);
        byte[] m = PictureBytes.clean(join(cut(jpeg, 0, 2), segment(0xE0, jfif), cut(jpeg, first, jpeg.length)));
        assertFalse(holds(m, "MARK"));
        assertPoints(read(jpeg), read(m));
        for (String kind : List.of("gif", "bmp")) {
            byte[] o = PictureBytes.clean(join(file(soft, kind), secret));
            assertTrue(PictureBytes.isPng(o), kind);
            assertFalse(holds(o, "MARK"));
        }
        assertNull(PictureBytes.clean("not a picture".getBytes(StandardCharsets.US_ASCII)));
        assertNull(PictureBytes.clean(new byte[0]));
        assertNull(PictureBytes.clean(null));
    }

    private static void assertPoints(BufferedImage a, BufferedImage b) {
        assertEquals(a.getWidth(), b.getWidth());
        assertEquals(a.getHeight(), b.getHeight());
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                assertEquals(a.getRGB(x, y), b.getRGB(x, y), x + "," + y);
            }
        }
    }

    /** Whatever is wrong with a picture: an answer, never a picture that was meant to be covered and is not. */
    @Test
    void brokenPicturesNeverGoOutUncovered() throws Exception {
        Random r = new Random(7);
        BufferedImage i = noise(40, 30, BufferedImage.TYPE_INT_RGB);
        PictureLook l = look(40, 30, null, cover(0, 0, 40, 15));
        int opened = 0;
        for (String kind : List.of("png", "jpeg", "gif", "bmp")) {
            byte[] whole = file(i, kind);
            for (int n = 0; n < 700; n++) {
                byte[] b = n % 3 == 0 ? cut(whole, 0, 1 + r.nextInt(whole.length)) : whole.clone();
                for (int k = n % 3 == 0 ? 3 : r.nextInt(6); k < 5; k++) {
                    b[r.nextInt(b.length)] = (byte) r.nextInt(256);
                }
                byte[] c = PictureBytes.clean(b);
                if (c != null) {
                    PictureBytes.decode(c);
                }
                byte[] o = l.paint(b);
                if (o != null) {
                    opened++;
                    BufferedImage now = read(o);
                    assertEquals(COVER, now.getRGB(0, 0) & 0xFFFFFF);
                    assertEquals(COVER, now.getRGB(39, 14) & 0xFFFFFF);
                }
            }
        }
        assertTrue(opened > 200, "" + opened);
    }

    @Test
    void aLookThatIsNotUnderstoodKeepsThePictureIn() throws Exception {
        byte[] p = file(noise(100, 50, BufferedImage.TYPE_INT_RGB), "png");
        PictureLook l = look(100, 50, new PictureLook.Box(10, 5, 60, 40), cover(1, 2, 30, 40), new Mark(Kind.WORDS, 20, 20, 0, 0, "Tên \"khách\" & <b>"));
        Map<String, Object> m = l.toMap();
        assertEquals(l, PictureLook.of(Json.parseObject(Json.write(m))), "as it comes back from a file");
        assertEquals(l.sign(), PictureLook.of(Json.parseObject(Json.write(m))).sign());
        for (String bad : List.of("{}", "{\"w\":100,\"h\":50}", "{\"w\":0,\"h\":50,\"marks\":[]}", "{\"w\":100,\"h\":50,\"marks\":[[\"BLUR\",1,1,9,9,\"\"]]}", "{\"w\":100,\"h\":50,\"marks\":[[\"COVER\",1,1,9]]}",
                "{\"w\":100,\"h\":50,\"marks\":[[\"COVER\",1,1,9,\"x\",\"\"]]}", "{\"w\":100,\"h\":50,\"marks\":[[\"COVER\",1,null,9,9,\"\"]]}", "{\"w\":100,\"h\":50,\"crop\":[1,2,3],\"marks\":[]}", "{\"w\":100,\"h\":50,\"crop\":[10,10,0,5],\"marks\":[]}",
                "{\"w\":100,\"h\":50,\"marks\":{}}")) {
            assertThrows(IllegalArgumentException.class, () -> PictureLook.of(Json.parseObject(bad)), bad);
            Map<String, PictureLook> all = PictureLook.of(List.of(SyncRecord.of("pic:q1/a.png", "", "", Json.parseObject(bad), "An")));
            assertSame(PictureLook.UNREADABLE, all.get("q1/a.png"), bad);
            assertNull(all.get("q1/a.png").paint(p));
        }
        assertNull(look(100, 51, null, cover(0, 0, 9, 9)).paint(p), "made for another picture");
        assertNull(l.paint("no picture".getBytes(StandardCharsets.US_ASCII)));
        assertNull(l.paint((byte[]) null));
        assertTrue(PictureLook.of(List.of(SyncRecord.of("pic:q1/a.png", "", "", look(100, 50, null).toMap(), "An"))).isEmpty(), "taken back: the picture as it is");
        // points outside are brought to the edge, a corner may come first
        PictureLook far = PictureLook.of(Json.parseObject("{\"w\":100,\"h\":50,\"crop\":[90,40,500,500],\"marks\":[[\"COVER\",120,60,80,-9,\"\"],[\"WORDS\",1,1,0,0,\"  \"]]}"));
        assertEquals(new PictureLook.Box(90, 40, 10, 10), far.crop());
        assertEquals(List.of(cover(80, 0, 100, 50)), far.marks());
        List<Object> many = new ArrayList<>();
        for (int i = 0; i <= PictureLook.MARKS; i++) {
            many.add(List.of("COVER", 1L, 1L, 2L, 2L, ""));
        }
        assertThrows(IllegalArgumentException.class, () -> PictureLook.of(Map.of("w", 9L, "h", 9L, "marks", many)));
    }

    @Test
    void wordsStayInThePictureHoweverLongAndWhereverTheyStand() throws Exception {
        String w = "Nhân viên chi nhánh khác vẫn xem được hồ sơ này của khách, kể cả khi đã đăng xuất khỏi hệ thống rồi mở lại đường dẫn cũ đó";
        BufferedImage white = new BufferedImage(500, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = white.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 500, 300);
        g.dispose();
        for (int[] at : new int[][] {{0, 0}, {500, 300}, {250, 150}, {499, 0}}) {
            for (String s : List.of(w, "Ở đây", "漢字 có chữ lạ")) {
                BufferedImage o = read(look(500, 300, null, new Mark(Kind.WORDS, at[0], at[1], 0, 0, s)).paint(file(white, "png")));
                int red = 0, bright = 0, left = 500, right = -1, top = 300, low = -1;
                for (int y = 0; y < 300; y++) {
                    for (int x = 0; x < 500; x++) {
                        if ((o.getRGB(x, y) & 0xFFFFFF) == RED) {
                            red++;
                            left = Math.min(left, x);
                            right = Math.max(right, x);
                            top = Math.min(top, y);
                            low = Math.max(low, y);
                        }
                    }
                }
                for (int y = top; y <= low; y++) {
                    for (int x = left; x <= right; x++) {
                        bright += (o.getRGB(x, y) & 0xFFFFFF) == 0xFFFFFF ? 1 : 0;
                    }
                }
                String what = s + " at " + at[0] + "," + at[1] + ": " + left + ".." + right + ", " + top + ".." + low;
                assertTrue(red > 100 && right - left > 20 && low - top >= 5, what);
                assertTrue(bright > 10 || s.length() > 60, "the letters are white: " + what);
                assertTrue(right <= 499 && low <= 299 && (at[0] < 500 || left > 0), what);
            }
        }
    }

    @Test
    @Speed
    void theBiggestPictureOfAScreenIsPaintedInNoTime() {
        BufferedImage i = new BufferedImage(5120, 2880, BufferedImage.TYPE_INT_RGB);
        byte[] b = file(i, "png");
        long t = System.nanoTime();
        assertNotNull(look(5120, 2880, null, cover(10, 10, 5000, 2000)).paint(b));
        assertTrue((System.nanoTime() - t) / 1_000_000 < 6000);
    }
}
