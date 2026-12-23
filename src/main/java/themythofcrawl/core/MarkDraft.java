package themythofcrawl.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import themythofcrawl.core.ApiMatch.Rule;

/**
 * V_16.14 "bôi đen phần {id}": one path of a site and the parts of it that are highlighted. Says which other paths stand at the same
 * place, which of them are proposed as the same API and why, and which marks come out of what is ticked. Works on a copy of what
 * the index knows, changes nothing; one draft may be asked from any thread.
 */
public final class MarkDraft {
    /** The highlighted part of one piece: {@code before} and {@code after} stay as they are ("don-" ... ".json"). */
    public record Part(String before, String after, String name) {
        public static Part whole(String name) {
            return new Part("", "", name);
        }

        boolean fits(String v) {
            return v.length() > before.length() + after.length() && v.startsWith(before) && v.endsWith(after);
        }

        String inner(String v) {
            return v.substring(before.length(), v.length() - after.length());
        }

        String seg() {
            return before + "{" + name + "}" + after;
        }
    }

    /**
     * One combination of values at the marked places, or a path that stands at one of them and is something else.
     *
     * @param pieces    a path that has it, piece by piece
     * @param marked    which of the pieces are at a marked place
     * @param proposed  JCrawl would tick it
     * @param ticked    it goes into the API
     * @param follows   not ticked, but every value of it is ticked in another row: goes along
     * @param choice    can be ticked at all; false = something else follows behind
     * @param risky     answers in another way or sounds like a function: ticking it needs a warning
     */
    public record Row(String key, List<String> pieces, Set<Integer> marked, String why, boolean proposed, boolean ticked, boolean follows, boolean choice, boolean risky) {
        public String path() {
            return "/" + String.join("/", pieces);
        }
    }

    /**
     * What the user has done in the dialog.
     *
     * @param marks     piece (0 = the first) to its highlighted part
     * @param off       pieces that were a variable and are not any more: every value there is an API of its own
     * @param ticks     what the user ticked or unticked, by {@link Row#key}
     * @param everyHost paths of every host, and the marks count for every host
     * @param all       take in every new value from now on
     * @param strict    only paths with an entry in {@code ticks} are decided: what came after the dialog was filled is left open
     */
    public record Choice(Map<Integer, Part> marks, Set<Integer> off, Map<String, Boolean> ticks, boolean everyHost, boolean all, boolean strict) {
    }

    /**
     * @param template "/api/users/{user}"
     * @param marks    what is saved: one mark per highlighted part
     * @param gone     marks that go away because they are changed or not highlighted any more
     */
    public record Look(String template, List<Row> rows, List<Rule> marks, Set<String> gone) {
        /** All marks of the workspace after saving. */
        public List<Rule> all(Collection<Rule> now) {
            List<Rule> out = new ArrayList<>(now);
            out.removeIf(r -> gone.contains(ApiIndex.id(r)));
            marks.forEach(r -> ApiMarks.join(out, r));
            return out;
        }

        public long together() {
            return rows.stream().filter(r -> r.ticked() || r.follows()).count();
        }
    }

    record One(ApiMatch.Item item, String host, List<String> template) {
    }

    private final String host;
    private final List<String> home, template;
    private final List<One> calls;
    private final List<Rule> rules;
    private final List<ApiMatch.Ask> asks;
    private final Set<String> data, echoes = new HashSet<>();

    /** See {@link ApiIndex#draft}. */
    MarkDraft(String host, String path, List<String> template, List<One> calls, List<Rule> rules, List<ApiMatch.Ask> asks, Set<String> data) {
        this.host = host;
        this.home = ApiMatch.segments(path);
        this.template = template;
        this.calls = calls;
        this.rules = rules;
        this.asks = asks;
        this.data = data;
        calls.forEach(o -> echoes.addAll(o.item.call.echoes()));
    }

    /** The pieces of the path, as they are read. */
    public List<String> pieces() {
        return home;
    }

    public String host() {
        return host;
    }

    // ------------------------------------------------------------------ marks that are there
    /** The template in front of a piece, with what is highlighted now. */
    private String prefix(Map<Integer, Part> marks, Set<Integer> off, int i) {
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < i; k++) {
            sb.append('/').append(marks.containsKey(k) ? marks.get(k).seg() : off.contains(k) ? ApiMatch.literal(home.get(k)) : template.get(k));
        }
        return sb.toString();
    }

    private String prefix(Map<Integer, Part> marks, int i) {
        return prefix(marks, Set.of(), i);
    }

    private List<Rule> here(Map<Integer, Part> marks, int i) {
        String at = ApiMatch.at("", prefix(marks, i));
        return rules.stream().filter(r -> ("*".equals(r.host()) || r.host().equals(host)) && ApiMatch.at("", r.prefix()).equals(at)).toList();
    }

    /** The marks this path goes through already: what is highlighted when the dialog opens. */
    public Map<Integer, Part> marked() {
        Map<Integer, Part> out = new TreeMap<>();
        for (int i = 0; i < home.size(); i++) {
            String v = home.get(i);
            for (Rule r : here(out, i)) {
                if (r.pieces().size() == 2 && r.yes().contains(v) && !r.keep().contains(v)) {
                    out.put(i, new Part(r.pieces().get(0), r.pieces().get(1), r.name()));
                    break;
                }
            }
        }
        return out;
    }

    /** Parts JCrawl found out by itself: no mark says so. */
    public Map<Integer, Part> auto() {
        Map<Integer, Part> mine = marked(), out = new TreeMap<>();
        for (int i = 0; i < home.size() && i < template.size(); i++) {
            String t = template.get(i);
            int a = t.indexOf('{'), z = t.indexOf('}');
            if (!mine.containsKey(i) && a >= 0 && z > a && t.indexOf('{', a + 1) < 0) {
                Part p = new Part(t.substring(0, a), t.substring(z + 1), t.substring(a + 1, z));
                out.put(i, p.fits(home.get(i)) ? p : Part.whole(p.name()));
            }
        }
        return out;
    }

    /** One of the marks of this path counts for every host. */
    public boolean everyHost() {
        Map<Integer, Part> m = marked();
        return m.keySet().stream().anyMatch(i -> here(m, i).stream().anyMatch(r -> "*".equals(r.host()) && r.yes().contains(home.get(i))));
    }

    /** One of them takes in every new value. */
    public boolean everything() {
        Map<Integer, Part> m = marked();
        return m.keySet().stream().anyMatch(i -> here(m, i).stream().anyMatch(r -> r.all() && r.yes().contains(home.get(i))));
    }

    /** A name for a part that is highlighted: the one used there, else after the piece in front: /users/... is {user}. */
    public String name(Map<Integer, Part> marks, int i) {
        for (Rule r : here(marks, i)) {
            if (r.pieces().stream().allMatch(String::isEmpty)) {
                return r.name();
            }
        }
        String before = i == 0 ? "" : ApiMatch.plain(template.get(i - 1).contains("{") ? "" : home.get(i - 1)), n = one(before);
        if (n.isEmpty() || before.matches("api|apis|rest|gateway|svc|service|v\\d+")) {
            n = i == 0 || i < home.size() - 1 && !template.get(i - 1).contains("{") ? "session" : "ma";
        }
        String out = n;
        Set<String> used = new HashSet<>();
        marks.forEach((k, p) -> {
            if (k != i) {
                used.add(p.name());
            }
        });
        template.stream().filter(s -> s.contains("{")).forEach(s -> used.add(s.substring(s.indexOf('{') + 1, s.indexOf('}'))));
        for (int k = 2; used.contains(out); k++) {
            out = n + k;
        }
        return out;
    }

    /** "categories" -> "category". Vietnamese words have no plural in s. */
    private static String one(String s) {
        return s.length() > 24 ? s.substring(0, 24) : s.endsWith("ies") && s.length() > 4 ? s.substring(0, s.length() - 3) + "y"
                : s.matches(".*(ss|x|ch|sh)es") ? s.substring(0, s.length() - 2) : s.endsWith("s") && !s.matches(".*(ss|us|is)") && s.length() > 3 ? s.substring(0, s.length() - 1) : s;
    }

    /** Letters, digits, - and _ only; never empty. */
    public static String cleanName(String s) {
        String n = Text.nz(s).trim().replaceAll("[^\\p{L}\\p{N}_-]", "");
        return n.isEmpty() ? "id" : n.length() > 40 ? n.substring(0, 40) : n;
    }

    // ------------------------------------------------------------------ who stands there
    private static final class Group {
        final List<String> values = new ArrayList<>();
        final List<ApiMatch.Item> items = new ArrayList<>();
        One example;
        Map<String, List<ApiMatch.Shape>> says;
        String why;
        Boolean in;
        boolean risky;
    }

    /** The marks as they are but for what the user highlighted: a mark that is not highlighted any more is taken off. */
    public Look look(Map<Integer, Part> marks, Map<String, Boolean> ticks, boolean everyHost, boolean all) {
        Set<Integer> off = new TreeSet<>(marked().keySet());
        off.removeAll(marks.keySet());
        return look(new Choice(marks, off, ticks, everyHost, all, false));
    }

    public Look look(Choice c) {
        TreeMap<Integer, Part> m = new TreeMap<>(c.marks());
        Set<Integer> off = c.off();
        Map<String, Boolean> ticks = c.ticks();
        boolean everyHost = c.everyHost(), all = c.all();
        Set<String> gone = new TreeSet<>();
        Map<Integer, Rule> base = new HashMap<>();
        Map<Integer, Part> now = marked();
        for (int i : now.keySet()) {
            if (!m.containsKey(i) && !off.contains(i)) {
                continue;
            }
            here(now, i).stream().filter(r -> r.yes().contains(home.get(i))).forEach(r -> gone.add(ApiIndex.id(r)));
        }
        for (Map.Entry<Integer, Part> e : m.entrySet()) {
            int i = e.getKey();
            Part p = e.getValue();
            List<Rule> l = here(m, i);
            l.stream().filter(r -> r.yes().contains(home.get(i)) && !r.keep().contains(home.get(i))).findFirst()
                    .or(() -> l.stream().filter(r -> r.name().equals(p.name()) && r.pieces().equals(List.of(p.before(), p.after()))).findFirst())
                    .ifPresent(r -> {
                        base.put(i, r);
                        gone.add(ApiIndex.id(r));
                    });
        }
        List<Rule> out = apart(m, off, everyHost, now);
        if (m.isEmpty()) {
            return new Look(prefix(m, off, home.size()), List.of(), out, gone);
        }
        List<Integer> at = new ArrayList<>(m.keySet());
        int last = m.lastKey();
        Map<String, Group> groups = new LinkedHashMap<>();
        Map<String, One> others = new TreeMap<>();          // place + value -> a path that has it and goes on differently
        Map<Integer, Map<String, Set<String>>> next = new HashMap<>();
        for (One o : calls) {
            if (!everyHost && !o.host.equals(host)) {
                continue;
            }
            int stop = stop(o, m, off, last);
            for (int i : at) {
                if (i < stop) {
                    next.computeIfAbsent(i, k -> new HashMap<>()).computeIfAbsent(o.item.segs.get(i), k -> new TreeSet<>()).add(o.item.next(i));
                    if (stop <= last) {
                        others.merge(i + "\n" + o.item.segs.get(i), o, (x, y) -> y.item.segs.size() < x.item.segs.size() ? y : x);
                    }
                }
            }
            if (stop > last) {
                List<String> v = at.stream().map(o.item.segs::get).toList();
                Group g = groups.computeIfAbsent(String.join("\n", v), k -> new Group());
                if (g.items.isEmpty()) {
                    g.values.addAll(v);
                }
                g.items.add(o.item);
                if (g.example == null || better(o, g.example)) {
                    g.example = o;
                }
            }
        }
        String own = String.join("\n", at.stream().map(home::get).toList());
        if (c.strict()) {
            groups.keySet().removeIf(k -> !k.equals(own) && !ticks.containsKey(k));
            others.keySet().removeIf(k -> !ticks.containsKey(k));
        }
        judge(groups, own, m, base);

        Map<Integer, Set<String>> yes = new HashMap<>();
        at.forEach(i -> yes.put(i, new TreeSet<>()));
        groups.forEach((k, g) -> {
            if (k.equals(own) || ticks.getOrDefault(k, g.in)) {
                for (int j = 0; j < at.size(); j++) {
                    yes.get(at.get(j)).add(g.values.get(j));
                }
            }
        });
        for (int j = 0; j < at.size(); j++) {
            yes.get(at.get(j)).add(home.get(at.get(j)));
        }
        List<Row> rows = new ArrayList<>();
        Set<Integer> spots = new TreeSet<>(at);
        Map<Integer, Set<String>> keep = new HashMap<>(), seen = new HashMap<>();
        at.forEach(i -> keep.put(i, new TreeSet<>()));
        groups.forEach((k, g) -> {
            boolean on = k.equals(own) || ticks.getOrDefault(k, g.in), along = true;
            for (int j = 0; j < at.size(); j++) {
                String v = g.values.get(j);
                seen.computeIfAbsent(at.get(j), x -> new HashSet<>()).add(v);
                if (!yes.get(at.get(j)).contains(v)) {
                    along = false;
                    keep.get(at.get(j)).add(v);
                }
            }
            rows.add(new Row(k, g.example.item.segs, spots, !on && along ? "từng phần đều đã tích ở dòng khác" : g.why, g.in || k.equals(own), on, !on && along, !k.equals(own), g.risky));
        });
        rows.sort(java.util.Comparator.comparing((Row r) -> !r.key().equals(own)).thenComparing(r -> !r.proposed()).thenComparing(Row::path));
        Set<String> shown = new HashSet<>();
        others.forEach((k, o) -> {
            int i = Integer.parseInt(k.substring(0, k.indexOf('\n')));
            String v = k.substring(k.indexOf('\n') + 1);
            if (!yes.get(i).contains(v) && !keep.get(i).contains(v)) {
                if (all) {
                    keep.get(i).add(v);
                }
                if (shown.add(k)) {
                    rows.add(new Row(k, o.item.segs, Set.of(i), m.get(i).fits(v) ? "phía sau khác" : "khác dạng", false, false, false, false, false));
                }
            }
        });
        for (int i : at) {
            Part p = m.get(i);
            Rule b = base.get(i);
            Set<String> y = yes.get(i), n = new TreeSet<>(), k = keep.get(i);
            if (b != null) {                                 // values nobody has seen here: a teammate has
                b.yes().stream().filter(v -> p.fits(v) && !seen.getOrDefault(i, Set.of()).contains(v)).forEach(y::add);
                b.keep().stream().filter(v -> !y.contains(v)).forEach(k::add);
                n.addAll(b.next());
            }
            next.getOrDefault(i, Map.of()).forEach((v, s) -> {
                if (y.contains(v)) {
                    n.addAll(s);
                }
            });
            if (m.containsKey(i + 1)) {
                n.clear();
                n.add("*");
            }
            out.add(new Rule(everyHost ? "*" : host, prefix(m, off, i), p.name(), List.of(p.before(), p.after()), Set.copyOf(y), Set.copyOf(k), Set.copyOf(n), all));
        }
        return new Look(prefix(m, off, home.size()), List.copyOf(rows), out, gone);
    }

    /** Parts that are no variable any more: every value there is kept apart, or proof would put them together again at once. */
    private List<Rule> apart(TreeMap<Integer, Part> m, Set<Integer> off, boolean everyHost, Map<Integer, Part> was) {
        List<Rule> out = new ArrayList<>();
        for (int i : off) {
            if (i >= home.size() || m.containsKey(i)) {
                continue;
            }
            Set<String> values = new TreeSet<>(Set.of(home.get(i)));
            for (One o : calls) {
                if ((everyHost || o.host.equals(host)) && o.item.segs.size() > i && stop(o, m, off, i - 1) == i) {
                    values.add(o.item.segs.get(i));
                }
            }
            here(was, i).stream().filter(r -> r.yes().contains(home.get(i))).forEach(r -> values.addAll(r.keep()));
            out.add(Rule.whole(everyHost ? "*" : host, prefix(m, off, i), "id", Set.of(), Set.copyOf(values), Set.of()));
        }
        return out;
    }

    /** How far this path is the same one: the first piece that differs, {@code last + 1} when all marked places are reached. */
    private int stop(One o, Map<Integer, Part> m, Set<Integer> off, int last) {
        for (int i = 0; i <= last; i++) {
            if (i >= o.item.segs.size()) {
                return i;
            }
            String v = o.item.segs.get(i);
            Part p = m.get(i);
            if (p != null ? !p.fits(v) : !v.equals(home.get(i)) && !(!off.contains(i) && template.get(i).contains("{") && o.template.get(i).equals(template.get(i)))) {
                return i;
            }
        }
        return last + 1;
    }

    /** The path that looks most like the one of the dialog. */
    private boolean better(One a, One b) {
        int x = Math.abs(a.item.segs.size() - home.size()), y = Math.abs(b.item.segs.size() - home.size());
        return x != y ? x < y : String.join("/", a.item.segs).compareTo(String.join("/", b.item.segs)) < 0;
    }

    // ------------------------------------------------------------------ which of them are the same
    private void judge(Map<String, Group> groups, String own, TreeMap<Integer, Part> m, Map<Integer, Rule> base) {
        List<Integer> at = new ArrayList<>(m.keySet());
        int last = m.lastKey();
        Group first = groups.get(own);
        Map<Integer, Set<String>> known = new HashMap<>();
        at.forEach(i -> known.put(i, new HashSet<>(Set.of(home.get(i)))));
        Set<Map<String, List<ApiMatch.Shape>>> say = new LinkedHashSet<>();
        groups.values().forEach(g -> g.says = ApiMatch.compute(g.items, last + 1));
        if (first != null) {
            first.in = true;
            first.why = "đường dẫn đang chọn";
            say.add(first.says);
        }
        ApiMatch.Ask ask = question(m, last);
        List<Group> open = new ArrayList<>(groups.values());
        open.removeIf(g -> g.in != null);
        for (Group g : List.copyOf(open)) {                  // decided before
            boolean yes = true, no = false;
            for (int j = 0; j < at.size(); j++) {
                Rule b = base.get(at.get(j));
                yes &= b != null && b.yes().contains(g.values.get(j)) && !b.keep().contains(g.values.get(j)) || home.get(at.get(j)).equals(g.values.get(j));
                no |= b != null && b.keep().contains(g.values.get(j));
            }
            if (yes || no) {
                g.in = !no;
                g.why = no ? "bạn đã để riêng" : "đã duyệt trước đây";
                open.remove(g);
                if (!no) {
                    say.add(g.says);
                    for (int j = 0; j < at.size(); j++) {
                        known.get(at.get(j)).add(g.values.get(j));
                    }
                }
            }
        }
        for (boolean more = true; more; ) {                  // one that agrees may be what the next one is compared with
            more = false;
            for (Group g : List.copyOf(open)) {
                String why = proof(g, at, m, known, say, ask);
                if (why == null) {
                    continue;
                }
                g.in = true;
                g.why = why;
                open.remove(g);
                say.add(g.says);
                for (int j = 0; j < at.size(); j++) {
                    known.get(at.get(j)).add(g.values.get(j));
                }
                more = true;
            }
        }
        for (Group g : open) {
            g.in = false;
            int same = against(g, say), word = word(g, at, m, known);
            String odd = odd(g, at, m, known);
            g.risky = same < 0 || word == 2 || word == 1 && same == 0;
            g.why = same < 0 ? "trả về khác hẳn" : odd != null && word < 2 ? (same > 0 ? "cùng kiểu, nhưng " : "") + odd : word == 2 || word == 1 && same == 0 ? "giống tên một chức năng"
                    : g.says.isEmpty() ? "chưa có lần gọi thành công" : "chưa có gì chứng minh";
            if (ask != null && same >= 0 && word < 2 && ask.apart().containsKey(g.values.get(at.size() - 1))) {
                g.why = ask.apart().get(g.values.get(at.size() - 1));
            }
        }
    }

    private static int against(Group g, Set<Map<String, List<ApiMatch.Shape>>> say) {
        int best = 0;
        for (Map<String, List<ApiMatch.Shape>> s : say) {
            int c = ApiMatch.clash(g.says, s);
            if (c < 0) {
                return -1;
            }
            best = Math.max(best, c);
        }
        return best;
    }

    /** How much the values nobody approved sound like the name of a function, see {@link ApiMatch#routeWord}. */
    private static int word(Group g, List<Integer> at, Map<Integer, Part> m, Map<Integer, Set<String>> known) {
        int word = 0;
        for (int j = 0; j < at.size(); j++) {
            String v = g.values.get(j);
            word = known.get(at.get(j)).contains(v) ? word : Math.max(word, ApiMatch.routeWord(m.get(at.get(j)).inner(v)));
        }
        return word;
    }

    /** A plain word between numbers, dates and codes is a function until the user says otherwise; so is one no reply ever showed when it showed the others. */
    private String odd(Group g, List<Integer> at, Map<Integer, Part> m, Map<Integer, Set<String>> known) {
        for (int j = 0; j < at.size(); j++) {
            int i = at.get(j);
            String v = g.values.get(j), in = m.get(i).inner(v);
            if (known.get(i).contains(v) || ApiMatch.kind(in) != ApiMatch.Kind.WORD && !(ApiMatch.kind(in) == ApiMatch.Kind.TEXT && ApiMatch.routeWord(in) == 0 && !in.matches(".*\\d.*"))) {
                continue;
            }
            if (known.get(i).stream().allMatch(k -> m.get(i).fits(k) && coded(m.get(i).inner(k)))) {
                return "là chữ thường giữa các mã";
            }
            if (!said(g, v, in) && known.get(i).stream().filter(k -> data.contains(k) || data.contains(m.get(i).inner(k)) || echoed(k)).count() * 2 > known.get(i).size()) {
                return "không có trong dữ liệu đã thấy, các giá trị kia thì có";
            }
        }
        return null;
    }

    private static boolean coded(String v) {
        ApiMatch.Kind k = ApiMatch.kind(v);
        return ApiMatch.sure(k) || k == ApiMatch.Kind.CODE || k == ApiMatch.Kind.MAYBE_RANDOM;
    }

    private boolean said(Group g, String v, String in) {
        return data.contains(v) || data.contains(in) || g.items.stream().anyMatch(it -> it.call.echoes().contains(v) || it.call.echoes().contains(in));
    }

    private boolean echoed(String v) {
        return echoes.contains(v);
    }

    /** Why this one is the same API, null = nothing says so. */
    private String proof(Group g, List<Integer> at, Map<Integer, Part> m, Map<Integer, Set<String>> known, Set<Map<String, List<ApiMatch.Shape>>> say, ApiMatch.Ask ask) {
        int same = against(g, say), word = word(g, at, m, known);
        if (same < 0 || word == 2 || word == 1 && same == 0 || odd(g, at, m, known) != null) {
            return null;
        }
        boolean all = true, kind = true, said = true, asked = ask != null && ask.likely();
        for (int j = 0; j < at.size(); j++) {
            String v = g.values.get(j), in = m.get(at.get(j)).inner(v), mine = m.get(at.get(j)).inner(home.get(at.get(j)));
            if (known.get(at.get(j)).contains(v)) {
                continue;
            }
            all = false;
            kind &= ApiMatch.sure(ApiMatch.kind(in)) && ApiMatch.kind(in) == ApiMatch.kind(mine);
            said &= said(g, v, in);
            asked = asked && ask.values().contains(v);
        }
        return all ? "từng phần đều đã có ở đường dẫn khác" : same > 0 ? "trả về cùng kiểu" : kind ? "cùng dạng số hoặc mã" : said ? "có trong dữ liệu trả về"
                : asked ? ask.why().stream().filter(w -> !w.startsWith("có số")).findFirst().orElse("đang được hỏi cùng chỗ") : null;
    }

    /** The question about the last marked place, when there is one and the pieces in front are the same for all. */
    private ApiMatch.Ask question(TreeMap<Integer, Part> m, int last) {
        String at = ApiMatch.at("", prefix(m, last)), v = home.get(last);
        List<String> pieces = List.of(m.get(last).before(), m.get(last).after());
        return asks.stream().filter(q -> q.host().equals(host) && ApiMatch.at("", q.prefix()).equals(at) && q.values().contains(v)
                && (q.pieces().equals(pieces) || q.pieces().stream().allMatch(String::isEmpty))).findFirst().orElse(null);
    }

    // ------------------------------------------------------------------ what it does to the list
    /**
     * @param before lines that become fewer, {@code after}: how many are left of them
     * @param split  lines that fall apart
     * @param renamed lines that only get another path
     */
    public record Effect(int before, int after, int split, int renamed) {
        public static Effect of(Map<String, String> now, Map<String, String> then) {
            Map<String, Set<String>> from = new HashMap<>(), to = new HashMap<>();
            then.forEach((id, k) -> {
                String old = now.getOrDefault(id, id);
                from.computeIfAbsent(k, x -> new HashSet<>()).add(old);
                to.computeIfAbsent(old, x -> new HashSet<>()).add(k);
            });
            int before = 0, after = 0, renamed = 0;
            for (Map.Entry<String, Set<String>> e : from.entrySet()) {
                if (e.getValue().size() > 1) {
                    before += e.getValue().size();
                    after++;
                } else if (!e.getValue().contains(e.getKey()) && to.get(e.getValue().iterator().next()).size() == 1) {
                    renamed++;
                }
            }
            return new Effect(before, after, (int) to.values().stream().filter(s -> s.size() > 1).count(), renamed);
        }
    }
}
