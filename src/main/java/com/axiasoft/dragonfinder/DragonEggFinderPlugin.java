package com.axiasoft.dragonfinder;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginCommand;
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

/**
 * Read-only scanner for placed {@code minecraft:dragon_egg} blocks.
 *
 * <p>Owner-only: the command can be run exclusively by the server console or by
 * the single player whose UUID is configured as {@code owner-uuid} in
 * {@code config.yml}. Every message produced by a search (progress, results,
 * completion) is sent only to that verified owner (or the console) — nothing
 * is ever broadcast to other players, and non-owners get no tab-completion
 * suggestions and no search output at all.
 */
public final class DragonEggFinderPlugin extends JavaPlugin implements TabCompleter {
    private static final Pattern REGION_NAME = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");
    private Search search;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        PluginCommand command = getCommand("finddragonegg");
        if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
        }

        getLogger().info("Netheraxia Dragon Egg Finder enabled (owner-only). Use /finddragonegg");

        if (ownerUuid().isEmpty()) {
            // Console-only notice: this is never shown to in-game players.
            getLogger().warning("owner-uuid is not set in config.yml, so NO player can use "
                    + "/finddragonegg yet (console only).");
            getLogger().warning("Set owner-uuid to the server owner's UUID and restart. "
                    + "Operator UUIDs (console only, copy one if needed):");
            for (OfflinePlayer op : Bukkit.getOperators()) {
                getLogger().warning("  OP: " + op.getName() + " = " + op.getUniqueId());
            }
        }
    }

    @Override
    public void onDisable() {
        if (search != null && search.task != null) search.task.cancel();
    }

    /**
     * The one and only player allowed to use this plugin: the server console
     * (always allowed) or the player matching {@code owner-uuid} in config.yml.
     * Operators/admins are NOT allowed unless they are that configured owner.
     */
    private boolean isOwner(CommandSender sender) {
        if (sender instanceof ConsoleCommandSender) {
            return true;
        }
        if (sender instanceof Player player) {
            String uuid = ownerUuid();
            return !uuid.isEmpty() && uuid.equalsIgnoreCase(player.getUniqueId().toString());
        }
        return false;
    }

    private String ownerUuid() {
        String uuid = getConfig().getString("owner-uuid", "");
        return uuid == null ? "" : uuid.trim();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        // Non-owners must not even see suggestions for this command.
        if (!isOwner(sender) || args.length != 1) {
            return List.of();
        }
        return "cancel".startsWith(args[0].toLowerCase()) ? List.of("cancel") : List.of();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        // Owner-only gate FIRST, before anything else. A non-owner never learns
        // whether a search is running and never receives any search output:
        // every result below goes only to the verified owner (or console).
        if (!isOwner(sender)) {
            if (sender instanceof Player player && player.isOp()) {
                // Message goes ONLY to the person who typed the command (and is
                // an operator themselves, e.g. the owner before owner-uuid is
                // configured) — it is never broadcast to other players.
                player.sendMessage("§cOnly the server owner can use /finddragonegg.");
            }
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("cancel")) {
            if (search == null) {
                sender.sendMessage("§eNo active dragon-egg search.");
            } else {
                if (search.task != null) search.task.cancel();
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
            // Completion output goes only to the verified owner who started the
            // search (stored in search.owner) — never broadcast to other players.
            search.owner.sendMessage("§aSearch complete. Chunks checked: §f" + search.checked
                    + "§a. Dragon eggs found: §f" + search.found);
            if (search.found == 0) {
                search.owner.sendMessage("§7No dragon egg blocks were found in the existing region files of currently loaded worlds.");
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
                            // Found locations are reported only to the owner.
                            search.owner.sendMessage("§dDragon Egg found: §fWorld=" + ref.world.getName()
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
                search.owner.sendMessage("§7Progress: " + search.checked + " chunks checked; "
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
        /** Verified owner (or console) who started the search — the ONLY recipient of its output. */
        final CommandSender owner;
        final Queue<ChunkRef> queue;
        int checked;
        int skipped;
        int found;
        BukkitTask task;

        Search(CommandSender owner, Queue<ChunkRef> queue) {
            this.owner = owner;
            this.queue = queue;
        }
    }
}
