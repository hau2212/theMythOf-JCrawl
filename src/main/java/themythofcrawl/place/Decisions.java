package themythofcrawl.place;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.Text;

/** The rows of the two lists about places in the exported files: where each API is kept, and every change of a place. */
public final class Decisions {
    private Decisions() {
    }

    /** What the row is about, its colour, its cells. */
    public record Row<T>(T payload, AuditLevel level, List<Object> cells) {
    }

    public static final List<String> PLACE_COLS = List.of("Method", "Path", "Host", "Vị trí giữ chỗ", "API hiện tại",
            "Trạng thái", "Đã xóa (lần)", "Lần gặp", "Bỏ qua do trùng", "Gặp lần cuối", "Gặp lần cuối tại (đích lúc đó)",
            "Đổi vị trí (lần)");
    public static final List<String> LOG_COLS = List.of("#", "Thời gian", "Hành động", "API", "Method", "Path", "Từ",
            "Sang", "Ghi chú");

    public static AuditLevel levelOf(PlacementBook.State s) {
        return switch (s) {
            case LIVE -> AuditLevel.OK;
            case PENDING -> AuditLevel.PENDING;
            default -> AuditLevel.NONE;
        };
    }

    /** Placement book rows (full 12 columns preserved for exports & tests). */
    public static List<Row<PlacementBook.Record>> placeRows(PlacementBook book, int view, String filter) {
        String f = Text.nz(filter).trim().toLowerCase(Locale.ROOT);
        List<Row<PlacementBook.Record>> out = new ArrayList<>();
        for (PlacementBook.Record r : book.records()) {
            PlacementBook.State st = r.state();
            if ((view == 1 && st != PlacementBook.State.LIVE)
                    || (view == 2 && st != PlacementBook.State.DELETED && st != PlacementBook.State.NONE)
                    || (view == 3 && st != PlacementBook.State.PENDING)) {
                continue;
            }
            List<Object> cells = List.of(Text.nz(r.method), Text.nz(r.path), Text.nz(r.host), Text.nz(r.place),
                    r.gid != null ? Text.apiLabel(r.gid) : "", st.label, r.deleted, r.seen, r.skipped, Text.nz(r.lastSeen),
                    Text.nz(r.lastFoundAt), Math.max(r.history.size() - 1, 0));
            if (!f.isEmpty() && !String.join(" ", cells.stream().map(String::valueOf).toList()).toLowerCase(Locale.ROOT)
                    .contains(f)) {
                continue;
            }
            out.add(new Row<>(r, levelOf(st), cells));
        }
        out.sort(Comparator.comparing((Row<PlacementBook.Record> r) -> r.payload().place == null ? "~"
                : r.payload().place.toLowerCase(Locale.ROOT)).thenComparing(r -> Text.nz(r.payload().path))
                .thenComparing(r -> Text.nz(r.payload().method)));
        return out;
    }

    public static AuditLevel levelOf(PlacementBook.Action a) {
        return switch (a) {
            case PENDING, RETURN, DUP, HIDE -> AuditLevel.PENDING;
            case CONFIRM, DUP_KEEP, SHOW -> AuditLevel.OK;
            case MOVE, REVERT -> AuditLevel.REDIRECT;
            case DELETE, FORGET -> AuditLevel.ERROR;
            case EDIT, MANUAL, RENAME, RECAPTURE -> AuditLevel.INFO;
            default -> AuditLevel.NONE;
        };
    }

    /** Placement log rows, newest first; only one endpoint's when `key` is set. */
    public static List<Row<PlacementBook.Event>> logRows(PlacementBook book, String key, String filter) {
        String f = Text.nz(filter).trim().toLowerCase(Locale.ROOT);
        List<PlacementBook.Event> log = book.log();
        List<Row<PlacementBook.Event>> out = new ArrayList<>();
        for (int i = log.size() - 1; i >= 0; i--) {
            PlacementBook.Event e = log.get(i);
            if (key != null && !key.equals(e.key())) {
                continue;
            }
            List<Object> cells = List.of(e.id(), e.time(), e.action().label, e.gid() != null ? Text.apiLabel(e.gid()) : "",
                    e.method(), e.path(), Text.nz(e.src()), Text.nz(e.dst()), e.note());
            if (!f.isEmpty() && !String.join(" ", cells.stream().map(String::valueOf).toList()).toLowerCase(Locale.ROOT)
                    .contains(f)) {
                continue;
            }
            out.add(new Row<>(e, levelOf(e.action()), cells));
        }
        return out;
    }
}
