package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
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
                || plugin.awakening.isAwakening(p) || plugin.reforger.isReforging(p)) return;
        if (d.stage > 0) {
            Msg.bar(p, Msg.Kind.ERROR, "SOUL SHATTERED", "Right-click a Soul Fragment to restore it.");
            return;
        }
        // Manipulation's own abilities (Shapeshift, Marionette, False Identity, Mind Exchange) have their own cooldowns.
        if (d.soul == Soul.MANIPULATION && d.copiedSoul == null) { plugin.manip.use(p, d); return; }
        Soul eff = d.acting();             // the copied Soul while shapeshifted: only its ACTIVE ability is borrowed
        long left = plugin.cooldowns.remainingMillis(d);
        if (left > 0) {
            Msg.bar(p, Msg.Kind.COOLDOWN, "ON COOLDOWN", eff.mini() + " ready in <white>" + SoulInfo.clock((left + 999) / 1000.0) + "</white>");
            return;
        }
        if (eff == Soul.FLAME && (p.isInRain() || p.getFireTicks() > 0)) {
            Msg.bar(p, Msg.Kind.ERROR, "CANNOT CAST", p.getFireTicks() > 0 ? "You cannot cast while burning." : "The rain smothers your flame.");
            return;
        }
        if (eff == Soul.DETERMINATION && d.strikeArmed) {
            Msg.bar(p, Msg.Kind.WARN, "ALREADY CHARGED", "Determination is ready to hit.");
            return;
        }
        if (eff == Soul.TUFT && (p.isInsideVehicle() || p.isGliding())) return;
        if (eff == Soul.TUFT && plugin.freeze.isFrozen(p)) {
            Msg.bar(p, Msg.Kind.ERROR, "FROZEN", "You cannot use movement abilities.");
            return;
        }
        LivingEntity target = null;
        if (eff == Soul.TIDE) {
            target = lookTarget(p, cfg("souls.tide.range", 15));
            // A miss does nothing and costs nothing. Friends and team mates can never be chained.
            if (target == null || plugin.friends.protects(p, target) || sameTeam(p, target) || !canHarm(p, target)) {
                Msg.bar(p, Msg.Kind.ERROR, "NO TARGET", "Aim at an enemy within " + (int) cfg("souls.tide.range", 15) + " blocks to use Tidal Chains.");
                return;
            }
        }
        double power = plugin.shards.power(d);
        if (eff != Soul.LIFE) plugin.cooldowns.start(d);   // set first so nothing can trigger twice; fragments only shorten it
        // (Life's Nature's Embrace sets its 60 s / 80 s cooldown itself, once it knows how the ability ended.)
        plugin.sounds.activate(p, eff);
        plugin.particles.activate(p, eff);
        switch (eff) {
            case FROST -> frostNova(p, power);
            case TUFT -> tuftDash(p, power);
            case DETERMINATION -> d.strikeArmed = true;
            case SPEED -> velocityBurst(p);
            case LIFE -> plugin.embrace.start(p, d);
            case TIDE -> plugin.chains.cast(p, target);
            case FLAME -> plugin.fireballs.launch(p, power);
            case WARD -> darkTerritory(p);
            case MANIPULATION -> { }
        }
        plugin.data.save(d);
        if (plugin.getConfig().getBoolean("messages.activation-chat", true)) {
            Msg.send(p, Msg.Kind.SUCCESS, "SOUL ACTIVATED", eff.mini() + " <gray>(" + Msg.esc(eff.active) + ")</gray> has been activated.");
        }
    }


    // ---------------------------------------------------------------- secondary abilities (crouch + right-click)

    /** Manipulation uses crouch + right-click to cancel Shapeshift (or cycle its abilities); Life and Ward have real secondaries. */
    static boolean hasSecondary(Soul s) { return s == Soul.LIFE || s == Soul.WARD || s == Soul.MANIPULATION; }

    /** Crouch + right-click while holding the Soul. Souls without a secondary ability fall back to the main one. */
    void secondary(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.soul == Soul.MANIPULATION) { plugin.manip.cancelOrCycle(p, d); return; }
        if (d.soul == null || !hasSecondary(d.soul)) { activate(p); return; }
        if (!d.awakened || p.isDead() || p.getGameMode() == GameMode.SPECTATOR
                || plugin.awakening.isAwakening(p) || plugin.reforger.isReforging(p)) return;
        if (d.stage > 0) {
            Msg.bar(p, Msg.Kind.ERROR, "SOUL SHATTERED", "Right-click a Soul Fragment to restore it.");
            return;
        }
        long left = plugin.cooldowns.secondaryRemainingMillis(d);
        if (left > 0) {
            Msg.bar(p, Msg.Kind.COOLDOWN, "ON COOLDOWN", "<white>" + Msg.esc(plugin.info.secondary(d.soul).name()) + "</white> ready in <white>"
                    + SoulInfo.clock((left + 999) / 1000.0) + "</white>");
            return;
        }
        switch (d.soul) {
            case LIFE -> natureRestoration(p, d);
            case WARD -> focus(p, d);
            default -> { }
        }
    }

    /** Heals a friend you are looking at. The cooldown only starts when someone was actually healed. */
    private void natureRestoration(Player p, PlayerData d) {
        double range = cfg("souls.life.friend.range", 16);
        LivingEntity look = lookTarget(p, range);
        if (!(look instanceof Player friend) || friend.isDead() || !friend.isOnline() || !d.friends.contains(friend.getUniqueId())) {
            Msg.bar(p, Msg.Kind.ERROR, "NO FRIEND", "Crouch and right-click while looking at a Soul Friend within " + (int) range + " blocks.");
            return;
        }
        var max = friend.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        if (max == null) return;
        if (friend.getHealth() >= max.getValue()) {
            Msg.bar(p, Msg.Kind.WARN, "FULL HEALTH", Msg.esc(friend.getName()) + " is already at full health.");
            return;
        }
        plugin.cooldowns.startSecondary(d);      // set first so nothing can trigger twice
        double before = friend.getHealth();
        friend.setHealth(Math.min(max.getValue(), before + cfg("souls.life.friend.health", 14)));
        plugin.particles.natureRestoration(friend);
        plugin.sounds.passive(p, Soul.LIFE, "restoration");
        plugin.data.save(d);
        Msg.send(p, Msg.Kind.SUCCESS, "NATURE'S RESTORATION", "You healed <white>" + Msg.esc(friend.getName()) + "</white>.");
        Msg.send(friend, Msg.Kind.SUCCESS, "NATURE'S RESTORATION", "<white>" + Msg.esc(p.getName()) + "</white> restored your health.");
    }

    /** Focus: Echo Location. The cooldown starts when it begins; the session (16 s) is run by EchoLocationManager. */
    private void focus(Player p, PlayerData d) {
        if (plugin.echo.isRunning(p)) {
            Msg.bar(p, Msg.Kind.WARN, "ECHO LOCATION", "Already active.");
            return;
        }
        plugin.cooldowns.startSecondary(d);      // set first so nothing can trigger twice
        plugin.echo.start(p);
        plugin.data.save(d);
    }

    // ---------------------------------------------------------------- active abilities

    /** Slows every enemy around the user. No line of sight is needed, but PvP rules and friends are respected. */
    private void velocityBurst(Player p) {
        double radius = cfg("souls.speed.slow-radius", 8);
        int ticks = (int) Math.round(cfg("souls.speed.slow-seconds", 5) * 20);
        int amplifier = (int) cfg("souls.speed.slow-amplifier", 1);
        plugin.particles.velocityBurst(p, radius);
        for (var e : p.getNearbyEntities(radius, radius, radius)) {
            if (!(e instanceof LivingEntity l) || l instanceof org.bukkit.entity.ArmorStand
                    || l.getLocation().distanceSquared(p.getLocation()) > radius * radius || !canHarm(p, l)) continue;
            l.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, amplifier));
            plugin.particles.targetHit(l, Soul.SPEED);
        }
    }

    /** Darkness for enemies near the user (longer when closer); Strength I and Resistance II for the user. */
    private void darkTerritory(Player p) {
        double radius = plugin.info.darkRadius();
        double min = cfg("souls.ward.dark-territory.min-seconds", 5), max = Math.max(min, cfg("souls.ward.dark-territory.max-seconds", 8));
        boolean sight = plugin.getConfig().getBoolean("souls.ward.dark-territory.require-line-of-sight", false);
        int affected = 0;
        for (Player other : p.getWorld().getPlayers()) {
            if (other.equals(p) || other.isDead() || other.getGameMode() == GameMode.SPECTATOR
                    || other.getGameMode() == GameMode.CREATIVE || !other.canSee(p)
                    || plugin.friends.protects(p, other)) continue;
            double dist = other.getLocation().distance(p.getLocation());
            if (dist > radius || (sight && !other.hasLineOfSight(p)) || !canHarm(p, other)) continue;
            double seconds = max - (max - min) * Math.max(0, Math.min(1, dist / radius));
            int ticks = (int) Math.round(seconds * 20);
            PotionEffect current = other.getPotionEffect(PotionEffectType.DARKNESS);
            if (current != null && current.getDuration() >= ticks) continue;        // never stacks or shortens
            other.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, ticks, 254, false, true, true));
            affected++;
        }
        int buff = (int) Math.round(cfg("souls.ward.dark-territory.buff-seconds", 90) * 20);
        p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, buff, 0));
        p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, buff, 1));
        plugin.particles.dread(p, radius);
        plugin.sounds.passive(p, Soul.WARD, "dread");
        Msg.send(p, Msg.Kind.INFO, "DARK TERRITORY", "Darkness engulfs " + (affected > 0 ? "<white>" + affected + "</white> nearby players." : "the area."));
    }

    /**
     * Fires a tiny damage event so PvP settings, teams and protection plugins can veto
     * before an ability affects someone.
     */
    boolean canHarm(Player attacker, LivingEntity target) {
        if (target.equals(attacker) || target.isDead() || target.isInvulnerable() || plugin.friends.protects(attacker, target)) return false;
        int noDamage = target.getNoDamageTicks();
        double lastDamage = target.getLastDamage();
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
            target.setLastDamage(lastDamage);       // the probe must not leave invulnerability frames behind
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
        if (plugin.getConfig().getBoolean("souls.frost.ground-freeze", true)) {
            groundFreeze(p, cfg("souls.frost.ground-radius", cfg("souls.frost.nova-radius", 6)),
                    (long) ((cfg("souls.frost.ground-seconds", cfg("souls.frost.nova-duration", 3) + 1)) * 20));
        }
    }

    /**
     * Frosts the ground around the caster. The ice is shown to nearby players only (client-side block
     * changes), spreads outwards ring by ring, and melts back to the real blocks afterwards, so no
     * terrain is ever changed on the server and nothing can be griefed or left behind after a crash.
     */
    private void groundFreeze(Player p, double radius, long holdTicks) {
        World world = p.getWorld();
        Block center = p.getLocation().getBlock();
        int r = (int) Math.ceil(radius);
        List<Block> blocks = new ArrayList<>();
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (x * x + z * z > radius * radius) continue;
            for (int y = 1; y >= -2; y--) {
                Block ground = center.getRelative(x, y, z);
                Material type = ground.getType();
                if (!type.isSolid() || !type.isOccluding() || ground.getState() instanceof org.bukkit.block.TileState
                        || type == Material.BEDROCK || type.name().contains("ICE") || type == Material.SPAWNER
                        || !ground.getRelative(BlockFace.UP).isPassable()) continue;
                blocks.add(ground);
                break;
            }
        }
        if (blocks.isEmpty()) return;
        var viewers = new ArrayList<>(world.getNearbyPlayers(p.getLocation(), 40));
        Location origin = p.getLocation();
        // Nearest first, so it looks like frost spreading out from the caster.
        blocks.sort(java.util.Comparator.comparingDouble(b -> b.getLocation().add(0.5, 0, 0.5).distanceSquared(origin)));
        int steps = 8;
        int perStep = (int) Math.ceil(blocks.size() / (double) steps);
        for (int step = 0; step < steps; step++) {
            List<Block> batch = blocks.subList(Math.min(blocks.size(), step * perStep), Math.min(blocks.size(), (step + 1) * perStep));
            if (batch.isEmpty()) break;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                for (Block b : batch) {
                    double dist = Math.sqrt(b.getLocation().add(0.5, 0, 0.5).distanceSquared(origin)) / Math.max(1, radius);
                    Material ice = dist < 0.35 ? Material.BLUE_ICE : dist < 0.7 ? Material.PACKED_ICE : Material.ICE;
                    for (Player v : viewers) if (v.isOnline() && v.getWorld().equals(world)) v.sendBlockChange(b.getLocation(), ice.createBlockData());
                    world.spawnParticle(Particle.SNOWFLAKE, b.getLocation().add(0.5, 1.1, 0.5), 2, 0.3, 0.1, 0.3, 0.01);
                }
            }, step);
        }
        long melt = steps + Math.max(20, holdTicks);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (Block b : blocks) {
                for (Player v : viewers) if (v.isOnline() && v.getWorld().equals(world)) v.sendBlockChange(b.getLocation(), b.getBlockData());
                world.spawnParticle(Particle.SNOWFLAKE, b.getLocation().add(0.5, 1.1, 0.5), 1, 0.3, 0.1, 0.3, 0.01);
            }
        }, melt);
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
        plugin.lunge.grant(p);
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

    LivingEntity lookTarget(Player p, double range) {
        Location eye = p.getEyeLocation();
        RayTraceResult wall = p.getWorld().rayTraceBlocks(eye, eye.getDirection(), range, FluidCollisionMode.NEVER, true);
        double reach = wall == null ? range : wall.getHitPosition().distance(eye.toVector());
        RayTraceResult hit = p.getWorld().rayTraceEntities(eye, eye.getDirection(), reach, 0.5,
                e -> e != p && e instanceof LivingEntity && !(e instanceof org.bukkit.entity.ArmorStand)
                        && !(e instanceof Player o && o.getGameMode() == GameMode.SPECTATOR));
        return hit == null ? null : (LivingEntity) hit.getHitEntity();
    }

    static boolean sameTeam(Player p, LivingEntity t) {
        var board = Bukkit.getScoreboardManager().getMainScoreboard();
        var mine = board.getEntryTeam(p.getName());
        var theirs = board.getEntryTeam(t instanceof Player tp ? tp.getName() : t.getUniqueId().toString());
        return mine != null && mine.equals(theirs);
    }
}
