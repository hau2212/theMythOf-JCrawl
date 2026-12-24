package themythofcrawl.project;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToIntFunction;

import themythofcrawl.core.Text;
import themythofcrawl.excel.ListCheck;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.project.ProjectData.Row;

/** V_16.17: the one table of the APIs of a project: what is shown, in which groups, and how many there are of each kind. No Swing. */
public final class ApiList {
    public enum View {
        PROGRESS("Tiến độ"), FILE("So với file"), ACCESS("Phân quyền");

        public final String label;

        View(String label) {
            this.label = label;
        }
    }

    public enum By {
        BRANCH("Nhánh"), FILE("Thứ tự trong file"), WHO("Người làm"), NONE("Không nhóm");

        public final String label;

        By(String label) {
            this.label = label;
        }
    }

    public static final String ALL = "all";
    public static final String NEVER = "never";
    public static final String LOOK = "bac";
    public static final String ASKED = "qa";
    public static final String OUTSIDE = "only";
    public static final String WRONG = "wrong";
    public static final String DIFF = "diff";
    public static final String DENIED = "blocked";
    /** The rows left out of the list on purpose. */
    public static final String EXCLUDED = "excluded";

    /**
     * What is asked for.
     *
     * @param chip one of the chips of the view
     * @param more one more condition of {@link ProjectData#matches}, "" = none
     * @param sort a column of {@link Columns}, "" = as the list goes
     */
    public record Ask(View view, String chip, String more, String text, By by, String sort, boolean down) {
        public static final Ask START = new Ask(View.PROGRESS, ALL, "", "", By.BRANCH, "", false);

        public Ask view(View v) {
            return new Ask(v, chips(v).contains(chip) ? chip : ALL, more, text, by, sort, down);
        }

        public Ask chip(String c) {
            return new Ask(view, c.equals(chip) ? ALL : c, more, text, by, sort, down);
        }

        public Ask more(String m) {
            return new Ask(view, chip, m, text, by, sort, down);
        }

        public Ask text(String t) {
            return new Ask(view, chip, more, t, by, sort, down);
        }

        public Ask by(By b) {
            return new Ask(view, chip, more, text, b, sort, down);
        }

        /** The first click sorts up, the second down, the third as the list goes. */
        public Ask sorted(String col) {
            boolean same = col.equals(sort);
            return new Ask(view, chip, more, text, by, same && down ? "" : col, same && !down);
        }

        /** Everything again, in this view. */
        public Ask open() {
            return new Ask(view, ALL, "", "", by, sort, down);
        }

        public boolean filtered() {
            return !chip.equals(ALL) || !more.isEmpty() || !Text.blank(text);
        }
    }

    /** The number is what is shown when this one is on. */
    public record Chip(String id, String label, int count) {
    }

    /** @param branch the whole branch, "" = this group is not a branch; {@code look}: how many of them need a look */
    public record Group(String key, String title, String branch, List<Row> rows, int look) {
    }

    public record Shown(List<Chip> chips, List<Group> groups, int rows) {
        public List<Row> all() {
            List<Row> out = new ArrayList<>();
            groups.forEach(g -> out.addAll(g.rows()));
            return out;
        }
    }

    private static final String GROUP_NEVER = "?chua-gap", GROUP_NOBODY = "?chua-giao";

    private final ProjectData data;
    private final CoverageStats stats;
    private final Map<Integer, List<ListCheck.Problem>> wrong;
    private final Map<Row, String> words = new java.util.IdentityHashMap<>();
    private final Map<Row, Integer> place = new java.util.IdentityHashMap<>();
    private final Map<String, Integer> branches = new HashMap<>();
    private final ToIntFunction<Row> met;
    private final String root;

    /**
     * @param tree the branches in the order of the tree
     * @param met  how many times a row was met, to sort by it
     */
    public ApiList(ProjectData d, Collection<String> tree, ToIntFunction<Row> met) {
        data = d;
        this.met = met;
        stats = CoverageStats.of(d);
        wrong = ListCheck.of(d.list());
        for (String b : tree) {
            branches.putIfAbsent(b, branches.size());
        }
        String top = null;
        for (Row r : d.rows()) {
            place.put(r, place.size());
            words.put(r, Text.fold(String.join("\n", r.stt, r.method, r.path, r.branch, r.note, r.name, r.who, r.host)));
            if (!r.branch.isEmpty() && !CoverageStats.never(r)) {
                int i = r.branch.indexOf(SEP);
                String t = i < 0 ? "" : r.branch.substring(0, i + SEP.length());
                top = top == null || top.equals(t) ? t : "";
            }
        }
        root = top == null ? "" : top;
    }

    private static final String SEP = " > ";

    public ProjectData data() {
        return data;
    }

    public CoverageStats stats() {
        return stats;
    }

    /** What is wrong with this row of the file. */
    public List<ListCheck.Problem> wrong(Row r) {
        return r.source == ProjectData.Source.STANDARD ? wrong.getOrDefault(Integer.parseInt(r.id.substring(1)), List.of()) : List.of();
    }

    public int wrongRows() {
        return wrong.size();
    }

    static List<String> chips(View v) {
        return switch (v) {
            case PROGRESS -> List.of(ALL, NEVER, LOOK, ASKED, OUTSIDE);
            case FILE -> List.of(ALL, WRONG, NEVER, OUTSIDE);
            case ACCESS -> List.of(ALL, LOOK, DIFF, DENIED);
        };
    }

    private String label(View v, String chip) {
        return switch (chip) {
            case NEVER -> v == View.FILE ? "Chưa gặp" : "Chưa gọi";
            case LOOK -> "Cần xem";
            case ASKED -> "Có câu hỏi";
            case OUTSIDE -> data.hasList() ? "Ngoài file" : "Ngoài danh sách";
            case WRONG -> "Dòng sai";
            case DIFF -> "Khác nhau";
            case DENIED -> "Bị chặn";
            default -> "Tất cả";
        };
    }

    private boolean is(Row r, String chip) {
        return switch (chip) {
            case ALL -> true;
            case NEVER -> CoverageStats.never(r);
            case LOOK -> !r.bac.isEmpty();
            case ASKED -> CoverageStats.asked(r);
            case OUTSIDE -> !r.source.inList();
            case WRONG -> !wrong(r).isEmpty();
            // not the ones nobody called: there is nothing to compare
            case DIFF -> r.reached() > 0 && r.reached() < data.accounts().size();
            case DENIED -> r.cells.values().stream().anyMatch(c -> c.status == AccStatus.DENIED);
            default -> throw new IllegalArgumentException(chip);
        };
    }

    public Shown show(Ask a) {
        String[] want = Text.fold(a.text()).split(" ");
        List<Row> rows = new ArrayList<>();
        for (Row r : data.rows()) {
            String w = words.get(r);
            boolean ok = data.matches(r, a.more());
            for (int i = 0; ok && i < want.length; i++) {
                ok = w.contains(want[i]);
            }
            if (ok) {
                rows.add(r);
            }
        }
        List<Chip> chips = new ArrayList<>();
        for (String id : chips(a.view())) {
            int n = 0;
            for (Row r : rows) {
                n += is(r, id) ? 1 : 0;
            }
            if (n > 0 || id.equals(ALL) || id.equals(a.chip())) {
                chips.add(new Chip(id, label(a.view(), id), n));
            }
        }
        rows.removeIf(r -> !is(r, a.chip()));
        return new Shown(chips, group(rows, a), rows.size());
    }

    private List<Group> group(List<Row> rows, Ask a) {
        Map<String, List<Row>> by = new LinkedHashMap<>();
        for (Row r : rows) {
            by.computeIfAbsent(switch (a.by()) {
                case BRANCH -> CoverageStats.never(r) ? GROUP_NEVER : r.branch;
                case WHO -> who(r).isEmpty() ? GROUP_NOBODY : who(r);
                default -> "";
            }, k -> new ArrayList<>()).add(r);
        }
        Comparator<Row> order = Comparator.comparingInt(place::get);
        if (a.by() == By.NONE) {
            order = Comparator.comparingInt((Row r) -> r.found == 0 ? Integer.MAX_VALUE : r.found).thenComparing(order);
        }
        if (a.view() == View.FILE) {     // what is wrong in the file goes first
            order = Comparator.comparing((Row r) -> wrong(r).isEmpty()).thenComparing(order);
        }
        if (!a.sort().isEmpty()) {
            order = column(a.sort(), a.down()).thenComparing(order);
        }
        List<Group> out = new ArrayList<>();
        for (Map.Entry<String, List<Row>> e : by.entrySet()) {
            List<Row> l = e.getValue();
            l.sort(order);
            String k = e.getKey();
            boolean branch = a.by() == By.BRANCH && !k.equals(GROUP_NEVER);
            String title = k.equals(GROUP_NEVER) ? "Chưa gặp trên web" : k.equals(GROUP_NOBODY) ? "Chưa có người làm" : branch ? shortBranch(k) : k;
            out.add(new Group(k, title, branch ? k : "", l, (int) l.stream().filter(r -> !r.bac.isEmpty()).count()));
        }
        Comparator<Group> first = Comparator.comparing((Group g) -> g.key().startsWith("?"));
        out.sort(a.by() == By.WHO ? first.thenComparing(Group::title, String.CASE_INSENSITIVE_ORDER)
                : first.thenComparingInt(g -> branches.getOrDefault(g.branch(), Integer.MAX_VALUE)));
        return out;
    }

    /** The person it was given to, else who worked on it last. */
    public static String who(Row r) {
        return r.who.isEmpty() ? r.tester() : r.who;
    }

    /** Without the top branch when all of them are in it. */
    public String shortBranch(String branch) {
        return branch.isEmpty() ? "Chưa xếp nhánh" : !root.isEmpty() && branch.startsWith(root) ? branch.substring(root.length()) : branch;
    }

    private Comparator<Row> column(String col, boolean down) {
        Comparator<Row> c = known(col, met);
        if (c != null) {
            return down ? c.reversed() : c;
        }
        Map<Row, String> text = new java.util.IdentityHashMap<>();
        for (Row r : data.rows()) {
            Object v = ProjectWorkbook.value(data, r, col, data.letters());
            text.put(r, Text.fold(v instanceof Xlsx.StyledCell s ? s.value() : v));
        }
        Comparator<String> up = Comparator.naturalOrder();
        return Comparator.comparing((Row r) -> text.get(r).isEmpty()).thenComparing(text::get, down ? up.reversed() : up);    // the empty ones last
    }

    private static Comparator<Row> known(String col, ToIntFunction<Row> met) {
        if (col.startsWith(Columns.ACC_PREFIX)) {
            String l = col.substring(Columns.ACC_PREFIX.length());
            return Comparator.comparing((Row r) -> r.cell(l).status);
        }
        return switch (col) {
            case Columns.STT -> Comparator.comparingInt((Row r) -> r.stt.startsWith("+") ? 1 : 0).thenComparing(r -> r.stt, ApiList::numbers);
            case Columns.FOUND -> Comparator.comparingInt(r -> r.found);
            case Columns.METHOD -> Comparator.comparing(r -> r.method);
            case Columns.PATH -> Comparator.comparing((Row r) -> r.path, String.CASE_INSENSITIVE_ORDER);
            case Columns.QA -> Comparator.comparingInt((Row r) -> -r.qa.size());
            case Columns.BUGS -> Comparator.comparingInt((Row r) -> -r.cells.values().stream().mapToInt(c -> c.bugs.size()).sum());
            case Columns.REACHED -> Comparator.comparingInt((Row r) -> -r.reached());
            case Columns.TESTED_AT -> Comparator.comparingLong((Row r) -> -r.testedAt());
            case MET -> Comparator.comparingInt((Row r) -> -met.applyAsInt(r));
            default -> null;
        };
    }

    /** How many times it was met: only on the screen, not a column of the files. */
    public static final String MET = "MET";

    /** "2" before "10", "2a" after "2". */
    static int numbers(String a, String b) {
        String x = a.replaceAll("\\D.*", ""), y = b.replaceAll("\\D.*", "");
        if (!x.isEmpty() && !y.isEmpty() && x.length() < 18 && y.length() < 18) {
            int c = Long.compare(Long.parseLong(x), Long.parseLong(y));
            if (c != 0) {
                return c;
            }
        } else if (x.isEmpty() != y.isEmpty()) {
            return x.isEmpty() ? 1 : -1;
        }
        return a.toLowerCase(Locale.ROOT).compareTo(b.toLowerCase(Locale.ROOT));
    }
}
