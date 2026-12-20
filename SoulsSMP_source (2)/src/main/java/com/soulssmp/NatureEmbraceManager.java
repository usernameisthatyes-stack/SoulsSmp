package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Life's Nature's Embrace: Regeneration I for the user and nearby friends for 8 seconds.
 * The cooldown is decided by how it ends: 60 s when it runs out, 80 s when the Life user is hit first
 * (the regeneration of everyone is then cut to 3 s). Cooldowns are only set once, when the outcome is known.
 */
final class NatureEmbraceManager implements Listener {
    private final SoulsPlugin plugin;

    private static final class Session {
        final UUID owner;
        final long end;
        final Set<UUID> affected = new HashSet<>();
        BukkitRunnable task;
        Session(UUID owner, long end) { this.owner = owner; this.end = end; }
    }

    private final Map<UUID, Session> sessions = new HashMap<>();

    NatureEmbraceManager(SoulsPlugin plugin) { this.plugin = plugin; }

    private double cfg(String path, double def) { return plugin.getConfig().getDouble(path, def); }

    boolean isActive(Player p) { return sessions.containsKey(p.getUniqueId()); }

    /** Called by the ability manager. The normal cooldown is NOT started here. */
    void start(Player p, PlayerData d) {
        if (sessions.containsKey(p.getUniqueId())) return;
        double radius = cfg("souls.life.embrace.radius", 8);
        int ticks = (int) Math.round(cfg("souls.life.embrace.duration", 8) * 20);
        Session s = new Session(p.getUniqueId(), System.currentTimeMillis() + ticks * 50L);
        sessions.put(p.getUniqueId(), s);

        // Blocks the ability while it runs; replaced by the real 60 s / 80 s cooldown once the outcome is known.
        d.cooldowns.put(Soul.LIFE, s.end + 1000);
        plugin.data.save(d);

        apply(p, ticks);
        s.affected.add(p.getUniqueId());
        for (Player other : p.getWorld().getPlayers()) {
            if (other.equals(p) || other.isDead() || other.getGameMode() == org.bukkit.GameMode.SPECTATOR) continue;
            if (other.getLocation().distanceSquared(p.getLocation()) > radius * radius) continue;
            if (!plugin.friends.protects(p, other)) continue;                    // friends only, never enemies
            apply(other, ticks);
            s.affected.add(other.getUniqueId());
            plugin.particles.natureRestoration(other);
        }
        plugin.particles.embraceRing(p, radius);
        plugin.sounds.hit(p, p.getLocation(), Soul.LIFE, "embrace");

        s.task = new BukkitRunnable() {
            int t;
            @Override public void run() {
                t += 20;
                if (!p.isOnline() || p.isDead()) { finish(p.getUniqueId(), false); return; }
                if (t >= ticks) { finish(p.getUniqueId(), false); return; }
                plugin.particles.embracePulse(p, radius);
            }
        };
        s.task.runTaskTimer(plugin, 20L, 20L);
    }

    private static void apply(Player p, int ticks) {
        p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, ticks, 0));
    }

    /** First hit on the Life user while the ability runs: everyone's regeneration is cut to 3 s and the 80 s cooldown starts. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void hit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Session s = sessions.get(victim.getUniqueId());
        if (s == null || e.getFinalDamage() <= 0) return;
        Entity damager = e.getDamager();
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Entity shooter) damager = shooter;
        if (damager.equals(victim)) return;                    // hurting yourself does not count
        finish(victim.getUniqueId(), true);
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) { finish(e.getPlayer().getUniqueId(), false); }

    @EventHandler
    public void death(PlayerDeathEvent e) { finish(e.getEntity().getUniqueId(), false); }

    /**
     * Ends the session exactly once (the session is removed first, so a second hit or the timer cannot run it again)
     * and sets the one cooldown that matches the outcome.
     */
    private void finish(UUID owner, boolean interrupted) {
        Session s = sessions.remove(owner);
        if (s == null) return;
        if (s.task != null) s.task.cancel();
        PlayerData d = plugin.data.get(owner);
        double seconds = interrupted ? cfg("souls.life.embrace.cooldown-interrupted", 80) : cfg("souls.life.embrace.cooldown-success", 60);
        d.cooldowns.put(Soul.LIFE, System.currentTimeMillis() + plugin.cooldowns.scaledMillis(d, seconds));
        plugin.data.save(d);
        if (!interrupted) return;

        int cut = (int) Math.round(cfg("souls.life.embrace.interrupted-seconds", 3) * 20);
        int left = (int) Math.max(0, (s.end - System.currentTimeMillis()) / 50);
        for (UUID id : s.affected) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            PotionEffect regen = p.getPotionEffect(PotionEffectType.REGENERATION);
            // Only touch the regeneration this ability gave: level I, and no longer than what was left of it.
            if (regen == null || regen.getAmplifier() != 0 || regen.getDuration() <= cut || regen.getDuration() > left + 10) continue;
            p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, cut, 0));
        }
        Player ownerPlayer = Bukkit.getPlayer(owner);
        if (ownerPlayer != null) Msg.bar(ownerPlayer, Msg.Kind.WARN, "NATURE'S EMBRACE", "You were hit. Regeneration fades in <white>" + (cut / 20) + "s</white>.");
    }

    /** Server stop: finishes every running session so no cooldown is lost. */
    void shutdown() {
        for (UUID id : new HashSet<>(sessions.keySet())) finish(id, false);
    }
}
