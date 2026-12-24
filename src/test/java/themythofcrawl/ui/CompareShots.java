package themythofcrawl.ui;

import java.awt.Window;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.swing.JDialog;
import javax.swing.JFrame;

import themythofcrawl.app.Compare.Group;
import themythofcrawl.ui.theme.Theme;

/** Pictures of "Đối chiếu" on made-up data: {@code java -Dlaf=... -cp ... themythofcrawl.ui.CompareShots <folder>}. */
final class CompareShots {
    private CompareShots() {
    }

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args[0]);
        Files.createDirectories(out);
        String laf = System.getProperty("laf");
        if (laf != null) {
            javax.swing.UIManager.setLookAndFeel(laf);
            Theme.onThemeChanged();
        }
        try (CompareWorld w = new CompareWorld().open(Files.createTempDirectory("tmoc-dc"))) {
            JFrame[] f = new JFrame[1];
            FakeTracking.edt(() -> {
                f[0] = new JFrame("JCrawl");
                f[0].add(w.t.ui.root());
                f[0].setSize(1440, 820);
                f[0].setVisible(true);
                w.t.ui.selectTab(w.page().panel);
            });
            w.idle();
            System.out.println(w.counts() + " hosts " + w.view().hosts().size() + "/" + w.view().known());
            if (Boolean.getBoolean("list")) {
                w.view().groups().forEach((g, l) -> l.forEach(x -> System.out.println(x + (x.ask() == null ? "" : " " + x.forms()))));
            }
            shot(f[0], out, "chinh");
            for (Group g : List.of(Group.PUSH, Group.SERVER, Group.UNSURE, Group.SAME)) {
                w.act(() -> w.page().cards.choose(g));
                shot(f[0], out, g.name().toLowerCase());
            }
            w.act(() -> {
                w.page().cards.choose(Group.HISTORY);
                w.page().table.tickAll();
            });
            shot(f[0], out, "chon");
            FakeTracking.edt(() -> f[0].setSize(1000, 700));
            w.idle();
            shot(f[0], out, "hep");
            FakeTracking.edt(() -> f[0].setSize(1440, 820));
            w.act(() -> w.page().table.untick());
            w.act(() -> w.page().chooseHosts());
            dialog(out, "host");
            w.act(() -> {
                w.page().cards.choose(Group.PUSH);
                w.page().push(w.view0().groups().get(Group.PUSH));
            });
            dialog(out, "day");
            w.act(() -> w.page().askIgnore(List.of(w.view0().groups().get(Group.PUSH).get(0))));
            dialog(out, "bo_qua");
        }
        System.exit(0);
    }

    private static void shot(JFrame f, Path out, String name) throws Exception {
        Thread.sleep(300);
        UiPreview.shot(f, out.resolve(name + ".png").toFile());
    }

    private static void dialog(Path out, String name) throws Exception {
        Thread.sleep(400);
        for (Window w : Window.getWindows()) {
            if (w instanceof JDialog d && d.isShowing()) {
                UiPreview.shotWindow(d, new File(out.toFile(), name + ".png"));
                FakeTracking.edt(d::dispose);
            }
        }
    }
}
