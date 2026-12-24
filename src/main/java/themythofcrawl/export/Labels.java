package themythofcrawl.export;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;

import themythofcrawl.core.Text;

/**
 * V_16.18: every word JCrawl itself writes into a file, in the two languages a file can be in. What a person typed (questions, notes, paths) is
 * never translated by a machine: it would have to leave this computer.
 */
public final class Labels {
    public static final Labels VI = new Labels("vi", "Tiếng Việt"), EN = new Labels("en", "English");

    public final String code;
    public final String name;
    private final Map<String, String> words = new TreeMap<>();

    private Labels(String code, String name) {
        this.code = code;
        this.name = name;
        try (InputStream in = Labels.class.getResourceAsStream("/export/labels_" + code + ".properties")) {
            Properties p = new Properties();
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            p.forEach((k, v) -> words.put(String.valueOf(k), String.valueOf(v)));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Labels of(String code) {
        return "en".equals(code) ? EN : VI;
    }

    public Set<String> keys() {
        return words.keySet();
    }

    /** {0}, {1}... are put in; a key that is not there is shown as it is, so that a file still comes out. */
    public String t(String key, Object... in) {
        String s = words.getOrDefault(key, key);
        for (int i = 0; i < in.length; i++) {
            s = s.replace("{" + i + "}", String.valueOf(in[i]));
        }
        return s;
    }

    public String of(Enum<?> e) {
        return e == null ? "" : t(key(e));
    }

    /** "QaItem.Status.OPEN" */
    static String key(Enum<?> e) {
        String c = e.getDeclaringClass().getName();
        return c.substring(c.lastIndexOf('.') + 1).replace('$', '.') + "." + e.name();
    }

    /** "Lộ thông tin · Cao · Nghi ngờ (role B)", as the records of the team keep it, in the words of this file. */
    public String bug(String kept) {
        if (this == VI) {
            return kept;
        }
        String[] part = kept.split(" · ", 3), of = {"BugMark.Type.", "BugMark.Severity.", "BugMark.Status."};
        for (int i = 0; i < part.length; i++) {
            int more = part[i].indexOf(" (");
            String word = more < 0 ? part[i] : part[i].substring(0, more), rest = more < 0 ? "" : part[i].substring(more), start = of[i];
            part[i] = VI.words.entrySet().stream().filter(e -> e.getKey().startsWith(start) && e.getValue().equals(word)).map(e -> t(e.getKey())).findFirst().orElse(word) + rest;
        }
        return String.join(" · ", part);
    }

    /** The words of this key in both languages: what a file that comes back may say. */
    public static List<String> both(String key) {
        return VI.t(key).equals(EN.t(key)) ? List.of(VI.t(key)) : List.of(VI.t(key), EN.t(key));
    }

    /** The same heading, whatever the case, the accents and the spaces. */
    public static boolean says(String key, String heading) {
        return both(key).stream().anyMatch(w -> plain(w).equals(plain(heading)));
    }

    public static String plain(String heading) {
        return Text.fold(heading).replaceAll("[^a-z0-9]+", " ").strip();
    }

    static List<String> missing() {
        List<String> l = new ArrayList<>();
        VI.keys().stream().filter(k -> !EN.words.containsKey(k)).forEach(k -> l.add("en: " + k));
        EN.keys().stream().filter(k -> !VI.words.containsKey(k)).forEach(k -> l.add("vi: " + k));
        return l;
    }
}
