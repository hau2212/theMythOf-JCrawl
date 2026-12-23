package themythofcrawl.model;

/**
 * V_16.13 "Bản cũ": an exchange that was the current one of an API (or of one role's row) and was replaced. Its files are
 * never overwritten, so it can always be put back.
 *
 * @param row  the role whose result it was, null for the API itself, {@link #CALL} = not an old version but a call of the same API
 *             with another value (V_16.14), kept so that it can become an API of its own
 * @param why  why it was replaced (shown to the user)
 * @param replacedMs when it was replaced
 */
public record ApiVersion(int id, String row, String why, long replacedMs, Exchange exchange) {
    public static final String CALL = "@goi";

    public boolean call() {
        return CALL.equals(row);
    }
}
