package themythofcrawl.project;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.SharedDesigns;

/**
 * V_11.6 "Nhật ký nhóm": who changed what in the team, built from the shared records, so every machine (and the PIC)
 * sees the same list: web accounts added / renamed / merged / split, people renamed, "Cùng 1 API" patterns, project
 * settings. Nothing here is local: it is the team's own history.
 */
public final class TeamLog {
    public enum Kind {
        ACCOUNT("Tài khoản web"), MERGE("Gộp / tách tài khoản"), RENAME("Đổi tên người"), PATTERN("Mẫu Cùng 1 API"),
        SETTINGS("Cài đặt dự án"), DESIGN("Mẫu xuất file");

        public final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    public record Entry(long at, String by, Kind kind, String text, String id) {
    }

    private TeamLog() {
    }

    public static List<Entry> of(Map<String, SyncRecord> records, ProjectConfig cfg) {
        List<Entry> out = new ArrayList<>();
        for (SyncRecord r : records.values()) {
            String by = cfg.canonical(r.by());
            switch (r.type()) {
                case SyncRecord.ACCT -> {
                    if (r.deleted()) {
                        continue;
                    }
                    ProjectConfig.Account a = ProjectConfig.Account.fromMap(new java.util.LinkedHashMap<>(r.data()));
                    String creator = cfg.canonical(a.createdBy().isEmpty() ? r.by() : a.createdBy());
                    long created = a.createdAt() > 0 ? a.createdAt() : r.at();
                    out.add(new Entry(created, creator, Kind.ACCOUNT, "thêm tài khoản web " + a.display()
                            + (a.aliases().isEmpty() ? "" : " (tên khác: " + String.join(", ", a.aliases()) + ")"), r.id()));
                    if (r.at() > created + 2000) {
                        if (a.merged()) {
                            out.add(new Entry(r.at(), cfg.canonical(a.mergedBy().isEmpty() ? r.by() : a.mergedBy()), Kind.MERGE,
                                    "gộp " + a.display() + " vào cột " + a.mergedInto(), r.id()));
                        } else if (!by.isEmpty()) {
                            out.add(new Entry(r.at(), by, Kind.ACCOUNT, "sửa tài khoản web " + a.display(), r.id()));
                        }
                    }
                }
                case SyncRecord.RENAME -> {
                    if (!r.deleted()) {
                        String from = r.str("from");
                        String to = r.str("to");
                        boolean self = r.by().equalsIgnoreCase(from);
                        out.add(new Entry(r.at(), by, Kind.RENAME, self ? "đổi tên mình: " + from + " thành " + to
                                : "đổi tên " + from + " thành " + to, r.id()));
                    }
                }
                case SyncRecord.PATTERN -> out.add(new Entry(r.at(), by, Kind.PATTERN,
                        (r.deleted() ? "bỏ mẫu " : "thêm mẫu ") + r.str("pattern"), r.id()));
                case SyncRecord.APIMARK -> out.add(new Entry(r.at(), by, Kind.PATTERN,
                        (r.deleted() ? "bỏ đánh dấu " : "đánh dấu ") + MarkSync.text(r.data()), r.id()));
                case SyncRecord.PROJECT -> {
                    if (!r.deleted()) {
                        out.add(new Entry(r.at(), cfg.canonical(r.str("updated_by").isEmpty() ? r.by() : r.str("updated_by")),
                                Kind.SETTINGS, "cập nhật cài đặt dự án (thành viên, cột, Excel chuẩn...)", r.id()));
                    }
                }
                case SyncRecord.DESIGN -> {
                    Map<String, Object> spec = Json.obj(new java.util.LinkedHashMap<>(r.data()), "spec");
                    if (!r.deleted() && !r.id().startsWith(SyncRecord.DESIGN + ":" + ExportSpec.TEAM + "/")) {      // that one goes with the settings
                        out.add(new Entry(SharedDesigns.time(r), by, Kind.DESIGN, (Json.bool(new java.util.LinkedHashMap<>(r.data()), "off", false) ? "thôi dùng chung mẫu xuất file "
                                : "đặt mẫu xuất file cho cả nhóm dùng: ") + Json.str(spec, "name", ""), r.id()));
                    }
                }
                default -> {
                }
            }
        }
        out.sort(Comparator.comparingLong(Entry::at).reversed());
        return out;
    }

    /** Changes made by others after {@code seenAt}. */
    public static List<Entry> unseen(List<Entry> all, long seenAt, String me, ProjectConfig cfg) {
        String m = cfg.canonical(me);
        List<Entry> out = new ArrayList<>();
        for (Entry e : all) {
            if (e.at() > seenAt && !Text.nz(e.by()).equalsIgnoreCase(m)) {
                out.add(e);
            }
        }
        return out;
    }
}
