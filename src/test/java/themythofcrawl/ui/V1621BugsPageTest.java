package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.ActionEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.swing.KeyStroke;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.BugMark.Severity;
import themythofcrawl.model.BugMark.Status;
import themythofcrawl.model.BugMark.Type;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.RoleResult;

/** V_16.21 Hộp việc > Lỗi: only what exists is offered, the worst is on top, what is done can be taken back. */
class V1621BugsPageTest {
    @TempDir
    Path dir;

    private static BugMark bug(Type t, Severity s, Status st, String role, String note, long at) {
        return new BugMark(null, t, s, st, role, note, "An", at);
    }

    private static ApiGroup at(Engine e, String path) {
        return e.groups().stream().filter(g -> g.path().equals(path)).findFirst().orElseThrow();
    }

    /** Four bugs: two open, one fixed, one put aside; one API has two of them. */
    private ListWorld world() throws Exception {
        ListWorld w = new ListWorld().open(dir);
        Engine e = w.t.engine;
        e.putBug(at(e, "/api/v1/users"), bug(Type.PRIVILEGE, Severity.MEDIUM, Status.SUSPECT, "Nhân viên", "Nhân viên xem được danh sách\nGọi GET /users", 1000));
        e.putBug(at(e, "/api/v1/orders/88"), bug(Type.IDOR, Severity.CRITICAL, Status.CONFIRMED, "", "Đổi id thấy đơn người khác", 2000));
        e.putBug(at(e, "/api/v1/users"), bug(Type.LEAK, Severity.LOW, Status.FIXED, "", "", 3000));
        e.putBug(at(e, "/api/v1/cart"), bug(Type.OTHER, Severity.INFO, Status.IGNORED, "", "Không phải lỗi", 4000));
        w.act(() -> w.t.ui.bugs.reload());
        return w;
    }

    private static List<String> col(BugsPage p, int c) {
        List<String> out = new ArrayList<>();
        for (int r = 0; r < p.table.table.getRowCount(); r++) {
            out.add(String.valueOf(p.table.table.getValueAt(r, c)));
        }
        return out;
    }

    private static void key(BugsPage p, String k) {
        Object n = p.table.table.getInputMap(javax.swing.JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(k));
        p.table.table.getActionMap().get(n).actionPerformed(new ActionEvent(p.table.table, 1, ""));
    }

    @Test
    void theOpenOnesWorstFirstAndOnlyLevelsThatExist() throws Exception {
        ListWorld w = world();
        try {
            BugsPage p = w.t.ui.bugs;
            assertEquals(List.of("Nghiêm trọng", "Trung bình"), ListWorld.get(() -> col(p, 0)));
            assertEquals(List.of("Đổi id thấy đơn người khác Dữ liệu người khác", "Nhân viên xem được danh sách Vượt quyền"), ListWorld.get(() -> col(p, 1)));
            for (Severity s : Severity.values()) {
                assertEquals(s == Severity.CRITICAL || s == Severity.MEDIUM, ListWorld.get(() -> p.bar.wanted(p.levels.get(s))), s.label);
            }
            w.act(p::everyStatus);
            assertEquals(List.of("Nghiêm trọng", "Trung bình", "Thấp", "Thông tin"), ListWorld.get(() -> col(p, 0)), "what is done stands below what is open");
            w.act(() -> p.level(Severity.LOW));
            assertEquals(List.of("Lộ thông tin"), ListWorld.get(() -> col(p, 1)));
            w.act(() -> p.kind(Type.SSRF));
            assertEquals(0, ListWorld.get(() -> p.table.table.getRowCount()));
            assertEquals("Bỏ lọc", ListWorld.get(p.emptyMain::getText));
            w.act(() -> p.emptyMain.doClick(0));
            assertEquals(2, ListWorld.get(() -> p.table.table.getRowCount()));
        } finally {
            w.t.close();
        }
    }

    @Test
    void theBugsOfOneApi() throws Exception {
        ListWorld w = world();
        try {
            BugsPage p = w.t.ui.bugs;
            Engine e = w.t.engine;
            w.act(() -> p.showFor(at(e, "/api/v1/users")));
            assertEquals(List.of("Trung bình"), ListWorld.get(() -> col(p, 0)), "an API whose path is the beginning of others does not bring them along");
            assertTrue(ListWorld.get(() -> p.bar.wanted(p.api)));
            w.act(() -> p.showFor(at(e, "/api/v1/cart")));
            assertEquals(List.of("Thông tin"), ListWorld.get(() -> col(p, 0)), "none is open: the one that is done is shown");
            w.act(() -> p.api.doClick(0));
            assertFalse(ListWorld.get(() -> p.bar.wanted(p.api)));
            w.act(() -> {
                p.showFor(at(e, "/api/v1/orders/88"));
                key(p, "DELETE");
            });
            assertFalse(ListWorld.get(() -> p.bar.wanted(p.api)), "its last bug is gone: every API again");
            assertEquals(3, e.bugRows().size());
        } finally {
            w.t.close();
        }
    }

    @Test
    void statusAndDeleteOfManyAreTakenBackInOneGo() throws Exception {
        ListWorld w = world();
        try {
            BugsPage p = w.t.ui.bugs;
            Engine e = w.t.engine;
            List<BugMark> before = e.bugRows().stream().map(Engine.BugRow::bug).toList();
            w.act(() -> {
                p.table.table.selectAll();
                p.setStatus(Status.REPORTED);
            });
            assertEquals(2, e.bugRows().stream().filter(r -> r.bug().status() == Status.REPORTED).count());
            assertEquals(2, ListWorld.get(() -> p.marked().size()), "they stay picked");
            w.act(() -> w.t.ui.toastPane.triggerAction());
            assertEquals(before, e.bugRows().stream().map(Engine.BugRow::bug).toList());
            w.act(() -> {
                p.table.table.selectAll();
                key(p, "DELETE");
            });
            assertEquals(2, e.bugRows().size());
            assertEquals("Xem 2 lỗi đó", ListWorld.get(p.emptyMain::getText));
            w.act(() -> w.t.ui.toastPane.triggerAction());
            assertEquals(before, e.bugRows().stream().map(Engine.BugRow::bug).toList(), "with their time and who found them");
            assertTrue(at(e, "/api/v1/users").hasTag(themythofcrawl.model.ApiTagCatalog.TAG_BUG));
        } finally {
            w.t.close();
        }
    }

    /** The proof is what the role of the bug got, not what the crawl got; without an answer of that role it is the crawl. */
    @Test
    void theProofIsTheRoleOfTheBug() throws Exception {
        ListWorld w = world();
        try {
            Engine e = w.t.engine;
            ApiGroup g = at(e, "/api/v1/users");
            RoleResult a = new RoleResult("Quản lý", "ql", 0, false, false, List.of()), b = new RoleResult("Nhân viên", "nv", 1, false, false, List.of());
            g.setResults(List.of(a, b));
            Engine.BugRow r = e.bugRows().stream().filter(x -> x.bug().type() == Type.PRIVILEGE).findFirst().orElseThrow();
            assertSame(g.origResult(), BugSide.proof(r), "that role has sent nothing yet");
            b.setStatus(200);
            b.setState(ResultState.DONE);
            assertSame(b, BugSide.proof(r));
            Engine.BugRow byKey = new Engine.BugRow(g, r.bug().with(Type.IDOR, Severity.LOW, Status.SUSPECT, "NV", ""));
            assertSame(b, BugSide.proof(byKey));
            BugsPage p = w.t.ui.bugs;
            w.act(() -> p.pick(g, r.bug().id()));
            assertEquals(r, ListWorld.get(p.side::shown));
            assertEquals("Nhân viên", ListWorld.get(p.side.role::getText));
        } finally {
            w.t.close();
        }
    }

    @Test
    void pickingABugThatTheFiltersHideShowsIt() throws Exception {
        ListWorld w = world();
        try {
            BugsPage p = w.t.ui.bugs;
            Engine.BugRow r = w.t.engine.bugRows().stream().filter(x -> x.bug().status() == Status.IGNORED).findFirst().orElseThrow();
            w.act(() -> p.pick(r.group(), r.bug().id()));
            assertEquals(List.of(r), ListWorld.get(p::marked));
        } finally {
            w.t.close();
        }
    }

    @Test
    void theFormGivesBackWhatItShows() throws Exception {
        for (Type t : Type.values()) {
            for (Status s : Status.values()) {
                BugMark b = new BugMark("bug-1", t, Severity.values()[(t.ordinal() + s.ordinal()) % 5], s, "03_User", "a\nb", "An", 77);
                BugForm f = ListWorld.get(() -> new BugForm(List.of("01_Admin", "03_User"), b));
                assertEquals(b, ListWorld.get(f::value));
                assertFalse(ListWorld.get(f::changed));
                FakeTracking.edt(() -> f.note.setText("khác"));
                assertTrue(ListWorld.get(f::changed));
                assertEquals("bug-1", ListWorld.get(f::value).id());
                assertEquals(77, ListWorld.get(f::value).atMs());
            }
        }
        BugForm f = ListWorld.get(() -> new BugForm(List.of("01_Admin"), BugMark.create(null, null, null, "vai trò tự gõ", null, "An")));
        assertEquals("vai trò tự gõ", ListWorld.get(f::value).role(), "a role that is not in the list");
    }

    @Test
    void emptyPageOffersToMarkOne() throws Exception {
        ListWorld w = new ListWorld().open(dir);
        try {
            BugsPage p = w.t.ui.bugs;
            w.act(p::reload);
            assertEquals("Đánh dấu lỗi...", ListWorld.get(p.emptyMain::getText));
            assertFalse(ListWorld.get(() -> p.bar.wanted(p.state)) || ListWorld.get(() -> p.bar.wanted(p.type)), "nothing to choose from");
            assertNull(ListWorld.get(() -> p.side.shown()));
        } finally {
            w.t.close();
        }
    }
}
