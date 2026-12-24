package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTabbedPane;
import javax.swing.plaf.basic.BasicTabbedPaneUI;

import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.PathLine;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_14.10 new shell (plan V13_9 mục 3, giai đoạn P1): a left rail with 5 areas (Thu thập · Phân quyền · Hộp việc ·
 * Dự án · Cài đặt), a bar with the pages of the chosen area, and a status bar. The old tabs keep living in
 * {@link MainPanel#tabs} (its tab strip is hidden), so every existing "open tab X" keeps working; the rail and the bar
 * only follow and drive it.
 */
final class Shell {

    /** The 5 areas, in rail order (Ctrl+1 .. Ctrl+5). */
    enum Area {
        COLLECT("Thu thập", "Mọi API (theo nhánh, theo thời gian, bảng API): bắt, xếp nhánh, gửi theo vai trò", (t, s) -> Icons.branch(t, s)),
        ACCESS("Phân quyền", "Ma trận vai trò x API, tài khoản test (vai trò)", (t, s) -> Icons.role(t, s)),
        INBOX("Hộp việc", "Mọi thứ đang chờ bạn: tổng hợp, xếp chỗ, lỗi", (t, s) -> Icons.hourglass(t, s)),
        PROJECT("Dự án", "File Excel, server round, đối chiếu ba nơi, đẩy lên server", (t, s) -> Icons.document(t, s)),
        SETTINGS("Cài đặt", "Cấu hình, nhật ký", (t, s) -> Icons.gear(t, s));

        final String title;
        final String tip;
        final BiFunction<Color, Integer, Icon> icon;

        Area(String title, String tip, BiFunction<Color, Integer, Icon> icon) {
            this.title = title;
            this.tip = tip;
            this.icon = icon;
        }
    }

    /** A JTabbedPane that shows no tab strip (the rail and the page bar replace it). Survives LAF switches. */
    static final class HiddenTabs extends JTabbedPane {
        @Override
        public void updateUI() {
            setUI(new BasicTabbedPaneUI() {
                @Override
                protected int calculateTabAreaHeight(int placement, int runCount, int maxTabHeight) {
                    return 0;
                }

                @Override
                protected int calculateTabAreaWidth(int placement, int runCount, int maxTabWidth) {
                    return 0;
                }

                @Override
                protected java.awt.Insets getContentBorderInsets(int placement) {
                    return new java.awt.Insets(0, 0, 0, 0);
                }

                @Override
                protected java.awt.Insets getTabAreaInsets(int placement) {
                    return new java.awt.Insets(0, 0, 0, 0);
                }

                @Override
                protected void paintTabArea(Graphics g, int placement, int selectedIndex) {
                    // no strip
                }

                @Override
                protected void paintContentBorder(Graphics g, int placement, int selectedIndex) {
                    // no border
                }
            });
            setOpaque(false);
        }
    }

    final JPanel rail = new JPanel() {
        @Override
        public void updateUI() {
            super.updateUI();
            applyColours();   // follows Burp's theme switch
        }
    };
    /** Things the status bar can say, in the order they stand; the last ones go first when there is no room. */
    enum Slot { QUEUE, CARRY, ROUND, AUTO_PUSH, ROUTE, WEB, VERSION }

    /** The pages of the area; not there when the area has only one (its name is on the rail already). */
    final OneRow pageBar = new OneRow(Theme.BAR_PAGE);
    final JPanel statusBar = new JPanel(new BorderLayout());
    private final JLabel areaTitle = new JLabel();
    final OneRow statusRow = new OneRow(Theme.BAR_STATUS);
    final PathLine picked = new PathLine().small().whole();
    private final StatusLink copyPicked = new StatusLink();
    private final Map<Slot, StatusLink> slots = new EnumMap<>(Slot.class);
    /** V_16.13: something about saving needs the user; always the first thing in the status bar. */
    final JLabel alert = new JLabel();
    private Runnable alertClick;
    private boolean alertSerious;
    private final MainPanel ui;
    private final Map<Area, List<Component>> pages = new EnumMap<>(Area.class);
    private final Map<Area, Component> lastPage = new EnumMap<>(Area.class);
    private final Map<Area, RailItem> items = new EnumMap<>(Area.class);
    private final Map<Area, Supplier<Integer>> badges = new EnumMap<>(Area.class);
    private final Map<Component, List<Component>> tools = new java.util.LinkedHashMap<>();
    private final java.util.Set<Component> idle = new java.util.HashSet<>();
    private Area current;
    private SegmentedToggle pageSwitch;
    private final JPanel switchPlace = new JPanel(new BorderLayout());
    /** Stands in for the row of pages when the window is too narrow for it: the name of this page, the others in its list. */
    final BarButton pageList = new BarButton("");
    private Area pageSwitchArea;
    private boolean syncing;
    /** V_16.13: icons only, so the pages get the width of the labels back. */
    private boolean railCollapsed;
    final RailToggle railToggle;

    Shell(MainPanel ui) {
        this.ui = ui;
        railCollapsed = UiPrefs.railCollapsed(ui.uiPrefs);
        rail.setLayout(new BoxLayout(rail, BoxLayout.Y_AXIS));
        rail.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, 0, Theme.SPACE_2, 0));
        for (Area a : Area.values()) {
            RailItem it = new RailItem(a);
            items.put(a, it);
            rail.add(it);
        }
        rail.add(javax.swing.Box.createVerticalGlue());
        railToggle = new RailToggle();
        rail.add(railToggle);
        switchPlace.setOpaque(false);
        pageBar.left(areaTitle, switchPlace, pageList);
        pageList.opens(this::pageMenu);
        pageList.setToolTipText("Các trang khác");
        statusRow.middle(picked).right(copyPicked);
        copyPicked.say("Chép đường dẫn", "Chép đường dẫn nhánh đầy đủ của mục đang chọn", this::copyPicked);
        for (Slot sl : Slot.values()) {
            StatusLink l = new StatusLink();
            slots.put(sl, l);
            statusRow.right(l);
            statusRow.want(l, false);
        }
        for (int i = Slot.values().length - 1; i >= 0; i--) {
            statusRow.fold(Slot.values()[i].name(), slots.get(Slot.values()[i]));
        }
        statusBar.add(statusRow, BorderLayout.CENTER);
        alert.setVisible(false);
        alert.setOpaque(true);
        alert.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        alert.setToolTipText("Bấm để xem và chọn cách xử lý");
        alert.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent ev) {
                if (alertClick != null) {
                    Ui.safe(x -> alertClick.run()).actionPerformed(null);
                }
            }
        });
        statusBar.add(alert, BorderLayout.WEST);
        applyColours();
    }

    boolean railCollapsed() {
        return railCollapsed;
    }

    /** V_16.13: narrow rail (icons, counts, tooltips) or the full one (icons with names); remembered. */
    void setRailCollapsed(boolean on) {
        if (railCollapsed == on) {
            return;
        }
        railCollapsed = on;
        UiPrefs.setRailCollapsed(ui.uiPrefs, on);
        railToggle.sync();
        for (RailItem it : items.values()) {
            it.invalidate();
        }
        rail.revalidate();
        rail.repaint();
    }

    RailItem railItem(Area a) {
        return items.get(a);
    }

    /** Puts {@code page} (already a tab of {@link MainPanel#tabs}) into an area. */
    void place(Area a, Component page) {
        pages.computeIfAbsent(a, k -> new ArrayList<>()).add(page);
    }

    /** Buttons in the page bar that are there only while {@code page} is shown. */
    void tools(Component page, Component... cs) {
        tools.put(page, List.of(cs));
        pageBar.right(cs);
        for (Component c : cs) {
            pageBar.want(c, false);
        }
    }

    /** A tool that is of no use for what the page shows now goes, and comes back later. */
    void tool(Component c, boolean of) {
        if (of ? idle.remove(c) : idle.add(c)) {
            Component sel = ui.tabs.getSelectedComponent();
            pageBar.want(c, of && tools.entrySet().stream().anyMatch(e -> e.getKey() == sel && e.getValue().contains(c)));
        }
    }

    List<Component> toolsOf(Component page) {
        return tools.getOrDefault(page, List.of());
    }

    /** Called when everything else that gives way is told: on a narrow window the row of pages becomes one button last. */
    void foldPages() {
        pageBar.foldInto("pages", pageList, switchPlace);
    }

    private JPopupMenu pageMenu() {
        ClusterMenu m = ClusterMenu.popup();
        Component sel = ui.tabs.getSelectedComponent();
        for (Component p : pagesOf(current == null ? Area.COLLECT : current)) {
            m.pick(titleOf(p), null, p == sel, () -> ui.tabs.setSelectedComponent(p));
        }
        return m.menu();
    }

    void badge(Area a, Supplier<Integer> count) {
        badges.put(a, count);
    }

    List<Component> pagesOf(Area a) {
        return pages.getOrDefault(a, List.of());
    }

    Area areaOf(Component page) {
        for (Map.Entry<Area, List<Component>> e : pages.entrySet()) {
            if (e.getValue().contains(page)) {
                return e.getKey();
            }
        }
        return Area.COLLECT;
    }

    Area current() {
        return current;
    }

    /** Opens an area: the page used last there, else its first page. */
    void select(Area a) {
        List<Component> ps = pagesOf(a);
        if (ps.isEmpty()) {
            return;
        }
        Component p = lastPage.get(a);
        ui.tabs.setSelectedComponent(p != null && ps.contains(p) ? p : ps.get(0));
    }

    /** Follows {@link MainPanel#tabs}: rail highlight, page bar, badges. Cheap; called on every tab change and tick. */
    void sync() {
        if (syncing) {
            return;
        }
        syncing = true;
        try {
            Component sel = ui.tabs.getSelectedComponent();
            Area a = areaOf(sel);
            lastPage.put(a, sel);
            tools.forEach((page, cs) -> cs.forEach(c -> pageBar.want(c, page == sel && !idle.contains(c))));
            boolean areaChanged = a != current;
            current = a;
            for (Map.Entry<Area, RailItem> e : items.entrySet()) {
                Supplier<Integer> b = badges.get(e.getKey());
                int n = 0;
                try {
                    n = b == null ? 0 : b.get();
                } catch (RuntimeException ignored) {
                    n = 0;
                }
                e.getValue().set(e.getKey() == a, n);
            }
            if (areaChanged || pageSwitchArea != a) {
                rebuildPageSwitch(a);
            }
            List<Component> ps = pagesOf(a);
            int idx = ps.indexOf(sel);
            if (pageSwitch != null && idx >= 0 && pageSwitch.selectedIndex() != idx) {
                pageSwitch.setSelectedIndex(idx, false);
            }
            pageList.setText(titleOf(sel));
            if (pageSwitch != null) {
                for (int i = 0; i < ps.size(); i++) {
                    String t = titleOf(ps.get(i));
                    pageSwitch.setOptionText(i, t);
                }
            }
        } finally {
            syncing = false;
        }
    }

    String titleOf(Component page) {
        int i = ui.tabs.indexOfComponent(page);
        String t = i < 0 ? "" : ui.tabs.getTitleAt(i);
        if (page == ui.inbox.panel) {
            int n = ui.inbox.total();
            return n > 0 ? t + " (" + n + ")" : t;
        }
        if (ui.pushPage != null && page == ui.pushPage.panel) {
            int n = ui.pushPage.count();
            return n > 0 ? t + " (" + n + ")" : t;
        }
        if (ui.comparePage != null && page == ui.comparePage.panel) {
            int n = ui.comparePage.todo();
            return n > 0 ? t + " (" + n + ")" : t;
        }
        return t;
    }

    private void rebuildPageSwitch(Area a) {
        if (pageSwitch != null) {
            switchPlace.remove(pageSwitch);
            pageSwitch = null;
        }
        pageSwitchArea = a;
        areaTitle.setText(a.title);
        List<Component> ps = pagesOf(a);
        if (ps.size() > 1) {
            List<SegmentedToggle.Option> opts = new ArrayList<>();
            for (Component p : ps) {
                int i = ui.tabs.indexOfComponent(p);
                opts.add(new SegmentedToggle.Option(titleOf(p), i < 0 ? null : ui.tabs.getToolTipTextAt(i), t -> t.accent,
                        null));
            }
            pageSwitch = new SegmentedToggle(opts.toArray(new SegmentedToggle.Option[0]));
            pageSwitch.setFixedHeight(Theme.CONTROL);
            int idx = ps.indexOf(ui.tabs.getSelectedComponent());
            pageSwitch.setSelectedIndex(Math.max(0, idx));
            pageSwitch.onChange(i -> {
                if (!syncing && i >= 0 && i < ps.size()) {
                    ui.tabs.setSelectedComponent(ps.get(i));
                }
            });
            switchPlace.add(pageSwitch, BorderLayout.CENTER);
            switchPlace.revalidate();
        }
        pageBar.setVisible(ps.size() > 1);
        pageBar.revalidate();
        pageBar.repaint();
    }

    /** One thing in the status bar; null = nothing to say about it. */
    void status(Slot slot, String text, String tip, Runnable click) {
        StatusLink l = slots.get(slot);
        statusRow.want(l, text != null);
        if (text != null) {
            l.say(text, tip, click);
        }
    }

    String statusText(Slot slot) {
        StatusLink l = slots.get(slot);
        return statusRow.wanted(l) ? l.getText() : null;
    }

    private final Map<Component, String> words = new java.util.HashMap<>();

    /** V_16.17: what a page says in the status bar while it is open. */
    void words(Component page, String text) {
        words.put(page, text);
        if (ui.tabs.getSelectedComponent() == page) {
            picked(text, "");
        }
    }

    String words() {
        return words.getOrDefault(ui.tabs.getSelectedComponent(), "");
    }

    /** What is picked on the Thu thập page: the words ahead and the branch path (both empty on the other pages). */
    void picked(String words, String path) {
        picked.before(words);
        picked.path(path);
        picked.setToolTipText(path.isEmpty() ? null : path);
        statusRow.want(copyPicked, !path.isEmpty());
    }

    private void copyPicked() {
        Ui.copyToClipboard(picked.path());
        ui.flash("Đã chép đường dẫn: " + picked.path());
    }

    /** Grey words in the status bar that do something when clicked. */
    private static final class StatusLink extends JLabel {
        private Runnable click;

        StatusLink() {
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(0, Theme.SPACE_1, 0, Theme.SPACE_1));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (click != null && e.getButton() == MouseEvent.BUTTON1) {
                        Ui.runSafe(StatusLink.this, click);
                    }
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    setForeground(Theme.current().info.text());
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    setForeground(Theme.current().muted);
                }
            });
        }

        void say(String text, String tip, Runnable run) {
            click = run;
            if (!text.equals(getText())) {
                setText(text);
            }
            setToolTipText(tip);
        }

        @Override
        public void updateUI() {
            super.updateUI();
            setFont(Theme.current().smallFont);
            setForeground(Theme.current().muted);
        }
    }

    /** Null text = nothing to say. {@code serious} = data is not being saved (red), else something to look at (amber). */
    void setAlert(String text, boolean serious, Runnable click) {
        alertClick = click;
        alertSerious = serious;
        alert.setText(text == null ? "" : text);
        alert.setVisible(text != null);
        colourAlert();
    }

    private void colourAlert() {
        Theme th = Theme.current();
        Theme.Token t = alertSerious ? th.danger : th.warning;
        alert.setFont(th.smallBoldFont);
        alert.setBackground(alertSerious ? t.solidFill() : t.fill());
        alert.setForeground(alertSerious ? t.onSolid() : t.text());
        alert.setBorder(BorderFactory.createEmptyBorder(1, Theme.SPACE_2, 1, Theme.SPACE_2));
    }

    void applyColours() {
        if (rail == null || statusBar == null || areaTitle == null || pageBar == null) {
            return;   // called from the rail's constructor, before the fields exist
        }
        Theme th = Theme.current();
        rail.setBackground(th.surfaceAlt);
        rail.setOpaque(true);
        rail.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, th.border),
                BorderFactory.createEmptyBorder(Theme.SPACE_2, 0, Theme.SPACE_2, 0)));
        statusBar.setBackground(th.surfaceAlt);
        statusBar.setOpaque(true);
        statusBar.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, th.border));
        pageBar.setOpaque(false);
        pageBar.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, th.border),
                BorderFactory.createEmptyBorder(0, Theme.SPACE_3, 0, Theme.SPACE_3)));
        areaTitle.setFont(th.boldFont);
        areaTitle.setForeground(th.fg);
        if (alert != null) {
            colourAlert();
        }
    }

    /** One rail entry: icon above a short label, accent strip when selected, red count when work waits. */
    final class RailItem extends JPanel {
        final Area area;
        private boolean selected;
        private int count;
        private boolean hover;

        RailItem(Area area) {
            this.area = area;
            setOpaque(false);
            setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(area.title + ": " + area.tip + " (Ctrl+" + (area.ordinal() + 1) + ")");
            getAccessibleContext().setAccessibleName(area.title);
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    select(area);
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = false;
                    repaint();
                }
            });
            addKeyListener(new java.awt.event.KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    if (e.getKeyCode() == KeyEvent.VK_ENTER || e.getKeyCode() == KeyEvent.VK_SPACE) {
                        select(area);
                    }
                }
            });
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override
                public void focusGained(java.awt.event.FocusEvent e) {
                    repaint();
                }

                @Override
                public void focusLost(java.awt.event.FocusEvent e) {
                    repaint();
                }
            });
        }

        void set(boolean sel, int n) {
            if (sel != selected || n != count) {
                selected = sel;
                count = n;
                getAccessibleContext().setAccessibleDescription(n > 0 ? n + " việc" : null);
                repaint();
            }
        }

        boolean isSelectedArea() {
            return selected;
        }

        int count() {
            return count;
        }

        @Override
        public Dimension getPreferredSize() {
            Theme th = Theme.current();
            return railCollapsed ? new Dimension(th.scaled(44), th.scaled(42)) : new Dimension(th.scaled(84), th.scaled(58));
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Theme th = Theme.current();
            Graphics2D g = (Graphics2D) g0.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                int pad = th.scaled(4);
                if (selected || hover || isFocusOwner()) {
                    g.setColor(selected ? th.accent.fill() : th.hover);
                    g.fillRoundRect(pad, 1, w - 2 * pad, h - 2, th.scaled(8), th.scaled(8));
                }
                if (selected) {
                    g.setColor(th.accent.base());
                    g.fillRoundRect(0, th.scaled(10), th.scaled(3), h - th.scaled(20), th.scaled(3), th.scaled(3));
                }
                Color fg = selected ? th.accent.text() : th.muted;
                int is = th.scaled(railCollapsed ? 20 : 18);
                Icon ic = area.icon.apply(fg, is);
                ic.paintIcon(this, g, (w - ic.getIconWidth()) / 2, railCollapsed ? (h - ic.getIconHeight()) / 2 : th.scaled(9));
                if (!railCollapsed) {
                    g.setFont(selected ? th.smallBoldFont : th.smallFont);
                    g.setColor(selected ? th.fg : th.muted);
                    FontMetrics fm = g.getFontMetrics();
                    String t = area.title;
                    g.drawString(t, (w - fm.stringWidth(t)) / 2, th.scaled(9) + is + th.scaled(6) + fm.getAscent());
                }
                if (count > 0) {
                    String s = count > 99 ? "99+" : String.valueOf(count);
                    g.setFont(th.smallBoldFont);
                    FontMetrics bm = g.getFontMetrics();
                    int bw = Math.max(bm.getHeight(), bm.stringWidth(s) + th.scaled(8));
                    int bh = bm.getHeight();
                    // the count stays inside the item, also "99+" on the narrow rail
                    int bx = Math.min(w / 2 + th.scaled(railCollapsed ? 2 : 4), w - bw - 1);
                    int by = th.scaled(railCollapsed ? 2 : 4);
                    g.setColor(th.danger.solidFill());
                    g.fillRoundRect(bx, by, bw, bh, bh, bh);
                    g.setColor(th.danger.onSolid());
                    g.drawString(s, bx + (bw - bm.stringWidth(s)) / 2, by + bm.getAscent());
                }
            } finally {
                g.dispose();
            }
        }
    }

    /** V_16.13: last thing on the rail: narrows it to icons, or shows the names again. */
    final class RailToggle extends JPanel {
        private boolean hover;

        RailToggle() {
            setOpaque(false);
            setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    setRailCollapsed(!railCollapsed);
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = false;
                    repaint();
                }
            });
            addKeyListener(new java.awt.event.KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    if (e.getKeyCode() == KeyEvent.VK_ENTER || e.getKeyCode() == KeyEvent.VK_SPACE) {
                        setRailCollapsed(!railCollapsed);
                    }
                }
            });
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override
                public void focusGained(java.awt.event.FocusEvent e) {
                    repaint();
                }

                @Override
                public void focusLost(java.awt.event.FocusEvent e) {
                    repaint();
                }
            });
            sync();
        }

        void sync() {
            String name = railCollapsed ? "Mở rộng menu" : "Thu gọn menu";
            setToolTipText(railCollapsed ? "Mở rộng menu: hiện lại tên (Ctrl+Alt+M)" : "Thu gọn menu: chỉ còn icon, thêm chỗ cho bảng (Ctrl+Alt+M)");
            getAccessibleContext().setAccessibleName(name);
            hover = false;
            invalidate();
        }

        @Override
        public Dimension getPreferredSize() {
            Theme th = Theme.current();
            return new Dimension(th.scaled(railCollapsed ? 44 : 84), th.scaled(30));
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Theme th = Theme.current();
            Graphics2D g = (Graphics2D) g0.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                int pad = th.scaled(4);
                if (hover || isFocusOwner()) {
                    g.setColor(th.hover);
                    g.fillRoundRect(pad, 1, w - 2 * pad, h - 2, th.scaled(8), th.scaled(8));
                }
                int is = th.scaled(12);
                Icon ic = railCollapsed ? Icons.chevronRight(th.muted, is) : Icons.chevronLeft(th.muted, is);
                if (railCollapsed) {
                    ic.paintIcon(this, g, (w - ic.getIconWidth()) / 2, (h - ic.getIconHeight()) / 2);
                    return;
                }
                g.setFont(th.smallFont);
                FontMetrics fm = g.getFontMetrics();
                String t = "Thu gọn";
                int gap = th.scaled(4);
                int x = Math.max(pad, (w - ic.getIconWidth() - gap - fm.stringWidth(t)) / 2);
                ic.paintIcon(this, g, x, (h - ic.getIconHeight()) / 2);
                g.setColor(th.muted);
                g.drawString(t, x + ic.getIconWidth() + gap, (h - fm.getHeight()) / 2 + fm.getAscent());
            } finally {
                g.dispose();
            }
        }
    }
}
