package themythofcrawl.server;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

import themythofcrawl.server.WriteLog.Line;
import themythofcrawl.server.WriteLog.State;
import themythofcrawl.server.WriteLog.Want;

/**
 * V_16.17: writes one line on the tracking server. It is read first and left alone when somebody changed it since it was shown. It is
 * sent once: when the answer gets lost, the line is read to see whether it arrived. Blocking.
 */
public final class WriteOne {
    /** {@code item}: the line as the server has it now, null = not read. {@code lost}: the server could not be reached. */
    public record Done(Line line, ServerItem item, boolean lost, boolean refused) {
    }

    private WriteOne() {
    }

    /** {@code still}: asked just before it goes out; false = it stays unwritten. {@code sending}: it goes out now. */
    public static Done run(TrackingClient c, TrackingConfig cfg, String token, Want w, TrackingClient.Watch watch, BooleanSupplier still, Runnable sending) {
        TrackingClient.Read r = c.read(cfg, token, w.id(), watch);
        ServerItem now = r.item();
        if (now == null) {
            boolean lost = r.error() != null && (r.error().startsWith("không kết nối được") || r.error().startsWith("Không kết nối được"));
            return new Done(line(w, State.FAILED, "Chưa ghi gì, vì không đọc lại được dòng này để xem có ai vừa sửa không: " + r.error(), null), null, lost, denied(r.error()));
        }
        if (same(now, w.to())) {
            return new Done(line(w, State.SAME, "", now), now, false, false);
        }
        if (!same(now, w.from())) {
            return new Done(line(w, State.CLASH, "", now), now, false, false);
        }
        if (!still.getAsBoolean()) {
            return new Done(Line.left(w), now, false, false);
        }
        sending.run();
        TrackingClient.Update u = c.update(cfg, token, w.id(), w.to());
        if (!u.ok() && !u.unsure()) {
            return new Done(line(w, State.FAILED, u.error(), now), now, false, u.httpStatus() == 401);
        }
        ServerItem after = u.item();
        if (after == null) {                              // no answer, or one that says nothing about the line
            TrackingClient.Read again = c.read(cfg, token, w.id(), watch);
            after = again.item();
            if (after == null) {
                return new Done(line(w, u.ok() ? State.DONE : State.SENDING, u.ok() ? "" : u.error() + ". Đọc lại cũng không được: " + again.error(), null), null, !u.ok(), false);
            }
        }
        if (same(after, w.to())) {
            return new Done(line(w, State.DONE, "", after), after, false, false);
        }
        if (same(after, w.from())) {
            return new Done(line(w, State.FAILED, u.ok() ? "Server nhận nhưng không đổi dòng này" : "Chưa vào: " + u.error(), after), after, !u.ok() && u.httpStatus() == 0, false);
        }
        // the server keeps it in its own way (shorter, without spaces at the end), or another one was faster
        return u.ok() ? new Done(line(w, State.DONE, "Server lưu khác một chút", after), after, false, false) : new Done(line(w, State.CLASH, "", after), after, false, false);
    }

    private static boolean denied(String why) {
        return why != null && (why.contains("HTTP 401") || why.startsWith("Token sai"));
    }

    static boolean same(ServerItem i, Map<String, String> of) {
        return of.entrySet().stream().allMatch(e -> WriteLog.field(i, e.getKey()).equals(e.getValue()));
    }

    private static Line line(Want w, State s, String why, ServerItem now) {
        Map<String, String> m = new HashMap<>();
        if (now != null) {
            w.to().keySet().forEach(k -> m.put(k, WriteLog.field(now, k)));
        }
        return new Line(w, s, why, Map.copyOf(m), now == null ? "" : now.updatedBy() == null ? "" : now.updatedBy(), System.currentTimeMillis());
    }
}
