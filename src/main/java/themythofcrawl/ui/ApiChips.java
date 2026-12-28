package themythofcrawl.ui;

import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;

import themythofcrawl.core.ApiLook;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.FilterChip;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.theme.Theme;

/** V_16.21: "Tất cả 24, Cần xem 3, Chưa gửi 11...": the same chips over the log and over the API table. A kind there is none of has no chip. */
final class ApiChips {
    final FilterChip all = new FilterChip("", null);
    final Map<ApiLook, FilterChip> of = new EnumMap<>(ApiLook.class);
    private final Runnable changed;
    private ApiLook on;

    ApiChips(Runnable changed) {
        this.changed = changed;
        all.setToolTipText("Mọi API, bỏ điều kiện đang chọn");
        all.addActionListener(Ui.safe(e -> choose(null)));
        all.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        for (ApiLook l : ApiLook.values()) {
            FilterChip c = new FilterChip("", tone(l));
            c.setToolTipText(l.tip);
            c.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
            c.addActionListener(Ui.safe(e -> choose(on == l ? null : l)));
            of.put(l, c);
        }
    }

    static Function<Theme, Theme.Token> tone(ApiLook l) {
        return switch (l) {
            case LOOK -> t -> t.warning;
            case ACCESS -> t -> t.critical;
            case BROKEN -> t -> t.danger;
            case UNSENT -> t -> t.neutral;
            case WAITING -> t -> t.pending;
            case TWICE -> t -> t.dup;
            case FINE -> t -> t.success;
        };
    }

    void put(OneRow bar) {
        bar.left(all);
        of.values().forEach(bar::left);
        for (ApiLook l : new ApiLook[] {ApiLook.FINE, ApiLook.TWICE, ApiLook.WAITING, ApiLook.UNSENT, ApiLook.BROKEN, ApiLook.ACCESS, ApiLook.LOOK}) {
            bar.squeeze(l.name(), of.get(l));          // one after the other, what matters most keeps its words the longest
        }
    }

    ApiLook on() {
        return on;
    }

    void choose(ApiLook l) {
        on = l;
        changed.run();
    }

    /** Without asking for anything: the caller shows it. */
    void set(ApiLook l) {
        on = l;
    }

    boolean lets(ApiGroup g) {
        return on == null || on.is(g);
    }

    /** The numbers of these APIs; what is chosen stays chosen, with 0 too, so that it can be seen and taken away. */
    void show(OneRow bar, Collection<ApiGroup> gs) {
        all.set("Tất cả", String.valueOf(gs.size()), on == null);
        ApiLook.count(gs).forEach((l, n) -> {
            of.get(l).set(l.label, String.valueOf(n), on == l);
            bar.want(of.get(l), n > 0 || on == l);
        });
    }
}
