package themythofcrawl.core;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

import themythofcrawl.model.ApiGroup;

/**
 * V_16.21: the APIs as a log, the last one found first. What was found one after the other in the same branch is one run; coming back
 * to a branch later starts another one, so the log reads the way the site was walked through.
 */
public final class TimeLog {
    /** A longer rest than this starts another run. */
    public static final long REST_MS = 30 * 60_000L;

    /**
     * @param id   stays the same while the run grows
     * @param from when the first was found, 0 = not known
     * @param to   when the last one was
     * @param apis the last one first
     */
    public record Run(String id, String branch, long from, long to, List<ApiGroup> apis) {
        /** Null = not known. */
        public LocalDate day(ZoneId zone) {
            return TimeLog.day(from, zone);
        }
    }

    private static final Comparator<ApiGroup> FOUND = Comparator.comparingLong(ApiGroup::createdMillis).thenComparingInt(ApiGroup::gid);

    private TimeLog() {
    }

    public static LocalDate day(long ms, ZoneId zone) {
        return ms <= 0 ? null : LocalDate.ofInstant(Instant.ofEpochMilli(ms), zone);
    }

    /** How many were found on every day that has some, the last day first. What has no time is in none of them. */
    public static TreeMap<LocalDate, Integer> days(Collection<ApiGroup> of, ZoneId zone) {
        TreeMap<LocalDate, Integer> out = new TreeMap<>(Collections.reverseOrder());
        for (ApiGroup g : of) {
            LocalDate d = day(g.createdMillis(), zone);
            if (d != null) {
                out.merge(d, 1, Integer::sum);
            }
        }
        return out;
    }

    /** @param of in any order; the runs come out with the newest first, what has no time last */
    public static List<Run> runs(Collection<ApiGroup> of, ZoneId zone) {
        List<ApiGroup> all = new ArrayList<>(of);
        all.sort(FOUND);
        List<Run> out = new ArrayList<>();
        List<ApiGroup> now = new ArrayList<>();
        for (ApiGroup g : all) {
            ApiGroup before = now.isEmpty() ? null : now.get(now.size() - 1);
            if (before != null && !together(before, g, zone)) {
                out.add(run(now));
                now = new ArrayList<>();
            }
            now.add(g);
        }
        if (!now.isEmpty()) {
            out.add(run(now));
        }
        Collections.reverse(out);
        return out;
    }

    private static boolean together(ApiGroup a, ApiGroup b, ZoneId zone) {
        return Hierarchy.same(Text.nz(a.branch()), Text.nz(b.branch())) && b.createdMillis() - a.createdMillis() <= REST_MS
                && (a.createdMillis() > 0) == (b.createdMillis() > 0) && java.util.Objects.equals(day(a.createdMillis(), zone), day(b.createdMillis(), zone));
    }

    private static Run run(List<ApiGroup> oldestFirst) {
        ApiGroup first = oldestFirst.get(0), last = oldestFirst.get(oldestFirst.size() - 1);
        List<ApiGroup> l = new ArrayList<>(oldestFirst);
        Collections.reverse(l);
        return new Run("r" + first.gid(), Text.nz(last.branch()), Math.max(0, first.createdMillis()), Math.max(0, last.createdMillis()), List.copyOf(l));
    }
}
