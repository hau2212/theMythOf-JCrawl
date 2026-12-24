package themythofcrawl.ui;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import javax.accessibility.AccessibleRole;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;
import javax.swing.filechooser.FileNameExtensionFilter;

import themythofcrawl.model.QaItem.QaImage;
import themythofcrawl.model.QaItem.QaImage.Role;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.Drawn;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17: the pictures of a question side by side, in the order the client will see them: the steps with their numbers, then the results.
 * Dragged into another order, pasted, dropped from a folder. EDT; reading and shrinking runs in the background.
 */
final class QaPictures {
    /** What the pictures need from the page. */
    interface Does {
        /** Changes the pictures of the question that is shown, from what they are now. */
        void images(String what, UnaryOperator<List<QaImage>> change);

        /** Kept with the API of the question; its name, null = no picture. */
        String keep(byte[] picture);

        /** Reads the pictures of the question that is shown now; the result is asked off the EDT, when another one may be shown. */
        java.util.function.Function<String, byte[]> reader();

        void later(String name, java.util.concurrent.Callable<Runnable> work);

        void say(String text);

        MainPanel ui();
    }

    private static final int WIDE = 176, HIGH = 96, KEPT = 80;

    final JPanel panel = new Strip();
    private final Does does;
    private final Map<String, Card> cards = new LinkedHashMap<>();
    private final Paste paste = new Paste();
    /** Shrunk to twice the size of a card, for sharp screens. {@code null} value = could not be read. */
    private final Map<String, Image> small = new LinkedHashMap<>(16, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Image> e) {
            return size() > KEPT;
        }
    };
    private String of = "";
    private List<QaImage> images = List.of();
    private boolean mine;
    /** Where a dragged picture would go, -1 = nothing is dragged. */
    private int drop = -1;

    QaPictures(Does does) {
        this.does = does;
        panel.setTransferHandler(new Dropped());
    }

    // ------------------------------------------------------------------ order
    /** Steps count from 1 in the order they stand; a file is made in this order too. */
    static List<QaImage> numbered(List<QaImage> in) {
        List<QaImage> out = new ArrayList<>(in);
        out.sort(Comparator.comparing(QaImage::role));
        int step = 0;
        for (int i = 0; i < out.size(); i++) {
            QaImage x = out.get(i);
            int n = x.role() == Role.STEP ? ++step : 0;
            if (x.step() != n) {
                out.set(i, new QaImage(x.name(), x.role(), n, x.title(), x.desc(), x.remoteId()));
            }
        }
        return out;
    }

    /** {@code name} before the one that stands at {@code to} now. */
    static List<QaImage> moved(List<QaImage> in, String name, int to) {
        List<QaImage> out = new ArrayList<>(in);
        int from = at(out, name);
        if (from < 0) {
            return in;
        }
        QaImage x = out.remove(from);
        out.add(Math.max(0, Math.min(out.size(), to > from ? to - 1 : to)), x);
        return numbered(out);
    }

    private static int at(List<QaImage> in, String name) {
        for (int i = 0; i < in.size(); i++) {
            if (in.get(i).name().equals(name)) {
                return i;
            }
        }
        return -1;
    }

    private static List<QaImage> with(List<QaImage> in, String name, UnaryOperator<QaImage> f) {
        return in.stream().map(x -> x.name().equals(name) ? f.apply(x) : x).toList();
    }

    static String word(QaImage i) {
        return switch (i.role()) {
            case STEP -> "Bước " + Math.max(1, i.step());
            case ACTUAL -> "Kết quả";
            case EXPECTED -> "Mong đợi";
            case EXTRA -> "Bổ sung";
            case CUSTOMER -> "Ảnh của khách";
        };
    }

    // ------------------------------------------------------------------ showing
    void show(String question, List<QaImage> now, boolean mayChange) {
        List<QaImage> l = now.stream().sorted(Comparator.comparing(QaImage::role).thenComparingInt(QaImage::step)).toList();
        boolean anew = !question.equals(of) || mine != mayChange;
        if (!anew && l.equals(images)) {
            return;
        }
        if (anew) {
            cards.clear();
        }
        of = question;
        mine = mayChange;
        images = l;
        cards.keySet().removeIf(n -> at(l, n) < 0);
        panel.removeAll();
        for (QaImage i : l) {
            Card c = cards.computeIfAbsent(i.name(), n -> new Card(n));
            c.show(i);
            panel.add(c);
        }
        if (mine) {
            panel.add(paste);
        }
        panel.revalidate();
        panel.repaint();
        load();
    }

    int count() {
        return images.size();
    }

    /** What is typed under the pictures and not saved yet. */
    void save() {
        List.copyOf(cards.values()).forEach(Card::save);
    }

    private String key(String name) {
        return of + "/" + name;
    }

    private void load() {
        List<String> need = images.stream().map(QaImage::name).filter(n -> !small.containsKey(key(n))).toList();
        if (need.isEmpty()) {
            return;
        }
        String question = of;
        var read = does.reader();
        Theme t = Theme.current();
        int w = 2 * t.scaled(WIDE), h = 2 * t.scaled(HIGH);
        need.forEach(n -> small.put(key(n), null));
        does.later("qa-pictures", () -> {
            Map<String, Image> got = new LinkedHashMap<>();
            for (String n : need) {
                got.put(question + "/" + n, shrink(decode(read.apply(n)), w, h));
            }
            return () -> {
                small.putAll(got);
                cards.values().forEach(c -> c.look.read = true);
                panel.repaint();
            };
        });
    }

    static BufferedImage decode(byte[] b) {
        try {
            return b == null ? null : javax.imageio.ImageIO.read(new ByteArrayInputStream(b));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Halved until it is near the size asked for: small letters stay readable. Never made larger. */
    static BufferedImage shrink(BufferedImage in, int w, int h) {
        if (in == null) {
            return null;
        }
        double f = Math.min(1, Math.min(w / (double) in.getWidth(), h / (double) in.getHeight()));
        int tw = Math.max(1, (int) Math.round(in.getWidth() * f)), th = Math.max(1, (int) Math.round(in.getHeight() * f));
        BufferedImage now = in;
        while (now.getWidth() != tw || now.getHeight() != th || now == in) {
            int nw = Math.max(tw, now.getWidth() / 2), nh = Math.max(th, now.getHeight() / 2);
            BufferedImage next = new BufferedImage(nw, nh, in.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
            Graphics2D g = next.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(now, 0, 0, nw, nh, null);
            g.dispose();
            now = next;
        }
        return now;
    }

    // ------------------------------------------------------------------ adding
    void choose() {
        JFileChooser fc = Ask.fileChooser();
        fc.setMultiSelectionEnabled(true);
        fc.setFileFilter(new FileNameExtensionFilter("Ảnh (png, jpg, gif, bmp)", "png", "jpg", "jpeg", "gif", "bmp"));
        if (fc.showOpenDialog(Ui.ownerWindow(panel)) == JFileChooser.APPROVE_OPTION) {
            files(List.of(fc.getSelectedFiles()));
        }
    }

    void files(List<File> l) {
        does.later("qa-pictures", () -> {
            List<byte[]> got = new ArrayList<>();
            List<String> bad = new ArrayList<>();
            for (File f : l) {
                byte[] b = null;
                try {
                    b = Files.readAllBytes(f.toPath());
                } catch (IOException | RuntimeException e) {
                    // said below
                }
                if (decode(b) == null) {
                    bad.add(f.getName());
                } else {
                    got.add(b);
                }
            }
            return () -> {
                add(got);
                if (!bad.isEmpty()) {
                    does.say("Không đọc được " + String.join(", ", bad) + ". Ảnh phải là png, jpg, gif hoặc bmp.");
                }
            };
        });
    }

    private void add(List<byte[]> pictures) {
        List<QaImage> more = new ArrayList<>();
        for (byte[] b : pictures) {
            String n = does.keep(b);
            if (n != null) {
                more.add(new QaImage(n, Role.STEP, 0, "", "", ""));
            }
        }
        if (!more.isEmpty()) {
            does.images("Thêm " + more.size() + " ảnh", l -> {
                List<QaImage> all = new ArrayList<>(l);
                all.addAll(more);
                return numbered(all);
            });
        }
    }

    static boolean hasPicture(Transferable t) {
        return t != null && (t.isDataFlavorSupported(DataFlavor.imageFlavor) || t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
                && !t.isDataFlavorSupported(DataFlavor.stringFlavor));
    }

    /** From the clipboard; false = no picture there. */
    boolean paste() {
        Transferable t;
        try {
            t = Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null);
        } catch (RuntimeException e) {                  // another program holds it, or there is no screen
            t = null;
        }
        return mine && take(t);
    }

    @SuppressWarnings("unchecked")
    boolean take(Transferable t) {
        if (!hasPicture(t)) {
            return false;
        }
        try {
            if (t.isDataFlavorSupported(DataFlavor.imageFlavor)) {
                Image img = (Image) t.getTransferData(DataFlavor.imageFlavor);
                does.later("qa-pictures", () -> {
                    byte[] b = png(img);
                    return () -> add(List.of(b));
                });
            } else {
                files((List<File>) t.getTransferData(DataFlavor.javaFileListFlavor));
            }
            return true;
        } catch (java.awt.datatransfer.UnsupportedFlavorException | IOException | RuntimeException e) {
            does.say("Không dán được ảnh: " + DialogFrame.message(e));
            return true;
        }
    }

    static byte[] png(Image img) throws IOException {
        BufferedImage b;
        if (img instanceof BufferedImage x) {
            b = x;
        } else {
            Image whole = new javax.swing.ImageIcon(img).getImage();        // waits until every part of it is there
            b = new BufferedImage(Math.max(1, whole.getWidth(null)), Math.max(1, whole.getHeight(null)), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = b.createGraphics();
            g.drawImage(whole, 0, 0, null);
            g.dispose();
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(b, "png", o);
        return o.toByteArray();
    }

    private final class Dropped extends TransferHandler {
        private static final long serialVersionUID = 1L;

        @Override
        public boolean canImport(TransferSupport s) {
            return mine && hasPicture(s.getTransferable());
        }

        @Override
        public boolean importData(TransferSupport s) {
            return mine && take(s.getTransferable());
        }
    }

    // ------------------------------------------------------------------ parts
    private final class Strip extends JPanel {
        private static final long serialVersionUID = 1L;

        Strip() {
            super(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_3, Theme.SPACE_2));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(0, -Theme.SPACE_3, 0, 0));
        }

        @Override
        protected void paintChildren(Graphics g) {
            super.paintChildren(g);
            if (drop >= 0 && drop <= images.size() && !images.isEmpty()) {
                boolean last = drop == images.size();
                Rectangle r = getComponent(last ? drop - 1 : drop).getBounds();
                g.setColor(Theme.current().accent.base());
                g.fillRect(last ? r.x + r.width + Theme.SPACE_3 / 2 - 1 : Math.max(0, r.x - Theme.SPACE_3 / 2 - 1), r.y, 3, r.height);
            }
        }
    }

    /** Where a picture let go at {@code p} would stand. */
    private int place(Point p) {
        for (int i = 0; i < images.size(); i++) {
            Rectangle r = panel.getComponent(i).getBounds();
            if (p.y < r.y || p.y <= r.y + r.height && p.x < r.x + r.width / 2) {
                return i;
            }
        }
        return images.size();
    }

    private void drag(JComponent from, String name) {
        MouseAdapter m = new MouseAdapter() {
            private Point start;

            @Override
            public void mousePressed(MouseEvent e) {
                start = SwingUtilities.isLeftMouseButton(e) ? e.getPoint() : null;
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (mine && start != null && (drop >= 0 || start.distance(e.getPoint()) > 6)) {
                    drop = place(SwingUtilities.convertPoint(from, e.getPoint(), panel));
                    from.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                    panel.repaint();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                int to = drop;
                drop = -1;
                from.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                panel.repaint();
                if (to >= 0) {
                    move(name, to);
                } else if (start != null && from instanceof Look && from.contains(e.getPoint())) {
                    Ui.runSafe(from, () -> view(name));
                }
                start = null;
            }
        };
        from.addMouseListener(m);
        from.addMouseMotionListener(m);
        from.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    void move(String name, int to) {
        if (!moved(images, name, to).equals(images)) {
            does.images("Đổi thứ tự ảnh", l -> moved(numbered(l), name, to));
        }
    }

    private final class Card extends JPanel {
        private static final long serialVersionUID = 1L;
        final String name;
        final transient Look look;
        final BarButton role = new BarButton("");
        final JTextField title = new JTextField();
        private String saved = "";

        Card(String name) {
            super(new BorderLayout(0, Theme.SPACE_1));
            this.name = name;
            setOpaque(false);
            Theme t = Theme.current();
            look = new Look(name);
            add(look, BorderLayout.NORTH);
            JPanel row = new JPanel(new BorderLayout());
            row.setOpaque(false);
            role.look(BarButton.Look.TINT, x -> x.accent);
            role.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
            role.setToolTipText("Ảnh này là bước nào, hay là kết quả");
            role.setEnabled(mine);
            if (mine) {
                role.opens(() -> roles(name));
            }
            row.add(role, BorderLayout.WEST);
            if (mine) {
                JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
                right.setOpaque(false);
                right.add(new Grip(name));
                BarButton trash = BarButton.icon((c, s) -> Icons.trash(c, s), "Bỏ ảnh này").look(BarButton.Look.BARE, x -> x.danger);
                trash.setToolTipText("Bỏ ảnh này khỏi câu hỏi");
                trash.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
                trash.addActionListener(Ui.safe(e -> drop(name)));
                right.add(trash);
                row.add(right, BorderLayout.EAST);
            }
            add(row, BorderLayout.CENTER);
            title.setEditable(mine);
            title.putClientProperty("JTextField.placeholderText", mine ? "Chú thích" : "");
            title.getAccessibleContext().setAccessibleName("Chú thích của ảnh");
            title.setPreferredSize(new Dimension(t.scaled(WIDE), t.scaled(Theme.CONTROL)));
            title.addFocusListener(new FocusAdapter() {
                @Override
                public void focusLost(FocusEvent e) {
                    if (!e.isTemporary()) {
                        Ui.runSafe(title, Card.this::save);
                    }
                }
            });
            title.addActionListener(Ui.safe(e -> save()));
            add(title, BorderLayout.SOUTH);
        }

        void show(QaImage i) {
            role.setText(word(i));
            look.say = i.caption();
            look.setToolTipText(mine ? "Bấm để xem to, kéo để đổi thứ tự" : "Bấm để xem to");
            look.getAccessibleContext().setAccessibleName(i.caption());
            if (!i.title().equals(saved)) {
                boolean typed = !title.getText().strip().equals(saved);
                saved = i.title();
                if (!typed) {
                    title.setText(saved);
                    title.setCaretPosition(0);
                }
            }
        }

        void save() {
            String s = title.getText().strip();
            if (mine && !s.equals(saved)) {
                saved = s;
                does.images("Sửa chú thích ảnh", l -> with(l, name, x -> new QaImage(x.name(), x.role(), x.step(), s, x.desc(), x.remoteId())));
            }
        }
    }

    private void drop(String name) {
        does.images("Bỏ một ảnh", l -> numbered(l.stream().filter(x -> !x.name().equals(name)).toList()));
    }

    private void role(String name, Role r) {
        does.images("Đổi loại ảnh", l -> numbered(with(l, name, x -> new QaImage(x.name(), r, x.step(), x.title(), x.desc(), x.remoteId()))));
    }

    private javax.swing.JPopupMenu roles(String name) {
        int i = at(images, name);
        Role now = i < 0 ? null : images.get(i).role();
        ClusterMenu m = ClusterMenu.popup();
        String[] say = {"Một bước", "Kết quả thực tế", "Kết quả mong đợi", "Ảnh bổ sung", "Ảnh của khách"};
        for (Role r : Role.values()) {
            m.pick(say[r.ordinal()], null, now == r, () -> role(name, r));
        }
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Đưa lên trước", Icons::arrowUp, i > 0 ? null : "đang ở đầu", () -> move(name, i - 1));
        m.item("Đưa ra sau", Icons::arrowDown, i < images.size() - 1 ? null : "đang ở cuối", () -> move(name, i + 2));
        return m.menu();
    }

    /** Six dots: take it here to drag. */
    private final class Grip extends JComponent {
        private static final long serialVersionUID = 1L;

        Grip(String name) {
            setToolTipText("Kéo để đổi thứ tự");
            Theme t = Theme.current();
            setPreferredSize(new Dimension(t.scaled(22), t.scaled(Theme.CONTROL)));
            drag(this, name);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.current();
            g.setColor(t.muted);
            int d = t.scaled(2), gap = t.scaled(5), x = (getWidth() - d - gap) / 2, y = (getHeight() - d - 2 * gap) / 2;
            for (int i = 0; i < 6; i++) {
                g.fillOval(x + i % 2 * gap, y + i / 2 * gap, d, d);
            }
            g.dispose();
        }
    }

    /** The picture itself. */
    private final class Look extends Drawn {
        private static final long serialVersionUID = 1L;
        private final String name;
        private String say = "";
        private boolean read;

        Look(String name) {
            super(AccessibleRole.PUSH_BUTTON);
            this.name = name;
            Theme t = Theme.current();
            setPreferredSize(new Dimension(t.scaled(WIDE), t.scaled(HIGH)));
            setFocusable(true);
            drag(this, name);
            addFocusListener(new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent e) {
                    repaint();
                }

                @Override
                public void focusLost(FocusEvent e) {
                    repaint();
                }
            });
            Ui.key(this, "ENTER", () -> view(name));
            Ui.key(this, "SPACE", () -> view(name));
            if (mine) {
                Ui.key(this, "DELETE", () -> drop(name));
                Ui.key(this, "alt LEFT", () -> QaPictures.this.move(name, at(images, name) - 1));
                Ui.key(this, "alt RIGHT", () -> QaPictures.this.move(name, at(images, name) + 2));
            }
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            Theme t = Theme.current();
            int w = getWidth(), h = getHeight();
            g.setColor(t.surfaceAlt);
            g.fillRect(0, 0, w, h);
            Image i = small.get(key(name));
            if (i != null) {
                double f = Math.min(1, Math.min((w - 2) / (double) i.getWidth(null), (h - 2) / (double) i.getHeight(null)));
                int iw = (int) (i.getWidth(null) * f), ih = (int) (i.getHeight(null) * f);
                g.drawImage(i, (w - iw) / 2, (h - ih) / 2, iw, ih, null);
            } else {
                g.setFont(t.smallFont);
                g.setColor(t.muted);
                String s = read ? "Không đọc được ảnh" : "Đang đọc ảnh";
                FontMetrics fm = g.getFontMetrics();
                g.drawString(s, (w - fm.stringWidth(s)) / 2, (h + fm.getAscent()) / 2);
            }
            g.setColor(isFocusOwner() ? t.accent.base() : t.border);
            g.drawRect(0, 0, w - 1, h - 1);
            if (isFocusOwner()) {
                g.drawRect(1, 1, w - 3, h - 3);
            }
            g.dispose();
        }
    }

    private final class Paste extends JButton {
        private static final long serialVersionUID = 1L;

        Paste() {
            super("Ctrl+V để dán ảnh vừa chụp");
            setToolTipText("Dán ảnh trong bộ nhớ tạm, hoặc kéo file ảnh thả vào đây");
            putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
            setContentAreaFilled(false);
            setBorder(BorderFactory.createEmptyBorder());
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(Ui.safe(e -> {
                if (!paste()) {
                    does.say("Bộ nhớ tạm chưa có ảnh. Chụp màn hình rồi dán lại.");
                }
            }));
        }

        @Override
        public Dimension getPreferredSize() {
            Theme t = Theme.current();
            return new Dimension(t.scaled(WIDE), t.scaled(HIGH));
        }

        /** The cards beside it are higher; its top stands level with theirs. */
        @Override
        public int getBaseline(int w, int h) {
            return -1;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.current();
            int w = getWidth(), h = getHeight();
            g.setColor(getModel().isRollover() ? t.hover : t.surface);
            g.fillRect(0, 0, w, h);
            g.setColor(isFocusOwner() || getModel().isRollover() ? t.accent.base() : t.muted);
            g.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[] {4f, 3f}, 0f));
            g.drawRect(0, 0, w - 1, h - 1);
            g.setFont(t.baseFont);
            g.setColor(t.muted);
            FontMetrics fm = g.getFontMetrics();
            String[] two = {"Ctrl+V để dán ảnh", "vừa chụp"};
            int y = (h - 2 * fm.getHeight()) / 2 + fm.getAscent();
            for (String s : two) {
                g.drawString(s, (w - fm.stringWidth(s)) / 2, y);
                y += fm.getHeight();
            }
            g.dispose();
        }
    }

    // ------------------------------------------------------------------ one picture, large
    void view(String name) {
        new Viewer(name).frame.show();
    }

    final class Viewer {
        final DialogFrame frame;
        private final JTextField title = new JTextField();
        private final SidePane.Area desc = new SidePane.Area(2);
        private String name;
        private BufferedImage big;
        private boolean reading;
        private final JButton before = Ui.secondaryBtn("Ảnh trước", t -> Icons.chevronLeft(t.fg, 14), () -> step(-1));
        private final JButton after = Ui.secondaryBtn("Ảnh sau", t -> Icons.chevronRight(t.fg, 14), () -> step(1));
        private final JComponent look = new Drawn(AccessibleRole.ICON) {
            private static final long serialVersionUID = 1L;

            @Override
            public Dimension getPreferredSize() {
                Theme t = Theme.current();
                return new Dimension(t.scaled(820), t.scaled(440));
            }

            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                CompareTable.quality(g);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                Theme t = Theme.current();
                g.setColor(t.surfaceAlt);
                g.fillRect(0, 0, getWidth(), getHeight());
                if (big != null) {
                    double f = Math.min(1, Math.min(getWidth() / (double) big.getWidth(), getHeight() / (double) big.getHeight()));
                    int w = (int) (big.getWidth() * f), h = (int) (big.getHeight() * f);
                    g.drawImage(big, (getWidth() - w) / 2, (getHeight() - h) / 2, w, h, null);
                } else {
                    g.setColor(t.muted);
                    g.setFont(t.baseFont);
                    g.drawString(reading ? "Đang đọc ảnh" : "Không đọc được ảnh", t.scaled(16), t.scaled(28));
                }
                g.dispose();
            }
        };

        Viewer(String first) {
            frame = new DialogFrame(does.ui(), "Ảnh của câu hỏi", "", 860);
            frame.fill(look, Theme.SPACE_2);
            title.setEditable(mine);
            desc.setEditable(mine);
            frame.add(SidePane.titled("Chú thích", title), Theme.SPACE_2);
            frame.add(SidePane.titled("Mô tả thêm", desc.box()), 0);
            frame.left(before, after);
            frame.right(frame.closeButton("Đóng"));
            frame.onClose(this::save);
            open(first);
        }

        private void open(String n) {
            name = n;
            int i = at(images, n);
            if (i < 0) {
                frame.close();
                return;
            }
            QaImage x = images.get(i);
            title.setText(x.title());
            desc.setText(x.desc());
            frame.say("Ảnh " + (i + 1) + " trên " + images.size() + ": " + word(x), null);
            before.setEnabled(i > 0);
            after.setEnabled(i < images.size() - 1);
            big = null;
            reading = true;
            look.repaint();
            var read = does.reader();
            does.later("qa-pictures", () -> {
                BufferedImage b = decode(read.apply(n));
                return () -> {
                    if (n.equals(name)) {
                        big = b;
                        reading = false;
                        look.repaint();
                    }
                };
            });
        }

        private void step(int by) {
            save();
            int i = at(images, name) + by;
            if (i >= 0 && i < images.size()) {
                open(images.get(i).name());
            }
        }

        private void save() {
            int i = at(images, name);
            String a = title.getText().strip(), b = desc.getText().strip();
            if (!mine || i < 0 || images.get(i).title().equals(a) && images.get(i).desc().equals(b)) {
                return;
            }
            String n = name;
            does.images("Sửa chú thích ảnh", l -> with(l, n, x -> new QaImage(x.name(), x.role(), x.step(), a, b, x.remoteId())));
        }
    }
}
