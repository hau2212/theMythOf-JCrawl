package themythofcrawl.ui;

import java.awt.Window;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.swing.JDialog;
import javax.swing.JFrame;

import themythofcrawl.export.ExportSpec;
import themythofcrawl.ui.theme.Theme;

/** Pictures of the page "Xuất file" and of the review on made-up data: {@code java -Dlaf=... [-Dwhat=page,ask,report] -cp ... themythofcrawl.ui.ExportShots <folder>}. */
final class ExportShots {
    private ExportShots() {
    }

    private static void top(ExportDeskWorld x, Path out, String name) throws Exception {
        x.w.idle();
        Thread.sleep(500);
        x.w.idle();
        Window last = null;
        for (Window v : Window.getWindows()) {
            last = v instanceof JDialog d && d.isShowing() ? v : last;
        }
        if (last == null) {
            throw new IllegalStateException("no window for " + name);
        }
        UiPreview.shotWindow(last, out.resolve(name + ".png").toFile());
        Window w = last;
        if (!(name.startsWith("duyet"))) {
            FakeTracking.edt(w::dispose);
        }
    }

    public static void main(String[] args) {
        try {
            run(args);
            System.exit(0);
        } catch (Throwable e) {
            e.printStackTrace();
            System.exit(1);                                       // the threads of JCrawl would keep it running
        }
    }

    /** V_16.20: several files at once, and the kinds that are made of what is open here; with a round and a standard file. */
    private static void more(JFrame[] f, Path out, List<String> what) throws Exception {
        try (ServerWorld x = V1620ExportSameTest.world(Files.createTempDirectory("tmoc-xf"))) {
            MainPanel ui = x.t.ui;
            FakeTracking.edt(() -> {
                f[0] = new JFrame();
                f[0].add(ui.root());
                f[0].setSize(1440, 860);
                f[0].setVisible(true);
            });
            if (what.contains("sets")) {
                for (String k : List.of("set:bo-tung-file", "set:bo-gui-khach", "all", "access", "compare")) {
                    x.act(() -> ui.exportPage.open(k));
                    Thread.sleep(700);
                    x.idle();
                    ListShots.shot(f[0], out, "nhieu_" + k.replace(':', '_'));
                }
                FakeTracking.edt(() -> {
                    ui.exportPage.open("set:bo-tung-file");
                    f[0].setSize(1000, 700);
                });
                x.act(() -> ui.exportPage.go.doClick(0));
                Thread.sleep(500);
                x.idle();
                ListShots.shot(f[0], out, "nhieu_hep");
                FakeTracking.edt(() -> {
                    ui.selectTab(ui.comparePage.panel);
                    f[0].setSize(1366, 768);
                });
                Thread.sleep(500);
                ListShots.shot(f[0], out, "doi_chieu");
            }
            if (what.contains("all")) {
                for (String k : List.of("all", "round", "access")) {
                    x.act(() -> ui.exportPage.openReview(k));
                    Thread.sleep(1200);
                    x.idle();
                    ReviewDialog r = ui.exportPage.review;
                    Thread.sleep(400);
                    UiPreview.shotWindow(r.f.dialog, out.resolve("duyet_" + k + ".png").toFile());
                    if (k.equals("all")) {
                        FakeTracking.edt(() -> r.desk.show(r.desk.tabs().get(0)));
                        Thread.sleep(900);
                        UiPreview.shotWindow(r.f.dialog, out.resolve("duyet_muc_luc.png").toFile());
                    }
                    FakeTracking.edt(r::leaveNow);
                    x.idle();
                }
            }
            FakeTracking.edt(f[0]::dispose);
        }
    }

    /** Two days of work: yesterday's end is known, today some more was done. */
    private static void day(ExportDeskWorld x, JFrame f, Path out) throws Exception {
        MainPanel ui = x.ui;
        themythofcrawl.export.DayBook b = themythofcrawl.export.DayBook.of(ui.project.store().dir());
        themythofcrawl.project.ProjectData d = ui.project.buildNow();
        b.note(d, V1620DayPageTest.ago(2, 18), true);
        b.note(d, V1620DayPageTest.ago(1, 18), true);
        ListWorld.cap(ui.engine, ListWorld.CART, "PUT", "/api/v1/cart/items/9", 200);
        ListWorld.cap(ui.engine, ListWorld.ORDER, "POST", "/api/v1/orders", 200);
        ListWorld.cap(ui.engine, ListWorld.ORDER, "GET", "/api/v1/orders/history", 200);
        ui.engine.awaitCaptures();
        ui.engine.flush();
        x.ask(x.api("GET", "/api/v1/users"), "Khách lẻ có xem được danh sách này không?", "", themythofcrawl.model.QaItem.Severity.MEDIUM);
        x.w.read();
        List<themythofcrawl.project.ProjectData.Row> gone = ui.project.buildNow().visibleRows().stream().filter(r -> r.cell("A").status == themythofcrawl.project.AccStatus.MISSING).toList();
        ui.project.store().mark(gone.get(0).id, "A", themythofcrawl.project.AccStatus.OOS, "", "An", "JCrawl");
        x.w.read();
        x.w.act(() -> ui.exportPage.open("day"));
        x.w.act(() -> ui.exportPage.form.read(true));
        x.settle(ui.exportPage.form.desk);
        ListShots.shot(f, out, "ngay_trang");
        FakeTracking.edt(() -> f.setSize(1000, 700));
        x.settle(ui.exportPage.form.desk);
        ListShots.shot(f, out, "ngay_hep");
        FakeTracking.edt(() -> f.setSize(1440, 860));
        javax.swing.JPopupMenu[] m = new javax.swing.JPopupMenu[1];
        FakeTracking.edt(() -> {
            m[0] = ui.exportPage.form.dayMenu();
            m[0].show(ui.exportPage.form.day, 0, ui.exportPage.form.day.getHeight());
        });
        Thread.sleep(300);
        ListShots.shot(f, out, "ngay_menu");
        FakeTracking.edt(() -> m[0].setVisible(false));
        x.w.act(() -> ui.exportPage.openReview("day"));
        ExportDesk k = ui.exportPage.review.desk;
        x.settle(k);
        for (var t : ListWorld.get(k::tabs)) {
            x.w.act(() -> k.show(k.tabs().stream().filter(y -> y.name().equals(t.name())).findFirst().orElseThrow()));
            x.settle(k);
            UiPreview.shotWindow(ui.exportPage.review.f.dialog, out.resolve("ngay_" + ListWorld.get(k::tabs).indexOf(t) + ".png").toFile());
        }
        FakeTracking.edt(ui.exportPage.review::leaveNow);
        x.w.idle();
    }

    /** Designs of the team: this user may decide for it, and somebody else did as well. */
    private static void shared(ExportDeskWorld x, JFrame f, Path out) throws Exception {
        MainPanel ui = x.ui;
        long now = System.currentTimeMillis();
        ExportSpec ask = ExportSpec.teamAsk(), own = new themythofcrawl.export.ExportStore(x.dir()).copy(ExportSpec.report(), "Nộp khách A");
        x.w.act(() -> {
            themythofcrawl.project.ProjectConfig c = ui.project.store().config();
            c.sheetUrl = "http://127.0.0.1:9/exec";
            c.syncOn = true;
            c.putMember(new themythofcrawl.project.ProjectConfig.Member(ui.project.me(), themythofcrawl.project.ProjectConfig.Role.PIC, List.of("A"), ""));
            c.putMember(new themythofcrawl.project.ProjectConfig.Member("Bình", themythofcrawl.project.ProjectConfig.Role.DEPUTY, List.of("B"), ""));
            for (int i = 0; i < 4; i++) {
                int n = i;
                ExportSpec s = ask.sheet("qa", y -> y.named(n == 0 ? "" : "Câu hỏi " + n, ""));
                ui.project.store().merge(themythofcrawl.export.SharedDesigns.of(ui.project.store().records().values()).share(s, themythofcrawl.export.ExportEdits.NONE, n % 2 == 0 ? "Bình" : "An", now - (4 - n) * 9_000_000L));
            }
            ui.project.store().putAll(themythofcrawl.export.SharedDesigns.of(ui.project.store().records().values()).share(own, themythofcrawl.export.ExportEdits.NONE, "Bình", now), "Bình", "Cả nhóm dùng mẫu Nộp khách A");
            ui.exportPage.designs.again();
        });
        x.w.act(() -> ui.exportPage.open("qa"));
        x.w.act(() -> ui.exportPage.form.desk.draft.look(s -> s.sheet("qa", y -> y.named("Của riêng tôi", ""))));
        x.settle(ui.exportPage.form.desk);
        x.w.act(() -> {
            ui.project.store().merge(themythofcrawl.export.SharedDesigns.of(ui.project.store().records().values()).share(ask, themythofcrawl.export.ExportEdits.NONE, "Bình", now + 9));
            ui.exportPage.designs.again();
        });
        x.settle(ui.exportPage.form.desk);
        ListShots.shot(f, out, "chung_trang");
        javax.swing.JPopupMenu[] m = new javax.swing.JPopupMenu[1];
        FakeTracking.edt(() -> {
            m[0] = ui.exportPage.designMenu();
            m[0].show(ui.exportPage.design, 0, ui.exportPage.design.getHeight());
            for (java.awt.Component c : m[0].getComponents()) {
                if (c instanceof javax.swing.JMenu sub) {
                    sub.getPopupMenu().show(sub, sub.getWidth(), 0);
                }
            }
        });
        Thread.sleep(400);
        FakeTracking.edt(() -> {
            int n = 0;
            for (javax.swing.JPopupMenu p : V1615MenuTest.popups(m[0])) {
                if (p.getWidth() > 0) {
                    java.awt.image.BufferedImage i = new java.awt.image.BufferedImage(p.getWidth(), p.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
                    java.awt.Graphics2D g = i.createGraphics();
                    p.paint(g);
                    g.dispose();
                    try {
                        javax.imageio.ImageIO.write(i, "png", out.resolve("chung_menu" + n++ + ".png").toFile());
                    } catch (java.io.IOException e) {
                        throw new IllegalStateException(e);
                    }
                }
            }
            m[0].setVisible(false);
        });
        x.w.act(() -> ui.exportPage.openReview("qa"));
        x.settle(ui.exportPage.review.desk);
        UiPreview.shotWindow(ui.exportPage.review.f.dialog, out.resolve("chung_duyet.png").toFile());
        FakeTracking.edt(ui.exportPage.review::leaveNow);
        x.w.act(() -> ui.exportPage.open(own.id()));
        x.settle(ui.exportPage.form.desk);
        ListShots.shot(f, out, "chung_cua_nhom");
        x.w.act(() -> ui.exportPage.open("project"));
        x.w.act(() -> ui.exportPage.form.desk.draft.look(s -> s.sheet(s.sheets().stream().filter(y -> y.type() == themythofcrawl.project.SheetDef.Type.LOG).findFirst().map(ExportSpec.Sheet::id).orElse(""), y -> y.on(true))));
        x.w.act(() -> ui.exportPage.openReview("project"));
        ExportDesk d = ui.exportPage.review.desk;
        x.settle(d);
        x.w.act(() -> d.tabs().stream().filter(t -> t.name().startsWith("Nhật ký")).findFirst().ifPresent(d::show));
        x.settle(d);
        UiPreview.shotWindow(ui.exportPage.review.f.dialog, out.resolve("chung_nhat_ky.png").toFile());
        FakeTracking.edt(ui.exportPage.review::leaveNow);
        FakeTracking.edt(() -> javax.swing.SwingUtilities.invokeLater(() -> ui.exportPage.designs.share(ui.exportPage.form.desk.draft, ui.exportPage.form)));
        Thread.sleep(700);
        for (java.awt.Window w : java.awt.Window.getWindows()) {
            if (w instanceof javax.swing.JDialog j && j.isShowing()) {
                UiPreview.shotWindow(j, out.resolve("chung_hoi.png").toFile());
                FakeTracking.edt(j::dispose);
            }
        }
    }

    private static void run(String[] args) throws Exception {
        Path out = Path.of(args[0]);
        Files.createDirectories(out);
        javax.swing.UIManager.setLookAndFeel(System.getProperty("laf"));
        Theme.onThemeChanged();
        List<String> what = List.of(System.getProperty("what", "page,ask,report").split(","));
        JFrame[] f = new JFrame[1];
        if (what.contains("sets") || what.contains("all")) {
            more(f, out, what);
            return;
        }
        try (ExportDeskWorld x = new ExportDeskWorld(Files.createTempDirectory("tmoc-xf"))) {
            MainPanel ui = x.ui;
            ListShots.frame(f, x.w, 1440, 860);
            if (what.contains("page")) {
                for (String n : List.of("BaoCao_CuaHang_20261222.xlsx", "HoiDap_CuaHang_20261223.xlsx", "BaoCao_CuaHang_20261223.xlsx", "a.xlsx", "b.xlsx")) {
                    Files.copy(x.w.file, ui.project.store().reportsDir("noi-bo").resolve(n));
                }
                for (String k : List.of("project", "qa-client", "client", "bugs")) {
                    x.w.act(() -> ui.exportPage.open(k));
                    x.settle(ui.exportPage.form.desk);
                    ListShots.shot(f[0], out, "trang_" + k);
                }
                x.w.act(() -> ui.exportPage.open("project"));
                FakeTracking.edt(() -> f[0].setSize(1000, 700));
                x.settle(ui.exportPage.form.desk);
                ListShots.shot(f[0], out, "trang_hep");
            }
            if (what.contains("news")) {
                x.w.act(() -> ui.exportPage.open("project"));
                x.settle(ui.exportPage.form.desk);
                ListShots.shot(f[0], out, "moi_chua_co");
                for (String k : List.of("project", "qa")) {
                    V1620NewsPageTest.export(x, k.equals("qa") ? themythofcrawl.export.ExportSpec.TEAM_ASK : themythofcrawl.export.ExportSpec.TEAM);
                }
                themythofcrawl.project.ExportWorld.sleep(ui.project.store(), 3);
                x.settle(ui.exportPage.form.desk);
                ListShots.shot(f[0], out, "moi_tat");
                x.ask(x.api("GET", "/api/v1/users"), "Khách lẻ có xem được danh sách này không?", "", themythofcrawl.model.QaItem.Severity.MEDIUM);
                ListWorld.cap(ui.engine, ListWorld.CART, "PUT", "/api/v1/cart/items/9", 200);
                ListWorld.cap(ui.engine, ListWorld.ORDER, "POST", "/api/v1/orders", 200);
                ui.engine.awaitCaptures();
                ui.engine.flush();
                x.w.read();
                String id = ui.project.buildNow().rows().stream().filter(r -> r.key.equals("GET /api/v1/orders/{id}")).findFirst().orElseThrow().id;
                ui.project.store().rowNote(id, "Khách xác nhận chỉ chủ đơn được xem", "An");
                x.w.read();
                x.w.act(() -> ui.exportPage.form.news.setOn(true, true));
                x.w.act(() -> ui.exportPage.form.read(true));
                x.settle(ui.exportPage.form.desk);
                ListShots.shot(f[0], out, "moi_bat");
                FakeTracking.edt(() -> f[0].setSize(1000, 700));
                x.settle(ui.exportPage.form.desk);
                ListShots.shot(f[0], out, "moi_hep");
                FakeTracking.edt(() -> f[0].setSize(1440, 860));
                x.w.act(() -> ui.exportPage.openReview("project"));
                ExportDesk d = ui.exportPage.review.desk;
                x.settle(d);
                UiPreview.shotWindow(ui.exportPage.review.f.dialog, out.resolve("moi_duyet.png").toFile());
                x.w.act(() -> d.show(d.tabs().stream().filter(t -> t.name().equals("Có gì mới")).findFirst().orElseThrow()));
                x.settle(d);
                UiPreview.shotWindow(ui.exportPage.review.f.dialog, out.resolve("moi_sheet.png").toFile());
                FakeTracking.edt(ui.exportPage.review::leaveNow);
                x.w.idle();
            }
            if (what.contains("shared")) {
                shared(x, f[0], out);
            }
            if (what.contains("day")) {
                day(x, f[0], out);
            }
            if (what.contains("fill")) {
                x.w.act(() -> ui.exportPage.open("fill"));
                ListShots.shot(f[0], out, "trang_fill");
                Path client = V1618FillFormTest.client(x.dir().resolve("Danh sach API dot 2.xlsx"));
                FillDialog[] d = new FillDialog[1];
                x.w.act(() -> {
                    d[0] = new FillDialog(ui);
                    d[0].start(client);
                });
                FakeTracking.edt(() -> d[0].form.shown.setSelectedIndex(3, true));
                x.w.act(() -> d[0].form.over.setSelectedIndex(1, true));
                x.w.act(() -> d[0].form.more.doClick(0));
                x.w.idle();
                Thread.sleep(400);
                UiPreview.shotWindow(d[0].frame.dialog, out.resolve("dien.png").toFile());
                x.w.act(() -> d[0].form.words.run());
                top(x, out, "dien_chu");
                FakeTracking.edt(d[0].frame::close);
            }
            if (what.contains("hand")) {
                V1618HandFormTest.typed(x.w);
                x.w.t.ui.project.sync().myExcel().look();
                x.w.act(() -> ui.exportPage.open("total"));
                ListShots.shot(f[0], out, "trang_file_tong");
                HandDialog[] d = new HandDialog[1];
                x.w.act(() -> {
                    d[0] = new HandDialog(ui);
                    d[0].start();
                });
                Thread.sleep(300);
                UiPreview.shotWindow(d[0].frame.dialog, out.resolve("sua_tay.png").toFile());
                x.w.act(() -> d[0].form.part.setSelectedIndex(1, true));
                UiPreview.shotWindow(d[0].frame.dialog, out.resolve("sua_tay_khong.png").toFile());
                FakeTracking.edt(d[0].frame::close);
            }
            for (String k : List.of("ask", "report", "team")) {
                if (!what.contains(k)) {
                    continue;
                }
                x.w.act(() -> ui.exportPage.openReview(k.equals("ask") ? "qa-client" : k.equals("report") ? "client" : "project"));
                x.settle(ui.exportPage.review.desk);
                top(x, out, "duyet_" + k);
                ReviewDialog r = ui.exportPage.review;
                if (k.equals("ask")) {
                    ExportDesk d = r.desk;
                    String sheet = d.spec().sheets().stream().filter(ExportSpec.Sheet::on).findFirst().orElseThrow().id();
                    x.w.act(() -> {
                        d.draft.addColumn(sheet, "Hạn xử lý", "Deadline", "30/12", true, null);
                        r.pane.table.table.setRowSelectionInterval(1, 1);
                        r.pane.table.table.setColumnSelectionInterval(4, 4);
                        r.pane.table.drop(r.pane.table.pickedRows(), true);
                    });
                    x.settle(d);
                    x.w.act(() -> d.draft.look(s -> s.pictures(themythofcrawl.project.ProjectWorkbook.Pictures.IN_ROW, 320)));
                    x.settle(d);
                    String q = d.seen().look().keys().get(0);
                    x.w.act(() -> d.draft.edit(e -> e.cell(q, themythofcrawl.project.Columns.Q_QUESTION, r.pane.table.text(new ReviewTable.Spot(q, themythofcrawl.project.Columns.Q_QUESTION)),
                            "Mật khẩu: Abc@12345 của tài khoản lan@shop.example.test")));
                    x.settle(d);
                    top(x, out, "duyet_ask_sua");
                    x.w.act(() -> ReviewParts.secrets(ui, r.f, d, z -> { }));
                    top(x, out, "bi_mat");
                    x.w.act(() -> ReviewParts.column(ui, r.f, d, sheet, null, null));
                    top(x, out, "them_cot");
                    String withPictures = ui.engine.qaRows().stream().filter(y -> y.item().imgs().size() == 2).findFirst().orElseThrow().item().id();
                    x.w.act(() -> ReviewParts.pictures(ui, r.f, d, withPictures));
                    top(x, out, "anh_cua_cau");
                } else if (k.equals("team")) {
                    x.w.act(() -> ReviewParts.sheets(ui, r.f, r.desk));
                    x.settle(r.desk);
                    top(x, out, "sua_sheet");
                }
                FakeTracking.edt(r::leaveNow);
                x.w.idle();
            }
            FakeTracking.edt(f[0]::dispose);
        }
    }
}
