package themythofcrawl.project;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.Text;

/** V_16.17: what the user sets on rows of the list (status, note, name, person), many at once, and the way back. */
public final class RowEdits {
    /** On a deleted record: nobody ever said this, it is only the way back to nothing. */
    static final String NEVER = "never";

    /** What was done, and the records to put back. {@code wrote}: what the step wrote, when it signed with another name than the user's ("Khách hàng"). */
    public record Step(String what, List<SyncRecord> back, Map<String, SyncRecord> wrote) {
        Step(String what, List<SyncRecord> back) {
            this(what, back, Map.of());
        }

        /** Nobody has written over it since. */
        private boolean mine(SyncRecord is, String by) {
            SyncRecord w = wrote.get(is.id());
            return is.by().equalsIgnoreCase(by) || w != null && w.by().equals(is.by()) && w.deleted() == is.deleted() && w.data().equals(is.data());
        }
    }

    private RowEdits() {
    }

    /** {@code st} null = as the calls say. */
    public static SyncRecord status(ProjectData.Row r, String letter, AccStatus st, String by) {
        String id = SyncRecord.MARK + ":" + r.id + ":" + letter;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("row", r.id);
        m.put("status", st == null ? "" : st.name());
        m.put("note", st == null ? "" : r.cell(letter).note);
        m.put("via", "JCrawl");
        return new SyncRecord(id, SyncRecord.MARK, by, letter, m, System.currentTimeMillis(), by, st == null, 0L);
    }

    public static SyncRecord note(ProjectData.Row r, String text, String by) {
        return of(SyncRecord.NOTE, r, "note", text, by);
    }

    public static SyncRecord name(ProjectData.Row r, String text, String by) {
        return of(SyncRecord.FN, r, "name", text, by);
    }

    public static SyncRecord who(ProjectData.Row r, String person, String by) {
        return of(SyncRecord.WHO, r, "who", person, by);
    }

    private static SyncRecord of(String type, ProjectData.Row r, String field, String text, String by) {
        String t = Text.nz(text).strip();
        return new SyncRecord(type + ":" + r.id, type, by, "", Map.of("row", r.id, field, t), System.currentTimeMillis(), by, t.isEmpty(), 0L);
    }

    /** Takes them in and gives the way back. The file is written by {@link ProjectStore#saveRecords}, not on the EDT. */
    public static Step put(ProjectStore store, Collection<SyncRecord> now, String by, String what) {
        List<SyncRecord> back = new ArrayList<>();
        Map<String, SyncRecord> all = store.records();
        for (SyncRecord r : now) {
            SyncRecord was = all.get(r.id());
            back.add(was != null ? was : new SyncRecord(r.id(), r.type(), r.owner(), r.account(), Map.of("row", r.str("row"), NEVER, "true"), r.at(), by, true, 0L));
        }
        store.putAll(now, by, what);
        return new Step(what, back);
    }

    /** The way back from {@code now} to {@code was}, for records written by something else. */
    static Step back(String what, Map<String, SyncRecord> was, Map<String, SyncRecord> now, String by) {
        List<SyncRecord> back = new ArrayList<>();
        Map<String, SyncRecord> wrote = new LinkedHashMap<>();
        now.forEach((id, r) -> {
            SyncRecord b = was.get(id);
            if (!r.equals(b)) {
                wrote.put(id, r);
                back.add(b != null ? b : new SyncRecord(id, r.type(), r.owner(), r.account(), Map.of("row", r.str("row"), NEVER, "true"), r.at(), by, true, 0L));
            }
        });
        return new Step(what, back, wrote);
    }

    /** Takes a step back, but not over what somebody else wrote in the meantime. @return how many were left as they are */
    public static int undo(ProjectStore store, Step s, String by) {
        List<SyncRecord> now = new ArrayList<>();
        int left = 0;
        Map<String, SyncRecord> all = store.records();
        for (SyncRecord r : s.back()) {
            SyncRecord is = all.get(r.id());
            if (is != null && !s.mine(is, by)) {
                left++;
                continue;
            }
            now.add(new SyncRecord(r.id(), r.type(), r.owner(), r.account(), r.data(), System.currentTimeMillis(), r.by().isEmpty() ? by : r.by(), r.deleted(), 0L));
        }
        store.putAll(now, by, "Hoàn tác: " + s.what());
        return left;
    }

    /**
     * The Excel list is taken away, or {@code now} has not all of its rows: what was said about those goes on for the same APIs without a list.
     */
    public static List<SyncRecord> withoutList(ProjectData d, themythofcrawl.excel.TargetList now, ProjectStore store, String by) {
        Map<String, List<String>> keys = new LinkedHashMap<>(d.withoutList());
        if (now != null) {
            now.entries().forEach(e -> keys.remove(ProjectData.stdRowId(e.rowNo())));
        }
        return withoutList(d, keys, store.records().values(), by);
    }

    /** @param keys the APIs found for a row, by row id */
    static List<SyncRecord> withoutList(ProjectData d, Map<String, List<String>> keys, Collection<SyncRecord> all, String by) {
        List<SyncRecord> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (SyncRecord r : all) {
            String row = r.str("row");
            boolean ours = switch (r.type()) {
                case SyncRecord.MARK, SyncRecord.NOTE, SyncRecord.WHO, SyncRecord.FN -> !r.deleted() && row.startsWith("R");
                default -> false;
            };
            for (String key : ours ? keys.getOrDefault(row, List.of()) : List.<String>of()) {
                String id = r.type() + ":" + key + (r.type().equals(SyncRecord.MARK) ? ":" + r.account() : "");
                Map<String, Object> m = new LinkedHashMap<>(r.data());
                m.put("row", key);
                if (all.stream().noneMatch(x -> x.id().equals(id) && !x.deleted() && x.at() > r.at())) {
                    out.add(new SyncRecord(id, r.type(), r.owner(), r.account(), m, now, by, false, 0L));
                }
            }
        }
        return out;
    }
}
