# Multiverse mode for FTL Thor 0.9

Native Android adaptation of https://github.com/911bob2/ftl-unofficial-browser-edition (upstream 2.2.1 source). See LICENSE and notices for contributors and licence terms. The Java and Kotlin engine packages have been relocated so the original Thor game can coexist with the Hyperspace engine. Multiverse runs in a separate Android process. The Thor launcher, pack verification, private save directory and second-display targeting viewer are integrated locally.

Mod archives and original game assets are obtained by the player. The launcher accepts the exact 1.23.2 Hyperspace archive or its inner Hyperspace.ftl, Multiverse 5.5 Assets and 5.5.1 Data. It can also download the official releases. Files are verified before installation. Mod scripts use a private filesystem. Run, profile and settings are saved under files/multiverse-551. The mod engine uses its upstream touch layout with a dedicated enlarged enemy target display during combat.

Build with JDK 17, Android SDK 34 and Gradle 8.7 using the root gradlew :app:assembleDebug. Libraries for arm64-v8a and x86_64 are included. To rebuild either from source, set ANDROID_NDK_HOME to NDK 27.3.13750724 and run build-lua.sh from this directory.

## Add-on catalogue

| Add-on | Download source |
|---|---|
| The Renegade Collection | [English 2.6](https://github.com/ftl-mv-translation/trc/tree/82c9ee2325ce7e8cfa53582a8aade4e7d83732c3) |
| Forgotten Races | [English 17.0.47 data and 17.0.5 assets](https://github.com/ftl-mv-translation/forgotten-races/tree/b38c96fe17cdf4f34e56a5f7e11788ac5b2ae7c7) |
| The Outer Expansion | [v7.1.10](https://github.com/arcburnergit/FTL-Outer-Expansion/releases/tag/v7.1.10) |
| R&D | [v1.5.8](https://github.com/arcburnergit/RAD-FTL-MV-Addon/releases/tag/v1.5.8) |
| Lily’s Beam Emporium | [v1.6.4](https://github.com/IonShieldQuad/lilys-beam-emporium/releases/tag/v1.6.4) |
| Judge Boon Selector | [v1.10.0](https://github.com/benediktwerner/FTL-Multiverse-Judge-Boon-Selector-Mod/releases/tag/v1.10.0) |

Tap **Select all**, then **Play selected** to run all six. Forgotten Races enables The Renegade Collection. [Fusion 0.1.6](https://github.com/MV-Fusion-Team/FTL-Multiverse-Fusion/releases/tag/v0.1.6) loads before Renegade, followed by both Forgotten Races asset files and its data. The four original add-ons follow in their v0.8 order. Forgotten Races also enables multi-ship encounters, so Thor downloads Zuggo’s [Multi-Ship Fix 1.0](https://ftlmultiverse.boards.net/thread/233/multi-ship-fix) and applies its Sylvan and Leah event corrections before the Outer Expansion compatibility patch, which loads last. The catalogue pins both asset size and SHA-256. Downloads stay on the device for offline play. Each enabled combination has a version-specific directory under `files/multiverse-551/profiles/`. Base Multiverse and existing v0.8 add-on selections keep their save paths.

The port resolves the mixed-case Forgotten Races script filenames, uses the bundled icons for its Clicker system, accepts whitespace in animation frame coordinates and resolves the current ship’s room list even while a new ship is being generated. It also corrects the final room index in The Outer Expansion’s whale oxygen callback.

The port registers Lua-created stat boosts with the game's boost registry and accepts the singular missile type used by The Outer Expansion. Its Lanius map icons are resolved to the corresponding shipped images. R&D uses the base Multiverse strong-hull icon for its temporary hull readout because its release omits that icon.
