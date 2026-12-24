package themythofcrawl.project;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.project.ProjectData.Row;

/** V_16.17: which APIs are in the list of the project: taken in, left out, taken back; each with the way back. */
public final class ListMembers {
    /** What the change put in and what it took away. */
    public record Step(List<ProjectConfig.Added> in, List<ProjectConfig.Added> out, Set<String> hidden, Set<String> shown) {
        public boolean nothing() {
            return in.isEmpty() && out.isEmpty() && hidden.isEmpty() && shown.isEmpty();
        }
    }

    private ListMembers() {
    }

    /** Found besides the list: from now on part of it. */
    public static Step add(ProjectConfig c, Collection<Row> rows) {
        List<ProjectConfig.Added> in = new ArrayList<>();
        for (Row r : rows) {
            if (!r.source.inList() && !r.excluded) {
                in.add(new ProjectConfig.Added(r.id, r.method, r.path, r.branch, r.host));
            }
        }
        return go(c, new Step(in, List.of(), Set.of(), Set.of()));
    }

    /** No page, count or file has them until they are taken back. */
    public static Step leaveOut(ProjectConfig c, Collection<Row> rows) {
        Set<String> hidden = new LinkedHashSet<>();
        rows.stream().filter(r -> !r.excluded).forEach(r -> hidden.add(r.id));
        return go(c, new Step(List.of(), List.of(), hidden, Set.of()));
    }

    /**
     * One of the lines of a call that is on several hosts can be taken back alone, also when the call was left out while it was one line:
     * then the other hosts stay out one by one.
     */
    public static Step takeBack(ProjectConfig c, ProjectData d, Collection<Row> rows) {
        Set<String> shown = new LinkedHashSet<>(), hidden = new LinkedHashSet<>(), wanted = new LinkedHashSet<>();
        rows.forEach(r -> wanted.add(r.id));
        for (Row r : rows) {
            if (c.excluded.contains(r.id)) {
                shown.add(r.id);
            }
            String all = ProjectData.withoutHost(r.id);
            if (!all.equals(r.id) && c.excluded.contains(all)) {
                shown.add(all);
                d.otherHosts(r).stream().filter(o -> !wanted.contains(o.id)).forEach(o -> hidden.add(o.id));
            }
        }
        return go(c, new Step(List.of(), List.of(), hidden, shown));
    }

    /** What {@link #asFile} writes: the list, or everything on the page while the project has no file. */
    public static List<Row> forFile(ProjectData d) {
        return d.hasList() ? d.listRows() : d.visibleRows();
    }

    /**
     * The list as a file to go by: the numbers it has, what has none or the number of another line goes on after the last; a call on several
     * hosts is written with its host.
     */
    public static byte[] asFile(ProjectData d) throws java.io.IOException {
        List<Row> list = forFile(d);
        long n = list.stream().filter(r -> r.stt.matches("\\d{1,9}")).mapToLong(r -> Long.parseLong(r.stt)).max().orElse(0);
        List<List<Object>> rows = new ArrayList<>();
        Set<Long> used = new java.util.HashSet<>();
        for (Row r : list) {
            long stt = r.stt.matches("\\d{1,9}") && used.add(Long.parseLong(r.stt)) ? Long.parseLong(r.stt) : ++n;
            boolean url = r.path.startsWith("http://") || r.path.startsWith("https://");
            rows.add(List.of(stt, r.method, d.otherHosts(r).isEmpty() || url ? r.path : "https://" + r.host + r.path, r.branch == null ? "" : r.branch));
        }
        return Xlsx.write(List.of(new Xlsx.OutSheet("API", List.of("STT", "Method", "Path", "Vị trí"), rows, new int[] {6, 10, 60, 40})));
    }

    private static Step go(ProjectConfig c, Step s) {
        List<ProjectConfig.Added> in = s.in.stream().filter(a -> c.added.stream().noneMatch(x -> x.id().equals(a.id()))).toList();
        Set<String> hidden = new LinkedHashSet<>(s.hidden);
        hidden.removeAll(c.excluded);
        List<ProjectConfig.Added> out = s.out.stream().filter(c.added::contains).toList();
        c.added.removeAll(out);
        c.added.addAll(in);
        c.excluded.removeAll(s.shown);
        c.excluded.addAll(hidden);
        return new Step(in, out, hidden, s.shown);
    }

    public static void undo(ProjectConfig c, Step s) {
        go(c, new Step(s.out, s.in, s.shown, s.hidden));
    }
}
