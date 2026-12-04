package dev.sbvalue.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sbvalue.mc.SkyblockValueClient;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Gives real SkyBlock items (from auction data), hovers each one and screenshots the price panel. */
public class PanelScreenshotTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext ctx) {
        SkyblockValueClient.CONFIG.onlyOnHypixel = false;
        ctx.getInput().resizeWindow(1280, 720);
        ctx.waitFor(mc -> SkyblockValueClient.PRICES.fullyLoaded(), 20 * 120);

        JsonArray samples = JsonParser.parseReader(new InputStreamReader(
                PanelScreenshotTest.class.getResourceAsStream("/sample_items.json"), StandardCharsets.UTF_8)).getAsJsonArray();

        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getServer().runOnServer(server -> {
                ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                for (int i = 0; i < samples.size(); i++) player.getInventory().setItem(i, stack(samples.get(i).getAsJsonObject()));
            });
            ctx.waitTicks(10);
            ctx.setScreen(() -> new InventoryScreen(ctx.computeOnClient(mc -> mc.player)));
            ctx.waitForScreen(InventoryScreen.class);

            for (int i = 0; i < samples.size(); i++) {
                final int hotbar = i;
                double[] pos = ctx.computeOnClient(mc -> {
                    InventoryScreen screen = (InventoryScreen) mc.gui.screen();
                    Slot slot = screen.getMenu().slots.get(36 + hotbar);
                    int left = (screen.width - 176) / 2, top = (screen.height - 166) / 2;
                    double scale = mc.getWindow().getGuiScale();
                    return new double[] {(left + slot.x + 8) * scale, (top + slot.y + 8) * scale};
                });
                ctx.getInput().setCursorPos(pos[0], pos[1]);
                ctx.waitTicks(5);
                ctx.takeScreenshot("panel_" + samples.get(i).getAsJsonObject().getAsJsonObject("ea").get("id").getAsString().toLowerCase());
            }
        }
    }

    private static ItemStack stack(JsonObject sample) {
        ItemStack stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.ITEM_NAME, Component.literal(sample.get("name").getAsString()));
        List<Component> lore = new ArrayList<>();
        for (JsonElement l : sample.getAsJsonArray("lore")) lore.add(Component.literal(l.getAsString()));
        stack.set(DataComponents.LORE, new ItemLore(lore));
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of((CompoundTag) toTag(sample.get("ea"))));
        return stack;
    }

    private static Tag toTag(JsonElement e) {
        if (e.isJsonObject()) {
            CompoundTag t = new CompoundTag();
            for (Map.Entry<String, JsonElement> en : e.getAsJsonObject().entrySet()) t.put(en.getKey(), toTag(en.getValue()));
            return t;
        }
        if (e.isJsonArray()) {
            ListTag l = new ListTag();
            for (JsonElement x : e.getAsJsonArray()) l.add(toTag(x));
            return l;
        }
        if (e.getAsJsonPrimitive().isNumber()) {
            double d = e.getAsDouble();
            if (d == Math.rint(d)) return Math.abs(d) < Integer.MAX_VALUE ? IntTag.valueOf((int) d) : LongTag.valueOf((long) d);
            return DoubleTag.valueOf(d);
        }
        return StringTag.valueOf(e.getAsString());
    }
}
