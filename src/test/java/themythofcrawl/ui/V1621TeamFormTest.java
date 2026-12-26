package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.project.Invite;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectConfig.Member;
import themythofcrawl.project.ProjectConfig.Role;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.RunningHub;
import themythofcrawl.project.SyncRecord;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.theme.Theme;

/** V_16.21 "Làm chung": the PIC sets the project up, a member joins; the sheet answers as Google's would. */
@ExtendWith(NoHiddenErrors.class)
class V1621TeamFormTest {
    @TempDir
    Path dir;
    private ListWorld w;
    private RunningHub hub;
    private final List<String> said = new ArrayList<>();
    private boolean closed;

    @BeforeEach
    void open() throws Exception {
        w = new ListWorld().open(Files.createDirectories(dir.resolve("pic")));
    }

    @AfterEach
    void close() throws Exception {
        if (hub != null) {
            hub.close();
        }
        w.close();
    }

    /** Does the work where the caller stands. */
    private TeamForm.Frame frame() {
        return new TeamForm.Frame() {
            @Override
            public void say(String text, Function<Theme, Theme.Token> tone) {
                if (!text.isEmpty()) {
                    said.add(text);
                }
            }

            @Override
            public <T> void work(String doing, Callable<T> work, Consumer<T> done) {
                T v;
                try {
                    v = work.call();
                } catch (Exception e) {
                    said.add("Lỗi: " + DialogFrame.message(e));
                    return;
                }
                done.accept(v);
            }

            @Override
            public void close() {
                closed = true;
            }
        };
    }

    private TeamForm form(MainPanel ui) throws Exception {
        TeamForm[] f = {null};
        FakeTracking.edt(() -> f[0] = new TeamForm(ui, frame()));
        return f[0];
    }

    private String last() {
        return said.isEmpty() ? "" : said.get(said.size() - 1);
    }

    private ProjectConfig cfg() {
        return w.t.ui.project.config();
    }

    private TeamForm atStep(int i) throws Exception {
        TeamForm f = form(w.t.ui);
        FakeTracking.edt(() -> {
            ListWorld.texts(f.panel);
            press(f, "Bắt đầu với vai PIC");
            f.list.setSelectedIndex(i);
        });
        return f;
    }

    private static void press(TeamForm f, String words) {
        for (java.awt.Component c : all(f.panel)) {
            if (c instanceof javax.swing.AbstractButton b && words.equals(b.getText())) {
                b.doClick(0);
                return;
            }
        }
        throw new AssertionError("no button " + words);
    }

    private static List<java.awt.Component> all(java.awt.Container c) {
        List<java.awt.Component> l = new ArrayList<>();
        for (java.awt.Component x : c.getComponents()) {
            l.add(x);
            if (x instanceof java.awt.Container k) {
                l.addAll(all(k));
            }
        }
        return l;
    }

    // ------------------------------------------------------------------ what goes on in the window
    @Test
    void whereTheUserStandsAtFirst() throws Exception {
        TeamForm f = form(w.t.ui);
        FakeTracking.edt(() -> {
            assertEquals("start", f.showing());
            assertFalse(f.back.isVisible() || f.next.isVisible() || f.save.isVisible());
            assertNull(f.main(), "nothing for a stray Enter");
            press(f, "Bắt đầu với vai PIC");
            assertEquals("steps", f.showing());
            assertEquals(TeamForm.SHEET, f.list.getSelectedIndex(), "the first that is not done");
            f.back.doClick(0);
            f.back.doClick(0);
            assertEquals(TeamForm.PROJECT, f.list.getSelectedIndex());
            f.back.doClick(0);
            assertEquals("start", f.showing());
            press(f, "Nhập mã mời");
            assertEquals("join", f.showing());
            assertFalse(f.join.isEnabled());
            f.back.doClick(0);
            assertEquals("start", f.showing());
        });
    }

    @Test
    void nameOfTheProjectAndMine() throws Exception {
        TeamForm f = atStep(TeamForm.PROJECT);
        FakeTracking.edt(() -> {
            assertFalse(f.save.isEnabled(), "nothing typed");
            assertEquals(f.next, f.main());
            f.project.setText("  ");
            assertTrue(f.unsaved());
            f.next.doClick(0);
            assertEquals("Gõ tên dự án trước.", last());
            assertEquals(TeamForm.PROJECT, f.list.getSelectedIndex(), "stays where something is wrong");
            f.project.setText("Cửa hàng mới");
            f.mine.setText("An Nguyễn");
            assertEquals(f.save, f.main());
            f.next.doClick(0);
            assertEquals(TeamForm.PLACE, f.list.getSelectedIndex(), "going on saves");
            assertEquals("Cửa hàng mới", cfg().name);
            assertEquals("An Nguyễn", w.t.ui.project.me());
            assertEquals(Role.PIC, cfg().member("An Nguyễn").role());
            assertEquals("An Nguyễn", cfg().canonical("An"), "what was done under the old name is still hers");
        });
    }

    /** A member who opens the steps of the PIC and saves something must not take the project over. */
    @Test
    void aMemberDoesNotBecomePicBySaving() throws Exception {
        w.act(() -> cfg().me = "Bình");
        TeamForm f = atStep(TeamForm.PROJECT);
        FakeTracking.edt(() -> {
            assertFalse(f.project.isEnabled());
            f.mine.setText("Bình B");
            f.save.doClick(0);
            assertEquals("An", cfg().pic());
            f.list.setSelectedIndex(TeamForm.SHEET);
            assertFalse(f.connect.isEnabled());
            f.list.setSelectedIndex(TeamForm.LIST);
            assertFalse(f.modes[0].isEnabled() || f.share.isEnabled());
            f.list.setSelectedIndex(TeamForm.PEOPLE);
            f.name.setText("Dũng");
            assertFalse(f.person());
            assertEquals("Chỉ PIC và PIC phụ sửa được danh sách này.", last());
        });
        w.act(() -> cfg().me = "Người lạ");
        w.act(() -> new TeamDesk(w.t.ui).names(cfg().name, "Người lạ"));
        assertNull(cfg().member("Người lạ"), "somebody the list does not know stays outside");
        assertEquals("An", cfg().pic());
    }

    // ------------------------------------------------------------------ the sheet
    @Test
    void addressesThatCannotBeRight() {
        assertNull(TeamDesk.wrongAddress(" https://script.google.com/macros/s/AKfy/exec "));
        assertNull(TeamDesk.wrongAddress("https://script.google.com/macros/s/AKfy/exec?x=1"));
        for (String[] s : new String[][] {{"", "Dán địa chỉ"}, {"abc", "bắt đầu bằng https"}, {"http://script.google.com/macros/s/A/exec", "bắt đầu bằng https"}, {"https://a b/exec", "ký tự lạ"},
            {"https://docs.google.com/spreadsheets/d/1/edit", "địa chỉ của Sheet"}, {"https://script.google.com/macros/s/A/dev", "/dev"}, {"https://script.google.com/home/projects/1/edit", "/exec"}}) {
            String no = TeamDesk.wrongAddress(s[0]);
            assertTrue(no != null && no.contains(s[1]), s[0] + ": " + no);
        }
    }

    @Test
    void onlyASheetThatAnswersIsKept() throws Exception {
        hub = new RunningHub(dir.resolve("hub"));
        TeamForm f = atStep(TeamForm.SHEET);
        FakeTracking.edt(() -> {
            assertTrue(f.pass.getText().matches("[a-z2-9]{4}(-[a-z2-9]{4}){3}"), f.pass.getText());
            f.url.setText("https://docs.google.com/spreadsheets/d/1/edit");
            f.connect();
            assertTrue(last().contains("địa chỉ của Sheet"), last());
            f.url.setText("http://127.0.0.1:1/exec");
            f.connect();
            assertTrue(last().startsWith("Lỗi: "), last());
            assertEquals("", cfg().sheetUrl, "nothing is kept of a sheet that does not answer");
            assertFalse(cfg().syncOn);
            f.url.setText(hub.url);
            f.pass.setText("ngan");
            f.connect();
            assertTrue(last().contains("ít nhất 8 ký tự"), last());
            f.pass.setText("mat-ma-1234");
            f.connect();
            assertEquals("Đã nối và khóa Sheet bằng mã dự án. Đồng bộ đang bật.", last());
            assertTrue(cfg().syncOn);
            assertEquals(hub.url, cfg().sheetUrl);
            assertTrue(f.off.isVisible());
            assertFalse(f.connect.isEnabled(), "nothing more to do");
            assertEquals(f.next, f.main());
            f.pass.setText("ma-khac-12345");
            assertTrue(f.connect.isEnabled());
            f.connect();
            assertTrue(last().startsWith("Lỗi: "), "the sheet is locked with the first one: " + last());
            assertEquals("mat-ma-1234", cfg().sheetPass);
            f.disconnect();
            assertFalse(cfg().syncOn);
            assertEquals(hub.url, cfg().sheetUrl, "the address stays");
            assertFalse(f.off.isVisible());
            f.pass.setText("mat-ma-1234");
            f.connect();
            assertTrue(last().startsWith("Đã nối Sheet của dự án Cửa hàng ABC"), last());
        });
    }

    @Test
    void theSheetOfAnotherProjectIsLeftAlone() throws Exception {
        hub = new RunningHub(dir.resolve("hub"));
        new themythofcrawl.project.SheetHub(hub.url, "mat-ma-1234").hello("prj-khac", "Dự án khác");
        TeamForm f = atStep(TeamForm.SHEET);
        FakeTracking.edt(() -> {
            f.url.setText(hub.url);
            f.pass.setText("mat-ma-1234");
            f.connect();
            assertEquals("Lỗi: Sheet này là của dự án khác (Dự án khác). Tạo Sheet mới cho dự án này.", last());
            assertEquals("", cfg().sheetUrl);
        });
    }

    // ------------------------------------------------------------------ the list
    @Test
    void sharingAsksFirst() throws Exception {
        TeamForm f = atStep(TeamForm.LIST);
        List<String> asked = new ArrayList<>();
        boolean[] yes = {false};
        FakeTracking.edt(() -> {
            w.t.ui.setConfirmHook(q -> {
                asked.add(q);
                return yes[0];
            });
            assertTrue(f.modes[cfg().baseline.ordinal()].isSelected());
            f.modes[1].doClick(0);
            f.share.setOn(true, true);
            f.next.doClick(0);
            assertEquals(1, asked.size());
            assertEquals(TeamForm.LIST, f.list.getSelectedIndex());
            assertFalse(cfg().shareDetails, "No keeps everything");
            assertEquals(ProjectConfig.BaselineMode.BOTH, cfg().baseline);
            yes[0] = true;
            f.save.doClick(0);
            assertTrue(cfg().shareDetails);
            assertEquals(ProjectConfig.BaselineMode.FROM_A, cfg().baseline);
            assertNotNull(cfg().targetsJson, "whoever joins gets the list");
            f.share.setOn(false, true);
            f.save.doClick(0);
            assertFalse(cfg().shareDetails);
            assertEquals(2, asked.size(), "turning it off is not asked");
        });
    }

    // ------------------------------------------------------------------ the people
    @Test
    void peopleComeAndGoAndComeBack() throws Exception {
        TeamForm f = atStep(TeamForm.PEOPLE);
        FakeTracking.edt(() -> {
            assertEquals(List.of("An", "Bình"), f.people.ids());
            assertFalse(f.person.isEnabled());
            f.name.setText("Chi");
            f.note.setText("ca tối");
            box(f, "B").doClick(0);
            f.person.doClick(0);
            assertEquals("Đã thêm Chi.", last());
            assertEquals(new Member("Chi", Role.MEMBER, List.of("B"), "ca tối"), cfg().member("Chi"));
            assertEquals("", f.name.getText(), "the next one can be typed at once");
            f.name.setText("chi");
            f.person.doClick(0);
            assertEquals("Đã có người tên Chi trong nhóm.", last());

            f.people.pick("Chi");
            assertEquals("Chi", f.name.getText());
            assertFalse(f.person.isEnabled());
            f.role.setSelectedItem(Role.DEPUTY);
            box(f, "A").doClick(0);
            f.name.setText("Chi Lê");
            f.person.doClick(0);
            assertEquals(new Member("Chi Lê", Role.DEPUTY, List.of("A", "B"), "ca tối"), cfg().member("Chi Lê"));
            assertEquals(3, cfg().members.size(), "renamed, not one more");
            f.undo.doClick(0);
            assertEquals(new Member("Chi", Role.MEMBER, List.of("B"), "ca tối"), cfg().member("Chi"));
            assertEquals(3, cfg().members.size());

            f.people.pick("Chi");
            f.remove.doClick(0);
            assertEquals(2, cfg().members.size());
            f.undo.doClick(0);
            assertEquals(List.of("An", "Bình", "Chi"), cfg().members.stream().map(Member::name).toList());

            f.people.pick("An");
            assertFalse(f.remove.isEnabled(), "there is always a PIC");
            f.role.setSelectedItem(Role.MEMBER);
            f.person.doClick(0);
            assertTrue(last().startsWith("Dự án luôn cần một PIC."), last());
            assertEquals("An", cfg().pic());
            f.people.pick("Bình");
            f.role.setSelectedItem(Role.PIC);
            f.person.doClick(0);
            assertEquals("Bình", cfg().pic());
            assertEquals(Role.DEPUTY, cfg().member("An").role());
            assertTrue(f.take.isVisible(), "the deputy can take over");
            f.take.doClick(0);
            assertEquals("An", cfg().pic());
            assertFalse(f.take.isVisible());
        });
    }

    private static javax.swing.JCheckBox box(TeamForm f, String letter) {
        return f.accounts.box(letter);
    }

    /** What is typed about one person stays while the others' changes come in. */
    @Test
    void typingIsNotDisturbedByWhatComesIn() throws Exception {
        TeamForm f = atStep(TeamForm.PEOPLE);
        FakeTracking.edt(() -> {
            f.people.pick("Bình");
            f.note.setText("đang gõ dở");
            cfg().putMember(new Member("Dũng", Role.MEMBER, List.of(), ""));
            f.refresh();
            assertEquals(List.of("An", "Bình", "Dũng"), f.people.ids());
            assertEquals("đang gõ dở", f.note.getText());
            assertTrue(f.unsaved());
            f.next.doClick(0);
            assertEquals("đang gõ dở", cfg().member("Bình").note(), "going on saves it");
        });
    }

    @Test
    void whoHasJoined() throws Exception {
        TeamForm f = atStep(TeamForm.PEOPLE);
        FakeTracking.edt(() -> {
            assertEquals("Chưa vào", cell(f, "Bình", 3));
            assertEquals("Đã vào", cell(f, "An", 3));
            w.t.ui.project.store().putLocal(new SyncRecord("cell:x:B:Bình", SyncRecord.CELL, "Bình", "B", java.util.Map.of("row", "x"), 1L, "Bình", false, 0L));
            f.refresh();
            assertEquals("Đã vào", cell(f, "Bình", 3));
        });
    }

    private static String cell(TeamForm f, String id, int c) {
        for (int r = 0; r < f.people.table.getRowCount(); r++) {
            if (f.people.ids().get(r).equals(id)) {
                return String.valueOf(f.people.table.getValueAt(r, c));
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ inviting and joining
    @Test
    void whyThereIsNoInviteYet() throws Exception {
        TeamForm f = atStep(TeamForm.INVITE);
        FakeTracking.edt(() -> {
            assertFalse(f.copy.isEnabled());
            press(f, "Tới bước Google Sheet");
            assertEquals(TeamForm.SHEET, f.list.getSelectedIndex());
            cfg().sheetUrl = "https://script.google.com/macros/s/A/exec";
            cfg().putMember(new Member("Bình", Role.MEMBER, List.of(), ""));
            f.list.setSelectedIndex(TeamForm.INVITE);
            assertTrue(ListWorld.texts(f.panel).contains("Chưa giao tài khoản web nào cho Bình. Giao ở bước Thành viên."), ListWorld.texts(f.panel).toString());
            cfg().putMember(new Member("Bình", Role.MEMBER, List.of("B"), ""));
            f.refresh();
            assertTrue(f.copy.isEnabled());
            Invite i = Invite.decode(f.invite.getText());
            assertEquals("Bình", i.member());
            assertEquals(List.of("B"), i.accounts());
            assertNotNull(i.targetsJson());
            cfg().members(List.of(cfg().member("An")));
            f.refresh();
            assertFalse(f.copy.isEnabled());
            assertTrue(ListWorld.texts(f.panel).contains("Tới bước Thành viên"));
        });
    }

    /** From the empty Burp of a member to seeing the project: with the sheet as it is at Google. */
    @Test
    void aMemberJoinsWithTheInvite() throws Exception {
        hub = new RunningHub(dir.resolve("hub"));
        TeamForm f = atStep(TeamForm.SHEET);
        String[] code = {null};
        FakeTracking.edt(() -> {
            f.url.setText(hub.url);
            f.connect();
            f.list.setSelectedIndex(TeamForm.INVITE);
            code[0] = f.invite.getText();
        });
        assertTrue(code[0].startsWith(Invite.PREFIX));
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("m/x.jar").toString());
        Engine e = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), null);
        e.open(new MemoryStorage());
        MainPanel[] ui = {null};
        FakeTracking.edt(() -> ui[0] = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "member"));
        try {
            TeamForm m = form(ui[0]);
            Path at = dir.resolve("OneDrive cua Binh/JCrawl");
            FakeTracking.edt(() -> {
                assertEquals("start", m.showing());
                press(m, "Bắt đầu với vai PIC");
                assertEquals("start", m.showing());
                assertTrue(last().contains("chưa có dự án"), last());
                press(m, "Nhập mã mời");
                m.pasted.setText("abc");
                assertFalse(m.join.isEnabled());
                assertTrue(ListWorld.texts(m.panel).stream().anyMatch(x -> x.startsWith("Không phải mã mời JCrawl")), ListWorld.texts(m.panel).toString());
                m.pasted.setText(code[0].substring(0, code[0].length() - 40));
                assertFalse(m.join.isEnabled());
                m.pasted.setText(" " + code[0].replaceAll("(.{70})", "$1\n") + "\n");
                assertTrue(ListWorld.texts(m.panel).stream().anyMatch(x -> x.startsWith("Dự án Cửa hàng ABC. Bạn là Bình")), ListWorld.texts(m.panel).toString());
                assertTrue(m.join.isEnabled());
                m.folder.setText("tuong-doi");
                m.join();
                assertTrue(last().contains("đường dẫn đầy đủ"), last());
                m.folder.setText(at.toString());
                m.join();
                assertEquals("Đã tham gia. Đồng bộ đang bật.", last());
                assertEquals("in", m.showing());
                assertEquals(cfg().id, ui[0].project.config().id);
                assertEquals("Bình", ui[0].project.me());
                assertEquals("B", ui[0].project.myLetter());
                assertFalse(ui[0].project.canManage());
                assertEquals(w.list().size(), e.targets().size());
                assertEquals(at, ws.root());
            });
            Path first = Path.of(e.workspaceLocation());
            for (long end = System.currentTimeMillis() + 15_000; !e.workspaceLocation().isEmpty() && !Files.isRegularFile(first.resolve("workspace.json")); Thread.sleep(5)) {
                assertTrue(System.currentTimeMillis() < end);
            }
            // the same invite once more: the same workspace, not a second one
            FakeTracking.edt(() -> {
                press(m, "Nhập mã mời khác");
                m.pasted.setText(code[0]);
                m.join();
                assertEquals("Bạn đã tham gia từ trước, mở lại workspace đó.", last());
            });
            assertEquals(first, Path.of(e.workspaceLocation()));
            assertEquals(1, Workspaces.inProject(first.getParent()).size());
            // what the member does arrives at the PIC
            ui[0].project.sync().cycle();
            w.t.ui.project.sync().cycle();
            ui[0].project.sync().cycle();
            w.t.ui.project.sync().cycle();
            FakeTracking.edt(() -> {
                TeamForm again = null;
                again = new TeamForm(ui[0], frame());
                assertEquals("in", again.showing(), "a member sees what to do, not the steps of the PIC");
            });
        } finally {
            FakeTracking.edt(() -> ui[0].dispose());
            e.close();
        }
    }

    /** The user is PIC of a project of the same name: joining the other one must not write into it. */
    @Test
    void aProjectOfTheSameNameIsLeftAlone() throws Exception {
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir.resolve("chung"));
        Path mine = ws.create("Cửa hàng", "admin").dir().getParent();
        ProjectStore s = ProjectStore.open(mine);
        s.config().name = "Cửa hàng";
        s.ensureLayout();
        s.save();
        String id = s.config().id, was = Files.readString(mine.resolve(ProjectStore.CONFIG));
        Invite inv = new Invite("prj-cua-nguoi-ta", "Cửa hàng", "https://script.google.com/macros/s/A/exec", "mat-ma-1234", "Bình", Role.MEMBER, List.of("B", "C"), null, 1L);
        TeamDesk.Joined j = TeamDesk.prepare(ws, inv, dir.resolve("chung").toString());
        assertEquals("Cửa hàng (2)", j.workspace().getParent().getFileName().toString());
        assertEquals("prj-cua-nguoi-ta", ProjectStore.open(j.workspace().getParent()).config().id);
        assertEquals(was, Files.readString(mine.resolve(ProjectStore.CONFIG)));
        assertEquals(id, ProjectStore.open(mine).config().id);
        TeamDesk.Joined again = TeamDesk.prepare(ws, inv, dir.resolve("chung").resolve(Workspaces.FOLDER).toString());
        assertTrue(again.again());
        assertEquals(j.workspace(), again.workspace());
        try (Stream<Path> l = Files.list(dir.resolve("chung").resolve(Workspaces.FOLDER))) {
            assertEquals(2, l.count());
        }
    }

    @Test
    void anInviteWithoutWhatIsNeeded() {
        String no = new Invite("", "X", "https://a/exec", "p", "Bình", Role.MEMBER, List.of(), null, 1L).encode();
        assertThrows(IllegalArgumentException.class, () -> TeamDesk.read(no));
        assertThrows(IllegalArgumentException.class, () -> TeamDesk.read(""));
    }

    /** Another project is opened while the window stands there: nothing of the first is written into it. */
    @Test
    void anotherProjectClosesTheWindow() throws Exception {
        TeamForm f = atStep(TeamForm.PROJECT);
        String id = cfg().id;
        w.act(() -> {
            f.project.setText("Tên của dự án cũ");
            w.t.ui.openWorkspace(w.t.ui.workspaces.create("Dự án khác", "admin"));
            assertFalse(id.equals(cfg().id));
            f.save.doClick(0);
            assertEquals("Bạn vừa mở dự án khác. Đóng cửa sổ này rồi mở lại.", last());
            assertFalse(cfg().name.equals("Tên của dự án cũ"));
            f.refresh();
            assertTrue(closed);
        });
    }
}
