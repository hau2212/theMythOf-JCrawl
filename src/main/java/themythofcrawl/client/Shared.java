package themythofcrawl.client;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.Json;
import themythofcrawl.excel.BookRead;
import themythofcrawl.project.ClientPicture;

/**
 * V_16.25: what is known about the file of the client: which one it is, what was asked in it, and every word and picture the client has put into
 * it. The words of the client are only ever added here, never dropped: a file may be written anew, sent back late or twice.
 */
public final class Shared {
    /** Where something was read: the file itself, or a copy of it (sent by mail, made by OneDrive when two wrote at once). */
    public enum From {
        FILE, COPY
    }

    public enum State {
        WAITS, TAKEN, DROPPED
    }

    /** What is new in an answer. */
    public enum New {
        NONE, ANSWER, ASKS_BACK, CHANGED, ERASED, TWO
    }

    /** Another answer to the same question, from somewhere else. */
    public record Alt(String text, String by, String where) {
    }

    /** What the client and JCrawl say about one question. */
    public static final class Talk {
        public final String id;
        public int no;
        /** As it stands in the file, "" = it was never in it. */
        public String question = "";
        /** Another one when the question, its date or its pictures are others. */
        public String sign = "";
        /** It is in the file now. */
        public boolean in;
        /** It should be in the file, but the client has taken it out: the next update puts it back. */
        public boolean gone;
        /** The update it came with, the one that changed it last, and the one that brought our last words in the conversation. */
        public int since, changed, told;
        /** What stands in the yellow cell of the file as far as is known. */
        public String cell = "";
        /** What the client says. It differs from {@link #cell} when it was read in a copy, or was moved into the conversation. */
        public String answer = "", by = "";
        /** When it was read first, 0 = there is none. */
        public long at;
        /** What the user has taken. */
        public String taken = "";
        /** Was taken into the conversation ("the client asks back"): the yellow cell is to be empty again. */
        public String moved = "";
        /** What the client has taken out again, "" = nothing or the user knows it. */
        public String erased = "";
        /** Answers from before. An old file that comes back late may have one of them. */
        public final List<String> was = new ArrayList<>();
        public final List<Alt> others = new ArrayList<>();

        Talk(String id) {
            this.id = id;
        }

        public New news() {
            boolean some = !answer.isBlank();
            if (!others.isEmpty()) {
                return New.TWO;
            }
            if (some && !ClientRead.same(answer, taken)) {
                return !taken.isBlank() ? New.CHANGED : asks(answer) ? New.ASKS_BACK : New.ANSWER;
            }
            return !erased.isBlank() ? New.ERASED : New.NONE;
        }

        /** What goes into the yellow cell when the file is written again. */
        public String cell() {
            return answer;
        }

        private void old(String s) {
            if (!s.isBlank() && was.stream().noneMatch(x -> ClientRead.same(x, s))) {
                was.add(s);
            }
        }

        private boolean knows(String s) {
            return ClientRead.same(s, answer) || ClientRead.same(s, taken) || ClientRead.same(s, moved) || was.stream().anyMatch(x -> ClientRead.same(x, s))
                    || others.stream().anyMatch(x -> ClientRead.same(x.text, s));
        }
    }

    /** Words outside the yellow cells. {@code id}: the question they are for, first a guess, then what the user says. */
    public static final class Stray {
        public final String key, text, where;
        public final long at;
        public String id;
        public State state = State.WAITS;

        Stray(String key, String text, String where, String id, long at) {
            this.key = key;
            this.text = text;
            this.where = where;
            this.id = id;
            this.at = at;
        }
    }

    /** A picture the client has put in. The bytes lie beside this, see {@link #file}. */
    public static final class Gift {
        public final String sha, ext, where;
        public final long at;
        public String id;
        public State state = State.WAITS;
        /** The client took it out again: it is not put back. */
        public boolean gone;

        Gift(String sha, String ext, String where, String id, long at) {
            this.sha = sha;
            this.ext = ext;
            this.where = where;
            this.id = id;
            this.at = at;
        }

        public String file() {
            return sha + "." + ext;
        }
    }

    /** One time the file was written. {@code waits}: questions with an answer nobody had taken then. */
    public record Update(int turn, long at, String by, String file, String kept, int asked, int fresh, int over, List<String> waits) {
    }

    /** What reading a file has brought. */
    public record Found(Set<String> answers, List<Stray> strays, List<Gift> gifts, Set<String> missing) {
        public boolean nothing() {
            return answers.isEmpty() && strays.isEmpty() && gifts.isEmpty();
        }
    }

    public static final String TAG = "JCRAWL-HOI:";

    /** Of the file; another project has another one. */
    public String id = "";
    /** Where it lies, "" = there is none yet. */
    public String path = "";
    /** A new file every time instead of one that stays. */
    public boolean each;
    /** The client works in the file through a link, else it goes there and back by mail. Null = the user was not asked yet. */
    public Boolean online;
    public ClientBook.Layout layout = ClientBook.Layout.PAGES;
    public String lang = "vi", name = "";
    public int turn;
    /** The update the client has seen: he has saved the file since. What came later is still marked as new. */
    public int seen;
    /** Of the bytes that were written last, and when. */
    public String sha = "";
    public long wroteAt, readAt;
    /** When the client has written last, 0 = never. */
    public long clientAt;
    public final Map<String, Talk> talks = new LinkedHashMap<>();
    public final List<Stray> strays = new ArrayList<>();
    public final List<Gift> gifts = new ArrayList<>();
    public final List<Update> updates = new ArrayList<>();
    /** Questions the user does not want in the file yet. */
    public final Set<String> held = new LinkedHashSet<>();
    /** Copies that were read already. */
    public final Set<String> copies = new LinkedHashSet<>();
    /** Every word JCrawl has ever put into the file, as marks. */
    private final Set<String> words = new LinkedHashSet<>();
    /** Every picture it has put in: which ones had a name (a question may get another one), and how each looks. */
    private final Map<String, Set<String>> named = new LinkedHashMap<>();
    private final Map<String, String> looks = new LinkedHashMap<>();

    // ------------------------------------------------------------------ marks
    static String sha(byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String mark(String text) {
        return sha(ClientRead.plain(text).getBytes(StandardCharsets.UTF_8)).substring(0, 12);
    }

    void wrote(Collection<String> texts) {
        texts.forEach(t -> words.add(mark(t)));
    }

    void placed(String name, byte[] data) {
        String sha = sha(data).substring(0, 24);
        named.computeIfAbsent(name, k -> new LinkedHashSet<>()).add(sha);
        looks.computeIfAbsent(sha, k -> ClientPicture.look(data));
    }

    /** What {@link ClientRead} asks. {@code all}: every picture in the file, to see whether another program has thrown the names away. */
    ClientRead.Ours ours(List<BookRead.Pic> all) {
        Map<String, String> first = new HashMap<>();
        named.forEach((name, shas) -> shas.forEach(x -> first.putIfAbsent(x, name)));
        boolean nameless = !named.isEmpty() && all.stream().noneMatch(p -> named.containsKey(p.name()));
        return new ClientRead.Ours() {
            @Override
            public boolean words(String text) {
                return words.contains(mark(text));
            }

            @Override
            public String picture(BookRead.Pic p) {
                String sha = sha(p.data()).substring(0, 24);
                Set<String> has = named.get(p.name());
                if (has == null && !nameless || has != null && has.contains(sha)) {
                    return has == null ? first.get(sha) : p.name();
                }
                if (first.containsKey(sha)) {
                    return first.get(sha);
                }
                // Excel has packed it anew, or the client has put another one in its place
                String look = ClientPicture.look(p.data());
                return (has != null ? has : looks.keySet()).stream().filter(x -> ClientPicture.alike(looks.getOrDefault(x, ""), look)).map(x -> has != null ? p.name() : first.get(x)).findFirst()
                        .orElse(null);
            }
        };
    }

    // ------------------------------------------------------------------ reading
    public Talk talk(String id) {
        return talks.computeIfAbsent(id, Talk::new);
    }

    /**
     * Takes in what stands in a file. The same file twice changes nothing, and in whatever order copies come, no word of the client gets lost.
     *
     * @param store keeps the bytes of a new picture
     */
    private static String place(String sheet, String cell) {
        return "ô " + cell + ", sheet " + sheet;
    }

    public Found learn(ClientRead r, From from, String where, long now, java.util.function.BiConsumer<String, byte[]> store) {
        Set<String> news = new LinkedHashSet<>(), missing = new LinkedHashSet<>();
        for (ClientRead.Answer a : r.answers.values()) {
            Talk t = talk(a.id());
            boolean some = from == From.FILE ? file(t, a, now) : copy(t, a, where, now);
            for (String x : a.more()) {
                some |= other(t, x, a.by(), where, now);
            }
            if (some) {
                news.add(a.id());
            }
        }
        if (from == From.FILE) {
            readAt = now;
            for (Talk t : talks.values()) {
                boolean gone = t.in && !r.answers.containsKey(t.id);
                if (gone && !t.gone) {
                    missing.add(t.id);
                }
                t.gone = gone;
            }
        }
        List<Stray> outside = new ArrayList<>();
        for (ClientRead.Stray s : r.strays) {
            String text = s.text(), q = talks.containsKey(s.near()) ? talks.get(s.near()).question : "";
            if (!q.isBlank() && text.startsWith(q) && !text.substring(q.length()).isBlank()) {
                text = text.substring(q.length()).strip();                        // written behind the question, in its cell
            }
            String key = mark(s.near() + "\n" + text);
            Talk t = talks.get(s.near());
            if (strays.stream().anyMatch(x -> x.key.equals(key)) || t != null && t.knows(text)) {
                continue;
            }
            Stray n = new Stray(key, text, place(s.sheet(), s.cell()), s.near(), now);
            strays.add(n);
            outside.add(n);
        }
        List<Gift> pics = new ArrayList<>();
        for (ClientRead.Gift g : r.gifts) {
            String sha = sha(g.data()).substring(0, 24);
            if (gifts.stream().anyMatch(x -> x.sha.equals(sha))) {
                continue;
            }
            Gift n = new Gift(sha, g.ext(), place(g.sheet(), g.cell()), g.near(), now);
            store.accept(n.file(), g.data());
            gifts.add(n);
            pics.add(n);
        }
        if (from == From.FILE) {
            for (Gift g : gifts) {
                String name = put.get(g.sha);
                if (name != null && !r.pictures.contains(name) && r.answers.containsKey(g.id)) {
                    g.gone = true;
                }
            }
        }
        return new Found(news, outside, pics, missing);
    }

    /**
     * Somebody of the team has written the file since. What stands in the cells is what he put there: an empty one was not emptied by the client.
     * Questions that are not in the file any more are over, for him at least.
     */
    void newer(ClientRead r, int turn) {
        this.turn = Math.max(this.turn, turn);
        for (Talk t : talks.values()) {
            ClientRead.Answer a = r.answers.get(t.id);
            t.in = a != null;
            t.cell = a != null && a.text().isBlank() ? "" : t.cell;
        }
        r.answers.keySet().forEach(id -> talk(id).in = true);
    }

    /** Which picture of the client was put back under which name: picture to name. */
    final Map<String, String> put = new LinkedHashMap<>();

    private static boolean file(Talk t, ClientRead.Answer a, long now) {
        String text = a.text(), before = t.cell;
        if (ClientRead.same(text, before)) {
            if (!text.isBlank() && ClientRead.same(text, t.answer) && !a.by().equals(t.by)) {
                t.by = a.by();
                return true;
            }
            return false;
        }
        t.cell = text;
        if (text.isBlank()) {
            if (ClientRead.same(t.answer, before) && !t.answer.isBlank()) {
                t.old(t.answer);
                t.erased = t.answer;
                t.answer = "";
                t.by = "";
                t.at = 0;
                return true;
            }
            return false;                                                         // it was in the conversation already, or the answer came from a copy
        }
        if (!t.answer.isBlank() && !ClientRead.same(t.answer, before) && !ClientRead.same(t.answer, text)) {
            Alt x = new Alt(t.answer, t.by, "");
            t.others.add(x);                                                      // a copy said something else, and nobody has looked at it yet
        }
        set(t, text, a.by(), now);
        return true;
    }

    private static void set(Talk t, String text, String by, long now) {
        if (!ClientRead.same(text, t.answer)) {
            t.old(t.answer);
        }
        t.answer = text;
        t.by = by;
        t.at = now;
        t.erased = "";
        t.moved = ClientRead.same(text, t.moved) ? t.moved : "";
        t.others.removeIf(x -> ClientRead.same(x.text, text));
    }

    /** An empty cell of a copy says nothing: it is older, or from before the answer. */
    private static boolean copy(Talk t, ClientRead.Answer a, String where, long now) {
        String text = a.text();
        if (text.isBlank() || t.knows(text)) {
            return false;
        }
        if (t.answer.isBlank()) {
            set(t, text, a.by(), now);
            return true;
        }
        return other(t, text, a.by(), where, now);
    }

    private static boolean other(Talk t, String text, String by, String where, long now) {
        if (text.isBlank() || t.knows(text)) {
            return false;
        }
        if (t.answer.isBlank()) {
            set(t, text, by, now);
        } else {
            t.others.add(new Alt(text, by, where));
        }
        return true;
    }

    // ------------------------------------------------------------------ what the user does
    /** The user has taken what the client says now. */
    public void take(String id) {
        take(id, talk(id).answer);
        gifts.stream().filter(g -> g.id.equals(id) && g.state == State.WAITS).forEach(g -> g.state = State.TAKEN);
    }

    /** The user has taken what he saw. When the client has written something else in the meantime, that is new again. */
    public void take(String id, String text) {
        Talk t = talk(id);
        t.taken = text;
        t.erased = "";
    }

    /** What becomes of pictures the client has put in, by {@link Gift#sha}; {@code id}: the question they are for, null = as it is. */
    public void gifts(Collection<String> shas, State to, String id) {
        gifts.stream().filter(g -> shas.contains(g.sha)).forEach(g -> {
            g.state = to;
            g.id = id == null ? g.id : id;
        });
    }

    /** Words outside the cells the user wants to hear no more of. */
    public void drop(String key) {
        strays.stream().filter(x -> x.key.equals(key)).forEach(x -> x.state = State.DROPPED);
    }

    /** Of two answers this one counts; the others are kept as answers from before. */
    public void choose(String id, String text) {
        Talk t = talk(id);
        t.others.forEach(x -> t.old(x.text));
        Alt a = t.others.stream().filter(x -> x.text.equals(text)).findFirst().orElse(null);
        t.others.clear();
        if (a != null) {
            t.old(t.answer);
            t.answer = a.text;
            t.by = a.by;
            t.was.removeIf(x -> ClientRead.same(x, a.text));
        }
    }

    /** What the client says went into the conversation: the cell is empty when the file is written again, unless the client writes something else. */
    public void moved(String id) {
        moved(id, talk(id).answer);
    }

    /** {@code text}: what the user saw. Something else the client has written in the meantime stays where it is. */
    public void moved(String id, String text) {
        Talk t = talk(id);
        t.old(text);
        t.moved = text;
        t.taken = "";
        t.erased = "";
        if (ClientRead.same(t.answer, text)) {
            t.answer = "";
            t.by = "";
            t.at = 0;
        }
    }

    public void known(String id) {
        talk(id).erased = "";
    }

    /** The user says which question words outside the cells belong to: they are its answer, after what is there already. */
    public void belongs(String key, String id, long now) {
        Stray s = strays.stream().filter(x -> x.key.equals(key)).findFirst().orElse(null);
        if (s == null) {
            return;
        }
        Talk t = talk(id);
        s.id = id;
        s.state = State.TAKEN;
        set(t, t.answer.isBlank() ? s.text : t.answer.stripTrailing() + "\n" + s.text, t.by, now);
    }

    // ------------------------------------------------------------------ writing
    /** It was written: these questions are in it with what the client had said. */
    void written(Map<String, String> cells) {
        cells.forEach((id, text) -> talk(id).cell = text);
        talks.values().forEach(t -> {
            t.in = cells.containsKey(t.id);
            t.gone = false;
        });
        talks.values().stream().filter(t -> !t.in).forEach(t -> t.cell = "");
    }

    public int waiting() {
        return (int) (talks.values().stream().filter(t -> t.news() != New.NONE).count() + strays.stream().filter(s -> s.state == State.WAITS).count()
                + gifts.stream().filter(g -> g.state == State.WAITS && !talks.containsKey(g.id)).count());
    }

    public List<Gift> gifts(String id) {
        return gifts.stream().filter(g -> g.id.equals(id) && g.state != State.DROPPED).toList();
    }

    public List<Stray> strays(String id) {
        return strays.stream().filter(s -> s.id.equals(id) && s.state == State.WAITS).toList();
    }

    public static boolean asks(String answer) {
        String s = answer.strip();
        return s.endsWith("?") || s.endsWith("\uFF1F");
    }

    public String tag() {
        return TAG + id + ":" + turn;
    }

    /** The file and the update a tag says, null = it is none of this kind. */
    public static String[] tag(String s) {
        int i = s == null ? -1 : s.indexOf(TAG);
        String[] p = i < 0 ? null : s.substring(i + TAG.length()).split("[\\s,;]")[0].split(":");
        return p == null || p.length != 2 || p[0].isEmpty() || !p[1].matches("\\d{1,7}") ? null : p;
    }

    // ------------------------------------------------------------------ on disk
    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("path", path);
        m.put("each", each);
        if (online != null) {
            m.put("online", online);
        }
        m.put("layout", layout.name());
        m.put("lang", lang);
        m.put("name", name);
        m.put("turn", turn);
        m.put("seen", seen);
        m.put("sha", sha);
        m.put("wrote", wroteAt);
        m.put("read", readAt);
        m.put("client", clientAt);
        if (!held.isEmpty()) {
            m.put("held", List.copyOf(held));
        }
        List<Object> l = new ArrayList<>();
        for (Talk t : talks.values()) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("id", t.id);
            put(o, "no", t.no);
            put(o, "question", t.question);
            put(o, "sign", t.sign);
            o.put("in", t.in);
            put(o, "since", t.since);
            put(o, "changed", t.changed);
            if (t.gone) {
                o.put("gone", true);
            }
            put(o, "told", t.told);
            put(o, "cell", t.cell);
            put(o, "answer", t.answer);
            put(o, "by", t.by);
            put(o, "at", t.at);
            put(o, "taken", t.taken);
            put(o, "moved", t.moved);
            put(o, "erased", t.erased);
            if (!t.was.isEmpty()) {
                o.put("was", List.copyOf(t.was));
            }
            if (!t.others.isEmpty()) {
                o.put("others", t.others.stream().map(x -> List.of(x.text, x.by, x.where)).toList());
            }
            l.add(o);
        }
        m.put("asks", l);
        m.put("strays", strays.stream().map(s -> new LinkedHashMap<>(Map.of("key", s.key, "text", s.text, "where", s.where, "id", s.id, "at", s.at, "state", s.state.name()))).toList());
        m.put("gifts", gifts.stream().map(g -> new LinkedHashMap<>(Map.of("sha", g.sha, "ext", g.ext, "where", g.where, "id", g.id, "at", g.at, "state", g.state.name(), "gone", g.gone))).toList());
        m.put("updates", updates.stream().map(u -> new LinkedHashMap<>(Map.of("turn", u.turn, "at", u.at, "by", u.by, "file", u.file, "kept", u.kept, "asked", u.asked, "fresh", u.fresh,
                "over", u.over, "waits", u.waits))).toList());
        m.put("copies", List.copyOf(copies));
        m.put("put", new LinkedHashMap<>(put));
        Map<String, Object> names = new LinkedHashMap<>();
        named.forEach((k, v) -> names.put(k, List.copyOf(v)));
        m.put("named", names);
        m.put("looks", new LinkedHashMap<>(looks));
        m.put("words", String.join("", words));
        return Json.write(m);
    }

    private static void put(Map<String, Object> m, String key, Object v) {
        if (!"".equals(v) && !(v instanceof Number n && n.longValue() == 0)) {
            m.put(key, v);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> maps(Map<String, Object> m, String key) {
        return Json.list(m, key).stream().filter(Map.class::isInstance).map(o -> (Map<String, Object>) o).toList();
    }

    private static State state(Map<String, Object> m) {
        return Arrays.stream(State.values()).filter(s -> s.name().equals(Json.str(m, "state", ""))).findFirst().orElse(State.WAITS);
    }

    /** @throws IllegalArgumentException when it cannot be read: then nothing may be written over the file of the client */
    public static Shared of(String json) {
        Map<String, Object> m = Json.parseObject(json);
        Shared s = new Shared();
        s.id = Json.str(m, "id", "");
        if (s.id.isEmpty()) {
            throw new IllegalArgumentException("chung.json không có mã file");
        }
        s.path = Json.str(m, "path", "");
        s.each = Json.bool(m, "each", false);
        s.online = m.containsKey("online") ? Json.bool(m, "online", false) : null;
        s.layout = ClientBook.Layout.of(Json.str(m, "layout", ""));
        s.lang = Json.str(m, "lang", "vi");
        s.name = Json.str(m, "name", "");
        s.turn = (int) Json.num(m, "turn", 0);
        s.seen = (int) Json.num(m, "seen", 0);
        s.sha = Json.str(m, "sha", "");
        s.wroteAt = Json.num(m, "wrote", 0);
        s.readAt = Json.num(m, "read", 0);
        s.clientAt = Json.num(m, "client", 0);
        Json.list(m, "held").forEach(x -> s.held.add(String.valueOf(x)));
        for (Map<String, Object> o : maps(m, "asks")) {
            Talk t = s.talk(Json.str(o, "id", ""));
            t.no = (int) Json.num(o, "no", 0);
            t.question = Json.str(o, "question", "");
            t.sign = Json.str(o, "sign", "");
            t.in = Json.bool(o, "in", false);
            t.since = (int) Json.num(o, "since", 0);
            t.changed = (int) Json.num(o, "changed", 0);
            t.told = (int) Json.num(o, "told", 0);
            t.gone = Json.bool(o, "gone", false);
            t.cell = Json.str(o, "cell", "");
            t.answer = Json.str(o, "answer", "");
            t.by = Json.str(o, "by", "");
            t.at = Json.num(o, "at", 0);
            t.taken = Json.str(o, "taken", "");
            t.moved = Json.str(o, "moved", "");
            t.erased = Json.str(o, "erased", "");
            Json.list(o, "was").forEach(x -> t.was.add(String.valueOf(x)));
            for (Object x : Json.list(o, "others")) {
                if (x instanceof List<?> a && a.size() == 3) {
                    t.others.add(new Alt(String.valueOf(a.get(0)), String.valueOf(a.get(1)), String.valueOf(a.get(2))));
                }
            }
        }
        for (Map<String, Object> o : maps(m, "strays")) {
            Stray x = new Stray(Json.str(o, "key", ""), Json.str(o, "text", ""), Json.str(o, "where", ""), Json.str(o, "id", ""), Json.num(o, "at", 0));
            x.state = state(o);
            s.strays.add(x);
        }
        for (Map<String, Object> o : maps(m, "gifts")) {
            Gift g = new Gift(Json.str(o, "sha", ""), Json.str(o, "ext", "png"), Json.str(o, "where", ""), Json.str(o, "id", ""), Json.num(o, "at", 0));
            g.state = state(o);
            g.gone = Json.bool(o, "gone", false);
            s.gifts.add(g);
        }
        for (Map<String, Object> o : maps(m, "updates")) {
            s.updates.add(new Update((int) Json.num(o, "turn", 0), Json.num(o, "at", 0), Json.str(o, "by", ""), Json.str(o, "file", ""), Json.str(o, "kept", ""), (int) Json.num(o, "asked", 0),
                    (int) Json.num(o, "fresh", 0), (int) Json.num(o, "over", 0), Json.list(o, "waits").stream().map(String::valueOf).toList()));
        }
        Json.list(m, "copies").forEach(x -> s.copies.add(String.valueOf(x)));
        Json.obj(m, "put").forEach((k, v) -> s.put.put(k, String.valueOf(v)));
        Map<String, Object> names = Json.obj(m, "named");
        names.keySet().forEach(k -> Json.list(names, k).forEach(x -> s.named.computeIfAbsent(k, y -> new LinkedHashSet<>()).add(String.valueOf(x))));
        Json.obj(m, "looks").forEach((k, v) -> s.looks.put(k, String.valueOf(v)));
        String w = Json.str(m, "words", "");
        for (int i = 0; i + 12 <= w.length(); i += 12) {
            s.words.add(w.substring(i, i + 12));
        }
        return s;
    }

    /** Another one with the same in it: what is tried on it does not touch this one. */
    public Shared copy() {
        return of(toJson());
    }
}
