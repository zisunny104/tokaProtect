package dev.toka.protect.outline;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class OutlineTest {
    private static Outline.Box box(String tag, int from, int to, int low, int high) {
        return new Outline.Box(tag, tag, "w", from, low, from, to, high, to);
    }

    private final Outline.Box region = box("region", 0, 100, 0, 200), claim = box("claim", 10, 20, 60, 70),
            sub = box("sub", 12, 14, 60, 70), beside = box("beside", 17, 30, 60, 70),
            flat = box("flat", 40, 50, Integer.MIN_VALUE, Integer.MAX_VALUE);
    private final List<Outline.Box> areas = List.of(region, claim, sub, beside, flat);

    @Test public void aroundThePlayerFirstAndInnermostFirst() {
        assertEquals(List.of(sub, claim, region, beside), Outline.pick(areas, "w", 14, 65, 14, 3, 9));
        assertEquals(List.of(sub, claim), Outline.pick(areas, "w", 14, 65, 14, 3, 2));
    }

    @Test public void reachHeightAndWorld() {
        assertEquals(List.of(region), Outline.pick(areas, "w", 14, 90, 14, 3, 9));
        // below the region, only the area of every height remains
        assertEquals(List.of(flat), Outline.pick(areas, "w", 45, -60, 45, 3, 9));
        assertEquals(List.of(), Outline.pick(areas, "other", 14, 65, 14, 3, 9));
        assertEquals(List.of(), Outline.pick(areas, "w", 14, 65, 14, 3, 0));
    }
}
