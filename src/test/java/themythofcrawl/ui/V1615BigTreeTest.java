package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.tree.TreePath;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;
import themythofcrawl.core.WorkScope;

/** V_16.15: the new tree with real public APIs (16 OpenAPI specs, thousands of rows): right, and quick enough to work in. */
class V1615BigTreeTest {
    @Test
    @Speed
    void thousandsOfRowsOfRealApis() throws Exception {
        try (TreeSite s = new TreeSite()) {
            int want = 0;
            java.util.Set<String> seen = new java.util.HashSet<>();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(new GZIPInputStream(
                    V1615BigTreeTest.class.getResourceAsStream("/nhan_dien_that.tsv.gz")), StandardCharsets.UTF_8))) {
                for (String line; (line = in.readLine()) != null;) {
                    String[] f = line.split("\t", -1);
                    String template = f[1].substring(f[1].indexOf(' ') + 1);
                    if (!seen.add(f[0] + f[1])) {
                        continue;
                    }
                    // the feature branches a person would make: product > the fixed parts of the path
                    List<String> parts = new ArrayList<>();
                    parts.add(f[0]);
                    for (String p : template.split("/")) {
                        if (!p.isBlank() && !p.contains("{") && parts.size() < 6) {
                            parts.add(p);
                        }
                    }
                    s.e.setDestination(themythofcrawl.core.Hierarchy.join(parts));
                    s.e.process(new themythofcrawl.app.Engine.Message(new themythofcrawl.model.Service(f[0].replace(':', '.'), 443, true),
                            (f[2] + " " + f[4] + " HTTP/1.1\r\nHost: " + f[0].replace(':', '.') + "\r\n\r\n").getBytes(StandardCharsets.UTF_8),
                            "HTTP/1.1 200 OK\r\n\r\n{}".getBytes(StandardCharsets.UTF_8), "https://" + f[0].replace(':', '.') + f[4]),
                            "Proxy", true, s.e.activeBranch().id());
                    want++;
                }
            }
            int apis = s.e.groups().size();
            assertTrue(apis > 1000, want + " -> " + apis);
            TreeSite.onEdt(() -> {
                long t0 = System.nanoTime();
                s.build();
                long built = System.nanoTime();
                s.bt.expandFolders(true);
                s.size();
                long open = System.nanoTime();
                int rows = s.tree.getRowCount();
                int shown = 0;
                for (int r = 0; r < rows; r++) {
                    shown += s.node(r).kind == Node.Kind.GROUP ? 1 : 0;
                }
                assertEquals(apis, shown, "every API has exactly one row, no matter how the branches are joined");
                for (themythofcrawl.model.ApiGroup g : s.e.groups()) {
                    Node f = s.row(g.branch());
                    assertTrue(f != null && f.payload.equals(themythofcrawl.core.Hierarchy.normalize(g.branch())),
                            "the row of a branch with an API is the branch itself: " + g.branch());
                }
                JViewport v = new JScrollPane(s.tree).getViewport();
                v.setSize(1200, 700);
                BufferedImage img = new BufferedImage(1200, 700, BufferedImage.TYPE_INT_RGB);
                long rebuilt = System.nanoTime();
                for (int i = 0; i < 5; i++) {
                    s.bt.rebuild(false);
                    s.tree.getPreferredSize();
                }
                rebuilt = (System.nanoTime() - rebuilt) / 5;
                // the page a person looks at, painted from top to bottom, with one branch being worked on
                s.bt.setWork(WorkScope.of(List.of(s.e.groups().get(apis / 2).branch())));
                long paint = 0;
                long worst = 0;
                int pages = 0;
                for (int y = 0; y + 700 < s.tree.getHeight(); y += Math.max(700, s.tree.getHeight() / 60)) {
                    Graphics2D g = img.createGraphics();
                    g.translate(0, -y);
                    g.setClip(0, y, 1200, 700);
                    long p = System.nanoTime();
                    s.tree.paint(g);
                    p = System.nanoTime() - p;
                    g.dispose();
                    paint += p;
                    worst = pages < 5 ? 0 : Math.max(worst, p);
                    pages++;
                }
                int grey = 0;
                for (int r = 1; r < rows; r++) {
                    grey += s.bt.look().dimmed(s.node(r)) ? 1 : 0;
                }
                String said = String.format("cây thật: %d API, %d dòng, dựng %d ms, mở hết %d ms, dựng lại %d ms, vẽ một trang %.1f ms (lâu nhất %.1f), %d dòng xám%n",
                        apis, rows, (built - t0) / 1_000_000, (open - built) / 1_000_000, rebuilt / 1_000_000, paint / 1e6 / pages, worst / 1e6, grey);
                System.out.print(said);
                if (System.getProperty("measure") != null) {
                    java.nio.file.Files.writeString(java.nio.file.Path.of(System.getProperty("measure")), said);
                }
                assertTrue(rebuilt / 1_000_000 < 1500, "rebuild " + rebuilt / 1_000_000 + " ms");
                assertTrue(paint / 1e6 / pages < 150, "a page takes " + paint / 1e6 / pages + " ms");
                TreePath last = s.tree.getPathForRow(rows - 1);
                assertEquals(s.tree.getPreferredSize().height - s.tree.getInsets().bottom,
                        s.tree.getRowBounds(rows - 1).y + s.tree.getPathBounds(last).height, "the last row ends where the tree ends");
            });
        }
    }
}
