package dev.toka.protect.rollback;

import dev.toka.protect.log.Action;
import dev.toka.protect.log.LogStore;
import org.junit.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.Assert.*;

public class EntityPlanTest {
    private static LogStore.Row row(long t, Action action, byte[] saved) {
        return new LogStore.Row(t, t, UUID.randomUUID(), "Alex", null, action, "w", 0, 64, 0, 83, 0, 83, 0, saved);
    }

    @Test public void removedComesBackAddedGoesAndBothCancelOut() {
        byte[] first = {1}, later = {2};
        assertArrayEquals(first, EntityPlan.build(List.of(row(1, Action.ENTITY_CHANGE, first), row(2, Action.ENTITY_REMOVE, later))).get(0).restore());
        assertNull(EntityPlan.build(List.of(row(1, Action.ENTITY_ADD, first))).get(0).restore());
        assertTrue(EntityPlan.build(List.of(row(1, Action.ENTITY_ADD, first), row(2, Action.ENTITY_REMOVE, later))).isEmpty());
        assertTrue(RollbackPlan.build(List.of(row(1, Action.ENTITY_REMOVE, first))).isEmpty());
    }
}
