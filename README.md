# SkyBlock Value (Fabric, Minecraft 26.3)

Estimates what a Hypixel SkyBlock item is worth at full current prices: the item's lowest BIN
plus the full price of everything applied to it. Hover an item in any inventory: the tooltip
shows the total, and a panel at the left of the screen lists every part and its price.

The panel groups parts into sections (Item, Enchantments, Stars, Upgrades, Gemstones, Cosmetics)
with subtotals, colours each name by the item's rarity (enchants blue, ultimate enchants pink),
shows a faint bar for each part's share of the total, and combines master stars into one row.

## What it counts
Read from the tooltip (checked against 44k live auctions):
- enchants (Bazaar `ENCHANTMENT_*` books), Recombobulator, Hot Potato / Fuming books
- stars from the ✪ colours (gold = 1 level, pink = 2), priced as the essence + items each star
  costs (Hypixel item list); master stars ➊–➎
- Art of War (gold `[+5]` on Strength), Art of Peace (red `[+40]` on Health)
- dyes (`✿ Pastel Sky Dyed` → `DYE_PASTEL_SKY`)

Read from the item's data (`custom_data`), where the tooltip can't identify the item:
- gemstones (quality + type) and gem slot unlock costs (coins + gems)
- reforge stone + apply cost (reforge→stone table from NotEnoughUpdates-REPO, MIT)
- Necron scrolls, power scrolls, runes, enrichments
- Book of Stats, Etherwarp Merger + Conduit, Transmission Tuners, Wood Singularity,
  Polarvoid / Bookworm / Wet / Jalapeno books, Farming for Dummies, Mana Disintegrators,
  Divan Powder Coating, drill parts, fishing rod parts
- applied skins; pets (cheapest same type and rarity at that level or higher, plus held item
  and pet skin)

Prices, all from Hypixel's public API (no key needed):
- Bazaar instant-buy, refreshed every 5 min
- lowest BIN from scanning the full auction list every 30 min (~100 MB per scan; set
  `lowestBinUrl` in the config to use an external `{"ITEM_ID": price}` feed instead)
- Hypixel item list (star costs, gem slots), refreshed every 6 h

No discounts: every part counts at full price. Unpriced parts show as `-` in the panel.

## Not counted
Attributes, and enchants that come with the item by default (over-counted).

## Config (`config/skyblock-value.json`)
`showPanel` (side panel on/off; when off, hold Shift for the breakdown in the tooltip),
`onlyOnHypixel`, refresh intervals, price URLs.

## Build
Needs **JDK 25**. Uses Gradle 9.8 (wrapper included), Loom 1.19.7, Fabric API 0.168.0+26.3.

```
./gradlew build       # jar in build/libs/
./gradlew runClient   # test in a dev client
```

Install: put `build/libs/skyblock-value-0.1.0.jar` and Fabric API (26.3) in your `mods` folder.

Parser tests (no Minecraft needed): `devtest/run.sh`.
`./gradlew runClientGameTest` opens a test world with real SkyBlock items and screenshots the panel
(`build/run/clientGameTest/screenshots/`). `devtest/dev/sbvalue/RealDataCheck.java` scores
the parser against decoded live auctions.

## Commands
`/sbvalue reload` refreshes prices now.

## Hypixel rules
This mod only reads and displays info; it sends nothing to the server and automates nothing.
Check Hypixel's current allowed-modifications policy before use anyway.
