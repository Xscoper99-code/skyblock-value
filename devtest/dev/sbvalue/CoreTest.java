package dev.sbvalue;

import dev.sbvalue.core.*;
import java.util.*;

/** Plain-Java checks for the parser and estimator (no Minecraft needed). Run: devtest/run.sh */
public class CoreTest {
    static int failures = 0;
    static void check(String what, Object got, Object want) {
        if (!Objects.equals(got, want)) { failures++; System.out.println("FAIL " + what + ": got " + got + ", want " + want); }
        else System.out.println("ok   " + what);
    }
    static List<TooltipLine> lines(String... s) { return Arrays.stream(s).map(TooltipLine::plain).toList(); }

    static class FakePrices implements PriceTable {
        Map<String, Double> bz = new HashMap<>(), bin = new HashMap<>();
        public OptionalDouble bazaar(String id) { return bz.containsKey(id) ? OptionalDouble.of(bz.get(id)) : OptionalDouble.empty(); }
        public OptionalDouble lowestBin(String id) { return bin.containsKey(id) ? OptionalDouble.of(bin.get(id)) : OptionalDouble.empty(); }
        Map<String, List<List<UpgradeCost>>> costs = new HashMap<>();
        public List<List<UpgradeCost>> upgradeCosts(String id) { return costs.getOrDefault(id, List.of()); }
        public boolean isLoaded() { return true; }
    }

    public static void main(String[] args) {
        List<TooltipLine> hyp = lines(
            "§6Withered Hyperion §6✪✪✪✪✪§c➋",
            "§7Gear Score: §d1200",
            "§7Damage: §c+270 §e(+20) §9(Withered +40) §8(+405)",
            "§7Strength: §c+150 §e(+20) §9(Withered +60)",
            "",
            "§d§lUltimate Wise V§9, Sharpness VII§9, Critical VI",
            "§9Ender Slayer VII§9, Giant Killer VI",
            "",
            "§6Ability: Wither Impact §e§lRIGHT CLICK",
            "§d§l§ka§r §d§lMYTHIC DUNGEON SWORD §d§l§ka");
        ParsedItem p = TooltipParser.parse("HYPERION", hyp);
        check("rarity", p.rarity(), "MYTHIC");
        check("recomb", p.recombobulated(), true);
        check("hpb", p.hotPotatoBooks(), 10);
        check("fuming", p.fumingBooks(), 0);
        check("stars", p.stars(), 5);
        check("master stars", p.masterStars(), 2);
        check("enchants", p.enchants().toString(),
              "{Ultimate Wise=5, Sharpness=7, Critical=6, Ender Slayer=7, Giant Killer=6}");

        // Fuming: (+30) -> 15 books. Reforge but no recomb, no dungeon stat.
        ParsedItem armor = TooltipParser.parse("SUPERIOR_DRAGON_CHESTPLATE", lines(
            "§6Ancient Superior Dragon Chestplate",
            "§7Defense: §a+190 §e(+30) §9(Ancient +7)",
            "§7Health: §a+200 §e(+60)",
            "§9Protection VI§9, Growth VI",
            "§6§lLEGENDARY CHESTPLATE"));
        check("armor recomb", armor.recombobulated(), false);
        check("armor hpb", armor.hotPotatoBooks(), 10);
        check("armor fuming", armor.fumingBooks(), 5);
        check("armor rarity", armor.rarity(), "LEGENDARY");

        // Dungeon grey "(+N)" alone must not count as HPB.
        ParsedItem grey = TooltipParser.parse("X", lines("Item", "§7Damage: §c+100 §8(+150)", "§fCOMMON"));
        check("grey dungeon bonus ignored", grey.hotPotatoBooks(), 0);

        // Non-enchant lines are ignored.
        ParsedItem noise = TooltipParser.parse("X", lines("Item", "Gemstone Slots", "Mana Cost: 50", "Tier IV", "COMMON"));
        check("no false enchants", noise.enchants().toString(), "{Tier=4}");

        FakePrices fp = new FakePrices();
        fp.bin.put("HYPERION", 1_000_000_000.0);
        fp.bz.put("ENCHANTMENT_ULTIMATE_WISE_5", 1_000_000.0);
        fp.bz.put("ENCHANTMENT_SHARPNESS_7", 10_000_000.0);
        fp.bz.put("RECOMBOBULATOR_3000", 7_000_000.0);
        fp.bz.put("HOT_POTATO_BOOK", 80_000.0);
        fp.bz.put("FIRST_MASTER_STAR", 2_000_000.0);
        fp.bz.put("SECOND_MASTER_STAR", 5_000_000.0);
        Estimate e = ValueEstimator.estimate(p, 1, fp);
        double want = 1e9 + 1e6 + 1e7 + 7e6 + 800_000 + 2e6 + 5e6;
        check("total", Math.round(e.total()), Math.round(want));
        check("format", ValueEstimator.formatCoins(e.total()), "1.03B");
        e.parts().forEach(x -> System.out.println("     " + x.label() + " = " + ValueEstimator.formatCoins(x.coins())));

        // Ragnarock-style: 10 levels shown as five pink stars; Art of War; skin; star costs.
        ParsedItem rag = TooltipParser.parse("RAGNAROCK_AXE", "SOME_SKIN", lines(
            "\u00a75Withered Ragnarock \u00a7d\u272A\u272A\u272A\u272A\u272A",
            "\u00a77\u00a78Fancy Axe Skin",
            "\u00a78\u273F Pastel Sky Dyed",
            "\u00a77Strength: \u00a7c+316 \u00a7e(+30) \u00a76[+5] \u00a79(+153) \u00a7d(+8)",
            "\u00a76\u00a7lLEGENDARY LONGSWORD"));
        check("pink stars", rag.stars(), 10);
        check("art of war", rag.artOfWar(), 1);
        check("no art of peace", rag.artOfPeace(), 0);
        check("skin name", rag.skinName(), "Fancy Axe Skin");
        check("dye", rag.dyeId(), "DYE_PASTEL_SKY");
        check("no dye", p.dyeId(), null);
        check("mixed stars", TooltipParser.parse("X", lines("\u00a7dA \u00a7d\u272A\u00a76\u272A\u272A\u272A\u272A", "COMMON")).stars(), 6);
        check("art of peace", TooltipParser.parse("X", lines("Chest", "\u00a77Health: \u00a7c+393 \u00a7e(+60) \u00a7c[+40] \u00a79(+7)", "COMMON")).artOfPeace(), 1);
        fp.costs.put("RAGNAROCK_AXE", List.of(
            List.of(new UpgradeCost("ESSENCE_CRIMSON", 100), new UpgradeCost("HALLOWED_SKULL", 2)),
            List.of(new UpgradeCost("ESSENCE_CRIMSON", 250), new UpgradeCost("HALLOWED_SKULL", 4))));
        fp.bz.put("ESSENCE_CRIMSON", 1000.0); fp.bz.put("HALLOWED_SKULL", 20000.0);
        fp.bz.put("THE_ART_OF_WAR", 20e6); fp.bin.put("SOME_SKIN", 5e6); fp.bin.put("RAGNAROCK_AXE", 50e6); fp.bin.put("DYE_PASTEL_SKY", 90e6);
        Estimate re = ValueEstimator.estimate(rag, 1, fp);
        re.parts().forEach(x -> System.out.println("     " + x.label() + " = " + ValueEstimator.formatCoins(x.coins())));
        check("rag total", Math.round(re.total()), Math.round(50e6 + 20e6 + 5e6 + 90e6 + 350 * 1000 + 6 * 20000));

        ParsedItem pet = TooltipParser.parse("PET", lines("[Lvl 100] Golden Dragon", "LEGENDARY"));
        check("pet note", ValueEstimator.estimate(pet, 1, fp).note(), "Pet data missing");

        System.out.println(failures == 0 ? "\nALL PASSED" : "\n" + failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
