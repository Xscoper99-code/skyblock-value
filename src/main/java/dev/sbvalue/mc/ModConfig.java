package dev.sbvalue.mc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** config/skyblock-value.json, written with defaults on first launch. */
public class ModConfig {
    public boolean enabled = true;
    public boolean onlyOnHypixel = true;
    /** Show the price breakdown panel at the left of the screen while hovering an item. */
    public boolean showPanel = true;
    public String bazaarUrl = "https://api.hypixel.net/v2/skyblock/bazaar";
    /** Hypixel's item list, used for star upgrade (essence) costs. */
    public String itemsUrl = "https://api.hypixel.net/v2/resources/skyblock/items";
    /** Hypixel's public auction list, scanned to find the lowest BIN per item. */
    public String auctionsUrl = "https://api.hypixel.net/v2/skyblock/auctions";
    /**
     * Optional external feed returning {"ITEM_ID": price}. When set, it is used instead of
     * scanning auctions (much less bandwidth). Leave empty to scan.
     */
    public String lowestBinUrl = "";
    /** Bazaar refresh interval. */
    public int refreshMinutes = 5;
    /** Lowest-BIN refresh interval. A full auction scan downloads ~100 MB. */
    public int binRefreshMinutes = 30;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static ModConfig load() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve("skyblock-value.json");
        ModConfig cfg = new ModConfig();
        try {
            if (Files.exists(path)) {
                ModConfig read = GSON.fromJson(Files.readString(path), ModConfig.class);
                if (read != null) cfg = read;
            }
            Files.writeString(path, GSON.toJson(cfg)); // also adds any new fields
        } catch (IOException | RuntimeException e) {
            SkyblockValueClient.LOGGER.warn("Could not read {}, using defaults", path, e);
        }
        cfg.refreshMinutes = Math.max(1, cfg.refreshMinutes);
        cfg.binRefreshMinutes = Math.max(5, cfg.binRefreshMinutes);
        return cfg;
    }
}
