package dev.toka.protect.view;

/** How a player's inventory is laid out in the chest window: slots 0-35, then armour, then the off hand. */
public final class Slots {
    public static final int MAIN = 36, ARMOR = 36, OFFHAND = 40, ENDER = 27;
    public static final int NONE = Integer.MIN_VALUE;

    private Slots() {}

    /** The window slot of an entry in the saved "Inventory" list of player data, or NONE for one that is not shown. */
    public static int fromSaved(int saved) {
        if (saved >= 9 && saved < 9 + MAIN) return saved - 9;
        if (saved >= 100 && saved < 104) return ARMOR + saved - 100;
        if (saved == -106) return OFFHAND;
        return NONE;
    }

    /** Whether the window slot stands for something the player carries. */
    public static boolean used(int slot, boolean ender) {
        return slot >= 0 && slot < (ender ? ENDER : OFFHAND + 1);
    }
}
