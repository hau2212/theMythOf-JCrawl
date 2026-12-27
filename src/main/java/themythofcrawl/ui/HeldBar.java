package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.JLabel;
import javax.swing.JPanel;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.core.ProxyInterceptQueue.ResolutionKind;
import themythofcrawl.core.Text;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.theme.Theme;

/**
 * Above the messages of a request that is held at the Proxy, in place of {@link CallBar}: what it is and what is decided about it. Always whole:
 * the browser waits for the answer. V_16.23: the same in "Theo nhánh" and in "Bảng API".
 */
final class HeldBar {
    final JPanel panel = new JPanel(new BorderLayout());
    private final JLabel path = Ui.bold(" ");
    private final Pill method = Pill.badge("GET", t -> t.method("GET"));

    HeldBar(MainPanel ui, Consumer<ResolutionKind> resolve, Runnable json, Runnable close) {
        BarButton go = new BarButton("Gửi tới site").glyph(Icons::send).look(BarButton.Look.SOLID, t -> t.send);
        go.setToolTipText("Gửi ngay request này tới site, kèm mọi chỉnh sửa bên dưới");
        go.addActionListener(Ui.safe(e -> resolve.accept(ResolutionKind.FORWARD)));
        BarButton draft = new BarButton("Giữ trên cây").glyph(Icons::strategyShield).look(BarButton.Look.TINT, t -> t.warning);
        draft.setToolTipText("Site không nhận gì. Request nằm lại trên cây, trình duyệt nhận 200 giả");
        draft.addActionListener(Ui.safe(e -> resolve.accept(ResolutionKind.HOLD_AND_SPOOF)));
        BarButton drop = new BarButton("Hủy request").glyph(Icons::stop).look(BarButton.Look.TINT, t -> t.danger);
        drop.setToolTipText("Hủy request tại Proxy: không gửi tới site và không lưu");
        drop.addActionListener(Ui.safe(e -> resolve.accept(ResolutionKind.DROP)));
        BarButton queue = new BarButton("Hàng chờ...").glyph(Icons::hourglass);
        queue.setToolTipText("Mở cửa sổ Hàng chờ");
        queue.addActionListener(Ui.safe(e -> ui.queue.show()));
        BarButton pretty = new BarButton("Định dạng JSON").glyph(Icons::codeBraces);
        pretty.setToolTipText("Xuống dòng, thụt lề body JSON của request và tính lại Content-Length");
        pretty.addActionListener(Ui.safe(e -> json.run()));
        BarButton x = BarButton.icon(ListSide::x, "Đóng, request vẫn chờ duyệt");
        x.setToolTipText("Đóng, request vẫn chờ duyệt");
        x.addActionListener(Ui.safe(e -> close.run()));
        Pill waits = Pill.badge("Chờ duyệt, chưa gửi", t -> t.danger);
        for (BarButton b : List.of(go, draft, drop, queue, pretty, x)) {
            b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }
        OneRow row = new OneRow(Theme.BAR_CALL);
        row.left(waits, method).middle(path).right(go, draft, drop, pretty, queue, x)
                .squeeze("more", queue, pretty).fold("path", path).squeeze("all", draft, drop).fold("waits", waits);
        panel.setOpaque(false);
        panel.add(ListPage.framed(row, t -> t.danger.fill()));
    }

    void show(PendingRequest pr) {
        if (pr == null) {
            return;
        }
        String host = pr.service() == null ? "" : pr.service().hostLabel();
        method.setText(pr.method());
        method.setToken(t -> t.method(pr.method()));
        path.setText(Text.shortPath(pr.path(), 60) + (Text.blank(pr.branchName()) ? "" : ", nhánh " + Hierarchy.leaf(pr.branchName())));
        path.setToolTipText((host.isEmpty() ? "" : host + "\n") + pr.path() + "\n" + pr.branchName() + (Text.blank(pr.reason()) ? "" : "\n" + pr.reason()));
    }
}
