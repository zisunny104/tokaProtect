package dev.toka.protect.listener;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.block.BlockID;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.projectile.EntityProjectile;
import cn.nukkit.event.Cancellable;
import cn.nukkit.event.Event;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.Listener;
import cn.nukkit.event.block.*;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.ProjectileLaunchEvent;
import cn.nukkit.event.inventory.InventoryPickupArrowEvent;
import cn.nukkit.event.inventory.InventoryPickupItemEvent;
import cn.nukkit.event.inventory.InventoryTransactionEvent;
import cn.nukkit.event.player.*;
import cn.nukkit.item.ItemBucket;
import cn.nukkit.network.protocol.UpdateBlockPacket;
import dev.toka.protect.Main;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Isolated players: until they leave or an administrator lifts it, nothing they do reaches the world. Their actions are
 * cancelled before any other plugin sees them, and only their own screen is told that blocks broke or appeared, so they can
 * carry on without effect. Nothing is stored, so rejoining or restarting clears it.
 */
public final class Isolation implements Listener {
    private final Main plugin;
    private final Map<UUID, String> isolated = new LinkedHashMap<>();

    public Isolation(Main plugin) { this.plugin = plugin; }

    /** False when the player was already isolated. */
    public boolean add(Player player) { return isolated.putIfAbsent(player.getUniqueId(), player.getName()) == null; }

    /** Lifts the isolation by name (any case) and gives the real blocks around back to the screen; the name, or null. */
    public String remove(String name) {
        for (var entry : isolated.entrySet()) {
            if (!entry.getValue().equalsIgnoreCase(name)) continue;
            isolated.remove(entry.getKey());
            plugin.getServer().getPlayer(entry.getKey()).ifPresent(player -> {
                // The screen still shows what was pretended; loading the chunks again puts the truth back.
                for (var index : new java.util.ArrayList<>(player.usedChunks.keySet())) {
                    int x = cn.nukkit.level.Level.getHashX(index), z = cn.nukkit.level.Level.getHashZ(index);
                    if (Math.abs(x - (player.getFloorX() >> 4)) <= 4 && Math.abs(z - (player.getFloorZ() >> 4)) <= 4)
                        player.getLevel().requestChunk(x, z, player);
                }
                player.getInventory().sendContents(player);
            });
            return entry.getValue();
        }
        return null;
    }

    public java.util.List<String> names() { return java.util.List.copyOf(isolated.values()); }

    private boolean held(Player player) { return player != null && isolated.containsKey(player.getUniqueId()); }

    private <T extends Event & Cancellable> boolean stop(Player player, T event) {
        if (!held(player)) return false;
        event.setCancelled();
        return true;
    }

    /** Tells one screen, a moment after the core has sent the real block back, that something else is there. */
    private void pretend(Player player, Block at, int id, int meta) {
        Block fake = Block.get(id, meta);
        fake.x = at.x;
        fake.y = at.y;
        fake.z = at.z;
        var level = at.getLevel();
        fake.level = level;
        plugin.getServer().getScheduler().scheduleDelayedTask(plugin, () -> {
            if (held(player) && player.isOnline() && player.getLevel() == level)
                level.sendBlocks(new Player[]{player}, new Block[]{fake}, UpdateBlockPacket.FLAG_ALL_PRIORITY, Block.LAYER_NORMAL);
        }, 2);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        if (stop(event.getPlayer(), event)) pretend(event.getPlayer(), event.getBlock(), BlockID.AIR, 0);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent event) {
        Block block = event.getBlock();
        if (stop(event.getPlayer(), event)) pretend(event.getPlayer(), event.getBlockReplace(), block.getId(), block.getDamage());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onEmpty(PlayerBucketEmptyEvent event) {
        if (!stop(event.getPlayer(), event) || event.getBlockFace() == null) return;
        pretend(event.getPlayer(), event.getBlockClicked().getSide(event.getBlockFace()), ItemBucket.getBlockByDamage(event.getBucket().getDamage()), 0);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onFill(PlayerBucketFillEvent event) {
        if (stop(event.getPlayer(), event)) pretend(event.getPlayer(), event.getBlockClicked(), BlockID.AIR, 0);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        // Left clicks are left alone: cancelling one would also stop the break that the screen is meant to believe in.
        // The few things a left click changes by itself (fire, frames, lecterns, dragon eggs) are cancelled.
        if (!held(event.getPlayer())) return;
        if (event.getAction() == PlayerInteractEvent.Action.LEFT_CLICK_BLOCK || event.getAction() == PlayerInteractEvent.Action.LEFT_CLICK_AIR) {
            if (!leftClickChanges(event)) return;
        }
        event.setCancelled();
    }

    private static boolean leftClickChanges(PlayerInteractEvent event) {
        Block block = event.getBlock();
        if (block == null || block.getLevel() == null) return false;
        int id = block.getId();
        if (id == BlockID.ITEM_FRAME_BLOCK || id == BlockID.GLOW_FRAME || id == BlockID.LECTERN || id == BlockID.DRAGON_EGG) return true;
        if (event.getFace() == null) return false;
        int beside = block.getSide(event.getFace()).getId();
        return beside == BlockID.FIRE || beside == BlockID.SOUL_FIRE;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) { stop(event.getPlayer(), event); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageByEntityEvent event) {
        Entity damager = event.getDamager();
        if (damager instanceof EntityProjectile projectile) damager = projectile.shootingEntity;
        if (damager instanceof Player player) stop(player, event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onLaunch(ProjectileLaunchEvent event) {
        if (event.getEntity() instanceof EntityProjectile projectile && projectile.shootingEntity instanceof Player player) stop(player, event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onTransaction(InventoryTransactionEvent event) { stop(event.getTransaction().getSource(), event); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) { stop(event.getPlayer(), event); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(InventoryPickupItemEvent event) {
        if (event.getInventory().getHolder() instanceof Player player) stop(player, event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickupArrow(InventoryPickupArrowEvent event) {
        if (event.getInventory().getHolder() instanceof Player player) stop(player, event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onIgnite(BlockIgniteEvent event) {
        if (event.getEntity() instanceof Player player) stop(player, event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSign(SignChangeEvent event) { stop(event.getPlayer(), event); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onFrame(ItemFrameDropItemEvent event) { stop(event.getPlayer(), event); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBook(PlayerEditBookEvent event) { stop(event.getPlayer(), event); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBed(PlayerBedEnterEvent event) { stop(event.getPlayer(), event); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(PlayerChatEvent event) {
        if (plugin.getConfig().getBoolean("isolation.block-chat", false)) stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (plugin.getConfig().getBoolean("isolation.block-commands", false)) stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        if (isolated.remove(event.getPlayer().getUniqueId()) != null) plugin.info("log.isolationEnded", event.getPlayer().getName());
    }
}
