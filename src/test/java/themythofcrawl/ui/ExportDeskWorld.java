package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.QaItem;

/** V_16.18: {@link ListWorld} with questions and pictures, and a review of one of its files without a window around it. */
final class ExportDeskWorld implements AutoCloseable {
    final ListWorld w = new ListWorld();
    final MainPanel ui;
    ReviewPane pane;
    ExportDesk desk;
    final Host host = new Host();

    /** Answers what it was told to; says what it was asked. */
    final class Host implements ReviewPane.Host {
        final Deque<Object> answers = new ArrayDeque<>();
        final List<String> asked = new ArrayList<>();
        String why = "?";

        @Override
        public DialogFrame frame() {
            return null;
        }

        @Override
        public int ask(String title, String body, String... options) {
            asked.add(title);
            return answers.isEmpty() ? options.length - 1 : (Integer) answers.poll();
        }

        @Override
        public String name(String question, String now) {
            asked.add(question);
            return (String) answers.poll();
        }

        @Override
        public void can(String no) {
            why = no;
        }

        @Override
        public void reread(Runnable then) {
            ui.background("export-read", ui.project::buildNow, d -> {
                desk.with(d, desk.extra());
                then.run();
            });
        }
    }

    static byte[] picture(int w, int h, Color ground) {
        try {
            BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = i.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, w, h);
            g.setColor(ground);
            g.fillRect(0, 0, w, h / 8);
            g.fillRect(w / 10, h / 4, w / 2, h / 16);
            g.setColor(new Color(0xD5DAE3));
            for (int k = 0; k < 6; k++) {
                g.fillRect(w / 10, h * (6 + k * 2) / 18, w * 8 / 10, h / 28);
            }
            g.dispose();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            javax.imageio.ImageIO.write(i, "png", o);
            return o.toByteArray();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    ApiGroup api(String method, String path) {
        return w.t.engine.groups().stream().filter(g -> (g.path().equals(path) || g.path().replaceAll("/\\d+", "/{id}").equals(path)) && g.method().equals(method)).findFirst().orElseThrow();
    }

    QaItem ask(ApiGroup g, String question, String english, QaItem.Severity s, Color... pictures) throws Exception {
        List<QaItem.QaImage> l = new ArrayList<>();
        for (Color c : pictures) {
            l.add(new QaItem.QaImage(w.t.engine.addQaImage(g, picture(640, 400, c)), l.isEmpty() ? QaItem.QaImage.Role.STEP : QaItem.QaImage.Role.ACTUAL, l.size() + 1, "Bước " + (l.size() + 1), "", ""));
        }
        QaItem q = QaItem.create(QaItem.Kind.QA, question, List.of(), "A", "An").edit().english(english).severity(s).done().withImages(l);
        w.act(() -> w.t.engine.putQa(g, q));
        Thread.sleep(2);                                          // the order of the questions is the one they were written in
        return q;
    }

    Path dir() {
        return w.dir;
    }

    ExportDeskWorld(Path dir) throws Exception {
        w.open(dir);
        ui = w.t.ui;
        ask(api("GET", "/api/v1/cart"), "Giỏ hàng giữ bao lâu khi khách không thanh toán?", "How long is the cart kept when the customer does not pay?", QaItem.Severity.LOW, new Color(0x2563EB));
        ask(api("GET", "/api/v1/orders/{id}"), "Nhân viên xem được đơn của chi nhánh khác khi đổi số trong đường dẫn. Có đúng ý không?\nNếu không thì chặn ở đâu?", "", QaItem.Severity.HIGH, new Color(0xD97706), new Color(0x059669));
        ask(api("POST", "/api/v1/cart/items"), "Thêm số lượng âm vẫn được nhận, giá thành số âm. Có chủ ý không?", "", QaItem.Severity.HIGH);
        w.read();
        w.act(ui.exportPage::reload);
    }

    /** The review of this file, on top of the project as it is. */
    ExportDeskWorld review(String design) throws Exception {
        ExportDraft.State s = ListWorld.get(() -> ui.exportPage.designs.state(design));
        var d = ui.project.buildNow();
        var x = ExportFiles.extra(ui.project.store(), ui.project.sync(), List.of(), ListWorld.get(() -> new HereSheets(ui)));
        w.act(() -> {
            desk = new ExportDesk(ui, new ExportDraft(s.spec(), s.edits()));
            pane = new ReviewPane(ui, ui.exportPage.designs, desk, host);
            desk.show(s.spec().sheets().stream().filter(k -> k.on() && !themythofcrawl.project.Columns.of(k.type()).isEmpty()).findFirst().orElseThrow().id());
            desk.with(d, x);
        });
        settle();
        return this;
    }

    /** What is worked out is that of the last change. */
    void settle() throws Exception {
        settle(desk);
    }

    void settle(ExportDesk d) throws Exception {
        long end = System.currentTimeMillis() + 20_000;
        do {
            w.idle();
            Thread.sleep(5);
            if (System.currentTimeMillis() > end) {
                throw new AssertionError("still working: busy " + ListWorld.get(d::busy) + ", " + ListWorld.get(d::tab) + ", " + ListWorld.get(d::tabs) + ", " + ListWorld.get(() -> d.made() == null ? null : d.made().problems()));
            }
        } while (ListWorld.get(() -> d.data() != null && d.wrong().isEmpty() && !d.current()));
        w.idle();
    }

    void act(Runnable r) throws Exception {
        w.act(r);
        settle();
    }

    ExportSpec spec() throws Exception {
        return ListWorld.get(desk::spec);
    }

    @Override
    public void close() throws Exception {
        if (desk != null) {
            FakeTracking.edt(desk::close);
        }
        w.close();
    }
}
