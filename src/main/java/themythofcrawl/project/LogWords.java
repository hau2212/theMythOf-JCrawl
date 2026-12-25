package themythofcrawl.project;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.export.Labels;

/**
 * V_16.20: the lines of the log in words. The log itself keeps what was written as data, "mark R12:A {"status":"DONE"}"; whoever reads it wants
 * "Trạng thái, GET /api/orders, tài khoản A, Đã gọi".
 */
final class LogWords {
    record Said(String kind, String about, String text) {
    }

    /** "name":"value", also of a line that was cut off behind 400 signs. */
    private static final Pattern FIELD = Pattern.compile("\"([a-zA-Z_]+)\"\\s*:\\s*(?:\"((?:[^\"\\\\]|\\\\.)*)(?:\"|$)|(-?\\d+|true|false))");
    private static final Pattern ROW = Pattern.compile("(R\\d+|K:.+)");

    private final ProjectData d;
    private final Labels lb;
    private final Map<String, String> questions = new HashMap<>();

    LogWords(ProjectData d, Labels lb) {
        this.d = d;
        this.lb = lb;
        Questions.numbers(d).forEach((id, n) -> questions.put(id, n > 0 ? lb.t("log.question", n) : ""));
    }

    Said of(String kind, String id, String detail) {
        String said = detail.strip();
        return new Said(kind(kind), about(kind, id), said.startsWith("{") ? data(kind, said) : said);
    }

    private String kind(String k) {
        return lb.keys().contains("log." + k) ? lb.t("log." + k) : lb.t("log.other");
    }

    private String about(String kind, String id) {
        String rest = id.startsWith(kind + ":") ? id.substring(kind.length() + 1) : id;
        switch (kind) {
            case SyncRecord.PROJECT, "restore", "round", "export", SyncRecord.STT, SyncRecord.DESIGN, SyncRecord.PRESENCE:
                return kind.equals("round") || kind.equals("export") ? rest : "";
            case SyncRecord.ACCT:
                return rest.isEmpty() ? "" : d.config().accountDisplay(rest);
            case SyncRecord.QANS, SyncRecord.QA, SyncRecord.QAIMG, SyncRecord.PICTURE:
                String q = rest.indexOf('/') > 0 ? rest.substring(0, rest.indexOf('/')) : rest;
                return questions.getOrDefault(q, "");
            case SyncRecord.MARK, SyncRecord.NOTE, SyncRecord.WHO, SyncRecord.FN, SyncRecord.CELL, SyncRecord.ROW:
                break;
            default:
                return rest;
        }
        String row = rest, account = "";
        int at = rest.lastIndexOf(':');
        if (kind.equals(SyncRecord.MARK) && at > 0 && d.row(rest) == null) {
            row = rest.substring(0, at);
            account = rest.substring(at + 1);
        }
        ProjectData.Row r = d.row(row);
        String api = r != null ? r.method + " " + r.path : row.startsWith("K:") ? row.substring(2) : ROW.matcher(row).matches() ? lb.t("log.row", row.substring(1)) : row;
        return account.isEmpty() ? api : api + ", " + d.config().accountDisplay(account);
    }

    private String data(String kind, String json) {
        Map<String, Object> m = fields(json);
        if (kind.equals(SyncRecord.APIMARK) && m.get("pieces") instanceof List<?>) {
            m.put("pattern", MarkSync.text(m));
        }
        String s = switch (kind) {
            case SyncRecord.MARK -> {
                String st = status(Json.str(m, "status", "")), note = Json.str(m, "note", "");
                yield st.isEmpty() && note.isEmpty() ? lb.t("log.none") : st.isEmpty() ? note : note.isEmpty() ? st : st + ", " + note;
            }
            case SyncRecord.ACCT -> {
                String name = Json.str(m, "name", ""), into = Json.str(m, "merged_into", "");
                yield !into.isEmpty() ? lb.t("log.merged", d.config().accountDisplay(into)) : name;
            }
            case SyncRecord.PICTURE -> lb.t("log.picture");
            case SyncRecord.STT -> Json.num(m, "n", 0) > 0 ? "" + Json.num(m, "n", 0) : Json.num(m, "plus", 0) > 0 ? "+" + Json.num(m, "plus", 0) : "";
            default -> Json.str(m, field(kind), "");
        };
        return s.isBlank() ? lb.t("log.empty") : s.strip().replaceAll("\\s+", " ");
    }

    private static String field(String kind) {
        return switch (kind) {
            case SyncRecord.NOTE -> "note";
            case SyncRecord.WHO -> "who";
            case SyncRecord.FN -> "name";
            case SyncRecord.QANS -> "answer";
            case SyncRecord.PATTERN, SyncRecord.APIMARK -> "pattern";
            case SyncRecord.RENAME -> "to";
            default -> "text";
        };
    }

    private String status(String name) {
        AccStatus s = name.isEmpty() ? null : ProjectData.parseName(name);
        return s == null ? "" : lb.of(s);
    }

    static Map<String, Object> fields(String json) {
        try {
            return new HashMap<>(Json.parseObject(json));
        } catch (RuntimeException e) {
            Map<String, Object> m = new HashMap<>();
            for (Matcher x = FIELD.matcher(json); x.find();) {
                String v = x.group(2) == null ? x.group(3) : x.group(2);
                m.putIfAbsent(x.group(1), x.group(2) == null ? v : unquoted(v));
            }
            return m;
        }
    }

    private static String unquoted(String v) {
        String s = v.replaceAll("\\\\(u[0-9a-fA-F]{0,3})?$", "");
        try {
            return String.valueOf(Json.parseObject("{\"v\":\"" + s + "\"}").get("v"));
        } catch (RuntimeException e) {
            return Text.nz(s);
        }
    }

    /** Long texts are cut so that the line stays data that can be read again. */
    static Map<String, Object> shortened(Map<String, Object> data) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        data.forEach((k, v) -> m.put(k, v instanceof String s && s.length() > 160 ? s.substring(0, 159) + "…" : v instanceof List<?> l && l.size() > 10 ? l.subList(0, 10) : v));
        return m;
    }
}
