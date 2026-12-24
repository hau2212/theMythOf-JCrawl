package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Compare.Group;
import themythofcrawl.app.Compare.View;
import themythofcrawl.core.Decisions;
import themythofcrawl.core.Decisions.Form;
import themythofcrawl.core.Decisions.Look;
import themythofcrawl.core.Decisions.Mark;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.store.FileStorage;

/** V_16.16: what was put aside stays aside, also after closing, and never takes an API along that nobody decided on. */
class V1616CompareDecisionsTest extends CompareBase {
    private static final String USER = "{\"id\":%s,\"ten\":\"An\",\"mail\":\"a@x.test\",\"vai\":\"nv\"}";

    private Entry one(View v, String method, String path) {
        return members(v).stream().filter(x -> x.method().equals(method) && x.path().equals(path)).findFirst().orElseThrow();
    }

    private Map<String, Mark> mark(String why, Entry... of) {
        Map<String, Mark> m = new LinkedHashMap<>();
        for (Entry x : of) {
            m.put(x.address(), new Mark(why, T, x.key()));
        }
        return e.decisions().mark(m);
    }

    @Test
    void asideAndBackAgain() {
        open();
        past(1, "GET", "/api/a", 200, "[]");
        past(1, "GET", "/api/b", 200, "[]");
        browse(1, "GET", "/api/c", 200, "[]");
        onServer("GET", "/api/d");
        View v = look();
        assertEquals("HISTORY 2, PUSH 1, SERVER 1, UNSURE 0, SAME 0, LATER 0, IGNORED 0", counts(v));
        Map<String, Mark> was = mark("Người khác làm", one(v, "GET", "/api/a"), one(v, "GET", "/api/c"), one(v, "GET", "/api/d"));
        View n = look();
        assertEquals("HISTORY 1, PUSH 0, SERVER 0, UNSURE 0, SAME 0, LATER 0, IGNORED 3", counts(n));
        assertEquals("Người khác làm", one(n, "GET", "/api/a").why());
        assertEquals(1, n.todo());
        e.decisions().mark(was);
        assertEquals(counts(v), counts(look()));
        mark(null, one(v, "GET", "/api/b"));
        n = look();
        assertEquals("HISTORY 1, PUSH 1, SERVER 1, UNSURE 0, SAME 0, LATER 1, IGNORED 0", counts(n));
        assertEquals(3, n.todo());

        // on the server and captured by now: it is in order, whatever was decided
        onServer("GET", "/api/b");
        browse(2, "GET", "/api/b", 200, "[]");
        assertEquals("HISTORY 1, PUSH 1, SERVER 1, UNSURE 0, SAME 1, LATER 0, IGNORED 0", counts(look(List.copyOf(server))));
    }

    @Test
    void itIsRememberedAndFollowsItsApi(@TempDir Path dir) {
        e = V1614LinesTest.engine(site, new FileStorage(dir.resolve("ws"), "ws"));
        h = new BurpHistory(e);
        c = new Compare(e, h);
        past(1, "GET", "/api/users/7", 200, USER.formatted("7"));
        past(1, "GET", "/api/kho", 200, "[]");
        View v = look();
        assertEquals("/api/users/7", one(v, "GET", "/api/users/7").path());
        mark("Ngoài phạm vi", one(v, "GET", "/api/users/7"));
        e.decisions().choose(List.of(HOST), List.of(HOST, "khac.test"), new Look(false, true, false, true, Decisions.Since.ALL, false));
        h.close();
        e.close();

        e = V1614LinesTest.engine(site, new FileStorage(dir.resolve("ws"), "ws"));
        h = new BurpHistory(e);
        c = new Compare(e, h);
        assertEquals(Map.of(HOST, true, "khac.test", false), e.decisions().hosts());
        assertTrue(e.decisions().look().files());
        // more values: the same API, still passed over
        past(3, "GET", "/api/users/8", 200, USER.formatted("8"));
        past(3, "GET", "/api/users/9", 200, USER.formatted("9"));
        View n = look();
        assertEquals("HISTORY 1, PUSH 0, SERVER 0, UNSURE 0, SAME 0, LATER 0, IGNORED 1", counts(n));
        assertEquals(3, n.groups().get(Group.IGNORED).get(0).times());

        // Burp's history was cleared, another value comes: its address is not there any more, the API is
        site.items.clear();
        past(5, "GET", "/api/users/20", 200, USER.formatted("20"));
        past(5, "GET", "/api/users/21", 200, USER.formatted("21"));
        View m = look();
        assertEquals("HISTORY 0, PUSH 0, SERVER 0, UNSURE 0, SAME 0, LATER 0, IGNORED 1", counts(m));
    }

    @Test
    void anApiMergedByHandWithAnotherIsShownAgain() {
        open();
        String one = "{\"id\":\"x\",\"ten\":\"An\",\"mail\":\"a@x.test\",\"vai\":\"nv\"}";
        for (String a : List.of("HN01", "SG02", "DN03", "HP04")) {
            past(2, "GET", "/api/kho/" + a + "/ton", 200, one);
        }
        View v = look();
        assertEquals(1, v.count(Group.UNSURE));
        Entry q = v.groups().get(Group.UNSURE).get(0);
        mark("Ngoài phạm vi", one(v, "GET", "/api/kho/HN01/ton"));
        View n = look();
        assertEquals("HISTORY 0, PUSH 0, SERVER 0, UNSURE 1, SAME 0, LATER 0, IGNORED 1", counts(n));
        assertEquals(3, n.groups().get(Group.UNSURE).get(0).members().size());
        new Marking(e).accept(q.ask(), "kho");
        View m = look();
        assertEquals("HISTORY 1, PUSH 0, SERVER 0, UNSURE 0, SAME 0, LATER 0, IGNORED 0", counts(m), "ba kho kia chưa ai bỏ qua");
        Entry x = m.groups().get(Group.HISTORY).get(0);
        assertTrue(x.released());
        assertEquals(4, x.times());
        assertTrue(x.notes().contains("Từng để riêng, nay gộp thêm đường dẫn khác"));
        mark("Ngoài phạm vi", x);
        assertEquals(1, look().count(Group.IGNORED));
    }

    @Test
    void theWholeQuestionPutAside() {
        open();
        for (String a : List.of("HN01", "SG02", "DN03", "HP04")) {
            past(2, "GET", "/api/kho/" + a + "/ton", 200, "{\"id\":\"x\",\"ten\":\"An\",\"mail\":\"a@x.test\"}");
        }
        View v = look();
        mark("Ngoài phạm vi", v.groups().get(Group.UNSURE).get(0).members().toArray(Entry[]::new));
        assertEquals("HISTORY 0, PUSH 0, SERVER 0, UNSURE 0, SAME 0, LATER 0, IGNORED 4", counts(look()));
        new Marking(e).accept(v.groups().get(Group.UNSURE).get(0).ask(), "kho");
        assertEquals("HISTORY 0, PUSH 0, SERVER 0, UNSURE 0, SAME 0, LATER 0, IGNORED 1", counts(look()), "tất cả đều đã bỏ qua");
    }

    @Test
    void everythingOfOneKind() {
        open();
        past(1, "GET", "/noi-bo/suc-khoe", 200, "{}");
        past(1, "POST", "/noi-bo/log/ghi", 200, "{}");
        past(1, "GET", "/noi-bo-khac/x", 200, "{}");
        past(1, "khac.test", "GET", "/noi-bo/suc-khoe", 200, "{}");
        browse(1, "GET", "/api/v1/kho", 200, "[]");
        View v = look();
        assertEquals("/noi-bo/", Compare.directory(one(v, "GET", "/noi-bo/suc-khoe")));
        assertNull(Compare.directory(one(v, "GET", "/api/v1/kho")), "đó là cả API của host");
        Form f = new Form(HOST, "/noi-bo/", "Không phải API cần test", T);
        Map<String, Form> was = e.decisions().form(new LinkedHashMap<>(Map.of(f.id(), f)));
        View n = look();
        assertEquals("HISTORY 2, PUSH 1, SERVER 0, UNSURE 0, SAME 0, LATER 0, IGNORED 2", counts(n));
        Entry x = one(n, "POST", "/noi-bo/log/ghi");
        assertTrue(x.byDir());
        assertEquals("Không phải API cần test", x.why());
        // a new one of this kind goes the same way, without a question
        past(4, "DELETE", "/noi-bo/log/xoa", 200, "{}");
        assertEquals(3, look().count(Group.IGNORED));
        e.decisions().form(was);
        assertEquals("HISTORY 5, PUSH 1, SERVER 0, UNSURE 0, SAME 0, LATER 0, IGNORED 0", counts(look()));
    }

    @Test
    void aHiddenLineIsNotMissing() {
        open();
        ApiGroup g = browse(1, "GET", "/api/a", 200, "[]");
        browse(1, "GET", "/api/b", 200, "[]");
        g.setHidden(true);
        View v = look();
        assertEquals("HISTORY 0, PUSH 1, SERVER 0, UNSURE 0, SAME 0, LATER 0, IGNORED 1", counts(v));
        assertEquals(Compare.HIDDEN, v.groups().get(Group.IGNORED).get(0).why());
        assertEquals(1, v.lines());
    }

    @Test
    void nothingIsWrittenBeforeSomethingIsDecided() {
        Decisions d = new Decisions(() -> { });
        assertNull(d.toMap());
        d.open(Map.of("hosts", Map.of("a", true), "apis", Map.of("x", Map.of("at", 5, "key", "k")), "dirs", Map.of("a /b/", Map.of("host", "a", "dir", "/b/", "why", "w", "at", 6)),
                "since", "TODAY", "by_scope", true, "answered_only", true));
        Decisions o = new Decisions(() -> { });
        o.open(themythofcrawl.core.Json.parseObject(themythofcrawl.core.Json.write(d.toMap())));
        assertEquals(themythofcrawl.core.Json.write(d.toMap()), themythofcrawl.core.Json.write(o.toMap()));
        assertEquals(new Look(true, false, false, false, Decisions.Since.TODAY, false), o.look());
        assertTrue(o.marks().get("x").later());
        assertTrue(o.forms().get("a /b/").takes("A", "/b/c"));
    }
}
