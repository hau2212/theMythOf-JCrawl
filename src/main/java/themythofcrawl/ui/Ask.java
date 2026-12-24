package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.UIManager;
import javax.swing.text.JTextComponent;

import themythofcrawl.core.Text;
import themythofcrawl.ui.kit.SectionHeader;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.13 (B12): the standard questions with Vietnamese buttons. Burp shares the Swing defaults with every extension, so
 * nothing is changed there: the options go into each dialog, and the texts of a file chooser are only set while it is built.
 * Same arguments and results as {@link JOptionPane}, whose constants the pages use; V_16.17: the frame is our own.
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

    // ------------------------------------------------------------------ words
    /**
     * What a question says: its title is the thing that is about to be done, the rest stands below it.
     *
     * @param button the word on the main button, "" = "Có"
     * @param risky  red or orange, and Enter does not press it
     */
    record Said(String title, String body, String button, Function<Theme, Theme.Token> tone, boolean risky) {
    }

    /** The verbs that say enough alone on a button. */
    private static final String[] VERBS = {"Xóa vĩnh viễn", "Xóa", "Quên", "Bỏ", "Gửi", "Đẩy", "Ghi đè", "Ghi", "Khôi phục", "Đặt lại", "Đếm lại", "Thay", "Chép", "Bật", "Tạo", "Nạp", "Gộp", "Chuyển", "Dùng", "Lưu",
        "Thêm", "Ẩn", "Áp dụng", "Mở phòng", "Tách"};
    private static final int TITLE = 92;

    static Said question(String text, String title) {
        String t = Text.nz(text).strip(), head = generic(title) ? "" : title.strip(), body = t;
        if (head.isEmpty()) {
            int q = t.indexOf('?'), line = t.indexOf('\n'), end = line > 0 && (q < 0 || line < q) ? line : q;
            if (end > 0 && end <= TITLE) {
                head = t.substring(0, end).strip();
                body = t.substring(end + (t.charAt(end) == '?' ? 1 : 0)).strip();
            } else {
                head = "Cần bạn xác nhận";
            }
        }
        String verb = "";
        for (String v : VERBS) {
            if ((head + " ").startsWith(v + " ") || body.length() > 0 && generic(title) && (t + " ").startsWith(v + " ")) {
                verb = v;
                break;
            }
        }
        return new Said(head, body, verb, tone(verb), risky(verb));
    }

    private static boolean generic(String title) {
        return title == null || title.isBlank() || title.equals(Text.EXT_NAME);
    }

    static Function<Theme, Theme.Token> tone(String button) {
        return button.startsWith("Xóa") || button.startsWith("Quên") || button.startsWith("Bỏ ") || button.equals("Bỏ") || button.startsWith("Ghi đè") ? t -> t.danger
                : button.startsWith("Gửi") || button.startsWith("Đẩy") || button.startsWith("Ghi lên") || button.equals("Ghi") ? t -> t.send : t -> t.accent;
    }

    /** What can not be taken back is never what a stray Enter does. */
    static boolean risky(String button) {
        Theme t = Theme.current();
        return tone(button).apply(t) != t.accent;
    }

    private static boolean no(Object option) {
        String s = String.valueOf(option);
        return s.equals(CANCEL) || s.equals(CLOSE) || s.equals(NO) || s.startsWith("Để sau") || s.startsWith("Hủy");
    }

    // ------------------------------------------------------------------ the frame
    /** V_16.17: one look for every question, message and field to fill in: title, words or form, buttons at the right with the main one last. */
    static final class Sheet {
        final JPanel root = new JPanel(new BorderLayout());
        final List<JButton> buttons = new ArrayList<>();
        /** What Enter presses. */
        JButton first;
        JComponent field;
        private int chosen = -1;
        private Runnable close = () -> { };

        Sheet(String title, Object message, Function<Theme, Theme.Token> titleTone, Object[] options, int main, boolean risky) {
            SectionHeader head = new SectionHeader(title, "", null, titleTone);
            JPanel north = new JPanel(new BorderLayout());
            north.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_3, Theme.SPACE_4, 0, Theme.SPACE_4));
            north.add(head);
            root.add(north, BorderLayout.NORTH);
            JComponent body = body(message);
            if (body != null) {
                JPanel mid = new JPanel(new BorderLayout());
                mid.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_4, Theme.SPACE_3, Theme.SPACE_4));
                mid.add(body);
                root.add(mid, BorderLayout.CENTER);
            }
            JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.SPACE_2, 0));
            south.setBorder(BorderFactory.createCompoundBorder(new DialogFrame.TopLine(), BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_2, Theme.SPACE_2, Theme.SPACE_2)));
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < options.length; i++) {
                if (i != main && no(options[i])) {
                    order.add(i);
                }
            }
            for (int i = 0; i < options.length; i++) {
                if (i != main && !no(options[i])) {
                    order.add(i);
                }
            }
            if (main >= 0 && main < options.length) {
                order.add(main);
            }
            JButton cancel = null;
            for (int i : order) {
                String says = String.valueOf(options[i]);
                Runnable run = () -> choose(i);
                boolean isMain = i == main && !no(options[i]);
                JButton b = isMain ? Ui.solid(says, tone(says), run) : Ui.secondaryBtn(says, null, run);
                Ui.key(b, "LEFT", () -> step(b, -1));
                Ui.key(b, "RIGHT", () -> step(b, 1));
                WindowHabits.follow(b, () -> first);
                buttons.add(b);
                south.add(b);
                if (cancel == null && no(options[i])) {
                    cancel = b;
                }
                if (i == main) {
                    first = b;
                }
            }
            if (risky && cancel != null) {
                first = cancel;
            }
            root.add(south, BorderLayout.SOUTH);
        }

        private void step(JButton from, int by) {
            int i = buttons.indexOf(from) + by;
            if (i >= 0 && i < buttons.size()) {
                buttons.get(i).requestFocusInWindow();
            }
        }

        private static JComponent body(Object message) {
            if (message instanceof JComponent c) {
                return c;
            }
            if (message instanceof Object[] many) {
                JPanel p = new JPanel();
                p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
                for (Object o : many) {
                    JComponent c = body(o);
                    if (c != null) {
                        c.setAlignmentX(0);
                        p.add(c);
                    }
                }
                return p;
            }
            String s = message == null ? "" : message.toString().strip();
            return s.isEmpty() ? null : WrappedText.body(s, Theme.current().scaled(WIDTH));
        }

        void choose(int i) {
            chosen = i;
            close.run();
        }

        /** Waits for the answer: the index of the button, -1 when it was closed. */
        int ask(Component parent, String title) {
            Window owner = parent == null ? null : Ui.ownerWindow(parent);
            JDialog d = new JDialog(owner, title, java.awt.Dialog.ModalityType.APPLICATION_MODAL);
            close = d::dispose;
            d.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
            d.setContentPane(root);
            JRootPane r = d.getRootPane();
            r.registerKeyboardAction(e -> choose(-1), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
            if (first != null) {
                r.setDefaultButton(first);
                r.registerKeyboardAction(e -> first.doClick(), KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, java.awt.event.InputEvent.CTRL_DOWN_MASK), JComponent.WHEN_IN_FOCUSED_WINDOW);
            }
            fit(d, owner);
            d.addWindowListener(new WindowAdapter() {
                @Override
                public void windowOpened(WindowEvent e) {
                    Component in = field != null ? field : DialogFrame.firstField(root);
                    if (in instanceof JTextComponent t) {
                        t.selectAll();
                    }
                    if (in != null) {
                        in.requestFocusInWindow();
                    } else if (first != null) {
                        first.requestFocusInWindow();
                    }
                }
            });
            d.setLocationRelativeTo(owner == null ? parent : owner);
            d.setVisible(true);
            return chosen;
        }

        private void fit(JDialog d, Window owner) {
            Theme t = Theme.current();
            java.awt.Rectangle screen = (owner == null ? d : owner).getGraphicsConfiguration().getBounds();
            d.addNotify();
            int w = Math.max(t.scaled(WIDTH), Math.min(root.getPreferredSize().width, screen.width - 80));
            java.awt.Insets in = d.getInsets();
            d.setSize(w + in.left + in.right, 300);
            d.validate();
            DialogFrame.stale(root);                         // wrapped text knows its height once it has a width
            d.validate();
            d.setSize(w + in.left + in.right, Math.min(root.getPreferredSize().height + in.top + in.bottom, screen.height - 80));
            d.validate();
        }
    }

    private static final int WIDTH = 460;

    static Sheet sheet(Object message, String title, int messageType, Object[] options, int main) {
        String said = message instanceof String ? (String) message : "";
        boolean plain = options.length == 1;
        if (plain) {
            String head = !generic(title) ? title : messageType == JOptionPane.ERROR_MESSAGE ? "Không làm được" : messageType == JOptionPane.WARNING_MESSAGE ? "Cần xem lại" : "Thông báo";
            return named(new Sheet(head, message, messageType == JOptionPane.ERROR_MESSAGE ? t -> t.danger : null, options, 0, false), head);
        }
        Said q = question(said, title);
        Object[] named = options.clone();
        if (options.length == 2 && YES.equals(options[0]) && NO.equals(options[1]) && !q.button().isEmpty()) {
            named[0] = q.button();
            named[1] = CANCEL;
        } else if (options.length == 2 && OK.equals(options[0]) && !q.button().isEmpty()) {
            named[0] = q.button();
        }
        return named(new Sheet(q.title(), said.isEmpty() ? message : q.body(), null, named, main, main >= 0 && main < named.length && risky(String.valueOf(named[main]))), q.title());
    }

    private static Sheet named(Sheet s, String title) {
        s.root.setName(title);
        return s;
    }

    private static int ask(Component parent, Object message, String title, int messageType, Object[] options, int main) {
        Sheet s = sheet(message, title, messageType, options, main);
        return s.ask(parent, s.root.getName());
    }

    // ------------------------------------------------------------------ what the pages call
    public static int showConfirmDialog(Component parent, Object message, String title, int optionType) {
        return showConfirmDialog(parent, message, title, optionType, JOptionPane.QUESTION_MESSAGE);
    }

    public static int showConfirmDialog(Component parent, Object message, String title, int optionType, int messageType) {
        return answer(optionType, ask(parent, message, title, messageType, options(optionType), 0));
    }

    public static void showMessageDialog(Component parent, Object message, String title, int messageType) {
        ask(parent, message, title, messageType, options(JOptionPane.DEFAULT_OPTION), 0);
    }

    public static void showMessageDialog(Component parent, Object message) {
        showMessageDialog(parent, message, Text.EXT_NAME, JOptionPane.INFORMATION_MESSAGE);
    }

    /** The choices have names of their own already; {@code first} is the main one. */
    public static int showOptionDialog(Component parent, Object message, String title, int optionType, int messageType, Icon icon,
                                Object[] options, Object first) {
        int main = -1;
        for (int i = 0; i < options.length; i++) {
            main = options[i].equals(first) ? i : main;
        }
        int i = ask(parent, message, title, messageType, options, main);
        return i < 0 ? JOptionPane.CLOSED_OPTION : i;
    }

    public static String showInputDialog(Component parent, Object message, String title, int messageType) {
        return (String) showInputDialog(parent, message, title, messageType, null, null, null);
    }

    public static String showInputDialog(Component parent, Object message, Object first) {
        return (String) showInputDialog(parent, message, Text.EXT_NAME, JOptionPane.QUESTION_MESSAGE, null, null, first);
    }

    public static Object showInputDialog(Component parent, Object message, String title, int messageType, Icon icon, Object[] values, Object first) {
        Sheet s = input(message, title, values, first);
        int i = s.ask(parent, s.root.getName());
        return input(i < 0 ? null : i == 0 ? OK : CANCEL, s.field instanceof JComboBox<?> c ? c.getSelectedItem() : ((JTextField) s.field).getText());
    }

    /** One thing to fill in: what it is stands above the field, not in it. */
    static Sheet input(Object message, String title, Object[] values, Object first) {
        JComponent field;
        if (values != null) {
            JComboBox<Object> c = new JComboBox<>(values);
            c.setSelectedItem(first);
            c.setMaximumRowCount(14);
            field = c;
        } else {
            field = new JTextField(first == null ? "" : first.toString(), 30);
        }
        String label = message instanceof JComponent ? "" : String.valueOf(message).strip(), head = generic(title) ? "" : title;
        if (label.endsWith(":")) {
            label = label.substring(0, label.length() - 1);
        }
        if (head.isEmpty()) {                                // "Tên mẫu cột mới" is the title, what follows it stays below
            int end = Math.min(at(label, '\n'), Math.min(at(label, '.'), at(label, '(')));
            end = Math.min(end, end > TITLE ? at(label, ',') : end);
            head = label.isEmpty() || end > TITLE ? "Nhập" : label.substring(0, end).strip();
            label = head.equals("Nhập") ? label : label.substring(Math.min(label.length(), end + (end < label.length() && label.charAt(end) != '(' ? 1 : 0))).strip();
        }
        field.getAccessibleContext().setAccessibleName(head);
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        if (message instanceof JComponent c) {
            p.add(c, BorderLayout.NORTH);
        } else if (!label.isEmpty()) {
            p.add(WrappedText.body(label, Theme.current().scaled(WIDTH)), BorderLayout.NORTH);
        }
        JPanel in = new JPanel(new BorderLayout());
        in.add(field, BorderLayout.NORTH);
        p.add(in, BorderLayout.CENTER);
        field.setPreferredSize(new java.awt.Dimension(field.getPreferredSize().width, Theme.current().scaled(Theme.CONTROL)));
        String verb = question("", head).button();
        Sheet s = named(new Sheet(head, p, null, new Object[] {verb.isEmpty() || risky(verb) ? OK : verb, CANCEL}, 0, false), head);
        s.field = field;
        return s;
    }

    private static int at(String s, char c) {
        int i = s.indexOf(c);
        return i < 0 ? s.length() : i;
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
            super(in != null ? in : last());
        }

        /** A name without its ending gets the one of the kind of file; a file that is there already is not overwritten without asking. */
        @Override
        public void approveSelection() {
            File f = getSelectedFile();
            if (getDialogType() == SAVE_DIALOG && f != null && !isDirectorySelectionEnabled()) {
                f = ending(f, getFileFilter());
                if (!f.equals(getSelectedFile())) {
                    setSelectedFile(f);
                }
                if (f.exists() && showOptionDialog(this, "Thư mục này đã có " + f.getName() + ". Ghi đè thì nội dung cũ mất.", "Ghi đè file", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null,
                        new String[] {"Ghi đè", CANCEL}, "Ghi đè") != 0) {
                    return;
                }
            }
            super.approveSelection();
            File dir = f == null ? getCurrentDirectory() : f.isDirectory() ? f : f.getAbsoluteFile().getParentFile();
            if (dir != null) {
                keep.accept(dir.getPath());
            }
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

    /** The folder of the last file, over a restart of Burp too. */
    private static volatile java.util.function.Supplier<String> kept = () -> null;
    private static volatile java.util.function.Consumer<String> keep = x -> kept = () -> x;

    static void folder(java.util.function.Supplier<String> get, java.util.function.Consumer<String> set) {
        kept = get;
        keep = set;
    }

    private static File last() {
        String s = kept.get();
        File f = s == null || s.isBlank() ? null : new File(s);
        return f != null && f.isDirectory() ? f : null;
    }

    static File ending(File f, javax.swing.filechooser.FileFilter kind) {
        return f.getName().contains(".") || !(kind instanceof javax.swing.filechooser.FileNameExtensionFilter x) ? f : new File(f.getParentFile(), f.getName() + "." + x.getExtensions()[0]);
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
