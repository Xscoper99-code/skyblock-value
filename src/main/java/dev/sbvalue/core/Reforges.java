package dev.sbvalue.core;

import java.util.Map;
import java.util.Optional;

/** Reforge name (lower case, e.g. "ancient") to the stone that applies it. */
public interface Reforges {
    record Reforge(String stoneId, Map<String, Double> applyCostByRarity) { }

    Optional<Reforge> get(String reforgeName);

    Reforges NONE = name -> Optional.empty();
}
