package themythofcrawl.project;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;

/**
 * V_16.19 (W4): how a picture of a question goes to the client: cut, parts covered, something framed, an arrow, words. The picture in the
 * project stays as it is; the client gets a new one with all of this painted into it, so what is covered is not in the file at all.
 * It counts for every file for a client, whichever design. Points are pixels of the picture in the project.
 *
 * @param width  of the picture this was made for; for another one it cannot be used
 * @param crop   what is left of it, null = all
 * @param marks  painted one after another
 */
public record PictureLook(int width, int height, Box crop, List<Mark> marks) {
    public static final int MARKS = 200, WORDS = 120;
    /** Somebody covered something here, but it cannot be read (a newer JCrawl, a broken file): the picture must not go out as it was. */
    public static final PictureLook UNREADABLE = new PictureLook(0, 0, null, List.of());

    static final Color COVER = new Color(0x11, 0x18, 0x27), MARK = new Color(0xDC, 0x26, 0x26);

    public enum Kind {
        COVER, FRAME, ARROW, WORDS
    }

    public record Box(int x, int y, int w, int h) {
    }

    /** From one point to another; for {@link Kind#WORDS} only the first one counts, for {@link Kind#ARROW} the second is the point of it. */
    public record Mark(Kind kind, int x1, int y1, int x2, int y2, String text) {
    }

    /** Which record of the project it is. */
    public static String id(String question, String picture) {
        return SyncRecord.PICTURE + ":" + key(question, picture);
    }

    public static String key(String question, String picture) {
        return question + "/" + picture;
    }

    public boolean none() {
        return this != UNREADABLE && crop == null && marks.isEmpty();
    }

    /** Another one when anything of it is another; for a page or a table that keeps small pictures. */
    public String sign() {
        return Integer.toHexString(Json.write(toMap()).hashCode());
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("w", (long) width);
        m.put("h", (long) height);
        if (crop != null) {
            m.put("crop", List.of((long) crop.x, (long) crop.y, (long) crop.w, (long) crop.h));
        }
        m.put("marks", marks.stream().map(k -> List.<Object>of(k.kind.name(), (long) k.x1, (long) k.y1, (long) k.x2, (long) k.y2, k.text)).toList());
        return m;
    }

    /** @throws IllegalArgumentException when any of it is not understood: a part of what is covered is worse than nothing */
    public static PictureLook of(Map<String, Object> m) {
        int w = whole(m.get("w")), h = whole(m.get("h"));
        if (w < 1 || h < 1) {
            throw new IllegalArgumentException("size");
        }
        Box crop = null;
        if (m.get("crop") != null) {
            List<Object> c = list(m.get("crop"), 4);
            int x = Math.clamp(whole(c.get(0)), 0, w - 1), y = Math.clamp(whole(c.get(1)), 0, h - 1);
            int cw = Math.min(whole(c.get(2)), w - x), ch = Math.min(whole(c.get(3)), h - y);
            if (cw < 1 || ch < 1) {
                throw new IllegalArgumentException("crop");
            }
            crop = cw == w && ch == h ? null : new Box(x, y, cw, ch);
        }
        List<Mark> l = new ArrayList<>();
        if (!(m.get("marks") instanceof List<?> marks) || marks.size() > MARKS) {
            throw new IllegalArgumentException("marks");
        }
        for (Object o : marks) {
            List<Object> k = list(o, 6);
            Kind kind = Kind.valueOf(String.valueOf(k.get(0)));
            int x1 = Math.clamp(whole(k.get(1)), 0, w), y1 = Math.clamp(whole(k.get(2)), 0, h), x2 = Math.clamp(whole(k.get(3)), 0, w), y2 = Math.clamp(whole(k.get(4)), 0, h);
            String text = Text.nz(String.valueOf(k.get(5))).replaceAll("\\s+", " ").strip();
            if (kind == Kind.WORDS && text.isEmpty()) {
                continue;
            }
            text = kind != Kind.WORDS ? "" : text.length() > WORDS ? text.substring(0, WORDS) : text;
            boolean box = kind == Kind.COVER || kind == Kind.FRAME;
            l.add(box ? new Mark(kind, Math.min(x1, x2), Math.min(y1, y2), Math.max(x1, x2), Math.max(y1, y2), text) : new Mark(kind, x1, y1, x2, y2, text));
        }
        return new PictureLook(w, h, crop, List.copyOf(l));
    }

    private static List<Object> list(Object o, int n) {
        if (!(o instanceof List<?> l) || l.size() != n || l.stream().anyMatch(java.util.Objects::isNull)) {
            throw new IllegalArgumentException("list");
        }
        return new ArrayList<>(l);
    }

    private static int whole(Object o) {
        if (!(o instanceof Number n) || Double.isNaN(n.doubleValue()) || Math.abs(n.doubleValue()) > 1e6) {
            throw new IllegalArgumentException("number");
        }
        return (int) Math.round(n.doubleValue());
    }

    /** What the project says about all its pictures: {@link #key} to look. */
    static Map<String, PictureLook> of(java.util.Collection<SyncRecord> records) {
        Map<String, PictureLook> m = new LinkedHashMap<>();
        for (SyncRecord r : records) {
            if (SyncRecord.PICTURE.equals(r.type()) && !r.deleted()) {
                PictureLook l;
                try {
                    l = of(r.data());
                } catch (RuntimeException e) {
                    l = UNREADABLE;
                }
                if (!l.none()) {
                    m.put(r.id().substring(SyncRecord.PICTURE.length() + 1), l);
                }
            }
        }
        return m;
    }

    // ------------------------------------------------------------------ painting
    /** One thousandth of the longer side: lines and letters are as large in a small picture as in a large one. */
    private double unit() {
        return Math.max(1, Math.max(width, height) / 1000.0);
    }

    /** What the client gets, a PNG. Null = this cannot be done to that picture, and then the picture must not go out. */
    public byte[] paint(byte[] picture) {
        try {
            BufferedImage i = this == UNREADABLE ? null : paint(PictureBytes.decode(picture));
            return i == null ? null : PictureBytes.png(i);
        } catch (RuntimeException e) {
            return null;                                     // a broken picture
        }
    }

    /** Null = this cannot be done to that picture. */
    public BufferedImage paint(BufferedImage in) {
        if (in == null || in.getWidth() != width || in.getHeight() != height) {
            return null;
        }
        Box c = crop == null ? new Box(0, 0, width, height) : crop;
        // without see-through parts: what was under them would still be in the file
        BufferedImage out = new BufferedImage(c.w, c.h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, c.w, c.h);
        g.translate(-c.x, -c.y);
        g.drawImage(in, 0, 0, null);
        for (Mark m : marks) {
            mark(g, m);
        }
        g.dispose();
        return out;
    }

    private void mark(Graphics2D g, Mark m) {
        double u = unit();
        int line = Math.max(2, (int) Math.round(3 * u));
        boolean soft = m.kind == Kind.ARROW || m.kind == Kind.WORDS;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, soft ? RenderingHints.VALUE_ANTIALIAS_ON : RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setColor(m.kind == Kind.COVER ? COVER : MARK);
        int w = Math.max(1, m.x2 - m.x1), h = Math.max(1, m.y2 - m.y1);
        switch (m.kind) {
            case COVER -> g.fillRect(m.x1, m.y1, w, h);
            case FRAME -> {
                int s = Math.max(1, Math.min(line, Math.min(w, h) / 2));
                g.fillRect(m.x1, m.y1, w, s);
                g.fillRect(m.x1, m.y1 + h - s, w, s);
                g.fillRect(m.x1, m.y1, s, h);
                g.fillRect(m.x1 + w - s, m.y1, s, h);
            }
            case ARROW -> {
                double way = Math.atan2(m.y2 - m.y1, m.x2 - m.x1), far = Math.min(16 * u, Math.max(6, 0.5 * Math.hypot(m.x2 - m.x1, m.y2 - m.y1)));
                Path2D p = new Path2D.Double();
                p.moveTo(m.x1, m.y1);
                p.lineTo(m.x2, m.y2);
                p.moveTo(m.x2 - far * Math.cos(way - 0.5), m.y2 - far * Math.sin(way - 0.5));
                p.lineTo(m.x2, m.y2);
                p.lineTo(m.x2 - far * Math.cos(way + 0.5), m.y2 - far * Math.sin(way + 0.5));
                g.setStroke(new BasicStroke(line, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(p);
            }
            case WORDS -> words(g, m, u);
        }
    }

    private void words(Graphics2D g, Mark m, double u) {
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        FontRenderContext at = g.getFontRenderContext();
        Font f = font(m.text).deriveFont((float) (20 * u));
        double wide = f.getStringBounds(m.text, at).getWidth(), most = 0.96 * width - 18 * u;
        if (wide > most) {
            f = f.deriveFont((float) (f.getSize2D() * Math.max(0.2, most / wide)));
            wide = f.getStringBounds(m.text, at).getWidth();
        }
        double w = wide + 18 * u, h = 1.6 * f.getSize2D();
        double x = Math.clamp(m.x1, 0.0, Math.max(0, width - w)), y = Math.clamp(m.y1, 0.0, Math.max(0, height - h));
        g.fill(new Rectangle2D.Double(x, y, w, h));
        g.setColor(Color.WHITE);
        g.setFont(f);
        g.drawString(m.text, (float) (x + 9 * u), (float) (y + 1.15 * f.getSize2D()));
    }

    /** The one the page draws with too; another one when it lacks a letter. */
    private static Font font(String text) {
        return Own.FONT != null && Own.FONT.canDisplayUpTo(text) < 0 ? Own.FONT : new Font(Font.DIALOG, Font.BOLD, 12);
    }

    private static final class Own {
        static final Font FONT = read();

        private static Font read() {
            try (InputStream in = PictureLook.class.getResourceAsStream("/fonts/BeVietnamPro-SemiBold.ttf")) {
                return in == null ? null : Font.createFont(Font.TRUETYPE_FONT, in);
            } catch (IOException | java.awt.FontFormatException e) {
                return null;
            }
        }
    }
}
