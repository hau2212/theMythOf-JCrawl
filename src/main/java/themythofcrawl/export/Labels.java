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
        if (in.length == 0 || s.indexOf('{') < 0) {
            return s;
        }
        StringBuilder x = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {                          // once through: what is put in may have a {1} of its own
            int n = s.charAt(i) == '{' && i + 2 < s.length() && s.charAt(i + 2) == '}' ? s.charAt(i + 1) - '0' : -1;
            if (n >= 0 && n < in.length) {
                x.append(in[n]);
                i += 2;
            } else {
                x.append(s.charAt(i));
            }
        }
        return x.toString();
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

    // ------------------------------------------------------------------ V_16.20: what the screens say
    /** A sentence of the screens with the places where something is put in; {@code rank}: the one with more words of its own first. */
    private record Saying(java.util.regex.Pattern is, String key, List<Integer> at, int rank) {
    }

    /** "Bị chặn (403)": what stands before the code is a word of its own. In every other gap stands something of somebody else. */
    private static final String WITH_CODE = "say.v.status";
    private static final Map<String, String> WHOLE = new java.util.HashMap<>();
    private static final List<Saying> OPEN = new ArrayList<>();

    static {
        java.util.regex.Pattern hole = java.util.regex.Pattern.compile("\\{(\\d)}");
        VI.words.forEach((k, v) -> {
            if (!k.startsWith("say.") && !Character.isUpperCase(k.charAt(0))) {
                return;
            }
            java.util.regex.Matcher m = hole.matcher(v);
            StringBuilder x = new StringBuilder();
            List<Integer> at = new ArrayList<>();
            int from = 0;
            while (m.find()) {
                x.append(java.util.regex.Pattern.quote(v.substring(from, m.start()))).append("(.*)");
                at.add(Integer.parseInt(m.group(1)));
                from = m.end();
            }
            if (at.isEmpty()) {
                WHOLE.putIfAbsent(v, k);
            } else {
                x.append(java.util.regex.Pattern.quote(v.substring(from)));
                OPEN.add(new Saying(java.util.regex.Pattern.compile(x.toString(), java.util.regex.Pattern.DOTALL), k, at, v.length() - 3 * at.size()));
            }
        });
        OPEN.sort(java.util.Comparator.comparingInt((Saying s) -> -s.rank).thenComparing(Saying::key));
    }

    /**
     * What JCrawl says on its screens, in Vietnamese, in the words of this file. What it does not know stays: it may be from somebody else.
     */
    public String say(String said) {
        if (this == VI || said.isEmpty() || said.chars().noneMatch(Character::isLetter)) {
            return said;
        }
        String whole = WHOLE.get(said);
        if (whole != null) {
            return t(whole);
        }
        int code = said.lastIndexOf(" (");
        if (code > 0 && said.substring(code).matches(" \\(\\d+\\)") && WHOLE.containsKey(said.substring(0, code))) {
            return t(WITH_CODE, t(WHOLE.get(said.substring(0, code))), said.substring(code + 2, said.length() - 1));
        }
        for (Saying s : OPEN) {
            java.util.regex.Matcher m = s.is.matcher(said);
            if (m.matches() && !s.key.equals(WITH_CODE)) {
                Object[] in = new Object[10];
                java.util.Arrays.fill(in, "");
                for (int i = 0; i < s.at.size(); i++) {
                    in[s.at.get(i)] = m.group(i + 1);
                }
                return t(s.key, in);
            }
        }
        return said;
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
