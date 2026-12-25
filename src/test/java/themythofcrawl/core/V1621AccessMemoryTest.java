package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.Service;

/** V_16.21: a matrix worked out with what was compared before says the same as one from the beginning, whatever changed in between. */
class V1621AccessMemoryTest {
    private static final String[] BODIES = {"{\"a\":1,\"b\":[1,2,3],\"name\":\"alpha\"}", "{\"a\":1,\"b\":[1,2,3],\"name\":\"beta\"}", "{\"error\":\"login\"}", "", "<html>trang đăng nhập</html>"};

    private static Blob answer(int status, String body) {
        return Blob.of(("HTTP/1.1 " + status + " X\r\nContent-Type: application/json\r\n\r\n" + body).getBytes(StandardCharsets.UTF_8));
    }

    private static Map<String, String> said(AccessMatrix m) {
        Map<String, String> out = new TreeMap<>();
        m.rows().forEach(r -> r.cells().forEach((role, c) -> out.put(r.group().gid() + " " + role, c.verdict() + " " + c.status() + " " + Math.round(c.similarity() * 1000))));
        out.put("findings", m.findings().toString());
        out.put("roles", m.roles().toString());
        return out;
    }

    @Test
    void theSameAsFromTheBeginningAfterAThousandChanges() throws Exception {
        Engine e = new Engine(new themythofcrawl.V1613KeepOkTest.Site(), Prefs.memory(), null);
        try {
            e.open(new MemoryStorage());
            Config c = e.config().copy();
            c.captureEnabled = true;
            c.autoSend = false;
            c.confirmNewApis = false;
            e.applyConfig(c);
            List<Role> roles = new ArrayList<>();
            for (String n : List.of("A", "B", "C", "D")) {
                roles.add(new Role(n, true, List.of(HeaderRule.of("Authorization", "Bearer " + n, "REPLACE"))));
            }
            e.roles().setAll(roles);
            Service s = new Service("shop.example.test", 443, true);
            for (int i = 0; i < 12; i++) {
                String path = "/api/v1/" + List.of("kho", "don", "gia", "thu", "chi", "ban", "mua", "hang", "nhan", "vien", "luong", "phieu").get(i);
                e.process(new Engine.Message(s, ("GET " + path + " HTTP/1.1\r\nHost: " + s.host() + "\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1),
                        ("HTTP/1.1 200 OK\r\n\r\n" + BODIES[i % 3]).getBytes(StandardCharsets.UTF_8), "https://" + s.host() + path), "Proxy", true, e.findOrCreateBranch("Khu " + i % 3, false).id());
            }
            e.awaitCaptures();
            List<ApiGroup> gs = e.groups();
            assertEquals(12, gs.size());
            AccessMatrix.Memory memory = new AccessMatrix.Memory();
            Random any = new Random(20261225);
            int differs = 0;
            Map<String, String> before = Map.of();
            for (int step = 0; step < 1000; step++) {
                ApiGroup g = gs.get(any.nextInt(gs.size()));
                RoleResult r = g.results().get(any.nextInt(g.results().size()));
                switch (any.nextInt(6)) {
                    case 0, 1, 2 -> {
                        int st = List.of(200, 200, 200, 201, 302, 401, 403, 404, 500).get(any.nextInt(9));
                        r.setStatus(st);
                        r.setState(ResultState.DONE);
                        r.setResponse(any.nextInt(12) == 0 ? null : answer(st, BODIES[any.nextInt(BODIES.length)]));
                    }
                    case 3 -> g.setOriginal(g.origRequest(), any.nextInt(8) == 0 ? null : answer(200, BODIES[any.nextInt(BODIES.length)]));
                    case 4 -> g.setSeenBy(any.nextBoolean() ? List.of("A") : List.of("A", "B"));
                    default -> {
                        if (any.nextBoolean()) {
                            e.expectedAccess().put(new ExpectedAccess.Rule("Khu " + any.nextInt(3), Set.of(any.nextBoolean() ? "A" : "C"), ""));
                        } else {
                            e.expectedAccess().remove("Khu " + any.nextInt(3));
                        }
                    }
                }
                Map<String, String> now = said(AccessMatrix.build(e, gs, memory));
                assertEquals(said(AccessMatrix.build(e, gs)), now, "step " + step);
                differs += now.equals(before) ? 0 : 1;
                before = now;
                if (step % 250 == 0) {
                    System.gc();
                }
            }
            assertTrue(differs > 500, "the changes were real ones: " + differs);
        } finally {
            e.close();
        }
    }
}
