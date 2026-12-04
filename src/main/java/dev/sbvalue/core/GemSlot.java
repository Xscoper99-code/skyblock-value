package dev.sbvalue.core;

import java.util.List;

/** A gemstone slot on an item and what it costs to unlock (coins plus items). */
public record GemSlot(String type, double coins, List<UpgradeCost> items) { }
