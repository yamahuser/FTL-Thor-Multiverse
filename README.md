# FTL Thor Multiverse

**FTL: Faster Than Light with FTL: Multiverse and your choice of add-on mods, on Android, made for the dual-screen
AYN Thor.** The upper screen shows your ship, the lower screen the enemy and your controls, and the whole game plays
with the Thor's controller, touch, or both.

<p align="center">
  <img src="docs/images/thor-fight.jpg" width="70%" alt="A fight on the Thor: your ship on the upper screen, the enemy ship and the systems on the lower screen" />
</p>

- **Multiverse 5.5.1 with Hyperspace**, plus any add-ons in any order: the author's tested list of 39 mods, or your own.
- **Both screens used:** your ship, systems and weapons above; the enemy ship (or big Jump, Ship and Store buttons
  between fights) below, big enough to tap.
- **Full controller support** on the Thor, including the hangar, ship list, stores, upgrades, events, the beacon map,
  menus and aiming: the D-pad moves around every window.
- **Saves you can't lose:** every save keeps dated copies you can restore from the title screen.
- **Mods cached once:** the first start with a set of mods prepares it; after that it starts in about 7 seconds on the Thor.
- **Clock and battery** on the lower screen, since the game hides the status bar.

> **You need your own copy of FTL** (Steam, GOG or Humble). This project contains no FTL game files: the app reads
> `ftl.dat` from your copy. FTL is © Subset Games. This is an unofficial fan project, not affiliated with Subset Games
> or the Multiverse team.

## Install

1. **Get the app:** download the APK from [Releases](https://github.com/yamahuser/FTL-Thor-Multiverse/releases) and install it on the device (allow installing
   from unknown sources when Android asks).
2. **Copy `ftl.dat`** from your PC's FTL folder (about 280 MB; in Steam: right-click FTL > Manage > Browse local
   files) to the device, anywhere you like.
3. **First start:** the app asks for `ftl.dat`. Pick it; it is copied into the app once.
4. **Multiverse:** the app offers to download Hyperspace and Multiverse from their official releases (about 730 MB)
   or to pick files you already have. This also happens once.
5. **Mods (optional):** on the title screen, lower screen, **Mod add-ons** > **My mods**. See [docs/MODS.md](docs/MODS.md)
   for the tested list and the three ways to add mods.
6. **Play.** The first start with a new set of mods builds a cache; after that, starting takes about 15 seconds.

> Already using the original FTLDS app? This build is signed differently, so Android asks you to uninstall the old app
> first, and that deletes its saves. Copy your saves off first.

<p align="center">
  <img src="docs/images/my-mods.jpg" width="48%" alt="My mods: tick mods on or off and move them up or down" />
  <img src="docs/images/saves.jpg" width="40%" alt="Saves and backups: dated copies of the run and profile" />
</p>

## Controls

The short version: **left stick** moves the cursor, **A** clicks, **B** right-clicks or goes back, the **right stick**
picks and powers systems and weapons, **R1** fires or uses them, the **D-pad** steps through targets on the lower
screen, **X** pauses, **Start** opens the menu. Touch works everywhere: tap to click, long-press to right-click.

Full tables: [docs/CONTROLS.md](docs/CONTROLS.md). Every detail: [docs/Thor-controller.md](docs/Thor-controller.md).

## Mods

[docs/MODS.md](docs/MODS.md) lists the 39 tested add-ons with their authors, pages and load order, and explains:

- **Download listed** in the app (no computer needed) for the 18 mods with direct links;
- [`tools/ftl-mods.py`](tools/ftl-mods.py) on a computer to download, check and order any selection of them;
- **Import from folder** for any `.zip` / `.ftl` mod you have.

## Devices

Built and tested on the **AYN Thor** (1920×1080 upper and 1240×1080 lower screen). It needs Android 8 or newer on a
64-bit ARM device. Other Android devices may work; they are not tested.

With the full 39-mod list on the Thor: a steady 60 fps in fights, about 13 s from launch to the game once
cached.

## Build from source

Requirements: JDK 17 or 21 and the Android SDK (platform 34; NDK 27 only to rebuild the native Lua library, which is
checked in under `multiverse/src/main/jniLibs`).

```
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell cmd package compile -m speed -f com.pocketwormhole.thordeck13   # optional: compiles ahead of time, faster fights
```

Without your own signing key the release is signed with the debug key. The Multiverse engine is in `multiverse/`, the
base game in `app/`, the native Lua 5.3 bridge in `multiverse/native/`. More: [multiverse/README.md](multiverse/README.md).

## Credits

This is a fork of [FTLDS](https://github.com/mrmushrooms11/FTLDS) by mrmushrooms11, the dual-screen Thor port. It builds on
[Pocket Wormhole](https://github.com/adamkulik/pocket-wormhole) and the
[FTL: Unofficial Browser Edition](https://github.com/911bob2/ftl-unofficial-browser-edition) engine, which come from
[Project Wormhole](https://gitlab.com/znixian/xftl) by Campbell Suter (ZNix) and contributors, a clean-room
reimplementation of the FTL engine. [FTL: Multiverse](https://github.com/FTL-Multiverse-Team/FTL-Multiverse-Releases)
is by the Multiverse Team, [Hyperspace](https://github.com/FTL-Hyperspace/FTL-Hyperspace) by its team, and every add-on
by the authors named in [docs/MODS.md](docs/MODS.md). Third-party components are listed in [NOTICE.md](NOTICE.md).

## License

GPL-2.0-or-later for the app ([LICENSE](LICENSE)); the Multiverse engine in `multiverse/` is AGPL-3.0-or-later
([multiverse/LICENSE](multiverse/LICENSE)), as upstream. FTL and its assets are not covered and not included.
