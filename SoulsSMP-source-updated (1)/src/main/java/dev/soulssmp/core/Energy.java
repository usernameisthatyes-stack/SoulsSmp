package dev.soulssmp.core;

/** Energy tiers and cooldown rules. Energy runs from 1 to 10; there is no 0. */
public final class Energy {
    private Energy() {}

    public static final int MIN = 1;
    public static final int MAX = 10;

    /** DIMMED and CRACKED both sit at 4 and stay separate; config.yml picks which one is used. */
    public enum Tier {
        PURE_10(10, 0.75), PURE_9(9, 0.77), PURE_8(8, 0.80), PURE_7(7, 0.81), PURE_6(6, 0.85),
        PURE_5(5, 0.90), DIMMED(4, 0.95), CRACKED(4, 1.05), FRACTURED(3, 1.30), FADING(2, 1), SHATTERED(1, 1);

        private final int energy;
        private final double cooldownFactor;

        Tier(int energy, double cooldownFactor) {
            this.energy = energy;
            this.cooldownFactor = cooldownFactor;
        }

        public double cooldownFactor() { return cooldownFactor; }
    }

    public static int clamp(int energy) { return Math.max(MIN, Math.min(MAX, energy)); }

    public static Tier tier(int energy, boolean crackedAtFour) {
        int e = clamp(energy);
        if (e == 4) return crackedAtFour ? Tier.CRACKED : Tier.DIMMED;
        for (Tier t : Tier.values()) if (t.energy == e) return t;
        throw new IllegalStateException("No tier for " + e);
    }

    public static boolean passivesAllowed(int energy) { return energy >= 4; }
    public static boolean abilitiesAllowed(int energy) { return energy >= 3; }

    /** Texture stage: 0 is undamaged, 4 is shattered. */
    public static int stage(int energy) { return Math.max(0, 5 - clamp(energy)); }

    /** An admin multiplier above 1 replaces the tier modifier; the two never multiply. */
    public static double cooldownFactor(int energy, boolean crackedAtFour, int multiplier) {
        if (multiplier >= 10) return 0;
        if (multiplier > 1) return 1.0 / multiplier;
        return tier(energy, crackedAtFour).cooldownFactor();
    }

    /** A plain whole number from 1 to 10, or -1. Rejects signs, decimals, spaces and letters. */
    public static int parseAmount(String text) {
        return text != null && text.matches("[1-9]|10") ? Integer.parseInt(text) : -1;
    }
}
