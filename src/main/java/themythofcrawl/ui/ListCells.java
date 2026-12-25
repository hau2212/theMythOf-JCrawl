package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

import themythofcrawl.core.Text;
import themythofcrawl.excel.ListCheck;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.ApiList;
import themythofcrawl.project.Columns;
import themythofcrawl.project.CoverageStats;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectData.Row;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.Labels;
import themythofcrawl.ui.theme.Theme;

/** V_16.17: what the table of the APIs says in each cell, without how it is drawn. */
final class ListCells {
    /** Columns only the screen has. */
    static final String POS = "POS", STATE = "STATE", APIS = "APIS";
    static final List<String> FROZEN = List.of(Columns.STT, Columns.METHOD, Columns.PATH);

    /** What an account did with an API: a dot, a word, and in grey who or which answer. */
    record Said(String word, String detail, Function<Theme, Theme.Token> tone, boolean ring, boolean loud, boolean hand) {
    }

    enum Look { WORDS, QUIET, BADGE, LINK }

    /** A piece of a cell; {@code run} null = only to read. */
    record Piece(String text, Look look, Runnable run) {
    }

    /** What the pieces to click do. */
    interface Does {
        void fix(Row r, ListCheck.Problem p, ListCheck.Fix f);

        void addToFile(Row r);

        void takeBack(Row r);
    }

    private ListCells() {
    }

    static String header(String col, ProjectData d, ApiList.View v) {
        return switch (col) {
            case Columns.PATH -> v == ApiList.View.FILE ? "Path trong file" : "Path";
            case Columns.QA -> "Hỏi đáp";
            case Columns.BUGS -> "Lỗi";
            case Columns.BRANCH -> "Nhánh";
            case Columns.TAGS -> "Nhãn";
            case Columns.INFO -> "Ghi chú nội bộ";
            case Columns.REACHED -> "Số tài khoản gọi được";
            case POS -> "Vị trí trong file";
            case STATE -> "Tình trạng";
            case ApiList.MET -> "Số lần gặp";
            case APIS -> "API";
            default -> col.startsWith(Columns.ACC_PREFIX) && d != null ? d.config().accountDisplay(letter(col)) : Columns.defaultHeader(col);
        };
    }

    static String letter(String col) {
        return col.startsWith(Columns.ACC_PREFIX) ? col.substring(Columns.ACC_PREFIX.length()) : null;
    }

    /** The columns of a view when nobody chose others; "ACCOUNTS" stands for one column of each account. */
    static List<String> usual(ApiList.View v, boolean branch) {
        return switch (v) {
            case PROGRESS -> branch ? List.of(Columns.BRANCH, Columns.ACCOUNTS, Columns.QA, Columns.BUGS, Columns.NOTE)
                    : List.of(Columns.ACCOUNTS, Columns.QA, Columns.BUGS, Columns.NOTE);
            case FILE -> List.of(POS, STATE, ApiList.MET, APIS);
            case ACCESS -> List.of(Columns.ACCOUNTS, Columns.REACHED, Columns.BAC);
        };
    }

    /** All that can be shown beside STT, Method and Path. */
    static List<String> possible() {
        List<String> out = new ArrayList<>(Columns.ALL);
        out.removeAll(FROZEN);
        out.addAll(List.of(POS, STATE, ApiList.MET, APIS));
        return out;
    }

    /** One column of each account in place of "ACCOUNTS"; an account that came later stands beside the others. */
    static List<String> open(List<String> cols, List<String> letters) {
        List<String> out = new ArrayList<>();
        int last = -1;
        for (String c : cols) {
            if (c.equals(Columns.ACCOUNTS)) {
                letters.forEach(l -> out.add(Columns.ACC_PREFIX + l));
                last = out.size();
            } else if (letter(c) != null) {
                if (letters.contains(letter(c))) {
                    out.add(c);
                }
                last = out.size();
            } else {
                out.add(c);
            }
        }
        for (String l : last < 0 ? List.<String>of() : letters) {
            if (!out.contains(Columns.ACC_PREFIX + l)) {
                out.add(last++, Columns.ACC_PREFIX + l);
            }
        }
        return out;
    }

    static int width(String col) {
        if (letter(col) != null) {
            return 158;
        }
        return switch (col) {
            case Columns.STT -> 58;
            case Columns.METHOD -> 78;
            case Columns.QA -> 104;
            case Columns.BUGS -> 60;
            case Columns.NOTE, Columns.BRANCH, Columns.FN -> 180;
            case Columns.BAC -> 260;
            case STATE -> 420;
            case POS -> 155;
            case ApiList.MET -> 92;
            case APIS -> 110;
            case Columns.ROLES -> 220;
            case Columns.REACHED -> 150;
            default -> 120;
        };
    }

    // ------------------------------------------------------------------ an account
    static Said said(Row r, String letter) {
        ProjectData.Cell c = r.cells.get(letter);
        if (c == null) {
            return new Said(AccStatus.MISSING.say, "", t -> t.neutral, true, false, false);
        }
        String who = people(c);
        if (r.look.contains(letter)) {
            return new Said("Cần xem", who, t -> t.danger, false, true, c.manual);
        }
        if (c.conflict && !c.manual) {
            return new Said(c.status.say, "chưa thống nhất", t -> t.warning, false, false, false);
        }
        String code = c.http == null || c.manual ? who : String.valueOf(c.http);
        return switch (c.status) {
            case DONE -> new Said(c.status.say, who, t -> t.success, false, false, c.manual);
            case DENIED -> new Said(c.status.say, code, t -> t.slate, false, false, c.manual);
            case ERROR -> new Said(c.status.say, code, t -> t.danger, false, true, c.manual);
            case DOING -> new Said(c.status.say, c.doingBy.isEmpty() ? who : c.doingBy, t -> t.info, false, false, c.manual);
            case OOS -> new Said(c.status.say, who, t -> t.neutral, false, false, c.manual);
            case MISSING -> new Said(c.status.say, c.manual ? who : "", t -> t.neutral, true, false, c.manual);
        };
    }

    /** Who called it: of several people the one whose result counts comes first. */
    static String people(ProjectData.Cell c) {
        if (c.manualVia.startsWith("Khách hàng")) {
            return "khách hàng";
        }
        if (c.manual || c.byMember.size() < 2) {
            return c.by.isEmpty() && c.byMember.size() == 1 ? c.byMember.keySet().iterator().next() : c.by;
        }
        return c.byMember.entrySet().stream().filter(e -> e.getValue() == c.status).map(java.util.Map.Entry::getKey).collect(Collectors.joining(", "));
    }

    /** What the pointer over the cell says. */
    static String tip(Row r, String letter, String account) {
        ProjectData.Cell c = r.cells.get(letter);
        if (c == null || c.status == AccStatus.MISSING && !c.manual) {
            return account + ": chưa gọi";
        }
        StringBuilder sb = new StringBuilder(account).append(": ").append(c.status.say.toLowerCase(java.util.Locale.ROOT));
        if (c.http != null && c.http > 0) {
            sb.append(", HTTP ").append(c.http);
        }
        String who = people(c);
        if (c.manual) {
            sb.append(", đặt tay").append(c.manualVia.isEmpty() || c.manualVia.equals("JCrawl") ? "" : " qua " + c.manualVia)
                    .append(who.isEmpty() ? "" : " bởi " + who);
            if (c.found != null) {
                sb.append(" (tự động là ").append(c.found.status().say.toLowerCase(java.util.Locale.ROOT)).append(')');
            }
        } else if (!who.isEmpty()) {
            sb.append(", ").append(who);
        }
        if (c.at > 0) {
            sb.append(", ").append(CompareLine.when(c.at));
        }
        if (c.conflict) {
            sb.append(". Mỗi người một kết quả: ").append(c.byMember.entrySet().stream()
                    .map(e -> e.getKey() + " " + e.getValue().say.toLowerCase(java.util.Locale.ROOT)).collect(Collectors.joining(", ")));
        }
        return sb.append(c.note.isEmpty() ? "" : ". " + c.note).toString();
    }

    // ------------------------------------------------------------------ questions, bugs
    /** {questions without an answer, all questions, notes for the team} */
    static int[] asked(Row r) {
        int[] n = new int[3];
        for (ProjectData.QaRef q : r.qa) {
            if (q.item().kind() != QaItem.Kind.QA) {
                n[2]++;
                continue;
            }
            n[1]++;
            n[0] += open(q.item()) ? 1 : 0;
        }
        return n;
    }

    static boolean open(QaItem q) {
        return q.status() == QaItem.Status.OPEN || q.status() == QaItem.Status.SENT;
    }

    static int bugs(Row r) {
        return r.cells.values().stream().mapToInt(c -> c.bugs.size()).sum();
    }

    // ------------------------------------------------------------------ compared with the file
    static List<Piece> state(Row r, ListFacts f, boolean manage, Does does) {
        List<Piece> out = new ArrayList<>();
        if (r.excluded) {
            out.add(new Piece("Đã loại khỏi danh sách", Look.QUIET, null));
            if (manage) {
                out.add(new Piece("Đưa lại", Look.LINK, () -> does.takeBack(r)));
            }
            return out;
        }
        List<ListCheck.Problem> wrong = f.list.wrong(r);
        for (ListCheck.Problem p : wrong) {
            out.add(new Piece(p.text(), Look.BADGE, null));
            for (ListCheck.Fix x : p.fixes()) {
                out.add(new Piece(x.label(), Look.LINK, () -> does.fix(r, p, x)));
            }
        }
        if (!wrong.isEmpty()) {
            return out;
        }
        if (!r.source.inList()) {
            out.add(new Piece("Có trên web, không có trong " + (f.data.hasList() ? "file" : "danh sách"), Look.WORDS, null));
            if (manage) {
                out.add(new Piece("Thêm vào " + (f.data.hasList() ? "file chuẩn" : "danh sách"), Look.LINK, () -> does.addToFile(r)));
            }
        } else if (CoverageStats.never(r)) {
            String near = f.near(r);
            out.add(new Piece(near.isEmpty() ? "Chưa gặp" : "Chưa gặp. API gần giống: " + near, Look.QUIET, null));
        } else {
            List<String> at = r.places.stream().map(f.list::shortBranch).toList();
            out.add(new Piece(at.isEmpty() ? "Đã gặp" : at.size() == 1 ? "Gặp ở: " + at.get(0) : "Gặp ở " + at.size() + " nơi: " + String.join(", ", at),
                    Look.WORDS, null));
        }
        return out;
    }

    // ------------------------------------------------------------------ as text
    /** What the page says about the row, without what can be clicked. */
    static String said(Row r, ListFacts f, Labels words) {
        return state(r, f, false, null).stream().filter(p -> p.look() != Look.LINK).map(p -> words.say(p.text())).collect(Collectors.joining(". "));
    }

    /** What a screen reader says, a copy holds and a test reads. */
    static String text(Row r, String col, ListFacts f) {
        String l = letter(col);
        if (l != null) {
            Said s = said(r, l);
            return s.word() + (s.detail().isEmpty() ? "" : " (" + s.detail() + ")");
        }
        return switch (col) {
            case Columns.QA -> {
                int[] n = asked(r);
                yield n[1] == 0 ? "" : n[0] == 0 ? "Đã trả lời" : n[0] + " chưa trả lời";
            }
            case Columns.BUGS -> bugs(r) == 0 ? "" : String.valueOf(bugs(r));
            case Columns.TESTED_AT -> r.testedAt() <= 0 ? "" : CompareLine.when(r.testedAt());
            case ApiList.MET -> f.met(r) == 0 ? "" : String.valueOf(f.met(r));
            case POS -> f.entry(r) == null ? "" : Text.nz(f.entry(r).position());
            case APIS -> f.apis(r).stream().map(g -> String.valueOf(g.gid())).collect(Collectors.joining(", "));
            case STATE -> said(r, f, Labels.VI);
            case Columns.BRANCH -> f.list.shortBranch(r.branch);
            default -> {
                Object v = ProjectWorkbook.value(f.data, r, col, f.data.letters());
                yield v instanceof Xlsx.StyledCell s ? String.valueOf(s.value()) : v == null ? "" : String.valueOf(v);
            }
        };
    }
}
