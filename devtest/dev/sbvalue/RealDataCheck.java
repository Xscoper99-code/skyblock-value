package dev.sbvalue;

import dev.sbvalue.core.*;
import java.nio.file.*;
import java.util.*;

/**
 * Compares tooltip parsing with Hypixel's own item data for real auctions.
 * Input: TSV of id, upgrade_level, art_of_war, art_of_peace, hot_potato_count, rarity_upgrades,
 * skin, enchant count, tooltip lines joined by \u0001, dye id.
 */
public class RealDataCheck {
    public static void main(String[] args) throws Exception {
        Map<String, int[]> score = new LinkedHashMap<>();   // field -> [checked, wrong]
        Map<String, List<String>> examples = new HashMap<>();
        for (String row : Files.readAllLines(Path.of(args[0]))) {
            String[] f = row.split("\t", -1);
            List<TooltipLine> lines = Arrays.stream(f[8].split("\u0001", -1)).map(TooltipLine::plain).toList();
            ParsedItem p = TooltipParser.parse(f[0], f[6].isEmpty() ? null : f[6], lines);
            int hpb = Integer.parseInt(f[4]);
            cmp(score, examples, "stars+master", p.stars() + p.masterStars(), Integer.parseInt(f[1]), f);
            cmp(score, examples, "art of war", p.artOfWar(), Integer.parseInt(f[2]), f);
            cmp(score, examples, "art of peace", p.artOfPeace(), Integer.parseInt(f[3]), f);
            cmp(score, examples, "potato books", p.hotPotatoBooks() + p.fumingBooks(), hpb, f);
            cmp(score, examples, "recomb", p.recombobulated() ? 1 : 0, Integer.parseInt(f[5]), f);
            cmp(score, examples, "dye", Objects.toString(p.dyeId(), ""), f[9], f);
            cmp(score, examples, "skin name shown", p.skinName() != null ? 1 : 0, f[6].isEmpty() ? 0 : 1, f);
        }
        score.forEach((k, v) -> System.out.printf("%-16s %6d items, %5d wrong (%.2f%% correct)%n", k, v[0], v[1], 100.0 * (v[0] - v[1]) / v[0]));
        examples.forEach((k, v) -> { System.out.println("--- " + k); v.forEach(System.out::println); });
    }

    static void cmp(Map<String, int[]> score, Map<String, List<String>> ex, String field, int got, int want, String[] f) {
        cmp(score, ex, field, String.valueOf(got), String.valueOf(want), f);
    }

    static void cmp(Map<String, int[]> score, Map<String, List<String>> ex, String field, String got, String want, String[] f) {
        int[] s = score.computeIfAbsent(field, k -> new int[2]);
        s[0]++;
        if (!got.equals(want)) {
            s[1]++;
            List<String> l = ex.computeIfAbsent(field, k -> new ArrayList<>());
            if (l.size() < 4) l.add("  " + f[0] + " got " + got + " want " + want + " | " + f[8].replace("\u0001", " / ").substring(0, Math.min(260, f[8].length())));
        }
    }
}
