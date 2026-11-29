package themythofcrawl.server;

import java.util.LinkedHashMap;
import java.util.Map;

import themythofcrawl.app.Prefs;
import themythofcrawl.core.Json;
import themythofcrawl.core.Text;

/**
 * V_11.7 "Server tracking": where the round lives and how JCrawl treats it. The token is NOT part of this record
 * (see {@link TokenStore}); the round is stored with the Burp project (like Logger++'s Elastic "Index").
 */
public record TrackingConfig(String baseUrl, String pathTemplate, String headerName, String headerValue, String round,
                             String myServerUser, int refreshMinutes, int loggerDelaySec, boolean protectRound,
                             boolean skipTests, boolean skipDupQuery, String proxy) {

    public static final String PREF = "tmoc.tracking.config";
    public static final String PREF_ROUND = "tmoc.tracking.round";
    public static final String PREF_RECENT = "tmoc.tracking.recentRounds";
    /** Header that tells Logger++'s Elastic filter not to upload this request (see the plan, 21.2). */
    public static final String SKIP_HEADER = "X-JCrawl-Skip";
    public static final String LOGGER_FILTER = "!(Request.Headers CONTAINS \"" + SKIP_HEADER + "\")";

    public TrackingConfig {
        baseUrl = Text.nz(baseUrl).trim().replaceAll("/+$", "");
        pathTemplate = Text.blank(pathTemplate) ? "/api/tracking/round/{round}/path/" : pathTemplate.trim();
        headerName = Text.blank(headerName) ? "Authorization" : headerName.trim();
        headerValue = Text.blank(headerValue) ? "Token {token}" : headerValue.trim();
        round = Text.nz(round).replaceAll("[^0-9]", "");
        myServerUser = Text.nz(myServerUser).trim();
        refreshMinutes = Math.max(0, Math.min(60, refreshMinutes));
        loggerDelaySec = Math.max(1, Math.min(3600, loggerDelaySec));
        proxy = Text.nz(proxy).trim();
    }

    public static TrackingConfig defaults() {
        return new TrackingConfig("https://tracking.night-wolf.io", "", "", "", "", "", 0, 60, true, true, true, "");
    }

    public boolean ready() {
        return !baseUrl.isEmpty() && !round.isEmpty();
    }

    public String roundUrl() {
        return baseUrl + (pathTemplate.startsWith("/") ? "" : "/") + pathTemplate.replace("{round}", round);
    }

    /** Host the token may be sent to (only this one, never after a redirect). */
    public String host() {
        try {
            return java.net.URI.create(baseUrl).getHost();
        } catch (RuntimeException e) {
            return "";
        }
    }

    public TrackingConfig withRound(String r) {
        return new TrackingConfig(baseUrl, pathTemplate, headerName, headerValue, r, myServerUser, refreshMinutes, loggerDelaySec,
                protectRound, skipTests, skipDupQuery, proxy);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("base_url", baseUrl);
        m.put("path", pathTemplate);
        m.put("header", headerName);
        m.put("header_value", headerValue);
        m.put("me", myServerUser);
        m.put("refresh_min", refreshMinutes);
        m.put("logger_delay", loggerDelaySec);
        m.put("protect", protectRound);
        m.put("skip_tests", skipTests);
        m.put("skip_dup_query", skipDupQuery);
        m.put("proxy", proxy);
        return m;
    }

    /** Settings from the global preferences; the round from the Burp project (else the last one used). */
    public static TrackingConfig load(Prefs global, Prefs project) {
        TrackingConfig d = defaults();
        String round = project != null && !Text.blank(project.get(PREF_ROUND)) ? project.get(PREF_ROUND)
                : global == null ? "" : Text.nz(global.get(PREF_ROUND));
        String js = global == null ? null : global.get(PREF);
        if (Text.blank(js)) {
            return d.withRound(round);
        }
        try {
            Map<String, Object> m = Json.parseObject(js);
            return new TrackingConfig(Json.str(m, "base_url", d.baseUrl()), Json.str(m, "path", d.pathTemplate()),
                    Json.str(m, "header", d.headerName()), Json.str(m, "header_value", d.headerValue()), round,
                    Json.str(m, "me", ""), (int) Json.num(m, "refresh_min", 0), (int) Json.num(m, "logger_delay", 60),
                    Json.bool(m, "protect", true), Json.bool(m, "skip_tests", true), Json.bool(m, "skip_dup_query", true),
                    Json.str(m, "proxy", ""));
        } catch (RuntimeException e) {
            return d.withRound(round);
        }
    }

    public void save(Prefs global, Prefs project) {
        if (global != null) {
            global.set(PREF, Json.write(toMap()));
            global.set(PREF_ROUND, round);
            java.util.List<String> recent = new java.util.ArrayList<>();
            if (!round.isEmpty()) {
                recent.add(round);
            }
            for (String r : Text.nz(global.get(PREF_RECENT)).split(",")) {
                if (!r.isBlank() && !recent.contains(r.trim()) && recent.size() < 6) {
                    recent.add(r.trim());
                }
            }
            global.set(PREF_RECENT, String.join(",", recent));
        }
        if (project != null) {
            project.set(PREF_ROUND, round);
        }
    }

    public static java.util.List<String> recentRounds(Prefs global) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (global != null) {
            for (String r : Text.nz(global.get(PREF_RECENT)).split(",")) {
                if (!r.isBlank()) {
                    out.add(r.trim());
                }
            }
        }
        return out;
    }
}
