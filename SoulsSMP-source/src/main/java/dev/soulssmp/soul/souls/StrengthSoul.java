package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.power.Effects;
import dev.soulssmp.power.Powers;
import dev.soulssmp.soul.Soul;
import io.papermc.paper.event.player.PlayerShieldDisableEvent;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExhaustionEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.potion.PotionEffectType;

public final class StrengthSoul extends Soul {
    private static final int EVERY = 5;
    private static final double STRIKE_DAMAGE = 3;
    private static final double BONUS_DAMAGE = 4;
    /** Ticks an axe normally disables a shield for. */
    private static final int SHIELD_TICKS = 100;
    private static final double BLOW_SHIELD = 1.2;
    private static final double OWN_SHIELD = 1.3;
    private static final double ARMOUR_WEAR = 0.2;
    private static final float SPRINT_HUNGER = 1.5f;

    private final Map<UUID, Integer> hits = new HashMap<>();
    private final Set<UUID> empowered = new HashSet<>();
    /** Victims of a Shattering Blow to the tick it landed, for the extra armour wear. */
    private final Map<UUID, Integer> shattered = new HashMap<>();

    public StrengthSoul(Powers powers) {
        super(SoulType.STRENGTH, powers);
        passive("Powerful Hands", "Permanent Haste I.",
                p -> Effects.upkeep(p, PotionEffectType.HASTE, 1),
                p -> Effects.release(p, PotionEffectType.HASTE, 1));
        passive("Crushing Strikes", "Every " + EVERY + "th hit deals " + (STRIKE_DAMAGE / 2)
                + " hearts of extra true damage.");
        ability("strength.blow", "Shattering Blow", 115, "Empower your next hit on a player: +"
                + (int) BONUS_DAMAGE / 2 + " hearts.", this::cast,
                "Disables their shield " + Math.round((BLOW_SHIELD - 1) * 100) + "% longer than normal",
                Math.round(ARMOUR_WEAR * 100) + "% more armour durability damage",
                "Used up by one successful hit; it does not expire");
    }

    private boolean cast(Player p) {
        if (!empowered.add(p.getUniqueId())) return false;
        Powers.sound(p.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 1.2f);
        return true;
    }

    private void disableShield(Player target) {
        double factor = powers.holds(target, type()) ? Math.max(BLOW_SHIELD, OWN_SHIELD) : BLOW_SHIELD;
        // One tick later, so this replaces whatever an axe set rather than adding to it.
        powers.later(1, () -> {
            target.setCooldown(Material.SHIELD, (int) Math.round(SHIELD_TICKS * factor));
            target.clearActiveItem();
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (powers.casting() || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                || !(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity target)
                || !powers.enemy(p, target)) return;

        if (target instanceof Player victim && empowered.contains(p.getUniqueId()) && powers.holds(p, type())) {
            empowered.remove(p.getUniqueId());
            boolean blocked = Powers.blocks(victim, p.getEyeLocation());
            disableShield(victim);
            shattered.put(victim.getUniqueId(), Bukkit.getCurrentTick());
            if (!blocked) powers.later(1, () -> powers.hurt(victim, p, BONUS_DAMAGE, DamageType.PLAYER_ATTACK));
            var at = victim.getLocation().add(0, 1, 0);
            victim.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, at, 20, 0.4, 0.5, 0.4, 0.1);
            victim.getWorld().spawnParticle(Particle.EXPLOSION, at, 1);
            victim.getWorld().spawnParticle(Particle.BLOCK, at, 30, 0.4, 0.5, 0.4, Material.IRON_BLOCK.createBlockData());
            Powers.sound(at, Sound.ITEM_SHIELD_BREAK, 0.7f);
        }

        if (e.getFinalDamage() > 0 && has(p) && hits.merge(p.getUniqueId(), 1, Integer::sum) % EVERY == 0) {
            powers.later(2, () -> powers.trueDamage(target, p, STRIKE_DAMAGE));
            target.getWorld().spawnParticle(Particle.CRIT, target.getLocation().add(0, 1, 0), 20, 0.3, 0.4, 0.3, 0.2);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onWear(PlayerItemDamageEvent e) {
        if (shattered.getOrDefault(e.getPlayer().getUniqueId(), -9) != Bukkit.getCurrentTick()
                || !isArmour(e.getItem().getType())) return;
        // Durability is whole numbers, so the fraction is taken as a chance.
        double extra = e.getDamage() * ARMOUR_WEAR;
        int whole = (int) extra;
        if (ThreadLocalRandom.current().nextDouble() < extra - whole) whole++;
        e.setDamage(e.getDamage() + whole);
    }

    private static boolean isArmour(Material m) {
        String n = m.name();
        return n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS");
    }

    /** All-Out Brawler: a Strength holder's own shield recovers 30% slower. */
    @EventHandler(ignoreCancelled = true)
    public void onShield(PlayerShieldDisableEvent e) {
        if (powers.holds(e.getPlayer(), type())) {
            e.setCooldown(Math.max(e.getCooldown(), (int) Math.round(SHIELD_TICKS * OWN_SHIELD)));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSprint(EntityExhaustionEvent e) {
        if (e.getExhaustionReason() == EntityExhaustionEvent.ExhaustionReason.SPRINT
                && e.getEntity() instanceof Player p && powers.holds(p, type())) {
            e.setExhaustion(e.getExhaustion() * SPRINT_HUNGER);
        }
    }
}
