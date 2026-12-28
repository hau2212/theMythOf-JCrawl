package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.Timer;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ActionPolicyLedger;
import themythofcrawl.core.ConfigWords;
import themythofcrawl.core.OldRules;
import themythofcrawl.core.Text;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ActionPolicy.PathMatchType;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.model.ActionPolicy.ScopeType;
import themythofcrawl.model.ActionPolicy.Stage;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.Sentence;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.22 "Luật chặn": which requests, and what becomes of them. A sentence at the bottom reads the rule back and says which of the APIs that were
 * captured it takes. What the form does not show of a rule (its number, how the API is sent again, the mark of an old version) stays. EDT.
 */
final class GateRuleForm {
    /** Where a rule counts, in the order of the toggle. */
    static final int ALL = 0, BRANCH = 1, PATH = 2, API = 3;
    private static final List<ProxyEffect> DOES = List.of(ProxyEffect.INTERCEPT_WAIT, ProxyEffect.HOLD_SPOOF, ProxyEffect.BLOCK_DROP, ProxyEffect.ALLOW_EXPLICIT);
    private static final String ANY = "Mọi host";

    final JPanel panel = new JPanel(new BorderLayout());
    final SegmentedToggle where = new SegmentedToggle("Mọi request", "Theo nhánh", "Theo đường dẫn", "Một API");
    final JPanel branches = Ui.flow(FlowLayout.LEFT);
    final BarButton addBranch = new BarButton("Thêm nhánh...").glyph(Icons::plus);
    final ModernToggleSwitch below = new ModernToggleSwitch(true, true);
    final JComboBox<String> host = new ThemedCombo<>();
    final JComboBox<PathMatchType> how = new ThemedCombo<>(PathMatchType.values());
    final JTextField path = new JTextField(), name = new JTextField();
    final BarButton api = new BarButton("Chọn API...").glyph(Icons::api);
    final GateLines.Ticks methods = new GateLines.Ticks(this::changed);
    final GateLines.Answers<ProxyEffect> does;
    final Sentence reads = new Sentence(false);
    final JButton ok;
    private final MainPanel ui;
    private final Engine engine;
    /** The rule that is changed; null = a new one. */
    private final ActionPolicy was;
    private final Consumer<ActionPolicy> done;
    private final SidePane.Stack stack = new SidePane.Stack(Theme.SPACE_2);
    private final JComponent branchBox, hostBox, pathBox, apiBox, methodBox;
    private final List<String> at = new ArrayList<>();
    private final Timer soon = new Timer(200, Ui.safe(e -> count()));
    /** The rule of the API that was chosen. */
    private ActionPolicy one;
    private final JPanel sub;
    private boolean ready, guessed;
    private int turn;
    private Runnable close = () -> { }, fit = () -> { };
    private Consumer<String> wrong = s -> { };

    static void create(MainPanel ui, Consumer<ActionPolicy> done) {
        open(new GateRuleForm(ui, null, done));
    }

    static void edit(MainPanel ui, ActionPolicy p, Consumer<ActionPolicy> done) {
        open(new GateRuleForm(ui, p, done));
    }

    /** The rule of this API, or a new one that is about it. Kept at once, wherever it was opened from. */
    static void api(MainPanel ui, ApiGroup g, Runnable after) {
        open(ofApi(ui, g, after));
    }

    static GateRuleForm ofApi(MainPanel ui, ApiGroup g, Runnable after) {
        ActionPolicy p = ui.engine.gate().of(g);
        GateRuleForm f = new GateRuleForm(ui, p, x -> GateList.keep(ui, p, x, after));
        if (p == null) {
            f.where.setSelectedIndex(API, false);
            f.choose(g);
            f.turned();
        }
        return f;
    }

    /** The rule of this branch, or a new one that is about it. */
    static void branch(MainPanel ui, String path, Runnable after) {
        open(ofBranch(ui, path, after));
    }

    static GateRuleForm ofBranch(MainPanel ui, String path, Runnable after) {
        ActionPolicy p = ui.engine.gate().ofBranch(path);
        GateRuleForm f = new GateRuleForm(ui, p, x -> GateList.keep(ui, p, x, after));
        if (p == null) {
            f.at.clear();
            f.where.setSelectedIndex(BRANCH, false);
            f.addBranch(path);
            f.turned();
        }
        return f;
    }

    GateRuleForm(MainPanel ui, ActionPolicy was, Consumer<ActionPolicy> done) {
        this.ui = ui;
        this.engine = ui.engine;
        this.was = was;
        this.done = done;
        ok = Ui.solidPrimary(was == null ? "Thêm luật" : "Lưu luật", null, this::save);
        does = new GateLines.Answers<>(DOES, e -> e.label, e -> switch (e) {
            case INTERCEPT_WAIT -> GateLines.means(themythofcrawl.core.ProxyGate.Effect.ASK, engine.config().heldWaitMinutes);
            case HOLD_SPOOF -> GateLines.means(themythofcrawl.core.ProxyGate.Effect.FAKE_200, 0);
            case BLOCK_DROP -> GateLines.means(themythofcrawl.core.ProxyGate.Effect.DROP, 0);
            default -> "Request đi thẳng tới site, dù thiết lập chung hay luật ở dưới muốn chặn.";
        }, e -> changed());
        where.setFixedHeight(Theme.CONTROL);
        where.onChange(i -> turned());
        below.getAccessibleContext().setAccessibleName("Tính cả nhánh con");
        below.onChange(v -> changed());
        host.setEditable(true);
        host.addItem(ANY);
        engine.groups().stream().map(ApiGroup::host).collect(Collectors.toCollection(TreeSet::new)).forEach(host::addItem);
        host.getAccessibleContext().setAccessibleName("Host");
        how.getAccessibleContext().setAccessibleName("Cách so đường dẫn");
        how.setRenderer(GateLines.words(v -> ((PathMatchType) v).label));
        path.setFont(Theme.current().monoFont);
        path.getAccessibleContext().setAccessibleName("Đường dẫn");
        name.getAccessibleContext().setAccessibleName("Tên luật");
        name.putClientProperty("JTextField.placeholderText", "Bỏ trống thì JCrawl tự đặt tên theo luật");
        addBranch.addActionListener(Ui.safe(e -> pickBranch()));
        api.addActionListener(Ui.safe(e -> ApiChoose.open(ui, "Chọn API cho luật", "Luật dùng cho mọi request của API này, dù ID trong đường dẫn là gì.", "Chọn API",
                one == null || one.targetApiGid() == null ? ui.api.currentGroup() : engine.group(one.targetApiGid()), this::choose)));
        soon.setRepeats(false);

        sub = Ui.flow(FlowLayout.LEFT, below, Ui.muted("Tính cả nhánh con"));
        sub.setBorder(BorderFactory.createEmptyBorder(0, -9, 0, 0));
        SidePane.Stack b = new SidePane.Stack(Theme.SPACE_1);
        branches.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
        b.add(branches);
        b.add(sub);
        branchBox = field("Khi đang crawl ở", b);
        hostBox = field("Host", Ui.high(host));
        JPanel p = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        p.setOpaque(false);
        p.add(Ui.high(how), BorderLayout.WEST);
        p.add(Ui.high(path), BorderLayout.CENTER);
        pathBox = field("Đường dẫn", p);
        apiBox = field("API", left(api));
        methodBox = field("Method", methods);
        JPanel w = left(where);
        for (JComponent c : List.of(field("Với request nào", w), hostBox, pathBox, branchBox, apiBox, methodBox, field("Thì", does), field("Tên", Ui.high(name)), reads)) {
            stack.add(c);
        }
        panel.setOpaque(false);
        panel.add(stack, BorderLayout.CENTER);

        fill(was);
        Ui.onType(path, this::changed);
        Ui.onType((JTextField) host.getEditor().getEditorComponent(), this::changed);
        host.addActionListener(Ui.safe(e -> changed()));
        how.addActionListener(Ui.safe(e -> hinted()));
        ready = true;
        turned();
    }

    private static JPanel left(JComponent c) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.add(c, BorderLayout.WEST);
        return p;
    }

    private static JComponent field(String words, JComponent c) {
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_1));
        p.setOpaque(false);
        p.add(Ui.bold(words), BorderLayout.NORTH);
        p.add(c, BorderLayout.CENTER);
        return p;
    }

    // ------------------------------------------------------------------ what it starts with
    private void fill(ActionPolicy p) {
        methods.show(p == null ? Set.copyOf(GateLines.Ticks.CHANGING) : p.methods());
        does.show(p == null ? ProxyEffect.INTERCEPT_WAIT : p.proxyEffect() == ProxyEffect.PASS_NONE ? ProxyEffect.ALLOW_EXPLICIT : p.proxyEffect());
        host.setSelectedItem(p == null || p.hostPattern().isEmpty() ? ANY : p.hostPattern());
        if (p == null) {
            how.setSelectedItem(PathMatchType.WILDCARD);
            guess();
        } else {
            boolean every = "*".equals(p.pathPattern());
            how.setSelectedItem(p.pathMatchType());
            path.setText(every ? "" : p.pathPattern());
            at.addAll(p.onlyIn());
            below.setSelected(p.includeSubBranches());
            name.setText(p.rawName());
            one = p.scopeType() == ScopeType.API_EXACT ? p : null;
            boolean placed = !p.hostPattern().isEmpty() || !path.getText().isEmpty();
            where.setSelectedIndex(one != null ? API : placed ? PATH : at.isEmpty() ? ALL : BRANCH, false);
        }
        branches();
        called();
    }

    /** The branch being crawled is the likely one, until another way than "Theo nhánh" is taken. */
    private void guess() {
        String now = engine.activeBranch().name();
        guessed = at.isEmpty() && !Text.blank(now);
        if (guessed) {
            at.add(now);
        }
    }

    /** The branches that were chosen, each goes with a click. */
    private void branches() {
        branches.removeAll();
        for (String b : at) {
            BarButton x = new BarButton(b).glyph(Icons::minus);
            x.setToolTipText("Bỏ nhánh này");
            x.addActionListener(Ui.safe(e -> {
                at.remove(b);
                guessed = false;
                branches();
                changed();
            }));
            branches.add(x);
        }
        addBranch.setText(!at.isEmpty() ? "Thêm nhánh..." : where.selectedIndex() == PATH ? "Chỉ ở một nhánh..." : "Chọn nhánh...");
        sub.setVisible(!at.isEmpty());
        branches.add(addBranch);
        branches.revalidate();
        fit.run();
    }

    private void pickBranch() {
        BranchPicker.Ask a = new BranchPicker.Ask("Luật dùng khi đang crawl ở nhánh nào", "Đang crawl ở nhánh khác thì luật này không dùng.", "Chọn nhánh");
        a.start = at.isEmpty() ? engine.activeBranch().name() : at.get(at.size() - 1);
        BranchPicker.open(ui, a, p -> addBranch(p.path()));
    }

    void addBranch(String b) {
        if (at.stream().noneMatch(x -> themythofcrawl.core.Hierarchy.same(x, b))) {
            at.add(b);
        }
        guessed = false;
        branches();
        changed();
    }

    void choose(ApiGroup g) {
        one = engine.gate().made(g, does.picked());
        called();
        changed();
    }

    private void called() {
        api.setText(one == null ? "Chọn API..." : (one.targetApiGid() == null ? "" : Text.apiLabel(one.targetApiGid()) + ", ") + String.join(", ", one.methods()) + " "
                + Text.shortPath(one.targetSummary(), 70));
        api.revalidate();
    }

    // ------------------------------------------------------------------ what is shown
    private void turned() {
        int w = where.selectedIndex();
        if (w == PATH && guessed) {
            at.clear();
            guessed = false;
        } else if (w == BRANCH && at.isEmpty()) {
            guess();
        }
        branches();
        branchBox.setVisible(w == BRANCH || w == PATH);
        hostBox.setVisible(w == PATH);
        pathBox.setVisible(w == PATH);
        apiBox.setVisible(w == API);
        methodBox.setVisible(w != API);
        hinted();
        fit.run();
    }

    private void hinted() {
        PathMatchType h = (PathMatchType) how.getSelectedItem();
        String like = switch (h) {
            case EXACT -> "/api/orders";
            case PREFIX -> "/api/orders";
            case WILDCARD -> "/api/*/delete";
            case TEMPLATE -> "/api/orders/{id}/pay";
            case CONTAINS -> "delete";
            case REGEX -> "/api/(orders|carts)/\\d+";
        };
        path.putClientProperty("JTextField.placeholderText", "Ví dụ: " + like + ". Bỏ trống là mọi đường dẫn");
        path.repaint();
        changed();
    }

    /** Why this is no rule yet; "" = it is one. */
    String missing() {
        int w = where.selectedIndex();
        if (w == BRANCH && at.isEmpty()) {
            return "Chọn ít nhất một nhánh";
        }
        if (w == API && one == null) {
            return "Chọn API cho luật";
        }
        if (w == PATH) {
            if (host().isEmpty() && pattern().isEmpty()) {
                return "Nhập host hoặc đường dẫn, hoặc chọn Mọi request";
            }
            if (host().contains(" ")) {
                return "Host không có dấu cách";
            }
            String no = how.getSelectedItem() == PathMatchType.REGEX ? ConfigWords.wrongPattern(pattern()) : null;
            if (no != null) {
                return "Regex " + no;
            }
        }
        return "";
    }

    private String host() {
        String h = ((JTextField) host.getEditor().getEditorComponent()).getText().trim();
        h = h.replaceFirst("(?i)^https?://", "").replaceFirst("/.*$", "");
        return ANY.equalsIgnoreCase(h) || "*".equals(h) ? "" : h.toLowerCase(Locale.ROOT);
    }

    /** What is typed for the path; a whole address counts with its path. */
    private String pattern() {
        String p = path.getText().trim();
        PathMatchType h = (PathMatchType) how.getSelectedItem();
        if (h == PathMatchType.REGEX || h == PathMatchType.CONTAINS || p.isEmpty() || "*".equals(p)) {
            return "*".equals(p) ? "" : p;
        }
        p = p.replaceFirst("(?i)^https?://[^/]*", "");
        return p.startsWith("/") || p.startsWith("*") ? p : "/" + p;
    }

    /** The rule as it is in the form. */
    ActionPolicy made() {
        int w = where.selectedIndex();
        ProxyEffect e = does.picked();
        List<String> ms = methods.picked();
        boolean every = ms.size() == ActionPolicy.ALL_METHODS.size();
        ActionPolicy base = was != null ? was : new ActionPolicy(null, "", "", true, 0, ScopeType.GLOBAL, List.of(), true, "", PathMatchType.WILDCARD, "", null, List.of(),
                Stage.PROXY_GATE, e, ActionEngine.ActionMode.NONE, 200, null, null, "", 0, 0, "Cài đặt", 0, "", 0);
        Map<String, Object> m = base.toMap();
        ActionPolicy to;
        if (w == API) {
            to = one;
        } else {
            String h = w == PATH ? host() : "", p = w == PATH ? pattern() : "";
            to = new ActionPolicy(null, "", "", true, 0, w == ALL ? every ? ScopeType.GLOBAL : ScopeType.METHOD_MATRIX : w == BRANCH ? ScopeType.BRANCH : ScopeType.PATH_PATTERN,
                    w == BRANCH || w == PATH ? at : List.of(), below.isSelected(), h, p.isEmpty() ? PathMatchType.WILDCARD : (PathMatchType) how.getSelectedItem(), p,
                    null, every ? List.of() : ms, Stage.PROXY_GATE, e, ActionEngine.ActionMode.NONE, 200, null, null, "", 0, 0, "", 0, "", 0);
        }
        Map<String, Object> n = to.toMap();
        for (String k : List.of("scope_type", "target_branches", "include_sub_branches", "host_pattern", "path_match_type", "path_pattern", "methods")) {
            m.put(k, n.get(k));
        }
        m.remove("target_api_gid");
        if (to.targetApiGid() != null) {
            m.put("target_api_gid", to.targetApiGid());
        }
        m.put("name", name.getText().trim());
        m.put("proxy_effect", e.name());
        if (w == API && one != was) {
            m.put("id", one.id());
        }
        ActionPolicy p = ActionPolicy.fromMap(m);
        if (was == null) {
            return p;
        }
        boolean same = where(p, was);
        if (!(w == API ? one != was || same : lasts(was.id(), same && e == was.proxyEffect()))) {
            m.remove("id");                                              // that number is the one of the rule it was
            p = ActionPolicy.fromMap(m);
        }
        return p.marked(same && was.oldWay(), was.afterGate(), same && was.captured());
    }

    /** Some rules are known by their number: the one of an API, a ready one, the one of a switch. Changed into something else they need another. */
    private static boolean lasts(String id, boolean unchanged) {
        return unchanged || !id.startsWith("api-") && !id.equals(OldRules.HOLD_ID) && !id.equals(OldRules.ASK_ID)
                && java.util.Arrays.stream(ActionPolicyLedger.Preset.values()).noneMatch(x -> x.id.equals(id));
    }

    /** Both are about the same requests: then a rule of an old version keeps its old way of reading them. */
    private static boolean where(ActionPolicy a, ActionPolicy b) {
        return (a.scopeType() == ScopeType.API_EXACT) == (b.scopeType() == ScopeType.API_EXACT) && a.methods().equals(b.methods()) && a.onlyIn().equals(b.onlyIn()) && (a.onlyIn().isEmpty() || a.includeSubBranches() == b.includeSubBranches())
                && a.hostPattern().equals(b.hostPattern()) && plain(a).equals(plain(b)) && (a.pathMatchType() == b.pathMatchType() || plain(a).isEmpty());
    }

    private static String plain(ActionPolicy p) {
        return "*".equals(p.pathPattern()) ? "" : p.pathPattern();
    }

    private void changed() {
        if (!ready) {
            return;
        }
        turn++;
        String no = missing();
        ok.setEnabled(no.isEmpty());
        wrong.accept("");
        if (!no.isEmpty()) {
            soon.stop();
            reads.say(no + ".");
        } else {
            read(null);
            soon.restart();
        }
        reads.revalidate();
        fit.run();
    }

    /** The rule in words; {@code fits} null = it is not counted yet. */
    private void read(List<ApiGroup> fits) {
        ActionPolicy p = made();
        String last = fits == null ? "" : fits.isEmpty() ? " Chưa khớp API nào đã bắt." : " Khớp " + (fits.size() == 1 ? Text.apiLabel(fits.get(0).gid())
                : HistoryPane.number(fits.size()) + " API đã bắt") + ".";
        boolean page = p.proxyEffect() != ProxyEffect.ALLOW_EXPLICIT && (p.methods().isEmpty() || p.methods().contains("GET")) && p.pathPattern().isEmpty();
        boolean open = p.proxyEffect() == ProxyEffect.ALLOW_EXPLICIT && p.scopeType() == ScopeType.GLOBAL;
        String care = page ? " GET cũng bị giữ nên trang có thể không tải được." : open ? " Mọi request đi thẳng, các luật ở dưới và thiết lập chung không còn tác dụng." : "";
        String to = p.targetSummary();
        reads.say(cap(p.methodsLabel()) + " " + (to.startsWith("ở ") || to.startsWith("khớp ") || to.startsWith("có ") ? "" : "tới ") + to + ": ", p.proxyEffect().label.toLowerCase(Locale.ROOT), "." + last + care);
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private void count() {
        if (!missing().isEmpty()) {
            return;
        }
        int now = turn;
        ActionPolicy p = made();
        ui.background("dialog-rule", () -> engine.gate().fits(p), l -> {
            if (now == turn) {
                read(l);
                reads.revalidate();
                fit.run();
            }
        });
    }

    void save() {
        String no = missing();
        if (!no.isEmpty()) {
            wrong.accept(no);
            return;
        }
        ActionPolicy p = made();
        close.run();
        done.accept(p);
    }

    private static void open(GateRuleForm f) {
        DialogFrame d = new DialogFrame(f.ui, f.was == null ? "Thêm luật chặn" : "Sửa luật chặn", "Luật thắng thiết lập chung. Request không khớp luật nào thì theo thiết lập chung.", 760);
        d.fill(f.panel, 0);
        d.right(d.closeButton("Hủy"), f.ok);
        f.close = d::close;
        f.fit = d::fit;
        f.wrong = d::wrong;
        d.dialog.getRootPane().registerKeyboardAction(Ui.safe(e -> f.save()), KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.begin(f.where).show();
    }
}
