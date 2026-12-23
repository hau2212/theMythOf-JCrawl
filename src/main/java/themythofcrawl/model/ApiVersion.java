package themythofcrawl.model;

/**
 * V_16.13 "Bản cũ": an exchange that was the current one of an API (or of one role's row) and was replaced. Its files are
 * never overwritten, so it can always be put back.
 *
 * @param row  the role whose result it was, null for the API itself
 * @param why  why it was replaced (shown to the user)
 * @param replacedMs when it was replaced
 */
public record ApiVersion(int id, String row, String why, long replacedMs, Exchange exchange) {
}
