package themythofcrawl.export;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.excel.Xlsx.CellTone;
import themythofcrawl.excel.Xlsx.StyledCell;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.ProjectWorkbook.Table;
import themythofcrawl.project.SheetDef;

/**
 * V_16.18: the file of a design and the changes made in it by hand. What the user looks at before exporting and what is written come from here
 * alike, so there is nothing in the file that was not to be seen. Not for the EDT.
 */
public final class ExportRunner implements ProjectWorkbook.Design {
    /**
     * What the project itself does not know.
     *
     * @param only the questions this file is about, empty = all
     * @param link to a picture in the shared folder of the team, null = there is none
     * @param here V_16.20: what is open on this computer
     * @param last V_16.20: what the files before said, null = nothing is known of them
     */
    public record Extra(List<Map<String, Object>> log, BiFunction<ProjectData.QaRef, String, byte[]> remoteImage, BiFunction<ProjectData.QaRef, String, String> link, Set<String> only, Given.Source here,
                        LastExports last) {
        public static final Extra NONE = new Extra(List.of(), null, null, Set.of());

        public Extra {
            here = here == null ? Given.Source.NONE : here;
        }

        public Extra(List<Map<String, Object>> log, BiFunction<ProjectData.QaRef, String, byte[]> remoteImage, BiFunction<ProjectData.QaRef, String, String> link, Set<String> only) {
            this(log, remoteImage, link, only, null, null);
        }

        public Extra only(java.util.Collection<String> questions) {
            return new Extra(log, remoteImage, link, new LinkedHashSet<>(questions), here, last);
        }

        public Extra here(Given.Source s) {
            return new Extra(log, remoteImage, link, only, s, last);
        }

        public Extra last(LastExports l) {
            return new Extra(log, remoteImage, link, only, here, l);
        }
    }

    /** A cell the user changed and the project changed after that: {@code now} is what the project says, {@code mine} what the user wrote. */
    public record Stale(String row, String col, String was, String now, String mine) {
    }

    /** @param stops the file cannot be made as long as it is so */
    public record Problem(String text, boolean stops) {
    }

    /** Something that looks like a secret, and where it was first seen. */
    public record Found(String sheet, String row, String col, String heading, SecretScan.Hit hit) {
    }

    /** How much a sheet has. */
    public record Size(String sheet, String name, int rows, int cols, int pictures) {
    }

    /**
     * @param bytes about how large the file will be
     * @param news  V_16.20: how much is not as in the last file, null = nothing is known of the files before
     * @param said  what {@link LastExports} keeps of it
     */
    public record Made(List<Table> tables, List<Size> sizes, int dropped, int edited, int added, List<Found> secrets, List<Stale> stale, List<Problem> problems, long bytes, Map<String, byte[]> beside,
                       ExportNews.Sum news, List<LastExports.Said> said) {
        public boolean stopped() {
            return problems.stream().anyMatch(Problem::stops);
        }

        public Size size(String sheet) {
            return sizes.stream().filter(s -> s.sheet().equals(sheet)).findFirst().orElse(null);
        }
    }

    /**
     * One sheet with everything the user can still change: rows that are left out are there too.
     *
     * @param keys   the code of each row, "" = nothing can be done to it
     * @param before {@link ExportEdits#at} to what a changed cell says in the project
     * @param last   V_16.20: {@link ExportEdits#at} to what a cell said in the last file, where that is something else
     */
    public record Look(Table table, List<String> keys, Map<String, String> before, Map<String, String> last) {
    }

    private final ExportSpec spec;
    private final ExportEdits edits;
    private final Labels words;
    /** Rows that are left out are kept, to be looked at. */
    private final boolean all;
    private final Map<String, String> before = new HashMap<>();
    private final Map<String, Stale> stale = new LinkedHashMap<>();
    private final Set<String> applied = new LinkedHashSet<>();
    /** The sheet a table was made for, by the name it has in the file. */
    private final Map<String, String> madeFor = new LinkedHashMap<>();
    /** The codes of the rows of a table, by its name: a line of the log is known by what it said before it was changed. */
    private final Map<String, List<String>> codes = new HashMap<>();

    private ExportRunner(ExportSpec spec, ExportEdits edits, boolean all) {
        this.spec = spec;
        this.edits = edits;
        this.all = all;
        words = spec.labels();
    }

    // ------------------------------------------------------------------ the file
    /** @param real with the pictures themselves; without them it is as quick as it can be and says how large it will be */
    public static Made make(ProjectData d, ExportSpec spec, ExportEdits edits, Extra x, boolean real) {
        ExportRunner r = new ExportRunner(spec, edits, false);
        ProjectData shown = r.data(d);
        List<Table> tables = ProjectWorkbook.tables(shown, r.defs(null), r.options(d, x, real));
        List<Size> sizes = r.sizes(shown, tables, x);
        long about = r.about(shown, tables, x);
        List<Problem> problems = r.problems(tables);
        List<Found> secrets = r.secrets(tables);
        int added = (int) edits.added().stream().filter(a -> spec.sheet(a.sheet()) != null && spec.sheet(a.sheet()).on()).count();
        Set<String> rows = new LinkedHashSet<>();
        d.visibleRows().forEach(k -> rows.add(k.id));
        d.allQa().stream().filter(q -> x.only().isEmpty() || x.only().contains(q.item().id())).forEach(q -> rows.add(q.item().id()));
        int dropped = (int) edits.dropped().stream().filter(k -> rows.contains(k) || k.startsWith(LINE)).count();
        return new Made(tables, sizes, dropped, r.applied.size(), added, secrets, List.copyOf(r.stale.values()), problems, about, r.beside, r.sum(x), r.said);
    }

    private ExportNews.Sum sum(Extra x) {
        if (news != null || x.last() == null) {
            return news == null ? null : news.sum();
        }
        List<Long> l = x.last().list(spec);
        return new ExportNews.Sum(false, x.last().which(spec, l), 0, 0, 0, 0, l);
    }

    /** One sheet to look at and to change, null = there is no such sheet in the file. */
    public static Look look(ProjectData d, ExportSpec spec, ExportEdits edits, Extra x, String sheet) {
        return look(d, spec, edits, x, sheet, 0);
    }

    /** @param nth a sheet for every account is several in the file: which of them, 0 = the first */
    public static Look look(ProjectData d, ExportSpec spec, ExportEdits edits, Extra x, String sheet, int nth) {
        ExportSpec.Sheet s = spec.sheet(sheet);
        if (s == null) {
            return null;
        }
        ExportRunner r = new ExportRunner(spec, edits, s.type().group != SheetDef.Type.Group.FILE);
        // what is made of the rows has only those that are in the file; the rows themselves are all to be seen
        Set<String> gone = switch (s.type()) {
            case QA, INFO -> Set.of();
            case OVERVIEW, QA_DETAIL, CONTENTS, NEWS -> edits.dropped();
            default -> {
                Set<String> asked = new LinkedHashSet<>();
                d.allQa().forEach(q -> asked.add(q.item().id()));
                asked.retainAll(edits.dropped());
                yield asked;
            }
        };
        ProjectData shown = r.data(d, gone);
        List<Table> t = ProjectWorkbook.tables(shown, r.defs(s), r.options(d, x, false));
        List<Table> of = t.stream().filter(k -> s.id().equals(r.madeFor.get(k.name()))).toList();
        if (of.isEmpty()) {
            return null;
        }
        Table one = of.get(Math.clamp(nth, 0, of.size() - 1));
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < one.rows().size(); i++) {
            keys.add(r.row(one, i));
        }
        return new Look(one, keys, r.before, r.news == null ? Map.of() : r.news.were(one.name()));
    }

    /**
     * The same changes with these secrets covered wherever they stand in the file, in cells that can be changed. What stands in the project stays.
     *
     * @param marks {@link SecretScan.Hit#mark}
     */
    public static ExportEdits cover(ProjectData d, ExportSpec spec, ExportEdits edits, Extra x, Set<String> marks) {
        ExportRunner r = new ExportRunner(spec, edits, false);
        ProjectData shown = r.data(d);
        ExportEdits[] e = {edits};
        for (Table t : ProjectWorkbook.tables(shown, r.defs(null), r.options(d, x, false))) {
            for (int i = 0; i < t.rows().size() && !t.cols().isEmpty(); i++) {
                for (int c = 0; c < Math.min(t.cols().size(), t.rows().get(i).size()); c++) {
                    if (!t.hidden().contains(c) && canChange(t.cols().get(c))) {
                        r.cover(e, r.row(t, i), t.cols().get(c), text(t.rows().get(i).get(c)), marks);
                    }
                }
            }
        }
        for (ProjectData.QaRef q : shown.allQa()) {          // a question that has no table of its own in this file
            if ((spec.letters().isEmpty() || spec.letters().contains(q.letter())) && (x.only().isEmpty() || x.only().contains(q.item().id()))) {
                boolean en = r.words == Labels.EN && !q.item().english().isEmpty();
                r.cover(e, q.item().id(), Columns.Q_QUESTION, en ? q.item().english() : q.item().question(), marks);
                r.cover(e, q.item().id(), Columns.Q_ANSWER, q.item().answer(), marks);
            }
        }
        return e[0];
    }

    private void cover(ExportEdits[] e, String row, String col, String says, Set<String> marks) {
        StringBuilder now = new StringBuilder(says);
        List<SecretScan.Hit> hits = SecretScan.of(says);
        for (int i = hits.size() - 1; i >= 0; i--) {
            if (marks.contains(hits.get(i).mark())) {
                now.replace(hits.get(i).from(), hits.get(i).to(), words.t("cell.covered"));
            }
        }
        if (!row.isEmpty() && !now.toString().equals(says)) {
            String in = in(words, col);
            e[0] = e[0].cell(row, in, row.startsWith(ExportEdits.ADDED) ? "" : before.getOrDefault(ExportEdits.at(row, in), before.getOrDefault(ExportEdits.at(row, col), says)), now.toString());
        }
    }

    private ProjectWorkbook.Options options(ProjectData d, Extra x, boolean real) {
        here = x.here();
        project = d;
        some = !x.only().isEmpty();
        if (spec.news()) {
            List<Long> l = x.last() == null ? List.of() : x.last().list(spec);
            long since = x.last() == null ? 0 : x.last().which(spec, l);
            Map<String, List<String>> once = d.withoutList();
            news = new ExportNews(x.last() == null ? null : x.last().read(spec, since), since, l, k -> once.getOrDefault(k, List.of()));
        }
        boolean with = spec.pictures() == ProjectWorkbook.Pictures.IN_ROW || spec.pictures() == ProjectWorkbook.Pictures.OWN_SHEET;
        quick = !real;
        return new ProjectWorkbook.Options(spec.letters(), "", with, spec.px(), spec.client(), x.log(), x.remoteImage(), d.config().name,
                spec.pictures() == ProjectWorkbook.Pictures.LINK ? (q, name) -> link(q, name, x) : null, x.only(), words, this);
    }

    /** V_16.20: the folder beside the file for pictures the file only links to, when the team has no shared folder. */
    public static final String BESIDE = "anh-hoi-dap";

    /** Pictures that go into that folder, by their place from the file on. */
    private final Map<String, byte[]> beside = new LinkedHashMap<>();

    /** Where a picture is: in the shared folder of the team, else beside the file; "" = it is nowhere. */
    private String link(ProjectData.QaRef q, String name, Extra x) {
        String at = x.link() == null ? null : x.link().apply(q, name);
        if (at != null && !at.isEmpty()) {
            return at;
        }
        String f = BESIDE + "/" + themythofcrawl.project.ProjectStore.safe(q.item().id() + "_" + name).replaceAll("\\s+", "_");
        if (!quick && !beside.containsKey(f)) {
            byte[] b = q.images() == null ? null : q.images().image(name);
            b = b == null && x.remoteImage() != null ? x.remoteImage().apply(q, name) : b;
            if (b == null || b.length == 0) {
                return "";
            }
            beside.put(f, b);
        }
        return quick && size(q, name) == 0 && x.remoteImage() == null ? "" : f;
    }

    /** A sheet that shows numbers of another one brings that one along. */
    private List<SheetDef> defs(ExportSpec.Sheet one) {
        List<SheetDef> l = new ArrayList<>();
        SheetDef.Type counts = one == null ? null : one.type() == SheetDef.Type.OVERVIEW ? SheetDef.Type.SUMMARY : one.type() == SheetDef.Type.R_OVER ? SheetDef.Type.R_LIST : null;
        boolean all = one == null || one.type().group == SheetDef.Type.Group.FILE;                    // what is said about the file needs the whole of it
        for (ExportSpec.Sheet s : spec.sheets()) {
            SheetDef def = s.def(words);
            boolean on = all && s.on() || one != null && s.id().equals(one.id()) || s.type() == counts && s.on();
            l.add(def.with(def.name(), def.type(), def.account(), def.filter(), "", on));
        }
        return l;
    }

    private ProjectData data(ProjectData d) {
        return data(d, edits.dropped());
    }

    /** The changes of the questions themselves go in before anything is made of them: one question stands in several sheets. */
    private ProjectData data(ProjectData d, Set<String> without) {
        boolean en = words == Labels.EN;
        return d.shown(without, it -> {
            QaItem.Edit e = null;
            boolean only = en && it.english().isEmpty();
            // without a translation the question stands there as it was asked, with what was changed in it
            ExportEdits.Cell plain = !en || only && edits.cell(it.id(), in(words, Columns.Q_QUESTION)) == null ? taken(it.id(), Columns.Q_QUESTION, it.question()) : null;
            ExportEdits.Cell english = en ? taken(it.id(), in(words, Columns.Q_QUESTION), only ? it.question() : it.english()) : null;
            ExportEdits.Cell answer = take(it.id(), Columns.Q_ANSWER, it.answer());
            if (plain != null) {
                e = it.edit().question(plain.now());
            }
            if (english != null) {
                e = (e == null ? it.edit() : e).english(english.now());
            }
            if (answer != null) {
                e = (e == null ? it.edit() : e).answerText(answer.now());
            }
            if (it.imgs().stream().anyMatch(i -> edits.hidden().contains(it.id() + "/" + i.name()) || edits.captions().containsKey(it.id() + "/" + i.name()))) {
                e = (e == null ? it.edit() : e).images(it.imgs().stream().filter(i -> !edits.hidden().contains(it.id() + "/" + i.name())).map(i -> {
                    String c = edits.captions().get(it.id() + "/" + i.name());
                    return c == null ? i : new QaItem.QaImage(i.name(), i.role(), i.step(), c, i.desc(), i.remoteId());
                }).toList());
            }
            return e == null ? it : e.done();
        });
    }

    /** The name a change of this column has in {@link ExportEdits}, in a file of this language: what is another text in the other one is changed there on its own. */
    public static String in(Labels l, String col) {
        return l == Labels.EN && Columns.spoken(col) ? col + "@en" : col;
    }

    private ExportEdits.Cell take(String row, String col, String now) {
        String in = in(words, col);
        // a row the user wrote is there in the words it was written in until it is written in the others
        return taken(row, row.startsWith(ExportEdits.ADDED) && edits.cell(row, in) == null ? col : in, now);
    }

    /** The change of a cell; notes that it is in the file, and when the project says something else than when it was made. */
    private ExportEdits.Cell taken(String row, String col, String now) {
        ExportEdits.Cell c = edits.cell(row, col);
        if (c != null) {
            String at = ExportEdits.at(row, col);
            applied.add(at);
            before.put(at, now);
            if (!c.was().equals(now) && !c.now().equals(now)) {
                stale.put(at, new Stale(row, col, c.was(), now, c.now()));
            }
        }
        return c;
    }

    // ------------------------------------------------------------------ one table
    private static final String LINE = "dong-";

    private String row(Table t, int i) {
        List<String> l = codes.get(t.name());
        return t.cols().isEmpty() ? "" : l != null && l.size() == t.rows().size() ? l.get(i) : code(t, i);
    }

    /** The code of a row; a line of the log has none and is known by what it says. */
    private String code(Table t, int row) {
        if (t.cols().get(0).equals(Columns.KEY)) {
            return t.key(row);
        }
        List<String> own = given.get(t.name());
        if (own != null && !own.get(row).isEmpty()) {
            return own.get(row);
        }
        StringBuilder x = new StringBuilder();
        t.rows().get(row).forEach(c -> x.append(text(c)).append('\t'));
        return LINE + Integer.toHexString(x.toString().hashCode());
    }

    /** What a cell says. */
    public static String text(Object cell) {
        return switch (cell) {
            case null -> "";
            case StyledCell s -> text(s.value());
            case Xlsx.Link l -> l.text();
            case Xlsx.Formula f -> text(f.cached());
            case Double n when n == Math.rint(n) && Math.abs(n) < 1e15 -> String.valueOf(n.longValue());
            default -> String.valueOf(cell);
        };
    }

    private record Out(int from, String id, ExportSpec.Col col, String heading) {
    }

    private record Line(String key, List<Object> cells, int from) {
    }

    @Override
    public Table shape(SheetDef def, Table t) {
        ExportSpec.Sheet s = spec.sheet(def.id());
        madeFor.put(t.name(), def.id());
        if (s == null || t.cols().isEmpty()) {
            return t;
        }
        List<Out> outs = outs(s, t);
        List<Line> lines = new ArrayList<>();
        for (int r = 0; r < t.rows().size(); r++) {
            String key = code(t, r);
            if (all || !edits.dropped().contains(key)) {
                lines.add(new Line(key, line(t, r, key, outs), r));
            }
        }
        for (ExportEdits.Row a : edits.added()) {
            if (a.sheet().equals(s.id())) {
                List<Object> cells = new ArrayList<>();
                for (Out o : outs) {
                    ExportEdits.Cell c = o.id.equals(Columns.KEY) ? null : take(a.id(), o.id, "");
                    cells.add(o.id.equals(Columns.KEY) ? a.id() : looks(a.id(), o.id, StyledCell.of(c == null ? o.col == null ? "" : o.col.text() : c.now(), typed(o) ? CellTone.ANSWER : CellTone.WRAP)));
                }
                lines.add(new Line(a.id(), cells, -1));
            }
        }
        List<Line> in = ExportEdits.arranged(lines, Line::key, edits.order().get(s.id()), edits.dropped());
        codes.put(t.name(), in.stream().map(Line::key).toList());
        Map<Integer, Integer> rowAt = new HashMap<>();
        for (int i = 0; i < in.size(); i++) {
            rowAt.put(in.get(i).from, i);
        }
        Map<Integer, Integer> colAt = new HashMap<>();
        Set<Integer> hidden = new LinkedHashSet<>();
        int[] widths = new int[outs.size()];
        for (int i = 0; i < outs.size(); i++) {
            Out o = outs.get(i);
            if (o.from >= 0) {
                colAt.put(o.from, i);
                if (t.hidden().contains(o.from)) {
                    hidden.add(i);
                }
            }
            widths[i] = o.col != null && o.col.width() > 0 ? o.col.width() : o.from >= 0 && o.from < t.widths().length ? t.widths()[o.from] : 24;
        }
        List<Xlsx.Picture> pics = new ArrayList<>();
        for (Xlsx.Picture p : t.pictures()) {
            if (rowAt.containsKey(p.row()) && colAt.containsKey(p.col())) {
                pics.add(new Xlsx.Picture(rowAt.get(p.row()), colAt.get(p.col()), p.data(), p.ext(), p.widthPx(), p.heightPx(), p.offsetYPx(), p.inCell()));
            }
        }
        Map<Integer, Integer> heights = new LinkedHashMap<>();
        t.heights().forEach((r, h) -> {
            if (rowAt.containsKey(r)) {
                heights.put(rowAt.get(r), h);
            }
        });
        Map<Integer, String> editable = new LinkedHashMap<>();
        t.editable().forEach((c, what) -> {
            if (colAt.containsKey(c)) {
                editable.put(colAt.get(c), what);
            }
        });
        List<Xlsx.Choice> choices = t.choices().stream().filter(c -> colAt.containsKey(c.col())).map(c -> new Xlsx.Choice(colAt.get(c.col()), c.values())).toList();
        Table now = new Table(t.name(), t.type(), outs.stream().map(Out::heading).toList(), in.stream().map(Line::cells).toList(), widths, hidden, pics, t.chart(), t.headerRow(), heights, editable,
                outs.stream().map(Out::id).toList(), t.locked(), choices, frozen(s, outs));
        if (!ExportNews.compared(t.type())) {
            return now;
        }
        String of = t.type() == SheetDef.Type.ACCOUNT ? def.id() + "/" + t.cols().stream().filter(c -> c.startsWith(Columns.ACC_PREFIX)).findFirst().orElse(t.name()) : def.id();
        List<String> keys = codes.get(t.name());
        said.add(new LastExports.Said(of, now, keys));
        return news == null ? now : news.look(of, now, keys, some && (t.type() == SheetDef.Type.QA || t.type() == SheetDef.Type.INFO));
    }

    /** The hidden columns JCrawl needs come first, then what the user picked. No two have the same heading: that is how a file that comes back is read. */
    private List<Out> outs(ExportSpec.Sheet s, Table t) {
        List<Out> l = new ArrayList<>();
        Set<String> taken = new LinkedHashSet<>();
        for (int i = 0; i < t.cols().size(); i++) {
            if (t.hidden().contains(i)) {
                l.add(new Out(i, t.cols().get(i), null, t.header().get(i)));
                taken.add(Labels.plain(t.header().get(i)));
            }
        }
        for (ExportSpec.Col c : spec.shown(s)) {
            if (c.added()) {
                l.add(new Out(-1, c.id(), c, heading(taken, c.called(words).isEmpty() ? "..." : c.called(words))));
                continue;
            }
            List<Integer> at = new ArrayList<>();
            for (int i = 0; i < t.cols().size(); i++) {
                String id = t.cols().get(i);
                if (Columns.covers(c.id(), id)) {
                    at.add(i);
                }
            }
            for (int i : at) {
                String own = c.id().equals(Columns.ACCOUNTS) || c.id().equals(Columns.BY_ROLE) ? "" : c.own(words);
                l.add(new Out(i, t.cols().get(i), c, heading(taken, own.isEmpty() ? t.header().get(i) : at.size() == 1 ? own : own + " " + (at.indexOf(i) + 1))));
            }
        }
        return l;
    }

    /** How many of the columns stay at the left; one at least is there to be scrolled. */
    private static int frozen(ExportSpec.Sheet s, List<Out> outs) {
        List<String> ids = s.cols().stream().map(ExportSpec.Col::id).toList();
        int n = (int) outs.stream().filter(o -> o.col != null && ids.indexOf(o.col.id()) < s.frozen()).count();
        return Math.min(n, Math.max(0, (int) outs.stream().filter(o -> o.col != null).count() - 1));
    }

    private static String heading(Set<String> taken, String h) {
        String n = h;
        for (int i = 2; !taken.add(Labels.plain(n).isEmpty() ? n : Labels.plain(n)); i++) {
            n = h + " " + i;
        }
        return n;
    }

    /** The client may type here. */
    private boolean typed(Out o) {
        return spec.client() && (o.col != null && o.col.added() ? o.col.open() : ANSWERS.contains(o.id));
    }

    private static final Set<String> ANSWERS = Set.of(Columns.Q_ANSWER, Columns.Q_STATE, Columns.Q_ANSWERED_BY, Columns.Q_ANSWERED_AT);
    /** Changed in the question itself, see {@link #data}. */
    private static final Set<String> OF_QUESTION = Set.of(Columns.Q_QUESTION, Columns.Q_ANSWER);

    private List<Object> line(Table t, int row, String key, List<Out> outs) {
        List<Object> cells = new ArrayList<>(), was = t.rows().get(row);
        boolean results = false;
        for (Out o : outs) {
            if (o.from < 0) {
                ExportEdits.Cell c = take(key, o.id, o.col.text());
                cells.add(looks(key, o.id, StyledCell.of(c == null ? o.col.text() : c.now(), typed(o) ? CellTone.ANSWER : CellTone.WRAP)));
                continue;
            }
            Object v = o.from < was.size() ? was.get(o.from) : "";
            if (!t.hidden().contains(o.from) && canChange(o.id) && !OF_QUESTION.contains(o.id)) {
                ExportEdits.Cell c = take(key, o.id, text(v));
                if (c != null) {
                    v = said(v, c.now());
                    results |= o.id.startsWith(Columns.ACC_PREFIX);
                }
            }
            cells.add(t.hidden().contains(o.from) ? v : looks(key, o.id, v));
        }
        int n = t.cols().indexOf(ProjectWorkbook.REACHED_N);
        if (results && n >= 0) {                 // the overview counts it
            int done = 0;
            for (int i = 0; i < t.cols().size(); i++) {
                if (t.cols().get(i).startsWith(Columns.ACC_PREFIX)) {
                    ExportEdits.Cell c = edits.cell(key, t.cols().get(i));
                    done += (c == null ? text(was.get(i)) : c.now()).regionMatches(true, 0, "Done", 0, 4) ? 1 : 0;
                }
            }
            for (int i = 0; i < outs.size(); i++) {
                if (outs.get(i).from == n) {
                    cells.set(i, looks(key, outs.get(i).id, done));
                }
            }
        }
        return cells;
    }

    /** The cell with the colour and the letters the user gave it. */
    private Object looks(String row, String col, Object cell) {
        Xlsx.Look l = edits.looks().get(ExportEdits.at(row, col));
        if (l == null) {
            return cell;
        }
        applied.add(ExportEdits.at(row, in(words, col)));
        return (cell instanceof StyledCell s ? s : StyledCell.of(cell, CellTone.DEFAULT)).with(l);
    }

    /** Pictures and links are not words. */
    public static boolean canChange(String col) {
        return !col.equals(Columns.KEY) && !col.equals(Columns.Q_IMAGES) && !col.startsWith(Columns.Q_IMG) && !col.equals(ProjectWorkbook.IN_LIST) && !col.equals(ProjectWorkbook.REACHED_N);
    }

    /** The same look with other words; a number stays one, so that Excel can go on counting and sorting. */
    private static Object said(Object cell, String now) {
        if (cell instanceof StyledCell s) {
            return StyledCell.of(said(s.value(), now), s.tone() == CellTone.OTHER_LANGUAGE ? CellTone.WRAP : s.tone()).with(s.look());
        }
        if (cell instanceof Number && now.matches("-?\\d{1,9}")) {
            return Integer.valueOf(now);
        }
        return now;
    }

    @Override
    public String name(SheetDef def) {
        return def.name();
    }

    @Override
    public ProjectWorkbook.Pictures pictures() {
        return spec.pictures();
    }

    @Override
    public boolean plain() {
        return spec.client();
    }

    private boolean quick;

    @Override
    public boolean quick() {
        return quick;
    }

    // ------------------------------------------------------------------ V_16.20: what is open here, and what is said about the file
    private ExportNews news;
    private final List<LastExports.Said> said = new ArrayList<>();
    /** The file is about some of the questions only. */
    private boolean some;
    private Given.Source here = Given.Source.NONE;
    private ProjectData project;
    /** The codes of the rows of a sheet that was given, by its name; "" = none. */
    private final Map<String, List<String>> given = new HashMap<>();

    @Override
    public Table given(SheetDef def, String name, List<Table> made) {
        Given g = def.type() == SheetDef.Type.PEOPLE ? ProjectSheets.people(project) : def.type().group == SheetDef.Type.Group.DAY ? ofDay(def.type()) : here.of(def.type(), words);
        return g == null ? null : table(def, name, g, made);
    }

    private DaySheets day;

    private Given ofDay(SheetDef.Type t) {
        if (day == null && here.day() != null) {
            day = new DaySheets(project, here.day(), spec.letters(), words);
        }
        return day == null ? null : day.of(t);
    }

    private Table table(SheetDef def, String name, Given g, List<Table> made) {
        List<String> heads = new ArrayList<>();
        for (int i = 0; i < g.cols().size(); i++) {
            String id = g.cols().get(i);
            heads.add(g.heads().get(i).isEmpty() ? words.t("col." + id) : g.heads().get(i).startsWith("@") ? words.t(g.heads().get(i).substring(1)) : g.heads().get(i));
        }
        List<List<Object>> rows = new ArrayList<>(g.rows().size());
        for (List<Object> r : g.rows()) {
            List<Object> l = new ArrayList<>(r.size());
            for (int i = 0; i < r.size(); i++) {
                Object v = r.get(i);
                if (v instanceof Given.Say || g.cols().isEmpty() || Columns.spoken(g.cols().get(i)) && !Columns.mixed(g.cols().get(i))) {
                    v = Given.said(v, words::say);
                }
                l.add(v instanceof Given.Count c ? counted(c, made) : v);
            }
            rows.add(l);
        }
        given.put(name, g.keys());
        return new Table(name, def.type(), g.cols().isEmpty() ? g.heads().stream().map(words::say).toList() : heads, rows, g.widths().clone(), Set.of(), List.of(), null, true, Map.of(), Map.of(), g.cols());
    }

    private static Object counted(Given.Count c, List<Table> made) {
        Table t = made.stream().filter(m -> m.type() == c.in()).findFirst().orElse(null);
        List<Integer> at = new ArrayList<>();
        for (int i = 0; t != null && i < c.tests().size(); i += 2) {
            at.add(t.cols().indexOf(c.tests().get(i)));
        }
        if (t == null || at.contains(-1)) {
            return c.now();
        }
        StringBuilder x = new StringBuilder();
        List<java.util.function.Predicate<Object>> is = new ArrayList<>();
        for (int i = 0; i < at.size(); i++) {
            String col = col(at.get(i)), want = c.tests().get(2 * i + 1);
            x.append(i == 0 ? "" : ",").append(ProjectWorkbook.q(t.name())).append('!').append(col).append("2:").append(col).append(t.rows().size() + 1);
            if (want.equals(Given.Count.ANY)) {
                is.add(v -> !text(v).isEmpty());
            } else if (want.isEmpty()) {
                is.add(v -> text(v).isEmpty());
            } else {
                x.append(",\"").append(want.replace("\"", "\"\"")).append('"');
                is.add(v -> meets(v, want));
            }
        }
        int n = 0;
        for (List<Object> r : t.rows()) {
            boolean yes = true;
            for (int i = 0; i < at.size() && yes; i++) {
                yes = is.get(i).test(at.get(i) < r.size() ? r.get(at.get(i)) : "");
            }
            n += yes ? 1 : 0;
        }
        String f = c.tests().get(1).equals(Given.Count.ANY) ? "COUNTA" : c.tests().get(1).isEmpty() ? "COUNTBLANK" : at.size() == 1 ? "COUNTIF" : "COUNTIFS";
        return Xlsx.Formula.of(f + "(" + x + ")", n);
    }

    /** As Excel counts: "&gt;=200" of numbers only, a word whatever its case. */
    private static boolean meets(Object v, String want) {
        if (want.startsWith(">=") || want.startsWith("<")) {
            Object n = v instanceof StyledCell s ? s.value() : v;
            double to = Double.parseDouble(want.replaceFirst("^[<>=]+", ""));
            return n instanceof Number k && (want.startsWith("<") ? k.doubleValue() < to : k.doubleValue() >= to);
        }
        return text(v).equalsIgnoreCase(want);
    }

    static String col(int i) {
        return i < 26 ? String.valueOf((char) ('A' + i)) : col(i / 26 - 1) + (char) ('A' + i % 26);
    }

    @Override
    public Table about(SheetDef def, String name, List<Table> all) {
        if (def.type() == SheetDef.Type.CONTENTS) {
            return contents(name, all);
        }
        Given g = news == null ? null : news.given(all, words);
        return g == null ? null : table(def, name, g, all);
    }

    /** Which sheets there are, how much is in them, and a way into each. */
    private Table contents(String name, List<Table> all) {
        List<List<Object>> rows = new ArrayList<>();
        Map<Integer, Integer> heights = new LinkedHashMap<>();
        rows.add(List.of(StyledCell.of(project.config().name, CellTone.TITLE)));
        heights.put(0, 28);
        rows.add(List.of(StyledCell.of(words.t("contents.made"), CellTone.BOLD), java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))));
        rows.add(List.of(StyledCell.of(words.t("contents.design"), CellTone.BOLD), words.say(spec.name())));
        rows.add(List.of(StyledCell.of(words.t("contents.lang"), CellTone.BOLD), words.name));
        if (news != null && news.sum().since() > 0) {
            rows.add(List.of(StyledCell.of(words.t("contents.since"), CellTone.BOLD), LastExports.day(news.sum().since())));
        }
        rows.add(List.of());
        List<Object> head = new ArrayList<>();
        for (String h : List.of("contents.sheet", "contents.rows", "contents.holds")) {
            head.add(StyledCell.of(words.t(h), CellTone.HEADER));
        }
        rows.add(head);
        for (Table t : all) {
            ExportSpec.Sheet s = spec.sheet(madeFor.getOrDefault(t.name(), ""));
            String holds = s == null ? words.t("sheet.images") : words.t("holds." + s.type().name());
            rows.add(java.util.Arrays.asList(new Xlsx.Link(t.name(), ProjectWorkbook.q(t.name()) + "!A1"), t.cols().isEmpty() ? null : (Object) t.rows().size(), StyledCell.of(holds, CellTone.WRAP)));
        }
        return new Table(name, SheetDef.Type.CONTENTS, List.of(), rows, new int[] {38, 14, 80}, Set.of(), List.of(), null, false, heights, Map.of(), List.of());
    }

    // ------------------------------------------------------------------ what to know before it is written
    private static int visible(Table t) {
        return t.cols().isEmpty() ? t.rows().stream().mapToInt(List::size).max().orElse(0) : t.cols().size() - t.hidden().size();
    }

    private List<Size> sizes(ProjectData d, List<Table> tables, Extra x) {
        List<Size> l = new ArrayList<>();
        for (Table t : tables) {
            boolean asked = t.type() == SheetDef.Type.QA || t.type() == SheetDef.Type.INFO, with = asked && t.cols().stream().anyMatch(c -> c.equals(Columns.Q_IMAGES) || c.startsWith(Columns.Q_IMG));
            int pics = 0;
            if (with) {
                Set<String> in = new LinkedHashSet<>();
                for (int r = 0; r < t.rows().size(); r++) {
                    in.add(t.key(r));
                }
                pics = d.allQa().stream().filter(q -> in.contains(q.item().id())).mapToInt(q -> q.item().imgs().size()).sum();
            }
            l.add(new Size(madeFor.getOrDefault(t.name(), ""), t.name(), t.rows().size(), visible(t), pics));
        }
        return l;
    }

    /** Pictures nobody has any more. */
    private int lost;

    private long about(ProjectData d, List<Table> tables, Extra x) {
        long words = 0;
        for (Table t : tables) {
            for (List<Object> r : t.rows()) {
                for (Object c : r) {
                    words += 12 + text(c).length();
                }
            }
        }
        long pics = 0;
        lost = 0;
        if (spec.pictures() == ProjectWorkbook.Pictures.IN_ROW || spec.pictures() == ProjectWorkbook.Pictures.OWN_SHEET) {
            List<String> letters = spec.letters().isEmpty() ? d.letters() : spec.letters();
            if (tables.stream().anyMatch(t -> t.type() == SheetDef.Type.QA || t.type() == SheetDef.Type.QA_DETAIL || t.type() == SheetDef.Type.INFO)) {
                for (ProjectData.QaRef q : d.allQa()) {
                    if (letters.contains(q.letter()) && (x.only().isEmpty() || x.only().contains(q.item().id()))) {
                        for (QaItem.QaImage i : q.item().imgs()) {
                            int n = size(q, i.name());
                            pics += n;
                            lost += n == 0 && x.remoteImage() == null ? 1 : 0;
                        }
                    }
                }
            }
        }
        return 7_000 + 900L * tables.size() + words / 5 + pics;
    }

    /** Pictures do not change: read once to know how large they are. */
    private static final Map<String, Integer> PICTURE_SIZES = new java.util.concurrent.ConcurrentHashMap<>();

    /** 0 = it is not there. */
    private static int size(ProjectData.QaRef q, String name) {
        Integer n = PICTURE_SIZES.computeIfAbsent(q.item().id() + "/" + name, k -> {
            byte[] b = q.images() == null ? null : q.images().image(name);
            return b == null || b.length == 0 ? null : b.length;
        });
        return n == null ? 0 : n;
    }

    private List<Problem> problems(List<Table> tables) {
        List<Problem> l = new ArrayList<>();
        if (spec.sheets().stream().noneMatch(ExportSpec.Sheet::on)) {
            l.add(new Problem("Chưa chọn sheet nào", true));
        }
        List<String> none = new ArrayList<>();
        for (ExportSpec.Sheet s : spec.sheets()) {
            if (!s.on()) {
                continue;
            }
            if (!Columns.of(s.type()).isEmpty() && spec.shown(s).isEmpty()) {
                l.add(new Problem("Sheet " + s.called(words) + " không có cột nào được xuất hiện", true));
            }
            if (spec.client() && s.type() == SheetDef.Type.QA && spec.shown(s).stream().noneMatch(c -> c.id().equals(Columns.Q_ANSWER))) {
                l.add(new Problem("Sheet " + s.called(words) + " không có cột \"" + words.t("col.Q_ANSWER") + "\", khách không có chỗ ghi", false));
            }
            if (spec.client() && s.type().teamOnly()) {
                l.add(new Problem("Sheet " + s.called(words) + " là của nội bộ nên không vào file gửi khách", false));
            }
            if (s.type() == SheetDef.Type.NEWS && news != null && news.sum().since() == 0) {
                l.add(new Problem("Chưa có lần xuất trước để so, file này là mốc cho lần sau", false));
                continue;
            }
            if (!s.type().shared() && !madeFor.containsValue(s.id()) && !(spec.client() && s.type().teamOnly())) {
                if (day == null || s.type().group != SheetDef.Type.Group.DAY || tables.isEmpty()) {              // a day without questions is nothing to warn of
                    none.add(s.called(words));
                }
                continue;
            }
            String own = s.called(words);
            boolean named = s.type() != SheetDef.Type.ACCOUNT || !s.account().isEmpty() && !s.account().equals("*");
            String is = madeFor.entrySet().stream().filter(e -> e.getValue().equals(s.id())).map(Map.Entry::getKey).findFirst().orElse(own);
            if (named && !is.equals(own)) {
                l.add(new Problem("Tên sheet \"" + own + "\" bị trùng, quá dài hoặc có ký tự Excel không cho, trong file sẽ là \"" + is + "\"", false));
            }
        }
        if (!none.isEmpty()) {
            l.add(new Problem((none.size() == 1 ? "Sheet " + none.get(0) + " chưa có số liệu nên không có trong file"
                    : none.size() + " sheet chưa có số liệu nên không có trong file: " + String.join(", ", none)), tables.isEmpty()));
        }
        if (lost > 0) {
            l.add(new Problem(lost + " ảnh không còn trong dự án, trong file chỗ đó chỉ có chữ", false));
        }
        long left = tables.stream().flatMap(t -> t.rows().stream()).flatMap(List::stream).filter(c -> c instanceof Xlsx.StyledCell x && x.tone() == Xlsx.CellTone.OTHER_LANGUAGE)
                .map(ExportRunner::text).distinct().count();
        if (left > 0) {
            l.add(new Problem(left + " câu hỏi chưa có bản tiếng Anh, trong file giữ chữ tiếng Việt và tô màu nhắc", false));
        }
        if (spec.client() && !stale.isEmpty()) {
            l.add(new Problem(stale.size() + " ô bạn đã sửa có chữ gốc vừa đổi, chọn bản nào thì mới xuất được", true));
        } else if (!stale.isEmpty()) {
            l.add(new Problem(stale.size() + " ô bạn đã sửa có chữ gốc vừa đổi, file đang ghi chữ của bạn", false));
        }
        return l;
    }

    private List<Found> secrets(List<Table> tables) {
        Map<String, Found> l = new LinkedHashMap<>();
        Map<String, List<SecretScan.Hit>> known = new HashMap<>();       // "GET", "Chưa gọi", a branch: the same words in thousands of cells
        for (Table t : tables) {
            for (String h : t.header()) {
                SecretScan.of(h).stream().filter(x -> !edits.allowed().contains(x.mark())).forEach(x -> l.putIfAbsent(x.mark(), new Found(t.name(), "", "", h, x)));
            }
            for (int r = 0; r < t.rows().size(); r++) {
                List<Object> row = t.rows().get(r);
                for (int c = 0; c < row.size(); c++) {
                    String s = text(row.get(c));
                    if (s.length() < 4) {
                        continue;
                    }
                    for (SecretScan.Hit x : known.computeIfAbsent(s, SecretScan::of)) {
                        if (!edits.allowed().contains(x.mark())) {
                            boolean table = !t.cols().isEmpty();
                            l.putIfAbsent(x.mark(), new Found(t.name(), table ? row(t, r) : "", table ? t.cols().get(c) : "", table ? t.header().get(c) : "", x));
                        }
                    }
                }
            }
        }
        return List.copyOf(l.values());
    }

    /** Sheet to heading to what the column is, to read the file when it comes back. */
    public static Map<String, Object> heads(List<Table> tables) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Table t : tables) {
            Map<String, Object> of = new LinkedHashMap<>();
            for (int i = 0; i < t.cols().size(); i++) {
                of.put(t.header().get(i), t.cols().get(i));
            }
            if (!of.isEmpty()) {
                m.put(t.name(), of);
            }
        }
        return m;
    }
}
