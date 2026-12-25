package themythofcrawl.export;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.zip.CRC32;

import themythofcrawl.core.Json;
import themythofcrawl.project.SyncRecord;

/**
 * V_16.20 (A4): the designs of files the whole team uses. Every version is a record of its own, so two people who share at the same moment lose
 * nothing: the later one is used, the other stands among the earlier ones. The report of the project is shared with the settings of the project;
 * here only its versions are kept, so that one of before can be taken back.
 */
public final class SharedDesigns {
    public static final SharedDesigns NONE = new SharedDesigns(Map.of(), Map.of());
    /** So many earlier versions of a design are kept. */
    public static final int BEFORE = 5;
    /** What was changed by hand is only shared up to here: every computer of the team reads it again and again. */
    static final int MOST = 400_000;

    /**
     * @param at  when it was shared, as the code of the record says: the time of a record changes when it is sent or brought back
     * @param off from then on it is not shared any more
     */
    public record Version(String record, ExportSpec spec, ExportEdits edits, long at, String by, boolean off) {
    }

    private final Map<String, List<Version>> all;
    private final Map<String, SyncRecord> records;

    private SharedDesigns(Map<String, List<Version>> all, Map<String, SyncRecord> records) {
        this.all = all;
        this.records = records;
    }

    public static SharedDesigns of(Collection<SyncRecord> records) {
        Map<String, List<Version>> m = new HashMap<>();
        Map<String, SyncRecord> of = new HashMap<>();
        for (SyncRecord r : records) {
            if (!r.type().equals(SyncRecord.DESIGN) || r.deleted()) {
                continue;
            }
            Map<String, Object> d = new LinkedHashMap<>(r.data());
            ExportSpec s = ExportSpec.fromMap(Json.obj(d, "spec"));
            if (s != null && r.id().startsWith(SyncRecord.DESIGN + ":" + s.id() + "/")) {
                of.put(r.id(), r);
                m.computeIfAbsent(s.id(), k -> new ArrayList<>()).add(new Version(r.id(), s, ExportEdits.fromMap(Json.obj(d, "edits")), time(r), r.by(), Json.bool(d, "off", false)));
            }
        }
        m.values().forEach(l -> l.sort(Comparator.comparingLong(Version::at).reversed().thenComparing(Version::record)));
        return m.isEmpty() ? NONE : new SharedDesigns(m, of);
    }

    public static long time(SyncRecord r) {
        int from = r.id().lastIndexOf('/') + 1, to = r.id().indexOf('-', from);
        try {
            return Long.parseLong(r.id().substring(from, to < 0 ? r.id().length() : to), 36);
        } catch (NumberFormatException e) {
            return r.at();
        }
    }

    /** These stay on the computer: one shows the page as it is there, the other comes with the settings of the project. */
    static boolean byItself(String id) {
        return id.equals(ExportSpec.TEAM) || id.equals(ExportSpec.LISTED);
    }

    /** What the team uses, null = it is not shared. */
    public Version now(String id) {
        List<Version> l = byItself(id) ? List.of() : all.getOrDefault(id, List.of());
        return l.isEmpty() || l.get(0).off() ? null : l.get(0);
    }

    /** Every design the team uses. */
    public List<Version> now() {
        return all.keySet().stream().sorted().map(this::now).filter(java.util.Objects::nonNull).toList();
    }

    /** The last version of each, also that one is not shared any more: what another computer of the same user has to know. */
    List<SyncRecord> last() {
        return all.entrySet().stream().filter(e -> !byItself(e.getKey())).sorted(Map.Entry.comparingByKey()).map(e -> records.get(e.getValue().get(0).record())).toList();
    }

    /** The versions before the one in use, the last one first. */
    public List<Version> before(String id) {
        List<Version> l = all.getOrDefault(id, List.of());
        boolean off = !l.isEmpty() && l.get(0).off();
        return l.stream().filter(v -> !v.off()).skip(off ? 0 : 1).limit(BEFORE).toList();
    }

    /** The versions of the report of the project that are not the one of now, the last one first. */
    public List<Version> project(ExportSpec now) {
        return all.getOrDefault(ExportSpec.TEAM, List.of()).stream().filter(v -> !v.off() && !v.spec().equals(now)).limit(BEFORE).toList();
    }

    /** The sheets and columns are those of one of the versions the team has or had; {@code e} null = whatever was changed by hand. */
    boolean any(ExportSpec s, ExportEdits e) {
        return all.getOrDefault(s.id(), List.of()).stream().anyMatch(v -> v.spec().equals(s) && (e == null || v.edits().equals(e)));
    }

    /** What of the changes by hand is for everybody: not what one person looked at and let pass, and not what is for one round only. */
    public static ExportEdits own(ExportSpec s, ExportEdits e) {
        ExportEdits x = s.client() && ExportOut.asksOnly(s) ? e.nextRound() : e;
        return x.allowed().isEmpty() ? x : new ExportEdits(x.cells(), x.dropped(), x.added(), x.order(), x.hidden(), x.captions(), java.util.Set.of(), x.looks());
    }

    // ------------------------------------------------------------------ changing it
    /** Something in it looks like a token or a password: that stays on this computer. */
    public static boolean secret(ExportEdits e) {
        return e.cells().values().stream().anyMatch(c -> !SecretScan.of(c.was()).isEmpty() || !SecretScan.of(c.now()).isEmpty())
                || e.captions().values().stream().anyMatch(c -> !SecretScan.of(c).isEmpty());
    }

    /** Why this cannot be shared, "" = it can. */
    public static String why(ExportSpec s, ExportEdits e) {
        return Json.write(s.toMap()).length() + Json.write(e.toMap()).length() <= MOST ? "" : "Mẫu này có quá nhiều ô đã sửa";
    }

    /** What to write so that everybody uses this one from now on; nothing when they already do. */
    public List<SyncRecord> share(ExportSpec s, ExportEdits by, String me, long time) {
        ExportEdits e = own(s, by);
        List<Version> l = all.getOrDefault(s.id(), List.of());
        if (!l.isEmpty() && !l.get(0).off() && l.get(0).spec().equals(s) && l.get(0).edits().equals(e)) {
            return List.of();
        }
        return put(l, s, e, false, me, time);
    }

    /** The report of the project was changed for everybody: what it is now is kept, and what it was before when nobody kept that. */
    public List<SyncRecord> project(ExportSpec was, ExportSpec now, String me, long time) {
        List<Version> l = all.getOrDefault(ExportSpec.TEAM, List.of());
        if (was.equals(now)) {
            return List.of();
        }
        List<SyncRecord> out = new ArrayList<>();
        if (l.isEmpty() || !l.get(0).spec().equals(was)) {
            long at = l.isEmpty() ? time - 1 : Math.max(time - 1, l.get(0).at() + 1);
            SyncRecord r = record(was, ExportEdits.NONE, false, me, at);
            out.add(r);
            l = new ArrayList<>(l);
            l.add(0, new Version(r.id(), was, ExportEdits.NONE, at, me, false));
        }
        out.addAll(put(l, now, ExportEdits.NONE, false, me, time));
        return out;
    }

    /** Nobody gets it any more; whoever changed it keeps the own one. */
    public List<SyncRecord> stop(String id, String me, long time) {
        List<Version> l = all.getOrDefault(id, List.of());
        return l.isEmpty() || l.get(0).off() ? List.of() : put(l, l.get(0).spec(), ExportEdits.NONE, true, me, time);
    }

    private static List<SyncRecord> put(List<Version> l, ExportSpec s, ExportEdits e, boolean off, String me, long time) {
        long at = l.isEmpty() ? time : Math.max(time, l.get(0).at() + 1);                 // the clock of this computer may be behind the one of the team
        List<SyncRecord> out = new ArrayList<>();
        out.add(record(s, e, off, me, at));
        int left = off ? BEFORE + 1 : BEFORE;                                            // what was in use until now can be taken back as well
        for (Version v : l) {
            if (v.off() || left-- <= 0) {
                out.add(new SyncRecord(v.record(), SyncRecord.DESIGN, me, "", Map.of(), at, me, true, 0L));
            }
        }
        return out;
    }

    private static SyncRecord record(ExportSpec s, ExportEdits e, boolean off, String me, long at) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("spec", s.toMap());
        if (!e.none()) {
            d.put("edits", e.toMap());
        }
        if (off) {
            d.put("off", true);
        }
        return new SyncRecord(SyncRecord.DESIGN + ":" + s.id() + "/" + Long.toString(at, 36) + "-" + UUID.randomUUID().toString().substring(0, 4), SyncRecord.DESIGN, me, "", d, at, me, false, 0L);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SharedDesigns s && all.equals(s.all);
    }

    @Override
    public int hashCode() {
        return all.hashCode();
    }

    // ------------------------------------------------------------------ the same or not
    /** Two designs with the same mark are the same, whichever computer they are on. */
    static String mark(ExportSpec s, ExportEdits e) {
        Map<String, Object> m = new LinkedHashMap<>(e.toMap());
        for (String k : List.of("dropped", "hidden", "allowed")) {                       // in no order
            m.put(k, Json.list(m, k).stream().map(String::valueOf).sorted().toList());
        }
        return mark((s == null ? "" : Json.write(sorted(s.toMap()))) + "|" + Json.write(sorted(m)));
    }

    static String mark(String text) {
        CRC32 a = new CRC32(), b = new CRC32();
        byte[] x = text.getBytes(StandardCharsets.UTF_8);
        a.update(x);
        for (int i = x.length - 1; i >= 0; i--) {
            b.update(x[i]);
        }
        return String.format("%08x%08x", a.getValue(), b.getValue());
    }

    static Object sorted(Object o) {
        if (o instanceof Map<?, ?> m) {
            Map<String, Object> t = new TreeMap<>();
            m.forEach((k, v) -> t.put(String.valueOf(k), sorted(v)));
            return t;
        }
        return o instanceof Collection<?> c ? c.stream().map(SharedDesigns::sorted).toList() : o instanceof Number n ? n.longValue() : o;
    }
}
