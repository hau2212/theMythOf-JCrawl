package themythofcrawl.carry;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import themythofcrawl.core.Json;

/** V_16.13 (P3): what a workspace was at one moment: {@link Prints} of every API, and the state. */
public record Snapshot(Map<Integer, Map<String, Object>> prints, Map<String, Object> state) {
    public static Snapshot of(WsDoc d) {
        return new Snapshot(Prints.of(d), d.state);
    }

    public byte[] bytes() {
        Map<String, Object> m = new LinkedHashMap<>();
        Map<String, Object> p = new LinkedHashMap<>();
        prints.forEach((k, v) -> p.put(String.valueOf(k), v));
        m.put("apis", p);
        m.put("state", state);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (GZIPOutputStream z = new GZIPOutputStream(bo)) {
            z.write(Json.write(m).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bo.toByteArray();
    }

    public static Snapshot from(byte[] gz) {
        Map<String, Object> m;
        try (GZIPInputStream z = new GZIPInputStream(new ByteArrayInputStream(gz))) {
            m = Json.parseObject(new String(z.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Map<Integer, Map<String, Object>> p = new TreeMap<>();
        Json.obj(m, "apis").forEach((k, v) -> p.put(Integer.parseInt(k), Prints.map(v)));
        return new Snapshot(p, Json.obj(m, "state"));
    }
}
