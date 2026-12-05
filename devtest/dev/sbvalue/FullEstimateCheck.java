package dev.sbvalue;

import com.google.gson.*;
import dev.sbvalue.core.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/**
 * Runs the whole estimator over decoded live auctions with real prices.
 * Args: auctions.jsonl bazaar.json items.json reforge_stones.json
 * auctions.jsonl lines: {bin, price, name, lore, disp, ea, count}
 */
public class FullEstimateCheck {
    static final Gson GSON = new Gson();

    public static void main(String[] a) throws Exception {
        List<JsonObject> auctions = new ArrayList<>();
        for (String l : Files.readAllLines(Path.of(a[0]))) auctions.add(JsonParser.parseString(l).getAsJsonObject());

        Map<String, Double> bz = new HashMap<>();
        JsonParser.parseString(Files.readString(Path.of(a[1]))).getAsJsonObject().getAsJsonObject("products").entrySet()
            .forEach(e -> bz.put(e.getKey(), e.getValue().getAsJsonObject().getAsJsonObject("quick_status").get("buyPrice").getAsDouble()));

        Map<String, List<List<UpgradeCost>>> costs = new HashMap<>();
        Map<String, List<GemSlot>> slots = new HashMap<>();
        for (JsonElement el : JsonParser.parseString(Files.readString(Path.of(a[2]))).getAsJsonObject().getAsJsonArray("items")) {
            JsonObject it = el.getAsJsonObject();
            String id = it.get("id").getAsString();
            if (it.has("upgrade_costs")) {
                List<List<UpgradeCost>> tiers = new ArrayList<>();
                for (JsonElement t : it.getAsJsonArray("upgrade_costs")) {
                    List<UpgradeCost> tier = new ArrayList<>();
                    for (JsonElement c : t.getAsJsonArray()) {
                        JsonObject o = c.getAsJsonObject();
                        String type = o.get("type").getAsString();
                        if (type.equals("ESSENCE")) tier.add(new UpgradeCost("ESSENCE_" + o.get("essence_type").getAsString(), o.get("amount").getAsInt()));
                        else if (type.equals("ITEM")) tier.add(new UpgradeCost(o.get("item_id").getAsString(), o.get("amount").getAsInt()));
                    }
                    tiers.add(tier);
                }
                costs.put(id, tiers);
            }
            if (it.has("gemstone_slots")) {
                List<GemSlot> ss = new ArrayList<>();
                for (JsonElement se : it.getAsJsonArray("gemstone_slots")) {
                    JsonObject s = se.getAsJsonObject();
                    double coins = 0; List<UpgradeCost> items = new ArrayList<>();
                    if (s.has("costs")) for (JsonElement ce : s.getAsJsonArray("costs")) {
                        JsonObject c = ce.getAsJsonObject();
                        if (c.get("type").getAsString().equals("COINS")) coins += c.get("coins").getAsDouble();
                        else items.add(new UpgradeCost(c.get("item_id").getAsString(), c.get("amount").getAsInt()));
                    }
                    ss.add(new GemSlot(s.get("slot_type").getAsString(), coins, items));
                }
                slots.put(id, ss);
            }
        }

        Map<String, Reforges.Reforge> ref = new HashMap<>();
        JsonParser.parseString(Files.readString(Path.of(a[3]))).getAsJsonObject().getAsJsonObject("reforges").entrySet().forEach(e -> {
            Map<String, Double> c = new HashMap<>();
            e.getValue().getAsJsonObject().getAsJsonObject("costs").entrySet().forEach(x -> c.put(x.getKey(), x.getValue().getAsDouble()));
            ref.put(e.getKey(), new Reforges.Reforge(e.getValue().getAsJsonObject().get("stone").getAsString(), c));
        });
        Reforges reforges = n -> Optional.ofNullable(ref.get(n));

        // lowest BIN tables, mirroring AuctionScanner
        Map<String, Double> bin = new HashMap<>();
        Map<String, TreeMap<Integer, Double>> pets = new HashMap<>();
        Pattern lvl = Pattern.compile("\\[Lvl (\\d+)]");
        for (JsonObject x : auctions) {
            if (!x.get("bin").getAsBoolean()) continue;
            Map<String, Object> ea = ea(x);
            String id = (String) ea.get("id");
            double price = x.get("price").getAsDouble();
            if (id.equals("PET")) {
                Map<?, ?> pi = (Map<?, ?>) ea.get("petInfo");
                Matcher m = lvl.matcher(x.get("name").getAsString());
                if (pi != null && m.find()) pets.computeIfAbsent(pi.get("type") + ":" + pi.get("tier"), k -> new TreeMap<>()).merge(Integer.parseInt(m.group(1)), price, Math::min);
                continue;
            }
            if ((id.equals("RUNE") || id.equals("UNIQUE_RUNE")) && ea.get("runes") instanceof Map<?, ?> r)
                for (Map.Entry<?, ?> e : r.entrySet()) bin.merge("RUNE:" + e.getKey() + ":" + ((Number) e.getValue()).intValue(), price, Math::min);
            int count = x.has("count") && !x.get("count").isJsonNull() ? x.get("count").getAsInt() : 1;
            bin.merge(id, price / Math.max(1, count), Math::min);
        }

        PriceTable prices = new PriceTable() {
            public OptionalDouble bazaar(String id) { Double d = bz.get(id); return d == null ? OptionalDouble.empty() : OptionalDouble.of(d); }
            public OptionalDouble lowestBin(String id) { Double d = bin.get(id); return d == null ? OptionalDouble.empty() : OptionalDouble.of(d); }
            public List<List<UpgradeCost>> upgradeCosts(String id) { return costs.getOrDefault(id, List.of()); }
            public List<GemSlot> gemSlots(String id) { return slots.getOrDefault(id, List.of()); }
            public OptionalDouble petPrice(String t, String r, int l) {
                TreeMap<Integer, Double> m = pets.get(t + ":" + r);
                return m == null ? OptionalDouble.empty() : m.tailMap(l, true).values().stream().mapToDouble(Double::doubleValue).min();
            }
            public boolean isLoaded() { return true; }
        };

        int errors = 0;
        Map<String, Integer> unpriced = new TreeMap<>();
        Map<String, Integer> partKinds = new TreeMap<>();
        List<double[]> ratio = new ArrayList<>();
        Map<String, String> showcase = new LinkedHashMap<>();
        for (JsonObject x : auctions) {
            try {
                Map<String, Object> ea = ea(x);
                List<TooltipLine> lines = new ArrayList<>();
                lines.add(TooltipLine.plain(x.get("disp").isJsonNull() ? x.get("name").getAsString() : x.get("disp").getAsString()));
                for (String l : x.get("lore").getAsString().split("\n", -1)) lines.add(TooltipLine.plain(l));
                String id = (String) ea.get("id");
                ParsedItem p = TooltipParser.parse(id, (String) ea.get("skin"), lines);
                Estimate est = ValueEstimator.estimate(p, ea, 1, prices, reforges);
                for (Estimate.Part part : est.parts()) {
                    String kind = part.label().replaceAll("\\s*\\(.*", "").replaceAll(" x\\d+$", "").replaceAll("[0-9]+", "#");
                    if (!part.priced()) unpriced.merge(part.label(), 1, Integer::sum);
                    partKinds.merge(kind.length() > 30 ? kind.substring(0, 30) : kind, 1, Integer::sum);
                }
                if (x.get("bin").getAsBoolean() && est.total() > 0) ratio.add(new double[] {est.total() / x.get("price").getAsDouble(), x.get("price").getAsDouble()});
                for (String want : new String[] {"HYPERION", "PET", "DIVAN_DRILL", "TERMINATOR", "POWER_WITHER_CHESTPLATE", "HELLFIRE_ROD"}) {
                    if (id.equals(want) && !showcase.containsKey(want) && est.parts().size() >= (id.equals("PET") ? 3 : 6)) {
                        StringBuilder sb = new StringBuilder(lines.get(0).plain() + "  (listed at " + ValueEstimator.formatCoins(x.get("price").getAsDouble()) + ")\n");
                        for (Estimate.Part part : est.parts()) sb.append(String.format("    %-13s %-11s %-40s %10s%n", part.section(), part.rarity(), part.label(), part.priced() ? ValueEstimator.formatCoins(part.coins()) : "no price"));
                        sb.append(String.format("    %-44s %10s%n", "TOTAL", ValueEstimator.formatCoins(est.total())));
                        showcase.put(want, sb.toString());
                    }
                }
            } catch (Exception e) {
                if (errors++ < 5) e.printStackTrace();
            }
        }
        System.out.println("items: " + auctions.size() + ", errors: " + errors);
        System.out.println("\nunpriced parts (top):");
        unpriced.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(15)
            .forEach(e -> System.out.println("  " + e.getValue() + "  " + e.getKey()));
        ratio.sort(Comparator.comparingDouble(r -> r[0]));
        System.out.printf("%nestimate / listed BIN price: p10 %.2f  median %.2f  p90 %.2f  (n=%d)%n",
            ratio.get(ratio.size() / 10)[0], ratio.get(ratio.size() / 2)[0], ratio.get(ratio.size() * 9 / 10)[0], ratio.size());
        System.out.println();
        showcase.values().forEach(System.out::println);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> ea(JsonObject x) {
        Map<String, Object> ea = GSON.fromJson(x.get("ea"), Map.class);
        if (ea.get("petInfo") instanceof String s) ea.put("petInfo", GSON.fromJson(s, Map.class));
        return ea;
    }
}
