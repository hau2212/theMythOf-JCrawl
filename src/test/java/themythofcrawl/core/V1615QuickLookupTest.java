package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

/** V_16.15: capturing stays quick on a big site; the shortcuts give the same answers as the long way. */
class V1615QuickLookupTest {
    @Test
    void aPathThatIsSkippedCouldNeverHaveMatched() {
        String[] words = {"api", "shops", "an", "binh", "orders", "42", "a%2Fb", "x;jsessionid=1", "{id}", "Orders"};
        Random r = new Random(16_15);
        int kept = 0;
        for (int n = 0; n < 200_000; n++) {
            StringBuilder path = new StringBuilder(), template = new StringBuilder();
            for (int i = 0, k = 1 + r.nextInt(4); i < k; i++) {
                String w = words[r.nextInt(words.length)];
                path.append('/').append(w);
                // what a template does: a piece stays or becomes a variable
                template.append('/').append(r.nextInt(3) == 0 ? "{id}" : w.contains(";") ? "x" : w);
            }
            assertTrue(ActionEngine.couldBe(path.toString(), template.toString()), path + " -> " + template);
            assertTrue(ActionEngine.couldBe(path.toString().toLowerCase(), ActionEngine.normalizePathTemplate(path.toString())), path.toString());
            String other = "/" + words[r.nextInt(words.length)] + "/" + words[r.nextInt(words.length)];
            if (ActionEngine.couldBe(other, template.toString())) {
                kept++;
            } else {
                assertFalse(ActionEngine.normalizePathTemplate(other).equalsIgnoreCase(template.toString()), other + " -> " + template);
            }
        }
        assertTrue(kept > 0 && kept < 100_000, "it does skip: " + kept);
        assertTrue(ActionEngine.couldBe("/", "/"));
        assertFalse(ActionEngine.couldBe("/a", "/a/b"));
        assertFalse(ActionEngine.couldBe("/a/b", "/a"));
    }

    @Test
    void theProducerIsStillFoundThroughANameThatIsAValue() {
        ActionEngine a = new ActionEngine();
        a.setNames(p -> ActionEngine.normalizePathTemplate(p.replace("/binh", "/{id}").replace("/an", "/{id}")));
        a.registerProducer("/shops/an/orders", 7);
        a.registerProducer("/shops/an/items", 8);
        assertEquals(7, a.findProducerGid("/shops/binh/orders/15"));
        assertEquals(8, a.findProducerGid("/shops/binh/items"));
        assertNull(a.findProducerGid("/users/binh/things"));
    }

    @Test
    void rememberedAnswersAreTheSameEvenWhenThereAreTooManyToRemember() {
        List<String> values = List.of("1042", "binh", "507f1f77bcf86cd799439011", "1042.pdf", "Orders(1042)", "v2", "", "2026-12-01", "undefined");
        Map<String, String> first = new java.util.HashMap<>();
        values.forEach(v -> first.put(v, ApiMatch.kind(v) + "|" + ApiMatch.mask(v)));
        for (int i = 0; i < 130_000; i++) {
            ApiMatch.kind("số-" + i);
        }
        values.forEach(v -> assertEquals(first.get(v), ApiMatch.kind(v) + "|" + ApiMatch.mask(v), v));
        assertEquals("NUMBER|{id}", first.get("1042"));
        assertEquals("WORD|null", first.get("binh"));
        String longOne = "9".repeat(5000);
        assertEquals(ApiMatch.Kind.NUMBER, ApiMatch.kind(longOne));
    }
}
