package dev.toka.protect.link;

import cn.nukkit.Server;
import cn.nukkit.plugin.Plugin;
import com.google.gson.JsonParser;
import dev.toka.protect.flag.Rules;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Regions from tokaRegions and claims from tokaLand, reached reflectively so tokaProtect links neither. When one is not
 * installed it simply has no regions or no claims. Both lookups read immutable snapshots, so any thread may ask.
 */
public final class Places implements Rules.Places {
    private final Server server;
    private volatile Method regionAt;
    private volatile Method regionByName;
    private volatile Method claimsAt;
    private volatile Method claimRows;
    private volatile Method ownsClaim;
    private volatile Method claimFly;
    private volatile Method setClaimFly;

    public Places(Server server) {
        this.server = server;
        refresh();
    }

    /** Looks the other plugins up again; call after any plugin is enabled. */
    public void refresh() {
        Class<?> regions = api("tokaRegions", "dev.toka.regions.Main");
        Class<?> land = api("tokaLand", "dev.toka.land.Main");
        regionAt = method(regions, "regionIdAt", String.class, int.class, int.class, int.class);
        regionByName = method(regions, "regionIdByName", String.class);
        claimsAt = method(land, "claimsAtJson", String.class, int.class, int.class, int.class);
        claimRows = method(land, "claimRowsAt", String.class, int.class, int.class, int.class);
        ownsClaim = method(land, "ownsClaim", java.util.UUID.class, String.class);
        claimFly = method(land, "claimFly", String.class);
        setClaimFly = method(land, "setClaimFly", String.class, Boolean.class);
    }

    public boolean hasRegions() { return regionAt != null; }

    public boolean hasClaims() { return claimsAt != null; }

    /** False without tokaLand, or with one too old to tell. */
    public boolean owns(java.util.UUID player, String claimId) {
        Method lookup = ownsClaim;
        if (lookup == null) return false;
        try { return (Boolean) lookup.invoke(null, player, claimId); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) { return false; }
    }

    @Override public Boolean claimFly(String claimId) {
        Method lookup = claimFly;
        if (lookup == null) return null;
        try { return (Boolean) lookup.invoke(null, claimId); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) { return null; }
    }

    /** Whether tokaLand keeps the claim flight switches. */
    public boolean storesClaimFly() { return setClaimFly != null; }

    /** Server thread. Throws IllegalArgumentException with tokaLand's reason when it refuses. */
    public CompletableFuture<?> setClaimFly(String claimId, Boolean value) {
        try { return (CompletableFuture<?>) setClaimFly.invoke(null, claimId, value); }
        catch (InvocationTargetException refused) { throw new IllegalArgumentException(refused.getCause().getMessage()); }
        catch (ReflectiveOperationException | LinkageError unavailable) { throw new IllegalArgumentException(unavailable.toString()); }
    }

    private Class<?> api(String plugin, String type) {
        Plugin found = server.getPluginManager().getPlugin(plugin);
        if (found == null || !found.isEnabled()) return null;
        try { return Class.forName(type, true, found.getClass().getClassLoader()); }
        catch (ClassNotFoundException missing) { return null; }
    }

    private static Method method(Class<?> type, String name, Class<?>... parameters) {
        if (type == null) return null;
        try { return type.getMethod(name, parameters); }
        catch (NoSuchMethodException older) { return null; }
    }

    @Override public String regionAt(String world, int x, int y, int z) {
        Method lookup = regionAt;
        if (lookup == null) return null;
        try { return (String) lookup.invoke(null, world, x, y, z); }
        catch (ReflectiveOperationException | LinkageError unavailable) { return null; }
    }

    public String regionByName(String name) {
        Method lookup = regionByName;
        if (lookup == null) return null;
        try { return (String) lookup.invoke(null, name); }
        catch (ReflectiveOperationException | LinkageError unavailable) { return null; }
    }

    @Override public List<Rules.Claim> claimsAt(String world, int x, int y, int z) {
        Method lookup = claimsAt;
        if (lookup == null) return null;
        Method rowsLookup = claimRows;
        try {
            if (rowsLookup != null) {
                // newer tokaLand: plain rows, no JSON written and read again on every block event
                String[][] rows = (String[][]) rowsLookup.invoke(null, world, x, y, z);
                if (rows == null) return null;
                if (rows.length == 0) return List.of();
                List<Rules.Claim> claims = new ArrayList<>(rows.length);
                for (String[] row : rows) claims.add(new Rules.Claim(row[0], row[1], row[2]));
                return claims;
            }
            String json = (String) lookup.invoke(null, world, x, y, z);
            if (json == null) return null;
            if (json.equals("[]")) return List.of();
            List<Rules.Claim> claims = new ArrayList<>();
            for (var row : JsonParser.parseString(json).getAsJsonArray()) {
                var claim = row.getAsJsonObject();
                claims.add(new Rules.Claim(claim.get("id").getAsString(), claim.get("kind").getAsString(), claim.get("type").getAsString()));
            }
            return claims;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }
}
