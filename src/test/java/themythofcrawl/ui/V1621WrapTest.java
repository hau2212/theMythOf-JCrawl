package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import themythofcrawl.ui.kit.WrappedText;

/** V_16.21: a text that wraps is given the height it needs at every width, or its last line can not be read. */
class V1621WrapTest {
    @Test
    void noLineIsCutAtAnyWidth() throws Exception {
        String[] words = {"PATCH", "/api/v1/users/15/role", "Cửa hàng", ">", "icon \"Đơn đã mua\"", "lần sau", "a", "được", "09:04 hôm nay,", "/a/rất/dài/không/có/dấu/cách/nào/để/xuống/dòng", "iiii", "WWW"};
        Random dice = new Random(3);
        SwingUtilities.invokeAndWait(() -> {
            int roomy = 0, all = 0;
            for (int i = 0; i < 1500; i++) {
                StringBuilder s = new StringBuilder();
                for (int k = 1 + dice.nextInt(12); k > 0; k--) {
                    s.append(words[dice.nextInt(words.length)]).append(k > 1 ? " " : "");
                }
                WrappedText t = WrappedText.body(s.toString(), 300);
                int w = 60 + dice.nextInt(400);
                t.setSize(w, 10);
                int given = t.getPreferredSize().height;
                JTextArea real = new JTextArea(s.toString());
                real.setFont(t.getFont());
                real.setLineWrap(true);
                real.setWrapStyleWord(true);
                real.setMargin(t.getMargin());
                real.setBorder(null);
                real.setSize(w, 10);
                int needs = real.getPreferredSize().height;
                assertTrue(given >= needs, w + " px: " + given + " < " + needs + " for " + s);
                all++;
                roomy += given > needs + real.getFontMetrics(real.getFont()).getHeight() / 2 ? 1 : 0;
            }
            assertTrue(roomy < all / 10, "too much room in " + roomy + " of " + all);
        });
    }
}
