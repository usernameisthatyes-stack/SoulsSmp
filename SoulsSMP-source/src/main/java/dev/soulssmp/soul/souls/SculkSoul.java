package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.power.Effects;
import dev.soulssmp.power.Powers;
import dev.soulssmp.soul.Soul;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockReceiveGameEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

public final class SculkSoul extends Soul {
    private static final double MOVE_BONUS = 0.10;
    private static final double ATTACK_BONUS = 0.05;
    private static final double RANGE = 20;
    private static final double MAX_DAMAGE = 14;
    private static final double MIN_DAMAGE = 12;

    public SculkSoul(Powers powers) {
        super(SoulType.SCULK, powers);
        passive("Deep Dark Immunity", "Immune to Darkness. Your actions never trigger Sculk Sensors or Shriekers.",
                p -> p.removePotionEffect(PotionEffectType.DARKNESS), p -> {});
        passive("Sculk Empowerment", "Standing on Sculk grants +" + Math.round(MOVE_BONUS * 100)
                + "% movement speed and +" + Math.round(ATTACK_BONUS * 100) + "% attack speed.",
                this::empower, this::weaken);
        passive("Soul Harvest", "Killing a mob or player gives double XP and restores 2 hunger points.");
        ability("sculk.boom", "Sonic Boom", 60, "Fire a sonic blast at your crosshair, up to " + (int) RANGE
                + " blocks. " + (int) MIN_DAMAGE / 2 + " to " + (int) MAX_DAMAGE / 2
                + " hearts, more at close range.", this::cast,
                "Ignores armour, but a raised shield blocks it",
                "Glowing for 2 seconds and Blindness for 3");
    }

    private void empower(Player p) {
        String below = p.getLocation().subtract(0, 0.2, 0).getBlock().getType().name();
        String feet = p.getLocation().getBlock().getType().name();
        if (below.contains("SCULK") || feet.contains("SCULK_SENSOR") || feet.contains("SCULK_SHRIEKER")) {
            powers.modifier(p, Attribute.MOVEMENT_SPEED, "sculk_move", MOVE_BONUS,
                    AttributeModifier.Operation.MULTIPLY_SCALAR_1);
            powers.modifier(p, Attribute.ATTACK_SPEED, "sculk_attack", ATTACK_BONUS,
                    AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        } else {
            weaken(p);
        }
    }

    private void weaken(Player p) {
        powers.clearModifier(p, Attribute.MOVEMENT_SPEED, "sculk_move");
        powers.clearModifier(p, Attribute.ATTACK_SPEED, "sculk_attack");
    }

    private boolean cast(Player p) {
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection();
        RayTraceResult hit = p.getWorld().rayTrace(eye, dir, RANGE, FluidCollisionMode.NEVER, true, 0.5,
                e -> powers.enemy(p, e));
        double length = hit == null ? RANGE : hit.getHitPosition().distance(eye.toVector());
        for (double d = 1; d <= length; d += 1) {
            Location at = eye.clone().add(dir.clone().multiply(d));
            p.getWorld().spawnParticle(Particle.SONIC_BOOM, at, 1);
            p.getWorld().spawnParticle(Particle.SCULK_SOUL, at, 2, 0.2, 0.2, 0.2, 0.02);
        }
        Powers.sound(eye, Sound.ENTITY_WARDEN_SONIC_BOOM, 1);
        if (hit != null && hit.getHitEntity() instanceof LivingEntity target && !Powers.blocks(target, eye)) {
            powers.hurt(target, p, MAX_DAMAGE - (MAX_DAMAGE - MIN_DAMAGE) * length / RANGE, DamageType.SONIC_BOOM);
            Effects.give(target, PotionEffectType.GLOWING, 1, 40);
            Effects.give(target, PotionEffectType.BLINDNESS, 1, 60);
        }
        return true;
    }

    @EventHandler(ignoreCancelled = true)
    public void onDarkness(EntityPotionEffectEvent e) {
        if (e.getNewEffect() != null && e.getNewEffect().getType().equals(PotionEffectType.DARKNESS)
                && e.getEntity() instanceof Player p && has(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSense(BlockReceiveGameEvent e) {
        var source = e.getEntity();
        if (source instanceof Projectile shot && shot.getShooter() instanceof Player shooter) source = shooter;
        String listener = e.getBlock().getType().name();
        if (source instanceof Player p && listener.contains("SCULK") && has(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onStep(PlayerInteractEvent e) {
        if (e.getAction() != Action.PHYSICAL || e.getClickedBlock() == null) return;
        Material m = e.getClickedBlock().getType();
        if (m.name().contains("SCULK") && has(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onKill(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer == null || killer.equals(e.getEntity()) || !has(killer)) return;
        e.setDroppedExp(e.getDroppedExp() * 2);
        killer.setFoodLevel(Math.min(20, killer.getFoodLevel() + 2));
    }
}
