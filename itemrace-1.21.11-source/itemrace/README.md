# Item Speedrun - Fabric, Minecraft 1.21.11

This ZIP is SOURCE CODE. You must build it into a .jar before it works in-game.

## Build
Requirements: JDK 21, Gradle 9.2.1 (or just open the folder in IntelliJ IDEA and let it import).
    gradle build
Result: build/libs/itemrace-1.0.0.jar  (NOT the "-sources" jar)
Put that jar + Fabric API 0.141.1+1.21.11 (or newer for 1.21.11) in .minecraft/mods with Fabric Loader 0.18+.

If the build breaks (version drift): generate a fresh 1.21.11 project at https://fabricmc.net/develop/template ,
then copy this project's `src/` folder over the template's `src/` and keep the template's build files.
Change the mod id in fabric.mod.json only if you changed the packages.

## Modes
Server mode: world runs the race (shared timer, vote, leaderboard).
 * Singleplayer / LAN host (and ops on a server) get a Yes/No prompt on join. Yes = enable + start. No = client-only.
 * Or `/itemrace start`.
Client-only mode: visual only, sends nothing to the server (safe on public servers).
 * `/irc start`. Picks from a curated survival item list, RTA/IGT timer counts up. Recipes are NOT shown in this mode
   (the server never sends recipes to the client since 1.21.2).

## Commands
Server (op or singleplayer/LAN host): /itemrace start|stop|skip|status, /itemrace rounds <n>, /itemrace votetime <sec>,
  /itemrace time <minutes>|infinite|default
Client (anyone): /irc start|stop|vote, /irc rounds <n>, /irc time <minutes>|infinite

## Rules implemented
* 5 random obtainable items per round, most votes wins, ties -> random among top. Vote or press "Ready"; non-voters
  count as ready after 60s (/itemrace votetime).
* Round ends when everyone online finished or the timer (default 20:00 multiplayer, none solo) ends; unfinished = failed.
* Top 3 per round score 3/2/1. Final standings after the last round (default 7).
* Hints: recipe grid (crafting/smelting), "Break: X" (block drops, simulated from real loot tables), "Kill: X" (built-in mob drop list).
* Not scanned: chest loot and villager trades (items you trade for still count when you finish).
* Edit `ItemFilter.BANNED` / `CREATIVE_ONLY` to remove brutal or impossible targets.
