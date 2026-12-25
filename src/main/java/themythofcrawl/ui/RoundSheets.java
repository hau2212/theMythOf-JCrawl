package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.export.AccountSheets;
import themythofcrawl.export.Given;
import themythofcrawl.export.Given.Count;
import themythofcrawl.export.Given.Say;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;
import themythofcrawl.project.Columns;
import themythofcrawl.project.SheetDef.Type;
import themythofcrawl.server.Reconcile;
import themythofcrawl.server.RoundStore;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.TrackingConfig;

/** The sheets of a round of the server (V_11.7): what is there is the result that counts. */
final class RoundSheets {
    private RoundSheets() {
    }

    private static Given of(Type t, Given.Rows rows, int... widths) {
        return rows.of(Columns.of(t), widths);
    }

    private static String key(ServerItem i) {
        return "srv:" + i.id();
    }

    private static boolean ok(ServerItem i) {
        return i.statusCode() >= 200 && i.statusCode() < 300;
    }

    private static Object who(String user) {
        return user.isEmpty() ? new Say("(không rõ)") : user;
    }

    /** @param r null = it was not compared with the extension yet; then the sheets about that are missing, as is the one about the standard file without one */
    static Map<Type, Given> of(TrackingConfig c, List<ServerItem> items, Reconcile.Result r, List<RoundStore.Change> changes, Engine e) {
        Map<Type, Given> out = new EnumMap<>(Type.class);
        out.put(Type.R_OVER, over(c, items, r));
        Given.Rows list = new Given.Rows();
        for (ServerItem i : items) {
            Reconcile.Link l = r == null ? null : r.linkOf(i);
            list.add(key(i), list.size() + 1, i.method(), i.host(), i.pathWithQuery(), i.statusCode(), i.user(), i.name(), i.status(), i.vulnerable() ? "có" : "", i.esCount(),
                    l == null ? "chưa có" : Text.apiLabel(l.gid()), i.time(), i.url(), i.id());
        }
        out.put(Type.R_LIST, of(Type.R_LIST, list, 6, 8, 24, 60, 8, 14, 50, 10, 6, 8, 10, 18, 80, 26));
        out.put(Type.R_PEOPLE, people(items));
        out.put(Type.R_BRANCH, branches(items));
        if (e.targets() != null) {
            out.put(Type.R_FILE, file(items, e.targets(), e));
        }
        if (r != null) {
            compared(out, r, e);
        }
        marked(out, items, r, e);
        Given.Rows ch = new Given.Rows();
        for (RoundStore.Change x : changes) {
            ch.add("", x.kind().label, x.item().method(), x.item().pathWithQuery(), x.by(), new Say(ServerFacts.when(x)), x.before(), x.after());
        }
        out.put(Type.R_CHANGES, of(Type.R_CHANGES, ch, 22, 8, 60, 14, 22, 40, 40));
        return out;
    }

    /** Numbers counted in the list itself, so that what is changed there in Excel counts. */
    private static Given over(TrackingConfig c, List<ServerItem> items, Reconcile.Result r) {
        Given.Rows ov = new Given.Rows();
        ov.add("", "Round", c.round());
        ov.add("", "Lấy lúc", java.time.LocalDateTime.now().toString().replace('T', ' ').substring(0, 16));
        ov.add("", "Tổng API trên server (số được tính)", new Count(Type.R_LIST, List.of("NO", Count.ANY), items.size()));
        ov.add("", "Vulnerable", new Count(Type.R_LIST, List.of("VULN", "có"), (int) items.stream().filter(ServerItem::vulnerable).count()));
        ov.add("", "Chưa đặt tên (name trống)", new Count(Type.R_LIST, List.of("SRV_NAME", ""), (int) items.stream().filter(ServerItem::nameEmpty).count()));
        ov.add("", "Status 2xx", new Count(Type.R_LIST, List.of("CODE", ">=200", "CODE", "<300"), (int) items.stream().filter(RoundSheets::ok).count()));
        ov.add("", "Status 4xx / 5xx", new Count(Type.R_LIST, List.of("CODE", ">=400"), (int) items.stream().filter(i -> i.statusCode() >= 400).count()));
        if (r != null) {
            ov.add("", "API JCrawl đã lên server", r.count(Reconcile.State.SYNCED) + r.count(Reconcile.State.MISMATCH));
            ov.add("", "API JCrawl chưa lên server (chưa được tính)", r.count(Reconcile.State.MISSING));
            ov.add("", "Chỉ có trên server", r.serverOnly().size());
        }
        ov.add("", "", "");
        ov.add("", "Người đẩy", "Số API");
        Map<String, Integer> users = new TreeMap<>();
        items.forEach(i -> users.merge(i.user(), 1, Integer::sum));
        users.forEach((u, n) -> ov.add("", who(u), new Count(Type.R_LIST, List.of("PUSHED_BY", u), n)));
        return ov.of(List.of(), List.of("Mục", "Giá trị"), new int[] {44, 24});
    }

    private static Given people(List<ServerItem> items) {
        Map<String, int[]> per = new TreeMap<>();
        for (ServerItem i : items) {
            int[] a = per.computeIfAbsent(i.user(), x -> new int[5]);
            a[0]++;
            a[1] += ok(i) ? 1 : 0;
            a[2] += i.statusCode() >= 400 ? 1 : 0;
            a[3] += i.vulnerable() ? 1 : 0;
            a[4] += i.nameEmpty() ? 1 : 0;
        }
        Given.Rows rows = new Given.Rows();
        per.forEach((u, a) -> rows.add("who:" + u, who(u), a[0], a[1], a[2], a[3], a[4]));
        return of(Type.R_PEOPLE, rows, 20, 8, 8, 10, 12, 14);
    }

    private static Given branches(List<ServerItem> items) {
        Map<String, List<ServerItem>> br = new TreeMap<>();
        items.forEach(i -> br.computeIfAbsent(i.nameEmpty() ? "" : i.branchPath(), x -> new ArrayList<>()).add(i));
        Given.Rows rows = new Given.Rows();
        // as V_16.19 sorted them: "(chưa đặt tên)" by its first letter
        br.entrySet().stream().sorted(java.util.Comparator.comparing(x -> x.getKey().isEmpty() ? "(chưa đặt tên)" : x.getKey())).forEach(x ->
                x.getValue().forEach(i -> rows.add(key(i), x.getKey().isEmpty() ? new Say("(chưa đặt tên)") : x.getKey(), x.getValue().size(), i.method(), i.pathWithQuery(), i.statusCode(), i.user())));
        return of(Type.R_BRANCH, rows, 60, 12, 8, 60, 8, 14);
    }

    /** The standard file, row by row: is it on the server? */
    private static Given file(List<ServerItem> items, TargetList tl, Engine e) {
        Map<Integer, List<ServerItem>> byRow = new HashMap<>();
        for (ServerItem i : items) {
            TargetEntry m = e.sameApi().row(i.method(), i.pathWithQuery(), new Service(i.host(), i.port(), i.secure()));
            if (m != null) {
                byRow.computeIfAbsent(m.rowNo(), no -> new ArrayList<>()).add(i);
            }
        }
        Given.Rows rows = new Given.Rows();
        for (TargetEntry te : tl.entries()) {
            List<ServerItem> there = byRow.getOrDefault(te.rowNo(), List.of());
            rows.add("file:" + te.methodLabel() + " " + te.path(), te.sttText(), String.join(",", te.methods()), te.path(), new Say(there.isEmpty() ? "Chưa có" : "Có (" + there.size() + ")"),
                    String.join(", ", there.stream().map(ServerItem::user).distinct().toList()),
                    Text.shortPath(String.join(" | ", there.stream().map(i -> i.method() + " " + i.pathWithQuery()).toList()), 300), Text.nz(te.position()));
        }
        return of(Type.R_FILE, rows, 6, 10, 50, 14, 20, 70, 40);
    }

    private static void compared(Map<Type, Given> out, Reconcile.Result r, Engine e) {
        Given.Rows miss = new Given.Rows(), diff = new Given.Rows(), only = new Given.Rows();
        for (Reconcile.GroupState gs : r.groups().values()) {
            ApiGroup g = e.group(gs.gid());
            if (g != null && gs.state() == Reconcile.State.MISSING) {
                miss.add(AccountSheets.key(g), Text.apiLabel(g.gid()), g.method(), g.host(), g.path(), Text.nz(g.branch()));
            } else if (g != null && gs.state() == Reconcile.State.MISMATCH) {
                diff.add(AccountSheets.key(g), Text.apiLabel(g.gid()), g.method(), g.path(), gs.note(), gs.links().size());
            }
        }
        r.serverOnly().forEach(i -> only.add(key(i), i.method(), i.host(), i.pathWithQuery(), i.statusCode(), i.user(), i.name()));
        out.put(Type.R_MISSING, of(Type.R_MISSING, miss, 10, 8, 24, 60, 50));
        out.put(Type.R_ONLY, of(Type.R_ONLY, only, 8, 24, 60, 8, 14, 60));
        out.put(Type.R_DIFF, of(Type.R_DIFF, diff, 10, 8, 60, 40, 14));
    }

    private static String of(Object field, String which) {
        return field instanceof Map<?, ?> m ? String.valueOf(m.get(which)) : "";
    }

    private static void marked(Map<Type, Given> out, List<ServerItem> items, Reconcile.Result r, Engine e) {
        Given.Rows vul = new Given.Rows(), unnamed = new Given.Rows(), hist = new Given.Rows();
        for (ServerItem i : items) {
            Reconcile.Link l = r == null ? null : r.linkOf(i);
            ApiGroup g = l == null ? null : e.group(l.gid());
            if (i.vulnerable()) {
                String who = "";
                for (Map<String, Object> h : i.history()) {
                    if (h.containsKey("vulnerable") && h.get("updated_by") instanceof Map<?, ?>) {
                        who = of(h.get("updated_by"), "new");
                    }
                }
                vul.add(key(i), i.method(), i.pathWithQuery(), i.statusCode(), i.user(), who, i.name());
            }
            if (i.nameEmpty()) {
                unnamed.add(key(i), i.method(), i.pathWithQuery(), i.user(), g == null ? "" : Text.nz(g.branch()));
            }
            for (Map<String, Object> h : i.history()) {
                for (Map.Entry<String, Object> en : h.entrySet()) {
                    if (!en.getKey().equals("updated_at") && !en.getKey().equals("updated_by")) {
                        Object now = en.getValue() instanceof Map<?, ?> m ? m.get("new") : en.getValue();
                        hist.add("", of(h.get("updated_at"), "new"), of(h.get("updated_by"), "new"), i.method(), i.pathWithQuery(), en.getKey(), Text.shortPath(of(en.getValue(), "old"), 200),
                                Text.shortPath(String.valueOf(now), 200));
                    }
                }
            }
        }
        out.put(Type.R_VULN, of(Type.R_VULN, vul, 8, 60, 8, 14, 14, 50));
        out.put(Type.R_UNNAMED, of(Type.R_UNNAMED, unnamed, 8, 60, 14, 60));
        out.put(Type.R_HISTORY, of(Type.R_HISTORY, hist, 22, 12, 8, 50, 14, 40, 40));
    }
}
