package dev.sbvalue.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;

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
            String label = "Base (lowest BIN)";
            if (base.isEmpty()) { base = prices.bazaar(id); label = "Base (Bazaar)"; }
            if (base.isPresent()) {
                parts.add(new Estimate.Part(count > 1 ? label + " x" + count : label, base.getAsDouble() * count));
            } else {
                parts.add(new Estimate.Part("Base (no price data)", 0));
            }
        }

        for (Map.Entry<String, Integer> e : item.enchants().entrySet()) {
            OptionalDouble p = enchantPrice(e.getKey(), e.getValue(), prices);
            if (p.isPresent() && p.getAsDouble() > 0) {
                parts.add(new Estimate.Part(e.getKey() + " " + e.getValue(), p.getAsDouble()));
            }
        }

        if (item.recombobulated() && !id.equals("RECOMBOBULATOR_3000")) {
            add(parts, "Recombobulator", prices.bazaar("RECOMBOBULATOR_3000"), 1);
        }
        if (item.hotPotatoBooks() > 0) {
            add(parts, "Hot Potato Book x" + item.hotPotatoBooks(), prices.bazaar("HOT_POTATO_BOOK"),
                    item.hotPotatoBooks());
        }
        if (item.fumingBooks() > 0) {
            add(parts, "Fuming Potato Book x" + item.fumingBooks(), prices.bazaar("FUMING_POTATO_BOOK"),
                    item.fumingBooks());
        }
        if (item.artOfWar() > 0) add(parts, "Art of War" + (item.artOfWar() > 1 ? " x" + item.artOfWar() : ""), prices.bazaar("THE_ART_OF_WAR"), item.artOfWar());
        if (item.artOfPeace() > 0) add(parts, "Art of Peace" + (item.artOfPeace() > 1 ? " x" + item.artOfPeace() : ""), prices.bazaar("THE_ART_OF_PEACE"), item.artOfPeace());
        if (item.skinId() != null) {
            String label = item.skinName() != null ? item.skinName() : "Skin " + item.skinId();
            add(parts, label, prices.anyPrice(item.skinId()), 1);
        }
        if (item.dyeId() != null) add(parts, pretty(item.dyeId()), prices.anyPrice(item.dyeId()), 1);
        addStarCosts(item, prices, parts);
        for (int i = 0; i < item.masterStars() && i < MASTER_STAR_IDS.length; i++) {
            add(parts, "Master Star " + (i + 1), prices.bazaar(MASTER_STAR_IDS[i]), 1);
        }

        ExtraUpgrades.collect(data, item, prices, reforges, parts);

        parts = mergeDuplicates(parts);
        double total = parts.stream().mapToDouble(Estimate.Part::coins).sum();
        return new Estimate(total, parts, null);
    }

    /** Identical parts (e.g. two Perfect Sapphire Gemstones) become one row with "x2". */
    static List<Estimate.Part> mergeDuplicates(List<Estimate.Part> parts) {
        Map<String, double[]> merged = new LinkedHashMap<>(); // label -> [coins, count]
        for (Estimate.Part p : parts) {
            double[] m = merged.computeIfAbsent(p.label(), k -> new double[2]);
            m[0] += p.coins();
            m[1]++;
        }
        List<Estimate.Part> out = new ArrayList<>();
        merged.forEach((label, m) -> out.add(new Estimate.Part(m[1] > 1 ? label + " x" + (int) m[1] : label, m[0])));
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
                    ? pretty(e.getKey().substring(8)) + " Essence x" + e.getValue()
                    : pretty(e.getKey()) + " x" + e.getValue();
            add(parts, label, prices.anyPrice(e.getKey()), e.getValue());
        }
    }

    private static String pretty(String id) {
        StringBuilder sb = new StringBuilder();
        for (String w : id.toLowerCase(Locale.ROOT).split("_")) {
            if (w.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    private static void add(List<Estimate.Part> parts, String label, OptionalDouble price, int qty) {
        if (price.isPresent()) parts.add(new Estimate.Part(label, price.getAsDouble() * qty));
        else parts.add(new Estimate.Part(label + " (no price)", 0));
    }

    /** Bazaar ids look like ENCHANTMENT_SHARPNESS_6 or ENCHANTMENT_ULTIMATE_SOUL_EATER_5. */
    static OptionalDouble enchantPrice(String name, int level, PriceTable prices) {
        String key = name.toUpperCase(Locale.ROOT).replace("'", "").replaceAll("[ \\-]+", "_");
        OptionalDouble p = prices.bazaar("ENCHANTMENT_" + key + "_" + level);
        if (p.isEmpty() && !key.startsWith("ULTIMATE_")) p = prices.bazaar("ENCHANTMENT_ULTIMATE_" + key + "_" + level);
        return p;
    }

    public static String formatCoins(double coins) {
        double abs = Math.abs(coins);
        if (abs >= 1e9) return String.format(Locale.ROOT, "%.2fB", coins / 1e9);
        if (abs >= 1e6) return String.format(Locale.ROOT, "%.2fM", coins / 1e6);
        if (abs >= 1e3) return String.format(Locale.ROOT, "%.1fk", coins / 1e3);
        return String.format(Locale.ROOT, "%.0f", coins);
    }
}
