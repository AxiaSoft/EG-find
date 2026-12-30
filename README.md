# Netheraxia Dragon Egg Finder

A read-only **Paper** plugin that searches already-existing region files in every Bukkit-loaded world for placed `minecraft:dragon_egg` blocks.

**Owner-only:** `/finddragonegg` can be run exclusively by the server console or by the single player whose UUID is configured as `owner-uuid` in the plugin's `config.yml`. All search output (progress, results, found-egg locations) is sent **only** to that owner (or the console) — it is never broadcast to other players. Other players, including other OPs/admins, cannot use the command, get no tab-completion suggestions for it, and never see any of its output.

## Build
Requires JDK 27 (the Gradle toolchain in `build.gradle` is set to 27; `options.release=21` keeps the output bytecode at Java 21, so the JAR still runs on Paper 1.21.8 / Java 21 servers):
```bash
./gradlew build
```
On Windows use `.\gradlew.bat build` in PowerShell (or `gradlew.bat build` in CMD), and make sure `JAVA_HOME` points to the JDK 27 root folder (without `\bin`) with its `bin` folder above any old Oracle `javapath` entries in `PATH`. The plugin JAR will be in `build/libs/` (`NetheraxiaDragonEggFinder-1.1.0.jar`); a prebuilt copy is also committed at the repository root. Dependencies (Paper API 1.21.8) are downloaded from the PaperMC Maven repository automatically.

## Install
1. Stop the Netheraxia server.
2. Copy `NetheraxiaDragonEggFinder-1.1.0.jar` into the server's `plugins` folder.
3. Start the server once. The plugin creates `plugins/NetheraxiaDragonEggFinder/config.yml` and prints the UUIDs of all operators to the **console** (never in-game).
4. Stop the server, put the **owner's** UUID into `owner-uuid` in that `config.yml` (with quotes), then start the server again.
5. As the owner (that player must also be OP, see below), run `/finddragonegg`.
6. Stop a running search with `/finddragonegg cancel`.

Example `config.yml`:
```yaml
owner-uuid: "069a79f4-44e9-4726-a5be-fca90e38aaf5"
```

## Owner-only access — how it works
- **Console:** always allowed (results go to the server console/log).
- **Players:** allowed only if their UUID exactly matches `owner-uuid` in `config.yml`. If `owner-uuid` is empty, *no* player can use the command (console only) until the owner sets it and restarts.
- **Entry permission:** `plugin.yml` gates the command with `dragonfinder.owner` (default: `op`) so non-OP players don't even see the command in tab-completion/help. The UUID check on top of that is what restricts usage to the one owner — other OPs are rejected. The owner's account must therefore also be OP (or be granted `dragonfinder.owner` by a permission plugin).
- **Visibility:** search output is only ever sent to the verified owner who started the search (or the console). Nothing is broadcast. A non-owner who somehow runs the command gets no search output; an operator who typed it only sees a one-line "only the server owner" notice addressed to themselves.

## Important notes
- This plugin scans region files found in each loaded Bukkit world's `<world-folder>/region` directory.
- It checks only chunks already represented in those region files and calls `loadChunk(x, z, false)` so it does not intentionally generate new chunks.
- It scans incrementally (one chunk per server tick) to reduce long single-tick stalls, but a very large world can still take a long time and impose server load.
- Back up the world before installing any third-party plugin. The scanner itself does not place, remove, or edit blocks.
- Paper API compile target is 1.21.8. If the server is on a different major API version, the project may need a matching Paper API dependency.
