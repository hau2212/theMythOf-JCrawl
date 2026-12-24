package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Compare.Group;
import themythofcrawl.app.Compare.Remote;
import themythofcrawl.app.Compare.View;
import themythofcrawl.app.Compare.Want;
import themythofcrawl.core.Config;
import themythofcrawl.core.Decisions;
import themythofcrawl.core.Decisions.Look;
import themythofcrawl.core.SiteTraffic;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;

/** V_16.16: every API of the three places is in exactly one group, and what cannot be told is a question. */
class V1616CompareGroupsTest extends CompareBase {
    // ------------------------------------------------------------------ the seven ways
    @Test
    void theUsersExample() {
        open();
        for (String a : List.of("don-hang", "gio-hang", "khach", "kho", "bao-cao", "gia", "uu-dai", "van-chuyen", "tra-hang", "danh-gia")) {
            past(1, "GET", "/api/" + a, 200, "[]");
        }
        for (String a : List.of("nhan-vien", "ca-lam", "luong", "phep", "thuong")) {
            browse(2, "GET", "/api/" + a, 200, "[]");
        }
        for (String a : List.of("tin", "thong-bao", "cau-hinh", "ngon-ngu", "phien-ban")) {
            onServer("GET", "/api/" + a);
        }
        for (String a : List.of("dang-nhap", "dang-xuat", "toi")) {
            browse(3, "POST", "/api/" + a, 200, "{\"ok\":1}");
            onServer("POST", "/api/" + a);
        }
        View v = look();
        assertEquals("HISTORY 10, PUSH 5, SERVER 5, UNSURE 0, SAME 3, LATER 0, IGNORED 0", counts(v));
        assertEquals(23, v.apis());
        assertEquals(20, v.todo());
        assertEquals(8, v.lines());

        // the round is not known: nothing is said to be missing there
        View n = look(null);
        assertEquals("HISTORY 10, PUSH 0, SERVER 0, UNSURE 0, SAME 8, LATER 0, IGNORED 0", counts(n));
        assertFalse(n.server());
    }

    @Test
    void threePlacesMakeSevenKinds() {
        open();
        browse(1, "GET", "/api/ca-ba", 200, "[]");
        onServer("GET", "/api/ca-ba");
        past(1, "GET", "/api/chi-history", 200, "[]");
        past(1, "GET", "/api/history-va-server", 200, "[]");
        onServer("GET", "/api/history-va-server");
        onServer("GET", "/api/chi-server");
        browse(1, "GET", "/api/history-va-jcrawl", 200, "[]");
        // captured, and the row is gone from the history: with and without the round
        e.process(new Engine.Message(S, ask("GET", HOST, "/api/chi-jcrawl"), HistorySite.answer(200, "[]"), null), "Proxy", true, e.activeBranch().id());
        e.process(new Engine.Message(S, ask("GET", HOST, "/api/jcrawl-va-server"), HistorySite.answer(200, "[]"), null), "Proxy", true, e.activeBranch().id());
        onServer("GET", "/api/jcrawl-va-server");
        View v = look();
        assertEquals(List.of("GET /api/chi-history"), says(v, Group.HISTORY));
        assertEquals(List.of("GET /api/chi-jcrawl", "GET /api/history-va-jcrawl"), says(v, Group.PUSH));
        assertEquals(List.of("GET /api/chi-server", "GET /api/history-va-server"), says(v, Group.SERVER));
        assertEquals(List.of("GET /api/ca-ba", "GET /api/jcrawl-va-server"), says(v, Group.SAME));
        Entry both = v.groups().get(Group.SERVER).get(1), only = v.groups().get(Group.SERVER).get(0);
        assertEquals(1, both.times());
        assertNotNull(both.best());
        assertEquals(0, only.times());
        assertEquals(null, only.best());
        assertEquals("/api/chi-server", only.path());
    }

    @Test
    void valuesOfOneApiAreOneLineInAllThreePlaces() {
        open();
        String user = "{\"id\":%s,\"ten\":\"An\",\"mail\":\"a@x.test\",\"vai\":\"nv\"}";
        browse(1, "GET", "/api/users/101", 200, user.formatted("101"));
        past(2, "GET", "/api/users/102", 200, user.formatted("102"));
        past(3, "GET", "/api/users/103", 200, user.formatted("103"));
        onServer("GET", "/api/users/7");
        past(4, "DELETE", "/api/users/102", 204, "");
        past(5, "DELETE", "/api/users/103", 204, "");
        onServer("DELETE", "/api/users/55");
        past(6, "GET", "/api/orders/1", 200, user.formatted("1"));
        past(6, "GET", "/api/orders/2", 200, user.formatted("2"));
        View v = look();
        assertEquals("HISTORY 1, PUSH 0, SERVER 1, UNSURE 0, SAME 1, LATER 0, IGNORED 0", counts(v));
        assertEquals(3, v.groups().get(Group.SAME).get(0).times());
        assertEquals(2, v.groups().get(Group.HISTORY).get(0).times());
        assertEquals(2, v.groups().get(Group.SERVER).get(0).times());
        assertEquals(List.of("Cùng đường dẫn với GET"), v.groups().get(Group.SERVER).get(0).notes(), v.groups().toString());
    }

    @Test
    void whatCannotBeToldIsAQuestionAndNeverMissing() {
        open();
        String one = "{\"id\":\"%s\",\"ten\":\"An\",\"mail\":\"a@x.test\",\"vai\":\"nv\"}";
        // codes, each answering in the same way: a function of its own each, or one variable
        for (String a : List.of("HN01", "SG02", "DN03", "HP04", "CT05")) {
            past(2, "GET", "/api/kho/" + a + "/ton", 200, one.formatted("x"));
        }
        past(2, "GET", "/api/khac", 200, "[]");
        View v = look();
        assertEquals(List.of("GET /api/khac"), says(v, Group.HISTORY));
        assertEquals(1, v.count(Group.UNSURE), counts(v));
        Entry q = v.groups().get(Group.UNSURE).get(0);
        assertEquals(Set.of("HN01", "SG02", "DN03", "HP04", "CT05"), q.ask().values());
        assertEquals(5, q.members().size());
        assertEquals(5, q.times());
        assertEquals(6, v.apis());
        assertEquals(2, v.todo());

        // refused: five APIs, and the question does not come back
        new Marking(e).refuse(q.ask());
        View n = look();
        assertEquals("HISTORY 6, PUSH 0, SERVER 0, UNSURE 0, SAME 0, LATER 0, IGNORED 0", counts(n));
    }

    /** Too weak to hold them back: every one is shown as missing, with a word about it. */
    @Test
    void wordsThatAnswerAlikeAreSeparateWithANote() {
        open();
        for (String a : List.of("vang", "bac", "dong", "thuong")) {
            past(2, "GET", "/api/hang/" + a + "/uu-dai", 200, "{\"id\":\"x\",\"ten\":\"An\",\"mail\":\"a@x.test\"}");
        }
        View v = look();
        assertEquals("HISTORY 4, PUSH 0, SERVER 0, UNSURE 0, SAME 0, LATER 0, IGNORED 0", counts(v));
        assertTrue(v.groups().get(Group.HISTORY).stream().allMatch(x -> x.notes().equals(List.of("Có thể là một API với 3 đường dẫn khác"))), v.groups().toString());
    }

    @Test
    void aQuestionTakenAsOneApi() {
        open();
        String one = "{\"id\":\"%s\",\"ten\":\"An\",\"mail\":\"a@x.test\",\"vai\":\"nv\"}";
        browse(1, "GET", "/api/kho/HN01/ton", 200, one.formatted("x"));
        onServer("GET", "/api/kho/HN01/ton");
        for (String a : List.of("SG02", "DN03", "HP04", "CT05")) {
            past(2, "GET", "/api/kho/" + a + "/ton", 200, one.formatted("x"));
        }
        View v = look();
        assertEquals("HISTORY 0, PUSH 0, SERVER 0, UNSURE 1, SAME 1, LATER 0, IGNORED 0", counts(v), "dòng đã khớp không bị kéo ra");
        new Marking(e).accept(v.groups().get(Group.UNSURE).get(0).ask(), "kho");
        View n = look();
        assertEquals("HISTORY 0, PUSH 0, SERVER 0, UNSURE 0, SAME 1, LATER 0, IGNORED 0", counts(n));
        assertEquals(5, n.groups().get(Group.SAME).get(0).times());
        assertEquals("/api/kho/{kho}/ton", n.groups().get(Group.SAME).get(0).template());
    }

    /** One question for the place, not one per method, and what already matches is named with it: "chưa có" would be a lie. */
    @Test
    void oneQuestionForEveryMethodAndForm() {
        open();
        String one = "{\"id\":\"%s\",\"ten\":\"An\",\"mail\":\"a@x.test\",\"vai\":\"nv\"}";
        browse(1, "GET", "/api/kho/HN01/ton", 200, one.formatted("x"));
        onServer("GET", "/api/kho/HN01/ton");
        for (String a : List.of("SG02", "DN03", "HP04", "CT05")) {
            past(2, "GET", "/api/kho/" + a + "/ton", 200, one.formatted("x"));
        }
        past(2, "PUT", "/api/kho/SG02/ton", 200, "{\"ok\":true}");
        past(2, "DELETE", "/api/kho/DN03/khoa", 200, "{\"ok\":true}");
        View v = look();
        assertEquals(1, v.count(Group.UNSURE), counts(v));
        Entry q = v.groups().get(Group.UNSURE).get(0);
        assertEquals(6, q.members().size(), "bốn GET, một PUT, một DELETE");
        assertEquals(7, q.around().size(), "và dòng đã khớp ở cùng chỗ");
        assertEquals(List.of("DELETE", "GET", "PUT"), q.methods().stream().sorted().toList());
        assertEquals("", q.method(), "không nói một method khi hỏi cho ba");
        assertEquals("/api/kho/{?}/...", q.template());
        assertEquals(Set.of("GET /api/kho/{?}/ton", "PUT /api/kho/{?}/ton", "DELETE /api/kho/{?}/khoa"), Set.copyOf(q.forms()));
        assertEquals("HISTORY 0, PUSH 0, SERVER 0, UNSURE 1, SAME 1, LATER 0, IGNORED 0", counts(v));
        assertEquals(Set.of("HN01", "SG02", "DN03", "HP04", "CT05"), Set.copyOf(Compare.values(q).stream().map(Compare.Seen::value).toList()));

        new Marking(e).accept(q.ask(), "kho");
        View n = look();
        assertEquals("HISTORY 2, PUSH 0, SERVER 0, UNSURE 0, SAME 1, LATER 0, IGNORED 0", counts(n), "PUT và DELETE là API còn thiếu");
    }

    /** An API of an earlier look is found again when a new line of the round or an answer gave its path other variables. */
    @Test
    void whereAnApiIsNow() {
        open();
        browse(1, "GET", "/api/kho/HN01", 200, "{\"id\":\"a\"}");
        View v = look();
        Entry x = v.groups().get(Group.PUSH).isEmpty() ? v.groups().values().stream().flatMap(List::stream).findFirst().orElseThrow() : v.groups().get(Group.PUSH).get(0);
        String was = x.key();
        onServer("GET", "/api/kho/HN01");
        e.sameApi().edit(l -> List.of(new themythofcrawl.core.ApiMatch.Rule("*", "/api/kho", "kho", List.of("", ""), Set.of("HN01", "SG02"), Set.of(), Set.of("$"), false)), "thử");
        View n = look();
        assertNull(n.find(was), "tên khác rồi");
        assertEquals("/api/kho/{kho}", n.now(x).template());
        assertEquals(Group.SAME, n.now(x).group());
        assertNull(look(List.of()).now(new Entry("không có", S, "/api/khac")));
    }

    @Test
    void operationsBehindOneAddress() {
        open();
        String q = "{\"operationName\":\"%s\",\"query\":\"query %s { a }\"}";
        for (String op : List.of("Gio", "Don", "Kho")) {
            site.add(T, HOST, HistorySite.ask("POST", HOST, "/graphql", Map.of(), q.formatted(op, op)), HistorySite.answer(200, "{\"data\":{}}"));
        }
        View v = look();
        assertEquals(3, v.count(Group.HISTORY), counts(v));
        onServer("POST", "/graphql");
        View n = look(new ArrayList<>(server));
        assertEquals("HISTORY 0, PUSH 0, SERVER 3, UNSURE 0, SAME 0, LATER 0, IGNORED 0", counts(n));
        assertTrue(n.groups().get(Group.SERVER).stream().allMatch(x -> x.notes().contains("Server không ghi thao tác nào của đường dẫn này")));
    }

    // ------------------------------------------------------------------ http, ports, versions, letters
    @Test
    void httpAndHttpsAreOneWhenThereIsOneOfEach() {
        open();
        Service plain = new Service(HOST, 80, false), other = new Service(HOST, 8443, true);
        browse(1, "GET", "/api/a", 200, "[]");
        site.add(T, plain, ask("GET", HOST, "/api/a"), HistorySite.answer(301, ""), false, false);
        site.add(T, other, ask("GET", HOST, "/api/a"), HistorySite.answer(200, "[]"), false, false);
        onServer(plain, "GET", "/api/a", "");
        site.add(T, plain, ask("GET", HOST, "/api/b"), HistorySite.answer(200, "[]"), false, false);
        site.add(T, S, ask("GET", HOST, "/api/b"), HistorySite.answer(200, "[]"), false, false);
        View v = look();
        assertEquals("HISTORY 2, PUSH 0, SERVER 0, UNSURE 0, SAME 1, LATER 0, IGNORED 0", counts(v));
        Entry a = v.groups().get(Group.SAME).get(0);
        assertEquals(2, a.times());
        assertTrue(a.notes().contains("Gọi cả bằng http và https"));
        assertEquals("shop.test:8443", v.groups().get(Group.HISTORY).stream().filter(x -> x.path().equals("/api/a")).findFirst().orElseThrow().host());
        assertEquals(Set.of("shop.test", "shop.test:8443"), v.hosts());
    }

    @Test
    void versionAndLettersStayApartWithANote() {
        open();
        browse(1, "GET", "/api/v1/kho", 200, "[]");
        past(2, "GET", "/api/v2/kho", 200, "[]");
        past(2, "GET", "/api/v1/Kho", 200, "[]");
        past(2, "POST", "/api/v1/kho", 200, "{\"id\":1}");
        View v = look();
        Map<String, List<String>> notes = new HashMap<>();
        v.groups().get(Group.HISTORY).forEach(x -> notes.put(x.method() + " " + x.path(), x.notes()));
        assertEquals(Map.of("GET /api/v2/kho", List.of("Khác phiên bản"), "GET /api/v1/Kho", List.of("Chỉ khác chữ hoa, chữ thường"),
                "POST /api/v1/kho", List.of("Cùng đường dẫn với GET")), notes);
    }

    // ------------------------------------------------------------------ hosts, scope, filters
    @Test
    void tenOfAHundredHosts() {
        open();
        for (int i = 0; i < 100; i++) {
            past(1, "h" + i + ".example.test", "GET", "/api/a" + i, 200, "[]");
        }
        browse(1, new Service("h1.example.test", 443, true), "GET", "/api/nhan", 200, "[]");
        browse(1, new Service("h50.example.test", 443, true), "GET", "/api/nhan", 200, "[]");
        onServer(new Service("h2.example.test", 443, true), "GET", "/api/x", "");
        onServer(new Service("h60.example.test", 443, true), "GET", "/api/x", "");
        site.scope = u -> u.startsWith("https://h7.");
        View first = look();
        assertFalse(first.chosen());
        assertEquals(Set.of("h1.example.test", "h50.example.test", "h2.example.test", "h60.example.test", "h7.example.test"), first.hosts());
        assertEquals(100, first.known());
        List<Compare.Host> all = c.hosts(server);
        assertEquals("h7.example.test", all.get(0).name(), "trong scope lên đầu");
        assertEquals(List.of("h1.example.test", "h50.example.test"), all.subList(1, 3).stream().map(Compare.Host::name).toList());

        List<String> ten = all.stream().map(Compare.Host::name).filter(n -> n.matches("h\\d\\..*")).toList();
        assertEquals(10, ten.size());
        e.decisions().choose(ten, all.stream().map(Compare.Host::name).toList(), Look.FIRST);
        View v = look();
        assertEquals("HISTORY 10, PUSH 1, SERVER 1, UNSURE 0, SAME 0, LATER 0, IGNORED 0", counts(v));
        assertEquals(List.of(), v.fresh());
        past(9, "moi.example.test", "GET", "/api/a", 200, "[]");
        View n = look();
        assertEquals(List.of("moi.example.test"), n.fresh(), "báo, không tự thêm");
        assertEquals(12, n.apis());
        assertEquals(new TreeSet<>(ten), new TreeSet<>(n.hosts()));
    }

    @Test
    void scopeIsAboutDirectoriesToo() {
        open();
        past(1, "GET", "/api/a", 200, "[]");
        past(1, "GET", "/noi-bo/b", 200, "[]");
        browse(1, "GET", "/noi-bo/c", 200, "[]");
        site.scope = u -> u.startsWith("https://shop.test/api/");
        e.decisions().look(new Look(true, false, false, true, Decisions.Since.ALL, false));
        e.decisions().choose(List.of(), List.of(HOST), new Look(true, false, false, true, Decisions.Since.ALL, false));
        View v = look();
        assertEquals("HISTORY 1, PUSH 0, SERVER 0, UNSURE 0, SAME 0, LATER 0, IGNORED 0", counts(v));
    }

    @Test
    void filesAndPreflightsDoNotCountUnlessTheRoundHasThem() {
        open();
        past(1, "GET", "/img/a.png", 200, "x");
        past(1, "GET", "/js/app.js", 200, "x");
        past(1, "GET", "/font/a.woff2", 200, "x");
        past(1, "OPTIONS", "/api/a", 204, "");
        past(1, "GET", "/api/a", 200, "[]");
        past(1, "GET", "/api/cham", 0, "");
        onServer("GET", "/js/app.js");
        View v = look();
        assertEquals(List.of("GET /api/a", "GET /api/cham"), says(v, Group.HISTORY));
        assertEquals(List.of("GET /js/app.js"), says(v, Group.SERVER));
        assertEquals(1, v.groups().get(Group.SERVER).get(0).times());
        e.decisions().look(new Look(false, true, true, false, Decisions.Since.ALL, false));
        View n = look();
        assertEquals(4, n.count(Group.HISTORY), says(n, Group.HISTORY).toString());
        assertEquals(5, n.apis());
    }

    @Test
    void onlyWhatIsNewer() {
        open();
        int a = past(-60 * 48, "GET", "/api/cu", 200, "[]");
        past(1, "GET", "/api/moi", 200, "[]");
        e.decisions().look(new Look(false, false, false, true, Decisions.Since.LAST, false));
        assertEquals(2, look().count(Group.HISTORY), "chưa đọc lần nào: tất cả");
        e.decisions().read(T);
        e.decisions().read(T + 1);
        assertEquals(List.of("GET /api/moi"), says(look(), Group.HISTORY));
        e.decisions().look(Look.FIRST);
        // rows that came after the last look are announced, they do not jump into the list
        h.await();
        View v = c.look(new Want(server, Want.NOTHING, a));
        assertEquals(List.of("GET /api/cu"), says(v, Group.HISTORY));
        assertEquals(1, v.later());
        assertEquals(a + 1, v.seen());
    }

    @Test
    void theExcelListSaysWhereItGoes() {
        open();
        e.setTargets(new TargetList(List.of(new TargetEntry(1, List.of("GET"), "/api/kho/{ma}", "Kho > Xem", 7)), "l.xlsx", "S", null));
        Config k = e.config().copy();
        k.targetUsePosition = true;
        e.applyConfig(k);
        past(1, "GET", "/api/kho/A-1", 200, "{\"id\":1}");
        past(1, "GET", "/api/kho/A-2", 200, "{\"id\":1}");
        past(1, "GET", "/api/khac", 200, "[]");
        View v = look();
        assertEquals(2, v.count(Group.HISTORY), says(v, Group.HISTORY).toString());
        Entry x = v.groups().get(Group.HISTORY).stream().filter(y -> y.listed() != null).findFirst().orElseThrow();
        assertEquals(2, x.times());
        assertEquals("Kho > Xem", x.branch());
        assertEquals("Theo dòng 7 của file Excel", x.like());
        e.decisions().look(new Look(false, false, false, true, Decisions.Since.ALL, true));
        assertEquals(1, look().apis());
    }

    @Test
    void theBranchOfTheMostSimilarApi() {
        open();
        int kho = e.findOrCreateBranch("Kho > Nhập", false).id(), don = e.findOrCreateBranch("Đơn hàng", false).id();
        e.moveToBranch(List.of(browse(1, "GET", "/api/v1/kho/phieu", 200, "[]")), kho, themythofcrawl.place.PlacementBook.Action.MOVE, true, "", false);
        e.moveToBranch(List.of(browse(1, "GET", "/api/v1/don/tim", 200, "[]")), don, themythofcrawl.place.PlacementBook.Action.MOVE, true, "", false);
        past(2, "POST", "/api/v1/kho/phieu", 200, "{\"id\":1}");
        past(2, "GET", "/api/v1/kho/ton", 200, "[]");
        past(2, "GET", "/api/v1/don/tim/nhanh", 200, "[]");
        past(2, "GET", "/api/v1/la-hoac", 200, "[]");
        onServer(S, "GET", "/api/v1/la-nua", "Đơn hàng");
        View v = look();
        Map<String, String> to = new HashMap<>();
        v.groups().values().forEach(l -> l.stream().filter(x -> x.line() == null).forEach(x -> to.put(x.method() + " " + x.path(), x.branch())));
        assertEquals(Map.of("POST /api/v1/kho/phieu", "Kho > Nhập", "GET /api/v1/kho/ton", "Kho > Nhập", "GET /api/v1/don/tim/nhanh", "Đơn hàng",
                "GET /api/v1/la-hoac", Compare.NOWHERE, "GET /api/v1/la-nua", "Đơn hàng"), to);
    }

    @Test
    void theCopyThatIsTaken() {
        open();
        for (int i = 0; i < 6; i++) {
            past(i, "PUT", "/api/don", 200, "{\"n\":" + i + "}");
        }
        past(7, "PUT", "/api/don", 400, "{}");
        past(8, "PUT", "/api/don", 403, "{}");
        past(9, "PUT", "/api/don", 0, "");
        Entry x = look().groups().get(Group.HISTORY).get(0);
        assertEquals(9, x.times());
        assertEquals(200, x.best().status());
        assertEquals(6, x.best().id());
        assertEquals(List.of(200, 403, 400, 200, 200), x.copies().stream().map(BurpHistory.Call::status).toList());
        assertEquals(0, x.calls().get(0).status(), "mới nhất trước");
    }

    // ------------------------------------------------------------------ hard: made-up sites, any split over the three places
    @Test
    void whateverTheSplitNothingIsHidden() {
        long from = Long.getLong("gop.tu", 1), times = Long.getLong("gop.luot", 12);
        for (long seed = from; seed < from + times; seed++) {
            HistorySite s = new HistorySite();
            Engine en = V1614LinesTest.engine(s, new MemoryStorage());
            BurpHistory bh = new BurpHistory(en);
            try {
                split(seed, s, en, bh);
            } finally {
                bh.close();
                en.close();
            }
        }
    }

    private static void split(long seed, HistorySite s, Engine en, BurpHistory bh) {
        Random rnd = new Random(seed);
        List<SiteTraffic.Sent> all = SiteTraffic.of(seed);
        Map<String, Set<String>> truth = new HashMap<>();
        all.forEach(x -> truth.computeIfAbsent(x.exact(), k -> new HashSet<>()).add(x.truth()));
        List<Remote> round = new ArrayList<>();
        Set<String> captured = new HashSet<>(), there = new HashSet<>();
        for (SiteTraffic.Sent x : all) {
            int where = rnd.nextInt(10);
            s.add(T, x);
            if (where < 4) {
                ApiGroup g = V1614LinesTest.capture(en, x);
                captured.add(x.truth());
                if (g != null && rnd.nextBoolean()) {
                    round.add(new Remote(round.size(), x.method(), new Service(x.host(), 443, true), x.path(), "", "", "", 200));
                    there.add(x.truth());
                }
            } else if (where == 4) {
                round.add(new Remote(round.size(), x.method(), new Service(x.host(), 443, true), x.path(), "", "", "", 200));
                there.add(x.truth());
            }
        }
        Compare cmp = new Compare(en, bh);
        en.decisions().look(new Look(false, true, true, true, Decisions.Since.ALL, false));
        bh.await();
        cmp.look(new Want(round, Want.NOTHING, Integer.MAX_VALUE));
        bh.again();
        bh.await();
        View v = whole(cmp.look(new Want(round, Want.NOTHING, Integer.MAX_VALUE)));
        Set<String> seen = new HashSet<>();
        for (Entry x : members(v)) {
            Set<String> of = new TreeSet<>();
            for (BurpHistory.Call k : x.calls()) {
                String id = themythofcrawl.core.ApiIndex.exact(k.method(), themythofcrawl.core.ApiIndex.host("https", k.service().host(), 443), k.path(), k.op());
                Set<String> t = truth.get(id);
                assertNotNull(t, "lượt gọi lạ: " + id);
                if (t.size() == 1) {
                    of.addAll(t);
                }
                seen.add(id);
            }
            assertTrue(of.size() < 2, "seed " + seed + ": giấu một API trong " + x + ": " + of);
        }
        assertEquals(truth.keySet(), seen, "seed " + seed + ": mất lượt gọi");
        // an API nobody captured is not said to be there
        for (Group g : List.of(Group.SAME, Group.PUSH)) {
            for (Entry x : v.groups().get(g)) {
                assertFalse(x.lines.isEmpty());
            }
        }
    }
}
