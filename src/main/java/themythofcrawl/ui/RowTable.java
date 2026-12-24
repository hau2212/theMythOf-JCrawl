package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.List;

import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

/** A read-only table that remembers the object behind each row. */
final class RowTable {
    final DefaultTableModel model;
    final JTable table;
    final List<Object> payload = new ArrayList<>();

    RowTable(String... cols) {
        model = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        table = new JTable(model);
        table.setAutoCreateRowSorter(true);
    }

    void clear() {
        model.setRowCount(0);
        payload.clear();
    }

    /** All rows at once: one event for the table, not one per row. */
    void set(List<Object> of, List<Object[]> rows) {
        java.util.Vector<java.util.Vector<Object>> v = new java.util.Vector<>(rows.size());
        for (Object[] r : rows) {
            v.add(new java.util.Vector<>(java.util.Arrays.asList(r)));
        }
        payload.clear();
        payload.addAll(of);
        model.getDataVector().clear();
        model.getDataVector().addAll(v);
        model.fireTableDataChanged();
    }

    void add(Object p, Object... cells) {
        model.addRow(cells);
        payload.add(p);
    }

    List<Object> selectedAll() {
        List<Object> out = new ArrayList<>();
        for (int v : table.getSelectedRows()) {
            int m = table.convertRowIndexToModel(v);
            if (m < payload.size()) {
                out.add(payload.get(m));
            }
        }
        return out;
    }

    Object selected() {
        int v = table.getSelectedRow();
        if (v < 0) {
            return null;
        }
        int m = table.convertRowIndexToModel(v);
        return m < payload.size() ? payload.get(m) : null;
    }
}
