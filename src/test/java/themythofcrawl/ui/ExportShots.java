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
