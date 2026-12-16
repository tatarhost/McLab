# CheatLab Client — Fabric 1.21.1

This is the actual in-game client-side Minecraft mod, not the McLab desktop editor.

## Build
Requires JDK 25 to run the current Fabric Loom build. The mod compiles to Java 21 bytecode.
From this directory run:

```sh
gradle --no-daemon clean build
```

The remapped mod is:
`build/libs/cheatlab-client-1.0.0.jar`

## Install
1. Install Fabric Loader for Minecraft 1.21.1.
2. Install Fabric API for Minecraft 1.21.1.
3. Put `cheatlab-client-1.0.0.jar` in the game's `mods` folder.
4. Start the Fabric profile and press **J** in a world.

## Menu
Five tabs, twenty entries each. The rounded dark/purple menu has module search, toggles, Save and Load. Settings are saved to `.minecraft/config/cheatlab-client.json`.

The module set focuses on client-side HUD, information, visual preferences, and local quality-of-life toggles. It does not contain injection, memory manipulation, anti-cheat bypasses, combat automation, or player tracking.
