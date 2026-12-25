package themythofcrawl.ui;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import themythofcrawl.app.SameApi;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.server.ElasticPush;
import themythofcrawl.server.Reconcile;
import themythofcrawl.server.ServerItem;
import themythofcrawl.ui.LoggerExportDialog.Row;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 what is known about past requests before they go to the round that is set now: this very copy is there, the API is there, or not. The
 * page "Đẩy lên server" and the question before a push say the same because both ask here. Reads only; any thread.
 */
final class PushLook {
    enum Kind {
        /** This very copy is in the round. */
        HERE,
        /** JCrawl wrote another copy of the API into the round. */
        API_PUSHED,
        /** The server shows the API. */
        API_THERE,
        /** The round was read, the API is not in it. */
        MISSING,
        /** The round has not been read. */
        UNREAD,
        /** There is no round, or it is not looked up yet: nothing to say. */
        NO_ROUND
    }

    /** Which way the exchanges go: written into the round by JCrawl, or through a file for Logger++. */
    static final String PREF_WAY = "tmoc.push.way";

    private final MainPanel ui;
    private final String round;
    private final List<ServerItem> items;
    private final Set<String> keys;
    private final Map<String, Integer> sent;

    PushLook(MainPanel ui) {
        this.ui = ui;
        round = ui.autoPush.index();
        items = ui.tracking == null ? List.of() : ui.tracking.items();
        keys = LoggerExportDialog.serverKeys(items);
        sent = Text.blank(round) ? Map.of() : ui.engine.pushes().sent(round);
    }

    /** The user said which way; before that it is the one that works. */
    static boolean chosen(MainPanel ui) {
        return !Text.blank(ui.uiPrefs.get(PREF_WAY));
    }

    static boolean direct(MainPanel ui) {
        String s = ui.uiPrefs.get(PREF_WAY);
        return Text.blank(s) ? ui.autoPush.ready() : "direct".equals(s);
    }

    static void direct(MainPanel ui, boolean on) {
        ui.uiPrefs.set(PREF_WAY, on ? "direct" : "file");
    }

    /** How the round is reached: "Round 100, đăng nhập an01". */
    static String into(MainPanel ui) {
        ElasticPush.Config c = ui.autoPush.elastic();
        String who = "APIKEY".equals(c.auth()) ? "bằng API key" : c.username().isEmpty() ? "" : "đăng nhập " + c.username();
        return "Round " + ui.autoPush.index() + (who.isEmpty() ? "" : ", " + who);
    }

    static String notReady(MainPanel ui) {
        return "Chưa nối với server, còn thiếu " + String.join(", ", ui.autoPush.missing());
    }

    static final String FILE_WAY = "Trong Logger++: Options > Import Json, rồi Re Push";

    Kind of(Row r) {
        return of(r, ElasticPush.fingerprint(r.service(), r.request(), r.response()),
                r.service() == null ? null : ui.engine.originOf(ui.engine.sameApi().key(r.method().toUpperCase(Locale.ROOT), r.service(), r.pathQuery(), r.request())));
    }

    /** {@code line}: the API it is, null = JCrawl does not have it. */
    Kind of(Row r, String fingerprint, ApiGroup line) {
        if (Text.blank(round)) {
            return Kind.NO_ROUND;
        }
        if (ui.engine.pushes().has(round, fingerprint)) {
            return Kind.HERE;
        }
        if (r.service() == null) {
            return items.isEmpty() ? Kind.UNREAD : Kind.MISSING;
        }
        String method = r.method().toUpperCase(Locale.ROOT);
        if (!sent.isEmpty() && sent.containsKey(SameApi.address(method, r.service(), r.pathQuery(), r.request()))) {
            return Kind.API_PUSHED;
        }
        if (LoggerExportDialog.onServer(keys, r)) {
            return Kind.API_THERE;
        }
        Reconcile.GroupState on = line == null ? null : TrackingService.stateOf(line.gid());
        return on != null && !on.links().isEmpty() ? Kind.API_THERE : items.isEmpty() ? Kind.UNREAD : Kind.MISSING;
    }

    static String words(Kind k) {
        return switch (k) {
            case HERE -> "Bản này đã đẩy";
            case API_PUSHED -> "Đã đẩy một bản khác";
            case API_THERE -> "Server đã có API này";
            case MISSING -> "Server chưa có";
            case UNREAD -> "Chưa đọc round";
            case NO_ROUND -> "";
        };
    }

    static Function<Theme, Theme.Token> tone(Kind k) {
        return switch (k) {
            case HERE -> t -> t.success;
            case API_PUSHED, API_THERE -> t -> t.warning;
            default -> t -> t.neutral;
        };
    }
}
