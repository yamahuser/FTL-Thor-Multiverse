# Mods

This build plays **FTL: Multiverse 5.5.1** (with Hyperspace 1.23.2), and on top of it any mix of add-on mods, in any
order. The list below is the author's own setup: 39 add-ons, about 0.5 GB, tested together on the
AYN Thor in this order. You can use all of it, part of it, or none of it.

Nothing here is bundled with the app except two small add-ons made for this project (`mods/extras/`). Every other mod
is downloaded from its author's own release or page, and each file is checked against the exact version that was
tested (SHA-256 in [`mods/modlist.json`](../mods/modlist.json)).

## The short version

1. On a computer with Python 3: `python tools/ftl-mods.py get all`. This downloads the 18 mods that have a direct
   link into a folder called `FTL-mods`, and tells you which ones to fetch by hand.
2. Download the others from their pages (`python tools/ftl-mods.py pages manual` opens them), then
   `python tools/ftl-mods.py find <your Downloads folder>` copies them into `FTL-mods` with the right names.
3. `python tools/ftl-mods.py order all` writes `order.txt`, the load order.
4. Copy the `FTL-mods` folder to the device (USB, a memory card, anything), for example into `Download/`.
5. In the app: title screen > lower screen **Mod add-ons** > **My mods** > **Import from folder**, and pick `FTL-mods`.
6. Back on the add-on screen, **Play**. The first start with a new set of mods builds a cache (a few minutes for the
   full list); later starts load it in about 15 seconds.

## Three ways to get mods onto the device

| Way | Good for |
|---|---|
| **Download listed** (in My mods) | No computer needed. Fetches the 18 linked mods straight from their releases on the device. |
| **`tools/ftl-mods.py` + Import from folder** | The full list, including mods that only come from forum pages. |
| **Import from folder** with your own files | Any FTL mod you already have (`.zip` or `.ftl`). A folder may include its own `order.txt`. |

## Choosing and ordering

**My mods** shows every mod in the app's mod folder, top to bottom in load order:

- Tick a mod to switch it on, untick it to keep it installed but off.
- ▲ / ▼ move a mod. Mods lower in the list load later and win when two change the same thing.
- Patches whose names say LAST (`..._PATCH_LAST.zip`) belong at the very bottom; imports and downloads keep them there.
- **Save** writes the order. The next **Play** loads exactly the mods that are on, and builds a new cache if the set or
  the order changed.

Your save does not depend on the mod list: every set that includes your own mods shares one profile and one run, and
the app keeps dated copies of both (see **Saves and backups** in [CONTROLS.md](CONTROLS.md)). Removing a mod that a run
relies on can still break that run, as on PC.

On a computer, `tools/ftl-mods.py order` does the same with numbers from `list`:

```
python tools/ftl-mods.py list                     # numbered list and what is already downloaded
python tools/ftl-mods.py order all,-14,-16         # everything except Forgemaster and Darkest Desire
python tools/ftl-mods.py order 9,2,14 --as-given   # only these, in exactly this order
python tools/ftl-mods.py get 9,12-14               # download only some
```

## The list

"auto" means the tool and the app can download it directly; "page" means you download it from the linked page (most of
those are on the official Multiverse forum, which needs a normal browser).

| # | Mod | Version | By | Size | Get it | What it adds |
|---:|---|---|---|---:|---|---|
| 1 | [Slocknog's Flagship](https://subsetgames.com/forum/viewtopic.php?f=11&t=38203) | 1.0 | Kix | 698 kB | [page](https://subsetgames.com/forum/viewtopic.php?f=11&t=38203) | An unlockable type B Pleasure Flagship. |
| 2 | [The Renegade Collection](https://ftlmultiverse.boards.net/thread/35/renegade-collection-version-) | 2.6 | Kix | 7.5 MB | auto | A large pack of extra weapons, drones and ships for Multiverse. |
| 3 | [Generated Gibs for Multiverse 5.5](https://ftlmultiverse.boards.net/thread/39/generated-gibs) | 1.4.3 | Epirasque (developer), Dalvest (artist) | 75.0 MB | [page](https://ftlmultiverse.boards.net/thread/39/generated-gibs) | Debris pieces (gibs) for Multiverse ships that have none. |
| 4 | [Generated Gibs for The Renegade Collection](https://ftlmultiverse.boards.net/thread/39/generated-gibs) | 1.4.3 | Epirasque (developer), Dalvest (artist) | 3.2 MB | [page](https://ftlmultiverse.boards.net/thread/39/generated-gibs) | Debris pieces (gibs) for The Renegade Collection's ships. |
| 5 | [Multiverse Read Me](https://subsetgames.com/forum/viewtopic.php?f=11&t=35332) | 5.3 | Read Me | 1 kB | [page](https://subsetgames.com/forum/viewtopic.php?f=11&t=35332) | Multiverse's read-me. It changes nothing in the game. *Optional; safe to skip.* |
| 6 | [MV Aesthetic UI Tweaks](https://ftlmultiverse.boards.net/thread/178/mv-5-aesthetic-ui-tweaks) | 1.1 | Auspex (Ruben Moreno) | 449 kB | [page](https://ftlmultiverse.boards.net/thread/178/mv-5-aesthetic-ui-tweaks) | Visual polish and fixes for the Multiverse interface. |
| 7 | [MV Hyperspeed Backgrounds](https://ftlmultiverse.boards.net/thread/181/hyperspeed-backgrounds-all-new-art) | 1.1 | Auspex (Ruben Moreno) | 4.6 MB | [page](https://ftlmultiverse.boards.net/thread/181/hyperspeed-backgrounds-all-new-art) | New side-view hyperspeed backgrounds. |
| 8 | [MV Pretty Shields Redux](https://ftlmultiverse.boards.net/thread/179/mv-5-pretty-shields-redux) | 1.0 | Auspex (Ruben Moreno) | 15.1 MB | [page](https://ftlmultiverse.boards.net/thread/179/mv-5-pretty-shields-redux) | Softer, updated shield graphics for every ship. |
| 9 | [Fusion](https://github.com/MV-Fusion-Team/FTL-Multiverse-Fusion/releases/tag/v0.1.6) | 0.1.6 | Kommandant_Julk and others | 280 kB | auto | Quality-of-life options and a library other add-ons need. *Needed by Forgemaster and others.* |
| 10 | [Arc's Lua Library](https://github.com/arcburnergit/arclualib/releases/tag/v1.0.3) | 1.0.3 | Arc | 30 kB | auto | Lua functions and tags used by Arc's add-ons. |
| 11 | [The Potential - Multiverse Edition](https://github.com/Lucaspec72/FTL-Potential-MV-Edition) | 0.1.1 | Lucaspec72, 5thHorseman | 1.6 MB | auto | Brings back the Potential ship, with a Multiverse variant. |
| 12 | [Fishier Than Light](https://ftlmultiverse.boards.net/thread/92/ftl-fishier-light#post-386) | 1.2.3 | Arc | 10.6 MB | auto | Fishing. |
| 13 | [Trading System](https://github.com/arcburnergit/FTL-Trading-System/releases/tag/v0.13) | 0.13 | Arc | 272 kB | auto | A trading system between beacons. |
| 14 | [Forgemaster](https://subsetgames.com/forum/viewtopic.php?f=11&t=35332) | 0.6.1.2.2 | Cyrus106 and others | 76.6 MB | [page](https://subsetgames.com/forum/viewtopic.php?f=11&t=35332) | A big expansion: NPCs, quests, weapons, sectors and bosses. *Needs Fusion.* |
| 15 | [Eschaton Genesis](https://ftlmultiverse.boards.net/) | 1.0.1 | Eschaton | 27.0 MB | [page](https://ftlmultiverse.boards.net/) | Quests, ships, a new race and mini-bosses. |
| 16 | [Darkest Desire](https://ftlmultiverse.boards.net/thread/49/darkest-desire) | 4.1.4 | Naimeron | 94.3 MB | auto | A horror-themed expansion with its own system (Corruptor). *Load its System Patcher last.* |
| 17 | [Galaxy On Fire](https://ftlmultiverse.boards.net/) | 1.0.3 | Arc | 1.7 MB | [page](https://ftlmultiverse.boards.net/) | Weapons, ships and ideas from Galaxy On Fire 2. |
| 18 | [The Old Guard](https://ftlmultiverse.boards.net/thread/191/guard-turret-control-system-sectors) | 3.5 | Arc | 41.0 MB | auto | A turret control system, the Iron Watch faction and their ships. |
| 19 | [Outer Expansion: Core](https://ftlmultiverse.boards.net/thread/107/outer-expansion-sectors-lore-ships) | 1.2 | Arc | 574 kB | auto | The core of Outer Expansion; the other Outer Expansion parts need it. |
| 20 | [Outer Expansion: Acidic Growth](https://ftlmultiverse.boards.net/thread/107/outer-expansion-sectors-lore-ships) | 1.2 | Arc | 9.9 MB | auto | The Acidic Growth, a hive organism in the nebulae. *Needs Outer Expansion: Core.* |
| 21 | [Here Be Markers](https://ftlmultiverse.boards.net/thread/34/gabriels-small-mods-collection-markers) | 3.1.1 | Gabriel Cooper | 22 kB | [page](https://ftlmultiverse.boards.net/thread/34/gabriels-small-mods-collection-markers) | Map markers for the start of the unlock quests and some special events. |
| 22 | [Here Be Markers Add-on Patch](https://ftlmultiverse.boards.net/thread/34/gabriels-small-mods-collection-markers) | 1.0 | Altzeus | 5 kB | [page](https://ftlmultiverse.boards.net/thread/34/gabriels-small-mods-collection-markers) | Map markers for add-on unlock quests. *Load after Outer Expansion and Darkest Desire.* |
| 23 | [Here Be Markers Plus](https://ftlmultiverse.boards.net/thread/34/gabriels-small-mods-collection-markers) | 3.1 | Gabriel Cooper | 13 kB | [page](https://ftlmultiverse.boards.net/thread/34/gabriels-small-mods-collection-markers) | Map markers for more unique events with special rewards. |
| 24 | [Unrestricted Equipment](https://ftlmultiverse.boards.net/) | 1.3.4 |  | 36 kB | [page](https://ftlmultiverse.boards.net/) | Lets equipment be used on ships that normally can't take it. |
| 25 | [Lily's Innovations](https://ftlmultiverse.boards.net/thread/167/mv-5-lilys-innovations-1) | 1.8.5 | msbinarylily | 5.9 MB | auto | New and alternative ship systems. |
| 26 | [Lily's Beam Emporium](https://ftlmultiverse.boards.net/thread/162/mv-lilys-beam-emporium-v1) | 1.6.4 | msbinarylily | 51.1 MB | auto | Beam weapons, ships and augments. |
| 27 | [RadiKal Sector](https://ftlmultiverse.boards.net/thread/214/mv-radikal-sector-equipment-ships) | 6.35b | Dj0z | 18.8 MB | [page](https://ftlmultiverse.boards.net/thread/214/mv-radikal-sector-equipment-ships) | Equipment and ships from the RadiKal sector. *Load Arsenal+ Lite after it.* |
| 28 | [R&D](https://ftlmultiverse.boards.net/thread/24/weapons-quests-more) | 1.5.8 | Arc | 21.1 MB | auto | Advanced weapons, drones, augments and ships from a lab. |
| 29 | [Hektar Bundle](https://ftlmultiverse.boards.net/thread/184/mv-5-hektar-bundle) | 0.1.7 | Pepson and others | 5.4 MB | [page](https://ftlmultiverse.boards.net/thread/184/mv-5-hektar-bundle) | Hektar Industries weapons, ships and events. |
| 30 | [Arsenal+ Lite](https://ftlmultiverse.boards.net/thread/238/arsenal-lite) | 0.2.1 | Aleev | 73.3 MB | [page](https://ftlmultiverse.boards.net/thread/238/arsenal-lite) | Content imported from the Arsenal+ mod. |
| 31 | [The Armory](https://ftlmultiverse.boards.net/thread/20) | 3.2 | Shinx | 116 kB | [page](https://ftlmultiverse.boards.net/thread/20) | Upgrades and a tech tree for Humans. |
| 32 | [Toast's Funtime Add-on](https://ftlmultiverse.boards.net/) | 1.1 |  | 898 kB | [page](https://ftlmultiverse.boards.net/) | A small fun add-on by Toast. |
| 33 | [Tantive IV](https://ftlmultiverse.boards.net/thread/141/mv-5-ship-tantive-iv#post-678) | 1.0 | Chrono Vortex | 727 kB | [page](https://ftlmultiverse.boards.net/thread/141/mv-5-ship-tantive-iv#post-678) | The Tantive IV ship. |
| 34 | [Darkest Desire System Patcher](https://ftlmultiverse.boards.net/thread/49/darkest-desire) | 1.0.0 | Naimeron | 4 kB | auto | Puts the Corruptor system on other add-ons' ships. *Load last.* |
| 35 | [The Old Guard System Patcher](https://ftlmultiverse.boards.net/thread/191/guard-turret-control-system-sectors) | 1.0 | Arc | 4 kB | auto | Puts Old Guard systems on other add-ons' ships. *Load last.* |
| 36 | [Outer Expansion: Systems](https://ftlmultiverse.boards.net/thread/107/outer-expansion-sectors-lore-ships) | 1.2 | Arc | 550 kB | auto | Systems used by Outer Expansion. *Load last.* |
| 37 | [More Mannable Systems](https://ftlmultiverse.boards.net/thread/73) | 2.1 | kokoro11 | 1.2 MB | [page](https://ftlmultiverse.boards.net/thread/73) | Lets crew man more systems than the usual six. *Load last.* |
| 38 | [C.U.R.A. Meta-Encounter](https://github.com/yamahuser/FTL-Thor-Multiverse/tree/main/mods/extras) | 1.1 | FTL Thor project | 3 kB | auto | An optional C.U.R.A. fight in sector 1. Made for this project. |
| 39 | [Extra Weapons Page](https://github.com/yamahuser/FTL-Thor-Multiverse/tree/main/mods/extras) | 1.0 | FTL Thor project | 2 kB | auto | Moves chosen add-on weapons onto extra store pages. Made for this project. *Load after the weapon add-ons.* |

Mods 34 to 37 are compatibility patches that must stay last. Mod 5 is Multiverse's read-me and changes nothing.
If a mod has a newer version than the one listed, the downloader refuses it (the hash will not match); the app itself
accepts any version you import.

## Credits

Every mod belongs to its authors, listed above and on their pages. Please get them from those pages and support their
work there. FTL: Multiverse is by the Multiverse Team, Hyperspace by the FTL Hyperspace team.
