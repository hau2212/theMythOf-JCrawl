package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.ListSelectionModel;

import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.ThemedList;
import themythofcrawl.ui.theme.Theme;

/** V_16.17: picks one API of the open workspace. EDT. */
final class ApiChoose {
    private final MainPanel ui;
    private final Consumer<ApiGroup> done;
    private final List<ApiGroup> all;
    final DefaultListModel<ApiGroup> model = new DefaultListModel<>();
    final ThemedList<ApiGroup> list = new ThemedList<>(model);
    final SearchField search = new SearchField("Tìm path, nhánh, STT", 30);
    final DialogFrame frame;
    final JButton ok;

    static void open(MainPanel ui, String title, String about, String button, ApiGroup start, Consumer<ApiGroup> done) {
        open(ui, title, about, button, start, g -> true, done);
    }

    /** Only the APIs {@code fits} takes. */
    static void open(MainPanel ui, String title, String about, String button, ApiGroup start, Predicate<ApiGroup> fits, Consumer<ApiGroup> done) {
        new ApiChoose(ui, title, about, button, start, fits, done).frame.show();
    }

    ApiChoose(MainPanel ui, String title, String about, String button, ApiGroup start, Predicate<ApiGroup> fits, Consumer<ApiGroup> done) {
        this.ui = ui;
        this.done = done;
        all = ui.engine.groups().stream().filter(g -> !g.hidden() && fits.test(g))
                .sorted(Comparator.comparing((ApiGroup g) -> Text.fold(g.branch())).thenComparing(ApiGroup::path).thenComparing(ApiGroup::method)).toList();
        frame = new DialogFrame(ui, title, about, 720);
        ok = Ui.solidPrimary(button, t -> Icons.check(t.accent.onSolid()), this::take);
        frame.add(search, Theme.SPACE_2);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(this::cell);
        var scroll = MainPanel.scroll(list);
        scroll.setPreferredSize(new Dimension(10, Theme.current().scaled(320)));
        frame.fill(scroll, 0);
        frame.right(frame.closeButton("Hủy"), ok);
        search.onChange(q -> fill(list.getSelectedValue()));
        list.addListSelectionListener(e -> ok.setEnabled(list.getSelectedValue() != null));
        Ui.key(search, "DOWN", () -> move(1));
        Ui.key(search, "UP", () -> move(-1));
        Ui.onDoubleClick(list, this::take);
        fill(start);
    }

    private void move(int by) {
        int i = Math.max(0, Math.min(model.size() - 1, list.getSelectedIndex() + by));
        if (!model.isEmpty()) {
            list.setSelectedIndex(i);
            list.ensureIndexIsVisible(i);
        }
    }

    void fill(ApiGroup keep) {
        String s = Text.fold(search.getText());
        model.clear();
        for (ApiGroup g : all) {
            if (s.isEmpty() || Text.fold(g.method() + " " + g.path() + " " + g.branch() + " " + ui.engine.numbers().of(g)).contains(s)) {
                model.addElement(g);
            }
        }
        int i = keep == null ? -1 : model.indexOf(keep);
        if (!model.isEmpty()) {
            list.setSelectedIndex(Math.max(0, i));
            list.ensureIndexIsVisible(Math.max(0, i));
        }
        ok.setEnabled(!model.isEmpty());
        frame.say(model.isEmpty() ? all.isEmpty() ? "Chưa có API nào để chọn." : "Không có API nào khớp \"" + search.getText().strip() + "\"." : "", null);
    }

    private void take() {
        ApiGroup g = list.getSelectedValue();
        if (g != null) {
            frame.close();
            done.accept(g);
        }
    }

    private Component cell(JList<? extends ApiGroup> l, ApiGroup g, int i, boolean on, boolean focus) {
        Theme t = Theme.current();
        JPanel p = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        p.setBackground(on ? t.rowPick : t.surface);
        p.setBorder(javax.swing.BorderFactory.createEmptyBorder(5, Theme.SPACE_2, 5, Theme.SPACE_2));
        JPanel m = new JPanel(new BorderLayout());
        m.setOpaque(false);
        m.setPreferredSize(new Dimension(t.scaled(58), t.scaled(20)));
        m.add(Pill.badge(g.method(), x -> x.method(g.method())), BorderLayout.WEST);
        p.add(m, BorderLayout.WEST);
        javax.swing.JLabel path = new javax.swing.JLabel(g.path());
        path.setFont(t.monoFont);
        path.setForeground(t.fg);
        path.setMinimumSize(new Dimension(0, 0));
        p.add(path, BorderLayout.CENTER);
        String stt = ui.engine.numbers().of(g);
        p.add(Ui.muted(Text.cut(g.branch(), 44) + (stt.isEmpty() ? "" : ", STT " + stt)), BorderLayout.EAST);
        return p;
    }
}
