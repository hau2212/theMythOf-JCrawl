package themythofcrawl.server;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;

/**
 * V_11.7: server lines vs JCrawl APIs. Server is the truth: an API "counts" only when it is on the server.
 * Matching (best first): same method + full URL · same method + host + path · same JCrawl "same API" key (Excel row,
 * pattern, IDs) - several server lines may land on one JCrawl API (the server does not merge IDs / query values).
 */
public final class Reconcile {
    public enum How {
        URL("khớp URL"), PATH("khớp path (khác query)"), KEY("khớp mẫu / dòng Excel");

        public final String label;

        How(String label) {
            this.label = label;
        }
    }

    public enum State {
        SYNCED("Đã lên server"), MISMATCH("Lên server nhưng lệch"), MISSING("Chưa lên server");

        public final String label;

        State(String label) {
            this.label = label;
        }
    }

    public record Link(ServerItem item, int gid, How how) {
    }

    /** One JCrawl API seen from the server. */
    public record GroupState(int gid, State state, List<Link> links, String note, boolean vulnerable, int esTotal) {
        public String chip() {
            return switch (state) {
                case SYNCED -> links.size() > 1 ? "Server ✓ " + links.size() + " dòng" : "Server ✓";
                case MISMATCH -> "Server: " + note;
                default -> "Chưa lên server";
            };
        }
    }

    /** What JCrawl knows about its own APIs (adapter over the Engine; tests use a fake). */
    public interface Side {
        List<ApiGroup> groups();

        /** JCrawl's "same API" key of a request (Excel row / pattern / IDs). */
        String key(String method, Service s, String pathWithQuery);
    }

    public record Result(String round, List<ServerItem> items, Map<Integer, GroupState> groups, List<Link> links,
                         List<ServerItem> serverOnly, long at) {
        public GroupState of(int gid) {
            return groups.get(gid);
        }

        public int count(State s) {
            return (int) groups.values().stream().filter(g -> g.state() == s).count();
        }

        public Link linkOf(ServerItem i) {
            for (Link l : links) {
                if (l.item() == i) {
                    return l;
                }
            }
            return null;
        }
    }

    private Reconcile() {
    }

    static String pathOnly(String p) {
        String s = Text.nz(p);
        int q = s.indexOf('?');
        return q < 0 ? s : s.substring(0, q);
    }

    public static String hostKey(String method, Service s, String pathWithQuery, boolean withQuery) {
        String p = Text.nz(pathWithQuery);
        return Text.nz(method).toUpperCase(Locale.ROOT) + " " + Text.nz(s.host()).toLowerCase(Locale.ROOT) + ":" + s.port()
                + (withQuery ? p : pathOnly(p));
    }

    public static Result run(String round, List<ServerItem> items, Side side) {
        List<ApiGroup> gs = side.groups();
        Map<String, ApiGroup> byUrl = new LinkedHashMap<>();
        Map<String, ApiGroup> byPath = new LinkedHashMap<>();
        Map<String, ApiGroup> byKey = new LinkedHashMap<>();
        for (ApiGroup g : gs) {
            if (g.service() == null) {
                continue;
            }
            byUrl.putIfAbsent(hostKey(g.method(), g.service(), g.path(), true), g);
            byPath.putIfAbsent(hostKey(g.method(), g.service(), g.path(), false), g);
            String k = side.key(g.method(), g.service(), g.path());
            if (k != null) {
                byKey.putIfAbsent(k, g);
            }
        }
        List<Link> links = new ArrayList<>();
        List<ServerItem> only = new ArrayList<>();
        Map<Integer, List<Link>> perGroup = new LinkedHashMap<>();
        for (ServerItem it : items) {
            if (it.deleted()) {
                continue;
            }
            Service s = new Service(it.host(), it.port(), it.secure());
            ApiGroup g = byUrl.get(it.urlKey());
            How how = How.URL;
            if (g == null) {
                g = byPath.get(it.pathKey());
                how = How.PATH;
            }
            if (g == null) {
                String k = side.key(it.method(), s, it.pathWithQuery());
                g = k == null ? null : byKey.get(k);
                how = How.KEY;
            }
            if (g == null) {
                only.add(it);
                continue;
            }
            Link l = new Link(it, g.gid(), how);
            links.add(l);
            perGroup.computeIfAbsent(g.gid(), x -> new ArrayList<>()).add(l);
        }
        Map<Integer, GroupState> states = new LinkedHashMap<>();
        for (ApiGroup g : gs) {
            List<Link> ls = perGroup.getOrDefault(g.gid(), List.of());
            if (ls.isEmpty()) {
                states.put(g.gid(), new GroupState(g.gid(), State.MISSING, List.of(), "", false, 0));
                continue;
            }
            Integer mine = g.origResult() == null ? null : g.origResult().status();
            boolean vuln = false;
            int es = 0;
            String note = "";
            boolean sameStatus = mine == null;
            for (Link l : ls) {
                vuln |= l.item().vulnerable();
                es += l.item().esCount();
                if (mine != null && l.item().statusCode() == mine) {
                    sameStatus = true;
                }
            }
            if (!sameStatus) {
                note = ls.get(0).item().statusCode() + " (JCrawl " + mine + ")";
            }
            states.put(g.gid(), new GroupState(g.gid(), note.isEmpty() ? State.SYNCED : State.MISMATCH, List.copyOf(ls), note, vuln, es));
        }
        return new Result(round, List.copyOf(items), states, links, only, System.currentTimeMillis());
    }
}
