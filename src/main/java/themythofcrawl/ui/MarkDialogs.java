package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;

import themythofcrawl.app.Marking;
import themythofcrawl.app.SameApi;
import themythofcrawl.app.Storage;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/** V_16.14: what stands around {@link MarkDialog}: the marks that are there, why two paths are one API, and the new way for an old workspace. */
final class MarkDialogs {
    static final String KEPT = "Không hoàn tác được: chỗ này vừa được đổi ở nơi khác. Sửa ở \"Các mẫu đã đánh dấu\"";

    private MarkDialogs() {
    }

    /** Tells what happened, with "Hoàn tác" at hand. EDT. */
    static void said(MainPanel ui, String what, SameApi.Edit e) {
        ui.tick(true);
        ui.project.syncSoon();
        if (e.before().equals(e.after())) {
            ui.flash(what);
            return;
        }
        String here = ui.engine.workspaceLocation();
        ui.toastPane.showUndoToast(what, "Hoàn tác", () -> {
            if (!java.util.Objects.equals(here, ui.engine.workspaceLocation())) {
                ui.flash("Đã mở workspace khác nên không hoàn tác ở đây. Mở lại workspace cũ rồi sửa ở \"Các mẫu đã đánh dấu\"");
                return;
            }
            ui.background("mark-undo", () -> ui.marking.undo(e), u -> {
                ui.tick(true);
                ui.project.syncSoon();
                ui.flash(Marking.kept(e, u) ? KEPT : "Đã hoàn tác: " + what);
            });
        });
    }

    // ------------------------------------------------------------------ the marks
    static void list(MainPanel ui) {
        DialogFrame f = new DialogFrame(ui, "Các mẫu đã đánh dấu", "", 980);
        boolean old = ui.engine.sameApi().old();
        Lines m = new Lines();
        ThemedTable t = new ThemedTable(m);
        Ui.style(t);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        t.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        Ui.widths(t, 420, 230, 300);
        MarkField.Line line = new MarkField.Line();
        t.getColumnModel().getColumn(0).setCellRenderer(new LineCell(line));
        AuditRenderer text = new AuditRenderer(null, null, null, null).tooltip(r -> r < m.lines.size() ? m.lines.get(r).odd().isEmpty() ? null
                : "Bạn đã gộp nhưng trả về khác các giá trị kia: " + String.join(", ", m.lines.get(r).odd()) : null);
        t.getColumnModel().getColumn(1).setCellRenderer(text);
        t.getColumnModel().getColumn(2).setCellRenderer(text);
        AuditRenderer.installHover(t);
        javax.swing.JScrollPane sp = MainPanel.scroll(t);
        sp.setPreferredSize(new Dimension(300, Theme.current().scaled(260)));
        f.add(sp, Theme.SPACE_2);
        WrappedText none = WrappedText.muted("Đang đọc...", 700);
        f.add(none, 0);
        JButton edit = Ui.secondaryBtn("Xem và sửa...", x -> Icons.edit(x.fg), () -> {
            Marking.Line l = m.at(t.getSelectedRow());
            if (l != null && l.example() != null) {
                f.close();
                MarkDialog.open(ui, l.example());
            } else if (l != null) {
                Ui.hint(t, "Chưa bắt đường dẫn nào theo mẫu này. Muốn bỏ thì bấm Tách lại.");
            }
        });
        Runnable[] load = new Runnable[1];
        JButton apart = Ui.dangerBtn("Tách lại", x -> Icons.undo(x.danger.text()), () -> {
            Marking.Line l = m.at(t.getSelectedRow());
            if (l != null) {
                f.work("Đang tách...", () -> ui.marking.remove(l), e -> {
                    said(ui, "Đã tách lại " + l.template(), e);
                    load[0].run();
                });
            }
        });
        Runnable enable = () -> {
            Marking.Line l = m.at(t.getSelectedRow());
            edit.setEnabled(l != null && !old);
            apart.setEnabled(l != null);
        };
        load[0] = () -> ui.background("marks", ui.marking::lines, l -> {
            m.lines = l;
            m.fireTableDataChanged();
            if (!l.isEmpty()) {
                t.setRowSelectionInterval(0, 0);
            }
            none.setText(l.isEmpty() ? "Chưa có mẫu nào. Chuột phải vào một API, chọn \"Đánh dấu {id}...\" để bôi phần thay đổi."
                    : "Tách lại thì mỗi đường dẫn có dòng riêng như trước, vì mọi lượt gọi đều được giữ. Chỗ JCrawl tự thấy đủ bằng chứng thì vẫn là một API.");
            enable.run();
        });
        t.getSelectionModel().addListSelectionListener(e -> enable.run());
        Ui.onDoubleClick(t, () -> {
            if (edit.isEnabled()) {
                edit.doClick();
            }
        });
        f.left(edit, apart);
        JButton close = f.closeButton("Đóng");
        f.right(close);
        enable.run();
        f.show();
        load[0].run();
    }

    private static final class Lines extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private static final String[] COLS = {"Mẫu", "Đang gộp", "Áp dụng cho"};
        transient List<Marking.Line> lines = List.of();

        Marking.Line at(int r) {
            return r >= 0 && r < lines.size() ? lines.get(r) : null;
        }

        @Override
        public int getRowCount() {
            return lines.size();
        }

        @Override
        public int getColumnCount() {
            return COLS.length;
        }

        @Override
        public String getColumnName(int c) {
            return COLS[c];
        }

        @Override
        public Object getValueAt(int r, int c) {
            Marking.Line l = lines.get(r);
            if (c == 0) {
                return l.template();
            }
            if (c == 2) {
                return "*".equals(l.host()) ? "Mọi host, mọi method" : l.host().substring(l.host().indexOf("://") + 3) + ", mọi method";
            }
            if (l.example() == null && l.paths() == 0) {
                return l.apart() == 0 ? "" : "Để riêng " + l.apart() + " giá trị";
            }
            return l.paths() == 0 ? "Để riêng " + l.apart() + " giá trị"
                    : l.paths() + " đường dẫn" + (l.itself() > 0 ? ", " + l.itself() + " tự vào sau" : "") + (l.odd().isEmpty() ? "" : ", " + l.odd().size() + " trả về khác");
        }
    }

    private static final class LineCell implements TableCellRenderer, ThemedTree.ExtensionRenderer {
        private final MarkField.Line line;

        LineCell(MarkField.Line line) {
            this.line = line;
        }

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focused, int r, int c) {
            String s = String.valueOf(v);
            line.template(s.startsWith("/") ? s : "/" + s).selected(sel).setToolTipText(s);
            line.setOpaque(true);
            MarkDialog.paint(line, t, sel, r);
            return line;
        }
    }

    // ------------------------------------------------------------------ why
    /** V_11.6: why this API is a new API or a capture of another one, with the fix at hand. */
    static void why(MainPanel ui, ApiGroup g) {
        ui.background("why-same", () -> ui.engine.explainSameApi(g), text -> {
            DialogFrame f = new DialogFrame(ui, "Vì sao là API mới hoặc trùng", Text.apiLabel(g.gid()), 640);
            f.add(WrappedText.body(text, 580));
            f.left(Ui.secondaryBtn("Gộp lại theo Excel", null, () -> f.work("Đang gộp...", ui.engine::regroup, n -> {
                f.close();
                ui.tick(true);
                ui.flash(n > 0 ? "Đã gộp " + n + " API theo dòng Excel và mẫu" : "Không có API nào cần gộp");
            })));
            JButton mark = Ui.solidPrimary("Đánh dấu {id}...", null, () -> {
                f.close();
                MarkDialog.open(ui, List.of(g));
            });
            f.right(f.closeButton("Đóng"), mark);
            f.show();
        });
    }

    // ------------------------------------------------------------------ an old workspace
    /** What the new way of comparing changes in this workspace, before it is used. {@code then} runs afterwards, may be null. */
    static void upgrade(MainPanel ui, Runnable then) {
        DialogFrame f = new DialogFrame(ui, "Nhận diện API theo cách mới", "Workspace " + ui.engine.workspaceName() + " tạo từ bản JCrawl cũ, đang so API theo cách cũ", 760);
        f.add(WrappedText.body("Cách mới nhìn cả đường dẫn lẫn trả lời: session, tên người, mã đều được nhận ra khi có bằng chứng, chỗ chưa chắc thì hỏi bạn. "
                + "Số API sẽ thay đổi như dưới đây. Mọi lượt gọi, ghi chú, lỗi đã đánh dấu đều được giữ.", 700));
        JPanel facts = new JPanel(new BorderLayout());
        facts.setOpaque(false);
        f.add(facts, Theme.SPACE_2);
        boolean disk = ui.engine.savedOnDisk();
        f.add(WrappedText.muted(disk ? "Trước khi đổi, JCrawl chép workspace này ra một bản \"trước khi đổi cách nhận diện\" nằm cạnh nó. Muốn quay lại thì mở bản đó."
                : "Workspace này chỉ nằm trong bộ nhớ nên không có bản dự phòng.", 700), 0);
        JButton go = Ui.solidPrimary("Đổi sang cách mới", null, () -> f.work("Đang chép dự phòng rồi gộp lại...", () -> {
            Supplier<Storage> copy = !disk ? null : () -> ui.workspaces.copyBeside(Path.of(ui.engine.workspaceLocation()), ui.engine.workspaceName(),
                    "trước khi đổi cách nhận diện", true);
            return ui.marking.upgrade(copy);
        }, n -> {
            f.close();
            ui.tick(true);
            ui.flash("Đã đổi sang cách nhận diện mới" + (n > 0 ? ", " + n + " dòng gộp vào API có sẵn" : ""));
            if (then != null) {
                then.run();
            }
        }));
        f.right(f.closeButton("Để sau"), go);
        f.show();
        f.look("Đang xem trước, chưa đổi gì...", () -> ui.engine.sameApi().preview(), p -> {
            JPanel l = new JPanel(new java.awt.GridLayout(0, 1));
            l.setOpaque(false);
            l.add(DialogFrame.count(t -> Icons.api(t.info.text()), "Số dòng API", p.before() + " thành " + p.after()));
            l.add(DialogFrame.count(t -> Icons.dup(t.dup.text()), "Dòng gộp vào API có sẵn", "" + p.folded()));
            l.add(DialogFrame.count(t -> Icons.branch(t.warning.text()), "Lần bắt tách ra thành API riêng", "" + p.apart().size()));
            l.add(DialogFrame.count(t -> Icons.info(t.accent.text()), "Chỗ chưa chắc, sẽ hỏi bạn sau", "" + p.asks()));
            facts.add(l, BorderLayout.NORTH);
            if (!p.into().isEmpty() || !p.apart().isEmpty()) {
                facts.add(details(p), BorderLayout.CENTER);
            }
            f.fit();
        });
    }

    private static Component details(SameApi.Preview p) {
        List<String[]> rows = new ArrayList<>();
        for (Map.Entry<ApiGroup, List<ApiGroup>> e : p.into().entrySet()) {
            for (ApiGroup g : e.getValue()) {
                rows.add(new String[] {Text.apiLabel(g.gid()) + "  " + g.method() + " " + g.path(), "Gộp vào " + Text.apiLabel(e.getKey().gid()) + "  " + e.getKey().path()});
            }
        }
        p.apart().forEach(g -> rows.add(new String[] {Text.apiLabel(g.gid()) + "  " + g.method() + " " + g.path(), "Tách thành API riêng"}));
        ThemedTable t = new ThemedTable(new AbstractTableModel() {
            private static final long serialVersionUID = 1L;

            @Override
            public int getRowCount() {
                return rows.size();
            }

            @Override
            public int getColumnCount() {
                return 2;
            }

            @Override
            public String getColumnName(int c) {
                return c == 0 ? "Dòng" : "Sẽ";
            }

            @Override
            public Object getValueAt(int r, int c) {
                return rows.get(r)[c];
            }
        });
        Ui.style(t);
        t.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        AuditRenderer r = new AuditRenderer(null, null, null, null);
        t.getColumnModel().getColumn(0).setCellRenderer(r);
        t.getColumnModel().getColumn(1).setCellRenderer(r);
        javax.swing.JScrollPane sp = MainPanel.scroll(t);
        sp.setPreferredSize(new Dimension(300, Theme.current().scaled(200)));
        JPanel out = new JPanel(new BorderLayout());
        out.setOpaque(false);
        out.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, 0, 0, 0));
        out.add(sp);
        return out;
    }

    // ------------------------------------------------------------------ the row above the tables
    /** One quiet row: "7 chỗ có thể là phần thay đổi". Never a dialog by itself. Hidden until there is something new after "Ẩn". */
    static final class Strip extends JPanel {
        private static final long serialVersionUID = 1L;
        private final transient MainPanel ui;
        private final JLabel text = new JLabel();
        private final JButton go;
        /** The questions that were there when it was hidden. */
        private java.util.Set<String> hidden = java.util.Set.of();
        private boolean hiddenOld;
        private String hiddenIn;

        Strip(MainPanel ui) {
            super(new BorderLayout(Theme.SPACE_2, 0));
            this.ui = ui;
            go = new BarButton("Xem và quyết định");
            go.addActionListener(Ui.safe(e -> {
                if (ui.engine.sameApi().old()) {
                    upgrade(ui, null);
                } else {
                    MarkDialog.questions(ui);
                }
            }));
            text.setIcon(Icons.themed(t -> Icons.info(t.dup.text())));
            add(text, BorderLayout.CENTER);
            add(Ui.flow(FlowLayout.RIGHT, go, hide("Hiện lại khi có thêm chỗ mới. Lúc nào cũng mở được từ Hộp việc", () -> {
                hidden = ui.engine.sameApi().askedAt();
                hiddenOld = ui.engine.sameApi().old();
                hiddenIn = ui.engine.workspaceLocation();
                refresh();
            })), BorderLayout.EAST);
            setBorder(BorderFactory.createEmptyBorder(1, Theme.SPACE_3, 1, Theme.SPACE_1));
            setVisible(false);
        }

        private static JButton hide(String tip, Runnable r) {
            BarButton b = new BarButton("Ẩn");
            b.addActionListener(Ui.safe(e -> r.run()));
            b.setToolTipText(tip);
            return b;
        }

        /** EDT, cheap: called with every tick. */
        void refresh() {
            SameApi s0 = ui.engine.sameApi();
            boolean old = s0.old(), same = java.util.Objects.equals(hiddenIn, ui.engine.workspaceLocation());
            java.util.Set<String> now = s0.askedAt();
            int n = now.size();
            boolean show = old ? !(same && hiddenOld) && !ui.engine.groups().isEmpty() : n > 0 && !(same && hidden.containsAll(now));
            if (show) {
                String s = old ? "Workspace này đang so API theo cách cũ. Cách mới nhận ra cả session, tên và mã trong đường dẫn."
                        : n + " chỗ trong đường dẫn có thể là phần thay đổi (session, tên, mã)";
                if (!s.equals(text.getText())) {
                    text.setText(s);
                    text.setToolTipText(s);
                    go.setText(old ? "Xem trước" : "Xem và quyết định");
                }
            }
            if (show != isVisible()) {
                setVisible(show);
                revalidate();
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Theme.Token t = Theme.current().dup;
            g.setColor(t.fill());
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(t.solidFill());
            g.fillRect(0, 0, 4, getHeight());
        }
    }
}
