package themythofcrawl.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.MenuElement;
import javax.swing.MenuSelectionManager;

import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.15 (B10): the lines of every list and the buttons of every page, so that the quick search finds them by their words.
 * Picking one only shows it: the list opens on that line, or the page opens on that button. So an Enter in the search field
 * never sends, pushes or deletes anything.
 */
final class Reachable {
    /** Client property of a button that does the same as a command of the search. */
    static final String NOT_LISTED = "tmoc.search.no";
    /** V_16.23: a client property of a button in a row that is closed most of the time: a Runnable that opens the row. */
    static final String OPENER = "jcrawl.opener";
    private final MainPanel ui;
    /** What is in the search already: the name of a command, or "page|button". */
    private final Set<String> seen;
    private final List<Commands.Command> out = new ArrayList<>();

    private Reachable(MainPanel ui, Set<String> seen) {
        this.ui = ui;
        this.seen = seen;
    }

    static String key(String page, String words) {
        return page + "|" + words;
    }

    static List<Commands.Command> all(MainPanel ui, Set<String> seen) {
        Reachable r = new Reachable(ui, seen);
        // a role or a branch named on a button or a line is that role or branch: the search has it already
        ui.engine.roles().all().forEach(x -> seen.add(Commands.plain(x.name())));
        ui.engine.branches().forEach(b -> seen.add(Commands.plain(b.name())));
        TopBar top = ui.top;
        r.list("Menu", () -> top.menu().menu(), top.menu, null);
        r.list("Dự án và workspace", () -> top.menus.project(false).menu(), top.project, null);
        r.list("Nhánh đích", () -> top.menus.destination().menu(), top.menu, null);
        r.list("Bảng API > Khung chi tiết", () -> ui.api.menus.detail().menu(), ui.api.panel, ui.api.panel);
        for (Map.Entry<Component, String> p : pages(ui).entrySet()) {
            Component page = p.getKey();
            String name = p.getValue();
            List<AbstractButton> all = buttons(page);
            ui.shell.toolsOf(page).forEach(c -> all.addAll(buttons(c)));         // what stands at the right of the row of pages belongs to it
            all.addAll(ui.top.buttonsOf(page));                                  // and so do the buttons of the view in the bar at the top
            for (AbstractButton b : all) {
                if (Boolean.TRUE.equals(b.getClientProperty(NOT_LISTED))) {
                    continue;
                }
                String said = said(b);
                if (b instanceof BarButton bar && bar.opensList()) {
                    r.list(said.isEmpty() ? name : name + " > " + said, bar::lines, b, page);
                } else if (b instanceof JButton && !said.isEmpty() && !r.seen.contains(Commands.plain(said)) && r.seen.add(key(name, said))) {
                    r.out.add(new Commands.Command(said, "Nút ở trang " + name, tip(b), null, () -> r.show(page, b)));
                }
            }
        }
        return r.out;
    }

    /** The pages by the name the user sees, the three views of the tree one by one. */
    private static Map<Component, String> pages(MainPanel ui) {
        Map<Component, String> out = new LinkedHashMap<>();
        out.put(ui.treeTab.panel, "Theo nhánh");
        out.put(ui.history.panel, "Theo thời gian");
        out.put(ui.api.panel, "Bảng API");
        for (int i = 0; i < ui.tabs.getTabCount(); i++) {
            Component c = ui.tabs.getComponentAt(i);
            if (!((Container) c).isAncestorOf(ui.treeTab.panel)) {
                out.put(c, ui.tabs.getTitleAt(i));
            }
        }
        return out;
    }

    private static List<AbstractButton> buttons(Component in) {
        List<AbstractButton> out = new ArrayList<>();
        if (in instanceof AbstractButton b) {
            out.add(b);
        } else if (in instanceof Container k && !(in instanceof JSpinner) && !(in instanceof JComboBox<?>) && !(in instanceof JPopupMenu)) {
            for (Component c : k.getComponents()) {
                out.addAll(buttons(c));
            }
        }
        return out;
    }

    private static String said(AbstractButton b) {
        String s = Commands.nz(b.getText()).trim();
        if (s.isEmpty() && b instanceof BarButton && b.getAccessibleContext() != null) {
            s = Commands.nz(b.getAccessibleContext().getAccessibleName()).trim();
        }
        return s.length() < 2 ? "" : s;
    }

    private static String tip(JComponent c) {
        return Commands.nz(c.getToolTipText());
    }

    private void list(String name, Supplier<JPopupMenu> made, Component at, Component page) {
        walk(name, made.get(), List.of(), made, at, page);
    }

    private void walk(String name, JPopupMenu m, List<String> way, Supplier<JPopupMenu> made, Component at, Component page) {
        for (Component c : m.getComponents()) {
            if (!(c instanceof JMenuItem line) || line instanceof ClusterMenu.Still) {
                continue;
            }
            List<String> here = new ArrayList<>(way);
            here.add(line.getText());
            if (line instanceof JMenu sub) {
                walk(name + " > " + sub.getText(), sub.getPopupMenu(), here, made, at, page);
            } else if (!seen.contains(Commands.plain(line.getText())) && seen.add(key(name, line.getText()))) {
                String grey = Commands.nz(ClusterMenu.hintOf(line));
                out.add(new Commands.Command(line.getText(), name + (grey.isEmpty() ? "" : ", " + grey), name + " " + tip(line), null,
                        () -> open(made.get(), here, at, page)));
            }
        }
    }

    /** Opens the list with that line picked. The list is made again: it may say something else by now. */
    private void open(JPopupMenu m, List<String> way, Component at, Component page) {
        if (page != null) {
            ui.selectTab(page);
        }
        Component under = at.isShowing() && at.getWidth() > 0 ? at : page == null || ui.top.full.isAncestorOf(at) ? ui.top.at(at) : page;
        if (under == null || !under.isShowing()) {
            under = ui.root();
        }
        if (!under.isShowing()) {
            return;
        }
        if (under instanceof AbstractButton) {
            BarButton.drop(m, under);
        } else {
            m.show(under, under.getWidth() / 3, Theme.BAR_PAGE);
        }
        MenuSelectionManager.defaultManager().setSelectedPath(path(m, way));
    }

    /** The list and the lines on the way to the one that was found, as far as they are still there. */
    static MenuElement[] path(JPopupMenu m, List<String> way) {
        List<MenuElement> path = new ArrayList<>(List.of(m));
        JPopupMenu in = m;
        for (String words : way) {
            JMenuItem line = null;
            for (Component c : in.getComponents()) {
                if (c instanceof JMenuItem i && i.isEnabled() && words.equals(i.getText())) {
                    line = i;
                    break;
                }
            }
            if (line == null) {
                break;
            }
            path.add(line);
            if (line instanceof JMenu sub) {
                in = sub.getPopupMenu();
                path.add(in);
            }
        }
        return path.toArray(new MenuElement[0]);
    }

    private void show(Component page, AbstractButton b) {
        ui.selectTab(page);
        for (Component x = b; x != null && x != page; x = x.getParent()) {
            if (x.getParent() instanceof JTabbedPane sub) {
                sub.setSelectedComponent(x);
            }
        }
        if (b.getClientProperty(OPENER) instanceof Runnable row) {
            row.run();
        }
        if (ui.top.full.isAncestorOf(b)) {
            ui.setHeaderVisible(true);
            ui.top.open(true);
        }
        if (b.isShowing()) {
            b.scrollRectToVisible(new Rectangle(0, 0, b.getWidth(), b.getHeight()));
            b.requestFocusInWindow();
        }
        ui.flash("Nút \"" + said(b) + "\" ở trang này" + (b.isEnabled() ? "" : ", đang chưa dùng được"));
    }
}
