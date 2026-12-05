package dev.sbvalue.core;

import dev.sbvalue.core.Estimate.Section;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;

import static dev.sbvalue.core.Parts.add;
import static dev.sbvalue.core.Parts.pretty;

public final class ValueEstimator {
    private ValueEstimator() { }

    private static final String[] MASTER_STAR_IDS =
            {"FIRST_MASTER_STAR", "SECOND_MASTER_STAR", "THIRD_MASTER_STAR", "FOURTH_MASTER_STAR", "FIFTH_MASTER_STAR"};

    public static Estimate estimate(ParsedItem item, int count, PriceTable prices) {
        return estimate(item, Map.of(), count, prices, Reforges.NONE);
    }

    /**
     * Full price for everything: lowest BIN for the item, Bazaar instant-buy (else lowest BIN)
     * for every upgrade, coin costs as spent. data is the item's custom_data as plain maps.
     */
    public static Estimate estimate(ParsedItem item, Map<String, Object> data, int count, PriceTable prices,
                                    Reforges reforges) {
        List<Estimate.Part> parts = new ArrayList<>();
        String id = item.skyblockId();

        boolean isPet = id.equals("PET") && ExtraUpgrades.pet(data, item, count, prices, parts);
        if (id.equals("PET") && !isPet) return new Estimate(0, parts, "Pet data missing");

        boolean isBook = id.equals("ENCHANTED_BOOK");
        if (!isBook && !isPet) {
            OptionalDouble base = prices.lowestBin(id);
            String label = "Base item (lowest BIN)";
            if (base.isEmpty()) { base = prices.bazaar(id); label = "Base item (Bazaar)"; }
            if (count > 1) label += " x" + count;
            String rarity = item.rarity() != null ? item.rarity().replace(' ', '_') : prices.rarity(id).orElse(null);
            parts.add(base.isPresent()
                    ? new Estimate.Part(label, base.getAsDouble() * count, Section.ITEM, rarity, true)
                    : new Estimate.Part("Base item", 0, Section.ITEM, rarity, false));
        }

        for (Map.Entry<String, Integer> e : item.enchants().entrySet()) {
            String key = enchantKey(e.getKey(), e.getValue(), prices);
            if (key == null) continue;
            OptionalDouble p = prices.bazaar(key);
            if (p.getAsDouble() <= 0) continue;
            String rarity = key.startsWith("ENCHANTMENT_ULTIMATE_") ? "ULTIMATE_ENCHANT" : "ENCHANT";
            parts.add(new Estimate.Part(e.getKey() + " " + roman(e.getValue()), p.getAsDouble(),
                    Section.ENCHANTMENTS, rarity, true));
        }

        if (item.recombobulated() && !id.equals("RECOMBOBULATOR_3000")) {
            add(parts, prices, Section.UPGRADES, "Recombobulator 3000", "RECOMBOBULATOR_3000",
                    prices.bazaar("RECOMBOBULATOR_3000"), 1);
        }
        if (item.hotPotatoBooks() > 0) {
            add(parts, prices, Section.UPGRADES, "Hot Potato Book x" + item.hotPotatoBooks(), "HOT_POTATO_BOOK",
                    prices.bazaar("HOT_POTATO_BOOK"), item.hotPotatoBooks());
        }
        if (item.fumingBooks() > 0) {
            add(parts, prices, Section.UPGRADES, "Fuming Potato Book x" + item.fumingBooks(), "FUMING_POTATO_BOOK",
                    prices.bazaar("FUMING_POTATO_BOOK"), item.fumingBooks());
        }
        if (item.artOfWar() > 0) {
            add(parts, prices, Section.UPGRADES, "The Art of War" + (item.artOfWar() > 1 ? " x" + item.artOfWar() : ""),
                    "THE_ART_OF_WAR", prices.bazaar("THE_ART_OF_WAR"), item.artOfWar());
        }
        if (item.artOfPeace() > 0) {
            add(parts, prices, Section.UPGRADES, "The Art of Peace" + (item.artOfPeace() > 1 ? " x" + item.artOfPeace() : ""),
                    "THE_ART_OF_PEACE", prices.bazaar("THE_ART_OF_PEACE"), item.artOfPeace());
        }
        if (item.skinId() != null) {
            String label = item.skinName() != null ? item.skinName() : pretty(item.skinId()) + " Skin";
            add(parts, prices, Section.COSMETICS, label, item.skinId(), prices.anyPrice(item.skinId()), 1);
        }
        if (item.dyeId() != null) {
            add(parts, prices, Section.COSMETICS, pretty(item.dyeId().substring(4)) + " Dye", item.dyeId(),
                    prices.anyPrice(item.dyeId()), 1);
        }
        addStarCosts(item, prices, parts);
        addMasterStars(item, prices, parts);

        ExtraUpgrades.collect(data, item, prices, reforges, parts);

        parts = mergeDuplicates(parts);
        double total = parts.stream().mapToDouble(Estimate.Part::coins).sum();
        return new Estimate(total, parts, null);
    }

    /** All master stars as one row. */
    private static void addMasterStars(ParsedItem item, PriceTable prices, List<Estimate.Part> parts) {
        int n = Math.min(item.masterStars(), MASTER_STAR_IDS.length);
        if (n == 0) return;
        double sum = 0;
        boolean allPriced = true;
        for (int i = 0; i < n; i++) {
            OptionalDouble p = prices.bazaar(MASTER_STAR_IDS[i]);
            if (p.isPresent()) sum += p.getAsDouble(); else allPriced = false;
        }
        String rarity = prices.rarity(MASTER_STAR_IDS[n - 1]).orElse(null);
        String label = "Master Stars x" + n + (allPriced ? "" : " (some unpriced)");
        parts.add(new Estimate.Part(label, sum, Section.STARS, rarity, sum > 0));
    }

    /** Identical parts (e.g. two Perfect Sapphire Gemstones) become one row with "x2". */
    static List<Estimate.Part> mergeDuplicates(List<Estimate.Part> parts) {
        Map<String, List<Estimate.Part>> merged = new LinkedHashMap<>();
        for (Estimate.Part p : parts) merged.computeIfAbsent(p.label(), k -> new ArrayList<>()).add(p);
        List<Estimate.Part> out = new ArrayList<>();
        merged.forEach((label, list) -> {
            Estimate.Part first = list.get(0);
            double coins = list.stream().mapToDouble(Estimate.Part::coins).sum();
            out.add(new Estimate.Part(list.size() > 1 ? label + " x" + list.size() : label, coins,
                    first.section(), first.rarity(), list.stream().allMatch(Estimate.Part::priced)));
        });
        return out;
    }

    /** Sums the essence and items for every star applied, each at full price. */
    private static void addStarCosts(ParsedItem item, PriceTable prices, List<Estimate.Part> parts) {
        List<List<UpgradeCost>> tiers = prices.upgradeCosts(item.skyblockId());
        int n = Math.min(item.stars(), tiers.size());
        if (n == 0) return;
        Map<String, Integer> totals = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            for (UpgradeCost c : tiers.get(i)) totals.merge(c.itemId(), c.amount(), Integer::sum);
        }
        for (Map.Entry<String, Integer> e : totals.entrySet()) {
            String label = e.getKey().startsWith("ESSENCE_")
                    ? pretty(e.getKey().substring(8)) + " Essence x" + String.format(Locale.ROOT, "%,d", e.getValue())
                    : pretty(e.getKey()) + " x" + e.getValue();
            add(parts, prices, Section.STARS, label, e.getKey(), prices.anyPrice(e.getKey()), e.getValue());
        }
    }

    /** Bazaar ids look like ENCHANTMENT_SHARPNESS_6 or ENCHANTMENT_ULTIMATE_SOUL_EATER_5. */
    static String enchantKey(String name, int level, PriceTable prices) {
        String key = name.toUpperCase(Locale.ROOT).replace("'", "").replaceAll("[ \\-]+", "_");
        String plain = "ENCHANTMENT_" + key + "_" + level;
        if (prices.bazaar(plain).isPresent()) return plain;
        String ult = "ENCHANTMENT_ULTIMATE_" + key + "_" + level;
        if (!key.startsWith("ULTIMATE_") && prices.bazaar(ult).isPresent()) return ult;
        return null;
    }

    static OptionalDouble enchantPrice(String name, int level, PriceTable prices) {
        String key = enchantKey(name, level, prices);
        return key == null ? OptionalDouble.empty() : prices.bazaar(key);
    }

    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

    static String roman(int n) {
        return n >= 1 && n < ROMAN.length ? ROMAN[n] : String.valueOf(n);
    }

    public static String formatCoins(double coins) {
        double abs = Math.abs(coins);
        if (abs >= 1e9) return String.format(Locale.ROOT, "%.2fB", coins / 1e9);
        if (abs >= 1e6) return String.format(Locale.ROOT, "%.2fM", coins / 1e6);
        if (abs >= 1e3) return String.format(Locale.ROOT, "%.1fk", coins / 1e3);
        return String.format(Locale.ROOT, "%.0f", coins);
    }
}
