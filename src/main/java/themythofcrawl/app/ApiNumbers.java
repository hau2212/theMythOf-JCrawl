package themythofcrawl.app;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.project.Numbers;

/**
 * V_16.16 (D): the number (STT) of the APIs of the open workspace, the same on every screen, in what is copied and in the files. The
 * project gives and keeps the numbers ({@link Numbers}); an API caught just now has its number here at once, before the project has
 * written it down. A workspace that is only in memory has no project: its numbers are worked out here.
 */
public final class ApiNumbers {
    /** What the project says: {@code shown} by key, and the next free number. {@code list}: there is an Excel list. */
    public record Book(Map<String, Integer> shown, int next, boolean list, boolean byHand) {
        public static final Book EMPTY = new Book(Map.of(), 1, false, false);
    }

    private record Key(String method, String path, String book, String key) {
    }

    private final Engine e;
    private final Map<Integer, Key> keys = new ConcurrentHashMap<>();
    private final Map<String, Integer> fresh = new ConcurrentHashMap<>();
    private volatile Book book = Book.EMPTY;
    /** The project was not read yet: a new API waits, it could be one the project knows. */
    private volatile boolean waiting;
    private int next = 1;
    private int seen;
    private boolean listed;

    ApiNumbers(Engine e) {
        this.e = e;
    }

    /** "12", "+3" for what is not in the Excel list, "" = none yet. */
    public String of(ApiGroup g) {
        if (g == null) {
            return "";
        }
        Book b = book;
        if (g.target() != null && (list() || waiting)) {
            return g.target().sttText();
        }
        String k = key(g);
        Integer n = b.shown.get(k);
        n = n == null ? fresh.get(k) : n;
        return n == null || n == 0 ? "" : (list() ? "+" : "") + n;
    }

    /** What the number says, for a hint. */
    public String about(ApiGroup g) {
        String s = of(g);
        return s.isEmpty() ? book.byHand ? "Chưa có STT, chuột phải > Sửa STT" : "Chưa có STT"
                : s.startsWith("+") ? "STT " + s + ": API không có trong file Excel, đánh số theo lúc tìm thấy"
                : ofList(g) ? "STT " + s + " trong file Excel" : "STT " + s + ": thứ tự tìm thấy, không đổi khi có thêm API";
    }

    /** It is the number of a row of the Excel list. */
    public boolean ofList(ApiGroup g) {
        return g != null && g.target() != null && !g.target().sttText().isBlank() && g.target().sttText().equals(of(g));
    }

    /** The order of numbers on a screen: those of the Excel list, then "+1", "+2"..., then what has none. */
    public static final Comparator<Object> ORDER = Comparator.comparingLong(ApiNumbers::rank).thenComparing(String::valueOf);

    private static long rank(Object o) {
        String s = o == null ? "" : o.toString().strip();
        boolean plus = s.startsWith("+");
        int i = plus ? 1 : 0, from = i;
        long n = 0;
        while (i < s.length() && i - from < 9 && Character.isDigit(s.charAt(i))) {
            n = n * 10 + s.charAt(i++) - '0';
        }
        return i == from ? Long.MAX_VALUE : n + (plus ? 1L << 40 : 0);
    }

    /** What the number of an API belongs to: the same in every account of the project. */
    public String key(ApiGroup g) {
        Key k = keys.get(g.gid());
        if (k == null || k.method != g.method() && !k.method.equals(g.method()) || k.path != g.path() && !k.path.equals(g.path())
                || k.book != g.bookKey() && !Text.nz(k.book).equals(Text.nz(g.bookKey()))) {
            k = new Key(g.method(), g.path(), g.bookKey(), Engine.endpointKey(g));
            keys.put(g.gid(), k);
        }
        return k.key;
    }

    /** There is an Excel list. Without a project the one that is loaded counts. */
    private boolean list() {
        return book == Book.EMPTY ? e.targets() != null : book.list;
    }

    /** Another workspace of the same project: the numbers stay, its APIs are new here. */
    public synchronized void workspace() {
        keys.clear();
        seen = 0;
    }

    /** What the project had written down, before it was read whole. */
    public synchronized void known(Book b) {
        book = b;
    }

    /** Another workspace: what its project says comes with {@link #book}. */
    public synchronized void reset(boolean project) {
        keys.clear();
        fresh.clear();
        book = Book.EMPTY;
        waiting = project;
        next = 1;
        seen = 0;
        listed = false;
    }

    /** @return true when a number on the screen may have changed */
    public synchronized boolean book(Book b) {
        waiting = false;
        boolean changed = b.list != book.list;
        for (Map.Entry<String, Integer> x : b.shown.entrySet()) {
            Integer was = book.shown.get(x.getKey());
            was = was == null ? fresh.get(x.getKey()) : was;
            if (!x.getValue().equals(was)) {
                changed = true;
                break;
            }
        }
        changed |= book.shown.size() > b.shown.size();
        book = b;
        int max = b.next - 1;
        for (Map.Entry<String, Integer> x : new HashMap<>(fresh).entrySet()) {
            if (b.shown.containsKey(x.getKey()) || b.byHand || x.getValue() < b.next) {
                fresh.remove(x.getKey());                // written down, or its number went to another API in the meantime
            } else {
                max = Math.max(max, x.getValue());
            }
        }
        next = max + 1;
        seen = 0;
        return look() | changed;
    }

    /** Gives the APIs caught since the last call the next numbers. @return true when there were any */
    public synchronized boolean look() {
        Book b = book;
        if (waiting || b.byHand) {
            return false;
        }
        if (b == Book.EMPTY && listed != list()) {        // an Excel file was opened or closed: only what is outside it is counted here
            listed = !listed;
            fresh.clear();
            next = 1;
            seen = 0;
        }
        List<ApiGroup> in = new ArrayList<>();
        int top = seen;
        for (ApiGroup g : e.allGroups()) {
            if (g.gid() > seen) {
                top = Math.max(top, g.gid());
                if (!(list() && g.target() != null) && !b.shown.containsKey(key(g)) && !fresh.containsKey(key(g))) {
                    in.add(g);
                }
            }
        }
        seen = top;
        in.sort(Comparator.comparingLong((ApiGroup g) -> Numbers.when(g.createdMillis(), g.gid())).thenComparing(this::key));   // as the project does it
        for (ApiGroup g : in) {
            if (fresh.putIfAbsent(key(g), next) == null) {
                next++;
            }
        }
        return !in.isEmpty();
    }
}
