package dev.toka.protect.log;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Remembers for a short while who disturbed which spot, because the core reports a falling block without saying who made it
 * fall. A fall next to a disturbed spot belongs to the same person, and passes the mark on, so a whole column follows.
 * Used on the server thread only.
 */
public final class Falls {
    /** A player, or for things like explosions without one a short cause. */
    public record Who(UUID actor, String name, String cause) {}

    private record Spot(String world, int x, int y, int z) {}
    private record Mark(Who who, long time) {}

    private static final int[][] AROUND = {{0, 0, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}};
    private final long window;
    private final int max;
    private final Map<Spot, Mark> spots;
    /** The column a falling block started in; it comes down in the same one. */
    private final Map<Spot, Mark> columns;

    public Falls(long windowMillis, int max) {
        this.window = windowMillis;
        this.max = max;
        this.spots = bounded();
        this.columns = bounded();
    }

    private Map<Spot, Mark> bounded() {
        return new LinkedHashMap<>(64, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Spot, Mark> eldest) { return size() > max; }
        };
    }

    public void disturbed(String world, int x, int y, int z, Who who, long now) {
        spots.put(new Spot(world, x, y, z), new Mark(who, now));
    }

    /** A mark found next to a spot: who, and when they disturbed it. */
    public record Found(Who who, long time) {}

    public boolean isEmpty() { return spots.isEmpty(); }

    /** The mark at the spot or beside it that is still fresh, or null. Changes nothing. */
    public Found near(String world, int x, int y, int z, long now) {
        for (int[] d : AROUND) {
            Mark mark = spots.get(new Spot(world, x + d[0], y + d[1], z + d[2]));
            if (mark != null && now - mark.time() <= window) return new Found(mark.who(), mark.time());
        }
        return null;
    }

    /** Whose fall this is, or null when nobody disturbed the spot or a neighbour lately. */
    public Who falling(String world, int x, int y, int z, long now) {
        for (int[] d : AROUND) {
            Mark mark = spots.get(new Spot(world, x + d[0], y + d[1], z + d[2]));
            if (mark == null || now - mark.time() > window) continue;
            disturbed(world, x, y, z, mark.who(), now);
            columns.put(new Spot(world, x, 0, z), new Mark(mark.who(), now));
            return mark.who();
        }
        return null;
    }

    /** Whose falling block comes down in this column, or null. */
    public Who landing(String world, int x, int z, long now) {
        Mark mark = columns.get(new Spot(world, x, 0, z));
        return mark == null || now - mark.time() > window ? null : mark.who();
    }
}
