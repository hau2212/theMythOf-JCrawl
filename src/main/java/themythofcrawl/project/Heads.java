package themythofcrawl.project;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import themythofcrawl.core.Json;
import themythofcrawl.export.Labels;

/**
 * V_16.18: what the headings of a file mean: a file for the client can be in English and its columns can have any name. The round notes them when
 * the file is made; a file from before that has the usual ones, in one of the two languages.
 */
final class Heads {
    static final String NOTE = "heads";

    private final Map<String, Map<String, String>> noted = new HashMap<>();

    private Heads() {
    }

    static Heads of(Path round) {
        Heads h = new Heads();
        Map<String, Object> m = round == null ? Map.of() : Json.obj(ClientRound.info(round), NOTE);
        m.forEach((sheet, of) -> {
            if (of instanceof Map<?, ?> cols) {
                Map<String, String> x = new HashMap<>();
                cols.forEach((heading, id) -> x.put(Labels.plain(String.valueOf(heading)), String.valueOf(id)));
                h.noted.put(sheet, x);
            }
        });
        return h;
    }

    /** The round a file of it lies in. */
    static Heads near(Path original) {
        Path p = original == null || original.getParent() == null ? null : original.getParent().getParent();
        return of(p);
    }

    /** @param sheet a sheet the client has renamed is still one of ours */
    boolean is(String col, String sheet, String heading) {
        String h = Labels.plain(heading);
        if (h.isEmpty()) {
            return false;
        }
        Map<String, String> of = noted.get(sheet);
        if (of != null) {
            return col.equals(of.get(h));
        }
        for (Map<String, String> x : noted.values()) {
            if (x.containsKey(h)) {
                return col.equals(x.get(h));
            }
        }
        return Labels.says("col." + col, heading);
    }

    /** The account a column is about, "" = none. */
    String account(String sheet, String heading, ProjectConfig cfg) {
        String id = noted.getOrDefault(sheet, Map.of()).getOrDefault(Labels.plain(heading), "");
        if (id.startsWith(Columns.ACC_PREFIX)) {
            return id.substring(Columns.ACC_PREFIX.length());
        }
        if (id.isEmpty()) {
            for (ProjectConfig.Account a : cfg.accounts) {
                if (heading.equals(a.display()) || heading.equals(a.letter())) {
                    return a.letter();
                }
            }
        }
        return "";
    }
}
