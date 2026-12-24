package themythofcrawl.ui;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

import javax.swing.JButton;
import javax.swing.JLabel;

import themythofcrawl.app.Engine;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.HandEdits;
import themythofcrawl.project.HandEdits.Change;
import themythofcrawl.project.MyExcel;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.RowEdits;
import themythofcrawl.project.SyncRecord;
import themythofcrawl.ui.theme.Theme;

/** V_16.18 (Q6): the user typed into the file of the project: which of it goes into the project, before the file is written again. EDT. */
final class HandDialog {
    final DialogFrame frame;
    final HandForm form;
    final JButton go, none;
    private final MainPanel ui;
    private final JLabel count = Ui.muted("");
    private MyExcel.Hand hand;

    /** Looks at the file first: it may have been saved just now. */
    static void open(MainPanel ui) {
        if (!ui.project.ready()) {
            ui.info("Workspace này chưa nằm trên đĩa nên chưa có file tổng.");
            return;
        }
        MyExcel x = ui.project.sync().myExcel();
        ui.background("dialog-hand", () -> {
            try {
                return x.look() == null ? "File tổng không có chỗ nào bạn sửa tay" : "";
            } catch (java.io.IOException | RuntimeException e) {
                return "Chưa đọc được file tổng: " + DialogFrame.message(e);
            }
        }, say -> {
            if (!say.isEmpty() || ui.project.hand().isEmpty()) {
                ui.flash(say.isEmpty() ? "Dự án đã có đủ những gì bạn gõ trong file tổng" : say);
                return;
            }
            new HandDialog(ui).start();
        });
    }

    HandDialog(MainPanel ui) {
        this.ui = ui;
        frame = new DialogFrame(ui, "Chỗ bạn sửa tay trong file tổng", "JCrawl chưa ghi đè file. Chọn chỗ lấy vào dự án, phần còn lại vẫn nằm trong bản giữ ở thư mục ban-sua-tay.", 1100);
        go = Ui.solidPrimary("Lấy vào dự án", null, () -> decide(form().taken()));
        none = Ui.secondaryBtn("Không lấy chỗ nào", null, () -> decide(List.of()));
        none.setToolTipText("Giữ một bản của file rồi ghi lại theo dự án");
        form = new HandForm(this::follow);
        frame.fill(form.panel, Theme.SPACE_1);
        frame.shrinks();
        frame.left(none, Ui.secondaryBtn("Mở file", null, () -> Ui.open(ui, ui.project.store().mirrorFile())));
        frame.beside(count).right(frame.closeButton("Để sau"), go);
    }

    private HandForm form() {
        return form;
    }

    void start() {
        fill();
        frame.show();
    }

    private void fill() {
        hand = ui.project.sync().myExcel().hand();
        form.show(ui.project.hand());
    }

    private void follow() {
        if (form == null || frame.busy()) {
            return;
        }
        go.setEnabled(!form.taken().isEmpty());
        count.setText(form.count());
    }

    private void decide(List<Change> take) {
        MyExcel x = ui.project.sync().myExcel();
        MyExcel.Hand of = hand;
        frame.work("Đang giữ lại một bản của file", () -> {
            Path copy = x.accept(of);
            if (copy == null) {
                x.look();
            }
            return copy == null ? "" : copy.toString();
        }, copy -> {
            if (copy.isEmpty()) {
                fill();
                frame.say(form.all.isEmpty() ? "File vừa được lưu lại, không còn chỗ nào khác dự án." : "File vừa được lưu lại nên JCrawl đã đọc lại. Xem lại rồi chọn.", t -> t.warning);
                return;
            }
            frame.close();
            take(ui, take, Path.of(copy));
        });
    }

    /** The way back, also for one's own questions. */
    record Taken(RowEdits.Step step, Map<String, QaItem[]> asks) {
    }

    static void take(MainPanel ui, List<Change> take, Path copy) {
        if (take.isEmpty()) {
            ui.project.syncSoon();
            ui.toastPane.showUndoToast("File tổng được ghi lại theo dự án, bản sửa tay đã giữ", "Mở thư mục", () -> Ui.open(ui, copy.getParent()));
            return;
        }
        Taken t = apply(ui, take);
        String what = "Đã lấy " + HandEdits.count(take) + " từ file tổng";
        ui.engine.log(what + ", bản sửa tay: " + copy.getFileName(), null);
        ui.toastPane.showUndoToast(what, "Hoàn tác", () -> undo(ui, t));
    }

    static Taken apply(MainPanel ui, List<Change> take) {
        ProjectData d = ui.project.seen();
        String me = ui.project.me();
        Map<String, Engine.QaRow> own = new LinkedHashMap<>();
        ui.engine.qaRows().forEach(q -> own.put(q.item().id(), q));
        Map<String, QaItem[]> asks = new LinkedHashMap<>();
        for (Change c : take) {
            Engine.QaRow q = own.get(c.cell().row());
            UnaryOperator<QaItem.Edit> e = q == null ? null : HandEdits.question(c, me);
            if (e != null) {
                QaItem[] was = asks.get(q.item().id());
                asks.put(q.item().id(), new QaItem[] {q.item(), e.apply((was == null ? q.item() : was[1]).edit()).done()});
            }
        }
        asks.forEach((id, q) -> ui.engine.keepQa(own.get(id).group(), q[1]));
        List<SyncRecord> records = HandEdits.records(take, d, me, own.keySet());
        RowEdits.Step step = records.isEmpty() ? null : ui.project.edit(records, "Lấy " + HandEdits.count(take) + " từ file tổng");
        if (step == null) {
            ui.project.edited();
        }
        ui.tick(true);
        return new Taken(step, asks);
    }

    static void undo(MainPanel ui, Taken t) {
        int left = t.step() == null ? 0 : ui.project.undo(t.step());
        for (Engine.QaRow q : new ArrayList<>(ui.engine.qaRows())) {
            QaItem[] was = t.asks().get(q.item().id());
            if (was != null && was[1].withNo(0).toMap().equals(q.item().withNo(0).toMap())) {
                ui.engine.keepQa(q.group(), was[0].edit().done().withNo(q.item().no()));
            } else if (was != null) {
                left++;
            }
        }
        ui.project.edited();
        ui.tick(true);
        ui.flash(left == 0 ? "Đã hoàn tác" : "Đã hoàn tác, giữ nguyên " + left + " chỗ đã đổi từ lúc đó");
    }

    /** The questions that can be changed in the open workspace. */
    static Set<String> mine(MainPanel ui) {
        Set<String> s = new HashSet<>();
        ui.engine.qaRows().forEach(q -> s.add(q.item().id()));
        return s;
    }
}
