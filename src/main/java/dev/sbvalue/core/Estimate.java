package dev.sbvalue.core;

import java.util.List;

public record Estimate(double total, List<Part> parts, String note) {
    public record Part(String label, double coins) { }
}
