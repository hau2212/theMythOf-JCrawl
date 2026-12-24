package themythofcrawl.carry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/** What a merge must give, said a second time in the plainest way: from what each side shows before and after. */
final class ThreeWay {
    private static final Set<String> SETS = Set.of("cu", "tag", "loi", "hoi");
    private static final Set<String> SKIP = Set.of("api", "nhanh", "cho", "ghi");

    private ThreeWay() {
    }

    /** Request, response, first 2xx and the crawl account's row belong together. */
    private static Map<String, String> fields(Map<String, String> s) {
        Map<String, String> m = new HashMap<>(s);
        m.put("msg", m.remove("msg") + "##" + m.remove("ok") + "##" + m.remove("goc"));
        m.put("nhanh", m.get("nhanh") + " | " + m.get("cho").split(" ")[0]);
        return m;
    }

    static void check(Map<Integer, Map<String, String>> mainWas, Map<Integer, Map<String, String>> otherWas, Map<Integer, Integer> mapWas,
                      Map<Integer, Map<String, String>> main, Map<Integer, Map<String, String>> other, Map<Integer, Integer> map,
                      Map<Integer, Map<String, String>> got, boolean names) {
        List<String> bad = new ArrayList<>();
        Set<Integer> expected = new TreeSet<>();
        Map<Integer, Integer> back = new HashMap<>();
        otherWas.keySet().forEach(c -> back.put(mapWas.get(c), c));
        // the main side: nobody lost, numbers stay
        for (int m : main.keySet()) {
            Integer c = back.get(m);
            boolean both = c != null && mainWas.containsKey(m);
            boolean goneThere = both && !other.containsKey(c);
            boolean mine = both && !plain(main.get(m), names).equals(plain(mainWas.get(m), names));
            if (goneThere && !mine) {
                if (got.containsKey(m) && !map.containsValue(m) && !kept(got.get(m), names)) {
                    bad.add("deleted there, untouched here, still here: " + m);
                }
                continue;
            }
            expected.add(m);
            if (!got.containsKey(m)) {
                bad.add("lost " + m);
            } else if (!got.get(m).get("api").equals(main.get(m).get("api"))) {
                bad.add("number " + m + " is another API now");
            }
        }
        for (int c : other.keySet()) {
            boolean both = otherWas.containsKey(c);
            Integer was = mapWas.get(c);
            boolean goneHere = both && (was == null || !mainWas.containsKey(was) || !main.containsKey(was));
            boolean their = !both || !plain(other.get(c), names).equals(plain(otherWas.get(c), names));
            Integer m = map.get(c);
            if (goneHere && !their) {
                continue;
            }
            if (m == null || !got.containsKey(m)) {
                bad.add("lost " + c + " of the other side");
                continue;
            }
            expected.add(m);
            Map<String, String> g = fields(got.get(m));
            Map<String, String> y = fields(other.get(c));
            Map<String, String> yw = both && !goneHere ? fields(otherWas.get(c)) : Map.of();
            Map<String, String> x = main.containsKey(m) ? fields(main.get(m)) : Map.of();
            Map<String, String> xw = both && !goneHere ? fields(mainWas.get(m)) : Map.of();
            if (!g.get("api").equals(y.get("api"))) {
                bad.add(c + " became another API");
            }
            Set<String> keys = new TreeSet<>(g.keySet());
            keys.addAll(y.keySet());
            keys.removeAll(SKIP);
            if (!names) {
                keys.add("nhanh");
            }
            for (String k : keys) {
                String a = x.get(k);
                String b = y.get(k);
                boolean mine = !x.isEmpty() && !Objects.equals(a, xw.get(k));
                boolean theirs = !Objects.equals(b, yw.get(k));
                String now = g.get(k);
                String at = c + "->" + m + " " + k;
                if (x.isEmpty()) {
                    if (!Objects.equals(now, b) && !k.equals("cu")) {
                        bad.add(at + " new, not as there\n   got " + now + "\n   want " + b);
                    }
                } else if (!theirs && !mine) {
                    if (!Objects.equals(now, a) && !k.equals("cu")) {
                        bad.add(at + " changed by nobody\n   got " + now + "\n   want " + a);
                    }
                } else if (SETS.contains(k)) {
                    boolean plain = Objects.equals(xw.get(k), yw.get(k)) && !(mine && theirs) && !k.equals("cu");
                    if (plain && !Objects.equals(now, theirs ? b : a)) {
                        bad.add(at + " list\n   got " + now + "\n   want " + (theirs ? b : a));
                    }
                } else if (theirs != mine && !(theirs && (k.equals("msg") || k.startsWith("vai")) && !Objects.equals(xw.get(k), yw.get(k)))) {
                    if (!Objects.equals(now, theirs ? b : a)) {
                        bad.add(at + (theirs ? " changed there" : " changed here") + "\n   got " + now + "\n   want " + (theirs ? b : a) + "\n   other " + (theirs ? a : b));
                    }
                } else {
                    boolean confirmed = k.equals("nhanh") && now.endsWith("false") && (now.replace("false", "true").equals(a) || now.replace("false", "true").equals(b));
                    if (!Objects.equals(now, a) && !Objects.equals(now, b) && !confirmed) {
                        bad.add(at + " is neither\n   got " + now + "\n   " + a + "\n   " + b);
                    }
                    String loser = Objects.equals(now, a) ? b : a;
                    String body = loser == null ? "" : loser.replaceAll("(?s)^.*?\\r\\n\\r\\n(\\{.*?\\}).*$", "$1");
                    if (!Objects.equals(a, b) && loser != null && body.startsWith("{") && k.startsWith("vai") && !g.get("cu").contains(body)) {
                        bad.add(at + " the other one is not kept: " + body + "\n   in " + g.get("cu"));
                    }
                    if (k.equals("msg") && !Objects.equals(a, b)) {
                        String resp = loser.substring(loser.indexOf("|") + 1, loser.indexOf("##"));
                        String b2 = resp.substring(resp.indexOf("\r\n\r\n") + 4);
                        if (!got.get(m).toString().contains(b2)) {
                            bad.add(at + " the other response is lost: " + b2);
                        }
                    }
                }
            }
        }
        Set<Integer> extra = new HashSet<>(got.keySet());
        extra.removeAll(expected);
        extra.removeIf(m -> kept(got.get(m), names));
        if (!extra.isEmpty()) {
            bad.add("nobody has " + extra);
        }
        if (!bad.isEmpty()) {
            throw new AssertionError(String.join("\n", bad.subList(0, Math.min(4, bad.size()))));
        }
    }

    /** Moved with its branch on one side, deleted on the other: this check does not follow branches, the merge does. */
    private static boolean kept(Map<String, String> g, boolean names) {
        return names && g.get("ghi").contains("đã xóa API này");
    }

    /** The name of a branch is not the API's own when branches are renamed. */
    private static Map<String, String> plain(Map<String, String> s, boolean names) {
        Map<String, String> m = new HashMap<>(s);
        m.remove("ghi");
        if (names) {
            m.remove("nhanh");
        }
        return m;
    }
}
