package themythofcrawl.model;

import java.util.Set;

import themythofcrawl.core.ApiMatch;

/**
 * V_16.14 "lượt gọi": one address the browser called that belongs to an API, with what tells APIs apart. An API keeps one for its
 * own address and one for every other value it was called with, so that nothing is lost when they turn out to be two APIs.
 *
 * @param id     the address as {@link themythofcrawl.core.ApiIndex#exact} writes it
 * @param path   without the query
 * @param status the last one, 0 = no reply seen
 * @param shape  what its reply looked like, {@link ApiMatch.Shape#NONE} = not known
 * @param echoes the pieces of the path its reply repeats as data
 * @param times  how often it was captured
 */
public record CallSeen(String id, String path, String op, int status, ApiMatch.Shape shape, Set<String> echoes, long lastMs, int times) {

    /** The same address again: a reply that says something is not given up for one that does not. */
    public CallSeen again(CallSeen now) {
        boolean more = shape.equals(ApiMatch.Shape.NONE) && !now.shape.equals(ApiMatch.Shape.NONE);
        return new CallSeen(id, path, op, now.status != 0 ? now.status : status, more ? now.shape : shape, more ? now.echoes : echoes,
                Math.max(lastMs, now.lastMs), times + now.times);
    }
}
