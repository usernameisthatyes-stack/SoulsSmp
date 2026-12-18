package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * A real freeze, kept on the server. Players cannot walk, jump, turn or teleport away, but can
 * still attack and eat. The end time is stored with the player, so logging out does not help.
 */
final class FreezeManager implements Listener {
    private static final String KEY = "frozen";
    private final SoulsPlugin plugin;
    private final NamespacedKey key;
    private final Map<UUID, Location> locks = new HashMap<>();        // where a frozen player stands
    private final Map<UUID, Long> frozenMobs = new HashMap<>();

    FreezeManager(SoulsPlugin plugin) {
        this.plugin = plugin;
        key = new NamespacedKey(plugin, KEY);
    }

    boolean isFrozen(Player p) {
        return plugin.data.get(p.getUniqueId()).frozenUntil > System.currentTimeMillis();
    }

    /** Extends the freeze but never stacks: simultaneous attempts keep the longest end time. */
    void freeze(LivingEntity target, long millis) {
        long until = System.currentTimeMillis() + millis;
        if (target instanceof Player p) {
            if (plugin.passives.active(p) == Soul.FROST) return;      // Absolute Zero
            PlayerData d = plugin.data.get(p.getUniqueId());
            if (d.frozenUntil >= until) return;
            d.frozenUntil = until;
            plugin.data.save(d);
            engage(p);
        } else if (target instanceof Mob mob) {
            Long current = frozenMobs.get(mob.getUniqueId());
            if (current != null && current >= until) return;
            mob.setAware(false);
            frozenMobs.put(mob.getUniqueId(), until);
        }
        plugin.particles.targetHit(target, Soul.FROST);
        plugin.sounds.hit(null, target.getLocation(), Soul.FROST, "freeze");
    }

    private void engage(Player p) {
        locks.putIfAbsent(p.getUniqueId(), p.getLocation().clone());
        modifier(p, Attribute.MOVEMENT_SPEED, true);
        modifier(p, Attribute.JUMP_STRENGTH, true);
        p.setSprinting(false);
        p.setFreezeTicks(p.getMaxFreezeTicks() - 1);     // frost overlay, one tick short of damage
        p.lockFreezeTicks(true);
    }

    private void modifier(Player p, Attribute attribute, boolean on) {
        AttributeInstance inst = p.getAttribute(attribute);
        if (inst == null) return;
        AttributeModifier existing = null;
        for (AttributeModifier m : inst.getModifiers()) if (m.getKey().equals(key)) existing = m;
        if (on && existing == null) {
            inst.addTransientModifier(new AttributeModifier(key, -1.0, AttributeModifier.Operation.ADD_SCALAR, EquipmentSlotGroup.ANY));
        } else if (!on && existing != null) {
            inst.removeModifier(existing);
        }
    }

    private void release(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        d.frozenUntil = 0;
        plugin.data.save(d);
        locks.remove(p.getUniqueId());
        modifier(p, Attribute.MOVEMENT_SPEED, false);
        modifier(p, Attribute.JUMP_STRENGTH, false);
        if (plugin.passives.active(p) != Soul.FROST) {
            p.lockFreezeTicks(false);
            p.setFreezeTicks(0);
        }
    }

    /** Called every 5 ticks per player: ends the freeze on time and re-applies it after a relog. */
    void tick(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.frozenUntil == 0 && !locks.containsKey(p.getUniqueId())) return;
        if (d.frozenUntil <= System.currentTimeMillis()) { release(p); return; }
        if (!locks.containsKey(p.getUniqueId())) engage(p);
    }

    void tickMobs() {
        long now = System.currentTimeMillis();
        for (Iterator<Map.Entry<UUID, Long>> it = frozenMobs.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            var entity = Bukkit.getEntity(entry.getKey());
            if (entity == null) { it.remove(); continue; }
            if (entry.getValue() <= now || entity.isDead()) {
                if (entity instanceof Mob mob) mob.setAware(true);
                it.remove();
            }
        }
    }

    void clear(Player p) {
        if (locks.containsKey(p.getUniqueId())) {
            locks.remove(p.getUniqueId());
            modifier(p, Attribute.MOVEMENT_SPEED, false);
            modifier(p, Attribute.JUMP_STRENGTH, false);
        }
    }

    void releaseAll() {
        for (UUID id : frozenMobs.keySet()) if (Bukkit.getEntity(id) instanceof Mob mob) mob.setAware(true);
        frozenMobs.clear();
        for (Player p : Bukkit.getOnlinePlayers()) clear(p);
    }

    // ---------------------------------------------------------------- restrictions

    /** Locks position and camera. Gravity still works, so a frozen player in the air falls. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void move(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        Location lock = locks.get(p.getUniqueId());
        if (lock == null || !isFrozen(p)) return;
        Location from = e.getFrom(), to = e.getTo();
        boolean turned = to.getYaw() != lock.getYaw() || to.getPitch() != lock.getPitch();
        boolean moved = to.getX() != from.getX() || to.getZ() != from.getZ() || to.getY() > from.getY();
        if (!turned && !moved) return;
        Location fixed = from.clone();
        fixed.setYaw(lock.getYaw());
        fixed.setPitch(lock.getPitch());
        if (to.getY() < from.getY()) fixed.setY(to.getY());      // falling is allowed
        e.setTo(fixed);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void teleport(PlayerTeleportEvent e) {
        var cause = e.getCause();
        if (isFrozen(e.getPlayer()) && (cause == PlayerTeleportEvent.TeleportCause.ENDER_PEARL
                || cause == PlayerTeleportEvent.TeleportCause.CHORUS_FRUIT)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void pearl(ProjectileLaunchEvent e) {
        if (e.getEntity() instanceof EnderPearl pearl && pearl.getShooter() instanceof Player p && isFrozen(p)) e.setCancelled(true);
    }

    /** Food and golden apples are fine. Chorus fruit, potions and milk are not. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void consume(PlayerItemConsumeEvent e) {
        if (!isFrozen(e.getPlayer())) return;
        Material type = e.getItem().getType();
        if (type == Material.CHORUS_FRUIT || !type.isEdible()) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void glide(EntityToggleGlideEvent e) {
        if (e.getEntity() instanceof Player p && e.isGliding() && isFrozen(p)) e.setCancelled(true);
    }

    /** Wind charges, tridents and rockets are movement tools. Attacking with weapons is untouched. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void movementItems(PlayerInteractEvent e) {
        if (!isFrozen(e.getPlayer())) return;
        ItemStack item = e.getItem();
        if (item == null) return;
        Material m = item.getType();
        if (m == Material.WIND_CHARGE || m == Material.TRIDENT || m == Material.FIREWORK_ROCKET
                || m == Material.ENDER_PEARL || m == Material.CHORUS_FRUIT) {
            e.setUseItemInHand(Event.Result.DENY);
        }
    }
}
