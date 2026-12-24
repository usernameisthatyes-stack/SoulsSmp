package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.power.BootsEnchant;
import dev.soulssmp.power.Effects;
import dev.soulssmp.power.Powers;
import dev.soulssmp.soul.Soul;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.damage.DamageType;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.WitherSkull;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.util.Vector;

public final class WitheredSoul extends Soul {
    private static final double TOUCH_CHANCE = 0.20;
    private static final int TOUCH_SECONDS = 3;
    private static final double SKULL_DAMAGE = 6;
    private static final double SKULL_RADIUS = 5;
    private static final int SKULL_WITHER_SECONDS = 5;

    /** A drink or arrow that is about to deal instant damage. */
    private record Pending(int tick, int level) {}

    private final BootsEnchant soulSpeed;
    private final Map<UUID, WitherSkull> skulls = new HashMap<>();
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Map<UUID, Integer> cloudHeal = new HashMap<>();

    public WitheredSoul(Powers powers) {
        super(SoulType.WITHERED, powers);
        soulSpeed = powers == null ? null : new BootsEnchant(powers, Enchantment.SOUL_SPEED, 3);
        passive("Withered Immunity", "Immune to Wither.",
                p -> p.removePotionEffect(PotionEffectType.WITHER), p -> {});
        passive("Soul Speed", "Your boots gain Soul Speed III while worn.", "Their other enchantments are kept");
        passive("Withered Touch", Math.round(TOUCH_CHANCE * 100)
                + "% chance on a melee or projectile hit to apply Wither II for " + TOUCH_SECONDS + " seconds.");
        passive("Inverted Decay", "Instant Damage heals you instead: level I 1 heart, level II 2 hearts.",
                "Does not heal others");
        ability("withered.skull", "Blighted Skull", 60, "Fire a blue Wither Skull at your crosshair. "
                + (int) SKULL_DAMAGE / 2 + " hearts in a " + (int) SKULL_RADIUS + " block blast.", this::cast,
                "Wither II for " + SKULL_WITHER_SECONDS + " seconds",
                "Breaks blocks, even Obsidian, where you are allowed to build", "Never hurts allies");
    }

    @Override public List<Listener> listeners() { return List.of(this, soulSpeed); }

    private boolean cast(Player p) {
        WitherSkull skull = p.launchProjectile(WitherSkull.class, p.getEyeLocation().getDirection().multiply(1.2));
        skull.setCharged(true);
        skull.setPersistent(false);
        skulls.put(skull.getUniqueId(), skull);
        powers.later(100, () -> {
            if (skulls.remove(skull.getUniqueId()) != null) skull.remove();
        });
        Powers.sound(p.getLocation(), Sound.ENTITY_WITHER_SHOOT, 0.8f);
        return true;
    }

    @Override public void tick() {
        soulSpeed.tick(this::has);
        for (WitherSkull s : skulls.values()) {
            if (!s.isValid()) continue;
            s.getWorld().spawnParticle(Particle.LARGE_SMOKE, s.getLocation(), 3, 0.1, 0.1, 0.1, 0.01);
            s.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, s.getLocation(), 4, 0.15, 0.15, 0.15, 0.01);
            s.getWorld().spawnParticle(Particle.DUST, s.getLocation(), 3, 0.2, 0.2, 0.2, 0,
                    new Particle.DustOptions(Color.fromRGB(0x5A1F27), 1.2f));
        }
    }

    private void detonate(WitherSkull skull) {
        Location at = skull.getLocation();
        skull.remove();
        if (!(skull.getShooter() instanceof Player caster) || !caster.isOnline()) return;
        at.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, at, 1);
        at.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, at, 80, 2, 2, 2, 0.05);
        Powers.sound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.7f);
        for (LivingEntity e : powers.enemiesNear(caster, at, SKULL_RADIUS)) {
            if (Powers.blocks(e, at)) continue;
            powers.hurt(e, caster, SKULL_DAMAGE, DamageType.WITHER_SKULL);
            Effects.give(e, PotionEffectType.WITHER, 2, SKULL_WITHER_SECONDS * 20);
        }
        int r = (int) SKULL_RADIUS;
        Block centre = at.getBlock();
        for (int x = -r; x <= r; x++) {
            for (int y = -r; y <= r; y++) {
                for (int z = -r; z <= r; z++) {
                    double d = Math.sqrt(x * x + y * y + z * z);
                    // A ragged edge: the outer ring only partly breaks.
                    if (d > SKULL_RADIUS || (d > SKULL_RADIUS - 2 && ThreadLocalRandom.current().nextBoolean())) continue;
                    Block b = centre.getRelative(x, y, z);
                    // Negative hardness is bedrock and the like. Soul Shrines refuse through the break event.
                    if (b.getType().isAir() || b.isLiquid() || b.getType().getHardness() < 0) continue;
                    if (new BlockBreakEvent(b, caster).callEvent()) b.breakNaturally();
                }
            }
        }
    }

    @Override public void shutdown() {
        skulls.values().forEach(WitherSkull::remove);
        skulls.clear();
        Bukkit.getOnlinePlayers().forEach(soulSpeed::cleanup);
    }

    @Override public void cleanup(Player p) { soulSpeed.cleanup(p); }

    @EventHandler
    public void onSkullHit(ProjectileHitEvent e) {
        WitherSkull skull = skulls.remove(e.getEntity().getUniqueId());
        if (skull != null) {
            e.setCancelled(true);
            detonate(skull);
            return;
        }
        if (e.getEntity() instanceof Arrow arrow && e.getHitEntity() instanceof Player p && has(p)) {
            PotionType type = arrow.getBasePotionType();
            if (type == PotionType.HARMING || type == PotionType.STRONG_HARMING) {
                pending.put(p.getUniqueId(), new Pending(Bukkit.getCurrentTick(), type == PotionType.HARMING ? 1 : 2));
            }
        }
    }

    /** Safety net: our skull must never explode the vanilla way. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onSkullExplode(EntityExplodeEvent e) {
        if (skulls.containsKey(e.getEntity().getUniqueId())) e.setCancelled(true);
    }

    // ---- Withered Immunity and Touch ----

    @EventHandler(ignoreCancelled = true)
    public void onWither(EntityPotionEffectEvent e) {
        if (e.getNewEffect() != null && e.getNewEffect().getType().equals(PotionEffectType.WITHER)
                && e.getEntity() instanceof Player p && has(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onWitherDamage(EntityDamageEvent e) {
        if (e.getCause() == EntityDamageEvent.DamageCause.WITHER && e.getEntity() instanceof Player p && has(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Player p = powers.meleeAttacker(e);
        if (p == null && !powers.casting() && e.getDamager() instanceof Projectile shot && e.getFinalDamage() > 0
                && !(shot instanceof WitherSkull) && shot.getShooter() instanceof Player shooter) {
            p = shooter;
        }
        if (p == null || !has(p) || !powers.enemy(p, e.getEntity())) return;
        if (ThreadLocalRandom.current().nextDouble() < TOUCH_CHANCE) {
            Effects.give((LivingEntity) e.getEntity(), PotionEffectType.WITHER, 2, TOUCH_SECONDS * 20);
        }
    }

    // ---- Inverted Decay ----

    private static int harm(Iterable<PotionEffect> effects) {
        for (PotionEffect effect : effects) {
            if (effect.getType().equals(PotionEffectType.INSTANT_DAMAGE)) return effect.getAmplifier() + 1;
        }
        return 0;
    }

    private static void heal(Player p, int level) {
        var max = p.getAttribute(Attribute.MAX_HEALTH);
        if (max != null && !p.isDead()) p.setHealth(Math.min(max.getValue(), p.getHealth() + 2 * level));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSplash(PotionSplashEvent e) {
        int level = harm(e.getPotion().getEffects());
        if (level == 0) return;
        for (LivingEntity hit : e.getAffectedEntities()) {
            if (hit instanceof Player p && has(p)) {
                e.setIntensity(p, 0);
                heal(p, level);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCloud(AreaEffectCloudApplyEvent e) {
        var cloud = e.getEntity();
        int level = harm(cloud.getCustomEffects());
        PotionType base = cloud.getBasePotionType();
        if (level == 0 && base != null) level = harm(base.getPotionEffects());
        if (level == 0) return;
        for (var it = e.getAffectedEntities().iterator(); it.hasNext(); ) {
            if (!(it.next() instanceof Player p) || !has(p)) continue;
            it.remove();
            // The vanilla cloud reapplies once a second; so does the healing.
            if (Bukkit.getCurrentTick() - cloudHeal.getOrDefault(p.getUniqueId(), -20) >= 20) {
                cloudHeal.put(p.getUniqueId(), Bukkit.getCurrentTick());
                heal(p, level);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrink(PlayerItemConsumeEvent e) {
        if (!(e.getItem().getItemMeta() instanceof PotionMeta meta) || !has(e.getPlayer())) return;
        int level = harm(meta.getCustomEffects());
        PotionType base = meta.getBasePotionType();
        if (level == 0 && base != null) level = harm(base.getPotionEffects());
        if (level > 0) pending.put(e.getPlayer().getUniqueId(), new Pending(Bukkit.getCurrentTick(), level));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMagic(EntityDamageEvent e) {
        if (e.getCause() != EntityDamageEvent.DamageCause.MAGIC || !(e.getEntity() instanceof Player p)) return;
        Pending waiting = pending.get(p.getUniqueId());
        if (waiting != null && Bukkit.getCurrentTick() - waiting.tick() <= 1 && has(p)) {
            pending.remove(p.getUniqueId());
            e.setCancelled(true);
            heal(p, waiting.level());
        }
    }
}
