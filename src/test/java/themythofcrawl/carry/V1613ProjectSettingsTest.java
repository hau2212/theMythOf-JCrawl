package themythofcrawl.carry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.carry.SharedSettings.Difference;
import themythofcrawl.carry.SharedSettings.Part;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.Config;
import themythofcrawl.core.Json;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RuleMode;
import themythofcrawl.rolereq.RoleRules;
import themythofcrawl.store.Machine;

/** V_16.13 (P4): settings that follow the project, what never goes along, and who decides. */
class V1613ProjectSettingsTest {
    static final Set<Part> ALL = EnumSet.allOf(Part.class);
    static final String TOKEN = "TokenGia0123456789abcdefTokenGia0123456789";

    /** One computer: its own Burp settings and an engine on them. */
    static final class Pc implements AutoCloseable {
        final Prefs prefs;
        final Machine me;
        final Engine e;

        Pc(String id, String name) {
            this(Prefs.memory(), new Machine(id, name));
        }

        Pc(Prefs prefs, Machine me) {
            this.prefs = prefs;
            this.me = me;
            e = new Engine(new V1613KeepOkTest.Site(), prefs, RoleRules.INSTANCE);
        }

        SharedSettings now(boolean tokens) {
            return SharedSettings.of(e, prefs, me, tokens);
        }

        Role role(String name) {
            return e.roles().all().stream().filter(r -> r.name().equals(name)).findFirst().orElse(null);
        }

        @Override
        public void close() {
            e.close();
        }
    }

    static HeaderRule rule(String name, String value) {
        return new HeaderRule(name, value, RuleMode.REPLACE);
    }

    /** The company PC, everything set up. */
    static Pc pc() {
        Pc p = new Pc("aaaaaaaaaaaa", "PC công ty");
        p.e.roles().setAll(List.of(
                new Role("01_Admin", true, List.of(rule("Authorization", "Bearer " + TOKEN + "1"), rule("X-Tenant", "5"))),
                new Role("02_Staff", true, List.of(new HeaderRule("sid", TOKEN + "2", RuleMode.COOKIE_SET))),
                new Role("03_Off", false, List.of(rule("X-Api-Key", TOKEN + "3"))),
                new Role("10_Guest", true, List.of(new HeaderRule("Authorization", "", RuleMode.REMOVE)))));
        p.e.saveRoles();
        p.e.saveOriginalProfile(new Role("x", true, List.of(rule("X-Custom", TOKEN + "4"), rule("Accept-Language", "vi"))));
        Config c = p.e.config().copy();
        c.apiRegex = "/service/";
        c.dedupPerBranch = true;
        c.sendProfile = Config.SendProfile.CUSTOM;
        c.sendDelayMs = 1234;
        c.gateHosts = "api.example.test";
        c.actionMode = ActionEngine.ActionMode.LOCK_2XX;
        c.copyFormat = "{path} = {stt}";
        c.autoSend = true;
        c.captureEnabled = true;
        p.e.applyConfig(c);
        p.e.nodeTypes().loadJson(Json.write(Map.of("types", List.of(Map.of("id", "bao_cao", "label", "Báo cáo", "icon", "folder")))));
        p.e.saveNodeTypes();
        p.e.tagCatalog().loadJson(Json.write(Map.of("tags", List.of(Map.of("id", "KHACH", "label", "Khách hỏi")))));
        p.e.saveTagCatalog();
        p.e.placeholders().loadJson(Json.write(Map.of("version", 3, "placeholders", List.of(Map.of("name", "ma_don", "kind", "ANY", "description", "Mã đơn")))));
        p.e.savePlaceholders();
        p.prefs.set(SharedSettings.PREF_NAME_STYLES, Json.write(List.of(Map.of("id", "rieng", "label", "Kiểu riêng", "separator", " / "))));
        p.prefs.set(SharedSettings.PREF_NAME_STYLE, "rieng");
        // what must never leave this computer
        p.prefs.set("tmoc.tracking.token", "BiMatServer-" + TOKEN);
        p.prefs.set("tmoc.elastic.secret", "BiMatElastic-" + TOKEN);
        p.prefs.set("tmoc.collab.gsheets_url.v1", "https://sheet.example.test/bi-mat");
        return p;
    }

    static List<String> texts(Path dir) throws Exception {
        try (Stream<Path> s = Files.walk(dir)) {
            List<String> l = new java.util.ArrayList<>();
            for (Path p : s.filter(Files::isRegularFile).toList()) {
                l.add(new String(Files.readAllBytes(p), StandardCharsets.UTF_8));
            }
            return l;
        }
    }

    @Test
    void theFileNeverHoldsASecret(@TempDir Path tmp) throws Exception {
        try (Pc p = pc()) {
            assertTrue(SharedSettings.save(tmp, p.now(true), p.me, p.prefs), "also when the caller read the tokens");
            for (String s : texts(tmp)) {
                assertFalse(s.contains("TokenGia"), s);
                assertFalse(s.contains("BiMat") || s.contains("bi-mat"), s);
            }
            String with = new String(p.now(true).bytes(), StandardCharsets.UTF_8);
            assertTrue(with.contains(TOKEN + "1") && with.contains(TOKEN + "2"), "asked for: they go along");
            assertFalse(with.contains("BiMat") || with.contains("bi-mat"), "these never");
        }
    }

    @Test
    void everythingArrivesOnTheOtherComputer(@TempDir Path tmp) {
        try (Pc p = pc(); Pc l = new Pc("bbbbbbbbbbbb", "Laptop")) {
            l.e.roles().setAll(List.of(new Role("99_Rieng", true, List.of(rule("X-A", "1")))));
            l.e.saveRoles();
            SharedSettings.save(tmp, p.now(false), p.me, p.prefs);
            List<Difference> open = SharedSettings.open(tmp, l.now(false), l.me, l.prefs);
            assertEquals(ALL, EnumSet.copyOf(open.stream().map(Difference::part).toList()));

            SharedSettings.Applied done = SharedSettings.apply(SharedSettings.read(tmp.resolve(SharedSettings.FILE)), ALL, l.e, l.prefs, null);
            assertEquals(List.of("01_Admin", "02_Staff"), done.login(), "03_Off was off anyway, 10_Guest needs none");
            assertEquals(List.of("01_Admin", "02_Staff", "03_Off", "10_Guest", "99_Rieng"), l.e.roles().all().stream().map(Role::name).toList());
            assertFalse(l.role("01_Admin").enabled(), "never sent without its token: the answer would look like a missing right");
            assertFalse(l.role("02_Staff").enabled());
            assertTrue(l.role("10_Guest").enabled());
            assertFalse(l.role("99_Rieng").enabled(), "kept, not sent");
            assertEquals("5", l.role("01_Admin").rules().get(1).value());
            assertEquals(List.of(rule("Accept-Language", "vi")), l.e.originalProfile().rules(), "a login without its value is not written into captured APIs");

            Config c = l.e.config();
            assertEquals("/service/", c.apiRegex);
            assertTrue(c.dedupPerBranch);
            assertEquals(1234, c.sendDelayMs);
            assertEquals("api.example.test", c.gateHosts);
            assertEquals(ActionEngine.ActionMode.LOCK_2XX, c.actionMode);
            assertEquals("{path} = {stt}", c.copyFormat);
            assertFalse(c.autoSend, "sending is never switched on by a file");
            assertFalse(c.captureEnabled, "capturing neither");
            assertTrue(l.e.nodeTypes().toJson().contains("bao_cao"));
            assertTrue(l.e.tagCatalog().toJson().contains("Khách hỏi"));
            assertTrue(l.e.placeholders().toJson().contains("ma_don"));
            assertEquals("rieng", l.prefs.get(SharedSettings.PREF_NAME_STYLE));
            assertTrue(l.prefs.get(SharedSettings.PREF_NAME_STYLES).contains("Kiểu riêng"));

            // the same after Burp was started again on the laptop
            try (Pc again = new Pc(l.prefs, l.me)) {
                assertEquals("/service/", again.e.config().apiRegex);
                assertEquals(5, again.e.roles().count());
                assertTrue(again.e.tagCatalog().toJson().contains("Khách hỏi"));
            }
        }
    }

    @Test
    void aTokenTypedOnThisComputerIsKept() {
        try (Pc p = pc(); Pc l = new Pc("bbbbbbbbbbbb", "Laptop")) {
            l.e.roles().setAll(List.of(new Role("01_Admin", true, List.of(rule("authorization", "Bearer cua-laptop-000000")))));
            SharedSettings.Applied done = SharedSettings.apply(p.now(false), Set.of(Part.ROLES), l.e, l.prefs, null);
            assertEquals(List.of("02_Staff"), done.login());
            assertTrue(l.role("01_Admin").enabled());
            assertEquals("Bearer cua-laptop-000000", l.role("01_Admin").rules().get(0).value());

            SharedSettings.apply(p.now(true), Set.of(Part.ROLES), l.e, l.prefs, null);
            assertEquals("Bearer " + TOKEN + "1", l.role("01_Admin").rules().get(0).value(), "brought along on purpose");
        }
    }

    @Test
    void askedOnceAndOnlyAboutAnotherComputer(@TempDir Path tmp) {
        try (Pc p = pc(); Pc l = new Pc("bbbbbbbbbbbb", "Laptop")) {
            SharedSettings.save(tmp, p.now(false), p.me, p.prefs);
            assertEquals(List.of(), SharedSettings.open(tmp, p.now(false), p.me, p.prefs));

            // the laptop has not decided: its own settings do not go over those of the PC
            SharedSettings.save(tmp, l.now(false), l.me, l.prefs);
            assertEquals("aaaaaaaaaaaa", SharedSettings.read(tmp.resolve(SharedSettings.FILE)).get(Part.FILTERS).machineId());

            // "Giữ của máy này" for the filters
            for (Difference d : SharedSettings.open(tmp, l.now(false), l.me, l.prefs)) {
                if (d.part() == Part.FILTERS) {
                    SharedSettings.decide(l.prefs, tmp, d);
                }
            }
            SharedSettings.save(tmp, l.now(false), l.me, l.prefs);
            SharedSettings f = SharedSettings.read(tmp.resolve(SharedSettings.FILE));
            assertEquals("bbbbbbbbbbbb", f.get(Part.FILTERS).machineId());
            assertEquals("aaaaaaaaaaaa", f.get(Part.ROLES).machineId(), "still open");
            assertFalse(SharedSettings.open(tmp, l.now(false), l.me, l.prefs).stream().anyMatch(d -> d.part() == Part.FILTERS));

            // and the PC, which opens this folder again, is asked about the filters only
            assertEquals(List.of(Part.FILTERS), SharedSettings.open(tmp, p.now(false), p.me, p.prefs).stream().map(Difference::part).toList());
        }
    }

    @Test
    void theOwnFileFollowsWithoutAsking(@TempDir Path tmp) {
        try (Pc p = pc()) {
            SharedSettings.save(tmp, p.now(false), p.me, p.prefs);
            assertFalse(SharedSettings.save(tmp, p.now(false), p.me, p.prefs), "nothing changed, nothing written");
            Config c = p.e.config().copy();
            c.staticExt = "png";
            p.e.applyConfig(c);
            assertTrue(SharedSettings.save(tmp, p.now(false), p.me, p.prefs));
            assertEquals("png", SharedSettings.read(tmp.resolve(SharedSettings.FILE)).get(Part.FILTERS).data().get("static_ext"));
        }
    }

    @Test
    void aFileThatCannotBeReadIsLeftAlone(@TempDir Path tmp) throws Exception {
        try (Pc p = pc()) {
            Path f = tmp.resolve(SharedSettings.FILE);
            Files.writeString(f, "{\"version\":1,\"par");
            assertNull(SharedSettings.read(f));
            assertEquals(List.of(), SharedSettings.open(tmp, p.now(false), p.me, p.prefs));
            assertFalse(SharedSettings.save(tmp, p.now(false), p.me, p.prefs));
            assertEquals("{\"version\":1,\"par", Files.readString(f));
        }
    }

    @Test
    void theTableSaysWhatDiffersInPlainWords() {
        try (Pc p = pc(); Pc l = new Pc("bbbbbbbbbbbb", "Laptop")) {
            l.e.roles().setAll(List.of(new Role("01_Admin", true, List.of(rule("Authorization", "Bearer " + TOKEN + "9")))));
            Difference r = SharedSettings.compare(p.now(false), l.now(false)).stream().filter(d -> d.part() == Part.ROLES).findFirst().orElseThrow();
            SharedSettings.Line admin = r.lines().stream().filter(x -> x.what().equals("01_Admin")).findFirst().orElseThrow();
            assertEquals("Thay Authorization, Thay X-Tenant = 5", admin.there());
            assertEquals("Thay Authorization", admin.here());
            assertEquals("", r.lines().stream().filter(x -> x.what().equals("02_Staff")).findFirst().orElseThrow().here());
            for (Difference d : SharedSettings.compare(p.now(true), l.now(true))) {
                for (SharedSettings.Line x : d.lines()) {
                    assertFalse((x.what() + x.there() + x.here()).contains("TokenGia"), "never shown: " + x);
                    assertFalse((x.there() + x.here()).indexOf(0) >= 0, x.toString());
                    assertFalse(x.there().equals(x.here()), x.toString());
                }
            }
            // only the token differs
            l.e.roles().setAll(p.e.roles().all().stream().map(q -> q.name().equals("01_Admin") ? q.withRules(List.of(rule("Authorization", "Bearer khac-khac-khac"), rule("X-Tenant", "5"))) : q).toList());
            l.e.saveOriginalProfile(p.e.originalProfile());
            assertFalse(SharedSettings.compare(p.now(false), l.now(false)).stream().anyMatch(d -> d.part() == Part.ROLES), "a token is no difference when it does not go along");
            assertEquals(1, SharedSettings.compare(p.now(true), l.now(true)).stream().filter(d -> d.part() == Part.ROLES).findFirst().orElseThrow().lines().size());
        }
    }

    @Test
    void ruleOfOneApiFollowsItsNumber() {
        try (Pc p = pc(); Pc l = new Pc("bbbbbbbbbbbb", "Laptop")) {
            String pol = "[{\"id\":\"a\",\"name\":\"Chặn A\",\"enabled\":true,\"scope_type\":\"API_EXACT\",\"path_pattern\":\"/a\",\"target_api_gid\":231},"
                    + "{\"id\":\"b\",\"name\":\"Chặn B\",\"enabled\":true,\"scope_type\":\"API_EXACT\",\"path_pattern\":\"/b\",\"target_api_gid\":7}]";
            l.e.actionPolicyLedger().loadJson(pol);
            p.e.actionPolicyLedger().loadJson("[{\"id\":\"c\",\"name\":\"Có sẵn\",\"enabled\":true}]");
            SharedSettings.apply(l.now(false), Set.of(Part.BLOCKING), p.e, p.prefs, Map.of(231, 245));
            Map<String, Integer> to = new java.util.TreeMap<>();
            p.e.actionPolicyLedger().all().forEach(x -> to.put(x.name(), x.targetApiGid() == null ? -1 : x.targetApiGid()));
            assertEquals(Map.of("Chặn A", 245, "Chặn B", -1, "Có sẵn", -1), to);
        }
    }

    @Test
    void theChildGivesBackOnlyWhatItChanged(@TempDir Path tmp) {
        try (Pc p = pc(); Pc l = new Pc("bbbbbbbbbbbb", "Laptop")) {
            SharedSettings.agreed(tmp, p.now(false));
            assertNull(SharedSettings.changedSince(tmp, l.now(false), ALL), "not decided yet: the laptop's own settings are no work");
            SharedSettings.apply(p.now(false), ALL, l.e, l.prefs, null);
            SharedSettings.agreed(tmp, l.now(false));        // decided
            assertNull(SharedSettings.changedSince(tmp, l.now(false), Set.of()));
            l.e.roles().setAll(l.e.roles().all().stream().map(r -> r.name().equals("01_Admin") ? new Role("01_Admin", true,
                    List.of(rule("Authorization", "Bearer moi-o-nha-000000"), rule("X-Tenant", "5"))) : r).toList());
            assertNull(SharedSettings.changedSince(tmp, l.now(false), Set.of()), "a login typed in is no change");
            assertNull(SharedSettings.changedSince(tmp, l.now(true), Set.of()));

            Config c = l.e.config().copy();
            c.gateExclude = "cdn.example.test";
            l.e.applyConfig(c);
            assertEquals(Set.of(Part.BLOCKING), SharedSettings.from(SharedSettings.changedSince(tmp, l.now(false), Set.of())).parts());
        }
    }
}
