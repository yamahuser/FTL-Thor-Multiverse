# FTL Thor 0.6

Continues the supplied FTL Thor 0.5 source. Android package remains
`com.pocketwormhole.android`; version code 17, version name `0.2.7-thor.6`.

## Changes

- Enemy bow faces left using a counter-clockwise quarter-turn. Drawing and
  touch mapping use the same affine transform and its inverse. The transform
  is retained throughout a drag so room taps and beam endpoints agree.
- Aiming immediately suppresses tooltips, including the first frame after a
  weapon is selected. Beam, hacking, mind-control and teleporter targeting
  also suppress tooltip overlays.
- Combat HUD tooltips, crew feedback and the power popup render on the upper
  display with their controls. Full menus, maps, events, shop and ship windows
  stay on the lower display. Out of combat, console popups stay below.
- Lower-display tooltips use an isolated capture layer, preventing fragments
  from appearing again inside cropped HUD controls or the rotated enemy view.
  Their size is capped and placement follows the triggering control.
- Crew drawers and shop/ship inspectors are excluded from underlying crops
  before their single enlarged copy is drawn. Passive popup areas absorb taps
  instead of activating covered controls. Power modals use a single crop.
- Enemy-display touches no longer hover or activate player HUD controls,
  doors or roster entries at coincident engine coordinates. Beam updates keep
  the actual enemy coordinates, and boarded crew remain selectable.

## Build and checks

Build with JDK 17, Android SDK 34 and Gradle 8.7:

```
./gradlew :app:assembleDebug
```

The standalone geometry check exercises 504 assertions across three hull
shapes and three display shapes: left-facing bow, room coordinate round trips,
beam directions and endpoints outside the hull. With Kotlin installed:

```
kotlinc app/src/main/java/com/pocketwormhole/android/EnemyDeckTransform.kt checks/EnemyDeckTransformCheck.kt -include-runtime -d geometry-check.jar
java -jar geometry-check.jar
```

The Android build and geometry checks pass. APK signature and version are
checked during packaging. No connected Thor was available for live gameplay
or dual-display rendering tests.

## Thor playtest

- Select a powered laser, tap bow/stern rooms, and confirm the target markers.
- Draw beam paths in both directions, including a drag beyond the hull edge.
- Confirm aiming clears all weapon descriptions immediately.
- Check crew skills and power controls during combat (upper) and cruising
  (lower); check shop inspectors, event choices, maps and pause/quit dialogues.
- Verify the title/hangar layout and imported game data still work after an
  in-place update. Original FTL game data is not included.

## Rendering note

The GL surface has three horizontal tiles: visible upper display, hidden clean
lower-display base, and hidden tooltip layer. PixelCopy copies the two hidden
tiles together. This adds one tile to the previous surface and roughly doubles
the lower-display capture bitmap allocation; device performance needs a Thor
playtest. Save format and game-data importer are unchanged.
