package themythofcrawl.core;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;

/** V_16.14: made-up sites whose true APIs are known: never a wrong merge; and fast enough. */
class V1614ApiMatchRandomTest {
    @Test
    void randomSites() throws Exception {
        ApiMatchBench.check(() -> ApiMatchBench.sites(120, 1));
    }

    @Test
    @Speed
    void speed() throws Exception {
        ApiMatchBench.check(() -> ApiMatchBench.speed());
    }
}
