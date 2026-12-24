package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.Questions;
import themythofcrawl.store.FileStorage;

/** V_16.17: the page "Hỏi đáp" on a whole panel: numbers, keeping what is typed, pictures, taking back, the questions of the others. */
class V1617QaPageTest {
    @TempDir
    Path dir;

    static ApiGroup api(ListWorld w, String path) {
        return w.t.engine.groups().stream().filter(g -> g.path().equals(path)).findFirst().orElseThrow();
    }

    static QaPage page(ListWorld w) {
        return w.t.ui.qaPage;
    }

    static ListWorld open(Path dir) throws Exception {
        ListWorld w = new ListWorld().open(dir);
        w.act(() -> {
            page(w).refresh();
            page(w).read();
        });
        return w;
    }

    /** The workspace of the other account, changed while nobody has it open. */
    static void other(ListWorld w, java.util.function.Consumer<Engine> what) throws Exception {
        Path d;
        try (var l = Files.walk(w.dir)) {
            d = l.filter(x -> x.getFileName().toString().equals("workspace.json") && !x.getParent().equals(Path.of(w.t.engine.workspaceLocation()))).findFirst().orElseThrow().getParent();
        }
        Engine b = new Engine(new V1613KeepOkTest.Site(), Prefs.memory(), null);
        b.open(new FileStorage(d, ""));
        what.accept(b);
        b.flush();
        b.close();
        w.read();
        w.act(() -> page(w).read());
    }

    private static <T> T get(ListWorld w, Function<QaPage, T> f) throws Exception {
        return ListWorld.get(() -> f.apply(page(w)));
    }

    private static List<QaItem> on(ListWorld w, String path) {
        return api(w, path).qa();
    }

    private static List<String> titles(ListWorld w) throws Exception {
        return get(w, p -> {
            List<String> l = new java.util.ArrayList<>();
            for (int i = 0; i < p.model.size(); i++) {
                l.add(p.model.get(i).title());
            }
            return l;
        });
    }

    private static void type(ListWorld w, String s) throws Exception {
        w.act(() -> page(w).form.question.setText(s));
    }

    static byte[] png(int w, int h, int rgb) {
        try {
            BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < w; x++) {
                for (int y = 0; y < h; y++) {
                    i.setRGB(x, y, rgb);
                }
            }
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            ImageIO.write(i, "png", o);
            return o.toByteArray();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void aNewQuestionIsKeptFromItsFirstWordsAndAnEmptyOneIsNot() throws Exception {
        try (ListWorld w = open(dir)) {
            assertEquals(List.of("Câu 1"), titles(w));
            w.act(() -> page(w).ask(api(w, "/api/v1/cart")));
            assertEquals("Câu mới", get(w, p -> p.form.title.getText()));
            w.act(() -> page(w).show(api(w, "/api/v1/users").qa().get(0).id()));
            assertTrue(on(w, "/api/v1/cart").isEmpty(), "nothing was written");
            assertEquals(1, titles(w).size());

            w.act(() -> page(w).ask(api(w, "/api/v1/cart")));
            type(w, "Giỏ hàng giữ bao lâu?");
            w.act(() -> page(w).form.save(false));                      // the pause while typing
            assertEquals("Giỏ hàng giữ bao lâu?", on(w, "/api/v1/cart").get(0).question());
            assertEquals(List.of("Câu 1", "Câu 2"), titles(w));
            assertEquals("Câu 2", get(w, p -> p.form.title.getText()));
            assertEquals(2, on(w, "/api/v1/cart").get(0).no(), "the number is written down with it");

            type(w, "Giỏ hàng giữ bao lâu khi chưa đăng nhập?");
            w.act(() -> page(w).show(api(w, "/api/v1/users").qa().get(0).id()));       // away without waiting
            assertEquals("Giỏ hàng giữ bao lâu khi chưa đăng nhập?", on(w, "/api/v1/cart").get(0).question());
            assertEquals("Câu 1", get(w, p -> p.form.title.getText()));
        }
    }

    @Test
    void whatIsTypedStaysWhenTheListChangesUnderneathAndWhenAnotherWorkspaceOpens() throws Exception {
        try (ListWorld w = open(dir)) {
            QaItem q = on(w, "/api/v1/users").get(0);
            w.act(() -> page(w).show(q.id()));
            type(w, "Đang gõ dở");
            w.t.engine.putQa(api(w, "/api/v1/users"), q.withStatus(QaItem.Status.SENT));                 // from somewhere else
            w.act(() -> page(w).refresh());
            assertEquals("Đang gõ dở", get(w, p -> p.form.question.getText()));
            FileStorage here = new FileStorage(Path.of(w.t.engine.workspaceLocation()), "");
            Path there;
            try (var l = Files.walk(w.dir)) {
                there = l.filter(x -> x.getFileName().toString().equals("workspace.json") && !x.getParent().equals(here.dir())).findFirst().orElseThrow().getParent();
            }
            w.act(() -> w.t.ui.openWorkspace(new FileStorage(there, "")));
            w.act(() -> page(w).refresh());
            assertTrue(w.t.engine.qaRows().isEmpty(), "nothing of the first workspace went into the second");
            assertFalse((boolean) get(w, p -> p.form.question.isEditable()), "there it is a question of the other account");
            w.act(() -> w.t.ui.openWorkspace(new FileStorage(here.dir(), "")));
            assertEquals("Đang gõ dở", on(w, "/api/v1/users").get(0).question());
            assertEquals(QaItem.Status.SENT, on(w, "/api/v1/users").get(0).status());
        }
    }

    @Test
    void theOthersCountTooAndKeepTheirNumbers() throws Exception {
        try (ListWorld w = open(dir)) {
            other(w, b -> b.putQa(b.groups().stream().filter(g -> g.path().equals("/api/v1/shift/today")).findFirst().orElseThrow(),
                    QaItem.create(QaItem.Kind.QA, "Ca làm của ai?", List.of(), "B", "Bình")));
            assertEquals(List.of("Câu 1", "Câu 2"), titles(w));
            w.act(() -> page(w).ask(api(w, "/api/v1/cart")));
            type(w, "Câu của tôi");
            w.act(() -> page(w).form.save(true));
            assertEquals(3, on(w, "/api/v1/cart").get(0).no(), "2 is taken by a question of the other account");

            Questions.Ask his = get(w, p -> p.latest().all.stream().filter(a -> !a.mine()).findFirst().orElseThrow());
            w.act(() -> page(w).show(his.item().id()));
            assertFalse((boolean) get(w, p -> p.form.question.isEditable()));
            assertTrue((boolean) get(w, p -> p.form.answer.isEditable()));
            w.act(() -> {
                page(w).form.answer.setText("Ca của người đang đăng nhập");
                page(w).form.save(true);
            });
            w.read();
            w.act(() -> page(w).read());
            Questions.Ask now = get(w, p -> p.latest().byId(his.item().id()));
            assertEquals("Ca của người đang đăng nhập", now.item().answer());
            assertEquals(Questions.Group.ANSWERED, now.group());
            assertEquals(his.no(), now.no());
        }
    }

    @Test
    void aQuestionComesBackWholeAndItsNumberIsNotGivenAgain() throws Exception {
        try (ListWorld w = open(dir)) {
            w.act(() -> page(w).ask(api(w, "/api/v1/cart")));
            type(w, "Câu hai");
            w.act(() -> page(w).form.save(true));
            QaItem two = on(w, "/api/v1/cart").get(0);
            w.act(() -> page(w).remove(page(w).latest().byId(two.id())));
            assertTrue(on(w, "/api/v1/cart").isEmpty());
            w.act(() -> page(w).ask(api(w, "/api/v1/orders")));
            type(w, "Câu sau đó");
            w.act(() -> page(w).form.save(true));
            assertEquals(3, on(w, "/api/v1/orders").get(0).no(), "people may still say \"câu 2\" for the old one");
            w.act(() -> page(w).undo());                              // the new one goes
            assertTrue(on(w, "/api/v1/orders").isEmpty());
            w.act(() -> page(w).undo());                              // the deleted one is back
            assertEquals(two.question(), on(w, "/api/v1/cart").get(0).question());
            assertEquals(2, on(w, "/api/v1/cart").get(0).no());
        }
    }

    @Test
    void typingIsOneStepAndUndoLeavesWhatChangedSince() throws Exception {
        try (ListWorld w = open(dir)) {
            String was = on(w, "/api/v1/users").get(0).question(), id = on(w, "/api/v1/users").get(0).id();
            w.act(() -> page(w).show(id));
            for (String s : new String[] {"A", "Ai", "Ai xem được?"}) {
                type(w, s);
                w.act(() -> page(w).form.save(false));
            }
            assertEquals("Ai xem được?", on(w, "/api/v1/users").get(0).question());
            w.act(() -> page(w).undo());
            assertEquals(was, on(w, "/api/v1/users").get(0).question());
            assertEquals(was, get(w, p -> p.form.question.getText()));
            assertFalse((boolean) get(w, p -> p.undo.isEnabled()));

            type(w, "Lần nữa");
            w.act(() -> page(w).form.save(true));
            w.t.engine.putQa(api(w, "/api/v1/users"), on(w, "/api/v1/users").get(0).withAnswer("Khách nói đúng", "Khách hàng", QaItem.Status.ANSWERED));
            w.act(() -> page(w).undo());
            assertEquals("Lần nữa", on(w, "/api/v1/users").get(0).question(), "an answer came in the meantime, nothing is thrown away");
            assertEquals("Khách nói đúng", on(w, "/api/v1/users").get(0).answer());
        }
    }

    @Test
    void picturesKeepTheirOrderAndTheirWords() throws Exception {
        try (ListWorld w = open(dir)) {
            String id = on(w, "/api/v1/users").get(0).id();
            w.act(() -> page(w).show(id));
            java.io.File[] f = new java.io.File[3];
            for (int i = 0; i < 3; i++) {
                f[i] = dir.resolve("anh" + i + ".png").toFile();
                Files.write(f[i].toPath(), png(60 + i, 40, 0x223344 * (i + 1)));
            }
            Path bad = Files.writeString(dir.resolve("khong_phai_anh.png"), "chữ");
            w.act(() -> page(w).form.pictures.files(List.of(f[0], bad.toFile(), f[1], f[2])));
            List<QaItem.QaImage> three = on(w, "/api/v1/users").get(0).imgs();
            assertEquals(3, three.size(), "the file that is no picture is left out, the others come in");
            assertEquals(List.of(1, 2, 3), three.stream().map(QaItem.QaImage::step).toList());
            assertNotNull(w.t.engine.qaImage(api(w, "/api/v1/users"), three.get(2).name()));

            List<QaItem.QaImage> moved = QaPictures.moved(three, three.get(2).name(), 0);
            assertEquals(List.of(three.get(2).name(), three.get(0).name(), three.get(1).name()), moved.stream().map(QaItem.QaImage::name).toList());
            assertEquals(List.of(1, 2, 3), moved.stream().map(QaItem.QaImage::step).toList());
            w.act(() -> page(w).undo());
            assertEquals(0, on(w, "/api/v1/users").get(0).imgs().size(), "all that came at once goes at once");
        }
    }

    @Test
    void aDateIsUnderstoodOrItIsSaidThatItIsNot() throws Exception {
        try (ListWorld w = open(dir)) {
            String id = on(w, "/api/v1/users").get(0).id();
            w.act(() -> page(w).show(id));
            w.act(() -> {
                page(w).form.due.setText("30/12/2030");
                page(w).form.save(true);
            });
            assertEquals("30/12/2030", themythofcrawl.project.Due.said(on(w, "/api/v1/users").get(0).due()));
            w.act(() -> {
                page(w).form.due.setText("tuần sau");
                page(w).form.save(true);
            });
            assertEquals("30/12/2030", themythofcrawl.project.Due.said(on(w, "/api/v1/users").get(0).due()), "the date before stays");
            assertTrue(get(w, p -> p.form.unsaved()).contains("tuần sau"));
        }
    }

    @Test
    void theClientSeesOnlyWhatIsMeantForThem() throws Exception {
        try (ListWorld w = open(dir)) {
            ApiGroup g = api(w, "/api/v1/users");
            w.act(() -> page(w).show(g.qa().get(0).id()));
            w.act(() -> {
                page(w).form.say.setText("Nghi là lỗi phân quyền, đừng nói với khách");
                page(w).form.say();
            });
            QaItem q = g.qa().get(0);
            assertFalse(q.thread().get(0).shown(), "a message is for the team unless somebody says otherwise");
            w.t.engine.keepQa(g, q.withMessage(new QaItem.Msg("An", 5, "Chị xem giúp em", false, true)));
            w.t.engine.putQa(g, QaItem.create(QaItem.Kind.INFO, "Ghi chú riêng của nhóm", List.of(), "A", "An"));
            String all = String.valueOf(QaClientView.rows(w.t.ui.project.buildNow(), q.id(), null));
            assertTrue(all.contains("Chị xem giúp em"), all);
            assertFalse(all.contains("đừng nói với khách"), all);
            var sheets = w.t.ui.project.config().sheets;
            var o = new ProjectWorkbook.Options(List.of("A", "B"), "Nộp khách hàng", false, 320, true, List.of(), null, "x");
            Path f = Files.write(dir.resolve("khach.xlsx"), ProjectWorkbook.xlsx(w.t.ui.project.buildNow(), sheets, o));
            String file = String.valueOf(themythofcrawl.excel.Xlsx.readAll(f));
            assertTrue(file.contains("Nhân viên xem được danh sách người dùng"), "the question is there");
            assertFalse(file.contains("đừng nói với khách") || file.contains("Ghi chú riêng của nhóm"));
        }
    }

    @Test
    void theChipsAndTheSearchSayWhatIsHidden() throws Exception {
        try (ListWorld w = open(dir)) {
            w.act(() -> {
                page(w).search.setText("không có đâu");
                page(w).refresh();
            });
            assertEquals(0, titles(w).size());
            assertTrue(get(w, p -> p.empty.title()).contains("Không có câu nào khớp"));
            w.act(() -> page(w).emptyMain.doClick(0));
            assertEquals(1, titles(w).size());
            // from another page the question shows even when a filter hides it
            w.act(() -> {
                page(w).search.setText("không có đâu");
                page(w).open(on(w, "/api/v1/users").get(0).id());
            });
            assertEquals(1, titles(w).size());
            assertEquals("", get(w, p -> p.search.getText()));
        }
    }
}
