package dev.toka.protect.view;

import cn.nukkit.Player;
import cn.nukkit.block.BlockID;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.Listener;
import cn.nukkit.event.inventory.InventoryTransactionEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.inventory.ContainerInventory;
import cn.nukkit.inventory.InventoryHolder;
import cn.nukkit.inventory.InventoryType;
import cn.nukkit.inventory.transaction.action.InventoryAction;
import cn.nukkit.inventory.transaction.action.SlotChangeAction;
import cn.nukkit.item.Item;
import cn.nukkit.level.GlobalBlockPalette;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.NBTIO;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.nbt.tag.ListTag;
import cn.nukkit.network.protocol.BlockEntityDataPacket;
import cn.nukkit.network.protocol.UpdateBlockPacket;
import cn.nukkit.scheduler.TaskHandler;
import dev.toka.protect.Main;
import java.io.IOException;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Another player's inventory shown to an administrator as a chest. The chest exists only on the viewer's screen. A change is
 * written to that one slot of the target, and only if the slot still holds what the viewer saw; nothing else is touched.
 * A player who is offline can only be looked at.
 */
public final class InventoryViews implements Listener {
    private static final int[] HEIGHTS = {3, 4, 5, 2, -2, -3};
    private static final int OPEN_DELAY = 5, REFRESH = 10;

    private final Main plugin;
    private final Map<Player, View> views = new HashMap<>();

    public InventoryViews(Main plugin) { this.plugin = plugin; }

    /** @return the message key that says why it could not be opened, or null */
    public String open(Player viewer, String name, boolean ender) {
        Player online = plugin.getServer().getPlayerExact(name);
        if (online == viewer) return "inv.self";
        CompoundTag data = null;
        if (online == null) {
            UUID id = plugin.getServer().lookupName(name).orElse(null);
            if (id != null) data = plugin.getServer().getOfflinePlayerData(name);
            if (data == null) return "err.PLAYER_UNSEEN";
        }
        Vector3 at = room(viewer);
        if (at == null) return "inv.noRoom";
        close(viewer);
        View view = new View(viewer, at, ender, online == null ? null : online.getUniqueId(), online == null ? name : online.getName());
        if (online == null) view.load(data); else view.refresh(online);
        views.put(viewer, view);
        view.show();
        return null;
    }

    public void closeAll() {
        for (Player viewer : views.keySet().toArray(new Player[0])) close(viewer);
    }

    private void close(Player viewer) {
        View view = views.get(viewer);
        if (view == null) return;
        if (viewer.getWindowId(view) >= 0) viewer.removeWindow(view);
        view.end();
    }

    /** Two neighbouring blocks near the viewer with no block entity, air if there is any. */
    private Vector3 room(Player viewer) {
        var level = viewer.getLevel();
        Vector3 solid = null;
        for (int height : HEIGHTS) {
            int x = viewer.getFloorX(), y = viewer.getFloorY() + height, z = viewer.getFloorZ();
            if (y < level.getMinBlockY() || y > level.getMaxBlockY()) continue;
            Vector3 first = new Vector3(x, y, z), second = new Vector3(x + 1, y, z);
            if (level.getBlockEntity(first) != null || level.getBlockEntity(second) != null) continue;
            if (level.getBlock(first).getId() == BlockID.AIR && level.getBlock(second).getId() == BlockID.AIR) return first;
            if (solid == null) solid = first;
        }
        return solid;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTransaction(InventoryTransactionEvent event) {
        for (InventoryAction action : event.getTransaction().getActions()) {
            if (!(action instanceof SlotChangeAction change) || !(change.getInventory() instanceof View view)) continue;
            if (!view.accepts(event.getTransaction().getSource(), change)) event.setCancelled(true);
        }
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        close(player);
        for (View view : views.values().toArray(new View[0]))
            if (player.getUniqueId().equals(view.target)) close(view.viewer);
    }

    /** Where the client is told the chest stands. */
    private static final class Spot extends Vector3 implements InventoryHolder {
        private cn.nukkit.inventory.Inventory inventory;

        Spot(Vector3 at) { super(at.x, at.y, at.z); }

        @Override public cn.nukkit.inventory.Inventory getInventory() { return inventory; }
    }

    private final class View extends ContainerInventory {
        private final Player viewer;
        private final Spot spot;
        private final boolean ender;
        /** Null when the target was offline. */
        private final UUID target;
        private final String name;
        private boolean filling, ended;
        private TaskHandler task;

        View(Player viewer, Vector3 at, boolean ender, UUID target, String name) {
            super(new Spot(at), ender ? InventoryType.CHEST : InventoryType.DOUBLE_CHEST);
            spot = (Spot) getHolder();
            spot.inventory = this;
            this.viewer = viewer;
            this.ender = ender;
            this.target = target;
            this.name = name;
        }

        private Player online() {
            return target == null ? null : plugin.getServer().getPlayer(target).orElse(null);
        }

        private Item held(Player player, int slot) {
            if (ender) return player.getEnderChestInventory().getItem(slot);
            return slot == Slots.OFFHAND ? player.getOffhandInventory().getItem(0) : player.getInventory().getItem(slot);
        }

        private void put(int slot, Item item) {
            filling = true;
            try { setItem(slot, item); } finally { filling = false; }
        }

        /** Copies what has changed on the target's side into the window. */
        void refresh(Player player) {
            for (int slot = 0; slot < getSize(); slot++) {
                if (!Slots.used(slot, ender)) continue;
                Item now = held(player, slot);
                if (!now.equalsExact(getItem(slot))) put(slot, now.clone());
            }
        }

        void load(CompoundTag data) {
            String key = ender ? "EnderItems" : "Inventory";
            if (!data.contains(key) || !(data.get(key) instanceof ListTag)) return;
            for (CompoundTag entry : data.getList(key, CompoundTag.class).getAll()) {
                int slot = ender ? entry.getByte("Slot") : Slots.fromSaved(entry.getByte("Slot"));
                if (Slots.used(slot, ender)) put(slot, NBTIO.getItemHelper(entry));
            }
        }

        boolean accepts(Player source, SlotChangeAction change) {
            int slot = change.getSlot();
            if (source != viewer || !plugin.isAdmin(viewer)) return false;
            Player player = online();
            if (player == null) {
                viewer.sendMessage(plugin.text(viewer, "inv.readOnly"));
                return false;
            }
            if (!Slots.used(slot, ender) || !fits(slot, change.getTargetItem())) return false;
            if (held(player, slot).equalsExact(change.getSourceItem())) return true;
            refresh(player);
            return false;
        }

        private boolean fits(int slot, Item item) {
            if (ender || item.isNull() || slot < Slots.ARMOR || slot >= Slots.OFFHAND) return true;
            return switch (slot - Slots.ARMOR) {
                case 0 -> item.isHelmet() || item.getId() == Item.SKULL || item.getBlockId() == BlockID.CARVED_PUMPKIN;
                case 1 -> item.isChestplate() || item.getId() == Item.ELYTRA;
                case 2 -> item.isLeggings();
                default -> item.isBoots();
            };
        }

        @Override public void onSlotChange(int slot, Item before, boolean send) {
            super.onSlotChange(slot, before, send);
            if (filling || !Slots.used(slot, ender)) return;
            Player player = online();
            if (player == null) return;
            Item item = getItem(slot).clone();
            if (ender) player.getEnderChestInventory().setItem(slot, item);
            else if (slot == Slots.OFFHAND) player.getOffhandInventory().setItem(0, item);
            else player.getInventory().setItem(slot, item);
            plugin.getLogger().info(viewer.getName() + " changed " + name + (ender ? " ender chest" : " inventory") + " slot " + slot
                    + ": " + describe(before) + " -> " + describe(item));
        }

        private String describe(Item item) {
            return item.isNull() ? "empty" : item.getName() + " (" + item.getId() + ":" + item.getDamage() + ") x" + item.getCount();
        }

        /** Puts the chest on the viewer's screen and opens it a moment later, once the client has built it. */
        void show() {
            Vector3 other = spot.add(1, 0, 0);
            chest(spot, other);
            if (!ender) chest(other, spot);
            task = plugin.getServer().getScheduler().scheduleDelayedTask(plugin, () -> {
                if (ended || viewer.addWindow(this) < 0) { discard(); return; }
                task = plugin.getServer().getScheduler().scheduleRepeatingTask(plugin, () -> {
                    if (target == null) return;
                    Player player = online();
                    if (player == null) close(viewer); else refresh(player);
                }, REFRESH);
            }, OPEN_DELAY);
        }

        private void chest(Vector3 at, Vector3 pair) {
            UpdateBlockPacket block = new UpdateBlockPacket();
            block.x = at.getFloorX();
            block.y = at.getFloorY();
            block.z = at.getFloorZ();
            block.blockRuntimeId = GlobalBlockPalette.getOrCreateRuntimeId(BlockID.CHEST, 0);
            block.flags = UpdateBlockPacket.FLAG_ALL_PRIORITY;
            viewer.dataPacket(block);
            CompoundTag tag = new CompoundTag().putString("id", "Chest").putInt("x", block.x).putInt("y", block.y).putInt("z", block.z)
                    .putString("CustomName", plugin.text(viewer, ender ? "inv.titleEnder" : target == null ? "inv.titleOffline" : "inv.title", name));
            if (!ender) tag.putInt("pairx", pair.getFloorX()).putInt("pairz", pair.getFloorZ());
            BlockEntityDataPacket entity = new BlockEntityDataPacket();
            entity.x = block.x;
            entity.y = block.y;
            entity.z = block.z;
            try {
                entity.namedTag = NBTIO.write(tag, ByteOrder.LITTLE_ENDIAN, true);
            } catch (IOException failure) {
                throw new IllegalStateException(failure);
            }
            viewer.dataPacket(entity);
        }

        @Override public void onClose(Player who) {
            super.onClose(who);
            end();
        }

        /** Takes the chest off the screen again. Safe to call twice. */
        void end() {
            if (ended) return;
            ended = true;
            if (task != null) task.cancel();
            discard();
        }

        private void discard() {
            views.remove(viewer, this);
            if (viewer.isOnline() && viewer.getLevel() != null)
                viewer.getLevel().sendBlocks(new Player[]{viewer}, new Vector3[]{spot, spot.add(1, 0, 0)}, UpdateBlockPacket.FLAG_ALL_PRIORITY);
        }
    }
}
