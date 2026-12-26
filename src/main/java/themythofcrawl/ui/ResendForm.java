package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.Timer;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Resends;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ActionEngine.ActionMode;
import themythofcrawl.core.IdSwap;
import themythofcrawl.core.Resend;
import themythofcrawl.core.Text;
import themythofcrawl.core.ValueAt;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.22 "Cách gửi lại" of one API: which way, what makes a new object, where its answer names that, and what goes out then. Every way says what
 * it would do for just this API now. EDT.
 */
final class ResendForm {
    enum Own {
        SAME(null), RAW(Resend.RAW), AUTO(Resend.AUTO), LIVE_ID(Resend.LIVE_ID), RECREATE(Resend.RECREATE), REUSE_200(Resend.REUSE_200);

        final Resend way;

        Own(Resend way) {
            this.way = way;
        }

        static Own of(ActionMode m) {
            for (Own o : values()) {
                if (m != null && o.way != null && o.way.mode == m) {
                    return o;
                }
            }
            return SAME;
        }
    }

    private static final int OFFERS = 10;

    final JPanel panel = new JPanel(new BorderLayout());
    final GateLines.Answers<Own> ways;
    final BarButton api = new BarButton("Chọn API...").glyph(Icons::api);
    final LinkButton find = new LinkButton("Để JCrawl tự tìm", () -> choose(null));
    final WrappedText who = new WrappedText(" ", t -> t.smallFont, t -> t.muted, 600);
    final JTextField at = new JTextField();
    final BarButton places = new BarButton("Lấy từ response").opens(() -> offers().menu());
    final WrappedText read = new WrappedText(" ", t -> t.smallFont, t -> this.misses ? t.warning.text() : t.muted, 600);
    final WrappedText out = new WrappedText(" ", t -> t.monoFont, t -> t.fg, 600);
    final WrappedText note = new WrappedText("", t -> t.smallFont, t -> t.muted, 600);
    final JButton ok = Ui.solidPrimary("Lưu", null, () -> save(false));
    final JButton send = Ui.tonalBtn("Lưu rồi gửi...", t -> Icons.send(t.send.text()), t -> t.send, () -> save(true));
    private final MainPanel ui;
    private final Engine engine;
    private final Resends resends;
    private final ApiGroup g;
    private final List<RoleResult> rows;
    private final Consumer<Runnable> done;
    private final IdSwap ids;
    private final IdSwap.Place on;
    private final List<String> live;
    private final ApiGroup found;
    private final SidePane.Stack stack = new SidePane.Stack(Theme.SPACE_4);
    private final JComponent makerBox, atBox, outBox;
    private final Timer soon = new Timer(200, Ui.safe(e -> look()));
    /** Chosen by hand; null = the one that is found. */
    private ApiGroup maker;
    List<ValueAt.Offer> offers = List.of();
    private boolean misses, ready;
    private int turn;
    /** The new ID that was read from the answer that is kept; null = none. */
    private String made;
    private Runnable close = () -> { }, fit = () -> { };
    private Consumer<String> wrong = s -> { };

    /** {@code done} gets what takes the change back; null = the usual line with "Hoàn tác". */
    static void open(MainPanel ui, ApiGroup g, Collection<RoleResult> targets, Consumer<Runnable> done) {
        ResendForm f = new ResendForm(ui, g, targets, done);
        DialogFrame d = new DialogFrame(ui, "Cách gửi lại", Text.apiLabel(g.gid()) + ", " + g.method() + " " + Text.shortPath(g.path(), 80), 760);
        d.fill(f.panel, 0);
        d.left(f.send, Ui.secondaryBtn("Kho ID...", t -> Icons.idPool(t.fg, 14), () -> IdsForm.open(ui, g)));
        d.right(d.closeButton("Hủy"), f.ok);
        f.close = d::close;
        f.fit = d::fit;
        f.wrong = d::wrong;
        d.dialog.getRootPane().registerKeyboardAction(Ui.safe(e -> f.save(false)), KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.begin(f.ways.first()).show();
    }

    ResendForm(MainPanel ui, ApiGroup g, Collection<RoleResult> targets, Consumer<Runnable> done) {
        this.ui = ui;
        this.engine = ui.engine;
        this.resends = engine.resends();
        this.g = g;
        this.done = done;
        rows = targets == null || targets.isEmpty() ? List.copyOf(engine.defaultTargets(g, true)) : List.copyOf(targets);
        byte[] request = g.bare() ? null : Blob.bytesOf(g.origRequest());
        ids = request == null ? null : engine.actionEngine().ids(g.path(), request);
        on = ids == null ? null : ids.current();
        live = on == null ? List.of() : engine.actionEngine().live(on);
        found = resends.found(g);
        maker = resends.chosen(g);
        ways = new GateLines.Answers<>(List.of(Own.values()), o -> o.way == null ? "Như mọi API" : o.way.label, this::means, o -> changed());
        ways.show(Own.of(g.actionModeOverride()));
        at.setFont(Theme.current().monoFont);
        at.getAccessibleContext().setAccessibleName("ID mới nằm ở");
        at.putClientProperty("JTextField.placeholderText", "Bỏ trống thì JCrawl tự tìm");
        at.setToolTipText("Viết như $.data.id, $.items[0].id, header:Location hoặc regex:\"code\":\"(\\w+)\"");
        api.addActionListener(Ui.safe(e -> ApiChoose.open(ui, "Chọn API tạo bản ghi mới", "Được gọi trước, bằng tài khoản crawl, để có ID mới cho " + Text.apiLabel(g.gid()) + ".", "Chọn API",
                used() != null ? used() : found, x -> x != g && !x.bare() && (x.method().equalsIgnoreCase("POST") || x.method().equalsIgnoreCase("PUT")), this::choose)));
        soon.setRepeats(false);
        makerBox = field("API tạo bản ghi mới", side(api, find), who);
        JPanel where = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        where.setOpaque(false);
        where.add(Ui.high(at), BorderLayout.CENTER);
        where.add(places, BorderLayout.EAST);
        atBox = field("ID mới nằm ở", where, read);
        outBox = field(rows.size() == 1 ? "Request sẽ gửi" : "Request sẽ gửi, bằng " + rows.size() + " tài khoản", out, note);
        for (JComponent c : List.of(field("Khi gửi lại API này", ways, null), makerBox, atBox, outBox)) {
            stack.add(c);
        }
        panel.setOpaque(false);
        panel.add(stack, BorderLayout.CENTER);
        at.setText(used() == null ? "" : used().newIdAt());
        Ui.onType(at, this::typed);
        ready = true;
        changed();
        look();
    }

    private static JComponent side(JComponent a, JComponent b) {
        JPanel p = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        JPanel in = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        p.setOpaque(false);
        in.setOpaque(false);
        in.add(a, BorderLayout.CENTER);
        in.add(b, BorderLayout.EAST);
        p.add(in, BorderLayout.WEST);
        return p;
    }

    private static JComponent field(String words, JComponent c, JComponent below) {
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_1));
        p.setOpaque(false);
        p.add(Ui.bold(words), BorderLayout.NORTH);
        p.add(c, BorderLayout.CENTER);
        if (below != null) {
            p.add(below, BorderLayout.SOUTH);
        }
        return p;
    }

    // ------------------------------------------------------------------ what each way would do
    private static String called(ApiGroup g) {
        return Text.apiLabel(g.gid()) + " " + g.method() + " " + Text.shortPath(g.path(), 60);
    }

    private String id() {
        return Text.cut(on.value(), 40);
    }

    private boolean gone() {
        return on != null && engine.actionEngine().isConsumed(on);
    }

    private String means(Own o) {
        if (!ActionEngine.isActionMethod(g.method())) {
            return o == Own.SAME ? g.method() + " không làm đổi dữ liệu nên luôn được gửi y nguyên, chọn cách nào cũng vậy." : "";
        }
        String next = live.isEmpty() ? "Kho ID chưa có ID nào khác cùng loại" : "Kho ID có " + HistoryPane.number(live.size()) + " ID cùng loại, kế tiếp là " + Text.cut(live.get(0), 40);
        boolean each = rows.size() > 1, post = g.method().equalsIgnoreCase("POST");
        String shared = live.isEmpty() ? next + ", mọi tài khoản dùng chung ID " + (on == null ? "" : id()) + "." : live.size() + 1 < rows.size()
                ? next + ". Chỉ đủ cho " + (live.size() + 1) + " tài khoản, còn lại dùng lại ID " + (on == null ? "" : id()) + "." : "Mỗi tài khoản một ID. " + next + ".";
        String none = "Request này không tác động lên ID nào nên được gửi y nguyên." + (post ? " Site báo trùng thì đổi email, mã, tên đăng nhập rồi gửi lại một lần." : "");
        return switch (o) {
            case SAME -> {
                ActionPolicy p = resends.rule(g);
                yield "Hiện là " + Resend.of(resends.others(g)).label + (p == null ? ", theo Cài đặt." : ", theo luật \"" + Text.cut(p.name(), 60) + "\".");
            }
            case RAW -> on == null ? "Request đi đúng như lúc bắt." : "Request đi đúng như lúc bắt, với ID " + id() + (gone() ? ". ID này đã bị xóa hoặc đã dùng, site có thể trả 404." : ".");
            case AUTO -> on == null ? none : each ? (used() == null ? "Chưa có API tạo nên lấy ID trong Kho ID. " + shared : "Mỗi tài khoản một bản ghi: gọi " + called(used()) + " trước mỗi lần gửi.")
                    : (gone() ? "ID " + id() + " đã dùng nên lấy ID khác. " : "ID " + id() + " còn dùng được nên gửi luôn, site báo lỗi thì thử lại một lần với ID khác. ") + next + (used() == null ? "." : ". Hết ID thì gọi API tạo.");
            case LIVE_ID -> on == null ? none : (each ? "Không gọi API tạo. " + shared : (gone() ? "ID " + id() + " đã dùng nên lấy ID khác. "
                    : "ID " + id() + " còn dùng được nên gửi luôn, site báo lỗi thì thử lại một lần với ID khác. ") + next + ".");
            case RECREATE -> on == null ? "Đổi giá trị các trường không được trùng (email, mã, tên đăng nhập) rồi gửi."
                    : used() != null ? "Lần nào cũng gọi " + called(used()) + " trước, rồi gửi với ID mới" + (each ? ", mỗi tài khoản một bản ghi." : ".")
                    : "Chưa có API tạo nào, chọn ở dưới. Không có thì " + (each ? "lấy ID trong Kho ID. " + shared : "gửi với ID " + id() + ".");
            case REUSE_200 -> g.hasFirstOkSnapshot() ? "Không gửi. Dòng tài khoản crawl hiện lại bản " + g.firstOkStatus() + " đang giữ, vai trò khác giữ nguyên kết quả đang có."
                    : "API này chưa có bản 200 nào nên vẫn được gửi y nguyên.";
        };
    }

    /** Nothing would go out: the kept 200 is shown again. */
    private boolean keeps() {
        return way() == ActionMode.LOCK_2XX && g.hasFirstOkSnapshot() && ActionEngine.isActionMethod(g.method());
    }

    /** The way that would be taken as it is chosen now. */
    ActionMode way() {
        Own o = ways.picked();
        return o == null || o.way == null ? resends.others(g) : o.way.mode;
    }

    ApiGroup used() {
        return maker != null ? maker : found;
    }

    // ------------------------------------------------------------------ what is chosen
    void choose(ApiGroup x) {
        maker = x == found ? null : x;
        at.setText(used() == null ? "" : used().newIdAt());
        changed();
        look();
    }

    private void typed() {
        if (ready) {
            changed();
            soon.restart();
        }
    }

    /** Everything that is known without reading a file. */
    private void changed() {
        if (!ready) {
            return;
        }
        boolean makes = on != null && (way() == ActionMode.PRODUCER_RECREATE || way() == ActionMode.AUTO_SMART);
        ways.show(ways.picked());
        makerBox.setVisible(makes);
        atBox.setVisible(makes && used() != null);
        ApiGroup u = used();
        api.setText(u == null ? "Chọn API..." : called(u));
        find.setVisible(maker != null);
        who.setText(u == null ? "Không thấy API nào tạo ra bản ghi loại này. Chọn một API POST, hoặc crawl thêm trang có nút tạo mới." : maker != null ? "Bạn chọn. Được gọi bằng tài khoản crawl."
                : "JCrawl tự tìm thấy vì cùng loại bản ghi. Được gọi bằng tài khoản crawl.");
        String no = atBox.isVisible() ? ValueAt.wrong(at.getText()) : null;
        ok.setEnabled(no == null);
        send.setEnabled(no == null && !g.bare() && !keeps());
        send.setToolTipText(g.bare() ? "Chưa có request" : keeps() ? "Cách này không gửi gì tới site" : null);
        wrong.accept("");
        out.setText(goes());
        outBox.setVisible(!g.bare());
        panel.revalidate();
        fit.run();
    }

    /** The answer of the API that makes a new one, as it was captured: which IDs it has, and the one that would be taken. */
    private void look() {
        int now = ++turn;
        ApiGroup u = used();
        String expr = at.getText().trim(), no = ValueAt.wrong(expr);
        if (u == null) {
            offers = List.of();
            made = null;
            return;
        }
        ui.background("dialog-resend", () -> {
            byte[] answer = Blob.bytesOf(u.origResponse());
            return new Object[] {ValueAt.offers(answer), answer == null ? null : expr.isEmpty() ? resends.newId(g, u, answer, "") : ValueAt.id(answer, expr), answer != null};
        }, o -> {
            if (now != turn) {
                return;
            }
            @SuppressWarnings("unchecked")
            List<ValueAt.Offer> l = (List<ValueAt.Offer>) o[0];
            offers = l;
            made = (String) o[1];
            misses = no != null || made == null;
            String of = "Response đang lưu của " + Text.apiLabel(u.gid());
            read.setText(no != null ? no + "." : !((Boolean) o[2]) ? "Chưa có response nào của " + Text.apiLabel(u.gid()) + " để đọc thử." : made != null ? of + " có ID mới là " + Text.cut(made, 60) + "."
                    : of + (expr.isEmpty() ? " không nói rõ ID mới. Chọn chỗ có ID, không thì request đi với ID cũ." : " không có ID nào ở chỗ này. Request sẽ đi với ID cũ."));
            places.setEnabled(!offers.isEmpty());
            out.setText(goes());
            read.revalidate();
            fit.run();
        });
    }

    ClusterMenu offers() {
        ClusterMenu m = ClusterMenu.popup();
        m.pick("JCrawl tự tìm", null, at.getText().isBlank(), () -> at.setText(""));
        for (ValueAt.Offer o : offers.subList(0, Math.min(OFFERS, offers.size()))) {
            m.pick(Text.cut(o.expr(), 60), Text.cut(o.value(), 30), o.expr().equals(at.getText().trim()), () -> at.setText(o.expr()));
        }
        return m;
    }

    /** What the site would get, line by line. */
    private String goes() {
        note.setText("");
        if (g.bare()) {
            return " ";
        }
        ActionMode m = way();
        if (keeps()) {
            return "Không gửi gì";
        }
        String line = g.method() + " ";
        if (on == null || m == ActionMode.NONE || m == ActionMode.LOCK_2XX || !ActionEngine.isActionMethod(g.method())) {
            return line + g.path();
        }
        boolean each = rows.size() > 1, may = used() != null && m != ActionMode.LIVE_ID_POOL;
        boolean makes = may && (each || m == ActionMode.PRODUCER_RECREATE || gone() && live.isEmpty());
        boolean next = !makes && !live.isEmpty() && (each || m != ActionMode.PRODUCER_RECREATE && gone());
        if (!next && !makes) {
            return line + g.path();
        }
        byte[] with = ids.put(ids.with(on), next ? live.get(0) : made == null ? "ID-MOI" : made);
        String s = new String(with, 0, Math.min(with.length, 16_384), StandardCharsets.UTF_8);
        int a = s.indexOf(' ') + 1, b = s.indexOf(" HTTP/", a);
        note.setText((each ? "Mỗi tài khoản một lần như vậy, với ID khác nhau. " : "")
                + (!makes ? "" : made == null ? "ID-MOI là ID mà API tạo trả về." : "ID " + Text.cut(made, 40) + " là ví dụ, lấy từ response đang lưu của " + Text.apiLabel(used().gid()) + "."));
        return (makes ? used().method().toUpperCase(Locale.ROOT) + " " + Text.cut(used().path(), 300) + "\n" : "") + line + Text.cut(s.substring(a, b < 0 ? s.length() : b), 400);
    }

    // ------------------------------------------------------------------ keeping it
    void save(boolean andSend) {
        if (!ok.isEnabled()) {
            wrong.accept(ValueAt.wrong(at.getText()));
            return;
        }
        if (engine.group(g.gid()) != g) {
            close.run();
            ui.flash("API này không còn trên cây");
            return;
        }
        Own o = ways.picked();
        Resends.Change c = resends.set(g, o == null || o.way == null ? null : o.way.mode, maker, atBox.isVisible() ? at.getText() : null);
        close.run();
        if (!c.none()) {
            Runnable back = back(ui, c);
            if (done != null) {
                done.accept(back);
            } else {
                ui.undoable("Đã lưu cách gửi lại của " + Text.apiLabel(g.gid()), back);
            }
        }
        if (andSend) {
            SiteSend.send(ui, SiteSend.Plan.of(g, rows));
        }
    }

    static Runnable back(MainPanel ui, Resends.Change c) {
        return () -> {
            if (!c.back()) {
                ui.flash("Chỗ nào đã đổi lại sau đó thì giữ nguyên");
            }
        };
    }
}
