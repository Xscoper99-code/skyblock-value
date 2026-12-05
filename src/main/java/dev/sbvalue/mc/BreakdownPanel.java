package dev.sbvalue.mc;

import dev.sbvalue.core.Estimate;
import dev.sbvalue.core.Estimate.Section;
import dev.sbvalue.core.ValueEstimator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Price breakdown panel drawn in the free space left of container screens while an item is hovered.
 * Rows are grouped by section with subtotals, names coloured by item rarity, and a faint bar
 * behind each row showing its share of the total. The panel shrinks (down to half size) so every
 * row fits. The tooltip hook calls show() every frame the tooltip is built; the panel hides itself
 * shortly after the hover ends.
 */
final class BreakdownPanel {
    private static final long HIDE_AFTER_MS = 150;
    private static final float MIN_SCALE = 0.5f;
    private static final int MARGIN = 4, PAD = 6, INDENT = 6, ROW_GAP = 2, COL_GAP = 14, MAX_LABEL = 230, HEADER = 20;

    // Vanilla tooltip frame colours.
    private static final int BG = 0xF0100010, BORDER_TOP = 0x505000FF, BORDER_BOTTOM = 0x5028007F;
    private static final int DIVIDER = 0x40FFFFFF, SECTION = 0xFF9A9AB8, VALUE = 0xFFEEEEEE;
    private static final int MISSING = 0xFF5A5A6A, TOTAL = 0xFFFFAA00, TOTAL_BG = 0x30FFAA00;

    private static Field leftPosField;
    static {
        try {
            leftPosField = AbstractContainerScreen.class.getDeclaredField("leftPos");
            leftPosField.setAccessible(true);
        } catch (ReflectiveOperationException | RuntimeException e) {
            leftPosField = null;
        }
    }

    private Component title;
    private ItemStack stack = ItemStack.EMPTY;
    private Estimate estimate;
    private long shownAt;

    void show(Component title, ItemStack stack, Estimate estimate) {
        this.title = title;
        this.stack = stack;
        this.estimate = estimate;
        this.shownAt = System.currentTimeMillis();
    }

    /** One line in the panel: a section header or a part. */
    private record Line(Section header, double subtotal, Estimate.Part part) { }

    void render(GuiGraphicsExtractor g, Screen screen) {
        Estimate est = estimate;
        if (est == null || System.currentTimeMillis() - shownAt > HIDE_AFTER_MS) return;
        Font font = Minecraft.getInstance().font;
        int lh = font.lineHeight + ROW_GAP;

        // Group by section (fixed order), biggest first inside each; unpriced parts last.
        Map<Section, List<Estimate.Part>> bySection = new EnumMap<>(Section.class);
        for (Estimate.Part p : est.parts()) bySection.computeIfAbsent(p.section(), s -> new ArrayList<>()).add(p);
        List<Line> lines = new ArrayList<>();
        for (Map.Entry<Section, List<Estimate.Part>> e : bySection.entrySet()) {
            List<Estimate.Part> ps = e.getValue();
            ps.sort(Comparator.comparing((Estimate.Part p) -> !p.priced()).thenComparing(Estimate.Part::coins, Comparator.reverseOrder()));
            lines.add(new Line(e.getKey(), ps.stream().mapToDouble(Estimate.Part::coins).sum(), null));
            for (Estimate.Part p : ps) lines.add(new Line(null, 0, p));
        }

        String totalText = est.note() != null ? est.note() : ValueEstimator.formatCoins(est.total()) + " coins";
        int valueW = font.width(totalText);
        int labelW = font.width("Total");
        for (Line l : lines) {
            String v = l.part == null ? ValueEstimator.formatCoins(l.subtotal) : value(l.part);
            valueW = Math.max(valueW, font.width(v));
            String label = l.part == null ? l.header.title.toUpperCase() : l.part.label();
            labelW = Math.max(labelW, Math.min(MAX_LABEL, font.width(label)) + (l.part == null ? 0 : INDENT));
        }
        int titleW = 22 + Math.min(MAX_LABEL, font.width(title));
        int width = Math.max(labelW + COL_GAP + valueW, titleW) + 2 * PAD;

        // Fit into the space left of the container.
        int availW = Math.max(60, containerLeft(screen, g.guiWidth()) - 2 * MARGIN);
        int availH = g.guiHeight() - 2 * MARGIN;
        float scale = Math.min(1f, Math.min((float) availW / width, (float) availH / height(lines.size(), lh)));
        int hidden = 0;
        if (scale < MIN_SCALE) {
            scale = Math.max(MIN_SCALE, Math.min(1f, (float) availW / width));
            int fit = Math.max(2, (int) ((availH / scale - height(0, lh)) / lh));
            if (lines.size() > fit) { hidden = countParts(lines.subList(fit - 1, lines.size())); lines = lines.subList(0, fit - 1); }
        }
        int height = height(lines.size() + (hidden > 0 ? 1 : 0), lh);

        float y = Math.max(MARGIN, (g.guiHeight() - height * scale) / 2f);
        g.nextStratum();
        g.pose().pushMatrix();
        g.pose().translate(MARGIN, y);
        g.pose().scale(scale, scale);

        frame(g, width, height);

        // Header: item icon and name.
        int cy = PAD;
        g.item(stack, PAD, cy - 1);
        g.text(font, Component.literal(trim(font, title.getString(), width - 22 - 2 * PAD)).withStyle(title.getStyle()),
                PAD + 22, cy + 3, 0xFFFFFFFF, true);
        cy += HEADER;

        double total = Math.max(1, est.total());
        int valueX = width - PAD;
        int labelMax = width - 2 * PAD - COL_GAP - valueW - INDENT;
        boolean first = true;
        for (Line l : lines) {
            if (l.part == null) {
                if (!first) cy += 2;
                g.fill(PAD, cy, width - PAD, cy + 1, DIVIDER);
                cy += 3;
                g.text(font, l.header.title.toUpperCase(), PAD, cy, SECTION, false);
                String sub = ValueEstimator.formatCoins(l.subtotal);
                g.text(font, sub, valueX - font.width(sub), cy, SECTION, false);
                cy += lh;
                first = false;
                continue;
            }
            Estimate.Part p = l.part;
            int color = p.priced() ? rarityColor(p.rarity()) : MISSING;
            if (p.priced()) {
                int barW = (int) Math.round((width - 2 * PAD - INDENT) * Math.min(1, p.coins() / total));
                if (barW > 0) g.fill(PAD + INDENT, cy - 1, PAD + INDENT + barW, cy + font.lineHeight, (color & 0x00FFFFFF) | 0x26000000);
            }
            g.text(font, trim(font, p.label(), labelMax), PAD + INDENT, cy, color, true);
            String v = value(p);
            g.text(font, v, valueX - font.width(v), cy, p.priced() ? VALUE : MISSING, true);
            cy += lh;
        }
        if (hidden > 0) {
            g.text(font, "+" + hidden + " more (included in total)", PAD + INDENT, cy, MISSING, true);
            cy += lh;
        }

        // Total band.
        cy += 3;
        g.fill(PAD - 2, cy - 2, width - PAD + 2, cy + font.lineHeight + 2, TOTAL_BG);
        g.text(font, "Total", PAD, cy, TOTAL, true);
        g.text(font, totalText, valueX - font.width(totalText), cy, TOTAL, true);
        g.pose().popMatrix();
    }

    /** Background and gradient border in the style of a vanilla tooltip. */
    private static void frame(GuiGraphicsExtractor g, int w, int h) {
        g.fill(1, 0, w - 1, h, BG);
        g.fill(0, 1, 1, h - 1, BG);
        g.fill(w - 1, 1, w, h - 1, BG);
        g.fillGradient(1, 1, 2, h - 1, BORDER_TOP, BORDER_BOTTOM);
        g.fillGradient(w - 2, 1, w - 1, h - 1, BORDER_TOP, BORDER_BOTTOM);
        g.fill(1, 1, w - 1, 2, BORDER_TOP);
        g.fill(1, h - 2, w - 1, h - 1, BORDER_BOTTOM);
    }

    private static int height(int lines, int lh) {
        return PAD + HEADER + lines * lh + 8 + 6 + lh + PAD;
    }

    private static int countParts(List<Line> lines) {
        int n = 0;
        for (Line l : lines) if (l.part != null) n++;
        return n;
    }

    /** SkyBlock rarity colours, plus enchant colours as shown in item lore. */
    static int rarityColor(String rarity) {
        if (rarity == null) return 0xFFD0D0D0;
        return switch (rarity) {
            case "COMMON" -> 0xFFFFFFFF;
            case "UNCOMMON" -> 0xFF55FF55;
            case "RARE", "ENCHANT" -> 0xFF5555FF;
            case "EPIC" -> 0xFFAA00AA;
            case "LEGENDARY" -> 0xFFFFAA00;
            case "MYTHIC", "ULTIMATE_ENCHANT" -> 0xFFFF55FF;
            case "DIVINE" -> 0xFF55FFFF;
            case "SPECIAL", "VERY_SPECIAL" -> 0xFFFF5555;
            case "ULTIMATE", "ADMIN", "SUPREME", "UNOBTAINABLE" -> 0xFFAA0000;
            case "COINS" -> 0xFFFFE066;
            default -> 0xFFD0D0D0;
        };
    }

    /** x of the container's left edge, so the panel never covers the inventory. */
    private static int containerLeft(Screen screen, int guiWidth) {
        if (screen instanceof AbstractContainerScreen<?> && leftPosField != null) {
            try { return leftPosField.getInt(screen); } catch (IllegalAccessException ignored) { }
        }
        return guiWidth / 2 - 88;
    }

    private static String value(Estimate.Part p) {
        return p.priced() ? ValueEstimator.formatCoins(p.coins()) : "no price";
    }

    private static String trim(Font font, String s, int maxWidth) {
        if (font.width(s) <= maxWidth) return s;
        while (!s.isEmpty() && font.width(s + "...") > maxWidth) s = s.substring(0, s.length() - 1);
        return s + "...";
    }
}
