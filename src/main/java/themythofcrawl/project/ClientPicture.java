package themythofcrawl.project;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import themythofcrawl.client.ClientBook;

/**
 * V_16.25: a picture as it goes to the client. The bytes of the project stay as they are, only what nobody sees is taken out of them; one that is
 * wider than any screen shows is made smaller, and then it is a PNG: letters stay sharp. What is covered is painted in, as everywhere.
 */
public final class ClientPicture {
    /** Wider or higher ones are made smaller. */
    public static final int MOST = 2560;
    /** Letters smaller than this share of what they were are hard to read. */
    public static final double SMALL = 0.7;
    private static final int GRID = 12, PHONE = 390;

    public record Ready(byte[] data, String ext, int w, int h) {
    }

    private ClientPicture() {
    }

    /** @param look null = as it is. Null = this is no picture, or what is covered in it cannot be read: it must not go out */
    public static Ready ready(byte[] source, PictureLook look) {
        byte[] b = look == null ? PictureBytes.clean(source) : look.paint(source);
        int[] wh = b == null ? null : size(b);
        if (wh == null) {
            return null;
        }
        if (Math.max(wh[0], wh[1]) > MOST) {
            BufferedImage i = PictureBytes.decode(b);
            if (i == null) {
                return null;
            }
            double k = MOST / (double) Math.max(wh[0], wh[1]);
            byte[] s = PictureBytes.png(smaller(i, Math.max(1, (int) Math.round(i.getWidth() * k)), Math.max(1, (int) Math.round(i.getHeight() * k))));
            if (s.length < b.length || !PictureBytes.isJpeg(b)) {                    // a photo is smaller as it was
                return ready(s, null);
            }
        }
        return new Ready(b, PictureBytes.isJpeg(b) ? "jpeg" : "png", wh[0], wh[1]);
    }

    /** What the client has put in: also kinds only Office knows. Null = nothing can be shown of it. */
    public static Ready theirs(byte[] source, String ext) {
        Ready r = ready(source, null);
        if (r != null || source == null || source.length < 44 || !ext.equals("emf")) {
            return r;
        }
        int w = (whole(source, 32) - whole(source, 24)) * 96 / 2540, h = (whole(source, 36) - whole(source, 28)) * 96 / 2540;     // hundredths of a millimetre
        return w < 1 || h < 1 || w > 20_000 || h > 20_000 ? null : new Ready(source, "emf", w, h);
    }

    private static int whole(byte[] b, int at) {
        return b[at] & 0xFF | (b[at + 1] & 0xFF) << 8 | (b[at + 2] & 0xFF) << 16 | b[at + 3] << 24;
    }

    /** Width and height without reading all of it, null = no picture. */
    public static int[] size(byte[] b) {
        try (ImageInputStream s = ImageIO.createImageInputStream(new ByteArrayInputStream(b))) {
            Iterator<ImageReader> i = ImageIO.getImageReaders(s);
            if (!i.hasNext()) {
                return null;
            }
            ImageReader r = i.next();
            try {
                r.setInput(s, true, true);
                return new int[] {r.getWidth(0), r.getHeight(0)};
            } finally {
                r.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** In steps of a half: no line of the picture is left out, as it is when that is done at once. */
    static BufferedImage smaller(BufferedImage in, int w, int h) {
        BufferedImage now = in;
        int kind = in.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        while (now.getWidth() > w || now.getHeight() > h || now == in) {
            int x = Math.max(w, now.getWidth() / 2), y = Math.max(h, now.getHeight() / 2);
            BufferedImage out = new BufferedImage(x, y, kind);
            Graphics2D g = out.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(now, 0, 0, x, y, null);
            g.dispose();
            now = out;
        }
        return now;
    }

    /** How large letters are in the file of the client, 1 = as large as they were. A phone has two or three points for each one of its letters. */
    public static double letters(int w, int h) {
        double shown = Math.min(1, Math.min(ClientBook.PICW / (double) w, ClientBook.PICH / (double) h));
        boolean phone = h > w * 1.5 && w >= 640;
        return phone ? Math.min(1, shown * w / PHONE) : shown;
    }

    // ------------------------------------------------------------------ is it the same picture
    /** Rough: 12 x 12 fields of grey. Excel may pack a picture anew when it saves; it is still the same one. "" = cannot be said. */
    public static String look(byte[] b) {
        BufferedImage i = PictureBytes.decode(b);
        if (i == null) {
            return "";
        }
        BufferedImage s = smaller(i, Math.min(GRID, i.getWidth()), Math.min(GRID, i.getHeight()));
        StringBuilder t = new StringBuilder();
        for (int y = 0; y < GRID; y++) {
            for (int x = 0; x < GRID; x++) {
                int p = s.getRGB(x * s.getWidth() / GRID, y * s.getHeight() / GRID), a = p >>> 24;
                int v = ((p >> 16 & 0xFF) * 3 + (p >> 8 & 0xFF) * 6 + (p & 0xFF)) / 10 * a / 255 + 255 - a;
                t.append(String.format("%02x", Math.min(255, v)));
            }
        }
        return t.toString();
    }

    public static boolean alike(String a, String b) {
        if (a.length() != GRID * GRID * 2 || b.length() != a.length()) {
            return false;
        }
        int all = 0, most = 0;
        for (int i = 0; i < a.length(); i += 2) {
            int d = Math.abs(Integer.parseInt(a.substring(i, i + 2), 16) - Integer.parseInt(b.substring(i, i + 2), 16));
            all += d;
            most = Math.max(most, d);
        }
        return all <= GRID * GRID * 3 && most <= 24;
    }

    // ------------------------------------------------------------------ the part that matters
    /**
     * A proposal for "Cắt lấy phần chính": what somebody has framed or pointed at, with room around it; else without the empty edges. Null = there is
     * nothing to be won. It is never cut unless the user says so.
     */
    public static PictureLook.Box part(BufferedImage i, PictureLook look) {
        int w = i.getWidth(), h = i.getHeight();
        if (letters(w, h) >= 0.95) {
            return null;
        }
        int[] b = busy(i);
        if (look != null && look != PictureLook.UNREADABLE) {
            int x1 = w, y1 = h, x2 = 0, y2 = 0;
            for (PictureLook.Mark m : look.marks()) {
                if (m.kind() == PictureLook.Kind.FRAME || m.kind() == PictureLook.Kind.ARROW) {
                    x1 = Math.min(x1, Math.min(m.x1(), m.x2()));
                    y1 = Math.min(y1, Math.min(m.y1(), m.y2()));
                    x2 = Math.max(x2, Math.max(m.x1(), m.x2()));
                    y2 = Math.max(y2, Math.max(m.y1(), m.y2()));
                }
            }
            if (x2 > x1 && y2 > y1) {
                int cw = Math.min(w, Math.max(ClientBook.PICW, x2 - x1 + 160)), ch = Math.min(h, Math.max(Math.min(ClientBook.PICH, h), y2 - y1 + 160));
                int x = Math.clamp((x1 + x2 - cw) / 2, 0, w - cw), y = Math.clamp((y1 + y2 - ch) / 2, 0, h - ch);
                b = new int[] {x, y, cw, ch};
            }
        }
        boolean won = letters(b[2], b[3]) >= letters(w, h) * 1.1;
        return won ? new PictureLook.Box(b[0], b[1], b[2], b[3]) : null;
    }

    /** Without the edges in which nothing happens: x, y, width, height. */
    private static int[] busy(BufferedImage i) {
        int w = i.getWidth(), h = i.getHeight(), left = 0, right = w, top = 0, bottom = h, step = Math.max(1, Math.max(w, h) / 1200);
        int[] row = new int[w * 1];
        while (top < bottom - 1 && even(i, 0, top, w, 1, row, step)) {
            top++;
        }
        while (bottom > top + 1 && even(i, 0, bottom - 1, w, 1, row, step)) {
            bottom--;
        }
        int[] col = new int[Math.max(1, bottom - top)];
        while (left < right - 1 && even(i, left, top, 1, bottom - top, col, step)) {
            left++;
        }
        while (right > left + 1 && even(i, right - 1, top, 1, bottom - top, col, step)) {
            right--;
        }
        int room = 16, x = Math.max(0, left - room), y = Math.max(0, top - room);
        return new int[] {x, y, Math.min(w, right + room) - x, Math.min(h, bottom + room) - y};
    }

    private static boolean even(BufferedImage i, int x, int y, int w, int h, int[] to, int step) {
        i.getRGB(x, y, w, h, to, 0, w);
        int n = w * h, first = to[0];
        for (int k = 0; k < n; k += step) {
            int p = to[k];
            if (Math.abs((p >> 16 & 0xFF) - (first >> 16 & 0xFF)) + Math.abs((p >> 8 & 0xFF) - (first >> 8 & 0xFF)) + Math.abs((p & 0xFF) - (first & 0xFF)) > 24) {
                return false;
            }
        }
        return true;
    }
}
