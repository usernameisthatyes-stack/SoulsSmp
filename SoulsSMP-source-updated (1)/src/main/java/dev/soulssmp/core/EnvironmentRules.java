package dev.soulssmp.core;

/** Where a soul's passives and abilities are switched off. */
public final class EnvironmentRules {
    private EnvironmentRules() {}

    /**
     * @param inRain true only if the player is directly exposed to rainfall
     *               (a roof, or a rainless/snowy biome, makes this false)
     */
    public static boolean disabled(SoulType soul, boolean inNether, boolean inWater, boolean inRain) {
        return switch (soul) {
            case TIDE, FROST -> inNether;
            case FLAME -> inWater || inRain;
            default -> false;
        };
    }
}
