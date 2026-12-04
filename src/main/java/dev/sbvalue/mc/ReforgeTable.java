package dev.sbvalue.mc;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sbvalue.core.Reforges;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Bundled reforge -> stone table (from NotEnoughUpdates-REPO, MIT). */
final class ReforgeTable implements Reforges {
    private final Map<String, Reforge> byName = new HashMap<>();

    static ReforgeTable load() {
        ReforgeTable t = new ReforgeTable();
        try (InputStream in = ReforgeTable.class.getResourceAsStream("/assets/skyblock-value/reforge_stones.json")) {
            if (in == null) throw new IllegalStateException("reforge_stones.json missing");
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("reforges").entrySet()) {
                JsonObject r = e.getValue().getAsJsonObject();
                Map<String, Double> costs = new HashMap<>();
                for (Map.Entry<String, JsonElement> c : r.getAsJsonObject("costs").entrySet()) {
                    costs.put(c.getKey(), c.getValue().getAsDouble());
                }
                t.byName.put(e.getKey(), new Reforge(r.get("stone").getAsString(), Map.copyOf(costs)));
            }
        } catch (Exception e) {
            SkyblockValueClient.LOGGER.warn("Could not load reforge table", e);
        }
        return t;
    }

    @Override public Optional<Reforge> get(String name) { return Optional.ofNullable(byName.get(name)); }
}
