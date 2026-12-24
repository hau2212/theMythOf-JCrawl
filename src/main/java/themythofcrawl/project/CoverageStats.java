package themythofcrawl.project;

import java.util.LinkedHashMap;
import java.util.Map;

import themythofcrawl.core.Text;

/**
 * V_16.17: how far the project is. Every page, menu and file takes its numbers from here, so that no two places say different things.
 *
 * @param rows    APIs shown: those of the list and those found besides it
 * @param listed  APIs of the list
 * @param outside APIs found that are not in the list
 * @param met     APIs of the list somebody called, whatever the answer was
 * @param never   APIs nobody has called yet
 * @param look    APIs a lower account reaches and a higher one does not
 * @param asked   APIs with a question
 */
public record CoverageStats(int rows, int listed, int outside, int met, int never, int look, int asked, Map<String, Account> accounts) {

    /** One web account: {@code called} of the {@code of} APIs of the list. */
    public record Account(String letter, int called, int of) {
        public int percent() {
            return Text.percent(called, of);
        }

        /** "20/26" */
        public String text() {
            return called + "/" + of;
        }
    }

    public static CoverageStats of(ProjectData d) {
        int rows = 0, listed = 0, met = 0, never = 0, look = 0, asked = 0;
        Map<String, int[]> called = new LinkedHashMap<>();
        d.letters().forEach(l -> called.put(l, new int[1]));
        for (ProjectData.Row r : d.rows()) {
            if (r.excluded) {
                continue;
            }
            rows++;
            boolean no = never(r);
            never += no ? 1 : 0;
            look += r.bac.isEmpty() ? 0 : 1;
            asked += asked(r) ? 1 : 0;
            if (!r.source.inList()) {
                continue;
            }
            listed++;
            met += no ? 0 : 1;
            called.forEach((l, n) -> {
                ProjectData.Cell c = r.cells.get(l);
                n[0] += c != null && c.status == AccStatus.DONE ? 1 : 0;
            });
        }
        Map<String, Account> by = new LinkedHashMap<>();
        for (Map.Entry<String, int[]> e : called.entrySet()) {
            by.put(e.getKey(), new Account(e.getKey(), e.getValue()[0], listed));
        }
        return new CoverageStats(rows, listed, rows - listed, met, never, look, asked, by);
    }

    /** Nobody called it, and nobody set it by hand. */
    public static boolean never(ProjectData.Row r) {
        return r.cells.values().stream().allMatch(c -> c.status == AccStatus.MISSING);
    }

    public static boolean asked(ProjectData.Row r) {
        return r.qa.stream().anyMatch(q -> q.item().kind() == themythofcrawl.model.QaItem.Kind.QA);
    }

    public int percent() {
        return Text.percent(met, listed);
    }

    public Account account(String letter) {
        return accounts.getOrDefault(letter, new Account(letter, 0, listed));
    }
}
