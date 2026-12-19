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
 * Isolated players: until the time runs out or an administrator lifts it, nothing they do reaches the world. Their
 * actions are cancelled before any other plugin sees them, and only their own screen is told that blocks broke or
 * appeared, so they can carry on without effect. The list is kept in a file, so rejoining or restarting changes nothing.
 */
public final class Isolation implements Listener {
    private final Main plugin;
    private final IsolationList list;

    public Isolation(Main plugin, java.nio.file.Path file) throws java.io.IOException {
        this.plugin = plugin;
        this.list = new IsolationList(file);
    }

    /** {@code until} in epoch milliseconds, 0 until lifted. Isolating again replaces the time. */
    public void add(UUID id, String name, long until, String by) throws java.io.IOException {
        list.put(id, new IsolationList.Entry(name, until, by));
    }

    /** Lifts the isolation by name (any case) and gives the real blocks around back to the screen; the name, or null. */
    public String remove(String name) throws java.io.IOException {
        for (var entry : list.active(System.currentTimeMillis()).entrySet()) {
            if (!entry.getValue().name().equalsIgnoreCase(name)) continue;
            lift(entry.getKey());
            return entry.getValue().name();
        }
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        String name = player.getName();
        IsolationJoinNotice.announce(list, id, System.currentTimeMillis(),
                () -> plugin.info("log.isolationJoin", name, id),
                () -> plugin.getServer().getOnlinePlayers().values().stream()
                        .map(admin -> new IsolationJoinNotice.Recipient(admin.getUniqueId(),
                                admin.hasPermission("tokaprotect.admin"),
                                () -> admin.sendMessage(plugin.text(admin, "isolate.joined", name))))
                        .toList());
    }
    /** Lifts those whose time has run out; called every few seconds. */
    public void expire() {
        long now = System.currentTimeMillis();
        for (var entry : list.expired(now).entrySet()) {
            try {
                lift(entry.getKey());
                plugin.info("log.isolationEnded", entry.getValue().name());
            } catch (java.io.IOException failure) {
                plugin.getLogger().warning("isolated.txt: " + failure.getMessage());
            }
        }
    }

    private void lift(UUID id) throws java.io.IOException {
        list.remove(id);
        plugin.getServer().getPlayer(id).ifPresent(this::refresh);
    }

    private void refresh(Player player) {
        // The screen still shows what was pretended; loading the chunks again puts the truth back.
        for (var index : new java.util.ArrayList<>(player.usedChunks.keySet())) {
            int x = cn.nukkit.level.Level.getHashX(index), z = cn.nukkit.level.Level.getHashZ(index);
            if (Math.abs(x - (player.getFloorX() >> 4)) <= 4 && Math.abs(z - (player.getFloorZ() >> 4)) <= 4)
                player.getLevel().requestChunk(x, z, player);
        }
        player.getInventory().sendContents(player);
    }

    public java.util.Collection<IsolationList.Entry> entries() { return list.active(System.currentTimeMillis()).values(); }

    private boolean held(Player player) { return player != null && list.holds(player.getUniqueId(), System.currentTimeMillis()); }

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
}
