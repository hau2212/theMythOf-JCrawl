package themythofcrawl.ui;

import java.io.IOException;
import java.net.URI;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;

import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetList;
import themythofcrawl.project.Invite;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectConfig.Member;
import themythofcrawl.project.ProjectConfig.Role;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.ProjectSync;
import themythofcrawl.project.SheetHub;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/**
 * V_16.21: what the window "Làm chung" does to the open project: its name, the sheet of the team, the people, an invite; and joining with one.
 * What cannot be done is said by the text of an {@link IllegalArgumentException}.
 */
final class TeamDesk {
    private final MainPanel ui;
    /** The project it was opened for: another one may be opened while the window stands there. It may also move to another folder. */
    private final String of;

    TeamDesk(MainPanel ui) {
        this.ui = ui;
        of = ui.project.ready() ? ui.project.config().id : null;
    }

    /** Still the same project. */
    boolean here() {
        return of != null && ui.project.ready() && of.equals(ui.project.config().id);
    }

    ProjectConfig cfg() {
        if (!here()) {
            throw new IllegalArgumentException("Bạn vừa mở dự án khác. Đóng cửa sổ này rồi mở lại.");
        }
        return ui.project.config();
    }

    private String me() {
        return ui.project.me();
    }

    /** Whoever makes a project nobody manages yet is its PIC; where there is one already nobody becomes it by saving something. */
    private void manager(ProjectConfig c) {
        if (c.member(me()) == null && c.pic().isEmpty()) {
            c.putMember(new Member(me(), Role.PIC, List.of(ui.project.myLetter()), ""));
        }
    }

    // ------------------------------------------------------------------ the project
    /** EDT. The name of the project (PIC) and the user's own. */
    void names(String project, String mine) {
        ProjectConfig c = cfg();
        String p = Text.nz(project).trim(), n = Text.nz(mine).trim();
        if (p.isEmpty()) {
            throw new IllegalArgumentException("Gõ tên dự án trước.");
        }
        if (n.isEmpty()) {
            throw new IllegalArgumentException("Gõ tên của bạn trước, để cả nhóm biết ai làm.");
        }
        if (!p.equals(c.name) && !ui.project.canManage()) {
            throw new IllegalArgumentException("Chỉ PIC và PIC phụ đổi được tên dự án.");
        }
        if (!n.equals(me())) {
            String no = ui.project.rename(me(), n);                // what was done under the old name comes along, on every computer
            if (no != null) {
                throw new IllegalArgumentException(no + ".");
            }
        }
        manager(c);
        c.name = p;
        ui.project.saveConfig("Cài đặt dự án");
    }

    // ------------------------------------------------------------------ the sheet
    /** Why this cannot be the address of the script, null = it can. */
    static String wrongAddress(String url) {
        String u = Text.nz(url).trim();
        if (u.isEmpty()) {
            return "Dán địa chỉ ứng dụng web vào ô trên.";
        }
        URI a;
        try {
            a = URI.create(u);
        } catch (IllegalArgumentException e) {
            return "Địa chỉ này có ký tự lạ. Chép lại từ Google.";
        }
        String h = Text.nz(a.getHost()).toLowerCase(Locale.ROOT), p = Text.nz(a.getPath());
        if (h.isEmpty() || !"https".equalsIgnoreCase(a.getScheme()) && !h.equals("127.0.0.1")) {
            return "Địa chỉ phải bắt đầu bằng https://.";
        }
        if (h.equals("docs.google.com") || h.equals("sheets.google.com")) {
            return "Đây là địa chỉ của Sheet. Cần địa chỉ ứng dụng web, có được sau khi Triển khai, kết thúc bằng /exec.";
        }
        if (p.endsWith("/dev")) {
            return "Địa chỉ /dev chỉ mình bạn mở được. Lấy địa chỉ kết thúc bằng /exec.";
        }
        return h.equals("script.google.com") && !p.endsWith("/exec") ? "Địa chỉ ứng dụng web kết thúc bằng /exec. Chép lại từ Google." : null;
    }

    /** Asks the sheet, and only when it answers for this project keeps it and turns the exchange on. Not on the EDT. What to tell the user. */
    String connect(String url, String pass) throws IOException {
        ProjectConfig c = cfg();
        String u = Text.nz(url).trim(), w = Text.nz(pass).trim(), no = wrongAddress(u);
        if (no != null) {
            throw new IllegalArgumentException(no);
        }
        if (w.length() < 8) {
            throw new IllegalArgumentException("Mã dự án cần ít nhất 8 ký tự vì ai có mã cũng ghi được vào Sheet.");
        }
        SheetHub.Hello h = new SheetHub(u, w).hello(c.id, c.name);
        if (!h.project().isEmpty() && !h.project().equals(c.id)) {
            throw new IllegalArgumentException("Sheet này là của dự án khác" + (h.name().isEmpty() ? "" : " (" + h.name() + ")") + ". Tạo Sheet mới cho dự án này.");
        }
        cfg();                                                     // the user may have opened another project meanwhile
        boolean other = !u.equals(c.sheetUrl);
        c.sheetUrl = u;
        c.sheetPass = w;
        c.syncOn = true;
        manager(c);
        ui.project.saveConfig("Google Sheet của nhóm");
        ProjectSync s = ui.project.sync();
        if (other) {
            s.resetSent();
        }
        s.start();
        s.syncSoon();
        return h.created() ? "Đã nối và khóa Sheet bằng mã dự án. Đồng bộ đang bật." : "Đã nối Sheet của dự án " + (h.name().isEmpty() ? c.name : h.name()) + ". Đồng bộ đang bật.";
    }

    /** Stops the exchange with the team; the address stays. Not on the EDT: a cycle that is running is waited for. */
    void disconnect() {
        cfg().syncOn = false;
        ui.project.saveConfig("Tắt đồng bộ với nhóm");
        ui.project.sync().start();
    }

    // ------------------------------------------------------------------ the list
    /** EDT. */
    void list(ProjectConfig.BaselineMode mode, boolean share) {
        ProjectConfig c = cfg();
        if (!ui.project.canManage()) {
            throw new IllegalArgumentException("Chỉ PIC và PIC phụ đổi được phần này.");
        }
        c.baseline = mode;
        c.shareDetails = share;
        TargetList now = ui.engine.targets();
        if (now != null) {
            c.targetsJson = now.toJson();
        }
        ui.project.saveConfig("Danh sách chuẩn: " + mode.label);
    }

    // ------------------------------------------------------------------ the people
    /** Why the user may not change this person, null = may. {@code who} null = somebody new. */
    String hands(Member who, Role to) {
        ProjectConfig c = cfg();
        if (!ui.project.canManage()) {
            return "Chỉ PIC và PIC phụ sửa được danh sách này.";
        }
        boolean high = who != null && who.role() != Role.MEMBER || to != Role.MEMBER;
        boolean same = who != null && who.role() == to;
        return high && !same && !c.isPic(me()) ? "Chỉ PIC giao vai PIC và PIC phụ." : null;
    }

    /**
     * Somebody new ({@code old} null) or changed. EDT.
     *
     * @return takes it back
     */
    Runnable person(String old, String name, Role role, List<String> letters, String note) {
        ProjectConfig c = cfg();
        String n = Text.nz(name).trim();
        Member was = old == null ? null : c.member(old);
        if (n.isEmpty()) {
            throw new IllegalArgumentException("Gõ tên người này trước.");
        }
        String no = hands(was, role);
        if (no != null) {
            throw new IllegalArgumentException(no);
        }
        Member there = c.member(n);
        if (there != null && there != was) {
            throw new IllegalArgumentException("Đã có người tên " + there.name() + " trong nhóm.");
        }
        if (was != null && was.role() == Role.PIC && role != Role.PIC) {
            throw new IllegalArgumentException("Dự án luôn cần một PIC. Giao vai PIC cho người khác thì người này tự thành PIC phụ.");
        }
        manager(c);
        List<Member> before = List.copyOf(c.members);
        boolean renamed = was != null && !was.name().equals(n);
        if (renamed) {
            String wrong = ui.project.rename(was.name(), n);
            if (wrong != null) {
                throw new IllegalArgumentException(wrong + ".");
            }
        }
        c.putMember(new Member(n, role, letters, note));
        ui.project.saveConfig((was == null ? "Thêm " : "Sửa ") + n);
        return () -> {
            if (renamed) {
                ui.project.rename(n, was.name());
            }
            back(before);
        };
    }

    /** What was done under this name stays. EDT. */
    Runnable remove(String name) {
        ProjectConfig c = cfg();
        Member m = c.member(name);
        if (m == null) {
            return () -> { };
        }
        String no = hands(m, Role.MEMBER);
        if (no != null || m.role() == Role.PIC) {
            throw new IllegalArgumentException(m.role() == Role.PIC ? "Dự án luôn cần một PIC. Giao vai PIC cho người khác trước." : no);
        }
        List<Member> before = List.copyOf(c.members);
        c.members(before.stream().filter(x -> x != m).toList());
        ui.project.saveConfig("Bỏ " + m.name() + " khỏi dự án");
        return () -> back(before);
    }

    private void back(List<Member> l) {
        cfg().members(l);
        ui.project.saveConfig("Trả lại danh sách thành viên");
    }

    /** The PIC is away: the deputy takes over. EDT. */
    void takeOver() {
        if (!cfg().takeOverPic(me())) {
            throw new IllegalArgumentException("Chỉ PIC phụ nhận được quyền PIC.");
        }
        ui.project.saveConfig(me() + " nhận quyền PIC");
    }

    // ------------------------------------------------------------------ inviting, joining
    /** Not kept anywhere: it holds the address and the password of the sheet. */
    String invite(String name) {
        ProjectConfig c = cfg();
        Member m = name == null ? null : c.member(name);
        if (m == null) {
            throw new IllegalArgumentException("Chưa có ai để mời. Thêm người ở bước Thành viên.");
        }
        if (c.sheetUrl.isBlank()) {
            throw new IllegalArgumentException("Chưa nối Google Sheet nên mã mời chưa dùng được.");
        }
        if (m.accounts().isEmpty() && m.role() == Role.MEMBER) {
            throw new IllegalArgumentException("Chưa giao tài khoản web nào cho " + m.name() + ". Giao ở bước Thành viên.");
        }
        TargetList now = ui.engine.targets();
        return new Invite(c.id, c.name, c.sheetUrl, c.sheetPass, m.name(), m.role(), m.accounts(), now != null ? now.toJson() : c.targetsJson, System.currentTimeMillis()).encode();
    }

    /** What a pasted code says; the reason when it cannot be used. */
    static Invite read(String code) {
        Invite i = Invite.decode(code);
        if (i.projectId().isBlank() || i.sheetUrl().isBlank() || i.member().isBlank()) {
            throw new IllegalArgumentException("Mã mời này thiếu thông tin. Nhờ PIC tạo mã mới.");
        }
        return i;
    }

    /** What joining has prepared. */
    record Joined(Path workspace, String letter, boolean again) {
    }

    /**
     * The workspace of this person with the settings of the project in it, or the one that was made when the same invite was used before. A
     * project of the same name that is another one is left alone. Nothing is opened yet. Not on the EDT.
     */
    static Joined prepare(Workspaces ws, Invite inv, String folder) throws IOException {
        Path root;
        try {
            root = Path.of(Text.nz(folder).trim().replaceAll("^\"|\"$", ""));
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("Không đọc được đường dẫn thư mục này.");
        }
        if (!root.isAbsolute()) {
            throw new IllegalArgumentException("Gõ đường dẫn đầy đủ của thư mục, hoặc bấm Chọn thư mục.");
        }
        Path base = root.endsWith(Workspaces.FOLDER) ? root : root.resolve(Workspaces.FOLDER);
        Files.createDirectories(base);
        String letter = inv.accounts().isEmpty() ? "B" : inv.accounts().get(0);
        Path project = projectOf(base, inv.projectId());
        if (project == null) {
            project = base.resolve(Workspaces.safe(inv.projectName()));
            for (int n = 2; Files.exists(project); n++) {
                project = base.resolve(Workspaces.safe(inv.projectName()) + " (" + n + ")");
            }
            Files.createDirectories(project);
        }
        ProjectStore store = ProjectStore.open(project);
        ProjectConfig c = store.config();
        c.id = inv.projectId();
        c.name = inv.projectName();
        c.sheetUrl = inv.sheetUrl();
        c.sheetPass = inv.sheetPass();
        c.me = inv.member();
        c.syncOn = true;
        if (inv.targetsJson() != null) {
            c.targetsJson = inv.targetsJson();
        }
        c.putMember(new Member(inv.member(), inv.role(), inv.accounts(), ""));
        store.ensureLayout();
        store.save();
        Path there = Workspaces.inProject(project).stream().map(Workspaces.Info::dir).filter(d -> letter.equalsIgnoreCase(Workspaces.metaValue(d, "letter"))).findFirst().orElse(null);
        boolean again = there != null;
        if (!again) {
            there = ws.createIn(project, inv.projectName(), letter + " - " + inv.member()).dir();
            Workspaces.setMeta(there, "letter", letter);
            Workspaces.setMeta(there, "project_id", inv.projectId());
            Workspaces.setMeta(there, "account", letter);
        }
        ws.setRoot(base.getParent());
        return new Joined(there, letter, again);
    }

    private static Path projectOf(Path base, String id) throws IOException {
        try (DirectoryStream<Path> l = Files.newDirectoryStream(base, d -> Files.isRegularFile(d.resolve(ProjectStore.CONFIG)))) {
            for (Path p : l) {
                if (id.equals(ProjectStore.open(p).config().id)) {
                    return p;
                }
            }
        }
        return null;
    }

    /** Opens it and starts the exchange with the team. EDT. */
    static void enter(MainPanel ui, Joined j, Invite inv) {
        ui.project.close();
        FileStorage st = ui.workspaces.open(j.workspace);
        ui.openWorkspace(st);
        if (inv.targetsJson() != null && ui.engine.targets() == null) {
            try {
                ui.engine.setTargets(TargetList.fromJson(inv.targetsJson()));
            } catch (RuntimeException e) {
                ui.engine.log("Danh sách chuẩn trong mã mời không đọc được, sẽ lấy khi đồng bộ: " + e.getMessage(), null);
            }
        }
        ui.project.workspaceChanged();
        ui.project.syncSoon();
    }

    static String password() {
        String abc = "abcdefghijkmnpqrstuvwxyz23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            sb.append(i > 0 && i % 4 == 0 ? "-" : "").append(abc.charAt(r.nextInt(abc.length())));
        }
        return sb.toString();
    }
}
