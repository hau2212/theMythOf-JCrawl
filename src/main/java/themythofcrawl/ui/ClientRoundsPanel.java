package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.table.AbstractTableModel;

import themythofcrawl.project.ClientRound;
import themythofcrawl.project.ProjectStore;

/**
 * V_11.6 "Vòng gửi khách hàng": one line per round (sent when, by whom, questions, answered, waiting to be accepted),
 * a watcher that notices when the client edited the shared file (OneDrive brings it back) and a way in for a file the
 * client mailed back (recognised by the round tag hidden in it).
 */
final class ClientRoundsPanel {
    static final int WATCH_MS = 60_000;

    final JPanel panel = new JPanel(new BorderLayout(0, 6));
    private final MainPanel ui;
    private final Model model = new Model();
    private final JTable table = new JTable(model);
    private final JLabel info = Ui.muted(" ");
    private final Map<String, String> seenSig = new LinkedHashMap<>();
    private final Map<String, Integer> seenWaiting = new LinkedHashMap<>();
    private volatile boolean busy;
    private javax.swing.Timer timer;

    ClientRoundsPanel(MainPanel ui) {
        this.ui = ui;
        Ui.widths(table, 60, 120, 90, 70, 80, 80, 330, 240);
        Ui.onDoubleClick(table, this::openSelected);
        JPanel bar = Ui.flow(FlowLayout.LEFT,
                Ui.accent("Gửi khách hàng (vòng mới)...", t -> Icons.send(t.accent.onSolid()), t -> t.accent, () -> {
                    ProjectDialogs.sendClient(ui);
                    reload();
                }),
                Ui.secondaryBtn("Nhập file khách gửi lại...", Icons::upload, this::importReturned),
                Ui.secondaryBtn("Nhận phản hồi của vòng đang chọn...", t -> Icons.check(t.success.text(), 12), this::openSelected),
                Ui.secondaryBtn("Hỏi lại (vòng mới)...", Icons::send, this::askAgain),
                Ui.secondaryBtn("Mở thư mục vòng", Icons::folder, this::openFolder),
                Ui.secondaryBtn("Làm mới", Icons::refresh, this::reload));
        panel.add(bar, BorderLayout.NORTH);
        panel.add(MainPanel.scroll(table), BorderLayout.CENTER);
        info.setBorder(javax.swing.BorderFactory.createEmptyBorder(2, 6, 2, 6));
        panel.add(info, BorderLayout.SOUTH);
        // drag a mailed-back .xlsx onto the board
        javax.swing.TransferHandler drop = new javax.swing.TransferHandler() {
            @Override
            public boolean canImport(TransferSupport sup) {
                return sup.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.javaFileListFlavor);
            }

            @Override
            public boolean importData(TransferSupport sup) {
                try {
                    @SuppressWarnings("unchecked")
                    List<java.io.File> fs = (List<java.io.File>) sup.getTransferable()
                            .getTransferData(java.awt.datatransfer.DataFlavor.javaFileListFlavor);
                    for (java.io.File f : fs) {
                        if (f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx")) {
                            importReturned(f.toPath());
                            return true;
                        }
                    }
                } catch (Exception ignored) {
                    // not a file
                }
                return false;
            }
        };
        panel.setTransferHandler(drop);
        table.setTransferHandler(drop);
        if (!java.awt.GraphicsEnvironment.isHeadless()) {
            timer = new javax.swing.Timer(WATCH_MS, e -> watch());
            timer.setRepeats(true);
            timer.start();
        }
    }

    // ------------------------------------------------------------------ board
    void reload() {
        if (!ui.project.ready() || busy) {
            return;
        }
        busy = true;
        ProjectStore store = ui.project.store();
        new SwingWorker<List<ClientRound.Status>, Void>() {
            @Override
            protected List<ClientRound.Status> doInBackground() {
                return statuses(store);
            }

            @Override
            protected void done() {
                busy = false;
                try {
                    List<ClientRound.Status> st = get();
                    model.set(st);
                    for (ClientRound.Status s : st) {
                        seenSig.put(s.name(), ClientRound.signature(s.dir()));
                        seenWaiting.put(s.name(), s.waiting());
                    }
                    int waiting = st.stream().mapToInt(ClientRound.Status::waiting).sum();
                    info.setText(st.isEmpty() ? "Chưa có vòng nào. Bấm \"Gửi khách hàng (vòng mới)\" để xuất file cho khách."
                            : st.size() + " vòng · " + (waiting == 0 ? "không có mục nào chờ nhận"
                            : waiting + " mục khách trả lời đang chờ bạn nhận (chọn vòng, bấm Nhận phản hồi)")
                            + " · JCrawl tự kiểm file khách mỗi phút.");
                } catch (Exception e) {
                    info.setText("Không đọc được các vòng: " + e.getMessage());
                }
            }
        }.execute();
    }

    static List<ClientRound.Status> statuses(ProjectStore store) {
        List<ClientRound.Status> out = new ArrayList<>();
        List<Path> rs = store.rounds();
        for (int i = rs.size() - 1; i >= 0; i--) {
            out.add(ClientRound.status(rs.get(i), store.config()));
        }
        return out;
    }

    /** Every minute: did the client change a round's file? Then count what is new and tell the user. */
    void watch() {
        if (!ui.project.ready() || busy) {
            return;
        }
        ProjectStore store = ui.project.store();
        List<Path> changed = new ArrayList<>();
        for (Path r : store.rounds()) {
            String sig = ClientRound.signature(r);
            String name = r.getFileName().toString();
            String old = seenSig.get(name);
            if (old == null) {
                seenSig.put(name, sig);
                continue;
            }
            if (!old.equals(sig)) {
                seenSig.put(name, sig);
                changed.add(r);
            }
        }
        if (changed.isEmpty()) {
            return;
        }
        busy = true;
        new SwingWorker<List<ClientRound.Status>, Void>() {
            @Override
            protected List<ClientRound.Status> doInBackground() {
                List<ClientRound.Status> out = new ArrayList<>();
                for (Path r : changed) {
                    out.add(ClientRound.status(r, store.config()));
                }
                return out;
            }

            @Override
            protected void done() {
                busy = false;
                try {
                    for (ClientRound.Status s : get()) {
                        int before = seenWaiting.getOrDefault(s.name(), 0);
                        seenWaiting.put(s.name(), s.waiting());
                        if (s.waiting() > before) {
                            ui.flash("Khách hàng đã sửa vòng " + s.number() + ": " + (s.waiting() - before)
                                    + " mục mới chờ nhận (Excel -> Hỏi đáp & Khách hàng -> Vòng gửi khách hàng)");
                            ui.engine.log("Khách hàng đã sửa " + s.name() + " (" + s.latestFile() + "): " + s.waiting() + " mục chờ nhận", null);
                        }
                    }
                } catch (Exception ignored) {
                    // next minute
                }
                reload();
            }
        }.execute();
    }

    ClientRound.Status selected() {
        int v = table.getSelectedRow();
        if (v < 0 && model.rows.size() == 1) {
            v = 0;
        }
        return v < 0 || v >= model.rows.size() ? null : model.rows.get(table.convertRowIndexToModel(v));
    }

    private void openSelected() {
        ClientRound.Status s = selected();
        ProjectDialogs.importClient(ui, s == null ? null : s.dir(), null);
        reload();
    }

    private void openFolder() {
        ClientRound.Status s = selected();
        Path p = s != null ? s.dir() : ui.project.store().reportsDir("khach-hang");
        ProjectTab.open(p);
    }

    private void askAgain() {
        ui.info("Hỏi lại: tạo một vòng mới. Những câu chưa rõ hãy chuyển về trạng thái \"Mới\" (hoặc thêm câu hỏi tiếp trong Q&A),"
                + " rồi bấm \"Gửi khách hàng\": vòng mới chứa đủ lịch sử trả lời trước. Câu đã nhận vẫn được giữ.");
        ProjectDialogs.sendClient(ui);
        reload();
    }

    /** "Nhập file khách gửi lại...": the file the client mailed back. */
    void importReturned() {
        if (!ui.project.ready()) {
            ui.flash("Chưa mở dự án");
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Excel (.xlsx)", "xlsx"));
        if (fc.showOpenDialog(Ui.ownerWindow(ui.root())) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        importReturned(fc.getSelectedFile().toPath());
    }

    void importReturned(Path file) {
        ProjectStore store = ui.project.store();
        Path round = ClientRound.findRound(store, file);
        if (round == null) {
            List<Path> rs = store.rounds();
            if (rs.isEmpty()) {
                ui.info("Chưa có vòng gửi khách nào trong dự án này.");
                return;
            }
            Object[] names = rs.stream().map(p -> p.getFileName().toString()).toArray();
            Object pick = javax.swing.JOptionPane.showInputDialog(ui.root(),
                    "Không thấy mã vòng trong file (khách lưu bằng ứng dụng khác?). File này trả lời vòng nào?", "Nhập file khách gửi lại",
                    javax.swing.JOptionPane.QUESTION_MESSAGE, null, names, names[names.length - 1]);
            if (pick == null) {
                return;
            }
            round = rs.get(java.util.Arrays.asList(names).indexOf(pick));
        }
        try {
            Path kept = ClientRound.keepReturned(round, file);
            ui.engine.log("Nhận file khách gửi lại cho " + round.getFileName() + ": " + kept, null);
            Path r = round;
            SwingUtilities.invokeLater(() -> {
                ProjectDialogs.importClient(ui, r, kept);
                reload();
            });
        } catch (Exception e) {
            ui.info("Không chép được file: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ table
    static final class Model extends AbstractTableModel {
        private static final String[] COLS = {"Vòng", "Ngày gửi", "Người gửi", "Số câu", "Đã trả lời", "Chờ nhận", "Trạng thái", "File mới nhất"};
        final List<ClientRound.Status> rows = new ArrayList<>();

        void set(List<ClientRound.Status> r) {
            rows.clear();
            rows.addAll(r);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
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
            ClientRound.Status s = rows.get(r);
            return switch (c) {
                case 0 -> s.number() > 0 ? String.valueOf(s.number()) : s.name();
                case 1 -> ProjectStore.time(s.sentAt());
                case 2 -> s.by();
                case 3 -> s.questions();
                case 4 -> s.answered();
                case 5 -> s.waiting();
                case 6 -> s.state();
                default -> s.latestFile();
            };
        }
    }
}
