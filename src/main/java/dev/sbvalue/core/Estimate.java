package dev.sbvalue.core;

import java.util.List;

public record Estimate(double total, List<Part> parts, String note) {

    /** Groups shown in the breakdown panel, in display order. */
    public enum Section {
        ITEM("Item"),
        ENCHANTMENTS("Enchantments"),
        STARS("Stars"),
        UPGRADES("Upgrades"),
        GEMSTONES("Gemstones"),
        COSMETICS("Cosmetics");

        public final String title;

        Section(String title) { this.title = title; }
    }

    /**
     * One priced component. rarity is a SkyBlock rarity name (e.g. "LEGENDARY") or one of
     * ENCHANT, ULTIMATE_ENCHANT, COINS; null when unknown. priced is false when no price was found.
     */
    public record Part(String label, double coins, Section section, String rarity, boolean priced) {
        public Part(String label, double coins) {
            this(label, coins, Section.UPGRADES, null, coins > 0);
        }
    }
}
