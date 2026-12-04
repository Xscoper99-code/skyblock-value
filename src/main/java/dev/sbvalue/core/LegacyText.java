package dev.sbvalue.core;

import java.util.ArrayList;
import java.util.List;

/** Splits strings that still contain legacy section-sign colour codes into styled segments. */
public final class LegacyText {
    private LegacyText() { }

    public static final int YELLOW = 0xFFFF55;
    private static final int[] COLORS = {
        0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
        0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF
    };

    public static List<TooltipLine.Segment> split(String text, Integer baseColor, boolean baseObf) {
        List<TooltipLine.Segment> out = new ArrayList<>();
        Integer color = baseColor;
        boolean obf = baseObf;
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '§' && i + 1 < text.length()) {
                if (!cur.isEmpty()) { out.add(new TooltipLine.Segment(cur.toString(), color, obf)); cur.setLength(0); }
                char code = Character.toLowerCase(text.charAt(++i));
                int idx = "0123456789abcdef".indexOf(code);
                if (idx >= 0) { color = COLORS[idx]; obf = false; }   // colour codes reset formatting
                else if (code == 'k') obf = true;
                else if (code == 'r') { color = baseColor; obf = baseObf; }
                continue;
            }
            cur.append(c);
        }
        if (!cur.isEmpty()) out.add(new TooltipLine.Segment(cur.toString(), color, obf));
        return out;
    }
}
