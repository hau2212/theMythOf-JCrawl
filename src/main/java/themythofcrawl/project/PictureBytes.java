package themythofcrawl.project;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Set;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * V_16.19 (W4): a picture as bytes. A client gets the picture and nothing else: not where and with what it was taken, no small copy of
 * what it showed before it was cut, nothing that stands behind its end (some programs leave the old picture there).
 */
public final class PictureBytes {
    /** Parts of a PNG that say how it looks. Everything else is about it, or another picture. */
    private static final Set<String> PNG_LOOKS = Set.of("IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM", "sRGB", "sBIT", "bKGD", "pHYs");

    private PictureBytes() {
    }

    /** The picture the right way up, null = this is none. */
    public static BufferedImage decode(byte[] b) {
        try {
            BufferedImage i = b == null ? null : ImageIO.read(new ByteArrayInputStream(b));
            return i == null ? null : upright(i, orientation(b));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    public static byte[] png(BufferedImage i) {
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            if (!ImageIO.write(i, "png", o)) {               // more colours than a PNG has: a print, a scan
                BufferedImage c = new BufferedImage(i.getWidth(), i.getHeight(), i.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
                Graphics2D g = c.createGraphics();
                g.drawImage(i, 0, 0, null);
                g.dispose();
                o.reset();
                ImageIO.write(c, "png", o);
            }
            return o.toByteArray();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static boolean isPng(byte[] b) {
        return b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
    }

    static boolean isJpeg(byte[] b) {
        return b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8;
    }

    /** The same picture without what is not seen; the same bytes when there is nothing to take out. Null = this is no picture. */
    public static byte[] clean(byte[] b) {
        if (b == null) {
            return null;
        }
        byte[] c = isPng(b) ? png(b) : isJpeg(b) && orientation(b) == 1 ? jpeg(b) : null;
        if (c != null) {
            return c;
        }
        BufferedImage i = decode(b);                         // another kind, broken, or lying on its side: painted anew
        try {
            return i == null ? null : isJpeg(b) ? jpeg(i) : png(i);
        } catch (RuntimeException e) {
            return null;                                     // it could be opened, but its colours lead nowhere
        }
    }

    private static int int4(byte[] b, int at) {
        return (b[at] & 0xFF) << 24 | (b[at + 1] & 0xFF) << 16 | (b[at + 2] & 0xFF) << 8 | b[at + 3] & 0xFF;
    }

    private static int int2(byte[] b, int at) {
        return (b[at] & 0xFF) << 8 | b[at + 1] & 0xFF;
    }

    /** Null = it is not put together as it should be. */
    private static byte[] png(byte[] b) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(b.length);
        o.write(b, 0, 8);
        int at = 8;
        while (at + 12 <= b.length) {
            int n = int4(b, at);
            if (n < 0 || n > b.length - at - 12) {
                return null;
            }
            String kind = new String(b, at + 4, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
            if (PNG_LOOKS.contains(kind)) {
                o.write(b, at, n + 12);
            }
            if (kind.equals("IEND")) {
                return o.size() == b.length ? b : o.toByteArray();
            }
            at += n + 12;
        }
        return null;
    }

    /** Null = it is not put together as it should be. */
    private static byte[] jpeg(byte[] b) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(b.length);
        o.write(b, 0, 2);
        int at = 2;
        while (at + 2 <= b.length) {
            if ((b[at] & 0xFF) != 0xFF) {
                return null;
            }
            int m = b[at + 1] & 0xFF;
            if (m == 0xFF) {
                at++;                                        // a filling byte
                continue;
            }
            if (m == 0xD9) {
                o.write(b, at, 2);
                return o.size() == b.length ? b : o.toByteArray();
            }
            if (m == 0x01 || m >= 0xD0 && m <= 0xD7) {
                o.write(b, at, 2);
                at += 2;
                continue;
            }
            if (at + 4 > b.length || int2(b, at + 2) < 2 || at + 2 + int2(b, at + 2) > b.length) {
                return null;
            }
            int n = 2 + int2(b, at + 2);
            boolean about = m >= 0xE0 && m <= 0xEF || m == 0xFE;
            if (!about || m == 0xE0 && plain(b, at, n) || m == 0xEE && word(b, at + 4, "Adobe")) {
                o.write(b, at, n);
            }
            at += n;
            if (m == 0xDA) {
                int from = at;
                while (at + 1 < b.length && ((b[at] & 0xFF) != 0xFF || b[at + 1] == 0 || (b[at + 1] & 0xFF) >= 0xD0 && (b[at + 1] & 0xFF) <= 0xD7)) {
                    at++;
                }
                o.write(b, from, at - from);
            }
        }
        return null;
    }

    /** The beginning every JPEG has, without a small copy of the picture in it. */
    private static boolean plain(byte[] b, int at, int n) {
        return n == 18 && word(b, at + 4, "JFIF\0") && b[at + 16] == 0 && b[at + 17] == 0;
    }

    private static boolean word(byte[] b, int at, String s) {
        for (int i = 0; i < s.length(); i++) {
            if (at + i >= b.length || b[at + i] != s.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ which way up
    /** 1 to 8 as a camera writes it, 1 = as it is. */
    static int orientation(byte[] b) {
        if (!isJpeg(b)) {
            return 1;
        }
        int at = 2;
        while (at + 4 <= b.length && (b[at] & 0xFF) == 0xFF) {
            int m = b[at + 1] & 0xFF, n = int2(b, at + 2);
            if (m == 0xDA || m == 0xD9 || n < 2 || at + 2 + n > b.length) {
                return 1;
            }
            if (m == 0xE1 && word(b, at + 4, "Exif\0\0")) {
                return turned(b, at + 10, at + 2 + n);
            }
            at += 2 + n;
        }
        return 1;
    }

    private static int turned(byte[] b, int from, int to) {
        if (from + 8 > to || b[from] != b[from + 1] || b[from] != 'I' && b[from] != 'M') {
            return 1;
        }
        boolean small = b[from] == 'I';
        long first = number(b, from + 4, 4, small);
        if (first < 8 || from + first + 2 > to) {
            return 1;
        }
        int at = from + (int) first;
        long many = number(b, at, 2, small);
        for (int i = 0; i < many && at + 14 + 12 * i <= to; i++) {
            int e = at + 2 + 12 * i;
            if (number(b, e, 2, small) == 0x0112) {
                long v = number(b, e + 8, 2, small);
                return v >= 1 && v <= 8 ? (int) v : 1;
            }
        }
        return 1;
    }

    private static long number(byte[] b, int at, int n, boolean small) {
        long v = 0;
        for (int i = 0; i < n; i++) {
            v = v << 8 | b[at + (small ? n - 1 - i : i)] & 0xFF;
        }
        return v;
    }

    private static BufferedImage upright(BufferedImage in, int how) {
        if (how == 1) {
            return in;
        }
        int w = in.getWidth(), h = in.getHeight();
        BufferedImage out = new BufferedImage(how > 4 ? h : w, how > 4 ? w : h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(in, switch (how) {
            case 2 -> new java.awt.geom.AffineTransform(-1, 0, 0, 1, w, 0);
            case 3 -> new java.awt.geom.AffineTransform(-1, 0, 0, -1, w, h);
            case 4 -> new java.awt.geom.AffineTransform(1, 0, 0, -1, 0, h);
            case 5 -> new java.awt.geom.AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new java.awt.geom.AffineTransform(0, 1, -1, 0, h, 0);
            case 7 -> new java.awt.geom.AffineTransform(0, -1, -1, 0, h, w);
            default -> new java.awt.geom.AffineTransform(0, -1, 1, 0, 0, w);
        }, null);
        g.dispose();
        return out;
    }

    private static byte[] jpeg(BufferedImage i) {
        BufferedImage rgb = i.getType() == BufferedImage.TYPE_INT_RGB ? i : new BufferedImage(i.getWidth(), i.getHeight(), BufferedImage.TYPE_INT_RGB);
        if (rgb != i) {
            Graphics2D g = rgb.createGraphics();
            g.drawImage(i, 0, 0, null);
            g.dispose();
        }
        ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream s = new MemoryCacheImageOutputStream(o)) {
            ImageWriteParam p = w.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(0.92f);
            w.setOutput(s);
            w.write(null, new IIOImage(rgb, null, null), p);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        } finally {
            w.dispose();
        }
        return o.toByteArray();
    }
}
