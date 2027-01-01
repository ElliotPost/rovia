# Project: Rovia

A Fabric mod for Minecraft 1.21.11 bringing Roblox-style games to Minecraft.
Twelve games: **Rovia Battlegrounds**, **Egg Heist**, **Mech Battles**, **Lantern Halls**, **Midnight Manor**,
**Calamity Isle**, **Driftworks**, **Ricochet**, **Blackout Lab**, **Ironbar Yard**, **Last Line** and
**Emberwood**.

## Install
Needs Fabric Loader and Fabric API. Put the jar in `mods/`. In multiplayer, the
server and every player need it, and PvP must be on.

## Play
Every player carries a **Rovia Games** book in the last hotbar slot. It can't be dropped or moved.
Right click it (or press **9** while fighting) to pick a game. The main menu's tiles do the same from
outside a world. `/rovia leave` is the only command: it takes you back to where you were.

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
| Left click | Swing your right arm |
| Right click | Swing your left arm |
| G | Yank an enemy arm. The third yank tears it off |
| R | Boost |
| H | Hangar: buy and fit heads, cores, arms, legs, systems and paint |

Damage is tracked for the head, core, each arm and the legs. Earn scrap by taking arms and
destroying mechs. You pilot from a glass cockpit in first person, in a large steel yard, and practice
drones join when you play.

### Lantern Halls
Fifty doors, played together, ending at a dead elevator. Your lantern burns oil; **sneak** to shutter it.
Keys hide in drawers, and some drawers bite. The lamps stutter before something arrives:

| Warning | What to do |
|---|---|
| Black tide | Get off the floor |
| Runaway trolley | Get off the red rug |
| Moth | Sneak |
| The Usher | Stand in a wardrobe (black wool floor) |
| The Listener | Hold still (looking around is fine) |
| The Snuffer | Turn and look behind you |

The halls run through seventeen kinds of room, from chapels and kitchens to a flooded cellar.
Porcelain figures move when you aren't watching them by lantern light. At door 50, find three fuses, set
the breakers to match the lamps and crank the generator while everything comes at once. Losing your nerve
there restarts only that room.

### Midnight Manor
A murder mystery for eight, in a manor, museum, winter lodge or ocean liner, with walls and furniture
that change each round; computer guests fill empty places. The **Stalker** stabs (left click) or throws
(right click). The **Warden** fires with right click, but shooting an innocent takes you both down; their
revolver can be picked up. **Guests** survive until dawn, and ten coins in a round buys a revolver.

### Calamity Isle
Survive a round of flood, meteors, tornado, earthquake, lightning, blizzard, acid rain or tidal wave. The
island is rebuilt after each one as a meadow village, desert outpost, frozen harbour or jungle, turned a
random way round. Blocks broken by anything but acid are thrown through the air and stay where they land.

### Driftworks
Start with a small raft. Right click with a material to add a block, left click to take it back, buy more at
the shop stalls and click **LAUNCH** to sail. Steer with left and right. Rocks, logs, ice, gates and cannons
knock blocks off; too much stone or iron without planks or floats sinks you. You earn gold for distance and
250 for reaching the treasure, and your raft is repaired after every run.

### Ricochet
A ball picks a target and rushes them. Right click just before it arrives to knock it at whoever you are
looking at. It speeds up with every parry; last one standing wins. Computer players fill the empty places.

### Blackout Lab
One Warden, four survivors, chosen at random. Survivors click a terminal and stay by it to hack it; four
hacked powers the exits. The Warden hits a survivor to knock them down, clicks to carry them and clicks a pod
to freeze them. Teammates click the pod to free them.

### Ironbar Yard
Click a sign to be a prisoner or a guard. Prisoners lift a keycard from behind a guard (or buy one with pay
from the work shift), take cutters from the guard room locker, cut the rusted bars and run out of the gate.
Guards click prisoners who are somewhere they shouldn't be.

### Last Line
A 10 km train ride across a desert boxed in by its own sky. Click the firebox to feed it coal and right
click to shoot. Every 500 m a ghost town appears: loot it, see the doctor or trader, then click the
firebox to leave. Husks only come out at night. At the back of the train you can buy walls, a faster
engine (towns arrive sooner), then a rifle and a minigun that never runs out.

### Emberwood
Survive 99 nights. Punch trees for wood and feed the campfire, pick berries (right click to eat), and walk
lost campers home so each night counts for more. At night the Hollow hunts anyone outside the firelight.
The world's clock follows the forest while you are there.

Spend wood on the signs by the south gate: walls (the gates open for you), four outposts that are safe
places out in the forest, a wood farmer that cuts one log a second, an iron axe that chops twice as fast,
and a flashlight that drives the Hollow off while you hold it (slot 2). Each camper you bring home gets a
tent, and all four earn you the big one. Nights, upgrades and campers are saved.

## Eternal Mode
Operators (or anyone in a private single-player world) can switch this on with the button at the bottom of
the game book. The next game joined starts with the best of everything, and nothing can knock you out.
It plays on a copy of your progress, so your real save is left as it was.

## Lobby
A newly created world starts you in a sky plaza with an archway to each game. `/rovia leave` in a game
returns there, and from the lobby it takes you out into the world. Older worlds can reach it from the book.

## Build
`./gradlew build` (Java 21). The jar is in `build/libs/`.

`tools/PreviewLoadingScreen.java` renders the loading screen to a PNG without the game.

`tools/make_menu_theme.py` (needs Pillow) redraws the menu textures, and `tools/make_skins.py` the skins
that computer characters wear.
