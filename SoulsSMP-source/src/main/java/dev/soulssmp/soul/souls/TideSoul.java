package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.power.Effects;
import dev.soulssmp.power.Powers;
import dev.soulssmp.soul.Soul;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

public final class TideSoul extends Soul {
    private static final double HASTE = 0.3;
    private static final double RANGE = 20;
    private static final double RELEASE = 2;
    private static final double PULL = 0.6;
    private static final int FATIGUE_SECONDS = 5;
    private static final int MAX_CHAIN_TICKS = 100;

    private record Chain(UUID caster, int[] ticks) {}

    /** Keyed by the chained player. */
    private final Map<UUID, Chain> chains = new HashMap<>();

    public TideSoul(Powers powers) {
        super(SoulType.TIDE, powers);
        passive("Ocean's Blessing", "Permanent Water Breathing and Dolphin's Grace I.",
                p -> {
                    Effects.upkeep(p, PotionEffectType.WATER_BREATHING, 1);
                    Effects.upkeep(p, PotionEffectType.DOLPHINS_GRACE, 1);
                }, p -> {
                    Effects.release(p, PotionEffectType.WATER_BREATHING, 1);
                    Effects.release(p, PotionEffectType.DOLPHINS_GRACE, 1);
                });
        passive("Tidal Flow", "Cooldowns recharge " + Math.round(HASTE * 100) + "% faster in water and rain.",
                p -> {
                    if (p.isInWater() || p.isInRain()) {
                        powers.store.advanceCooldowns(p.getUniqueId(), Math.round(50 * HASTE));
                    }
                }, p -> {});
        ability("tide.chains", "Tidal Chains", 20, "Chain the player in your crosshair within " + (int) RANGE
                + " blocks and drag them to you.", this::cast,
                "Releases about " + (int) RELEASE + " blocks from you",
                "Chained players cannot walk or jump, and their soul is disabled",
                "Mining Fatigue for " + FATIGUE_SECONDS + " seconds",
                "Cannot pull through walls. Never affects allies");
    }

    private boolean cast(Player p) {
        Location eye = p.getEyeLocation();
        RayTraceResult hit = p.getWorld().rayTrace(eye, eye.getDirection(), RANGE, FluidCollisionMode.NEVER, true,
                0.4, e -> e instanceof Player && powers.enemy(p, e));
        if (hit == null || !(hit.getHitEntity() instanceof Player target)) return false;
        chains.put(target.getUniqueId(), new Chain(p.getUniqueId(), new int[1]));
        powers.silence(target, MAX_CHAIN_TICKS);
        Effects.give(target, PotionEffectType.MINING_FATIGUE, 1, FATIGUE_SECONDS * 20);
        powers.modifier(target, Attribute.MOVEMENT_SPEED, "chained_walk", -1,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        powers.modifier(target, Attribute.JUMP_STRENGTH, "chained_jump", -1,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        Powers.sound(target.getLocation(), Sound.BLOCK_CHAIN_PLACE, 0.6f);
        Powers.sound(p.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_1, 0.8f);
        return true;
    }

    @Override public void tick() {
        for (UUID id : chains.keySet().toArray(UUID[]::new)) {
            Chain c = chains.get(id);
            Player target = Bukkit.getPlayer(id);
            Player caster = Bukkit.getPlayer(c.caster());
            if (target == null || caster == null || target.isDead() || caster.isDead()
                    || !target.getWorld().equals(caster.getWorld()) || ++c.ticks()[0] >= MAX_CHAIN_TICKS
                    || target.getLocation().distance(caster.getLocation()) <= RELEASE
                    || !caster.hasLineOfSight(target)) {
                release(id);
                continue;
            }
            Vector pull = caster.getLocation().toVector().subtract(target.getLocation().toVector()).normalize()
                    .multiply(PULL);
            target.setVelocity(pull);
            Location from = caster.getLocation().add(0, 1, 0);
            Vector line = target.getLocation().add(0, 1, 0).toVector().subtract(from.toVector());
            for (double d = 0; d < line.length(); d += 0.5) {
                Location at = from.clone().add(line.clone().normalize().multiply(d));
                at.getWorld().spawnParticle(Particle.BUBBLE_POP, at, 2, 0.05, 0.05, 0.05, 0);
                at.getWorld().spawnParticle(Particle.DOLPHIN, at, 1);
            }
        }
    }

    private void release(UUID id) {
        chains.remove(id);
        Player target = Bukkit.getPlayer(id);
        if (target == null) return;
        powers.unsilence(target);
        powers.clearModifier(target, Attribute.MOVEMENT_SPEED, "chained_walk");
        powers.clearModifier(target, Attribute.JUMP_STRENGTH, "chained_jump");
    }

    @Override public void cleanup(Player player) { release(player.getUniqueId()); }

    @Override public void shutdown() { java.util.List.copyOf(chains.keySet()).forEach(this::release); }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) { release(e.getPlayer().getUniqueId()); }
}
