package themythofcrawl.ui;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.server.NameStyle;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.WriteLog.Want;
import themythofcrawl.ui.ServerFacts.Row;

/**
 * V_16.21 (W3): the names many lines of a round would get: from their branches in one style, or typed by hand. The window "Đặt tên trên
 * server theo nhánh" and the page of that name on the web follow the same rules. Which lines are ticked is kept by whoever shows them.
 */
final class NameDraft {
    final List<Row> all;
    private final Engine engine;
    private final Predicate<ServerItem> others;
    /** There are lines without any name: then only those are ticked from the start. */
    private final boolean bare;
    private final Map<String, String> fromBranch = new HashMap<>(), byHand = new HashMap<>();

    NameDraft(List<Row> of, Engine engine, Predicate<ServerItem> others) {
        all = of.stream().filter(r -> r.item() != null).toList();
        this.engine = engine;
        this.others = others;
        bare = all.stream().anyMatch(r -> r.item().nameEmpty() && r.gid() != 0);
    }

    /** What is typed into a cell, or pasted: one line, without spaces around it. */
    static String line(String typed) {
        return Text.nz(typed).replaceAll("\\s*\\R\\s*", " ").trim();
    }

    /** Another style: what was typed by hand stays, with its tick. */
    void style(NameStyle st, Set<String> on) {
        for (Row r : all) {
            ApiGroup g = r.gid() == 0 ? null : engine.group(r.gid());
            fromBranch.put(r.id(), g == null ? "" : ServerFacts.suggest(engine, r.item(), g, st));
            if (!byHand(r)) {
                tick(r, on, usual(r));
            }
        }
    }

    /** Another style does not change it. Emptied: the name from the branch is back. */
    void typed(Row r, String name, Set<String> on) {
        String s = line(name);
        if (s.isEmpty()) {
            byHand.remove(r.id());
            tick(r, on, usual(r));
        } else {
            byHand.put(r.id(), s);
            tick(r, on, can(r));
        }
    }

    private static void tick(Row r, Set<String> on, boolean yes) {
        if (yes) {
            on.add(r.id());
        } else {
            on.remove(r.id());
        }
    }

    boolean byHand(Row r) {
        return byHand.containsKey(r.id());
    }

    /** "" = nobody knows one. */
    String name(Row r) {
        String s = byHand.get(r.id());
        return s != null ? s : fromBranch.getOrDefault(r.id(), "");
    }

    /** Another name than the server has, and one at all. */
    boolean can(Row r) {
        String n = name(r);
        return !n.isEmpty() && !(byHand(r) ? n.equals(r.name().trim()) : NameStyle.sameName(n, r.name()));
    }

    boolean others(Row r) {
        return others.test(r.item());
    }

    /** Ticked from the start: what has no name yet. A name that is there is only changed when nothing else is asked for, and it is the user's own. */
    boolean usual(Row r) {
        return can(r) && (r.item().nameEmpty() || !bare && !others(r));
    }

    /** What there is to say about the new name, "" = nothing. */
    String note(Row r) {
        return name(r).isEmpty() ? r.gid() == 0 ? "Chưa có trong extension" : "Chưa vào nhánh nào" : byHand(r) ? "Bạn đã sửa" : !can(r) ? "Đã giống nhánh" : others(r) && !r.item().nameEmpty() ? "Của người khác" : "";
    }

    List<Want> wants(Set<String> on) {
        return all.stream().filter(r -> on.contains(r.id()) && can(r)).map(r -> Want.of(r.item(), Map.of("name", name(r)))).toList();
    }
}
