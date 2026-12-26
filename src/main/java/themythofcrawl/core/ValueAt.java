package themythofcrawl.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * V_16.22: one place in an answer, written down by hand ("ID mới nằm ở"): {@code $.data.id}, {@code $.items[0].id}, {@code $["order.no"]},
 * {@code header:Location} or {@code regex:"code":"(\w+)"}. Pure.
 */
public final class ValueAt {
    /** A value of an answer that can be an ID. {@code id}: its name says so. */
    public record Offer(String expr, String value, boolean id) {
    }

    private static final int MOST = 32, DEEP = 6, LONG = 128;
    private static final long PATIENCE_NS = 400_000_000L;

    private ValueAt() {
    }

    private static boolean starts(String expr, String kind) {
        return expr.regionMatches(true, 0, kind, 0, kind.length());
    }

    /** What stands there, as it stands there; null = nothing does, or the expression is wrong. */
    public static String read(byte[] response, String expr) {
        String e = Text.nz(expr).trim();
        if (response == null || response.length == 0 || e.isEmpty() || wrong(e) != null) {
            return null;
        }
        if (starts(e, "header:")) {
            return ofHeader(HttpBytes.header(response, e.substring(7).trim()));
        }
        String body = new String(response, HttpBytes.bodyOffset(response), HttpBytes.bodyLength(response), StandardCharsets.UTF_8);
        if (starts(e, "regex:")) {
            try {
                Matcher m = Pattern.compile(e.substring(6).trim()).matcher(new Patient(body, System.nanoTime() + PATIENCE_NS));
                return m.find() ? m.group(m.groupCount() > 0 ? 1 : 0) : null;
            } catch (IllegalStateException | StackOverflowError slow) {
                return null;                                                         // (a+)+b on a long answer
            }
        }
        Object at = json(body);
        for (Object step : steps(e)) {
            at = step instanceof Integer i ? at instanceof List<?> l && i < l.size() ? l.get(i) : null : at instanceof Map<?, ?> m ? m.get(step) : null;
        }
        return at == null || at instanceof Map || at instanceof List ? null : String.valueOf(at);
    }

    /** {@link #read}, when it can be an ID; else null. */
    public static String id(byte[] response, String expr) {
        String v = read(response, expr), id = v == null ? "" : v.trim();
        return id.isEmpty() || id.length() > LONG || id.equals("true") || id.equals("false") || id.chars().anyMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c)) ? null : id;
    }

    /** "https://shop.test/api/orders/91?x=1" names 91; "91" is 91. */
    private static String ofHeader(String value) {
        String v = value == null ? "" : value.trim();
        if (v.indexOf('/') < 0) {
            return v.isEmpty() ? null : v;
        }
        String path = Text.stripQuery(v.replaceFirst("^[a-zA-Z][a-zA-Z0-9+.-]*://[^/]*", "")), last = null, id = null;
        for (String p : path.split("/")) {
            last = p.isEmpty() ? last : p;
            id = !p.isEmpty() && ActionEngine.idLike(p) ? p : id;
        }
        return id != null ? id : last;
    }

    private static Object json(String body) {
        try {
            return body.isBlank() ? null : Json.parse(body.trim());
        } catch (RuntimeException | StackOverflowError none) {
            return null;
        }
    }

    /** Why this cannot be read, in words; null = it can. Empty is fine: it is found by itself then. */
    public static String wrong(String expr) {
        String e = Text.nz(expr).trim();
        if (e.isEmpty()) {
            return null;
        }
        if (starts(e, "header:")) {
            return e.substring(7).trim().matches("[!#$%&'*+.^_`|~0-9A-Za-z-]+") ? null : "Sau \"header:\" phải là tên header, ví dụ header:Location";
        }
        if (starts(e, "regex:")) {
            String p = e.substring(6).trim();
            return p.isEmpty() ? "Sau \"regex:\" phải có mẫu, ví dụ regex:\"id\":(\\d+)" : ConfigWords.wrongPattern(p);
        }
        return steps(e) == null ? "Viết như $.data.id, $.items[0].id, header:Location hoặc regex:..." : null;
    }

    /** "$.items[0].id" is items, 0, id; null = not written like that. The leading "$." may be left out. */
    private static List<Object> steps(String e) {
        List<Object> out = new ArrayList<>();
        int i = e.startsWith("$") ? 1 : 0;
        boolean name = i == 0 && e.charAt(0) != '[';
        while (i < e.length() || name) {
            if (name || e.charAt(i) == '.') {
                i += name ? 0 : 1;
                name = false;
                int from = i;
                while (i < e.length() && e.charAt(i) != '.' && e.charAt(i) != '[') {
                    i++;
                }
                if (i == from) {
                    return null;
                }
                out.add(e.substring(from, i).trim());
                continue;
            }
            if (e.charAt(i) != '[' || i + 2 >= e.length()) {
                return null;
            }
            char q = e.charAt(i + 1);
            if (q == '"' || q == '\'') {
                int end = e.indexOf(q + "]", i + 2);
                if (end < 0) {
                    return null;
                }
                out.add(e.substring(i + 2, end));
                i = end + 2;
            } else {
                int end = e.indexOf(']', i);
                String n = end < 0 ? "" : e.substring(i + 1, end).trim();
                if (!n.matches("\\d{1,6}")) {
                    return null;
                }
                out.add(Integer.parseInt(n));
                i = end + 1;
            }
        }
        return out.isEmpty() ? null : out;
    }

    /** What of an answer can be taken for the ID of the new object, the likely ones first. */
    public static List<Offer> offers(byte[] response) {
        Map<String, Offer> ids = new LinkedHashMap<>(), others = new LinkedHashMap<>();
        if (response == null || response.length == 0) {
            return List.of();
        }
        String loc = id(response, "header:Location");
        if (loc != null) {
            ids.put("header:Location", new Offer("header:Location", loc, true));
        }
        collect(json(new String(response, HttpBytes.bodyOffset(response), HttpBytes.bodyLength(response), StandardCharsets.UTF_8)), "$", 0, ids, others);
        List<Offer> out = new ArrayList<>(ids.values());
        out.addAll(others.values());
        return out.size() > MOST ? List.copyOf(out.subList(0, MOST)) : out;
    }

    private static void collect(Object node, String at, int depth, Map<String, Offer> ids, Map<String, Offer> others) {
        if (depth > DEEP || ids.size() > MOST) {
            return;
        }
        if (node instanceof Map<?, ?> m) {
            Map<String, Object> inner = new LinkedHashMap<>();
            m.forEach((k, v) -> {
                String name = String.valueOf(k), expr = at + (plain(name) ? "." + name : name.indexOf('"') < 0 ? "[\"" + name + "\"]" : "['" + name + "']");
                if (v instanceof Map || v instanceof List) {
                    inner.put(expr, v);
                } else if (v instanceof String || v instanceof Number) {
                    String s = String.valueOf(v);
                    if (!s.isBlank() && s.length() <= 64 && s.chars().noneMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c)) && wrong(expr) == null) {
                        boolean id = names(name);
                        if ((id || depth <= 2) && (id ? ids : others).size() <= MOST) {
                            (id ? ids : others).put(expr, new Offer(expr, s, id));
                        }
                    }
                }
            });
            inner.forEach((expr, v) -> collect(v, expr, depth + 1, ids, others));     // what stands higher up first
        } else if (node instanceof List<?> l && !l.isEmpty()) {
            Object first = l.get(0);
            if (first instanceof Map || first instanceof List) {
                collect(first, at + "[0]", depth + 1, ids, others);
            } else if ((first instanceof String || first instanceof Number) && String.valueOf(first).matches("[0-9A-Za-z_-]{1,64}")) {
                others.put(at + "[0]", new Offer(at + "[0]", String.valueOf(first), false));
            }
        }
    }

    private static boolean plain(String name) {
        return !name.isEmpty() && name.indexOf('.') < 0 && name.indexOf('[') < 0 && name.equals(name.trim());
    }

    /** "id", "orderId", "order_id", "uuid", "orderCode", "orderNo". */
    private static boolean names(String field) {
        String k = field.toLowerCase(Locale.ROOT);
        return k.equals("id") || k.equals("_id") || k.endsWith("_id") || field.endsWith("Id") || field.endsWith("ID") || k.endsWith("uuid") || k.endsWith("guid") || k.endsWith("code") && !k.equals("code")
                || k.endsWith("_no") || field.endsWith("No");
    }

    /** Text that gives up after a while: a Regex can take forever. */
    private static final class Patient implements CharSequence {
        private final CharSequence of;
        private final long until;
        private int n;

        Patient(CharSequence of, long until) {
            this.of = of;
            this.until = until;
        }

        @Override
        public char charAt(int i) {
            if ((++n & 1023) == 0 && System.nanoTime() > until) {
                throw new IllegalStateException("slow");
            }
            return of.charAt(i);
        }

        @Override
        public int length() {
            return of.length();
        }

        @Override
        public CharSequence subSequence(int a, int b) {
            return new Patient(of.subSequence(a, b), until);
        }

        @Override
        public String toString() {
            return of.toString();
        }
    }
}
