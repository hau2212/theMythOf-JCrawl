package themythofcrawl.ui;

import java.awt.AlphaComposite;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.KeyboardFocusManager;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Audit;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Branch;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.ui.kit.Card;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.theme.Theme;

/**
 * Floating global Spotlight search overlay triggered by Ctrl+K.
 * Searches across captured APIs (#gid, method, path, Excel STT), Branches, and Roles.
 */
public final class SpotlightDialog extends JPanel {
    enum Kind { API, BRANCH, ROLE, COMMAND }

    record Match(Kind kind, String title, String subtitle, String badge, AuditLevel audit, Runnable action) {
    }

    /** Something that was found; the row is only made for the ones that are shown. */
    private record Hit(int rank, Supplier<Match> row) {
    }

    private static final int MAX_RESULTS = 45;

    private final MainPanel ui;
    private final Engine engine;
    private final Card card = new Card(t -> t.accent, false);
    private final SearchField search = new SearchField("Tìm API, nhánh, vai trò hoặc lệnh (ví dụ: xuất, tự đẩy, cổng chặn)", 32);
    private final Pill shortcutPill = new Pill("Ctrl+K", t -> t.accent);
    private final DefaultListModel<Match> model = new DefaultListModel<>();
    private final JList<Match> list = new JList<>(model);
    private final JLabel countLabel = Ui.muted("0 kết quả");
    private static final String NOTHING = "Thử ít chữ hơn, số API hoặc tên nhánh. Không cần gõ dấu.";
    private final EmptyState nothing = new EmptyState(t -> Icons.search(t.muted, 28), "", NOTHING);
    private String said = "";
    private final JPanel found = new JPanel(new CardLayout());
    private Component previousFocus;

    SpotlightDialog(MainPanel ui) {
        super(null);
        this.ui = ui;
        this.engine = ui.engine;
        setOpaque(false);
        setVisible(false);

        shortcutPill.setPadding(1, 7, 1, 7);

        JPanel topRow = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        topRow.setOpaque(false);
        topRow.add(search, BorderLayout.CENTER);
        topRow.add(shortcutPill, BorderLayout.EAST);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new MatchRenderer());
        list.setFixedCellHeight(Theme.current().scaled(36));
        list.setFocusable(false);
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int idx = list.locationToIndex(e.getPoint());
                if (idx >= 0) {
                    list.setSelectedIndex(idx);
                    executeSelected();
                }
            }
        });

        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.setPreferredSize(new Dimension(600, 260));

        JPanel footer = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_1, 2, 0, 2));
        footer.add(Ui.muted("Mũi tên để chọn, Enter để mở, Esc để đóng"), BorderLayout.WEST);
        footer.add(countLabel, BorderLayout.EAST);

        found.setOpaque(false);
        found.add(scroll, "list");
        found.add(nothing, "nothing");

        JPanel inner = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        inner.setOpaque(false);
        inner.add(topRow, BorderLayout.NORTH);
        inner.add(found, BorderLayout.CENTER);
        inner.add(footer, BorderLayout.SOUTH);

        card.setPadding(Theme.SPACE_3, Theme.SPACE_3, Theme.SPACE_2, Theme.SPACE_3);
        card.setBody(inner);
        add(card);

        search.onChange(this::refreshResults);
        installKeys();

        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (!card.getBounds().contains(e.getPoint())) {
                    close();
                }
            }
        });
    }

    private void installKeys() {
        search.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), "spotlight.down");
        search.getActionMap().put("spotlight.down", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                moveSelection(1);
            }
        });
        search.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), "spotlight.up");
        search.getActionMap().put("spotlight.up", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                moveSelection(-1);
            }
        });
        search.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "spotlight.go");
        search.getActionMap().put("spotlight.go", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                OneEnter.taken();
                executeSelected();
            }
        });
        search.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "spotlight.esc");
        search.getActionMap().put("spotlight.esc", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                close();
            }
        });
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "spotlight.esc");
        getActionMap().put("spotlight.esc", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                close();
            }
        });
    }

    public void toggle() {
        if (isVisible()) {
            close();
        } else {
            open();
        }
    }

    public void open() {
        previousFocus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        commands = null;        // the lists and buttons may have changed since the last time
        search.setText("");
        refreshResults("");
        setVisible(true);
        if (getParent() != null) {
            getParent().doLayout();
        }
        doLayout();
        search.focusField();
        repaint();
    }

    public void close() {
        if (!isVisible()) {
            return;
        }
        setVisible(false);
        repaint();
        if (previousFocus != null && previousFocus.isDisplayable()) {
            SwingUtilities.invokeLater(previousFocus::requestFocusInWindow);
        }
    }

    void moveSelection(int delta) {
        int n = model.getSize();
        if (n <= 0) {
            return;
        }
        int cur = list.getSelectedIndex();
        int next = cur < 0 ? 0 : Math.max(0, Math.min(n - 1, cur + delta));
        list.setSelectedIndex(next);
        list.ensureIndexIsVisible(next);
    }

    public boolean executeSelected() {
        Match sel = list.getSelectedValue();
        if (sel == null && model.getSize() > 0) {
            sel = model.getElementAt(0);
        }
        if (sel == null) {
            return false;
        }
        close();
        sel.action().run();
        return true;
    }

    void refreshResults(String query) {
        String q = Commands.fold(query).trim().replaceAll("\\s+", " ");
        String digits = q.startsWith("#") ? q.substring(1) : (q.startsWith("g") && q.length() > 1 ? q.substring(1) : q);
        boolean numericQuery = !digits.isEmpty() && digits.chars().allMatch(Character::isDigit);
        List<Hit> hits = new ArrayList<>();

        Map<String, String> branches = new HashMap<>();
        for (ApiGroup g : engine.groups()) {
            int rank = scoreApi(g, q, digits, numericQuery, branches);
            if (rank >= 0) {
                hits.add(new Hit(rank, () -> {
                    String excel = g.target() != null && !g.target().sttText().isBlank() ? " · Excel #" + g.target().sttText() : "";
                    return new Match(Kind.API, "#" + g.gid() + " " + g.method() + " " + g.path(),
                            g.branch() + excel + (g.origStatus() != null ? " · " + g.origStatus() : ""), Text.groupId(g.gid()), Audit.display(g),
                            () -> ui.jumpToGroup(g));
                }));
            }
        }

        for (Branch b : engine.branches()) {
            int rank = q.isEmpty() ? 20 : scoreText(b.name(), q);
            if (rank >= 0) {
                hits.add(new Hit(rank + 2, () -> new Match(Kind.BRANCH, b.name(), "Mở nhánh này trong cây", engine.groupsUnder(b.name()).size() + " API",
                        AuditLevel.NONE, () -> ui.jumpToBranch(b.name()))));
            }
        }

        if (q.isEmpty() || "tai khoan crawl profile api goc original".contains(q)) {
            hits.add(new Hit(q.isEmpty() ? 30 : 6, () -> new Match(Kind.ROLE, "Tài khoản crawl", "Luật áp riêng cho request gốc",
                    engine.originalProfile().enabled() ? "Bật" : "Tắt", AuditLevel.REDIRECT, () -> ui.jumpToRole(-1))));
        }
        List<Role> allRoles = engine.roles().all();
        for (int i = 0; i < allRoles.size(); i++) {
            Role role = allRoles.get(i);
            int rank = scoreRole(role, q);
            if (rank >= 0) {
                int idx = i;
                hits.add(new Hit(rank + 4, () -> new Match(Kind.ROLE, role.name(), role.rulesSummary(),
                        role.enabled() ? "Bật · " + role.rules().size() + " luật" : "Tắt", role.enabled() ? AuditLevel.OK : AuditLevel.PENDING,
                        () -> ui.jumpToRole(idx))));
            }
        }

        // listed after the data when the query is empty
        for (Commands.Command c : commands()) {
            int rank = q.isEmpty() ? 40 : Commands.score(c, q);
            if (rank >= 0) {
                hits.add(new Hit(rank, () -> new Match(Kind.COMMAND, c.title(), c.hint(), Commands.nz(c.keys()), AuditLevel.NONE, c.run())));
            }
        }

        hits.sort(Comparator.comparingInt(Hit::rank));
        model.clear();
        int shown = Math.min(MAX_RESULTS, hits.size());
        for (int i = 0; i < shown; i++) {
            model.addElement(hits.get(i).row().get());
        }
        if (shown > 0) {
            list.setSelectedIndex(0);
            list.ensureIndexIsVisible(0);
        }
        said = "Không thấy \"" + Text.shortPath(Text.nz(query).trim(), 50) + "\"";
        nothing.setMessage(said, NOTHING);
        ((CardLayout) found.getLayout()).show(found, shown > 0 ? "list" : "nothing");
        countLabel.setText(hits.size() > shown ? shown + " / " + hits.size() + " kết quả" : hits.size() + " kết quả");
    }

    /** What the search says instead of an empty list; "" while there is a list. */
    String said() {
        return model.isEmpty() ? said : "";
    }

    private List<Commands.Command> commands;

    List<Commands.Command> commands() {
        if (commands == null) {
            commands = Commands.all(ui);
        }
        return commands;
    }

    private static int scoreApi(ApiGroup g, String q, String digits, boolean numericQuery, Map<String, String> branches) {
        if (q.isEmpty()) {
            return 10;
        }
        String gid = String.valueOf(g.gid());
        if (numericQuery && gid.equals(digits) || Text.groupId(g.gid()).toLowerCase(Locale.ROOT).equals(q)) {
            return 0;
        }
        if (numericQuery && gid.startsWith(digits)) {
            return 3;
        }
        String path = Commands.fold(g.path());
        String stt = g.target() != null ? Commands.fold(g.target().sttText()) : "";
        if (path.equals(q) || !stt.isEmpty() && stt.equals(q)) {
            return 1;
        }
        if (path.contains(q)) {
            return path.startsWith(q) ? 4 : 8;
        }
        String line = Commands.fold(g.method()) + " " + path;
        if (line.contains(q)) {
            return 9;
        }
        String branch = branches.computeIfAbsent(Text.nz(g.branch()), Commands::fold);
        String url = Commands.fold(g.url());
        if (branch.contains(q) || url.contains(q) || stt.contains(q)) {
            return 14;
        }
        for (String w : q.split(" ")) {
            if (!line.contains(w) && !branch.contains(w) && !url.contains(w)) {
                return -1;
            }
        }
        return 15;
    }

    private static int scoreRole(Role r, String q) {
        if (q.isEmpty()) {
            return 25;
        }
        int nameScore = scoreText(r.name(), q);
        if (nameScore >= 0) {
            return nameScore;
        }
        for (HeaderRule hr : r.rules()) {
            if (Commands.fold(hr.name()).contains(q) || Commands.fold(hr.value()).contains(q)) {
                return 16;
            }
        }
        return -1;
    }

    /** {@code q} is folded already. */
    private static int scoreText(String text, String q) {
        String low = Commands.fold(text);
        if (low.equals(q)) {
            return 2;
        }
        if (low.startsWith(q)) {
            return 5;
        }
        if (low.contains(q)) {
            return 11;
        }
        for (String w : q.split(" ")) {
            if (!low.contains(w)) {
                return -1;
            }
        }
        return 13;
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (list != null) {
            list.setFixedCellHeight(Theme.current().scaled(36));
        }
    }

    @Override
    public void doLayout() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        int cw = Math.min(Math.max(360, w - 64), 680);
        int ch = Math.min(Math.max(240, h - 64), 390);
        int x = Math.max(16, (w - cw) / 2);
        int y = Math.max(24, Math.min(72, (h - ch) / 4));
        card.setBounds(x, y, cw, ch);
        card.doLayout();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Theme t = Theme.current();
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, t.dark ? 0.42f : 0.22f));
            g2.setColor(t.fg);
            g2.fillRect(0, 0, getWidth(), getHeight());
        } finally {
            g2.dispose();
        }
        super.paintComponent(g);
    }

    // ---- Test / inspection helpers ----
    SearchField searchField() {
        return search;
    }

    JList<Match> resultList() {
        return list;
    }

    int itemCount() {
        return model.getSize();
    }

    private static final class MatchRenderer extends JPanel implements ListCellRenderer<Match> {
        private final JLabel icon = new JLabel();
        private final Pill kindPill = new Pill("", t -> t.neutral);
        private final JLabel title = new JLabel();
        private final JLabel sub = new JLabel();
        private final Pill rightBadge = new Pill("", t -> t.neutral);

        MatchRenderer() {
            super(new BorderLayout(Theme.SPACE_2, 0));
            setOpaque(true);
            setBorder(BorderFactory.createEmptyBorder(3, Theme.SPACE_2, 3, Theme.SPACE_2));

            kindPill.setPadding(1, 6, 1, 6);
            rightBadge.setPadding(1, 6, 1, 6);

            JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, Theme.SPACE_1, 0));
            left.setOpaque(false);
            left.add(icon);
            left.add(kindPill);

            JPanel textStack = new JPanel(new BorderLayout(0, 1));
            textStack.setOpaque(false);
            textStack.add(title, BorderLayout.NORTH);
            textStack.add(sub, BorderLayout.SOUTH);

            add(left, BorderLayout.WEST);
            add(textStack, BorderLayout.CENTER);
            add(rightBadge, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Match> jList, Match m, int index, boolean selected,
                                                      boolean cellHasFocus) {
            Theme th = Theme.current();
            setBackground(selected ? th.selectionBg : (index % 2 == 0 ? th.surface : th.surfaceAlt));
            if (m == null) {
                title.setText("");
                sub.setText("");
                return this;
            }
            switch (m.kind()) {
                case API -> {
                    icon.setIcon(Icons.api(selected ? th.selectionFg : th.accent.text(), 13));
                    kindPill.setToken(t -> t.info).setText("API");
                    rightBadge.setToken(t -> t.audit(m.audit())).setText(m.badge());
                }
                case BRANCH -> {
                    icon.setIcon(Icons.folder(selected ? th.selectionFg : th.warning.text(), 13));
                    kindPill.setToken(t -> t.warning).setText("Nhánh");
                    rightBadge.setToken(t -> t.neutral).setText(m.badge());
                }
                case ROLE -> {
                    icon.setIcon(Icons.role(selected ? th.selectionFg : th.dup.text(), 13));
                    kindPill.setToken(t -> t.dup).setText("Vai trò");
                    rightBadge.setToken(t -> t.audit(m.audit())).setText(m.badge());
                }
                case COMMAND -> {
                    icon.setIcon(Icons.bolt(selected ? th.selectionFg : th.accent.text(), 13));
                    kindPill.setToken(t -> t.accent).setText("Lệnh");
                    rightBadge.setToken(t -> t.neutral).setText(m.badge());
                }
            }
            rightBadge.setVisible(!m.badge().isBlank());
            title.setFont(m.kind() == Kind.API ? th.monoBoldFont : th.boldFont);
            title.setForeground(selected ? th.selectionFg : th.fg);
            title.setText(m.title());

            sub.setFont(th.smallFont);
            sub.setForeground(selected ? th.selectionFg : th.muted);
            sub.setText(m.subtitle());
            return this;
        }
    }
}
