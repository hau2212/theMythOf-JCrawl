package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.SwapList;

/** V_16.20: the settings of a project are read by the page, the sync and an export at once, while somebody changes them. */
class V1620SharedConfigTest {
    private static void at(ConcurrentLinkedQueue<Throwable> wrong, List<Thread> l, Runnable r) {
        Thread t = new Thread(() -> {
            try {
                r.run();
            } catch (Throwable e) {
                wrong.add(e);
            }
        }, "JCrawl-test");
        l.add(t);
        t.start();
    }

    @Test
    void readingWhileItIsChanged() throws Exception {
        ProjectConfig cfg = new ProjectConfig();
        cfg.members(List.of(new ProjectConfig.Member("An", ProjectConfig.Role.PIC, List.of(), ""), new ProjectConfig.Member("Bình", ProjectConfig.Role.MEMBER, List.of(), "")));
        cfg.ensureAccount("A", "system");
        Map<String, Object> shared = cfg.toMap(true);
        AtomicBoolean end = new AtomicBoolean();
        ConcurrentLinkedQueue<Throwable> wrong = new ConcurrentLinkedQueue<>();
        List<Thread> all = new ArrayList<>();
        for (int k = 0; k < 2; k++) {
            int from = k;
            at(wrong, all, () -> {
                for (int i = 0; i < 400; i++) {
                    String l = String.valueOf((char) ('B' + (i * 7 + from) % 25));
                    cfg.own(cfg.ensureAccount(l, "khach " + l), "Bình");
                    if (i % 20 == 0) {
                        cfg.applyShared(shared);
                        cfg.putProfile(new ProjectConfig.Profile("Mẫu " + i % 3, List.of()));
                    }
                }
                end.set(true);
            });
        }
        for (int k = 0; k < 3; k++) {
            at(wrong, all, () -> {
                while (!end.get()) {
                    ProjectData.build(cfg, List.of(), Map.of(), "An");
                    assertEquals(ProjectConfig.Role.PIC, cfg.roleOf("An"));
                    assertEquals(ProjectConfig.Role.MEMBER, cfg.roleOf("Bình"), "not for a moment is there a project nobody manages");
                    assertTrue(cfg.toMap(true).size() > 5);
                    Map<String, Integer> seen = new HashMap<>();
                    cfg.accounts.forEach(a -> seen.merge(a.letter(), 1, Integer::sum));
                    assertTrue(seen.values().stream().allMatch(n -> n == 1), "twice in it: " + seen);
                    assertEquals("A · system", cfg.accountDisplay("A"));
                    assertTrue(!cfg.sheets.isEmpty() && !cfg.profiles.isEmpty());
                }
            });
        }
        for (Thread t : all) {
            t.join(20_000);
        }
        assertEquals(List.of(), wrong.stream().map(String::valueOf).toList());
        List<String> letters = cfg.accounts.stream().map(ProjectConfig.Account::letter).toList();
        assertEquals(letters.stream().sorted().toList(), letters);
    }

    @Test
    void theListDoesWhatAnArrayListDoes() {
        SwapList<String> s = new SwapList<>();
        List<String> a = new ArrayList<>();
        java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < 20_000; i++) {
            String v = "v" + r.nextInt(12);
            int at = a.isEmpty() ? 0 : r.nextInt(a.size());
            switch (r.nextInt(a.size() > 30 ? 13 : 11)) {
                case 0, 1, 2 -> assertEquals(a.add(v), s.add(v));
                case 3 -> {
                    a.add(at, v);
                    s.add(at, v);
                }
                case 4 -> {
                    if (!a.isEmpty()) {
                        assertEquals(a.set(at, v), s.set(at, v));
                    }
                }
                case 5 -> {
                    if (!a.isEmpty()) {
                        assertEquals(a.remove(at), s.remove(at));
                    }
                }
                case 6 -> assertEquals(a.remove(v), s.remove(v));
                case 7 -> assertEquals(a.addAll(List.of(v, "w")), s.addAll(List.of(v, "w")));
                case 8 -> {
                    a.sort(java.util.Comparator.naturalOrder());
                    s.sort(java.util.Comparator.naturalOrder());
                }
                case 9 -> assertEquals(a.removeIf(v::equals), s.removeIf(v::equals));
                case 10 -> {
                    a.replaceAll(String::toUpperCase);
                    s.replaceAll(String::toUpperCase);
                }
                case 11 -> assertEquals(a.retainAll(List.of("V1", "V2", v)), s.retainAll(List.of("V1", "V2", v)));
                default -> {
                    a.clear();
                    s.clear();
                }
            }
            assertEquals(a, s);
            assertEquals(a.hashCode(), s.hashCode());
            assertEquals(a.stream().toList(), s.stream().toList());
            assertEquals(a.indexOf(v), s.indexOf(v));
        }
        s.swap(List.of("a", "b", "c"));
        List<String> seen = new ArrayList<>();
        for (String x : s) {
            seen.add(x);
            s.remove(x);
        }
        assertEquals(List.of("a", "b", "c"), seen, "who began to read reads to the end");
        assertTrue(s.isEmpty());
    }
}
