package dev.toka.protect.log;

import org.junit.Test;
import java.util.UUID;
import static org.junit.Assert.*;

public class FallsTest {
    private static final Falls.Who ALEX = new Falls.Who(UUID.randomUUID(), "Alex", null);

    @Test public void aWholeColumnFollowsAndLandsUnderTheSameName() {
        Falls falls = new Falls(1000, 100);
        falls.disturbed("w", 0, 64, 0, ALEX, 0);
        assertEquals(ALEX, falls.falling("w", 0, 65, 0, 10));
        assertEquals(ALEX, falls.falling("w", 0, 66, 0, 20));
        assertEquals(ALEX, falls.landing("w", 0, 0, 30));
    }

    @Test public void undisturbedAndOldFallsHaveNoName() {
        Falls falls = new Falls(1000, 100);
        assertNull(falls.falling("w", 0, 65, 0, 0));
        falls.disturbed("w", 0, 64, 0, ALEX, 0);
        assertNull(falls.falling("other", 0, 65, 0, 10));
        assertNull(falls.falling("w", 0, 65, 0, 5000));
        assertNull(falls.landing("w", 0, 0, 10));
    }
}
