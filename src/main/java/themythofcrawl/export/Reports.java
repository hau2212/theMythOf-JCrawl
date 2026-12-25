package themythofcrawl.export;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

import themythofcrawl.core.Audit;
import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Branch;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.RoleResult;

/** Which rows of the standard file have what, the text report and the JSON of the results. What goes into Excel: {@link AccountSheets}. */
public final class Reports {
    private Reports() {
    }

    static List<ApiGroup> byGid(Collection<ApiGroup> groups) {
        List<ApiGroup> out = new ArrayList<>(groups);
        out.sort(Comparator.comparingInt(ApiGroup::gid));
        return out;
    }

    /** Excel row -> APIs captured for it (in API order). */
    public static Map<TargetEntry, List<ApiGroup>> coverage(TargetList targets, Collection<ApiGroup> groups) {
        Map<TargetEntry, List<ApiGroup>> found = new IdentityHashMap<>();
        for (ApiGroup g : byGid(groups)) {
            if (g.target() != null) {
                found.computeIfAbsent(g.target(), k -> new ArrayList<>()).add(g);
            }
        }
        Map<TargetEntry, List<ApiGroup>> out = new LinkedHashMap<>();
        if (targets != null) {
            for (TargetEntry e : targets.entries()) {
                out.put(e, found.getOrDefault(e, List.of()));
            }
        }
        return out;
    }

    /** The number of an API as on the screens, a real number in the file where it is one. */
    static Object number(Function<ApiGroup, String> number, ApiGroup g) {
        String s = Text.nz(number.apply(g));
        return s.matches("\\d{1,9}") ? (Object) Integer.valueOf(s) : s;
    }

    /** Text report: APIs in order under their branches. */
    public static String history(List<Branch> branches, Collection<ApiGroup> groups) {
        List<ApiGroup> gs = byGid(groups);
        List<String> lines = new ArrayList<>();
        String bar = "======================================================================";
        lines.add(bar);
        lines.add(Text.EXT_NAME + " - Báo cáo lịch sử chức năng & API");
        lines.add("Tổng số chức năng (Features): " + branches.size() + " | Tổng số API đã đi qua: " + gs.size());
        lines.add(bar);
        if (branches.isEmpty() && gs.isEmpty()) {
            lines.add("\nChưa có API nào được ghi nhận.");
            return String.join("\n", lines);
        }
        Map<Integer, List<ApiGroup>> byBranch = new TreeMap<>();
        for (ApiGroup g : gs) {
            byBranch.computeIfAbsent(g.branchId(), k -> new ArrayList<>()).add(g);
        }
        List<Integer> seen = new ArrayList<>();
        for (Branch b : branches) {
            seen.add(b.id());
            List<ApiGroup> bg = byBranch.getOrDefault(b.id(), List.of());
            String range = bg.isEmpty() ? "chưa có API"
                    : Text.apiLabel(bg.get(0).gid()) + " .. " + Text.apiLabel(bg.get(bg.size() - 1).gid());
            lines.add("");
            lines.add("[*] " + b.label() + " (Số lượng API: " + bg.size() + " | " + range + " | Đánh giá: "
                    + Audit.branch(bg).summary() + " | Lúc: " + b.created() + ")");
            lines.add("-".repeat(70));
            if (bg.isEmpty()) {
                lines.add(" (Chưa có API nào trong chức năng này)");
                continue;
            }
            int idx = 1;
            for (ApiGroup g : bg) {
                lines.add("   " + idx++ + ". " + Text.apiLabel(g.gid()) + " [" + Text.groupId(g.gid()) + "]  " + g.method()
                        + " " + g.protocol() + "://" + g.host() + ":" + g.port() + g.path() + " (Orig Status="
                        + (g.origStatus() == null ? "-" : g.origStatus()) + ", Orig Len="
                        + (g.origLength() == null ? "-" : g.origLength()) + " | " + g.results().size() + " vai trò): ["
                        + Audit.summary(g) + "]");
                List<String> replayed = new ArrayList<>();
                for (RoleResult r : g.results()) {
                    if (r.status() != null || ResultState.ERROR.equals(r.state())) {
                        replayed.add(r.roleName() + ":" + (r.status() != null ? r.status() : "ERR") + "(len=" + r.length() + ")");
                    }
                }
                if (!replayed.isEmpty()) {
                    lines.add("      Kết quả gửi lại: " + String.join(", ", replayed));
                }
            }
        }
        for (Map.Entry<Integer, List<ApiGroup>> e : byBranch.entrySet()) {
            if (seen.contains(e.getKey())) {
                continue;
            }
            lines.add("");
            lines.add("[*] " + Text.featureLabel(e.getKey(), "") + " (Số lượng API: " + e.getValue().size() + ")");
            int idx = 1;
            for (ApiGroup g : e.getValue()) {
                lines.add("   " + idx++ + ". " + Text.apiLabel(g.gid()) + " [" + Text.groupId(g.gid()) + "]  " + g.method()
                        + " " + g.path());
            }
        }
        return String.join("\n", lines);
    }

    /** Branches, APIs and per-role status / length metrics as JSON. */
    public static String matrixJson(Collection<ApiGroup> groups, List<Branch> branches) {
        List<ApiGroup> gs = byGid(groups);
        List<Object> items = new ArrayList<>();
        for (ApiGroup g : gs) {
            List<Object> roles = new ArrayList<>();
            for (RoleResult r : g.results()) {
                Map<String, Object> rm = new LinkedHashMap<>();
                rm.put("role", r.roleName());
                rm.put("state", r.state());
                rm.put("status", r.status());
                rm.put("length", r.length());
                rm.put("delta_vs_orig", r.length() != null && g.baseLength() != null ? r.length() - g.baseLength() : null);
                rm.put("audit_level", Audit.level(g, r).name());
                rm.put("audit_note", Audit.badge(g, r));
                rm.put("elapsed_ms", r.elapsedMs());
                rm.put("sends", r.sentCount());
                rm.put("repeater_tab", r.tabName());
                rm.put("error", Text.blank(r.error()) ? null : r.error());
                roles.add(rm);
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("api_number", g.gid());
            m.put("api_label", Text.apiLabel(g.gid()));
            m.put("group_id", Text.groupId(g.gid()));
            m.put("feature_id", g.branchId());
            m.put("feature_name", g.branch());
            m.put("feature_label", Text.featureLabel(g.branchId(), g.branch()));
            m.put("audit_level", Audit.level(g).name());
            m.put("audit_summary", Audit.summary(g));
            m.put("source", g.source());
            m.put("created", g.created());
            m.put("method", g.method());
            m.put("url", g.url());
            m.put("host", g.host());
            m.put("port", g.port());
            m.put("protocol", g.protocol());
            m.put("path", g.path());
            m.put("orig_status", g.origStatus());
            m.put("orig_length", g.origLength());
            m.put("role_count", g.results().size());
            m.put("roles", roles);
            items.add(m);
        }
        List<Object> feats = new ArrayList<>();
        for (Branch b : branches) {
            List<ApiGroup> bg = gs.stream().filter(g -> g.branchId() == b.id()).toList();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("feature_id", b.id());
            m.put("name", b.name());
            m.put("label", b.label());
            m.put("created", b.created());
            m.put("api_count", bg.size());
            Audit.Verdict v = Audit.branch(bg);
            m.put("audit_level", v.level().name());
            m.put("audit_summary", v.summary());
            m.put("apis", bg.stream().map(g -> Text.apiLabel(g.gid())).toList());
            feats.add(m);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("extension", Text.EXT_NAME);
        root.put("version", 1);
        root.put("feature_count", feats.isEmpty() ? gs.stream().map(ApiGroup::branchId).distinct().count() : feats.size());
        root.put("api_count", items.size());
        root.put("features", feats);
        root.put("groups", items);
        return Json.pretty(root);
    }
}
