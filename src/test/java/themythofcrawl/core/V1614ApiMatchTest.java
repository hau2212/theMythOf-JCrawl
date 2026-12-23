package themythofcrawl.core;

import org.junit.jupiter.api.Test;

/** V_16.14: 122 hard cases written by hand, marks, what counts as evidence, what a question says. */
class V1614ApiMatchTest {
    @Test
    void hardTable() throws Exception {
        ApiMatchBench.check(() -> ApiMatchBench.tableTest(ApiMatchBench.TABLE));
    }

    @Test
    void marksOfTheUser() throws Exception {
        ApiMatchBench.check(() -> ApiMatchBench.marks());
    }

    @Test
    void smallParts() throws Exception {
        ApiMatchBench.check(() -> ApiMatchBench.small());
    }

    @Test
    void evidenceAndQuestions() throws Exception {
        ApiMatchBench.check(() -> ApiMatchBench.evidence());
    }
}
