package dev.toka.protect.log;

import static org.junit.Assert.*;

import cn.nukkit.block.BlockID;
import org.junit.Test;

public class GeneratorsTest {
    private final Generators generators = new Generators(1000, 10);

    private boolean formed(boolean attributed, long now) { return generators.formed("w", 1, 2, 3, 4, attributed, now); }

    private boolean mined(long now) { return generators.mined("w", 1, 2, 3, 4, now); }

    @Test public void writesOnlyTheFirstFormationAndSkipsMining() {
        assertTrue(formed(true, 0));
        assertTrue(mined(10));
        assertFalse(formed(true, 20));
        assertTrue(mined(30));
    }

    @Test public void anUnattributedFormationDoesNotUseUpTheFirstRow() {
        assertFalse(formed(false, 0));
        assertTrue(mined(10));
        assertTrue(formed(true, 20));
    }

    @Test public void startsOverAfterRestingOrPlacing() {
        assertTrue(formed(true, 0));
        assertFalse(mined(2000));
        assertTrue(formed(true, 2001));
        generators.forget("w", 1, 2, 3);
        assertFalse(mined(2002));
        assertTrue(formed(true, 2003));
    }

    @Test public void anotherBlockOrSpotIsNotCovered() {
        formed(true, 0);
        assertFalse(generators.mined("w", 1, 2, 3, 5, 1));
        assertFalse(generators.mined("w", 1, 2, 4, 4, 1));
    }

    @Test public void switchingOnAndOffIsNotAChange() {
        assertTrue(States.switched(BlockID.POWERED_REPEATER, BlockID.UNPOWERED_REPEATER));
        assertFalse(States.switched(BlockID.POWERED_REPEATER, BlockID.AIR));
        assertFalse(States.switched(BlockID.FURNACE, BlockID.REDSTONE_LAMP));
    }
}
