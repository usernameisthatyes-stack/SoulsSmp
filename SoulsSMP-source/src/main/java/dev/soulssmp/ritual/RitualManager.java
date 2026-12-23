package dev.soulssmp.ritual;

import dev.soulssmp.core.PlayerStore;
import dev.soulssmp.core.RitualMath;
import dev.soulssmp.core.SoulType;
import dev.soulssmp.item.InventoryKeeper;
import dev.soulssmp.item.SoulItems;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Runs the soul-selection animation. */
public final class RitualManager {
    public static final String TAG = "soulssmp_ritual";
    private static final double RADIUS = 2.0;
    private static final double ORBIT_Y = 1.3;
    private static final float ORB_SCALE = 0.6f;

    private static final class Session {
        SoulType soul;
        Location origin;
        double height;
        int tick;
        final List<ItemDisplay> orbs = new ArrayList<>();
    }

    private final Plugin plugin;
    private final PlayerStore store;
    private final SoulItems items;
    private final InventoryKeeper keeper;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final SecureRandom random = new SecureRandom();

    public RitualManager(Plugin plugin, PlayerStore store, SoulItems items, InventoryKeeper keeper) {
        this.plugin = plugin;
        this.store = store;
        this.items = items;
        this.keeper = keeper;
    }

    public boolean active(Player player) { return sessions.containsKey(player.getUniqueId()); }

    public boolean needsRitual(Player player) {
        return store.started() && !store.revealed(player.getUniqueId());
    }

    public void begin(Player player) {
        if (!player.isOnline() || player.isDead() || active(player) || !needsRitual(player)) return;
        UUID id = player.getUniqueId();
        // Chosen and saved before anything is shown: reconnecting cannot reroll it.
        SoulType soul = store.assign(id, SoulType.values()[random.nextInt(SoulType.values().length)]);

        player.closeInventory();
        player.leaveVehicle();
        if (player.isSleeping()) player.wakeup(true);
        if (player.isGliding()) player.setGliding(false);

        Session s = new Session();
        s.soul = soul;
        s.origin = player.getLocation().clone();
        s.origin.setPitch(10f);
        s.height = clearance(s.origin);
        store.saveState(id, new PlayerStore.Saved(s.origin.getWorld().getName(), s.origin.getX(),
                s.origin.getY(), s.origin.getZ(), s.origin.getYaw(), s.origin.getPitch(),
                player.getAllowFlight(), player.isFlying(), player.hasGravity(), player.isInvulnerable()));
        player.setAllowFlight(true);
        player.setFlying(true);
        player.setGravity(false);
        player.setInvulnerable(true);
        sessions.put(id, s);
    }

    /** How far up (at most 5 blocks) the player can float without entering a block. */
    private static double clearance(Location from) {
        int clear = 0;
        for (int dy = 1; dy <= 5; dy++) {
            if (!from.clone().add(0, dy + 1.0, 0).getBlock().isPassable()) break;
            clear = dy;
        }
        return clear;
    }

    public void tick() {
        for (UUID id : List.copyOf(sessions.keySet())) {
            Player player = Bukkit.getPlayer(id);
            Session s = sessions.get(id);
            if (player == null || player.isDead()) abort(id, player);
            else step(player, s);
        }
    }

    private void step(Player player, Session s) {
        int t = s.tick++;
        SoulType[] souls = SoulType.values();
        Location at = s.origin.clone().add(0, RitualMath.height(t, s.height), 0);
        move(player, at);

        if (t >= RitualMath.RISE_END && t < RitualMath.SPIN_START
                && (t - RitualMath.RISE_END) % RitualMath.APPEAR_EVERY == 0) {
            int i = (t - RitualMath.RISE_END) / RitualMath.APPEAR_EVERY;
            s.orbs.add(spawnOrb(orbit(s, at, t, i), souls[i]));
            player.playSound(at, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.6f + i * 0.1f);
        }

        if (t < RitualMath.SPIN_END) {
            for (int i = 0; i < s.orbs.size(); i++) s.orbs.get(i).teleport(orbit(s, at, t, i));
            if (t > RitualMath.SPIN_START && t % 6 == 0) player.playSound(at, Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, 1.5f);
        } else if (t <= RitualMath.MERGE_END) {
            ItemDisplay chosen = s.orbs.get(s.soul.ordinal());
            double p = RitualMath.ease((t - RitualMath.SPIN_END) / (double) (RitualMath.MERGE_END - RitualMath.SPIN_END));
            Location front = orbit(s, at, RitualMath.SPIN_END, s.soul.ordinal());
            Vector toTorso = at.clone().add(0, 1.0, 0).toVector().subtract(front.toVector());
            chosen.teleport(front.clone().add(toTorso.multiply(p)));
            for (int i = 0; i < s.orbs.size(); i++) {
                if (i == s.soul.ordinal()) continue;
                float scale = ORB_SCALE * (float) Math.max(0, 1 - (t - RitualMath.SPIN_END) / 15.0);
                scale(s.orbs.get(i), scale);
            }
            if (t == RitualMath.MERGE_END) {
                removeOrbs(s);
                at.getWorld().spawnParticle(Particle.END_ROD, at.clone().add(0, 1, 0), 30, 0.3, 0.5, 0.3, 0.05);
                player.playSound(at, Sound.ITEM_TOTEM_USE, 0.7f, 1.2f);
            }
        }

        if (t == RitualMath.DESCEND_END) reveal(player, s.soul);
        if (t >= RitualMath.END) finish(player);
    }

    private void move(Player player, Location to) {
        player.teleport(to, TeleportCause.PLUGIN);
        player.setVelocity(new Vector());
        player.setFallDistance(0);
    }

    private Location orbit(Session s, Location at, int tick, int index) {
        double a = RitualMath.angle(tick, index, s.soul.ordinal(), SoulType.values().length,
                Math.toRadians(s.origin.getYaw()));
        Location l = at.clone().add(-Math.sin(a) * RADIUS, ORBIT_Y, Math.cos(a) * RADIUS);
        l.setYaw(0);
        l.setPitch(0);
        return l;
    }

    private ItemDisplay spawnOrb(Location at, SoulType soul) {
        return at.getWorld().spawn(at, ItemDisplay.class, orb -> {
            orb.setItemStack(items.create(soul, null));
            orb.setBillboard(Display.Billboard.CENTER);
            orb.setPersistent(false);
            orb.addScoreboardTag(TAG);
            orb.setTeleportDuration(2);
            orb.setBrightness(new Display.Brightness(15, 15));
            scale(orb, ORB_SCALE);
        });
    }

    private static void scale(ItemDisplay orb, float scale) {
        orb.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                new Vector3f(scale, scale, scale), new Quaternionf()));
    }

    private void reveal(Player player, SoulType soul) {
        player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, RitualMath.BLIND_TICKS, 255,
                false, false, false));
        Component name = Component.text(soul.displayName().toUpperCase(java.util.Locale.ROOT),
                TextColor.color(soul.rgb()), TextDecoration.BOLD);
        player.showTitle(Title.title(name, Component.empty(),
                Title.Times.times(Duration.ZERO, Duration.ofSeconds(2), Duration.ZERO)));
    }

    private void finish(Player player) {
        Session s = sessions.remove(player.getUniqueId());
        removeOrbs(s);
        player.clearTitle();
        restore(player);
        store.setRevealed(player.getUniqueId());
        keeper.reconcile(player);
    }

    /** Stops an unfinished ritual. It replays, with the same soul, the next time it can. */
    public void abort(UUID id, Player player) {
        Session s = sessions.remove(id);
        if (s == null) return;
        removeOrbs(s);
        if (player != null) {
            player.clearTitle();
            player.removePotionEffect(PotionEffectType.BLINDNESS);
            restore(player);
        }
    }

    /** Puts a player back as they were before the ritual. Safe to call when there is nothing saved. */
    public void restore(Player player) {
        PlayerStore.Saved saved = store.state(player.getUniqueId());
        if (saved == null) return;
        World world = Bukkit.getWorld(saved.world());
        if (world != null && !player.isDead()) {
            player.teleport(new Location(world, saved.x(), saved.y(), saved.z(), saved.yaw(), saved.pitch()),
                    TeleportCause.PLUGIN);
        }
        player.setGravity(saved.gravity());
        player.setInvulnerable(saved.invulnerable());
        player.setAllowFlight(saved.allowFlight());
        player.setFlying(saved.allowFlight() && saved.flying());
        player.setFallDistance(0);
        store.clearState(player.getUniqueId());
    }

    private static void removeOrbs(Session s) {
        s.orbs.forEach(ItemDisplay::remove);
        s.orbs.clear();
    }

    public void shutdown() {
        for (UUID id : List.copyOf(sessions.keySet())) abort(id, Bukkit.getPlayer(id));
    }
}
