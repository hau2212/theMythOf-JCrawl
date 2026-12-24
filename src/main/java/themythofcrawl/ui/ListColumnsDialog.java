package themythofcrawl.ui;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.swing.AbstractListModel;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;

import themythofcrawl.core.Text;
import themythofcrawl.project.ApiList;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.theme.Theme;

/** V_16.17 "Cột của bảng": which columns a view of Danh sách API shows and in what order; a set can be kept as a template of the project. */
final class ListColumnsDialog {
    static final String FIXED = "STT, Method và Path luôn đứng yên ở bên trái.";

    final DialogFrame frame;
    private final ListPage page;
    private final ApiList.View view;
    /** Shown ones in their order, then the others. */
    private final List<String> on = new ArrayList<>();
    private final List<String> off = new ArrayList<>();
    final SearchField search = new SearchField("Tìm cột", 20);
    final BarButton template = new BarButton("Mẫu");
    private final Model model = new Model();
    final JList<String> list = new JList<>(model);
    /** Rows of the list: a title starts with a space. */
    private static final String SHOWN = " Đang hiện, kéo để đổi chỗ", HIDDEN = " Đang ẩn";
    private String dragged;

    static void open(ListPage page) {
        if (page.facts() != null) {
            new ListColumnsDialog(page).frame.show();
        }
    }

    ListColumnsDialog(ListPage page) {
        this.page = page;
        view = page.ask.view();
        frame = new DialogFrame(page.ui(), "Cột của bảng", "Góc nhìn " + view.label + ". " + FIXED, 480);
        take(page.chosen(view));
        template.opens(this::templates);
        template.setToolTipText("Lấy các cột của một mẫu đã lưu trong dự án");
        JPanel top = new JPanel(new java.awt.BorderLayout(Theme.SPACE_2, 0));
        top.setOpaque(false);
        top.add(search, java.awt.BorderLayout.CENTER);
        top.add(template, java.awt.BorderLayout.EAST);
        frame.add(top, Theme.SPACE_2);
        search.onChange(q -> model.changed());
        Ui.key(search, "DOWN", () -> {
            list.requestFocusInWindow();
            list.setSelectedIndex(Math.min(1, model.getSize() - 1));
        });
        Theme t = Theme.current();
        list.getAccessibleContext().setAccessibleName("Các cột");
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Paint());
        list.setFixedCellHeight(t.scaled(Theme.CONTROL));
        Mouse m = new Mouse();
        list.addMouseListener(m);
        list.addMouseMotionListener(m);
        Ui.key(list, "SPACE", () -> flip(list.getSelectedValue()));
        list.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, java.awt.event.InputEvent.ALT_DOWN_MASK), "col.up");
        list.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, java.awt.event.InputEvent.ALT_DOWN_MASK), "col.down");
        list.getActionMap().put("col.up", action(-1));
        list.getActionMap().put("col.down", action(1));
        list.setToolTipText("Bấm hoặc Space để hiện hay ẩn, kéo hoặc Alt+mũi tên để đổi chỗ");
        JScrollPane s = MainPanel.scroll(list);
        s.setPreferredSize(new Dimension(200, t.scaled(430)));
        s.setMinimumSize(new Dimension(200, t.scaled(160)));
        frame.fill(s, Theme.SPACE_1);
        javax.swing.JButton keep = Ui.secondaryBtn("Lưu thành mẫu...", null, this::keep);
        keep.setToolTipText("Mẫu dùng chung cho dự án, cả khi xuất file");
        javax.swing.JButton back = Ui.secondaryBtn("Về như cũ", null, () -> take(ListCells.usual(view, false)));
        back.setToolTipText("Các cột như lúc chưa đổi gì");
        frame.left(keep).right(back, Ui.solidPrimary("Xong", null, () -> {
            page.choose(view, List.copyOf(on));
            frame.close();
        }));
    }

    private javax.swing.Action action(int by) {
        return new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                String c = list.getSelectedValue();
                int i = on.indexOf(c), to = i + by;
                if (i >= 0 && to >= 0 && to < on.size()) {
                    on.add(to, on.remove(i));
                    model.changed();
                    list.setSelectedValue(c, true);
                }
            }
        };
    }

    /** One column of each account is one line here. */
    void take(List<String> shown) {
        on.clear();
        off.clear();
        for (String c : shown) {
            String id = ListCells.letter(c) != null ? Columns.ACCOUNTS : c;
            if (ListCells.possible().contains(id) && !on.contains(id)) {
                on.add(id);
            }
        }
        off.addAll(ListCells.possible());
        off.removeAll(on);
        model.changed();
    }

    List<String> shown() {
        return List.copyOf(on);
    }

    private String name(String id) {
        return id.equals(Columns.ACCOUNTS) ? "Từng tài khoản" : ListCells.header(id, page.facts().data, view);
    }

    private JPopupMenu templates() {
        ClusterMenu m = ClusterMenu.popup();
        for (ProjectConfig.Profile p : page.ui().project.config().profiles) {
            m.pick(p.name(), null, false, () -> {
                take(p.cols().stream().filter(ProjectConfig.Col::visible).map(ProjectConfig.Col::id).toList());
                template.setText("Mẫu: " + p.name());
            });
        }
        return m.menu();
    }

    private void keep() {
        String n = page.ui().ask("Tên mẫu cột:", "Mẫu của tôi");
        if (Text.blank(n)) {
            return;
        }
        keep(n.strip());
    }

    /** The names given to columns in the template before stay; what only this page has is not in a file. */
    void keep(String n) {
        ProjectConfig c = page.ui().project.config();
        ProjectConfig.Profile was = c.profiles.stream().filter(p -> p.name().equalsIgnoreCase(n)).findFirst().orElse(null);
        List<ProjectConfig.Col> cols = new ArrayList<>();
        List<String> order = new ArrayList<>(ListCells.FROZEN);
        on.stream().filter(Columns.ALL::contains).forEach(order::add);
        int shown = order.size();
        Columns.ALL.stream().filter(x -> !order.contains(x)).toList().forEach(order::add);
        for (int i = 0; i < order.size(); i++) {
            String id = order.get(i);
            String header = was == null ? "" : was.cols().stream().filter(x -> x.id().equals(id)).map(x -> Text.nz(x.header())).findFirst().orElse("");
            cols.add(new ProjectConfig.Col(id, header, i < shown));
        }
        c.putProfile(new ProjectConfig.Profile(was == null ? n : was.name(), cols));
        page.ui().project.saveConfig("Lưu mẫu cột " + n);
        template.setText("Mẫu: " + n);
        page.ui().flash("Đã lưu mẫu cột " + n);
    }

    void flip(String id) {
        if (id == null || id.startsWith(" ")) {
            return;
        }
        if (on.remove(id)) {
            off.add(id);
            off.sort(java.util.Comparator.comparingInt(ListCells.possible()::indexOf));
        } else if (off.remove(id)) {
            on.add(id);
        }
        model.changed();
        list.setSelectedValue(id, true);
    }

    /** Before {@code to}, or last when it is null. */
    void move(String id, String to) {
        if (id.equals(to) || !on.remove(id)) {
            return;
        }
        int i = to == null ? -1 : on.indexOf(to);
        on.add(i < 0 ? on.size() : i, id);
        model.changed();
        list.setSelectedValue(id, true);
    }

    private final class Mouse extends MouseAdapter {
        private boolean moved;

        private String at(MouseEvent e) {
            int i = list.locationToIndex(e.getPoint());
            Rectangle r = i < 0 ? null : list.getCellBounds(i, i);
            return r != null && r.contains(e.getPoint()) ? model.getElementAt(i) : null;
        }

        @Override
        public void mousePressed(MouseEvent e) {
            dragged = e.getButton() == MouseEvent.BUTTON1 ? at(e) : null;
            moved = false;
        }

        @Override
        public void mouseDragged(MouseEvent e) {
            String to = at(e);
            if (dragged == null || !on.contains(dragged) || !search.getText().isBlank()) {
                return;
            }
            moved = true;
            if (to != null && !to.equals(dragged) && on.contains(to)) {
                int from = on.indexOf(dragged), i = on.indexOf(to);
                move(dragged, from < i ? i + 1 < on.size() ? on.get(i + 1) : null : to);
                list.scrollRectToVisible(new Rectangle(e.getX(), e.getY(), 1, 1));
            }
        }

        @Override
        public void mouseReleased(MouseEvent e) {
            String to = at(e);
            if (!moved && dragged != null && dragged.equals(to)) {
                Ui.runSafe(list, () -> flip(to));
            }
            dragged = null;
        }
    }

    private final class Model extends AbstractListModel<String> {
        private static final long serialVersionUID = 1L;
        private transient List<String> rows = List.of();

        void changed() {
            int before = rows.size();
            String q = Text.fold(search == null ? "" : search.getText());
            List<String> l = new ArrayList<>();
            for (List<String> part : List.of(on, off)) {
                List<String> found = part.stream().filter(c -> Text.fold(name(c)).toLowerCase(Locale.ROOT).contains(q)).toList();
                if (!found.isEmpty()) {
                    l.add(part == on ? SHOWN : HIDDEN);
                    l.addAll(found);
                }
            }
            rows = l;
            fireContentsChanged(this, 0, Math.max(before, l.size()));
        }

        @Override
        public int getSize() {
            return rows.size();
        }

        @Override
        public String getElementAt(int i) {
            return i >= 0 && i < rows.size() ? rows.get(i) : null;
        }
    }

    private final class Paint extends JComponent implements ListCellRenderer<String> {
        private static final long serialVersionUID = 1L;
        private String id;
        private boolean picked;

        @Override
        public Component getListCellRendererComponent(JList<? extends String> l, String v, int i, boolean sel, boolean focus) {
            id = v;
            picked = sel && !v.startsWith(" ");
            return this;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme t = Theme.current();
            CompareTable.quality(g);
            int h = getHeight(), w = getWidth();
            boolean title = id.startsWith(" "), shown = on.contains(id);
            g.setColor(title ? t.surfaceAlt : picked ? t.rowPick : t.surface);
            g.fillRect(0, 0, w, h);
            g.setColor(t.border);
            g.drawLine(0, h - 1, w, h - 1);
            if (title) {
                ListPaint.words(g, t.muted, t.boldFont, id.strip(), 12, h, w - 24);
            } else {
                g.setColor(shown ? t.success.base() : t.dotNone);
                g.fillRect(0, 0, 4, h - 1);
                if (shown) {
                    g.setColor(t.muted);
                    for (int i = 0; i < 6; i++) {        // the handle to drag by
                        g.fillRect(14 + i % 2 * 5, h / 2 - 6 + i / 2 * 5, 2, 2);
                    }
                }
                int size = Math.min(16, h - 8);
                CompareTable.box(g, t, 32, (h - size) / 2, size, shown ? 1 : 0, false);
                int x = 32 + size + 8;
                String many = id.equals(Columns.ACCOUNTS) ? page.facts().data.letters().size() + " cột" : "";
                int mw = many.isEmpty() ? 0 : g.getFontMetrics(t.baseFont).stringWidth(many) + 12;
                ListPaint.words(g, t.fg, t.baseFont, name(id), x, h, w - x - mw - 8);
                if (mw > 0) {
                    ListPaint.words(g, t.muted, t.baseFont, many, w - mw, h, mw);
                }
            }
            g.dispose();
        }
    }
}
