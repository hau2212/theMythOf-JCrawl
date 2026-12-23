package themythofcrawl.core;

import org.junit.jupiter.api.Test;

/** V_16.14: laws for any input, rubbish included: no call lost, order does not matter, undo, twice the same traffic, never across methods or hosts. */
class V1614ApiMatchLawsTest {
    @Test
    void laws() throws Exception {
        ApiMatchBench.check(() -> ApiMatchBench.laws(120, 1));
    }
}
