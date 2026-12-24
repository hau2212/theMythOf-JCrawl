package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.swing.JButton;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Compare.Group;

/** V_16.16: the page "Đối chiếu" on the made-up project of {@link CompareWorld}, and the hands of the user. */
abstract class ComparePageBase {
    @TempDir
    Path dir;
    CompareWorld w;
    ComparePage p;

    @BeforeEach
    void open() throws Exception {
        w = new CompareWorld().open(dir);
        p = w.page();
    }

    @AfterEach
    void close() throws Exception {
        w.sound();
        w.close();
    }

    void group(Group g) throws Exception {
        w.act(() -> p.cards.choose(g));
    }

    /** Ticks these rows of the group. */
    void tick(Entry... of) throws Exception {
        for (Entry x : of) {
            w.act(() -> {
                assertTrue(p.table.pick(x.key()), x.toString());
                p.table.space();
            });
        }
    }

    void press(JButton b) throws Exception {
        w.act(() -> {
            assertTrue(b.isVisible() && b.isEnabled(), b.getText());
            b.doClick(0);
        });
    }

    /** Picks it and presses a button of the pane on the right. */
    void side(Entry x, String text) throws Exception {
        w.act(() -> {
            assertTrue(p.table.pick(x.key()), x.toString());
            JButton b = p.side.buttons.stream().filter(o -> o.getText().equals(text)).findFirst().orElse(null);
            assertNotNull(b, text + " của " + p.side.buttons.stream().map(JButton::getText).toList());
            b.doClick(0);
        });
    }

    int rows() throws Exception {
        return CompareWorld.get(() -> {
            int n = 0;
            for (int r = 0; r < p.table.table.getRowCount(); r++) {
                n += p.table.table.getValueAt(r, CompareTable.PATH).toString().startsWith("/") ? 1 : 0;
            }
            return n;
        });
    }

    void each(Consumer<Group> c) {
        for (Group g : Group.values()) {
            c.accept(g);
        }
    }

    void push(Entry... of) throws Exception {
        Map<Entry, LoggerExportDialog.Row> rows = CompareDialogs.stored(List.of(of));
        assertEquals(of.length, rows.size());
        w.act(() -> p.send(new CompareDialogs.Push(rows, List.of(), false)));
    }

    JButton first(Group g) throws Exception {
        group(g);
        w.act(() -> p.table.pick(w.view0().groups().get(g).get(0).key()));
        return CompareWorld.get(() -> p.side.buttons.get(0));
    }

    static String words(javax.swing.JPopupMenu m) {
        StringBuilder sb = new StringBuilder();
        for (java.awt.Component c : m.getComponents()) {
            if (c instanceof javax.swing.JMenuItem i) {
                sb.append(i.getText()).append('\n');
            }
        }
        return sb.toString();
    }
}
