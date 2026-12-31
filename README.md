# Project: Rovia

A Fabric mod for Minecraft 1.21.11 bringing Roblox-style games to Minecraft.
Three games so far: **Rovia Battlegrounds**, **Egg Heist** and **Mech Battles**.

## Install
Needs Fabric Loader and Fabric API. Put the jar in `mods/`. In multiplayer, the
server and every player need it, and PvP must be on.

## Play
The main menu is a game hub: **Play** on a tile opens the "Project Rovia" world and joins that game.
In any world, the same things are commands:

- `/rovia arena` joins Battlegrounds with your last fighter; `/rovia arena <fighter>` picks breaker, arc,
  tempest, servo, vex, kestrel or panel (operators only, except in single player).
- `/rovia sag` joins Egg Heist.
- `/rovia mech` joins Mech Battles.
- `/rovia leave` takes you back to where you were.

Maps are built high above the world the first time they're needed, and saved with it, along with
your game, fighter, coins and eggs (`rovia.json` in the world folder).

### Battlegrounds

| Control | Action |
|---|---|
| Left click | Four-hit combo |
| Switch to slot 1-4 | Use that move |
| Click a trash can, then left click | Pick it up, then throw it |
| G | Ultimate |
| R | Dash |
| Left Alt (hold) | Block attacks from the front |

### Egg Heist
Buy eggs at the market and they earn coins in your nest. Click an egg in another nest to steal it and
carry it home. Punch a thief to make them drop yours. Stand on your lantern to shield your nest, and
sneak-click your own egg to sell it. Two grey nests are guarded by sentries, so you can raid alone.

### Mech Battles
| Control | Action |
|---|---|
| Left / right click | Use your left / right arm |
| G | Grab an arm and pull. Damaged arms come off |
| R | Boost |
| H | Hangar: buy and fit heads, cores, arms, legs, systems and paint |

Damage is tracked for the head, core, each arm and the legs. Earn scrap by taking arms and
destroying mechs. Practice drones join when you play.

## Build
`./gradlew build` (Java 21). The jar is in `build/libs/`.

`tools/PreviewLoadingScreen.java` renders the loading screen to a PNG without the game.

`tools/make_menu_theme.py` (needs Pillow) redraws the menu textures.
