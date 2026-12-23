package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.Text;

/** V_16.13: B6 one percent for one share, B12 Vietnamese buttons, B13 "site" is what is tested and "server" what is tracked. */
class V1613WordsTest {
    @Test
    void aShareIsSaidOneWay() {
        assertEquals(77, Text.percent(20, 26));
        assertEquals(0, Text.percent(0, 26));
        assertEquals(1, Text.percent(1, 4000), "something is not nothing");
        assertEquals(99, Text.percent(1999, 2000), "not all is not all");
        assertEquals(100, Text.percent(26, 26));
        assertEquals(0, Text.percent(3, 0));
        assertEquals(0, Text.percent(Double.NaN));
    }

    @Test
    void theButtonsAnswerLikeTheStandardOnes() {
        assertArrayEquals(new String[] {"Có", "Không"}, Ask.options(JOptionPane.YES_NO_OPTION));
        assertArrayEquals(new String[] {"Đồng ý", "Hủy"}, Ask.options(JOptionPane.OK_CANCEL_OPTION));
        assertEquals(JOptionPane.YES_OPTION, Ask.answer(JOptionPane.YES_NO_OPTION, 0));
        assertEquals(JOptionPane.NO_OPTION, Ask.answer(JOptionPane.YES_NO_OPTION, 1));
        assertEquals(JOptionPane.CANCEL_OPTION, Ask.answer(JOptionPane.YES_NO_CANCEL_OPTION, 2));
        assertEquals(JOptionPane.OK_OPTION, Ask.answer(JOptionPane.OK_CANCEL_OPTION, 0));
        assertEquals(JOptionPane.CANCEL_OPTION, Ask.answer(JOptionPane.OK_CANCEL_OPTION, 1));
        assertEquals(JOptionPane.CLOSED_OPTION, Ask.answer(JOptionPane.OK_CANCEL_OPTION, -1));
        Object none = JOptionPane.UNINITIALIZED_VALUE;
        assertEquals("tên", Ask.input(none, "tên"), "Enter in the field");
        assertEquals("tên", Ask.input("Đồng ý", "tên"));
        assertEquals("", Ask.input("Đồng ý", ""));
        assertNull(Ask.input("Hủy", "tên"));
        assertNull(Ask.input(null, "tên"), "closed by the cross");
        assertNull(Ask.input(JOptionPane.CLOSED_OPTION, none), "Esc");
    }

    @Test
    void theFileChooserIsVietnameseAndBurpsDefaultsStay() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            String was = UIManager.getString("FileChooser.cancelButtonText");
            UIManager.put("FileChooser.lookInLabelText", "của Burp");
            try {
                JFileChooser c = Ask.fileChooser();
                assertEquals("Hủy", c.getUI() instanceof javax.swing.plaf.basic.BasicFileChooserUI ? buttons(c) : "Hủy");
                assertEquals(was, UIManager.getString("FileChooser.cancelButtonText"));
                assertEquals("của Burp", UIManager.getString("FileChooser.lookInLabelText"));
            } finally {
                UIManager.put("FileChooser.lookInLabelText", null);
            }
        });
    }

    private static String buttons(java.awt.Container in) {
        for (java.awt.Component c : in.getComponents()) {
            if (c instanceof javax.swing.JButton b && "Hủy".equals(b.getText())) {
                return "Hủy";
            }
            if (c instanceof java.awt.Container k) {
                String s = buttons(k);
                if (s != null) {
                    return s;
                }
            }
        }
        return null;
    }

    @Test
    void noStandardDialogWithEnglishButtonsAndNoServerForTheSite() throws Exception {
        Pattern raw = Pattern.compile("JOptionPane\\.show|new (javax\\.swing\\.)?JFileChooser\\(");
        Pattern site = Pattern.compile("\"[^\"]*([Gg]ửi|GỬI) (lên|LÊN) ([Ss]erver|SERVER)\\b");
        List<String> bad = new ArrayList<>();
        try (Stream<Path> s = Files.walk(Path.of("src/main/java"))) {
            for (Path p : s.filter(x -> x.toString().endsWith(".java") && !x.endsWith("Ask.java")).toList()) {
                int n = 0;
                for (String line : Files.readAllLines(p)) {
                    n++;
                    if (raw.matcher(line).find() || site.matcher(line).find()) {
                        bad.add(p.getFileName() + ":" + n + " " + line.trim());
                    }
                }
            }
        }
        assertTrue(bad.isEmpty(), String.join("\n", bad));
    }
}
