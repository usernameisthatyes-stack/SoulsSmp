package dev.soulssmp.power;

import org.bukkit.entity.LivingEntity;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Potion effects without particles, short enough that nothing can become permanent. */
public final class Effects {
    private Effects() {}

    private static final int UPKEEP = 30;

    /** Keeps a passive effect topped up. A stronger or longer effect from elsewhere is left alone. */
    public static void upkeep(LivingEntity e, PotionEffectType type, int level) {
        PotionEffect now = e.getPotionEffect(type);
        if (now == null || now.getAmplifier() < level - 1
                || (now.getAmplifier() == level - 1 && now.getDuration() >= 0 && now.getDuration() <= 15)) {
            give(e, type, level, UPKEEP);
        }
    }

    /** Ends a passive effect, but only if it is still the short one upkeep added. */
    public static void release(LivingEntity e, PotionEffectType type, int level) {
        PotionEffect now = e.getPotionEffect(type);
        if (now != null && now.getAmplifier() == level - 1 && !now.hasParticles()
                && now.getDuration() >= 0 && now.getDuration() <= UPKEEP) {
            e.removePotionEffect(type);
        }
    }

    public static void give(LivingEntity e, PotionEffectType type, int level, int ticks) {
        e.addPotionEffect(new PotionEffect(type, ticks, level - 1, false, false, true));
    }
}
