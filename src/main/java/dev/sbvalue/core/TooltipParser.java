package dev.sbvalue.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads upgrades off a Hypixel SkyBlock tooltip.
 *
 * Tooltip formats change with Hypixel updates; each rule here fails soft
 * (an unrecognised upgrade is simply not counted).
 */
public final class TooltipParser {
    private TooltipParser() { }

    static final int YELLOW = 0xFFFF55, GOLD = 0xFFAA00, RED = 0xFF5555, PINK = 0xFF55FF;

    private static final Pattern RARITY = Pattern.compile(
            "^(?:a )?(?:SHINY )?(COMMON|UNCOMMON|RARE|EPIC|LEGENDARY|MYTHIC|DIVINE|VERY SPECIAL|SPECIAL|ULTIMATE|ADMIN)\\b.*?(?: a)?$");
    private static final Pattern ENCHANT = Pattern.compile("^([A-Z][A-Za-z' \\-]*?) ([IVXLC]+)$");
    private static final Pattern STAT = Pattern.compile("^(Damage|Defense): [+-][\\d,.]+");
    private static final Pattern PAREN_BONUS = Pattern.compile("\\(\\+(\\d+)\\)");
    private static final Pattern BRACKET_BONUS = Pattern.compile("\\[\\+(\\d+)\\]");
    private static final String MASTER_GLYPHS = "➊➋➌➍➎"; // circled 1..5
    private static final char STAR = '✪';

    public static ParsedItem parse(String skyblockId, List<TooltipLine> lines) {
        return parse(skyblockId, null, lines);
    }

    /** skinId comes from the item's data: the tooltip shows the skin's name, not its id. */
    public static ParsedItem parse(String skyblockId, String skinId, List<TooltipLine> lines) {
        if (lines.isEmpty()) {
            return new ParsedItem(skyblockId, "", null, false, 0, 0, 0, 0, 0, 0, skinId, null, null, Map.of(), 0);
        }
        String name = lines.get(0).plain();

        int masterStars = 0;
        for (int i = 0; i < MASTER_GLYPHS.length(); i++) {
            if (name.indexOf(MASTER_GLYPHS.charAt(i)) >= 0) masterStars = Math.max(masterStars, i + 1);
        }

        String rarity = null;
        boolean recomb = false;
        for (int i = lines.size() - 1; i > 0; i--) {
            TooltipLine line = lines.get(i);
            String text = line.plain().trim();
            Matcher m = RARITY.matcher(text);
            if (m.matches()) {
                rarity = m.group(1);
                boolean firstObf = !line.segments().isEmpty() && line.segments().get(0).obfuscated();
                recomb = firstObf || (text.startsWith("a ") && text.endsWith(" a"));
                break;
            }
        }

        int books = hotPotatoBooks(lines);
        int hpb = Math.min(books, 10);
        int fuming = Math.min(Math.max(books - 10, 0), 5);

        Map<String, Integer> enchants = new LinkedHashMap<>();
        for (int i = 1; i < lines.size(); i++) {
            parseEnchantLine(lines.get(i).plain().trim(), enchants);
        }

        return new ParsedItem(skyblockId, name, rarity, recomb, hpb, fuming, stars(lines.get(0)), masterStars,
                bracketBonus(lines, "Strength", GOLD, 5), bracketBonus(lines, "Health", RED, 40),
                skinId, skinId == null ? null : skinName(lines), dyeId(lines), enchants, petLevel(name));
    }

    /**
     * Gold stars are levels 1-5. Past 5, non-dungeon items recolour stars pink from the left,
     * so each pink star counts twice: pink + 4 gold = 6, five pink = 10.
     * Dungeon items show levels 6-10 as master star glyphs instead (counted separately).
     */
    static int stars(TooltipLine name) {
        int total = 0;
        for (TooltipLine.Segment seg : name.segments()) {
            for (int i = 0; i < seg.text().length(); i++) {
                if (seg.text().charAt(i) != STAR) continue;
                total += (seg.rgb() != null && seg.rgb() == PINK) ? 2 : 1;
            }
        }
        return Math.min(total, 10);
    }

    /**
     * Art of War shows as a gold "[+5]" on Strength; Art of Peace as a red "[+40]" on Health
     * ("[+80]" when applied twice). Returns how many were applied.
     */
    static int bracketBonus(List<TooltipLine> lines, String stat, int color, int perUnit) {
        for (TooltipLine line : lines) {
            if (!line.plain().trim().startsWith(stat + ":")) continue;
            boolean anyColor = false;
            for (TooltipLine.Segment seg : line.segments()) {
                if (seg.rgb() != null) anyColor = true;
                if (seg.rgb() != null && seg.rgb() == color) {
                    Matcher m = BRACKET_BONUS.matcher(seg.text());
                    if (m.find()) return Math.max(1, Integer.parseInt(m.group(1)) / perUnit);
                }
            }
            if (!anyColor) {
                Matcher m = BRACKET_BONUS.matcher(line.plain());
                if (m.find()) return Math.max(1, Integer.parseInt(m.group(1)) / perUnit);
            }
            return 0;
        }
        return 0;
    }

    private static final Pattern PET_LEVEL = Pattern.compile("\\[Lvl (\\d+)]");

    static int petLevel(String name) {
        Matcher m = PET_LEVEL.matcher(name);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    /** An applied dye shows as e.g. "✿ Pastel Sky Dyed", whose item id is DYE_PASTEL_SKY. */
    static String dyeId(List<TooltipLine> lines) {
        for (int i = 1; i < lines.size(); i++) {
            String text = lines.get(i).plain().trim();
            if (!text.startsWith("\u273F") || !text.endsWith(" Dyed")) continue;
            String name = text.substring(1, text.length() - " Dyed".length()).trim();
            String id = name.toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_+|_+$", "");
            return id.isEmpty() ? null : "DYE_" + id;
        }
        return null;
    }

    /** An applied skin is named on the first lore line, e.g. "Paladin Skin". */
    static String skinName(List<TooltipLine> lines) {
        if (lines.size() < 2) return null;
        String text = lines.get(1).plain().trim();
        return text.endsWith(" Skin") ? text : null;
    }

    /**
     * Hot Potato and Fuming books add +2 Damage (weapons) or +2 Defense (armour) each,
     * shown as a yellow "(+N)" on the stat line. Reforge bonuses are blue, gemstone
     * bonuses pink and dungeon bonuses dark grey, so colour separates them.
     */
    static int hotPotatoBooks(List<TooltipLine> lines) {
        for (String stat : new String[] {"Damage", "Defense"}) {
            for (TooltipLine line : lines) {
                String text = line.plain().trim();
                Matcher sm = STAT.matcher(text);
                if (!sm.find() || !sm.group(1).equals(stat)) continue;
                boolean anyColor = false;
                for (TooltipLine.Segment seg : line.segments()) {
                    if (seg.rgb() != null) anyColor = true;
                    if (seg.rgb() != null && seg.rgb() == YELLOW) {
                        Matcher m = PAREN_BONUS.matcher(seg.text());
                        if (m.find()) return Integer.parseInt(m.group(1)) / 2;
                    }
                }
                if (!anyColor) {
                    Matcher m = Pattern.compile("^" + stat + ": [+-][\\d,.]+ \\(\\+(\\d+)\\)").matcher(text);
                    if (m.find()) return Integer.parseInt(m.group(1)) / 2;
                }
                return 0;
            }
        }
        return 0;
    }

    static void parseEnchantLine(String text, Map<String, Integer> out) {
        if (text.isEmpty()) return;
        String[] tokens = text.split(",\\s*");
        Map<String, Integer> found = new LinkedHashMap<>();
        for (String token : tokens) {
            Matcher m = ENCHANT.matcher(token.trim());
            if (!m.matches()) return; // every token must look like an enchant, or it's not an enchant line
            int level = roman(m.group(2));
            if (level <= 0 || level > 10) return;
            found.put(m.group(1), level);
        }
        out.putAll(found);
    }

    static int roman(String s) {
        int total = 0, prev = 0;
        for (int i = s.length() - 1; i >= 0; i--) {
            int v = switch (s.charAt(i)) {
                case 'I' -> 1; case 'V' -> 5; case 'X' -> 10; case 'L' -> 50; case 'C' -> 100;
                default -> 0;
            };
            total += v < prev ? -v : v;
            prev = Math.max(prev, v);
        }
        return total;
    }
}
