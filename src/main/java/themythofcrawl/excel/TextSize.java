package themythofcrawl.excel;

/**
 * V_16.25: how much room words take in Arial, at 96 dots per inch, the same on every computer, with a screen or without. Excel does not make a
 * row higher by itself when somebody else wrote the file, so the height of every row has to be known before.
 */
public final class TextSize {
    private static final int[] PLAIN = {278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278, 556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584,
        584, 556, 1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778, 667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556, 333, 556,
        556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556, 556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584};
    private static final int[] BOLD = {278, 333, 474, 556, 556, 889, 722, 238, 333, 333, 389, 584, 278, 333, 278, 278, 556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 333, 333, 584, 584,
        584, 611, 975, 722, 722, 722, 722, 667, 611, 778, 722, 278, 556, 722, 611, 833, 722, 778, 667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 333, 278, 333, 584, 556, 333, 556,
        611, 556, 611, 556, 333, 611, 611, 278, 278, 556, 278, 889, 611, 611, 611, 611, 389, 556, 333, 611, 556, 778, 556, 556, 500, 389, 280, 389, 584};

    private TextSize() {
    }

    /** In thousandths of the size of the letters. */
    private static int letter(int c, boolean bold) {
        int[] w = bold ? BOLD : PLAIN;
        if (c >= 32 && c < 127) {
            return w[c - 32];
        }
        switch (c) {
            case '\u0111' -> {
                return bold ? 611 : 556;                    // đ
            }
            case '\u0110' -> {
                return 722;                                 // Đ
            }
            case '\t' -> {
                return 4 * w[0];
            }
            default -> {
                int t = Character.getType(c);
                if (t == Character.NON_SPACING_MARK || t == Character.ENCLOSING_MARK || t == Character.FORMAT) {
                    return 0;
                }
                String parts = java.text.Normalizer.normalize(Character.toString(c), java.text.Normalizer.Form.NFD);
                char base = parts.charAt(0);
                if (base >= 32 && base < 127) {
                    boolean horn = parts.indexOf('\u031B') > 0;              // ơ and ư are wider than o and u
                    return w[base - 32] + (horn ? Character.isUpperCase(base) ? 130 : 113 : 0);
                }
                return c >= 0x1100 ? 1000 : 600;            // Chinese, Japanese, Korean, pictures; other alphabets
            }
        }
    }

    public static double width(String s, double points, boolean bold) {
        long n = 0;
        for (int i = 0; i < s.length(); i += Character.charCount(s.codePointAt(i))) {
            n += letter(s.codePointAt(i), bold);
        }
        return n * points * 4 / 3 / 1000;
    }

    /** How many lines it takes in a cell of that width that breaks lines; a word that is longer than a line is broken, as Excel does. */
    public static int lines(String text, double points, boolean bold, double width) {
        double room = Math.max(8, width);
        int n = 0;
        for (String line : text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
            n++;
            double at = 0;
            for (String word : line.split("(?<= )")) {
                double w = width(word, points, bold), solid = width(word.stripTrailing(), points, bold);
                if (at > 0 && at + solid > room) {
                    n++;
                    at = 0;
                }
                if (solid > room) {
                    int more = (int) Math.ceil(solid / room) - 1;
                    n += more;
                    at = w - more * room;
                } else {
                    at += w;
                }
            }
        }
        return n;
    }

    /** In pixels, without any space around it. */
    public static int height(String text, double points, boolean bold, double width) {
        return text == null || text.isEmpty() ? 0 : (int) Math.ceil(lines(text, points, bold, width) * points * 4 / 3 * 1.22);
    }
}
