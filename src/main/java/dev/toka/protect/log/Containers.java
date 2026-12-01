package dev.toka.protect.log;

import cn.nukkit.block.BlockID;
import cn.nukkit.blockentity.BlockEntity;

/**
 * The blocks whose contents are logged and can be put back. Shulker boxes are left out on purpose: their contents travel
 * inside the dropped item, so filling the box again would double them.
 */
public final class Containers {
    private Containers() {}

    /** The tile a container block needs, or null when the block is not one of them. */
    public static String tileType(int id) {
        return switch (id) {
            case BlockID.CHEST, BlockID.TRAPPED_CHEST -> BlockEntity.CHEST;
            case BlockID.BARREL -> BlockEntity.BARREL;
            case BlockID.FURNACE, BlockID.BURNING_FURNACE -> BlockEntity.FURNACE;
            case BlockID.BLAST_FURNACE, BlockID.LIT_BLAST_FURNACE -> BlockEntity.BLAST_FURNACE;
            case BlockID.SMOKER, BlockID.LIT_SMOKER -> BlockEntity.SMOKER;
            case BlockID.HOPPER_BLOCK -> BlockEntity.HOPPER;
            case BlockID.DISPENSER -> BlockEntity.DISPENSER;
            case BlockID.DROPPER -> BlockEntity.DROPPER;
            case BlockID.BREWING_STAND_BLOCK -> BlockEntity.BREWING_STAND;
            default -> null;
        };
    }
}
