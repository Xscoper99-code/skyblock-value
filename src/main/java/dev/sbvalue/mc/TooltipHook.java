package dev.sbvalue.mc;

import dev.sbvalue.core.Estimate;
import dev.sbvalue.core.LegacyText;
import dev.sbvalue.core.ParsedItem;
import dev.sbvalue.core.TooltipLine;
import dev.sbvalue.core.TooltipParser;
import dev.sbvalue.core.ValueEstimator;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

public final class TooltipHook {
    private final ModConfig config;
    private final PriceService prices;
    private final ReforgeTable reforges;
    private final BreakdownPanel panel;
    /** Tooltips are rebuilt every frame; cache per stack until prices change. */
    private final Map<ItemStack, Cached> cache = new WeakHashMap<>();

    private record Cached(int priceVersion, int lineCount, Estimate estimate) { }

    public TooltipHook(ModConfig config, PriceService prices, ReforgeTable reforges, BreakdownPanel panel) {
        this.config = config;
        this.prices = prices;
        this.reforges = reforges;
        this.panel = panel;
    }

    public void append(ItemStack stack, List<Component> lines) {
        if (!config.enabled || stack.isEmpty()) return;
        if (config.onlyOnHypixel && !onHypixel()) return;
        String id = skyblockId(stack);
        if (id == null) return;

        if (!prices.isLoaded()) {
            lines.add(Component.literal("Est. value: loading prices...").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }

        Cached c = cache.get(stack);
        if (c == null || c.priceVersion != prices.version() || c.lineCount != lines.size()) {
            List<TooltipLine> parsed = new ArrayList<>(lines.size());
            for (Component line : lines) parsed.add(toLine(line));
            ParsedItem item = TooltipParser.parse(id, skinId(stack), parsed);
            Estimate est = ValueEstimator.estimate(item, itemData(stack), stack.getCount(), prices, reforges);
            c = new Cached(prices.version(), lines.size(), est);
            cache.put(stack, c);
        }
        if (config.showPanel && !lines.isEmpty()) panel.show(lines.get(0), stack, c.estimate);
        render(c.estimate, lines);
    }

    private void render(Estimate est, List<Component> lines) {
        lines.add(Component.empty());
        if (est.note() != null) {
            lines.add(Component.literal("Est. value: " + est.note()).withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        lines.add(Component.literal("Est. value: ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(ValueEstimator.formatCoins(est.total()) + " coins").withStyle(ChatFormatting.YELLOW)));
        if (config.showPanel) return; // breakdown is in the side panel
        if (Minecraft.getInstance().hasShiftDown()) {
            for (Estimate.Part p : est.parts()) {
                lines.add(Component.literal("  " + p.label() + ": ").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal(ValueEstimator.formatCoins(p.coins())).withStyle(ChatFormatting.WHITE)));
            }
        } else if (est.parts().size() > 1) {
            lines.add(Component.literal("Hold Shift for breakdown").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /** Hypixel stores the SkyBlock item id in the item's custom_data component. */
    static String skyblockId(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        CompoundTag tag = data.copyTag();
        String id = tag.getStringOr("id", "");
        if (id.isEmpty()) id = tag.getCompoundOrEmpty("ExtraAttributes").getStringOr("id", "");
        return id.isEmpty() ? null : id;
    }

    static Map<String, Object> itemData(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? Map.of() : NbtMaps.itemData(data.copyTag());
    }

    /** Applied skin id (same as the standalone skin item's id), or null. */
    static String skinId(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        CompoundTag tag = data.copyTag();
        String skin = tag.getStringOr("skin", "");
        if (skin.isEmpty()) skin = tag.getCompoundOrEmpty("ExtraAttributes").getStringOr("skin", "");
        return skin.isEmpty() ? null : skin;
    }

    static boolean onHypixel() {
        ServerData server = Minecraft.getInstance().getCurrentServer();
        return server != null && server.ip.toLowerCase().contains("hypixel");
    }

    /** Flattens a Component into styled segments, also splitting any legacy colour codes. */
    static TooltipLine toLine(Component component) {
        List<TooltipLine.Segment> segs = new ArrayList<>();
        component.visit((Style style, String text) -> {
            TextColor color = style.getColor();
            segs.addAll(LegacyText.split(text, color == null ? null : color.getValue(), style.isObfuscated()));
            return Optional.empty();
        }, Style.EMPTY);
        return new TooltipLine(segs);
    }
}
