package themythofcrawl.ui;

import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * V_16.23 "Icon Nét": the pictures of the kinds of branches, all drawn on the same 16 x 16 field with one line of one thickness and
 * nothing filled in, so that none of them is louder than the next. Written as SVG paths (M L H V C A Z and their small letters), the
 * same ones as in docs/mockups/v16_23. {@code o x y r} is a circle.
 */
final class Glyphs {
    static final Stroke LINE = new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Map<String, Shape> OF = new HashMap<>();

    static {
        // where one is
        add("folder", "M2 12.5v-9h4.3l1.4 1.7H14v7.3z");
        add("folder-open", "M2 12.5v-9h4.3l1.4 1.7h4.8v2M2 12.5l2-5.3h10.6l-2 5.3z");
        add("page", "M4 2.5h8v11H4zM6 5.5h4M6 8h4M6 10.5h2.5");
        add("tab", "M2 12.5v-6h1.5v-3h4.5v3h6v6zM8 6.5v-3h4v3");
        add("sidebar", "M2.5 3h11v10h-11zM6.3 3v10");
        add("sidebar-less", "M2.5 3h11v10h-11zM6.3 3v10M10.9 6.2L9.1 8l1.8 1.8");
        add("sidebar-more", "M2.5 3h11v10h-11zM6.3 3v10M9.1 6.2L10.9 8L9.1 9.8");
        add("menu", "M3 4.5h10M3 8h10M3 11.5h10");
        add("link", "M6.9 9.1a2.5 2.5 0 0 1 0-3.5l1.9-1.9a2.5 2.5 0 0 1 3.5 3.5l-1 1M9.1 6.9a2.5 2.5 0 0 1 0 3.5l-1.9 1.9a2.5 2.5 0 0 1-3.5-3.5l1-1");
        add("home", "M2.5 7.5 8 3l5.5 4.5V13h-4V9.5h-3V13h-4z");
        add("layers", "M8 2.6 14 5.8 8 9 2 5.8zM2.3 9 8 12.1 13.7 9");
        add("sitemap", "M6 2.5h4v3.2H6zM2 10.3h4v3.2H2zM10 10.3h4v3.2h-4zM8 5.7V8M4 10.3V8h8v2.3");
        // what one touches
        add("button", "M4 2.5 12.5 8 8.7 8.9 6.7 12.5zM9.5 10l2.5 3");
        add("icon", "M2.5 3h11v10h-11zM2.8 11.8l3.4-3.4 2.4 2.4 2-2 2.7 2.7o5.9 6 .5");
        add("modal", "M2.5 10.5v-7h8M5.5 6h8v7h-8zM5.5 8.2h8");
        add("form", "M2.5 3.5h11v3h-11zM2.5 9.5h11v3h-11z");
        add("input", "M5 4.5H2.2v7H5M11 4.5h2.8v7H11M8 3v10M6.7 3h2.6M6.7 13h2.6");
        add("search", "o7 7 4M10 10l3.5 3.5");
        add("dropdown", "M2.2 4h11.6v8H2.2zM8 6.9l1.4 1.5 1.4-1.5M4.4 8h1");
        add("toggle", "M5.3 4.6h5.4a3.4 3.4 0 0 1 0 6.8H5.3a3.4 3.4 0 0 1 0-6.8zo10.6 8 1.2");
        add("upload", "M8 10.2V2.8M5 5.7l3-3 3 3M2.8 10.3v2.9h10.4v-2.9");
        add("download", "M8 2.6V10M5 7.1l3 3 3-3M2.8 10.3v2.9h10.4v-2.9");
        // what it is about
        add("user", "o8 5.5 2.6M3 13.2c.5-2.7 2.4-4 5-4s4.5 1.3 5 4");
        add("users", "o6 5.7 2.3M1.7 13c.4-2.5 2-3.7 4.3-3.7s3.9 1.2 4.3 3.7M10.3 3.6a2.3 2.3 0 0 1 0 4.2M12 9.7c1.4.5 2.1 1.6 2.3 3.3");
        add("cart", "M2 3h2l1.6 7h6.6L13.5 5H4.6o6.5 12.8 .5o11.3 12.8 .5");
        add("credit-card", "M2 3.8h12v8.4H2zM2 6.8h12M4.5 9.8h2.3");
        add("receipt", "M3.5 2.4h9v11.2l-2.2-1.4L8 13.6l-2.3-1.4-2.2 1.4zM6 5.4h4M6 8.2h4");
        add("bell", "M4.2 11V7.1a3.8 3.8 0 0 1 7.6 0V11l1.3 .9H2.9zM7 14h2");
        add("mail", "M2 3.8h12v8.4H2zM2.4 4.3 8 8.8l5.6-4.5");
        add("chat", "M2.5 3h11v7.6H7.6l-3 2.9v-2.9H2.5z");
        add("cloud", "M4.6 12.5a2.9 2.9 0 0 1-.4-5.8 3.9 3.9 0 0 1 7.5-.6 3.2 3.2 0 0 1-.1 6.4z");
        add("crop", "M4.5 1.5v10h10M1.5 4.5h10v10");
        add("picture", "M2 3h12v10H2zM2.4 11.6l3.5-3.8 2.4 2.5 1.8-1.7 3.4 3.2M10.9 5.9h.01");
        add("calendar", "M2.5 3.8h11v9.4h-11zM2.5 6.9h11M5.5 2.2v2.8M10.5 2.2v2.8");
        add("chart", "M2.5 2.5v11h11M5.8 11V8.2M8.8 11V4.8M11.8 11V6.6");
        // what stands behind it
        add("api", "M2.6 5.2h10.4M10.4 2.6 13 5.2l-2.6 2.6M13.4 10.8H3M5.6 8.2 3 10.8l2.6 2.6");
        add("database", "M3 4.3a5 1.9 0 0 1 10 0a5 1.9 0 0 1-10 0M3 4.3v7.4a5 1.9 0 0 0 10 0V4.3M3 8a5 1.9 0 0 0 10 0");
        add("server", "M3.8 2.4h8.4v11.2H3.8zM3.8 6.1h8.4M3.8 9.9h8.4M6 4.3h.01M6 8h.01M6 11.8h.01");
        add("terminal", "M2 3h12v10H2zM4.7 5.9 6.9 8l-2.2 2.1M8.6 10.2h2.7");
        add("code", "M5.2 4.2 1.8 8l3.4 3.8M10.8 4.2 14.2 8l-3.4 3.8M9 3.4 7 12.6");
        add("webhook", "o8 4 1.7o3.9 11.6 1.7o12.1 11.6 1.7M7.2 5.6l-2.4 4.5M8.8 5.6l2.4 4.5M5.7 11.6h4.6");
        // what is looked after
        add("lock", "M3.5 7.5h9v5.5h-9zM5.5 7.5V5.3a2.5 2.5 0 0 1 5 0v2.2");
        add("key", "o5.3 10.7 2.7M7.3 8.7 13 3M10.9 5.1l1.9 1.9");
        add("shield", "M8 2.2 13 4v4c0 3-2 4.8-5 6-3-1.2-5-3-5-6V4zM5.9 7.9l1.5 1.5 2.7-2.9");
        add("star", "M8 2.2l1.8 3.7 4 .6-2.9 2.8.7 4L8 11.4l-3.6 1.9.7-4-2.9-2.8 4-.6z");
        add("flag", "M3.5 14V2.5h9.3l-2.2 3.3 2.2 3.4H3.5");
        add("tag", "M2.5 2.5h5.2l6 6-5.2 5.2-6-6zM5.3 5.3h.01");
        // not to be picked, but drawn next to these
        add("globe", "o8 8 5.7M2.3 8h11.4M8 2.3c3.1 3.4 3.1 8 0 11.4c-3.1-3.4-3.1-8 0-11.4z");
        add("cluster", "M2.5 2.5H7V7H2.5zM9 2.5h4.5V7H9zM2.5 9H7v4.5H2.5zM9 9h4.5v4.5H9z");
        add("focus", "o8 8 3.4M8 1.9v2.5M8 11.6v2.5M1.9 8h2.5M11.6 8h2.5");
        add("file", "M4 2.5h5l3 3v8H4zM9 2.5v3h3");
    }

    private Glyphs() {
    }

    static Set<String> all() {
        return Collections.unmodifiableSet(OF.keySet());
    }

    /** What nobody knows is a folder, as everywhere. */
    static Shape of(String kind) {
        Shape s = kind == null ? null : OF.get(kind.toLowerCase(Locale.ROOT));
        return s != null ? s : OF.get("folder");
    }

    /** In the colour that is set, on a field of 16 x 16. */
    static void draw(Graphics2D g, String kind) {
        g.setStroke(LINE);
        g.draw(of(kind));
    }

    private static void add(String kind, String path) {
        OF.put(kind, new Reader(path).read());
    }

    /** Reads the little of SVG that is written above. */
    private static final class Reader {
        private final String of;
        private final Path2D.Double out = new Path2D.Double();
        private int at;
        private double x, y, x0, y0, cx, cy;

        Reader(String of) {
            this.of = of;
        }

        Shape read() {
            char now = 'M';
            while (more()) {
                if (Character.isLetter(of.charAt(at))) {
                    now = of.charAt(at++);
                } else if (now == 'M') {
                    now = 'L';                                        // more points after the first one are lines
                } else if (now == 'm') {
                    now = 'l';
                }
                step(now);
            }
            return out;
        }

        private void step(char c) {
            double dx = Character.isLowerCase(c) ? x : 0, dy = Character.isLowerCase(c) ? y : 0;
            if ("CcSs".indexOf(c) < 0) {
                cx = Double.NaN;
            }
            switch (c) {
                case 'M', 'm' -> {
                    x0 = dx + number();
                    y0 = dy + number();
                    out.moveTo(x = x0, y = y0);
                }
                case 'L', 'l' -> to(dx + number(), dy + number());
                case 'H', 'h' -> to(dx + number(), y);
                case 'V', 'v' -> to(x, dy + number());
                case 'C', 'c' -> curve(dx + number(), dy + number(), dx, dy);
                case 'S', 's' -> curve(Double.isNaN(cx) ? x : 2 * x - cx, Double.isNaN(cx) ? y : 2 * y - cy, dx, dy);
                case 'A', 'a' -> arc(number(), number(), number(), number() != 0, number() != 0, dx + number(), dy + number());
                case 'o' -> {
                    double mx = number(), my = number(), r = number();
                    out.append(new Ellipse2D.Double(mx - r, my - r, 2 * r, 2 * r), false);
                }
                case 'Z', 'z' -> {
                    out.closePath();
                    x = x0;
                    y = y0;
                }
                default -> throw new IllegalArgumentException(c + " in " + of);
            }
        }

        private void to(double nx, double ny) {
            out.lineTo(x = nx, y = ny);
        }

        private void curve(double ax, double ay, double dx, double dy) {
            cx = dx + number();
            cy = dy + number();
            x = dx + number();
            y = dy + number();
            out.curveTo(ax, ay, cx, cy, x, y);
        }

        /** From the two ends to the middle and the angles, as the SVG standard says (appendix B.2.4), without a turned axis. */
        private void arc(double rx, double ry, double turned, boolean large, boolean sweep, double nx, double ny) {
            double hx = (x - nx) / 2, hy = (y - ny) / 2, over = hx * hx / (rx * rx) + hy * hy / (ry * ry);
            if (over > 1) {
                rx *= Math.sqrt(over);
                ry *= Math.sqrt(over);
            }
            double a = rx * rx * hy * hy + ry * ry * hx * hx, k = (large == sweep ? -1 : 1) * Math.sqrt(Math.max(0, (rx * rx * ry * ry - a) / a));
            double mx = k * rx * hy / ry, my = -k * ry * hx / rx;
            double from = Math.toDegrees(Math.atan2((hy - my) / ry, (hx - mx) / rx)), to = Math.toDegrees(Math.atan2((-hy - my) / ry, (-hx - mx) / rx)), turn = to - from;
            turn += sweep && turn < 0 ? 360 : !sweep && turn > 0 ? -360 : 0;
            mx += (x + nx) / 2;
            my += (y + ny) / 2;
            out.append(new Arc2D.Double(mx - rx, my - ry, 2 * rx, 2 * ry, -from, -turn, Arc2D.OPEN), true);
            x = nx;
            y = ny;
        }

        private boolean more() {
            while (at < of.length() && (of.charAt(at) == ' ' || of.charAt(at) == ',')) {
                at++;
            }
            return at < of.length();
        }

        private double number() {
            more();
            int from = at;
            boolean dot = false;
            while (at < of.length()) {
                char c = of.charAt(at);
                if (Character.isDigit(c) || at == from && c == '-') {
                    at++;
                } else if (c == '.' && !dot) {
                    dot = true;
                    at++;
                } else {
                    break;
                }
            }
            return Double.parseDouble(of.substring(from, at));
        }
    }

    /** The same picture in another size, for what draws it itself. */
    static Shape scaled(String kind, double size) {
        return AffineTransform.getScaleInstance(size / 16, size / 16).createTransformedShape(of(kind));
    }
}
