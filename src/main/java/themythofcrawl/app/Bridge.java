package themythofcrawl.app;

import themythofcrawl.model.Service;

/** What the engine needs from Burp (a fake one in tests). */
public interface Bridge {
    /** Response (null on failure), elapsed time, error text. */
    record Sent(byte[] response, long elapsedMs, String error) {
    }

    boolean inScope(String url);

    /**
     * V_15.12: adds {@code url} (the origin of a host) to Burp's Target Scope, only when the user asked for it.
     * False when this host cannot (tests).
     */
    default boolean includeInScope(String url) {
        return false;
    }

    /** Blocking; called from send worker threads. */
    Sent send(Service service, byte[] request);

    /**
     * V_10.4 "Gửi riêng": send outside Burp's networking so Logger / Logger++ do not see it.
     * The default (tests, other hosts) is a normal send.
     */
    default Sent sendQuiet(Service service, byte[] request) {
        return send(service, request);
    }

    void toRepeater(Service service, byte[] request, String tabName);

    /**
     * V_16.14: one row of Burp's Proxy history. {@code reply}: the reply of the site, null when there is none; read when it is asked
     * for, and only while the row is handed over. {@code request} may be cut after some hundred KB. {@code status}
     * 0 = no reply yet. {@code held}: the reply was made up at the Proxy gate, the site never saw the request. {@code relayed}:
     * JCrawl sent it in place of the browser after the user let it go.
     */
    record Past(int id, long timeMs, Service service, String method, String path, byte[] request, int status, int length, String type,
                boolean held, boolean relayed, java.util.function.Supplier<byte[]> reply) {
    }

    interface HistoryReader {
        /** Every row is asked for, so that rows that are gone can be told. False = known already, do not read it. */
        boolean want(int id);

        void row(Past p);
    }

    /** One row with everything in it. */
    record Whole(Service service, byte[] request, byte[] response, long timeMs) {
    }

    /** Goes through the Proxy history, blocking. False when this host has none (tests). Only reads. */
    default boolean readHistory(HistoryReader to) {
        return false;
    }

    /** A row by its number in the Proxy history, null = it is gone. Blocking. */
    default Whole historyRow(int id) {
        return null;
    }

    /** Several rows at once, {@code to} hears of each one that is still there. Blocking, at most one walk through the history. */
    default void historyRows(java.util.Set<Integer> ids, java.util.function.BiConsumer<Integer, Whole> to) {
        for (int id : ids) {
            Whole w = historyRow(id);
            if (w != null) {
                to.accept(id, w);
            }
        }
    }

    void out(String line);

    void err(String line);
}
