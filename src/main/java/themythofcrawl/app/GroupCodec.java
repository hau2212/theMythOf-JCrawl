package themythofcrawl.app;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.Json;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiVersion;
import themythofcrawl.model.CallSeen;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.PlaceHint;
import themythofcrawl.model.Role;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.Service;

/** One API <-> its JSON document in the workspace (messages are stored next to it, read lazily). */
public final class GroupCodec {
    public static final String ORIG_REQ = "orig.req";
    public static final String ORIG_RESP = "orig.resp";
    /** V_9.3.1: the crawl account's request as first captured (kept once it is edited). */
    public static final String CAPTURED_REQ = "orig.captured.req";

    /** V_16.13: the request that got {@link #ORIG_RESP}, when it is not {@link #ORIG_REQ} any more. */
    public static final String PAIR_REQ = "orig.pair.req";
    /** V_16.13: the first 2xx, once the original is no longer it. */
    public static final String OK_REQ = "ok.req";
    public static final String OK_RESP = "ok.resp";

    /** V_16.16: see {@link ApiGroup#bare()}. */
    public static final String BARE = "bare";

    /** At most so many replaced exchanges are kept per API. */
    public static final int MAX_VERSIONS = 30;

    private GroupCodec() {
    }

    static String versionReq(int id) {
        return "v" + id + ".req";
    }

    static String versionResp(int id) {
        return "v" + id + ".resp";
    }

    /** Everything of an exchange but its bytes. */
    static Map<String, Object> exchange(Exchange x) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (x.service() != null) {
            m.put("host", x.service().host());
            m.put("port", x.service().port());
            m.put("secure", x.service().secure());
        }
        m.put("method", x.method());
        m.put("path", x.path());
        m.put("status", x.status());
        m.put("length", x.length());
        m.put("time", x.timeMs());
        m.put("by", x.by());
        return m;
    }

    static Exchange exchange(Map<String, Object> m, Service svc, Blob req, Blob resp) {
        String host = Json.str(m, "host", null);
        Object st = m.get("status");
        Object len = m.get("length");
        return new Exchange(host == null ? svc : new Service(host, (int) Json.num(m, "port", 443), Json.bool(m, "secure", true)),
                Json.str(m, "method", "GET"), Json.str(m, "path", "/"), req, resp, st instanceof Number n ? n.intValue() : null,
                len instanceof Number n ? n.intValue() : null, Json.num(m, "time", 0), Json.str(m, "by", null));
    }

    /** V_16.22: how this API is sent again, and what it needs for that. */
    public static final String RESEND = "resend";

    public static String reqName(RoleResult r) {
        return r.original() ? "orig.custom.req" : "r" + r.id() + ".req";
    }

    public static String sentReqName(RoleResult r) {
        return r.original() ? "orig.sent.req" : "r" + r.id() + ".sent.req";
    }

    public static String respName(RoleResult r) {
        return r.original() ? "orig.sent.resp" : "r" + r.id() + ".resp";
    }

    /** Every message of an API with the name of its file (what {@link #toJson} says is there). */
    public static Map<String, Blob> files(ApiGroup g) {
        Map<String, Blob> m = new LinkedHashMap<>();
        m.put(ORIG_REQ, g.origRequest());
        Exchange ok = g.firstOk();
        m.put(ORIG_RESP, ok != null && !g.firstOkOwnFiles() ? ok.response() : g.origResponse());
        if (ok != null && g.firstOkOwnFiles()) {
            m.put(OK_REQ, ok.request());
            m.put(OK_RESP, ok.response());
        }
        Exchange now = g.ownExchange();
        if (now != null && now.request() != g.origRequest()) {
            m.put(PAIR_REQ, now.request());
        }
        for (ApiVersion v : g.versions()) {
            m.put(versionReq(v.id()), v.exchange().request());
            m.put(versionResp(v.id()), v.exchange().response());
        }
        m.put(CAPTURED_REQ, g.capturedRequest());
        List<RoleResult> all = new ArrayList<>(g.results());
        all.add(0, g.origResult());
        for (RoleResult r : all) {
            m.put(reqName(r), r.customRequest());
            m.put(sentReqName(r), r.sentRequest());
            m.put(respName(r), r.responseBlob());
        }
        m.values().removeIf(java.util.Objects::isNull);
        return m;
    }

    /** The files a saved document says its API has ({@link #files} for a document that is not open). */
    public static java.util.Set<String> fileNames(Map<String, Object> doc) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        out.add(ORIG_REQ);
        if (Json.bool(doc, "has_orig_resp", false)) {
            out.add(ORIG_RESP);
        }
        if (Json.bool(Json.obj(doc, "first_ok"), "own", false)) {
            out.add(OK_REQ);
            out.add(OK_RESP);
        }
        if (Json.bool(Json.obj(doc, "exchange"), "own_req", false)) {
            out.add(PAIR_REQ);
        }
        if (Json.bool(doc, "captured_req", false)) {
            out.add(CAPTURED_REQ);
        }
        for (Object o : Json.list(doc, "versions")) {
            if (o instanceof Map<?, ?> v && v.get("id") instanceof Number id) {
                out.add(versionReq(id.intValue()));
                out.add(versionResp(id.intValue()));
            }
        }
        List<Object> rows = new ArrayList<>(Json.list(doc, "results"));
        rows.add(0, doc.get("orig"));
        for (int i = 0; i < rows.size(); i++) {
            if (!(rows.get(i) instanceof Map<?, ?> r)) {
                continue;
            }
            String n = i == 0 ? "orig" : "r" + (r.get("id") instanceof Number id ? id.intValue() : 0);
            if (Boolean.TRUE.equals(r.get("custom_req"))) {
                out.add(i == 0 ? "orig.custom.req" : n + ".req");
            }
            if (Boolean.TRUE.equals(r.get("sent_req"))) {
                out.add(n + ".sent.req");
            }
            if (Boolean.TRUE.equals(r.get("resp"))) {
                out.add(i == 0 ? "orig.sent.resp" : n + ".resp");
            }
        }
        return out;
    }

    static Map<String, Object> result(RoleResult r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.id());
        m.put("name", r.roleName());
        m.put("key", r.roleKey());
        m.put("index", r.roleIndex());
        m.put("stripped", r.strippedAuth());
        List<Object> rules = new ArrayList<>();
        for (HeaderRule h : r.rules()) {
            rules.add(h.toMap());
        }
        m.put("rules", rules);
        m.put("status", r.status());
        m.put("length", r.length());
        m.put("elapsed", r.elapsedMs());
        if (r.at() > 0) {
            m.put("at", r.at());
        }
        m.put("state", r.state());
        m.put("error", r.error());
        m.put("sent", r.sentCount());
        m.put("tab", r.tabName());
        m.put("custom_req", r.customRequest() != null);
        m.put("sent_req", r.sentRequest() != null);
        if (r.editedSince()) {
            m.put("edited_since", true);
        }
        m.put("sent_note", r.sentNote());
        m.put("resp", r.responseBlob() != null);
        return m;
    }

    public static String toJson(ApiGroup g) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("gid", g.gid());
        m.put("host", g.host());
        m.put("port", g.port());
        m.put("secure", g.service().secure());
        m.put("method", g.method());
        m.put("path", g.path());
        m.put("url", g.url());
        m.put("source", g.source());
        m.put("created", g.created());
        m.put("created_ms", g.createdMillis());
        m.put("branch_id", g.branchId());
        m.put("branch", g.branch());
        m.put("orig_status", g.origStatus());
        m.put("orig_length", g.origLength());
        // V_16.13: an old workspace whose captured 2xx is still in orig.resp keeps saying so, also while its error is shown
        m.put("has_orig_resp", g.origResponse() != null || g.firstOk() != null && !g.firstOkOwnFiles());
        Exchange ok = g.firstOk();
        if (ok != null) {
            Map<String, Object> om = exchange(ok);
            om.put("own", g.firstOkOwnFiles());
            m.put("first_ok", om);
        }
        Exchange now = g.ownExchange();
        if (now != null) {
            Map<String, Object> pm = exchange(now);
            pm.put("own_req", now.request() != g.origRequest());
            m.put("exchange", pm);
        }
        List<Object> old = new ArrayList<>();
        for (ApiVersion v : g.versions()) {
            Map<String, Object> vm = exchange(v.exchange());
            vm.put("id", v.id());
            vm.put("row", v.row());
            vm.put("why", v.why());
            vm.put("replaced", v.replacedMs());
            old.add(vm);
        }
        if (!old.isEmpty()) {
            m.put("versions", old);
        }
        if (g.capturedRequest() != null && g.capturedService() != null) {
            m.put("captured_req", true);
            m.put("captured_host", g.capturedService().host());
            m.put("captured_port", g.capturedService().port());
            m.put("captured_secure", g.capturedService().secure());
        }
        m.put("target_row", g.target() != null ? g.target().rowNo() : null);
        m.put("overrides", g.roleOverrides());
        m.put("copy_stt", g.copyStt());
        m.put("copied", g.copiedLabel());
        m.put("book_key", g.bookKey());
        m.put("dedup_key", g.dedupKey());
        writeCalls(g, m);
        m.put("pending", g.pending());
        m.put("dup_pending", g.dupPending());
        m.put("dup_no", g.dupNo());
        m.put("hidden", g.hidden());
        if (g.bare()) {
            m.put(BARE, true);
        }
        m.put("captured_at_branch", g.capturedAtBranch());
        m.put("tags", new ArrayList<>(g.tags()));
        m.put("seen_by", new ArrayList<>(g.seenBy()));
        List<Object> bugList = new ArrayList<>();
        for (themythofcrawl.model.BugMark b : g.bugs()) {
            bugList.add(b.toMap());
        }
        m.put("bugs", bugList);
        List<Object> qaList = new ArrayList<>();
        for (themythofcrawl.model.QaItem q : g.qa()) {
            qaList.add(q.toMap());
        }
        m.put("qa", qaList);
        if (!g.machines().isEmpty()) {
            m.put("machines", new ArrayList<>(g.machines()));
        }
        if (!g.mergeNotes().isEmpty()) {
            m.put("merge_notes", new ArrayList<Object>(g.mergeNotes().stream().map(themythofcrawl.model.MergeNote::toMap).toList()));
        }
        Map<String, Object> again = new LinkedHashMap<>();
        if (g.actionModeOverride() != null) {
            again.put("how", g.actionModeOverride().name());
        }
        if (!g.maker().isEmpty()) {
            again.put("maker", g.maker());
        }
        if (!g.newIdAt().isEmpty()) {
            again.put("new_id_at", g.newIdAt());
        }
        if (!again.isEmpty()) {
            m.put(RESEND, again);
        }
        m.put("suspected_refresh", g.suspectedRefresh());
        m.put("triggered_by_action", g.triggeredByAction());
        PlaceHint h = g.placeHint();
        if (h != null) {
            Map<String, Object> hm = new LinkedHashMap<>();
            hm.put("old", h.old());
            hm.put("found", h.found());
            hm.put("old_missing", h.oldMissing());
            hm.put("deleted", h.deleted());
            m.put("hint", hm);
        }
        m.put("history", g.placeHistory());
        m.put("orig", result(g.origResult()));
        List<Object> rs = new ArrayList<>();
        for (RoleResult r : g.results()) {
            rs.add(result(r));
        }
        m.put("results", rs);
        return Json.write(m);
    }

    /** V_16.14: the calls of an API; the few kinds of reply they share are written once. */
    private static void writeCalls(ApiGroup g, Map<String, Object> m) {
        if (!g.op().isEmpty()) {
            m.put("op", g.op());
        }
        if (g.foldedInto() != 0) {
            m.put("folded_into", g.foldedInto());
            m.put("folded_gave", new ArrayList<Object>(g.foldedGave()));
        }
        List<Object> shapes = new ArrayList<>();
        List<ApiMatch.Shape> known = new ArrayList<>();
        List<Object> calls = new ArrayList<>();
        for (CallSeen c : g.calls()) {
            int at = known.indexOf(c.shape());
            if (at < 0) {
                at = known.size();
                known.add(c.shape());
                shapes.add(Map.of("kind", c.shape().kind(), "names", new ArrayList<Object>(new java.util.TreeSet<>(c.shape().keys()))));
            }
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("path", c.path());
            if (!c.op().isEmpty()) {
                x.put("op", c.op());
            }
            x.put("status", c.status());
            x.put("reply", at);
            if (!c.echoes().isEmpty()) {
                x.put("echo", new ArrayList<Object>(new java.util.TreeSet<>(c.echoes())));
            }
            x.put("last", c.lastMs());
            x.put("times", c.times());
            calls.add(x);
        }
        if (!calls.isEmpty()) {
            m.put("replies", shapes);
            m.put("calls", calls);
            m.put("more_calls", g.moreCalls());
        }
    }

    @SuppressWarnings("unchecked")
    private static void readCalls(ApiGroup g, Map<String, Object> m) {
        g.setOp(Json.str(m, "op", ""));
        g.setFolded((int) Json.num(m, "folded_into", 0), Json.list(m, "folded_gave").stream().map(String::valueOf).toList());
        List<ApiMatch.Shape> shapes = new ArrayList<>();
        for (Object o : Json.list(m, "replies")) {
            Map<String, Object> x = o instanceof Map<?, ?> r ? (Map<String, Object>) r : Map.of();
            shapes.add(new ApiMatch.Shape(Json.str(x, "kind", ""), texts(x, "names")));
        }
        String host = ApiIndex.host(g.protocol(), g.host(), g.port());
        for (Object o : Json.list(m, "calls")) {
            if (o instanceof Map<?, ?> raw) {
                Map<String, Object> x = (Map<String, Object>) raw;
                String path = Json.str(x, "path", "/");
                String op = Json.str(x, "op", "");
                int at = (int) Json.num(x, "reply", -1);
                g.addCall(new CallSeen(ApiIndex.exact(g.method(), host, path, op), path, op, (int) Json.num(x, "status", 0),
                        at >= 0 && at < shapes.size() ? shapes.get(at) : ApiMatch.Shape.NONE, texts(x, "echo"), Json.num(x, "last", 0),
                        Math.max(1, (int) Json.num(x, "times", 1))));
            }
        }
        g.setMoreCalls((int) Json.num(m, "more_calls", 0));
    }

    private static java.util.Set<String> texts(Map<String, Object> m, String key) {
        java.util.Set<String> out = new java.util.TreeSet<>();
        Json.list(m, key).forEach(o -> out.add(String.valueOf(o)));
        return out;
    }

    @SuppressWarnings("unchecked")
    static void fill(RoleResult r, Map<String, Object> m, Storage st, int gid) {
        Object s = m.get("status");
        r.setStatus(s instanceof Number n ? n.intValue() : null);
        Object l = m.get("length");
        r.setLength(l instanceof Number n ? n.intValue() : null);
        Object e = m.get("elapsed");
        r.setElapsedMs(e instanceof Number n ? n.longValue() : null);
        r.setAt(Json.num(m, "at", 0));
        String state = Json.str(m, "state", r.state());
        // a send that was running when Burp closed did not finish
        r.setState(state.equals("Queued") || state.equals("Sending") || state.equals("Chờ thử lại")
                ? (r.status() != null ? "Done" : "Not sent") : state.equalsIgnoreCase(ResultState.ORIGIN) ? ResultState.ORIGIN : state);
        r.setError(Json.str(m, "error", ""));
        r.setSentCount((int) Json.num(m, "sent", 0));
        r.setTabName(Json.str(m, "tab", ""));
        if (Json.bool(m, "custom_req", false)) {
            r.setCustomRequest(st.blob(gid, reqName(r)));
        }
        if (Json.bool(m, "resp", false)) {
            r.setResponse(st.blob(gid, respName(r)));
        }
        if (Json.bool(m, "sent_req", false)) {
            r.setSentRequest(st.blob(gid, sentReqName(r)));
        }
        r.setSentNote(Json.str(m, "sent_note", ""));
        if (!r.original() && r.sentNote().startsWith("Chép bản ") && r.sentNote().contains(" của tài khoản crawl, không gửi")) {
            // V_16.13 to V_16.21 wrote the crawl account's answer into the row of a role that was never sent
            r.setStatus(null);
            r.setLength(null);
            r.setResponse(null);
            r.setState(ResultState.NOT_SENT);
            r.setSentNote("");
        }
        r.setEditedSince(r.customRequest() != null && Json.bool(m, "edited_since", false));
    }

    @SuppressWarnings("unchecked")
    public static ApiGroup fromJson(String doc, Storage st, IntFunction<TargetEntry> targetByRow) {
        Map<String, Object> m = Json.parseObject(doc);
        int gid = (int) Json.num(m, "gid", 0);
        Service svc = new Service(Json.str(m, "host", ""), (int) Json.num(m, "port", 443), Json.bool(m, "secure", true));
        ApiGroup g = new ApiGroup(gid, svc, Json.str(m, "method", "GET"), Json.str(m, "path", "/"), Json.str(m, "url", ""),
                Json.str(m, "source", ""), (int) Json.num(m, "branch_id", 1), Json.str(m, "branch", ""),
                st.blob(gid, ORIG_REQ), Json.bool(m, "has_orig_resp", false) ? st.blob(gid, ORIG_RESP) : null,
                Json.str(m, "created", null), Json.num(m, "created_ms", 0));
        Map<String, Object> now = Json.obj(m, "exchange");
        if (!now.isEmpty() && g.origResponse() != null) {
            Blob pair = Json.bool(now, "own_req", false) ? st.blob(gid, PAIR_REQ) : g.origRequest();
            g.setExchange(exchange(now, svc, pair != null ? pair : g.origRequest(), g.origResponse()));
        }
        Map<String, Object> ok = Json.obj(m, "first_ok");
        if (!ok.isEmpty()) {
            boolean own = Json.bool(ok, "own", false);
            g.setFirstOk(exchange(ok, svc, own ? st.blob(gid, OK_REQ) : g.exchange().request(), own ? st.blob(gid, OK_RESP) : g.origResponse()),
                    own);
        }
        for (Object o : Json.list(m, "versions")) {
            if (o instanceof Map<?, ?> raw) {
                Map<String, Object> vm = (Map<String, Object>) raw;
                int id = (int) Json.num(vm, "id", 0);
                Blob resp = st.blob(gid, versionResp(id));
                if (id > 0 && resp != null) {
                    g.addVersion(new ApiVersion(id, Json.str(vm, "row", null), Json.str(vm, "why", ""), Json.num(vm, "replaced", 0),
                            exchange(vm, svc, st.blob(gid, versionReq(id)), resp)));
                }
            }
        }
        Object os = m.get("orig_status");
        Object ol = m.get("orig_length");
        g.setOrigMeta(os instanceof Number n ? n.intValue() : null, ol instanceof Number n2 ? n2.intValue() : null);
        if (Json.bool(m, "captured_req", false)) {
            g.setCaptured(st.blob(gid, CAPTURED_REQ), new Service(Json.str(m, "captured_host", svc.host()),
                    (int) Json.num(m, "captured_port", svc.port()), Json.bool(m, "captured_secure", svc.secure())));
        }
        Object row = m.get("target_row");
        if (row instanceof Number n && targetByRow != null) {
            g.setTarget(targetByRow.apply(n.intValue()));
        }
        Json.obj(m, "overrides").forEach((k, v) -> g.setRoleOverride(k, v instanceof Boolean b ? b : null));
        Object cs = m.get("copy_stt");
        g.setCopyStt(cs instanceof Number n ? n.intValue() : null);
        g.setCopiedLabel(Json.str(m, "copied", null));
        g.setBookKey(Json.str(m, "book_key", null));
        g.setDedupKey(Json.str(m, "dedup_key", null));
        readCalls(g, m);
        g.setPending(Json.bool(m, "pending", false));
        g.setDupPending(Json.bool(m, "dup_pending", false));
        g.setDupNo((int) Json.num(m, "dup_no", 1));
        g.setHidden(Json.bool(m, "hidden", false));
        g.setBare(Json.bool(m, BARE, false));
        String capAt = Json.str(m, "captured_at_branch", null);
        if (capAt != null && !capAt.isBlank()) {
            g.setCapturedAtBranch(capAt);
        }
        for (Object t : Json.list(m, "tags")) {
            if (t != null) {
                g.addTag(String.valueOf(t));
            }
        }
        List<String> seen = new ArrayList<>();
        for (Object t : Json.list(m, "seen_by")) {
            if (t != null) {
                seen.add(String.valueOf(t));
            }
        }
        g.setSeenBy(seen);
        for (Object o : Json.list(m, "bugs")) {
            if (o instanceof Map<?, ?> bm) {
                @SuppressWarnings("unchecked")
                Map<String, Object> mm = (Map<String, Object>) bm;
                g.putBug(themythofcrawl.model.BugMark.fromMap(mm));
            }
        }
        for (Object o : Json.list(m, "qa")) {
            if (o instanceof Map<?, ?> qm) {
                @SuppressWarnings("unchecked")
                Map<String, Object> mm = (Map<String, Object>) qm;
                g.putQa(themythofcrawl.model.QaItem.fromMap(mm));
            }
        }
        for (Object o : Json.list(m, "machines")) {
            g.addMachine(o == null ? null : String.valueOf(o));
        }
        List<themythofcrawl.model.MergeNote> notes = new ArrayList<>();
        for (Object o : Json.list(m, "merge_notes")) {
            if (o instanceof Map<?, ?> nm) {
                notes.add(themythofcrawl.model.MergeNote.fromMap((Map<String, Object>) nm));
            }
        }
        g.setMergeNotes(notes);
        Map<String, Object> again = Json.obj(m, RESEND);
        g.setActionModeOverride(Resends.mode(Json.str(again, "how", "")));
        g.setMaker(Json.str(again, "maker", ""));
        g.setNewIdAt(Json.str(again, "new_id_at", ""));
        g.setSuspectedRefresh(Json.bool(m, "suspected_refresh", false));
        g.setTriggeredByAction(Json.str(m, "triggered_by_action", null));
        Map<String, Object> hm = Json.obj(m, "hint");
        if (!hm.isEmpty()) {
            g.setPlaceHint(new PlaceHint(Json.str(hm, "old", ""), Json.str(hm, "found", ""), Json.bool(hm, "old_missing", false),
                    (int) Json.num(hm, "deleted", 0)));
        }
        for (Object p : Json.list(m, "history")) {
            g.pushPlace(String.valueOf(p));
        }
        Map<String, Object> om = Json.obj(m, "orig");
        RoleResult orig = g.origResult();
        fill(orig, om, st, gid);
        orig.setRules(rules(om));
        String origName = Json.str(om, "name", orig.roleName());
        // V_9.3: old label "[API GỐC] 00_Original (Acc Crawl)..." -> "Tài khoản crawl..." (keeps the "+ profile" suffix)
        orig.setRoleName(origName.startsWith("[API GỐC]") ? Role.ORIGINAL_LABEL + origName.replaceFirst("^\\[API GỐC\\][^+]*", " ").stripTrailing()
                : origName);
        List<RoleResult> results = new ArrayList<>();
        for (Object o : Json.list(m, "results")) {
            Map<String, Object> rm = (Map<String, Object>) o;
            RoleResult r = new RoleResult(Json.str(rm, "name", ""), Json.str(rm, "key", null), (int) Json.num(rm, "index", 0),
                    false, Json.bool(rm, "stripped", false), rules(rm));
            r.setId((int) Json.num(rm, "id", 0));
            g.seenResultId(r.id());
            fill(r, rm, st, gid);
            results.add(r);
        }
        g.setResults(results);
        ExchangeKeeper.findLostOk(g);
        return g;
    }

    @SuppressWarnings("unchecked")
    public static List<HeaderRule> rules(Map<String, Object> m) {
        List<HeaderRule> out = new ArrayList<>();
        for (Object o : Json.list(m, "rules")) {
            Map<String, Object> h = (Map<String, Object>) o;
            HeaderRule r = HeaderRule.of(h.get("name"), h.get("value"), h.get("mode"));
            if (r != null) {
                out.add(r);
            }
        }
        return out;
    }
}
