package themythofcrawl.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import themythofcrawl.excel.BookRead;

/**
 * V_16.25: what the client has put into a file of {@link ClientBook}, whichever layout it has and whatever was moved, sorted or renamed in it.
 * The answer is what stands beside the hidden mark of a question. Everything else somebody typed or pasted is found as well, with the question
 * it stands next to: it is for the user to say what it belongs to, and never dropped without a word.
 */
public final class ClientRead {
    /** What JCrawl has put into the file itself, now or in an older one. */
    public interface Ours {
        boolean words(String text);

        /** The name JCrawl gave it, null = it is of the client. */
        String picture(BookRead.Pic p);
    }

    /** @param text letter by letter, "" = the cell is empty. @param more other answers to the same question in the same file: a page was copied */
    public record Answer(String id, String text, String by, String sheet, String cell, List<String> more) {
    }

    /** Words outside the yellow cells. {@code near}: the question they stand next to, "" = none does. */
    public record Stray(String text, String near, String sheet, String cell) {
    }

    public record Gift(byte[] data, String ext, String near, String sheet, String cell) {
    }

    /** By question; one whose row is gone is not in here. */
    public final Map<String, Answer> answers;
    public final List<Stray> strays;
    public final List<Gift> gifts;
    /** The names of the pictures of ours that are still there. */
    public final Set<String> pictures;
    public final String tag;

    private ClientRead(String tag, Map<String, Answer> answers, List<Stray> strays, List<Gift> gifts, Set<String> pictures) {
        this.tag = tag;
        this.answers = answers;
        this.strays = List.copyOf(strays);
        this.gifts = List.copyOf(gifts);
        this.pictures = pictures;
    }

    static boolean same(String a, String b) {
        return plain(a).equals(plain(b));
    }

    static String plain(String s) {
        return s.replace('\u00A0', ' ').strip().replaceAll("\\s+", " ");
    }

    private static String cell(int row, int col) {
        StringBuilder s = new StringBuilder();
        for (int c = col; c >= 0; c = c / 26 - 1) {
            s.insert(0, (char) ('A' + c % 26));
        }
        return s.append(row + 1).toString();
    }

    public static ClientRead of(BookRead b, Ours ours) {
        Map<String, Answer> answers = new LinkedHashMap<>();
        Map<String, TreeMap<Integer, String>> marks = new LinkedHashMap<>();                 // sheet, row: whose it is
        Map<String, Set<Long>> yellow = new LinkedHashMap<>();
        Set<String> ids = new HashSet<>();
        for (BookRead.Page p : b.pages) {
            for (int r = 0; r < p.rows().size(); r++) {
                for (int c = 0; c < p.rows().get(r).size(); c++) {
                    String s = p.at(r, c);
                    if (!s.endsWith(ClientBook.MARK) || s.length() == ClientBook.MARK.length() || s.indexOf('\n') >= 0) {
                        continue;
                    }
                    String id = s.substring(0, s.length() - ClientBook.MARK.length());
                    ids.add(id);
                    marks.computeIfAbsent(p.name(), k -> new TreeMap<>()).put(r, id);
                    int a = c + ('G' - 'A');
                    yellow.computeIfAbsent(p.name(), k -> new HashSet<>()).addAll(List.of(at(r, c), at(r, a), at(r, a + 1)));
                    Answer now = new Answer(id, p.at(r, a), p.at(r, a + 1).strip(), p.name(), cell(r, a), List.of());
                    answers.merge(id, now, ClientRead::both);
                    break;
                }
            }
        }
        for (BookRead.Page p : b.pages) {
            TreeMap<Integer, String> m = marks.computeIfAbsent(p.name(), k -> new TreeMap<>());
            for (int r = 0; r < p.rows().size(); r++) {
                String s = p.at(r, 0);
                if (!s.isEmpty() && !m.containsKey(r) && ours.words(s) && s.indexOf(' ') < 0) {
                    m.put(r, s);
                }
            }
        }
        List<Stray> strays = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (BookRead.Page p : b.pages) {
            TreeMap<Integer, String> m = marks.get(p.name());
            Set<Long> skip = yellow.getOrDefault(p.name(), Set.of());
            for (int r = 0; r < p.rows().size(); r++) {
                for (int c = 0; c < p.rows().get(r).size(); c++) {
                    String s = p.at(r, c);
                    if (s.isBlank() || skip.contains(at(r, c)) || p.made(r, c) || ours.words(s) || answers.values().stream().anyMatch(a -> says(a, s))) {
                        continue;
                    }
                    if (seen.add(near(m, r) + "\n" + plain(s))) {
                        strays.add(new Stray(s, near(m, r), p.name(), cell(r, c)));
                    }
                }
            }
        }
        for (BookRead.Note n : b.notes) {
            String near = near(marks.getOrDefault(n.sheet(), new TreeMap<>()), n.row());
            if (!ours.words(n.text()) && seen.add(near + "\n" + plain(n.text()))) {
                strays.add(new Stray(n.text(), near, n.sheet(), cell(n.row(), n.col())));
            }
        }
        List<Gift> gifts = new ArrayList<>();
        Set<String> pictures = new LinkedHashSet<>();
        for (BookRead.Pic p : b.pics) {
            String name = ours.picture(p);
            if (name != null) {
                pictures.add(name);
            } else {
                gifts.add(new Gift(p.data(), p.ext(), near(marks.getOrDefault(p.sheet(), new TreeMap<>()), p.row()), p.sheet(), cell(p.row(), p.col())));
            }
        }
        return new ClientRead(b.tag, answers, strays, gifts, pictures);
    }

    private static long at(int row, int col) {
        return (long) row << 20 | col;
    }

    private static boolean says(Answer a, String s) {
        return same(a.text, s) || a.more.stream().anyMatch(x -> same(x, s)) || !a.by.isEmpty() && same(a.by, s);
    }

    /** The question of that row, else of the last one above it, else of the first one below. */
    private static String near(TreeMap<Integer, String> marks, int row) {
        Map.Entry<Integer, String> e = marks.floorEntry(row);
        e = e == null ? marks.ceilingEntry(row) : e;
        return e == null ? "" : e.getValue();
    }

    private static Answer both(Answer a, Answer b) {
        if (b.text.isBlank() || same(a.text, b.text) || a.more.stream().anyMatch(x -> same(x, b.text))) {
            return a;
        }
        if (a.text.isBlank()) {
            return new Answer(b.id, b.text, b.by, b.sheet, b.cell, a.more);
        }
        List<String> more = new ArrayList<>(a.more);
        more.add(b.text);
        return new Answer(a.id, a.text, a.by, a.sheet, a.cell, List.copyOf(more));
    }
}
