package themythofcrawl.app;

/** V_16.13 (P2): why JCrawl stopped writing the open workspace. Everything new stays in memory until the user decides. */
public record SaveHold(Kind kind, String reason) {
    public enum Kind {
        /** No copy of state.json can be read. */
        UNREADABLE,
        /** Somebody else wrote state.json after this JCrawl last did. */
        CHANGED,
        /** Another Burp on this computer has the workspace open. */
        LOCKED,
        /** The folder is not there any more (moved, drive unplugged). */
        GONE
    }
}
