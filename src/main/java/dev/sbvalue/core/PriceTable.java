package dev.sbvalue.core;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

public interface PriceTable {
    /** Instant-buy price of one unit on the Bazaar, or empty if not a Bazaar product. */
    OptionalDouble bazaar(String productId);

    /** Cheapest Buy-It-Now auction, or empty if none known. Runes use keys like RUNE:JERRY:3. */
    OptionalDouble lowestBin(String itemId);

    /** Star upgrade costs per tier (index 0 = 1st star), from Hypixel's item list. */
    List<List<UpgradeCost>> upgradeCosts(String itemId);

    /** Gemstone slots in item order, from Hypixel's item list. */
    default List<GemSlot> gemSlots(String itemId) { return List.of(); }

    /** Cheapest BIN pet of this type and rarity at this level or higher. */
    default OptionalDouble petPrice(String type, String tier, int level) { return OptionalDouble.empty(); }

    /** The item's base rarity (e.g. "LEGENDARY"), from Hypixel's item list or auction listings. */
    default Optional<String> rarity(String itemId) { return Optional.empty(); }

    boolean isLoaded();

    /** Bazaar first, then lowest BIN. */
    default OptionalDouble anyPrice(String id) {
        OptionalDouble p = bazaar(id);
        return p.isPresent() ? p : lowestBin(id);
    }
}
