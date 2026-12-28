package themythofcrawl.client;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import themythofcrawl.client.Quest.Flag;
import themythofcrawl.client.Quest.Over;
import themythofcrawl.client.Quest.Shot;
import themythofcrawl.client.Quest.Turn;
import themythofcrawl.excel.Book;
import themythofcrawl.excel.Book.H;
import themythofcrawl.excel.Book.Rich;
import themythofcrawl.excel.Book.Run;
import themythofcrawl.excel.Book.Style;
import themythofcrawl.excel.Book.V;
import themythofcrawl.excel.TextSize;
import themythofcrawl.export.Labels;

/**
 * V_16.25: the file with the questions for the client, in one of three layouts. The client is to see at once where to write: yellow is only
 * used for the answer, green only for a question that has one. Pictures are as wide as the page and are the original ones.
 *
 * <p>Whatever the layout, the row of an answer has {@code <id>#tra-loi} in the hidden column A, the answer in G and the name in H; every other
 * row of a question has its id in A. That is all {@link ClientRead} looks at, so the client may rename, move or sort what he likes.
 */
public final class ClientBook {
    public enum Layout {
        PAGES("Mỗi câu một trang"), ONE("Một trang"), TABLE("Bảng");

        public final String label;

        Layout(String label) {
            this.label = label;
        }

        public static Layout of(String s) {
            for (Layout l : values()) {
                if (l.name().equals(s)) {
                    return l;
                }
            }
            return PAGES;
        }
    }

    /** Everything that goes into the file. */
    public record Content(String project, Layout layout, String lang, List<Quest> asks, List<Over> over) {
    }

    public static final String MARK = "#tra-loi", WHOLE = "goc", THEIRS = "khach";

    private static final String PAGE = "EEF1F5", CARD = "FFFFFF", LINE = "CBD5E1", INK = "1E293B", TEXT = "0F172A", MUTE = "475569", BLUE = "1D4ED8", WHITE = "FFFFFF", HEAD = "E2E8F0";
    private static final String ASK = "FEF3C7", ASK2 = "FCD34D", ASKT = "713F12", ASKL = "F59E0B", BUTTON = "DBEAFE", FLAG = "B45309";
    /** For a drawing of the file: "paper", "ink", "line", "soft", "answer". */
    public static java.awt.Color colour(String what) {
        return java.awt.Color.decode("#" + switch (what) {
            case "paper" -> CARD;
            case "ink" -> INK;
            case "line" -> LINE;
            case "answer" -> ASK2;
            default -> HEAD;
        });
    }

    private static final String OK = "DCFCE7", OK2 = "86EFAC", OKT = "14532D", OKD = "15803D";
    private static final String THIN = "thin " + LINE;

    /** Margin, number, question, gap, frame, ANSWER, name, frame, margin: 1,238 points fit a screen of 1366, and one of 1920 at 150 percent. */
    private static final int[] COLS = {20, 52, 600, 14, 6, 400, 120, 6, 20}, LIST = {20, 52, 112, 430, 348, 112, 116, 20}, TABLE = {20, 56, 104, 240, 424, 262, 130},
            DONE = {20, 52, 120, 420, 380, 126, 100, 20};
    private static final int QUESTION = 600, ANSWER = 400, CARDW = 52 + 600 + 14 + 6 + 400 + 120 + 6, PAD = 12;
    /** A picture is never wider or higher than this, and never larger than it is. */
    public static final int PICW = CARDW - 2 * PAD, PICH = 800;
    /** Two pictures no wider than this stand side by side. */
    private static final int HALF = 520;
    /** The rows that stay while the pictures are scrolled may not take the whole screen. */
    private static final int STAYS = 260;
    private static final int STEP = 48;

    private final Content c;
    private final Labels l;
    private final Book book = new Book();
    private final ZoneId zone;

    private ClientBook(Content c) {
        this.c = c;
        l = Labels.of(c.lang);
        zone = ZoneId.systemDefault();
    }

    /** Not yet written: {@link Book#write} reads the pictures. */
    public static Book of(Content c) {
        ClientBook b = new ClientBook(c);
        switch (c.layout) {
            case PAGES -> b.pages();
            case ONE -> b.one();
            case TABLE -> b.table();
        }
        b.over();
        b.whole();
        return b.book;
    }

    /** What cells with a formula may say besides what they say now: another program may turn formulas into words. */
    static List<String> sayings(Content c) {
        Labels l = Labels.of(c.lang);
        List<String> out = new ArrayList<>(List.of(l.t("ask.waits"), l.t("ask.answered")));
        for (Quest q : c.asks) {
            String no = q.no() > 0 ? String.valueOf(q.no()) : "?";
            out.add(l.t("ask.write", no));
            out.add(l.t("ask.written", no));
        }
        for (int i = 0; i <= c.asks.size(); i++) {
            out.add(l.t("ask.count", i, c.asks.size()));
        }
        return out;
    }

    // ------------------------------------------------------------------ what all of them use
    private static Style font(double size, boolean bold, String color) {
        return Style.NONE.font(size, bold, color);
    }

    private String no(Quest q) {
        return q.no() > 0 ? String.valueOf(q.no()) : "?";
    }

    private String quote(String s) {
        return '"' + s.replace("\"", "\"\"") + '"';
    }

    private static String at(String page, String cell) {
        return "'" + page.replace("'", "''") + "'!" + cell;
    }

    /** Words, the look they have when they are the answer, and whether Excel should take them as they are typed. */
    private static Style answer(String text, String fill) {
        // "- Có" or "15/1" stay what the client typed; but Excel 2010 shows ##### for a long text in such a cell, so a long one gets the usual kind
        Style s = font(11, false, TEXT).on(fill).at(H.LEFT, V.TOP).wraps().in(1).opened();
        return text.length() > 255 ? s : s.as(Style.Kind.TEXT);
    }

    private void button(Book.Page p, int r, char col, String page, String cell, String text, String tip) {
        p.put(r, col, text, font(10, true, BLUE).on(BUTTON).at(H.CENTER, V.CENTER)).link(r, col, page, cell, tip);
    }

    private void toAnswer(Book.Page p, int r, char col, String page, int row, Quest q, String when) {
        p.put(r, col, l.t("ask.answer", no(q)), font(10, true, ASKT).on(ASK2).at(H.CENTER, V.CENTER)).link(r, col, page, "G" + row, l.t("ask.answer.tip")).turns("" + col + r, when, OK2, OKT);
    }

    private static String has(String cell) {
        return "LEN(TRIM(" + cell + "))>0";
    }

    private Book.Formula count(String cells, long done, int of) {
        String words = l.t("ask.count", "\u0001", of);
        int x = words.indexOf('\u0001');
        return new Book.Formula(quote(words.substring(0, x)) + "&SUMPRODUCT(--(" + cells + "=" + quote(l.t("ask.answered")) + "))&" + quote(words.substring(x + 1)), l.t("ask.count", done, of));
    }

    private Rich topic(Quest q, String gap) {
        List<Run> r = new ArrayList<>();
        if (!q.topic().isEmpty()) {
            r.add(new Run(q.topic(), 10.5, gap.isBlank() && !gap.contains("\n"), MUTE));
        }
        if (q.flag() != Flag.NONE) {
            r.add(new Run((r.isEmpty() ? "" : gap) + l.t(q.flag() == Flag.NEW ? "ask.new" : q.flag() == Flag.TOLD ? "ask.told" : "ask.changed"), 9, true, FLAG));
        }
        if (!q.due().isEmpty()) {
            r.add(new Run((r.isEmpty() ? "" : gap) + l.t("ask.due", q.due()), 9, true, MUTE));
        }
        return new Rich(r);
    }

    private static Object some(Rich r) {
        return r.runs().isEmpty() ? null : r;
    }

    /** The size a picture is shown at. */
    static int[] size(Shot s, int maxW, int maxH) {
        double k = Math.min(1, Math.min(maxW / (double) s.w(), maxH / (double) s.h()));
        return new int[] {Math.max(1, (int) Math.round(s.w() * k)), Math.max(1, (int) Math.round(s.h() * k))};
    }

    // ------------------------------------------------------------------ the parts of a question on a page of its own or in a row of others
    /** What fits of the question in so many pixels; the rest follows below. */
    private record Said(String text, double size, boolean bold, int height, boolean all) {
        static Said of(String q, int width, double large, double small, int room) {
            int h = TextSize.height(q, large, true, width);
            if (h <= room) {
                return new Said(q, large, true, h, true);
            }
            h = TextSize.height(q, small, false, width);
            if (h <= room) {
                return new Said(q, small, false, h, true);
            }
            int lo = 0, hi = q.length();
            while (lo < hi) {
                int mid = (lo + hi + 1) / 2;
                if (TextSize.height(q.substring(0, mid) + "…", small, false, width) <= room) {
                    lo = mid;
                } else {
                    hi = mid - 1;
                }
            }
            int cut = Math.max(q.lastIndexOf(' ', lo), q.lastIndexOf('\n', lo));
            cut = cut < lo / 2 ? lo : cut;
            cut = cut > 0 && Character.isHighSurrogate(q.charAt(cut - 1)) ? cut - 1 : cut;
            String t = q.substring(0, cut).stripTrailing() + "…";
            return new Said(t, small, false, TextSize.height(t, small, false, width), false);
        }
    }

    /** The line with the function, and below it the question beside the yellow cell. Gives the row of the answer. */
    private int head(Book.Page p, int r, Quest q, int low, int most) {
        String a = "$G$" + (r + 1);
        p.height(r, 30);
        p.put(r, 'C', q.no() > 0 ? (Object) q.no() : "?", font(13, true, WHITE).on(INK).at(H.CENTER, V.CENTER));
        p.put(r, 'D', some(topic(q, "     ")), font(10.5, true, MUTE).on(CARD).in(1));
        p.put(r, 'G', new Book.Formula("IF(LEN(TRIM(" + a + "))=0," + quote(l.t("ask.write", no(q))) + "," + quote(l.t("ask.written", no(q))) + ")",
                l.t(q.answered() ? "ask.written" : "ask.write", no(q))), font(10.5, true, ASKT).on(ASK2).in(1));
        p.put(r, 'H', l.t("ask.who"), font(10, true, ASKT).on(ASK2).in(1));
        Said s = said(q, most);
        int written = Math.min(most, TextSize.height(q.answer(), 11, false, ANSWER - 24) + 24);
        p.height(r + 1, Math.max(low, Math.max(s.height + 24, written)));
        p.put(r + 1, 'D', s.text, font(s.size, s.bold, TEXT).on(CARD).at(H.LEFT, V.TOP).wraps().in(1));
        for (int x = r; x <= r + 2; x++) {
            for (char k : new char[] {'F', 'I'}) {
                p.look(x, k, y -> y.on(ASK2));
            }
        }
        p.look(r + 2, 'G', y -> y.on(ASK2)).look(r + 2, 'H', y -> y.on(ASK2));
        p.put(r + 1, 'G', q.answer().isEmpty() ? null : q.answer(), answer(q.answer(), ASK).edges(null, "thin " + ASKL, null, null));
        p.put(r + 1, 'H', q.by().isEmpty() ? null : q.by(), answer(q.by(), ASK));
        p.height(r + 2, 6);
        p.hint(r + 1, 'G', l.t("ask.hint.title", no(q)), l.t("ask.hint"));
        p.turns("G" + (r + 1) + ":H" + (r + 1), has(a), OK, null).turns("F" + r + ":I" + (r + 2), has(a), OK2, OKT).turns("C" + r, has(a), OKD, null);
        return r + 1;
    }

    private static Said said(Quest q, int most) {
        return Said.of(q.question(), QUESTION - 34, 13, 11, most - 24);
    }

    /** Long words in rows of their own, each low enough for Excel. */
    private int words(Book.Page p, int r, String who, String text) {
        double wide = QUESTION - 40 - TextSize.width(who, 10, true) * 0.4;
        String left = text;
        boolean start = true;
        while (!left.isEmpty() || start) {
            Said s = Said.of(left, (int) wide, 10.5, 10.5, 420);
            String part = s.all ? left : s.text.substring(0, s.text.length() - 1);
            Rich t = start && !who.isEmpty() ? Rich.of(new Run(who + "   ", 10, true, MUTE), new Run(part, 10.5, false, TEXT)) : Rich.of(new Run(part, 10.5, false, TEXT));
            p.height(r, TextSize.height(t.plain(), 10.5, start, wide) + 10);
            p.put(r, 'D', t, font(10.5, false, TEXT).at(H.LEFT, V.TOP).wraps().in(1));
            r++;
            start = false;
            left = left.substring(part.length()).strip();
        }
        return r;
    }

    private int talk(Book.Page p, int r, Quest q, boolean all) {
        if (!all) {
            r = words(p, r, l.t("ask.full"), q.question());
        }
        for (Turn t : q.talk()) {
            r = words(p, r, t.who(), t.text());
        }
        return r;
    }

    private interface Back {
        void at(int row, char col);
    }

    /** Pictures as wide as the card, two narrow ones side by side. Gives the next free row. */
    private int pictures(Book.Page p, int r, Quest q, Back back) {
        r = rows(p, r, q, q.pics(), false, back);
        if (!q.theirs().isEmpty()) {
            p.height(r, 8);
            p.height(++r, 28);
            p.put(r, 'C', l.t("ask.theirs"), font(11, true, TEXT).in(1));
            r = rows(p, r + 1, q, q.theirs(), true, null);
        }
        return r;
    }

    private int rows(Book.Page p, int r, Quest q, List<Shot> pics, boolean theirs, Back back) {
        int n = pics.size();
        for (int k = 0; k < n;) {
            boolean two = k + 1 < n && size(pics.get(k), PICW, PICH)[0] <= HALF && size(pics.get(k + 1), PICW, PICH)[0] <= HALF;
            p.height(r++, 8);
            p.height(r, 26);
            int high = 0;
            for (int i = k; i <= (two ? k + 1 : k); i++) {
                char col = i == k ? 'C' : 'G';
                Shot s = pics.get(i);
                List<Run> t = new ArrayList<>(List.of(new Run(l.t("ask.pic", i + 1, n) + "   ", 10, true, TEXT)));
                if (!s.caption().isEmpty()) {
                    t.add(new Run(s.caption(), 10.5, false, MUTE));
                }
                p.put(r, col, new Rich(t), font(10.5, false, TEXT).in(1));
                int[] wh = size(s, PICW, PICH);
                p.picture(r + 1, col, PAD, 0, wh[0], wh[1], s.image(), q.id() + ":" + (theirs ? THEIRS + ":" : "") + (i + 1),
                        theirs ? l.t("ask.theirs.says", no(q), i + 1) : l.t("ask.pic.says", no(q), i + 1, s.caption()));
                high = Math.max(high, wh[1]);
            }
            if (!theirs && pics.get(k).whole() != null) {
                button(p, r, 'H', wholeName(), "C" + wholeRow(q, k), l.t("ask.whole.see"), l.t("ask.whole.tip"));
            } else if (back != null && k > 0) {
                back.at(r, 'H');
            }
            r = room(p, r + 1, high + 10);
            k += two ? 2 : 1;
        }
        return r;
    }

    /** Many low rows under a picture: Excel has no row higher than 409 points, and low ones scroll more smoothly. */
    private static int room(Book.Page p, int r, int left) {
        while (left > 0) {
            int h = left <= STEP + 8 ? left : STEP;
            p.height(r++, h);
            left -= h;
        }
        return r;
    }

    private void marks(Book.Page p, int from, int to, Quest q, int answer) {
        for (int r = from; r <= to; r++) {
            p.mark(r, q.id() + (r == answer ? MARK : ""));
        }
    }

    /** How to answer, and one that is answered. It has no mark: nobody takes it for an answer. */
    private int guide(Book.Page p, int r) {
        p.height(r, 30).height(r + 1, 66).height(r + 2, 6);
        p.put(r, 'C', l.t("ask.how"), font(11, true, TEXT).in(1));
        p.put(r, 'G', l.t("ask.example"), font(10.5, true, OKT).on(OK2).in(1));
        p.put(r, 'H', l.t("ask.who"), font(10, true, OKT).on(OK2).in(1));
        p.put(r + 1, 'C', "1\n2\n3", font(10.5, true, MUTE).at(H.CENTER, V.TOP).wraps());
        p.put(r + 1, 'D', l.t("ask.how1") + "\n" + l.t("ask.how2") + "\n" + l.t("ask.how3"), font(10.5, false, MUTE).at(H.LEFT, V.TOP).wraps().in(1));
        p.put(r + 1, 'G', l.t("ask.example.a"), font(11, false, TEXT).on(OK).at(H.LEFT, V.TOP).wraps().in(1));
        p.put(r + 1, 'H', l.t("ask.example.by"), font(11, false, TEXT).on(OK).at(H.LEFT, V.TOP).in(1));
        for (int x = r; x <= r + 2; x++) {
            p.look(x, 'F', s -> s.on(OK2)).look(x, 'I', s -> s.on(OK2));
        }
        p.look(r + 2, 'G', s -> s.on(OK2)).look(r + 2, 'H', s -> s.on(OK2));
        p.card(r, r + 2, 'C', 'I', CARD, THIN);
        return r + 3;
    }

    private Book.Page title(String name, int[] cols, String title, double size, int height, char last) {
        Book.Page p = book.page(name, PAGE, cols);
        p.band(1, height, INK);
        p.put(1, 'C', title, font(size, true, WHITE).on(INK).in(1));
        return p;
    }

    // ------------------------------------------------------------------ A: one page
    private record Spot(Quest q, String page, int answer, int top) {
    }

    private void one() {
        String name = l.t("ask.sheet"), list = l.t("ask.list");
        Book.Page p = title(name, COLS, l.t("ask.title", c.project), 14, 44, 'J');
        Book.Page all = title(list, LIST, l.t("ask.title", c.project), 14, 44, 'I');
        p.height(2, 14);
        int r = guide(p, 3);
        List<Spot> spots = new ArrayList<>();
        for (Quest q : c.asks) {
            p.height(r, 18);
            int top = r + 1, a = head(p, top, q, 112, Book.ROW - 5);
            int end = talk(p, a + 2, q, said(q, Book.ROW - 5).all);
            end = pictures(p, end, q, (row, col) -> toAnswer(p, row, col, p.name, a, q, has("$G$" + a)));
            p.height(end, 10);
            p.card(top, end, 'C', 'I', CARD, THIN);
            p.look(a, 'G', s -> s.edges(null, "thin " + ASKL, null, null));
            marks(p, top, end, q, a);
            p.breakAfter(end);
            spots.add(new Spot(q, p.name, a, top));
            r = end + 1;
        }
        if (spots.isEmpty()) {
            nothing(p, r);
        } else {
            p.put(1, 'G', count(at(all.name, "$G$4:$G$" + (3 + spots.size())), done(), spots.size()), font(11, true, WHITE).on(INK).in(1));
        }
        button(p, 1, 'H', all.name, "C1", l.t("ask.tolist"), l.t("ask.tolist.tip"));
        p.freeze(1).repeat(1, 1);
        list(all, spots, p.name, false);
    }

    private long done() {
        return c.asks.stream().filter(Quest::answered).count();
    }

    private void nothing(Book.Page p, int r) {
        p.height(r, 18).height(r + 1, 40);
        p.put(r + 1, 'D', l.t("ask.none"), font(12, true, MUTE).in(1));
    }

    // ------------------------------------------------------------------ B: a page for every question
    private void pages() {
        Book.Page all = title(l.t("ask.list"), LIST, l.t("ask.title", c.project), 14, 44, 'I');
        List<Spot> spots = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (Quest q : c.asks) {
            Book.Page p = title(l.t("ask.name", no(q)), COLS, l.t("ask.title", c.project), 12, 38, 'J');
            names.add(p.name);
            int a = head(p, 2, q, 104, STAYS);
            for (int r = 2; r <= 4; r++) {
                for (char k : new char[] {'C', 'D', 'E'}) {
                    p.look(r, k, s -> INK.equals(s.fill()) ? s : s.on(CARD));
                }
            }
            for (char k = 'B'; k <= 'J'; k++) {
                p.look(4, k, s -> s.edges(null, null, null, THIN));
            }
            p.freeze(4).cursor(a, 'G');
            int end = pictures(p, talk(p, 5, q, said(q, STAYS).all), q, null);
            p.height(end, 12);
            if (q.pics().isEmpty() && q.theirs().isEmpty()) {
                p.height(++end, 26);
                p.put(end, 'C', l.t("ask.nopic"), font(10.5, false, MUTE).on(PAGE).in(1));
            }
            marks(p, 2, end, q, a);
            spots.add(new Spot(q, p.name, a, 1));
        }
        List<Book.Page> ps = book.pages();
        for (int i = 0; i < spots.size(); i++) {
            Book.Page p = ps.get(i + 1);
            String line = "medium " + INK;
            button(p, 1, 'H', all.name, "C1", l.t("ask.back"), null);
            p.look(1, 'H', s -> s.edges(line, null, line, line));
            if (i + 1 < spots.size()) {
                button(p, 1, 'G', names.get(i + 1), "G3", l.t("ask.next", no(spots.get(i + 1).q)), null);
                p.look(1, 'G', s -> s.edges(line, null, line, line));
            }
        }
        list(all, spots, null, true);
    }

    // ------------------------------------------------------------------ the list of A and B
    private void list(Book.Page p, List<Spot> spots, String back, boolean guided) {
        int head = guided ? 7 : 3, n = spots.size();
        if (n > 0) {
            p.put(1, 'F', count("$G$" + (head + 1) + ":$G$" + (head + n), done(), n), font(11, true, WHITE).on(INK).in(1));
        }
        if (back != null) {
            button(p, 1, 'H', back, "C1", l.t("ask.back.one"), null);
        }
        p.freeze(1).height(2, 14);
        if (guided) {                          // no merged cell: a long line runs over the empty cells beside it
            String[] ex = split(l.t("ask.example.a"), 11, LIST[4] + LIST[5] + LIST[6] - 30);
            String[] how = {l.t("ask.how1.pages"), l.t("ask.how2.pages"), l.t("ask.how3")}, say = {l.t("ask.example"), ex[0], ex[1]};
            for (int i = 0; i < 3; i++) {
                int r = 3 + i;
                p.height(r, 27);
                p.put(r, 'C', i + 1, font(10.5, true, MUTE).at(H.CENTER, V.CENTER));
                p.put(r, 'D', how[i], font(10.5, false, TEXT).in(1));
                p.put(r, 'F', say[i].isEmpty() ? null : say[i], font(10.5, i == 0, i == 0 ? OKT : TEXT).in(1));
                for (char k = 'F'; k <= 'H'; k++) {
                    String g = i == 0 ? OK2 : OK;
                    p.look(r, k, s -> s.on(g));
                }
            }
            p.card(3, 5, 'C', 'H', CARD, THIN);
            p.height(6, 14);
        }
        if (n == 0) {
            nothing(p, head - 1);
            return;
        }
        p.height(head, 32);
        String[] heads = {"ask.col.no", "ask.col.fn", "ask.col.q", "ask.col.written", "ask.col.state", null};
        for (int i = 0; i < heads.length; i++) {
            char k = (char) ('C' + i);
            boolean mid = k == 'C' || k == 'G';
            p.put(head, k, heads[i] == null ? null : l.t(heads[i]), font(10, true, MUTE).on(HEAD).at(mid ? H.CENTER : H.LEFT, V.CENTER).in(mid ? 0 : 1)
                    .edges(k == 'C' ? THIN : null, k == 'H' ? THIN : null, THIN, THIN));
        }
        int r = head;
        for (Spot s : spots) {
            r++;
            Quest q = s.q;
            String ref = at(s.page, "$G$" + s.answer);
            p.height(r, Math.min(300, Math.max(42, Math.max(TextSize.height(q.question(), 11, false, LIST[3] - 30), TextSize.height(q.answer(), 11, false, LIST[4] - 30)) + 18)));
            Style cell = font(11, false, TEXT).on(CARD).edges(null, null, null, r == head + n ? THIN : "thin " + HEAD);
            p.put(r, 'C', q.no() > 0 ? (Object) q.no() : "?", cell.font(11, true, TEXT).at(H.CENTER, V.CENTER).edges(THIN, null, null, cell.bottom()));
            p.put(r, 'D', q.topic().isEmpty() ? null : q.topic(), cell.font(10.5, false, MUTE).wraps().in(1));
            p.put(r, 'E', q.question(), cell.wraps().in(1));
            p.put(r, 'F', new Book.Formula("IF(LEN(TRIM(" + ref + "))=0,\"\"," + ref + ")", q.answered() ? q.answer() : ""), cell.wraps().in(1));
            p.put(r, 'G', new Book.Formula("IF(LEN(TRIM(" + ref + "))=0," + quote(l.t("ask.waits")) + "," + quote(l.t("ask.answered")) + ")", l.t(q.answered() ? "ask.answered" : "ask.waits")),
                    cell.font(10.5, true, ASKT).on(ASK).at(H.CENTER, V.CENTER));
            button(p, r, 'H', s.page, (guided ? "G" + s.answer : "C" + s.top), l.t("ask.open", no(q)), null);
            Style b = cell;
            p.look(r, 'H', x -> x.edges(null, THIN, null, b.bottom()));
            p.turns("G" + r, "$G" + r + "=" + quote(l.t("ask.answered")), OK, OKT);
            p.mark(r, q.id());
        }
        p.repeat(head, head);
    }

    /** The words in two lines of that width. */
    private static String[] split(String s, double size, int width) {
        int cut = s.length();
        while (cut > 0 && TextSize.width(s.substring(0, cut), size, false) > width) {
            cut = s.lastIndexOf(' ', cut - 1);
        }
        return cut <= 0 || cut == s.length() ? new String[] {s, ""} : new String[] {s.substring(0, cut), s.substring(cut + 1)};
    }

    // ------------------------------------------------------------------ C: a table
    private void table() {
        Book.Page p = title(l.t("ask.sheet"), TABLE, l.t("ask.title", c.project), 14, 44, 'H');
        int wide = TABLE[3] - 26;
        List<Boolean> larger = new ArrayList<>();
        for (Quest q : c.asks) {
            larger.add(!q.pics().isEmpty() || !q.theirs().isEmpty() || !Said.of(asked(q), wide, 11.5, 10, Book.ROW - 30).all);
        }
        Book.Page big = larger.contains(true) ? title(l.t("ask.pics"), COLS, l.t("ask.pics.title", c.project), 12, 38, 'J') : null;
        if (big != null) {
            button(big, 1, 'H', p.name, "C1", l.t("ask.pics.back"), null);
            big.freeze(1);
        }
        p.height(2, 34);
        String[] heads = {"ask.col.no", "ask.col.fn", "ask.col.q", "ask.col.pics", "ask.col.write", "ask.who"};
        for (int i = 0; i < heads.length; i++) {
            boolean x = i > 3;
            p.put(2, (char) ('C' + i), l.t(heads[i]), font(10.5, true, x ? ASKT : MUTE).on(x ? ASK2 : HEAD).in(1));
        }
        p.freeze(2).repeat(1, 2);
        Style cell = font(11, false, TEXT).on(CARD).at(H.LEFT, V.TOP).wraps().in(1).edges(THIN, THIN, THIN, THIN);
        p.height(3, Math.max(60, TextSize.height(l.t("ask.example.a"), 11, false, TABLE[5] - 26) + 22));
        p.put(3, 'C', l.t("ask.example.short"), cell.font(10, true, OKT).at(H.CENTER, V.TOP));
        p.put(3, 'D', l.t("ask.example.fn"), cell.font(10.5, false, MUTE));
        p.put(3, 'E', l.t("ask.example.q"), cell.font(11.5, true, TEXT));
        p.put(3, 'F', l.t("ask.nopic.short"), cell.font(10.5, false, MUTE));
        p.put(3, 'G', l.t("ask.example.a"), cell.on(OK)).put(3, 'H', l.t("ask.example.by"), cell.on(OK));
        int r = 3, b = 2;
        for (int i = 0; i < c.asks.size(); i++) {
            Quest q = c.asks.get(i);
            int row = ++r;
            Said s = Said.of(asked(q), wide, 11.5, 10, Book.ROW - 30);
            int h = Math.max(Math.max(60, s.height + 22), TextSize.height(q.answer(), 11, false, TABLE[5] - 26) + 22);
            p.put(row, 'C', q.no() > 0 ? (Object) q.no() : "?", cell.font(12, true, TEXT).at(H.CENTER, V.TOP));
            p.put(row, 'D', some(topic(q, "\n")), cell.font(10.5, false, MUTE));
            boolean rich = s.all && !q.talk().isEmpty() && s.text.startsWith(q.question());
            p.put(row, 'E', rich ? Rich.of(new Run(q.question(), s.size, true, TEXT), new Run(s.text.substring(q.question().length()), 10, false, MUTE)) : s.text, cell.font(s.size, s.bold, TEXT));
            p.put(row, 'G', q.answer().isEmpty() ? null : q.answer(), answer(q.answer(), ASK).edges(THIN, THIN, THIN, THIN));
            p.put(row, 'H', q.by().isEmpty() ? null : q.by(), answer(q.by(), ASK).edges(THIN, THIN, THIN, THIN));
            p.hint(row, 'G', l.t("ask.hint.title", no(q)), l.t("ask.hint"));
            p.turns("G" + row + ":H" + row, has("$G$" + row), OK, null).turns("C" + row, has("$G$" + row), OK, OKT);
            p.mark(row, q.id() + MARK);
            if (larger.get(i)) {
                List<Shot> pics = q.pics().isEmpty() ? q.theirs() : q.pics();
                int n = q.pics().size() + q.theirs().size();
                p.put(row, 'F', l.t(n == 0 ? "ask.pics.more" : n == 1 ? "ask.pics.see" : "ask.pics.see.n", n), cell.font(10.5, true, BLUE).line(true)).link(row, 'F', big.name, "C" + (b + 1), null);
                if (n > 0) {
                    int[] wh = size(pics.get(0), 400, 340);
                    p.picture(row, 'F', PAD, 30, wh[0], wh[1], pics.get(0).image(), q.id() + ":" + (q.pics().isEmpty() ? THEIRS + ":" : "") + 1, l.t("ask.pic.says", no(q), 1, pics.get(0).caption()));
                    h = Math.max(h, wh[1] + 42);
                }
                b = large(big, b, q, p.name, row);
            } else {
                p.put(row, 'F', l.t("ask.nopic.short"), cell.font(10.5, false, MUTE));
            }
            p.height(row, h);
        }
        int n = c.asks.size();
        if (n == 0) {
            nothing(p, 4);
        } else {
            p.put(1, 'G', new Book.Formula(counted("$G$4:$G$" + r, n), l.t("ask.count", done(), n)), font(11, true, WHITE).on(INK).in(1));
            p.filter(2, r, 'C', 'H');
        }
    }

    private String counted(String cells, int of) {
        String words = l.t("ask.count", "\u0001", of);
        int x = words.indexOf('\u0001');
        return quote(words.substring(0, x)) + "&SUMPRODUCT(--(LEN(TRIM(" + cells + "))>0))&" + quote(words.substring(x + 1));
    }

    private static String asked(Quest q) {
        StringBuilder t = new StringBuilder(q.question());
        q.talk().forEach(x -> t.append("\n\n").append(x.who()).append(": ").append(x.text()));
        return t.toString();
    }

    /** All pictures of one question, large, on the sheet for them. The colour may only look at cells of its own sheet: old Excel takes no other. */
    private int large(Book.Page p, int b, Quest q, String table, int row) {
        p.height(b, 16);
        int top = b + 1;
        Said s = Said.of(q.question(), QUESTION - 34, 12, 11, Book.ROW - 30);
        p.height(top, Math.max(32, s.height + 14));
        p.put(top, 'C', q.no() > 0 ? (Object) q.no() : "?", font(13, true, WHITE).on(INK).at(H.CENTER, V.CENTER));
        p.put(top, 'D', s.text, font(s.size, s.bold, TEXT).wraps().in(1));
        String ref = at(table, "$G$" + row), seen = "$G$" + top + "=" + quote(l.t("ask.answered"));
        p.put(top, 'G', new Book.Formula("IF(LEN(TRIM(" + ref + "))>0," + quote(l.t("ask.answered")) + "," + quote(l.t("ask.waits")) + ")", l.t(q.answered() ? "ask.answered" : "ask.waits")),
                font(10.5, true, ASKT).at(H.RIGHT, V.CENTER).in(1)).turns("G" + top, seen, null, OKT);
        Back back = (r, col) -> toAnswer(p, r, col, table, row, q, seen);
        back.at(top, 'H');
        int end = pictures(p, talk(p, top + 1, q, s.all), q, back);
        p.height(end, 10);
        p.card(top, end, 'C', 'I', CARD, THIN);
        marks(p, top, end, q, 0);
        return end + 1;
    }

    // ------------------------------------------------------------------ the other sheets
    private void over() {
        if (c.over.isEmpty()) {
            return;
        }
        Book.Page p = title(l.t("ask.done"), DONE, l.t("ask.done.title"), 14, 44, 'I').tab("94A3B8").freeze(2).height(2, 32);
        String[] heads = {"ask.col.no", "ask.col.fn", "ask.col.q", "ask.col.said", "ask.who", "ask.col.day"};
        Style cell = font(10.5, false, TEXT).on(CARD).wraps().in(1).edges(THIN, THIN, THIN, THIN);
        for (int i = 0; i < heads.length; i++) {
            p.put(2, (char) ('C' + i), l.t(heads[i]), cell.font(10, true, MUTE).on(HEAD).at(i == 0 ? H.CENTER : H.LEFT, V.CENTER));
        }
        int r = 2;
        for (Over o : c.over) {
            r++;
            p.mark(r, o.id());
            p.height(r, Math.max(40, Math.max(TextSize.height(o.question(), 10.5, false, DONE[3] - 30), TextSize.height(o.answer(), 10.5, false, DONE[4] - 30)) + 16));
            p.put(r, 'C', o.no() > 0 ? (Object) o.no() : "?", cell.font(10.5, true, TEXT).at(H.CENTER, V.CENTER));
            p.put(r, 'D', o.topic(), cell).put(r, 'E', o.question(), cell).put(r, 'F', o.answer(), cell).put(r, 'G', o.by(), cell);
            p.put(r, 'H', o.at() <= 0 ? null : ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), Instant.ofEpochMilli(o.at()).atZone(zone).toLocalDate()), cell.as(Style.Kind.DATE));
        }
        p.repeat(2, 2);
    }

    private String wholeName() {
        return l.t("ask.whole");
    }

    /** The row the uncut picture stands at; the sheet comes last, but the buttons to it are made before. */
    private int wholeRow(Quest q, int k) {
        int r = 3;
        for (Quest x : c.asks) {
            for (int i = 0; i < x.pics().size(); i++) {
                Shot s = x.pics().get(i).whole();
                if (s != null) {
                    if (x == q && i == k) {
                        return r;
                    }
                    r += 2 + s.h() / 20;
                }
            }
        }
        return 1;
    }

    private void whole() {
        if (c.asks.stream().noneMatch(q -> q.pics().stream().anyMatch(s -> s.whole() != null))) {
            return;
        }
        Book.Page p = title(wholeName(), COLS, l.t("ask.whole.title"), 12, 38, 'J').tab("94A3B8").freeze(1);
        for (Quest q : c.asks) {
            for (int i = 0; i < q.pics().size(); i++) {
                Shot s = q.pics().get(i).whole();
                if (s != null) {
                    int r = wholeRow(q, i);
                    p.height(r, 28);
                    p.put(r, 'C', l.t("ask.whole.of", no(q), i + 1, q.pics().get(i).caption()), font(10.5, true, TEXT).on(PAGE));
                    p.picture(r + 1, 'C', 0, 0, s.w(), s.h(), s.image(), q.id() + ":" + WHOLE + ":" + (i + 1), l.t("ask.whole.of", no(q), i + 1, q.pics().get(i).caption()));
                    p.mark(r, q.id());
                }
            }
        }
    }
}
