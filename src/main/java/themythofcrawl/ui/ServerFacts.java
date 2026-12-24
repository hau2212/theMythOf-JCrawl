package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import themythofcrawl.app.Compare;
import themythofcrawl.app.Engine;
import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.server.NameStyle;
import themythofcrawl.server.Reconcile;
import themythofcrawl.server.RoundStore;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.WriteLog;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17: the round as the page "Server" shows it: one row for every line of the server, and one for every API that is not there yet.
 * Worked out once, away from the window; the page only filters and sorts it.
 */
final class ServerFacts {
    /** What there is to say about a row, the most urgent first. {@code todo}: it is one of "Cần làm". */
    enum Kind {
        PUSH("Chưa đẩy", t -> t.danger, true, "API có trong extension mà round chưa có"),
        CLASH("Người khác vừa sửa", t -> t.orange, true, "Bạn định ghi nhưng dòng này vừa bị người khác đổi, nên đã bỏ qua. Chọn giữ bản nào"),
        CODE("Khác mã trả về", t -> t.orange, true, "Mã trả về trong extension và trên server khác nhau"),
        VULN("Server báo lỗ hổng", t -> t.danger, true, "Trên server đã đánh dấu có lỗ hổng, extension chưa đánh dấu lỗi nào"),
        NAME("Chờ ghi tên", t -> t.accent, true, "Dòng trên server chưa có tên, extension đã biết API này ở nhánh nào"),
        BRANCH("Tên khác nhánh", t -> t.warning, false, "Tên trên server không giống nhánh trong extension"),
        ALONE("Chỉ có trên server", t -> t.slate, false, "Extension chưa có API này"),
        SAME("Khớp", t -> t.success, false, "Có ở cả hai nơi, không có gì khác nhau"),
        FREE("Chưa có người làm", t -> t.neutral, false, "Ô người làm trên server đang trống");

        final String label;
        final Function<Theme, Theme.Token> tone;
        final boolean todo;
        final String tip;

        Kind(String label, Function<Theme, Theme.Token> tone, boolean todo, String tip) {
            this.label = label;
            this.tone = tone;
            this.todo = todo;
            this.tip = tip;
        }
    }

    /**
     * {@code item} null = not on the server; {@code api}: then the API that is missing there. {@code gid} 0 = not in the extension.
     * {@code mine}: the status in the extension, null = none.
     */
    record Row(String id, ServerItem item, Compare.Entry api, int gid, String method, String host, String path, String branch, Integer mine,
               Set<Kind> kinds, WriteLog.Clash clash, String words) {
        Kind kind() {
            for (Kind k : kinds) {
                return k;
            }
            return Kind.SAME;
        }

        boolean is(Kind k) {
            return kinds.contains(k);
        }

        boolean todo() {
            return kind().todo;
        }

        String name() {
            return item == null ? "" : item.name();
        }

        String owner() {
            return item == null ? "" : Text.nz(item.owner());
        }

        /** "Khác mã trả về 200 / 403", "Đã đẩy, chờ server". */
        String says() {
            return is(Kind.PUSH) && api.sent() >= 0 ? "Đã đẩy, chờ server" : kind().label;
        }

        String codes() {
            return kind() == Kind.CODE ? mine + " / " + item.statusCode() : "";
        }

        boolean has(String[] search) {
            for (String w : search) {
                if (!words.contains(w)) {
                    return false;
                }
            }
            return true;
        }
    }

    final String place;
    final List<Row> rows;
    /** Lines of the round, without the deleted ones. */
    final int lines, deleted;
    /** Null = it was not looked at yet, so nobody knows what is missing on the server. */
    final Integer missing;
    private final Map<Kind, Integer> counts = new EnumMap<>(Kind.class);
    private final Map<String, Row> byId = new HashMap<>();
    final int todo;
    /** Everybody who is named in the round, for the field "Người làm". */
    final List<String> people;

    private ServerFacts(String place, List<Row> rows, int lines, int deleted, Integer missing) {
        this.place = place;
        this.rows = rows;
        this.lines = lines;
        this.deleted = deleted;
        this.missing = missing;
        int n = 0;
        Set<String> who = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Row r : rows) {
            r.kinds.forEach(k -> counts.merge(k, 1, Integer::sum));
            byId.put(r.id, r);
            n += r.todo() ? 1 : 0;
            if (r.item != null) {
                who.add(r.owner().trim());
                who.add(Text.nz(r.item.user()).trim());
            }
        }
        who.remove("");
        todo = n;
        people = List.copyOf(who);
    }

    int count(Kind k) {
        return counts.getOrDefault(k, 0);
    }

    Row row(String id) {
        return byId.get(id);
    }

    static String id(ServerItem i) {
        return "s:" + i.id();
    }

    /** The server's own id of a row. */
    static String bareId(String row) {
        return row.substring(2);
    }

    /** The lines whose name is empty while the extension knows the API: the number of "Chờ ghi tên" here and in "Hộp việc". */
    static int unnamed(Reconcile.Result r) {
        return r == null ? 0 : (int) r.links().stream().filter(l -> l.item().nameEmpty()).count();
    }

    // ------------------------------------------------------------------ working it out
    /** What it is made of, taken on the EDT; {@link #of} may then run anywhere. */
    record From(String place, List<ServerItem> items, Reconcile.Result result, Compare.View view, Map<String, WriteLog.Clash> clashes,
                List<NameStyle> styles, boolean owners, Engine engine) {
    }

    static From from(MainPanel ui) {
        TrackingService t = ui.tracking;
        String at = t.place();
        Compare.View v = ui.compare.view();
        Reconcile.Result r = t.result();                  // with its own lines: both change together
        return new From(at, r == null ? t.items() : r.items(), r, v == null || !v.server() ? null : v, t.writes.log().clashes(at), t.nameStyles(), t.notesKnown(), ui.engine);
    }

    static ServerFacts of(From f) {
        Map<ServerItem, Reconcile.Link> links = new IdentityHashMap<>();
        if (f.result != null) {
            f.result.links().forEach(l -> links.put(l.item(), l));
        }
        List<Row> out = new ArrayList<>();
        if (f.view != null) {
            for (Compare.Entry x : f.view.groups().get(Compare.Group.PUSH)) {
                ApiGroup g = x.line();
                String branch = g == null ? "" : Text.nz(g.branch());
                out.add(new Row("a:" + x.key(), null, x, g == null ? 0 : g.gid(), x.method(), x.host(), x.template() + (x.op().isEmpty() ? "" : " [" + x.op() + "]"), branch,
                        g == null ? null : g.origStatus(), EnumSet.of(Kind.PUSH), null, words(x.method(), x.host(), x.template(), x.path(), branch, Kind.PUSH.label)));
            }
        }
        int deleted = 0;
        Map<String, String> said = new HashMap<>();
        for (ServerItem i : f.items) {
            if (i.deleted()) {
                deleted++;
                continue;
            }
            Reconcile.Link l = links.get(i);
            ApiGroup g = l == null ? null : f.engine.group(l.gid());
            Reconcile.GroupState s = g == null ? null : f.result.of(l.gid());
            EnumSet<Kind> k = EnumSet.noneOf(Kind.class);
            WriteLog.Clash c = f.clashes.get(i.id());
            if (c != null && !there(i, c.of().want().to())) {
                k.add(Kind.CLASH);
            } else {
                c = null;
            }
            Integer mine = g == null || g.origResult() == null ? null : g.origResult().status();
            if (s != null && s.state() == Reconcile.State.MISMATCH && mine != null) {
                k.add(Kind.CODE);
            }
            if (i.vulnerable() && (g == null || g.openBugCount() == 0)) {
                k.add(Kind.VULN);
            }
            String branch = g == null ? "" : Text.nz(g.branch());
            if (g == null) {
                k.add(Kind.ALONE);
            } else if (i.nameEmpty()) {
                k.add(Kind.NAME);
            } else if (f.styles.stream().noneMatch(st -> NameStyle.sameName(i.name(), said.computeIfAbsent(st.id() + "\n" + g.gid() + "\n" + i.method(), x -> suggest(f.engine, i, g, st))))) {
                k.add(Kind.BRANCH);
            }
            if (k.isEmpty()) {
                k.add(Kind.SAME);
            }
            if (f.owners && Text.blank(i.owner())) {
                k.add(Kind.FREE);
            }
            out.add(new Row(id(i), i, null, g == null ? 0 : g.gid(), i.method(), i.host(), i.pathWithQuery(), branch, mine, java.util.Collections.unmodifiableSet(k), c,
                    words(i.method(), i.url(), i.name(), i.owner(), i.user(), i.note(), i.status(), branch, k.iterator().next().label)));
        }
        return new ServerFacts(f.place, List.copyOf(out), f.items.size() - deleted, deleted, f.view == null ? null : f.view.count(Compare.Group.PUSH));
    }

    private static boolean there(ServerItem i, Map<String, String> want) {
        return want.entrySet().stream().allMatch(e -> WriteLog.field(i, e.getKey()).equals(e.getValue()));
    }

    /** With and without accents, so that either finds it. */
    static String words(String... of) {
        String s = String.join(" ", java.util.Arrays.stream(of).map(Text::nz).toList()).toLowerCase(Locale.ROOT), p = bare(s);
        return s.equals(p) ? s : s + "\n" + p;
    }

    private static String bare(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) > 127) {
                return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replace('đ', 'd');
            }
        }
        return s;
    }

    /** What a search box holds, word by word. */
    static String[] search(String text) {
        String t = Text.nz(text).trim().toLowerCase(Locale.ROOT);
        return t.isEmpty() ? new String[0] : t.split("\\s+");
    }

    /** The name a style gives a line from the branch of its API. */
    static String suggest(Engine e, ServerItem i, ApiGroup g, NameStyle st) {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("method", i.method());
        vars.put("stt", e.numbers().of(g));
        vars.put("account", Text.nz(e.workspaceName()));
        return st.apply(g.branch(), vars);
    }

    // ------------------------------------------------------------------ the standard file and the round
    /** Rows of the standard file (their numbers) that the round has. The lines are matched once, not once per row. */
    static Set<Integer> covered(List<ServerItem> items, Engine engine) {
        Set<Integer> out = new HashSet<>();
        for (ServerItem i : items) {
            TargetEntry m = i.deleted() ? null : engine.sameApi().row(i.method(), i.pathWithQuery(), new Service(i.host(), i.port(), i.secure()));
            if (m != null) {
                out.add(m.rowNo());
            }
        }
        return out;
    }

    /** Rows of the standard file the round does not have; null = there is no such file. */
    static List<TargetEntry> uncovered(List<ServerItem> items, Engine engine) {
        TargetList t = engine.targets();
        if (t == null) {
            return null;
        }
        Set<Integer> on = covered(items, engine);
        return t.entries().stream().filter(e -> !on.contains(e.rowNo())).toList();
    }

    // ------------------------------------------------------------------ times
    /** The time a server writes, as this computer's; 0 = it cannot be read. */
    static long ms(String s) {
        if (Text.blank(s)) {
            return 0;
        }
        String t = s.trim();
        try {
            return java.time.OffsetDateTime.parse(t).toInstant().toEpochMilli();
        } catch (java.time.DateTimeException e) {
            // without a zone it is taken as it stands
        }
        try {
            return java.time.LocalDateTime.parse(t.replace(' ', 'T')).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (java.time.DateTimeException e) {
            return 0;
        }
    }

    /** "14:01", "21/12"; what cannot be read stays as the server wrote it. */
    static String when(String s) {
        long ms = ms(s);
        return ms == 0 ? Text.nz(s) : CompareLine.when(ms);
    }

    /** "09:41" today, "24/12 09:41" before. */
    static String brief(long ms) {
        String d = CompareLine.when(ms);
        return ms <= 0 || d.contains(":") ? d : d + " " + java.time.format.DateTimeFormatter.ofPattern("HH:mm").withZone(java.time.ZoneId.systemDefault()).format(java.time.Instant.ofEpochMilli(ms));
    }

    /** The server's own time in this computer's time zone; when it tells none, when JCrawl saw the change. */
    static String when(RoundStore.Change ch) {
        String w = ch.when();
        if (Text.blank(w)) {
            return ch.foundMs() <= 0 ? "" : "thấy lúc " + ProjectStore.time(ch.foundMs());
        }
        try {
            return ProjectStore.time(java.time.OffsetDateTime.parse(w).toInstant().toEpochMilli());
        } catch (java.time.DateTimeException e) {
            return w;
        }
    }
}
