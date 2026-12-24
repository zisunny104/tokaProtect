package dev.toka.protect.view;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SlotsTest {
    @Test public void savedSlotsLandWhereTheWindowShowsThem() {
        assertEquals(0, Slots.fromSaved(9));
        assertEquals(35, Slots.fromSaved(44));
        assertEquals(36, Slots.fromSaved(100));
        assertEquals(39, Slots.fromSaved(103));
        assertEquals(Slots.OFFHAND, Slots.fromSaved(-106));
    }

    @Test public void oldHotbarLinksAndUnknownSlotsAreSkipped() {
        for (int saved : new int[]{0, 8, 45, 99, 104, -1}) assertEquals(Slots.NONE, Slots.fromSaved(saved));
    }

    @Test public void emptyWindowSlotsBelongToNobody() {
        assertTrue(Slots.used(40, false));
        assertFalse(Slots.used(41, false));
        assertTrue(Slots.used(26, true));
        assertFalse(Slots.used(27, true));
        assertFalse(Slots.used(Slots.NONE, false));
    }
}
