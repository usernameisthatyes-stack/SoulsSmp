package dev.soulssmp.core;

/** Numbers and rules of the Restoration Ritual. */
public final class Restoration {
    private Restoration() {}

    public enum Phase { IDLE, SHARDS, SOUL, FINAL }

    public static final int SHARDS = 5;
    public static final int FINAL_TICKS = 180 * 20;
    public static final int MAX_HEALTH = 30;
    public static final int CRITICAL_HEALTH = 10;
    public static final int RESTORED_ENERGY = 5;
    public static final long SHRINE_COOLDOWN_MILLIS = 5 * 60 * 1000;
    public static final double CIRCLE_RADIUS = 8;
    /** True damage of the destroyed shrine: 4.5 hearts. */
    public static final double BLAST_DAMAGE = 9;
    public static final double BLAST_RADIUS = 10;
    /** Ticks between one soul and the next, both appearing and entering the beam. */
    private static final int STEP = 10;

    /** How many of a stack the shrine takes. */
    public static int accept(int deposited, int stack) {
        return Math.max(0, Math.min(stack, SHARDS - deposited));
    }

    /** Souls that have appeared, given the ticks left in the final ritual. */
    public static int appeared(int ticksLeft) {
        return Math.min(SoulType.values().length, (FINAL_TICKS - ticksLeft) / STEP + 1);
    }

    /**
     * How far soul number index is into the beam: 0 while orbiting, 1 once gone.
     * The first starts with 5 seconds left and the last is gone before zero.
     */
    public static double entering(int index, int ticksLeft) {
        return Math.max(0, Math.min(1, (100 - STEP * index - ticksLeft) / (double) STEP));
    }

    /** Orbit speed in radians per tick, rising as the timer runs down. */
    public static double spin(int ticksLeft) {
        double done = 1 - ticksLeft / (double) FINAL_TICKS;
        return 0.02 + 0.13 * done * done;
    }
}
