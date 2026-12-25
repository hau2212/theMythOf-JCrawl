package themythofcrawl.project;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.model.QaItem;

/**
 * V_16.17 "Vừa thay đổi": who did what in the project, newest first: what the team shares ({@link TeamLog}), what this computer wrote down,
 * and the questions. Each thing is there once, in words.
 */
public final class Lately {
    /** {@code fresh}: somebody else did it after the user last looked. */
    public record Line(long at, String by, String text, boolean fresh) {
    }

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** Said by {@link TeamLog} already, or by the questions. */
    private static final Set<String> TOLD = Set.of(SyncRecord.ACCT, SyncRecord.RENAME, SyncRecord.PATTERN, SyncRecord.APIMARK, SyncRecord.QANS, SyncRecord.QA, SyncRecord.DESIGN,
            SyncRecord.PRESENCE, SyncRecord.ROW, SyncRecord.CELL, SyncRecord.API, SyncRecord.CONFLICT);
    /** The same thing done many times in a row is one line. */
    private static final long TOGETHER_MS = 15L * 60_000;

    private Lately() {
    }

    /** @param log lines of {@link ProjectStore#logTail}; @param d for the questions, null = without them */
    public static List<Line> of(Map<String, SyncRecord> records, List<Map<String, Object>> log, ProjectData d, ProjectConfig cfg, String me, long seenAt) {
        List<Line> all = new ArrayList<>();
        List<Long> settings = new ArrayList<>();
        for (Map<String, Object> m : log) {
            String kind = Json.str(m, "k", ""), said = Json.str(m, "d", "").strip();
            long at = time(Json.str(m, "t", ""));
            if (TOLD.contains(kind) || at <= 0 || said.isEmpty()) {
                continue;
            }
            String text = said.startsWith("{") ? record(kind) : said;
            if (text.isEmpty() || kind.equals(SyncRecord.PROJECT) && text.startsWith("Nhận cài đặt dự án từ ")) {
                continue;
            }
            if (kind.equals(SyncRecord.PROJECT)) {
                settings.add(at);
            }
            add(all, at, Json.str(m, "by", ""), text, cfg);
        }
        for (TeamLog.Entry e : TeamLog.of(records, cfg)) {
            if (e.kind() == TeamLog.Kind.SETTINGS && settings.stream().anyMatch(t -> Math.abs(t - e.at()) < 5000)) {
                continue;                                         // written down here with what it was
            }
            add(all, e.at(), e.by(), e.text(), cfg);
        }
        if (d != null) {
            Map<String, Integer> no = Questions.numbers(d);
            for (ProjectData.QaRef r : d.allQa()) {
                QaItem q = r.item();
                String name = q.kind() == QaItem.Kind.INFO ? "một ghi chú" : no.getOrDefault(q.id(), 0) > 0 ? "Câu " + no.get(q.id()) : "một câu";
                add(all, q.atMs(), q.by(), (q.kind() == QaItem.Kind.INFO ? "viết " : "hỏi ") + name, cfg);
                for (QaItem.Msg x : q.thread()) {
                    add(all, x.atMs(), x.by(), (x.fromCustomer() ? "trả lời " : "viết thêm ở ") + name, cfg);
                }
                if (!q.answer().isBlank()) {
                    add(all, q.answeredAtMs(), q.answeredBy(), "trả lời " + name, cfg);
                }
            }
        }
        all.sort(Comparator.comparingLong(Line::at).reversed());
        List<Line> out = new ArrayList<>();
        String my = cfg.canonical(me);
        for (Line l : all) {
            Line last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && last.by().equalsIgnoreCase(l.by()) && last.text().equals(l.text()) && last.at() - l.at() < TOGETHER_MS) {
                continue;
            }
            out.add(new Line(l.at(), l.by(), l.text(), l.at() > seenAt && !l.by().isEmpty() && !l.by().equalsIgnoreCase(my)));
        }
        return out;
    }

    private static void add(List<Line> to, long at, String by, String text, ProjectConfig cfg) {
        if (at > 0) {
            to.add(new Line(at, cfg.canonical(Text.nz(by)), lower(text), false));
        }
    }

    /** What a change kept as data is called. */
    private static String record(String kind) {
        return switch (kind) {
            case SyncRecord.MARK -> "đặt trạng thái API";
            case SyncRecord.NOTE -> "ghi chú API";
            case SyncRecord.WHO -> "giao người làm";
            case SyncRecord.FN -> "đặt tên chức năng";
            case SyncRecord.STT -> "sửa STT";
            case SyncRecord.PICTURE -> "sửa ảnh gửi khách";
            default -> "";
        };
    }

    /** "Dùng file chuẩn" after a name is "An dùng file chuẩn"; "STT" stays. */
    static String lower(String s) {
        return s.length() > 1 && Character.isUpperCase(s.charAt(0)) && !Character.isUpperCase(s.charAt(1)) ? Character.toLowerCase(s.charAt(0)) + s.substring(1) : s;
    }

    private static long time(String t) {
        try {
            return LocalDateTime.parse(t, TS).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
