package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;

import themythofcrawl.app.Engine;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * Hộp việc > Đang chờ: every kind of work that waits for you, how much there is of it, and one button for it. V_16.21: only what there is, the most
 * urgent first; the rest is named in one line. The number on the rail is the sum of the first part. Counting is cheap and throttled.
 */
final class Inbox {
    /**
     * One kind of waiting work.
     *
     * @param old     what it was called before, so that the quick search still finds it
     * @param hint    what it is about
     * @param says    the line below its name, with what is known about it now
     * @param counted false: only good to know, not in the number on the rail
     * @param page    its button opens a page that is worth opening with nothing waiting too
     */
    record Kind(String title, String old, String hint, Function<Theme, Theme.Token> tone, IntSupplier count, Supplier<String> says, String action, Runnable open,
                boolean counted, boolean page) {
        Kind onlyInfo() {
            return new Kind(title, old, hint, tone, count, says, action, open, false, page);
        }

        Kind opensPage() {
            return new Kind(title, old, hint, tone, count, says, action, open, counted, true);
        }

        Kind says(Supplier<String> now) {
            return new Kind(title, old, hint, tone, count, now, action, open, counted, page);
        }
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final Resume resume;
    final EmptyState empty;
    private final MainPanel ui;
    private final List<Kind> kinds = new ArrayList<>();
    private final List<InboxRow> rows = new ArrayList<>();
    private final Rows list = new Rows();
    /** What comes between the work and what is only good to know. */
    private final JLabel later = new JLabel("Không gấp, không tính vào số việc");
    final WrappedText rest = WrappedText.muted("", 400);
    private final BarButton start = new BarButton("Mở Thu thập").look(BarButton.Look.SOLID, t -> t.accent);
    private final Set<String> failed = new HashSet<>();
    private int[] counts = new int[0];
    private long countedAt;
    static final long RECOUNT_MS = 1500;

    Inbox(MainPanel ui) {
        this.ui = ui;
        resume = new Resume(ui);
        Engine e = ui.engine;
        add("Request chờ bạn duyệt", "Chờ duyệt (Cổng chặn)", "Request đang bị giữ ở Proxy: gửi tới site, giữ lại hoặc hủy", t -> t.danger,
                () -> e.proxyQueue().pendingCount(), "Mở Hàng chờ", () -> ui.queue.show(), k -> k.says(this::waits));
        add("Vai trò hết hạn đăng nhập", "", "Token hết hạn hoặc lần gửi thử bị trả 401. Đăng nhập lại rồi dán token mới, nếu không mọi lần gửi đều lỗi", t -> t.danger,
                () -> ui.roles.expiredEnabledRoles().size(), "Mở Vai trò", () -> ui.roles.openExpired(), k -> k.opensPage().says(this::expired));
        add("Chờ đẩy lên server", "", "Tự đẩy đang hỏi bạn, ví dụ vì API trùng hoặc không có trong file. Request đã tới site", t -> t.teal,
                () -> ui.autoPush.pending().size(), "Đẩy hoặc bỏ", () -> ui.selectTab(ui.autoPushQueue.panel), Kind::opensPage);
        add("API mới chờ xếp chỗ", "", "Bắt được nhưng bạn chưa xác nhận vị trí trên cây", t -> t.warning,
                () -> (int) e.pendingGroups().stream().filter(g -> !g.dupPending()).count(), "Xếp chỗ", () -> ui.showPlaces(PlacesPage.Part.WAITING, null), k -> k);
        add("API bắt trùng", "Lần bắt trùng", "API đã có, bắt lại ở chỗ mới: giữ thêm bản hay bỏ", t -> t.dup,
                () -> (int) e.pendingGroups().stream().filter(ApiGroup::dupPending).count(), "Xem", () -> ui.showPlaces(PlacesPage.Part.WAITING, PlacesPage.Wait.AGAIN), k -> k);
        add("Nhận diện API", "", "Chỗ trong đường dẫn có thể là session, tên, mã. Trả lời thì các đường dẫn đó thành một API", t -> t.dup,
                () -> e.sameApi().asked(), "Trả lời", () -> MarkDialog.questions(ui), k -> k);
        add("Sửa tay trong file tổng", "", "Bạn đã gõ thẳng vào file Excel tổng. Chọn chỗ lấy vào dự án, JCrawl chưa ghi đè file", t -> t.warning,
                () -> ui.project.hand().size(), "Xem và chọn", () -> HandDialog.open(ui), k -> k);
        add("Khác nhau khi gộp hai máy", "Khác nhau khi gộp", "Hai máy cùng đổi một chỗ. Đã lấy bản mới hơn, bản kia nằm trong Bản cũ của API", t -> t.warning,
                () -> (int) e.groups().stream().filter(g -> !g.mergeNotes().isEmpty()).count(), "Xem", () -> CarryDialogs.differences(ui), k -> k);
        add("API còn bản 200", "Còn bản 200", "Đang hiện lỗi vì đã gửi lại, bản 200 lúc bắt vẫn còn trong workspace", t -> t.success,
                () -> (int) e.groups().stream().filter(ApiGroup::recoverableOk).count(), "Lấy lại...", () -> RestoreOkForm.open(ui), k -> k);
        add("Lỗi đang mở", "", "API đã đánh dấu lỗi mà chưa sửa xong", t -> t.danger, this::openBugs, "Mở Lỗi", () -> ui.selectTab(ui.bugs.panel), k -> k.opensPage().says(this::bugs));

        add("Danh sách đẩy", "", "Request đã chọn để đẩy lên server hoặc xuất cho Logger++", t -> t.info,
                () -> ui.pushListPage.count(), "Mở danh sách", ui::openPushList, k -> k.onlyInfo().opensPage());
        add("Đối chiếu", "", "API chỉ có trong Burp history, chưa lên server, hoặc chỉ có trên server", t -> t.info,
                () -> ui.compare.todo(), "Mở Đối chiếu", () -> ui.selectTab(ui.comparePage.panel), k -> k.onlyInfo().opensPage());
        add("Server chưa đặt tên", "Server: chưa đặt tên", "Dòng trên server chưa có tên, JCrawl đã biết API đó ở nhánh nào", t -> t.info,
                this::unnamed, "Đặt tên", () -> ui.server.show(ServerPage.Tab.TODO, ServerFacts.Kind.NAME), k -> k.onlyInfo().opensPage());

        start.addActionListener(Ui.safe(x -> ui.selectTab(ui.treeViews)));
        empty = new EmptyState(t -> Icons.check(t.success.text(), 28), "Không có việc nào đang chờ", "Request bị chặn, API mới, phiên hết hạn... sẽ hiện ở đây", start);
        list.add(resume.panel);
        rows.stream().filter(r -> kinds.get(rows.indexOf(r)).counted()).forEach(list::add);
        later.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_4, Theme.SPACE_4, Theme.SPACE_2, Theme.SPACE_4));
        list.add(later);
        rows.stream().filter(r -> !kinds.get(rows.indexOf(r)).counted()).forEach(list::add);
        list.add(rest);
        list.add(empty);
        JScrollPane s = MainPanel.scroll(list);
        s.setBorder(BorderFactory.createEmptyBorder());
        s.getVerticalScrollBar().setUnitIncrement(20);
        panel.add(s, BorderLayout.CENTER);
        recount(true);
        ui.compare.shownBy(panel::isShowing);
        ui.compare.onChange(() -> recount(true));
    }

    private void add(String title, String old, String hint, Function<Theme, Theme.Token> tone, IntSupplier count, String action, Runnable open, UnaryOperator<Kind> more) {
        Kind k = more.apply(new Kind(title, old, hint, tone, count, () -> hint, action, open, true, false));
        kinds.add(k);
        InboxRow r = new InboxRow(tone, null, title, action, open);
        r.setVisible(false);
        Ui.key(r.go, "DOWN", () -> step(r, 1));
        Ui.key(r.go, "UP", () -> step(r, -1));
        rows.add(r);
    }

    /** To the button of the next row that is shown. */
    private void step(InboxRow from, int way) {
        List<InboxRow> l = shown();
        int to = l.indexOf(from) + way;
        if (to >= 0 && to < l.size()) {
            l.get(to).go.requestFocusInWindow();
            list.scrollRectToVisible(l.get(to).getBounds());
        }
    }

    /** The rows there are now, as they stand. */
    List<InboxRow> shown() {
        List<InboxRow> l = new ArrayList<>();
        for (Component c : list.getComponents()) {
            if (c instanceof InboxRow r && r != resume.panel && r.isVisible()) {
                l.add(r);
            }
        }
        return l;
    }

    // ------------------------------------------------------------------ what is known about each
    private String waits() {
        long first = ui.engine.proxyQueue().pending().stream().mapToLong(p -> p.createdAtMs()).min().orElse(0);
        long left = first + ui.engine.config().heldWaitMinutes * 60_000L - System.currentTimeMillis();
        return first == 0 ? kinds.get(0).hint() : "Trình duyệt đang đợi, còn " + (left < 60_000 ? "chưa tới 1 phút" : left / 60_000 + " phút") + ". Hết giờ thì JCrawl giữ request lại, không gửi";
    }

    private String expired() {
        List<String> l = ui.roles.expiredEnabledRoles();
        return names(l) + (l.isEmpty() ? "" : ". ") + "Đăng nhập lại rồi dán token mới, nếu không mọi lần gửi đều lỗi";
    }

    private static String names(List<String> l) {
        return l.size() <= 4 ? String.join(", ", l) : String.join(", ", l.subList(0, 3)) + " và " + (l.size() - 3) + " vai trò khác";
    }

    private String bugs() {
        Map<BugMark.Severity, Integer> n = new EnumMap<>(BugMark.Severity.class);
        for (Engine.BugRow r : ui.engine.bugRows()) {
            if (r.bug().status().open()) {
                n.merge(r.bug().severity(), 1, Integer::sum);
            }
        }
        return n.isEmpty() ? "" : n.entrySet().stream().map(e -> e.getValue() + " " + e.getKey().label.toLowerCase(Locale.ROOT)).collect(Collectors.joining(", "));
    }

    private int unnamed() {
        return ServerFacts.unnamed(ui.tracking.result());
    }

    private int openBugs() {
        return (int) ui.engine.bugRows().stream().filter(r -> r.bug().status().open()).count();
    }

    List<Kind> kinds() {
        return kinds;
    }

    /** Counts per kind (cached {@link #RECOUNT_MS}). */
    int[] counts() {
        recount(false);
        return counts.clone();
    }

    /** Work that waits on you now (the number on the rail): everything that is not only good to know. */
    int total() {
        recount(false);
        int t = 0;
        for (int i = 0; i < counts.length; i++) {
            if (kinds.get(i).counted()) {
                t += counts[i];
            }
        }
        return t;
    }

    /** The counts are old: the next tick counts again, once, however many requests came in between. */
    void soon() {
        countedAt = 0;
    }

    void recount(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - countedAt < RECOUNT_MS && counts.length == kinds.size()) {
            return;
        }
        countedAt = now;
        int[] c = new int[kinds.size()];
        for (int i = 0; i < c.length; i++) {
            try {
                c[i] = Math.max(0, kinds.get(i).count().getAsInt());
                failed.remove(kinds.get(i).title());
            } catch (RuntimeException ex) {
                if (failed.add(kinds.get(i).title())) {                       // said once, not every second
                    ui.engine.log("Không đếm được việc \"" + kinds.get(i).title() + "\": " + ex, null);
                }
            }
        }
        boolean others = false;
        for (int i = 0; i < c.length; i++) {
            others |= counts.length != c.length || c[i] > 0 != counts[i] > 0;
        }
        counts = c;
        boolean went = resume.sync();
        for (int i = 0; i < c.length; i++) {
            if (c[i] > 0) {
                rows.get(i).show(HistoryPane.number(c[i]), kinds.get(i).says().get());
            }
        }
        if (others || went) {
            parts();
        }
    }

    /** Which rows there are, which of them has the main button, and what is named in the last line. */
    private void parts() {
        List<InboxRow> before = shown();
        int at = -1;
        for (int i = 0; i < before.size(); i++) {
            at = before.get(i).go.isFocusOwner() ? i : at;
        }
        boolean first = true, work = false, info = false;
        List<String> zero = new ArrayList<>();
        for (int i = 0; i < counts.length; i++) {
            Kind k = kinds.get(i);
            boolean on = counts[i] > 0;
            rows.get(i).setVisible(on);
            rows.get(i).main(on && first && k.counted());
            first &= !(on && k.counted());
            work |= on && k.counted();
            info |= on && !k.counted();
            if (!on) {
                zero.add(k.title());
            }
        }
        rest.setText("Không có gì chờ ở: " + String.join(", ", zero) + ".");
        later.setText(work ? "Không gấp, không tính vào số việc" : "Không có việc nào cần làm ngay. Khi rảnh:");
        later.setVisible(info);
        rest.setVisible((work || info) && !zero.isEmpty());
        empty.setVisible(!work && !info);
        resume.main(first);
        start.setVisible(!resume.panel.isVisible());
        list.revalidate();
        list.repaint();
        List<InboxRow> now = shown();
        if (at >= 0 && !now.isEmpty() && !before.get(at).isVisible()) {           // the work was done: on to the next
            now.get(Math.min(at, now.size() - 1)).go.requestFocusInWindow();
        }
    }

    /** One below the other, as wide as the page, each as high as it needs to be. */
    private static final class Rows extends JPanel implements Scrollable {
        private static final long serialVersionUID = 1L;

        Rows() {
            super(null);
        }

        private int arrange(int width, boolean place) {
            int y = 0;
            for (Component c : getComponents()) {
                if (c.isVisible()) {
                    int h;
                    if (c instanceof InboxRow r) {
                        h = r.heightAt(width);
                    } else if (c instanceof WrappedText t) {
                        int pad = Theme.current().scaled(Theme.SPACE_4), w = Math.max(80, width - 2 * pad);
                        h = t.heightAt(w);
                        if (place) {
                            c.setBounds(pad, y + pad, w, h);
                        }
                        y += h + 2 * pad;
                        continue;
                    } else {
                        if (c.getWidth() != width) {
                            c.setSize(width, Math.max(1, c.getHeight()));                 // what wraps asks for its width
                        }
                        h = c.getPreferredSize().height;
                        if (place && c instanceof EmptyState) {
                            h = Math.max(h, getHeight() - y);
                        }
                    }
                    if (place) {
                        c.setBounds(0, y, width, h);
                    }
                    y += h;
                }
            }
            return y;
        }

        @Override
        public void doLayout() {
            arrange(getWidth(), true);
        }

        @Override
        public Dimension getPreferredSize() {
            int w = getParent() != null && getParent().getWidth() > 0 ? getParent().getWidth() : Theme.current().scaled(700);
            return new Dimension(w, arrange(w, false));
        }

        @Override
        public void updateUI() {
            super.updateUI();
            setBackground(Theme.current().surface);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return new Dimension(getPreferredSize().width, Theme.current().scaled(400));
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction) {
            return Theme.current().scaled(20);
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction) {
            return Math.max(20, r.height - 40);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
    }
}
