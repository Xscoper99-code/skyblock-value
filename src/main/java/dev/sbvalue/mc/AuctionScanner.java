package dev.sbvalue.mc;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds lowest-BIN tables from Hypixel's public auction list (no API key needed).
 * The list is ~45 pages of ~2 MB, so this runs rarely (see ModConfig.binRefreshMinutes).
 */
final class AuctionScanner {
    interface Fetcher { JsonElement get(String url) throws Exception; }

    /** byId: item id (or RUNE:NAME:LEVEL) -> lowest BIN. pets: TYPE:TIER -> level -> lowest BIN. */
    record Result(Map<String, Double> byId, Map<String, TreeMap<Integer, Double>> pets, Map<String, String> rarity) { }

    /** Recombobulated listings show one tier higher, so keep the lowest tier seen per item. */
    private static final List<String> TIERS = List.of("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC",
            "DIVINE", "SPECIAL", "VERY_SPECIAL", "ULTIMATE", "ADMIN");

    private static final Pattern PET_LEVEL = Pattern.compile("\\[Lvl (\\d+)]");
    private static final Gson GSON = new Gson();

    private AuctionScanner() { }

    static Result scan(String baseUrl, Fetcher fetcher) throws Exception {
        Map<String, Double> lowest = new HashMap<>();
        Map<String, TreeMap<Integer, Double>> pets = new HashMap<>();
        Map<String, String> rarity = new HashMap<>();
        int totalPages = 1;
        for (int page = 0; page < totalPages; page++) {
            JsonObject json = fetcher.get(baseUrl + "?page=" + page).getAsJsonObject();
            totalPages = Math.min(json.get("totalPages").getAsInt(), 200);
            for (JsonElement el : json.getAsJsonArray("auctions")) {
                JsonObject a = el.getAsJsonObject();
                if (!a.has("bin") || !a.get("bin").getAsBoolean()) continue;
                CompoundTag item = decode(a.get("item_bytes").getAsString());
                if (item == null) continue;
                CompoundTag ea = item.getCompoundOrEmpty("tag").getCompoundOrEmpty("ExtraAttributes");
                String id = ea.getStringOr("id", "");
                if (id.isEmpty()) continue;
                double price = a.get("starting_bid").getAsDouble();

                if (id.equals("PET")) {
                    String key = petKey(ea.getStringOr("petInfo", ""));
                    Matcher m = PET_LEVEL.matcher(a.has("item_name") ? a.get("item_name").getAsString() : "");
                    if (key != null && m.find()) {
                        pets.computeIfAbsent(key, k -> new TreeMap<>()).merge(Integer.parseInt(m.group(1)), price, Math::min);
                    }
                    continue;
                }
                if (id.equals("RUNE") || id.equals("UNIQUE_RUNE")) {
                    CompoundTag runes = ea.getCompoundOrEmpty("runes");
                    for (String r : runes.keySet()) lowest.merge("RUNE:" + r + ":" + runes.getIntOr(r, 0), price, Math::min);
                }
                if (a.has("tier") && TIERS.contains(a.get("tier").getAsString())) {
                    rarity.merge(id, a.get("tier").getAsString(), (x, y) -> TIERS.indexOf(x) <= TIERS.indexOf(y) ? x : y);
                }
                double each = price / Math.max(1, item.getByteOr("Count", (byte) 1));
                lowest.merge(id, each, Math::min);
            }
        }
        return new Result(lowest, pets, rarity);
    }

    private static String petKey(String petInfoJson) {
        try {
            Map<?, ?> info = GSON.fromJson(petInfoJson, Map.class);
            if (info == null || info.get("type") == null || info.get("tier") == null) return null;
            return info.get("type") + ":" + info.get("tier");
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** item_bytes is base64 of gzipped NBT: {i: [{Count, tag: {ExtraAttributes: {...}}}]} */
    private static CompoundTag decode(String itemBytes) {
        try {
            byte[] raw = Base64.getDecoder().decode(itemBytes);
            CompoundTag root = NbtIo.readCompressed(new ByteArrayInputStream(raw), NbtAccounter.unlimitedHeap());
            ListTag list = root.getListOrEmpty("i");
            return list.isEmpty() ? null : list.getCompoundOrEmpty(0);
        } catch (Exception e) {
            return null;
        }
    }
}
