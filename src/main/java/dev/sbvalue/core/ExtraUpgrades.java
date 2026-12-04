package dev.sbvalue.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * Upgrades that the tooltip doesn't identify reliably, read from the item's data
 * (Hypixel's custom_data, converted to plain maps/lists/numbers/strings).
 * Everything is priced at full cost: Bazaar instant-buy, else lowest BIN; coin costs as spent.
 */
public final class ExtraUpgrades {
    private ExtraUpgrades() { }

    /** Data keys holding a count of an applied item. */
    private static final String[][] COUNTED = {
        {"tuned_transmission", "TRANSMISSION_TUNER", "Transmission Tuner"},
        {"wood_singularity_count", "WOOD_SINGULARITY", "Wood Singularity"},
        {"polarvoid", "POLARVOID_BOOK", "Polarvoid Book"},
        {"bookworm_books", "BOOKWORM_BOOK", "Bookworm's Favorite Book"},
        {"farming_for_dummies_count", "FARMING_FOR_DUMMIES", "Farming for Dummies"},
        {"mana_disintegrator_count", "MANA_DISINTEGRATOR", "Mana Disintegrator"},
        {"wet_book_count", "WET_BOOK", "Wet Book"},
        {"jalapeno_count", "JALAPENO_BOOK", "Jalapeno Book"},
    };

    /** Data keys that mean one applied item. */
    private static final String[][] FLAGS = {
        {"stats_book", "BOOK_OF_STATS", "Book of Stats"},
        {"divan_powder_coating", "DIVAN_POWDER_COATING", "Divan Powder Coating"},
        {"ethermerge", "ETHERWARP_MERGER", "Etherwarp Merger"},
        {"ethermerge", "ETHERWARP_CONDUIT", "Etherwarp Conduit"},
    };

    /** Drill/rod parts: old format is a lower-case id string, new format is {id: ...} or {part: ...}. */
    private static final String[] PART_KEYS = {
        "drill_part_upgrade_module", "drill_part_fuel_tank", "drill_part_engine",
        "upgrade_module", "fuel_tank", "engine", "line", "hook", "sinker",
    };

    public static void collect(Map<String, Object> data, ParsedItem item, PriceTable prices, Reforges reforges,
                               List<Estimate.Part> parts) {
        if (data == null || data.isEmpty()) return;
        String id = item.skyblockId();

        reforge(data, item, prices, reforges, parts);
        gems(data, id, prices, parts);

        Object scrolls = data.get("ability_scroll");
        if (scrolls instanceof List<?> list) {
            for (Object s : list) if (s instanceof String sid) add(parts, pretty(sid), prices.anyPrice(sid), 1);
        }
        if (data.get("power_ability_scroll") instanceof String ps) add(parts, pretty(ps), prices.anyPrice(ps), 1);
        if (data.get("talisman_enrichment") instanceof String en) {
            String eid = "TALISMAN_ENRICHMENT_" + en.toUpperCase(Locale.ROOT);
            add(parts, "Enrichment " + pretty(en), prices.anyPrice(eid), 1);
        }

        for (String[] c : COUNTED) {
            int n = intOf(data.get(c[0]));
            if (n > 0) add(parts, c[2] + (n > 1 ? " x" + n : ""), prices.anyPrice(c[1]), n);
        }
        for (String[] f : FLAGS) {
            if (!data.containsKey(f[0])) continue;
            // stats_book holds a kill counter (can be 0); the others are 1 when applied.
            if (f[0].equals("stats_book") || intOf(data.get(f[0])) != 0) add(parts, f[2], prices.anyPrice(f[1]), 1);
        }

        java.util.Set<String> seenParts = new java.util.HashSet<>();
        for (String key : PART_KEYS) {
            Object v = data.get(key);
            String pid = null;
            if (v instanceof String s) pid = s;
            else if (v instanceof Map<?, ?> m) {
                Object x = m.containsKey("id") ? m.get("id") : m.get("part");
                if (x instanceof String s) pid = s;
            }
            if (pid == null || pid.isBlank()) continue;
            pid = pid.toUpperCase(Locale.ROOT);
            if (seenParts.add(pid)) add(parts, pretty(pid), prices.anyPrice(pid), 1);
        }

        if (!id.equals("RUNE") && !id.equals("UNIQUE_RUNE") && data.get("runes") instanceof Map<?, ?> runes) {
            for (Map.Entry<?, ?> r : runes.entrySet()) {
                int lvl = intOf(r.getValue());
                String key = "RUNE:" + r.getKey() + ":" + lvl;
                add(parts, pretty(String.valueOf(r.getKey())) + " Rune " + lvl, prices.lowestBin(key), 1);
            }
        }
    }

    /** Pet: base price from comparable pets, plus held item and pet skin. */
    public static boolean pet(Map<String, Object> data, ParsedItem item, int count, PriceTable prices,
                              List<Estimate.Part> parts) {
        if (!(data != null && data.get("petInfo") instanceof Map<?, ?> info)) return false;
        String type = String.valueOf(info.get("type"));
        String tier = String.valueOf(info.get("tier"));
        int level = Math.max(1, item.petLevel());
        OptionalDouble base = prices.petPrice(type, tier, level);
        String label = "Pet (cheapest " + pretty(tier) + " Lvl " + level + "+)";
        parts.add(new Estimate.Part(base.isPresent() ? label : label + " no price data",
                base.isPresent() ? base.getAsDouble() * count : 0));
        if (info.get("heldItem") instanceof String held) add(parts, "Held: " + pretty(held), prices.anyPrice(held), 1);
        if (info.get("skin") instanceof String skin) {
            String sid = "PET_SKIN_" + skin;
            add(parts, "Pet Skin " + pretty(skin), prices.anyPrice(sid), 1);
        }
        return true;
    }

    private static void reforge(Map<String, Object> data, ParsedItem item, PriceTable prices, Reforges reforges,
                                List<Estimate.Part> parts) {
        if (!(data.get("modifier") instanceof String mod)) return;
        reforges.get(mod.toLowerCase(Locale.ROOT)).ifPresent(r -> {
            add(parts, "Reforge stone (" + pretty(mod) + ")", prices.anyPrice(r.stoneId()), 1);
            Double cost = item.rarity() == null ? null : r.applyCostByRarity().get(item.rarity());
            if (cost != null && cost > 0) parts.add(new Estimate.Part("Reforge apply cost", cost));
        });
    }

    /**
     * gems looks like {"JASPER_0": "PERFECT", "COMBAT_0": {"quality": "FINE"}, "COMBAT_0_gem": "ONYX",
     * "unlocked_slots": ["COMBAT_0"]}. Typed slots take the gem type from the slot name.
     */
    private static void gems(Map<String, Object> data, String id, PriceTable prices, List<Estimate.Part> parts) {
        if (!(data.get("gems") instanceof Map<?, ?> gems)) return;
        for (Map.Entry<?, ?> e : gems.entrySet()) {
            String slot = String.valueOf(e.getKey());
            if (slot.equals("unlocked_slots") || slot.endsWith("_gem")) continue;
            String quality = e.getValue() instanceof String s ? s
                    : e.getValue() instanceof Map<?, ?> m && m.get("quality") instanceof String q ? q : null;
            if (quality == null) continue;
            String type = gems.get(slot + "_gem") instanceof String g ? g : slot.replaceAll("_\\d+$", "");
            String gemId = quality.toUpperCase(Locale.ROOT) + "_" + type.toUpperCase(Locale.ROOT) + "_GEM";
            add(parts, pretty(quality) + " " + pretty(type) + " Gemstone", prices.anyPrice(gemId), 1);
        }

        if (!(gems.get("unlocked_slots") instanceof List<?> unlocked) || unlocked.isEmpty()) return;
        List<GemSlot> slots = prices.gemSlots(id);
        double coins = 0;
        java.util.Map<String, Integer> items = new java.util.LinkedHashMap<>();
        for (Object u : unlocked) {
            String name = String.valueOf(u);
            int idx = name.lastIndexOf('_');
            if (idx < 0) continue;
            String type = name.substring(0, idx);
            int n;
            try { n = Integer.parseInt(name.substring(idx + 1)); } catch (NumberFormatException ex) { continue; }
            int seen = 0;
            for (GemSlot s : slots) {
                if (!s.type().equals(type)) continue;
                if (seen++ == n) {
                    coins += s.coins();
                    for (UpgradeCost c : s.items()) items.merge(c.itemId(), c.amount(), Integer::sum);
                    break;
                }
            }
        }
        if (coins > 0) parts.add(new Estimate.Part("Gem slot unlocks (coins)", coins));
        for (Map.Entry<String, Integer> e : items.entrySet()) {
            add(parts, "Gem slot unlocks: " + pretty(e.getKey()) + " x" + e.getValue(), prices.anyPrice(e.getKey()), e.getValue());
        }
    }

    static void add(List<Estimate.Part> parts, String label, OptionalDouble price, int qty) {
        if (price.isPresent()) parts.add(new Estimate.Part(label, price.getAsDouble() * qty));
        else parts.add(new Estimate.Part(label + " (no price)", 0));
    }

    static int intOf(Object o) {
        if (o instanceof Number n) return n.intValue();
        if (o instanceof String s) try { return Integer.parseInt(s.trim()); } catch (NumberFormatException ignored) { }
        return 0;
    }

    static String pretty(String id) {
        StringBuilder sb = new StringBuilder();
        for (String w : id.toLowerCase(Locale.ROOT).split("[_ ]")) {
            if (w.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }
}
