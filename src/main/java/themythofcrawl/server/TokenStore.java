package themythofcrawl.server;

import themythofcrawl.app.Prefs;
import themythofcrawl.core.Text;

/**
 * V_11.7: the tracking token stays on THIS machine only (Burp's own preferences, or memory for "this session only"):
 * never in a workspace, du-an.json, the team sheet, exports or logs.
 */
public final class TokenStore {
    static final String PREF = "tmoc.tracking.token";
    private final Prefs global;
    private final String key;
    private volatile String sessionToken;

    public TokenStore(Prefs global) {
        this(global, PREF);
    }

    /** V_14.10: another secret (e.g. the Elastic password) under its own preference key. */
    public TokenStore(Prefs global, String key) {
        this.global = global;
        this.key = key;
    }

    public String get() {
        String s = sessionToken;
        if (!Text.blank(s)) {
            return s;
        }
        return global == null ? "" : Text.nz(global.get(key));
    }

    public void set(String token, boolean sessionOnly) {
        String t = Text.nz(token).trim();
        if (sessionOnly) {
            sessionToken = t;
            if (global != null) {
                global.set(key, null);
            }
        } else {
            sessionToken = null;
            if (global != null) {
                global.set(key, t.isEmpty() ? null : t);
            }
        }
    }

    public boolean sessionOnly() {
        return !Text.blank(sessionToken);
    }

    public boolean present() {
        return !get().isEmpty();
    }

    /** "ab12…ef90" for display / logs. */
    public static String mask(String token) {
        String t = Text.nz(token);
        if (t.length() <= 8) {
            return t.isEmpty() ? "(chưa có)" : "••••";
        }
        return t.substring(0, 4) + "…" + t.substring(t.length() - 4);
    }
}
