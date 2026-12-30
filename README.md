# Netheraxia Dragon Egg Finder

A read-only Paper plugin that searches already-existing region files in every Bukkit-loaded world for placed `minecraft:dragon_egg` blocks.

## Build
Requires JDK 21+ and Gradle:
```bash
gradle build
```
The plugin JAR will be in `build/libs/`.

## Install
1. Stop the Netheraxia server.
2. Copy `NetheraxiaDragonEggFinder-1.0.0.jar` into the server's `plugins` folder.
3. Start the server.
4. Run `/finddragonegg` as an operator.
5. Stop with `/finddragonegg cancel`.

## Important notes
- This plugin scans region files found in each loaded Bukkit world's `<world-folder>/region` directory.
- It checks only chunks already represented in those region files and calls `loadChunk(x, z, false)` so it does not intentionally generate new chunks.
- It scans incrementally (one chunk per server tick) to reduce long single-tick stalls, but a very large world can still take a long time and impose server load.
- Back up the world before installing any third-party plugin. The scanner itself does not place, remove, or edit blocks.
- Paper API compile target is 1.21.8. If the server is on a different major API version, the project may need a matching Paper API dependency.
