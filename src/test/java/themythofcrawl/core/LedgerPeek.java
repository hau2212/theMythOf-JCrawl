package themythofcrawl.core;

import themythofcrawl.model.ActionPolicy;

/** What only the ledger can say, for tests of other packages. */
public final class LedgerPeek {
    private LedgerPeek() {
    }

    public static ActionPolicy.Known known(ActionPolicyLedger ledger, String host, String path) {
        return ledger.known(host, path);
    }
}
