package themythofcrawl.ui;

import java.awt.Component;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.swing.Icon;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.UIManager;

import themythofcrawl.core.Text;

/**
 * V_16.13 (B12): the standard questions with Vietnamese buttons. Burp shares the Swing defaults with every extension, so
 * nothing is changed there: the options go into each dialog, and the texts of a file chooser are only set while it is built.
 * Same arguments and results as {@link JOptionPane}.
 */
public final class Ask {
    static final String YES = "Có";
    static final String NO = "Không";
    static final String OK = "Đồng ý";
    static final String CANCEL = "Hủy";
    static final String CLOSE = "Đóng";

    private Ask() {
    }

    static String[] options(int optionType) {
        return switch (optionType) {
            case JOptionPane.YES_NO_OPTION -> new String[] {YES, NO};
            case JOptionPane.YES_NO_CANCEL_OPTION -> new String[] {YES, NO, CANCEL};
            case JOptionPane.OK_CANCEL_OPTION -> new String[] {OK, CANCEL};
            default -> new String[] {CLOSE};
        };
    }

    /** What {@link JOptionPane} answers for the button at {@code index}. */
    static int answer(int optionType, int index) {
        return index < 0 ? JOptionPane.CLOSED_OPTION
                : optionType == JOptionPane.OK_CANCEL_OPTION && index == 1 ? JOptionPane.CANCEL_OPTION : index;
    }

    public static int showConfirmDialog(Component parent, Object message, String title, int optionType) {
        return showConfirmDialog(parent, message, title, optionType, JOptionPane.QUESTION_MESSAGE);
    }

    public static int showConfirmDialog(Component parent, Object message, String title, int optionType, int messageType) {
        String[] o = options(optionType);
        return answer(optionType, JOptionPane.showOptionDialog(parent, message, title, optionType, messageType, null, o, o[0]));
    }

    public static void showMessageDialog(Component parent, Object message, String title, int messageType) {
        String[] o = options(JOptionPane.DEFAULT_OPTION);
        JOptionPane.showOptionDialog(parent, message, title, JOptionPane.DEFAULT_OPTION, messageType, null, o, o[0]);
    }

    public static void showMessageDialog(Component parent, Object message) {
        showMessageDialog(parent, message, Text.EXT_NAME, JOptionPane.INFORMATION_MESSAGE);
    }

    /** The choices have names of their own already. */
    public static int showOptionDialog(Component parent, Object message, String title, int optionType, int messageType, Icon icon,
                                Object[] options, Object first) {
        return JOptionPane.showOptionDialog(parent, message, title, optionType, messageType, icon, options, first);
    }

    public static String showInputDialog(Component parent, Object message, String title, int messageType) {
        return (String) showInputDialog(parent, message, title, messageType, null, null, null);
    }

    public static String showInputDialog(Component parent, Object message, Object first) {
        return (String) showInputDialog(parent, message, Text.EXT_NAME, JOptionPane.QUESTION_MESSAGE, null, null, first);
    }

    public static Object showInputDialog(Component parent, Object message, String title, int messageType, Icon icon, Object[] values, Object first) {
        String[] o = options(JOptionPane.OK_CANCEL_OPTION);
        JOptionPane p = new JOptionPane(message, messageType, JOptionPane.OK_CANCEL_OPTION, icon, o, o[0]);
        p.setWantsInput(true);
        p.setSelectionValues(values);
        p.setInitialSelectionValue(first);
        JDialog d = p.createDialog(parent, title);
        p.selectInitialValue();
        d.setVisible(true);
        d.dispose();
        return input(p.getValue(), p.getInputValue());
    }

    /** Enter in the field leaves no button; "Hủy", Esc and the window's cross give null. */
    static Object input(Object button, Object typed) {
        boolean no = button == null || CANCEL.equals(button) || Integer.valueOf(JOptionPane.CLOSED_OPTION).equals(button);
        return no || typed == JOptionPane.UNINITIALIZED_VALUE ? null : typed;
    }

    // ------------------------------------------------------------------ files
    public static JFileChooser fileChooser() {
        return new Chooser(null);
    }

    public static JFileChooser fileChooser(File in) {
        return new Chooser(in);
    }

    private static final class Chooser extends JFileChooser {
        private static final long serialVersionUID = 1L;

        Chooser(File in) {
            super(in);
        }

        @Override
        public void updateUI() {
            Map<String, Object> before = new LinkedHashMap<>();
            FILES.forEach((k, v) -> {
                Object now = UIManager.get(k);
                before.put(k, java.util.Objects.equals(now, UIManager.getLookAndFeelDefaults().get(k)) ? null : now);
                UIManager.put(k, v);
            });
            try {
                super.updateUI();                            // the file chooser reads its texts here, once
            } finally {
                before.forEach(UIManager::put);
            }
        }
    }

    static final Map<String, String> FILES = files();

    private static Map<String, String> files() {
        Map<String, String> m = new LinkedHashMap<>();
        String[] t = {"openButtonText", "Mở", "openButtonToolTipText", "Mở file đang chọn", "saveButtonText", "Lưu", "saveButtonToolTipText", "Lưu file",
                "cancelButtonText", CANCEL, "cancelButtonToolTipText", "Đóng, không chọn gì", "directoryOpenButtonText", "Mở",
                "directoryOpenButtonToolTipText", "Mở thư mục đang chọn", "openDialogTitleText", "Mở file", "saveDialogTitleText", "Lưu file",
                "lookInLabelText", "Tìm trong:", "saveInLabelText", "Lưu vào:", "fileNameLabelText", "Tên file:", "folderNameLabelText", "Thư mục:",
                "filesOfTypeLabelText", "Loại file:", "upFolderToolTipText", "Lên một cấp", "homeFolderToolTipText", "Thư mục của tôi",
                "newFolderToolTipText", "Tạo thư mục mới", "listViewButtonToolTipText", "Xem dạng danh sách", "detailsViewButtonToolTipText",
                "Xem dạng chi tiết", "acceptAllFileFilterText", "Mọi file", "fileNameHeaderText", "Tên", "fileSizeHeaderText", "Cỡ",
                "fileTypeHeaderText", "Loại", "fileDateHeaderText", "Sửa lúc", "viewMenuLabelText", "Kiểu xem", "refreshActionLabelText", "Tải lại",
                "newFolderActionLabelText", "Thư mục mới", "listViewActionLabelText", "Danh sách", "detailsViewActionLabelText", "Chi tiết",
                "directoryDescriptionText", "Thư mục", "fileDescriptionText", "File"};
        for (int i = 0; i < t.length; i += 2) {
            m.put("FileChooser." + t[i], t[i + 1]);
        }
        return m;
    }
}
