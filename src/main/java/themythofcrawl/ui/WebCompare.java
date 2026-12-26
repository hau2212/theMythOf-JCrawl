package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import themythofcrawl.app.Engine;
import themythofcrawl.core.AccessLook;
import themythofcrawl.core.AccessMatrix;
import themythofcrawl.core.ActivityLog;
import themythofcrawl.core.ExchangeDiff;
import themythofcrawl.core.Json;
import themythofcrawl.core.Personal;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.QaItem;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;

/**
 * V_16.21 (W2) "So hai vai trò": what two roles got from one API next to each other, line by line. Only what is there already: nothing is
 * sent from here. The lines are worked out once in the thread of the browser and handed out piece by piece.
 */
final class WebCompare {
    /** Lines in one answer. */
    static final int PIECE = 600;
    /** Around a line that differs so many equal ones are shown when only the differences are asked for. */
    static final int AROUND = 3;
    private static final int KEPT = 4, MAX_SPOTS = 2_000;
    private static final int LEFT = 1, RIGHT = 2, NO_LEFT = 4, NO_RIGHT = 8, HIDDEN = 16;

    private final MainPanel ui;
    private final WebReads reads;
    private final Map<String, Pair> kept = new LinkedHashMap<>(8, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Pair> e) {
            return size() > KEPT;
        }
    };
    private long no;

    WebCompare(MainPanel ui, WebReads reads) {
        this.ui = ui;
        this.reads = reads;
    }

    /** One role with what it sent and got. */
    private record Side(String key, String name, Integer status, Integer length, Long ms, Blob request, byte[] built, Blob response, String error) {
        byte[] sent() {
            return request != null ? Blob.bytesOf(request) : built;
        }
    }

    /** What is asked for, taken on the EDT; the bodies are read later. */
    private record Asked(ApiGroup g, List<RoleResult> roles, Side a, Side b, Set<String> hidden) {
    }

    /** Two sides worked out; good as long as they are the same messages. */
    private static final class Pair {
        final long id;
        final Object[] of;
        final ExchangeDiff.Both both;
        /** The number each line has on its side. */
        final int[] left, right;
        /** Lines to show when only the differences are asked for: the line, or minus how many are left out. */
        int[] only;
        /** First line of every place that differs. */
        final List<Integer> spots = new ArrayList<>();
        int places;
        int wide;
        boolean hiddenOnly;

        Pair(long id, Object[] of, ExchangeDiff.Both both) {
            this.id = id;
            this.of = of;
            this.both = both;
            int n = both.left().lines().size(), m = both.right().lines().size();
            left = numbers(n, both.left().filled());
            right = numbers(m, both.right().filled());
            boolean was = false, any = false;
            hiddenOnly = true;
            for (int i = 0; i < Math.max(n, m); i++) {
                boolean now = differs(i);
                if (now && !was) {
                    places++;
                    if (spots.size() < MAX_SPOTS) {
                        spots.add(i);
                    }
                }
                any |= now;
                hiddenOnly &= !now || hidden(i);
                was = now;
            }
            hiddenOnly &= any;
            both.left().lines().forEach(l -> wide = Math.max(wide, l.length()));
            both.right().lines().forEach(l -> wide = Math.max(wide, l.length()));
        }

        private static int[] numbers(int n, BitSet filled) {
            int[] out = new int[n];
            for (int i = 0, at = 0; i < n; i++) {
                out[i] = filled.get(i) ? 0 : ++at;
            }
            return out;
        }

        int size() {
            return Math.max(left.length, right.length);
        }

        boolean differs(int i) {
            return both.left().marked().get(i) || both.right().marked().get(i);
        }

        /** What differs there is what is not shown. */
        boolean hidden(int i) {
            return both.left().marked().get(i) && both.right().marked().get(i) && both.left().lines().get(i).equals(both.right().lines().get(i));
        }

        private String foundOf = "";
        private List<Integer> found = List.of();

        /** Where {@code text} (small letters) stands among the lines that are shown. */
        synchronized List<Integer> found(String text, boolean only, boolean bare) {
            String of = text + "\n" + only + bare;
            if (!of.equals(foundOf)) {
                int[] pick = only ? only() : null;
                List<Integer> out = new ArrayList<>();
                for (int at = 0, n = only ? pick.length : size(); at < n && out.size() < MAX_SPOTS; at++) {
                    int i = only ? pick[at] : at;
                    if (i >= 0 && (has(both.left().lines(), i, text, bare) || has(both.right().lines(), i, text, bare))) {
                        out.add(at);
                    }
                }
                found = out;
                foundOf = of;
            }
            return found;
        }

        private static boolean has(List<String> lines, int i, String text, boolean bare) {
            return i < lines.size() && (bare ? lines.get(i) : Personal.hide(lines.get(i))).toLowerCase(Locale.ROOT).contains(text);
        }

        synchronized int[] only() {
            if (only == null) {
                List<Integer> out = new ArrayList<>();
                int n = size(), until = 0;
                for (int i = 0; i < n; i++) {
                    if (!differs(i)) {
                        continue;
                    }
                    int from = Math.max(until, i - AROUND);
                    if (from > until) {
                        out.add(until - from);
                    }
                    for (int k = from; k < Math.min(n, i + AROUND + 1); k++) {
                        out.add(k);
                    }
                    until = Math.max(until, Math.min(n, i + AROUND + 1));
                }
                if (until < n && !out.isEmpty()) {
                    out.add(until - n);
                }
                only = out.stream().mapToInt(Integer::intValue).toArray();
            }
            return only;
        }
    }

    // ------------------------------------------------------------------ reading
    /** id, a and b (role names, "" = the best guess), part (0 answer, 1 headers, 2 request), only, bare (1 = phone numbers and addresses are shown), find, from. */
    Map<String, Object> read(Map<String, String> q) throws Exception {
        int gid = WebReads.intOf(q.get("id"));
        ApiGroup g = WebBridge.onEdt(() -> ui.engine.group(gid));
        if (g == null) {
            return null;
        }
        AccessMatrix m = reads.matrixOf(List.of(g));
        AccessMatrix.Row row = m.rows().isEmpty() ? null : m.rows().get(0);
        Asked k = WebBridge.onEdt(() -> asked(g, row, Text.nz(q.get("a")), Text.nz(q.get("b"))));
        ExchangeDiff.Part part = ExchangeDiff.Part.values()[Math.max(0, Math.min(2, WebReads.intOf(q.get("part"))))];
        Pair p = pair(k, part);
        boolean only = "1".equals(q.get("only")), bare = "1".equals(q.get("bare"));
        int from = Math.max(0, WebReads.intOf(q.get("from")));
        Map<String, Object> o = WebReads.map("pair", p.id, "from", from, "lines", lines(p, only, bare, from));
        if (from > 0) {
            return o;                                       // the rest of the page has it already
        }
        about(o, k, p, only, row);
        String find = Text.nz(q.get("find")).strip().toLowerCase(Locale.ROOT);
        if (!find.isEmpty()) {
            o.put("found", p.found(find, only, bare));
        }
        return o;
    }

    private Asked asked(ApiGroup g, AccessMatrix.Row row, String a, String b) {
        List<RoleResult> roles = new ArrayList<>(List.of(g.origResult()));
        roles.addAll(g.results());
        RoleResult left = find(roles, a), right = find(roles, b);
        left = left == null ? roles.get(0) : left;
        if (right == null) {
            // what is worth looking at first
            RoleResult first = left;
            right = roles.stream().filter(r -> r != first).min(java.util.Comparator.comparingInt(r -> r.original() ? 9 : AccessLook.rank(row == null ? null : row.cells().get(r.roleKey())))).orElse(left);
        }
        Set<String> hidden = new HashSet<>();
        ui.engine.roles().all().forEach(r -> r.rules().forEach(h -> hidden.add(h.name().toLowerCase(Locale.ROOT))));
        g.results().forEach(r -> r.rules().forEach(h -> hidden.add(h.name().toLowerCase(Locale.ROOT))));
        return new Asked(g, roles, side(g, left), side(g, right), hidden);
    }

    private static RoleResult find(List<RoleResult> roles, String key) {
        return key.isEmpty() ? null : roles.stream().filter(r -> key(r).equals(key)).findFirst().orElse(null);
    }

    private static String key(RoleResult r) {
        return r.original() ? Role.ORIGINAL_LABEL : r.roleKey();
    }

    private Side side(ApiGroup g, RoleResult r) {
        if (r.original()) {
            return new Side(key(r), Role.ORIGINAL_LABEL, g.origStatus(), g.origLength(), r.elapsedMs(), g.bare() ? null : g.origRequest(), null, g.origResponse(), "");
        }
        if (r.status() == null) {
            return new Side(key(r), r.roleKey(), null, null, null, null, null, null, Text.nz(r.error()));         // it never got an answer: a request alone proves nothing
        }
        return new Side(key(r), r.roleKey(), r.status(), r.length(), r.elapsedMs(), r.sentRequest(), r.sentRequest() != null ? null : ui.engine.shownRequestOf(g, r), r.responseBlob(), "");
    }

    private Pair pair(Asked k, ExchangeDiff.Part part) {
        String key = k.g.gid() + "\n" + k.a.key + "\n" + k.b.key + "\n" + part;
        Object[] of = {k.g, k.a.request, k.a.response, k.b.request, k.b.response, k.a.built == null ? null : java.util.Arrays.hashCode(k.a.built), k.b.built == null ? null : java.util.Arrays.hashCode(k.b.built),
                k.hidden};
        synchronized (kept) {
            Pair p = kept.get(key);
            if (p != null && same(p.of, of)) {
                return p;
            }
        }
        ExchangeDiff.Both both = ExchangeDiff.of(part, k.a.sent(), Blob.bytesOf(k.a.response), k.b.sent(), Blob.bytesOf(k.b.response), k.hidden);
        synchronized (kept) {
            Pair p = new Pair(++no, of, both);
            kept.put(key, p);
            return p;
        }
    }

    /** The same messages, not only equal ones: asking them for their bytes would read a file. */
    private static boolean same(Object[] a, Object[] b) {
        for (int i = 0; i < a.length; i++) {
            if (a[i] != b[i] && !((a[i] instanceof Integer || a[i] instanceof Set<?>) && a[i].equals(b[i]))) {
                return false;
            }
        }
        return true;
    }

    /** [number, text, number, text, marks] per line; [-n] = n equal lines are left out. */
    private static List<Object> lines(Pair p, boolean only, boolean bare, int from) {
        int[] pick = only ? p.only() : null;
        int n = only ? pick.length : p.size();
        List<Object> out = new ArrayList<>();
        for (int at = from; at < Math.min(n, from + PIECE); at++) {
            int i = only ? pick[at] : at;
            if (i < 0) {
                out.add(List.of(i));
                continue;
            }
            int marks = (p.both.left().marked().get(i) ? LEFT : 0) | (p.both.right().marked().get(i) ? RIGHT : 0) | (p.both.left().filled().get(i) || i >= p.left.length ? NO_LEFT : 0)
                    | (p.both.right().filled().get(i) || i >= p.right.length ? NO_RIGHT : 0) | (p.both.left().marked().get(i) && p.hidden(i) ? HIDDEN : 0);
            String a = i < p.left.length ? p.both.left().lines().get(i) : "", b = i < p.right.length ? p.both.right().lines().get(i) : "";
            if (!bare) {
                String x = Personal.hide(a), y = Personal.hide(b);
                marks |= (marks & 3) == 3 && x.equals(y) ? HIDDEN : 0;
                a = x;
                b = y;
            }
            out.add(List.of(i < p.left.length ? p.left[i] : 0, a, i < p.right.length ? p.right[i] : 0, b, marks));
        }
        return out;
    }

    private void about(Map<String, Object> o, Asked k, Pair p, boolean only, AccessMatrix.Row row) throws Exception {
        ApiGroup g = k.g;
        boolean ruled = ui.engine.expectedAccess().match(g.branch()) != null;
        List<Object> roles = new ArrayList<>();
        for (RoleResult r : k.roles) {
            AccessMatrix.Cell c = r.original() || row == null ? null : row.cells().get(r.roleKey());
            roles.add(WebReads.map("key", key(r), "status", r.original() ? g.origStatus() : r.status(), "label", r.original() ? "Lúc crawl" : AccessLook.word(c), "tone", r.original() ? "no" : WebReads.toneOf(c)));
        }
        o.putAll(WebReads.map("id", g.gid(), "method", g.method(), "path", ActivityLog.redact(g.shownPath()), "branch", g.branch(), "roles", roles, "a", side(k.a, row), "b", side(k.b, row),
                "different", p.both.different(), "total", p.both.total(), "cut", p.both.cut(), "hiddenOnly", p.hiddenOnly, "wide", p.wide, "rows", only ? p.only().length : p.size(),
                "places", p.places, "spots", only ? spots(p) : p.spots, "piece", PIECE));
        AccessMatrix.Cell c = row == null ? null : row.cells().get(k.b.key);
        boolean crawl = k.b.key.equals(Role.ORIGINAL_LABEL);
        boolean look = c != null && AccessLook.rank(c) <= 1;
        o.put("look", look);
        o.put("ask", crawl ? "" : look ? "Vai trò " + k.b.name + " có được dùng API này không?" : AccessLook.said(c) + ".");
        o.put("why", crawl ? "Bên phải là tài khoản crawl. Chọn một vai trò để xem kết luận." : AccessLook.why(c, ruled));
        o.put("seen", AccessLook.seen(g));
        String api = g.method() + " " + ActivityLog.redact(g.shownPath());
        o.put("question", crawl ? "" : "Vai trò " + k.b.name + " có được dùng " + api + " không?" + (WebReads.ok(k.b.status) ? " Hiện vẫn gọi được, trả về " + k.b.status + "." : ""));
        List<Object> types = new ArrayList<>();
        for (BugMark.Type t : BugMark.Type.values()) {
            types.add(WebReads.map("label", t.label, "about", t.explain));
        }
        BugMark.Type t = c != null && c.verdict() == AccessMatrix.Verdict.VIOLATION ? BugMark.Type.PRIVILEGE : BugMark.Type.IDOR;
        o.put("bug", WebReads.map("types", types, "type", t.ordinal(), "severities", java.util.Arrays.stream(BugMark.Severity.values()).map(x -> x.label).toList(), "severity", BugMark.Severity.HIGH.ordinal(),
                "statuses", java.util.Arrays.stream(BugMark.Status.values()).map(x -> x.label).toList(), "status", BugMark.Status.SUSPECT.ordinal(), "role", crawl ? "" : k.b.key,
                "note", ActivityLog.redact(AccessLook.evidence(g, c))));
        o.put("marked", g.bugs().stream().filter(b -> b.status().open()).map(b -> BugForm.words(b)).toList());
        o.put("asked", g.qa().stream().filter(x -> x.kind() == QaItem.Kind.QA).count());
    }

    /** Where the places that differ stand among the lines that are shown. */
    private static List<Integer> spots(Pair p) {
        List<Integer> out = new ArrayList<>();
        Set<Integer> first = new HashSet<>(p.spots);
        int[] only = p.only();
        for (int i = 0; i < only.length; i++) {
            if (only[i] >= 0 && first.contains(only[i])) {
                out.add(i);
            }
        }
        return out;
    }

    private static Map<String, Object> side(Side s, AccessMatrix.Row row) {
        boolean crawl = s.key.equals(Role.ORIGINAL_LABEL);
        AccessMatrix.Cell c = crawl || row == null ? null : row.cells().get(s.key);
        boolean none = s.response == null && s.status == null;
        return WebReads.map("key", s.key, "name", s.name, "status", s.status, "tone", crawl ? WebReads.ok(s.status) ? "ok" : "no" : WebReads.toneOf(c),
                "size", s.length == null ? "" : HistoryPane.number(s.length) + " byte" + (s.ms == null ? "" : ", " + HistoryPane.number((int) Math.min(Integer.MAX_VALUE, s.ms)) + " ms"), "none", !none ? "" : crawl ? "API này chưa có response lúc crawl" : s.error.isEmpty() ? "Vai trò này chưa gọi API này" : "Đã gửi nhưng không có trả lời",
                "error", ActivityLog.redact(Text.cut(s.error, 300)));
    }

    // ------------------------------------------------------------------ what is done from here (EDT)
    Map<String, Object> bug(Map<String, Object> body, WebBridge back) {
        ApiGroup g = ui.engine.group((int) Json.num(body, "id", -1));
        if (g == null) {
            return WebBridge.result(false, "API này không còn trong extension");
        }
        BugMark b = BugForm.fresh(ui, null, "", "").with(at(BugMark.Type.values(), body, "type", 0), at(BugMark.Severity.values(), body, "severity", BugMark.Severity.HIGH.ordinal()),
                at(BugMark.Status.values(), body, "status", BugMark.Status.SUSPECT.ordinal()), Text.cut(Json.str(body, "role", "").strip(), 200), Text.cut(Json.str(body, "note", "").strip(), 8_000));
        BugForm.save(ui, g, b, true);
        return back.undoable("Đã đánh dấu lỗi ở " + Text.apiLabel(g.gid()) + ": " + BugForm.words(b), () -> {
            if (ui.engine.removeBug(g, b.id())) {
                ui.engine.log("Bỏ lỗi vừa đánh dấu: " + BugForm.words(b), g.gid());
                ui.bugs.changed();
            }
        });
    }

    private static <T> T at(T[] all, Map<String, Object> body, String key, int def) {
        long i = Json.num(body, key, def);
        return all[(int) (i < 0 || i >= all.length ? def : i)];
    }

    Map<String, Object> ask(Map<String, Object> body, WebBridge back) {
        ApiGroup g = ui.engine.group((int) Json.num(body, "id", -1));
        String text = Text.cut(Json.str(body, "text", "").strip(), 8_000);
        if (g == null || text.isEmpty()) {
            return WebBridge.result(false, g == null ? "API này không còn trong extension" : "Câu hỏi còn trống");
        }
        Engine e = ui.engine;
        QaItem q = QaItem.create(QaItem.Kind.QA, text, List.of(), ui.project.ready() ? ui.project.myLetter() : "A", ui.project.ready() ? ui.project.me() : e.inventoryCatalog().memberName());
        e.putQa(g, q);
        return back.undoable("Đã đưa câu hỏi vào Hỏi đáp, " + Text.apiLabel(g.gid()), () -> {
            if (e.removeQa(g, q.id())) {
                e.log("Bỏ câu hỏi vừa đưa vào Hỏi đáp", g.gid());
            }
        });
    }
}
