package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.power.Effects;
import dev.soulssmp.power.Powers;
import dev.soulssmp.soul.Soul;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public final class LifeSoul extends Soul {
    private static final double EXTRA_HEALTH = 4;
    private static final double REGEN_BONUS = 0.25;
    private static final double STEAL = 16;
    private static final int PULSE_SECONDS = 5;
    private static final double PULSE_RADIUS = 8;

    private record Pulse(Player caster, int ends) {}
    /** What a healed player had before the pulse, to give back when they leave it. */
    private record Before(PotionEffect effect, int since) {}

    private final List<Pulse> pulses = new ArrayList<>();
    private final Map<UUID, Before> healing = new HashMap<>();

    public LifeSoul(Powers powers) {
        super(SoulType.LIFE, powers);
        passive("Vital Aura", "+" + (int) EXTRA_HEALTH / 2 + " extra hearts. Natural healing is "
                + Math.round(REGEN_BONUS * 100) + "% faster while hunger is above half.",
                p -> powers.modifier(p, Attribute.MAX_HEALTH, "life_health", EXTRA_HEALTH,
                        AttributeModifier.Operation.ADD_NUMBER),
                this::removeHealth);
        passive("Natural Immunity", "Immune to Poison and Wither.", p -> {
            p.removePotionEffect(PotionEffectType.POISON);
            p.removePotionEffect(PotionEffectType.WITHER);
        }, p -> {});
        passive("Lifesteal", "Killing a mob or player restores " + (int) STEAL / 2 + " hearts.");
        ability("life.pulse", "Healing Pulse", 75, "For " + PULSE_SECONDS + " seconds, you and allies within "
                + (int) PULSE_RADIUS + " blocks get Regeneration II.", this::cast,
                "Ends as soon as they leave the circle", "Never heals enemies",
                "Allies are players on your scoreboard team");
    }

    private void removeHealth(Player p) {
        powers.clearModifier(p, Attribute.MAX_HEALTH, "life_health");
        AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
        if (max != null && !p.isDead() && p.getHealth() > max.getValue()) p.setHealth(max.getValue());
    }

    private boolean cast(Player p) {
        pulses.add(new Pulse(p, Bukkit.getCurrentTick() + PULSE_SECONDS * 20));
        Powers.sound(p.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 1.4f);
        return true;
    }

    @Override public void tick() {
        int now = Bukkit.getCurrentTick();
        pulses.removeIf(pulse -> now >= pulse.ends() || !pulse.caster().isOnline() || pulse.caster().isDead());
        Map<Player, Integer> inside = new HashMap<>();
        for (Pulse pulse : pulses) {
            Location centre = pulse.caster().getLocation();
            for (Player p : pulse.caster().getWorld().getPlayers()) {
                if (!p.isDead() && powers.ally(pulse.caster(), p) && p.getLocation().distance(centre) <= PULSE_RADIUS) {
                    inside.merge(p, pulse.ends() - now, Math::max);
                }
            }
            if (now % 5 == 0) {
                for (int i = 0; i < 40; i++) {
                    double a = Math.PI * 2 * i / 40;
                    centre.getWorld().spawnParticle(Particle.HAPPY_VILLAGER,
                            centre.clone().add(Math.cos(a) * PULSE_RADIUS, 0.3, Math.sin(a) * PULSE_RADIUS), 1);
                }
                centre.getWorld().spawnParticle(Particle.HEART, centre.clone().add(0, 2, 0), 3, 1.5, 0.5, 1.5);
            }
        }
        inside.forEach((p, left) -> {
            if (healing.containsKey(p.getUniqueId())) return;
            PotionEffect had = p.getPotionEffect(PotionEffectType.REGENERATION);
            if (had != null && had.getAmplifier() >= 1) return;
            healing.put(p.getUniqueId(), new Before(had, now));
            Effects.give(p, PotionEffectType.REGENERATION, 2, left);
        });
        for (UUID id : healing.keySet().toArray(UUID[]::new)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !inside.containsKey(p)) stopHealing(id);
        }
    }

    private void stopHealing(UUID id) {
        Before before = healing.remove(id);
        Player p = Bukkit.getPlayer(id);
        if (before == null || p == null) return;
        p.removePotionEffect(PotionEffectType.REGENERATION);
        PotionEffect had = before.effect();
        if (had == null) return;
        int left = had.isInfinite() ? had.getDuration() : had.getDuration() - (Bukkit.getCurrentTick() - before.since());
        if (had.isInfinite() || left > 0) p.addPotionEffect(had.withDuration(left));
    }

    @Override public void cleanup(Player p) {
        stopHealing(p.getUniqueId());
        removeHealth(p);
    }

    @Override public void shutdown() {
        List.copyOf(healing.keySet()).forEach(this::stopHealing);
        Bukkit.getOnlinePlayers().forEach(this::removeHealth);
    }

    @EventHandler(ignoreCancelled = true)
    public void onRegen(EntityRegainHealthEvent e) {
        if (e.getRegainReason() == EntityRegainHealthEvent.RegainReason.SATIATED && e.getEntity() instanceof Player p
                && p.getFoodLevel() > 10 && has(p)) {
            e.setAmount(e.getAmount() * (1 + REGEN_BONUS));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEffect(EntityPotionEffectEvent e) {
        PotionEffect added = e.getNewEffect();
        if (added != null && (added.getType().equals(PotionEffectType.POISON)
                || added.getType().equals(PotionEffectType.WITHER)) && e.getEntity() instanceof Player p && has(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if ((e.getCause() == EntityDamageEvent.DamageCause.POISON || e.getCause() == EntityDamageEvent.DamageCause.WITHER)
                && e.getEntity() instanceof Player p && has(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer == null || killer.equals(e.getEntity()) || killer.isDead() || !has(killer)) return;
        AttributeInstance max = killer.getAttribute(Attribute.MAX_HEALTH);
        if (max != null) killer.setHealth(Math.min(max.getValue(), killer.getHealth() + STEAL));
    }
}
