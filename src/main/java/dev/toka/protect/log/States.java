package dev.toka.protect.log;

import cn.nukkit.block.BlockID;

/** Blocks the core gives two ids for on and off: switching between them is not a change worth writing. */
public final class States {
    private States() {}

    private static final int[][] PAIRS = {
            {BlockID.UNPOWERED_REPEATER, BlockID.POWERED_REPEATER},
            {BlockID.UNPOWERED_COMPARATOR, BlockID.POWERED_COMPARATOR},
            {BlockID.UNLIT_REDSTONE_TORCH, BlockID.REDSTONE_TORCH},
            {BlockID.REDSTONE_LAMP, BlockID.LIT_REDSTONE_LAMP},
            {BlockID.REDSTONE_ORE, BlockID.GLOWING_REDSTONE_ORE},
            {BlockID.FURNACE, BlockID.BURNING_FURNACE}};

    public static boolean switched(int before, int after) {
        for (int[] pair : PAIRS) if (before == pair[0] && after == pair[1] || before == pair[1] && after == pair[0]) return true;
        return false;
    }
}
