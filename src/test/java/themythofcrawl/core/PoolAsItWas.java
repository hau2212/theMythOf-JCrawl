package themythofcrawl.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.UnaryOperator;

/** V_16.22: the pool of IDs as {@code ActionEngine} had it up to V_16.21, copied word for word, to compare {@link IdPool} with. */
final class PoolAsItWas {
    record LiveIdSource(String family, String id, String how, String api, int status, long atMs) {
    }

    private static final String ANY_FAMILY = "*";
    private final ConcurrentHashMap<String, CopyOnWriteArrayList<String>> resourceLiveIds = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> consumedIds = new ConcurrentHashMap<>();
    final ConcurrentHashMap<String, LiveIdSource> liveIdSources = new ConcurrentHashMap<>();
    private final UnaryOperator<String> names;

    PoolAsItWas(UnaryOperator<String> names) {
        this.names = names;
    }

    private String template(String path) {
        return path == null || path.isEmpty() ? "/" : names.apply(path);
    }

    public void addLiveId(String family, String id, String how, String api, int status) {
        addLiveId(family, id);
        String fam = (family == null || family.isBlank()) ? "default" : family.toLowerCase(Locale.ROOT);
        liveIdSources.put(fam + "|" + id, new LiveIdSource(fam, id, how, api, status, System.currentTimeMillis()));
    }

    public void addLiveId(String resource, String id) {
        if (id == null || id.isBlank()) return;
        String res = (resource == null || resource.isBlank()) ? "default" : resource.toLowerCase(Locale.ROOT);
        restoreConsumed(res, id);
        CopyOnWriteArrayList<String> list = resourceLiveIds.computeIfAbsent(res, k -> new CopyOnWriteArrayList<>());
        if (!list.contains(id)) {
            list.add(id);
        }
    }

    public void markConsumed(String id) {
        markConsumed(ANY_FAMILY, id);
    }

    public void markConsumed(String family, String id) {
        if (id != null && !id.isBlank()) {
            consumedIds.compute(id, (k, of) -> {
                Set<String> all = of == null ? ConcurrentHashMap.newKeySet() : of;
                all.add(pool(family));
                return all;
            });
        }
    }

    public boolean isConsumed(String id) {
        return id != null && consumedIds.containsKey(id);
    }

    public boolean isConsumed(String family, String id) {
        Set<String> of = id == null ? null : consumedIds.get(id);
        if (of == null) {
            return false;
        }
        String mine = pool(family);
        return of.contains(ANY_FAMILY) || of.contains(mine) || of.stream().anyMatch(f -> samePool(f, mine));
    }

    private static String pool(String family) {
        return family == null || family.isBlank() ? "default" : family.toLowerCase(Locale.ROOT);
    }

    private boolean samePool(String a, String b) {
        if (a.equals(b)) {
            return true;
        }
        boolean path = a.startsWith("/"), other = b.startsWith("/");
        if (path && other) {
            return ActionEngine.couldBe(a, b) && template(a).equalsIgnoreCase(b) || ActionEngine.couldBe(b, a) && template(b).equalsIgnoreCase(a);
        }
        return !IdSwap.noun(a).isEmpty() && IdSwap.noun(a).equals(IdSwap.noun(b));
    }

    List<String> live(String family, String exclude) {
        List<String> result = new ArrayList<>();
        String mine = pool(family);
        List<String> pools = new ArrayList<>(resourceLiveIds.keySet().stream().filter(k -> samePool(k, mine)).toList());
        pools.sort(java.util.Comparator.comparing((String k) -> !k.equals(mine)).thenComparing(k -> !k.startsWith("/")));
        if (!mine.startsWith("/") && pools.stream().filter(k -> k.startsWith("/")).count() > 1) {
            pools.removeIf(k -> k.startsWith("/"));                          // "cart" could be either of two collections
        }
        for (String pool : pools) {
            CopyOnWriteArrayList<String> ids = resourceLiveIds.get(pool);
            if (ids == null) {
                continue;
            }
            List<String> rev = new ArrayList<>(ids);
            java.util.Collections.reverse(rev);
            for (boolean made : new boolean[] {true, false}) {
                for (String id : pool.startsWith("/") ? rev : ids) {
                    LiveIdSource src = liveIdSources.get(pool + "|" + id);
                    if (made == (src != null && "tạo mới".equals(src.how())) && !id.equals(exclude) && !result.contains(id) && !isConsumed(mine, id)) {
                        result.add(id);
                    }
                }
            }
        }
        return result;
    }

    public Map<String, List<String>> getAllResourceLiveIds() {
        Map<String, List<String>> map = new LinkedHashMap<>();
        for (Map.Entry<String, CopyOnWriteArrayList<String>> e : resourceLiveIds.entrySet()) {
            map.put(e.getKey(), new ArrayList<>(e.getValue()));
        }
        return map;
    }

    public void restoreConsumed(String id) {
        if (id != null) {
            consumedIds.remove(id);
        }
    }

    void restoreConsumed(String family, String id) {
        consumedIds.computeIfPresent(id, (k, of) -> {
            of.removeIf(f -> f.equals(ANY_FAMILY) || samePool(f, family));
            return of.isEmpty() ? null : of;
        });
    }

    public boolean removeLiveId(String resource, String id) {
        if (id == null || id.isBlank()) {
            return false;
        }
        String res = (resource == null || resource.isBlank()) ? "default" : resource.toLowerCase(Locale.ROOT);
        CopyOnWriteArrayList<String> list = resourceLiveIds.get(res);
        return list != null && list.remove(id);
    }
}
