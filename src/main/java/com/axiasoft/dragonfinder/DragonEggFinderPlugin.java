package com.axiasoft.dragonfinder;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Queue;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DragonEggFinderPlugin extends JavaPlugin {
    private static final Pattern REGION_NAME = Pattern.compile("r\.(-?\\d+)\.(-?\\d+)\\.mca");
    private Search search;

    @Override
    public void onEnable() {
        getLogger().info("Dragon Egg Finder enabled. Use /finddragonegg");
    }

    @Override
    public void onDisable() {
        if (search != null && search.task != null) search.task.cancel();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("cancel")) {
            if (search == null) {
                sender.sendMessage("§eNo active dragon-egg search.");
            } else {
                search.task.cancel();
                sender.sendMessage("§cSearch cancelled. Chunks already visited were not modified.");
                search = null;
            }
            return true;
        }

        if (search != null) {
            sender.sendMessage("§eA search is already running. Use /finddragonegg cancel to stop it.");
            return true;
        }

        Queue<ChunkRef> queue = collectExistingChunks();
        if (queue.isEmpty()) {
            sender.sendMessage("§cNo existing region chunks were found in the loaded Bukkit worlds.");
            return true;
        }

        search = new Search(sender, queue);
        sender.sendMessage("§aDragon Egg search started. Existing region chunks queued: §f" + queue.size());
        sender.sendMessage("§7This is read-only. It does not generate chunks or change blocks.");
        search.task = Bukkit.getScheduler().runTaskTimer(this, () -> scanNext(), 1L, 1L);
        return true;
    }

    private Queue<ChunkRef> collectExistingChunks() {
        Queue<ChunkRef> result = new ArrayDeque<>();
        for (World world : Bukkit.getWorlds()) {
            File regionDir = new File(world.getWorldFolder(), "region");
            File[] files = regionDir.listFiles((dir, name) -> REGION_NAME.matcher(name).matches());
            if (files == null) continue;

            List<File> sorted = new ArrayList<>(List.of(files));
            sorted.sort(Comparator.comparing(File::getName));
            for (File file : sorted) {
                Matcher matcher = REGION_NAME.matcher(file.getName());
                if (!matcher.matches()) continue;
                int regionX = Integer.parseInt(matcher.group(1));
                int regionZ = Integer.parseInt(matcher.group(2));
                for (int localX = 0; localX < 32; localX++) {
                    for (int localZ = 0; localZ < 32; localZ++) {
                        result.add(new ChunkRef(world, regionX * 32 + localX, regionZ * 32 + localZ));
                    }
                }
            }
        }
        return result;
    }

    private void scanNext() {
        if (search == null) return;
        if (search.queue.isEmpty()) {
            search.sender.sendMessage("§aSearch complete. Chunks checked: §f" + search.checked
                    + "§a. Dragon eggs found: §f" + search.found);
            if (search.found == 0) {
                search.sender.sendMessage("§7No dragon egg blocks were found in the existing region files of currently loaded worlds.");
            }
            search.task.cancel();
            search = null;
            return;
        }

        ChunkRef ref = search.queue.poll();
        try {
            // false = do not generate a missing chunk.
            if (!ref.world.isChunkGenerated(ref.x, ref.z)) {
                search.skipped++;
                return;
            }

            boolean wasLoaded = ref.world.isChunkLoaded(ref.x, ref.z);
            Chunk chunk = ref.world.loadChunk(ref.x, ref.z, false);
            if (chunk == null) {
                search.skipped++;
                return;
            }

            int minY = ref.world.getMinHeight();
            int maxY = ref.world.getMaxHeight();
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    for (int y = minY; y < maxY; y++) {
                        Block block = chunk.getBlock(x, y, z);
                        if (block.getType().name().equals("DRAGON_EGG")) {
                            search.found++;
                            search.sender.sendMessage("§dDragon Egg found: §fWorld=" + ref.world.getName()
                                    + " §7(" + ref.world.getEnvironment() + ") §fX=" + block.getX()
                                    + " Y=" + block.getY() + " Z=" + block.getZ());
                        }
                    }
                }
            }
            search.checked++;

            // Leave chunks that were already loaded alone; unload only chunks this scan loaded.
            if (!wasLoaded) {
                Bukkit.getScheduler().runTask(this, () -> ref.world.unloadChunkRequest(ref.x, ref.z));
            }

            if (search.checked % 100 == 0) {
                search.sender.sendMessage("§7Progress: " + search.checked + " chunks checked; "
                        + search.queue.size() + " queued; " + search.found + " found.");
            }
        } catch (Exception ex) {
            search.skipped++;
            getLogger().warning("Could not inspect chunk " + ref.x + "," + ref.z + " in "
                    + ref.world.getName() + ": " + ex.getMessage());
        }
    }

    private record ChunkRef(World world, int x, int z) {}

    private static final class Search {
        final CommandSender sender;
        final Queue<ChunkRef> queue;
        int checked;
        int skipped;
        int found;
        BukkitTask task;

        Search(CommandSender sender, Queue<ChunkRef> queue) {
            this.sender = sender;
            this.queue = queue;
        }
    }
}
