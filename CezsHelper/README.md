# CezsHelper

A Hypixel SkyBlock helper in two forms:

- **Mobile app** (`web/`): a web app you open on your phone and add to your home screen.
- **Fabric mod** (`mod/`): for Minecraft 26.1–26.4, with the `/cezshelper` command and an in-game GUI. Ready for CurseForge.

Both versions do the same things:

- Load your SkyBlock profile (purse, bank, skill levels, Catacombs) with your Hypixel API key.
- **Bazaar flips**: buy-order/sell-offer spreads after Bazaar tax, sized to your balance and the item's weekly volume.
- **AH flips**: scan every active BIN auction, compare the cheapest listing with the next ones, and show the profit after AH listing and claim tax.
- **Progression guide** for Fishing, Combat, Mining, Dungeons and Foraging. For each tier it shows the level you need, the XP still to go, and the live price of each item (Bazaar or lowest AH BIN).
- **Recommendations**: what to work on next, based on how close each tier is and what you can afford.

---

## 1. Get a Hypixel API key

1. Go to **https://developer.hypixel.net**, sign in with your Minecraft account, and create a key.
2. Development keys expire after a few days. If you get "Invalid API key", make a new one.
3. In SkyBlock, open **SkyBlock Menu → Settings → API Settings** and turn on the **Banking** and **Skills** APIs. Without them your bank shows as "API off" and skills show 0.

The Bazaar and Auction House don't need a key. Your profile does.

## 2. Put the project on GitHub (builds everything for free)

The mod jars and the hosted mobile app are built by GitHub. You don't need Java or Gradle on your computer.

1. Create a new **public** repository on GitHub, e.g. `CezsHelper`.
2. Upload everything in this folder, including the hidden `.github` folder. (With GitHub Desktop or `git push` this happens automatically. With the web uploader, drag the folder contents in.)
3. In the repo, go to **Settings → Pages → Build and deployment** and set **Source** to **GitHub Actions**.
4. Open the **Actions** tab. The "Build CezsHelper" workflow runs on every push. Wait for the green check.

You get:

- **Mod jars**: open the finished run and download `cezshelper-mc26.x` under **Artifacts**. There's one jar per Minecraft version.
- **Mobile app**: `https://<your-github-name>.github.io/CezsHelper/`

To make a release with the jars attached, push a tag such as `v1.0.0`.

## 3. Mobile app

1. Open `https://<your-github-name>.github.io/CezsHelper/` on your phone.
2. **iPhone**: Share → **Add to Home Screen**. **Android (Chrome)**: ⋮ → **Add to Home screen** / **Install app**.
3. Open **Settings**, enter your Minecraft name and API key, tap **Save and load**.
4. **Flips** → Bazaar loads straight away. Switch to **AH flips** and tap **Scan AH** (20–60 s, roughly 20–40 MB of data; tick "Quick AH scan" in Settings to use less).
5. **Guide** shows each skill's tiers and prices. **Next** lists what to do next.

The key is stored only in your phone's browser. You can also open `web/index.html` directly in a desktop browser.

## 4. The mod

### Install (players)

1. Install **Fabric Loader** for your Minecraft version (https://fabricmc.net/use).
2. Put **Fabric API** and the matching `cezshelper-1.0.0+mc26.x.jar` into `.minecraft/mods`.
3. Minecraft 26.x runs on Java 25; the official launcher handles this for you.

### Use

| Command | What it does |
|---|---|
| `/cezshelper` | Opens the GUI |
| `/cezshelper refresh` | Reloads your profile and the Bazaar |
| `/cezshelper scan` | Scans the Auction House |
| `/cezshelper bz` / `ah` | Top flips in chat |
| `/cezshelper guide` | Progression summary in chat |
| `/cezshelper next` | What to work on next |
| `/cezshelper help` | Command list |

The `/cezshelper` window has a sidebar with **Dashboard, Bazaar, AH flips, Progression, Next steps** and **Settings**. Paste your API key in **Settings** (Ctrl+V) and press **Save & load**. Click a Bazaar row to search the item, or an AH row to open the auction. Scroll with the mouse wheel.

**Inside `/ah` and `/bz`:** a CezsHelper flip panel appears beside Hypixel's Auction House and Bazaar menus. Click a row to open that auction or search that item. Opening `/ah` starts an AH scan if the last one is over 10 minutes old, and `/bz` refreshes Bazaar prices if they're over 2 minutes old. Both can be turned off in Settings. The mod uses your logged-in account automatically. Settings are saved in `.minecraft/config/cezshelper.json`.

AH flips show `/viewauction <id>`. Type that in chat to open the auction.

### Upload to CurseForge

1. Create a project at https://authors.curseforge.com → **Minecraft → Mods**, loader **Fabric**.
2. Upload each jar separately, ticking only the game version it was built for (e.g. the `mc26.4` jar → 26.4), plus **Fabric** and **Java 25**.
3. Add **Fabric API** as a **Required Dependency** under Relations.
4. Suggested summary: *Bazaar & AH flips for your bank balance, a progression guide with live prices, and what to do next. Open with /cezshelper.*

### Build locally (optional)

Needs JDK 25 and Gradle 9.8+:

```
cd mod
gradle build -Pminecraft_version=26.4 -Pminecraft_dep='~26.4' -Pfabric_api_version=0.169.2+26.4
```

The jar lands in `mod/build/libs/`. To target a newer Minecraft, look up the versions at https://fabricmc.net/develop and add a line to the matrix in `.github/workflows/build.yml`.

## 5. Editing the progression guide

All tiers, levels, items and tips live in **`data/progression.json`**. Each item has one or more Hypixel item IDs (sets are summed). Change it, push, and both the app and the mod update. Run `python3 tools/build_web.py` if you build without GitHub.

## How the numbers work

- **Bazaar flip**: buy order at the top bid + 0.1, sell offer at the lowest ask − 0.1. Profit per item = sell × (1 − tax) − buy. The amount suggested is capped by your budget, ~20% of one hour's trading volume, and the 71,680 order limit.
- **AH flip**: the cheapest BIN for an item vs the 2nd and 3rd cheapest. Relist price = 1 coin under the 2nd cheapest (never more than 15% above the 3rd). Profit subtracts the BIN listing fee (1% / 2% / 2.5%) and the 1% claim tax over 1M. Pets are grouped by type, rarity and level band (1 / 100 / 200). Books are grouped by enchant and level. Starred and recombobulated items are kept separate. Items with gems, hot potato books or scrolls are skipped.
- **Levels** come from Hypixel's official XP tables. Catacombs uses the Catacombs table.

These are estimates from a snapshot of the market. Prices move, other flippers compete, and thin markets can be manipulated. Check the listing before you buy.

## Hypixel rules

CezsHelper only reads public API data and shows information. It never clicks, buys or sends anything for you, so it fits Hypixel's allowed-mods rules. Don't modify it to auto-buy.
