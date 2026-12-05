package dev.sbvalue.core;

import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;

/** Helpers for building breakdown rows. */
final class Parts {
    private Parts() { }

    /** Adds a row priced at qty x price; rarity is looked up from the item id. */
    static void add(List<Estimate.Part> parts, PriceTable prices, Estimate.Section section, String label,
                    String itemId, OptionalDouble price, int qty) {
        String rarity = itemId == null ? null : prices.rarity(itemId).orElse(null);
        if (price.isPresent()) parts.add(new Estimate.Part(label, price.getAsDouble() * qty, section, rarity, true));
        else parts.add(new Estimate.Part(label, 0, section, rarity, false));
    }

    static void coins(List<Estimate.Part> parts, Estimate.Section section, String label, double coins) {
        if (coins > 0) parts.add(new Estimate.Part(label, coins, section, "COINS", true));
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
