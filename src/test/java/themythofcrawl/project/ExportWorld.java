package themythofcrawl.project;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.excel.TargetList;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.QaItem;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/** V_16.18: a project with something of everything a file can hold, always the same, and what a file says as plain text. */
public final class ExportWorld {
    static final long AT = 1_777_863_721_000L;

    public final ProjectData data;
    public final ProjectStore store;
    /** The workspace of the first account, the one of the second. */
    final Path admin, child;

    private ExportWorld(ProjectData data, ProjectStore store, Path admin, Path child) {
        this.data = data;
        this.store = store;
        this.admin = admin;
        this.child = child;
    }

    /** The project as it is by now. */
    public ProjectData again() {
        return ProjectData.build(store.config(), ProjectData.loadLocal(child), store.records(), "An");
    }

    /** V_16.20: the files made until now were made some days ago. */
    public static void sleep(ProjectStore store, int days) throws Exception {
        try (java.util.stream.Stream<Path> l = java.nio.file.Files.walk(store.dir().resolve(themythofcrawl.export.LastExports.DIR))) {
            for (Path f : l.filter(java.nio.file.Files::isRegularFile).toList()) {
                String n = f.getFileName().toString();
                long at = Long.parseLong(n.replaceAll(".*_(\\d+)\\.json\\.gz", "$1"));
                java.nio.file.Files.move(f, f.resolveSibling(n.replace("_" + at, "_" + (at - days * 24 * 3600_000L))));
            }
        }
    }

    /** One of the accounts does something more. */
    static void more(Path workspace, java.util.function.Consumer<Engine> does) throws Exception {
        Engine b = V110ProjectTest.engine();
        b.open(new FileStorage(workspace, workspace.getFileName().toString()));
        does.accept(b);
        b.flush();
        b.close();
    }

    /** Two accounts, a list of five APIs, an API of each kind outside it, questions of every state, notes, bugs, marks. */
    public static ExportWorld open(Path dir) throws Exception {
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        Engine a = V110ProjectTest.engine();
        FileStorage admin = ws.start("p", "Shop");
        a.open(admin);
        Workspaces.setMeta(admin.dir(), "account", "Quản lý");
        a.setTargets(TargetList.fromRows(List.of(List.of("STT", "PROTOCOL", "PATH", "VỊ TRÍ"),
                List.of("1", "GET", "/api/users/{id}", "Người dùng"), List.of("2", "GET", "/api/admin/stats", "Quản trị"),
                List.of("3", "GET", "/api/orders", "Đơn hàng"), List.of("4", "POST", "/api/orders", "Đơn hàng"),
                List.of("5", "DELETE", "/api/orders/{id}", "Đơn hàng")), "chuan.xlsx", "S").loadedAt(AT));
        a.setDestination("Người dùng");
        ApiGroup users = V110ProjectTest.cap(a, "GET", "/api/users/15", 200);
        ApiGroup stats = V110ProjectTest.cap(a, "GET", "/api/admin/stats", 200);
        ApiGroup orders = V110ProjectTest.cap(a, "POST", "/api/orders", 500);
        V110ProjectTest.cap(a, "GET", "/api/profile", 200);
        String img = a.addQaImage(users, V110ProjectTest.png(600, 400)), img2 = a.addQaImage(users, V110ProjectTest.png(300, 200));
        a.putQa(users, new QaItem("qa-0000000001", QaItem.Kind.QA, "User thường xem được user khác?\nCó đúng thiết kế không?",
                List.of(new QaItem.QaImage(img, QaItem.QaImage.Role.STEP, 1, "Đăng nhập bằng B", "Tài khoản staff", ""),
                        new QaItem.QaImage(img2, QaItem.QaImage.Role.ACTUAL, 0, "Thấy dữ liệu user 15", "", "")),
                "", QaItem.Status.OPEN, "A", "An", AT, "", 0L, QaItem.Severity.HIGH, QaItem.AskTo.CUSTOMER, "2026-06-01",
                List.of(new QaItem.Msg("An", AT, "nội bộ: xem lại với Bình", false, false), new QaItem.Msg("Khách", AT, "đang kiểm tra", true, true)),
                AT, "Can a normal user read another user?", 0));
        a.putQa(stats, new QaItem("qa-0000000002", QaItem.Kind.QA, "Số liệu \"thống kê\" lấy ở đâu <web> & app?", List.of(), "Lấy từ kho dữ liệu",
                QaItem.Status.ANSWERED, "A", "Bình", AT + 1000, "Chị Hoa", AT + 5000, QaItem.Severity.LOW, QaItem.AskTo.DEV, "", List.of(), AT, "", 0));
        a.putQa(orders, new QaItem("in-0000000003", QaItem.Kind.INFO, "Trả 500 khi giỏ trống", List.of(), "", QaItem.Status.OPEN, "A", "An", AT + 2000, "", 0L,
                QaItem.Severity.MEDIUM, QaItem.AskTo.PIC, "", List.of(), AT, "", 0));
        a.putBug(orders, new BugMark("bug-1", BugMark.Type.LEAK, BugMark.Severity.HIGH, null, "", "lộ stack trace", "An", AT));
        a.flush();
        FileStorage child = ws.createChild(admin.dir(), "staff", a.templateStateJson());
        Workspaces.setMeta(child.dir(), "letter", "B");
        Workspaces.setMeta(child.dir(), "account", "Nhân viên");
        Engine b = V110ProjectTest.engine();
        b.open(child);
        b.setDestination("Người dùng");
        ApiGroup bu = V110ProjectTest.cap(b, "GET", "/api/users/99", 200);
        V110ProjectTest.cap(b, "GET", "/api/admin/stats", 403);
        V110ProjectTest.cap(b, "GET", "/api/orders", 200);
        V110ProjectTest.cap(b, "GET", "/api/staff/only", 200);
        b.putQa(bu, new QaItem("qa-0000000004", QaItem.Kind.QA, "=1+1 có phải công thức không?", List.of(), "", QaItem.Status.SENT, "B", "Bình", AT + 3000, "", 0L,
                QaItem.Severity.MEDIUM, QaItem.AskTo.CUSTOMER, "", List.of(), AT, "", 0));
        b.flush();
        a.close();
        b.close();
        ProjectStore st = ProjectStore.open(ProjectStore.projectDirOf(child.dir()));
        ProjectConfig c = st.config();
        c.name = "Cửa hàng ABC";
        c.me = "An";
        List<ProjectData.LocalAccount> locals = ProjectData.loadLocal(child.dir());
        ProjectData d = ProjectData.build(c, locals, st.records(), "An");
        ProjectData.Row del = d.rows().stream().filter(r -> r.method.equals("DELETE")).findFirst().orElseThrow();
        st.mark(del.id, "B", AccStatus.OOS, "không có quyền theo thiết kế", "An", "JCrawl");
        st.rowNote(del.id, "chỉ quản lý xóa được", "An");
        return new ExportWorld(ProjectData.build(c, locals, st.records(), "An"), st, admin.dir(), child.dir());
    }

    /** Every kind of sheet, also those that are not there from the start. */
    static List<SheetDef> everySheet() {
        List<SheetDef> l = new ArrayList<>(SheetDef.defaults());
        l.add(new SheetDef("f1", "Còn thiếu của B", SheetDef.Type.FILTER, "", "missing:B", "Q&A", true));
        l.add(new SheetDef("b1", "Ghi tay", SheetDef.Type.BLANK, "", "", "", true));
        l.add(new SheetDef("a1", "Chỉ B", SheetDef.Type.ACCOUNT, "B", "", "Nộp khách hàng", true));
        l.add(new SheetDef("t2", "Tổng hợp", SheetDef.Type.DIFF, "", "", "", true));
        l.add(new SheetDef("off", "Tắt", SheetDef.Type.LOG, "", "", "", false));
        return l;
    }

    static List<Map<String, Object>> log() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("t", "2026-05-04T03:02:01");
        m.put("by", "An");
        m.put("k", "mark");
        m.put("id", "x|B");
        m.put("d", "OOS");
        return List.of(m);
    }

    static String masked(String s) {
        return s.replaceAll("\\d{4}-\\d{2}-\\d{2}[ T]\\d{2}:\\d{2}(:\\d{2})?", "<lúc>");
    }

    /** All a table holds, one line for each cell that says something. */
    static String text(List<ProjectWorkbook.Table> tables) {
        StringBuilder x = new StringBuilder();
        for (ProjectWorkbook.Table t : tables) {
            x.append("## ").append(t.name()).append(" | ").append(t.type()).append(" | tiêu đề ").append(t.headerRow()).append(" | ẩn ").append(new java.util.TreeSet<>(t.hidden()))
                    .append(" | rộng ").append(java.util.Arrays.toString(t.widths())).append(" | cao ").append(new TreeMap<>(t.heights()))
                    .append(" | sửa được ").append(new TreeMap<>(t.editable())).append('\n');
            x.append("H ").append(String.join(" | ", t.header())).append('\n');
            for (int r = 0; r < t.rows().size(); r++) {
                x.append(r);
                for (Object o : t.rows().get(r)) {
                    x.append(" | ").append(cell(o));
                }
                x.append('\n');
            }
            for (Xlsx.Picture p : t.pictures()) {
                x.append("P ").append(p.row()).append(',').append(p.col()).append(' ').append(p.ext()).append(' ').append(p.widthPx()).append('x').append(p.heightPx())
                        .append(" +").append(p.offsetYPx()).append('\n');
            }
            if (t.chart() != null) {
                x.append("C ").append(t.chart().title()).append(' ').append(t.chart().categories()).append(' ')
                        .append(t.chart().series().stream().map(s -> String.join(" = ", s)).toList()).append(' ').append(t.chart().fromCol()).append(',')
                        .append(t.chart().fromRow()).append(',').append(t.chart().toCol()).append(',').append(t.chart().toRow()).append('\n');
            }
        }
        return masked(x.toString());
    }

    private static String cell(Object o) {
        return switch (o) {
            case null -> "null";
            case Xlsx.StyledCell s -> "[" + s.tone() + "]" + cell(s.value());
            case Xlsx.Formula f -> "=" + f.expr() + " -> " + f.cached() + " " + f.tone();
            case String s -> s.replace("\n", "\\n");
            default -> o.getClass().getSimpleName().charAt(0) + ":" + o;
        };
    }

    /** The parts of the file itself, without the styles. */
    static String parts(byte[] xlsx) throws Exception {
        Map<String, String> all = new TreeMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                byte[] b = z.readAllBytes();
                if (e.getName().startsWith("xl/media/")) {
                    all.put(e.getName(), "ảnh");                // how a picture is packed is up to the Java it runs on
                } else if (!e.getName().equals("xl/styles.xml")) {
                    byte[] h = java.security.MessageDigest.getInstance("SHA-256")
                            .digest(masked(new String(b, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8));
                    all.put(e.getName(), Base64.getUrlEncoder().encodeToString(h).substring(0, 16));
                }
            }
        }
        StringBuilder x = new StringBuilder();
        all.forEach((k, v) -> x.append(k).append(' ').append(v).append('\n'));
        return x.toString();
    }
}
