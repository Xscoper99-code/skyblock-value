package dev.sbvalue.mc;

import dev.sbvalue.core.Estimate;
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
import java.util.List;

/**
 * Price breakdown panel drawn in the free space left of container screens while an item is hovered.
 * It shrinks (down to half size) so every row fits. The tooltip hook calls show() every frame the
 * tooltip is built; the panel hides itself shortly after the hover ends.
 */
final class BreakdownPanel {
    private static final long HIDE_AFTER_MS = 150;
    private static final float MIN_SCALE = 0.5f;
    private static final int MARGIN = 4, PAD = 5, ROW_GAP = 2, COL_GAP = 12, MAX_LABEL = 260, HEADER = 18;
    private static final int BG = 0xF0100010, BORDER = 0xFF5000FF, DIVIDER = 0xFF3A3A5A;
    private static final int LABEL = 0xFFAAAAAA, VALUE = 0xFFFFFF55, MISSING = 0xFF666666, TOTAL = 0xFFFFAA00;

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

    void render(GuiGraphicsExtractor g, Screen screen) {
        Estimate est = estimate;
        if (est == null || System.currentTimeMillis() - shownAt > HIDE_AFTER_MS) return;
        Font font = Minecraft.getInstance().font;
        int lh = font.lineHeight + ROW_GAP;

        // Base price first, then the biggest contributors; unpriced parts last.
        List<Estimate.Part> rows = new ArrayList<>(est.parts());
        Estimate.Part base = rows.isEmpty() ? null : rows.get(0);
        if (base != null && (base.label().startsWith("Base") || base.label().startsWith("Pet"))) rows.remove(0);
        else base = null;
        rows.sort(Comparator.comparingDouble(Estimate.Part::coins).reversed());
        if (base != null) rows.add(0, base);

        String totalText = est.note() != null ? est.note() : ValueEstimator.formatCoins(est.total()) + " coins";
        int valueW = font.width(totalText);
        for (Estimate.Part p : rows) valueW = Math.max(valueW, font.width(value(p)));
        int labelW = font.width("Total");
        for (Estimate.Part p : rows) labelW = Math.max(labelW, Math.min(MAX_LABEL, font.width(p.label())));
        int titleW = 20 + Math.min(MAX_LABEL, font.width(title));
        int width = Math.max(labelW + COL_GAP + valueW, titleW) + 2 * PAD;

        // Fit into the space left of the container (or a third of the screen for other screens).
        int availW = Math.max(60, containerLeft(screen, g.guiWidth()) - 2 * MARGIN);
        int availH = g.guiHeight() - 2 * MARGIN;
        float scale = Math.min(1f, (float) availW / width);
        scale = Math.min(scale, (float) availH / height(rows.size(), lh));
        int hidden = 0;
        if (scale < MIN_SCALE) {
            scale = Math.max(MIN_SCALE, Math.min(1f, (float) availW / width));
            int fit = Math.max(1, (int) ((availH / scale - height(0, lh)) / lh));
            if (rows.size() > fit) { hidden = rows.size() - fit + 1; rows = rows.subList(0, fit - 1); }
        }
        int height = height(rows.size() + (hidden > 0 ? 1 : 0), lh);

        float y = Math.max(MARGIN, (g.guiHeight() - height * scale) / 2f);
        g.nextStratum();
        g.pose().pushMatrix();
        g.pose().translate(MARGIN, y);
        g.pose().scale(scale, scale);

        g.fill(0, 0, width, height, BG);
        g.outline(0, 0, width, height, BORDER);
        int cy = PAD;
        g.item(stack, PAD, cy);
        g.text(font, Component.literal(trim(font, title.getString(), width - 20 - 2 * PAD)).withStyle(title.getStyle()),
                PAD + 20, cy + 4, 0xFFFFFFFF, true);
        cy += HEADER;
        g.fill(PAD, cy, width - PAD, cy + 1, DIVIDER);
        cy += 3;

        int labelMax = width - 2 * PAD - COL_GAP - valueW;
        for (Estimate.Part p : rows) {
            boolean missing = p.coins() <= 0;
            g.text(font, trim(font, p.label(), labelMax), PAD, cy, missing ? MISSING : LABEL, true);
            String v = value(p);
            g.text(font, v, width - PAD - font.width(v), cy, missing ? MISSING : VALUE, true);
            cy += lh;
        }
        if (hidden > 0) {
            g.text(font, "+" + hidden + " more (included in total)", PAD, cy, MISSING, true);
            cy += lh;
        }
        cy += 1;
        g.fill(PAD, cy, width - PAD, cy + 1, DIVIDER);
        cy += 3;
        g.text(font, "Total", PAD, cy, TOTAL, true);
        g.text(font, totalText, width - PAD - font.width(totalText), cy, TOTAL, true);
        g.pose().popMatrix();
    }

    private static int height(int rows, int lh) {
        return PAD + HEADER + 3 + rows * lh + 4 + lh + PAD - ROW_GAP;
    }

    /** x of the container's left edge, so the panel never covers the inventory. */
    private static int containerLeft(Screen screen, int guiWidth) {
        if (screen instanceof AbstractContainerScreen<?> && leftPosField != null) {
            try { return leftPosField.getInt(screen); } catch (IllegalAccessException ignored) { }
        }
        return guiWidth / 2 - 88;
    }

    private static String value(Estimate.Part p) {
        return p.coins() <= 0 ? "-" : ValueEstimator.formatCoins(p.coins());
    }

    private static String trim(Font font, String s, int maxWidth) {
        if (font.width(s) <= maxWidth) return s;
        while (!s.isEmpty() && font.width(s + "...") > maxWidth) s = s.substring(0, s.length() - 1);
        return s + "...";
    }
}
