package dev.sbvalue.mc;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sbvalue.core.PriceTable;
import dev.sbvalue.core.GemSlot;
import dev.sbvalue.core.UpgradeCost;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Downloads prices on a background thread. Tooltip code only reads the last snapshot. */
public class PriceService implements PriceTable {
    private final ModConfig config;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "skyblock-value-prices");
        t.setDaemon(true);
        return t;
    });

    private volatile Map<String, Double> bazaar = Map.of();
    private volatile Map<String, Double> lowestBin = Map.of();
    private volatile Map<String, List<List<UpgradeCost>>> upgradeCosts = Map.of();
    private volatile Map<String, List<GemSlot>> gemSlots = Map.of();
    private volatile Map<String, TreeMap<Integer, Double>> pets = Map.of();
    /** Rarity from Hypixel's item list; auctionRarity fills gaps (dyes, skins) from listings. */
    private volatile Map<String, String> rarity = Map.of();
    private volatile Map<String, String> auctionRarity = Map.of();
    private volatile int version = 0;

    public PriceService(ModConfig config) { this.config = config; }

    public void start() {
        scheduler.scheduleWithFixedDelay(this::refreshItems, 0, 6, TimeUnit.HOURS);
        scheduler.scheduleWithFixedDelay(this::refreshBazaar, 0, config.refreshMinutes, TimeUnit.MINUTES);
        scheduler.scheduleWithFixedDelay(this::refreshLowestBin, 0, config.binRefreshMinutes, TimeUnit.MINUTES);
    }

    public void refreshNow() {
        scheduler.execute(this::refreshBazaar);
        scheduler.execute(this::refreshLowestBin);
    }

    /** Bumps whenever new prices arrive, so cached estimates can be invalidated. */
    public int version() { return version; }

    private void refreshBazaar() {
        try {
            JsonObject products = get(config.bazaarUrl).getAsJsonObject().getAsJsonObject("products");
            String field = "buyPrice"; // instant-buy price
            Map<String, Double> next = new HashMap<>();
            for (Map.Entry<String, JsonElement> e : products.entrySet()) {
                JsonObject qs = e.getValue().getAsJsonObject().getAsJsonObject("quick_status");
                if (qs != null && qs.has(field)) next.put(e.getKey(), qs.get(field).getAsDouble());
            }
            bazaar = next;
        } catch (Exception e) {
            SkyblockValueClient.LOGGER.warn("Bazaar price refresh failed: {}", e.toString());
        }
        version++;
        SkyblockValueClient.LOGGER.info("Bazaar prices: {} products", bazaar.size());
    }

    /** Star costs per item: upgrade_costs is a list of tiers, each a list of {type, essence_type|item_id, amount}. */
    private void refreshItems() {
        try {
            Map<String, List<List<UpgradeCost>>> next = new HashMap<>();
            Map<String, List<GemSlot>> nextSlots = new HashMap<>();
            Map<String, String> nextRarity = new HashMap<>();
            for (JsonElement el : get(config.itemsUrl).getAsJsonObject().getAsJsonArray("items")) {
                JsonObject item = el.getAsJsonObject();
                if (!item.has("id")) continue;
                if (item.has("tier")) nextRarity.put(item.get("id").getAsString(), item.get("tier").getAsString());
                if (item.has("gemstone_slots")) nextSlots.put(item.get("id").getAsString(), gemSlots(item));
                if (!item.has("upgrade_costs")) continue;
                List<List<UpgradeCost>> tiers = new ArrayList<>();
                for (JsonElement tierEl : item.getAsJsonArray("upgrade_costs")) {
                    List<UpgradeCost> tier = new ArrayList<>();
                    for (JsonElement costEl : tierEl.getAsJsonArray()) {
                        JsonObject c = costEl.getAsJsonObject();
                        String type = c.has("type") ? c.get("type").getAsString() : "";
                        String id = switch (type) {
                            case "ESSENCE" -> "ESSENCE_" + c.get("essence_type").getAsString();
                            case "ITEM" -> c.get("item_id").getAsString();
                            default -> null;
                        };
                        if (id != null) tier.add(new UpgradeCost(id, c.get("amount").getAsInt()));
                    }
                    tiers.add(List.copyOf(tier));
                }
                next.put(item.get("id").getAsString(), List.copyOf(tiers));
            }
            upgradeCosts = next;
            gemSlots = nextSlots;
            rarity = nextRarity;
            version++;
            SkyblockValueClient.LOGGER.info("Star upgrade costs: {} items", next.size());
        } catch (Exception e) {
            SkyblockValueClient.LOGGER.warn("Item list refresh failed: {}", e.toString());
        }
    }

    /** gemstone_slots: [{slot_type, costs: [{type: COINS, coins} | {type: ITEM, item_id, amount}]}] */
    private static List<GemSlot> gemSlots(JsonObject item) {
        List<GemSlot> slots = new ArrayList<>();
        for (JsonElement se : item.getAsJsonArray("gemstone_slots")) {
            JsonObject s = se.getAsJsonObject();
            double coins = 0;
            List<UpgradeCost> items = new ArrayList<>();
            if (s.has("costs")) {
                for (JsonElement ce : s.getAsJsonArray("costs")) {
                    JsonObject c = ce.getAsJsonObject();
                    String type = c.has("type") ? c.get("type").getAsString() : "";
                    if (type.equals("COINS")) coins += c.get("coins").getAsDouble();
                    else if (type.equals("ITEM")) items.add(new UpgradeCost(c.get("item_id").getAsString(), c.get("amount").getAsInt()));
                }
            }
            slots.add(new GemSlot(s.get("slot_type").getAsString(), coins, List.copyOf(items)));
        }
        return List.copyOf(slots);
    }

    private void refreshLowestBin() {
        try {
            Map<String, Double> next = new HashMap<>();
            if (config.lowestBinUrl != null && !config.lowestBinUrl.isBlank()) {
                for (Map.Entry<String, JsonElement> e : get(config.lowestBinUrl).getAsJsonObject().entrySet()) {
                    if (e.getValue().isJsonPrimitive()) next.put(e.getKey(), e.getValue().getAsDouble());
                }
            } else {
                AuctionScanner.Result r = AuctionScanner.scan(config.auctionsUrl, this::get);
                next = r.byId();
                pets = r.pets();
                auctionRarity = r.rarity();
            }
            lowestBin = next;
            version++;
            SkyblockValueClient.LOGGER.info("Lowest BIN prices: {} items, {} pet types", next.size(), pets.size());
        } catch (Exception e) {
            SkyblockValueClient.LOGGER.warn("Lowest BIN refresh failed: {}", e.toString());
        }
    }

    private JsonElement get(String url) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", "skyblock-value-mod")
                .GET().build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) throw new IllegalStateException("HTTP " + res.statusCode() + " from " + url);
        return JsonParser.parseString(res.body());
    }

    @Override public OptionalDouble bazaar(String id) { return opt(bazaar.get(id)); }
    @Override public OptionalDouble lowestBin(String id) { return opt(lowestBin.get(id)); }
    @Override public List<List<UpgradeCost>> upgradeCosts(String id) { return upgradeCosts.getOrDefault(id, List.of()); }
    @Override public List<GemSlot> gemSlots(String id) { return gemSlots.getOrDefault(id, List.of()); }

    @Override public OptionalDouble petPrice(String type, String tier, int level) {
        TreeMap<Integer, Double> byLevel = pets.get(type + ":" + tier);
        if (byLevel == null) return OptionalDouble.empty();
        return byLevel.tailMap(level, true).values().stream().mapToDouble(Double::doubleValue).min();
    }

    @Override public Optional<String> rarity(String id) {
        String r = rarity.get(id);
        return Optional.ofNullable(r != null ? r : auctionRarity.get(id));
    }

    /** True once Bazaar, lowest BIN and item data have all loaded. */
    public boolean fullyLoaded() { return !bazaar.isEmpty() && !lowestBin.isEmpty() && !upgradeCosts.isEmpty(); }

    @Override public boolean isLoaded() { return !bazaar.isEmpty() || !lowestBin.isEmpty(); }

    private static OptionalDouble opt(Double d) { return d == null ? OptionalDouble.empty() : OptionalDouble.of(d); }
}
