package dev.sbvalue.core;

import java.util.List;

/** One tooltip line, split into styled segments. Keeps only what the parser needs. */
public record TooltipLine(List<Segment> segments) {

    /** A run of text with one style. rgb is null when the text has no colour. */
    public record Segment(String text, Integer rgb, boolean obfuscated) { }

    public static TooltipLine plain(String text) {
        return new TooltipLine(LegacyText.split(text, null, false));
    }

    public String plain() {
        StringBuilder sb = new StringBuilder();
        for (Segment s : segments) sb.append(s.text());
        return sb.toString();
    }
}
