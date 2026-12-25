package dev.toka.protect.listener;

import cn.nukkit.block.Block;
import cn.nukkit.block.BlockAir;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.block.BlockBreakEvent;
import cn.nukkit.event.entity.EntityExplodeEvent;
import cn.nukkit.level.Level;
import cn.nukkit.level.Position;
import dev.toka.protect.Breaker;
import dev.toka.protect.Feature;
import dev.toka.protect.flag.Flag;
import dev.toka.protect.flag.FlagTable;
import dev.toka.protect.flag.Layer;
import dev.toka.protect.flag.Rules;
import dev.toka.protect.flag.Setting;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class LayerReachTest {
    /** The world allows explosions; the region at x >= 10 does not. */
    @Test public void anExplosionBesideARegionSparesIt() {
        var table = FlagTable.empty()
                .with(Layer.world("w"), Flag.EXPLOSIONS, new Setting(Setting.Value.ALLOW, false))
                .with(Layer.region("r"), Flag.EXPLOSIONS, new Setting(Setting.Value.DENY, false));
        var rules = new Rules(new Rules.Places() {
            public String regionAt(String world, int x, int y, int z) { return x >= 10 ? "r" : null; }
            public List<Rules.Claim> claimsAt(String world, int x, int y, int z) { return List.of(); }
        }, table);
        var listener = new WorldListener(null, rules, new Breaker(5, 1000, System::currentTimeMillis), EnumSet.of(Feature.EXPLOSIONS));
        Level level = mock(Level.class);
        when(level.getFolderName()).thenReturn("w");
        Block outside = at(level, 9), inside = at(level, 10);
        var event = new EntityExplodeEvent(null, new Position(9, 0, 0, level), new ArrayList<>(List.of(outside, inside)), 1);
        listener.onEntityExplode(event);
        assertFalse(event.isCancelled());
        assertEquals(List.of(outside), event.getBlockList());
    }

    private static Block at(Level level, int x) {
        Block block = new BlockAir();
        block.x = x;
        block.level = level;
        return block;
    }

    /** Drops go to the inventory only once no later listener can still refuse the break, or the item is doubled. */
    @Test public void autoPickupRunsAfterEveryRefusal() throws Exception {
        var handler = PlayerListener.class.getMethod("onBreak", BlockBreakEvent.class).getAnnotation(EventHandler.class);
        assertEquals(EventPriority.MONITOR, handler.priority());
        assertTrue(handler.ignoreCancelled());
    }
}
