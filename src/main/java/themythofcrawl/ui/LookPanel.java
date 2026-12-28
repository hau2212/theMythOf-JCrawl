package themythofcrawl.ui;

import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingConstants;

import themythofcrawl.core.Config;
import themythofcrawl.core.IconStyle;
import themythofcrawl.core.TreeSpacing;
import themythofcrawl.core.WorkScope;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.Slide;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.23 "Hiển thị": how the list of branches and the tables look: how far things are apart, how the icons are drawn. Every change is seen
 * behind this panel at once, on all pages, and is saved with the workspace. EDT.
 */
final class LookPanel {
    private static final List<TreeSpacing> READY = List.of(TreeSpacing.COMPACT, TreeSpacing.NORMAL, TreeSpacing.WIDE);

    final JPopupMenu popup = new JPopupMenu();
    final SegmentedToggle ready = new SegmentedToggle(READY.stream().map(s -> s.label).toArray(String[]::new));
    final Slide row = new Slide("Cao mỗi dòng", TreeSpacing.ROW_LEAST, TreeSpacing.ROW_MOST, 0);
    final Slide indent = new Slide("Thụt mỗi cấp", TreeSpacing.INDENT_LEAST, TreeSpacing.INDENT_MOST, 0);
    final Slide gap = new Slide("Cách giữa các tên", TreeSpacing.GAP_LEAST, TreeSpacing.GAP_MOST, 0);
    final SegmentedToggle icons = new SegmentedToggle(java.util.Arrays.stream(IconStyle.values())
            .map(s -> new SegmentedToggle.Option(s.label, s.says, null, (java.util.function.Function<Theme, javax.swing.Icon>) null)).toArray(SegmentedToggle.Option[]::new));
    final SegmentedToggle others = new SegmentedToggle("Làm xám", "Để nguyên");
    final SegmentedToggle statics = new SegmentedToggle("Gộp một dòng", "Từng dòng");
    final SegmentedToggle chips = new SegmentedToggle("Hiện", "Ẩn");
    final SegmentedToggle branches = new SegmentedToggle(java.util.Arrays.stream(BranchSide.Look.values()).map(l -> l.label).toArray(String[]::new));
    private final MainPanel ui;
    private final JPanel rows = new JPanel(new GridBagLayout());
    private int line;
    private boolean loading;

    /** The button that opens it. */
    static BarButton button(MainPanel ui) {
        BarButton b = new BarButton("Hiển thị").glyph(Icons::sliders).opens();
        b.setToolTipText("Khoảng cách dòng, kiểu icon và cách hiện danh sách. Giữ Ctrl rồi lăn chuột để đổi độ cao dòng");
        b.addActionListener(Ui.safe(e -> new LookPanel(ui).under(b)));
        return b;
    }

    LookPanel(MainPanel ui) {
        this.ui = ui;
        rows.setOpaque(false);
        rows.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_3, Theme.SPACE_4, Theme.SPACE_3, Theme.SPACE_4));
        line("Danh sách nhánh", branches, null, "Ở trang Theo nhánh và Bảng API. Ctrl+Alt+1 đổi qua lại giữa Đầy đủ và Dải hẹp");
        line("Khoảng cách", ready, null, "Áp dụng cho danh sách nhánh và mọi bảng");
        slide(row, "Cao mỗi dòng");
        slide(indent, "Thụt mỗi cấp");
        slide(gap, "Cách giữa các tên");
        line("Icon của nhánh", icons, null, null);
        line("Nhánh không chọn", others, null, "Khi đang chọn một nhánh hoặc một API");
        line("File tĩnh", statics, null, "Ảnh, font, css, js trong một nhánh");
        line("Hàng lọc nhanh", chips, null, "Tất cả, Cần xem, Chưa gửi... ngay dưới tên nhánh ở trang Theo nhánh");
        line("", new LinkButton("Cài đặt giao diện khác", () -> {
            popup.setVisible(false);
            ui.settings.go(Setting.Part.LOOK);
        }), null, null);
        ready.onChange(i -> size(READY.get(i).size));
        icons.onChange(i -> set(c -> c.treeIcons = IconStyle.values()[i].name()));
        others.onChange(i -> set(c -> c.treeWorkMode = (i == 0 ? WorkScope.Mode.DIM : WorkScope.Mode.NONE).name()));
        statics.onChange(i -> set(c -> c.treeStatics = i == 0));
        chips.onChange(i -> set(c -> c.treeChips = i == 0));
        branches.onChange(i -> ui.branchLook(BranchSide.Look.values()[i]));
        Theme t = Theme.current();
        popup.setBackground(t.surface);
        popup.setBorder(BorderFactory.createLineBorder(t.border));
        popup.add(rows);
        load();
    }

    void under(Component c) {
        BarButton.drop(popup, c);
        row.requestFocusInWindow();
    }

    private void line(String name, JComponent field, JComponent after, String tip) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = line++;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(Theme.SPACE_1, 0, Theme.SPACE_1, Theme.SPACE_4);
        JLabel l = new JLabel(name);
        l.setFont(Theme.current().baseFont);
        l.setLabelFor(field);
        l.setToolTipText(tip);
        rows.add(l, c);
        c.gridx = 1;
        c.weightx = 1;
        c.gridwidth = after == null ? 2 : 1;
        c.insets = new Insets(Theme.SPACE_1, 0, Theme.SPACE_1, after == null ? 0 : Theme.SPACE_3);
        rows.add(field, c);
        if (after != null) {
            c.gridx = 2;
            c.weightx = 0;
            c.anchor = GridBagConstraints.EAST;
            c.insets = new Insets(Theme.SPACE_1, 0, Theme.SPACE_1, 0);
            rows.add(after, c);
        }
    }

    private void slide(Slide s, String name) {
        JLabel n = Ui.muted("");
        n.setHorizontalAlignment(SwingConstants.RIGHT);
        n.setPreferredSize(new java.awt.Dimension(Theme.current().scaled(44), Theme.current().scaled(20)));
        line(name, s, n, null);
        s.addChangeListener(e -> {
            n.setText(s.getValue() + " px");
            if (!loading) {
                size(new TreeSpacing.Size(row.getValue(), indent.getValue(), gap.getValue()));
            }
        });
    }

    /** Seen at once, saved when the user stops moving. */
    private void size(TreeSpacing.Size s) {
        RowSize.attempt(s, false);
        measures(s);
    }

    private void set(Consumer<Config> change) {
        RowSize.keep();
        ui.update(change);
    }

    private void measures(TreeSpacing.Size s) {
        loading = true;
        try {
            row.setValue(s.row());
            indent.setValue(s.indent());
            gap.setValue(s.gap());
            int i = READY.indexOf(s.preset());
            if (i < 0) {
                ready.none();
            } else {
                ready.setSelectedIndex(i);
            }
        } finally {
            loading = false;
        }
    }

    private void load() {
        Config c = ui.engine.config();
        measures(RowSize.shown(c.treeSize()));
        icons.setSelectedIndex(IconStyle.of(c.treeIcons).ordinal());
        others.setSelectedIndex(WorkScope.Mode.of(c.treeWorkMode) == WorkScope.Mode.NONE ? 1 : 0);
        statics.setSelectedIndex(c.treeStatics ? 0 : 1);
        chips.setSelectedIndex(c.treeChips ? 0 : 1);
        branches.setSelectedIndex(ui.branchLook().ordinal());
    }

    /** What the user settled on, into the settings. */
    static void keep(MainPanel ui, TreeSpacing.Size s, boolean byWheel) {
        ui.update(c -> {
            c.treeSpacing = s.preset().name();
            c.treeRow = s.row();
            c.treeIndent = s.indent();
            c.treeGap = s.gap();
        });
        if (byWheel) {
            ui.flash("Cao mỗi dòng: " + s.row() + " px. Đổi lại ở Hiển thị");
        }
    }
}
