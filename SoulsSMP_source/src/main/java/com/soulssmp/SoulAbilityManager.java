package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.UUID;

final class SoulAbilityManager implements Listener {
    private final SoulsPlugin plugin;
    boolean probing;              // true while testing whether a target may be hurt
    private UUID probeTarget;
    private boolean probeAllowed;

    SoulAbilityManager(SoulsPlugin plugin) { this.plugin = plugin; }

    private double cfg(String path, double def) { return plugin.getConfig().getDouble(path, def); }

    private final Map<UUID, Integer> lastClick = new HashMap<>();

    /** One click can fire events for both hands; only the first one counts. */
    boolean claimClick(Player p) {
        int now = Bukkit.getCurrentTick();
        Integer last = lastClick.put(p.getUniqueId(), now);
        return last == null || now - last > 2;
    }

    void activate(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.soul == null || !d.awakened || p.isDead() || p.getGameMode() == GameMode.SPECTATOR
                || plugin.awakening.isAwakening(p)) return;
        if (d.stage > 0) {
            Msg.bar(p, Msg.Kind.ERROR, "SOUL SHATTERED", "Right-click a Soul Shard to restore it.");
            return;
        }
        long left = plugin.cooldowns.remainingMillis(d);
        if (left > 0) {
            Msg.bar(p, Msg.Kind.COOLDOWN, "ON COOLDOWN", d.soul.mini() + " ready in <white>" + (left + 999) / 1000 + "s</white>");
            return;
        }
        if (d.soul == Soul.FLAME && (p.isInRain() || p.getFireTicks() > 0)) {
            Msg.bar(p, Msg.Kind.ERROR, "CANNOT CAST", p.getFireTicks() > 0 ? "You cannot cast while burning." : "The rain smothers your flame.");
            return;
        }
        if (d.soul == Soul.DETERMINATION && d.strikeArmed) {
            Msg.bar(p, Msg.Kind.WARN, "ALREADY CHARGED", "Determined Strike is ready to hit.");
            return;
        }
        if (d.soul == Soul.TUFT && (p.isInsideVehicle() || p.isGliding())) return;
        if ((d.soul == Soul.TUFT || d.soul == Soul.SPEED) && plugin.freeze.isFrozen(p)) {
            Msg.bar(p, Msg.Kind.ERROR, "FROZEN", "You cannot use movement abilities.");
            return;
        }
        // Abilities cost Soul Shard charges. Nothing is spent or started unless every check passes.
        int cost = plugin.charges.cost(d.soul);
        if (d.shards < cost) {
            plugin.sounds.event(p, "shard-insufficient");
            Msg.bar(p, Msg.Kind.ERROR, "INSUFFICIENT SOUL SHARDS", "You need <white>" + cost + "</white> to use "
                    + d.soul.mini() + ". <gray>(" + d.shards + "/" + SoulChargeManager.MAX + ")");
            return;
        }
        LivingEntity target = null;
        if (d.soul == Soul.TIDE) {
            target = lookTarget(p, cfg("souls.tide.range", 12));
            if (target == null || !canHarm(p, target)) {
                Msg.bar(p, Msg.Kind.ERROR, "NO TARGET", "Aim at someone within range to use Undertow.");
                return;
            }
        }
        double power = plugin.shards.power(d);      // read before the charge is spent
        plugin.cooldowns.start(d);                  // set first so nothing can trigger twice
        plugin.charges.spend(p, cost);
        plugin.sounds.activate(p, d.soul);
        plugin.particles.activate(p, d.soul);
        switch (d.soul) {
            case FROST -> frostNova(p, power);
            case TUFT -> tuftDash(p, power);
            case DETERMINATION -> d.strikeArmed = true;
            case SPEED -> {
                int ticks = (int) Math.round(cfg("souls.speed.duration", 10) * 20 * power);
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, ticks, 1));
                p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, ticks, 2));
                for (int i = 10; i < ticks; i += 10) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (p.isOnline() && !p.isDead()) plugin.particles.passive(p, Soul.SPEED);
                    }, i);
                }
            }
            case LIFE -> { d.surgeLeft = cfg("souls.life.surge-health", 6) * power; bloom(p); }
            case TIDE -> undertow(p, target, power);
            case FLAME -> plugin.fireballs.launch(p, power);
            case WARD -> d.wardUntil = System.currentTimeMillis() + (long) (cfg("souls.ward.shield-duration", 5) * 1000);
        }
        plugin.data.save(d);
        if (plugin.getConfig().getBoolean("messages.activation-chat", true)) {
            Msg.send(p, Msg.Kind.SUCCESS, "SOUL ACTIVATED", d.soul.mini() + " <gray>(" + Msg.esc(d.soul.active) + ")</gray> has been activated.");
        }
    }

    /**
     * Fires a tiny damage event so PvP settings, teams and protection plugins can veto
     * before an ability affects someone.
     */
    boolean canHarm(Player attacker, LivingEntity target) {
        if (target.equals(attacker) || target.isDead() || target.isInvulnerable() || plugin.friends.protects(attacker, target)) return false;
        int noDamage = target.getNoDamageTicks();
        probing = true;
        probeTarget = target.getUniqueId();
        probeAllowed = false;
        try {
            target.setNoDamageTicks(0);
            target.damage(0.001, DamageSource.builder(DamageType.MAGIC)
                    .withCausingEntity(attacker).withDirectEntity(attacker).build());
        } finally {
            probing = false;
            target.setNoDamageTicks(noDamage);
        }
        return probeAllowed;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void probeResult(EntityDamageEvent e) {
        if (probing && e.getEntity().getUniqueId().equals(probeTarget)) probeAllowed = !e.isCancelled();
    }

    private List<LivingEntity> targets(Player p, double radius) {
        List<LivingEntity> out = new ArrayList<>();
        for (var e : p.getNearbyEntities(radius, radius, radius)) {
            if (e instanceof LivingEntity l && !(l instanceof org.bukkit.entity.ArmorStand)
                    && l.getLocation().distanceSquared(p.getLocation()) <= radius * radius
                    && p.hasLineOfSight(l) && canHarm(p, l)) out.add(l);
        }
        return out;
    }

    private void frostNova(Player p, double power) {
        long millis = Math.round(cfg("souls.frost.nova-duration", 3) * 1000 * power);
        for (LivingEntity t : targets(p, cfg("souls.frost.nova-radius", 6))) plugin.freeze.freeze(t, millis);
    }

    private final java.util.Set<UUID> dashing = new java.util.HashSet<>();

    void forget(Player p) {
        lastClick.remove(p.getUniqueId());
        dashing.remove(p.getUniqueId());
    }

    /**
     * Dashes where the camera points, up or down included. A short decaying push keeps it smooth,
     * and the strength is cut if a wall is close, so the dash never forces through solid blocks.
     */
    private void tuftDash(Player p, double power) {
        if (!dashing.add(p.getUniqueId())) return;       // no overlapping dashes
        Vector dir = p.getEyeLocation().getDirection().normalize();
        double strength = cfg("souls.tuft.dash-power", 2.2) * power;
        double reach = strength * 4.5;                   // roughly how far the dash travels
        for (Location origin : new Location[]{p.getEyeLocation(), p.getLocation().add(0, 0.4, 0)}) {
            RayTraceResult wall = p.getWorld().rayTraceBlocks(origin, dir, reach, FluidCollisionMode.NEVER, true);
            if (wall != null) {
                double room = wall.getHitPosition().distance(origin.toVector()) - 0.8;
                strength = Math.min(strength, Math.max(0.25, room / 4.5));
            }
        }
        final double base = strength;
        Vector first = dir.clone().multiply(base);
        first.setY(Math.max(-1.6, Math.min(1.4, first.getY() + 0.15)));
        p.setVelocity(first);
        p.setFallDistance(0);
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING,
                (int) (cfg("souls.tuft.slow-falling-seconds", 2) * 20), 0));
        plugin.passives.markAirborne(p);
        plugin.particles.dashTrail(p, Soul.TUFT);
        double[] fade = {0.6, 0.4, 0.25, 0.12};
        new org.bukkit.scheduler.BukkitRunnable() {
            int i;
            @Override public void run() {
                if (i >= fade.length || !p.isOnline() || p.isDead() || plugin.freeze.isFrozen(p)) {
                    dashing.remove(p.getUniqueId());
                    cancel();
                    return;
                }
                Vector now = p.getVelocity();
                // Stopped by something: do not push into it.
                if (i > 0 && Math.hypot(now.getX(), now.getZ()) < 0.05 && Math.hypot(dir.getX(), dir.getZ()) > 0.3) {
                    dashing.remove(p.getUniqueId());
                    cancel();
                    return;
                }
                Vector push = dir.clone().multiply(base * fade[i]);
                push.setY(push.getY() * 0.8);
                p.setVelocity(now.add(push.multiply(0.5)));
                if (i == 1) plugin.sounds.passive(p, Soul.TUFT, "dashmove");
                i++;
            }
        }.runTaskTimer(plugin, 1L, 1L);
        double damage = cfg("souls.tuft.dash-damage", 0);
        if (damage > 0) {
            for (LivingEntity t : targets(p, 2)) {
                t.damage(damage, DamageSource.builder(DamageType.MAGIC).withCausingEntity(p).withDirectEntity(p).build());
            }
        }
    }

    private LivingEntity lookTarget(Player p, double range) {
        Location eye = p.getEyeLocation();
        RayTraceResult wall = p.getWorld().rayTraceBlocks(eye, eye.getDirection(), range, FluidCollisionMode.NEVER, true);
        double reach = wall == null ? range : wall.getHitPosition().distance(eye.toVector());
        RayTraceResult hit = p.getWorld().rayTraceEntities(eye, eye.getDirection(), reach, 0.5,
                e -> e != p && e instanceof LivingEntity && !(e instanceof org.bukkit.entity.ArmorStand)
                        && !(e instanceof Player o && o.getGameMode() == GameMode.SPECTATOR));
        return hit == null ? null : (LivingEntity) hit.getHitEntity();
    }

    /** Armor-piercing damage that always leaves at least half a heart. */
    private void undertow(Player p, LivingEntity target, double power) {
        plugin.particles.wave(p.getEyeLocation(), target.getLocation().add(0, target.getHeight() / 2, 0), Soul.TIDE);
        double damage = cfg("souls.tide.undertow-damage", 3) * power;
        double absorbed = Math.min(damage, target.getAbsorptionAmount());
        target.setAbsorptionAmount(target.getAbsorptionAmount() - absorbed);
        damage -= absorbed;
        double health = target.getHealth();
        double result = health <= 4 ? Math.min(health, 1) : Math.max(1, health - damage);
        target.setHealth(result);
        plugin.particles.targetHit(target, Soul.TIDE);
        plugin.sounds.hit(p, target.getLocation(), Soul.TIDE, "hit");
    }

    /** Bone meals nearby grass. Elsewhere shows client-side moss that disappears again. */
    private void bloom(Player p) {
        int radius = (int) cfg("souls.life.bloom-radius", 5);
        Block center = p.getLocation().getBlock();
        List<Block> grass = new ArrayList<>(), other = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            if (x * x + z * z > radius * radius) continue;
            for (int y = 1; y >= -2; y--) {
                Block ground = center.getRelative(x, y, z);
                if (!ground.getType().isSolid() || !ground.getRelative(BlockFace.UP).getType().isAir()) continue;
                (ground.getType() == Material.GRASS_BLOCK ? grass : other).add(ground);
                break;
            }
        }
        Collections.shuffle(grass);
        Collections.shuffle(other);
        if (plugin.getConfig().getBoolean("souls.life.bonemeal", true) && p.getGameMode() != GameMode.ADVENTURE) {
            grass.stream().limit((int) cfg("souls.life.bonemeal-blocks", 8)).forEach(b -> b.applyBoneMeal(BlockFace.UP));
        }
        List<Location> fake = other.stream().limit(24).map(b -> b.getRelative(BlockFace.UP).getLocation()).toList();
        var viewers = p.getWorld().getNearbyPlayers(center.getLocation(), 24);
        fake.forEach(l -> viewers.forEach(v -> v.sendBlockChange(l, Material.MOSS_CARPET.createBlockData())));
        Bukkit.getScheduler().runTaskLater(plugin, () -> fake.forEach(l -> viewers.forEach(v -> {
            if (v.isOnline() && v.getWorld().equals(l.getWorld())) v.sendBlockChange(l, l.getBlock().getBlockData());
        })), 80L);
    }
}
