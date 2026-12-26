package themythofcrawl.ui;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.swing.JButton;

import themythofcrawl.app.GateRules;
import themythofcrawl.core.ActionGateAuditLog;
import themythofcrawl.core.ActionGateAuditLog.Entry;
import themythofcrawl.core.ProxyGate;
import themythofcrawl.core.Text;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.GroupTable.Look;
import themythofcrawl.ui.theme.Theme;

/** V_16.22 "Nhật ký chặn": what went through the Proxy since Burp was started, what became of it and by which rule. EDT. */
final class GateLogForm extends GateBoard {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final List<Column> COLUMNS = List.of(new Column("Giờ", 76, 70, 96), new Column("Method", 76, 66, 90), new Column("Đường dẫn", 300, 140, 0),
            new Column("Nhánh", 170, 80, 0), new Column("Chặn", 160, 110, 200), new Column("Vì", 150, 90, 260), new Column("Cuối cùng", 190, 110, 0));
    final JButton clear = Ui.secondaryBtn("Xóa nhật ký", t -> Icons.trash(t.fg), this::clear);
    private Map<String, Entry> entries = Map.of();

    static void open(MainPanel ui) {
        GateLogForm f = new GateLogForm(ui);
        f.follow();
        f.frame("Nhật ký chặn", "Request bị chặn, request có luật riêng, và request thay đổi dữ liệu đã đi thẳng, từ lúc mở Burp. Giữ " + ActionGateAuditLog.DEFAULT_CAPACITY
                + " dòng mới nhất.").left(f.clear, Ui.secondaryBtn("Mở hàng chờ", t -> Icons.hourglass(t.fg, 14), ui.queue::show)).show();
    }

    GateLogForm(MainPanel ui) {
        super(ui, "Nhật ký chặn", "Chưa có gì trong nhật ký", "Bật Chặn rồi crawl, request nào bị giữ hay được cho đi sẽ hiện ở đây.", COLUMNS);
    }

    @Override
    void read() {
        Map<String, Entry> now = new LinkedHashMap<>();
        List<Row> out = new ArrayList<>();
        for (Entry e : engine.actionGateAuditLog().all()) {
            String id = String.valueOf(e.seq());
            now.put(id, e);
            boolean plain = e.effect() == ProxyEffect.PASS_NONE;
            String by = plain ? "không luật nào khớp" : ProxyGate.ID.equals(e.policyId()) ? "thiết lập chung" : e.policyName();
            out.add(new Row(Kind.of(e.effect()), e.actionProtocol(), Text.fold(e.method() + " " + e.host() + e.path() + " " + e.branch() + " " + by + " " + e.reason() + " " + e.verdict() + " "
                    + e.finalOutcome()).toLowerCase(Locale.ROOT), new Line(id, "", List.of(Cell.of(TIME.format(Instant.ofEpochMilli(e.timestampMs()))).by(e.seq()), Cell.method(e.method()),
                    new Cell(e.path(), null, Look.PATH, "", null, e.host() + e.path()), Cell.of(e.branch()),
                    new Cell(e.isBlocked() ? e.effect().label : "Đi thẳng", t -> GateWords.tone(t, e.effect()), Look.DOT, "", null, null), new Cell(by, null, Look.PLAIN, "", null, e.reason()),
                    Cell.of(e.finalOutcome())), null)));
        }
        entries = now;
        clear.setEnabled(!out.isEmpty());
        show(out);
    }

    private List<Entry> picks() {
        Set<String> ids = ids(table);
        return entries.entrySet().stream().filter(e -> ids.contains(e.getKey())).map(Map.Entry::getValue).toList();
    }

    @Override
    String says(int shown, int all) {
        List<Entry> l = picks();
        return l.size() == 1 ? l.get(0).reason() : shown == all ? HistoryPane.number(all) + " request" : HistoryPane.number(shown) + " trong " + HistoryPane.number(all) + " request";
    }

    @Override
    GateRules.Change now(ProxyEffect e) {
        return engine.gate().calls(picks().stream().map(x -> new String[] {x.method(), x.host(), x.path()}).toList(), e);
    }

    @Override
    void lines(ClusterMenu m) {
        List<Entry> l = picks();
        if (l.size() != 1) {
            m.head(l.size() + " request", "đang bôi");
            return;
        }
        Entry e = l.get(0);
        m.head(e.method() + " " + Text.shortPath(e.path(), 60), e.host());
        m.cluster(Theme.Cluster.VIEW);
        m.item("Chép địa chỉ", (c, s) -> Icons.copy(c), () -> Ui.copyToClipboard(e.host() + e.path()));
    }

    private void clear() {
        engine.actionGateAuditLog().clear();
        read();
    }
}
