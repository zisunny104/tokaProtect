package dev.toka.protect.outline;

import cn.nukkit.Server;
import cn.nukkit.plugin.Plugin;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Every region of tokaRegions and every claim of tokaLand (sub-claims, facilities and rail units are claims too) as boxes,
 * read reflectively. A plugin that is absent or cannot be asked adds nothing. Server thread only.
 */
final class Areas {
    private Areas() {}

    static List<Outline.Box> read(Server server, String language) {
        List<Outline.Box> boxes = new ArrayList<>();
        regions(server, language, boxes);
        claims(server, language, boxes);
        return boxes;
    }

    private static void claims(Server server, String language, List<Outline.Box> into) {
        Plugin land = enabled(server, "tokaLand");
        if (land == null) return;
        try {
            for (Object claim : (Collection<?>) call(land, "allClaims")) {
                String name = (String) claim.getClass().getMethod("displayName", String.class).invoke(claim, language);
                int part = 0;
                for (Object selection : (Collection<?>) call(claim, "selections")) {
                    boolean flat = (Boolean) call(selection, "ignoreHeight");
                    into.add(new Outline.Box("claim-" + call(claim, "id") + "-" + part++, name, (String) call(selection, "world"),
                            number(selection, "minX"), flat ? Integer.MIN_VALUE : number(selection, "minY"), number(selection, "minZ"),
                            number(selection, "maxX"), flat ? Integer.MAX_VALUE : number(selection, "maxY"), number(selection, "maxZ")));
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            server.getLogger().debug("tokaLand claims not read: " + unavailable);
        }
    }

    private static void regions(Server server, String language, List<Outline.Box> into) {
        Plugin regions = enabled(server, "tokaRegions");
        if (regions == null) return;
        try {
            for (Object region : (Collection<?>) call(call(regions, "regions"), "all")) {
                String name = (String) region.getClass().getMethod("displayName", String.class).invoke(region, language);
                int part = 0;
                for (Object selection : (Collection<?>) call(region, "selections"))
                    into.add(new Outline.Box("region-" + call(region, "id") + "-" + part++, name, (String) call(region, "world"),
                            number(selection, "minX"), number(selection, "minY"), number(selection, "minZ"),
                            number(selection, "maxX"), number(selection, "maxY"), number(selection, "maxZ")));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            server.getLogger().debug("tokaRegions regions not read: " + unavailable);
        }
    }

    private static Plugin enabled(Server server, String name) {
        Plugin plugin = server.getPluginManager().getPlugin(name);
        return plugin != null && plugin.isEnabled() ? plugin : null;
    }

    private static Object call(Object target, String method) throws ReflectiveOperationException {
        return target.getClass().getMethod(method).invoke(target);
    }

    private static int number(Object target, String method) throws ReflectiveOperationException {
        return (Integer) call(target, method);
    }
}
