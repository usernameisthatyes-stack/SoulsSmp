package dev.soulssmp.core;

/** Where a soul's passives and abilities are switched off. */
public final class EnvironmentRules {
    private EnvironmentRules() {}

    /** @param inRain true only if the player is directly exposed to rainfall (a roof makes it false) */
    public record Surroundings(boolean inNether, boolean inWater, boolean inRain, boolean onFire, boolean inLava) {}

    public static boolean abilitiesOff(SoulType soul, Surroundings s) {
        return soul == SoulType.FLAME ? s.inWater() || s.inRain() : passivesOff(soul, s);
    }

    public static boolean passivesOff(SoulType soul, Surroundings s) {
        return switch (soul) {
            case TIDE, FROST -> s.inNether() || s.onFire() || s.inLava();
            // Water stops Flame's abilities only; open rain stops everything.
            case FLAME -> s.inRain();
            default -> false;
        };
    }
}
