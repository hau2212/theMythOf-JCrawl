package themythofcrawl.ui;

import java.awt.Component;
import java.awt.FlowLayout;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

import themythofcrawl.core.Text;
import themythofcrawl.export.HarExport;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.kit.SegmentedToggle;

/** V_16.21: the stored requests and responses as one HAR file, which most HTTP tools read. Nothing is sent. */
final class HarForm {
    private final MainPanel ui;
    private final List<ApiGroup> all, picked;
    final SegmentedToggle which;
    final ModernToggleSwitch only = new ModernToggleSwitch(true), roles = new ModernToggleSwitch(true);
    final JLabel holds = new JLabel(" ");
    final JButton go;

    HarForm(MainPanel ui, List<ApiGroup> picked, Runnable close) {
        this.ui = ui;
        this.all = ui.engine.groups();
        this.picked = List.copyOf(picked);
        which = new SegmentedToggle(SegmentedToggle.Option.of("Mọi API", "Cả workspace đang mở", null, null),
                SegmentedToggle.Option.of(this.picked.size() + " API đang bôi", "Các API đang bôi ở trang vừa mở", null, null));
        which.setSelectedIndex(this.picked.isEmpty() ? 0 : 1);
        go = Ui.solidPrimary("Xuất HAR", t -> Icons.save(t.accent.onSolid()), () -> {
            File f = ui.save(Text.EXT_NAME + ".har", "HAR", "har");
            if (f != null) {
                write(f);
                close.run();
            }
        });
        only.labels("Chỉ lấy API trả về 2xx", "Lấy cả API trả về lỗi");
        roles.labels("Kèm kết quả của từng vai trò, mỗi vai trò một mục", "Chỉ lần gọi của tài khoản crawl");
        only.getAccessibleContext().setAccessibleName("Chỉ lấy API trả về 2xx");
        roles.getAccessibleContext().setAccessibleName("Kèm kết quả của từng vai trò");
        which.onChange(i -> told());
        only.onChange(on -> told());
        told();
    }

    List<ApiGroup> chosen() {
        return (which.selectedIndex() == 1 ? picked : all).stream().filter(g -> HarExport.holds(g, only.isOn())).toList();
    }

    private void told() {
        int n = chosen().size(), of = which.selectedIndex() == 1 ? picked.size() : all.size();
        holds.setText(n == 0 ? "Không có API nào để xuất." : n == of ? n + " API vào file." : n + " trên " + of + " API vào file.");
        go.setEnabled(n > 0);
    }

    void write(File f) {
        List<ApiGroup> gs = chosen();
        boolean each = roles.isOn();
        ui.put(f, () -> HarExport.build(ui.engine, gs, false, each).getBytes(StandardCharsets.UTF_8), gs.size() + " API ra " + f.getName());
    }

    /** At its own width, on the left edge of the window. */
    private static Component line(JComponent c, int left) {
        JPanel p = Ui.flow(FlowLayout.LEFT, c);
        p.setBorder(BorderFactory.createEmptyBorder(0, left, 0, 0));
        return p;
    }

    static HarForm open(MainPanel ui) {
        DialogFrame d = new DialogFrame(ui, "Xuất HAR", "Request và response đã lưu, không gửi lại gì", 560);
        HarForm f = new HarForm(ui, ui.shortcutTargetGroups(), d::close);
        if (!f.picked.isEmpty()) {
            d.add(line(f.which, -4));
        }
        d.add(line(f.only, -9), 0);
        d.add(line(f.roles, -9));
        d.add(f.holds);
        Component careful = DialogFrame.note("File có token và cookie của các request. Đừng gửi cho người ngoài nhóm.", t -> t.warning);
        d.add(careful);
        d.right(d.closeButton("Hủy"), f.go);
        d.show();
        return f;
    }
}
