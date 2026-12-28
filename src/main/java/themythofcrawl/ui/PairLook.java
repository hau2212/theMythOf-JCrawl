package themythofcrawl.ui;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

import themythofcrawl.app.Prefs;

/**
 * V_16.24: how a request and its response are shown on one page, or on the pages that share it: one of them or both, beside or below each
 * other, and where the line between them is. That is kept as a part of the whole, never as pixels, so it is right in a window of any size. EDT.
 */
final class PairLook {
    enum Show {
        REQUEST("Request", "Chỉ xem request, hết bề rộng khung"), BOTH("Cả hai", "Xem request và response cùng lúc. Kéo thanh ở giữa để chia lại, kéo sát mép để thu một bên, bấm hai lần để chia đôi"),
        RESPONSE("Response", "Chỉ xem response, hết bề rộng khung");

        final String label, tip;

        Show(String label, String tip) {
            this.label = label;
            this.tip = tip + " (Ctrl+Alt+R đổi vòng)";
        }
    }

    /** "Theo nhánh" and "Bảng API" show the same thing: one choice for both. */
    static final String CALLS = "tmoc.ui.pair.", BUGS = "tmoc.ui.bugs.pair.", PUSH = "tmoc.ui.push.pair.", COMPOSER = "tmoc.ui.composer.pair.";
    private static final int HALF = 500;

    private final Prefs prefs;
    private final String key;
    private final Set<TwoSides> users = Collections.newSetFromMap(new WeakHashMap<>());
    private Show show = Show.BOTH;
    private boolean below;
    /** Of a thousand: how much the request has when they are beside each other, and when it is above. */
    private int wide = HALF, high = HALF;

    PairLook(Prefs prefs, String key) {
        this.prefs = prefs;
        this.key = key;
        for (Show s : Show.values()) {
            show = s.name().equals(prefs.get(key + "show")) ? s : show;
        }
        below = "1".equals(prefs.get(key + "below"));
        wide = part(prefs.get(key + "wide"));
        high = part(prefs.get(key + "high"));
    }

    private static int part(String s) {
        int n = s != null && s.matches("\\d{1,3}") ? Integer.parseInt(s) : HALF;
        return n < 1 ? HALF : n;
    }

    void uses(TwoSides s) {
        users.add(s);
    }

    Show show() {
        return show;
    }

    boolean below() {
        return below;
    }

    double part() {
        return (below ? high : wide) / 1000.0;
    }

    void show(Show s) {
        if (show != s) {
            show = s;
            prefs.set(key + "show", s.name());
            changed();
        }
    }

    void below(boolean on) {
        if (below != on) {
            below = on;
            prefs.set(key + "below", on ? "1" : "0");
            changed();
        }
    }

    void part(double of) {
        int n = (int) Math.round(Math.max(0.001, Math.min(0.999, of)) * 1000);
        if (n != (below ? high : wide)) {
            if (below) {
                high = n;
            } else {
                wide = n;
            }
            prefs.set(key + (below ? "high" : "wide"), String.valueOf(n));
        }
        changed();
    }

    private void changed() {
        List.copyOf(users).forEach(TwoSides::follow);
    }
}
