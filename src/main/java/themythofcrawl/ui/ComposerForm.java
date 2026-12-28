package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ActionEngine.ActionMode;
import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.RawHttp;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Clock;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.Service;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "Soạn request": a request is typed, sent as it stands or with the login of one or more roles, and every answer is kept in a list
 * below. Nothing of it reaches the API until "Lưu vào API ..." is pressed, and that can be undone. What is typed is never written over by an
 * answer; a window closed half way opens again with it. EDT.
 */
final class ComposerForm {
    /** What was typed and not kept, until Burp is closed: in memory only, it holds logins. */
    static final class Desk {
        private byte[] typed;
        private String address;
        private Set<String> who = Set.of(TYPED);
        private DialogFrame open;
    }

    /** One send, or (first line) what the API has now. */
    record Sent(long at, String by, Service to, byte[] request, byte[] response, Integer status, int length, long ms, String error, String note) {
    }

    /** Sent as typed, with no login put in. */
    static final String TYPED = "\u0000";
    static final String CRAWL = "\u0001";
    private static final String AS_TYPED = "Đúng như đang soạn";
    static final int MOST = 60;
    private static final Pattern ADDRESS = Pattern.compile("(?i)(?:(https?)://)?(\\[[0-9a-f:.%]+\\]|[^\\s/?#:@\\[\\]\\\\]+)(?::(\\d{1,5}))?(?:[/?#]\\S*)?");
    private static final Pattern HOST = Pattern.compile("(?im)^(Host)[ \\t]*:[ \\t]*([^\\r\\n]*?)[ \\t]*$");

    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_2));
    final BarButton who = new BarButton("đúng như đang soạn").before("Gửi bằng").glyph(Icons::role);
    final BarButton ids = new BarButton("giữ nguyên").before("ID").glyph(Icons::idPool);
    final JTextField address = new JTextField();
    final BarButton more = new BarButton("Thao tác").glyph(Icons::menu);
    final BarButton pretty = new BarButton("Định dạng JSON").glyph(Icons::codeBraces);
    final JLabel got = new JLabel(" ");
    final SegmentedToggle part = new SegmentedToggle(
            SegmentedToggle.Option.of("Response", "Trả lời của lần gửi đang bôi ở bảng dưới", t -> t.accent, null),
            SegmentedToggle.Option.of("Request đã gửi", "Đúng những gì đã tới site ở lần gửi đang bôi", t -> t.accent, null));
    final GroupTable sends = new GroupTable("Các lần gửi", () -> picked());
    final WrappedText line = new WrappedText(" ", t -> t.baseFont, t -> tone(t), 700);
    final JButton save = Ui.secondaryBtn("Lưu", t -> Icons.save(t.fg, 14), () -> save());
    final JButton fresh = Ui.secondaryBtn("Lưu thành API mới", t -> Icons.plus(t.fg), () -> saveNew());
    final JButton repeater = Ui.secondaryBtn("Mở trong Repeater", t -> Icons.repeater(t.fg), () -> toRepeater(ready()));
    final JButton stop = Ui.secondaryBtn("Dừng", t -> Icons.stop(t.fg, 14), () -> stop());
    final JButton go = Ui.solidSend("Gửi", t -> Icons.send(t.send.onSolid()), () -> send());

    private final MainPanel ui;
    private final Engine engine;
    private final ApiGroup api;
    private final RoleResult row;
    private final Desk desk;
    private final byte[] start;
    private final UiHost.Viewer req, resp, was;
    private final JPanel link = new JPanel(new BorderLayout());
    private final List<Sent> list = new ArrayList<>();
    private byte[] base;
    private Set<String> chosen = new LinkedHashSet<>(List.of(TYPED));
    private ActionMode mode = ActionMode.NONE;
    private boolean fix = true;
    private Function<Theme, Theme.Token> tone;
    private volatile boolean running, stopping;
    private Runnable after = () -> { };
    private DialogFrame frame;
    /** V_16.24: the request that is written and what came back. */
    TwoSides pair;
    private JSplitPane all;
    private JScrollPane sent;

    ComposerForm(MainPanel ui, ApiGroup api, RoleResult row) {
        this.ui = ui;
        this.api = api;
        this.row = row == null ? api.origResult() : row;
        engine = ui.engine;
        desk = desk(ui, api, this.row);
        byte[] b = engine.editedRequestOf(api, this.row);
        start = b == null ? new byte[0] : b;
        req = ui.host.requestViewer(true);
        resp = ui.host.responseViewer();
        was = ui.host.requestViewer(false);
        build();
        save.setText("Lưu vào " + Text.apiLabel(api.gid()));
        save.setToolTipText(this.row.original() ? "Request này thay cho request của tài khoản crawl. Response lưu kèm khi nó đúng là trả lời của request này" : "Request này dùng riêng cho " + this.row.roleName());
        fresh.setToolTipText("Thành một API riêng ở " + api.branch() + ", API này giữ nguyên");
        byte[] have = engine.responseOf(api, this.row);
        if (have != null) {
            list.add(new Sent(this.row.responseBlob() == null ? time(api) : this.row.at(), "Đang lưu", api.service(), engine.shownRequestOf(api, this.row), have, HttpBytes.statusCode(have),
                    HttpBytes.bodyLength(have), 0, "", this.row.original() ? "của tài khoản crawl" : "của " + this.row.roleName()));
        }
        boolean draft = desk.typed != null;
        put(draft ? desk.typed : start);
        address.setText(draft && desk.address != null ? desk.address : words(api.service()));
        if (draft) {
            chosen = new LinkedHashSet<>(desk.who);
        }
        table();
        told();
        if (draft) {
            say("Đây là bản đang soạn dở từ lần trước.", null, "Bỏ, lấy lại request đang lưu", this::reset);
        }
    }

    private static long time(ApiGroup g) {
        Exchange x = g.exchange();
        return x == null ? 0 : x.timeMs();
    }

    private static Desk desk(MainPanel ui, ApiGroup g, RoleResult r) {
        return ui.composing.computeIfAbsent(g, k -> new java.util.HashMap<>()).computeIfAbsent(r.original() ? "" : Text.nz(r.roleKey()), k -> new Desk());
    }

    private java.awt.Color tone(Theme t) {
        return tone == null ? t.muted : tone.apply(t).text();
    }

    // ------------------------------------------------------------------ the parts
    private static final class Room extends JPanel implements OneRow.Elastic {
        private static final long serialVersionUID = 1L;

        Room(JComponent c) {
            super(new BorderLayout(Theme.SPACE_1, 0));
            setOpaque(false);
            add(c, BorderLayout.CENTER);
        }

        @Override
        public int leastWidth() {
            return Theme.current().scaled(190);
        }

        @Override
        public int bestWidth() {
            return Theme.current().scaled(380);
        }
    }

    private void build() {
        panel.setOpaque(false);
        address.getAccessibleContext().setAccessibleName("Gửi tới địa chỉ");
        address.setToolTipText("Địa chỉ request được gửi tới, ví dụ https://api.example.com hoặc http://10.0.0.5:8080");
        address.addActionListener(Ui.safe(e -> told()));                 // Enter in the field does not press a button of the window
        Ui.onType(address, this::told);
        who.opens(() -> accounts().menu());
        who.setToolTipText("Request đang soạn được gửi bằng đăng nhập của ai");
        ids.opens(() -> identity().menu());
        ids.setToolTipText("ID trong request được giữ hay đổi trước khi gửi");
        more.opens(() -> tools().menu());
        pretty.addActionListener(Ui.safe(e -> format()));
        pretty.setToolTipText("Xuống dòng body JSON cho dễ đọc, nội dung không đổi");
        Room to = new Room(Ui.high(address));
        JLabel l = Ui.muted("Tới");
        l.setLabelFor(address);
        to.add(l, BorderLayout.WEST);
        OneRow top = new OneRow(44);
        top.left(who, ids).middle(to).right(more);
        top.want(ids, ActionEngine.isActionMethod(api.method()));
        JPanel bar = ListPage.framed(top, t -> t.surfaceAlt);

        OneRow left = new OneRow(TwoSides.ROW), right = new OneRow(TwoSides.ROW);
        left.left(Ui.bold("Request đang soạn")).right(pretty);
        got.setMinimumSize(new Dimension(60, 1));
        part.setFixedHeight(Theme.CONTROL);
        part.onChange(i -> answer());
        right.middle(got).right(part);
        JPanel ends = new JPanel(new java.awt.CardLayout());
        ends.add(resp.component(), "0");
        ends.add(was.component(), "1");
        pair = new TwoSides(ui.pairLook(PairLook.COMPOSER), left, req.component(), right, ends);
        left.squeeze("tools", pair.which).squeeze("json", pretty).fold("way", pair.turn, pair.zoom);
        right.squeeze("tools", pair.which).fold("words", got).fold("way", pair.turn, pair.zoom);
        pair.setMinimumSize(new Dimension(100, Theme.current().scaled(180)));

        sends.columns(List.of(new Column("Giờ", 96, 80, 130), new Column("Gửi bằng", 200, 110, 280), new Column("Mã", 56, 48, 70), new Column("Độ dài", 84, 70, 110),
                new Column("Thời gian", 88, 74, 110), new Column("Ghi chú", 260, 120, 0)));
        sends.table.setSelectionMode(javax.swing.ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        Ui.onPopup(sends.table, e -> menu().menu().show(sends.table, e.getX(), e.getY()));
        JScrollPane below = sent = MainPanel.scroll(sends.table);
        below.setBorder(BorderFactory.createEmptyBorder());
        below.setPreferredSize(new Dimension(200, Theme.current().scaled(134)));
        below.setMinimumSize(new Dimension(100, Theme.current().scaled(64)));
        all = new JSplitPane(JSplitPane.VERTICAL_SPLIT, pair, below);
        all.setResizeWeight(0.8);
        grip = all.getDividerSize();
        all.setBorder(BorderFactory.createEmptyBorder());
        pair.grows(() -> !sent.isVisible(), this::large);
        pair.keys(panel);
        JPanel box = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            public void updateUI() {
                super.updateUI();
                setBorder(BorderFactory.createLineBorder(Theme.current().border));
            }
        };
        box.add(bar, BorderLayout.NORTH);
        box.add(all, BorderLayout.CENTER);
        box.setPreferredSize(new Dimension(Theme.current().scaled(900), Theme.current().scaled(560)));
        box.setMinimumSize(new Dimension(100, Theme.current().scaled(300)));
        panel.add(box, BorderLayout.CENTER);
        JPanel words = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        words.setOpaque(false);
        words.add(line, BorderLayout.CENTER);
        link.setOpaque(false);
        words.add(link, BorderLayout.EAST);
        panel.add(words, BorderLayout.SOUTH);
        stop.setVisible(false);
        go.setToolTipText("Gửi tới site (Ctrl+Enter)");
    }

    /** The list of what was sent gives its room to the messages, and gets it back as it was. */
    private void large(boolean on) {
        if (on == sent.isVisible()) {
            if (on) {
                had = all.getDividerLocation();
            }
            sent.setVisible(!on);
            all.setDividerSize(on ? 0 : grip);
            if (!on && had > 0) {
                all.setDividerLocation(had);
            }
            all.revalidate();
        }
    }

    private int had, grip;

    // ------------------------------------------------------------------ what is typed
    private void put(byte[] b) {
        base = b;
        req.show(to() == null ? api.service() : to(), b);
    }

    /** Exactly what stands in the editor. */
    byte[] typed() {
        byte[] b = req.edited();
        return b == null ? base : b;
    }

    /** What would go out: with the headers put right, unless that is switched off. */
    byte[] ready() {
        return fix ? RawHttp.length(RawHttp.wire(typed())) : typed();
    }

    boolean changed() {
        return !Arrays.equals(typed(), start) || !words(api.service()).equals(address.getText().trim());
    }

    static String words(Service s) {
        return s == null ? "" : s.protocol() + "://" + s.hostLabel();
    }

    /** null = this is no address. */
    Service to() {
        return address(address.getText(), api.service());
    }

    static Service address(String text, Service was) {
        String s = Text.nz(text).trim();
        if (was != null && s.equals(words(was))) {
            return was;
        }
        Matcher m = ADDRESS.matcher(s);
        if (!m.matches()) {
            return null;
        }
        int port = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
        if (m.group(3) != null && (port < 1 || port > 65535)) {
            return null;
        }
        boolean secure = m.group(1) != null ? m.group(1).equalsIgnoreCase("https") : port != 80 && (port == 443 || was == null || was.secure());
        String host = m.group(2);
        return new Service(host.startsWith("[") ? host.substring(1, host.length() - 1) : host, port == 0 ? secure ? 443 : 80 : port, secure);
    }

    /** The Host header, null = there is none. */
    static String host(byte[] raw) {
        Matcher m = HOST.matcher(new String(raw, 0, HttpBytes.bodyOffset(raw), StandardCharsets.ISO_8859_1));
        return m.find() ? m.group(2) : null;
    }

    static byte[] withHost(byte[] raw, String host) {
        int at = HttpBytes.bodyOffset(raw);
        Matcher m = HOST.matcher(new String(raw, 0, at, StandardCharsets.ISO_8859_1));
        if (!m.find()) {
            return raw;
        }
        byte[] now = host.getBytes(StandardCharsets.ISO_8859_1);
        byte[] out = new byte[raw.length - (m.end(2) - m.start(2)) + now.length];
        System.arraycopy(raw, 0, out, 0, m.start(2));
        System.arraycopy(now, 0, out, m.start(2), now.length);
        System.arraycopy(raw, m.end(2), out, m.start(2) + now.length, raw.length - m.end(2));
        return out;
    }

    /** Another text in the editor (and another address), and the way back to what stood there. */
    private void swap(byte[] b, String to, String said, String back) {
        byte[] old = typed();
        String at = address.getText();
        address.setText(to);
        put(b);
        say(said, null, back, () -> {
            put(old);
            address.setText(at);
            told();
        });
    }

    void format() {
        byte[] b = typed(), out = RawHttp.pretty(b);
        if (out == null) {
            say("Request này không có body JSON.", null, null, null);
        } else if (Arrays.equals(out, b)) {
            say("Body JSON đã xuống dòng sẵn.", null, null, null);
        } else {
            swap(out, address.getText(), "Đã định dạng body JSON.", "Hoàn tác");
        }
    }

    void reset() {
        swap(start, words(api.service()), "Đã trở lại như lúc mở.", "Lấy lại bản vừa bỏ");
    }

    // ------------------------------------------------------------------ by whom
    private List<Role> roles() {
        return engine.roles().all();
    }

    private List<String> on() {
        return engine.roles().enabled().stream().map(Role::name).toList();
    }

    void by(Set<String> who) {
        chosen = new LinkedHashSet<>(who.isEmpty() ? Set.of(TYPED) : who);
        told();
    }

    Set<String> by() {
        return chosen;
    }

    private String name(String key) {
        return key.equals(TYPED) ? "đúng như đang soạn" : key.equals(CRAWL) ? "tài khoản crawl" : key;
    }

    ClusterMenu accounts() {
        ClusterMenu m = ClusterMenu.popup().head("Gửi request đang soạn bằng", "Đăng nhập của vai trò được đặt vào request").cluster(Theme.Cluster.ROLE);
        one(m, AS_TYPED, null, Set.of(TYPED));
        if (!engine.originalProfile().rules().isEmpty()) {
            one(m, "Đăng nhập của tài khoản crawl", null, Set.of(CRAWL));
        }
        Set<String> dead = new java.util.HashSet<>(ui.roles.expiredEnabledRoles());
        List<Role> all = roles();
        ClusterMenu single = all.size() > 6 ? m.sub("Một vai trò", Icons::role) : m;
        for (Role r : all) {
            one(single, r.name(), dead.contains(r.name()) ? "hết hạn" : r.enabled() ? null : "đang tắt", Set.of(r.name()));
        }
        List<String> on = on();
        if (on.size() > 1) {
            one(m, "Mọi vai trò đang bật", on.size() + " request", new LinkedHashSet<>(on));
        }
        if (all.size() > 1) {
            ClusterMenu many = m.sub("Chọn nhiều vai trò", Icons::users);
            for (Role r : all) {
                ClusterMenu.stays(many.check(r.name(), chosen.contains(r.name()), v -> {
                    Set<String> s = new LinkedHashSet<>(chosen);
                    s.remove(TYPED);
                    s.remove(CRAWL);
                    if (v) {
                        s.add(r.name());
                    } else {
                        s.remove(r.name());
                    }
                    by(s);
                }));
            }
        }
        return m;
    }

    private void one(ClusterMenu m, String text, String hint, Set<String> who) {
        m.pick(text, hint, chosen.equals(who), () -> by(who));
    }

    ClusterMenu identity() {
        ClusterMenu m = ClusterMenu.popup().head("ID trong request", "Dùng khi bản ghi đã bị xóa hoặc chỉ dùng được một lần").cluster(Theme.Cluster.SEND);
        m.pick("Giữ nguyên", null, mode == ActionMode.NONE, () -> mode(ActionMode.NONE));
        m.pick("Đổi sang ID còn dùng được", "lấy trong Kho ID", mode == ActionMode.LIVE_ID_POOL, () -> mode(ActionMode.LIVE_ID_POOL));
        m.pick("Tạo bản ghi mới trước rồi gửi", "gọi thêm API tạo", mode == ActionMode.PRODUCER_RECREATE, () -> mode(ActionMode.PRODUCER_RECREATE));
        return m;
    }

    void mode(ActionMode m) {
        mode = m;
        told();
    }

    ClusterMenu tools() {
        ClusterMenu m = ClusterMenu.popup().cluster(Theme.Cluster.ARRANGE);
        m.item("Định dạng JSON", Icons::codeBraces, this::format);
        m.check("Tự sửa Content-Length", "cả xuống dòng header", fix, v -> {
            fix = v;
            say(v ? "Header được sửa cho đúng độ dài body trước khi gửi." : "Gửi đúng từng byte đang gõ, header sai cũng để nguyên.", null, null, null);
        });
        boolean same = !changed();
        m.cluster(Theme.Cluster.VIEW);
        m.item("So với lúc mở...", Icons::compare, same ? "chưa sửa gì" : null, !same, () -> compare("Lúc mở", part(start, null, api.service()), "Đang soạn", part(typed(), null, to())));
        m.item("Trở lại như lúc mở", Icons::undo, same ? "chưa sửa gì" : null, !same, this::reset);
        return m;
    }

    private static Exchange part(byte[] request, byte[] response, Service s) {
        return new Exchange(s, "", "", Blob.of(request), response == null ? null : Blob.of(response), null, null, 0, null);
    }

    private void compare(String a, Exchange x, String b, Exchange y) {
        ComparePane p = new ComparePane(ui.uiPrefs, a, b);
        p.show(x, "", y, "");
        p.setPreferredSize(new Dimension(Theme.current().scaled(900), Theme.current().scaled(480)));
        DialogFrame f = new DialogFrame(ui, frame, "So hai bản", a + " và " + b.substring(0, 1).toLowerCase(Locale.ROOT) + b.substring(1), 960);
        f.fill(p, 0);
        f.shrinks().right(f.closeButton("Đóng")).show();
    }

    // ------------------------------------------------------------------ words
    /** The sentence below, a link at its end; it stays until something else is done. */
    private void say(String text, Function<Theme, Theme.Token> tone, String action, Runnable run) {
        this.tone = tone;
        line.setText(text);
        link.removeAll();
        if (action != null) {
            LinkButton b = new LinkButton(action, () -> Ui.runSafe(link, run));
            JPanel p = Ui.flow(FlowLayout.RIGHT, b);
            p.setBorder(BorderFactory.createEmptyBorder(-4, 0, 0, 0));
            link.add(p, BorderLayout.NORTH);
        }
        panel.revalidate();
        panel.repaint();
    }

    String said() {
        return line.getText();
    }

    LinkButton action() {
        return link.getComponentCount() == 0 ? null : (LinkButton) ((JPanel) link.getComponent(0)).getComponent(0);
    }

    private void told() {
        Service s = to();
        int n = chosen.size();
        who.setText(n == 1 ? name(chosen.iterator().next()) : n + " vai trò");
        ids.setText(mode == ActionMode.LIVE_ID_POOL ? "lấy trong Kho ID" : mode == ActionMode.PRODUCER_RECREATE ? "tạo mới trước" : "giữ nguyên");
        go.setText(running ? "Đang gửi" : n == 1 ? "Gửi" : "Gửi " + n + " request");
        go.setEnabled(!running && s != null);
        repeater.setEnabled(s != null);
        save.setEnabled(s != null);
        fresh.setEnabled(s != null);
        stop.setVisible(running);
        if (s == null) {
            say("Địa chỉ gửi tới chưa đúng. Ví dụ: https://api.example.com hoặc http://10.0.0.5:8080", t -> t.danger, null, null);
            return;
        }
        byte[] now = typed();
        String host = host(now);
        if (!s.equals(api.service()) && host != null && !host.equalsIgnoreCase(s.hostLabel())) {
            say("Header Host vẫn ghi " + host + ", khác địa chỉ gửi tới.", t -> t.warning, "Sửa header Host", () -> swap(withHost(typed(), s.hostLabel()), address.getText(), "Đã sửa header Host.", "Hoàn tác"));
            return;
        }
        List<String> dead = ui.roles.expiredEnabledRoles().stream().filter(chosen::contains).toList();
        if (!dead.isEmpty()) {
            say((dead.size() == 1 ? dead.get(0) : dead.size() + " vai trò") + " đã hết hạn đăng nhập, gửi sẽ bị từ chối.", t -> t.warning, "Lấy đăng nhập mới", ui.roles::openExpired);
            return;
        }
        say((chosen.contains(TYPED) ? "Gửi đúng request đang soạn." : n == 1 ? "Đăng nhập của " + name(chosen.iterator().next()) + " được đặt vào request đang soạn."
                : "Mỗi vai trò một request, đăng nhập của vai trò đó được đặt vào request đang soạn.")
                + (mode == ActionMode.PRODUCER_RECREATE ? " Trước đó gọi API tạo để có bản ghi mới." : "")
                + " Kết quả nằm ở bảng trên, chưa lưu vào " + Text.apiLabel(api.gid()) + ".", null, null, null);
    }

    // ------------------------------------------------------------------ sending
    private String wrong(byte[] raw) {
        String[] l = Text.requestLine(raw);
        return raw.length == 0 ? "Request đang trống." : l == null || !l[0].matches("[A-Za-z][A-Za-z0-9_-]*") ? "Dòng đầu của request phải có dạng: GET /duong/dan HTTP/1.1" : null;
    }

    void send() {
        if (running) {
            return;
        }
        Service s = to();
        byte[] raw = ready();
        String bad = s == null ? null : wrong(raw);
        if (s == null || bad != null) {
            if (bad != null) {
                say(bad, t -> t.danger, null, null);
            }
            return;
        }
        List<String> names = new ArrayList<>();
        List<Role> by = new ArrayList<>();
        for (String k : order()) {
            Role r = k.equals(TYPED) ? null : k.equals(CRAWL) ? engine.originalProfile() : roles().stream().filter(x -> x.name().equals(k)).findFirst().orElse(null);
            if (r != null || k.equals(TYPED)) {
                names.add(k.equals(TYPED) ? AS_TYPED : k.equals(CRAWL) ? "Tài khoản crawl" : k);
                by.add(r);
            }
        }
        if (by.isEmpty()) {
            say("Vai trò đã chọn không còn nữa. Chọn lại ở nút Gửi bằng.", t -> t.danger, null, null);
            return;
        }
        ActionMode m = mode;
        int gap = Math.max(0, engine.config().sendDelayMs);
        running = true;
        stopping = false;
        told();
        say(by.size() == 1 ? "Đang gửi..." : "Đang gửi 1/" + by.size() + "...", null, null, null);
        ui.background("dialog-composer", () -> {
            int n = 0;
            try {
                for (; n < by.size() && !stopping; n++) {
                    if (n > 0 && !pause(gap)) {
                        break;
                    }
                    int at = n;
                    if (n > 0) {
                        SwingUtilities.invokeLater(() -> say("Đang gửi " + (at + 1) + "/" + by.size() + "...", null, null, null));
                    }
                    Sent x = once(names.get(n), s, raw, by.get(n), m);
                    SwingUtilities.invokeLater(() -> add(x));
                }
            } catch (RuntimeException ex) {
                engine.log("Soạn request: gửi bị lỗi: " + ex, api.gid());
            }
            return n;
        }, n -> {
            running = false;
            told();
            if (n < by.size()) {
                say("Đã dừng, gửi " + n + "/" + by.size() + " request.", t -> t.warning, null, null);
            }
        });
    }

    /** The same gap between two requests as everywhere; false = stopped meanwhile. */
    private boolean pause(int ms) throws InterruptedException {
        for (int left = ms; left > 0 && !stopping; left -= 100) {
            Thread.sleep(Math.min(100, left));
        }
        return !stopping;
    }

    private Sent once(String by, Service s, byte[] raw, Role r, ActionMode m) {
        String before = api.activeIdNote();
        Engine.AdHocSendResult x = engine.sendAdHocRequest(s, raw, r, api, m);
        String note = m != ActionMode.NONE && !Objects.equals(before, api.activeIdNote()) ? Text.nz(api.activeIdNote()) : "";
        return new Sent(System.currentTimeMillis(), by, s, x.requestSent(), x.response(), x.status(), x.bodyLength(), x.elapsedMs(), Text.nz(x.error()),
                note.isEmpty() && !s.equals(api.service()) ? "tới " + words(s) : note);
    }

    void stop() {
        stopping = true;
    }

    /** As typed first, then the crawl account, then the roles in their order. */
    private List<String> order() {
        List<String> l = new ArrayList<>();
        for (String k : List.of(TYPED, CRAWL)) {
            if (chosen.contains(k)) {
                l.add(k);
            }
        }
        roles().stream().map(Role::name).filter(chosen::contains).forEach(l::add);
        return l;
    }

    // ------------------------------------------------------------------ the list of sends
    private int turns;

    private void add(Sent x) {
        boolean follow = sends.current() == null || sends.current().equals(newest());
        list.add(x);
        turns++;
        while (list.size() > MOST) {
            list.remove(list.get(0).by().equals("Đang lưu") ? 1 : 0);
            gone++;
        }
        String was = sends.current();
        table();
        sends.pick(follow ? newest() : was);
        picked();
    }

    /** How many lines were left out at the top, so that a line keeps its name. */
    private int gone;

    private String newest() {
        return list.isEmpty() ? null : id(list.size() - 1);
    }

    private String id(int i) {
        return i == 0 && list.get(0).by().equals("Đang lưu") ? "0" : String.valueOf(i + gone);
    }

    private Sent at(String id) {
        for (int i = 0; id != null && i < list.size(); i++) {
            if (id(i).equals(id)) {
                return list.get(i);
            }
        }
        return null;
    }

    List<Sent> list() {
        return list;
    }

    private void table() {
        List<Line> l = new ArrayList<>();
        for (int i = list.size() - 1; i >= 0; i--) {
            Sent x = list.get(i);
            boolean kept = x.by().equals("Đang lưu");
            l.add(new Line(id(i), "", List.of(Cell.of(x.at() <= 0 ? "" : Clock.hms(x.at())).by(x.at()), Cell.of(x.by()),
                    x.status() == null ? Cell.in("Lỗi", t -> t.danger) : Cell.status(x.status()),
                    Cell.number(x.response() == null ? "" : HistoryPane.number(x.length()), x.length()),
                    Cell.number(kept ? "" : HistoryPane.number((int) Math.min(Integer.MAX_VALUE, x.ms())) + " ms", x.ms()), Cell.of(x.status() == null ? x.error() : x.note())), null));
        }
        sends.show(l);
        if (sends.current() == null && !list.isEmpty()) {
            sends.pick(newest());
            picked();
        }
        if (list.isEmpty()) {
            picked();
        }
    }

    /** By a role, whose name is written as it is. */
    private static boolean named(Sent x) {
        return !List.of("Đang lưu", AS_TYPED, "Tài khoản crawl").contains(x.by());
    }

    private Sent shown;
    private boolean first = true;

    private void picked() {
        Sent x = at(sends.current());
        if (x == shown && !first) {
            return;
        }
        first = false;
        shown = x;
        answer();
    }

    private void answer() {
        Sent x = shown;
        Theme t = Theme.current();
        boolean sent = part.selectedIndex() == 1;
        JPanel ends = (JPanel) resp.component().getParent();
        ((java.awt.CardLayout) ends.getLayout()).show(ends, sent ? "1" : "0");
        got.setForeground(x == null ? t.muted : x.status() == null ? t.danger.text() : t.statusColor(x.status()));
        got.setText(x == null ? "Chưa có response. Bấm Gửi hoặc Ctrl+Enter" : x.status() == null ? "Lỗi: " + x.error()
                : x.status() + ", " + HistoryPane.number(x.length()) + " byte" + ", " + (named(x) ? x.by() : x.by().substring(0, 1).toLowerCase(Locale.ROOT) + x.by().substring(1)));
        got.setToolTipText(got.getText());
        if (sent) {
            was.show(x == null ? api.service() : x.to(), x == null || x.request() == null ? new byte[0] : x.request());
        } else {
            resp.show(x == null ? api.service() : x.to(), x == null || x.response() == null ? new byte[0] : x.response());
        }
    }

    ClusterMenu menu() {
        List<Sent> l = sends.pickedIds().stream().map(this::at).filter(Objects::nonNull).toList();
        ClusterMenu m = ClusterMenu.popup();
        if (l.size() == 2) {
            Sent a = l.get(1), b = l.get(0);
            m.head("2 lần gửi").cluster(Theme.Cluster.VIEW);
            m.item("So hai lần gửi...", Icons::compare, () -> compare(title(a), part(a.request(), a.response(), a.to()), title(b), part(b.request(), b.response(), b.to())));
            return m;
        }
        if (l.size() != 1 || l.get(0).request() == null) {
            return m.note(l.isEmpty() ? "Chưa có lần gửi nào" : l.size() == 1 ? "Lần này không có request" : "Bôi một dòng, hoặc hai dòng để so");
        }
        Sent x = l.get(0);
        m.head(title(x)).cluster(Theme.Cluster.ARRANGE);
        m.item("Soạn tiếp từ request này", Icons::edit, () -> swap(x.request(), words(x.to()),
                "Đang soạn từ request đã gửi" + (x.at() > 0 ? " lúc " + Clock.hms(x.at()) : "") + ".", "Lấy lại bản vừa bỏ"));
        m.item("Chép request", Icons::document, () -> Ui.copyToClipboard(new String(x.request(), StandardCharsets.UTF_8)));
        m.item("Chép response", Icons::document, null, x.response() != null, () -> Ui.copyToClipboard(new String(x.response(), StandardCharsets.UTF_8)));
        m.cluster(Theme.Cluster.SEND).item("Mở trong Repeater", Icons::repeater, () -> toRepeater(x.to(), x.request()));
        return m;
    }

    private static String title(Sent x) {
        return x.by() + (x.at() <= 0 ? "" : ", " + Clock.hms(x.at()));
    }

    private void toRepeater(byte[] raw) {
        Service s = to();
        String bad = wrong(raw);
        if (s == null || bad != null) {
            say(bad == null ? line.getText() : bad, t -> t.danger, null, null);
            return;
        }
        toRepeater(s, raw);
    }

    private void toRepeater(Service s, byte[] raw) {
        engine.pushRawToRepeater(s, raw, Text.groupId(api.gid()) + " Soạn " + Text.shortPath(api.path(), 20));
        say("Đã mở một tab trong Repeater, chưa gửi gì.", t -> t.success, null, null);
    }

    // ------------------------------------------------------------------ keeping it
    private boolean there() {
        return engine.group(api.gid()) == api;
    }

    /** The answer that really came from exactly these bytes, null = there is none. */
    private byte[] answerOf(byte[] raw, Service s) {
        for (int i = list.size() - 1; i >= 0; i--) {
            Sent x = list.get(i);
            if (!x.by().equals("Đang lưu") && x.response() != null && s.equals(x.to()) && Arrays.equals(raw, x.request())) {
                return x.response();
            }
        }
        return null;
    }

    void save() {
        Service s = to();
        byte[] raw = ready();
        String bad = s == null ? "Địa chỉ gửi tới chưa đúng." : wrong(raw);
        if (bad == null && !there()) {
            bad = Text.apiLabel(api.gid()) + " không còn trong cây. Bấm Lưu thành API mới để giữ request này.";
        }
        if (bad == null && !row.original() && !s.equals(api.service())) {
            bad = "Vai trò luôn gửi tới địa chỉ của API. Để địa chỉ là " + words(api.service()) + ", hoặc bấm Lưu thành API mới.";
        }
        if (bad != null) {
            say(bad, t -> t.danger, null, null);
            return;
        }
        byte[] answer = answerOf(raw, s);
        Runnable back = engine.saveComposed(api, row, s, raw, answer);
        if (back == null) {
            say("Không lưu được request này.", t -> t.danger, null, null);
            return;
        }
        desk.typed = null;
        put(raw);
        again();
        say("Đã lưu vào " + Text.apiLabel(api.gid()) + (row.original() ? "" : ", riêng cho " + row.roleName())
                + (answer != null ? ", kèm response " + HttpBytes.statusCode(answer) + "." : ". Response cũ vẫn giữ vì request này chưa gửi."), t -> t.success, "Hoàn tác", () -> {
                    back.run();
                    again();
                    say("Đã trả " + Text.apiLabel(api.gid()) + " về như trước khi lưu.", null, null, null);
                });
    }

    private void again() {
        ui.shownAgain(api);
        after.run();
    }

    void saveNew() {
        Service s = to();
        byte[] raw = ready();
        String bad = s == null ? "Địa chỉ gửi tới chưa đúng." : wrong(raw);
        if (bad != null) {
            say(bad, t -> t.danger, null, null);
            return;
        }
        ApiGroup g = engine.cloneApiFromComposer(s, raw, answerOf(raw, s), there() ? api.branchId() : engine.activeBranch().id(), "từ " + Text.apiLabel(api.gid()));
        if (g == null) {
            say("Không tạo được API từ request này.", t -> t.danger, null, null);
            return;
        }
        desk.typed = null;
        ui.tick(true);
        after.run();
        say("Đã tạo " + Text.apiLabel(g.gid()) + " ở " + g.branch() + ".", t -> t.success, "Xem " + Text.apiLabel(g.gid()), () -> ui.jumpToGroup(g));
    }

    /** The window goes: what is not kept waits for the next time. */
    void left() {
        stopping = true;
        boolean keep = changed() && !Arrays.equals(typed(), engine.editedRequestOf(api, row));
        desk.typed = keep ? typed() : null;
        desk.address = address.getText();
        desk.who = Set.copyOf(chosen);
        desk.open = null;
    }

    // ------------------------------------------------------------------ the window
    /** @param at what it is opened from, @param after to be run when something was kept */
    static void open(Component at, Engine engine, ApiGroup api, RoleResult row, Runnable after) {
        MainPanel ui = MainPanel.forEngine(engine);
        if (ui == null || api == null) {
            return;
        }
        Desk d = desk(ui, api, row == null ? api.origResult() : row);
        if (d.open != null && d.open.dialog.isShowing()) {
            d.open.dialog.toFront();
            return;
        }
        ComposerForm c = new ComposerForm(ui, api, row);
        c.after = after == null ? () -> { } : after;
        Window over = at == null ? null : at instanceof Window w ? w : SwingUtilities.getWindowAncestor(at);
        boolean who = row != null && !row.original();
        DialogFrame f = new DialogFrame(ui, null, over instanceof JDialog ? over : Ui.ownerWindow(ui.root()), "Soạn request",
                Text.apiLabel(api.gid()) + ", " + api.method() + " " + Text.shortPath(api.path(), 70) + (who ? ", request riêng của " + row.roleName() : ""), 1180);
        c.frame = f;
        d.open = f;
        f.fill(c.panel, 0);
        f.shrinks();
        JButton close = f.closeButton("Đóng");
        f.left(c.save, c.fresh, c.repeater).right(close, c.stop, c.go).enter(close);
        f.onClose(c::left);
        f.dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                c.stop();
            }
        });
        f.dialog.getRootPane().registerKeyboardAction(Ui.safe(e -> {
            if (c.go.isEnabled()) {
                c.send();
            }
        }), KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK), JComponent.WHEN_IN_FOCUSED_WINDOW);
        f.begin(c.req.component()).show();
        c.all.setDividerLocation(0.72);
    }
}
