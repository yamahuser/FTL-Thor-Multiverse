# Controls

FTL Thor is built for the AYN Thor: two screens, a full controller, and touch on both screens. You can play with
touch only, the controller only, or both at once. The full reference, with every edge case, is
[Thor-controller.md](Thor-controller.md).

## The two screens

| Upper screen | Lower screen |
|---|---|
| Your ship and the whole game HUD (hull, scrap, fuel, missiles, drones, oxygen, crew, systems, weapons and the FTL button), in a fight and between fights | In a fight: the enemy ship, big enough to target with a finger. Between fights: the same starfield with big **Jump**, **Ship**, **Store** (at a store) and **Menu** buttons, pause and crew abilities. Beside a ship that is not hostile (a store's trader, a neutral event ship): that ship, with **Jump**, **Ship** and **Store** in a column next to it |
| Events: the text and choices in a big box. Long texts scroll (D-pad or the scroll bar) |  |
| The game's menus (hangar, ship list, options, statistics) | On the title screen: the **Options** panel (mods, controller settings, saves) |
|  | The time and battery level, next to the pause button (red below 15 %) |

## Controller

A and B are the buttons as printed on the Thor.

| Button | What it does |
|---|---|
| **Left stick** | Moves the cursor on the upper screen |
| **D-pad** | Steps between targets on the lower screen (rooms, crew abilities and the **Jump**, **Ship** and **Store** buttons); in menus and windows, moves to the nearest option in that direction |
| **A** | Click: select crew, send them to a room, fire at the highlighted room, press a button. Hold and move to draw a selection box |
| **B** | Right-click: place crew exactly, take power off, cancel aiming. In menus: back |
| **Right stick ← →** | Highlight a system, then each weapon and drone |
| **Right stick ↑ ↓** | Add or remove power from the highlighted system, weapon or drone |
| **R1** | Use the highlighted thing: fire the weapon (then pick a room with A), launch a drone, cloak, hack... |
| **L1 + D-pad** | Select weapon 1 to 4 directly |
| **L2 / R2** | Open cargo / upgrades (press again to close) |
| **L3** | Move the cursor to the other screen |
| **Y** | Send crew back to their stations (**L1 + Y** saves stations) |
| **R3** | Autofire on/off (**L1 + R3** uses the selected crew's ability) |
| **X** or **Select** | Pause / unpause |
| **Start** | Pause menu |

Useful combinations:

- **Aim a weapon:** right stick to the weapon, **R1**, then pick the enemy room on the lower screen (D-pad or touch)
  and press **A**. The game pauses while you aim; **B** cancels.
- **Beam:** hold **A** where the beam starts, move, let go.
- **Teleporter:** put the crew on the pads, highlight the teleporter, **R1**, **R1** again, pick the enemy room, **A**.
- **Select all crew:** **L1 + L3**.

### Menus

| Screen | Controls |
|---|---|
| Title, pause menu, options, statistics | D-pad to move, **A** to press, **B** to go back |
| "Are you sure?" boxes (Restart, Hangar, Main Menu) | Open on **NO**; D-pad ← → (or ↑ ↓) between YES and NO, **A** answers, **B** is no |
| Hangar | **L1 / R1** previous / next ship, **L2 / R2** layout A / B / C, D-pad and **A** for the buttons |
| Ship list | D-pad between ships, slot tabs and page arrows; **L1 / R1** turn the page; **A** picks the ship; **B** closes |
| Event box | D-pad ↑ ↓ between the choices (a long text scrolls first, so you read it all), **A** picks |
| Beacon map | D-pad from beacon to beacon, **A** jumps, **B** closes |
| Store | Opens on the first item. D-pad to an item (← → at the edge turns the page), **A** to buy or sell, **L1 / R1** Buy / Sell |
| Ship (upgrades, crew, cargo) | Opens on the first upgrade. D-pad around the grid, **A** buys a level, **Undo** and **Accept** at the bottom, **B** closes |

## Touch

| Gesture | Result |
|---|---|
| Tap | Click |
| Drag | Drag (move crew in a box, drag items, aim a beam) |
| Long press | Right-click |
| Tap an enemy room on the lower screen | Fire the selected weapon at it |

## Title screen options (lower screen)

| Button | What it does |
|---|---|
| **Mod add-ons** | Pick add-ons and open **My mods** (switch mods on/off, change the order, import, download). See [MODS.md](MODS.md) |
| **Controller cursor** | Cursor speed and look |
| **Combat auto-pause** | Pause automatically when a fight starts |
| **Controller bindings** | The button list on screen |
| **Saves and backups** | Every save leaves a dated copy (the last 12 plus one a day for two weeks), and a run is copied before it is deleted. Tap a copy twice to restore it; what it replaces is kept too |
| **Launcher** | Back to the launcher (vanilla FTL, `ftl.dat`) |
