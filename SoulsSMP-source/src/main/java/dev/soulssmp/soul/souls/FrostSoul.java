package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.power.BootsEnchant;
import dev.soulssmp.power.Effects;
import dev.soulssmp.power.Powers;
import dev.soulssmp.soul.Soul;
import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

public final class FrostSoul extends Soul {
    private static final double HASTE = 0.3;
    private static final double CHILL_CHANCE = 0.15;
    private static final int CHILL_SECONDS = 3;
    private static final int FREEZE_SECONDS = 3;
    private static final double FREEZE_RADIUS = 6;

    private final BootsEnchant frostWalker;
    /** How far a frozen player may drift before being put back. */
    private static final double DRIFT = 0.75;

    /** When the freeze ends, and where and which way the player is held. */
    private record Hold(int until, double x, double z, float yaw, float pitch) {
        Hold at(Location l) { return new Hold(until, l.getX(), l.getZ(), l.getYaw(), l.getPitch()); }
    }

    private final Map<UUID, Hold> frozen = new HashMap<>();

    public FrostSoul(Powers powers) {
        super(SoulType.FROST, powers);
        frostWalker = powers == null ? null : new BootsEnchant(powers, Enchantment.FROST_WALKER, 1);
        passive("Frost Walker", "Your boots gain Frost Walker I while worn.",
                "Their other enchantments are kept");
        passive("Frozen Resilience", "Cooldowns recharge " + Math.round(HASTE * 100)
                + "% faster in snow biomes. Immune to Powdered Snow freezing.",
                p -> {
                    if (p.getLocation().getBlock().getTemperature() <= 0.15) {
                        powers.store.advanceCooldowns(p.getUniqueId(), Math.round(50 * HASTE));
                    }
                    if (!frozen.containsKey(p.getUniqueId()) && p.getFreezeTicks() > 0) p.setFreezeTicks(0);
                }, p -> {});
        passive("Chilling Touch", Math.round(CHILL_CHANCE * 100) + "% chance on a player hit to apply Slowness III for "
                + CHILL_SECONDS + " seconds.");
        ability("frost.zero", "Absolute Zero", 115, "Freeze enemy players within " + (int) FREEZE_RADIUS
                + " blocks for " + FREEZE_SECONDS + " seconds.", this::cast,
                "They cannot move or turn, and their soul is disabled",
                "No Ender Pearls or Chorus Fruit. Normal food works",
                "They can still be attacked", "Never affects allies");
    }

    @Override public List<Listener> listeners() { return List.of(this, frostWalker); }

    private boolean cast(Player p) {
        List<Player> targets = p.getWorld().getPlayers().stream()
                .filter(t -> powers.enemy(p, t) && t.getLocation().distance(p.getLocation()) <= FREEZE_RADIUS)
                .toList();
        if (targets.isEmpty()) return false;
        for (Player t : targets) {
            Location at = t.getLocation();
            frozen.put(t.getUniqueId(), new Hold(Bukkit.getCurrentTick() + FREEZE_SECONDS * 20,
                    at.getX(), at.getZ(), at.getYaw(), at.getPitch()));
            root(t);
            t.setVelocity(new Vector(0, Math.min(t.getVelocity().getY(), 0), 0));
            powers.silence(t, FREEZE_SECONDS * 20);
        }
        for (int i = 0; i < 48; i++) {
            double a = Math.PI * 2 * i / 48;
            Location at = p.getLocation().add(Math.cos(a) * FREEZE_RADIUS, 0.3, Math.sin(a) * FREEZE_RADIUS);
            p.getWorld().spawnParticle(Particle.SNOWFLAKE, at, 6, 0.1, 0.5, 0.1, 0.01);
        }
        Powers.sound(p.getLocation(), Sound.ENTITY_PLAYER_HURT_FREEZE, 0.6f);
        Powers.sound(p.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.5f);
        return true;
    }

    @Override public void tick() {
        frostWalker.tick(this::has);
        for (UUID id : frozen.keySet().toArray(UUID[]::new)) {
            Player p = Bukkit.getPlayer(id);
            Hold hold = frozen.get(id);
            if (p == null || Bukkit.getCurrentTick() >= hold.until()) {
                thaw(id);
                continue;
            }
            // Full freeze ticks draw the powdered snow overlay without any powdered snow.
            Location now = p.getLocation();
            if (now.getYaw() != hold.yaw() || now.getPitch() != hold.pitch()) {
                p.setRotation(hold.yaw(), hold.pitch());
            }
            p.lockFreezeTicks(true);
            p.setFreezeTicks(p.getMaxFreezeTicks());
            p.getWorld().spawnParticle(Particle.SNOWFLAKE, p.getLocation().add(0, 1, 0), 3, 0.3, 0.6, 0.3, 0.01);
        }
    }

    private void thaw(UUID id) {
        if (frozen.remove(id) == null) return;
        Player p = Bukkit.getPlayer(id);
        if (p == null) return;
        release(p);
        p.lockFreezeTicks(false);
        p.setFreezeTicks(0);
        powers.unsilence(p);
    }

    /**
     * Stops the player moving without teleporting them on every movement packet,
     * which got in the way of hitting them. Knockback is blocked too.
     */
    private void root(Player p) {
        var multiply = AttributeModifier.Operation.MULTIPLY_SCALAR_1;
        powers.modifier(p, Attribute.MOVEMENT_SPEED, "frozen_speed", -1, multiply);
        powers.modifier(p, Attribute.JUMP_STRENGTH, "frozen_jump", -1, multiply);
        powers.modifier(p, Attribute.KNOCKBACK_RESISTANCE, "frozen_knockback", 1,
                AttributeModifier.Operation.ADD_NUMBER);
    }

    private void release(Player p) {
        powers.clearModifier(p, Attribute.MOVEMENT_SPEED, "frozen_speed");
        powers.clearModifier(p, Attribute.JUMP_STRENGTH, "frozen_jump");
        powers.clearModifier(p, Attribute.KNOCKBACK_RESISTANCE, "frozen_knockback");
    }

    private boolean isFrozen(Player p) { return frozen.containsKey(p.getUniqueId()); }

    @Override public void cleanup(Player p) {
        thaw(p.getUniqueId());
        frostWalker.cleanup(p);
    }

    @Override public void shutdown() {
        List.copyOf(frozen.keySet()).forEach(this::thaw);
        Bukkit.getOnlinePlayers().forEach(frostWalker::cleanup);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) { thaw(e.getPlayer().getUniqueId()); }

    /** Only a real drift (swimming, flying, leftover momentum) is corrected. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Hold hold = frozen.get(e.getPlayer().getUniqueId());
        if (hold == null || e instanceof PlayerTeleportEvent) return;
        Location to = e.getTo();
        boolean rose = to.getY() > e.getFrom().getY() + 0.1;
        if (!rose && Math.hypot(to.getX() - hold.x(), to.getZ() - hold.z()) <= DRIFT) return;
        // Falling is still allowed, so nobody hangs in mid-air.
        e.setTo(new Location(to.getWorld(), hold.x(), Math.min(to.getY(), e.getFrom().getY()), hold.z(),
                hold.yaw(), hold.pitch()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        Hold hold = frozen.get(id);
        if (hold == null) return;
        var cause = e.getCause();
        if (cause == PlayerTeleportEvent.TeleportCause.ENDER_PEARL
                || cause == PlayerTeleportEvent.TeleportCause.CONSUMABLE_EFFECT) {
            e.setCancelled(true);
        } else if (cause != PlayerTeleportEvent.TeleportCause.UNKNOWN) {
            // A command or another plugin moved them: hold them at the new place.
            frozen.put(id, hold.at(e.getTo()));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onThrow(PlayerLaunchProjectileEvent e) {
        if (isFrozen(e.getPlayer()) && e.getProjectile() instanceof EnderPearl) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent e) {
        if (isFrozen(e.getPlayer()) && e.getItem().getType() == Material.CHORUS_FRUIT) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFreezeDamage(EntityDamageEvent e) {
        if (e.getCause() == EntityDamageEvent.DamageCause.FREEZE && e.getEntity() instanceof Player p
                && (isFrozen(p) || has(p))) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Player p = powers.meleeAttacker(e);
        if (p == null || !has(p) || !(e.getEntity() instanceof Player t) || powers.ally(p, t)) return;
        if (ThreadLocalRandom.current().nextDouble() < CHILL_CHANCE) {
            Effects.give(t, PotionEffectType.SLOWNESS, 3, CHILL_SECONDS * 20);
        }
    }
}
