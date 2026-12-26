package themythofcrawl.ui;

import java.awt.Color;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import javax.swing.Icon;
import javax.swing.JComponent;

import themythofcrawl.core.ConfigWords;

/** V_16.21: one line of the page Cài đặt: what it is called, how it is changed, and where its value is kept. */
final class Setting {
    /** The list at the left. The last three are pages of their own. */
    enum Part {
        CATCH("Bắt API", Icons::aim, "Request nào đi qua Proxy thì được đưa vào cây. Request bạn tự đưa vào bằng chuột phải thì không qua các bộ lọc này."),
        SAME("Trùng và vị trí", Icons::dup, "Gặp lại một API đã có thì làm gì, và API mới nằm ở nhánh nào."),
        SEND("Gửi request", Icons::send, "JCrawl gửi lại API bằng từng vai trò nhanh hay chậm, và gửi qua đâu."),
        GATE("Chặn", Icons::strategyShield, "Request thao tác (POST, PUT, PATCH, DELETE) có được đi tới site hay không."),
        EXCEL("File Excel", Icons::excel, "File chuẩn là danh sách API khách đưa. JCrawl dùng nó để biết API nào còn thiếu."),
        SERVER("Server", Icons::upload, "Server theo dõi của nhóm. Token và mật khẩu chỉ nằm trong bộ nhớ, tắt Burp là mất."),
        LOOK("Giao diện", Icons::show, "Cây, chữ và nút hiện ra thế nào."),
        WORKSPACE("Workspace", Icons::folder, "API đã bắt nằm ở đâu trên máy, và mang sang máy khác."),
        CHECK("Tự kiểm tra", Icons::shield, ""),
        LOG("Nhật ký", Icons::document, ""),
        REPORT("Báo lỗi", Icons::alertMark, "");

        final String title, about;
        final BiFunction<Color, Integer, Icon> icon;

        Part(String title, BiFunction<Color, Integer, Icon> icon, String about) {
            this.title = title;
            this.icon = icon;
            this.about = about;
        }

        /** A page of its own under Hỗ trợ, no lines. */
        boolean support() {
            return ordinal() >= CHECK.ordinal();
        }
    }

    /** DO: a button that opens something; INFO: only words; OWN: a control made for just this line ({@link Own}). */
    enum Kind { SWITCH, CHOICE, NUMBER, TEXT, DO, INFO, HEAD, OWN }

    /** V_16.22: the control of a line that needs more than a switch, a list or a field. */
    interface Own extends SettingsPage.Fits {
        /** Shows what is stored; what is chosen or typed and not complete yet stays. */
        void fill();

        /** The page is left: keeps what is complete and forgets the rest. */
        default void leave() {
        }

        /** Why what is on it is not kept yet; "" = it is. */
        default String missing() {
            return "";
        }

        /** What the keyboard starts with. */
        default JComponent first() {
            return null;
        }
    }

    final Part part;
    final Kind kind;
    /** The key it is stored with; of a button or a head just a name of its own. */
    final String key;
    final String name;
    String hint = "";
    String old = "";
    boolean rare;
    /** A rare line is there all the same when this says so: normally when its value is not the usual one. */
    BooleanSupplier stays = this::changed;
    /** Only the search finds it: it leads to a page of Hỗ trợ. */
    boolean sought;
    boolean wide;
    /** OWN: over the whole width, without the name at the left. */
    boolean whole;
    Supplier<? extends JComponent> own;
    String place = "";
    int least, most;
    String unit = "";
    List<ConfigWords.Choice> choices = List.of();
    Supplier<Object> get = () -> null;
    /** It has a value of its own; an {@link Kind#OWN} line may only show something. */
    private boolean kept;
    Consumer<Object> set = v -> { };
    /** The value it has on a new machine; null when there is nothing to go back to. */
    Object usual;
    /** Instead of {@link #set}: keeps a value and returns what takes that back. */
    Function<Object, Runnable> how;
    /** What it does right now, when that is more than {@link #hint} says. */
    Supplier<String> says;
    BooleanSupplier can = () -> true;
    /** Why it cannot be changed now. */
    String cannot = "";
    String button = "";
    Runnable run = () -> { };

    private Setting(Part part, Kind kind, String key, String name) {
        this.part = part;
        this.kind = kind;
        this.key = key;
        this.name = name;
    }

    /** A setting that has its words in {@link ConfigWords}. */
    static Setting of(Part part, String key) {
        ConfigWords.Word w = ConfigWords.of(key);
        Setting s = new Setting(part, Kind.valueOf(w.kind().name()), key, w.name());
        s.hint = w.hint();
        s.old = w.old();
        s.least = w.least();
        s.most = w.most();
        s.unit = w.unit();
        s.choices = w.choices();
        return s;
    }

    static Setting flip(Part part, String key, String name, String hint, String old) {
        return new Setting(part, Kind.SWITCH, key, name).words(hint, old);
    }

    static Setting pick(Part part, String key, String name, String hint, String old, List<ConfigWords.Choice> choices) {
        Setting s = new Setting(part, Kind.CHOICE, key, name).words(hint, old);
        s.choices = choices;
        return s;
    }

    /** A line that opens something instead of holding a value. {@code says}: how things are now. */
    static Setting act(Part part, String key, String name, String button, Supplier<String> says, Runnable run) {
        Setting s = new Setting(part, Kind.DO, key, name);
        s.button = button;
        s.says = says;
        s.run = run;
        return s;
    }

    /** A value that is not changed here. */
    static Setting info(Part part, String key, String name, Supplier<Object> value, Supplier<String> says) {
        Setting s = new Setting(part, Kind.INFO, key, name);
        s.get = value;
        s.says = says;
        return s;
    }

    /** {@code make}: a component that is an {@link Own} too. */
    static Setting own(Part part, String key, String name, String find, Supplier<? extends JComponent> make) {
        Setting s = new Setting(part, Kind.OWN, key, name).words("", find);
        s.own = make;
        s.set = null;
        return s;
    }

    static Setting head(Part part, String name) {
        return new Setting(part, Kind.HEAD, "head:" + name, name);
    }

    private Setting words(String hint, String old) {
        this.hint = hint;
        this.old = old;
        return this;
    }

    Setting find(String words) {
        old = words;
        return this;
    }

    Setting seldom() {
        rare = true;
        return this;
    }

    Setting seldom(BooleanSupplier unless) {
        stays = unless;
        return seldom();
    }

    Setting sought() {
        sought = true;
        return this;
    }

    Setting wide() {
        wide = true;
        return this;
    }

    Setting whole() {
        whole = true;
        return this;
    }

    /** What stands in an empty field. */
    Setting like(String example) {
        place = example;
        return this;
    }

    Setting says(Supplier<String> now) {
        says = now;
        return this;
    }

    Setting only(BooleanSupplier when, String why) {
        can = when;
        cannot = why;
        return this;
    }

    Setting kept(Supplier<Object> get, Consumer<Object> set, Object usual) {
        this.get = get;
        this.kept = true;
        this.set = set;
        this.usual = usual;
        return this;
    }

    /** Kept by {@code how}, which returns what takes it back, or null when nothing is other than before. There is no usual value. */
    Setting kept(Supplier<Object> get, Function<Object, Runnable> how) {
        this.get = get;
        this.kept = true;
        this.how = how;
        return this;
    }

    boolean holds() {
        return kind != Kind.DO && kind != Kind.INFO && kind != Kind.HEAD && (kind != Kind.OWN || kept);
    }

    boolean changed() {
        return holds() && usual != null && !same(get.get(), usual);
    }

    static boolean same(Object a, Object b) {
        return String.valueOf(a).equals(String.valueOf(b));
    }

    ConfigWords.Choice choice(Object v) {
        return choices.stream().filter(c -> same(c.value(), v)).findFirst().orElse(null);
    }

    /** "Bật", "Vừa", "700 ms". */
    String shown(Object v) {
        if (v instanceof Boolean b) {
            return b ? "Bật" : "Tắt";
        }
        ConfigWords.Choice c = choice(v);
        String s = String.valueOf(v);
        return c != null ? c.label() : s.isBlank() ? "(trống)" : unit.isEmpty() ? s : unit.equals("%") ? s + "%" : s + " " + unit;
    }

    /** The grey words at the right. */
    String now() {
        if (!can.getAsBoolean()) {
            return cannot;
        }
        String live = says == null ? "" : says.get();
        ConfigWords.Choice c = kind == Kind.CHOICE ? choice(get.get()) : null;
        String of = c == null || c.say().isEmpty() ? hint : c.say();
        return live == null || live.isEmpty() ? of : live;
    }

    /** Everything the search looks at. */
    String text() {
        StringBuilder sb = new StringBuilder(name).append(' ').append(hint).append(' ').append(old).append(' ').append(button).append(' ').append(part.title);
        choices.forEach(c -> sb.append(' ').append(c.label()).append(' ').append(c.say()));
        return Commands.fold(sb.toString());
    }
}
