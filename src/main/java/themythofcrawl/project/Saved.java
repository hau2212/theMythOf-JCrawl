package themythofcrawl.project;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;

/**
 * V_16.17: what people wrote themselves in a project, in the words of the screen: which thing it is about and what it says. For the
 * copy of an earlier day (what is different from now) and for a place two people wrote differently.
 */
public final class Saved {
    /** Written by a person, so worth taking back; what the calls say is found again by itself. */
    private static final Set<String> BY_HAND = Set.of(SyncRecord.MARK, SyncRecord.NOTE, SyncRecord.WHO, SyncRecord.FN, SyncRecord.QANS, SyncRecord.PROJECT);

    private static final Map<String, String> SETTINGS = new LinkedHashMap<>();

    static {
        SETTINGS.put("name", "tên dự án");
        SETTINGS.put("accounts", "tài khoản web");
        SETTINGS.put("members", "thành viên");
        SETTINGS.put("targets", "file chuẩn");
        SETTINGS.put("baseline", "danh sách lấy từ đâu");
        SETTINGS.put("added", "API thêm vào danh sách");
        SETTINGS.put("excluded", "API bỏ khỏi danh sách");
        SETTINGS.put("profiles", "mẫu cột");
        SETTINGS.put("active_profile", "mẫu cột đang dùng");
        SETTINGS.put("sheets", "sheet trong file xuất");
        SETTINGS.put("share_details", "chia sẻ chi tiết");
        SETTINGS.put("rename_pic_only", "ai được đổi tên");
        SETTINGS.put("stt_by_hand", "cách đánh STT");
        SETTINGS.put("stt_locked_at", "khóa STT");
    }

    /** One thing that is not as it was. {@code is} null = gone, or said nothing now. */
    public record Diff(SyncRecord was, SyncRecord is) {
        /** Nothing is written over by taking it back. */
        public boolean lost() {
            return is == null || is.deleted() || says(is).equals(NOTHING);
        }
    }

    private static final String NOTHING = "Để trống";

    private Saved() {
    }

    public static List<Diff> differences(Map<String, SyncRecord> then, Map<String, SyncRecord> now) {
        List<Diff> out = new ArrayList<>();
        for (SyncRecord r : then.values()) {
            if (!BY_HAND.contains(r.type())) {
                continue;
            }
            SyncRecord c = now.get(r.id());
            boolean same = c == null ? r.deleted() || says(r).equals(NOTHING)
                    : r.type().equals(SyncRecord.PROJECT) ? settings(r, c).isEmpty() : c.sameContent(r) || says(c).equals(says(r));
            if (!same) {
                out.add(new Diff(r, c));
            }
        }
        return out;
    }

    /** "Trạng thái", "Ghi chú"... */
    public static String kind(String type) {
        return switch (type) {
            case SyncRecord.MARK -> "Trạng thái";
            case SyncRecord.NOTE -> "Ghi chú";
            case SyncRecord.WHO -> "Người làm";
            case SyncRecord.FN -> "Tên chức năng";
            case SyncRecord.QANS -> "Câu trả lời";
            case SyncRecord.ACCT -> "Tài khoản web";
            case SyncRecord.PROJECT -> "Cài đặt dự án";
            default -> "Khác";
        };
    }

    /** What it is about: an API, a question, an account; {@code d} null = not read yet. */
    public static String about(String id, String account, ProjectData d) {
        String type = SyncRecord.typeOf(id), rest = id.length() > type.length() ? id.substring(type.length() + 1) : "";
        switch (type) {
            case SyncRecord.PROJECT:
                return d == null ? "Dự án" : d.config().name;
            case SyncRecord.ACCT:
                return "Tài khoản " + rest;
            case SyncRecord.QANS:
                if (d != null) {
                    for (ProjectData.QaRef q : d.allQa()) {
                        if (q.item().id().equals(rest)) {
                            Integer n = Questions.numbers(d).get(rest);
                            return (n == null || n == 0 ? "" : "Câu " + n + ": ") + Text.shortPath(q.item().question().strip().replaceAll("\\s+", " "), 80);
                        }
                    }
                }
                return "Câu hỏi đã xóa";
            default:
                break;
        }
        String row = rest;
        if (type.equals(SyncRecord.MARK) && !account.isEmpty() && rest.endsWith(":" + account)) {
            row = rest.substring(0, rest.length() - account.length() - 1);
        }
        ProjectData.Row r = d == null ? null : d.row(row);
        String api = r != null ? r.method + " " + r.path : row.matches("R\\d+") ? "Dòng " + row.substring(1) + " của file chuẩn" : row;
        return type.equals(SyncRecord.MARK) && !account.isEmpty() ? api + ", tài khoản " + account : api;
    }

    /** What it says, one line. */
    public static String says(SyncRecord r) {
        return r.deleted() ? NOTHING : says(r.type(), r.data());
    }

    public static String says(String type, Map<String, Object> m) {
        String s = switch (type) {
            case SyncRecord.MARK -> {
                String st = status(Json.str(m, "status", "")), note = Json.str(m, "note", "").strip();
                yield st.isEmpty() ? note : note.isEmpty() ? st : st + ", ghi chú: " + note;
            }
            case SyncRecord.NOTE -> Json.str(m, "note", "");
            case SyncRecord.WHO -> Json.str(m, "who", "");
            case SyncRecord.FN -> Json.str(m, "name", "");
            case SyncRecord.QANS -> Json.str(m, "answer", "");
            case SyncRecord.ACCT -> {
                ProjectConfig.Account a = ProjectConfig.Account.fromMap(new LinkedHashMap<>(m));
                yield (a.name().isEmpty() ? "Chưa đặt tên" : a.name()) + (a.aliases().isEmpty() ? "" : ", tên khác: " + String.join(", ", a.aliases()))
                        + (a.merged() ? ", gộp vào " + a.mergedInto() : "");
            }
            case SyncRecord.PROJECT -> {
                long at = Json.num(m, "updated_at", 0);
                String by = Json.str(m, "updated_by", "");
                yield (by.isEmpty() ? "Lưu" : by + " lưu") + (at > 0 ? " lúc " + DAY.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())) : "");
            }
            default -> "";
        };
        return s.isBlank() ? NOTHING : s.strip().replaceAll("\\s+", " ");
    }

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("HH:mm dd/MM");

    /** Which settings of the project are not the same: "thành viên", "file chuẩn"... */
    public static List<String> settings(SyncRecord a, SyncRecord b) {
        List<String> out = new ArrayList<>();
        for (String k : SETTINGS.keySet()) {
            if (!Objects.equals(flat(a.data().get(k)), flat(b.data().get(k)))) {
                out.add(SETTINGS.get(k));
            }
        }
        return out;
    }

    /** The same after it went through a file: 1 and 1.0, a list and a copy of it. */
    private static String flat(Object o) {
        return o == null || o instanceof Collection<?> c && c.isEmpty() ? "" : o instanceof Number n ? String.valueOf(n.longValue()) : Json.write(sorted(o));
    }

    private static Object sorted(Object o) {
        if (o instanceof Map<?, ?> m) {
            Map<String, Object> t = new java.util.TreeMap<>();
            m.forEach((k, v) -> t.put(String.valueOf(k), sorted(v)));
            return t;
        }
        return o instanceof Collection<?> c ? c.stream().map(Saved::sorted).toList() : o instanceof Number n ? n.longValue() : o;
    }

    /** V_16.17: a place two people wrote differently: who wrote what, and which one everybody sees now. */
    public record Odd(SyncRecord record, String target, String account, Side first, Side second) {
        public String type() {
            return SyncRecord.typeOf(target);
        }
    }

    public record Side(String by, String says, Map<String, Object> data, boolean inUse) {
    }

    public static List<Odd> odd(ProjectData d, Map<String, SyncRecord> now) {
        List<Odd> out = new ArrayList<>();
        for (SyncRecord c : d.conflicts()) {
            String target = c.str("target"), type = SyncRecord.typeOf(target);
            SyncRecord is = now.get(target);
            Map<String, Object> a = read(c.str("theirs")), b = read(c.str("mine"));
            String sa = says(type, a), sb = says(type, b), current = is == null ? NOTHING : says(is);
            out.add(new Odd(c, target, c.account(), new Side(c.str("theirsBy"), sa, a, current.equals(sa) && !sa.equals(sb)),
                    new Side(c.str("mineBy"), sb, b, current.equals(sb))));
        }
        return out;
    }

    private static Map<String, Object> read(String json) {
        try {
            return Json.parseObject(json);
        } catch (RuntimeException e) {
            return Map.of();
        }
    }

    /** What to write so that {@code keep} counts and the place is not asked about again. */
    public static List<SyncRecord> settle(Odd o, Side keep, Map<String, SyncRecord> now, String me) {
        long t = System.currentTimeMillis();
        SyncRecord is = now.get(o.target()), c = o.record();
        List<SyncRecord> out = new ArrayList<>();
        if (!keep.inUse()) {
            out.add(new SyncRecord(o.target(), o.type(), is == null ? me : is.owner(), is == null ? o.account() : is.account(), keep.data(), t, me,
                    keep.says().equals(NOTHING), 0L));
        }
        out.add(new SyncRecord(c.id(), SyncRecord.CONFLICT, c.owner(), c.account(), c.data(), t, me, true, 0L));
        return out;
    }

    private static String status(String name) {
        AccStatus s = name.isEmpty() ? null : ProjectData.parseName(name);
        return s == null ? "" : s.say;
    }
}
