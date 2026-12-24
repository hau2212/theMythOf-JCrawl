package themythofcrawl.carry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Stream;

import themythofcrawl.app.GroupCodec;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.ApiMarks;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiVersion;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.MergeNote;
import themythofcrawl.rolereq.RoleRules;

/**
 * V_16.13 (P3, P5): the work of another workspace into the main one. With {@link Known} (what both sides were when they were
 * last the same work) each part of each API is compared three ways, so it is clear who changed what, deletions included. Without
 * it nothing is ever deleted and what differs is listed for the user.
 *
 * <p>Reads both sides and computes; nothing is written here. The main side never loses an API or a number.
 */
public final class Merge {
    public enum Take { MAIN, OTHER }

    /**
     * What both sides were when they were last the same work.
     *
     * @param gids     the other side's API number to the main side's; one that is not named has none there, never the same number
     * @param branches the other side's branch id to the main side's, in the same way
     * @param part     V_16.16: the other side only ever had some of the branches
     */
    public record Known(Map<Integer, Map<String, Object>> main, Map<String, Object> mainState,
                        Map<Integer, Map<String, Object>> other, Map<String, Object> otherState,
                        Map<Integer, Integer> gids, Map<Long, Long> branches, boolean part) {
        Known(Map<Integer, Map<String, Object>> main, Map<String, Object> mainState, Map<Integer, Map<String, Object>> other,
              Map<String, Object> otherState, Map<Integer, Integer> gids, Map<Long, Long> branches) {
            this(main, mainState, other, otherState, gids, branches, false);
        }
    }

    /**
     * One thing both sides changed, each in its own way.
     *
     * @param gid   the API's number on the main side
     * @param other its number on the other side
     */
    public record Conflict(int gid, int other, String api, String part, String key, String mainText, String otherText, Take taken) {
        public String id() {
            return other + "|" + part + "|" + key;
        }
    }

    /** An API only the other side had. */
    public record Added(int from, int gid, String api) {
    }

    /** Where a message of the result comes from. */
    public interface Src {
        byte[] bytes();
    }

    /** One API to be written. */
    public record Api(Map<String, Object> doc, Map<String, Src> files) {
    }

    public static final class Result {
        public final TreeMap<Integer, Api> write = new TreeMap<>();
        public final TreeSet<Integer> delete = new TreeSet<>();
        public Map<String, Object> state = Map.of();
        /** What the main side's APIs were before. */
        Map<Integer, Map<String, Object>> prints = Map.of();
        /** Every living API of the other side: its number there to the number here. */
        public final Map<Integer, Integer> gids = new TreeMap<>();
        public final Map<Long, Long> branches = new TreeMap<>();
        public final List<Added> added = new ArrayList<>();
        public final List<Conflict> conflicts = new ArrayList<>();
        /** APIs of the main side that got something from the other side. */
        public final TreeSet<Integer> updated = new TreeSet<>();
        /** APIs one side deleted and the other changed: kept. */
        public final TreeSet<Integer> kept = new TreeSet<>();
        /** V_16.14: APIs of {@link #added} that are shown inside the line of another one. */
        final Set<Integer> inside = new HashSet<>();
        /** What differs outside the APIs and was decided for the main side. */
        public final List<String> notes = new ArrayList<>();
        /** The two sides have not the same Excel list: rows are matched again when the workspace opens. */
        public boolean otherList;

        public boolean nothing() {
            return write.isEmpty() && delete.isEmpty() && notes.isEmpty() && !stateChanged;
        }

        boolean stateChanged;

        /** New lines the user gets to see. */
        public int newLines() {
            return added.size() - inside.size();
        }
    }

    private final WsDoc main;
    private final WsDoc other;
    private final Map<Integer, Map<String, Object>> mainPrints;
    private final Map<Integer, Map<String, Object>> otherPrints;
    private final Known known;
    private final String otherName;
    private final String otherMachine;
    private final long now;
    private final Function<Conflict, Take> choose;
    private final Result out = new Result();
    private final Names names;
    /** V_16.14: the marks after the merge, and the values each side decided differently. */
    final List<ApiMatch.Rule> marks;
    final Set<String> odd = new TreeSet<>();
    private final MergeApis apis;
    /** API of the main side -> number, on the other side, of the API whose line it goes into. */
    private final Map<Integer, Integer> foldTo = new HashMap<>();
    /** Lines the workspace has to look at: taken out of another one, or new here and the first of their API on the other side. */
    final Set<Integer> look = new TreeSet<>();
    /** Main side: the document of every API that lives on (renamed branches applied), before and after changes. */
    private final TreeMap<Integer, Map<String, Object>> docs = new TreeMap<>();

    private Merge(WsDoc main, WsDoc other, Map<Integer, Map<String, Object>> otherPrints, Known known, String otherName,
                  String otherMachine, long now, Function<Conflict, Take> choose) {
        this.main = main;
        this.other = other;
        this.mainPrints = Prints.of(main);
        this.otherPrints = otherPrints;
        this.known = known;
        this.otherName = Text.blank(otherName) ? "máy kia" : otherName;
        this.otherMachine = otherMachine;
        this.now = now;
        this.choose = choose == null ? c -> null : choose;
        this.names = Names.of(main.state, other.state, known);
        this.marks = ApiMarks.merge(MergeApis.rules(main.state), MergeApis.rules(other.state), known == null ? List.of() : MergeApis.rules(known.mainState()),
                known == null ? List.of() : MergeApis.rules(known.otherState()), known != null, odd);
        this.apis = new MergeApis(main, other, marks);
    }

    /**
     * @param other       the other side; an API that did not change since {@code known} may have no document
     * @param otherPrints what every API of the other side is now
     * @param choose      the user's choice for a conflict, null = decide by itself
     * @throws IllegalStateException the result would not be a sound workspace: nothing may be written
     */
    public static Result run(WsDoc main, WsDoc other, Map<Integer, Map<String, Object>> otherPrints, Known known, String otherName,
                             String otherMachine, long now, Function<Conflict, Take> choose) {
        return new Merge(main, other, otherPrints, known, otherName, otherMachine, now, choose).run();
    }

    private Result run() {
        out.prints = mainPrints;
        main.apis.forEach((gid, doc) -> {
            Map<String, Object> d = new LinkedHashMap<>(doc);
            names.mainNow.rewrite(d);
            docs.put(gid, d);
            if (!Prints.same(d, doc)) {
                out.write.put(gid, new Api(d, filesOf(main, gid)));
            }
        });
        Map<Integer, Integer> pairs = pair();
        TreeSet<Integer> fresh = new TreeSet<>();
        for (Integer c : otherPrints.keySet()) {
            Integer m = pairs.get(c);
            if (m != null) {
                out.gids.put(c, m);
                merge(m, c);
            } else {
                fresh.add(c);
            }
        }
        if (known != null) {
            deletedThere(pairs, fresh);
        }
        add(fresh);
        lines();
        MergeState st = new MergeState(this, main, other, known, names, docs, out);
        out.state = st.run();
        out.stateChanged = !Prints.same(out.state, main.state);
        check();
        return out;
    }

    // ------------------------------------------------------------------ which API is which
    /** The main side's number of an API both sides had, or null. */
    private Integer mapped(int c) {
        if (known == null || !known.other().containsKey(c)) {
            return null;
        }
        Integer m = known.gids().get(c);
        return m != null && known.main().containsKey(m) ? m : null;
    }

    private static boolean sameApi(Map<String, Object> now, Map<String, Object> then) {
        return now != null && then != null && Objects.equals(now.get(Prints.BORN), then.get(Prints.BORN));
    }

    private Map<Integer, Integer> pair() {
        Map<Integer, Integer> pairs = new HashMap<>();
        Set<Integer> taken = new HashSet<>();
        for (Integer c : otherPrints.keySet()) {
            Integer m = mapped(c);
            if (m != null && sameApi(otherPrints.get(c), known.other().get(c)) && sameApi(mainPrints.get(m), known.main().get(m))) {
                pairs.put(c, m);
                taken.add(m);
            }
        }
        // deleted there and not touched here: it goes, also when the other side captured the same API again
        Set<Integer> going = new HashSet<>();
        if (known != null) {
            for (Integer c : known.other().keySet()) {
                Integer m = mapped(c);
                if (m != null && !taken.contains(m) && !sameApi(otherPrints.get(c), known.other().get(c))
                        && sameApi(mainPrints.get(m), known.main().get(m)) && mainSame(m)) {
                    going.add(m);
                }
            }
        }
        Map<String, List<Integer>> free = new HashMap<>();
        docs.forEach((m, d) -> {
            String k = apis.main(m);
            if (k != null && !taken.contains(m) && !going.contains(m)) {
                free.computeIfAbsent(k, x -> new ArrayList<>()).add(m);
            }
        });
        // new on both sides: the same API in the same branch is one, then two first captures of the same API are one
        for (int round = 0; round < 2; round++) {
            for (Integer c : otherPrints.keySet()) {
                Map<String, Object> d = other.apis.get(c);
                List<Integer> same = d == null || pairs.containsKey(c) || bothHad(c) && otherSame(c) ? null : free.get(apis.other(c));
                if (same == null) {
                    continue;
                }
                String branch = names.otherNow.apply(Json.str(d, "branch", ""));
                boolean first = Json.num(d, "dup_no", 1) <= 1;
                for (Integer m : same) {
                    Map<String, Object> md = docs.get(m);
                    if (into(d) != 0 || into(md) != 0) {     // inside another line: only the same address is the same
                        if ((into(d) != 0) == (into(md) != 0) && address(d).equals(address(md))) {
                            pairs.put(c, m);
                            same.remove(m);
                            break;
                        }
                        continue;
                    }
                    if (round == 0 ? Hierarchy.same(Json.str(md, "branch", ""), branch) : first && Json.num(md, "dup_no", 1) <= 1) {
                        pairs.put(c, m);
                        same.remove(m);
                        break;
                    }
                }
            }
        }
        return pairs;
    }

    private static int into(Map<String, Object> doc) {
        return (int) Json.num(doc, "folded_into", 0);
    }

    private static String address(Map<String, Object> doc) {
        return ApiIndex.clean(Json.str(doc, "path", "/"));
    }

    /** Not new on the other side; the main side may have deleted it since, or long ago. */
    private boolean bothHad(int c) {
        return known != null && known.other().containsKey(c) && sameApi(otherPrints.get(c), known.other().get(c));
    }

    /** APIs the other side deleted, and those the main side deleted while the other changed them. */
    private void deletedThere(Map<Integer, Integer> pairs, TreeSet<Integer> fresh) {
        Set<Integer> living = new HashSet<>(pairs.values());
        for (Integer c : known.other().keySet()) {
            Integer m = mapped(c);
            boolean lives = otherPrints.containsKey(c) && sameApi(otherPrints.get(c), known.other().get(c));
            boolean mainLives = m != null && sameApi(mainPrints.get(m), known.main().get(m));
            if (lives && !mainLives && !pairs.containsKey(c)) {
                if (otherSame(c) || !other.apis.containsKey(c)) {
                    fresh.remove(c);                         // deleted here, not touched there: what was touched is in the file
                } else {
                    kept.put(c, "Bản chính đã xóa API này, " + otherName + " có sửa nên giữ lại.");
                }
            } else if (!lives && mainLives && !living.contains(m)) {
                if (mainSame(m)) {
                    out.delete.add(m);
                    out.write.remove(m);
                    docs.remove(m);
                } else {
                    note(edit(m), otherName + " đã xóa API này, bản chính có sửa nên giữ lại.");
                    out.kept.add(m);
                }
            }
        }
    }

    private final Map<Integer, String> kept = new HashMap<>();

    // ------------------------------------------------------------------ one API on both sides
    private static Map<String, Src> filesOf(WsDoc side, int gid) {
        Map<String, Src> m = new LinkedHashMap<>();
        for (String n : GroupCodec.fileNames(side.apis.get(gid))) {
            m.put(n, src(side, gid, n));
        }
        return m;
    }

    private static Src src(WsDoc side, int gid, String name) {
        return () -> side.messages.read(gid, name);
    }

    /** The document of a main API to change; it is written. */
    Api edit(int m) {
        return out.write.computeIfAbsent(m, k -> {
            Map<String, Object> d = new LinkedHashMap<>(docs.get(k));
            docs.put(k, d);
            return new Api(d, filesOf(main, k));
        });
    }

    /** After {@link #decide}: for "Cần xử lý", unless the user already decided. */
    private void noteConflict(Api a, String text) {
        if (!asked) {
            note(a, text);
        }
    }

    private void note(Api a, String text) {
        List<Object> l = new ArrayList<>(Json.list(a.doc(), "merge_notes"));
        l.add(new MergeNote(now, otherName, text).toMap());
        a.doc().put("merge_notes", l);
    }

    private static String label(Map<String, Object> doc) {
        return Json.str(doc, "method", "") + " " + Text.stripQuery(Json.str(doc, "path", ""));
    }

    /** The user chose the last conflict: nothing to look at later. */
    private boolean asked;

    private Take decide(int m, int c, String part, String key, String mainText, String otherText, Take byItself) {
        Conflict q = new Conflict(m, c, label(main.apis.get(m)), part, key, mainText, otherText, byItself);
        Take t = choose.apply(q);
        asked = t != null;
        out.conflicts.add(t == null || t == byItself ? q
                : new Conflict(m, c, q.api(), part, key, mainText, otherText, t));
        return t == null ? byItself : t;
    }

    /** Nothing changed in this API but the name of its branch, which is not the API's own change. */
    private static boolean same(Map<String, Object> print, Map<String, Object> was, java.util.function.UnaryOperator<String> nowName,
                                java.util.function.UnaryOperator<String> wasName) {
        return Prints.sameWork(named(print, nowName), named(was, wasName));
    }

    private static Map<String, Object> named(Map<String, Object> print, java.util.function.UnaryOperator<String> name) {
        Map<String, Object> p = new LinkedHashMap<>(print);
        Map<String, Object> pl = new LinkedHashMap<>(Json.obj(print, Prints.PLACE));
        pl.put("branch", Hierarchy.normalize(name.apply(Json.str(pl, "branch", ""))));
        p.put(Prints.PLACE, pl);
        return p;
    }

    private boolean otherSame(int c) {
        return same(otherPrints.get(c), known.other().get(c), names.otherNow::apply, names::otherWas);
    }

    private boolean mainSame(int m) {
        return same(mainPrints.get(m), known.main().get(m), names.mainNow::apply, names::mainWas);
    }

    private static Object part(Map<String, Object> print, String part) {
        return print == null ? null : print.get(part);
    }

    private void merge(int m, int c) {
        Map<String, Object> mp = mainPrints.get(m);
        Map<String, Object> cp = otherPrints.get(c);
        boolean common = known != null && known.other().containsKey(c) && sameApi(cp, known.other().get(c)) && Integer.valueOf(m).equals(mapped(c))
                && sameApi(mp, known.main().get(m));
        Map<String, Object> mb = common ? known.main().get(m) : null;
        Map<String, Object> cb = common ? known.other().get(c) : null;
        Map<String, Object> theirs = other.apis.get(c);
        if (common && otherSame(c) && Stream.of(Prints.NOTES, Prints.CALLS, Prints.FOLD).allMatch(k -> Prints.same(part(cp, k), part(cb, k)))) {
            return;
        }
        if (theirs == null) {
            throw new IllegalStateException("API " + c + " của " + otherName + " có thay đổi nhưng không có trong file.");
        }
        String before = Prints.canon(docs.get(m));
        message(m, c, mp, cp, mb, cb, theirs);
        versions(m, c, mp, cp, mb, cb, theirs);
        rows(m, c, mp, cp, mb, cb, theirs);
        place(m, c, cp, mb, cb, theirs);
        fold(m, mp, cp, mb, cb, theirs);
        tags(m, mp, cp, cb);
        items(m, c, Prints.BUGS, mp, cp, mb, cb, theirs);
        items(m, c, Prints.QA, mp, cp, mb, cb, theirs);
        fields(m, Prints.OVERRIDES, mp, cp, mb, cb);
        fields(m, Prints.MISC, mp, cp, mb, cb);
        Map<String, Object> calls = apis.calls(m, docs.get(m), c, theirs, common ? Json.obj(mb, Prints.CALLS) : null,
                common ? Json.obj(cb, Prints.CALLS) : Map.of());
        if (calls != null) {
            edit(m).doc().putAll(calls);
        }
        if (Json.str(docs.get(m), "op", "").isEmpty() && !Json.str(theirs, "op", "").isEmpty()) {
            edit(m).doc().put("op", theirs.get("op"));
        }
        union(m, "seen_by", theirs);
        union(m, "machines", theirs);
        notes(m, cb, theirs);
        if (!Prints.canon(docs.get(m)).equals(before)) {
            out.updated.add(m);
            if (otherMachine != null && !otherMachine.isBlank()) {
                addTo(edit(m).doc(), "machines", List.of(otherMachine));
            }
        }
    }

    // --- request and response
    private void message(int m, int c, Map<String, Object> mp, Map<String, Object> cp, Map<String, Object> mb, Map<String, Object> cb,
                         Map<String, Object> theirs) {
        Object a = part(mp, Prints.MSG);
        Object b = part(cp, Prints.MSG);
        if (Prints.BARE.equals(b)) {
            return;                                          // the other side never had them
        }
        if (cb != null && Prints.BARE.equals(part(cb, Prints.MSG)) && !Prints.BARE.equals(a)) {
            mb = null;                                       // captured there again: two captures of one API
        }
        boolean mine = mb == null || !Objects.equals(a, part(mb, Prints.MSG));
        boolean their = cb == null || !Objects.equals(b, part(cb, Prints.MSG));
        if (Objects.equals(a, b) || !their) {
            return;
        }
        if (!mine && cb != null && !Objects.equals(a, part(cb, Prints.MSG))) {
            // the sides had each their own already: what is new there was made from theirs and says nothing about ours
            mb = null;
            mine = true;
        }
        Map<String, Object> ours = docs.get(m);
        Take t = Take.OTHER;
        if (mine && !Prints.BARE.equals(a)) {
            boolean okHere = ok(ours.get("orig_status"));
            boolean okThere = ok(theirs.get("orig_status"));
            t = okHere != okThere ? okThere ? Take.OTHER : Take.MAIN : changedAt(theirs) > changedAt(ours) && mb != null ? Take.OTHER : Take.MAIN;
            if (mb != null) {                                // two first captures of one API: not a difference anyone made
                t = decide(m, c, Prints.MSG, "", status(ours.get("orig_status")), status(theirs.get("orig_status")), t);
            }
        }
        Api e = edit(m);
        Exchanged loser = t == Take.OTHER ? current(main, m, main.apis.get(m)) : current(other, c, theirs);
        if (t == Take.OTHER) {
            for (String k : Prints.MSG_KEYS) {
                put(e.doc(), k, theirs.get(k));
            }
            put(e.doc(), "url", theirs.get("url"));
            Map<String, Object> row = new LinkedHashMap<>(Json.obj(theirs, "orig"));
            row.put("tab", Json.obj(ours, "orig").get("tab"));
            e.doc().put("orig", row);
            Set<String> has = GroupCodec.fileNames(theirs);
            List<String> all = new ArrayList<>(Prints.MSG_FILES);
            all.addAll(List.of(Prints.rowFiles(Prints.ORIGINAL, row)));
            for (String f : all) {
                e.files().remove(f);
                if (has.contains(f)) {
                    e.files().put(f, src(other, c, f));
                }
            }
        }
        if (mine && !Prints.BARE.equals(a)) {
            // two first captures of one API are two calls of it, as on one computer
            boolean call = mb == null && apis.joint;
            boolean stays = archive(e, call ? ApiVersion.CALL : null, loser, call ? "Cùng API, bắt ở " + (t == Take.OTHER ? "bản chính" : otherName)
                    : "Bản ở " + (t == Take.OTHER ? "bản chính" : otherName) + " trước khi gộp");
            if (mb != null) {
                noteConflict(e, "Request, response sửa ở cả hai nơi: đang hiện bản của " + (t == Take.OTHER ? otherName : "bản chính")
                        + (stays ? ", bản kia nằm trong Bản cũ." : ", bản kia không có response nên không giữ."));
            }
        }
    }

    private static boolean ok(Object status) {
        return status instanceof Number n && n.intValue() >= 200 && n.intValue() < 300;
    }

    private static String status(Object status) {
        return status instanceof Number n ? String.valueOf(n.intValue()) : "chưa có response";
    }

    /** When the current exchange was put there, as far as it is known. */
    private static long changedAt(Map<String, Object> doc) {
        long t = Math.max(Json.num(doc, "created_ms", 0), Json.num(Json.obj(doc, "exchange"), "time", 0));
        for (Object o : Json.list(doc, "versions")) {
            Map<String, Object> v = Prints.map(o);
            t = v.get("row") == null ? Math.max(t, Json.num(v, "replaced", 0)) : t;
        }
        return t;
    }

    /** An exchange with its bytes, on its way to "Bản cũ". */
    private record Exchanged(Map<String, Object> meta, byte[] req, byte[] resp) {
    }

    private static Exchanged current(WsDoc side, int gid, Map<String, Object> doc) {
        Map<String, Object> x = new LinkedHashMap<>(Json.obj(doc, "exchange"));
        boolean ownReq = Json.bool(x, "own_req", false);
        x.remove("own_req");
        if (x.isEmpty()) {
            for (String k : List.of("host", "port", "secure", "method", "path")) {
                x.put(k, doc.get(k));
            }
            x.put("status", doc.get("orig_status"));
            x.put("length", doc.get("orig_length"));
            x.put("time", Json.num(doc, "created_ms", 0));
            x.put("by", null);
        }
        byte[] req = side.messages.read(gid, ownReq ? GroupCodec.PAIR_REQ : GroupCodec.ORIG_REQ);
        return new Exchanged(x, req, Json.bool(doc, "has_orig_resp", false) ? side.messages.read(gid, GroupCodec.ORIG_RESP) : null);
    }

    private boolean archive(Api e, String row, Exchanged x, String why) {
        if (x.req() == null || x.resp() == null || x.req().length == 0 || x.resp().length == 0) {
            return false;
        }
        List<Object> all = new ArrayList<>(Json.list(e.doc(), "versions"));
        for (Object o : all) {
            Map<String, Object> v = Prints.map(o);
            long id = Json.num(v, "id", 0);
            Src r = e.files().get("v" + id + ".resp");
            Src q = e.files().get("v" + id + ".req");
            if (Objects.equals(v.get("row"), row) && r != null && java.util.Arrays.equals(r.bytes(), x.resp()) && q != null
                    && java.util.Arrays.equals(q.bytes(), x.req())) {
                return true;
            }
        }
        Map<String, Object> v = new LinkedHashMap<>(x.meta());
        long id = nextVersion(all, e);
        v.put("id", id);
        v.put("row", row);
        v.put("why", why);
        v.put("replaced", now);
        all.add(v);
        e.files().put("v" + id + ".req", x::req);
        e.files().put("v" + id + ".resp", x::resp);
        keepRoom(e, all);
        return true;
    }

    private static long nextVersion(List<Object> all, Api e) {
        return all.stream().mapToLong(o -> Json.num(Prints.map(o), "id", 0)).max().orElse(0) + 1;
    }

    /** As in the open workspace: at most so many, errors of role rows go first. */
    private static void keepRoom(Api e, List<Object> all) {
        List<Object> old = all.stream().filter(o -> !ApiVersion.CALL.equals(Prints.map(o).get("row"))).toList();
        int over = old.size() - GroupCodec.MAX_VERSIONS;
        if (over > 0) {
            List<Object> go = old.stream().sorted(Comparator.comparingInt((Object o) -> (ok(Prints.map(o).get("status")) ? 2 : 0)
                    + (Prints.map(o).get("row") == null ? 1 : 0)).thenComparingLong(o -> Json.num(Prints.map(o), "id", 0))).limit(over).toList();
            for (Object o : go) {
                long id = Json.num(Prints.map(o), "id", 0);
                e.files().remove("v" + id + ".req");
                e.files().remove("v" + id + ".resp");
                all.remove(o);
            }
        }
        e.doc().put("versions", all);
    }

    // --- Bản cũ
    private void versions(int m, int c, Map<String, Object> mp, Map<String, Object> cp, Map<String, Object> mb, Map<String, Object> cb,
                          Map<String, Object> theirs) {
        List<Object> a = Json.list(mp, Prints.VERSIONS);
        List<Object> b = Json.list(cp, Prints.VERSIONS);
        List<Object> was = cb == null ? List.of() : Json.list(cb, Prints.VERSIONS);
        List<Object> mineWas = mb == null ? List.of() : Json.list(mb, Prints.VERSIONS);
        List<Object> list = Json.list(main.apis.get(m), "versions");
        List<Object> drop = new ArrayList<>();
        for (int i = 0; i < a.size(); i++) {
            if (was.contains(a.get(i)) && !b.contains(a.get(i))) {
                drop.add(list.get(i));
            }
        }
        List<Object> their = Json.list(theirs, "versions");
        List<Map<String, Object>> bring = new ArrayList<>();
        for (int i = 0; i < b.size(); i++) {
            if (!a.contains(b.get(i)) && !mineWas.contains(b.get(i))) {
                bring.add(Prints.map(their.get(i)));
            }
        }
        if (drop.isEmpty() && bring.isEmpty()) {
            return;
        }
        Api e = edit(m);
        List<Object> all = new ArrayList<>(Json.list(e.doc(), "versions"));
        for (Object o : drop) {
            long id = Json.num(Prints.map(o), "id", 0);
            if (all.removeIf(x -> Json.num(Prints.map(x), "id", 0) == id)) {
                e.files().remove("v" + id + ".req");
                e.files().remove("v" + id + ".resp");
            }
        }
        bring.sort(Comparator.comparingLong((Map<String, Object> v) -> Json.num(v, "replaced", 0)).thenComparingLong(v -> Json.num(v, "id", 0)));
        for (Map<String, Object> v : bring) {
            long id = Json.num(v, "id", 0);
            boolean used = all.stream().anyMatch(o -> Json.num(Prints.map(o), "id", 0) == id);
            long nid = used ? nextVersion(all, e) : id;
            Map<String, Object> n = new LinkedHashMap<>(v);
            n.put("id", nid);
            all.add(n);
            e.files().put("v" + nid + ".req", src(other, c, "v" + id + ".req"));
            e.files().put("v" + nid + ".resp", src(other, c, "v" + id + ".resp"));
        }
        all.sort(Comparator.comparingLong(o -> Json.num(Prints.map(o), "id", 0)));
        keepRoom(e, all);
    }

    // --- results per role
    private void rows(int m, int c, Map<String, Object> mp, Map<String, Object> cp, Map<String, Object> mb, Map<String, Object> cb,
                      Map<String, Object> theirs) {
        Map<String, Object> a = Json.obj(mp, Prints.ROLES);
        Map<String, Object> b = Json.obj(cp, Prints.ROLES);
        Map<String, Map<String, Object>> rowsHere = Prints.rowsOf(main.apis.get(m));
        Map<String, Map<String, Object>> rowsThere = Prints.rowsOf(theirs);
        for (String role : rowsThere.keySet()) {
            String x = Json.str(a, role, "");
            String y = Json.str(b, role, "");
            boolean their = cb == null ? !y.isEmpty() : !y.equals(Json.str(Json.obj(cb, Prints.ROLES), role, ""));
            if (!their || x.equals(y)) {
                continue;
            }
            Map<String, Object> here = rowsHere.get(role);
            Map<String, Object> there = rowsThere.get(role);
            boolean mine = mb == null ? !x.isEmpty() : !x.equals(Json.str(Json.obj(mb, Prints.ROLES), role, ""));
            boolean apart = !mine && cb != null && !x.isEmpty() && !x.equals(Json.str(Json.obj(cb, Prints.ROLES), role, ""));   // see message()
            if (y.isEmpty()) {                               // cleared there: only when nothing was done here
                if (!mine && here != null) {
                    takeRow(edit(m), role, here, there, c);
                }
                continue;
            }
            if (!mine && !apart || x.isEmpty()) {
                takeRow(edit(m), role, here, there, c);
                continue;
            }
            long atHere = Json.num(here, "at", 0);
            long atThere = Json.num(there, "at", 0);
            Take t = atThere > atHere ? Take.OTHER : Take.MAIN;
            boolean quiet = apart || atHere > 0 && atThere > 0 && Objects.equals(here.get("status"), there.get("status"))
                    && Prints.same(here.get("length"), there.get("length"));
            if (!quiet) {
                t = decide(m, c, Prints.ROLES, role, result(here), result(there), t);
            }
            Api e = edit(m);
            Exchanged loser = t == Take.OTHER ? sent(main, m, main.apis.get(m), role, here) : sent(other, c, theirs, role, there);
            if (t == Take.OTHER) {
                takeRow(e, role, here, there, c);
            }
            boolean stays = archive(e, Json.str(here, "key", null), loser,
                    "Bản ở " + (t == Take.OTHER ? "bản chính" : otherName) + " trước khi gộp");
            if (!quiet) {
                noteConflict(e, "Vai trò " + role + " gửi lại ở cả hai nơi: đang hiện kết quả của " + (t == Take.OTHER ? otherName : "bản chính") + " ("
                        + result(t == Take.OTHER ? there : here) + "), nơi kia là " + result(t == Take.OTHER ? here : there)
                        + (stays ? ", nằm trong Bản cũ." : "."));
            }
        }
    }

    private static String result(Map<String, Object> row) {
        Object st = row.get("status");
        return st instanceof Number n ? n.intValue() + (row.get("length") instanceof Number l ? ", " + l.longValue() + " byte" : "")
                : Json.str(row, "error", "").isEmpty() ? "request đã sửa, chưa gửi" : "lỗi kết nối";
    }

    private static Exchanged sent(WsDoc side, int gid, Map<String, Object> doc, String role, Map<String, Object> row) {
        String[] f = Prints.rowFiles(role, row);
        byte[] resp = Json.bool(row, "resp", false) ? side.messages.read(gid, f[2]) : null;
        byte[] req = Json.bool(row, "sent_req", false) ? side.messages.read(gid, f[1]) : null;
        if (req == null && Json.bool(row, "custom_req", false)) {
            req = side.messages.read(gid, f[0]);
        }
        if (req == null) {
            byte[] orig = side.messages.read(gid, GroupCodec.ORIG_REQ);
            List<HeaderRule> rules = GroupCodec.rules(row);
            req = orig == null ? null : RoleRules.INSTANCE.build(orig, rules);
        }
        Map<String, Object> x = new LinkedHashMap<>();
        for (String k : List.of("host", "port", "secure", "method", "path")) {
            x.put(k, doc.get(k));
        }
        x.put("status", row.get("status"));
        x.put("length", row.get("length"));
        x.put("time", Json.num(row, "at", 0));
        x.put("by", row.get("key"));
        return new Exchanged(x, req, resp);
    }

    /** The other side's row instead of ours (or beside the others when we have none for this role). */
    private void takeRow(Api e, String role, Map<String, Object> here, Map<String, Object> there, int c) {
        List<Object> rows = new ArrayList<>(Json.list(e.doc(), "results"));
        Map<String, Object> n = new LinkedHashMap<>(there);
        long id = Json.num(there, "id", 0);
        if (here != null) {
            id = Json.num(here, "id", 0);
            n.put("index", here.get("index"));
            n.put("name", here.get("name"));
            n.put("tab", here.get("tab"));
            for (String f : Prints.rowFiles(role, here)) {
                e.files().remove(f);
            }
        } else {
            long want = id;
            if (rows.stream().anyMatch(o -> Json.num(Prints.map(o), "id", 0) == want)) {
                id = rows.stream().mapToLong(o -> Json.num(Prints.map(o), "id", 0)).max().orElse(0) + 1;
            }
        }
        n.put("id", id);
        String[] from = Prints.rowFiles(role, there);
        String[] to = Prints.rowFiles(role, n);
        for (int i = 0; i < from.length; i++) {
            if (Json.bool(there, Prints.ROW_FLAGS[i], false)) {
                e.files().put(to[i], src(other, c, from[i]));
            }
        }
        if (here == null) {
            rows.add(n);
        } else {
            long was = id;
            rows.replaceAll(o -> Json.num(Prints.map(o), "id", 0) == was ? n : o);
        }
        e.doc().put("results", rows);
    }

    // --- where it is
    private static final List<String> PLACE_KEYS = List.of("pending", "dup_pending", "hint");

    private void place(int m, int c, Map<String, Object> cp, Map<String, Object> mb, Map<String, Object> cb, Map<String, Object> theirs) {
        Map<String, Object> ours = docs.get(m);
        String here = Json.str(ours, "branch", "");
        String there = names.otherNow.apply(Json.str(theirs, "branch", ""));
        boolean waitsHere = Json.bool(ours, "pending", false);
        boolean waitsThere = Json.bool(theirs, "pending", false);
        Map<String, Object> mw = Json.obj(mb == null ? Map.of() : mb, Prints.PLACE);
        Map<String, Object> cw = Json.obj(cb == null ? Map.of() : cb, Prints.PLACE);
        boolean mine = mb == null || !Hierarchy.normalize(here).equals(Hierarchy.normalize(names.mainWas(Json.str(mw, "branch", ""))))
                || waitsHere != Json.bool(mw, "pending", false);
        boolean their = cb == null || !Hierarchy.normalize(there).equals(Hierarchy.normalize(names.otherWas(Json.str(cw, "branch", ""))))
                || waitsThere != Json.bool(cw, "pending", false);
        boolean same = Hierarchy.normalize(here).equals(Hierarchy.normalize(there));
        if (their && !(same && waitsHere == waitsThere)) {
            Take t = Take.OTHER;
            if (mine && same) {
                t = waitsHere ? Take.OTHER : Take.MAIN;      // confirmed on one side is confirmed
            } else if (mine) {
                boolean later = mb != null && MergeState.placedAt(other.state, theirs, now) > MergeState.placedAt(main.state, main.apis.get(m), now);
                t = decide(m, c, Prints.PLACE, "", here, there, later ? Take.OTHER : Take.MAIN);
                noteConflict(edit(m), "Để ở hai chỗ khác nhau: bản chính " + here + ", " + otherName + " " + there + ". Đang theo "
                        + (t == Take.OTHER ? otherName : "bản chính") + ".");
            }
            if (t == Take.OTHER) {
                Api e = edit(m);
                e.doc().put("branch", there);
                for (String k : PLACE_KEYS) {
                    put(e.doc(), k, theirs.get(k));
                }
                Map<String, Object> hint = Json.obj(theirs, "hint");
                if (!hint.isEmpty()) {
                    Map<String, Object> d = new LinkedHashMap<>(theirs);
                    names.otherNow.rewrite(d);
                    e.doc().put("hint", d.get("hint"));
                }
                List<Object> h = new ArrayList<>(Json.list(e.doc(), "history"));
                if (!same) {
                    h.add(here);
                }
                e.doc().put("history", h);
                moved.add(m);
            }
        }
        boolean hidThere = Prints.hidden(theirs);
        if (hidThere != Prints.hidden(ours) && into(ours) == 0 && (cb != null && hidThere != Json.bool(cw, "hidden", false))) {
            edit(m).doc().put("hidden", hidThere);
        }
    }

    /** V_16.14: put into another line there, or taken out again, and not here. */
    private void fold(int m, Map<String, Object> mp, Map<String, Object> cp, Map<String, Object> mb, Map<String, Object> cb, Map<String, Object> theirs) {
        if (cb == null || Prints.same(part(cp, Prints.FOLD), part(cb, Prints.FOLD)) || !Prints.same(part(mp, Prints.FOLD), part(mb, Prints.FOLD))) {
            return;
        }
        if (into(theirs) == 0) {
            unfold(m);
            edit(m).doc().put("hidden", Json.bool(theirs, "hidden", false));
        } else {
            Map<String, Object> d = edit(m).doc();
            d.put("hidden", true);
            d.put("folded_gave", new ArrayList<>(Json.list(theirs, "folded_gave")));
            foldTo.put(m, into(theirs));
        }
    }

    private void unfold(int m) {
        Map<String, Object> d = edit(m).doc();
        d.remove("folded_into");
        d.remove("folded_gave");
        d.put("hidden", false);
        foldTo.remove(m);
        look.add(m);
    }

    /**
     * Every API shown inside the line of another one: that one must be there, and nothing of the user's may be out of sight. When in
     * doubt it gets a line of its own; the workspace puts it back when it opens, if it can.
     */
    private void lines() {
        foldTo.forEach((m, there) -> {
            Integer to = out.gids.get(there);
            if (to == null || to.equals(m)) {
                docs.get(m).remove("folded_into");
            } else {
                edit(m).doc().put("folded_into", (long) to);
            }
        });
        for (Integer m : new ArrayList<>(docs.keySet())) {
            Map<String, Object> d = docs.get(m);
            if (into(d) == 0 && !foldTo.containsKey(m)) {
                continue;
            }
            Set<Integer> way = new HashSet<>(List.of(m));
            int at = into(d);
            while (docs.containsKey(at) && way.add(at) && into(docs.get(at)) != 0) {
                at = into(docs.get(at));
            }
            if (!docs.containsKey(at) || into(docs.get(at)) != 0 || !plain(d)) {
                unfold(m);
            }
        }
        out.added.stream().filter(a -> into(docs.get(a.gid())) != 0).forEach(a -> out.inside.add(a.gid()));
        for (Added a : out.added) {
            if (!out.inside.contains(a.gid()) && Json.num(other.apis.get(a.from()), "dup_no", 1) <= 1) {
                look.add(a.gid());
            }
        }
    }

    /** Nothing in it that is only shown in its own line. */
    private static boolean plain(Map<String, Object> d) {
        return Json.list(d, "bugs").isEmpty() && Json.list(d, "qa").isEmpty() && Json.obj(d, "overrides").values().stream().allMatch(java.util.Objects::isNull)
                && d.get("copy_stt") == null && !Json.bool(Json.obj(d, "orig"), "custom_req", false) && Json.list(d, "merge_notes").isEmpty()
                && Json.list(d, "results").stream().allMatch(x -> Prints.blank(Prints.map(x)))
                && Json.list(d, "versions").stream().allMatch(v -> ApiVersion.CALL.equals(Prints.map(v).get("row")));
    }

    /** Main APIs that went to the other side's branch. */
    final Set<Integer> moved = new HashSet<>();

    // --- lists and small fields
    static List<Object> three(List<?> mine, List<?> their, List<?> theirWas) {
        LinkedHashSet<Object> l = new LinkedHashSet<>(mine);
        for (Object o : theirWas) {
            if (!their.contains(o)) {
                l.remove(o);
            }
        }
        for (Object o : their) {
            if (!theirWas.contains(o)) {
                l.add(o);
            }
        }
        return new ArrayList<>(l);
    }

    private void tags(int m, Map<String, Object> mp, Map<String, Object> cp, Map<String, Object> cb) {
        List<Object> mine = Json.list(mp, Prints.TAGS);
        List<Object> l = three(mine, Json.list(cp, Prints.TAGS), cb == null ? List.of() : Json.list(cb, Prints.TAGS));
        if (!l.equals(mine)) {
            edit(m).doc().put("tags", l);
        }
    }

    /** Bugs and questions, by their id. */
    private void items(int m, int c, String part, Map<String, Object> mp, Map<String, Object> cp, Map<String, Object> mb, Map<String, Object> cb,
                       Map<String, Object> theirs) {
        Map<String, Object> a = Json.obj(mp, part);
        Map<String, Object> b = Json.obj(cp, part);
        Map<String, Object> aw = mb == null ? Map.of() : Json.obj(mb, part);
        Map<String, Object> bw = cb == null ? Map.of() : Json.obj(cb, part);
        Map<String, Object> list = byId(docs.get(m), part);
        Map<String, Object> their = byId(theirs, part);
        boolean changed = false;
        for (String id : bw.keySet()) {
            if (!b.containsKey(id) && a.containsKey(id) && Objects.equals(a.get(id), aw.get(id))) {
                list.remove(id);
                changed = true;
            }
        }
        for (String id : b.keySet()) {
            Object y = b.get(id);
            if (Objects.equals(y, a.get(id)) || Objects.equals(y, bw.get(id))) {
                continue;
            }
            boolean mine = !Objects.equals(a.get(id), aw.get(id));
            if (!a.containsKey(id) || !mine) {
                list.put(id, their.get(id));
                changed = true;
                continue;
            }
            Map<String, Object> x = Prints.map(list.get(id));
            Map<String, Object> z = Prints.map(their.get(id));
            if (part.equals(Prints.QA)) {
                list.put(id, conversation(x, z));
                changed = true;
                continue;
            }
            Take t = decide(m, c, part, id, bug(x), bug(z), Take.MAIN);
            noteConflict(edit(m), "Một lỗi được sửa ở cả hai nơi: đang giữ " + (t == Take.OTHER ? bug(z) + " của " + otherName : bug(x) + " của bản chính")
                    + ", nơi kia ghi " + (t == Take.OTHER ? bug(x) : bug(z)) + ".");
            if (t == Take.OTHER) {
                list.put(id, z);
                changed = true;
            }
        }
        if (changed) {
            edit(m).doc().put(part, new ArrayList<>(list.values()));
        }
    }

    private static Map<String, Object> byId(Map<String, Object> doc, String part) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Object o : Json.list(doc, part)) {
            m.put(Json.str(Prints.map(o), "id", ""), o);
        }
        return m;
    }

    private static String bug(Map<String, Object> b) {
        themythofcrawl.model.BugMark k = themythofcrawl.model.BugMark.fromMap(b);
        return "\"" + k.shortText() + (k.note().isEmpty() ? "" : " · " + k.note()) + "\"";
    }

    /** A question answered on both sides: the newer one, with every message and picture of both. */
    private static Map<String, Object> conversation(Map<String, Object> x, Map<String, Object> z) {
        boolean newer = Json.num(z, "updated_at", 0) > Json.num(x, "updated_at", 0);
        Map<String, Object> n = new LinkedHashMap<>(newer ? z : x);
        Map<String, Object> o = newer ? x : z;
        List<Object> th = new ArrayList<>(Json.list(n, "thread"));
        for (Object msg : Json.list(o, "thread")) {
            if (th.stream().noneMatch(t -> Prints.same(t, msg))) {
                th.add(msg);
            }
        }
        String lost = Json.str(o, "answer", "");
        if (!lost.isBlank() && !lost.equals(Json.str(n, "answer", ""))
                && th.stream().noneMatch(t -> lost.equals(Json.str(Prints.map(t), "text", "")))) {
            Map<String, Object> msg = new LinkedHashMap<>();
            msg.put("by", Json.str(o, "answered_by", ""));
            msg.put("at", Json.num(o, "answered_at", 0));
            msg.put("text", lost);
            msg.put("customer", false);
            th.add(msg);
        }
        th.sort(Comparator.comparingLong(t -> Json.num(Prints.map(t), "at", 0)));
        n.put("thread", th);
        List<Object> im = new ArrayList<>(Json.list(n, "images"));
        for (Object i : Json.list(o, "images")) {
            if (im.stream().noneMatch(j -> imageName(j).equals(imageName(i)))) {
                im.add(i);
            }
        }
        n.put("images", im);
        return n;
    }

    private static String imageName(Object o) {
        return o instanceof Map<?, ?> ? Json.str(Prints.map(o), "name", "") : String.valueOf(o);
    }

    /** Fields with one value each: the other side's when only that side changed it. */
    private void fields(int m, String part, Map<String, Object> mp, Map<String, Object> cp, Map<String, Object> mb, Map<String, Object> cb) {
        Map<String, Object> a = Json.obj(mp, part);
        Map<String, Object> b = Json.obj(cp, part);
        Set<String> keys = new LinkedHashSet<>(a.keySet());
        keys.addAll(b.keySet());
        for (String k : keys) {
            Object x = a.get(k);
            Object y = b.get(k);
            boolean mine = !equal(part, x, mb == null ? null : Json.obj(mb, part).get(k));
            boolean their = !equal(part, y, cb == null ? null : Json.obj(cb, part).get(k));
            if (their && !mine && !equal(part, x, y)) {
                Map<String, Object> d = edit(m).doc();
                if (part.equals(Prints.MISC)) {
                    put(d, k, y);
                } else {
                    Map<String, Object> o = new LinkedHashMap<>(Json.obj(d, "overrides"));
                    put(o, k, y);
                    d.put("overrides", o);
                }
            }
        }
    }

    /** "Không gửi" for a role is a choice, not the same as no choice. */
    private static boolean equal(String part, Object a, Object b) {
        return part.equals(Prints.OVERRIDES) ? Objects.equals(a, b) : Prints.same(a, b);
    }

    /** New ones come along, those looked at there go here too. */
    private void notes(int m, Map<String, Object> cb, Map<String, Object> theirs) {
        List<Object> was = cb == null ? List.of() : Json.list(cb, Prints.NOTES);
        List<Object> mine = Json.list(docs.get(m), "merge_notes");
        List<Object> their = Json.list(theirs, "merge_notes");
        Set<String> now = new HashSet<>();
        their.forEach(n -> now.add(Prints.hash(n)));
        List<Object> l = new ArrayList<>(mine);
        l.removeIf(n -> was.contains(Prints.hash(n)) && !now.contains(Prints.hash(n)));
        for (Object n : their) {
            if (!was.contains(Prints.hash(n)) && l.stream().noneMatch(o -> Prints.same(o, n))) {
                l.add(n);
            }
        }
        if (!Prints.same(l, mine)) {
            edit(m).doc().put("merge_notes", l);
        }
    }

    private void union(int m, String key, Map<String, Object> theirs) {
        List<Object> have = Json.list(docs.get(m), key);
        if (Json.list(theirs, key).stream().anyMatch(o -> have.stream().noneMatch(h -> Prints.same(h, o)))) {
            addTo(edit(m).doc(), key, Json.list(theirs, key));
        }
    }

    private static void addTo(Map<String, Object> doc, String key, List<?> more) {
        List<Object> l = new ArrayList<>(Json.list(doc, key));
        for (Object o : more) {
            if (l.stream().noneMatch(h -> Prints.same(h, o))) {
                l.add(o);
            }
        }
        doc.put(key, l);
    }

    private static void put(Map<String, Object> m, String k, Object v) {
        if (v == null) {
            m.remove(k);
        } else {
            m.put(k, v);
        }
    }

    // ------------------------------------------------------------------ APIs only the other side has
    private void add(TreeSet<Integer> fresh) {
        Set<Integer> used = new HashSet<>(main.numbers);
        used.addAll(main.apis.keySet());
        int next = (int) Json.num(main.state, "next_gid", 1);
        for (int n : used) {
            next = Math.max(next, n + 1);
        }
        for (int c : fresh) {
            next = Math.max(next, c + 1);
        }
        Map<String, TreeSet<Integer>> copies = new HashMap<>();
        docs.values().forEach(d -> copies.computeIfAbsent(Json.str(d, "book_key", ""), k -> new TreeSet<>())
                .add((int) Json.num(d, "dup_no", 1)));
        for (int c : fresh) {
            Map<String, Object> theirs = other.apis.get(c);
            if (theirs == null) {
                throw new IllegalStateException("API " + c + " của " + otherName + " là API mới nhưng không có trong file.");
            }
            int want = mapped(c) != null ? mapped(c) : c;
            int gid = used.contains(want) ? next++ : want;
            used.add(gid);
            Map<String, Object> d = new LinkedHashMap<>(theirs);
            names.otherNow.rewrite(d);
            d.put("gid", gid);
            if (gid != c) {
                retab(d, c, gid);
            }
            TreeSet<Integer> nos = copies.computeIfAbsent(Json.str(d, "book_key", ""), k -> new TreeSet<>());
            int no = (int) Json.num(d, "dup_no", 1);
            if (nos.contains(no)) {
                no = nos.last() + 1;
                d.put("dup_no", no);
            }
            nos.add(no);
            if (Json.list(d, "machines").isEmpty() && otherMachine != null && !otherMachine.isBlank()) {
                d.put("machines", new ArrayList<Object>(List.of(otherMachine)));
            }
            Map<String, Src> files = new LinkedHashMap<>();
            for (String n : GroupCodec.fileNames(theirs)) {
                files.put(n, src(other, c, n));
            }
            if (into(d) != 0) {
                foldTo.put(gid, into(d));
                d.remove("folded_into");
            }
            Api a = new Api(d, files);
            if (kept.containsKey(c)) {
                note(a, kept.get(c));
                out.kept.add(gid);
            }
            docs.put(gid, d);
            out.write.put(gid, a);
            out.gids.put(c, gid);
            out.added.add(new Added(c, gid, label(d)));
        }
    }

    /** Repeater tab names start with the API's number. */
    private static void retab(Map<String, Object> d, int from, int to) {
        Map<String, Object> o = new LinkedHashMap<>(Json.obj(d, "orig"));
        o.put("tab", retab(Json.str(o, "tab", ""), from, to));
        d.put("orig", o);
        List<Object> rs = new ArrayList<>();
        for (Object r : Json.list(d, "results")) {
            Map<String, Object> n = new LinkedHashMap<>(Prints.map(r));
            n.put("tab", retab(Json.str(n, "tab", ""), from, to));
            rs.add(n);
        }
        d.put("results", rs);
    }

    static String retab(String tab, int from, int to) {
        return tab.replaceFirst("(^|\\[|-)" + Text.groupId(from) + "(?=[:•])", "$1" + Text.groupId(to));
    }

    // ------------------------------------------------------------------ never write something unsound
    private void check() {
        List<String> bad = new ArrayList<>();
        Set<Integer> living = new TreeSet<>(docs.keySet());
        for (Integer g : main.apis.keySet()) {
            if (!living.contains(g) && !out.delete.contains(g)) {
                bad.add("mất API " + g);
            }
        }
        for (Integer c : otherPrints.keySet()) {
            Integer g = out.gids.get(c);
            boolean gone = known != null && bothHad(c) && !out.gids.containsKey(c);
            if (!gone && (g == null || !living.contains(g))) {
                bad.add("thiếu API " + c + " của " + otherName);
            }
        }
        if (new HashSet<>(out.gids.values()).size() != out.gids.size()) {
            bad.add("hai API cùng một số");
        }
        Set<Long> ids = new HashSet<>();
        for (Object o : Json.list(out.state, "branches")) {
            if (!ids.add(Json.num(Prints.map(o), "id", 0))) {
                bad.add("hai nhánh cùng một mã");
            }
        }
        for (Map.Entry<Integer, Api> e : out.write.entrySet()) {
            Map<String, Object> d = e.getValue().doc();
            if (Json.num(d, "gid", -1) != e.getKey() || main.unreadable.contains(e.getKey())) {
                bad.add("sai số API " + e.getKey());
            }
            if (!ids.contains(Json.num(d, "branch_id", -1))) {
                bad.add("API " + e.getKey() + " không có nhánh");
            }
            if (!e.getValue().files().keySet().equals(GroupCodec.fileNames(d))) {
                bad.add("API " + e.getKey() + " thiếu hoặc thừa file");
            }
        }
        if (!bad.isEmpty()) {
            throw new IllegalStateException("Kết quả gộp không hợp lệ (" + String.join("; ", bad.subList(0, Math.min(5, bad.size()))) + ").");
        }
    }
}
