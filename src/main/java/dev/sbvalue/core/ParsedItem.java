package dev.sbvalue.core;

import java.util.Map;

/** What the parser could read off an item's tooltip. */
public record ParsedItem(
        String skyblockId,
        String name,
        String rarity,
        boolean recombobulated,
        int hotPotatoBooks,
        int fumingBooks,
        /** Essence stars (1-10), not counting master stars. */
        int stars,
        int masterStars,
        int artOfWar,
        int artOfPeace,
        /** Applied skin's item id, or null. */
        String skinId,
        /** Skin name as shown in the tooltip, or null. */
        String skinName,
        /** Applied dye's item id (e.g. DYE_PASTEL_SKY), or null. */
        String dyeId,
        Map<String, Integer> enchants,
        /** Pet level from "[Lvl N]" in the name, or 0. */
        int petLevel) { }
