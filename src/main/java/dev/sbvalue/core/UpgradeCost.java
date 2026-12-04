package dev.sbvalue.core;

/** One ingredient of a star upgrade. itemId is a Bazaar/auction id, e.g. ESSENCE_WITHER or HALLOWED_SKULL. */
public record UpgradeCost(String itemId, int amount) { }
