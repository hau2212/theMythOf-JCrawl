package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.DefaultEditorKit;
import javax.swing.text.JTextComponent;

import themythofcrawl.core.Text;
import themythofcrawl.model.QaItem;
import themythofcrawl.model.QaItem.QaImage;
import themythofcrawl.project.Due;
import themythofcrawl.project.Questions;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17: one question, written and answered in place. Every field is saved on its own when it is left, and a moment after the typing
 * stops: only that field is changed, so an answer that comes in meanwhile is not written over. EDT.
 */
final class QaForm {
    /** What the page does for the form. */
    interface Does {
        /** Changes the question as it is now. {@code left}: the field was left, so the others may hear of it. */
        void change(String id, String what, boolean left, UnaryOperator<QaItem.Edit> edit);

        /** Somebody else's question: only its answer can be given here. */
        void answer(Questions.Ask a, String text);

        String keep(Questions.Ask a, byte[] picture);

        /** Off the EDT. */
        byte[] picture(Questions.Ask a, String name);

        void remove(Questions.Ask a);

        void openTree(Questions.Ask a);

        /** Another API for a question that is only being written. */
        void otherApi();

        void asClient(Questions.Ask a);

        String me();

        MainPanel ui();
    }

    private static final int PAUSE = 1500;
    static final String[] KINDS = {"Câu hỏi", "Ghi chú nội bộ"};

    final JPanel panel = new JPanel(new BorderLayout());
    private final SidePane.Column column = new SidePane.Column();
    final JScrollPane scroll = MainPanel.scroll(column);
    private final Does does;

    final JLabel title = Ui.bold("");
    private final Pill method = Pill.badge("", t -> t.method(methodNow()));
    private final WrappedText path = new WrappedText("", t -> t.monoFont, t -> t.fg, 200);
    private final WrappedText where = SidePane.text("", t -> t.baseFont, t -> t.neutral);
    final BarButton tree = new BarButton("Mở trên cây").look(BarButton.Look.BARE, t -> t.accent);
    final BarButton api = new BarButton("Đổi API...").look(BarButton.Look.BARE, t -> t.accent);
    private final JPanel other;
    private final WrappedText otherSays = SidePane.text("", t -> t.baseFont, t -> t.info);

    final JComboBox<String> kind = combo("Loại", KINDS);
    final JComboBox<QaItem.Severity> severity = combo("Mức độ", QaItem.Severity.values());
    final JComboBox<QaItem.AskTo> askTo = combo("Ai trả lời", QaItem.AskTo.values());
    final JTextField due = new JTextField(9);
    private final BarButton dueDays = BarButton.icon((c, s) -> Icons.calendar(c, s), "Chọn ngày");
    private final JLabel dueSays = Ui.muted("");
    private final JPanel severityBox, askBox, dueBox;
    final SidePane.Area question = new SidePane.Area(3);
    private final JLabel questionTitle = Ui.bold(""), questionHint = Ui.muted("");
    final SidePane.Area english = new SidePane.Area(2);
    final BarButton addEnglish = new BarButton("Thêm bản tiếng Anh").look(BarButton.Look.BARE, t -> t.accent);
    private final JPanel englishLink, englishBox;
    final QaPictures pictures;
    private final JLabel pictureSays = Ui.muted("");
    final BarButton addPicture = new BarButton("Chọn ảnh...").glyph((c, s) -> Icons.plus(c, s));
    private final JPanel thread = new SidePane.Stack();
    final JTextField say = new JTextField();
    final BarButton sayTo = new BarButton("");
    private final JPanel sayRow = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
    final SidePane.Area answer = new SidePane.Area(2);
    private final JLabel answerBy = Ui.muted("");
    private final JComponent answerPart;

    private final OneRow foot = new OneRow(Theme.BAR_PAGE);
    final BarButton remove = new BarButton("Xóa câu này").glyph((c, s) -> Icons.trash(c, s)).look(BarButton.Look.PLAIN, t -> t.danger);
    final JLabel savedSays = Ui.muted("");
    final BarButton next = new BarButton("Đánh dấu đã trả lời").glyph((c, s) -> Icons.check(c, s));
    final BarButton state = new BarButton("");
    final BarButton client = new BarButton("Xem như khách sẽ thấy").glyph((c, s) -> Icons.show(c, s));

    private final List<Field> fields = new ArrayList<>();
    private final Timer pause = new Timer(PAUSE, e -> save(false));
    /** Said but not saved yet, by question. */
    private final Map<String, String> drafts = new HashMap<>();
    private Questions.Ask ask;
    private boolean fresh;
    /** The code sets the boxes, not the user. */
    private boolean setting;
    private boolean writeEnglish;
    private int to;
    private String threadShown = "";

    QaForm(Does does) {
        this.does = does;
        pause.setRepeats(false);
        pictures = new QaPictures(new Pictures());
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        SidePane.Stack all = new SidePane.Stack();
        all.add(head());
        other = SidePane.bar(otherSays, t -> t.info.fill());
        all.add(other);

        due.putClientProperty("JTextField.placeholderText", "30/12/2026");
        due.getAccessibleContext().setAccessibleName("Hạn trả lời");
        dueDays.setToolTipText("Chọn ngày trên lịch");
        dueDays.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        dueDays.addActionListener(Ui.safe(e -> {
            if (ask != null) {
                DayPicker.open(dueDays, Due.day(ask.item().due()), LocalDate.now(), d -> due(Due.kept(d)));
            }
        }));
        dueSays.setForeground(Theme.current().danger.text());
        JPanel row = new JPanel(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_3, Theme.SPACE_1));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(0, -Theme.SPACE_3, 0, 0));
        row.add(named("Loại", kind));
        severityBox = named("Mức độ", severity);
        askBox = named("Ai trả lời", askTo);
        dueBox = named("Hạn", due, dueDays, dueSays);
        row.add(severityBox);
        row.add(askBox);
        row.add(dueBox);
        all.add(gap(row));

        question.getAccessibleContext().setAccessibleName("Câu hỏi");
        all.add(part(questionTitle, questionHint, null, question.box()));
        englishLink = Ui.flow(FlowLayout.LEFT, addEnglish, Ui.muted("chỉ cần khi gửi file tiếng Anh"));
        englishLink.setOpaque(false);
        englishLink.setBorder(BorderFactory.createEmptyBorder(0, -Theme.SPACE_3, 0, 0));
        addEnglish.addActionListener(Ui.safe(e -> {
            writeEnglish = true;
            parts();
            english.requestFocusInWindow();
        }));
        addEnglish.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        all.add(englishLink);
        english.getAccessibleContext().setAccessibleName("Câu hỏi bằng tiếng Anh");
        englishBox = part(Ui.bold("Bản tiếng Anh"), Ui.muted("dùng khi gửi file tiếng Anh"), null, english.box());
        all.add(englishBox);

        addPicture.setToolTipText("Chọn một hay nhiều ảnh trên máy");
        addPicture.addActionListener(Ui.safe(e -> pictures.choose()));
        all.add(part(Ui.bold("Ảnh"), pictureSays, addPicture, pictures.panel));

        say.putClientProperty("JTextField.placeholderText", "Viết thêm, Enter để lưu");
        say.getAccessibleContext().setAccessibleName("Viết thêm vào trao đổi");
        say.addActionListener(Ui.safe(e -> say()));
        sayTo.opens(this::sayMenu);
        sayTo.setToolTipText("Ai đọc được dòng này");
        sayTo.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        sayRow.setOpaque(false);
        sayRow.add(say, BorderLayout.CENTER);
        sayRow.add(sayTo, BorderLayout.EAST);
        SidePane.Stack talk = new SidePane.Stack();
        talk.add(thread);
        talk.add(sayRow);
        all.add(part(Ui.bold("Trao đổi"), Ui.muted(""), null, talk));

        answer.getAccessibleContext().setAccessibleName("Trả lời");
        answer.putClientProperty("JTextField.placeholderText", "");
        answerPart = part(Ui.bold("Trả lời"), answerBy, null, answer.box());
        all.add(answerPart);
        column.alone(all, Theme.SPACE_4);
        column.end();
        footer();
        panel.add(scroll, BorderLayout.CENTER);
        panel.add(ListPage.framed(foot, t -> t.surfaceAlt), BorderLayout.SOUTH);
        panel.setMinimumSize(new Dimension(Theme.current().scaled(360), 0));

        fields.add(new Field(question, "Sửa câu hỏi", QaItem::question, (e, s) -> e.question(s)));
        fields.add(new Field(english, "Sửa bản tiếng Anh", QaItem::english, (e, s) -> e.english(s)));
        fields.add(new Field(due, "Sửa hạn", q -> Due.said(q.due()), (e, s) -> e.due(s.isEmpty() ? "" : Due.kept(Due.read(s, LocalDate.now())))) {
            @Override
            String wrong(String s) {
                return s.isEmpty() || Due.read(s, LocalDate.now()) != null || s.equals(saved) ? "" : "Ghi ngày như 30/12/2026";
            }

            @Override
            boolean onlyLeft() {
                return true;
            }
        });
        fields.add(new Field(answer, "Sửa câu trả lời", QaItem::answer, (e, s) -> e.answer(s, does.me(), 0)));
        due.addActionListener(Ui.safe(e -> save(true)));
        kind.addActionListener(Ui.safe(e -> set("Đổi loại", x -> x.kind(QaItem.Kind.values()[kind.getSelectedIndex()]))));
        severity.addActionListener(Ui.safe(e -> set("Đổi mức độ", x -> x.severity((QaItem.Severity) severity.getSelectedItem()))));
        askTo.addActionListener(Ui.safe(e -> set("Đổi người trả lời", x -> x.askTo((QaItem.AskTo) askTo.getSelectedItem()))));
        for (JTextComponent c : new JTextComponent[] {question, english, answer, say, due}) {
            pasteInto(c);
        }
        key(column, "ctrl V", "qa.paste", () -> pictures.paste());
        to(0);
    }

    void stop() {
        pause.stop();
    }

    // ------------------------------------------------------------------ building
    private static <T> JComboBox<T> combo(String name, T[] of) {
        JComboBox<T> c = new JComboBox<>(of);
        c.getAccessibleContext().setAccessibleName(name);
        c.setPreferredSize(new Dimension(c.getPreferredSize().width, Theme.current().scaled(Theme.CONTROL)));
        return c;
    }

    private static JPanel named(String name, Component... cs) {
        JPanel p = Ui.flow(FlowLayout.LEFT);
        p.setOpaque(false);
        ((FlowLayout) p.getLayout()).setVgap(0);
        ((FlowLayout) p.getLayout()).setHgap(Theme.SPACE_2);
        p.setBorder(BorderFactory.createEmptyBorder(0, -Theme.SPACE_2, 0, 0));
        p.add(new JLabel(name));
        for (Component c : cs) {
            p.add(c);
        }
        return p;
    }

    private static JPanel gap(Component c) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, 0, 0, 0));
        p.add(c);
        return p;
    }

    private static JPanel part(JLabel title, JLabel hint, Component right, Component body) {
        JPanel head = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        head.setOpaque(false);
        head.add(title, BorderLayout.WEST);
        head.add(hint, BorderLayout.CENTER);
        if (right != null) {
            head.add(right, BorderLayout.EAST);
        }
        SidePane.Stack s = new SidePane.Stack();
        s.add(head);
        s.add(body);
        return gap(s);
    }

    private JComponent head() {
        title.setFont(Theme.current().headingFont);
        JPanel row = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        row.setOpaque(false);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, Theme.SPACE_1, 2));       // these two never stand under each other
        left.setOpaque(false);
        left.add(title);
        left.add(method);
        left.setBorder(BorderFactory.createEmptyBorder(0, -Theme.SPACE_1, 0, 0));
        tree.setToolTipText("Xem API của câu này trên cây");
        tree.addActionListener(Ui.safe(e -> {
            if (ask != null) {
                does.openTree(ask);
            }
        }));
        api.addActionListener(Ui.safe(e -> does.otherApi()));
        JPanel right = Ui.flow(FlowLayout.RIGHT, api, tree);
        right.setOpaque(false);
        JPanel mid = new JPanel(new BorderLayout());
        mid.setOpaque(false);
        mid.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, 0, 0, 0));
        mid.add(path, BorderLayout.CENTER);
        row.add(left, BorderLayout.WEST);
        row.add(mid, BorderLayout.CENTER);
        row.add(right, BorderLayout.EAST);
        SidePane.Stack s = new SidePane.Stack();
        s.add(row);
        s.add(where);
        return s;
    }

    private void footer() {
        remove.addActionListener(Ui.safe(e -> {
            if (ask != null) {
                does.remove(ask);
            }
        }));
        next.addActionListener(Ui.safe(e -> next()));
        state.setToolTipText("Câu này đang ở bước nào");
        state.opens(this::stateMenu);
        client.setToolTipText("Đúng những gì sẽ nằm trong file gửi khách");
        client.addActionListener(Ui.safe(e -> {
            if (ask != null) {
                save(true);
                does.asClient(ask);
            }
        }));
        foot.left(remove).right(savedSays, state, next, client);
        foot.fold("saved", savedSays).squeeze("client", client, remove).fold("next", next);
    }

    private String methodNow() {
        return ask == null ? "" : ask.method();
    }

    // ------------------------------------------------------------------ one text
    private class Field extends FocusAdapter implements DocumentListener {
        final JTextComponent in;
        final String what;
        final Function<QaItem, String> get;
        final java.util.function.BiFunction<QaItem.Edit, String, QaItem.Edit> set;
        String saved = "";

        Field(JTextComponent in, String what, Function<QaItem, String> get, java.util.function.BiFunction<QaItem.Edit, String, QaItem.Edit> set) {
            this.in = in;
            this.what = what;
            this.get = get;
            this.set = set;
            in.addFocusListener(this);
            in.getDocument().addDocumentListener(this);
        }

        String wrong(String s) {
            return "";
        }

        boolean onlyLeft() {
            return false;
        }

        boolean changed() {
            return !in.getText().strip().equals(saved);
        }

        /** What is typed and not saved stays, also when the question changed underneath. */
        void show(String now, boolean anew) {
            boolean typed = !anew && changed();
            if (now.equals(saved) && !anew) {
                return;
            }
            saved = now;
            if (!typed) {
                int dot = in.getCaretPosition();
                setting = true;
                in.setText(now);
                setting = false;
                in.setCaretPosition(anew ? 0 : Math.min(dot, now.length()));
            }
        }

        void back() {
            setting = true;
            in.setText(saved);
            setting = false;
            said();
        }

        void save(boolean left) {
            String s = in.getText().strip();
            String bad = wrong(s);
            if (!changed() || onlyLeft() && !left || !bad.isEmpty()) {
                return;
            }
            saved = s;
            if (in == answer && !ask.mine()) {
                if (left) {
                    does.answer(ask, s);
                } else {
                    saved = get.apply(ask.item());
                }
                return;
            }
            boolean done = in == answer && left && !s.isEmpty();
            does.change(ask.item().id(), what, left, e -> {
                set.apply(e, s);
                return done ? e.answered() : e;
            });
        }

        /** Beside the field while it is wrong. */
        void said() {
            if (onlyLeft()) {
                dueSays.setText(wrong(in.getText().strip()));
                dueSays.setVisible(!dueSays.getText().isEmpty());
                in.putClientProperty("JComponent.outline", dueSays.isVisible() ? "error" : null);
            }
        }

        @Override
        public void focusLost(FocusEvent e) {
            if (!e.isTemporary() && ask != null) {
                Ui.runSafe(in, () -> {
                    save(true);
                    said();
                    if (!onlyLeft() && in == answer && ask.mine() && !in.getText().isBlank() && ask.item().status().waiting()) {
                        does.change(ask.item().id(), "Ghi câu trả lời", true, QaItem.Edit::answered);      // the text was saved while it was typed
                    }
                });
            }
        }

        private void typed() {
            if (!setting) {
                savedSays.setText("Đang gõ");
                pause.restart();
                if (!dueSays.getText().isEmpty()) {
                    said();
                }
            }
        }

        @Override
        public void insertUpdate(DocumentEvent e) {
            typed();
        }

        @Override
        public void removeUpdate(DocumentEvent e) {
            typed();
        }

        @Override
        public void changedUpdate(DocumentEvent e) {
            // styles only
        }
    }

    /** Before another question is shown, or the page is left: what was typed is not lost. */
    void save(boolean left) {
        if (ask == null) {
            return;
        }
        pause.stop();
        fields.forEach(f -> f.save(left));
        if (left) {
            pictures.save();
        }
    }

    /** What was typed and could not be saved, "" = nothing. */
    String unsaved() {
        return ask != null && fields.stream().anyMatch(f -> f.onlyLeft() && f.changed()) ? "Chưa lưu hạn \"" + due.getText().strip() + "\" vì không phải ngày. Ghi như 30/12/2026." : "";
    }

    /** Takes back what is typed in the field with the cursor; false = nothing there to take back. */
    boolean back() {
        for (Field f : fields) {
            if (f.in.isFocusOwner() && f.changed()) {
                f.back();
                return true;
            }
        }
        return false;
    }

    private void set(String what, UnaryOperator<QaItem.Edit> e) {
        if (!setting && ask != null) {
            does.change(ask.item().id(), what, true, e);
        }
    }

    void due(String kept) {
        set("Sửa hạn", e -> e.due(kept));
        due.setText(Due.said(kept));
        fields.forEach(Field::said);
    }

    // ------------------------------------------------------------------ showing
    /** @param isNew only being written: it is kept from its first words on */
    void show(Questions.Ask a, boolean isNew) {
        boolean anew = ask == null || a == null || !ask.item().id().equals(a.item().id());
        if (anew && ask != null) {
            drafts.put(ask.item().id(), say.getText());
        }
        ask = a;
        fresh = isNew;
        if (a == null) {
            return;
        }
        if (anew) {
            writeEnglish = false;
            threadShown = "";
            say.setText(drafts.getOrDefault(a.item().id(), ""));
            savedSays.setText("");
            to(0);
        }
        QaItem q = a.item();
        boolean mine = a.mine();
        title.setText(isNew ? "Câu mới" : a.title());
        method.setText(a.method());
        method.setVisible(!a.method().isEmpty());
        path.setText(a.path());
        List<String> at = new ArrayList<>();
        if (!a.stt().isEmpty()) {
            at.add("STT " + a.stt());
        }
        if (!a.branch().isEmpty()) {
            at.add(a.branch());
        }
        if (!q.by().isEmpty()) {
            at.add(q.by() + " hỏi " + CompareLine.when(q.atMs()));
        }
        where.setText(String.join(", ", at));
        otherSays.setText("Câu này do " + (a.member().isEmpty() ? "tài khoản khác" : a.member()) + " viết" + (a.letter().isEmpty() ? "" : " ở tài khoản " + a.letter())
                + ". Ở đây chỉ ghi được câu trả lời.");
        setting = true;
        kind.setSelectedIndex(q.kind().ordinal());
        severity.setSelectedItem(q.severity());
        askTo.setSelectedItem(q.askTo());
        setting = false;
        fields.forEach(f -> f.show(f.get.apply(q), anew));
        fields.forEach(Field::said);
        for (Component c : new Component[] {kind, severity, askTo, dueDays}) {
            c.setEnabled(mine);
        }
        for (JTextComponent c : new JTextComponent[] {question, english, due, say}) {
            c.setEditable(mine);
        }
        pictures.show(q.id(), q.imgs(), mine);
        pictureSays.setText(q.imgs().isEmpty() ? mine ? "chưa có ảnh" : "không có ảnh" : q.imgs().size() + " ảnh" + (mine && q.imgs().size() > 1 ? ", kéo để đổi thứ tự" : ""));
        talk(q);
        answerBy.setText(q.answer().isEmpty() ? "Khách trả lời trong file thì tự điền vào đây" : (q.answeredBy().isEmpty() ? "" : q.answeredBy() + ", ") + CompareLine.when(q.answeredAtMs()));
        parts();
        controls();
        if (anew) {
            SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(0));
        }
    }

    private void parts() {
        QaItem q = ask.item();
        boolean asks = q.kind() == QaItem.Kind.QA, mine = ask.mine();
        other.setVisible(!mine);
        tree.setVisible(!fresh && ask.gid() > 0 && mine);
        api.setVisible(fresh);
        severityBox.setVisible(asks);
        askBox.setVisible(asks);
        dueBox.setVisible(asks);
        questionTitle.setText(asks ? "Câu hỏi" : "Ghi chú");
        questionHint.setText(!asks ? "khách không thấy" : q.askTo() == QaItem.AskTo.CUSTOMER ? "phần khách sẽ đọc" : "phần " + q.askTo().label + " sẽ đọc");
        boolean en = !q.english().isEmpty() || writeEnglish;
        englishLink.setVisible(asks && mine && !en);
        englishBox.setVisible(asks && en);
        addPicture.setVisible(mine);
        sayRow.setVisible(mine && asks);
        answerPart.setVisible(asks);
        column.revalidate();
        column.repaint();
    }

    private void controls() {
        QaItem q = ask.item();
        boolean asks = q.kind() == QaItem.Kind.QA, mine = ask.mine();
        foot.want(remove, mine);
        remove.setText(fresh ? "Bỏ câu này" : asks ? "Xóa câu này" : "Xóa ghi chú");
        foot.want(state, mine && !fresh);
        state.setText(asks ? ask.group().label : q.status() == QaItem.Status.CLOSED ? "Đã xong" : "Còn cần xem");
        foot.want(next, mine && !fresh && asks);
        next.setText(q.status().waiting() ? "Đánh dấu đã trả lời" : q.status() == QaItem.Status.ANSWERED ? "Đóng câu này" : "Mở lại câu này");
        foot.want(client, !fresh && asks);
    }

    void saved(String text) {
        savedSays.setText(text);
    }

    // ------------------------------------------------------------------ the state
    private void next() {
        if (ask == null) {
            return;
        }
        save(true);
        QaItem.Status now = ask.item().status();
        QaItem.Status to = now.waiting() ? QaItem.Status.ANSWERED : now == QaItem.Status.ANSWERED ? QaItem.Status.CLOSED : ask.item().answer().isEmpty() ? QaItem.Status.OPEN : QaItem.Status.ANSWERED;
        set(next.getText(), e -> e.status(to));
    }

    private javax.swing.JPopupMenu stateMenu() {
        ClusterMenu m = ClusterMenu.popup();
        if (ask == null) {
            return m.menu();
        }
        QaItem q = ask.item();
        Map<QaItem.Status, String> say = new LinkedHashMap<>();
        if (q.kind() == QaItem.Kind.QA) {
            say.put(QaItem.Status.OPEN, "Chưa gửi");
            say.put(QaItem.Status.SENT, "Đã gửi, chờ trả lời");
            say.put(QaItem.Status.ANSWERED, "Đã trả lời");
            say.put(QaItem.Status.CLOSED, "Đã đóng, không cần nữa");
        } else {
            say.put(QaItem.Status.OPEN, "Còn cần xem");
            say.put(QaItem.Status.CLOSED, "Đã xong");
        }
        say.forEach((s, t) -> m.pick(t, null, s == q.status() || q.kind() == QaItem.Kind.INFO && s == QaItem.Status.OPEN && q.status() != QaItem.Status.CLOSED,
                () -> set("Đổi trạng thái", e -> e.status(s))));
        return m.menu();
    }

    // ------------------------------------------------------------------ the conversation
    private static final String[] TO = {"Nội bộ", "Khách thấy", "Khách nói"};

    private void to(int i) {
        to = i;
        sayTo.setText(TO[i]);
    }

    private javax.swing.JPopupMenu sayMenu() {
        ClusterMenu m = ClusterMenu.popup();
        m.pick("Nội bộ: chỉ nhóm đọc", null, to == 0, () -> to(0));
        m.pick("Khách thấy: có trong file gửi khách", null, to == 1, () -> to(1));
        m.pick("Khách nói: ghi lại lời khách trả lời qua chat", null, to == 2, () -> to(2));
        return m.menu();
    }

    void say() {
        String s = say.getText().strip();
        if (s.isEmpty()) {
            return;
        }
        QaItem.Msg m = new QaItem.Msg(to == 2 ? "Khách hàng" : does.me(), System.currentTimeMillis(), s, to == 2, to > 0);
        say.setText("");
        drafts.remove(ask.item().id());
        set(to == 2 ? "Ghi lời khách" : "Viết thêm vào trao đổi", e -> e.message(m));
    }

    private void talk(QaItem q) {
        String now = q.thread().toString() + ask.mine();
        if (now.equals(threadShown)) {
            return;
        }
        threadShown = now;
        thread.removeAll();
        for (int i = 0; i < q.thread().size(); i++) {
            thread.add(new Said(q.thread().get(i), i));
        }
        if (q.thread().isEmpty()) {
            thread.add(Ui.muted(q.kind() == QaItem.Kind.QA ? "Chưa có trao đổi nào" : "Ghi chú không có trao đổi"));
        }
        thread.revalidate();
        thread.repaint();
    }

    /** One message: who and when, the words below, a line at the left in the colour of who may read it. */
    private final class Said extends JPanel {
        private static final long serialVersionUID = 1L;
        private final transient QaItem.Msg msg;

        Said(QaItem.Msg m, int at) {
            super(new BorderLayout(0, 2));
            msg = m;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(2, Theme.SPACE_3, 2, 0));
            JPanel head = Ui.flow(FlowLayout.LEFT);
            head.setOpaque(false);
            ((FlowLayout) head.getLayout()).setVgap(0);
            head.setBorder(BorderFactory.createEmptyBorder(0, -((FlowLayout) head.getLayout()).getHgap(), 0, 0));
            head.add(Ui.bold(m.by().isEmpty() ? "Không rõ" : m.by()));
            head.add(Ui.muted(themythofcrawl.project.ProjectStore.time(m.atMs())));
            if (m.fromCustomer()) {
                head.add(Pill.badge("Khách nói", t -> t.success));
            } else {
                BarButton b = new BarButton(m.shown() ? TO[1] : TO[0]).look(BarButton.Look.BARE, m.shown() ? t -> t.accent : t -> t.neutral);
                b.setToolTipText(m.shown() ? "Dòng này có trong file gửi khách" : "Chỉ nhóm đọc được dòng này");
                b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
                if (ask.mine()) {
                    b.opens(() -> {
                        ClusterMenu menu = ClusterMenu.popup();
                        menu.pick("Nội bộ: chỉ nhóm đọc", null, !m.shown(), () -> shown(at, m, false));
                        menu.pick("Khách thấy: có trong file gửi khách", null, m.shown(), () -> shown(at, m, true));
                        menu.cluster(Theme.Cluster.DANGER);
                        menu.item("Xóa dòng này", Icons::trash, null, () -> set("Xóa một dòng trao đổi", e -> e.thread(without(ask.item().thread(), at, m, null))));
                        return menu.menu();
                    });
                } else {
                    b.setEnabled(false);
                }
                head.add(b);
            }
            add(head, BorderLayout.NORTH);
            add(WrappedText.body(m.text(), 300), BorderLayout.CENTER);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Theme t = Theme.current();
            g.setColor(msg.fromCustomer() ? t.success.base() : msg.shown() ? t.accent.base() : t.border);
            g.fillRect(0, 0, 3, getHeight());
        }
    }

    private void shown(int at, QaItem.Msg m, boolean on) {
        set("Đổi người đọc", e -> e.thread(without(ask.item().thread(), at, m, new QaItem.Msg(m.by(), m.atMs(), m.text(), false, on))));
    }

    /** {@code m} at {@code at} replaced, or left out; the list as it is when something else stands there by now. */
    static List<QaItem.Msg> without(List<QaItem.Msg> in, int at, QaItem.Msg m, QaItem.Msg by) {
        if (at >= in.size() || !in.get(at).equals(m)) {
            return in;
        }
        List<QaItem.Msg> out = new ArrayList<>(in);
        if (by == null) {
            out.remove(at);
        } else {
            out.set(at, by);
        }
        return out;
    }

    // ------------------------------------------------------------------ pictures
    /** Ctrl+V in a text: a picture goes to the pictures, words where the cursor is. */
    private void pasteInto(JTextComponent c) {
        var words = c.getActionMap().get(DefaultEditorKit.pasteAction);
        c.getActionMap().put(DefaultEditorKit.pasteAction, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                boolean text;
                try {
                    text = Toolkit.getDefaultToolkit().getSystemClipboard().isDataFlavorAvailable(java.awt.datatransfer.DataFlavor.stringFlavor);
                } catch (RuntimeException x) {
                    text = true;
                }
                if (text || !pictures.paste()) {
                    words.actionPerformed(new ActionEvent(c, ActionEvent.ACTION_PERFORMED, DefaultEditorKit.pasteAction));
                }
            }
        });
    }

    private static void key(JComponent c, String stroke, String name, Runnable run) {
        c.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(javax.swing.KeyStroke.getKeyStroke(stroke), name);
        c.getActionMap().put(name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                Ui.runSafe(c, run);
            }
        });
    }

    private final class Pictures implements QaPictures.Does {
        @Override
        public void images(String what, UnaryOperator<List<QaImage>> change) {
            Questions.Ask a = ask;
            if (a != null) {
                does.change(a.item().id(), what, true, e -> e.pictures(change));
            }
        }

        @Override
        public String keep(byte[] picture) {
            return does.keep(ask, picture);
        }

        @Override
        public Function<String, byte[]> reader() {
            Questions.Ask a = ask;
            return name -> a == null ? null : does.picture(a, name);
        }

        @Override
        public void later(String name, Callable<Runnable> work) {
            does.ui().background(name, work, Runnable::run);
        }

        @Override
        public void say(String text) {
            does.ui().flash(text);
        }

        @Override
        public MainPanel ui() {
            return does.ui();
        }
    }

    Questions.Ask ask() {
        return ask;
    }

    String cut(int n) {
        return Text.cut(ask.item().question(), n);
    }
}
