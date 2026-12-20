package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Tide's Tidal Chains: a chain of water shoots out to one enemy, wraps around them and drags them to the caster.
 * The pull is driven by the server every tick, so ordinary movement cannot beat it.
 */
final class TidalChainsManager {
    private final SoulsPlugin plugin;
    /** Entity being pulled -> its running task. A target can only be chained once at a time. */
    private final Map<UUID, BukkitRunnable> pulls = new HashMap<>();

    TidalChainsManager(SoulsPlugin plugin) { this.plugin = plugin; }

    private double cfg(String path, double def) { return plugin.getConfig().getDouble(path, def); }

    boolean isPulled(LivingEntity e) { return pulls.containsKey(e.getUniqueId()); }

    /** Pull time in ticks: 2 s at 10 blocks, longer further away, shorter closer (so close targets arrive sooner). */
    int pullTicks(double distance) {
        double seconds = cfg("souls.tide.chains.pull-seconds-at-10", 2) * Math.pow(distance / 10.0, cfg("souls.tide.chains.pull-exponent", 1.25));
        return Math.max(6, (int) Math.round(seconds * 20));
    }

    /** Casts the chain at an already validated target. */
    void cast(Player caster, LivingEntity target) {
        // Replace any chain already holding this target, so effects never stack.
        BukkitRunnable old = pulls.remove(target.getUniqueId());
        if (old != null) old.cancel();

        plugin.sounds.hit(caster, caster.getLocation(), Soul.TIDE, "chains");
        double range = cfg("souls.tide.range", 15);
        double perTick = Math.max(1.5, cfg("souls.tide.chains.travel-blocks-per-tick", 4));
        double distance = caster.getEyeLocation().distance(chest(target));
        int travel = Math.max(1, (int) Math.ceil(distance / perTick));
        BukkitRunnable task = new BukkitRunnable() {
            int t;
            boolean connected;
            int total;
            @Override public void run() {
                if (!caster.isOnline() || caster.isDead() || !target.isValid() || target.isDead()
                        || !target.getWorld().equals(caster.getWorld())) { stop(); return; }
                if (!connected) {
                    t++;
                    plugin.particles.chainTravel(hand(caster), chest(target), Math.min(1.0, t / (double) travel), t);
                    if (t < travel) return;
                    // The chain has arrived: it only holds if the target is still within range.
                    if (caster.getLocation().distance(target.getLocation()) > range + 2) { stop(); return; }
                    connected = true;
                    t = 0;
                    total = pullTicks(caster.getLocation().distance(target.getLocation()));
                    int fatigue = (int) Math.round(cfg("souls.tide.chains.fatigue-seconds", 3) * 20);
                    target.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, fatigue,
                            (int) cfg("souls.tide.chains.fatigue-amplifier", 2)));
                    plugin.particles.chainConnect(target);
                    plugin.sounds.hit(caster, target.getLocation(), Soul.TIDE, "chainhit");
                    return;
                }
                t++;
                Location user = caster.getLocation().add(0, 0.9, 0);
                Location at = target.getLocation().add(0, 0.9, 0);
                Vector to = user.toVector().subtract(at.toVector());
                double dist = to.length();
                plugin.particles.chainPull(hand(caster), chest(target), target, t);
                if (t % 8 == 0) plugin.sounds.hit(caster, target.getLocation(), Soul.TIDE, "chainpull");
                if (dist <= cfg("souls.tide.chains.stop-distance", 1.0) || t > total + 4 || dist > range + 10) { stop(); return; }
                if (target instanceof Player tp && tp.getGameMode() == GameMode.SPECTATOR) { stop(); return; }
                // Straight at the caster, finishing on schedule; set every tick so walking cannot resist it.
                int remaining = Math.max(1, total - t + 1);
                double speed = Math.min(2.5, dist / remaining);
                Vector v = to.normalize().multiply(speed);
                if (target.isOnGround() && v.getY() < 0.1) v.setY(0.1);     // lifts feet off the ground so friction does not stall the pull
                target.setVelocity(v);
                target.setFallDistance(0);
            }
            private void stop() {
                cancel();
                pulls.remove(target.getUniqueId(), this);
            }
        };
        pulls.put(target.getUniqueId(), task);
        task.runTaskTimer(plugin, 1L, 1L);
    }

    void shutdown() {
        pulls.values().forEach(BukkitRunnable::cancel);
        pulls.clear();
    }

    private static Location hand(Player p) {
        return p.getEyeLocation().add(p.getEyeLocation().getDirection().multiply(0.4)).subtract(0, 0.35, 0);
    }

    private static Location chest(LivingEntity e) {
        return e.getLocation().add(0, e.getHeight() * 0.6, 0);
    }
}
