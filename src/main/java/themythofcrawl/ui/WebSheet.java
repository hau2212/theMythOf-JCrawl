package themythofcrawl.ui;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportStore;
import themythofcrawl.export.SharedDesigns;
import themythofcrawl.export.Labels;
import themythofcrawl.export.SheetCells;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.Columns;
import themythofcrawl.project.PictureLook;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.SyncRecord;
import themythofcrawl.project.ProjectWorkbook.Table;
import themythofcrawl.web.WebModel.WebFile;

/**
 * V_16.19: one file of the project as a table in the browser. It works on an {@link ExportDraft} like the review in Burp, on the same one when both
 * are open, so neither side writes over the other. What the page asks for names rows by their code and columns by theirs, never by where they stand,
 * and every step can be taken back on either side. Each step is kept at once: a browser that is closed loses nothing.
 * <p>
 * The page is told about a change by numbers: {@code ver} is another one when anything it shows is, {@code seq} when the rows are. It says which
 * rows it has and gets the ones that differ. What it gets is made on the web thread from things that never change; all else is for the EDT.
 */
final class WebSheet {
    static final int PART = 500, SHORT = 1000;
    private static final int KEEP = 4, MANY_ROWS = 60_000, STATES = 64, MARKS = 300, CELLS = 50_000;
    private static final String DOUBLE = "\u0001", XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final AtomicLong NUMBER = new AtomicLong(System.currentTimeMillis());
    /** What is told again on every call when the page did not hear it. */
    private record Said(int nr, boolean ok, String text) {
    }

    /** Pages that wait for something new hold a thread each; the others get their answer at once and ask again. */
    private static final Semaphore WAITING = new Semaphore(2);

    /** What the page may do once the file is made. */
    private static final Set<String> AFTER = Set.of("open", "again", "tab");

    /**
     * The rows of a sheet as the page has got them, or will.
     *
     * @param rev the change of the draft they are from
     */
    static final class Snap {
        final long seq, rev;
        final ExportDesk.Seen seen;
        private final ExportEdits edits;
        private final Map<String, ProjectData.QaRef> asked;
        final Map<String, PictureLook> looks;
        private List<List<Object>> rows;

        /** @param looks how pictures go to the client, empty for a file of the team */
        Snap(long rev, ExportDesk.Seen seen, Map<String, ProjectData.QaRef> asked, Map<String, PictureLook> looks) {
            this.looks = looks;
            seq = NUMBER.incrementAndGet();
            this.rev = rev;
            this.seen = seen;
            this.asked = asked;
            edits = seen.shape().edits();
        }

        /** What is the same as in the one before is held once. */
        synchronized void like(Map<Object, List<Object>> had) {
            for (int i = 0; i < rows().size(); i++) {
                List<Object> was = had.get(rows.get(i).get(0));
                if (rows.get(i).equals(was)) {
                    rows.set(i, was);
                }
            }
        }

        /** Each row: its code, what is with it (1 = left out, 2 = added, 4 = nothing can be changed), its cells. */
        synchronized List<List<Object>> rows() {
            if (rows == null) {
                Table t = seen.table();
                SheetCells c = new SheetCells(t, seen.look(), seen.shape().spec().labels(), edits);
                int wide = c.open() ? t.cols().size() : t.rows().stream().mapToInt(List::size).max().orElse(0);
                Set<String> met = new HashSet<>(), added = edits.addedIds();
                List<List<Object>> l = new ArrayList<>(t.rows().size());
                for (int r = 0; r < t.rows().size(); r++) {
                    String k = c.key(r), id = k;
                    for (int i = 1; id.isEmpty() || !met.add(id); i++) {
                        id = k + DOUBLE + (k.isEmpty() ? r : i);
                    }
                    List<Object> row = new ArrayList<>(wide + 2);
                    row.add(id);
                    row.add((edits.dropped().contains(k) ? 1 : 0) + (added.contains(k) ? 2 : 0) + (k.isEmpty() || !c.open() ? 4 : 0));
                    for (int i = 0; i < wide; i++) {
                        if (!t.hidden().contains(i)) {
                            row.add(cell(c, r, i, k));
                        }
                    }
                    l.add(row);
                }
                rows = l;
            }
            return rows;
        }

        private Object cell(SheetCells c, int r, int i, String key) {
            List<Object> l = c.table().rows().get(r);
            Object raw = i < l.size() ? l.get(i) : "";
            String col = c.open() ? c.table().cols().get(i) : "", s = says(raw);
            Xlsx.Look is = Xlsx.shown(Xlsx.unmarked(raw));
            Xlsx.CellTone mark = Xlsx.mark(raw);
            Map<String, Object> m = new LinkedHashMap<>();
            put(m, "k", code(is.tone()));
            put(m, "m", mark == null ? null : mark == Xlsx.CellTone.CHANGED ? 1 : 2);
            if (mark == Xlsx.CellTone.CHANGED) {
                m.put("o", seen.look().last().getOrDefault(ExportEdits.at(key, col), ""));
            }
            put(m, "b", is.bold() && is.tone() != Xlsx.CellTone.TITLE ? 1 : null);
            put(m, "w", is.wrap() ? 1 : null);
            put(m, "n", value(raw) instanceof Number ? 1 : null);
            if (!key.isEmpty() && c.open()) {
                Xlsx.Look own = edits.look(key, col);
                put(m, "u", own.none() ? null : 1);
                ExportEdits.Cell now = c.changed(key, col);
                if (now != null && !key.startsWith(ExportEdits.ADDED)) {
                    m.put("e", c.was(r, i));
                }
                ProjectData.QaRef q = SheetCells.group(col).equals(Columns.Q_IMAGES) ? asked.get(key) : null;
                if (q != null) {
                    put(m, "p", pictures(q.item(), col, edits, looks));
                }
            }
            if (m.isEmpty()) {
                return s;
            }
            m.put("t", s);
            return m;
        }

        private static List<Object> pictures(QaItem q, String col, ExportEdits edits, Map<String, PictureLook> looks) {
            List<QaItem.QaImage> l = q.imgs();
            if (col.startsWith(Columns.Q_IMG)) {
                int n = Integer.parseInt(col.substring(Columns.Q_IMG.length())) - 1;
                l = n < l.size() ? List.of(l.get(n)) : List.of();
            }
            return l.isEmpty() ? null : new ArrayList<>(l.stream().map(i -> List.of(i.name(), edits.hidden().contains(q.id() + "/" + i.name()) ? 0 : 1,
                    edits.captions().getOrDefault(q.id() + "/" + i.name(), Text.nz(i.title())), i.role().label, Text.nz(i.title()),
                    looks.containsKey(q.id() + "/" + i.name()) ? looks.get(q.id() + "/" + i.name()).sign() : "")).toList());
        }
    }

    private static void put(Map<String, Object> m, String k, Object v) {
        if (v != null && !"".equals(v)) {
            m.put(k, v);
        }
    }

    private static Object value(Object cell) {
        return cell instanceof Xlsx.StyledCell s ? value(s.value()) : cell instanceof Xlsx.Formula f ? f.cached() : cell;
    }

    private static String says(Object cell) {
        Object v = value(cell);
        return Xlsx.shown(Xlsx.unmarked(cell)).tone() == Xlsx.CellTone.PERCENT && v instanceof Number n ? Math.round(n.doubleValue() * 100) + "%" : ExportRunner.text(cell);
    }

    private static String code(Xlsx.CellTone t) {
        return switch (t) {
            case DEFAULT, BOLD, WRAP, PERCENT, CHANGED, FRESH -> "";
            case HEADER -> "head";
            case DONE_GREEN -> "ok";
            case INFO_YELLOW -> "warn";
            case MISSING_RED -> "bad";
            case DOING_BLUE -> "blue";
            case ERROR_RED -> "err";
            case OOS_GRAY -> "mute";
            case DENIED_SLATE -> "slate";
            case CONFLICT_ORANGE -> "orange";
            case QA_PURPLE -> "purple";
            case TITLE -> "title";
            case LINK -> "link";
            case HINT -> "hint";
            case ANSWER -> "ans";
            case OTHER_LANGUAGE -> "other";
        };
    }

    /** The colours the user can give, "" = none. */
    private static final Map<String, Xlsx.CellTone> TONES = Map.of("", Xlsx.CellTone.DEFAULT, "ok", Xlsx.CellTone.DONE_GREEN, "warn", Xlsx.CellTone.INFO_YELLOW, "bad", Xlsx.CellTone.MISSING_RED,
            "blue", Xlsx.CellTone.DOING_BLUE);

    /** What the page is told; {@code snaps} the newest last. */
    record View(long ver, Map<String, Object> now, List<Snap> snaps) {
        Snap last() {
            return snaps.isEmpty() ? null : snaps.get(snaps.size() - 1);
        }
    }

    /** A file that is made, or was. */
    private record Job(String state, String note, List<Path> files) {
        static final Job NONE = new Job("", "", List.of());
    }

    private record Rev(ExportDraft.State state, long rev) {
    }

    final long id = NUMBER.incrementAndGet();
    final ExportDraft draft;
    final ExportDesk desk;
    /** When a page asked last. */
    volatile long asked = System.currentTimeMillis();
    private final MainPanel ui;
    private final ExportFiles files;
    private List<String> only;
    /** The user picked the questions; else it is all that have not gone out yet. */
    private boolean chosen;
    private volatile String design;
    private final Runnable drafted = this::drafted, publish = this::publish, follows = this::follows;
    private final Deque<Rev> revs = new ArrayDeque<>();
    private long rev;
    private boolean taking, newer, sealed, covering;
    /** What the team used when this was looked at last. */
    private SharedDesigns.Version team;
    /** How often the project was asked for its rows, and the last one that has come. */
    private int reads, read;
    private String wrong = "", over = "";
    private ExportFiles.Read taken;
    private Job job = Job.NONE;
    private Said said = new Said(0, true, "");
    private ProjectData askedOf;
    private Map<String, ProjectData.QaRef> questions = Map.of();

    private final Object lock = new Object();
    private View view = new View(0, Map.of(), List.of());

    /**
     * @param draft  may be the one of the review window
     * @param only   the questions the file is about, empty = all
     * @param chosen the user picked them
     */
    WebSheet(MainPanel ui, ExportFiles files, ExportDraft draft, List<String> only, boolean chosen) {
        this.ui = ui;
        this.files = files;
        this.draft = draft;
        this.only = only;
        this.chosen = chosen;
        design = draft.spec().id();
        desk = new ExportDesk(ui, draft);
        note();
        draft.onChange(drafted);
        desk.onChange(publish);
        team = files.shared().now(draft.spec().id());
        files.onChange(follows);
        keep();
        desk.showFirst();
        read();
    }

    // ------------------------------------------------------------------ what it lives on
    private void read() {
        int turn = ++reads;
        files.data(only, r -> {
            if (turn != reads) {
                return;                                                    // it was begun for other questions
            }
            read = turn;
            if (!over.isEmpty()) {
                return;
            }
            wrong = r.wrong().isEmpty() ? "" : "Không đọc được dự án: " + r.wrong();
            if (wrong.isEmpty()) {
                taken = r;
                newer = false;
                follows();                                                 // the columns of the page "Danh sách API"
                desk.with(r.d(), r.x());
            }
            publish();
        });
    }

    /** Which file it is; any thread. */
    String design() {
        return design;
    }

    /** The review was opened for these questions. */
    void about(List<String> l, boolean picked) {
        chosen = picked;
        if (sealed || !l.equals(only)) {
            only = l;
            sealed = false;
            job = Job.NONE;
            read();
            publish();
        }
    }

    /** Some of what it is about has gone to the client meanwhile, or there is more to ask. */
    private boolean others() {
        List<String> l = chosen || closed() ? null : ui.exportPage.about(design);
        return l != null && !Set.copyOf(l).equals(Set.copyOf(only));
    }

    /** Something in the project changed. */
    void changed() {
        boolean now = files.here() && !sealed && (taken != null && taken.old(ui, draft.spec()) || others());
        if (now && !ReviewPane.none(desk).isEmpty()) {
            read();                                                        // there is no table yet that the user could lose
            publish();
            return;
        }
        if (now != newer) {
            newer = now;
            publish();
        } else if (view.last() != null && !view.last().looks.equals(looks())) {
            publish();
        }
    }

    /** What is covered in the pictures counts at once, though the rows were read before. */
    private Map<String, PictureLook> looks() {
        return desk.data() == null || !draft.spec().client() ? Map.of() : desk.data().looks();
    }

    private void note() {
        rev++;
        revs.removeIf(r -> r.state == draft.state());
        revs.addLast(new Rev(draft.state(), rev));
        while (revs.size() > STATES) {
            revs.removeFirst();
        }
    }

    private void drafted() {
        design = draft.spec().id();
        note();
        if (!taking) {
            keep();
        }
        publish();
    }

    private void keep() {
        if (files.here() && over.isEmpty()) {
            if (!draft.state().equals(files.state(draft.spec().id()))) {
                files.keep(draft.state(), false);
            }
            draft.kept();
        }
    }

    /** The page "Xuất file" changed the design, or it was deleted there. */
    private void follows() {
        if (!files.here() || !over.isEmpty()) {
            return;
        }
        ExportStore.Kept k = files.get(draft.spec().id());
        if (k == null) {
            if (!files.kept().isEmpty()) {
                close("Mẫu này không còn trong dự án.");
            }
            return;
        }
        ExportDraft.State s = files.state(k.spec().id());
        SharedDesigns.Version v = files.shared().now(draft.spec().id());
        boolean others = !Objects.equals(v, team) || files.onPage(draft.spec()) && files.onPage(s.spec());      // the columns of the page are nobody's step
        team = v;
        if (!s.equals(draft.state())) {
            taking = true;
            try {
                if (others) {
                    draft.onto(s);
                } else {
                    draft.set(s);
                }
                draft.kept();
            } finally {
                taking = false;
            }
        }
    }

    /** @param why what the page says, "" = nothing: it opens it again by itself */
    void close(String why) {
        if (!over.isEmpty()) {
            return;
        }
        over = why.isEmpty() ? "-" : why;
        draft.forget(drafted);
        files.forget(follows);
        desk.close();
        publish();
    }

    boolean closed() {
        return !over.isEmpty();
    }

    // ------------------------------------------------------------------ what the page is told
    private void publish() {
        Map<String, Object> now = now();
        synchronized (lock) {
            List<Snap> l = view.snaps;
            ExportDesk.Seen s = desk.seen();
            Map<String, PictureLook> looks = looks();
            if (s != null && s.tab().same(desk.tab()) && (l.isEmpty() || view.last().seen != s || !view.last().looks.equals(looks))) {
                l = new ArrayList<>(l);
                l.add(new Snap(revOf(s.shape()), s, asked(), looks));
                int rows = 0, from = l.size();
                while (from > 0 && l.size() - from < KEEP && (from == l.size() || rows + l.get(from - 1).seen.table().rows().size() <= MANY_ROWS)) {
                    rows += l.get(--from).seen.table().rows().size();
                }
                l = List.copyOf(l.subList(from, l.size()));
            }
            if (l != view.snaps || !now.equals(view.now)) {
                view = new View(NUMBER.incrementAndGet(), now, l);
                lock.notifyAll();
            }
        }
    }

    private long revOf(ExportDraft.State s) {
        return revs.stream().filter(r -> r.state == s).mapToLong(Rev::rev).findFirst().orElse(0);
    }

    private Map<String, ProjectData.QaRef> asked() {
        if (askedOf != desk.data()) {
            askedOf = desk.data();
            Map<String, ProjectData.QaRef> m = new HashMap<>();
            if (askedOf != null) {
                askedOf.allQa().forEach(q -> m.putIfAbsent(q.item().id(), q));
            }
            questions = m;
        }
        return questions;
    }

    private Map<String, Object> now() {
        ExportSpec sp = draft.spec();
        Labels words = sp.labels();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("s", id);
        m.put("id", sp.id());
        m.put("rev", rev);
        m.put("name", sp.name());
        m.put("title", ReviewPane.title(sp));
        m.put("client", sp.client());
        m.put("lang", words == Labels.EN ? "en" : "vi");
        m.put("project", files.here() ? ui.project.config().name : "");
        m.put("over", over.equals("-") ? "" : over);
        m.put("closed", closed());
        m.put("sealed", sealed);
        m.put("undo", draft.canUndo() && !sealed);
        m.put("redo", draft.canRedo() && !sealed);
        m.put("newer", newer);
        ExportDesk.Tab tab = desk.tab();
        m.put("tab", tab == null ? null : tab(tab));
        m.put("tabs", desk.tabs().stream().map(this::tab).toList());
        m.put("sheets", sp.sheets().stream().map(s -> Map.of("id", s.id(), "name", s.called(words), "type", s.type().label, "on", s.on())).toList());
        ExportSpec.Sheet s = tab == null ? null : sp.sheet(tab.sheet());
        List<Map<String, Object>> cols = new ArrayList<>();
        for (Object o : ReviewColumns.lines(sp, s)) {
            cols.add(o instanceof ReviewColumns.Group g ? Map.of("group", g.name(), "note", g.note()) : col(sp, s, (ReviewColumns.Line) o));
        }
        m.put("cols", cols);
        List<String> letters = desk.data() == null ? List.of() : desk.data().letters();
        m.put("accounts", letters.stream().map(l -> Map.of("letter", l, "name", ExportFiles.config(ui).accountDisplay(l), "on", sp.letters().isEmpty() || sp.letters().contains(l))).toList());
        m.put("frozen", s == null ? "" : sp.shown(s).stream().map(ExportSpec.Col::id).filter(c -> ReviewPane.frozen(sp, s, c)).findFirst().orElse(""));
        m.put("ordered", s != null && draft.edits().order().containsKey(s.id()));
        m.put("pictures", Map.of("sizes", ReviewPane.sizes(), "mode", sp.pictures().name(), "px", sp.px(), "says", ReviewPane.says(sp.pictures()), "modes", modes(sp)));
        ExportRunner.Made made = desk.made();
        ExportRunner.Size z = desk.size();
        m.put("busy", read != reads || desk.busy() || covering);
        m.put("size", made == null || z == null ? "" : ReviewPane.size(z));
        m.put("bytes", made == null ? "" : CarryDialogs.size(made.bytes()));
        m.put("changes", made == null ? "" : text(ReviewPane.changes(made)));
        m.put("news", made == null || made.news() == null || !made.news().on() || made.news().since() == 0 ? "" : ReviewPane.news(made.news()));
        m.put("safe", made == null ? "" : text(ReviewPane.safe(made)));
        m.put("why", !wrong.isEmpty() ? wrong : sealed ? "File đã tạo rồi" : ReviewPane.why(desk));
        m.put("bad", made == null ? List.of() : made.secrets().stream().limit(MARKS).map(f -> Map.of("sheet", f.sheet(), "row", f.row(), "col", f.col(), "head", f.heading(), "kind", f.hit().kind().label,
                "says", f.hit().masked(), "mark", f.hit().mark())).toList());
        m.put("bads", made == null ? 0 : made.secrets().size());
        m.put("stale", made == null ? List.of() : made.stale().stream().limit(MARKS).map(o -> Map.of("row", o.row(), "col", o.col().replace("@en", ""), "now", o.now(), "mine", o.mine())).toList());
        m.put("sent", ReviewPane.allSent(desk));
        m.put("none", ReviewPane.none(desk));
        m.put("notes", ReviewPane.strips(ui, files, desk, s, () -> { }).stream().map(n -> Map.of("text", n.text(), "tone", tone(n), "link", n.link().equals("Xem ô đó") ? "stale" : n.link())).toList());
        m.put("designs", files.kept().stream().filter(k -> k.spec().reader() == sp.reader()).map(k -> Map.of("id", k.spec().id(), "name", k.spec().name(), "own", k.own())).toList());
        m.put("say", List.of(said.nr, said.ok, said.text));
        m.put("job", Map.of("state", job.state, "note", job.note, "files", job.files.stream().map(f -> f.getFileName().toString()).toList()));
        return m;
    }

    private static String tone(Notes.Note n) {
        return n.tone() == Notes.WRONG ? "bad" : n.tone() == Notes.CARE ? "warn" : n.tone() == Notes.NEWS ? "blue" : "";
    }

    private static List<Object> modes(ExportSpec sp) {
        List<Object> l = new ArrayList<>();
        for (ProjectWorkbook.Pictures p : List.of(ProjectWorkbook.Pictures.OWN_SHEET, ProjectWorkbook.Pictures.IN_ROW, ProjectWorkbook.Pictures.LINK, ProjectWorkbook.Pictures.NONE)) {
            if (p != ProjectWorkbook.Pictures.LINK || !sp.client()) {
                l.add(List.of(p.name(), ReviewPane.says(p)));
            }
        }
        return l;
    }

    private Map<String, Object> tab(ExportDesk.Tab t) {
        return Map.of("sheet", t.sheet(), "nth", t.nth(), "name", t.name().isEmpty() && draft.spec().sheet(t.sheet()) != null ? draft.spec().sheet(t.sheet()).called(draft.spec().labels()) : t.name(), "rows",
                t.rows());
    }

    private static Map<String, Object> col(ExportSpec sp, ExportSpec.Sheet s, ReviewColumns.Line l) {
        ExportSpec.Col c = s.col(l.col()) == null ? ExportSpec.Col.of(l.col(), false) : s.col(l.col());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", l.col());
        m.put("name", l.name());
        m.put("stand", l.stand().name().toLowerCase(java.util.Locale.ROOT));
        m.put("hint", l.hint());
        m.put("tip", c.added() ? "Cột của bạn" : Columns.explain(l.col()));
        m.put("added", c.added());
        m.put("open", c.open());
        m.put("text", c.text());
        m.put("own", c.own(sp.labels()));
        m.put("wide", c.width() > 0);
        return m;
    }

    private static String text(List<ReviewPane.Words.Part> l) {
        StringBuilder b = new StringBuilder();
        l.forEach(p -> b.append(p.text()));
        return b.toString();
    }

    // ------------------------------------------------------------------ what the page asks for; web threads
    /** Waits a moment when the page has everything already. */
    View await(long ver, long have, long ms) throws InterruptedException {
        boolean wait = ver > 0 && WAITING.tryAcquire();
        try {
            long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ms);
            synchronized (lock) {
                while (wait && view.ver == ver && (view.last() == null || view.last().seq == have)) {
                    long left = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime());
                    if (left <= 0) {
                        break;
                    }
                    lock.wait(left);
                }
                return view;
            }
        } finally {
            if (wait) {
                WAITING.release();
            }
        }
    }

    /**
     * What is new for a page.
     *
     * @param ver  what it was told last
     * @param have the rows it has, 0 = none
     */
    static Map<String, Object> news(View v, long ver, long have) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ver", v.ver);
        if (v.ver != ver) {
            m.put("now", v.now);
        }
        Snap s = v.last();
        if (s != null && s.seq != have) {
            m.put("table", table(s, v.snaps.stream().filter(x -> x.seq == have).findFirst().orElse(null)));
        }
        return m;
    }

    /** @param base what the page has, null = nothing it could be compared with */
    private static Map<String, Object> table(Snap s, Snap base) {
        Map<String, Object> m = new LinkedHashMap<>();
        Table t = s.seen.table();
        m.put("seq", s.seq);
        m.put("rev", s.rev);
        m.put("tab", List.of(s.seen.tab().sheet(), s.seen.tab().nth(), s.seen.tab().sheet().isEmpty() ? s.seen.tab().name() : ""));
        m.put("open", s.seen.look() != null && !t.cols().isEmpty());
        m.put("cols", cols(s));
        m.put("frozen", t.frozen());
        List<List<Object>> rows = s.rows();
        m.put("total", rows.size());
        if (base != null && base.seen.tab().same(s.seen.tab()) && base.seen.table().cols().equals(t.cols()) && base.seen.table().hidden().equals(t.hidden())) {
            Map<Object, List<Object>> had = new HashMap<>();
            base.rows().forEach(r -> had.put(r.get(0), r));
            s.like(had);
            List<List<Object>> other = rows.stream().filter(r -> r != had.get(r.get(0))).toList();
            if (other.size() <= PART) {
                m.put("base", base.seq);
                m.put("rows", other);
                List<Object> order = rows.stream().map(r -> r.get(0)).toList();
                if (!order.equals(base.rows().stream().map(r -> r.get(0)).toList())) {
                    m.put("order", order);
                }
                return m;
            }
        }
        m.put("rows", rows.subList(0, Math.min(PART, rows.size())));
        return m;
    }

    private static List<Object> cols(Snap s) {
        Table t = s.seen.table();
        List<Object> l = new ArrayList<>();
        boolean open = !t.cols().isEmpty();
        int n = open ? t.cols().size() : t.rows().stream().mapToInt(List::size).max().orElse(0);
        for (int i = 0; i < n; i++) {
            if (!t.hidden().contains(i)) {
                String col = open ? t.cols().get(i) : "";
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", open ? col : "#" + i);
                m.put("in", open ? SheetCells.group(col) : "");
                m.put("name", i < t.header().size() ? t.header().get(i) : "");
                m.put("w", i < t.widths().length ? t.widths()[i] : 12);
                m.put("can", open && ExportRunner.canChange(col));
                l.add(m);
            }
        }
        return l;
    }

    /** More rows of what the page is being given; null = there is a newer one meanwhile. */
    Map<String, Object> rows(long seq, int from) {
        Snap s;
        synchronized (lock) {
            s = view.snaps.stream().filter(x -> x.seq == seq).findFirst().orElse(null);
        }
        if (s == null) {
            return Map.of("seq", 0);
        }
        List<List<Object>> r = s.rows();
        int a = Math.clamp(from, 0, r.size());
        return Map.of("seq", seq, "from", a, "rows", r.subList(a, Math.min(r.size(), a + PART)));
    }

    // ------------------------------------------------------------------ what the page does
    static Map<String, Object> answer(boolean ok, String note) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", ok);
        m.put("note", note);
        return m;
    }

    private Map<String, Object> done(String note) {
        Map<String, Object> m = answer(true, note);
        m.put("rev", rev);
        return m;
    }

    private static Map<String, Object> no(String note) {
        return answer(false, note);
    }

    private static List<String> words(Map<String, Object> b, String key) {
        return Json.list(b, key).stream().map(String::valueOf).toList();
    }

    /** The code a row has in the project, "" = it has none. */
    private static String key(Object row) {
        String s = String.valueOf(row);
        int i = s.indexOf(DOUBLE);
        return i < 0 ? s : s.substring(0, i);
    }

    Map<String, Object> run(String what, Map<String, Object> b) {
        if (closed()) {
            return no(over.equals("-") ? "Bảng này đã đóng" : over);
        }
        if (sealed && !AFTER.contains(what)) {
            return no("File đã tạo rồi. Bấm Làm file khác để làm tiếp.");
        }
        if (job.state.equals("run") || review() != null && review().f.busy()) {
            return no("Đang tạo file, đợi một lát");
        }
        if (b.containsKey("in") && desk.tab() != null && !words(b, "in").equals(List.of(desk.tab().sheet(), String.valueOf(desk.tab().nth()), desk.tab().sheet().isEmpty() ? desk.tab().name() : ""))) {
            return no("Bảng vừa sang sheet khác nên chưa làm gì. Làm lại trên sheet đang thấy.");
        }
        String sheet = desk.tab() == null ? "" : desk.tab().sheet();
        ExportSpec.Sheet s = draft.spec().sheet(sheet);
        switch (what) {
            case "undo" -> draft.undo();
            case "redo" -> draft.redo();
            case "cells" -> {
                return cells(b);
            }
            case "clear", "original", "look" -> {
                return area(what, b);
            }
            case "drop" -> {
                List<String> l = words(b, "rows").stream().map(WebSheet::key).filter(k -> !k.isEmpty()).distinct().toList();
                boolean out = Json.bool(b, "out", true);
                draft.edit(e -> out ? e.drop(l) : e.back(l));
            }
            case "add" -> {
                return add(sheet, b);
            }
            case "move" -> {
                return move(sheet, b);
            }
            case "order" -> {
                List<String> l = words(b, "rows").stream().map(WebSheet::key).filter(k -> !k.isEmpty()).distinct().toList();
                if (s == null) {
                    return no("Sheet này không đổi thứ tự được");
                }
                draft.edit(e -> e.order(sheet, l));
            }
            case "usual-order" -> draft.edit(e -> e.order(sheet, null));
            case "account" -> {
                List<String> all = desk.data() == null ? List.of() : desk.data().letters(), had = draft.spec().letters();
                String one = Json.str(b, "letter", "");
                boolean on = Json.bool(b, "on", true);
                List<String> l = all.stream().filter(x -> x.equals(one) ? on : had.isEmpty() || had.contains(x)).toList();
                if (l.isEmpty()) {
                    return no("Cần ít nhất một tài khoản");
                }
                draft.look(x -> x.letters(l.size() == all.size() ? List.of() : l));
            }
            case "tab" -> desk.show(desk.tabs().stream().filter(t -> t.sheet().equals(Json.str(b, "sheet", "")) && t.nth() == (int) Json.num(b, "nth", 0)
                    && (!t.sheet().isEmpty() || t.name().equals(Json.str(b, "name", "")))).findFirst().orElse(null));
            case "col", "col-move", "col-width", "col-name", "col-text", "col-add", "col-del", "freeze" -> {
                return s == null ? no("Sheet này không có cột để sửa") : column(what, s, b);
            }
            case "sheet" -> {
                return sheet(b);
            }
            case "lang" -> draft.look(x -> x.lang(Json.str(b, "lang", "vi").equals("en") ? "en" : "vi"));
            case "pictures" -> draft.look(x -> x.pictures(ProjectWorkbook.Pictures.valueOf(Json.str(b, "mode", x.pictures().name())), (int) Json.num(b, "px", x.px())));
            case "picture" -> draft.edit(e -> e.picture(Json.str(b, "q", ""), Json.str(b, "name", ""), Json.bool(b, "on", true)));
            case "caption" -> draft.edit(e -> e.caption(Json.str(b, "q", ""), Json.str(b, "name", ""), Json.str(b, "text", "")));
            case PICTURE -> {
                return look(b);
            }
            case "allow" -> draft.edit(e -> e.allow(words(b, "marks"), true));
            case "stale" -> stale(b);
            case "note" -> ReviewPane.strips(ui, files, desk, s, () -> { }).stream().filter(n -> n.text().equals(Json.str(b, "text", "")) && n.run() != null).findFirst().ifPresent(n -> n.run().run());
            case "reset" -> draft.set(files.begins(draft.spec()));
            case "reread" -> {
                List<String> l = chosen ? only : ui.exportPage.about(design);
                if (l == null) {
                    return notYet(READING);
                }
                only = l;
                read();
                publish();                                                 // the page says at once that it is being read
            }
            case "cover" -> {
                return cover(b);
            }
            case "save-as" -> {
                return saveAs(Json.str(b, "name", ""));
            }
            case "export" -> {
                return export();
            }
            case "open" -> {
                int n = (int) Json.num(b, "n", 0);
                if (n < 0 || n >= job.files.size()) {
                    return no("Chưa có file nào");
                }
                Ui.open(ui, job.files.get(n));
            }
            case "again" -> {
                return again();
            }
            default -> {
                return null;
            }
        }
        return done("");
    }

    /** The rows by their code, for a table that is there. */
    private SheetCells table(Map<String, Integer> at) {
        ExportDesk.Seen seen = desk.seen();
        if (seen == null || !seen.tab().same(desk.tab()) || seen.look() == null) {
            return null;
        }
        SheetCells c = new SheetCells(seen.table(), seen.look(), seen.shape().spec().labels(), draft.edits());
        for (int r = 0; r < seen.look().keys().size(); r++) {
            at.putIfAbsent(c.key(r), r);
        }
        at.remove("");
        return c.open() ? c : null;
    }

    private static final String WAIT = "Bảng đang dựng lại, thử lại sau giây lát", READING = "Đang đọc các lần gửi khách, thử lại sau giây lát";

    /** The page asks once more by itself. */
    private static Map<String, Object> notYet(String why) {
        Map<String, Object> m = no(why);
        m.put("wait", true);
        return m;
    }

    /** {@code cells}: row, column, words, and what the page showed there; {@code add} so many new rows, called "+0", "+1" in {@code cells}. */
    private Map<String, Object> cells(Map<String, Object> b) {
        Map<String, Integer> at = new HashMap<>();
        SheetCells t = table(at);
        List<Object> in = Json.list(b, "cells");
        int more = (int) Json.num(b, "add", 0);
        if (t == null) {
            return notYet(WAIT);
        }
        if (in.size() > CELLS || more > CELLS) {
            return no("Nhiều quá, mỗi lần dán được " + CELLS + " ô");
        }
        ExportEdits e = draft.edits();
        String sheet = desk.tab().sheet();
        List<String> fresh = new ArrayList<>();
        for (int i = 0; i < more; i++) {
            String n = e.nextRow();
            fresh.add(ExportEdits.ADDED + (Integer.parseInt(n.substring(ExportEdits.ADDED.length())) + i));
        }
        e = e.addAll(sheet, fresh);
        Set<String> out = e.dropped(), live = e.addedIds();
        List<ExportEdits.Change> l = new ArrayList<>();
        List<Object> kept = new ArrayList<>();
        int left = 0, cut = 0;
        for (Object o : in) {
            if (!(o instanceof List<?> x) || x.size() < 3) {
                continue;
            }
            String row = String.valueOf(x.get(0)), k = key(row), col = String.valueOf(x.get(1)), now = ExportEdits.fits(String.valueOf(x.get(2)));
            cut += now.length() == ExportEdits.LONGEST && String.valueOf(x.get(2)).length() > now.length() ? 1 : 0;
            int c = t.table().cols().indexOf(col);
            if (c < 0 || t.table().hidden().contains(c) || !ExportRunner.canChange(col)) {
                left++;
            } else if (row.startsWith("+")) {
                int n = Integer.parseInt(row.substring(1));
                if (n < fresh.size()) {
                    l.add(new ExportEdits.Change(fresh.get(n), t.in(col), "", now));
                }
            } else if (!at.containsKey(k) || out.contains(k) || k.startsWith(ExportEdits.ADDED) && !live.contains(k)) {
                left++;
            } else {
                String says = t.says(at.get(k), c);
                if (x.size() > 3 && x.get(3) != null && !says.equals(x.get(3)) && !says.equals(now)) {
                    kept.add(List.of(row, col, says, now));                 // changed in Burp since the page showed it
                } else {
                    l.add(t.change(at.get(k), c, now));
                }
            }
        }
        ExportEdits all = e.cells(l);
        draft.edit(was -> all);
        Map<String, Object> m = done(kept.isEmpty() ? "" : kept.size() + " ô vừa được sửa trong Burp nên giữ nguyên");
        m.put("done", l.size());
        m.put("left", left);
        m.put("cut", cut);
        m.put("kept", kept);
        m.put("added", fresh);
        return m;
    }

    /** All cells where these rows and columns meet. */
    private Map<String, Object> area(String what, Map<String, Object> b) {
        Map<String, Integer> at = new HashMap<>();
        SheetCells t = table(at);
        if (t == null) {
            return notYet(WAIT);
        }
        Set<String> out = draft.edits().dropped();
        List<Integer> cols = words(b, "cols").stream().map(c -> t.table().cols().indexOf(c)).filter(c -> c >= 0 && !t.table().hidden().contains(c)).toList();
        List<String> spots = new ArrayList<>(), looks = new ArrayList<>();
        List<ExportEdits.Change> l = new ArrayList<>();
        for (String r : words(b, "rows")) {
            String k = key(r);
            Integer row = k.isEmpty() || out.contains(k) ? null : at.get(k);
            if (row == null) {
                continue;
            }
            for (int c : cols) {
                String col = t.table().cols().get(c);
                looks.add(ExportEdits.at(k, col));
                if (ExportRunner.canChange(col)) {
                    if (what.equals("clear")) {
                        l.add(t.change(row, c, ""));
                    }
                    spots.addAll(t.at(row, c));
                }
            }
        }
        if (looks.size() > CELLS) {
            return no("Nhiều quá, mỗi lần làm được " + CELLS + " ô");
        }
        switch (what) {
            case "clear" -> draft.edit(e -> e.cells(l));
            case "original" -> draft.edit(e -> e.without(spots).look(looks, x -> Xlsx.Look.NONE));
            default -> draft.edit(e -> e.look(looks, x -> new Xlsx.Look(b.containsKey("tone") ? TONES.getOrDefault(Json.str(b, "tone", ""), x.tone()) : x.tone(),
                    b.containsKey("bold") ? (Boolean) Json.bool(b, "bold", false) : x.bold(), b.containsKey("wrap") ? (Boolean) Json.bool(b, "wrap", false) : x.wrap())));
        }
        Map<String, Object> m = done("");
        m.put("done", looks.size());
        return m;
    }

    private Map<String, Object> add(String sheet, Map<String, Object> b) {
        Map<String, Integer> at = new HashMap<>();
        SheetCells t = table(at);
        if (t == null) {
            return notYet(WAIT);
        }
        int n = Math.clamp((int) Json.num(b, "n", 1), 1, 1000);
        String behind = key(Json.str(b, "after", "")), before = key(Json.str(b, "before", ""));
        List<String> order = new ArrayList<>(t.look().keys()), fresh = new ArrayList<>();
        int first = Integer.parseInt(draft.edits().nextRow().substring(ExportEdits.ADDED.length()));
        for (int i = 0; i < n; i++) {
            fresh.add(ExportEdits.ADDED + (first + i));
        }
        int to = at.containsKey(before) ? order.indexOf(before) : at.containsKey(behind) ? order.indexOf(behind) + 1 : order.size();
        boolean last = to == order.size();
        order.addAll(to, fresh);
        draft.edit(e -> last ? e.addAll(sheet, fresh) : e.addAll(sheet, fresh).order(sheet, order));
        Map<String, Object> m = done("");
        m.put("added", fresh);
        return m;
    }

    /** The rows go before another one, "" = to the end. */
    private Map<String, Object> move(String sheet, Map<String, Object> b) {
        Map<String, Integer> at = new HashMap<>();
        SheetCells t = table(at);
        if (t == null) {
            return notYet(WAIT);
        }
        Set<String> moving = new LinkedHashSet<>(words(b, "rows").stream().map(WebSheet::key).filter(at::containsKey).toList());
        String before = key(Json.str(b, "before", ""));
        List<String> all = t.look().keys(), now = new ArrayList<>(all);
        if (moving.contains(before) || moving.isEmpty()) {
            return done("");
        }
        now.removeAll(moving);
        now.addAll(at.containsKey(before) ? now.indexOf(before) : now.size(), moving);
        if (!now.equals(all)) {
            draft.edit(e -> e.order(sheet, now));
        }
        return done("");
    }

    // ------------------------------------------------------------------ columns and sheets
    /** {@code c} or, for more than one at once, {@code cs}. */
    private Map<String, Object> column(String what, ExportSpec.Sheet s, Map<String, Object> b) {
        ExportSpec sp = draft.spec();
        String sheet = s.id();
        List<String> ids = (b.containsKey("cs") ? words(b, "cs") : List.of(Json.str(b, "c", ""))).stream().map(SheetCells::group).distinct().toList();
        if (ids.isEmpty() || !what.equals("col-add") && ids.stream().anyMatch(i -> !i.isEmpty() && !sp.all(s).contains(i))) {
            return no("Cột này không còn trong sheet");
        }
        String id = ids.get(0);
        ExportSpec.Col c = col(s, id);
        boolean en = sp.labels() == Labels.EN;
        String name = Json.str(b, "name", "").strip();
        switch (what) {
            case "col" -> {
                boolean on = Json.bool(b, "on", true);
                List<String> own = ids.stream().filter(i -> sp.client() && Columns.internal(i)).toList();
                if (on && !own.isEmpty() && !Json.bool(b, "sure", false)) {
                    Map<String, Object> m = no("Cho khách thấy cột " + col(s, own.get(0)).called(sp.labels()) + "?");
                    m.put("ask", "Cột này là của nội bộ. Nếu xuất, khách đọc được mọi chữ trong cột.");
                    m.put("yes", "Cho khách thấy");
                    return m;
                }
                if (!on && sp.shown(s).stream().allMatch(k -> ids.contains(k.id()))) {
                    return no("Sheet cần ít nhất một cột. Không cần sheet này thì ẩn cả sheet.");
                }
                draft.look(x -> x.sheet(sheet, k -> each(k, ids, i -> col(k, i).on(on).sure(on && own.contains(i)))));
            }
            case "col-move" -> {
                String before = SheetCells.group(Json.str(b, "before", ""));
                if (ids.contains(before)) {
                    return done("");
                }
                draft.look(x -> {
                    ExportSpec y = x;
                    for (String i : ids) {
                        y = y.move(sheet, i, before.isEmpty() ? null : before);
                    }
                    return y;
                });
            }
            case "col-width" -> {
                int w = (int) Math.round(Json.num(b, "w", 0));
                draft.look(x -> x.sheet(sheet, k -> each(k, ids, i -> col(k, i).width(w <= 0 ? 0 : Math.clamp(w, 2, 255)))));
            }
            case "col-name", "col-text" -> {
                if (id.equals(Columns.ACCOUNTS) && b.containsKey("name")) {
                    return no("Tên cột này là tên tài khoản, đổi ở trang Dự án trong Burp");
                }
                if (c.added() && name.isEmpty() && b.containsKey("name")) {
                    return no("Đặt tên cho cột trước đã");
                }
                String n = !c.added() && name.equals(ExportSpec.Col.of(id, true).called(sp.labels())) ? "" : name;
                ExportSpec.Col named = !b.containsKey("name") ? c : c.named(en ? c.vi() : n, en ? n : c.en());
                ExportSpec.Col now = b.containsKey("text") ? named.holds(Json.str(b, "text", ""), sp.client() && Json.bool(b, "open", c.open())) : named;
                draft.look(x -> x.sheet(sheet, k -> k.col(now)));
            }
            case "col-add" -> {
                if (name.isEmpty()) {
                    return no("Đặt tên cho cột trước đã");
                }
                String fresh = draft.addColumn(sheet, en ? "" : name, en ? name : "", Json.str(b, "text", ""), sp.client() && Json.bool(b, "open", false), id.isEmpty() ? null : id,
                        SheetCells.group(Json.str(b, "before", "")));
                Map<String, Object> m = done("");
                m.put("added", List.of(fresh));
                return m;
            }
            case "col-del" -> {
                if (!c.added()) {
                    return no("Chỉ xóa được cột bạn tự thêm");
                }
                draft.removeColumn(sheet, id);
            }
            default -> draft.look(x -> x.sheet(sheet, k -> k.frozen(id.isEmpty() ? null : id)));
        }
        return done("");
    }

    private static ExportSpec.Col col(ExportSpec.Sheet s, String id) {
        return s.col(id) == null ? ExportSpec.Col.of(id, false) : s.col(id);
    }

    private static ExportSpec.Sheet each(ExportSpec.Sheet s, List<String> ids, java.util.function.Function<String, ExportSpec.Col> now) {
        ExportSpec.Sheet x = s;
        for (String i : ids) {
            x = x.col(now.apply(i));
        }
        return x;
    }

    private Map<String, Object> sheet(Map<String, Object> b) {
        String id = Json.str(b, "sheet", "");
        ExportSpec sp = draft.spec();
        ExportSpec.Sheet s = sp.sheet(id);
        if (s == null) {
            return no("Sheet này JCrawl tự thêm, không đổi được");
        }
        if (b.containsKey("name")) {
            String n = Json.str(b, "name", "").strip();
            boolean en = sp.labels() == Labels.EN;
            if (!n.equals(s.called(sp.labels()))) {
                draft.look(x -> x.sheet(id, k -> k.named(en ? k.vi() : n, en ? n : k.en())));
            }
        }
        if (b.containsKey("on")) {
            boolean on = Json.bool(b, "on", true);
            if (!on && sp.sheets().stream().noneMatch(k -> k.on() && !k.id().equals(id))) {
                return no("File cần ít nhất một sheet");
            }
            draft.look(x -> x.sheet(id, k -> k.on(on)));
        }
        if (b.containsKey("before")) {
            List<ExportSpec.Sheet> l = new ArrayList<>(sp.sheets());
            l.remove(s);
            int to = l.stream().map(ExportSpec.Sheet::id).toList().indexOf(Json.str(b, "before", ""));
            l.add(to < 0 ? l.size() : to, s);
            draft.look(x -> x.sheets(l));
        }
        return done("");
    }

    /** The project changed a cell after the user did: whose words stay. */
    private void stale(Map<String, Object> b) {
        String in = ExportRunner.in(draft.spec().labels(), Json.str(b, "c", "")), row = key(Json.str(b, "r", ""));
        ExportRunner.Stale o = desk.made() == null ? null : desk.made().stale().stream().filter(x -> x.row().equals(row) && x.col().equals(in)).findFirst().orElse(null);
        if (o != null) {
            draft.edit(e -> Json.bool(b, "mine", true) ? e.cell(o.row(), o.col(), o.now(), o.mine()) : e.without(o.row(), o.col()));
        }
    }

    // ------------------------------------------------------------------ the file
    /** The whole file is looked through for them: what came of it is said later. */
    private Map<String, Object> cover(Map<String, Object> b) {
        ExportDraft.State s = draft.state();
        ExportRunner.Made m = desk.made();
        ProjectData d = desk.data();
        if (m == null || d == null || covering) {
            return notYet(WAIT);
        }
        Set<String> marks = new LinkedHashSet<>(Json.bool(b, "all", false) ? m.secrets().stream().map(f -> f.hit().mark()).toList() : words(b, "marks"));
        ExportRunner.Extra x = desk.extra();
        covering = true;
        publish();
        ui.background("export-cover", () -> {
            try {
                return ExportRunner.cover(d, s.spec(), s.edits(), x, marks);
            } catch (RuntimeException | OutOfMemoryError e) {
                return "Không che được: " + DialogFrame.message(e);
            }
        }, r -> {
            covering = false;
            if (closed()) {
                return;
            }
            if (!(r instanceof ExportEdits now)) {
                say(false, String.valueOf(r));
            } else if (draft.state() != s) {
                say(false, "File vừa thay đổi, che lại lần nữa");
            } else if (draft.edit(e -> now)) {
                say(true, "Đã che trong file, dữ liệu dự án còn nguyên");
            } else {
                say(false, "Các chỗ này nằm ở tên cột, tên sheet hoặc trang JCrawl tự dựng nên không che được. Bỏ sheet đó, đổi tên cột, hoặc để nguyên nếu bạn đã xem.");
            }
        });
        return done("");
    }

    private void say(boolean ok, String text) {
        said = new Said(said.nr + 1, ok, text);
        publish();
    }

    private Map<String, Object> saveAs(String name) {
        if (name.isBlank()) {
            return no("Đặt tên cho mẫu trước đã");
        }
        String was = draft.spec().id();
        files.saveAs(draft, new ExportFiles.Asks() {
            @Override
            public int ask(String title, String body, String... options) {
                return -1;
            }

            @Override
            public String name(String question, String now) {
                return name;
            }
        });
        Map<String, Object> m = draft.spec().id().equals(was) ? no("Chưa lưu được mẫu mới") : done("Đã lưu mẫu " + draft.spec().name());
        m.put("id", draft.spec().id());
        return m;
    }

    private Map<String, Object> export() {
        String no = !wrong.isEmpty() ? wrong : ReviewPane.why(desk);
        if (!no.isEmpty()) {
            return no(no);
        }
        ExportDraft.State s = draft.state();
        ProjectData d = desk.data();
        ExportRunner.Extra x = desk.extra();
        if (!files.here() || d == null) {
            return no("Dự án này không còn mở trong Burp");
        }
        if (s.spec().client() && !chosen && ui.exportPage.about(design) == null) {
            return notYet(READING);
        }
        if (others()) {
            newer = true;
            publish();
            return no("Các câu gửi khách vừa thay đổi. Bấm Lấy số liệu mới rồi xuất.");
        }
        ProjectService ps = ui.project;
        var store = ps.store();
        ReviewDialog open = review();
        if (open != null) {
            open.hold(true);
        }
        ExportFiles.Target to = ui.exportPage.form.kept(design);
        job = new Job("run", "Đang tạo file", List.of());
        publish();
        ui.background("export-web", () -> ExportFiles.tryWrite(ps, store, s, d, x, to), r -> {
            if (open != null) {
                open.hold(false);
            }
            if (r instanceof ExportFiles.Done ok) {
                files.made(s, ok);
            } else {
                job = new Job("no", String.valueOf(r), List.of());
            }
            publish();
        });
        return done("");
    }

    /** The window in Burp that shows the same draft, null = there is none. */
    private ReviewDialog review() {
        ReviewDialog r = ui.exportPage.review;
        return r != null && r.desk.draft == draft ? r : null;
    }

    /** There is a file of it now, made here or in Burp. */
    void made(ExportFiles.Done r) {
        job = new Job("done", r.locked() ? "STT đã khóa để số trong file không đổi" : "", r.out().files());
        sealed = draft.spec().client();
        publish();
    }

    /** One more file: with the numbers of now, and for the client with what has not gone yet. */
    private Map<String, Object> again() {
        List<String> l = ui.exportPage.about(draft.spec().id());
        if (l == null) {
            return notYet(READING);
        }
        only = l;
        chosen = false;
        sealed = false;
        job = Job.NONE;
        read();
        publish();
        return done("");
    }

    /** Only what was just made here. */
    WebFile file(int n) {
        return n < 0 || n >= job.files.size() || !Files.isRegularFile(job.files.get(n)) ? null : new WebFile(job.files.get(n).getFileName().toString(), XLSX, null, job.files.get(n));
    }

    ProjectData.QaRef question(String q) {
        return asked().get(q);
    }

    // ------------------------------------------------------------------ how a picture goes to the client
    static final String PICTURE = "pic-look";

    /** Null = as it is, or this is a file of the team: that one has the picture of the project. */
    PictureLook look(String question, String picture) {
        return looks().get(PictureLook.key(question, picture));
    }

    /** The picture is opened to be drawn on: what is on it already and the words under it in the file. */
    Map<String, Object> lookSaid(String question, String name) {
        ProjectData.QaRef a = question(question);
        QaItem.QaImage i = a == null ? null : a.item().imgs().stream().filter(x -> x.name().equals(name)).findFirst().orElse(null);
        if (i == null) {
            return Map.of("no", "Ảnh này không còn trong câu hỏi");
        }
        PictureLook l = look(question, name);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("look", l == null || l == PictureLook.UNREADABLE ? null : l.toMap());
        m.put("sign", l == null ? "" : l.sign());
        m.put("words", draft.edits().captions().getOrDefault(PictureLook.key(question, name), Text.nz(i.title())));
        return m;
    }

    /** {@code was} is what the page began with: somebody else may have covered something meanwhile. */
    private Map<String, Object> look(Map<String, Object> b) {
        String q = Json.str(b, "q", ""), name = Json.str(b, "name", "");
        ProjectData.QaRef a = question(q);
        if (!draft.spec().client()) {
            return no("File nội bộ dùng ảnh gốc, chỉ ảnh gửi khách mới sửa được");
        }
        if (a == null || a.item().imgs().stream().noneMatch(i -> i.name().equals(name))) {
            return no("Ảnh này không còn trong câu hỏi");
        }
        PictureLook is = look(q, name), now;
        if (!Json.str(b, "was", "").equals(is == null ? "" : is.sign())) {
            return no("Ảnh này vừa được sửa ở chỗ khác. Đóng lại rồi mở lần nữa để thấy bản mới.");
        }
        try {
            now = b.get("look") == null ? null : PictureLook.of(Json.obj(b, "look"));
        } catch (IllegalArgumentException e) {
            return no("Không đọc được phần sửa của ảnh này nên chưa lưu");
        }
        boolean none = now == null || now.none();
        if (none ? is != null : !now.equals(is)) {
            String me = ui.project.me();
            Integer n = themythofcrawl.project.Questions.numbers(desk.data()).get(q);
            String of = n == null || n == 0 ? "một câu hỏi" : "câu " + n;
            ui.project.edit(List.of(new SyncRecord(PictureLook.id(q, name), SyncRecord.PICTURE, me, "", none ? Map.of() : now.toMap(), System.currentTimeMillis(), me, none, 0L)),
                    none ? "Dùng lại ảnh gốc của " + of + " cho file gửi khách" : "Sửa ảnh gửi khách của " + of);
            note();                                          // the page waits for the table that shows it
        }
        publish();
        Map<String, Object> m = done("");
        m.put("look", none ? "" : now.sign());
        return m;
    }
}
