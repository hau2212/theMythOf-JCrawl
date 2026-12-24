package themythofcrawl.ui;

import java.awt.Window;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.swing.JDialog;
import javax.swing.JFrame;

import themythofcrawl.project.ApiList;
import themythofcrawl.ui.theme.Theme;

/** Pictures of the pages of Dự án on made-up data: {@code java -Dlaf=... [-Dwhat=list,...] -cp ... themythofcrawl.ui.ListShots <folder>}. */
final class ListShots {
    private ListShots() {
    }

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args[0]);
        Files.createDirectories(out);
        String laf = System.getProperty("laf");
        if (laf != null) {
            javax.swing.UIManager.setLookAndFeel(laf);
            Theme.onThemeChanged();
        }
        List<String> what = List.of(System.getProperty("what", "list,file,bare").split(","));
        JFrame[] f = new JFrame[1];
        if (what.contains("bare")) {
            try (ListWorld w = new ListWorld().bare(Files.createTempDirectory("tmoc-ds"))) {
                frame(f, w, 1440, 820);
                w.act(() -> w.t.ui.selectTab(w.page().panel));
                shot(f[0], out, "chua_file");
                w.act(() -> w.page().view(ApiList.View.FILE));
                shot(f[0], out, "chua_file_so_voi");
                FakeTracking.edt(f[0]::dispose);
            }
        }
        try (ListWorld w = new ListWorld().open(Files.createTempDirectory("tmoc-ds"))) {
            frame(f, w, 1440, 820);
            w.act(() -> w.t.ui.selectTab(w.page().panel));
            if (what.contains("list")) {
                w.act(() -> w.page().table.pick(w.page().facts().data.rows().stream().filter(r -> r.path.endsWith("/users")).findFirst().orElseThrow().id));
                shot(f[0], out, "tien_do");
                w.act(() -> w.page().view(ApiList.View.FILE));
                shot(f[0], out, "so_voi_file");
                w.act(() -> w.page().view(ApiList.View.ACCESS));
                shot(f[0], out, "phan_quyen");
                w.act(() -> {
                    w.page().view(ApiList.View.PROGRESS);
                    w.page().search.setText("zzz");
                    w.page().fill();
                });
                shot(f[0], out, "loc_het");
                w.act(() -> {
                    w.page().open();
                    w.page().table.fixed.selectAll();
                });
                shot(f[0], out, "nhieu");
                FakeTracking.edt(() -> f[0].setSize(1000, 700));
                w.idle();
                shot(f[0], out, "hep");
                FakeTracking.edt(() -> f[0].setSize(1440, 820));
                w.idle();
            }
            if (what.contains("file")) {
                w.act(() -> new BaselineDialog(w.t.ui, null).start(w.file));
                dialog(w, out, "nap_file");
                List<List<Object>> rows = new java.util.ArrayList<>(ListWorld.rows());
                rows.remove(3);
                rows.add(List.of(21, "GET", "/api/v1/reports", "Báo cáo"));
                rows.set(1, List.of(2, "GET", "/api/v2/products", ListWorld.PROD));
                ListWorld.write(w.file, List.of("STT", "PROTOCOL", "PATH", "POSITION"), rows);
                w.act(() -> new BaselineDialog(w.t.ui, w.list()).start(w.file));
                dialog(w, out, "nap_lai");
                w.act(() -> ListColumnsDialog.open(w.page()));
                dialog(w, out, "cot");
            }
        }
        System.exit(0);
    }

    static void frame(JFrame[] f, ListWorld w, int width, int height) throws Exception {
        FakeTracking.edt(() -> {
            f[0] = new JFrame("JCrawl");
            f[0].add(w.t.ui.root());
            f[0].setSize(width, height);
            f[0].setVisible(true);
        });
        w.idle();
    }

    static void shot(JFrame f, Path out, String name) throws Exception {
        Thread.sleep(300);
        UiPreview.shot(f, out.resolve(name + ".png").toFile());
    }

    static void dialog(ListWorld w, Path out, String name) throws Exception {
        w.idle();
        Thread.sleep(400);
        for (Window x : Window.getWindows()) {
            if (x instanceof JDialog d && d.isShowing()) {
                UiPreview.shotWindow(d, new File(out.toFile(), name + ".png"));
                FakeTracking.edt(d::dispose);
            }
        }
    }
}
