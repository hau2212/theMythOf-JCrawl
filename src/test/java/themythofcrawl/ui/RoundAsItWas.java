package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.server.Reconcile;
import themythofcrawl.server.RoundStore;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.TrackingConfig;

/** The file of a round as V_16.19 made it, to the letter: {@code V1620ExportSameTest} compares with it. Never changed. */
final class RoundAsItWas {
    static final String LIST = "Danh sách server";

    private RoundAsItWas() {
    }

    static byte[] build(TrackingConfig c, List<ServerItem> items, Reconcile.Result r, List<RoundStore.Change> changes, Engine e)
            throws java.io.IOException {
        List<Xlsx.OutSheet> out = new ArrayList<>();
        int n = items.size();
        String L = "'" + LIST + "'!";
        String rng = "2:" + (n + 1);
        // ---- Tổng quan: formulas on the list, so edits in Excel recount
        List<List<Object>> ov = new ArrayList<>();
        ov.add(List.of("Round", c.round()));
        ov.add(List.of("Lấy lúc", java.time.LocalDateTime.now().toString().replace('T', ' ').substring(0, 16)));
        ov.add(List.of("Tổng API trên server (số được tính)", Xlsx.Formula.of("COUNTA(" + L + "A" + rng.replace(":", ":A") + ")", n)));
        int vuln = (int) items.stream().filter(ServerItem::vulnerable).count();
        int noName = (int) items.stream().filter(ServerItem::nameEmpty).count();
        ov.add(List.of("Vulnerable", Xlsx.Formula.of("COUNTIF(" + L + "I2:I" + (n + 1) + ",\"có\")", vuln)));
        ov.add(List.of("Chưa đặt tên (name trống)", Xlsx.Formula.of("COUNTBLANK(" + L + "G2:G" + (n + 1) + ")", noName)));
        int c2 = (int) items.stream().filter(i -> i.statusCode() >= 200 && i.statusCode() < 300).count();
        int c4 = (int) items.stream().filter(i -> i.statusCode() >= 400).count();
        ov.add(List.of("Status 2xx", Xlsx.Formula.of("COUNTIFS(" + L + "E2:E" + (n + 1) + ",\">=200\"," + L + "E2:E" + (n + 1) + ",\"<300\")", c2)));
        ov.add(List.of("Status 4xx / 5xx", Xlsx.Formula.of("COUNTIF(" + L + "E2:E" + (n + 1) + ",\">=400\")", c4)));
        if (r != null) {
            ov.add(List.of("API JCrawl đã lên server", r.count(Reconcile.State.SYNCED) + r.count(Reconcile.State.MISMATCH)));
            ov.add(List.of("API JCrawl chưa lên server (chưa được tính)", r.count(Reconcile.State.MISSING)));
            ov.add(List.of("Chỉ có trên server", r.serverOnly().size()));
        }
        ov.add(List.of("", ""));
        ov.add(List.of("Người đẩy", "Số API"));
        Map<String, Integer> users = new TreeMap<>();
        for (ServerItem i : items) {
            users.merge(i.user().isEmpty() ? "(không rõ)" : i.user(), 1, Integer::sum);
        }
        users.forEach((k, v) -> ov.add(List.of(k, Xlsx.Formula.of("COUNTIF(" + L + "F2:F" + (n + 1) + ",\"" + k.replace("\"", "") + "\")", v))));
        out.add(new Xlsx.OutSheet("Tổng quan", List.of("Mục", "Giá trị"), ov, new int[] {44, 24}));

        // ---- the list, in server order
        List<List<Object>> rows = new ArrayList<>();
        int k = 0;
        for (ServerItem i : items) {
            Reconcile.Link l = r == null ? null : r.linkOf(i);
            rows.add(List.of(++k, i.method(), i.host(), i.pathWithQuery(), i.statusCode(), i.user(), i.name(), i.status(),
                    i.vulnerable() ? "có" : "", i.esCount(), l == null ? "chưa có" : Text.apiLabel(l.gid()), i.time(), i.url(), i.id()));
        }
        out.add(new Xlsx.OutSheet(LIST, List.of("#", "Method", "Host", "Path", "Status", "Người đẩy", "Vị trí (name)", "Trạng thái",
                "Vuln", "Lần gửi", "JCrawl", "Thời gian", "URL", "ID server"), rows, new int[] {6, 8, 24, 60, 8, 14, 50, 10, 6, 8, 10, 18, 80, 26}));

        // ---- per person
        List<List<Object>> per = new ArrayList<>();
        Map<String, int[]> pu = new TreeMap<>();
        for (ServerItem i : items) {
            int[] a = pu.computeIfAbsent(i.user().isEmpty() ? "(không rõ)" : i.user(), x -> new int[5]);
            a[0]++;
            a[1] += i.statusCode() >= 200 && i.statusCode() < 300 ? 1 : 0;
            a[2] += i.statusCode() >= 400 ? 1 : 0;
            a[3] += i.vulnerable() ? 1 : 0;
            a[4] += i.nameEmpty() ? 1 : 0;
        }
        pu.forEach((u, a) -> per.add(List.of(u, a[0], a[1], a[2], a[3], a[4])));
        out.add(new Xlsx.OutSheet("Theo người", List.of("Người đẩy", "API", "2xx", "4xx/5xx", "Vulnerable", "Chưa đặt tên"), per,
                new int[] {20, 8, 8, 10, 12, 14}));

        // ---- per branch
        Map<String, List<ServerItem>> br = new TreeMap<>();
        for (ServerItem i : items) {
            br.computeIfAbsent(i.nameEmpty() ? "(chưa đặt tên)" : i.branchPath(), x -> new ArrayList<>()).add(i);
        }
        List<List<Object>> brows = new ArrayList<>();
        br.forEach((b, l) -> {
            for (ServerItem i : l) {
                brows.add(List.of(b, l.size(), i.method(), i.pathWithQuery(), i.statusCode(), i.user()));
            }
        });
        out.add(new Xlsx.OutSheet("Theo nhánh", List.of("Nhánh (name)", "Số API nhánh", "Method", "Path", "Status", "Người đẩy"), brows,
                new int[] {60, 12, 8, 60, 8, 14}));

        // ---- standard Excel x server
        TargetList tl = e.targets();
        if (tl != null) {
            List<List<Object>> xs = new ArrayList<>();
            java.util.Map<Integer, List<ServerItem>> byRow = new java.util.HashMap<>();
            for (ServerItem i : items) {
                TargetEntry m = e.sameApi().row(i.method(), i.pathWithQuery(), new themythofcrawl.model.Service(i.host(), i.port(), i.secure()));
                if (m != null) {
                    byRow.computeIfAbsent(m.rowNo(), no -> new ArrayList<>()).add(i);
                }
            }
            for (TargetEntry te : tl.entries()) {
                List<String> where = new ArrayList<>();
                List<String> who = new ArrayList<>();
                for (ServerItem i : byRow.getOrDefault(te.rowNo(), List.of())) {
                    where.add(i.method() + " " + i.pathWithQuery());
                    if (!who.contains(i.user())) {
                        who.add(i.user());
                    }
                }
                xs.add(List.of(te.sttText(), String.join(",", te.methods()), te.path(), where.isEmpty() ? "Chưa có" : "Có (" + where.size() + ")",
                        String.join(", ", who), Text.shortPath(String.join(" | ", where), 300), Text.nz(te.position())));
            }
            out.add(new Xlsx.OutSheet("Excel chuẩn x Server", List.of("STT", "Method", "Path (Excel)", "Trên server", "Người đẩy",
                    "Dòng server", "Vị trí"), xs, new int[] {6, 10, 50, 14, 20, 70, 40}));
        }

        if (r != null) {
            List<List<Object>> miss = new ArrayList<>();
            List<List<Object>> diff = new ArrayList<>();
            for (Reconcile.GroupState gs : r.groups().values()) {
                ApiGroup g = e.group(gs.gid());
                if (g == null) {
                    continue;
                }
                if (gs.state() == Reconcile.State.MISSING) {
                    miss.add(List.of(Text.apiLabel(g.gid()), g.method(), g.host(), g.path(), Text.nz(g.branch())));
                } else if (gs.state() == Reconcile.State.MISMATCH) {
                    diff.add(List.of(Text.apiLabel(g.gid()), g.method(), g.path(), gs.note(), gs.links().size()));
                }
            }
            out.add(new Xlsx.OutSheet("Chưa lên server", List.of("API", "Method", "Host", "Path", "Nhánh JCrawl"), miss, new int[] {10, 8, 24, 60, 50}));
            List<List<Object>> only = new ArrayList<>();
            for (ServerItem i : r.serverOnly()) {
                only.add(List.of(i.method(), i.host(), i.pathWithQuery(), i.statusCode(), i.user(), i.name()));
            }
            out.add(new Xlsx.OutSheet("Chỉ có trên server", List.of("Method", "Host", "Path", "Status", "Người đẩy", "Vị trí (name)"), only,
                    new int[] {8, 24, 60, 8, 14, 60}));
            out.add(new Xlsx.OutSheet("Lệch", List.of("API", "Method", "Path", "Khác nhau", "Số dòng server"), diff, new int[] {10, 8, 60, 40, 14}));
        }
        List<List<Object>> vul = new ArrayList<>();
        List<List<Object>> unnamed = new ArrayList<>();
        List<List<Object>> hist = new ArrayList<>();
        for (ServerItem i : items) {
            Reconcile.Link l = r == null ? null : r.linkOf(i);
            ApiGroup g = l == null ? null : e.group(l.gid());
            if (i.vulnerable()) {
                String who = "";
                for (Map<String, Object> h : i.history()) {
                    if (h.containsKey("vulnerable") && h.get("updated_by") instanceof Map<?, ?> ub) {
                        who = String.valueOf(ub.get("new"));
                    }
                }
                vul.add(List.of(i.method(), i.pathWithQuery(), i.statusCode(), i.user(), who, i.name()));
            }
            if (i.nameEmpty()) {
                unnamed.add(List.of(i.method(), i.pathWithQuery(), i.user(), g == null ? "" : Text.nz(g.branch())));
            }
            for (Map<String, Object> h : i.history()) {
                Object at = h.get("updated_at") instanceof Map<?, ?> m ? m.get("new") : "";
                Object by = h.get("updated_by") instanceof Map<?, ?> m ? m.get("new") : "";
                for (Map.Entry<String, Object> en : h.entrySet()) {
                    if (en.getKey().equals("updated_at") || en.getKey().equals("updated_by")) {
                        continue;
                    }
                    Object o = en.getValue() instanceof Map<?, ?> m ? m.get("old") : "";
                    Object nn = en.getValue() instanceof Map<?, ?> m ? m.get("new") : en.getValue();
                    hist.add(List.of(String.valueOf(at), String.valueOf(by), i.method(), i.pathWithQuery(), en.getKey(),
                            Text.shortPath(String.valueOf(o), 200), Text.shortPath(String.valueOf(nn), 200)));
                }
            }
        }
        out.add(new Xlsx.OutSheet("Vulnerable", List.of("Method", "Path", "Status", "Người đẩy", "Ai đặt", "Vị trí"), vul,
                new int[] {8, 60, 8, 14, 14, 50}));
        out.add(new Xlsx.OutSheet("Cần đặt tên", List.of("Method", "Path", "Người đẩy", "Gợi ý (nhánh JCrawl)"), unnamed,
                new int[] {8, 60, 14, 60}));
        out.add(new Xlsx.OutSheet("Lịch sử", List.of("Lúc", "Ai", "Method", "Path", "Trường", "Cũ", "Mới"), hist,
                new int[] {22, 12, 8, 50, 14, 40, 40}));
        List<List<Object>> ch = new ArrayList<>();
        for (RoundStore.Change x : changes) {
            ch.add(List.of(x.kind().label, x.item().method(), x.item().pathWithQuery(), x.by(), ServerFacts.when(x), x.before(), x.after()));
        }
        out.add(new Xlsx.OutSheet("Thay đổi", List.of("Thay đổi", "Method", "Path", "Ai", "Lúc", "Trước", "Sau"), ch,
                new int[] {22, 8, 60, 14, 22, 40, 40}));
        return Xlsx.write(out);
    }
}
