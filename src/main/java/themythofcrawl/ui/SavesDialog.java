package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.ListSelectionModel;

import themythofcrawl.excel.TargetList;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.RowEdits;
import themythofcrawl.project.Saved;
import themythofcrawl.project.SheetHub;
import themythofcrawl.project.SyncRecord;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17 "Bản lưu của dự án": the copies JCrawl keeps by itself at the left, what people wrote then and what is there now at the
 * right; the ticked lines are taken back, and that can be undone.
 */
final class SavesDialog {
    private record Read(List<Saved.Diff> diffs, ProjectData d) {
    }

    final DialogFrame frame;
    final CarryDialogs.Rows saves = new CarryDialogs.Rows(List.of("Lưu lúc", "Loại"), List.of());
    final ThemedTable list = new ThemedTable(saves);
    final TickTable<String> what;
    final JButton back = Ui.solidPrimary("Lấy lại", t -> Icons.undo(t.accent.onSolid(), 14), this::takeBack);
    private final MainPanel ui;
    private final ProjectStore store;
    private List<ProjectStore.Snapshot> all = List.of();
    private Map<String, Saved.Diff> shown = Map.of();
    /** Only the answer to the last question counts: the user goes on while a file is still being read. */
    private int asked;

    static void open(MainPanel ui) {
        if (ui.project.ready()) {
            new SavesDialog(ui).show();
        } else {
            ui.info("Chưa có dự án nên chưa có bản lưu nào.");
        }
    }

    SavesDialog(MainPanel ui) {
        this.ui = ui;
        store = ui.project.store();
        frame = new DialogFrame(ui, "Bản lưu của dự án", "JCrawl tự lưu mỗi giờ (giữ 7 ngày) và mỗi ngày (giữ 30 ngày). Chọn một bản để xem khác gì so với bây giờ.", 1000);
        what = new TickTable<>("Khác so với bây giờ", new String[] {"Loại", "Của", "Trong bản lưu", "Bây giờ"}, new int[] {104, 250, 190, 190}, this::said);
        CarryDialogs.style(list, 130, 86);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.getAccessibleContext().setAccessibleName("Các bản lưu");
        list.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                look();
            }
        });
        var left = MainPanel.scroll(list);
        left.setPreferredSize(new Dimension(Theme.current().scaled(234), 10));
        var right = MainPanel.scroll(what.table);
        JPanel both = new JPanel(new BorderLayout(Theme.SPACE_3, 0));
        both.setOpaque(false);
        both.add(left, BorderLayout.WEST);
        both.add(right, BorderLayout.CENTER);
        both.setPreferredSize(new Dimension(10, Theme.current().scaled(380)));
        frame.fill(both, 0);
        frame.left(Ui.button("Lưu ngay", Icons::save, "Lưu một bản của dự án lúc này", this::saveNow),
                Ui.button("Mở thư mục", Icons::folder, "Thư mục chứa các bản lưu", () -> Ui.open(ui, store.folder("sao-luu"))),
                Ui.button("Google Sheet bị hỏng...", t -> Icons.excel(t.fg, 13), "Dựng lại hoặc dọn Google Sheet của nhóm", () -> SheetRepair.open(ui)));
        frame.right(frame.closeButton("Đóng"), back);
    }

    void show() {
        said();
        frame.show();
        read();
    }

    /** The files there are; the newest is looked at first. */
    void read() {
        ui.background("saves", store::snapshots, l -> {
            int at = Math.max(0, list.getSelectedRow());
            all = l;
            saves.set(l.stream().map(s -> List.<Object>of(CarryDialogs.when(s.at()), s.kind())).toList());
            if (l.isEmpty()) {
                frame.say("Chưa có bản lưu nào. JCrawl tự lưu mỗi giờ khi dự án đang mở, hoặc bấm Lưu ngay.", null);
            } else {
                list.getSelectionModel().setSelectionInterval(Math.min(at, l.size() - 1), Math.min(at, l.size() - 1));
            }
        });
    }

    private void look() {
        int r = list.getSelectedRow(), my = ++asked;
        what.tick(List.of());
        what.show(List.of());
        shown = Map.of();
        if (r < 0 || r >= all.size()) {
            said();
            return;
        }
        ProjectStore.Snapshot s = all.get(r);
        frame.say("Đang đọc bản lưu lúc " + CarryDialogs.when(s.at()) + "...", null);
        ui.background("save-read", () -> {
            try {
                return new Read(Saved.differences(ProjectStore.readSnapshot(s.file()), store.records()), ui.project.data());
            } catch (java.io.IOException e) {
                return null;                                 // said below, on this dialog
            }
        }, x -> {
            if (my != asked) {
                return;
            }
            if (x == null) {
                frame.wrong("Không đọc được bản lưu này, file có thể đã hỏng. Chọn bản khác.");
                return;
            }
            fill(x);
        });
    }

    private void fill(Read x) {
        Map<String, Saved.Diff> m = new LinkedHashMap<>();
        List<TickTable.Row<String>> rows = new ArrayList<>();
        for (Saved.Diff d : x.diffs()) {
            SyncRecord w = d.was();
            m.put(w.id(), d);
            boolean project = w.type().equals(SyncRecord.PROJECT);
            String now = project && d.is() != null ? "Khác ở " + String.join(", ", Saved.settings(w, d.is())) : d.is() == null ? "Không còn" : Saved.says(d.is());
            boolean can = !project || ui.project.canManage();
            rows.add(new TickTable.Row<>(w.id(), can, List.of(TickTable.Cell.of(Saved.kind(w.type())), TickTable.Cell.of(Saved.about(w.id(), w.account(), x.d())),
                    TickTable.Cell.of(Saved.says(w)), can ? d.lost() ? TickTable.Cell.in(now, t -> t.danger) : TickTable.Cell.of(now)
                            : TickTable.Cell.in("Chỉ PIC và PIC phụ đổi được", t -> t.neutral)), d.lost() ? t -> t.danger : null));
        }
        shown = m;
        what.show(rows);
        what.tick(rows.stream().filter(r -> r.can() && m.get(r.key()).lost()).map(TickTable.Row::key).toList());
        long lost = m.values().stream().filter(Saved.Diff::lost).count();
        frame.say(m.isEmpty() ? "Bản này không khác gì so với bây giờ."
                : m.size() + " chỗ khác" + (lost > 0 ? ", trong đó " + lost + " chỗ bây giờ không còn, đã chọn sẵn" : "") + ". Chọn dòng muốn lấy lại.", null);
    }

    private void said() {
        int n = what == null ? 0 : what.ticked().size();
        back.setText(n == 0 ? "Lấy lại" : "Lấy lại " + n + " chỗ");
        back.setEnabled(n > 0);
    }

    private void saveNow() {
        frame.work("Đang lưu...", () -> store.snapshot(true), x -> {
            ui.flash("Đã lưu một bản của dự án");
            read();
        });
    }

    private void takeBack() {
        List<SyncRecord> now = new ArrayList<>();
        SyncRecord project = null;
        for (String id : what.ticked()) {
            Saved.Diff d = shown.get(id);
            if (d == null) {
                continue;
            }
            SyncRecord w = d.was();
            if (w.type().equals(SyncRecord.PROJECT)) {
                project = w;
            } else {
                now.add(new SyncRecord(w.id(), w.type(), w.owner(), w.account(), w.data(), System.currentTimeMillis(), ui.project.me(), w.deleted(), 0L));
            }
        }
        int n = now.size() + (project == null ? 0 : 1);
        if (n == 0) {
            return;
        }
        put(ui, now, project, "Đã lấy lại " + n + " chỗ từ bản lưu");
        frame.close();
    }

    /** Written, shown, sent to the team, and one click takes all of it back. */
    static void put(MainPanel ui, List<SyncRecord> now, SyncRecord project, String said) {
        ProjectService ps = ui.project;
        ProjectStore store = ps.store();
        RowEdits.Step step = now.isEmpty() ? null : ps.edit(now, said);
        Map<String, Object> before = project == null ? null : new LinkedHashMap<>(ps.config().toMap(true));
        if (project != null) {
            settings(ui, project.data(), said);
        }
        ui.toastPane.showUndoToast(said, "Hoàn tác", () -> {
            if (!ps.ready() || ps.store() != store) {
                ui.flash("Dự án này không còn mở nên không hoàn tác được");
                return;
            }
            int left = step == null ? 0 : ps.undo(step);
            if (before != null) {
                settings(ui, before, "Hoàn tác: " + said);
            }
            ui.flash(left == 0 ? "Đã hoàn tác" : "Đã hoàn tác, trừ " + left + " chỗ người khác đã sửa sau bạn");
        });
    }

    /** The settings of the project as they were: used from now on here, and by the others from the next time they are in step. */
    private static void settings(MainPanel ui, Map<String, Object> m, String said) {
        ProjectConfig c = ui.project.config();
        String list = c.targetsJson;
        c.applyShared(new LinkedHashMap<>(m));
        ui.project.saveConfig(said);
        String want = c.targetsJson;
        if (want != null && !want.equals(list)) {
            ui.background("save-list", () -> {
                ui.engine.setTargets(TargetList.fromJson(want));
                return true;
            }, x -> { });
        }
    }

    /** What to do when the shared Google Sheet is lost, broken or slow. */
    static final class SheetRepair {
        private SheetRepair() {
        }

        static void open(MainPanel ui) {
            ProjectService ps = ui.project;
            DialogFrame f = new DialogFrame(ui, "Google Sheet bị mất hoặc hỏng", "Dữ liệu gốc luôn còn trên máy mỗi người, Google Sheet chỉ là bảng dùng chung.", 640);
            boolean on = !ps.config().sheetUrl.isBlank(), can = ps.canManage();
            f.add(DialogFrame.note(!on ? "Dự án này chưa nối Google Sheet nên không có gì để sửa." : !can ? "Chỉ PIC và PIC phụ dựng lại hoặc dọn được Google Sheet."
                    : "Dựng lại: mọi dữ liệu nhóm mà máy này đang giữ được đưa lên lại, các sheet được vẽ lại.", on && can ? t -> t.info : t -> t.warning));
            f.add(themythofcrawl.ui.kit.WrappedText.body("""
                    Mất hẳn Google Sheet thì làm lần lượt:
                    1. Tạo Google Sheet mới và dán lại mã Apps Script (Dự án > Tổng quan > Làm chung, bước C).
                    2. Bấm Dựng lại từ máy này.
                    3. Gửi mã mời mới cho từng người vì đường dẫn đã đổi.

                    Sửa nhầm hàng loạt trên Google Sheet thì chọn một bản lưu trước lúc đó rồi lấy lại.""", 560));
            JButton clean = Ui.button("Dọn cho nhẹ", Icons::clean, "Gộp các dòng cũ trong sheet ẩn _data, không mất gì", () -> f.work("Đang dọn Google Sheet...", () -> {
                new SheetHub(ps.config().sheetUrl, ps.config().sheetPass).compact();
                return true;
            }, x -> f.say("Đã dọn xong.", t -> t.success)));
            JButton go = Ui.solidPrimary("Dựng lại từ máy này", t -> Icons.refresh(t.accent.onSolid(), 14), () -> f.work("Đang dựng lại Google Sheet...", () -> ps.sync().rebuildSheet(),
                    n -> f.say("Đã dựng lại, " + n + " mục đã đưa lên.", t -> t.success)));
            clean.setEnabled(on && can);
            go.setEnabled(on && can);
            f.left(clean);
            JButton close = f.closeButton("Đóng");
            f.right(close, go);
            f.enter(close);                                  // a stray Enter must not write the whole sheet again
            f.show();
        }
    }
}
