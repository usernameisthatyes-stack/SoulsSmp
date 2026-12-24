package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.power.Effects;
import dev.soulssmp.power.Powers;
import dev.soulssmp.soul.Soul;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.potion.PotionEffectType;

public final class SpeedSoul extends Soul {
    private static final double IMPACT_CHANCE = 0.20;
    private static final int IMPACT_SECONDS = 3;
    private static final int BURST_SECONDS = 8;
    private static final double BURST_RADIUS = 8;
    private static final int SLOW_SECONDS = 5;

    private final Map<UUID, Integer> bursting = new HashMap<>();

    public SpeedSoul(Powers powers) {
        super(SoulType.SPEED, powers);
        passive("Slowness Immunity", "Completely immune to Slowness.",
                p -> p.removePotionEffect(PotionEffectType.SLOWNESS), p -> {});
        passive("Swiftness", "Permanent Speed I and Haste I.",
                p -> {
                    Effects.upkeep(p, PotionEffectType.SPEED, 1);
                    Effects.upkeep(p, PotionEffectType.HASTE, 1);
                }, p -> {
                    Effects.release(p, PotionEffectType.SPEED, 1);
                    Effects.release(p, PotionEffectType.HASTE, 1);
                });
        passive("Rapid Impact", Math.round(IMPACT_CHANCE * 100) + "% chance on a melee hit to give the target "
                + "Slowness I and you Haste II for " + IMPACT_SECONDS + " seconds.");
        ability("speed.burst", "Burst of Velocity", 75, "Speed II and Haste III for " + BURST_SECONDS + " seconds.",
                this::cast,
                "Enemies within " + (int) BURST_RADIUS + " blocks get Slowness III for " + SLOW_SECONDS + " seconds");
    }

    private boolean cast(Player p) {
        Effects.give(p, PotionEffectType.SPEED, 2, BURST_SECONDS * 20);
        Effects.give(p, PotionEffectType.HASTE, 3, BURST_SECONDS * 20);
        for (LivingEntity e : powers.enemiesNear(p, p.getLocation(), BURST_RADIUS)) {
            Effects.give(e, PotionEffectType.SLOWNESS, 3, SLOW_SECONDS * 20);
        }
        bursting.put(p.getUniqueId(), Bukkit.getCurrentTick() + BURST_SECONDS * 20);
        for (int i = 0; i < 48; i++) {
            double a = Math.PI * 2 * i / 48;
            Location at = p.getLocation().add(Math.cos(a) * BURST_RADIUS, 0.3, Math.sin(a) * BURST_RADIUS);
            p.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, at, 5, 0.1, 0.4, 0.1, 0.05);
        }
        Powers.sound(p.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 1.6f);
        return true;
    }

    @Override public void tick() {
        bursting.entrySet().removeIf(entry -> {
            Player p = Bukkit.getPlayer(entry.getKey());
            if (p == null || p.isDead() || Bukkit.getCurrentTick() >= entry.getValue()) return true;
            p.getWorld().spawnParticle(Particle.WAX_ON, p.getLocation().add(0, 0.3, 0), 3, 0.2, 0.2, 0.2, 0);
            p.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, p.getLocation().add(0, 1, 0), 2, 0.3, 0.5, 0.3, 0.02);
            return false;
        });
    }

    @Override public void cleanup(Player p) { bursting.remove(p.getUniqueId()); }

    @EventHandler(ignoreCancelled = true)
    public void onSlow(EntityPotionEffectEvent e) {
        if (e.getNewEffect() != null && e.getNewEffect().getType().equals(PotionEffectType.SLOWNESS)
                && e.getEntity() instanceof Player p && has(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Player p = powers.meleeAttacker(e);
        if (p == null || !has(p) || !powers.enemy(p, e.getEntity())) return;
        if (ThreadLocalRandom.current().nextDouble() < IMPACT_CHANCE) {
            Effects.give((LivingEntity) e.getEntity(), PotionEffectType.SLOWNESS, 1, IMPACT_SECONDS * 20);
            Effects.give(p, PotionEffectType.HASTE, 2, IMPACT_SECONDS * 20);
        }
    }
}
