package dev.toka.protect.outline;

import cn.nukkit.Player;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.level.Level;
import cn.nukkit.plugin.Plugin;
import dev.toka.protect.Main;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * /protect outline: while on, the outlines of the areas a player stands in or beside follow the player, drawn through
 * BoundingBoxAPI. It only takes the box slots nothing else uses, so a selection or preview the player asked for stays.
 */
public final class OutlineShow implements Listener {
    public static final String PERMISSION = "tokaprotect.outline";
    private static final String PREFIX = "outline:";
    /** A box hangs on a hidden block near where the player was; farther away than this it is sent again. */
    private static final int MOVED = 32;
    private static final long REREAD_MILLIS = 5_000, AGAIN_MILLIS = 300_000;

    private record Sent(int x, int z, long at) {}

    private final Main plugin;
    /** Who has it on, with what was sent for them. */
    private final Map<UUID, Map<String, Sent>> viewers = new HashMap<>();
    private final Map<String, List<Outline.Box>> areas = new HashMap<>();
    private long readAt;

    public OutlineShow(Main plugin) { this.plugin = plugin; }

    public boolean available() { return api() != null; }

    public boolean on(Player player) { return viewers.containsKey(player.getUniqueId()); }

    public void set(Player player, boolean on) {
        if (on) {
            viewers.computeIfAbsent(player.getUniqueId(), id -> new HashMap<>());
            readAt = 0;
            return;
        }
        if (viewers.remove(player.getUniqueId()) != null) clear(player);
    }

    /** Takes every outline away; for when the plugin stops. */
    public void close() {
        for (Player player : plugin.getServer().getOnlinePlayers().values()) set(player, false);
        viewers.clear();
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) { viewers.remove(event.getPlayer().getUniqueId()); }

    public void tick() {
        if (viewers.isEmpty()) return;
        Plugin api = api();
        if (api == null) return;
        long now = System.currentTimeMillis();
        if (now - readAt > REREAD_MILLIS) {
            areas.clear();
            readAt = now;
        }
        for (Player player : plugin.getServer().getOnlinePlayers().values()) {
            Map<String, Sent> sent = viewers.get(player.getUniqueId());
            if (sent == null) continue;
            if (!player.hasPermission(PERMISSION)) set(player, false);
            else if (player.spawned) follow(api, player, sent, now);
        }
    }

    private void follow(Plugin api, Player player, Map<String, Sent> sent, long now) {
        try {
            Level level = player.getLevel();
            String language = player.getLocale() == null ? "zh-TW" : player.getLocale().toLanguageTag();
            var all = areas.computeIfAbsent(language, tag -> Areas.read(plugin.getServer(), tag));
            var tags = tags(api, player);
            int free = api.getConfig().getInt("max-boxes-per-player", 4) - (int) tags.stream().filter(tag -> !tag.startsWith(PREFIX)).count();
            var wanted = Outline.pick(all, level.getFolderName(), player.getFloorX(), player.getFloorY(), player.getFloorZ(),
                    plugin.getConfig().getInt("outline.reach", 3), free);
            Set<String> keep = new LinkedHashSet<>();
            wanted.forEach(box -> keep.add(PREFIX + box.tag()));
            for (String tag : tags) if (tag.startsWith(PREFIX) && !keep.contains(tag)) clear(api, player, tag);
            boolean changed = !keep.equals(sent.keySet());
            sent.keySet().retainAll(keep);
            var dimension = level.getDimensionData();
            for (var box : wanted) {
                String tag = PREFIX + box.tag();
                Sent before = sent.get(tag);
                if (before != null && tags.contains(tag) && now - before.at() < AGAIN_MILLIS
                        && Math.abs(player.getFloorX() - before.x()) <= MOVED && Math.abs(player.getFloorZ() - before.z()) <= MOVED) continue;
                api.getClass().getMethod("showBox", Player.class, Level.class, int.class, int.class, int.class, int.class, int.class, int.class, String.class, int.class)
                        .invoke(api, player, level, box.x1(), Math.max(box.y1(), dimension.getMinHeight()), box.z1(),
                                box.x2(), Math.min(box.y2(), dimension.getMaxHeight()), box.z2(), tag, 600);
                sent.put(tag, new Sent(player.getFloorX(), player.getFloorZ(), now));
            }
            // The boxes are all white, so the names say which areas they are.
            if (changed && !wanted.isEmpty())
                player.sendActionBar("§b" + String.join("§7、§b", wanted.stream().map(Outline.Box::name).distinct().toList()));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            plugin.getLogger().debug("outline: " + failure);
        }
    }

    private void clear(Player player) {
        Plugin api = api();
        if (api == null) return;
        try {
            for (String tag : tags(api, player)) if (tag.startsWith(PREFIX)) clear(api, player, tag);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            plugin.getLogger().debug("outline: " + failure);
        }
    }

    private static List<String> tags(Plugin api, Player player) throws ReflectiveOperationException {
        List<?> tags = (List<?>) api.getClass().getMethod("boxTags", Player.class).invoke(api, player);
        return tags.stream().map(String::valueOf).toList();
    }

    private static void clear(Plugin api, Player player, String tag) throws ReflectiveOperationException {
        api.getClass().getMethod("clearBox", Player.class, String.class).invoke(api, player, tag);
    }

    private Plugin api() {
        Plugin found = plugin.getServer().getPluginManager().getPlugin("BoundingBoxAPI");
        return found != null && found.isEnabled() ? found : null;
    }
}
