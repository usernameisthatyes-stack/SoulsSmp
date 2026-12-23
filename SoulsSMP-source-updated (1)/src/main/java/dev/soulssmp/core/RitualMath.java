package dev.soulssmp.core;

/** Timing and orbit maths of the soul-selection animation. All times are in ticks. */
public final class RitualMath {
    private RitualMath() {}

    public static final int RISE_END = 60;
    public static final int APPEAR_EVERY = 8;
    public static final int SPIN_START = RISE_END + APPEAR_EVERY * 9;
    public static final int SPIN_END = SPIN_START + 160;
    public static final int MERGE_END = SPIN_END + 30;
    public static final int DESCEND_END = MERGE_END + 60;
    public static final int BLIND_TICKS = 40;
    public static final int END = DESCEND_END + BLIND_TICKS;
    public static final int FULL_TURNS = 6;

    public static double ease(double p) {
        p = Math.max(0, Math.min(1, p));
        return p * p * (3 - 2 * p);
    }

    /**
     * Angle of soul {@code index} (radians, same convention as Minecraft yaw). The spin speeds up,
     * slows down, and ends with soul {@code selected} exactly at {@code frontAngle}.
     */
    public static double angle(int tick, int index, int selected, int count, double frontAngle) {
        double step = 2 * Math.PI / count;
        double offset = frontAngle - selected * step;
        offset %= 2 * Math.PI;
        if (offset < 0) offset += 2 * Math.PI;
        double total = FULL_TURNS * 2 * Math.PI + offset;
        return index * step + total * ease((tick - SPIN_START) / (double) (SPIN_END - SPIN_START));
    }

    /** Height above the start position. */
    public static double height(int tick, double max) {
        if (tick <= RISE_END) return max * ease(tick / (double) RISE_END);
        if (tick <= MERGE_END) return max;
        return max * (1 - ease((tick - MERGE_END) / (double) (DESCEND_END - MERGE_END)));
    }
}
