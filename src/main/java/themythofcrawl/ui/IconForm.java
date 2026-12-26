package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.filechooser.FileNameExtensionFilter;

import themythofcrawl.core.Text;
import themythofcrawl.model.NodeTypeCatalog;
import themythofcrawl.model.NodeTypeCatalog.NodeType;
import themythofcrawl.model.NodeTypeCatalog.VectorMeta;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.kit.PickGrid;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21: how a kind of branch looks in the tree: one of the drawn icons, up to three letters or a picture of one's own, and its colour. Says
 * {@code changed} once for each change that is complete, never for a half typed one. EDT.
 */
final class IconForm extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final int ICON = 0, LETTERS = 1, PICTURE = 2;

    final SegmentedToggle how = new SegmentedToggle("Icon có sẵn", "Chữ viết tắt", "Ảnh của tôi");
    final SearchField search = new SearchField("Tìm icon: giỏ hàng, api", 16);
    final transient PickGrid<VectorMeta> icons = new PickGrid<>("Icon", 40, 36, false, VectorMeta::label, this::drawIcon);
    final ModernToggleSwitch boxed = new ModernToggleSwitch(false);
    final JTextField letters = new JTextField(5);
    final SegmentedToggle ground = new SegmentedToggle("Nền nhạt", "Nền đậm", "Chỉ viền");
    final transient PickGrid<String> colours = new PickGrid<>("Màu", 34, 30, false, IconForm::colourName, IconForm::drawColour);
    final JTextField code = new JTextField(9);
    final JButton pickPicture = Ui.secondaryBtn("Chọn ảnh...", t -> Icons.upload(t.fg), this::pickPicture);
    private final JLabel codeWrong = Ui.muted("Dạng #0EA5E9, để trống thì lấy màu ở trên"), picture = new JLabel(), pictureSays = Ui.muted(" ");
    private final CardLayout cards = new CardLayout(), found = new CardLayout();
    private final JPanel middle = new JPanel(cards), grid = new JPanel(found);
    private final transient Runnable changed;
    /** Runs slow work off the EDT and gives what it made back on it. */
    private final transient BiConsumer<Callable<String>, Consumer<String>> slow;
    private transient NodeType shown;
    /** What {@link #value} gave when nothing was changed yet: an old kind may say more than it shows. */
    private transient NodeType base;
    private boolean loading;
    private String colour = "info", own = "", image = "";

    IconForm(Runnable changed, BiConsumer<Callable<String>, Consumer<String>> slow) {
        super(new BorderLayout(0, Theme.SPACE_2));
        this.changed = changed;
        this.slow = slow;
        setOpaque(false);
        how.setFixedHeight(Theme.CONTROL);
        ground.setFixedHeight(Theme.CONTROL);
        icons.items(NodeTypeCatalog.VECTOR_META);
        icons.onPick(m -> told());
        colours.items(NodeTypeCatalog.COLOR_KEYS);
        colours.onPick(c -> {
            colour = c;
            code("");
            told();
        });
        how.onChange(i -> {
            card();
            if (i == ICON || i == LETTERS && !letters.getText().isBlank() || i == PICTURE && !image.isEmpty()) {
                told();                                      // else there is nothing to show yet
            }
        });
        ground.onChange(i -> told());
        boxed.onChange(b -> told());
        search.onChange(q -> find());
        whole(letters, this::told);
        whole(code, this::codeTyped);

        search.setPreferredSize(new Dimension(Theme.current().scaled(230), Theme.current().scaled(Theme.CONTROL)));
        JPanel top = new JPanel(new BorderLayout(Theme.SPACE_3, 0));
        top.setOpaque(false);
        top.add(how, BorderLayout.WEST);
        top.add(search, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);
        middle.setOpaque(false);
        middle.add(iconCard(), "0");
        middle.add(letterCard(), "1");
        middle.add(pictureCard(), "2");
        add(middle, BorderLayout.CENTER);
        add(colourPart(), BorderLayout.SOUTH);
        search.getAccessibleContext().setAccessibleName("Tìm icon");
        letters.getAccessibleContext().setAccessibleName("Chữ viết tắt");
        code.getAccessibleContext().setAccessibleName("Mã màu");
        boxed.getAccessibleContext().setAccessibleName("Đặt trong khung vuông");
    }

    private JComponent iconCard() {
        JPanel none = Ui.flow(FlowLayout.LEFT, Ui.muted("Không có icon nào khớp."), new LinkButton("Bỏ lọc", () -> search.setText("")));
        none.setOpaque(false);
        grid.setOpaque(false);
        JPanel all = new JPanel(new BorderLayout());
        all.setOpaque(false);
        all.add(icons, BorderLayout.NORTH);
        grid.add(all, "all");
        grid.add(none, "none");
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        p.setOpaque(false);
        p.add(grid, BorderLayout.CENTER);
        JPanel frame = line(boxed, Ui.muted("Đặt trong khung vuông"));
        frame.setBorder(BorderFactory.createEmptyBorder(0, -9, 0, 0));
        p.add(frame, BorderLayout.SOUTH);
        return p;
    }

    private JComponent letterCard() {
        return top(line(Ui.bold("Chữ"), Ui.high(letters), ground), line(Ui.muted("1 đến 3 chữ, ví dụ API, BTN, V2.")));
    }

    private JComponent pictureCard() {
        picture.setPreferredSize(new Dimension(Theme.current().scaled(40), Theme.current().scaled(40)));
        picture.setHorizontalAlignment(JLabel.CENTER);
        return top(line(picture, Ui.tall(pickPicture)), line(pictureSays));
    }

    private JComponent colourPart() {
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, 0, 0, 0));
        p.add(Ui.bold("Màu"), BorderLayout.NORTH);
        p.add(colours, BorderLayout.CENTER);
        p.add(line(Ui.bold("Mã màu riêng"), Ui.high(code), codeWrong), BorderLayout.SOUTH);
        return p;
    }

    private static JPanel line(JComponent... of) {
        JPanel p = Ui.flow(FlowLayout.LEFT, of);
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
        return p;
    }

    private static JComponent top(JComponent... of) {
        SidePane.Stack s = new SidePane.Stack(Theme.SPACE_2);
        s.setOpaque(false);
        for (JComponent c : of) {
            s.add(c);
        }
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.add(s, BorderLayout.NORTH);
        return p;
    }

    /** What is typed counts when the field is left or Enter is pressed. */
    private void whole(JTextField f, Runnable done) {
        f.addActionListener(Ui.safe(e -> done.run()));
        f.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                Ui.runSafe(f, done);
            }
        });
    }

    // ------------------------------------------------------------------ the kind
    void show(NodeType k) {
        loading = true;
        try {
            boolean again = shown != null && shown.id().equals(k.id());
            shown = k;
            colour = k.colorKey();
            own = k.customHex();
            image = k.imagePath();
            code(own);
            letters.setText(k.monogram());
            ground.setSelectedIndex(Math.max(0, NodeTypeCatalog.MONOGRAM_STYLES.indexOf(k.monogramStyle())));
            boxed.setOn(k.boxed(), false);
            how.setSelectedIndex(!image.isEmpty() ? PICTURE : !k.monogram().isEmpty() ? LETTERS : again ? how.selectedIndex() : ICON);
            icons.show(NodeTypeCatalog.VECTOR_META.stream().filter(m -> m.id().equals(k.iconKind())).findFirst().orElse(null));
            colours.show(own.isEmpty() ? colour : null);
            seen();
            card();
            base = value();
        } finally {
            loading = false;
        }
        repaint();
    }

    /** The next one is shown as if it were the first: nothing of what was chosen here stays. */
    void fresh() {
        shown = null;
    }

    /** {@code shown} as it is set here now. What is chosen but still empty (no letters, no picture) counts as the icon. */
    NodeType value() {
        int i = how.selectedIndex();
        String typed = code.getText().trim(), hex = Theme.normalizeHex(typed);
        own = typed.isEmpty() || !hex.isEmpty() ? hex : own;
        String text = letters.getText().trim().toUpperCase(Locale.ROOT);
        return new NodeType(shown.id(), shown.label(), icons.picked() == null ? shown.iconKind() : icons.picked().id(), colour, i == LETTERS ? text : "", i == PICTURE ? image : "",
                shown.builtIn(), own, NodeTypeCatalog.MONOGRAM_STYLES.get(Math.max(0, ground.selectedIndex())), i == ICON && boxed.isOn());
    }

    /** What was typed and not left yet. */
    void finish() {
        codeTyped();
    }

    private void told() {
        if (!loading && shown != null) {
            NodeType now = value();
            colours.show(own.isEmpty() ? colour : null);
            repaint();
            if (!now.equals(base)) {
                base = now;
                shown = now;
                changed.run();
            }
        }
    }

    private void card() {
        cards.show(middle, String.valueOf(how.selectedIndex()));
        search.setVisible(how.selectedIndex() == ICON);
    }

    private void find() {
        List<VectorMeta> l = NodeTypeCatalog.VECTOR_META.stream().filter(m -> matches(m, search.getText())).toList();
        icons.items(l);
        found.show(grid, l.isEmpty() ? "none" : "all");
    }

    /** Accents do not matter: "gio hang" finds "Giỏ hàng". */
    static boolean matches(VectorMeta m, String q) {
        String in = Commands.fold(m.label() + " " + m.category() + " " + m.keywords());
        for (String w : Commands.fold(q).trim().split("\\s+")) {
            if (!in.contains(w)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ colour
    private void code(String s) {
        code.setText(s);
        wrong(false);
    }

    private void wrong(boolean is) {
        codeWrong.setText(is ? "Chưa đúng: cần # và 6 chữ số hoặc chữ A đến F" : "Dạng #0EA5E9, để trống thì lấy màu ở trên");
        Theme t = Theme.current();
        codeWrong.setForeground(is ? t.danger.text() : t.muted);
    }

    private void codeTyped() {
        String s = code.getText().trim();
        wrong(!s.isEmpty() && Theme.normalizeHex(s).isEmpty());
        told();
    }

    private Theme.Token token(Theme t) {
        return t.tokenForColorKey(colour, own);
    }

    private void drawIcon(Graphics2D g, Theme t, VectorMeta m, Rectangle in, boolean on) {
        Theme.Token c = token(t);
        Icon i = boxed.isOn() ? Icons.boxedVectorIcon(m.id(), c, t.scaled(22)) : Icons.vectorIcon(m.id(), on ? c.text() : t.fg, t.scaled(18));
        i.paintIcon(icons, g, (in.width - i.getIconWidth()) / 2, (in.height - i.getIconHeight()) / 2);
    }

    static void drawColour(Graphics2D g, Theme t, String key, Rectangle in, boolean on) {
        g.setColor(Icons.tokenForKey(t, key).solidFill());
        int m = on ? 5 : 4;
        g.fillRect(m, m, in.width - 2 * m, in.height - 2 * m);
    }

    static String colourName(String key) {
        return switch (key) {
            case "info" -> "Xanh dương";
            case "indigo" -> "Chàm";
            case "purple" -> "Tím";
            case "pink" -> "Hồng";
            case "bad" -> "Đỏ";
            case "accent" -> "Cam";
            case "warn" -> "Vàng đậm";
            case "amber" -> "Hổ phách";
            case "ok" -> "Xanh lá";
            case "emerald" -> "Ngọc lục bảo";
            case "teal" -> "Xanh mòng két";
            case "cyan" -> "Xanh lơ";
            default -> "Xám";
        };
    }

    // ------------------------------------------------------------------ picture
    private void pickPicture() {
        JFileChooser fc = Ask.fileChooser();
        fc.setFileFilter(new FileNameExtensionFilter("Ảnh (PNG, JPG, GIF)", "png", "jpg", "jpeg", "gif"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && fc.getSelectedFile() != null) {
            picture(fc.getSelectedFile());
        }
    }

    void picture(File f) {
        NodeType of = shown;
        slow.accept(() -> {
            String s = Icons.encodeImageDataUri(f);
            if (Text.blank(s)) {
                throw new IllegalStateException("Không đọc được ảnh " + f.getName() + ". Cần file PNG, JPG hoặc GIF.");
            }
            return s;
        }, s -> {
            if (shown == of) {                               // not another kind meanwhile
                image = s;
                how.setSelectedIndex(PICTURE);
                card();
                seen();
                told();
            }
        });
    }

    private void seen() {
        Theme t = Theme.current();
        Icon i = image.isEmpty() ? null : Icons.imageIcon(image, 32);
        picture.setIcon(i != null ? i : Icons.vectorIcon("upload", t.muted, 20));
        pictureSays.setText(image.isEmpty() ? "Chưa có ảnh. Ảnh được thu nhỏ và lưu cùng workspace." : i == null ? "Không còn đọc được ảnh này, chọn lại ảnh khác."
                : "Ảnh đã lưu cùng workspace, không cần giữ file gốc.");
        pickPicture.setText(image.isEmpty() ? "Chọn ảnh..." : "Đổi ảnh...");
    }
}
