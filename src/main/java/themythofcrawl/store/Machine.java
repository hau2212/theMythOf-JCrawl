package themythofcrawl.store;

import java.security.SecureRandom;
import java.util.HexFormat;

import themythofcrawl.app.Prefs;
import themythofcrawl.core.Text;

/**
 * V_16.13: which computer did something. The id is random and the name is what the user typed: nothing is read from the
 * computer (no host name, no account name).
 */
public record Machine(String id, String name) {
    static final String PREF_ID = "tmoc.machine.id";
    static final String PREF_NAME = "tmoc.machine.name";
    public static final String DEFAULT_NAME = "Máy này";

    public static Machine of(Prefs prefs) {
        String id = prefs == null ? null : prefs.get(PREF_ID);
        if (Text.blank(id)) {
            byte[] b = new byte[6];
            new SecureRandom().nextBytes(b);
            id = HexFormat.of().formatHex(b);
            if (prefs != null) {
                prefs.set(PREF_ID, id);
            }
        }
        String name = prefs == null ? null : prefs.get(PREF_NAME);
        return new Machine(id, Text.blank(name) ? DEFAULT_NAME : name.trim());
    }

    public static Machine rename(Prefs prefs, String name) {
        prefs.set(PREF_NAME, Text.nz(name).trim());
        return of(prefs);
    }

    public boolean named() {
        return !DEFAULT_NAME.equals(name);
    }
}
