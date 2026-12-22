package com.soulssmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Ward Focus: Echo Location. For its duration (16 s) the Ward user behaves like a Sculk Sensor:
 * every 1.5 s a heartbeat plays, a sculk vibration pulse spreads outward, and enemy players in range get a short Glowing
 * and a one-time warning. One session per player; everything is undone when it ends, the player leaves, dies or loses the Soul.
 */
final class EchoLocationManager implements Listener {
    private static final int GLOW_TICKS = 40;
    private static final Color SCULK_BLUE = Color.fromRGB(0x0E5A6B);

    private final SoulsPlugin plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();

    private static final class Session {
        BukkitTask task;
        int scans;
        int totalScans;
        /** Players detected by the previous scan (the warning only shows for newly detected players). */
        final Set<UUID> detected = new HashSet<>();
        /** Glowing applied by this session, with the time it runs out. Only these are ever removed by us. */
        final Map<UUID, Long> glowing = new HashMap<>();
    }

    EchoLocationManager(SoulsPlugin plugin) { this.plugin = plugin; }

    private double cfg(String path, double def) { return plugin.getConfig().getDouble(path, def); }

    boolean isRunning(Player p) { return sessions.containsKey(p.getUniqueId()); }

    void start(Player p) {
        if (sessions.containsKey(p.getUniqueId())) return;                 // never two tasks for one player
        int interval = Math.max(10, (int) Math.round(cfg("souls.ward.focus.interval-seconds", 1.5) * 20));
        int duration = Math.max(interval, (int) Math.round(cfg("souls.ward.focus.duration", 16) * 20));
        Session s = new Session();
        s.totalScans = Math.max(1, (int) Math.ceil(duration / (double) interval));
        sessions.put(p.getUniqueId(), s);
        Msg.send(p, Msg.Kind.INFO, "ECHO LOCATION", "You sense every enemy within <white>" + (int) cfg("souls.ward.focus.radius", 16)
                + "</white> blocks for <white>" + (int) cfg("souls.ward.focus.duration", 16) + "</white> seconds.");
        s.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline() || p.isDead() || p.getGameMode() == GameMode.SPECTATOR
                    || plugin.passives.active(p) != Soul.WARD || s.scans >= s.totalScans) {
                stop(p.getUniqueId(), true);
                return;
            }
            scan(p, s);
            s.scans++;
        }, 0L, interval);
        // The session ends exactly when its duration runs out, even if the last scan is late.
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (sessions.get(p.getUniqueId()) == s) stop(p.getUniqueId(), true); }, duration);
    }

    private void scan(Player p, Session s) {
        double radius = cfg("souls.ward.focus.radius", 16);
        Location origin = p.getLocation();
        p.getWorld().playSound(origin, Sound.ENTITY_WARDEN_HEARTBEAT, SoundCategory.PLAYERS, 1.2f, 1.0f);
        pulse(origin.clone().add(0, 0.2, 0), radius);

        Set<UUID> now = new HashSet<>();
        for (Player other : p.getWorld().getPlayers()) {
            if (other.equals(p) || other.isDead() || other.getGameMode() == GameMode.SPECTATOR
                    || plugin.friends.protects(p, other) || SoulAbilityManager.sameTeam(p, other)) continue;
            if (other.getLocation().distanceSquared(origin) > radius * radius) continue;
            now.add(other.getUniqueId());
            glow(other, s);
            if (!s.detected.contains(other.getUniqueId())) {
                other.sendActionBar(Component.text("You feel something sensing you...", NamedTextColor.DARK_PURPLE));
                other.playSound(other.getLocation(), Sound.BLOCK_SCULK_SENSOR_CLICKING, SoundCategory.PLAYERS, 0.8f, 1.0f);
                p.playSound(p.getLocation(), Sound.BLOCK_SCULK_SENSOR_CLICKING, SoundCategory.PLAYERS, 0.8f, 1.2f);
            }
        }
        s.detected.clear();
        s.detected.addAll(now);
    }

    /** Short Glowing; a longer Glowing that something else applied is never shortened or removed. */
    private void glow(Player other, Session s) {
        PotionEffect current = other.getPotionEffect(PotionEffectType.GLOWING);
        if (current != null && !s.glowing.containsKey(other.getUniqueId()) && current.getDuration() > GLOW_TICKS) return;
        other.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, GLOW_TICKS, 0, false, false, false));
        s.glowing.put(other.getUniqueId(), System.currentTimeMillis() + GLOW_TICKS * 50L);
    }

    /** A sculk-coloured ring that spreads outward from the Ward user, about 0.8 s from the centre to the full radius. */
    private void pulse(Location centre, double radius) {
        int frames = 16;
        for (int f = 1; f <= frames; f++) {
            final double r = Math.max(1, radius * f / frames);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                int points = Math.max(16, (int) (r * 7));
                for (int i = 0; i < points; i++) {
                    double a = Math.PI * 2 * i / points;
                    Location at = centre.clone().add(Math.cos(a) * r, 0, Math.sin(a) * r);
                    at.getWorld().spawnParticle(Particle.DUST, at, 1, 0, 0, 0, 0, new Particle.DustOptions(SCULK_BLUE, 1.2f));
                    if (i % 4 == 0) at.getWorld().spawnParticle(Particle.SCULK_SOUL, at, 1, 0.05, 0.1, 0.05, 0.01);
                    if (i % 9 == 0) at.getWorld().spawnParticle(Particle.SCULK_CHARGE_POP, at, 1, 0.1, 0.1, 0.1, 0);
                }
            }, f);
        }
    }

    /** Ends the session: no more scans, Glowing that we applied is removed, the user hears the sensor settle. */
    void stop(UUID id, boolean sound) {
        Session s = sessions.remove(id);
        if (s == null) return;
        if (s.task != null) s.task.cancel();
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Long> e : s.glowing.entrySet()) {
            Player t = Bukkit.getPlayer(e.getKey());
            if (t == null || e.getValue() <= now) continue;               // already ran out by itself
            PotionEffect current = t.getPotionEffect(PotionEffectType.GLOWING);
            if (current != null && current.getDuration() <= GLOW_TICKS + 2) t.removePotionEffect(PotionEffectType.GLOWING);
        }
        Player owner = Bukkit.getPlayer(id);
        if (sound && owner != null && owner.isOnline()) {
            owner.playSound(owner.getLocation(), Sound.BLOCK_SCULK_SENSOR_CLICKING_STOP, SoundCategory.PLAYERS, 1.0f, 1.0f);
        }
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        stop(e.getPlayer().getUniqueId(), false);
        // As a detected target: nothing to undo, our Glowing is short and runs out on its own.
    }

    @EventHandler
    public void death(PlayerDeathEvent e) { stop(e.getEntity().getUniqueId(), false); }

    void shutdown() { for (UUID id : new HashSet<>(sessions.keySet())) stop(id, false); }
}
