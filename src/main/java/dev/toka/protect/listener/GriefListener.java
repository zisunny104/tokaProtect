package dev.toka.protect.listener;

import cn.nukkit.Player;
import cn.nukkit.block.*;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.item.*;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.Listener;
import cn.nukkit.event.block.*;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.player.PlayerInteractEntityEvent;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.item.ItemID;
import cn.nukkit.math.AxisAlignedBB;
import cn.nukkit.math.BlockFace;
import cn.nukkit.math.SimpleAxisAlignedBB;
import cn.nukkit.nbt.NBTIO;
import dev.toka.protect.Main;
import dev.toka.protect.log.Action;
import dev.toka.protect.log.Falls;
import dev.toka.protect.log.LogRecord;
import dev.toka.protect.log.LogWriter;
import dev.toka.protect.log.States;
import dev.toka.protect.log.TileNbt;
import java.nio.ByteOrder;
import java.util.*;

/**
 * The damage the core reports no player for: things popping off, the other half of a door or bed, liquids washing things
 * away, fire, pistons, item frames and the few entities people build with. A spot that may be about to change is
 * remembered as it is and looked at again a few ticks later; whatever really differs is logged under whoever disturbed it.
 */
public final class GriefListener implements Listener {
    private static final int SETTLE_TICKS = 6;
    private static final int MAX_WAITING = 20_000;
    private static final int ENTITY_BYTES = 32_768;

    private record Spot(cn.nukkit.level.Level level, int x, int y, int z) {}
    private record Waiting(Falls.Who who, long time, int due, int id, int meta, byte[] tile) {}

    private final Main plugin;
    private final LogListener log;
    private final LogWriter<LogRecord> writer;
    private final TileNbt tiles;
    private final LinkedHashMap<Spot, Waiting> waiting = new LinkedHashMap<>();
    /** Liquids and fire creep for minutes, so their marks are kept apart and longer. */
    private final Falls liquids = new Falls(120_000L, 50_000);
    private final Falls fire = new Falls(300_000L, 50_000);
    private final Map<Long, Player> crystals = new HashMap<>();
    private int tick;
    private final cn.nukkit.scheduler.TaskHandler task;

    public GriefListener(Main plugin, LogListener log, LogWriter<LogRecord> writer, TileNbt tiles) {
        this.plugin = plugin;
        this.log = log;
        this.writer = writer;
        this.tiles = tiles;
        log.attach(this);
        task = plugin.getServer().getScheduler().scheduleDelayedRepeatingTask(plugin, new cn.nukkit.scheduler.Task() {
            @Override public void onRun(int currentTick) { flush(); }
        }, 1, 1);
    }

    /** Stops the repeating look; for a reload or shutdown. */
    public void stop() { task.cancel(); }

    private static Falls.Who who(Player player) { return new Falls.Who(player.getUniqueId(), player.getName(), null); }

    private static String world(Block block) { return block.getLevel().getFolderName(); }

    private static boolean passing(int id) {
        return id == BlockID.AIR || id == BlockID.WATER || id == BlockID.STILL_WATER || id == BlockID.LAVA || id == BlockID.STILL_LAVA || id == BlockID.FIRE;
    }

    /** Remembers how the spot looks now, to compare shortly. The first look at a spot wins. */
    private void watch(Block block, Falls.Who who, long time) {
        if (who == null || block == null || block.getLevel() == null || waiting.size() >= MAX_WAITING || !log.recording(block)) return;
        Spot spot = new Spot(block.getLevel(), block.getFloorX(), block.getFloorY(), block.getFloorZ());
        if (!waiting.containsKey(spot)) waiting.put(spot, new Waiting(who, time, tick + SETTLE_TICKS, block.getId(), block.getDamage(), tiles.capture(block)));
    }

    private void flush() {
        tick++;
        for (var it = waiting.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            Waiting was = entry.getValue();
            if (was.due() > tick) break;
            it.remove();
            Spot at = entry.getKey();
            try {
                if (at.level().getChunk(at.x() >> 4, at.z() >> 4, false) == null) continue;
                Block now = at.level().getBlock(at.x(), at.y(), at.z());
                // A change of state alone (a door opening, wire powering up, a crop growing) is not damage.
                if (now.getId() == was.id() || States.switched(was.id(), now.getId()) || passing(was.id()) && passing(now.getId())) continue;
                writer.offer(new LogRecord(was.time(), was.who().actor(), was.who().name(), was.who().cause(),
                        now.getId() == BlockID.AIR ? Action.BREAK : Action.CHANGE, at.level().getFolderName(), at.x(), at.y(), at.z(),
                        now.getId() == BlockID.AIR ? was.id() : now.getId(), now.getId() == BlockID.AIR ? was.meta() : now.getDamage(),
                        was.id(), was.meta(), was.tile()));
            } catch (RuntimeException error) {
                log.failed(error);
            }
        }
    }

    private static boolean twoPart(Block block) {
        return block instanceof BlockDoor || block instanceof BlockBed || block instanceof BlockDoublePlant;
    }

    private static final BlockFace[] PART_SIDES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

    /** Called before the core removes a block: the other half of a two-part block goes without an event of its own. */
    void broken(Player player, Block block) {
        liquids.disturbed(world(block), block.getFloorX(), block.getFloorY(), block.getFloorZ(), who(player), System.currentTimeMillis());
        if (!twoPart(block)) return;
        long now = System.currentTimeMillis();
        for (BlockFace face : PART_SIDES) {
            Block side = block.getSide(face);
            if (side.getId() == block.getId()) watch(side, who(player), now);
        }
    }

    /** Called before the core places a block: the second half appears without an event of its own. */
    void placed(Player player, Block block) {
        if (!twoPart(block)) return;
        long now = System.currentTimeMillis();
        for (BlockFace face : PART_SIDES) {
            if (face == BlockFace.DOWN) continue;
            Block side = block.getSide(face);
            if (side.getId() == BlockID.AIR || side.canBeReplaced()) watch(side, who(player), now);
        }
    }

    void poured(Player player, Block target) {
        liquids.disturbed(world(target), target.getFloorX(), target.getFloorY(), target.getFloorZ(), who(player), System.currentTimeMillis());
    }

    void lit(Player player, Block block) {
        fire.disturbed(world(block), block.getFloorX(), block.getFloorY(), block.getFloorZ(), who(player), System.currentTimeMillis());
    }

    Player crystalBreaker(Entity crystal) { return crystal == null ? null : crystals.remove(crystal.getId()); }

    /** A neighbour is about to be updated: blocks that hang on something may pop off right after. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onUpdate(BlockUpdateEvent event) {
        if (log.falls.isEmpty()) return;
        Block block = event.getBlock();
        if (block == null || block.getLevel() == null || passing(block.getId()) || block instanceof BlockFallable) return;
        if (!block.isTransparent() && block.getId() != BlockID.TNT) return;
        long now = System.currentTimeMillis();
        var found = log.falls.near(world(block), block.getFloorX(), block.getFloorY(), block.getFloorZ(), now);
        if (found == null) return;
        // Carry the mark on with its original time, so a column of cane follows but a redstone clock cannot keep it alive.
        log.falls.disturbed(world(block), block.getFloorX(), block.getFloorY(), block.getFloorZ(), found.who(), found.time());
        watch(block, found.who(), now);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFlow(LiquidFlowEvent event) {
        if (liquids.isEmpty()) return;
        Block source = event.getSource(), to = event.getTo();
        if (to == null || to.getLevel() == null) return;
        long now = System.currentTimeMillis();
        var found = liquids.near(world(source), source.getFloorX(), source.getFloorY(), source.getFloorZ(), now);
        if (found == null) return;
        liquids.disturbed(world(to), to.getFloorX(), to.getFloorY(), to.getFloorZ(), found.who(), now);
        if (source instanceof BlockLava) fire.disturbed(world(to), to.getFloorX(), to.getFloorY(), to.getFloorZ(), found.who(), now);
        if (!passing(to.getId())) watch(to, found.who(), now);
    }

    /** Liquids meeting and hardening into stone or obsidian. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHarden(BlockFromToEvent event) {
        Block block = event.getFrom();
        if (!(block instanceof BlockLiquid) || event.getTo() instanceof BlockLiquid || passing(event.getTo().getId())) return;
        long now = System.currentTimeMillis();
        var found = liquids.near(world(block), block.getFloorX(), block.getFloorY(), block.getFloorZ(), now);
        boolean attributed = found != null && log.recording(block);
        if (!log.generators.formed(world(block), block.getFloorX(), block.getFloorY(), block.getFloorZ(), event.getTo().getId(), attributed, now)) return;
        writer.offer(new LogRecord(now, found.who().actor(), found.who().name(), found.who().cause(), Action.CHANGE, world(block),
                block.getFloorX(), block.getFloorY(), block.getFloorZ(), event.getTo().getId(), event.getTo().getDamage(), BlockID.AIR, 0));
    }

    /** Fire spreading on its own keeps the name of whoever started it (or poured the lava). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpread(BlockIgniteEvent event) {
        if (event.getEntity() != null || fire.isEmpty()) return;
        Block block = event.getBlock(), source = event.getSource() != null ? event.getSource() : block;
        long now = System.currentTimeMillis();
        var found = fire.near(world(source), source.getFloorX(), source.getFloorY(), source.getFloorZ(), now);
        if (found != null) fire.disturbed(world(block), block.getFloorX(), block.getFloorY(), block.getFloorZ(), found.who(), now);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (fire.isEmpty()) return;
        Block block = event.getBlock();
        long now = System.currentTimeMillis();
        var found = fire.near(world(block), block.getFloorX(), block.getFloorY(), block.getFloorZ(), now);
        if (found == null) return;
        fire.disturbed(world(block), block.getFloorX(), block.getFloorY(), block.getFloorZ(), found.who(), now);
        watch(block, found.who(), now);
    }

    /** A piston beside something just placed or switched moves blocks for that player. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPiston(BlockPistonEvent event) {
        if (log.falls.isEmpty()) return;
        Block piston = event.getBlock();
        long now = System.currentTimeMillis();
        var found = log.falls.near(world(piston), piston.getFloorX(), piston.getFloorY(), piston.getFloorZ(), now);
        if (found == null) return;
        BlockFace way = event.isExtending() ? event.getDirection() : event.getDirection().getOpposite();
        for (Block moved : event.getBlocks()) {
            watch(moved, found.who(), now);
            watch(moved.getSide(way), found.who(), now);
        }
        for (Block gone : event.getDestroyedBlocks()) watch(gone, found.who(), now);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getBlock();
        if (block == null || block.getLevel() == null) return;
        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        if (event.getAction() == PlayerInteractEvent.Action.PHYSICAL) {
            if (block.getId() == BlockID.FARMLAND) watch(block, who(player), now);
            return;
        }
        if (event.getAction() != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) return;
        int item = event.getItem() == null ? 0 : event.getItem().getId();
        if (block.getId() == BlockID.TNT && (item == ItemID.FLINT_AND_STEEL || item == ItemID.FIRE_CHARGE)) watch(block, who(player), now);
        // Switches, beds and respawn anchors: remember who touched them, for pistons and blasts that follow.
        if (block instanceof BlockLever || block instanceof BlockButton || block instanceof BlockBed || block.getId() == BlockID.RESPAWN_ANCHOR)
            log.falls.disturbed(world(block), block.getFloorX(), block.getFloorY(), block.getFloorZ(), who(player), now);
        if (item == ItemID.PAINTING || item == ItemID.ARMOR_STAND || item == ItemID.BOAT || item == ItemID.MINECART
                || event.getItem() != null && (event.getItem().getName().contains("Boat") || event.getItem().getName().contains("Minecart"))) watchNewEntities(player, block);
    }

    // ---- item frames and entities ----

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFrame(ItemFrameDropItemEvent event) {
        Block block = event.getBlock();
        if (!log.recording(block)) return;
        byte[] before = tiles.capture(block);
        if (before == null) return;
        writer.offer(new LogRecord(System.currentTimeMillis(), event.getPlayer().getUniqueId(), event.getPlayer().getName(), null, Action.CHANGE, world(block),
                block.getFloorX(), block.getFloorY(), block.getFloorZ(), block.getId(), block.getDamage(), block.getId(), block.getDamage(), before));
    }

    private static boolean built(Entity entity) {
        return entity instanceof EntityPainting || entity instanceof EntityArmorStand || entity instanceof EntityBoat || entity instanceof EntityMinecartAbstract;
    }

    /** The entity as stored; what a chest boat or cart carries is left out, since it drops on its own. */
    private static byte[] save(Entity entity) {
        try {
            entity.saveNBT();
            var tag = entity.namedTag.copy();
            if (entity instanceof EntityBoat || entity instanceof EntityMinecartAbstract) tag.remove("Items");
            byte[] bytes = NBTIO.write(tag, ByteOrder.LITTLE_ENDIAN);
            return bytes.length <= ENTITY_BYTES ? bytes : null;
        } catch (java.io.IOException | RuntimeException unreadable) {
            return null;
        }
    }

    private void entityRow(Player player, Action action, Entity entity, byte[] saved, long time) {
        if (saved == null) return;
        writer.offer(new LogRecord(time, player.getUniqueId(), player.getName(), null, action, entity.getLevel().getFolderName(),
                entity.getFloorX(), entity.getFloorY(), entity.getFloorZ(), entity.getNetworkId(), 0, entity.getNetworkId(), 0, saved));
    }

    private void later(Runnable action, int ticks) {
        plugin.getServer().getScheduler().scheduleDelayedTask(plugin, () -> {
            try { action.run(); }
            catch (RuntimeException error) { log.failed(error); }
        }, ticks);
    }

    private void watchNewEntities(Player player, Block clicked) {
        var level = clicked.getLevel();
        AxisAlignedBB box = new SimpleAxisAlignedBB(clicked.x - 3, clicked.y - 3, clicked.z - 3, clicked.x + 4, clicked.y + 4, clicked.z + 4);
        Set<Long> before = new HashSet<>();
        for (Entity entity : level.getNearbyEntities(box)) before.add(entity.getId());
        long now = System.currentTimeMillis();
        later(() -> {
            for (Entity entity : level.getNearbyEntities(box))
                if (built(entity) && !before.contains(entity.getId()) && log.recording(entity)) entityRow(player, Action.ENTITY_ADD, entity, save(entity), now);
        }, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        Entity target = event.getEntity(), damager = event.getDamager();
        if (damager instanceof cn.nukkit.entity.projectile.EntityProjectile projectile) damager = projectile.shootingEntity;
        if (!(damager instanceof Player player)) return;
        if (target instanceof EntityEndCrystal) {
            if (crystals.size() > 100) crystals.clear();
            crystals.put(target.getId(), player);
            return;
        }
        if (!built(target) || !log.recording(target)) return;
        byte[] saved = save(target);
        long now = System.currentTimeMillis();
        // Boats and stands take a few hits and a moment to go; only a hit that ends them is written.
        later(() -> {
            if (target.closed || !target.isAlive()) entityRow(player, Action.ENTITY_REMOVE, target, saved, now);
        }, 25);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onUseEntity(PlayerInteractEntityEvent event) {
        if (!(event.getEntity() instanceof EntityArmorStand stand) || !log.recording(stand)) return;
        byte[] before = save(stand);
        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        later(() -> {
            if (!stand.closed && !Arrays.equals(before, save(stand))) entityRow(player, Action.ENTITY_CHANGE, stand, before, now);
        }, 1);
    }
}
