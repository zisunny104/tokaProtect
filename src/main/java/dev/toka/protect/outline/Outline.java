package dev.toka.protect.outline;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/** Which areas get an outline around a player. Pure, so the choice can be tested without a server. */
public final class Outline {
    private Outline() {}

    /** One cuboid of a region or claim, corners included. An area of every height runs from MIN_VALUE to MAX_VALUE. */
    public record Box(String tag, String name, String world, int x1, int y1, int z1, int x2, int y2, int z2) {
        boolean within(String at, int x, int y, int z, int reach) {
            return world.equals(at) && x >= (long) x1 - reach && x <= (long) x2 + reach && z >= (long) z1 - reach && z <= (long) z2 + reach
                    && y >= (long) y1 - reach && y <= (long) y2 + reach;
        }

        /** The size used to order boxes: an area of every height counts with the height of a world, not without end. */
        long size() {
            long height = Math.min((long) y2 - y1 + 1, 384);
            return ((long) x2 - x1 + 1) * ((long) z2 - z1 + 1) * height;
        }
    }

    /** The boxes the player stands in or beside: the ones around the player first, the innermost of them first. */
    public static List<Box> pick(Collection<Box> areas, String world, int x, int y, int z, int reach, int limit) {
        return areas.stream().filter(box -> box.within(world, x, y, z, reach))
                .sorted(Comparator.<Box, Boolean>comparing(box -> !box.within(world, x, y, z, 0))
                        .thenComparingLong(Box::size).thenComparing(Box::tag))
                .limit(Math.max(0, limit)).toList();
    }
}
