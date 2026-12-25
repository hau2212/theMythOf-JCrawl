package themythofcrawl.ui;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import themythofcrawl.app.BurpHistory;
import themythofcrawl.app.Compare;
import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Engine;
import themythofcrawl.core.PushList;
import themythofcrawl.core.Text;
import themythofcrawl.export.Given;
import themythofcrawl.export.Given.Say;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.project.Columns;
import themythofcrawl.project.SheetDef.Type;

/** V_16.20: "Đối chiếu" and "Danh sách đẩy" as sheets of a file. */
final class ServerSheets {
    private static final DateTimeFormatter AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private ServerSheets() {
    }

    private static String at(long ms) {
        return ms <= 0 ? "" : AT.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()));
    }

    /** Every group one below the other in the order of the page; a question is one row, with what it is about in the notes. */
    static Given compare(Compare.View v, Map<String, String> branches) {
        Given.Rows rows = new Given.Rows();
        for (Compare.Group g : Compare.Group.values()) {
            for (Entry x : v.groups().get(g)) {
                rows.row("cmp:" + x.key(), line(g, x, branches.getOrDefault(x.key(), x.branch())));
            }
        }
        return rows.of(Columns.of(Type.COMPARE), 26, 9, 26, 60, 11, 20, 9, 30, 11, 34, 44, 16, 9, 60);
    }

    private static List<Object> line(Compare.Group group, Entry x, String to) {
        List<Compare.Remote> remote = x.ask() == null ? x.remote() : x.around().stream().flatMap(m -> m.remote().stream()).toList();
        BurpHistory.Call newest = x.calls().isEmpty() ? null : x.calls().get(0);
        int times = x.ask() == null ? x.times() : x.around().stream().mapToInt(Entry::times).sum();
        ApiGroup line = x.line();
        long asked = x.ask() == null ? 0 : x.around().stream().filter(m -> m.line() != null).count();
        Object here = x.ask() != null ? asked == 0 ? new Say("Chưa có") : asked + " API" : line == null ? new Say("Chưa có") : line.branch();
        List<String> notes = new ArrayList<>();
        if (group == Compare.Group.IGNORED && x.why() != null) {
            notes.add(x.why());
        }
        notes.addAll(x.notes());
        if (line != null && line.hidden()) {
            notes.add("Đang ẩn trong extension");
        }
        if (x.ask() != null) {
            notes.addAll(x.forms());
        }
        boolean goes = group == Compare.Group.HISTORY || group == Compare.Group.SERVER;
        return Arrays.asList(new Say(CompareCards.title(group)), x.method().isEmpty() ? String.join(", ", x.methods()) : x.method(), x.host(), x.template() + (x.op().isEmpty() ? "" : " [" + x.op() + "]"),
                times, newest == null ? null : at(newest.timeMs()), x.best() == null || x.best().status() == 0 ? null : (Object) x.best().status(), here, remote.isEmpty() ? new Say("Chưa có") : (Object) remote.size(),
                goes && !to.equals(Compare.NOWHERE) ? to : null, remote.stream().map(Compare.Remote::name).filter(n -> !Text.blank(n)).distinct().collect(Collectors.joining(", ")),
                remote.stream().map(Compare.Remote::user).filter(u -> !Text.blank(u)).distinct().collect(Collectors.joining(", ")), x.listed() == null ? null : x.listed().stt(), new Say(notes));
    }

    static Given push(List<PushList.Item> items, Engine e, String round) {
        Given.Rows rows = new Given.Rows();
        for (PushList.Item i : items) {
            rows.add("push:" + i.id(), i.included() ? "Có" : "", rows.size() + 1, e.numbers().of(e.originOf(e.sameApi().key(i.method(), i.service(), i.pathQuery(), i.request()))), i.method(), i.host(),
                    i.pathQuery(), i.status() == 0 ? null : (Object) i.status(), i.response().length, at(i.timeMs()), i.source(),
                    i.pushedMs() == 0 ? "" : at(i.pushedMs()) + (i.pushedInto(round) || i.pushedTo().isEmpty() ? "" : ", round " + i.pushedTo()), i.note());
        }
        return rows.of(Columns.of(Type.PUSH), 8, 6, 8, 9, 26, 60, 8, 11, 20, 18, 26, 40);
    }
}
