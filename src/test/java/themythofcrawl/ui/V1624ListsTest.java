package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.ListCellRenderer;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicComboBoxRenderer;
import javax.swing.plaf.basic.BasicListUI;
import javax.swing.plaf.metal.MetalComboBoxUI;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.model.QaItem;
import themythofcrawl.project.ClientRound;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.kit.ThemedList;

/**
 * V_16.24: the rows of a list say what the extension writes, whatever theme is put on them from outside. In Burp the lists of Hỏi đáp and
 * Khách hàng read {@code Item[round=null, number=3]}: its theme had put its own renderer on them.
 */
class V1624ListsTest {
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ListCellRenderer<Object> foreign(ListCellRenderer r) {
        return r;
    }

    private static final Map<String, Consumer<JList<Object>>> LIST = new LinkedHashMap<>();
    private static final Map<String, Consumer<JComboBox<Object>>> COMBO = new LinkedHashMap<>();

    static {
        LIST.put("another renderer", l -> l.setCellRenderer(new DefaultListCellRenderer()));
        LIST.put("the renderer of a theme", l -> l.setCellRenderer(foreign(new DefaultListCellRenderer.UIResource())));
        LIST.put("no renderer", l -> l.setCellRenderer(null));
        for (int h : new int[] {-1, 1, 16, 20, 90}) {
            LIST.put("rows of " + h, l -> l.setFixedCellHeight(h));
        }
        LIST.put("narrow rows", l -> l.setFixedCellWidth(20));
        LIST.put("another delegate", l -> l.setUI(new BasicListUI()));
        LIST.put("updateUI", JList::updateUI);
        LIST.put("updateComponentTreeUI", SwingUtilities::updateComponentTreeUI);

        COMBO.put("another renderer", b -> b.setRenderer(new DefaultListCellRenderer()));
        COMBO.put("the renderer of a theme", b -> b.setRenderer(foreign(new BasicComboBoxRenderer.UIResource())));
        COMBO.put("no renderer", b -> b.setRenderer(null));
        COMBO.put("another delegate", b -> b.setUI(new MetalComboBoxUI()));
        COMBO.put("updateUI", JComboBox::updateUI);
        COMBO.put("updateComponentTreeUI", SwingUtilities::updateComponentTreeUI);
    }

    private record Item(String round, int number) {
    }

    private static final class Words extends DefaultListCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean focus) {
            super.getListCellRendererComponent(l, v, i, sel, focus);
            setText(v instanceof Item x ? "Vòng " + x.number() : "");
            return this;
        }
    }

    private static ThemedList<Object> list() {
        DefaultListModel<Object> m = new DefaultListModel<>();
        for (int i = 1; i < 6; i++) {
            m.addElement(new Item(null, i));
        }
        ThemedList<Object> l = new ThemedList<>(m);
        l.setCellRenderer(new Words());
        return l;
    }

    private static int[] picture(Component c, int w, int h) {
        c.setSize(w, h);
        c.doLayout();
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        c.paint(g);
        g.dispose();
        return img.getRGB(0, 0, w, h, null, 0, w);
    }

    private static List<String> words(JList<Object> l) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < l.getModel().getSize(); i++) {
            StringBuilder b = new StringBuilder();
            words(l.getCellRenderer().getListCellRendererComponent(l, l.getModel().getElementAt(i), i, false, false), b);
            out.add(b.toString());
        }
        return out;
    }

    private static void words(Component c, StringBuilder b) {
        if (c instanceof JLabel l && l.getText() != null) {
            b.append(l.getText()).append(' ');
        }
        if (c.getAccessibleContext() != null && c.getAccessibleContext().getAccessibleName() != null) {
            b.append(c.getAccessibleContext().getAccessibleName()).append(' ');
        }
        if (c instanceof Container k) {
            for (Component x : k.getComponents()) {
                words(x, b);
            }
        }
    }

    @Test
    void aListKeepsItsOwnRows() throws Exception {
        TreeSite.onEdt(() -> {
            for (int own : new int[] {0, 34}) {
                ThemedList<Object> l = list();
                l.rowHeight(own);
                l.setBackground(Color.WHITE);
                l.setForeground(Color.BLACK);
                l.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
                List<String> said = words(l);
                assertEquals("Vòng 1", said.get(0).substring(0, 6));
                int[] looked = picture(l, 240, 200);
                ListCellRenderer<? super Object> mine = l.getCellRenderer();
                List<String> names = new ArrayList<>(LIST.keySet());
                Random r = new Random(7);
                for (int i = 0; i < names.size() * 6; i++) {
                    String n = names.get(i < names.size() ? i : r.nextInt(names.size()));
                    LIST.get(n).accept(l);
                    assertSame(mine, l.getCellRenderer(), n);
                    assertEquals(own == 0 ? -1 : own, l.getFixedCellHeight(), n);
                    assertEquals(said, words(l), n);
                    assertTrue(Arrays.equals(looked, picture(l, 240, 200)), n + ": looks the same");
                }
            }
        });
    }

    @Test
    void aChoiceKeepsItsWords() throws Exception {
        TreeSite.onEdt(() -> {
            ThemedCombo<Object> b = new ThemedCombo<>(new Object[] {new Item(null, 1), new Item(null, 2)});
            b.setRenderer(new Words());
            ListCellRenderer<? super Object> mine = b.getRenderer();
            for (int again = 0; again < 2; again++) {
                for (Map.Entry<String, Consumer<JComboBox<Object>>> e : COMBO.entrySet()) {
                    e.getValue().accept(b);
                    assertSame(mine, b.getRenderer(), e.getKey());
                }
            }
        });
    }

    /** One without a renderer of its own takes what the theme gives, like any other. */
    @Test
    void aPlainChoiceFollowsTheTheme() throws Exception {
        TreeSite.onEdt(() -> {
            ThemedCombo<String> b = new ThemedCombo<>(new String[] {"GET", "POST"});
            DefaultListCellRenderer theirs = new DefaultListCellRenderer();
            b.setRenderer(theirs);
            assertSame(theirs, b.getRenderer());
        });
    }

    @Test
    void askedForItsSizeAgainItKeepsItsHeight() throws Exception {
        TreeSite.onEdt(() -> {
            ThemedList<Object> l = list();
            l.remeasure();
            assertEquals(-1, l.getFixedCellHeight());
            l.rowHeight(41);
            l.remeasure();
            assertEquals(41, l.getFixedCellHeight());
        });
    }

    private static void find(Component c, List<JList<Object>> lists, List<JComboBox<Object>> combos) {
        if (c instanceof JList<?> l) {
            @SuppressWarnings("unchecked")
            JList<Object> x = (JList<Object>) l;
            lists.add(x);
        }
        if (c instanceof JComboBox<?> b) {
            @SuppressWarnings("unchecked")
            JComboBox<Object> x = (JComboBox<Object>) b;
            combos.add(x);
        }
        if (c instanceof Container k) {
            for (Component x : k.getComponents()) {
                find(x, lists, combos);
            }
        }
    }

    /** The two pages of the picture, and every other one, after Burp's theme was put on them again and again. */
    @Test
    void everyListOfEveryPageSaysTheSame(@TempDir Path dir) throws Exception {
        Pattern raw = Pattern.compile("\\w+\\[\\w+=|\\b[a-z]+(\\.[a-z]\\w*)*\\.[A-Z]\\w*@[0-9a-f]+");
        try (ListWorld w = V1617QaPageTest.open(dir)) {
            String[] at = {"/api/v1/cart", "/api/v1/orders", "/api/v1/products"};
            for (int i = 0; i < at.length; i++) {
                w.t.engine.putQa(V1617QaPageTest.api(w, at[i]), QaItem.create(QaItem.Kind.QA, "Câu hỏi số " + i, List.of(), "A", "An"));
            }
            w.read();
            w.act(() -> {
                w.t.ui.qaPage.refresh();
                w.t.ui.qaPage.read();
                w.t.ui.clientPage.rounds.read();
            });
            ClientRound.send(w.t.ui.project.store(), new byte[] {'P', 'K'}, "HoiDap.xlsx", "An", Map.of("qa", ListWorld.get(() ->
                    w.t.ui.clientPage.candidates().stream().limit(2).map(a -> a.item().id()).toList())));
            w.act(() -> w.t.ui.clientPage.rounds.read());
            FakeTracking.edt(() -> {
                List<JList<Object>> lists = new ArrayList<>();
                List<JComboBox<Object>> combos = new ArrayList<>();
                find(w.t.ui.root(), lists, combos);
                assertTrue(lists.size() >= 4, "lists on the pages: " + lists.size());
                for (JList<?> l : List.of(w.t.ui.qaPage.list, w.t.ui.clientPage.rounds.list)) {
                    assertTrue(lists.contains(l) && l.getModel().getSize() > 1, l.getAccessibleContext().getAccessibleName() + " has rows: " + l.getModel().getSize());
                }
                int rows = 0;
                for (JList<Object> l : lists) {
                    String name = l.getAccessibleContext().getAccessibleName();
                    List<String> said = words(l);
                    rows += said.size();
                    int high = l.getFixedCellHeight();
                    said.forEach(s -> assertFalse(raw.matcher(s).find(), name + ": " + s));
                    LIST.forEach((n, x) -> {
                        x.accept(l);
                        assertEquals(said, words(l), name + ": " + n);
                        assertEquals(high, l.getFixedCellHeight(), name + ": " + n);
                    });
                }
                assertTrue(rows > 20, "rows: " + rows);
                int own = 0;
                for (JComboBox<Object> b : combos) {
                    ListCellRenderer<? super Object> r = b.getRenderer();
                    if (r != null && r.getClass().getPackageName().startsWith("themythofcrawl.")) {
                        own++;
                        COMBO.forEach((n, x) -> {
                            x.accept(b);
                            assertSame(r, b.getRenderer(), n);
                        });
                    }
                }
                assertTrue(own > 0, "choices with words of their own: " + own);
            });
        }
    }

    /** A new list is one of these two, so no page can come back to the words of a constant. */
    @Test
    void thereIsNoOtherKindOfList() throws IOException {
        Pattern bad = Pattern.compile("new (javax\\.swing\\.)?J(List|ComboBox)\\b|extends J(List|ComboBox)\\b|\\bsetFixedCell(Height|Width)\\(");
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java") && !f.endsWith("kit/ThemedList.java") && !f.endsWith("kit/ThemedCombo.java")).toList()) {
                int n = 0;
                for (String line : Files.readString(p, StandardCharsets.UTF_8).split("\n")) {
                    n++;
                    if (bad.matcher(line).find()) {
                        found.add(p.getFileName() + ":" + n + " " + line.trim());
                    }
                }
            }
        }
        assertEquals(List.of(), found);
    }
}
