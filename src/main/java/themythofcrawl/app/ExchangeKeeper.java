package themythofcrawl.app;

import java.util.Arrays;
import java.util.List;

import themythofcrawl.core.Audit;
import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiVersion;
import themythofcrawl.model.Blob;
import themythofcrawl.model.CallSeen;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.Service;

/**
 * V_16.13 "giữ bản 200": the only code that changes an API's stored request / response after the capture.
 * <ul>
 *   <li>Sending again never replaces a good answer by an error: the answer of a send lives on its own row.</li>
 *   <li>The first 2xx is on disk ({@code ok.req}, {@code ok.resp}, or the original files while they still are it).</li>
 *   <li>What is replaced goes to "Bản cũ" ({@code v<n>.req}, {@code v<n>.resp}), files that are never overwritten.</li>
 * </ul>
 * Nothing here sends anything.
 */
final class ExchangeKeeper {
    static final int MAX_VERSIONS = GroupCodec.MAX_VERSIONS;
    static final String NOTE_RESENT = "Do gửi lại";
    private final Engine e;

    ExchangeKeeper(Engine e) {
        this.e = e;
    }

    // ------------------------------------------------------------------ writing the original
    /** New request and / or response of the API (null = unchanged). Whoever needs the old ones archives them first. */
    void writeOriginal(ApiGroup g, byte[] req, byte[] resp) {
        synchronized (g) {
            Exchange before = g.exchange();
            Exchange ok = g.firstOk();
            if (ok != null && !g.firstOkOwnFiles()) {
                storeFirstOk(g, ok);
                if (resp == null && ok.response() != g.origResponse()) {
                    // workspace saved before V_16.13: orig.resp still was the 2xx, not the response shown (findLostOk)
                    byte[] shown = Blob.bytesOf(g.origResponse());
                    Blob b = shown == null ? null : e.storage.put(g.gid(), GroupCodec.ORIG_RESP, shown);
                    g.setOriginal(g.origRequest(), b);
                    g.setExchange(b == null ? null : before.withBlobs(before.request(), b));
                    before = g.exchange();
                }
            }
            Blob newReq = g.origRequest();
            if (req != null) {
                if (resp == null && before.response() != null && before.request() == g.origRequest()) {
                    // the response stays: remember the request that really got it
                    byte[] old = Blob.bytesOf(before.request());
                    if (old != null && !Arrays.equals(old, req)) {
                        g.setExchange(before.withBlobs(e.storage.put(g.gid(), GroupCodec.PAIR_REQ, old), before.response()));
                    }
                }
                if (!Arrays.equals(req, Blob.bytesOf(g.origRequest()))) {
                    g.results().forEach(r -> pin(g, r));
                }
                newReq = e.storage.put(g.gid(), GroupCodec.ORIG_REQ, req);
            }
            Blob newResp = resp == null ? g.origResponse() : e.storage.put(g.gid(), GroupCodec.ORIG_RESP, resp);
            g.setOriginal(newReq, newResp);
            if (g.bare() && req != null) {
                g.setBare(false);
                e.rowsFollowRoles(g);
            }
        }
    }

    // ------------------------------------------------------------------ an API that came without its messages (V_16.16, R5)
    static final String NOTE_FILLED = "Bắt lại ở máy này";

    /**
     * The API was called on this computer: every line of it that came without its messages gets these. An error never replaces a 2xx,
     * also not one that is only remembered.
     */
    boolean fill(ApiGroup g, Exchange x) {
        boolean any = false;
        List<ApiGroup> all = g.bookKey() == null ? List.of(g) : e.copiesOf(g.bookKey());
        for (ApiGroup o : all.contains(g) ? all : List.of(g)) {
            Integer st = o.origStatus();
            boolean good = st != null && st >= 200 && st < 300;
            any |= o.bare() && !o.hidden() && (!good || x.ok()) && use(o, null, x, NOTE_FILLED);
        }
        return any;
    }

    /**
     * A request kept at the Proxy did reach the site after all (sent late from the queue, or let pass the next time): its line shows what
     * the site answered instead of a second line for the same request.
     */
    boolean wentThrough(List<ApiGroup> copies, CallSeen c, Service svc, Engine.Message m) {
        if (c == null || m.response() == null) {
            return false;
        }
        for (ApiGroup g : copies) {
            if (!g.heldAtProxy() || g.hidden() || g.origResponse() != null || g.callOf(c.id()) == null) {
                continue;
            }
            Exchange x = new Exchange(svc, g.method(), Text.requestLine(m.request())[1], Blob.of(m.request()), Blob.of(m.response()), c.status(),
                    HttpBytes.bodyLength(m.response()), c.lastMs(), null);
            if (use(g, null, x, "Request đã tới site")) {
                g.setHeldAtProxy(false);
                g.setActiveIdNote("Đã gửi thật (" + c.status() + ")");
                g.addCall(c);
                e.known(g);
                e.log(Text.apiLabel(g.gid()) + " từng bị giữ ở Proxy, nay đã tới site: HTTP " + c.status() + ".", g.gid());
                return true;
            }
        }
        return false;
    }

    /** Gives the first 2xx its own files. */
    private void storeFirstOk(ApiGroup g, Exchange x) {
        byte[] req = Blob.bytesOf(x.request());
        byte[] resp = Blob.bytesOf(x.response());
        if (resp == null) {
            return;   // its file is gone: nothing to copy, keep the reference
        }
        g.setFirstOk(x.withBlobs(req == null ? null : e.storage.put(g.gid(), GroupCodec.OK_REQ, req),
                e.storage.put(g.gid(), GroupCodec.OK_RESP, resp)), true);
    }

    // ------------------------------------------------------------------ the answer of a send
    /**
     * A row was just sent and answered. The API keeps its current response unless that one is missing or an error and the
     * new one is 2xx.
     */
    void answered(ApiGroup g, RoleResult r, Service svc, byte[] request, byte[] response, int status, int length, long sentAtMs) {
        boolean ok = status >= 200 && status < 300;
        if (!ok && !r.original()) {
            return;
        }
        String[] rl = Text.requestLine(request);
        String method = rl == null ? g.method() : rl[0];
        String path = rl == null ? g.path() : rl[1];
        synchronized (g) {
            if (ok && g.firstOk() == null) {
                storeFirstOk(g, new Exchange(svc, method, path, Blob.of(request), Blob.of(response), status, length, sentAtMs,
                        r.original() ? null : r.roleKey()));
            }
            if (!r.original()) {
                return;
            }
            Integer cur = g.origStatus();
            boolean nothing = g.origResponse() == null;
            boolean bad = cur == null || cur >= 400 || cur == 304;
            if (!nothing && !(ok && bad)) {
                return;
            }
            if (!nothing) {
                archive(g, null, g.exchange(), "Bản " + cur + " trước khi gửi lại ra " + status);
            }
            writeOriginal(g, g.bare() ? request : null, response);
            Exchange now = new Exchange(svc, method, path, g.origRequest(), g.origResponse(), status, length, sentAtMs, null);
            if (!Arrays.equals(request, Blob.bytesOf(g.origRequest())) || !svc.equals(g.service())) {
                now = now.withBlobs(e.storage.put(g.gid(), GroupCodec.PAIR_REQ, request), g.origResponse());
            }
            g.setExchange(now);
            g.setOrigMeta(status, length);
        }
    }

    /** V_16.21: the request of this row changes now: its answer keeps the one it came from. */
    void pin(ApiGroup g, RoleResult r) {
        if (r.responseBlob() != null && r.sentRequest() == null) {
            byte[] was = e.shownRequestOf(g, r);
            if (was != null) {
                r.setSentRequest(e.storage.put(g.gid(), GroupCodec.sentReqName(r), was));
            }
        }
    }

    /** What the user typed for this row; null = what the extension builds again. */
    void custom(ApiGroup g, RoleResult r, byte[] request) {
        synchronized (g) {
            pin(g, r);
            r.setCustomRequest(request == null ? null : e.storage.put(g.gid(), GroupCodec.reqName(r), request));
            r.setEditedSince(request != null && r.responseBlob() != null);
        }
    }

    /** Before a role's good answer is overwritten by a worse one ({@code why} null) or by a copy: keep it in "Bản cũ". */
    void beforeOverwrite(ApiGroup g, RoleResult r, int newStatus, String why) {
        Integer st = r.status();
        if (r.original() || st == null || r.responseBlob() == null
                || why == null && (st < 200 || st >= 300 || newStatus >= 200 && newStatus < 300)) {
            return;
        }
        byte[] req = e.shownRequestOf(g, r);
        byte[] resp = r.responseBlob().bytes();
        if (req == null || resp == null) {
            return;
        }
        String[] rl = Text.requestLine(req);
        archive(g, r.roleKey(), new Exchange(g.service(), rl == null ? g.method() : rl[0], rl == null ? g.path() : rl[1], Blob.of(req),
                Blob.of(resp), st, r.length(), 0, r.roleKey()), why != null ? why
                : "Bản " + st + " trước khi gửi lại " + (newStatus > 0 ? "ra " + newStatus : "bị lỗi kết nối"));
    }

    // ------------------------------------------------------------------ Bản cũ
    /** Puts an exchange into "Bản cũ" (once: the same bytes are not kept twice). */
    void archive(ApiGroup g, String row, Exchange x, String why) {
        byte[] req = Blob.bytesOf(x.request());
        byte[] resp = Blob.bytesOf(x.response());
        if (req == null || resp == null) {
            return;
        }
        synchronized (g) {
            List<ApiVersion> have = g.versions();
            for (ApiVersion v : have) {
                if (java.util.Objects.equals(v.row(), row) && v.exchange().response().size() == resp.length
                        && Arrays.equals(resp, v.exchange().response().bytes())
                        && Arrays.equals(req, Blob.bytesOf(v.exchange().request()))) {
                    return;
                }
            }
            int id = g.nextVersionId();
            g.addVersion(new ApiVersion(id, row, why, System.currentTimeMillis(), x.withBlobs(
                    e.storage.put(g.gid(), GroupCodec.versionReq(id), req), e.storage.put(g.gid(), GroupCodec.versionResp(id), resp))));
            for (ApiVersion v : overLimit(g.versions())) {
                g.removeVersion(v.id());
                e.storage.drop(g.gid(), GroupCodec.versionReq(v.id()));
                e.storage.drop(g.gid(), GroupCodec.versionResp(v.id()));
            }
        }
    }

    /** Oldest first: errors of role rows, errors, answers of role rows, the rest. */
    static List<ApiVersion> overLimit(List<ApiVersion> all) {
        List<ApiVersion> old = all.stream().filter(v -> !v.call()).toList();
        int over = old.size() - MAX_VERSIONS;
        if (over <= 0) {
            return List.of();
        }
        return old.stream().sorted(java.util.Comparator.comparingInt((ApiVersion v) -> (v.exchange().ok() ? 2 : 0)
                + (v.row() == null ? 1 : 0)).thenComparingInt(ApiVersion::id)).limit(over).toList();
    }

    // ------------------------------------------------------------------ choosing an exchange
    /**
     * "Dùng bản này": {@code x} becomes the current exchange of the API ({@code row} null or the crawl account) or the
     * result of one role. What was there goes to "Bản cũ". Bugs, questions, branch and number stay.
     */
    boolean use(ApiGroup g, RoleResult row, Exchange x, String why) {
        byte[] req = x == null ? null : Blob.bytesOf(x.request());
        byte[] resp = x == null ? null : Blob.bytesOf(x.response());
        if (g == null || req == null || resp == null || req.length == 0 || resp.length == 0) {
            return false;
        }
        Integer st = x.status() != null ? x.status() : HttpBytes.statusCode(resp);
        int len = x.length() != null ? x.length() : HttpBytes.bodyLength(resp);
        synchronized (g) {
            if ((row == null || row.original()) && same(g.exchange(), req, resp)) {
                showCurrent(g, why);
            } else if (row == null || row.original()) {
                archive(g, null, g.exchange(), why);
                boolean asRequest = x.by() == null || g.bare();   // a role's exchange never becomes the crawl account's request
                writeOriginal(g, asRequest ? req : null, resp);
                if (asRequest) {
                    if (x.service() != null) {
                        g.setService(x.service());
                    }
                    g.setMethod(x.method());
                    g.setPathAndUrl(x.path(), g.service().protocol() + "://" + g.service().hostLabel() + x.path());
                }
                Blob rq = asRequest ? g.origRequest() : e.storage.put(g.gid(), GroupCodec.PAIR_REQ, req);
                g.setExchange(new Exchange(x.service() != null ? x.service() : g.service(), x.method(), x.path(), rq, g.origResponse(),
                        st, len, x.timeMs(), x.by()));
                g.setOrigMeta(st, len);
                showCurrent(g, why);
            } else {
                Integer was = row.status();
                byte[] oldReq = e.shownRequestOf(g, row);
                byte[] oldResp = row.responseBlob() == null ? null : row.responseBlob().bytes();
                if (oldReq != null && oldResp != null) {
                    archive(g, row.roleKey(), new Exchange(g.service(), g.method(), g.path(), Blob.of(oldReq), Blob.of(oldResp), was,
                            row.length(), 0, row.roleKey()), why);
                }
                row.setSentRequest(e.storage.put(g.gid(), GroupCodec.sentReqName(row), req));
                fillRow(row, e.storage.put(g.gid(), GroupCodec.respName(row), resp), st, len, why);
            }
        }
        Audit.recalc(g);
        e.touch(g);
        e.changes.structure();
        return true;
    }

    private static boolean same(Exchange x, byte[] req, byte[] resp) {
        return x.response() != null && x.response().size() == resp.length && Arrays.equals(resp, x.response().bytes())
                && Arrays.equals(req, Blob.bytesOf(x.request()));
    }

    /** The crawl account's row shows the API's own exchange again (not the answer of the last resend). */
    static void showCurrent(ApiGroup g, String note) {
        RoleResult r = g.origResult();
        r.setSentRequest(null);
        r.setCustomRequest(null);
        r.setEditedSince(false);
        fillRow(r, null, g.origStatus(), g.origLength(), note);
    }

    private static void fillRow(RoleResult r, Blob resp, Integer st, Integer len, String note) {
        r.setResponse(resp);
        r.setStatus(st);
        r.setLength(len);
        r.setState(ResultState.DONE);
        r.setError("");
        r.setAt(System.currentTimeMillis());
        r.setSentNote(note);
    }

    /** A "Bản cũ" back in its place; it leaves the list, what it replaces enters it. */
    boolean useVersion(ApiGroup g, int id) {
        ApiVersion v = g == null ? null : g.versions().stream().filter(x -> x.id() == id).findFirst().orElse(null);
        if (v == null) {
            return false;
        }
        RoleResult row = null;
        if (v.row() != null) {
            row = g.results().stream().filter(r -> v.row().equals(r.roleKey())).findFirst().orElse(null);
            if (row == null) {
                return false;   // the role was removed from this API
            }
        }
        // read it before anything is written: its files go away below
        Exchange x = v.exchange().withBlobs(Blob.of(Blob.bytesOf(v.exchange().request())), Blob.of(Blob.bytesOf(v.exchange().response())));
        if (!use(g, row, x, "Dùng lại bản " + x.status())) {
            return false;
        }
        if (g.removeVersion(id)) {
            e.storage.drop(g.gid(), GroupCodec.versionReq(id));
            e.storage.drop(g.gid(), GroupCodec.versionResp(id));
            e.touch(g);
        }
        e.log("Dùng lại bản cũ (" + x.status() + ") cho " + Text.apiLabel(g.gid()) + ", không gửi gì.", g.gid());
        return true;
    }

    void dropVersion(ApiGroup g, int id) {
        if (g.removeVersion(id)) {
            e.storage.drop(g.gid(), GroupCodec.versionReq(id));
            e.storage.drop(g.gid(), GroupCodec.versionResp(id));
        }
    }

    /** The first 2xx back as the current exchange. */
    boolean restoreFirstOk(ApiGroup g) {
        Exchange ok = g == null ? null : g.firstOk();
        if (ok == null || !use(g, null, ok, "Lấy lại bản " + ok.status())) {
            return false;
        }
        g.setActiveIdNote("Đã khôi phục " + ok.status() + " OK gốc");
        return true;
    }

    // ------------------------------------------------------------------ workspaces saved before V_16.13
    /**
     * Those overwrote status and row with the error of a resend but left the captured 2xx in {@code orig.resp}. Nothing on
     * disk is changed here; the API only learns that a 2xx is still there ({@link ApiGroup#recoverableOk()}).
     */
    static void findLostOk(ApiGroup g) {
        Integer st = g.origStatus();
        Blob saved = g.origResponse();
        if (g.firstOk() != null && g.firstOkOwnFiles() || saved == null || st != null && st >= 200 && st < 300) {
            return;
        }
        byte[] resp = saved.bytes();
        Integer real = resp == null ? null : HttpBytes.statusCode(resp);
        if (real == null || real < 200 || real >= 300) {
            return;
        }
        Service svc = g.service();
        Exchange lost = new Exchange(svc, g.method(), g.path(), g.origRequest(), saved, real, HttpBytes.bodyLength(resp),
                g.createdMillis(), null);
        RoleResult r = g.origResult();
        g.setFirstOk(lost, false);
        g.setOriginal(g.origRequest(), r.responseBlob());
        if (r.responseBlob() != null) {
            g.setExchange(new Exchange(svc, g.method(), g.path(), r.sentRequest() != null ? r.sentRequest() : g.origRequest(),
                    r.responseBlob(), st, g.origLength(), 0, null));
        }
    }
}
