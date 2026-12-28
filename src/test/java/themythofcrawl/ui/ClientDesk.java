package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

import themythofcrawl.client.ClientBook;
import themythofcrawl.client.ClientHand;
import themythofcrawl.client.SharedFile;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.PictureBytes;

/** The page Khách hàng with a made-up project: questions with pictures, the shared file, and a client who writes in it. */
final class ClientDesk implements AutoCloseable {
    static final String[] ASKED = {"Nhân viên xem được danh sách người dùng. Có đúng thiết kế không?", "Giỏ hàng giữ bao lâu khi khách không thanh toán?", "Hủy đơn đã giao có được không?",
        "Ai sửa được giá sản phẩm? Hiện tài khoản nhân viên kho sửa được giá ở màn hình chi tiết sản phẩm, trong khi menu không có mục này.", "Thống kê gồm những ngày nào?"};

    final ListWorld w;
    final Path drive;
    private long tick = 5_000;

    ClientDesk(Path dir) throws Exception {
        w = V1617QaPageTest.open(dir);
        drive = Files.createDirectories(dir.resolve("onedrive"));
    }

    ClientDesk five() throws Exception {
        String[] at = {"/api/v1/cart", "/api/v1/orders", "/api/v1/products", "/api/v1/admin/stats"};
        for (int i = 0; i < at.length; i++) {
            ask(at[i], ASKED[i + 1], i == 0 ? 2 : i == 1 ? 1 : 0);
        }
        return this;
    }

    /** That many more on one API, the first ones with a picture. */
    void many(int n, int pictures) throws Exception {
        ApiGroup g = V1617QaPageTest.api(w, "/api/v1/products");
        byte[] pic = screen("Nhiều", 1280, 720);
        for (int i = 0; i < n; i++) {
            List<String> l = i < pictures ? List.of(w.t.engine.addQaImage(g, pic)) : List.of();
            w.t.engine.putQa(g, QaItem.create(QaItem.Kind.QA, "Câu hỏi số " + i + " về màn hình sản phẩm, có đúng thiết kế không?", l, "A", "An"));
        }
        w.act(() -> {
            w.t.ui.qaPage.latest();
            page().fill();
        });
    }

    QaItem ask(String path, String question, int pictures) throws Exception {
        ApiGroup g = V1617QaPageTest.api(w, path);
        List<String> names = new ArrayList<>();
        for (int i = 0; i < pictures; i++) {
            names.add(w.t.engine.addQaImage(g, screen(question + " " + i, i == 0 ? 1280 : 2600, i == 0 ? 720 : 1300)));
        }
        QaItem q = QaItem.create(QaItem.Kind.QA, question, names, "A", "An");
        w.t.engine.putQa(g, q);
        Thread.sleep(2);                              // the numbers follow the time they were asked
        w.act(() -> {
            w.t.ui.qaPage.latest();
            page().fill();
        });
        return q;
    }

    /** Something that looks like a screen of a shop. */
    static byte[] screen(String title, int width, int height) {
        BufferedImage i = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = i.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        boolean wide = width > 2000;                                   // a window on a large screen with nothing in most of it
        g.setColor(wide ? Color.WHITE : new Color(0xF5F7FA));
        g.fillRect(0, 0, width, height);
        g.setColor(new Color(0x1F4E8C));
        g.fillRect(0, 0, wide ? 960 : width, 56);
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 20));
        g.drawString("Cửa hàng ABC, trang quản trị", 24, 36);
        for (int k = 0; k < 6; k++) {
            g.setColor(Color.WHITE);
            g.fillRect(24, 90 + k * 64, Math.min(width - 48, 900), 52);
            g.setColor(new Color(0x333333));
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
            g.drawString("Dòng " + (k + 1) + ": " + title, 40, 122 + k * 64);
        }
        g.dispose();
        return PictureBytes.png(i);
    }

    /** A file of its own with these questions, as the page Xuất file makes it. @return its folder */
    Path round(int... no) throws Exception {
        var st = w.t.ui.project.store();
        List<String> ids = java.util.Arrays.stream(no).mapToObj(this::id).toList();
        var o = new themythofcrawl.project.ProjectWorkbook.Options(List.of("A", "B"), "Nộp khách hàng", false, 320, true, List.of(), null, "x").only(ids);
        var defs = st.config().sheets.stream().filter(themythofcrawl.project.SheetDef::enabled)
                .filter(s -> s.type() != themythofcrawl.project.SheetDef.Type.LOG && s.type() != themythofcrawl.project.SheetDef.Type.INFO).toList();
        var s = themythofcrawl.project.ClientRound.send(st, themythofcrawl.project.ProjectWorkbook.xlsx(w.t.ui.project.buildNow(), defs, o), "HoiDap.xlsx", "An", java.util.Map.of("qa", ids));
        w.act(() -> page().rounds.read());
        return s.dir();
    }

    ClientPage page() {
        return w.t.ui.clientPage;
    }

    SharedFile file() {
        return page().file();
    }

    <T> T get(Function<ClientPage, T> f) throws Exception {
        return ListWorld.get(() -> f.apply(page()));
    }

    boolean is(java.util.function.Predicate<ClientPage> f) throws Exception {
        return Boolean.TRUE.equals(get(f::test));
    }

    int count(themythofcrawl.project.ClientBoard.Group g) throws Exception {
        return get(p -> (int) p.board().count(g));
    }

    /** Opens the page and waits until it knows everything. */
    ClientDesk show() throws Exception {
        w.act(() -> w.t.ui.selectTab(page().panel));
        w.act(page()::wake);
        return this;
    }

    /** Waits until the page has read, also when a read was going on. */
    void read() throws Exception {
        w.act(page()::read);
        w.idle();
    }

    Path at() {
        return drive.resolve("HoiDap_CuaHang.xlsx");
    }

    ClientUpdate.Job job(Set<String> in) {
        return new ClientUpdate.Job(file().made() ? null : at(), in, ClientBook.Layout.PAGES, "vi", true, false, "");
    }

    /** What the button of the dialog does. */
    void write(Set<String> in) throws Exception {
        ClientUpdate.Desk d = ListWorld.get(page()::desk);
        ClientUpdate.Job j = job(in);
        SharedFile.Written[] r = new SharedFile.Written[1];
        r[0] = d.write(j, true, x -> { }, () -> false);
        w.act(() -> page().written(j, r[0]));
        w.idle();
    }

    void writeAll() throws Exception {
        write(new LinkedHashSet<>(w.t.engine.qaRows().stream().map(r -> r.item()).filter(themythofcrawl.client.Asks::open).map(QaItem::id).toList()));
    }

    void client(Consumer<ClientHand> what) throws Exception {
        client(Path.of(file().state().path), what);
        read();
    }

    void client(Path f, Consumer<ClientHand> what) throws Exception {
        ClientHand h = new ClientHand(f);
        what.accept(h);
        h.save(f);
        Files.setLastModifiedTime(f, FileTime.fromMillis(System.currentTimeMillis() + (tick += 1000)));
    }

    QaItem item(int no) {
        return w.t.engine.qaRows().stream().map(r -> r.item()).filter(q -> q.question().equals(ASKED[no - 1])).findFirst().orElseThrow();
    }

    String id(int no) {
        return item(no).id();
    }

    @Override
    public void close() throws Exception {
        w.close();
    }
}
