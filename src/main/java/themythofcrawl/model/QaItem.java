package themythofcrawl.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;

/**
 * "Hỏi đáp": a question to the client / dev team about one API (Q&A) or a note (Info).
 * <p>
 * V_11.4: every screenshot has a role (step 1..n, actual result, expected result, extra, client image), a title and a
 * description, so a reader understands the context; the item has a short code (QA-1A2B3C) used to match answers
 * coming back from Excel / Google Sheets, a severity, who must answer, a due date and a conversation thread.
 * Old (V_10.4) saved items load unchanged: plain image names become "Bổ sung" images without a title.
 * <p>
 * V_16.17: {@code no} is the number people see ("Câu 5", 0 = not given yet, see {@code project.Questions}), {@code english} the question
 * for a file in English. A message of the conversation is for the team unless it says that the client may read it.
 */
public record QaItem(String id, Kind kind, String question, List<QaImage> imgs, String answer, Status status,
                     String account, String by, long atMs, String answeredBy, long answeredAtMs,
                     Severity severity, AskTo askTo, String due, List<Msg> thread, long updatedAtMs, String english, int no) {

    public enum Kind {
        QA("Q&A", "Câu hỏi cần khách hàng / dev trả lời"),
        INFO("Info", "Ghi chú / thông tin cần lưu ý");

        public final String label;
        public final String explain;

        Kind(String label, String explain) {
            this.label = label;
            this.explain = explain;
        }

        @Override
        public String toString() {
            return label;
        }

        public static Kind parse(String s) {
            for (Kind k : values()) {
                if (k.name().equalsIgnoreCase(Text.nz(s).trim()) || k.label.equalsIgnoreCase(Text.nz(s).trim())) {
                    return k;
                }
            }
            return QA;
        }
    }

    /** OPEN keeps its stored name (V_10.4 files) but reads "Mới". */
    public enum Status {
        OPEN("Mới"),
        SENT("Đã gửi khách hàng"),
        ANSWERED("Đã trả lời"),
        CLOSED("Đóng");

        public final String label;

        Status(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }

        public boolean waiting() {
            return this == OPEN || this == SENT;
        }

        public static Status parse(String s) {
            String t = Text.nz(s).trim();
            for (Status st : values()) {
                if (st.name().equalsIgnoreCase(t) || st.label.equalsIgnoreCase(t)) {
                    return st;
                }
            }
            if (t.equalsIgnoreCase("Chờ trả lời")) {
                return OPEN;
            }
            return null;
        }
    }

    public enum Severity {
        LOW("Thấp"), MEDIUM("Trung bình"), HIGH("Cao");

        public final String label;

        Severity(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum AskTo {
        CUSTOMER("Khách hàng"), DEV("Dev"), PIC("PIC");

        public final String label;

        AskTo(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** One screenshot: stored file name (kept with the API), role, title, description, id once uploaded to the team. */
    public record QaImage(String name, Role role, int step, String title, String desc, String remoteId) {
        public enum Role {
            STEP("Bước"), ACTUAL("Kết quả thực tế"), EXPECTED("Kết quả mong đợi"), EXTRA("Bổ sung"), CUSTOMER("Ảnh khách hàng");

            public final String label;

            Role(String label) {
                this.label = label;
            }

            @Override
            public String toString() {
                return label;
            }
        }

        public QaImage {
            name = Text.nz(name);
            role = role == null ? Role.EXTRA : role;
            title = Text.nz(title).trim();
            desc = Text.nz(desc).trim();
            remoteId = Text.nz(remoteId);
        }

        public static QaImage of(String name) {
            return new QaImage(name, Role.EXTRA, 0, "", "", "");
        }

        /** "Bước 2: Đăng nhập bằng B" / "Kết quả thực tế" / "Bổ sung: ...". */
        public String caption() {
            String head = role == Role.STEP ? "Bước " + Math.max(1, step) : role.label;
            return title.isEmpty() ? head : head + ": " + title;
        }

        public QaImage withRemote(String id) {
            return new QaImage(name, role, step, title, desc, id);
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", name);
            m.put("role", role.name());
            m.put("step", step);
            m.put("title", title);
            m.put("desc", desc);
            if (!remoteId.isEmpty()) {
                m.put("remote", remoteId);
            }
            return m;
        }

        public static QaImage fromObj(Object o) {
            if (o instanceof Map<?, ?> raw) {
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) raw;
                Role r;
                try {
                    r = Role.valueOf(Json.str(m, "role", "EXTRA"));
                } catch (RuntimeException e) {
                    r = Role.EXTRA;
                }
                return new QaImage(Json.str(m, "name", ""), r, (int) Json.num(m, "step", 0), Json.str(m, "title", ""),
                        Json.str(m, "desc", ""), Json.str(m, "remote", ""));
            }
            return o == null ? null : of(String.valueOf(o));
        }
    }

    /** One message of the conversation (question, follow-up, client answer...). {@code shown}: the client may read it (V_16.17). */
    public record Msg(String by, long atMs, String text, boolean fromCustomer, boolean shown) {
        public Msg {
            shown |= fromCustomer;
        }

        /** Only for the team, unless the client wrote it. */
        public Msg(String by, long atMs, String text, boolean fromCustomer) {
            this(by, atMs, text, fromCustomer, fromCustomer);
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("by", by);
            m.put("at", atMs);
            m.put("text", text);
            m.put("customer", fromCustomer);
            if (shown && !fromCustomer) {
                m.put("shown", true);
            }
            return m;
        }

        @SuppressWarnings("unchecked")
        static Msg fromObj(Object o) {
            if (!(o instanceof Map<?, ?> raw)) {
                return null;
            }
            Map<String, Object> m = (Map<String, Object>) raw;
            return new Msg(Json.str(m, "by", ""), Json.num(m, "at", 0), Json.str(m, "text", ""), Json.bool(m, "customer", false),
                    Json.bool(m, "shown", false));
        }
    }

    public QaItem {
        id = Text.blank(id) ? "qa-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10) : id;
        kind = kind == null ? Kind.QA : kind;
        question = Text.nz(question).trim();
        imgs = imgs == null ? List.of() : List.copyOf(imgs.stream().filter(java.util.Objects::nonNull).toList());
        answer = Text.nz(answer).trim();
        status = status == null ? (answer.isEmpty() ? Status.OPEN : Status.ANSWERED) : status;
        account = Text.nz(account).trim();
        by = Text.nz(by).trim();
        atMs = atMs > 0 ? atMs : System.currentTimeMillis();
        answeredBy = Text.nz(answeredBy).trim();
        severity = severity == null ? Severity.MEDIUM : severity;
        askTo = askTo == null ? AskTo.CUSTOMER : askTo;
        due = Text.nz(due).trim();
        thread = thread == null ? List.of() : List.copyOf(thread);
        updatedAtMs = updatedAtMs > 0 ? updatedAtMs : atMs;
        english = Text.nz(english).trim();
        no = Math.max(0, no);
    }

    /** V_10.4 constructor (image names only). */
    public QaItem(String id, Kind kind, String question, List<String> images, String answer, Status status,
                  String account, String by, long atMs, String answeredBy, long answeredAtMs) {
        this(id, kind, question, images == null ? List.of() : images.stream().map(QaImage::of).toList(), answer, status,
                account, by, atMs, answeredBy, answeredAtMs, null, null, "", List.of(), 0L, "", 0);
    }

    public static QaItem create(Kind kind, String question, List<String> images, String account, String by) {
        return new QaItem(null, kind, question, images, "", Status.OPEN, account, by, 0L, "", 0L);
    }

    /** Short code shown to the client and used to match answers: QA-1A2B3C. */
    public String code() {
        String raw = id.startsWith("qa-") ? id.substring(3) : id;
        raw = raw.replaceAll("[^A-Za-z0-9]", "");
        return (kind == Kind.INFO ? "IN-" : "QA-") + (raw.length() > 6 ? raw.substring(0, 6) : raw).toUpperCase(Locale.ROOT);
    }

    /** File names of the screenshots (V_10.4 accessor). */
    public List<String> images() {
        return imgs.stream().map(QaImage::name).toList();
    }

    /** Images in reading order: steps by number, actual, expected, extra, client. */
    public List<QaImage> orderedImages() {
        List<QaImage> out = new ArrayList<>(imgs);
        out.sort((a, b) -> a.role() != b.role() ? Integer.compare(a.role().ordinal(), b.role().ordinal())
                : Integer.compare(a.step(), b.step()));
        return out;
    }

    /** A copy to change: {@code item.edit().question("...").done()}. */
    public Edit edit() {
        return new Edit(this);
    }

    /** What is changed in one go; {@link #done} is the new item, changed now. */
    public static final class Edit {
        private final QaItem was;
        private Kind kind;
        private String question, answer, due, english, answeredBy;
        private List<QaImage> imgs;
        private Status status;
        private long answeredAtMs;
        private Severity severity;
        private AskTo askTo;
        private List<Msg> thread;
        private int no;
        private boolean quiet;

        private Edit(QaItem q) {
            was = q;
            kind = q.kind;
            question = q.question;
            answer = q.answer;
            due = q.due;
            english = q.english;
            answeredBy = q.answeredBy;
            imgs = q.imgs;
            status = q.status;
            answeredAtMs = q.answeredAtMs;
            severity = q.severity;
            askTo = q.askTo;
            thread = q.thread;
            no = q.no;
        }

        public Edit kind(Kind k) {
            kind = k;
            return this;
        }

        public Edit question(String q) {
            question = q;
            return this;
        }

        public Edit english(String q) {
            english = q;
            return this;
        }

        public Edit images(List<QaImage> i) {
            imgs = i;
            return this;
        }

        public Edit status(Status s) {
            status = s;
            return this;
        }

        public Edit severity(Severity s) {
            severity = s;
            return this;
        }

        public Edit askTo(AskTo a) {
            askTo = a;
            return this;
        }

        /** "2026-12-30", "" = none. */
        public Edit due(String d) {
            due = d;
            return this;
        }

        /** Who answered and when is only new when the answer is. */
        public Edit answer(String a, String who, long at) {
            if (!Text.nz(a).trim().equals(Text.nz(answer).trim())) {
                answeredBy = who;
                answeredAtMs = at > 0 ? at : System.currentTimeMillis();
            }
            answer = a;
            return this;
        }

        /** Other words for the same answer: who gave it and when stay as they are, also when that is unknown. */
        public Edit answerText(String a) {
            answer = a;
            return this;
        }

        public Edit say(Msg m) {
            thread = new ArrayList<>(thread);
            thread.add(m);
            return this;
        }

        public Edit pictures(java.util.function.UnaryOperator<List<QaImage>> change) {
            imgs = change.apply(imgs);
            return this;
        }

        /** There is an answer now: nobody waits for it any more. */
        public Edit answered() {
            if (status == null || status.waiting()) {
                status = Status.ANSWERED;
            }
            return this;
        }

        /** Adds a message; what the client says is the answer as well. */
        public Edit message(Msg m) {
            say(m);
            if (m.fromCustomer()) {
                answeredBy = m.by();
                answeredAtMs = m.atMs() > 0 ? m.atMs() : System.currentTimeMillis();
                answer = m.text();
                answered();
            }
            return this;
        }

        public Edit thread(List<Msg> all) {
            thread = all;
            return this;
        }

        /** The number is no change of the question itself: when it was changed last stays. */
        public Edit no(int n) {
            no = n;
            quiet = true;
            return this;
        }

        public QaItem done() {
            return new QaItem(was.id, kind, question, imgs, answer, status, was.account, was.by, was.atMs, answeredBy, answeredAtMs, severity, askTo, due, thread,
                    quiet ? was.updatedAtMs : System.currentTimeMillis(), english, no);
        }
    }

    public QaItem withAnswer(String a, String who, Status st) {
        return edit().answer(a, who, 0).status(st).done();
    }

    public QaItem with(Kind k, String q, List<String> imageNames) {
        List<QaImage> keep = new ArrayList<>();
        for (String n : imageNames) {
            keep.add(imgs.stream().filter(i -> i.name().equals(n)).findFirst().orElse(QaImage.of(n)));
        }
        return edit().kind(k).question(q).images(keep).done();
    }

    public QaItem withDetails(Kind k, String q, List<QaImage> images, Severity sev, AskTo to, String dueDate) {
        return edit().kind(k).question(q).images(images).severity(sev).askTo(to).due(dueDate).done();
    }

    public QaItem withStatus(Status st) {
        return edit().status(st).done();
    }

    public QaItem withImages(List<QaImage> images) {
        return edit().images(images).done();
    }

    public QaItem withNo(int n) {
        return edit().no(n).done();
    }

    /** Adds a message to the thread; a client message also becomes the answer (status Đã trả lời). */
    public QaItem withMessage(Msg msg) {
        return edit().message(msg).done();
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("kind", kind.name());
        m.put("question", question);
        List<Object> im = new ArrayList<>();
        for (QaImage i : imgs) {
            im.add(i.toMap());
        }
        m.put("images", im);
        m.put("answer", answer);
        m.put("status", status.name());
        m.put("account", account);
        m.put("by", by);
        m.put("at", atMs);
        m.put("answered_by", answeredBy);
        m.put("answered_at", answeredAtMs);
        m.put("severity", severity.name());
        m.put("ask_to", askTo.name());
        m.put("due", due);
        List<Object> th = new ArrayList<>();
        for (Msg x : thread) {
            th.add(x.toMap());
        }
        m.put("thread", th);
        m.put("updated_at", updatedAtMs);
        if (!english.isEmpty()) {
            m.put("english", english);
        }
        if (no > 0) {
            m.put("no", no);
        }
        return m;
    }

    public static QaItem fromMap(Map<String, Object> m) {
        List<QaImage> imgs = new ArrayList<>();
        for (Object o : Json.list(m, "images")) {
            QaImage i = QaImage.fromObj(o);
            if (i != null && !i.name().isEmpty()) {
                imgs.add(i);
            }
        }
        List<Msg> thread = new ArrayList<>();
        for (Object o : Json.list(m, "thread")) {
            Msg x = Msg.fromObj(o);
            if (x != null) {
                thread.add(x);
            }
        }
        Status st = Status.parse(Json.str(m, "status", "OPEN"));
        Severity sev;
        AskTo to;
        try {
            sev = Severity.valueOf(Json.str(m, "severity", "MEDIUM"));
        } catch (RuntimeException e) {
            sev = Severity.MEDIUM;
        }
        try {
            to = AskTo.valueOf(Json.str(m, "ask_to", "CUSTOMER"));
        } catch (RuntimeException e) {
            to = AskTo.CUSTOMER;
        }
        return new QaItem(Json.str(m, "id", null), Kind.parse(Json.str(m, "kind", "QA")), Json.str(m, "question", ""), imgs,
                Json.str(m, "answer", ""), st == null ? Status.OPEN : st, Json.str(m, "account", ""), Json.str(m, "by", ""),
                Json.num(m, "at", 0), Json.str(m, "answered_by", ""), Json.num(m, "answered_at", 0), sev, to,
                Json.str(m, "due", ""), thread, Json.num(m, "updated_at", 0), Json.str(m, "english", ""), (int) Json.num(m, "no", 0));
    }
}
