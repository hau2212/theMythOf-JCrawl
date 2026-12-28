package themythofcrawl.ui;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import javax.swing.ButtonGroup;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JTextField;
import javax.swing.Timer;

import themythofcrawl.app.Engine;
import themythofcrawl.app.GateRules;
import themythofcrawl.core.ProxyGate;
import themythofcrawl.core.Text;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.kit.Sentence;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.22 (S14): the lines of Cài đặt > Chặn that are more than a switch, a list or a field. Each shows what the general gate does now and keeps a
 * change at once; the page has the way back. The rules for single APIs, branches and paths are {@link GateList}. EDT.
 */
final class GateLines {
    static final String ON = "gate", WHERE = "gate_where", METHODS = "gate_methods", EFFECT = "gate_effect", TRY = "gate_try";

    private GateLines() {
    }

    // ------------------------------------------------------------------ what they have in common
    /** A control made of parts that stand side by side and go on in the next line when there is no room. */
    abstract static class Line extends JPanel implements Setting.Own {
        private static final long serialVersionUID = 1L;

        Line() {
            super(null);
            setOpaque(false);
        }

        /** The parts from {@code y} down, each as wide as it likes to be; what comes below starts there. */
        static int side(List<? extends JComponent> parts, int x, int y, int width, boolean place) {
            Theme t = Theme.current();
            int gap = t.scaled(Theme.SPACE_2), high = t.scaled(Theme.CONTROL), at = x, top = y;
            boolean any = false;
            for (JComponent c : parts) {
                if (!c.isVisible()) {
                    continue;
                }
                int w = Math.min(width, c.getPreferredSize().width);
                if (at > x && at + w > x + width) {
                    at = x;
                    top += high + t.scaled(Theme.SPACE_1);
                }
                if (place) {
                    c.setBounds(at, top, w, high);
                }
                at += w + gap;
                any = true;
            }
            return any ? top + high : y;
        }
    }

    private static <C extends JComponent> C wide(C c, int px) {
        return Ui.sized(c, d -> new Dimension(Theme.current().scaled(px), d.height));
    }

    static ProxyGate.Settings with(ProxyGate.Settings s, Where w) {
        return new ProxyGate.Settings(s.on(), w.scope, w.host, w.path, w.branch, s.methods(), s.effect());
    }

    // ------------------------------------------------------------------ the strip at the top
    /** On or off, what is held right now in one sentence, and the way to the requests that wait. */
    static final class Strip extends Line {
        private static final long serialVersionUID = 1L;
        final ModernToggleSwitch on = new ModernToggleSwitch(false);
        final Sentence says = new Sentence(false);
        final BarButton queue = new BarButton("Mở Hàng chờ").glyph(Icons::hourglass);
        private final transient Engine engine;
        private boolean filling;

        Strip(MainPanel ui, SettingsPage page) {
            engine = ui.engine;
            on.getAccessibleContext().setAccessibleName("Chặn");
            on.onChange(v -> {
                if (!filling) {
                    Ui.runSafe(on, () -> page.keep(page.setting(ON), v));
                }
            });
            queue.addActionListener(Ui.safe(e -> ui.queue.show()));
            queue.setToolTipText("Các request đang đứng ở Burp chờ bạn bấm Gửi hoặc Hủy");
            for (JComponent c : List.of(on, says, queue)) {
                c.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
                add(c);
            }
        }

        @Override
        public void fill() {
            filling = true;
            on.setSelected(engine.gate().on());
            filling = false;
            String[] w = GateWords.now(engine);
            long rest = engine.actionPolicyLedger().all().stream().filter(ActionPolicy::paused).count();
            if (rest > 0 && engine.gate().on()) {
                w[w.length - 1] += " " + rest + " luật vẫn đang nghỉ từ lúc tắt Chặn, bật từng luật ở dưới nếu cần.";
            } else if (rest > 0) {
                w[w.length - 1] += rest == 1 && GateWords.main(engine) != null && GateWords.main(engine).paused() ? " Thiết lập ở dưới vẫn còn, bật lại là dùng tiếp."
                        : " " + rest + " luật vẫn còn, bật lại là dùng tiếp.";
            }
            says.say(w);
            int n = engine.proxyQueue().pendingCount();
            queue.setText(n == 0 ? "Mở Hàng chờ" : "Mở Hàng chờ (" + n + ")");
            queue.look(n == 0 ? BarButton.Look.PLAIN : BarButton.Look.TINT, t -> t.warning);
            repaint();
        }

        @Override
        public JComponent first() {
            return on;
        }

        @Override
        public int high(int width, boolean place) {
            Theme t = Theme.current();
            int out = t.scaled(Theme.SPACE_4), pad = t.scaled(Theme.SPACE_3), gap = t.scaled(Theme.SPACE_2), left = out + t.scaled(4) + gap, right = width - out - pad;
            Dimension s = on.getPreferredSize(), b = queue.getPreferredSize();
            int row = t.scaled(Theme.CONTROL), x = left + s.width + gap;
            boolean slim = right - x - b.width - pad < t.scaled(260);
            int words = Math.max(60, slim ? right - x : right - x - b.width - pad), wh = says.heightAt(words), line = Math.max(row, wh);
            int bottom = pad + line + (slim ? gap + row : 0) + pad;
            if (place) {
                on.setBounds(left, pad + (line - s.height) / 2, s.width, s.height);
                says.setBounds(x, pad + (line - wh) / 2, words, wh);
                queue.setBounds(slim ? x : right - b.width, slim ? pad + line + gap : pad + (line - row) / 2, b.width, row);
            }
            return bottom + t.scaled(Theme.SPACE_2);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Theme t = Theme.current();
            boolean hot = engine.gate().on();
            int out = t.scaled(Theme.SPACE_4), h = getHeight() - t.scaled(Theme.SPACE_2);
            g.setColor(hot ? t.warning.fill() : t.surfaceAlt);
            g.fillRect(out, 0, getWidth() - 2 * out, h);
            g.setColor(hot ? t.warning.border() : t.border);
            g.drawRect(out, 0, getWidth() - 2 * out - 1, h - 1);
            g.setColor(hot ? t.warning.base() : t.neutral.base());
            g.fillRect(out, 0, t.scaled(4), h);
        }
    }

    // ------------------------------------------------------------------ which requests
    /** The value of the line "Request nào"; its words are what the log and the undo say. */
    record Where(ProxyGate.Scope scope, String host, String path, String branch) {
        static Where of(ProxyGate.Settings s) {
            return new Where(s.scope(), s.host(), s.path(), s.branch());
        }

        @Override
        public String toString() {
            return switch (scope) {
                case ALL_HOSTS -> "mọi host";
                case HOST -> host;
                case HOST_PATH -> host + (path.startsWith("/") ? "" : "/") + path;
                case BRANCH -> "khi đang crawl ở " + branch;
            };
        }
    }

    static final class Wheres extends Line {
        private static final long serialVersionUID = 1L;
        final JComboBox<ProxyGate.Scope> scope = new ThemedCombo<>(ProxyGate.Scope.values());
        final JComboBox<String> host = new ThemedCombo<>();
        final JTextField path = new JTextField();
        final BarButton branch = new BarButton("Chọn nhánh...").glyph(Icons::folder);
        private final transient MainPanel ui;
        private final transient SettingsPage page;
        /** What is chosen and not complete yet; null = what is shown is kept. */
        private ProxyGate.Scope open;
        private String picked = "", wrong = "";
        private boolean filling;
        /** What stood here when it was filled. */
        private List<Object> filled = List.of();

        Wheres(MainPanel ui, SettingsPage page) {
            this.ui = ui;
            this.page = page;
            wide(scope, 240);
            wide(host, 240);
            wide(path, 240);
            scope.setRenderer(words(v -> scope((ProxyGate.Scope) v)));
            scope.getAccessibleContext().setAccessibleName("Request nào");
            host.setEditable(true);
            host.getAccessibleContext().setAccessibleName("Host");
            path.getAccessibleContext().setAccessibleName("Đường dẫn");
            path.setFont(Theme.current().monoFont);
            path.putClientProperty("JTextField.placeholderText", "/api/orders hoặc /api/*/delete");
            path.setToolTipText("/api/orders là mọi đường dẫn bắt đầu bằng /api/orders. Dấu * là chữ bất kỳ");
            typed(host).putClientProperty("JTextField.placeholderText", "Chọn hoặc gõ host");
            scope.addActionListener(Ui.safe(e -> scoped()));
            host.addActionListener(Ui.safe(e -> commit()));
            path.addActionListener(Ui.safe(e -> commit()));
            FocusAdapter left = new FocusAdapter() {
                @Override
                public void focusLost(FocusEvent e) {
                    if (!e.isTemporary()) {
                        Ui.runSafe(path, Wheres.this::commit);
                    }
                }
            };
            path.addFocusListener(left);
            typed(host).addFocusListener(left);
            Ui.key(path, "ESCAPE", this::forget);
            branch.addActionListener(Ui.safe(e -> pickBranch()));
            for (JComponent c : List.of(scope, host, path, branch)) {
                c.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
                add(c);
            }
        }

        static String scope(ProxyGate.Scope s) {
            return switch (s) {
                case ALL_HOSTS -> "Mọi host";
                case HOST -> "Một host";
                case HOST_PATH -> "Một host và đường dẫn";
                case BRANCH -> "Khi đang crawl ở một nhánh";
            };
        }

        private static JTextField typed(JComboBox<String> b) {
            return (JTextField) b.getEditor().getEditorComponent();
        }

        private void parts() {
            ProxyGate.Scope s = (ProxyGate.Scope) scope.getSelectedItem();
            host.setVisible(s == ProxyGate.Scope.HOST || s == ProxyGate.Scope.HOST_PATH);
            path.setVisible(s == ProxyGate.Scope.HOST_PATH);
            branch.setVisible(s == ProxyGate.Scope.BRANCH);
            branch.setText(picked.isEmpty() ? "Chọn nhánh..." : picked);
        }

        @Override
        public void fill() {
            if (open != null || typed(host).isFocusOwner() || path.isFocusOwner()) {
                return;
            }
            show(ui.engine.proxyGate());
        }

        private void show(ProxyGate.Settings s) {
            filling = true;
            try {
                scope.setSelectedItem(s.scope());
                Set<String> hosts = ui.engine.groups().stream().map(ApiGroup::host).collect(Collectors.toCollection(TreeSet::new));
                List<String> had = new ArrayList<>();
                for (int i = 0; i < host.getItemCount(); i++) {
                    had.add(host.getItemAt(i));
                }
                if (!had.equals(List.copyOf(hosts))) {
                    host.removeAllItems();
                    hosts.forEach(host::addItem);
                }
                host.setSelectedItem(s.host());
                path.setText(s.path());
                picked = s.branch();
                wrong = "";
                open = null;
                filled = stands();
            } finally {
                filling = false;
            }
            parts();
        }

        private List<Object> stands() {
            return List.of(scope.getSelectedItem(), typed(host).getText(), path.getText(), picked);
        }

        /** Another kind was chosen: complete at once, or waits for the rest. */
        private void scoped() {
            if (filling) {
                return;
            }
            parts();
            ProxyGate.Scope s = (ProxyGate.Scope) scope.getSelectedItem();
            if (host.isVisible() && typed(host).getText().isBlank() && host.getItemCount() == 1) {
                filling = true;
                host.setSelectedIndex(0);
                filling = false;
            }
            commit();
            if (open == null) {
                return;
            }
            if (s == ProxyGate.Scope.BRANCH) {
                branch.requestFocusInWindow();
            } else {
                (typed(host).getText().isBlank() ? typed(host) : path).requestFocusInWindow();
            }
        }

        /** Keeps what is chosen when nothing is missing. */
        void commit() {
            if (filling) {
                return;
            }
            if (stands().equals(filled)) {                                     // nothing was typed: what is kept may be something else by now
                forget();
                return;
            }
            ProxyGate.Scope s = (ProxyGate.Scope) scope.getSelectedItem();
            String h = typed(host).getText().trim(), p = path.getText().trim();
            boolean hosted = s == ProxyGate.Scope.HOST || s == ProxyGate.Scope.HOST_PATH;
            if (hosted) {                                                      // a whole address was put in
                h = h.replaceFirst("(?i)^https?://", "");
                int slash = h.indexOf('/');
                if (slash >= 0) {
                    p = p.isEmpty() && slash < h.length() - 1 ? Text.stripQuery(h.substring(slash)) : p;
                    h = h.substring(0, slash);
                }
                h = h.replaceFirst(":\\d+$", "").toLowerCase(Locale.ROOT);
            }
            if (s == ProxyGate.Scope.HOST_PATH && !p.isEmpty() && !p.startsWith("/")) {
                p = "/" + p;
            }
            Where w = new Where(s, hosted ? h : "", s == ProxyGate.Scope.HOST_PATH ? p : "", s == ProxyGate.Scope.BRANCH ? picked : "");
            String no = with(ui.engine.proxyGate(), w).problem();
            wrong = no == null ? hosted && h.contains(" ") ? "Chưa lưu: host không có dấu cách" : "" : "Chưa lưu: " + no.toLowerCase(Locale.ROOT);
            open = wrong.isEmpty() ? null : s;
            if (open == null) {
                page.keep(page.setting(WHERE), w);
                show(ui.engine.proxyGate());
            }
            page.look(WHERE);
        }

        private void pickBranch() {
            BranchPicker.Ask a = new BranchPicker.Ask("Chặn khi đang crawl ở nhánh nào", "Tính cả các nhánh con. Đang crawl ở nhánh khác thì request đi thẳng.", "Chọn nhánh");
            a.start = picked.isEmpty() ? ui.engine.activeBranch().name() : picked;
            BranchPicker.open(ui, a, p -> {
                picked = p.path();
                scope.setSelectedItem(ProxyGate.Scope.BRANCH);
                parts();
                commit();
            });
        }

        /** Back to what is kept. */
        void forget() {
            open = null;
            show(ui.engine.proxyGate());
            page.look(WHERE);
        }

        @Override
        public void leave() {
            commit();
            if (open != null) {
                forget();
            }
        }

        @Override
        public String missing() {
            return wrong;
        }

        @Override
        public JComponent first() {
            return scope;
        }

        @Override
        public int high(int width, boolean place) {
            return side(List.of(scope, host, path, branch), 0, 0, width, place);
        }
    }

    static DefaultListCellRenderer words(java.util.function.Function<Object, String> say) {
        return new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean focus) {
                return super.getListCellRendererComponent(l, v == null ? " " : say.apply(v), i, sel, focus);
            }
        };
    }

    // ------------------------------------------------------------------ methods
    /** The ticks alone, for the page and for the form of a rule. */
    static final class Ticks extends Line {
        private static final long serialVersionUID = 1L;
        static final List<String> CHANGING = List.of("POST", "PUT", "PATCH", "DELETE");
        final Map<String, JCheckBox> boxes = new LinkedHashMap<>();
        final LinkButton changing = new LinkButton("Chỉ request thay đổi dữ liệu", () -> all(CHANGING)), every = new LinkButton("Tất cả", () -> all(ActionPolicy.ALL_METHODS));
        private final transient Runnable changed;

        Ticks(Runnable changed) {
            this.changed = changed;
            for (String m : ActionPolicy.ALL_METHODS) {
                JCheckBox b = new JCheckBox(m) {
                    private static final long serialVersionUID = 1L;

                    @Override
                    public void updateUI() {
                        super.updateUI();
                        Theme t = Theme.current();
                        setOpaque(false);
                        setFont(t.boldFont);
                        setForeground(t.method(m).text());
                    }
                };
                b.addActionListener(Ui.safe(e -> {
                    if (picked().isEmpty()) {
                        b.setSelected(true);
                        Ui.hint(b, "Phải còn ít nhất một method");
                    } else {
                        changed.run();
                    }
                }));
                boxes.put(m, b);
                add(b);
            }
            for (LinkButton l : List.of(changing, every)) {
                l.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
                add(l);
            }
        }

        private void all(List<String> ms) {
            if (!picked().equals(ms)) {
                show(Set.copyOf(ms));
                changed.run();
            }
        }

        /** None = every one. */
        void show(Set<String> ms) {
            boxes.forEach((m, b) -> b.setSelected(ms.isEmpty() || ms.contains(m)));
        }

        List<String> picked() {
            return boxes.entrySet().stream().filter(e -> e.getValue().isSelected()).map(Map.Entry::getKey).toList();
        }

        @Override
        public void fill() {
            // shown by whom it belongs to
        }

        @Override
        public JComponent first() {
            return boxes.get("POST");
        }

        @Override
        public int high(int width, boolean place) {
            Theme t = Theme.current();
            List<JComponent> l = new ArrayList<>(boxes.values());
            int gap = t.scaled(Theme.SPACE_2), both = changing.getPreferredSize().width + gap + every.getPreferredSize().width;
            if (l.stream().mapToInt(c -> c.getPreferredSize().width + gap).sum() + both <= width) {
                l.add(changing);
                l.add(every);
                return side(l, 0, 0, width, place);
            }
            int y = side(l, 0, 0, width, place), low = changing.getPreferredSize().height;          // the two stay together, below
            if (place) {
                changing.setBounds(-3, y, changing.getPreferredSize().width, low);
                every.setBounds(changing.getWidth() + gap - 3, y, every.getPreferredSize().width, low);
            }
            return y + low;
        }

        @Override
        public Dimension getPreferredSize() {
            int w = getWidth() > 0 ? getWidth() : 4 * Theme.current().scaled(400);
            return new Dimension(Math.min(w, Theme.current().scaled(560)), high(w, false));
        }

        @Override
        public void doLayout() {
            high(getWidth(), true);
        }
    }

    static final class Methods extends Line {
        private static final long serialVersionUID = 1L;
        final Ticks ticks;
        private final transient Engine engine;

        Methods(MainPanel ui, SettingsPage page) {
            engine = ui.engine;
            ticks = new Ticks(() -> page.keep(page.setting(METHODS), value(kept())));
            add(ticks);
        }

        private List<String> kept() {
            return ticks.picked();
        }

        static String value(java.util.Collection<String> ms) {
            return String.join(", ", ProxyGate.ordered(ms.isEmpty() ? Set.copyOf(ActionPolicy.ALL_METHODS) : Set.copyOf(ms)));
        }

        @Override
        public void fill() {
            ticks.show(engine.proxyGate().methods());
        }

        @Override
        public JComponent first() {
            return ticks.first();
        }

        @Override
        public int high(int width, boolean place) {
            int h = ticks.high(width, false);
            if (place) {
                ticks.setBounds(0, 0, width, h);
                ticks.high(width, true);
            }
            return h;
        }
    }

    // ------------------------------------------------------------------ what becomes of them
    /** One of some answers, each with a line that says what it means. */
    static final class Answers<E extends Enum<E>> extends Line {
        private static final long serialVersionUID = 1L;
        final Map<E, JRadioButton> buttons = new LinkedHashMap<>();
        private final Map<E, WrappedText> words = new LinkedHashMap<>();
        private final transient java.util.function.Function<E, String> says;

        Answers(List<E> all, java.util.function.Function<E, String> name, java.util.function.Function<E, String> says, java.util.function.Consumer<E> chosen) {
            this.says = says;
            ButtonGroup one = new ButtonGroup();
            for (E e : all) {
                JRadioButton b = new JRadioButton(name.apply(e));
                b.setOpaque(false);
                b.addActionListener(Ui.safe(x -> chosen.accept(e)));
                one.add(b);
                WrappedText w = new WrappedText(says.apply(e), t -> t.smallFont, t -> t.muted, 300);
                buttons.put(e, b);
                words.put(e, w);
                add(b);
                add(w);
            }
        }

        void show(E e) {
            if (buttons.containsKey(e)) {
                buttons.get(e).setSelected(true);
            }
            words.forEach((x, w) -> w.setText(says.apply(x)));
        }

        E picked() {
            return buttons.entrySet().stream().filter(e -> e.getValue().isSelected()).map(Map.Entry::getKey).findFirst().orElse(null);
        }

        @Override
        public void fill() {
            // shown by whom it belongs to
        }

        @Override
        public JComponent first() {
            return buttons.getOrDefault(picked(), buttons.values().iterator().next());
        }

        @Override
        public int high(int width, boolean place) {
            Theme t = Theme.current();
            int name = buttons.values().stream().mapToInt(b -> b.getPreferredSize().width).max().orElse(0) + t.scaled(Theme.SPACE_3), row = t.scaled(Theme.CONTROL), y = 0;
            boolean below = width - name < t.scaled(260);
            for (E e : buttons.keySet()) {
                JRadioButton b = buttons.get(e);
                WrappedText w = words.get(e);
                int in = below ? t.scaled(22) : name, ww = Math.max(60, width - in), wh = w.heightAt(ww), high = below ? row + wh + t.scaled(Theme.SPACE_1) : Math.max(row, wh + t.scaled(6));
                if (place) {
                    b.setBounds(0, y + (below ? 0 : (high - row) / 2), Math.min(width, b.getPreferredSize().width), below ? row - t.scaled(4) : row);
                    w.setBounds(in, below ? y + row - t.scaled(4) : y + (high - wh) / 2, ww, wh);
                }
                y += high;
            }
            return y;
        }

        @Override
        public Dimension getPreferredSize() {
            int w = getWidth() > 0 ? getWidth() : Theme.current().scaled(560);
            return new Dimension(w, high(w, false));
        }

        @Override
        public void doLayout() {
            high(getWidth(), true);
        }
    }

    static String means(ProxyGate.Effect e, int minutes) {
        return switch (e) {
            case ASK -> "Request đứng ở Burp, bạn xem, sửa rồi bấm Gửi hoặc Hủy. Trình duyệt chờ tối đa " + minutes + " phút.";
            case FAKE_200 -> "Trang chạy tiếp như đã gửi xong, site không nhận gì, request nằm lại trên cây.";
            case DROP -> "Cắt kết nối, trang sẽ báo lỗi mạng. Request vẫn nằm lại trên cây.";
        };
    }

    static final class Effects extends Line {
        private static final long serialVersionUID = 1L;
        final Answers<ProxyGate.Effect> answers;
        private final transient Engine engine;

        Effects(MainPanel ui, SettingsPage page) {
            engine = ui.engine;
            answers = new Answers<>(List.of(ProxyGate.Effect.values()), e -> e.effect.label, e -> means(e, engine.config().heldWaitMinutes),
                    e -> page.keep(page.setting(EFFECT), e));
            add(answers);
        }

        @Override
        public void fill() {
            answers.show(engine.proxyGate().effect());
        }

        @Override
        public JComponent first() {
            return answers.first();
        }

        @Override
        public int high(int width, boolean place) {
            int h = answers.high(width, false);
            if (place) {
                answers.setBounds(0, 0, width, h);
                answers.high(width, true);
            }
            return h;
        }
    }

    // ------------------------------------------------------------------ trying
    /** One request that is not sent: what would become of it, and because of which rule. */
    static final class Trial extends Line {
        private static final long serialVersionUID = 1L;
        final JComboBox<String> method = new ThemedCombo<>(ActionPolicy.ALL_METHODS.toArray(new String[0]));
        final JTextField path = new JTextField();
        final BarButton branch = new BarButton("Nhánh đang crawl").glyph(Icons::folder);
        final Sentence says = new Sentence(false);
        final LinkButton many;
        private final transient MainPanel ui;
        private final transient SettingsPage page;
        /** Null = the branch being crawled. */
        private String at;
        private final Timer soon = new Timer(150, Ui.safe(e -> look()));

        Trial(MainPanel ui, SettingsPage page) {
            this.ui = ui;
            this.page = page;
            many = new LinkButton("Thử với mọi API đã bắt...", () -> GateTryForm.open(ui));
            wide(path, 360);
            path.setFont(Theme.current().monoFont);
            path.getAccessibleContext().setAccessibleName("Đường dẫn để thử");
            path.setToolTipText("Đường dẫn, hoặc cả địa chỉ có host");
            method.getAccessibleContext().setAccessibleName("Method để thử");
            ApiGroup g = ui.api == null ? null : ui.api.currentGroup();
            method.setSelectedItem(g == null ? "POST" : g.method());
            path.setText(g == null ? "/api/orders/15" : g.host() + g.path());
            method.addActionListener(Ui.safe(e -> look()));
            Ui.onType(path, soon::restart);
            soon.setRepeats(false);
            branch.setToolTipText("Có luật chỉ dùng khi đang crawl ở một nhánh");
            branch.opens(() -> {
                ClusterMenu m = ClusterMenu.popup();
                m.pick("Nhánh đang crawl", Text.cut(ui.engine.activeBranch().name(), 40), at == null, () -> at(null));
                m.item("Nhánh khác...", Icons::folder, () -> {
                    BranchPicker.Ask a = new BranchPicker.Ask("Thử như đang crawl ở nhánh nào", "Chỉ để thử, nhánh đang crawl giữ nguyên.", "Chọn nhánh");
                    a.start = at == null ? ui.engine.activeBranch().name() : at;
                    BranchPicker.open(ui, a, p -> at(p.path()));
                });
                return m.menu();
            });
            for (JComponent c : List.of(method, path, branch, says, many)) {
                c.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
                add(c);
            }
        }

        void at(String branch) {
            at = branch;
            this.branch.setText(branch == null ? "Nhánh đang crawl" : Text.cut(branch, 40));
            look();
        }

        @Override
        public void fill() {
            look();
        }

        /** Host and path of what is typed; without a host the one most APIs are of. */
        static String[] parts(String typed, Engine engine) {
            String s = typed.trim().replaceFirst("(?i)^https?://", "");
            int slash = s.indexOf('/');
            if (slash == 0 || s.isEmpty()) {
                ProxyGate.Settings g = engine.proxyGate();
                String host = !g.host().isEmpty() ? g.host() : engine.groups().stream().collect(Collectors.groupingBy(ApiGroup::host, java.util.TreeMap::new, Collectors.counting()))
                        .entrySet().stream().max(Map.Entry.comparingByValue(Comparator.naturalOrder())).map(Map.Entry::getKey).orElse("");
                return new String[] {host, s.isEmpty() ? "/" : s};
            }
            return new String[] {slash < 0 ? s : s.substring(0, slash), slash < 0 ? "/" : s.substring(slash)};
        }

        void look() {
            soon.stop();
            String m = String.valueOf(method.getSelectedItem());
            String[] p = parts(path.getText(), ui.engine);
            GateRules.Look l = ui.engine.gate().look(m, p[0], p[1], at);
            says.say(GateWords.look(ui.engine, l));
            page.arrange();
        }

        @Override
        public JComponent first() {
            return path;
        }

        @Override
        public int high(int width, boolean place) {
            Theme t = Theme.current();
            int y = side(List.of(method, path, branch), 0, 0, width, place) + t.scaled(6), h = says.heightAt(width);
            Dimension d = many.getPreferredSize();
            if (place) {
                says.setBounds(0, y, width, h);
                many.setBounds(-3, y + h + t.scaled(2), Math.min(width, d.width), d.height);
            }
            return y + h + t.scaled(2) + d.height;
        }
    }
}
