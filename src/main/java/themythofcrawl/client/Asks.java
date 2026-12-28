package themythofcrawl.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.client.Quest.Flag;
import themythofcrawl.client.Quest.Over;
import themythofcrawl.client.Quest.Shot;
import themythofcrawl.client.Quest.Turn;
import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.excel.Book;
import themythofcrawl.export.Labels;
import themythofcrawl.export.SecretScan;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ClientPicture;
import themythofcrawl.project.Due;
import themythofcrawl.project.PictureLook;

/** V_16.25: what the file of the client will say, and what has to be known before it is written: put together from the questions of the project and {@link Shared}. */
public final class Asks {
    /** A question of the project. {@code topic}: the function it is about, in words for the client. */
    public record Ask(QaItem item, int no, String topic) {
    }

    /** Where the pictures come from. Null = it is not there. */
    public interface Album {
        byte[] picture(String question, String name);

        PictureLook look(String question, String name);

        /** One the client has put into the file, see {@link Shared.Gift#file}. */
        byte[] gift(String file);
    }

    /** A picture somebody should look at. {@code letters}: how large its letters will be, 1 = as large as they are. */
    public record Pic(String question, int no, String name, int at, int of, double letters) {
    }

    public record Hit(String question, int no, SecretScan.Hit what) {
    }

    /**
     * @param fresh   questions that come into the file, {@code changed} other words or pictures, {@code leaving} over since the last time
     * @param small   letters hard to read, {@code lost} pictures that are not there or cannot be opened: the file is made without them
     * @param english questions without an English text, when the file is English
     */
    public record Plan(ClientBook.Content content, List<Ask> fresh, List<Ask> kept, List<Ask> changed, List<Ask> leaving, List<Pic> small, List<Pic> lost, List<Hit> hits, List<Ask> english,
                       Map<String, String> signs, Map<String, String> gifts, long bytes) {
        public int asked() {
            return content.asks().size();
        }
    }

    /** A picture that is made ready when it is written; looking at its size does not keep it. */
    private static final class Loaded implements Book.Bytes {
        private final Book.Bytes from;
        private java.lang.ref.SoftReference<byte[]> had = new java.lang.ref.SoftReference<>(null);

        Loaded(Book.Bytes from) {
            this.from = from;
        }

        @Override
        public byte[] get() throws java.io.IOException {
            byte[] b = had.get();
            if (b == null) {
                b = from.get();
                had = new java.lang.ref.SoftReference<>(b);
            }
            return b;
        }
    }

    private final Shared s;
    private final Album album;
    private final Labels l;
    private final boolean english;
    private final List<Pic> small = new ArrayList<>(), lost = new ArrayList<>();
    private final Map<String, String> gifts = new LinkedHashMap<>();
    private final Set<String> counted = new HashSet<>();
    private long bytes;

    private Asks(Shared s, Album album, String lang) {
        this.s = s;
        this.album = album;
        l = Labels.of(lang);
        english = lang.equals("en");
    }

    /** Asked of the client and not answered yet. */
    public static boolean open(QaItem q) {
        return q.kind() == QaItem.Kind.QA && q.askTo() == QaItem.AskTo.CUSTOMER && q.status().waiting() && !q.question().isEmpty();
    }

    /**
     * @param all everything that is asked in the project
     * @param in  the questions that are to be in the file
     * @param stop is asked now and then: true = nobody wants it any more
     */
    public static Plan plan(Shared s, String project, List<Ask> all, Collection<String> in, ClientBook.Layout layout, String lang, Album album, java.util.function.BooleanSupplier stop) {
        Asks a = new Asks(s, album, lang);
        Set<String> want = new HashSet<>(in);
        List<Quest> asks = new ArrayList<>();
        List<Over> over = new ArrayList<>();
        List<Ask> fresh = new ArrayList<>(), kept = new ArrayList<>(), changed = new ArrayList<>(), leaving = new ArrayList<>(), noEnglish = new ArrayList<>();
        List<Hit> hits = new ArrayList<>();
        Map<String, String> signs = new LinkedHashMap<>();
        for (Ask q : all.stream().sorted(Comparator.comparingInt((Ask x) -> x.no > 0 ? x.no : Integer.MAX_VALUE).thenComparingLong(x -> x.item.atMs()).thenComparing(x -> x.item.id())).toList()) {
            if (stop.getAsBoolean()) {
                throw new java.util.concurrent.CancellationException();
            }
            QaItem i = q.item;
            Shared.Talk t = s.talks.get(i.id());
            boolean was = t != null && t.since > 0;
            if (want.contains(i.id())) {
                String sign = a.sign(q);
                signs.put(i.id(), sign);
                boolean other = was && !t.sign.equals(sign);
                (!was ? fresh : other ? changed : kept).add(q);
                int since = was ? t.since : s.turn + 1, edited = other && !asked(t.sign).equals(asked(sign)) ? s.turn + 1 : was ? t.changed : 0;
                int told = other && !told(t.sign).equals(told(sign)) ? s.turn + 1 : was ? t.told : 0;
                Flag f = since > s.seen ? Flag.NEW : told > s.seen ? Flag.TOLD : edited > s.seen ? Flag.CHANGED : Flag.NONE;
                if (a.english && i.english().isBlank()) {
                    noEnglish.add(q);
                }
                Quest x = a.quest(q, t, f);
                asks.add(x);
                for (String text : List.of(x.topic(), x.question(), String.join("\n", x.talk().stream().filter(y -> y.who().equals(a.l.t("ask.us"))).map(Turn::text).toList()))) {
                    SecretScan.of(text).forEach(h -> hits.add(new Hit(i.id(), q.no, h)));
                }
            } else if (was) {
                if (t.in) {
                    leaving.add(q);
                }
                if (!i.status().waiting() && i.kind() == QaItem.Kind.QA) {
                    over.add(a.over(q, t));
                }
            }
        }
        asks.sort(Comparator.comparingInt((Quest x) -> x.flag() == Flag.NEW ? 0 : x.flag() == Flag.TOLD ? 1 : 2));
        over.sort(Comparator.comparingLong(Over::at).reversed().thenComparingInt(Over::no));
        return new Plan(new ClientBook.Content(project, layout, lang, asks, over), fresh, kept, changed, leaving, a.small, a.lost, hits, noEnglish, signs, a.gifts, a.bytes);
    }

    /** Questions in the file that say something else now. Reads no picture of ours. */
    public static Set<String> edited(Shared s, List<Ask> all, Album album) {
        Asks a = new Asks(s, album, s.lang);
        Set<String> out = new HashSet<>();
        for (Ask q : all) {
            Shared.Talk t = s.talks.get(q.item.id());
            if (t != null && t.in && !t.sign.isEmpty() && open(q.item) && !t.sign.equals(a.sign(q))) {
                out.add(q.item.id());
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ to go back to an older one
    /** What the file said, without what the client says and without the pictures themselves: {@link #again} makes a plan of it. */
    static String kept(ClientBook.Content c) {
        Map<String, Object> m = new LinkedHashMap<>(Map.of("layout", c.layout().name(), "lang", c.lang(), "project", c.project()));
        m.put("asks", c.asks().stream().map(q -> {
            Map<String, Object> o = new LinkedHashMap<>(Map.of("id", q.id(), "no", q.no(), "topic", q.topic(), "question", q.question(), "due", q.due()));
            o.put("talk", q.talk().stream().map(t -> List.of(t.who(), t.text())).toList());
            return o;
        }).toList());
        m.put("over", c.over().stream().map(o -> new LinkedHashMap<>(Map.of("id", o.id(), "no", o.no(), "topic", o.topic(), "question", o.question(), "answer", o.answer(), "by", o.by(), "at", o.at())))
                .toList());
        return Json.write(m);
    }

    /** The file as it was asked then, with what the client says now. Pictures are those of now: one that was covered since must not come back. */
    public static Plan again(Shared s, String kept, List<Ask> all, Album album) {
        Map<String, Object> m = Json.parseObject(kept);
        String lang = Json.str(m, "lang", "vi");
        Asks a = new Asks(s, album, lang);
        Map<String, Ask> now = new LinkedHashMap<>();
        all.forEach(q -> now.put(q.item.id(), q));
        List<Quest> asks = new ArrayList<>();
        List<Ask> fresh = new ArrayList<>();
        Map<String, String> signs = new LinkedHashMap<>();
        for (Object x : Json.list(m, "asks")) {
            Map<String, Object> o = map(x);
            String id = Json.str(o, "id", "");
            Ask q = now.get(id);
            Quest is = q == null ? null : a.quest(q, s.talks.get(id), Flag.NONE);
            List<Turn> talk = new ArrayList<>();
            for (Object t : Json.list(o, "talk")) {
                if (t instanceof List<?> l && l.size() == 2) {
                    talk.add(new Turn(String.valueOf(l.get(0)), String.valueOf(l.get(1))));
                }
            }
            Shared.Talk t = s.talks.get(id);
            asks.add(new Quest(id, (int) Json.num(o, "no", 0), Json.str(o, "topic", ""), Json.str(o, "question", ""), Json.str(o, "due", ""), Flag.NONE, is == null ? List.of() : is.pics(), talk,
                    t == null ? "" : t.cell(), t == null ? "" : t.by, is == null ? List.of() : is.theirs()));
            signs.put(id, "");                                                       // the next update puts it right
            if (q != null) {
                fresh.add(q);
            }
        }
        List<Over> over = new ArrayList<>();
        for (Object x : Json.list(m, "over")) {
            Map<String, Object> o = map(x);
            over.add(new Over(Json.str(o, "id", ""), (int) Json.num(o, "no", 0), Json.str(o, "topic", ""), Json.str(o, "question", ""), Json.str(o, "answer", ""), Json.str(o, "by", ""),
                    Json.num(o, "at", 0)));
        }
        return new Plan(new ClientBook.Content(Json.str(m, "project", ""), ClientBook.Layout.of(Json.str(m, "layout", "")), lang, asks, over), List.of(), fresh, List.of(), List.of(), a.small, a.lost,
                List.of(), List.of(), signs, a.gifts, a.bytes);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    // ------------------------------------------------------------------ one question
    private String words(QaItem q) {
        return english && !q.english().isBlank() ? q.english() : q.question();
    }

    /** The pictures of the question. One the client has put in himself was kept with it when it was taken; it stands in the file as his. */
    private List<QaItem.QaImage> own(QaItem q) {
        List<Shared.Gift> his = s.gifts.stream().filter(g -> g.id.equals(q.id())).toList();
        return q.orderedImages().stream().filter(i -> i.role() != QaItem.QaImage.Role.CUSTOMER || his.isEmpty() || !his(q.id(), i.name(), his)).toList();
    }

    private boolean his(String id, String name, List<Shared.Gift> his) {
        byte[] b = album.picture(id, name);
        if (b == null) {
            return false;
        }
        String sha = Shared.sha(b).substring(0, 24);
        if (his.stream().anyMatch(g -> g.sha.equals(sha))) {
            return true;
        }
        String look = ClientPicture.look(b);                                           // a kind the project does not keep was made a PNG
        return his.stream().map(g -> album.gift(g.file())).anyMatch(x -> x != null && ClientPicture.alike(ClientPicture.look(x), look));
    }

    private String sign(Ask q) {
        StringBuilder t = new StringBuilder(words(q.item)).append('\n').append(q.item.due());
        for (QaItem.QaImage i : own(q.item)) {
            PictureLook look = album.look(q.item.id(), i.name());
            t.append('\n').append(i.name()).append(' ').append(i.caption()).append(' ').append(look == null ? "" : look.sign());
        }
        String told = String.join("\n", q.item.thread().stream().filter(m -> m.shown() && !m.fromCustomer() && !ClientRead.same(m.text(), q.item.question())).map(QaItem.Msg::text).toList());
        return Shared.mark(t.toString()) + (told.isBlank() ? "" : "." + Shared.mark(told));
    }

    /** Of a sign, the part that is the question with its date and its pictures. */
    static String asked(String sign) {
        return sign.split("\\.", 2)[0];
    }

    /** Of a sign, the part that is what we have said in the conversation. */
    static String told(String sign) {
        int i = sign.indexOf('.');
        return i < 0 ? "" : sign.substring(i + 1);
    }

    private Quest quest(Ask q, Shared.Talk t, Flag f) {
        QaItem i = q.item;
        String answer = t == null ? "" : t.cell();
        List<Turn> talk = new ArrayList<>();
        for (QaItem.Msg m : i.thread()) {
            if (m.shown() && !m.text().isBlank() && !ClientRead.same(m.text(), i.question()) && !(m.fromCustomer() && !answer.isBlank() && ClientRead.same(m.text(), answer))) {
                talk.add(new Turn(l.t(m.fromCustomer() ? "ask.them" : "ask.us"), m.text().strip()));
            }
        }
        for (Shared.Stray x : s.strays(i.id())) {
            talk.add(new Turn(l.t("ask.them"), x.text));                       // written outside the yellow cell: it stays in the file where everybody sees it
        }
        List<QaItem.QaImage> images = own(i);
        List<Shot> pics = new ArrayList<>();
        for (int k = 0; k < images.size(); k++) {
            String name = images.get(k).name();
            PictureLook look = album.look(i.id(), name);
            Shot whole = null, x = null;
            byte[] b = album.picture(i.id(), name);
            if (b != null) {
                x = shot(images.get(k).caption(), () -> album.picture(i.id(), name), look, b);
                if (x != null && look != null && look.crop() != null) {
                    PictureLook all = new PictureLook(look.width(), look.height(), null, look.marks());
                    whole = shot(images.get(k).caption(), () -> album.picture(i.id(), name), all.none() ? null : all, b);
                }
            }
            if (x == null) {
                lost.add(new Pic(i.id(), q.no, name, k + 1, images.size(), 0));
                continue;
            }
            double letters = ClientPicture.letters(x.w(), x.h());
            if (letters < ClientPicture.SMALL) {
                small.add(new Pic(i.id(), q.no, name, k + 1, images.size(), letters));
            }
            pics.add(new Shot(x.caption(), x.image(), x.w(), x.h(), whole));
        }
        List<Shot> theirs = new ArrayList<>();
        for (Shared.Gift g : s.gifts(i.id())) {
            byte[] b = g.gone ? null : album.gift(g.file());
            ClientPicture.Ready r = b == null ? null : ClientPicture.theirs(b, g.ext);
            if (r != null) {
                theirs.add(new Shot("", new Book.Image(g.sha, r.ext(), new Loaded(() -> {
                    byte[] again = album.gift(g.file());
                    ClientPicture.Ready x = again == null ? null : ClientPicture.theirs(again, g.ext);
                    if (x == null) {
                        throw new java.io.IOException("ảnh khách gửi không còn: " + g.file());
                    }
                    return x.data();
                })), r.w(), r.h(), null));
                gifts.put(g.sha, i.id() + ":" + ClientBook.THEIRS + ":" + theirs.size());
                count(g.sha, r.data().length);
            }
        }
        return new Quest(i.id(), q.no, q.topic, words(i), Due.said(i.due()), f, pics, talk, answer, t == null ? "" : t.by, theirs);
    }

    private void count(String key, long n) {
        if (counted.add(key)) {
            bytes += n;
        }
    }

    /** Null = it must not go out. */
    private Shot shot(String caption, java.util.function.Supplier<byte[]> again, PictureLook look, byte[] b) {
        ClientPicture.Ready r = ClientPicture.ready(b, look);
        if (r == null) {
            return null;
        }
        String key = Shared.sha(b).substring(0, 24) + (look == null ? "" : look.sign());
        count(key, r.data().length);
        return new Shot(caption, new Book.Image(key, r.ext(), new Loaded(() -> {
            byte[] x = again.get();
            ClientPicture.Ready y = x == null ? null : ClientPicture.ready(x, look);
            if (y == null || !y.ext().equals(r.ext())) {
                throw new java.io.IOException("ảnh vừa đổi hoặc vừa bị xóa, bấm lại một lần nữa");
            }
            return y.data();
        })), r.w(), r.h(), null);
    }

    /** What the client has said himself; what somebody of the team wrote as the answer is not for him. */
    private Over over(Ask q, Shared.Talk t) {
        QaItem i = q.item;
        String said = t.taken, by = t.by;
        for (QaItem.Msg m : i.thread()) {
            if (said.isBlank() && m.fromCustomer()) {
                said = m.text();
                by = m.by();
            }
        }
        boolean none = said.isBlank();
        return new Over(i.id(), q.no, q.topic, words(i), none ? l.t("ask.over.none") : said, none ? "" : Text.nz(by), none ? Math.max(i.updatedAtMs(), 0) : i.answeredAtMs() > 0 ? i.answeredAtMs() : t.at);
    }
}
