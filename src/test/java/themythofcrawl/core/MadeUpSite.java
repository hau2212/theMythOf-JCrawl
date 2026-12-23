package themythofcrawl.core;

import java.util.*;

/**
 * Random web sites whose true APIs are known. The function names come from their own lists: more than half are NOT in the
 * dictionary of ApiMatch, so the test does not repeat what the algorithm already believes.
 */
final class MadeUpSite {
    static final String[] NOUN = "orders users products invoices tickets shops carts coupons vouchers branches staff devices sensors wallets loans claims contracts courses lessons rooms bookings trips drivers vehicles parcels don-hang san-pham khach-hang hoa-don kho chi-nhanh nhan-vien phieu-thu lich-hen benh-nhan phong-ban du-an cong-viec tai-khoan the-tin-dung giao-dich".split(" ");
    static final String[] FUNC = ("export search count me stats latest import approve-all danh-sach thong-ke xuat-excel tim-kiem "
            + "biggest nearby roster ledger heat hotline quota limits budget kpi leaderboard forecast margin anomalies duplicates orphans expiring overdue unpaid birthdays "
            + "ban-chay sap-het qua-han con-no xep-hang bieu-do han-muc canh-bao trung-lap sinh-nhat phan-ca doanh-thu ton-kho cong-no getAllByOwner findNearest checkDuplicate syncFromErp reindex warmup").split(" ");
    static final String[] SUB = "items comments files logs members payments notes photos reviews addresses chi-tiet lich-su-gia tep-dinh-kem ghi-chu thanh-vien events tasks versions-list audit-trail approvals".split(" ");
    static final String[] ACT = "cancel approve reject lock unlock resend duyet huy khoa freeze thaw escalate nudge claim-back recount".split(" ");
    static final String[] WORDS = ("sach but vo ban ghe tu lanh quat den sofa tham rem chen dia noi chao binh an chi dung giang hoa khanh lan minh nam oanh phuc quang son thao uyen vinh xuan yen alice bob carol dave erin frank grace heidi ivan judy "
            + "do xanh vang tim hong nau trang xam cam laptop phone tablet camera printer router mouse keyboard monitor speaker hanoi hue danang saigon cantho vinhlong dalat nhatrang quynhon pleiku kontum "
            + "alpha beta gamma delta epsilon zeta omega sigma lambda kappa java python golang ruby scala kotlin swift dart perl lua").split(" ");

    final Random r;
    final List<ApiMatchBench.Raw> calls = new ArrayList<>();
    final List<String> truth = new ArrayList<>();
    Set<String> data = Set.of();
    private final Set<String> seen = new TreeSet<>(), menu = new TreeSet<>();
    final boolean blind;
    private int endpoints, shapes;

    private MadeUpSite(long seed, boolean blind) {
        r = new Random(seed);
        this.blind = blind;
    }

    private boolean p(double x) {
        return r.nextDouble() < x;
    }

    private String pick(String[] a) {
        return a[r.nextInt(a.length)];
    }

    private List<String> some(String[] a, int n) {
        List<String> l = new ArrayList<>(new LinkedHashSet<>(Arrays.asList(a)));
        Collections.shuffle(l, r);
        return l.subList(0, Math.min(n, l.size()));
    }

    /** n distinct values of one kind of ID; words may be in the data seen in replies. */
    private List<String> values(String kind, int n) {
        Set<String> out = new LinkedHashSet<>();
        int base = 1000 + r.nextInt(90000);
        while (out.size() < n) {
            out.add(switch (kind) {
                case "small" -> String.valueOf(1 + r.nextInt(60));
                case "number" -> String.valueOf(base + r.nextInt(4000));
                case "uuid" -> new UUID(r.nextLong(), r.nextLong()).toString();
                case "hex" -> String.format("%016x%08x", r.nextLong(), r.nextInt());
                case "date" -> String.format("20%02d-%02d-%02d", 20 + r.nextInt(8), 1 + r.nextInt(12), 1 + r.nextInt(28));
                case "email" -> pick(WORDS) + r.nextInt(90) + "@example.test";
                case "code" -> "DH-" + (base + r.nextInt(4000));
                case "slug" -> pick(WORDS) + "-" + pick(WORDS) + "-" + pick(WORDS);
                case "token" -> token(10);
                default -> pick(WORDS);
            });
        }
        if (Set.of("slug", "word", "code").contains(kind)) {
            out.forEach(v -> {
                if (p(0.6)) {
                    seen.add(v);
                }
            });
        }
        return new ArrayList<>(out);
    }

    private String token(int n) {
        String abc = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz0123456789";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(abc.charAt(r.nextInt(abc.length())));
        }
        return sb.toString();
    }

    /** One true API: a template with {0} {1}, a reply of its own, and calls for random values of the variables. */
    private void endpoint(String method, String host, String tpl, List<List<String>> vars, String shape, int n) {
        String id = "E" + endpoints++ + " " + method + " " + host + tpl;
        for (int i = 0; i < n; i++) {
            String path = tpl;
            for (int k = 0; k < vars.size(); k++) {
                path = path.replace("{" + k + "}", vars.get(k).get(i < vars.get(k).size() ? i : r.nextInt(vars.get(k).size())));
            }
            double x = r.nextDouble();
            String s = x < 0.06 ? "404" : x < 0.10 ? "-" : x < 0.13 && shape.startsWith("list:") ? "empty" : shape;
            if (s.equals(shape) && s.startsWith("m") && p(0.25)) {
                s += p(0.5) ? "-" : "+";
            }
            ApiMatchBench.Raw c = ApiMatchBench.call(method, "//" + host + path + (p(0.2) ? "?page=" + r.nextInt(5) : ""), s, null);
            if (tpl.endsWith("}") && s.startsWith("m") && p(0.6)) {     // the detail of "minh" says "minh"
                c = new ApiMatchBench.Raw(c.src(), c.method(), c.host(), c.path(), c.status(), c.type(),
                        c.body().replace("_f1\":1", "_f1\":\"" + path.substring(path.lastIndexOf('/') + 1) + "\""), c.reqBody(), c.headers());
            }
            calls.add(c);
            truth.add(id);
        }
    }

    private String shape() {
        double x = r.nextDouble();
        return x < 0.72 ? "m" + shapes++ : x < 0.84 ? "ok" : x < 0.92 ? "204" : "list:m" + shapes++;
    }

    static MadeUpSite make(long seed, boolean blind) {
        MadeUpSite t = new MadeUpSite(seed, blind);
        int hosts = 1 + t.r.nextInt(2);
        for (int h = 0; h < hosts; h++) {
            t.site("h" + h + ".example.test");
        }
        // one list that shows many of the values as data, one menu that shows function names
        t.calls.add(new ApiMatchBench.Raw("H", "GET", "h0.example.test", "/lookup/all", 200, "application/json", "{\"data\":[\"" + String.join("\",\"", t.seen) + "\"]}", null, Map.of()));
        t.truth.add("E-lookup GET h0.example.test/lookup/all");
        t.calls.add(new ApiMatchBench.Raw("H", "GET", "h0.example.test", "/menu", 200, "application/json", "{\"data\":{\"permissions\":[\"" + String.join("\",\"", t.menu) + "\"]}}", null, Map.of()));
        t.truth.add("E-menu GET h0.example.test/menu");
        t.data = ApiMatchBench.dataOf(t.calls);
        return t;
    }

    private void site(String host) {
        String base = pick(new String[] {"/api", "/api/v1", "/rest/v2", "/svc", ""});
        List<List<String>> top = new ArrayList<>();
        if (p(0.3)) {
            top.add(values(pick(new String[] {"token", "word", "uuid"}), 2 + r.nextInt(4)));
            base += "/{0}";
        }
        for (String noun : some(NOUN, 3 + r.nextInt(6))) {
            String at = base + "/" + noun, detail = shape();
            String kind = pick(new String[] {"small", "number", "number", "number", "uuid", "hex", "date", "email", "code", "slug", "word"});
            List<List<String>> v = new ArrayList<>(top);
            v.add(values(kind, 1 + r.nextInt(8)));
            String id = at + "/{" + (v.size() - 1) + "}";
            int n = v.get(v.size() - 1).size();
            if (p(0.8)) {
                endpoint("GET", host, at, top, "list:m" + shapes++, 1 + r.nextInt(4));
            }
            if (p(0.4)) {
                endpoint("POST", host, at, top, detail, 1 + r.nextInt(2));
            }
            endpoint("GET", host, id, v, detail, n + r.nextInt(4));
            if (p(0.4)) {
                endpoint("DELETE", host, id, v, "ok", 1 + r.nextInt(n));
            }
            for (String f : some(FUNC, r.nextInt(6))) {
                menu.add(f);
                endpoint("GET", host, at + "/" + f, top, p(0.12) ? detail : shape(), 1 + r.nextInt(3));
            }
            for (String s : some(SUB, r.nextInt(3))) {
                String sub = shape();
                endpoint("GET", host, id + "/" + s, v, "list:m" + shapes++, 1 + r.nextInt(n));
                if (p(0.4)) {
                    List<List<String>> w = new ArrayList<>(v);
                    w.add(values(pick(new String[] {"number", "uuid", "word", "small"}), 1 + r.nextInt(5)));
                    endpoint("GET", host, id + "/" + s + "/{" + (w.size() - 1) + "}", w, sub, w.get(w.size() - 1).size() + r.nextInt(3));
                }
            }
            for (String a : some(ACT, r.nextInt(3))) {
                endpoint("POST", host, id + "/" + a, v, p(0.7) ? "ok" : shape(), 1 + r.nextInt(n));
            }
        }
        if (p(0.35)) {      // /a/{category}/b/{c}
            List<List<String>> v = new ArrayList<>(top);
            v.add(values("word", 3 + r.nextInt(5)));
            v.add(values(pick(new String[] {"word", "slug", "number"}), 3 + r.nextInt(5)));
            endpoint("GET", host, base + "/browse/{" + (v.size() - 2) + "}/brand/{" + (v.size() - 1) + "}", v, "m" + shapes++, 4 + r.nextInt(6));
        }
        if (p(0.3)) {       // steps and function numbers: every number is another API
            String word = pick(new String[] {"step", "func", "op", "service", "screen"});
            for (int i = 1; i <= 2 + r.nextInt(4); i++) {
                endpoint("POST", host, base + "/flow/" + word + "/" + (p(0.5) ? i : 1040 + i), top, shape(), 1 + r.nextInt(3));
            }
        }
        if (blind || p(0.2)) {   // function numbers where no word warns; blind = and the replies say nothing either
            for (int i = 1; i <= 3; i++) {
                endpoint("POST", host, base + "/zeta/" + (7000 + i), top, blind ? "ok" : "m" + shapes++, 1 + r.nextInt(3));
            }
        }
        if (p(0.15)) {      // report codes of one pattern, each one a report of its own
            for (int i = 1; i <= 3; i++) {
                endpoint("GET", host, base + "/bao-cao/BC-0" + i, top, p(0.5) ? "wizard" : "m" + shapes++, 1 + r.nextInt(2));
            }
        }
    }
}
