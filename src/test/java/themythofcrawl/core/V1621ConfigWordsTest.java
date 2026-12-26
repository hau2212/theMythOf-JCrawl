package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.Test;

/** V_16.21: one place for the words of every setting, and a pattern is tried before it is trusted. */
class V1621ConfigWordsTest {
    /** Every key of {@link Config} has a name; every value it can have is one of the choices. */
    @Test
    void everyKeyHasWords() {
        Map<String, Object> m = new Config().normalized().toMap();
        for (Map.Entry<String, Object> e : m.entrySet()) {
            if (e.getKey().equals("copy_stt_chosen")) {
                continue;                                            // a mark in the file, nothing to set
            }
            ConfigWords.Word w = ConfigWords.of(e.getKey());
            assertNotNull(w, e.getKey());
            assertFalse(w.name().isBlank());
            assertEquals(w.name(), ConfigWords.name(e.getKey()));
            Object v = e.getValue();
            switch (w.kind()) {
                case SWITCH -> assertTrue(v instanceof Boolean, e.getKey());
                case NUMBER -> {
                    int n = ((Number) v).intValue();
                    assertTrue(n >= w.least() && n <= w.most(), e.getKey() + " " + n);
                    for (int x : new int[] {w.least(), w.most()}) {
                        m.put(e.getKey(), x);
                        Map<String, Object> c = new java.util.LinkedHashMap<>(m);
                        c.put("send_profile", "CUSTOM");
                        assertEquals(x, Config.fromMap(c).toMap().get(e.getKey()), "the limits are those of the engine: " + e.getKey());
                    }
                }
                case CHOICE -> {
                    assertTrue(w.choices().stream().anyMatch(c -> c.value().equals(String.valueOf(v))), e.getKey() + " " + v);
                    for (ConfigWords.Choice c : w.choices()) {
                        Map<String, Object> x = new java.util.LinkedHashMap<>(new Config().normalized().toMap());
                        x.put(e.getKey(), c.value());
                        assertEquals(c.value(), String.valueOf(Config.fromMap(x).toMap().get(e.getKey())), e.getKey());
                        assertFalse(c.label().isBlank());
                    }
                }
                default -> assertTrue(v instanceof String, e.getKey());
            }
        }
    }

    /** No value can be stored that has no words: whatever the enums have is offered. */
    @Test
    void everyEnumValueIsAChoice() {
        for (Object[] x : new Object[][] {{"send_profile", Config.SendProfile.values()}, {"target_query_mode", new Config().targetQueryMode.getDeclaringClass().getEnumConstants()}, {"copy_stt_fallback", Config.CopyFallback.values()},
                {"action_mode", new Config().actionMode.getDeclaringClass().getEnumConstants()}, {"lock_2xx_strategy", new Config().lock2xxStrategy.getDeclaringClass().getEnumConstants()},
                {"refresh_policy", new Config().refreshPolicy.getDeclaringClass().getEnumConstants()}}) {
            List<String> offered = ConfigWords.of((String) x[0]).choices().stream().map(c -> c.value().toUpperCase(java.util.Locale.ROOT)).toList();
            for (Object v : (Object[]) x[1]) {
                if (v == ActionEngine.ActionMode.HOLD_AT_PROXY || v == ActionEngine.ActionMode.INTERCEPT_WAIT) {
                    assertFalse(offered.contains(((Enum<?>) v).name()), "since V_16.22 that is a rule, only read from older versions");
                    continue;
                }
                assertTrue(offered.contains(((Enum<?>) v).name()), x[0] + " " + v);
            }
        }
    }

    // ------------------------------------------------------------------ patterns
    @Test
    void whatIsWrongIsSaidInVietnamese() {
        for (String good : new String[] {null, "", "  ", "^/api/", "/v[0-9]+/", "(?i)/rest/", "a{2,3}", "\\Q(\\E", "(?=x)y"}) {
            assertNull(ConfigWords.wrongPattern(good), good);
        }
        for (String bad : List.of("(", "/api/(v1", "[a-z", "*abc", "?x", "a{2,1}", "a{", "\\", "(?<x", ")", "x{99999999999}", "(?z)a", "[z-a]", "\\p{Khong}", "(?<=a+)b(", "\\k<x>", "(?<a>x)(?<a>y)",
                "\\x{110000}", "[[a-z]", "\\u12", "a**", "a+++")) {
            boolean wrong;
            try {
                Pattern.compile(bad);
                wrong = false;
            } catch (PatternSyntaxException e) {
                wrong = true;
            }
            String s = ConfigWords.wrongPattern(bad);
            assertEquals(wrong, s != null, bad + ": " + s);
            if (wrong) {
                assertFalse(s.matches("(?s).*(near index|Unclosed|Dangling|Illegal|Unknown|Unmatched|Named).*") || s.contains("\n"), s);
            }
        }
    }

    /** Any typed text at all: it is either a pattern or there is a reason, never an exception. */
    @Test
    void anyTypedTextIsAnswered() {
        Random rnd = new Random(3);
        String signs = "()[]{}*+?\\|^$.,-<>=!:&#aA0zđ \t/\u0000\uD83D\"";
        for (int i = 0; i < 60_000; i++) {
            StringBuilder sb = new StringBuilder();
            for (int n = rnd.nextInt(14); n >= 0; n--) {
                sb.append(signs.charAt(rnd.nextInt(signs.length())));
            }
            String p = sb.toString(), why = ConfigWords.wrongPattern(p);
            PatternTry.Result r = PatternTry.on(p, List.of("/api/v1/a", "/x"), 200);
            assertEquals(why == null, r != null, p);
            assertTrue(why == null || !why.isBlank());
        }
    }

    static List<String> paths() throws Exception {
        List<String> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(V1621ConfigWordsTest.class.getResourceAsStream("/nhanh_that.tsv.gz")), StandardCharsets.UTF_8))) {
            for (String s = r.readLine(); s != null; s = r.readLine()) {
                out.add(s.split("\t")[3]);
            }
        }
        return out;
    }

    /** On real paths the trial counts what the capture would let through. */
    @Test
    void theTrialCountsWhatTheCaptureDoes() throws Exception {
        List<String> real = paths();
        assertTrue(real.size() > 3000);
        for (String p : List.of("", "^/api/", "(?i)subscriptions", "/v[0-9]+(/|$)", "\\{[^}]+\\}$", "^/(?!subscriptions)", "/[^/]{30,}", "^$", "(users|accounts)/\\{")) {
            Pattern c = Pattern.compile(p);
            long want = p.isBlank() ? real.size() : real.stream().filter(s -> c.matcher(Text.stripQuery(s)).find()).count();
            assertEquals(new PatternTry.Result((int) want, real.size(), false), PatternTry.on(p, real, 5_000), p);
        }
        assertEquals(new PatternTry.Result(0, 0, false), PatternTry.on("x", List.of(), 10));
    }

    /** Patterns that never end are stopped in time, deep ones do not break the thread. */
    @Test
    void aPatternThatNeverEndsIsStopped() {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            l.add("/api/" + "a".repeat(40) + i);
        }
        for (String p : List.of("^/api/(a+)+\\1x$", "^/api/(?:(a+)\\1?)+$", "^(/api/)(a|a|aa)+\\1$")) {
            long t = System.nanoTime();
            PatternTry.Result r = PatternTry.on(p, l, 150);
            long ms = (System.nanoTime() - t) / 1_000_000;
            assertTrue(r.slow(), p);
            assertTrue(ms < 1_500, p + " " + ms);
        }
        assertTrue(PatternTry.on("(?:/|a|b)*c$", List.of("a/b".repeat(40_000)), 2_000).slow(), "too deep: said as slow");
    }
}
