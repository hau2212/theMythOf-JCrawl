package themythofcrawl.ui;

import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.stream.Collectors;

import themythofcrawl.app.BurpHistory;
import themythofcrawl.app.Compare;
import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Compare.Group;
import themythofcrawl.app.Compare.Remote;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.PushMemory;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Exchange;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.16: one row of "Đối chiếu" in words. {@code notes}: the chip beside the path; {@code cells}: the three columns of its group, each
 * with the colour that says how it is ({@code null} = plain).
 */
record CompareLine(Entry api, List<String> notes, String[] cells, List<Function<Theme, Theme.Token>> tones, String words) {
    static final String NONE = "Chưa có";
    static final String UNSEEN = "Không thấy";
    static final String NO_BRANCH = "Chưa có gợi ý";
    static final String NO_REPLY = "Chưa có response";
    private static final Function<Theme, Theme.Token> WARN = t -> t.warning, BAD = t -> t.danger;

    static String[] columns(Group g) {
        return switch (g) {
            case HISTORY -> new String[] {"Burp history", "Lần cuối", "Đưa vào nhánh"};
            case PUSH -> new String[] {"Burp history", "Nhánh", "Bản sẽ đẩy"};
            case SERVER -> new String[] {"Burp history", "Đưa vào nhánh", "Tên trên server"};
            default -> new String[] {"Burp history", "Extension", "Server"};
        };
    }

    /** {@code branch}: the one the user chose for it, null = the suggestion. */
    static CompareLine of(Entry x, String branch) {
        String to = branch == null ? x.branch() : branch;
        boolean guess = branch == null && x.branch().equals(Compare.NOWHERE);
        String leaf = guess ? NO_BRANCH : Hierarchy.leaf(Hierarchy.normalize(to));
        String past = past(x);
        String[] cells;
        List<Function<Theme, Theme.Token>> tones;
        Function<Theme, Theme.Token> pastTone = x.ask() == null && x.best() != null && x.best().status() >= 400 ? BAD : null;
        switch (x.group()) {
            case HISTORY -> {
                cells = new String[] {past, last(x), leaf};
                tones = java.util.Arrays.asList(pastTone, null, guess ? WARN : null);
            }
            case PUSH -> {
                Exchange e = x.line() == null ? null : x.line().exchangeToPush();
                cells = new String[] {past, here(x), push(x, e)};
                tones = java.util.Arrays.asList(pastTone, null, x.sent() >= PushMemory.LONG ? WARN : x.sent() >= 0 ? t -> t.info
                        : e == null ? WARN : e.status() != null && e.status() >= 400 ? BAD : null);
            }
            case SERVER -> {
                cells = new String[] {past, leaf, server(x)};
                tones = java.util.Arrays.asList(pastTone, guess ? WARN : null, null);
            }
            default -> {
                cells = new String[] {past, here(x), server(x)};
                tones = java.util.Arrays.asList(pastTone, cells[1].equals(NONE) ? WARN : null, cells[2].equals(NONE) ? WARN : null);
            }
        }
        List<String> notes = new java.util.ArrayList<>();
        if (x.group() == Group.IGNORED && x.why() != null) {
            notes.add(x.why());
        }
        notes.addAll(x.notes());
        String words = String.join(" ", String.join(" ", x.methods()), x.template(), x.op(), x.path(), x.host(), to, server(x), String.join(" ", notes),
                x.line() == null ? "" : x.line().branch(), x.around().stream().map(Entry::path).collect(Collectors.joining(" ")));
        return new CompareLine(x, List.copyOf(notes), cells, tones, words.toLowerCase(Locale.ROOT));
    }

    /** Every word of the search is somewhere in it. */
    boolean has(String[] search) {
        for (String w : search) {
            if (!words.contains(w)) {
                return false;
            }
        }
        return true;
    }

    /** "GET"; "3 method" for a question about more than one. */
    String method() {
        return api.method().isEmpty() ? api.methods().size() + " method" : api.method();
    }

    String path() {
        return api.template() + (api.op().isEmpty() ? "" : " [" + api.op() + "]");
    }

    // ------------------------------------------------------------------ the three places
    /** "2 lần, 200". */
    static String past(Entry x) {
        if (x.ask() != null) {
            int n = x.around().stream().mapToInt(Entry::times).sum();
            return n == 0 ? UNSEEN : n + " lần";
        }
        return x.times() == 0 ? UNSEEN : x.times() + " lần, " + code(x.best());
    }

    static String code(BurpHistory.Call c) {
        return c == null || c.status() == 0 ? "không trả lời" : String.valueOf(c.status());
    }

    /** "14:01, An". */
    static String last(Entry x) {
        return x.calls().isEmpty() ? "" : when(x.calls().get(0).timeMs()) + ", " + who(x.calls().get(0));
    }

    static String who(BurpHistory.Call c) {
        return Text.blank(c.who()) ? "Không rõ" : c.who();
    }

    static String here(Entry x) {
        if (x.ask() != null) {
            long n = x.around().stream().filter(m -> m.line() != null).count();
            return n == 0 ? NONE : n + " API";
        }
        ApiGroup g = x.line();
        return g == null ? NONE : (g.hidden() ? "Đang ẩn, " : "") + Hierarchy.leaf(Hierarchy.normalize(g.branch()));
    }

    static String server(Entry x) {
        List<Remote> l = x.ask() == null ? x.remote() : x.around().stream().flatMap(m -> m.remote().stream()).toList();
        if (l.isEmpty()) {
            return NONE;
        }
        Remote named = l.stream().filter(r -> !Text.blank(r.name())).findFirst().orElse(null);
        String who = l.stream().map(Remote::user).filter(u -> !Text.blank(u)).findFirst().orElse("");
        return (x.ask() != null || l.size() > 1 ? l.size() + " dòng" + (named == null ? "" : ", " + named.name()) : named == null ? "Có, chưa đặt tên" : named.name())
                + (who.isEmpty() || x.ask() != null ? "" : ", " + who);
    }

    private static String push(Entry x, Exchange e) {
        return x.sent() >= PushMemory.LONG ? "Đã đẩy, server chưa hiện" : x.sent() >= 0 ? "Đã đẩy, chờ server" : e == null ? NO_REPLY
                : e.status() + (e.timeMs() > 0 ? ", " + when(e.timeMs()) : "");
    }

    /** "14:01" today, "21/12" before. */
    static String when(long ms) {
        if (ms <= 0) {
            return "không rõ giờ";
        }
        java.time.ZonedDateTime t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault());
        boolean today = t.toLocalDate().equals(java.time.LocalDate.now());
        return java.time.format.DateTimeFormatter.ofPattern(today ? "HH:mm" : "dd/MM").format(t);
    }
}
