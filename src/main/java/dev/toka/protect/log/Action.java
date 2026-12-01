package dev.toka.protect.log;

/** What happened to a block. The code is what is stored, so existing numbers must never change meaning. */
public enum Action {
    PLACE(0), BREAK(1), FILL(2), EMPTY(3), IGNITE(4), EXPLODE(5),
    /** A block turned into another by a tool or an item: stripped, tilled, flattened, waxed, dyed. The previous block is what a rollback puts back. */
    CHANGE(6),
    /** A block that lost its support left this spot as a falling block, and the spot it came down on. */
    FALL(7), LAND(8),
    /** An entity (painting, armor stand, boat, minecart) taken away, put there or altered; the block column holds its network id. */
    ENTITY_REMOVE(9), ENTITY_ADD(10), ENTITY_CHANGE(11);

    private final int code;

    Action(int code) { this.code = code; }

    public int code() { return code; }

    public boolean entity() { return code >= ENTITY_REMOVE.code; }

    public String langKey() { return "log.action." + name().toLowerCase(java.util.Locale.ROOT); }

    public static Action byCode(int code) {
        for (Action action : values()) if (action.code == code) return action;
        throw new IllegalArgumentException("Unknown action code " + code);
    }
}
