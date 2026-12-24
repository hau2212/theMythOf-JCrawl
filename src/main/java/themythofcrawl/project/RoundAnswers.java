package themythofcrawl.project;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.Labels;

/**
 * V_16.17: one round with the client, read from the file that was sent and the one that came back: every question with what the client wrote
 * for it. A question is found again when the client renamed a sheet, moved or deleted columns or sorted only the visible ones; an answer
 * that belongs to no question for sure is reported, never dropped.
 */
public final class RoundAnswers {
    public enum Step {
        MADE("Chưa đánh dấu đã gửi"), SENT("Chờ khách"), ANSWERS("Có trả lời mới"), DONE("Xong");

        public final String label;

        Step(String label) {
            this.label = label;
        }
    }

    public enum Say {
        /** The client wrote something new. */
        ANSWER,
        /** It ends with a question mark: the client may be asking us. */
        ASKS_BACK,
        /** Nothing was written. */
        NONE,
        /** It was in the file when it was sent and still is. */
        SAME,
        /** It was in the file and the client took it out. */
        ERASED
    }

    /**
     * @param no  0 = the file does not say it
     * @param who the name the client put next to the answer, "" = none
     */
    public record Line(String id, int no, String code, String question, String before, String answer, Say say, boolean taken, String sheet, String who) {
        public boolean waits() {
            return !taken && (say == Say.ANSWER || say == Say.ASKS_BACK);
        }

        ClientRound.Change change() {
            return new ClientRound.Change(ClientRound.Kind.ANSWER, sheet, id, ProjectWorkbook.ANSWER_HEADER, who, before, answer, null, null);
        }
    }

    /** An answer whose question is not sure. {@code near}: the id of the question it looks like most, "" = none. */
    public record Lost(String sheet, int row, String question, String answer, String near, boolean taken) {
        public String key() {
            return "LOST|" + sheet + "|" + question + "|" + answer;
        }
    }

    /** Anything else the client changed. */
    public record Extra(ClientRound.Change change, boolean taken) {
        /** It can be taken into the project; the others are only shown. */
        public boolean can() {
            return switch (change.kind()) {
                case MARK, NOTE, IMAGE -> true;
                default -> false;
            };
        }
    }

    public final Path round;
    public final int number;
    public final String by;
    /** 0 = the file is there and nobody said that it went out. */
    public final long madeAt, sentAt, closedAt;
    public final List<Line> lines;
    public final List<Lost> lost;
    public final List<Extra> extras;
    /** The file the answers are from, null = none yet. */
    public final Path file;
    public final long fileAt;
    public final boolean cameBack;
    /** Why it could not be read or what is odd about it, "" = nothing. */
    public final String wrong;

    private RoundAnswers(Path round, Info i, List<Line> lines, List<Lost> lost, List<Extra> extras, Path file, long fileAt, boolean cameBack, String wrong) {
        this.round = round;
        number = numberOf(round);
        by = i.by;
        madeAt = i.made;
        sentAt = i.sent;
        closedAt = i.closed;
        this.lines = List.copyOf(lines);
        this.lost = List.copyOf(lost);
        this.extras = List.copyOf(extras);
        this.file = file;
        this.fileAt = fileAt;
        this.cameBack = cameBack;
        this.wrong = wrong;
    }

    public String name() {
        return round.getFileName().toString();
    }

    public String title() {
        return number > 0 ? "Vòng " + number : name();
    }

    public int answered() {
        return (int) lines.stream().filter(l -> l.taken || l.say == Say.ANSWER || l.say == Say.ASKS_BACK).count();
    }

    public int waiting() {
        return (int) (lines.stream().filter(Line::waits).count() + lost.stream().filter(l -> !l.taken).count() + extras.stream().filter(e -> e.can() && !e.taken).count());
    }

    public Step step() {
        if (closedAt > 0) {
            return Step.DONE;
        }
        if (waiting() > 0) {
            return Step.ANSWERS;
        }
        if (!lines.isEmpty() && lines.stream().allMatch(Line::taken)) {
            return Step.DONE;
        }
        return sentAt > 0 ? Step.SENT : Step.MADE;
    }

    public Line line(String id) {
        return lines.stream().filter(l -> l.id.equals(id)).findFirst().orElse(null);
    }

    static int numberOf(Path round) {
        Matcher m = Pattern.compile("vong-(\\d{1,6})(?:_.*)?").matcher(round.getFileName().toString());
        return m.matches() ? Integer.parseInt(m.group(1)) : 0;
    }

    // ------------------------------------------------------------------ what is known of a round without its files
    record Info(String by, long made, long sent, long closed) {
        static Info of(Path round) {
            Map<String, Object> m = ClientRound.info(round);
            long at = Json.num(m, "at", 0);
            // before V_16.17 a round was taken as sent as soon as its file was there
            return new Info(Json.str(m, "by", ""), at, m.containsKey("sent_at") ? Json.num(m, "sent_at", 0) : Json.bool(m, "made", false) ? 0 : at, Json.num(m, "closed_at", 0));
        }
    }

    // ------------------------------------------------------------------ reading
    /** @param returned the file to read, null = the newest one the client has given back */
    public static RoundAnswers read(Path round, ProjectConfig cfg, Path returned) {
        Info i = Info.of(round);
        Path back = null;
        try {
            Path sent = ClientRound.originalFile(round);
            back = returned == null ? ClientRound.latestAnswer(round) : returned;
            if (sent == null) {
                return new RoundAnswers(round, i, List.of(), List.of(), List.of(), back, 0, false, "Không còn file gốc của vòng này");
            }
            Heads heads = Heads.of(round);
            Known k = new Known(Xlsx.readAll(sent), heads);
            if (back == null) {
                return new RoundAnswers(round, i, k.lines(null, Set.of()), List.of(), List.of(), null, 0, false, "Không còn file đã gửi khách");
            }
            long at = Files.getLastModifiedTime(back).toMillis();
            boolean came = !back.startsWith(round.resolve(ClientRound.SHARED)) || at > i.made + 5000;
            Set<String> taken = ClientRound.accepted(round);
            Found f = new Found(k);
            List<Xlsx.Sheet> sheets;
            try {
                sheets = Xlsx.readAll(back);
            } catch (IOException | RuntimeException e) {
                return new RoundAnswers(round, i, k.lines(null, taken), List.of(), List.of(), back, at, came,
                        "Không đọc được " + back.getFileName() + ". Đóng file trong Excel rồi đọc lại, hoặc nhờ khách lưu lại dạng .xlsx.");
            }
            sheets.forEach(f::sheet);
            List<Extra> extras = new ArrayList<>();
            for (ClientRound.Change c : ClientRound.diff(sent, back, cfg)) {
                if (c.kind() != ClientRound.Kind.ANSWER) {
                    extras.add(new Extra(c, taken.contains(ClientRound.key(c))));
                }
            }
            String odd = f.places == 0 ? "File này không có cột \"" + k.answerHead + "\" nên chưa đọc được câu trả lời nào." : "";
            return new RoundAnswers(round, i, k.lines(f, taken), f.lost(taken), extras, back, at, came, odd);
        } catch (IOException | RuntimeException e) {
            return new RoundAnswers(round, i, List.of(), List.of(), List.of(), back, 0, false, "Không đọc được: " + Text.nz(e.getMessage()));
        }
    }

    private static final Pattern CODE = Pattern.compile("(?i)\\b(QA|IN)-[A-Z0-9]{1,6}\\b");

    private static String head(String s) {
        return Text.fold(s).replaceAll("[^a-z0-9]+", " ").strip();
    }

    private static String cell(List<Object> r, int c) {
        Object v = c < 0 || c >= r.size() ? null : r.get(c);
        return v == null ? "" : v instanceof Double d && d == Math.rint(d) && Math.abs(d) < 1e15 ? String.valueOf(d.longValue()) : String.valueOf(v).strip();
    }

    private static String plain(String question) {
        return Text.fold(question).replaceAll("\\s+", " ");
    }

    /** Where the columns are; {@code answer} -1 = this sheet is no table of questions. */
    private record Places(int row, int id, int code, int no, int question, int answer, int who, int state, List<String> heads) {
        static Places of(Xlsx.Sheet s, Heads means) {
            for (int r = 0; r < Math.min(15, s.rows().size()); r++) {
                List<String> h = new ArrayList<>();
                for (int c = 0; c < s.rows().get(r).size(); c++) {
                    h.add(head(cell(s.rows().get(r), c)));
                }
                Places p = new Places(r, at(s, means, h, Columns.KEY), at(s, means, h, Columns.Q_CODE), at(s, means, h, Columns.Q_NO), at(s, means, h, Columns.Q_QUESTION),
                        at(s, means, h, Columns.Q_ANSWER), at(s, means, h, Columns.Q_ANSWERED_BY), at(s, means, h, Columns.Q_STATE), h);
                if (p.answer >= 0 && (p.question >= 0 || p.id >= 0 || p.code >= 0)) {
                    return p;
                }
            }
            return null;
        }

        private static int at(Xlsx.Sheet s, Heads means, List<String> h, String col) {
            for (int i = 0; i < h.size(); i++) {
                if (means.is(col, s.name(), h.get(i))) {
                    return i;
                }
            }
            return -1;
        }
    }

    private static final class One {
        String code = "", question = "", before = "";
        int no;
        int at;
    }

    /** The questions as they were sent. */
    private static final class Known {
        final Map<String, One> all = new LinkedHashMap<>();
        final Map<String, String> byCode = new HashMap<>();
        final Map<Integer, String> byNo = new HashMap<>();
        /** Null value = more than one question has these words. */
        final Map<String, String> byText = new HashMap<>();
        final Heads heads;
        Places table;
        String answerHead = ProjectWorkbook.ANSWER_HEADER;

        Known(List<Xlsx.Sheet> sheets, Heads heads) {
            this.heads = heads;
            for (Xlsx.Sheet s : sheets) {
                Places c = Places.of(s, heads);
                if (c != null) {
                    if (table == null) {
                        table = c;
                        answerHead = cell(s.rows().get(c.row), c.answer);
                    }
                    for (int r = c.row + 1; r < s.rows().size(); r++) {
                        List<Object> row = s.rows().get(r);
                        String id = cell(row, c.id);
                        if (!id.isEmpty() && !cell(row, c.code).toUpperCase(java.util.Locale.ROOT).startsWith("IN-")) {
                            One o = one(id);
                            o.code = cell(row, c.code).toUpperCase(java.util.Locale.ROOT);
                            o.question = cell(row, c.question);
                            o.before = cell(row, c.answer);
                            o.no = cell(row, c.no).matches("\\d{1,6}") ? Integer.parseInt(cell(row, c.no)) : 0;
                        }
                    }
                } else {
                    blocks(s);
                }
            }
            all.forEach((id, o) -> {
                if (!o.code.isEmpty()) {
                    byCode.merge(o.code, id, (a, b) -> "");          // the code is short: two questions may share it, then it says nothing
                }
                if (o.no > 0) {
                    byNo.merge(o.no, id, (a, b) -> "");
                }
                if (!o.question.isEmpty()) {
                    byText.merge(plain(o.question), id, (a, b) -> "");
                }
            });
        }

        private One one(String id) {
            return all.computeIfAbsent(id, x -> {
                One o = new One();
                o.at = all.size();
                return o;
            });
        }

        /** A file with only "Chi tiết Q&A". */
        private void blocks(Xlsx.Sheet s) {
            String code = "", question = "";
            for (List<Object> r : s.rows()) {
                Matcher m = CODE.matcher(cell(r, 1));
                if (m.find()) {
                    code = m.group().toUpperCase(java.util.Locale.ROOT);
                    question = "";
                } else if (Labels.says("col.Q_QUESTION", cell(r, 1))) {
                    question = cell(r, 2);
                } else if (Labels.says("col.Q_ANSWER", cell(r, 1)) && !cell(r, 0).isEmpty()) {
                    boolean had = all.containsKey(cell(r, 0));
                    One o = one(cell(r, 0));
                    if (!had) {
                        o.code = code;
                        o.question = question;
                        o.before = cell(r, 2);
                    }
                }
            }
        }

        /** @param f null = nothing has come back */
        List<Line> lines(Found f, Set<String> taken) {
            Map<String, List<String>> answers = f == null ? Map.of() : f.answers;
            Map<String, String> sheets = f == null ? Map.of() : f.sheets, who = f == null ? Map.of() : f.who;
            List<Line> out = new ArrayList<>();
            all.forEach((id, o) -> {
                String a = String.join("\n", answers.getOrDefault(id, List.of()));
                boolean read = !answers.isEmpty() || !sheets.isEmpty();
                Say say = !a.isEmpty() && !a.equals(o.before) ? asksBack(a) || f != null && f.back.contains(id) ? Say.ASKS_BACK : Say.ANSWER : !o.before.isEmpty() ? a.isEmpty() && read ? Say.ERASED : Say.SAME : Say.NONE;
                out.add(new Line(id, o.no, o.code, o.question, o.before, a, say, took(taken, id, a), sheets.getOrDefault(id, ""), who.getOrDefault(id, "")));
            });
            return out;
        }
    }

    /** Also what an older version took, which said the sheet and the column as well. */
    private static boolean took(Set<String> taken, String id, String answer) {
        return !answer.isEmpty() && taken.stream().anyMatch(k -> k.startsWith("ANSWER|") && k.contains("|" + id + "|") && k.endsWith("|" + answer));
    }

    static boolean asksBack(String answer) {
        return answer.strip().endsWith("?") || answer.strip().endsWith("\uFF1F");
    }

    /** What was found in the file that came back. */
    private static final class Found {
        final Known known;
        final Map<String, List<String>> answers = new LinkedHashMap<>();
        final Map<String, String> sheets = new HashMap<>(), who = new HashMap<>();
        /** The client has picked "Cần hỏi lại". */
        final Set<String> back = new HashSet<>();
        final List<Lost> lost = new ArrayList<>();
        /** Tables and blocks where an answer could stand. */
        int places;

        Found(Known k) {
            known = k;
        }

        void sheet(Xlsx.Sheet s) {
            Places c = Places.of(s, known.heads);
            if (c == null) {
                c = renamed(s);
            }
            if (c != null) {
                places++;
                for (int r = c.row + 1; r < s.rows().size(); r++) {
                    row(s, r, c);
                }
            } else {
                blocks(s);
            }
        }

        /** The heading over the answers was changed: the column that stands where it stood, when nothing else does. */
        private Places renamed(Xlsx.Sheet s) {
            Places t = known.table;
            if (t == null || s.rows().isEmpty()) {
                return null;
            }
            List<Object> h = s.rows().get(0);
            boolean ours = t.id >= 0 && s.rows().stream().skip(1).anyMatch(r -> known.all.containsKey(cell(r, t.id)));
            String now = head(cell(h, t.answer));
            return ours && !t.heads.contains(now) && !now.isEmpty() ? new Places(0, t.id, t.code, t.no, t.question, t.answer, t.who, t.state, List.of()) : null;
        }

        private void row(Xlsx.Sheet s, int r, Places c) {
            List<Object> row = s.rows().get(r);
            String answer = cell(row, c.answer), question = cell(row, c.question);
            String id = known.all.containsKey(cell(row, c.id)) ? cell(row, c.id) : "";
            String code = "";
            Matcher m = CODE.matcher(cell(row, c.code));
            if (m.find()) {
                code = known.byCode.getOrDefault(m.group().toUpperCase(java.util.Locale.ROOT), "");
            }
            String text = question.isEmpty() ? "" : Text.nz(known.byText.get(plain(question)));
            String is = !code.isEmpty() && !text.isEmpty() ? code.equals(text) ? code : "" : !code.isEmpty() ? code : !text.isEmpty() ? text : id;
            if (code.isEmpty() && text.isEmpty() && id.isEmpty() && cell(row, c.no).matches("\\d{1,6}")) {
                String byNo = Text.nz(known.byNo.get(Integer.parseInt(cell(row, c.no))));
                is = !byNo.isEmpty() && (question.isEmpty() || alike(question, known.all.get(byNo).question) >= 0.5) ? byNo : "";
            }
            if (!is.isEmpty()) {
                put(is, answer, s.name());
                if (!cell(row, c.who).isEmpty()) {
                    who.put(is, cell(row, c.who));
                }
                if (Labels.says("state.ask", cell(row, c.state))) {
                    back.add(is);
                }
            } else if (!answer.isEmpty()) {
                lose(s.name(), r, question, answer);
            }
        }

        private void put(String id, String answer, String sheet) {
            sheets.putIfAbsent(id, sheet);
            List<String> l = answers.computeIfAbsent(id, x -> new ArrayList<>());
            if (!answer.isEmpty() && !l.contains(answer)) {
                String before = known.all.get(id).before;
                if (!before.isEmpty() && answer.equals(before) && !l.isEmpty()) {
                    return;                               // written in one of the two sheets, the other still has the old one
                }
                if (!before.isEmpty()) {
                    l.remove(before);
                }
                l.add(answer);
                sheets.put(id, sheet);
            }
        }

        /** "Chi tiết Q&A": the title of a block has the code, the line with the heading of the answers has the answer beside it. */
        private void blocks(Xlsx.Sheet s) {
            String now = "", question = "";
            for (int r = 0; r < s.rows().size(); r++) {
                List<Object> row = s.rows().get(r);
                int at = -1;
                for (int c = 0; c < row.size(); c++) {
                    at = at < 0 && Labels.says("col.Q_ANSWER", cell(row, c)) ? c : at;
                    Matcher m = CODE.matcher(cell(row, c));
                    if (at < 0 && c < 4 && m.find()) {
                        now = known.byCode.getOrDefault(m.group().toUpperCase(java.util.Locale.ROOT), "");
                        question = "";
                    } else if (at < 0 && Labels.says("col.Q_QUESTION", cell(row, c))) {
                        question = cell(row, c + 1);
                    }
                }
                if (at < 0) {
                    continue;
                }
                places++;
                StringBuilder answer = new StringBuilder();
                for (int c = at + 1; c < row.size(); c++) {
                    answer.append(answer.length() == 0 || cell(row, c).isEmpty() ? "" : " ").append(cell(row, c));
                }
                String own = at > 0 && known.all.containsKey(cell(row, 0)) ? cell(row, 0) : "";
                String is = !now.isEmpty() ? now : own;
                if (!is.isEmpty()) {
                    put(is, answer.toString(), s.name());
                } else if (answer.length() > 0) {
                    lose(s.name(), r, question, answer.toString());
                }
            }
        }

        private void lose(String sheet, int row, String question, String answer) {
            String near = "";
            double best = 0.34;
            for (Map.Entry<String, One> e : known.all.entrySet()) {
                double x = alike(question, e.getValue().question);
                if (x > best) {
                    best = x;
                    near = e.getKey();
                }
            }
            lost.add(new Lost(sheet, row + 1, question, answer, near, false));
        }

        List<Lost> lost(Set<String> taken) {
            Set<String> seen = new HashSet<>();
            return lost.stream().filter(l -> seen.add(l.question + "|" + l.answer)).map(l -> new Lost(l.sheet, l.row, l.question, l.answer, l.near, taken.contains(l.key()))).toList();
        }
    }

    /** 0 = no word in common, 1 = the same words. */
    static double alike(String a, String b) {
        Set<String> x = new LinkedHashSet<>(List.of(head(a).split(" "))), y = new LinkedHashSet<>(List.of(head(b).split(" ")));
        x.remove("");
        y.remove("");
        if (x.isEmpty() || y.isEmpty()) {
            return 0;
        }
        Set<String> both = new HashSet<>(x);
        both.retainAll(y);
        Set<String> any = new HashSet<>(x);
        any.addAll(y);
        return both.size() / (double) any.size();
    }
}
