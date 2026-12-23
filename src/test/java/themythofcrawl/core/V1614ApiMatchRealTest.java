package themythofcrawl.core;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * V_16.14: paths of real, public APIs. {@code nhan_dien_that.tsv.gz} holds 16 descriptions of APIs.guru (openapi-directory, CC0), each
 * turned into calls with example values: site, the true API, method, host, path, status, type, header, reply. All 963 were run by hand
 * while writing ApiMatch (docs/NHAN_DIEN_API_PLAN.md); these are the ones that taught it something.
 */
class V1614ApiMatchRealTest {
    record Site(List<ApiMatchBench.Raw> calls, List<String> truth) {
    }

    /** Names of variables do not count; a query with a fixed value, a fragment or a header value is another API. */
    static String truth(String t) {
        int q = t.indexOf('?');
        String op = q >= 0 && !t.substring(q).contains("{") ? t.substring(q) : "";
        t = q >= 0 ? t.substring(0, q) : t;
        int h = t.indexOf('#');
        if (h >= 0) {
            op = t.substring(h);
            t = t.substring(0, h);
        }
        t = t.replaceAll("\\{[^}]*\\}", "{}");
        return (t.endsWith("/") ? t.substring(0, t.length() - 1) : t) + op.replaceAll("\\{[^}]*\\}", "{}");
    }

    static Map<String, Site> sites() throws Exception {
        Map<String, Site> out = new TreeMap<>();
        try (InputStream in = V1614ApiMatchRealTest.class.getResourceAsStream("/nhan_dien_that.tsv.gz");
             BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(in), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) {
                String[] w = l.split("\t", 9);
                Site s = out.computeIfAbsent(w[0], k -> new Site(new ArrayList<>(), new ArrayList<>()));
                s.truth.add(truth(w[1]));
                s.calls.add(new ApiMatchBench.Raw("H", w[2], w[3], w[4], Integer.parseInt(w[5]), w[6], w[8].isEmpty() ? null : w[8], null,
                        w[7].isEmpty() ? Map.of() : Map.of(w[7].split("=", 2)[0], w[7].split("=", 2)[1])));
            }
        }
        // two templates that an example value turns into the same path are one address
        for (Site s : out.values()) {
            Map<String, Set<String>> same = new HashMap<>();
            for (int i = 0; i < s.calls.size(); i++) {
                same.computeIfAbsent(s.calls.get(i).method() + s.calls.get(i).path(), k -> new TreeSet<>()).add(s.truth.get(i));
            }
            same.values().stream().filter(x -> x.size() > 1).forEach(x -> s.truth.replaceAll(t -> x.contains(t) ? x.iterator().next() : t));
        }
        return out;
    }

    @Test
    void realApisAreNeverHidden() throws Exception {
        Map<String, Site> all = sites();
        assertEquals(16, all.size());
        List<String> wrong = new ArrayList<>();
        int answered = 0, left = 0, apis = 0;
        for (Map.Entry<String, Site> e : all.entrySet()) {
            Site s = e.getValue();
            Set<String> data = ApiMatchBench.dataOf(s.calls);
            ApiMatch.Result r = ApiMatchBench.run(s.calls, List.of(), data);
            ApiMatchBench.show("tự gộp nhầm " + e.getKey(), r, s.truth, wrong);
            ApiMatchBench.Talk t = ApiMatchBench.talk(s.calls, s.truth, data, 0);
            ApiMatchBench.show("nhầm sau khi trả lời " + e.getKey(), t.last, s.truth, wrong);
            assertEquals(s.calls.size(), t.last.keyOf.size(), "mất lượt gọi: " + e.getKey());
            answered += t.yes;
            left += ApiMatchBench.extra(t.last, s.truth);
            apis += new HashSet<>(s.truth).size();
        }
        assertEquals(List.of(), wrong);
        assertTrue(answered > 100, "câu hỏi đúng: " + answered);
        assertTrue(left * 25 < apis, "dòng thừa sau khi trả lời: " + left + " trên " + apis + " API");
    }
}
