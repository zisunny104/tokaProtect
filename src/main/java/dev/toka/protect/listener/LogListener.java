package dev.toka.protect.listener;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.block.BlockID;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.item.EntityFallingBlock;
import cn.nukkit.entity.item.EntityPrimedTNT;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.Listener;
import cn.nukkit.event.block.BlockBreakEvent;
import cn.nukkit.event.block.BlockExplodeEvent;
import cn.nukkit.event.block.BlockFallEvent;
import cn.nukkit.event.block.BlockIgniteEvent;
import cn.nukkit.event.block.BlockPlaceEvent;
import cn.nukkit.event.entity.EntityBlockChangeEvent;
import cn.nukkit.event.entity.EntityExplodeEvent;
import cn.nukkit.event.player.PlayerBucketEmptyEvent;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.event.player.PlayerBucketFillEvent;
import cn.nukkit.item.ItemBucket;
import cn.nukkit.level.Position;
import dev.toka.protect.Main;
import dev.toka.protect.Breaker;
import dev.toka.protect.Feature;
import dev.toka.protect.flag.Flag;
import dev.toka.protect.flag.Rules;
import dev.toka.protect.log.Action;
import dev.toka.protect.log.Falls;
import dev.toka.protect.log.ItemCodec;
import dev.toka.protect.log.ItemRecord;
import dev.toka.protect.log.LogRecord;
import dev.toka.protect.log.LogWriter;
import dev.toka.protect.log.TileNbt;
import java.util.List;
import java.util.Locale;

/**
 * Writes block changes to the log. It listens last, after every protection has decided, and ignores anything that was
 * cancelled, so the log holds only what really happened. Each change is checked against the record flag, so worlds, regions
 * and claims can opt out. Only changes with a clear responsible party are logged: players, and explosions with their cause.
 * It never waits: records go to a queue that is written in the background.
 */
public final class LogListener implements Listener {
    private final Main plugin;
    private final Rules rules;
    private final LogWriter<LogRecord> writer;
    private final Breaker breaker;
    private final int explosionLimit;
    private final TileNbt tiles;
    /** Container slot changes; null when the item log is off. */
    private final LogWriter<ItemRecord> items;
    private final int itemBytes;
    private final dev.toka.protect.log.Spills spills = new dev.toka.protect.log.Spills(120_000L);

    /** Who last disturbed a spot, so blocks that fall afterwards are logged under the same name. */
    final Falls falls = new Falls(60_000L, 50_000);
    /** Spots where liquids keep making blocks (stone generators), so they are written only once. */
    final dev.toka.protect.log.Generators generators = new dev.toka.protect.log.Generators(3_600_000L, 10_000);
    /** Everything beyond plain placing and breaking; set by Main right after construction. */
    private GriefListener grief;

    void attach(GriefListener listener) { this.grief = listener; }

    public LogListener(Main plugin, Rules rules, LogWriter<LogRecord> writer, Breaker breaker, int explosionLimit, TileNbt tiles, LogWriter<ItemRecord> items, int itemBytes) {
        this.plugin = plugin;
        this.rules = rules;
        this.writer = writer;
        this.breaker = breaker;
        this.explosionLimit = explosionLimit;
        this.tiles = tiles;
        this.items = items;
        this.itemBytes = itemBytes;
    }

    boolean recording(Position at) {
        if (!breaker.working(Feature.RECORD) || at.getLevel() == null) return false;
        try {
            return rules.allowed(Flag.RECORD, at.getLevel().getFolderName(), at.getFloorX(), at.getFloorY(), at.getFloorZ());
        } catch (RuntimeException | LinkageError error) {
            failed(error);
            return Flag.RECORD.defaultValue();
        }
    }

    void failed(Throwable error) {
        if (breaker.failed(Feature.RECORD, error)) plugin.error("log.recordErrorTripped", error);
        else plugin.warn("log.recordError", error);
    }

    private void write(Player player, Action action, Block block, int id, int meta, int prevId, int prevMeta, boolean keepTile) {
        try {
            writer.offer(LogRecord.byPlayer(System.currentTimeMillis(), player.getUniqueId(), player.getName(), action,
                    block.getLevel().getFolderName(), block.getFloorX(), block.getFloorY(), block.getFloorZ(), id, meta, prevId, prevMeta, keepTile ? tiles.capture(block) : null));
        } catch (RuntimeException error) {
            failed(error);
        }
    }

    private void disturbed(Player player, Block block) {
        falls.disturbed(block.getLevel().getFolderName(), block.getFloorX(), block.getFloorY(), block.getFloorZ(),
                new Falls.Who(player.getUniqueId(), player.getName(), null), System.currentTimeMillis());
    }

    /** A block is about to fall: logged under whoever disturbed it or a neighbour. Natural falls are not logged. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFall(BlockFallEvent event) {
        Block block = event.getBlock();
        if (!recording(block)) return;
        long now = System.currentTimeMillis();
        Falls.Who who = falls.falling(block.getLevel().getFolderName(), block.getFloorX(), block.getFloorY(), block.getFloorZ(), now);
        if (who != null) fallRow(who, now, Action.FALL, block, block.getId(), block.getDamage(), block.getId(), block.getDamage());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLand(EntityBlockChangeEvent event) {
        if (!(event.getEntity() instanceof EntityFallingBlock)) return;
        Block from = event.getFrom(), to = event.getTo();
        if (to.getId() == BlockID.POINTED_DRIPSTONE || !recording(from)) return;
        long now = System.currentTimeMillis();
        Falls.Who who = falls.landing(from.getLevel().getFolderName(), from.getFloorX(), from.getFloorZ(), now);
        if (who == null) return;
        int id = to.getId();
        // Concrete powder that comes down next to water is concrete by the time anyone looks.
        if (id == BlockID.CONCRETE_POWDER && nextToWater(from)) id = BlockID.CONCRETE;
        fallRow(who, now, Action.LAND, from, id, to.getDamage(), from.getId(), from.getDamage());
    }

    private static boolean nextToWater(Block at) {
        for (var face : cn.nukkit.math.BlockFace.values()) {
            if (face == cn.nukkit.math.BlockFace.DOWN) continue;
            int id = at.getSide(face).getId();
            if (id == BlockID.WATER || id == BlockID.STILL_WATER) return true;
        }
        return false;
    }

    private void fallRow(Falls.Who who, long now, Action action, Block at, int id, int meta, int prevId, int prevMeta) {
        try {
            writer.offer(new LogRecord(now, who.actor(), who.name(), who.cause(), action, at.getLevel().getFolderName(),
                    at.getFloorX(), at.getFloorY(), at.getFloorZ(), id, meta, prevId, prevMeta));
        } catch (RuntimeException error) {
            failed(error);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Block block = event.getBlock();
        if (!recording(block)) return;
        disturbed(event.getPlayer(), block);
        generators.forget(block.getLevel().getFolderName(), block.getFloorX(), block.getFloorY(), block.getFloorZ());
        if (grief != null) grief.placed(event.getPlayer(), block);
        write(event.getPlayer(), Action.PLACE, block, block.getId(), block.getDamage(), event.getBlockReplace().getId(), event.getBlockReplace().getDamage(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (!recording(block)) return;
        disturbed(event.getPlayer(), block);
        if (grief != null) grief.broken(event.getPlayer(), block);
        if (generators.mined(block.getLevel().getFolderName(), block.getFloorX(), block.getFloorY(), block.getFloorZ(), block.getId(), System.currentTimeMillis())) return;
        write(event.getPlayer(), Action.BREAK, block, block.getId(), block.getDamage(), block.getId(), block.getDamage(), true);
        spill(event.getPlayer().getUniqueId(), event.getPlayer().getName(), block);
    }

    private static boolean container(int id) {
        return dev.toka.protect.log.Containers.tileType(id) != null;
    }

    /**
     * A broken container: every stack inside is logged as taken out, so a rollback can fill the container again, plus a marker
     * row (slot -2) saying the stacks fell to the ground here. The stacks are also tracked for a short while so pickups nearby
     * can be logged (slot -1) and taken back later.
     */
    private void spill(java.util.UUID actor, String actorName, Block block) {
        if (items == null || !container(block.getId())) return;
        try {
            var tile = block.getLevel().getBlockEntity(new cn.nukkit.math.Vector3(block.getFloorX(), block.getFloorY(), block.getFloorZ()));
            cn.nukkit.inventory.Inventory inventory = tile instanceof cn.nukkit.blockentity.BlockEntityChest chest ? chest.getRealInventory()
                    : tile instanceof cn.nukkit.inventory.InventoryHolder holder && tile instanceof cn.nukkit.blockentity.BlockEntityContainer ? holder.getInventory() : null;
            if (inventory == null) return;
            long now = System.currentTimeMillis();
            String world = block.getLevel().getFolderName();
            int x = block.getFloorX(), y = block.getFloorY(), z = block.getFloorZ();
            List<cn.nukkit.item.Item> fallen = new java.util.ArrayList<>();
            for (var entry : inventory.getContents().entrySet()) {
                byte[] before = ItemCodec.encode(entry.getValue(), itemBytes);
                if (before == null) continue;
                items.offer(new ItemRecord(now, actor, actorName, world, x, y, z, entry.getKey(), before, null));
                fallen.add(entry.getValue());
            }
            if (fallen.isEmpty()) return;
            items.offer(new ItemRecord(now, actor, actorName, world, x, y, z, ItemRecord.SLOT_SPILL, null, null));
            spills.add(world, x, y, z, now, fallen);
        } catch (java.io.IOException | RuntimeException error) {
            failed(error);
        }
    }

    /** A stack that fell from a broken container was picked up by a player nearby. Costs nothing while no container was just broken. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(cn.nukkit.event.inventory.InventoryPickupItemEvent event) {
        if (items == null) return;
        long now = System.currentTimeMillis();
        if (spills.isEmpty(now) || !(event.getInventory().getHolder() instanceof Player player)) return;
        try {
            var dropped = event.getItem();
            var found = spills.take(dropped.getLevel().getFolderName(), dropped.x, dropped.y, dropped.z, dropped.getItem(), now);
            if (found == null) return;
            var taken = dropped.getItem().clone();
            taken.setCount(found.count());
            byte[] stack = ItemCodec.encode(taken, itemBytes);
            if (stack == null) return;
            var at = found.spill();
            items.offer(new ItemRecord(now, player.getUniqueId(), player.getName(), at.world(), at.x(), at.y(), at.z(), ItemRecord.SLOT_PICKUP, stack, null));
        } catch (java.io.IOException | RuntimeException error) {
            failed(error);
        }
    }

    /** Stacks moved in or out of a container by a player. Double chests are told apart by the half the slot belongs to. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTransaction(cn.nukkit.event.inventory.InventoryTransactionEvent event) {
        if (items == null) return;
        var transaction = event.getTransaction();
        Player player = transaction.getSource();
        try {
            for (var action : transaction.getActionList()) {
                if (!(action instanceof cn.nukkit.inventory.transaction.action.SlotChangeAction change)) continue;
                var inventory = change.getInventory();
                int slot = change.getSlot();
                cn.nukkit.blockentity.BlockEntity tile;
                if (inventory instanceof cn.nukkit.inventory.DoubleChestInventory pair) {
                    int half = pair.getLeftSide().getSize();
                    tile = slot < half ? pair.getLeftSide().getHolder() : pair.getRightSide().getHolder();
                    if (slot >= half) slot -= half;
                } else if (inventory.getHolder() instanceof cn.nukkit.blockentity.BlockEntity found && found instanceof cn.nukkit.blockentity.BlockEntityContainer) {
                    tile = found;
                } else continue;
                if (tile == null || tile.getLevel() == null || !recording(tile)) continue;
                byte[] before = ItemCodec.encode(change.getSourceItem(), itemBytes), after = ItemCodec.encode(change.getTargetItem(), itemBytes);
                if (java.util.Arrays.equals(before, after)) continue;
                items.offer(new ItemRecord(System.currentTimeMillis(), player.getUniqueId(), player.getName(), tile.getLevel().getFolderName(),
                        tile.getFloorX(), tile.getFloorY(), tile.getFloorZ(), slot, before, after));
            }
        } catch (java.io.IOException | RuntimeException error) {
            failed(error);
        }
    }

    /** The liquid poured is whatever the core says the bucket holds, so no ids are listed here. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEmpty(PlayerBucketEmptyEvent event) {
        Block target = event.getBlockClicked().getSide(event.getBlockFace());
        generators.forget(target.getLevel().getFolderName(), target.getFloorX(), target.getFloorY(), target.getFloorZ());
        if (grief != null) grief.poured(event.getPlayer(), target);
        if (recording(target)) write(event.getPlayer(), Action.EMPTY, target, ItemBucket.getBlockByDamage(event.getBucket().getDamage()), 0, target.getId(), target.getDamage(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFill(PlayerBucketFillEvent event) {
        Block liquid = event.getBlockClicked();
        if (!recording(liquid)) return;
        disturbed(event.getPlayer(), liquid);
        write(event.getPlayer(), Action.FILL, liquid, liquid.getId(), liquid.getDamage(), liquid.getId(), liquid.getDamage(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        Block block = event.getBlock();
        if (grief != null) grief.lit(player, block);
        if (recording(block)) write(player, Action.IGNITE, block, BlockID.FIRE, 0, block.getId(), block.getDamage(), false);
    }

    /**
     * A tool or item turns the clicked block into another one (an axe strips a log, a hoe tills, a shovel flattens, honeycomb waxes,
     * dye colours). The core makes the change after this event, so the block is looked at again on the next tick and a change is
     * written only when the block really differs. Only these items are watched, so ordinary clicks cost nothing.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) return;
        var item = event.getItem();
        if (item == null || !(item.isAxe() || item.isHoe() || item.isShovel() || item.getId() == cn.nukkit.item.ItemID.HONEYCOMB || item.getName().toLowerCase(Locale.ROOT).contains("dye"))) return;
        Block block = event.getBlock();
        if (block == null || block.getLevel() == null || !recording(block)) return;
        Player player = event.getPlayer();
        var level = block.getLevel();
        int x = block.getFloorX(), y = block.getFloorY(), z = block.getFloorZ(), id = block.getId(), meta = block.getDamage();
        byte[] tile = tiles.capture(block);
        plugin.getServer().getScheduler().scheduleDelayedTask(plugin, () -> {
            try {
                Block now = level.getBlock(x, y, z);
                if (now.getId() == id && now.getDamage() == meta) return;
                writer.offer(LogRecord.byPlayer(System.currentTimeMillis(), player.getUniqueId(), player.getName(), Action.CHANGE,
                        level.getFolderName(), x, y, z, now.getId(), now.getDamage(), id, meta, tile));
            } catch (RuntimeException error) {
                failed(error);
            }
        }, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        Entity source = event.getEntity();
        // TNT set off by TNT still belongs to whoever lit the first one.
        Entity origin = source;
        for (int depth = 0; depth < 64 && origin instanceof EntityPrimedTNT tnt && tnt.getSource() != null; depth++) origin = tnt.getSource();
        Player player = origin instanceof Player p ? p : grief != null ? grief.crystalBreaker(source) : null;
        explosion(event.getPosition(), event.getBlockList(), player, cause(source));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        var found = falls.near(event.getBlock().getLevel().getFolderName(), event.getBlock().getFloorX(), event.getBlock().getFloorY(), event.getBlock().getFloorZ(), System.currentTimeMillis());
        Player player = found == null || found.who().actor() == null ? null : plugin.getServer().getPlayer(found.who().actor()).orElse(null);
        explosion(event.getPosition(), event.getBlockList(), player, "block");
    }

    /** A short readable cause from the entity's class, for example "primedtnt" or "creeper". */
    private static String cause(Entity entity) {
        String name = entity == null ? "unknown" : entity.getClass().getSimpleName().replaceFirst("^Entity", "");
        return name.isEmpty() ? "unknown" : name.toLowerCase(Locale.ROOT);
    }

    /** At most the configured number of blocks per explosion, so one huge blast cannot flood the log. */
    private void explosion(Position at, List<Block> blocks, Player player, String cause) {
        if (blocks.isEmpty() || !recording(at)) return;
        long now = System.currentTimeMillis();
        int written = 0;
        try {
            for (Block block : blocks) {
                if (written++ >= explosionLimit) break;
                String world = block.getLevel().getFolderName();
                falls.disturbed(world, block.getFloorX(), block.getFloorY(), block.getFloorZ(),
                        player != null ? new Falls.Who(player.getUniqueId(), player.getName(), null) : new Falls.Who(null, null, cause), now);
                if (container(block.getId())) spill(player != null ? player.getUniqueId() : ItemRecord.NOBODY, player != null ? player.getName() : cause, block);
                writer.offer(player != null
                        ? LogRecord.byPlayer(now, player.getUniqueId(), player.getName(), Action.EXPLODE, world, block.getFloorX(), block.getFloorY(), block.getFloorZ(), block.getId(), block.getDamage(), block.getId(), block.getDamage(), tiles.capture(block))
                        : LogRecord.byCause(now, cause, Action.EXPLODE, world, block.getFloorX(), block.getFloorY(), block.getFloorZ(), block.getId(), block.getDamage(), tiles.capture(block)));
            }
        } catch (RuntimeException error) {
            failed(error);
        }
    }
}
