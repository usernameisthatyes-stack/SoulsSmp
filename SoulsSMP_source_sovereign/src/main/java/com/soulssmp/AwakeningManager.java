package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The awakening: all eight Souls circle the player, one is chosen and flies in, and the player
 * drifts gently back to the ground. Ownership changes only when the chosen Soul is confirmed.
 */
final class AwakeningManager implements Listener {
    private enum Phase { RISE, ORBIT, SELECT, APPROACH, DESCEND }

    private static final class Session {
        final Player player;
        final Soul chosen;
        final Location anchor;
        final Map<Soul, ItemDisplay> gems = new EnumMap<>(Soul.class);
        final BukkitRunnable task;
        Phase phase = Phase.RISE;
        int t, phaseTick;
        double angle;

        Session(Player player, Soul chosen, Location anchor, BukkitRunnable task) {
            this.player = player; this.chosen = chosen; this.anchor = anchor; this.task = task;
        }
    }

    private final SoulsPlugin plugin;
    private final File file;
    private boolean started;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Map<UUID, Long> fallImmune = new HashMap<>();
    private final List<Soul> bag = new ArrayList<>();

    AwakeningManager(SoulsPlugin plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "state.yml");
        started = YamlConfiguration.loadConfiguration(file).getBoolean("awakening-started");
    }

    boolean started() { return started; }

    boolean isAwakening(Player p) { return sessions.containsKey(p.getUniqueId()); }

    /** /soulstart. Returns how many awakenings began. */
    int startEvent() {
        if (!started) {
            started = true;
            YamlConfiguration y = new YamlConfiguration();
            y.set("awakening-started", true);
            try {
                y.save(file);
            } catch (IOException e) {
                plugin.getLogger().severe("Could not save state.yml: " + e.getMessage());
            }
        }
        int count = 0;
        for (Player p : Bukkit.getOnlinePlayers()) if (begin(p)) count++;
        return count;
    }

    /** Draws from a shuffled set of all eight, so a group does not end up with one Soul. */
    private Soul draw() {
        if (bag.isEmpty()) {
            bag.addAll(Arrays.asList(Soul.values()));
            Collections.shuffle(bag);
        }
        return bag.remove(bag.size() - 1);
    }

    private double cfg(String path, double def) { return plugin.getConfig().getDouble("awakening." + path, def); }

    private static void scale(ItemDisplay display, float s) {
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(3);
        display.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(s, s, s), new AxisAngle4f()));
    }

    boolean begin(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (!started || d.awakened || !p.isOnline() || p.isDead() || isAwakening(p)
                || p.getGameMode() == GameMode.SPECTATOR) return false;
        // The choice is remembered but not owned yet. Leaving mid-animation cannot reroll it.
        Soul chosen = d.soul != null ? d.soul : d.pendingSoul != null ? d.pendingSoul : draw();
        if (d.soul == null) d.pendingSoul = chosen;
        if (p.isInsideVehicle()) p.leaveVehicle();
        d.floating = true;
        d.flightBefore = p.getAllowFlight();
        plugin.data.save(d);

        Location start = p.getLocation();
        double height = cfg("float-height", 3);
        double room = 0;                                 // never push the player into a ceiling
        while (room < height && start.clone().add(0, 2 + room, 0).getBlock().isPassable()) room += 0.5;
        Location anchor = start.clone().add(0, Math.min(room, height), 0);

        p.setGravity(false);
        p.setAllowFlight(true);                          // avoids the "flying is not enabled" kick
        p.setFallDistance(0);

        int total = Math.max(120, (int) (cfg("duration-seconds", 14) * 20));
        BukkitRunnable runner = new BukkitRunnable() {
            @Override public void run() { tick(p); }
        };
        Session session = new Session(p, chosen, anchor, runner);
        sessions.put(p.getUniqueId(), session);
        // Eight Souls, evenly spaced. All appear no matter which one is chosen.
        Soul[] all = Soul.values();
        for (Soul soul : all) {
            ItemDisplay gem = p.getWorld().spawn(start.clone().add(0, 1, 0), ItemDisplay.class, display -> {
                display.setItemStack(plugin.items.soul(soul, 0));
                display.setPersistent(false);               // never saved with the world
                display.setTeleportDuration(2);
                display.setBrightness(new Display.Brightness(15, 15));
                display.setGlowing(true);
                display.setGlowColorOverride(soul.main);   // any colour, no team needed
                display.setViewRange(1.5f);
            });
            scale(gem, 0.01f);
            session.gems.put(soul, gem);
        }
        session.angle = 0;
        plugin.sounds.play(p, "block.beacon.activate", 1.4f);
        sessionLength.put(p.getUniqueId(), total);
        runner.runTaskTimer(plugin, 1L, 1L);
        return true;
    }

    private final Map<UUID, Integer> sessionLength = new HashMap<>();

    private void tick(Player p) {
        Session s = sessions.get(p.getUniqueId());
        if (s == null) return;
        if (!p.isOnline() || p.isDead() || !p.getWorld().equals(s.anchor.getWorld())) { abort(p); return; }
        s.t++;
        s.phaseTick++;
        int total = sessionLength.getOrDefault(p.getUniqueId(), 280);
        // Fixed lengths for the dramatic parts; the orbit takes up whatever time is left.
        int riseLen = 30, selectLen = 30, approachLen = 50, orbitLen = Math.max(40, total - 30 - 30 - 50 - 60);
        Location center = p.getLocation();

        if (s.phase == Phase.DESCEND) {
            descend(s);
            return;
        }
        // Hold the player at the anchor, gently.
        Vector pull = s.anchor.toVector().subtract(center.toVector()).multiply(0.2);
        if (pull.length() > 0.18) pull.normalize().multiply(0.18);
        p.setVelocity(pull);
        p.setFallDistance(0);

        double radius = 2.6;
        double speed = 0.09;
        Soul chosen = s.chosen;
        switch (s.phase) {
            case RISE -> {
                double k = Math.min(1, (double) s.phaseTick / riseLen);
                radius *= k;
                for (ItemDisplay gem : s.gems.values()) scale(gem, (float) (0.9 * k));
                speed = 0.04 + 0.05 * k;
                if (s.phaseTick >= riseLen) next(s, Phase.ORBIT);
            }
            case ORBIT -> {
                if (s.phaseTick % 20 == 0) plugin.sounds.play(p, "block.amethyst_block.chime", 1.0f + 0.1f * (s.phaseTick / 20 % 6));
                if (s.phaseTick >= orbitLen) {
                    plugin.sounds.play(p, "block.beacon.power_select", 1.2f);
                    next(s, Phase.SELECT);
                }
            }
            case SELECT -> {
                double k = (double) s.phaseTick / selectLen;
                speed = 0.09 * (1 - 0.6 * k);
                scale(s.gems.get(chosen), (float) (0.9 + 0.4 * k));
                int i = 0;
                for (Iterator<Map.Entry<Soul, ItemDisplay>> it = s.gems.entrySet().iterator(); it.hasNext(); i++) {
                    var entry = it.next();
                    if (entry.getKey() == chosen) continue;
                    // The others vanish one after another.
                    int vanishAt = 4 + i * 2;
                    if (s.phaseTick < vanishAt) continue;
                    ItemDisplay gem = entry.getValue();
                    plugin.particles.soulPoof(gem.getLocation(), entry.getKey());
                    gem.remove();
                    it.remove();
                    plugin.sounds.play(p, "block.amethyst_block.break", 1.4f);
                }
                if (s.phaseTick >= selectLen) next(s, Phase.APPROACH);
            }
            case APPROACH -> {
                double k = Math.min(1, (double) s.phaseTick / approachLen);
                radius = 2.6 * (1 - k * k) + 0.25;
                speed = 0.05 + 0.2 * k;
                if (s.phaseTick % 10 == 0) plugin.sounds.play(p, "block.amethyst_block.chime", 1.2f + (float) k);
                if (s.phaseTick >= approachLen) {
                    confirm(s);
                    return;
                }
            }
            default -> { }
        }
        s.angle += speed;
        int index = 0;
        for (var entry : s.gems.entrySet()) {
            Soul soul = entry.getKey();
            double offset = soul.ordinal() * Math.PI * 2 / Soul.values().length;      // evenly spaced
            double a = s.angle + offset;
            Location at = center.clone().add(Math.cos(a) * radius, 1.0 + Math.sin(s.t * 0.08 + index) * 0.12, Math.sin(a) * radius);
            at.setYaw((float) Math.toDegrees(-a) + 90);
            at.setPitch(0);
            ItemDisplay gem = entry.getValue();
            gem.teleport(at);
            if (s.t % 2 == 0) plugin.particles.gemAura(at, soul, s.t, soul == chosen && s.phase.ordinal() >= Phase.SELECT.ordinal());
            index++;
        }
    }

    private void next(Session s, Phase phase) {
        s.phase = phase;
        s.phaseTick = 0;
    }

    /** The chosen Soul reaches the player: only now does ownership change. */
    private void confirm(Session s) {
        Player p = s.player;
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.soul == null) d.soul = s.chosen;           // never replaces an existing Soul
        d.pendingSoul = null;
        d.awakened = true;
        plugin.data.save(d);
        for (ItemDisplay gem : s.gems.values()) gem.remove();
        s.gems.clear();
        plugin.particles.absorb(p, d.soul);
        plugin.sounds.play(p, "block.respawn_anchor.charge", 1.5f);
        plugin.sounds.play(p, "entity.player.levelup", 1.3f);
        next(s, Phase.DESCEND);
    }

    /** Smooth, slow descent. Looks straight down every tick, so uneven ground is handled. */
    private void descend(Session s) {
        Player p = s.player;
        RayTraceResult ground = p.getWorld().rayTraceBlocks(p.getLocation(), new Vector(0, -1, 0), 80,
                FluidCollisionMode.NEVER, true);
        double distance = ground == null ? 99 : p.getLocation().getY() - ground.getHitPosition().getY();
        p.setFallDistance(0);
        if (distance <= 0.35 || s.phaseTick > 200) {
            finish(p);
            return;
        }
        double speed = Math.max(0.05, Math.min(0.2, distance * 0.07));
        p.setVelocity(new Vector(0, -speed, 0));
        if (s.phaseTick % 4 == 0) plugin.particles.absorb(p, plugin.data.get(p.getUniqueId()).soul);
    }

    private void finish(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        stop(p);
        if (!d.rewarded) {
            d.rewarded = true;          // saved before anything is handed out
            d.shards = Math.max(d.shards, Math.min(SoulChargeManager.MAX, plugin.getConfig().getInt("shards.starting-charges", 0)));
            plugin.data.save(d);
            plugin.shards.giveOrQueue(p, plugin.shards.mint(p.getUniqueId(), 3));
        }
        plugin.data.save(d);
        plugin.items.sync(p);
        plugin.passives.refresh(p);
        // Exactly one second of blindness, three seconds of glowing in the Soul's colour.
        p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20, 0, false, false, false));
        plugin.glow.glow(p, d.soul.glow, 60);
        Msg.send(p, Msg.Kind.SHARD, "SOUL AWAKENED", "Your Soul has bonded with you: " + d.soul.mini());
        plugin.charges.showBar(p);
    }

    /** Ends the animation and restores movement. Safe to call when nothing is running. */
    private void stop(Player p) {
        Session s = sessions.remove(p.getUniqueId());
        sessionLength.remove(p.getUniqueId());
        if (s != null) {
            s.task.cancel();
            s.gems.values().forEach(ItemDisplay::remove);
        }
        restore(p);
    }

    /** Also used on join, in case the server stopped during an animation. */
    void restore(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (!d.floating) return;
        d.floating = false;
        p.setGravity(true);
        boolean creative = p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR;
        p.setAllowFlight(creative || d.flightBefore);
        if (!p.getAllowFlight()) p.setFlying(false);
        p.setVelocity(new Vector());
        p.setFallDistance(0);
        fallImmune.put(p.getUniqueId(), System.currentTimeMillis() + 6000);
        plugin.data.save(d);
    }

    /** Disconnect or death: nothing is granted; the sequence replays with the same Soul later. */
    void abort(Player p) { if (isAwakening(p)) stop(p); }

    void forget(Player p) { fallImmune.remove(p.getUniqueId()); }

    @EventHandler
    public void died(PlayerDeathEvent e) { abort(e.getEntity()); }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void protect(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (isAwakening(p) && plugin.getConfig().getBoolean("awakening.invulnerable", true)) e.setCancelled(true);
        else if (e.getCause() == EntityDamageEvent.DamageCause.FALL
                && (isAwakening(p) || fallImmune.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis())) {
            e.setCancelled(true);
        }
    }
}
