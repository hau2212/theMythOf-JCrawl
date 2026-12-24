package themythofcrawl.ui;

import java.awt.Window;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import javax.swing.JDialog;
import javax.swing.JFrame;

import themythofcrawl.server.WriteLog.Want;
import themythofcrawl.ui.theme.Theme;

/** Pictures of the page "Server" on made-up data: {@code java -Dlaf=... -cp ... themythofcrawl.ui.ServerShots <folder>}. */
final class ServerShots {
    private ServerShots() {
    }

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args[0]);
        Files.createDirectories(out);
        String laf = System.getProperty("laf");
        if (laf != null) {
            javax.swing.UIManager.setLookAndFeel(laf);
            Theme.onThemeChanged();
        }
        List<String> what = List.of(System.getProperty("what", "page,after,run").split(","));
        JFrame[] f = new JFrame[1];
        try (ServerWorld w = new ServerWorld().open(Files.createTempDirectory("tmoc-sv"))) {
            FakeTracking.edt(() -> {
                f[0] = new JFrame("JCrawl");
                f[0].add(w.t.ui.root());
                f[0].setSize(1440, 820);
                f[0].setVisible(true);
            });
            w.idle();
            if (what.contains("page")) {
                page(w, f[0], out);
            }
            if (what.contains("after")) {
                after(w, f[0], out);
            }
            if (what.contains("run")) {
                run(w, f[0], out);
            }
        }
        System.exit(0);
    }

    private static void page(ServerWorld w, JFrame f, Path out) throws Exception {
        ServerPage p = w.page();
        w.pick("/api/v1/orders/88/cancel");
        shot(f, out, "sv_can_lam");
        w.act(() -> p.pane.fields.get("name").setText("Đơn đã mua: hủy đơn"));
        shot(f, out, "sv_dang_sua");
        w.act(() -> p.pane.fields.get("name").setText(""));
        w.act(() -> {
            p.tab(ServerPage.Tab.LIST);
            p.by(ServerPage.By.BRANCH);
        });
        shot(f, out, "sv_danh_sach");
        w.act(p::stats);
        dialogs(out, "sv_thong_ke");
        w.act(() -> ServerEditor.nameMany(w.t.ui, w.t.ui.tracking.items()));
        dialogs(out, "sv_dat_ten");
        w.act(() -> ServerEditor.ask(w.t.ui, "Ghi lên server", "Sửa tên", w.t.ui.tracking.place(), names(w), ""));
        dialogs(out, "sv_hoi_truoc");
    }

    private static void after(ServerWorld w, JFrame f, Path out) throws Exception {
        ServerPage p = w.page();
        // somebody else is faster with one line, one is gone
        w.t.line("s2").put("name", "Đơn đã mua: xem đơn");
        w.t.line("s2").put("updated_by", "binh");
        w.t.start(w.t.ui.tracking.place(), names(w), "");
        w.t.line("s1").put("name", "Hủy đơn (Bình đặt)");
        w.t.line("s7").put("note", "Chỉ quản lý xem");
        for (String x : List.of("s1", "s7", "s8")) {
            w.t.line(x).put("updated_by", "binh");
            w.t.line(x).put("updated_at", "2026-12-24T09:4" + x.charAt(1) + ":00+07:00");
        }
        w.t.line("s8").put("owner", "Chi");
        w.fetch();
        w.act(() -> {
            p.by(ServerPage.By.HOST);
            p.tab(ServerPage.Tab.LOG);
            p.table.table.changeSelection(0, 0, false, false);
        });
        shot(f, out, "sv_lich_su");
        w.act(() -> {
            p.tab(ServerPage.Tab.CHANGES);
            p.table.table.changeSelection(0, 0, false, false);
        });
        shot(f, out, "sv_thay_doi");
        w.act(() -> {
            p.tab(ServerPage.Tab.TODO);
            p.table.pick("s:s2");
        });
        shot(f, out, "sv_nguoi_khac_sua");
        w.act(p.decide::doClick);
        dialogs(out, "sv_chon_ban");
        w.act(() -> {
            p.tab(ServerPage.Tab.LIST);
            p.table.table.selectAll();
        });
        shot(f, out, "sv_nhieu");
        FakeTracking.edt(() -> f.setSize(1000, 700));
        w.idle();
        shot(f, out, "sv_hep");
        FakeTracking.edt(() -> f.setSize(1440, 820));
        w.act(() -> p.search.setText("zzz"));
        Thread.sleep(300);
        shot(f, out, "sv_loc_het");
        w.act(() -> p.search.setText(""));
    }

    private static void run(ServerWorld w, JFrame f, Path out) throws Exception {
        ServerPage p = w.page();
        // both at once: a round that is read and names that are written
        w.t.page = 5;
        w.t.ui.tracking.writes.gapMs = 400;
        java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1), on = new java.util.concurrent.CountDownLatch(1);
        w.t.meanwhile = c -> {
            if (c.endsWith("?page=3") && on.getCount() > 0) {
                on.countDown();
                try {
                    go.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        FakeTracking.edt(() -> {
            p.tab(ServerPage.Tab.TODO);
            w.t.ui.tracking.refresh(false);
        });
        on.await();
        FakeTracking.edt(() -> w.t.ui.tracking.writes.start("Đặt tên theo nhánh", w.t.ui.tracking.place(), names(w), "", p::ended));
        shot(f, out, "sv_dang_doc");
        go.countDown();
        Thread.sleep(2300);
        shot(f, out, "sv_dang_ghi");
        FakeTracking.edt(() -> w.t.ui.tracking.writes.stop());
        w.idle();
        shot(f, out, "sv_da_dung");
    }

    private static List<Want> names(ServerWorld w) {
        return w.t.ui.tracking.items().stream().filter(i -> i.url().contains("shop")).limit(9).map(i -> Want.of(i, Map.of("name", i.name() + " mới " + i.id()))).toList();
    }

    private static void shot(JFrame f, Path out, String name) throws Exception {
        Thread.sleep(250);
        UiPreview.shot(f, out.resolve(name + ".png").toFile());
    }

    private static void dialogs(Path out, String name) throws Exception {
        Thread.sleep(400);
        boolean any = false;
        for (Window x : Window.getWindows()) {
            if (x instanceof JDialog d && d.isShowing()) {
                any = true;
                UiPreview.shotWindow(d, out.resolve(name + ".png").toFile());
                FakeTracking.edt(d::dispose);
            }
        }
        if (!any) {
            System.out.println("no window for " + name);
        }
    }
}
