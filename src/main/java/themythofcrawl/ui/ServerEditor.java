package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.table.AbstractTableModel;

import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.server.NameStyle;
import themythofcrawl.server.Reconcile;
import themythofcrawl.server.ServerItem;
import themythofcrawl.ui.theme.Theme;

/**
 * V_13.9: changes NAME / NOTE / OWNER of items on the tracking server from JCrawl. Every write is confirmed first
 * (old -> new, with a warning on items of somebody else), re-checked on the server just before it is written, logged,
 * and can be undone. Only these three fields; never anything else (see TrackingClient.WRITABLE).
 */
final class ServerEditor {
    static final Map<String, String> FIELD_LABEL = Map.of("name", "Tên (NAME)", "note", "Ghi chú (NOTE)", "owner", "Người phụ trách (OWNER)");

    private ServerEditor() {
    }

    // ------------------------------------------------------------------ helpers
    /** The JCrawl API linked to this server item, or null. */
    static ApiGroup linked(MainPanel ui, ServerItem i) {
        Reconcile.Result r = ui.tracking.result();
        Reconcile.Link l = r == null ? null : r.linkOf(i);
        return l == null ? null : ui.engine.group(l.gid());
    }

    /** The name a style gives this item from its JCrawl branch; "" when JCrawl has no API for it. */
    static String suggest(MainPanel ui, ServerItem i, NameStyle st) {
        ApiGroup g = linked(ui, i);
        if (g == null) {
            return "";
        }
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("method", i.method());
        vars.put("stt", g.target() != null ? g.target().sttText() : "");
        vars.put("account", Text.nz(ui.engine.workspaceName()));
        return st.apply(g.branch(), vars);
    }

    /** True when the item was pushed by / belongs to somebody else (the write asks with a warning). */
    static boolean othersItem(MainPanel ui, ServerItem i) {
        String me = ui.tracking.config().myServerUser();
        if (Text.blank(me)) {
            return false;
        }
        boolean userOther = !Text.blank(i.user()) && !i.user().equalsIgnoreCase(me);
        boolean ownerOther = !Text.blank(i.owner()) && !i.owner().equalsIgnoreCase(me);
        return userOther || ownerOther;
    }

    static String who(ServerItem i) {
        return "người đẩy: " + (Text.blank(i.user()) ? "?" : i.user()) + (Text.blank(i.owner()) ? "" : " · phụ trách: " + i.owner());
    }

    // ------------------------------------------------------------------ one field of one item
    static void editField(MainPanel ui, ServerItem i, String field) {
        if (i == null) {
            ui.flash("Chọn 1 dòng trong bảng server trước.");
            return;
        }
        String at = ui.tracking.place();                     // V_16.13 (V3): the round these lines are from
        String cur = TrackingService.field(i, field);
        JTextField value = new JTextField(cur, 50);
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.add(Ui.muted(i.method() + " " + i.pathWithQuery() + "   (" + who(i) + ")"), BorderLayout.NORTH);
        p.add(value, BorderLayout.CENTER);
        if ("name".equals(field)) {
            List<NameStyle> styles = ui.tracking.nameStyles();
            JComboBox<String> box = new JComboBox<>();
            box.addItem("Giữ / tự gõ");
            for (NameStyle s : styles) {
                box.addItem("Theo nhánh JCrawl: " + s.label());
            }
            box.addActionListener(Ui.safe(e -> {
                int k = box.getSelectedIndex();
                if (k > 0) {
                    String sug = suggest(ui, i, styles.get(k - 1));
                    if (sug.isEmpty()) {
                        Ui.hint(box, "JCrawl chưa có API khớp với item này");
                    } else {
                        value.setText(sug);
                    }
                }
            }));
            String def = ui.tracking.defaultNameStyle();
            for (int k = 0; k < styles.size(); k++) {
                if (styles.get(k).id().equals(def) && cur.isBlank()) {
                    box.setSelectedIndex(k + 1);
                }
            }
            p.add(Ui.flow(FlowLayout.LEFT, Ui.muted("Lấy tên:"), box), BorderLayout.SOUTH);
        }
        int r = Ask.showConfirmDialog(Ui.ownerWindow(ui.root()), p, "Sửa " + FIELD_LABEL.get(field) + " trên server",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (r != JOptionPane.OK_OPTION) {
            return;
        }
        String next = value.getText().trim();
        if (next.equals(cur)) {
            ui.flash("Không đổi gì.");
            return;
        }
        if (!confirm(ui, List.of(i), field, List.of(cur), List.of(next))) {
            return;
        }
        ui.tracking.write(at, i, Map.of(field, next), null, err -> ui.flash(err == null
                ? "Đã đổi " + FIELD_LABEL.get(field) + " trên server: " + Text.shortPath(i.pathWithQuery(), 50)
                : "Không đổi được: " + err));
    }

    /** "Hỏi trước": shows every change old -> new; items of somebody else get a warning. */
    static boolean confirm(MainPanel ui, List<ServerItem> items, String field, List<String> olds, List<String> news) {
        StringBuilder sb = new StringBuilder();
        int others = 0;
        for (int k = 0; k < items.size() && k < 12; k++) {
            ServerItem i = items.get(k);
            boolean o = othersItem(ui, i);
            others += o ? 1 : 0;
            sb.append(o ? "[CỦA NGƯỜI KHÁC] " : "").append(i.method()).append(' ').append(Text.shortPath(i.pathWithQuery(), 60))
                    .append("\n    \"").append(olds.get(k)).append("\"\n -> \"").append(news.get(k)).append("\"\n");
        }
        for (int k = 12; k < items.size(); k++) {
            others += othersItem(ui, items.get(k)) ? 1 : 0;
        }
        if (items.size() > 12) {
            sb.append("... và ").append(items.size() - 12).append(" item khác\n");
        }
        String head = "Ghi " + FIELD_LABEL.get(field) + " lên server round " + ui.tracking.config().round() + " cho " + items.size()
                + " item?\n" + (others > 0 ? "CẢNH BÁO: " + others + " item là của người khác.\n" : "") + "\n";
        JTextArea t = new JTextArea(head + sb, Math.min(24, 4 + items.size() * 3), 70);
        t.setEditable(false);
        t.setLineWrap(true);
        return Ask.showConfirmDialog(Ui.ownerWindow(ui.root()), new JScrollPane(t), "Xác nhận ghi lên server",
                JOptionPane.OK_CANCEL_OPTION, others > 0 ? JOptionPane.WARNING_MESSAGE : JOptionPane.QUESTION_MESSAGE)
                == JOptionPane.OK_OPTION;
    }

    // ------------------------------------------------------------------ many names at once
    static void nameMany(MainPanel ui, List<ServerItem> items) {
        if (items == null || items.isEmpty()) {
            ui.flash("Chọn các dòng trong bảng server trước (hoặc lọc rồi chọn hết).");
            return;
        }
        String at = ui.tracking.place();
        List<NameStyle> styles = ui.tracking.nameStyles();
        JComboBox<String> box = new JComboBox<>();
        for (NameStyle s : styles) {
            box.addItem(s.label());
        }
        box.setSelectedIndex(Math.max(0, indexOf(styles, ui.tracking.defaultNameStyle())));
        int n = items.size();
        boolean[] pick = new boolean[n];
        String[] next = new String[n];
        Runnable fill = () -> {
            NameStyle st = styles.get(Math.max(0, box.getSelectedIndex()));
            for (int k = 0; k < n; k++) {
                ServerItem i = items.get(k);
                next[k] = suggest(ui, i, st);
                // default: empty names and my own items; never somebody else's named item; never "no suggestion"
                pick[k] = !next[k].isEmpty() && !NameStyle.sameName(next[k], i.name())
                        && (i.nameEmpty() || !othersItem(ui, i));
            }
        };
        fill.run();
        AbstractTableModel model = new AbstractTableModel() {
            final String[] cols = {"Ghi", "Method + Path", "Người đẩy / phụ trách", "Tên hiện tại", "Tên mới (sửa được)", "Ghi chú"};

            @Override
            public int getRowCount() {
                return n;
            }

            @Override
            public int getColumnCount() {
                return cols.length;
            }

            @Override
            public String getColumnName(int c) {
                return cols[c];
            }

            @Override
            public Class<?> getColumnClass(int c) {
                return c == 0 ? Boolean.class : String.class;
            }

            @Override
            public boolean isCellEditable(int r, int c) {
                return c == 0 || c == 4;
            }

            @Override
            public void setValueAt(Object v, int r, int c) {
                if (c == 0) {
                    pick[r] = Boolean.TRUE.equals(v);
                } else if (c == 4) {
                    next[r] = String.valueOf(v).trim();
                    pick[r] = !next[r].isEmpty();
                }
            }

            @Override
            public Object getValueAt(int r, int c) {
                ServerItem i = items.get(r);
                return switch (c) {
                    case 0 -> pick[r];
                    case 1 -> i.method() + " " + i.pathWithQuery();
                    case 2 -> who(i);
                    case 3 -> i.name();
                    case 4 -> next[r];
                    default -> next[r].isEmpty() ? "JCrawl chưa có API khớp"
                            : NameStyle.sameName(next[r], i.name()) ? "đã khớp"
                            : othersItem(ui, i) && !i.nameEmpty() ? "của người khác: không tích sẵn" : "";
                };
            }
        };
        JTable table = new JTable(model);
        Ui.widths(table, 40, 320, 200, 300, 380, 200);
        box.addActionListener(Ui.safe(e -> {
            fill.run();
            model.fireTableDataChanged();
        }));
        JPanel body = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        body.add(Ui.flow(FlowLayout.LEFT, Ui.muted("Kiểu tên:"), box,
                Ui.secondaryBtn("Quản lý kiểu tên...", null, () -> {
                    manageStyles(ui);
                    List<NameStyle> fresh = ui.tracking.nameStyles();
                    styles.clear();
                    styles.addAll(fresh);
                    box.removeAllItems();
                    for (NameStyle s : styles) {
                        box.addItem(s.label());
                    }
                    box.setSelectedIndex(Math.max(0, indexOf(styles, ui.tracking.defaultNameStyle())));
                }),
                Ui.secondaryBtn("Đặt làm mặc định", null, () -> {
                    ui.tracking.setDefaultNameStyle(styles.get(Math.max(0, box.getSelectedIndex())).id());
                    ui.flash("Kiểu tên mặc định: " + box.getSelectedItem());
                })), BorderLayout.NORTH);
        body.add(new JScrollPane(table), BorderLayout.CENTER);
        JDialog[] ref = new JDialog[1];
        body.add(Ui.flow(FlowLayout.RIGHT, Ui.secondaryBtn("Hủy", null, () -> ref[0].dispose()),
                Ui.accent("Ghi lên server...", t -> Icons.send(t.accent.onSolid(), 13), t -> t.accent, () -> {
                    if (table.isEditing()) {
                        table.getCellEditor().stopCellEditing();
                    }
                    List<ServerItem> chosen = new ArrayList<>();
                    List<String> olds = new ArrayList<>();
                    List<String> news = new ArrayList<>();
                    for (int k = 0; k < n; k++) {
                        if (pick[k] && !next[k].isEmpty() && !next[k].equals(items.get(k).name())) {
                            chosen.add(items.get(k));
                            olds.add(items.get(k).name());
                            news.add(next[k]);
                        }
                    }
                    if (chosen.isEmpty()) {
                        Ui.hint(table, "Không có dòng nào cần ghi");
                        return;
                    }
                    if (!confirm(ui, chosen, "name", olds, news)) {
                        return;
                    }
                    ref[0].dispose();
                    writeAll(ui, at, chosen, news, ServerEditor::told);
                })), BorderLayout.SOUTH);
        ref[0] = ProjectDialogs.dialog(ui, "Đặt tên trên server theo nhánh JCrawl",
                n + " item · round " + ui.tracking.config().round() + " · mặc định: item trống tên và item của bạn", body, 1220, 620);
        ref[0].setVisible(true);
    }

    private static int indexOf(List<NameStyle> styles, String id) {
        for (int k = 0; k < styles.size(); k++) {
            if (styles.get(k).id().equals(id)) {
                return k;
            }
        }
        return 0;
    }

    /** How a batch ended; {@code left} lines were not tried because the round changed. */
    record Batch(int total, int done, int left, List<String> errors) {
    }

    private static void told(MainPanel ui, Batch b) {
        if (b.left() > 0) {
            ui.info("Đã dừng: round đổi trong lúc đang ghi.\nĐã ghi " + b.done() + " / " + b.total() + " dòng, còn " + b.left()
                    + " dòng chưa ghi. Muốn ghi tiếp thì chọn lại round cũ rồi mở lại bảng này.");
        } else {
            ui.flash("Đặt tên xong: " + b.done() + " / " + b.total() + (b.errors().isEmpty() ? "" : " · lỗi " + b.errors().size()));
        }
        if (!b.errors().isEmpty()) {
            ui.info("Không đổi được " + b.errors().size() + " dòng:\n"
                    + String.join("\n", b.errors().subList(0, Math.min(20, b.errors().size()))));
        }
    }

    /**
     * One after another on the tracking thread, a short pause between writes; a summary at the end. V_16.13 (V3): stops as
     * soon as another round is open, the rest never goes there.
     */
    static void writeAll(MainPanel ui, String at, List<ServerItem> items, List<String> names,
                         java.util.function.BiConsumer<MainPanel, Batch> end) {
        int total = items.size();
        int[] ok = {0};
        List<String> errors = new ArrayList<>();
        Runnable[] step = new Runnable[1];
        int[] k = {0};
        step[0] = () -> {
            boolean moved = !at.equals(ui.tracking.place());
            if (k[0] >= total || moved) {
                end.accept(ui, new Batch(total, ok[0], total - k[0], List.copyOf(errors)));
                return;
            }
            int idx = k[0]++;
            ServerItem i = items.get(idx);
            ui.flash("Đang ghi tên " + (idx + 1) + " / " + total + "...");
            ui.tracking.write(at, i, Map.of("name", names.get(idx)), null, err -> {
                if (err == null) {
                    ok[0]++;
                } else if (err.startsWith(TrackingService.MOVED)) {
                    k[0]--;                                  // not written: it is one of those left
                } else {
                    errors.add(i.method() + " " + Text.shortPath(i.pathWithQuery(), 60) + ": " + err);
                }
                javax.swing.Timer t = new javax.swing.Timer(150, e -> step[0].run());
                t.setRepeats(false);
                t.start();
            });
        };
        step[0].run();
    }

    // ------------------------------------------------------------------ undo
    static void undoLast(MainPanel ui) {
        List<TrackingService.Undo> us = ui.tracking.undos();
        if (us.isEmpty()) {
            ui.flash("Chưa có lần sửa nào để hoàn tác.");
            return;
        }
        TrackingService.Undo u = us.get(0);
        if (!u.place().equals(ui.tracking.place())) {
            ui.info("Lần sửa cuối là ở round " + u.round() + ", còn đang mở round " + ui.tracking.config().round()
                    + ".\nChọn lại round " + u.round() + " rồi hoàn tác.");
            return;
        }
        List<String> olds = new ArrayList<>();
        List<String> news = new ArrayList<>();
        for (Map.Entry<String, String> e : u.before().entrySet()) {
            olds.add(TrackingService.field(u.item(), e.getKey()));
            news.add(e.getValue());
        }
        String field = u.before().keySet().iterator().next();
        if (!confirm(ui, List.of(u.item()), field, olds.subList(0, 1), news.subList(0, 1))) {
            return;
        }
        ui.tracking.write(u.place(), u.item(), u.before(), u, err -> ui.flash(err == null ? "Đã hoàn tác trên server." : "Không hoàn tác được: " + err));
    }

    // ------------------------------------------------------------------ name styles
    static void manageStyles(MainPanel ui) {
        List<NameStyle> all = new ArrayList<>(ui.tracking.nameStyles());
        String sample = "Toppage > Knowledge Base > button \"Copy to bid\"";
        JTextField label = new JTextField("Kiểu của tôi", 24);
        JTextField sep = new JTextField(" > ", 6);
        JTextField rootFrom = new JTextField("Toppage", 12);
        JTextField rootTo = new JTextField("Home Page", 12);
        JTextField last = new JTextField("0", 4);
        JTextArea repl = new JTextArea("button => Click button\n", 4, 30);
        JTextField prefix = new JTextField("", 14);
        JTextField suffix = new JTextField("", 14);
        JTextField max = new JTextField("0", 5);
        JLabel preview = Ui.bold(" ");
        Runnable[] build = new Runnable[1];
        NameStyle[] cur = new NameStyle[1];
        build[0] = () -> {
            List<String[]> rs = new ArrayList<>();
            for (String line : repl.getText().split("\n")) {
                int at = line.indexOf("=>");
                if (at > 0) {
                    rs.add(new String[] {line.substring(0, at).trim(), line.substring(at + 2).trim()});
                }
            }
            cur[0] = new NameStyle("custom-" + Math.abs(label.getText().trim().hashCode()), label.getText(), sep.getText(),
                    rootFrom.getText(), rootTo.getText(), num(last), rs, prefix.getText(), suffix.getText(), num(max));
            preview.setText("Ví dụ: " + cur[0].apply(sample, Map.of("method", "GET", "stt", "17", "account", "staff")));
        };
        javax.swing.event.DocumentListener dl = new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                build[0].run();
            }

            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                build[0].run();
            }

            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                build[0].run();
            }
        };
        for (javax.swing.text.JTextComponent c : new javax.swing.text.JTextComponent[] {label, sep, rootFrom, rootTo, last, repl, prefix, suffix, max}) {
            c.getDocument().addDocumentListener(dl);
        }
        build[0].run();
        JPanel f = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(3, 3, 3, 8);
        g.anchor = GridBagConstraints.WEST;
        Object[][] rows = {{"Tên kiểu", label}, {"Dấu nối giữa các cấp", sep}, {"Đổi cấp gốc từ", rootFrom},
            {"... thành (trống = bỏ cấp gốc)", rootTo}, {"Chỉ giữ N cấp cuối (0 = tất cả)", last},
            {"Đổi chữ (mỗi dòng: từ => đến)", new JScrollPane(repl)}, {"Chữ phía trước ({method} {stt} {account} {leaf})", prefix},
            {"Chữ phía sau", suffix}, {"Dài tối đa (0 = không giới hạn)", max}};
        for (int k = 0; k < rows.length; k++) {
            g.gridx = 0;
            g.gridy = k;
            f.add(Ui.muted((String) rows[k][0]), g);
            g.gridx = 1;
            f.add((java.awt.Component) rows[k][1], g);
        }
        g.gridx = 0;
        g.gridy = rows.length;
        g.gridwidth = 2;
        f.add(preview, g);
        StringBuilder list = new StringBuilder("Đang có: ");
        for (NameStyle s : all) {
            list.append(s.label()).append(" · ");
        }
        JPanel p = new JPanel(new BorderLayout(0, 8));
        JTextArea have = new JTextArea(list.toString(), 2, 60);
        have.setLineWrap(true);
        have.setEditable(false);
        p.add(have, BorderLayout.NORTH);
        p.add(f, BorderLayout.CENTER);
        int r = Ask.showConfirmDialog(Ui.ownerWindow(ui.root()), p, "Thêm kiểu tên", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE);
        if (r == JOptionPane.OK_OPTION && cur[0] != null && !Text.blank(label.getText())) {
            all.removeIf(s -> s.id().equals(cur[0].id()));
            all.add(cur[0]);
            ui.tracking.saveNameStyles(all);
            ui.flash("Đã thêm kiểu tên: " + cur[0].label());
        }
    }

    private static int num(JTextField f) {
        try {
            return Integer.parseInt(f.getText().trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
