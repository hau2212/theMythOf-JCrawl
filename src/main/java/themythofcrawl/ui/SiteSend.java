package themythofcrawl.ui;

import java.awt.Component;
import java.awt.GridLayout;
import java.util.Collection;
import java.util.List;

import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;

import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;

/**
 * V_16.13 (G6): the question before JCrawl sends requests to the tested site. Only POST / PUT / PATCH / DELETE are asked
 * about, they may change real data. "Đẩy" (to the tracking server) never comes here: it sends nothing to the site.
 */
final class SiteSend {
    enum Answer {
        SEND, SEND_AND_REMEMBER, CANCEL
    }

    /** Test seam: no dialog in tests. */
    interface Asker {
        Answer ask(Component parent, String text);
    }

    static final int SHOWN = 12;
    static volatile Asker asker = SiteSend::dialog;
    /** "Không hỏi lại" lasts until Burp is reopened, it is never saved. */
    private static volatile boolean remembered;

    private SiteSend() {
    }

    static void askAgain() {
        remembered = false;
    }

    /** True = go on. {@code requests} is what will really go out for all of {@code gs}. */
    static boolean ok(Component parent, Collection<ApiGroup> gs, int requests) {
        if (requests <= 0 || remembered || gs == null) {
            return true;
        }
        List<ApiGroup> actions = gs.stream().filter(g -> ActionEngine.isActionMethod(g.method())).toList();
        if (actions.isEmpty()) {
            return true;
        }
        Answer a = asker.ask(parent, text(gs.size(), actions, requests));
        remembered = a == Answer.SEND_AND_REMEMBER;
        return a != Answer.CANCEL;
    }

    static String text(int apis, List<ApiGroup> actions, int requests) {
        StringBuilder sb = new StringBuilder("Sắp gửi " + requests + " request thật tới site đang test (" + apis + " API).\n"
                + actions.size() + " API có thể tạo, sửa hoặc xóa dữ liệu:\n\n");
        for (ApiGroup g : actions.subList(0, Math.min(SHOWN, actions.size()))) {
            sb.append("   ").append(g.method()).append(' ').append(Text.shortPath(g.path(), 84)).append('\n');
        }
        if (actions.size() > SHOWN) {
            sb.append("   và ").append(actions.size() - SHOWN).append(" API nữa\n");
        }
        return sb.append("\nBản 200 đang có vẫn được giữ, kết quả mới nằm riêng.\n"
                + "Muốn đưa bản đã có lên server theo dõi thì dùng Đẩy lên server, không cần gửi lại.").toString();
    }

    private static Answer dialog(Component parent, String text) {
        JTextArea t = new JTextArea(text, Math.min(22, text.split("\n").length + 1), 74);
        t.setEditable(false);
        JCheckBox keep = new JCheckBox("Không hỏi lại tới khi mở lại Burp");
        JPanel south = new JPanel(new GridLayout(0, 1));
        south.add(new JLabel(" "));
        south.add(keep);
        JPanel p = new JPanel(new java.awt.BorderLayout());
        p.add(new JScrollPane(t), java.awt.BorderLayout.CENTER);
        p.add(south, java.awt.BorderLayout.SOUTH);
        Object[] options = {"Gửi tới site", "Thôi"};
        int c = JOptionPane.showOptionDialog(Ui.ownerWindow(parent), p, "Gửi tới site đang test", JOptionPane.DEFAULT_OPTION,
                JOptionPane.WARNING_MESSAGE, null, options, options[1]);
        return c != 0 ? Answer.CANCEL : keep.isSelected() ? Answer.SEND_AND_REMEMBER : Answer.SEND;
    }
}
