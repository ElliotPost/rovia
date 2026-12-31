# Project: Rovia

A Fabric mod for Minecraft 1.21.11 bringing Roblox-style games to Minecraft.
V1 has one game: **Rovia Battlegrounds**, an original arena fighter.

## Install
Needs Fabric Loader and Fabric API. Put the jar in `mods/`. In multiplayer, the
server and every player need it, and PvP must be on.

## Play
- `/rovia arena` builds a floating arena with mountains, trees and trash cans 40 blocks above you (needs operator / cheats).
- `/rovia join <fighter>` picks breaker, arc, tempest, servo, vex, kestrel or panel.
  Panel is the admin moveset, with cutscenes: operators only, except in a single player world. Run it again to teleport to the arena.
- `/rovia leave` stops fighting.

| Control | Action |
|---|---|
| Left click | Four-hit combo |
| Switch to slot 1-4 (keys or scroll) | Use that move |
| Click a trash can, then left click | Pick it up, then throw it |
| G | Ultimate (charges as you deal and take damage) |
| R | Dash |
| Left Alt (hold) | Block attacks from the front |

## Build
`./gradlew build` (Java 21). The jar is in `build/libs/`.

`tools/PreviewLoadingScreen.java` renders the loading screen to a PNG without the game.
