package dev.toka.protect.log;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Remembers where liquids keep making a block, so a stone generator does not fill the log. The first block made at a spot is
 * written (a rollback can still remove it); making and mining it again there is not, until the spot rests for the whole window
 * or a player puts something there. Used on the server thread only.
 */
public final class Generators {
    private record Spot(String world, int x, int y, int z) {}
    private record Mark(int block, long time, boolean written) {}

    private final long window;
    private final Map<Spot, Mark> spots;

    public Generators(long windowMillis, int max) {
        this.window = windowMillis;
        this.spots = new LinkedHashMap<>(64, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Spot, Mark> eldest) { return size() > max; }
        };
    }

    private Mark fresh(Spot spot, int block, long now) {
        Mark mark = spots.get(spot);
        return mark != null && mark.block() == block && now - mark.time() <= window ? mark : null;
    }

    /** A liquid made this block here. True when it should be written: someone is responsible and it was not written yet. */
    public boolean formed(String world, int x, int y, int z, int block, boolean attributed, long now) {
        Spot spot = new Spot(world, x, y, z);
        Mark known = fresh(spot, block, now);
        boolean written = known != null && known.written();
        spots.put(spot, new Mark(block, now, written || attributed));
        return attributed && !written;
    }

    /** Whether the block being mined here is one a liquid made, so the break is not worth writing. */
    public boolean mined(String world, int x, int y, int z, int block, long now) {
        Spot spot = new Spot(world, x, y, z);
        Mark known = fresh(spot, block, now);
        if (known == null) return false;
        spots.put(spot, new Mark(block, now, known.written()));
        return true;
    }

    /** A player put something here: what happens next is written again. */
    public void forget(String world, int x, int y, int z) {
        spots.remove(new Spot(world, x, y, z));
    }
}
