package dev.sbvalue.mc;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SkyblockValueClient implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("skyblock-value");
    /** Exposed for the visual test. */
    public static ModConfig CONFIG;
    public static PriceService PRICES;

    @Override
    public void onInitializeClient() {
        ModConfig config = ModConfig.load();
        PriceService prices = new PriceService(config);
        CONFIG = config;
        PRICES = prices;
        prices.start();

        BreakdownPanel panel = new BreakdownPanel();
        TooltipHook hook = new TooltipHook(config, prices, ReforgeTable.load(), panel);
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> hook.append(stack, lines));
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof AbstractContainerScreen<?>) {
                ScreenEvents.afterExtract(screen).register((s, graphics, mouseX, mouseY, delta) -> panel.render(graphics, s));
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("sbvalue")
                        .then(ClientCommands.literal("reload").executes(ctx -> {
                            prices.refreshNow();
                            ctx.getSource().sendFeedback(Component.literal("SkyBlock Value: refreshing prices..."));
                            return 1;
                        }))));
    }
}
