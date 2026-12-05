package dev.sbvalue.core;

import dev.sbvalue.core.Estimate.Section;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;

import static dev.sbvalue.core.Parts.add;
import static dev.sbvalue.core.Parts.coins;
import static dev.sbvalue.core.Parts.pretty;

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

        if (data.get("ability_scroll") instanceof List<?> list) {
            for (Object s : list) {
                if (s instanceof String sid) add(parts, prices, Section.UPGRADES, pretty(sid), sid, prices.anyPrice(sid), 1);
            }
        }
        if (data.get("power_ability_scroll") instanceof String ps) {
            add(parts, prices, Section.UPGRADES, pretty(ps), ps, prices.anyPrice(ps), 1);
        }
        if (data.get("talisman_enrichment") instanceof String en) {
            String eid = "TALISMAN_ENRICHMENT_" + en.toUpperCase(Locale.ROOT);
            add(parts, prices, Section.UPGRADES, pretty(en) + " Enrichment", eid, prices.anyPrice(eid), 1);
        }

        for (String[] c : COUNTED) {
            int n = intOf(data.get(c[0]));
            if (n > 0) add(parts, prices, Section.UPGRADES, c[2] + (n > 1 ? " x" + n : ""), c[1], prices.anyPrice(c[1]), n);
        }
        for (String[] f : FLAGS) {
            if (!data.containsKey(f[0])) continue;
            // stats_book holds a kill counter (can be 0); the others are 1 when applied.
            if (f[0].equals("stats_book") || intOf(data.get(f[0])) != 0) {
                add(parts, prices, Section.UPGRADES, f[2], f[1], prices.anyPrice(f[1]), 1);
            }
        }

        Set<String> seenParts = new HashSet<>();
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
            if (seenParts.add(pid)) add(parts, prices, Section.UPGRADES, pretty(pid), pid, prices.anyPrice(pid), 1);
        }

        if (!id.equals("RUNE") && !id.equals("UNIQUE_RUNE") && data.get("runes") instanceof Map<?, ?> runes) {
            for (Map.Entry<?, ?> r : runes.entrySet()) {
                int lvl = intOf(r.getValue());
                String key = "RUNE:" + r.getKey() + ":" + lvl;
                add(parts, prices, Section.COSMETICS, pretty(String.valueOf(r.getKey())) + " Rune " + ValueEstimator.roman(lvl),
                        key, prices.lowestBin(key), 1);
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
        String label = "Pet (cheapest Lvl " + level + "+)";
        parts.add(new Estimate.Part(label, base.isPresent() ? base.getAsDouble() * count : 0,
                Section.ITEM, tier, base.isPresent()));
        if (info.get("heldItem") instanceof String held) {
            add(parts, prices, Section.UPGRADES, "Held: " + pretty(held.replaceFirst("^PET_ITEM_", "")), held,
                    prices.anyPrice(held), 1);
        }
        if (info.get("skin") instanceof String skin) {
            String sid = "PET_SKIN_" + skin;
            add(parts, prices, Section.COSMETICS, pretty(skin) + " Pet Skin", sid, prices.anyPrice(sid), 1);
        }
        return true;
    }

    private static void reforge(Map<String, Object> data, ParsedItem item, PriceTable prices, Reforges reforges,
                                List<Estimate.Part> parts) {
        if (!(data.get("modifier") instanceof String mod)) return;
        reforges.get(mod.toLowerCase(Locale.ROOT)).ifPresent(r -> {
            add(parts, prices, Section.UPGRADES, pretty(r.stoneId()) + " (" + pretty(mod) + ")", r.stoneId(),
                    prices.anyPrice(r.stoneId()), 1);
            Double cost = item.rarity() == null ? null : r.applyCostByRarity().get(item.rarity().replace(' ', '_'));
            if (cost != null) coins(parts, Section.UPGRADES, "Reforge apply cost", cost);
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
            add(parts, prices, Section.GEMSTONES, pretty(quality) + " " + pretty(type) + " Gemstone", gemId,
                    prices.anyPrice(gemId), 1);
        }

        if (!(gems.get("unlocked_slots") instanceof List<?> unlocked) || unlocked.isEmpty()) return;
        List<GemSlot> slots = prices.gemSlots(id);
        double coinCost = 0;
        Map<String, Integer> items = new LinkedHashMap<>();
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
                    coinCost += s.coins();
                    for (UpgradeCost c : s.items()) items.merge(c.itemId(), c.amount(), Integer::sum);
                    break;
                }
            }
        }
        coins(parts, Section.GEMSTONES, "Slot unlocks (coins)", coinCost);
        for (Map.Entry<String, Integer> e : items.entrySet()) {
            add(parts, prices, Section.GEMSTONES, "Slot unlocks: " + pretty(e.getKey().replaceFirst("_GEM$", "")) + " x" + e.getValue(),
                    e.getKey(), prices.anyPrice(e.getKey()), e.getValue());
        }
    }

    static int intOf(Object o) {
        if (o instanceof Number n) return n.intValue();
        if (o instanceof String s) try { return Integer.parseInt(s.trim()); } catch (NumberFormatException ignored) { }
        return 0;
    }
}
