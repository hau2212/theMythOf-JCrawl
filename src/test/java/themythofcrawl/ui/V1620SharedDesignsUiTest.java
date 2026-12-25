package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;

import javax.swing.JMenuItem;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.Text;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportStore;
import themythofcrawl.export.SharedDesigns;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.SyncRecord;

/** V_16.20 (A4): designs for the whole team, from the button "Mẫu" of the review, on the page and in the table on the web. */
class V1620SharedDesignsUiTest {
    private static final long T = 1_770_000_000_000L;
    @TempDir
    Path dir;

    private ExportDeskWorld x;

    /** The project works together, and this user may decide for it. */
    private void together(boolean pic) throws Exception {
        x.w.act(() -> {
            ProjectConfig c = x.ui.project.store().config();
            c.sheetUrl = "http://127.0.0.1:9/exec";
            c.syncOn = true;
            c.putMember(new ProjectConfig.Member(x.ui.project.me(), pic ? ProjectConfig.Role.PIC : ProjectConfig.Role.MEMBER, List.of("A"), ""));
            c.putMember(new ProjectConfig.Member("Bình", pic ? ProjectConfig.Role.DEPUTY : ProjectConfig.Role.PIC, List.of("B"), ""));
        });
    }

    private void other(Function<SharedDesigns, Collection<SyncRecord>> f) throws Exception {
        x.w.act(() -> x.ui.project.store().merge(f.apply(SharedDesigns.of(x.ui.project.store().records().values()))));
        x.w.act(x.ui.exportPage.designs::again);
        x.settle();
    }

    private List<JMenuItem> lines() throws Exception {
        return ListWorld.get(() -> {
            ClusterMenu m = ClusterMenu.popup();
            x.ui.exportPage.designs.items(m, x.desk.draft, x.host);
            return V1615MenuTest.lines(m.menu());
        });
    }

    private JMenuItem line(String words) throws Exception {
        return lines().stream().filter(i -> i.getText().startsWith(words)).findFirst().orElse(null);
    }

    private void click(String words, Object... answers) throws Exception {
        JMenuItem i = line(words);
        assertNotNull(i, words + " in " + lines().stream().map(JMenuItem::getText).toList());
        assertTrue(i.isEnabled(), words);
        x.host.asked.clear();
        x.host.answers.clear();
        x.host.answers.addAll(List.of(answers));
        x.act(() -> i.doClick(0));
        x.settle();
        assertTrue(x.host.answers.isEmpty(), "asked only " + x.host.asked);
    }

    private SharedDesigns team() {
        return SharedDesigns.of(x.ui.project.store().records().values());
    }

    private String said() throws Exception {
        return ListWorld.get(() -> x.ui.toastPane.lastMessage());
    }

    private static ExportSpec look(ExportSpec s, int n) {
        return s.sheet(s.sheets().get(0).id(), y -> y.named("Bản " + n, ""));
    }

    private List<String> notes() throws Exception {
        return ListWorld.get(() -> ReviewPane.notes(x.ui, x.ui.exportPage.designs, x.desk).stream().map(Notes.Note::text).toList());
    }

    @Test
    void onlyWhoMayAndOnlyWithATeam() throws Exception {
        try (ExportDeskWorld w = new ExportDeskWorld(dir)) {
            x = w.review(ExportSpec.TEAM_ASK);
            JMenuItem i = line("Cho cả nhóm dùng mẫu này...");
            assertFalse(i.isEnabled());
            assertTrue(why(i).contains("Dự án chưa bật làm chung"), why(i));
            assertNull(line("Bản trước của nhóm"));
            together(false);
            i = line("Cho cả nhóm dùng mẫu này...");
            assertFalse(i.isEnabled());
            assertTrue(why(i).contains("Chỉ PIC và PIC phụ"), why(i));
            // somebody else shares one: used here, but not to be stopped here
            other(d -> d.share(look(ExportSpec.teamAsk(), 1), ExportEdits.NONE, "Bình", T));
            other(d -> d.share(look(ExportSpec.teamAsk(), 2), ExportEdits.NONE, "Bình", T + 1));
            assertNull(line("Thôi dùng chung mẫu này..."));
            assertNotNull(line("Bản trước của nhóm"));
            assertTrue(lines().stream().filter(l -> l.getText().contains("Bình")).noneMatch(JMenuItem::isEnabled));
            assertEquals(look(ExportSpec.teamAsk(), 2), ListWorld.get(() -> x.ui.exportPage.designs.get(ExportSpec.TEAM_ASK).spec()));
        }
    }

    private static String why(JMenuItem i) {
        return Text.nz(ClusterMenu.hintOf(i));
    }

    @Test
    void sharedTakenBackAndAnEarlierOneAgain() throws Exception {
        try (ExportDeskWorld w = new ExportDeskWorld(dir)) {
            x = w.review(ExportSpec.TEAM_ASK);
            together(true);
            x.act(() -> x.desk.draft.look(s -> look(s, 1)));
            click("Cho cả nhóm dùng mẫu này...", 0);
            assertEquals(1, x.host.asked.size());
            assertEquals(look(ExportSpec.teamAsk(), 1), team().now(ExportSpec.TEAM_ASK).spec());
            assertEquals("Cả nhóm dùng mẫu " + ExportSpec.teamAsk().name(), said());
            assertFalse(line("Cho cả nhóm dùng mẫu này...").isEnabled(), "the team has just this one");
            // with a cell that was changed: asked whether it goes along
            x.act(() -> {
                x.desk.draft.look(s -> look(s, 2));
                x.desk.draft.edit(e -> e.cell("qa-1", Columns.Q_QUESTION, "a", "b"));
            });
            click("Cho cả nhóm dùng mẫu này...", 1);
            assertEquals(1, team().now(ExportSpec.TEAM_ASK).edits().count());
            assertEquals(look(ExportSpec.teamAsk(), 2), team().now(ExportSpec.TEAM_ASK).spec());
            // back to the one of before: nothing of one's own is in the way, it is shown here at once
            JMenuItem b = lines().stream().filter(i -> i.getText().contains(me())).findFirst().orElseThrow();
            x.host.answers.add(0);
            x.act(() -> b.doClick(0));
            assertEquals(look(ExportSpec.teamAsk(), 1), team().now(ExportSpec.TEAM_ASK).spec());
            assertEquals(2, team().before(ExportSpec.TEAM_ASK).size());
            x.w.act(x.ui.toastPane::triggerAction);
            assertEquals(look(ExportSpec.teamAsk(), 2), team().now(ExportSpec.TEAM_ASK).spec(), "taken back");
            // a password in a cell stays here, and it is said
            x.act(() -> x.desk.draft.edit(e -> e.cell("qa-2", Columns.Q_QUESTION, "a", "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U")));
            click("Cho cả nhóm dùng mẫu này...", 0);
            assertEquals(ExportEdits.NONE, team().now(ExportSpec.TEAM_ASK).edits());
            assertFalse(x.ui.project.store().records().values().stream().anyMatch(r -> themythofcrawl.core.Json.write(r.toMap()).contains("eyJ")));
            // nobody any more
            click("Thôi dùng chung mẫu này...", 0);
            assertNull(team().now(ExportSpec.TEAM_ASK));
            assertNull(line("Thôi dùng chung mẫu này..."));
            assertEquals(look(ExportSpec.teamAsk(), 2), ListWorld.get(() -> x.ui.exportPage.designs.get(ExportSpec.TEAM_ASK).spec()), "who shared it still has it");
        }
    }

    @Test
    void whoKeepsTheirOwnIsToldOfANewerOne() throws Exception {
        try (ExportDeskWorld w = new ExportDeskWorld(dir)) {
            x = w.review(ExportSpec.TEAM_ASK);
            together(false);
            assertEquals(List.of(), notes());
            x.act(() -> x.desk.draft.look(s -> look(s, 9)));
            x.act(() -> x.ui.exportPage.designs.keep(x.desk.draft.state(), false));
            assertEquals(List.of(), notes());
            other(d -> d.share(look(ExportSpec.teamAsk(), 1), ExportEdits.NONE, "Bình", T));
            assertEquals(List.of("Nhóm có bản mới của mẫu này, bạn đang giữ bản của mình."), notes());
            assertEquals(look(ExportSpec.teamAsk(), 9), x.spec(), "nothing changes under the hands of the user");
            x.act(() -> ReviewPane.notes(x.ui, x.ui.exportPage.designs, x.desk).get(0).run().run());
            assertEquals(look(ExportSpec.teamAsk(), 1), x.spec());
            assertEquals(List.of(), notes());
            x.act(() -> x.desk.draft.undo());
            assertEquals(look(ExportSpec.teamAsk(), 9), x.spec(), "and can be taken back");
        }
    }

    @Test
    void theReportOfTheProjectAsItWasBefore() throws Exception {
        try (ExportDeskWorld w = new ExportDeskWorld(dir)) {
            x = w.review(ExportSpec.TEAM);
            together(true);
            ExportSpec was = ListWorld.get(() -> ExportSpec.team(x.ui.project.config()));
            String second = was.sheets().get(1).id();
            x.act(() -> x.desk.draft.look(s -> s.sheet(second, y -> y.named("Danh mục", "").minus(y.cols().get(1).id()))));
            click("Dùng sheet và cột này cho cả dự án...", 0);
            ExportSpec now = ListWorld.get(() -> ExportSpec.team(x.ui.project.config()));
            assertNotEquals(was, now);
            assertNotNull(line("Bản trước của nhóm"));
            assertNull(line("Cho cả nhóm dùng mẫu này..."), "the line above does that");
            JMenuItem b = lines().stream().filter(i -> i.getText().contains(me())).findFirst().orElseThrow();
            x.host.answers.add(0);
            x.act(() -> b.doClick(0));
            assertEquals(was, ListWorld.get(() -> ExportSpec.team(x.ui.project.config())));
            assertEquals(was.sheets(), x.spec().sheets(), "and it is what is shown");
            assertEquals(List.of(now), team().project(was).stream().map(SharedDesigns.Version::spec).toList());
        }
    }

    private String me() {
        return x.ui.project.me();
    }

    /** A design somebody made for the team is a file of the page; when it is taken away, whatever shows it goes on. */
    @Test
    void aDesignOfTheTeamComesToThePageAndGoes() throws Exception {
        try (ExportDeskWorld w = new ExportDeskWorld(dir)) {
            x = w.review(ExportSpec.TEAM_ASK);
            together(false);
            ExportPage p = x.ui.exportPage;
            ExportSpec s = new ExportStore(dir.resolve("may-binh")).copy(ExportSpec.report(), "Nộp khách A");
            other(d -> d.share(s, ExportEdits.NONE, "Bình", T));
            x.w.act(p::show);
            assertTrue(ListWorld.get(() -> p.designs.kept().stream().anyMatch(k -> k.spec().equals(s) && p.designs.more(k) && p.designs.whose(k).equals("của nhóm"))));
            x.w.act(() -> p.open(s.id()));
            x.w.act(p::show);
            assertEquals("Nộp khách A", ListWorld.get(() -> p.picked().name()));
            assertTrue(ListWorld.get(() -> p.picked().what() + p.picked()).contains("Mẫu của nhóm"), "" + p.picked());
            assertNull(line("Xóa mẫu này..."));
            other(d -> d.stop(s.id(), "Bình", T + 1));
            x.w.act(p::show);
            assertNotNull(ListWorld.get(p::picked));
            assertNotEquals(s.id(), ListWorld.get(() -> p.picked().id()));
            assertNull(ListWorld.get(() -> p.designs.get(s.id())));
            // it comes back after a while
            other(d -> d.share(look(s, 4), ExportEdits.NONE, "Bình", T + 2));
            x.w.act(() -> p.open(s.id()));
            assertEquals(s.id(), ListWorld.get(() -> p.picked().id()));
        }
    }

    @Test
    void theTableOnTheWebFollowsTheTeamUntilItIsChanged() throws Exception {
        try (ExportDeskWorld w = new ExportDeskWorld(dir)) {
            x = w.review(ExportSpec.TEAM_ASK);
            together(false);
            WebPage p = new WebPage(x.ui, ExportSpec.TEAM_ASK).settle();
            ExportSpec one = ExportSpec.teamAsk().sheet("qa", y -> y.col(y.col(Columns.Q_QUESTION).named("Nội dung cần hỏi", "")));
            other(d -> d.share(one, ExportEdits.NONE, "Bình", T));
            p.settle();
            assertTrue(p.heads().contains("Nội dung cần hỏi"), "" + p.heads());
            String row = p.order.get(0), was = p.text(row, Columns.Q_QUESTION);
            p.ok("cells", "cells", List.of(List.of(row, Columns.Q_QUESTION, "Sửa trên web", was)));
            other(d -> d.share(ExportSpec.teamAsk().sheet("qa", y -> y.col(y.col(Columns.Q_QUESTION).named("Đổi lần nữa", ""))), ExportEdits.NONE, "Bình", T + 1));
            p.settle();
            assertTrue(p.heads().contains("Đổi lần nữa"), "only cells were changed here, the columns still follow: " + p.heads());
            assertEquals("Sửa trên web", p.text(row, Columns.Q_QUESTION));
            p.ok("undo");
            assertEquals(was, p.text(row, Columns.Q_QUESTION));
            // one that is there no more: the page says so instead of showing something else
            ExportSpec s = new ExportStore(dir.resolve("may-binh")).copy(ExportSpec.teamAsk(), "Của Bình");
            other(d -> d.share(s, ExportEdits.NONE, "Bình", T + 2));
            WebPage q = new WebPage(x.ui, s.id()).settle();
            assertFalse(q.order.isEmpty());
            java.util.Map<String, String> asks = java.util.Map.of("id", s.id(), "ver", "" + q.ver, "have", "" + q.seq);
            var waits = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    return "" + x.ui.web.read("sheet", asks);
                } catch (Exception e) {
                    return "" + e;
                }
            });
            Thread.sleep(100);
            other(d -> d.stop(s.id(), "Bình", T + 3));
            assertTrue(waits.get().contains("Mẫu này không còn trong dự án."), "told at once");
            assertTrue(("" + x.ui.web.read("sheet", asks)).contains("Mẫu này không có trong dự án đang mở."), "and when it asks again");
            p.settle();
            assertEquals(was, p.text(row, Columns.Q_QUESTION), "the other page goes on");
        }
    }
}
