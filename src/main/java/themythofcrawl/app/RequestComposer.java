package themythofcrawl.app;

import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.Audit;
import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.Service;

/**
 * V_16.12 (split out of {@link Engine}, behaviour unchanged): the Live Request Composer, i.e. a request edited and sent
 * by hand. Send it once (ad-hoc, per role and action mode), save it as the API's request, restore the captured one,
 * clone it as a new API, push it to Repeater. {@link Engine} keeps every public method and calls this class.
 */
final class RequestComposer {
    private final Engine e;

    RequestComposer(Engine e) {
        this.e = e;
    }

    /**
     * Gửi trực tiếp một Raw HTTP Request đã chỉnh sửa từ RequestComposerDialog (Ad-hoc).
     * Tôn trọng hoàn toàn lựa chọn Role và chế độ Action của riêng lần gửi này (mặc định NONE = gửi nguyên từng byte).
     */
    Engine.AdHocSendResult sendAdHocRequest(
            Service svc,
            byte[] rawRequest,
            Role applyRole,
            ApiGroup sourceApi,
            ActionEngine.ActionMode sendActionMode) {
        if (svc == null || rawRequest == null || rawRequest.length == 0) {
            return new Engine.AdHocSendResult(applyRole != null ? applyRole.name() : "bản đang soạn",
                    svc, rawRequest, null, null, 0, 0L, "Request trống hoặc thiếu địa chỉ gửi tới.");
        }
        String roleLabel = applyRole != null ? applyRole.name() : "bản đang soạn";
        byte[] built = (applyRole != null && !applyRole.rules().isEmpty())
                ? e.builder.build(rawRequest, applyRole.rules())
                : rawRequest;
        ActionEngine.ActionMode mode = sendActionMode == null ? ActionEngine.ActionMode.NONE : sendActionMode;
        if (mode != ActionEngine.ActionMode.NONE && sourceApi != null) {
            built = e.prepareActionRequestBeforeSend(sourceApi, built, mode, new boolean[1]);
        }
        long started = System.currentTimeMillis();
        try {
            Bridge.Sent sent = e.bridge.send(svc, built);
            long elapsed = sent.elapsedMs() > 0 ? sent.elapsedMs() : Math.max(1L, System.currentTimeMillis() - started);
            byte[] resp = sent.response();
            if (resp == null || resp.length == 0) {
                return new Engine.AdHocSendResult(roleLabel, svc, built, null, null, 0, elapsed,
                        sent.error() != null ? sent.error() : "Không có phản hồi");
            }
            Integer st = HttpBytes.statusCode(resp);
            int len = HttpBytes.bodyLength(resp);
            String[] rl = Text.requestLine(built);
            if (rl != null && st != null) {
                e.actionEngine.harvest(rl[0], rl[1], built, resp, st, sourceApi != null ? sourceApi.gid() : -1);
            }
            e.log("Gửi từ Soạn request bằng " + roleLabel + ": " + (rl != null ? rl[0] + " " + rl[1] : svc.hostLabel())
                    + ": HTTP " + (st != null ? st : "?") + " (" + elapsed + " ms, " + len + " B)",
                    sourceApi != null ? sourceApi.gid() : null);
            return new Engine.AdHocSendResult(roleLabel, svc, built, resp, st, len, elapsed, "");
        } catch (RuntimeException ex) {
            long elapsed = System.currentTimeMillis() - started;
            return new Engine.AdHocSendResult(roleLabel, svc, built, null, null, 0, elapsed,
                    ex.getMessage() != null ? ex.getMessage() : ex.toString());
        }
    }

    /**
     * CRUD Update từ RequestComposerDialog: lưu đè Request (và tùy chọn Response mới nhất)
     * vào API gốc hoặc vào customRequest của một dòng Role cụ thể.
     */
    boolean updateApiRequestFromComposer(
            ApiGroup g,
            RoleResult targetRow,
            Service newService,
            byte[] editedRequest,
            byte[] latestResponse) {
        if (g == null || editedRequest == null || editedRequest.length == 0) {
            return false;
        }
        String[] rl = Text.requestLine(editedRequest);
        synchronized (g) {
            Exchange before = g.exchange();
            if (targetRow == null || targetRow.original()) {
                if (!g.originalEdited()) {
                    byte[] firstCapture = Blob.bytesOf(g.origRequest());
                    if (firstCapture != null) {   // keep the request as captured: "Khôi phục" can always go back to it
                        g.setCaptured(e.storage.put(g.gid(), GroupCodec.CAPTURED_REQ, firstCapture), g.service());
                    }
                }
                boolean answered = latestResponse != null && latestResponse.length > 0;
                if (answered) {
                    e.exchanges.archive(g, null, before, BEFORE);
                }
                e.exchanges.writeOriginal(g, editedRequest, answered ? latestResponse : null);   // before path / host change
                if (newService != null) {
                    g.setService(newService);
                }
                if (rl != null) {
                    g.setMethod(rl[0]);
                    String newUrl = g.service().protocol() + "://" + g.service().hostLabel() + rl[1];
                    g.setPathAndUrl(rl[1], newUrl);
                }
                if (answered) {
                    Integer st = HttpBytes.statusCode(latestResponse);
                    int len = HttpBytes.bodyLength(latestResponse);
                    g.setExchange(new Exchange(g.service(), g.method(), g.path(), g.origRequest(), g.origResponse(), st, len,
                            System.currentTimeMillis(), null));
                    g.setOrigMeta(st, len);
                    RoleResult orig = g.origResult();
                    orig.setResponse(null);   // the row shows the API's own response
                    orig.setSentRequest(null);
                    orig.setStatus(st);
                    orig.setLength(len);
                    orig.setState(ResultState.DONE);
                    orig.setError("");
                }
                // Also clear customRequest on origResult so e.requestOf() returns the updated origRequest
                g.origResult().setCustomRequest(null);
            } else {
                if (latestResponse != null && latestResponse.length > 0) {
                    e.exchanges.beforeOverwrite(g, targetRow, 0, BEFORE);     // V_16.21: the role's old answer is kept, as the API's own is
                }
                e.exchanges.custom(g, targetRow, editedRequest);
                if (latestResponse != null && latestResponse.length > 0) {
                    targetRow.setSentRequest(null);                  // this answer came from what was typed
                    targetRow.setEditedSince(false);
                    targetRow.setAt(System.currentTimeMillis());
                    Blob respBlob = e.storage.put(g.gid(), GroupCodec.respName(targetRow), latestResponse);
                    targetRow.setResponse(respBlob);
                    targetRow.setStatus(HttpBytes.statusCode(latestResponse));
                    targetRow.setLength(HttpBytes.bodyLength(latestResponse));
                    targetRow.setState(ResultState.DONE);
                    targetRow.setError("");
                }
            }
        }
        Audit.recalc(g);
        e.touch(g);
        e.changes.structure();
        e.log("Đã lưu request đã sửa cho " + Text.apiLabel(g.gid())
                + (targetRow != null && !targetRow.original() ? ", vai trò " + targetRow.roleName()
                        : " (tài khoản crawl; mọi vai trò dựng lại từ request này; khôi phục được bản lúc bắt)"),
                g.gid());
        return true;
    }

    private static final String BEFORE = "Trước khi lưu request đã sửa";

    /**
     * V_16.21: {@link #updateApiRequestFromComposer} with the way back, null = nothing was kept. Going back brings the request, the address,
     * the answer and what was typed for the row as they were; the answer that came with the save goes to "Bản cũ".
     */
    Runnable save(ApiGroup g, RoleResult row, Service to, byte[] request, byte[] answer) {
        if (g == null) {
            return null;
        }
        RoleResult r = row == null ? g.origResult() : row;
        boolean crawl = r.original(), edited = g.originalEdited(), since = r.editedSince(), answered = answer != null && answer.length > 0;
        Service was = g.service();
        byte[] req = Blob.bytesOf(g.origRequest()), custom = r.customRequest() == null ? null : r.customRequest().bytes();
        Exchange x = crawl ? g.exchange() : new Exchange(was, g.method(), g.path(), Blob.of(e.shownRequestOf(g, r)), r.responseBlob(), r.status(), r.length(), r.at(), null);
        byte[] oldReq = Blob.bytesOf(x.request()), oldResp = Blob.bytesOf(x.response());
        long at = r.at();
        String note = r.sentNote();
        int last = g.versions().stream().mapToInt(themythofcrawl.model.ApiVersion::id).max().orElse(0);
        if (!updateApiRequestFromComposer(g, r, to, request, answer)) {
            return null;
        }
        return () -> {
            if (e.group(g.gid()) != g) {
                return;                                          // deleted meanwhile, or another workspace
            }
            synchronized (g) {
                if (answered && oldResp != null && oldReq != null) {
                    e.exchanges.use(g, crawl ? null : r, x.withBlobs(Blob.of(oldReq), Blob.of(oldResp)), "Trước khi hoàn tác");
                    g.versions().stream().filter(v -> v.id() > last && BEFORE.equals(v.why())).toList().forEach(v -> e.exchanges.dropVersion(g, v.id()));
                    r.setAt(at);
                    r.setSentNote(note);
                } else if (answered) {
                    noAnswer(g, r);
                }
                if (!crawl) {
                    e.exchanges.custom(g, r, custom);
                    r.setEditedSince(since);
                } else if (edited) {
                    updateApiRequestFromComposer(g, null, was, req, null);
                } else {
                    restoreCapturedRequest(g);
                }
            }
            Audit.recalc(g);
            e.touch(g);
            e.changes.structure();
            e.log("Đã hoàn tác lần lưu request của " + Text.apiLabel(g.gid()) + (crawl ? "" : ", vai trò " + r.roleName()) + ".", g.gid());
        };
    }

    /** It had none before. */
    private void noAnswer(ApiGroup g, RoleResult r) {
        if (r.original()) {
            g.setOriginal(g.origRequest(), null);
            g.setExchange(null);
            g.setOrigMeta(null, null);
            e.storage.drop(g.gid(), GroupCodec.ORIG_RESP);
        } else {
            e.storage.drop(g.gid(), GroupCodec.respName(r));
        }
        r.setResponse(null);
        r.setSentRequest(null);
        r.setStatus(null);
        r.setLength(null);
        r.setState(ResultState.NOT_SENT);
    }

    /** V_9.3.1: put the crawl account's request back exactly as first captured (method, path, host, headers, body). */
    boolean restoreCapturedRequest(ApiGroup g) {
        if (g == null || !g.originalEdited()) {
            return false;
        }
        byte[] captured = Blob.bytesOf(g.capturedRequest());
        if (captured == null || captured.length == 0) {
            return false;
        }
        synchronized (g) {
            e.exchanges.writeOriginal(g, captured, null);   // before path / host change
            if (g.capturedService() != null) {
                g.setService(g.capturedService());
            }
            String[] rl = Text.requestLine(captured);
            if (rl != null) {
                g.setMethod(rl[0]);
                g.setPathAndUrl(rl[1], g.service().protocol() + "://" + g.service().hostLabel() + rl[1]);
            }
            g.origResult().setCustomRequest(null);
            g.setCaptured(null, null);
        }
        Audit.recalc(g);
        e.touch(g);
        e.changes.structure();
        e.log("Đã lấy lại request lúc bắt cho " + Text.apiLabel(g.gid()) + " (tài khoản crawl).", g.gid());
        return true;
    }

    /**
     * CRUD Create từ RequestComposerDialog: tạo một API Group mới hoàn toàn trong nhánh đích
     * từ request đã chỉnh sửa (giữ nguyên API gốc ban đầu, bỏ qua dedup để bạn giữ song song cả 2 bản).
     */
    ApiGroup cloneApiFromComposer(
            Service svc,
            byte[] editedRequest,
            byte[] latestResponse,
            Integer targetBranchId,
            String note) {
        if (svc == null || editedRequest == null || editedRequest.length == 0) {
            return null;
        }
        String[] rl = Text.requestLine(editedRequest);
        if (rl == null) {
            return null;
        }
        String url = svc.protocol() + "://" + svc.hostLabel() + rl[1];
        int bid = targetBranchId != null ? targetBranchId : e.activeBranch().id();
        String src = Text.blank(note) ? "Soạn request" : ("Soạn request (" + note.trim() + ")");
        ApiGroup created = e.process(new Engine.Message(svc, editedRequest, latestResponse, url), src, false, bid);
        if (created != null) {
            e.log("Soạn request: đã tạo " + Text.apiLabel(created.gid()) + " [" + created.method() + " " + created.path()
                    + "] trong nhánh '" + created.branch() + "'.", created.gid());
        }
        return created;
    }

    /** Đẩy trực tiếp một Raw HTTP Request từ Composer sang Burp Repeater. */
    void pushRawToRepeater(Service svc, byte[] rawRequest, String tabName) {
        if (svc == null || rawRequest == null || rawRequest.length == 0) {
            return;
        }
        String title = Text.blank(tabName) ? "Soạn request" : tabName;
        e.captureExec.execute(() -> {
            try {
                e.bridge.toRepeater(svc, rawRequest, title);
                e.log("Soạn request: đã mở trong Repeater (" + title + ").", null);
            } catch (RuntimeException ex) {
                e.log("Soạn request: mở trong Repeater bị lỗi: " + ex, null);
            }
        });
    }
}
