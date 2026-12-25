package themythofcrawl.export;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.excel.Xlsx.CellTone;
import themythofcrawl.export.DayBook.Result;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.Columns;
import themythofcrawl.project.Numbers;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.SheetDef.Type;

/** V_16.20 (Q3): the report of a day: what was found, what changed, what was asked, what still waits. */
public final class DaySheets {
    /**
     * What the project does not know.
     *
     * @param todo  what waits for the user at this moment, in the words of the page "Hộp việc", with how much of it
     * @param bugs  marked that day
     * @param wrote lines that were changed on the server that day
     * @param came  lines that came to the server that day, -1 = no round is open
     */
    public record About(LocalDate day, DayBook book, Map<String, Integer> todo, int bugs, int wrote, int came) {
        public About {
            todo = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(todo));
        }
    }

    private record Change(ProjectData.Row row, String letter, Result before, Result after) {
    }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final List<String> BEST = List.of(AccStatus.DONE.word, AccStatus.DENIED.word, AccStatus.ERROR.word, AccStatus.DOING.word, AccStatus.OOS.word);

    private final ProjectData d;
    private final About a;
    private final List<String> letters;
    private final Labels words;
    private final long from, to;
    private final DayBook.State was, then;
    private final boolean today;
    private final List<ProjectData.Row> fresh = new ArrayList<>();
    private List<Change> changes;

    /** @param letters the accounts the file is about, empty = all */
    DaySheets(ProjectData d, About a, List<String> letters, Labels words) {
        this.d = d;
        this.a = a;
        this.letters = letters.isEmpty() ? d.letters() : letters;
        this.words = words;
        from = start(a.day);
        to = start(a.day.plusDays(1));
        today = !a.day.isBefore(LocalDate.now());
        was = a.book.before(a.day);
        then = today ? null : a.book.on(a.day);
        for (ProjectData.Row r : d.visibleRows()) {
            long at = Numbers.ms(r.foundAt);
            if (at >= from && at < to && this.letters.stream().anyMatch(l -> found(r, l))) {
                fresh.add(r);
            }
        }
        fresh.sort(Comparator.comparingLong(r -> r.foundAt));
    }

    private static long start(LocalDate d) {
        return d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private static boolean found(ProjectData.Row r, String letter) {
        ProjectData.Cell c = r.cells.get(letter);
        return c != null && c.apis > 0;
    }

    private String time(long at) {
        return at >= from && at < to ? TIME.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())) : "";
    }

    private String account(String letter) {
        return d.config().accountDisplay(letter);
    }

    /** Null = there is nothing of it that day: the sheet "Trong ngày" says so. */
    Given of(Type t) {
        Given.Rows rows = new Given.Rows();
        return switch (t) {
            case DAY -> over().of(Columns.of(t), 52, 26);
            case DAY_NEW -> {
                for (ProjectData.Row r : fresh) {
                    List<String> in = letters.stream().filter(l -> found(r, l)).toList();
                    ProjectData.Cell c = r.cells.get(in.get(0));
                    rows.add("day:" + r.id, time(Numbers.ms(r.foundAt)), String.join(", ", in.stream().map(this::account).toList()), r.stt, r.method, r.path, r.branch, c.http, c.by);
                }
                yield rows.isEmpty() ? null : rows.of(Columns.of(t), 8, 24, 8, 10, 60, 34, 10, 16);
            }
            case DAY_RESULTS -> {
                for (Change x : changes()) {
                    rows.add("day:" + x.row.id + "/" + x.letter, time(x.after.at()), account(x.letter), x.row.stt, x.row.method, x.row.path, tone(x.before.says()), tone(x.after.says()),
                            x.after.by());
                }
                yield rows.isEmpty() ? null : rows.of(Columns.of(t), 8, 24, 8, 10, 60, 16, 16, 16);
            }
            case DAY_ASKS -> {
                Map<String, ProjectData.Row> of = new HashMap<>();
                d.visibleRows().forEach(r -> of.put(r.id, r));
                asks().forEach(q -> {
                    QaItem i = q.item();
                    boolean asked = in(i.atMs()), answered = answered(i);
                    ProjectData.Row r = of.get(q.rowId());
                    rows.add("day:" + i.id(), time(answered ? i.answeredAtMs() : i.atMs()), account(q.letter()), asked && answered ? "Hỏi và có trả lời" : asked ? "Mới hỏi" : "Vừa có trả lời",
                            r == null ? "" : r.stt, r == null ? "" : r.method, r == null ? "" : r.path,
                            Xlsx.StyledCell.of(words == Labels.EN && !i.english().isEmpty() ? i.english() : i.question(), CellTone.WRAP), Xlsx.StyledCell.of(i.answer(), CellTone.WRAP),
                            answered ? i.answeredBy() : i.by());
                });
                yield rows.isEmpty() ? null : rows.of(Columns.of(t), 8, 24, 18, 8, 10, 44, 60, 50, 16);
            }
            case DAY_TODO -> {
                todo().forEach((w, n) -> rows.add("todo:" + w, w, n));
                yield rows.isEmpty() ? null : rows.of(Columns.of(t), 52, 14);
            }
            default -> null;
        };
    }

    private boolean in(long at) {
        return at >= from && at < to;
    }

    private boolean answered(QaItem i) {
        return !i.answer().isEmpty() && in(i.answeredAtMs());
    }

    private List<ProjectData.QaRef> asks() {
        Set<String> once = new HashSet<>();
        return d.allQa().stream().filter(q -> q.item().kind() == QaItem.Kind.QA && letters.contains(q.letter()) && (in(q.item().atMs()) || answered(q.item())) && once.add(q.item().id()))
                .sorted(Comparator.comparingLong(q -> answered(q.item()) ? q.item().answeredAtMs() : q.item().atMs())).toList();
    }

    private Map<String, Integer> todo() {
        Map<String, Integer> m = new LinkedHashMap<>();
        Set<String> once = new HashSet<>();
        int open = (int) d.allQa().stream().filter(q -> q.item().kind() == QaItem.Kind.QA && q.item().status().waiting() && q.item().answer().isEmpty() && letters.contains(q.letter())
                && once.add(q.item().id())).count();
        if (open > 0) {
            m.put("Câu hỏi chưa có trả lời", open);
        }
        a.todo.forEach((w, n) -> {
            if (n > 0) {
                m.put(w, n);
            }
        });
        return m;
    }

    private static Object tone(String says) {
        for (AccStatus s : AccStatus.values()) {
            if (says.equals(s.word) || says.startsWith(s.word + " ")) {
                return Xlsx.StyledCell.of(says, switch (s) {
                    case DONE -> CellTone.DONE_GREEN;
                    case DENIED -> CellTone.DENIED_SLATE;
                    case ERROR -> CellTone.ERROR_RED;
                    case MISSING -> CellTone.MISSING_RED;
                    case DOING -> CellTone.DOING_BLUE;
                    case OOS -> CellTone.OOS_GRAY;
                });
            }
        }
        return says;
    }

    // ------------------------------------------------------------------ what changed
    private List<Change> changes() {
        if (changes != null) {
            return changes;
        }
        changes = new ArrayList<>();
        if (was == null || !today && then == null) {
            return changes;
        }
        Set<String> now = new HashSet<>();
        d.visibleRows().forEach(r -> now.add(r.id));
        Map<String, List<String>> once = d.withoutList();
        ExportNews.Before old = new ExportNews.Before(was.rows().keySet(), now, k -> once.getOrDefault(k, List.of()));
        ExportNews.Before end = today ? null : new ExportNews.Before(then.rows().keySet(), now, k -> once.getOrDefault(k, List.of()));
        for (ProjectData.Row r : d.visibleRows()) {
            if (Numbers.ms(r.foundAt) >= from) {
                continue;                                        // new that day, or later
            }
            List<String> before = old.of(r.id), after = today ? List.of(r.id) : end.of(r.id);
            if (after.isEmpty()) {
                continue;
            }
            Map<String, Result> b = together(was, before), n = today ? DayBook.results(r) : together(then, after);
            for (String l : letters) {
                Result x = b.getOrDefault(l, DayBook.NOTHING), y = n.getOrDefault(l, DayBook.NOTHING);
                // an account that called it on a day before while the project was not open here
                boolean earlier = y.at() > was.at() && y.at() < from;
                if (!x.says().equals(y.says()) && !earlier && (!before.isEmpty() || in(y.at()))) {
                    changes.add(new Change(r, l, x, y));
                }
            }
        }
        // what nobody knows the time of comes last, in the order of the list
        changes.sort(Comparator.comparingLong(c -> in(c.after.at()) ? c.after.at() : Long.MAX_VALUE));
        return changes;
    }

    /** What several rows of that time say that are one API now; an account that was put into another one counts there. */
    private Map<String, Result> together(DayBook.State s, List<String> ids) {
        Map<String, Result> m = new HashMap<>();
        for (String id : ids) {
            s.rows().getOrDefault(id, Map.of()).forEach((l, r) -> m.merge(d.config().resolve(l), r, (x, y) -> rank(y) < rank(x) ? y : x));
        }
        return m;
    }

    private static int rank(Result r) {
        for (int i = 0; i < BEST.size(); i++) {
            if (r.says().startsWith(BEST.get(i))) {
                return i;
            }
        }
        return BEST.size();
    }

    // ------------------------------------------------------------------ the first sheet
    private Given.Rows over() {
        Given.Rows o = new Given.Rows();
        DateTimeFormatter day = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        o.add("day:date", "Ngày", day.format(a.day));
        boolean known = was != null && (today || then != null);
        if (known) {
            o.add("day:since", "So với lúc", DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").format(Instant.ofEpochMilli(was.at()).atZone(ZoneId.systemDefault())));
        }
        o.add("day:new", "API mới", fresh.size());
        o.add("day:results", "Kết quả đổi", known ? changes().size() : new Given.Say("chưa có số liệu để so"));
        o.add("day:asked", "Câu hỏi mới", (int) asks().stream().filter(q -> in(q.item().atMs())).count());
        o.add("day:answered", "Câu vừa có trả lời", (int) asks().stream().filter(q -> answered(q.item())).count());
        o.add("day:bugs", "Lỗi mới đánh dấu", a.bugs);
        if (a.came >= 0) {
            o.add("day:came", "Dòng mới trên server", a.came);
        }
        if (a.wrote > 0) {
            o.add("day:wrote", "Dòng JCrawl đã sửa trên server", a.wrote);
        }
        for (String l : letters) {
            int all = 0, done = 0, more = 0;
            for (ProjectData.Row r : d.visibleRows()) {
                long at = Numbers.ms(r.foundAt);
                if (at >= to && !r.id.startsWith("R")) {
                    continue;                                    // nobody knew it that day
                }
                all++;
                ProjectData.Cell c = r.cells.get(l);
                boolean yes = c != null && c.status == AccStatus.DONE;
                done += yes ? 1 : 0;
                more += yes && at >= from ? 1 : 0;
            }
            if (!today && known) {
                done = (int) then.rows().values().stream().filter(m -> m.entrySet().stream().anyMatch(e -> d.config().resolve(e.getKey()).equals(l) && e.getValue().says().startsWith(AccStatus.DONE.word))).count();
                all = Math.max(done, then.rows().size());
            }
            for (Change x : changes()) {
                more += !x.letter.equals(l) ? 0 : x.after.says().startsWith(AccStatus.DONE.word) ? 1 : x.before.says().startsWith(AccStatus.DONE.word) ? -1 : 0;
            }
            o.add("day:acc:" + l, "Đã gọi được, " + account(l), done + "/" + all + (more == 0 ? "" : " (" + (more > 0 ? "+" : "") + more + ")"));
        }
        o.add("day:todo", "Việc còn chờ", todo().values().stream().mapToInt(Integer::intValue).sum());
        return o;
    }
}
