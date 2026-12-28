package themythofcrawl.ui;

import java.net.URI;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JTextField;

import themythofcrawl.core.Text;
import themythofcrawl.model.Service;
import themythofcrawl.ui.kit.ThemedCombo;

/** V_16.21: which API a place is kept for before anyone has captured it. The branch is chosen in the next step. */
final class PlaceForm {
    final JComboBox<String> method = new ThemedCombo<>(new String[] {"GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS"});
    final JComboBox<String> host;
    final JTextField path = new JTextField("/");

    PlaceForm(Collection<String> hosts) {
        host = new ThemedCombo<>(hosts.toArray(new String[0]));
        host.setEditable(true);
        method.setEditable(true);
    }

    /** What is typed; the text of the exception says what is wrong. */
    record Api(String method, Service service, String path) {
    }

    Api value() {
        String m = String.valueOf(method.getEditor().getItem()).trim().toUpperCase(Locale.ROOT), h = String.valueOf(host.getEditor().getItem()).trim(), p = path.getText().trim();
        if (!m.matches("[A-Z][A-Z0-9_-]*")) {
            throw new IllegalArgumentException("Method chỉ gồm chữ, ví dụ GET.");
        }
        if (p.matches("(?i)https?://.*")) {                       // a whole address was pasted
            URI u = uri(p);
            h = u.getScheme() + "://" + u.getRawAuthority();
            p = Text.nz(u.getRawPath());
        }
        if (h.isEmpty()) {
            throw new IllegalArgumentException("Chọn hoặc gõ host của API, ví dụ https://api.example.com.");
        }
        URI u = uri(h.contains("://") ? h : "https://" + h);
        boolean secure = !"http".equalsIgnoreCase(u.getScheme());
        p = Text.stripQuery(p.isEmpty() ? "/" : p);
        if (!p.startsWith("/") || p.contains(" ")) {
            throw new IllegalArgumentException("Đường dẫn bắt đầu bằng / và không có dấu cách.");
        }
        return new Api(m, new Service(u.getHost(), u.getPort() > 0 ? u.getPort() : secure ? 443 : 80, secure), p);
    }

    private static URI uri(String s) {
        try {
            URI u = URI.create(s);
            if (u.getHost() != null) {
                return u;
            }
        } catch (IllegalArgumentException ex) {
            // said below
        }
        throw new IllegalArgumentException("Không đọc được địa chỉ này. Ví dụ đúng: https://api.example.com.");
    }

    static String said(Service s) {
        return s.protocol() + "://" + s.host() + (s.port() == (s.secure() ? 443 : 80) ? "" : ":" + s.port());
    }

    static BranchPicker.Ask keep(String api) {
        BranchPicker.Ask ask = new BranchPicker.Ask("Chọn nhánh giữ chỗ", api + ". Lần sau bắt được sẽ vào nhánh này", "Giữ ở nhánh này");
        ask.whenNew = "Nhánh được tạo khi bắt được API này.";
        return ask;
    }

    /** {@code then} gets the key of the place. */
    static void open(MainPanel ui, Consumer<String> then) {
        List<String> hosts = ui.engine.groups().stream().map(g -> said(g.service())).distinct().toList();
        PlaceForm f = new PlaceForm(hosts);
        DialogFrame d = new DialogFrame(ui, "Thêm chỗ giữ", "Chọn trước nhánh cho một API chưa bắt được.", 560);
        d.field("Method", f.method, "");
        d.field("Host", f.host, "");
        d.field("Đường dẫn", f.path, "Dán cả địa chỉ vào đây cũng được, host lấy theo địa chỉ đó.");
        JButton go = Ui.solidPrimary("Chọn nhánh...", null, () -> {
            Api a;
            try {
                a = f.value();
            } catch (IllegalArgumentException ex) {
                d.wrong(ex.getMessage());
                return;
            }
            d.close();
            BranchPicker.open(ui, keep(a.method() + " " + Text.shortPath(a.path(), 70)), p -> {
                String key = ui.engine.moves().remember(a.method(), a.service(), a.path(), p.path());
                ui.tick(true);
                then.accept(key);
                ui.flash("Đã giữ chỗ cho " + a.method() + " " + Text.shortPath(a.path(), 40));
            });
        });
        d.right(d.closeButton("Hủy"), go);
        d.enter(go);
        d.show();
    }
}
