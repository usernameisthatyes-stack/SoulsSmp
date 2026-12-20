package com.soulssmp;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The Manipulation Soul: Shapeshift, Marionette, False Identity, Mind Exchange and the False Reality passive.
 * Unnatural Immunity (Poison/Nausea) lives in SoulPassiveManager next to the other passives.
 */
final class ManipulationManager implements Listener {
    static final String[] KEYS = {"shapeshift", "marionette", "false-identity", "mind-exchange"};
    static final String[] NAMES = {"Shapeshift", "Marionette", "False Identity", "Mind Exchange"};
    private static final double[] DEFAULT_COOLDOWN = {60, 60, 90, 120};
    private static final Color BLACK = Color.fromRGB(0x0B0810), PURPLE = Color.fromRGB(0x6B2FA8);
    /** Texture of the default Steve skin (the one the False Reality passive shows). Configurable. */
    private static final String STEVE_URL = "http://textures.minecraft.net/texture/31f477eb1a7beee631c2ca64d06f8f68fa93a3386d04452ab27f43acdf1b60cb";

    private final SoulsPlugin plugin;
    final ProfileMask mask;

    private final Set<UUID> shifting = new HashSet<>();                 // guards against duplicate transformations
    private final Map<UUID, Component> originalTab = new HashMap<>();   // the TAB name to restore
    private final Map<UUID, Long> lookups = new HashMap<>();            // rate limit for /shapeshift lookups
    private final Map<UUID, Long> locked = new HashMap<>();             // Marionette: target -> end time
    private final Map<UUID, ArmorStand> decoys = new HashMap<>();       // owner -> decoy
    private final Set<UUID> decoyIds = new HashSet<>();
    private final Map<UUID, Reality> realities = new HashMap<>();       // victim -> running False Reality
    private final Map<UUID, Long> realityDelay = new HashMap<>();       // victim -> earliest next trigger
    private final Set<UUID> busy = new HashSet<>();                     // Marionette / Mind Exchange in progress per user

    private static final class Reality {
        BukkitTask health;
        BukkitTask end;
        List<UUID> subjects = new ArrayList<>();
    }

    ManipulationManager(SoulsPlugin plugin) {
        this.plugin = plugin;
        this.mask = new ProfileMask(plugin);
    }

    private double cfg(String path, double def) { return plugin.getConfig().getDouble(path, def); }
    private String key(int i, String leaf) { return "souls.manipulation." + KEYS[i] + "." + leaf; }

    double baseCooldown(int i) { return cfg(key(i, "cooldown"), DEFAULT_COOLDOWN[i]); }

    // ---------------------------------------------------------------- ability selection and use

    long left(PlayerData d, int i) {
        return Math.max(0, d.manipCooldowns.getOrDefault(KEYS[i], 0L) - System.currentTimeMillis());
    }

    private void startCooldown(PlayerData d, int i) {
        d.manipCooldowns.put(KEYS[i], System.currentTimeMillis() + plugin.cooldowns.scaledMillis(d, baseCooldown(i)));
    }

    /** Right-click with the Manipulation Soul (not shapeshifted): uses the selected ability. */
    void use(Player p, PlayerData d) {
        int i = Math.floorMod(d.manipSelected, KEYS.length);
        long left = left(d, i);
        if (left > 0) {
            Msg.bar(p, Msg.Kind.COOLDOWN, "ON COOLDOWN", Soul.MANIPULATION.mini() + " <gray>(" + NAMES[i] + ")</gray> ready in <white>"
                    + SoulInfo.clock((left + 999) / 1000.0) + "</white>");
            return;
        }
        if (busy.contains(p.getUniqueId())) return;
        switch (i) {
            case 0 -> shapeshift(p, d);
            case 1 -> marionette(p, d);
            case 2 -> falseIdentity(p, d);
            default -> mindExchange(p, d);
        }
    }

    /** Crouch + right-click: cancels Shapeshift; otherwise cycles the selected Manipulation ability. */
    void cancelOrCycle(Player p, PlayerData d) {
        if (!d.awakened || d.stage > 0 || p.isDead()) return;
        if (d.copiedSoul != null) {
            cancelShapeshift(p, d, true);
            return;
        }
        d.manipSelected = Math.floorMod(d.manipSelected + 1, KEYS.length);
        plugin.data.save(d);
        int i = d.manipSelected;
        Msg.bar(p, Msg.Kind.INFO, "ABILITY SELECTED", "<white>" + NAMES[i] + "</white> <gray>(" + SoulInfo.clock(baseCooldown(i)) + " cooldown)</gray>"
                + (i == 0 ? " <gray>- pick a player with</gray> <white>/shapeshift <name></white>" : ""));
        p.playSound(p.getLocation(), Sound.BLOCK_SCULK_SENSOR_CLICKING, SoundCategory.PLAYERS, 0.6f, 0.8f + 0.15f * i);
    }

    // ---------------------------------------------------------------- Shapeshift: choosing a player

    /** /shapeshift <name>: remembers who to become. Works for offline players (cached or looked-up profiles). */
    void select(Player p, String[] args) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.soul != Soul.MANIPULATION || !d.awakened) {
            Msg.send(p, Msg.Kind.ERROR, "SHAPESHIFT", "Only the Manipulation Soul can shapeshift.");
            return;
        }
        if (d.copiedSoul != null) {
            Msg.send(p, Msg.Kind.ERROR, "SHAPESHIFT", "You are already shapeshifted. Crouch and right-click the Soul to cancel first.");
            return;
        }
        if (args.length != 1 || !args[0].matches("[A-Za-z0-9_]{1,16}")) {
            Msg.send(p, Msg.Kind.ERROR, "USAGE", "Use <white>/shapeshift <player name></white>, then select Shapeshift and right-click the Soul.");
            return;
        }
        String typed = args[0];
        if (typed.equalsIgnoreCase(p.getName())) {
            Msg.send(p, Msg.Kind.ERROR, "SHAPESHIFT", "Pick another player.");
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lookups.getOrDefault(p.getUniqueId(), 0L) < 3000) return;
        lookups.put(p.getUniqueId(), now);
        Player online = Bukkit.getPlayerExact(typed);
        if (online != null) {
            choose(p, online.getUniqueId(), online.getName(), online.getPlayerProfile());
            return;
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(typed);
        PlayerProfile base = cached != null && cached.getName() != null
                ? Bukkit.createProfile(cached.getUniqueId(), cached.getName()) : Bukkit.createProfile(typed);
        Msg.bar(p, Msg.Kind.INFO, "SHAPESHIFT", "Looking up the skin of <white>" + Msg.esc(typed) + "</white>...");
        base.update().whenComplete((profile, error) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            if (error != null || profile == null || profile.getId() == null || profile.getName() == null) {
                Msg.send(p, Msg.Kind.ERROR, "SHAPESHIFT", "Could not find a player named <white>" + Msg.esc(typed) + "</white>.");
                return;
            }
            choose(p, profile.getId(), profile.getName(), profile);
        }));
    }

    private void choose(Player p, UUID target, String name, PlayerProfile profile) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (target.equals(p.getUniqueId())) {
            Msg.send(p, Msg.Kind.ERROR, "SHAPESHIFT", "Pick another player.");
            return;
        }
        String texture = null, signature = null;
        for (ProfileProperty prop : profile.getProperties()) {
            if (prop.getName().equals("textures")) { texture = prop.getValue(); signature = prop.getSignature(); }
        }
        d.pendingShapeId = target;
        d.pendingShapeName = name;
        d.pendingShapeTexture = texture;
        d.pendingShapeSignature = signature;
        d.manipSelected = 0;
        plugin.data.save(d);
        Msg.send(p, Msg.Kind.SUCCESS, "SHAPESHIFT", "Target set to <white>" + Msg.esc(name) + "</white>"
                + (texture == null ? " <gray>(no skin found, they will keep a default skin)</gray>" : "")
                + ". Right-click the Soul to shapeshift.");
    }

    // ---------------------------------------------------------------- Shapeshift

    private void shapeshift(Player p, PlayerData d) {
        UUID id = p.getUniqueId();
        if (d.copiedSoul != null || !shifting.add(id)) return;            // never two transformations
        try {
            if (d.pendingShapeId == null || d.pendingShapeName == null) {
                Msg.bar(p, Msg.Kind.ERROR, "SHAPESHIFT", "Pick a player first with <white>/shapeshift <name></white>.");
                return;
            }
            PlayerData td = plugin.data.get(d.pendingShapeId);
            if (td.soul == null || !td.awakened) {
                Msg.bar(p, Msg.Kind.ERROR, "SHAPESHIFT", Msg.esc(d.pendingShapeName) + " has no awakened Soul to copy.");
                return;
            }
            if (td.soul == Soul.MANIPULATION) {
                Msg.bar(p, Msg.Kind.ERROR, "SHAPESHIFT", "A Manipulation Soul cannot be copied.");
                return;
            }
            startCooldown(d, 0);
            d.copiedSoul = td.soul;                         // the active ability only; the user's own soul data is untouched
            d.shapeTarget = d.pendingShapeId;
            d.shapeName = d.pendingShapeName;
            d.shapeTexture = d.pendingShapeTexture;
            d.shapeSignature = d.pendingShapeSignature;
            d.pendingShapeId = null;
            d.pendingShapeName = d.pendingShapeTexture = d.pendingShapeSignature = null;
            d.strikeArmed = false;
            plugin.data.save(d);
            applyDisguise(p, d);
            smoke(p.getLocation().add(0, 1, 0));
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 0.8f, 0.6f);
            Msg.send(p, Msg.Kind.SUCCESS, "SHAPESHIFT", "You are now <white>" + Msg.esc(d.shapeName) + "</white> and can use "
                    + d.copiedSoul.mini() + "'s <gray>" + Msg.esc(d.copiedSoul.active) + "</gray>. Crouch and right-click the Soul to cancel."
                    + (mask.packetSupport ? "" : " <red>ProtocolLib is missing: only your TAB name changed.</red>"));
        } finally {
            shifting.remove(id);
        }
    }

    private void applyDisguise(Player p, PlayerData d) {
        UUID id = p.getUniqueId();
        originalTab.putIfAbsent(id, p.playerListName());
        p.playerListName(Component.text(d.shapeName));
        mask.disguise(id, new ProfileMask.Fake(d.shapeName, d.shapeTexture, d.shapeSignature));
        mask.refreshSubject(p, new ArrayList<>(Bukkit.getOnlinePlayers()));
    }

    /** Restores skin, nametag, TAB name, soul identity and ability access, and drops every copied state. */
    void cancelShapeshift(Player p, PlayerData d, boolean message) {
        UUID id = p.getUniqueId();
        boolean was = d.copiedSoul != null;
        d.copiedSoul = null;
        d.shapeTarget = null;
        d.shapeName = d.shapeTexture = d.shapeSignature = null;
        d.strikeArmed = false;                     // a copied Determination charge must not outlive the copy
        plugin.data.save(d);
        mask.undisguise(id);
        Component tab = originalTab.remove(id);
        p.playerListName(tab);                     // null restores the default TAB name
        plugin.lunge.clear(p);
        mask.refreshSubject(p, new ArrayList<>(Bukkit.getOnlinePlayers()));
        if (was) {
            smoke(p.getLocation().add(0, 1, 0));
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 0.8f, 1.2f);
            if (message) Msg.send(p, Msg.Kind.INFO, "SHAPESHIFT", "You returned to your own form.");
        }
    }

    /** Runs periodically: a player who no longer owns the Manipulation Soul cannot stay shapeshifted. */
    void check(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.copiedSoul != null && d.soul != Soul.MANIPULATION) cancelShapeshift(p, d, false);
    }

    void join(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.copiedSoul == null) return;
        if (d.soul != Soul.MANIPULATION) { cancelShapeshift(p, d, false); return; }
        // After a restart or relog the stored disguise is applied again (the player's real data was never changed).
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline() && d.copiedSoul != null) applyDisguise(p, d); }, 10L);
    }

    // ---------------------------------------------------------------- Marionette

    private void marionette(Player p, PlayerData d) {
        double range = cfg(key(1, "range"), 20);
        LivingEntity look = plugin.abilities.lookTarget(p, range);
        if (!(look instanceof Player t) || t.isDead() || plugin.friends.protects(p, t) || SoulAbilityManager.sameTeam(p, t)
                || !plugin.abilities.canHarm(p, t)) {
            Msg.bar(p, Msg.Kind.ERROR, "NO TARGET", "Aim at an enemy player within " + (int) range + " blocks.");
            return;
        }
        startCooldown(d, 1);
        plugin.data.save(d);
        UUID owner = p.getUniqueId();
        busy.add(owner);
        int ticks = (int) Math.round(cfg(key(1, "duration"), 4) * 20);
        locked.put(t.getUniqueId(), System.currentTimeMillis() + ticks * 50L);
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_SCULK_SENSOR_CLICKING, SoundCategory.PLAYERS, 1f, 0.6f);
        Msg.bar(t, Msg.Kind.WARN, "MARIONETTE", "Dark strings bind your legs.");
        new org.bukkit.scheduler.BukkitRunnable() {
            int t0;
            @Override public void run() {
                if (t0 >= ticks || !p.isOnline() || !t.isOnline() || p.isDead() || t.isDead() || !p.getWorld().equals(t.getWorld())
                        || p.getLocation().distanceSquared(t.getLocation()) > range * range * 4) {
                    locked.remove(t.getUniqueId());
                    busy.remove(owner);
                    cancel();
                    return;
                }
                strings(p.getLocation().add(0, 1.2, 0), t.getLocation().add(0, 1.0, 0));
                Location head = t.getLocation().add(0, 2.0, 0);
                for (int i = 0; i < 4; i++) dust(head.clone().add(0, i * 0.5, 0), i % 2 == 0 ? BLACK : PURPLE, 1.0f);
                t0 += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    /** Legs are bound, the camera is free: movement up and sideways is blocked, falling and looking are not. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void move(PlayerMoveEvent e) {
        Long until = locked.get(e.getPlayer().getUniqueId());
        if (until == null) return;
        if (until <= System.currentTimeMillis()) { locked.remove(e.getPlayer().getUniqueId()); return; }
        Location from = e.getFrom(), to = e.getTo();
        if (to == null) return;
        boolean moved = to.getX() != from.getX() || to.getZ() != from.getZ() || to.getY() > from.getY();
        if (!moved) return;
        Location fixed = from.clone();
        fixed.setYaw(to.getYaw());
        fixed.setPitch(to.getPitch());
        if (to.getY() < from.getY()) fixed.setY(to.getY());
        e.setTo(fixed);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void teleport(PlayerTeleportEvent e) {
        var cause = e.getCause();
        if (locked.containsKey(e.getPlayer().getUniqueId())
                && (cause == PlayerTeleportEvent.TeleportCause.ENDER_PEARL || cause == PlayerTeleportEvent.TeleportCause.CHORUS_FRUIT)) {
            e.setCancelled(true);
        }
    }

    private void strings(Location a, Location b) {
        Vector step = b.toVector().subtract(a.toVector());
        double len = step.length();
        if (len < 0.1) return;
        step.normalize().multiply(0.45);
        Location at = a.clone();
        for (double d = 0; d < len; d += 0.45) {
            dust(at, ((int) (d / 0.45)) % 2 == 0 ? BLACK : PURPLE, 0.9f);
            at.add(step);
        }
    }

    // ---------------------------------------------------------------- False Identity

    private void falseIdentity(Player p, PlayerData d) {
        UUID owner = p.getUniqueId();
        removeDecoy(owner, false);
        startCooldown(d, 2);
        plugin.data.save(d);
        String shown = d.copiedSoul != null && d.shapeName != null ? d.shapeName : p.getName();
        PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID(), shown.length() > 16 ? shown.substring(0, 16) : shown);
        if (d.copiedSoul != null && d.shapeTexture != null) {
            profile.setProperty(new ProfileProperty("textures", d.shapeTexture, d.shapeSignature));
        } else {
            for (ProfileProperty prop : p.getPlayerProfile().getProperties()) if (prop.getName().equals("textures")) profile.setProperty(prop);
        }
        ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
        if (skull.getItemMeta() instanceof SkullMeta meta) {
            meta.setPlayerProfile(profile);
            skull.setItemMeta(meta);
        }
        Location at = p.getLocation();
        ArmorStand stand = at.getWorld().spawn(at, ArmorStand.class, a -> {
            a.setArms(true);
            a.setBasePlate(false);
            a.setPersistent(false);                         // never survives a restart
            a.setCustomName(shown);
            a.setCustomNameVisible(true);
            a.getEquipment().setHelmet(skull);
            a.getEquipment().setChestplate(clone(p.getInventory().getChestplate()));
            a.getEquipment().setLeggings(clone(p.getInventory().getLeggings()));
            a.getEquipment().setBoots(clone(p.getInventory().getBoots()));
            a.getEquipment().setItemInMainHand(clone(p.getInventory().getItemInMainHand().getType() == Material.AIR
                    ? null : p.getInventory().getItemInMainHand()));
            a.setRotation(at.getYaw(), 0);
        });
        decoys.put(owner, stand);
        decoyIds.add(stand.getUniqueId());
        smoke(at.clone().add(0, 1, 0));
        p.getWorld().playSound(at, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, SoundCategory.PLAYERS, 1f, 0.7f);
        long ticks = Math.round(cfg(key(2, "duration"), 15) * 20);
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (decoys.get(owner) == stand) removeDecoy(owner, true); }, ticks);
        Msg.bar(p, Msg.Kind.SUCCESS, "FALSE IDENTITY", "A copy of you appears. It vanishes when hit.");
    }

    private ItemStack clone(ItemStack item) { return item == null ? null : item.clone(); }

    private void removeDecoy(UUID owner, boolean effects) {
        ArmorStand stand = decoys.remove(owner);
        if (stand == null) return;
        decoyIds.remove(stand.getUniqueId());
        if (effects && stand.isValid()) {
            smoke(stand.getLocation().add(0, 1, 0));
            stand.getWorld().playSound(stand.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, SoundCategory.PLAYERS, 0.8f, 1.4f);
        }
        stand.remove();
    }

    /** Hitting the copy (by anything) makes it disappear instead of breaking. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void decoyHit(EntityDamageEvent e) {
        if (!decoyIds.contains(e.getEntity().getUniqueId())) return;
        e.setCancelled(true);
        decoys.entrySet().stream().filter(en -> en.getValue().getUniqueId().equals(e.getEntity().getUniqueId()))
                .map(Map.Entry::getKey).findFirst().ifPresent(o -> removeDecoy(o, true));
    }

    @EventHandler(ignoreCancelled = true)
    public void decoyManipulate(PlayerArmorStandManipulateEvent e) {
        if (decoyIds.contains(e.getRightClicked().getUniqueId())) e.setCancelled(true);
    }

    // ---------------------------------------------------------------- Mind Exchange

    private void mindExchange(Player p, PlayerData d) {
        double range = cfg(key(3, "range"), 20);
        LivingEntity look = plugin.abilities.lookTarget(p, range);
        if (!(look instanceof Player t) || t.isDead() || plugin.friends.protects(p, t) || SoulAbilityManager.sameTeam(p, t)
                || !plugin.abilities.canHarm(p, t)) {
            Msg.bar(p, Msg.Kind.ERROR, "NO TARGET", "Aim at an enemy player within " + (int) range + " blocks.");
            return;
        }
        if (plugin.freeze.isFrozen(p) || plugin.freeze.isFrozen(t)) {
            Msg.bar(p, Msg.Kind.ERROR, "MIND EXCHANGE", "Nobody can swap while frozen.");
            return;
        }
        startCooldown(d, 3);
        plugin.data.save(d);
        UUID owner = p.getUniqueId();
        busy.add(owner);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_STARE, SoundCategory.PLAYERS, 0.8f, 1.5f);
        new org.bukkit.scheduler.BukkitRunnable() {
            int i;
            @Override public void run() {
                if (!p.isOnline() || !t.isOnline() || p.isDead() || t.isDead() || !p.getWorld().equals(t.getWorld())) {
                    busy.remove(owner);
                    cancel();
                    return;
                }
                distortion(p.getLocation(), i);
                distortion(t.getLocation(), i);
                if (i++ >= 8) {
                    busy.remove(owner);
                    cancel();
                    if (plugin.freeze.isFrozen(p) || plugin.freeze.isFrozen(t)
                            || p.getLocation().distanceSquared(t.getLocation()) > range * range * 4) return;
                    Location a = p.getLocation(), b = t.getLocation();
                    p.teleport(b);
                    t.teleport(a);
                    for (Location l : new Location[]{a, b}) {
                        smoke(l.clone().add(0, 1, 0));
                        l.getWorld().playSound(l, Sound.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 1f, 0.5f);
                    }
                    Msg.bar(t, Msg.Kind.WARN, "MIND EXCHANGE", "Your position was swapped.");
                }
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    private void distortion(Location at, int step) {
        double r = 1.4 - step * 0.12;
        for (int i = 0; i < 14; i++) {
            double a = Math.PI * 2 * i / 14 + step * 0.5;
            dust(at.clone().add(Math.cos(a) * r, 0.2 + step * 0.2, Math.sin(a) * r), i % 2 == 0 ? BLACK : PURPLE, 1.1f);
        }
        at.getWorld().spawnParticle(Particle.SCULK_SOUL, at.clone().add(0, 1, 0), 2, 0.3, 0.5, 0.3, 0.01);
    }

    // ---------------------------------------------------------------- False Reality (passive)

    /** Called when a Manipulation player hits a player: may start the distortion for that victim only. */
    void falseReality(Player attacker, Player victim) {
        UUID vid = victim.getUniqueId();
        if (realities.containsKey(vid) || victim.isDead()) return;
        if (plugin.friends.protects(attacker, victim) || SoulAbilityManager.sameTeam(attacker, victim)) return;
        long now = System.currentTimeMillis();
        if (realityDelay.getOrDefault(vid, 0L) > now) return;
        if (ThreadLocalRandom.current().nextDouble() >= cfg("souls.manipulation.false-reality.chance", 0.20)) return;
        int ticks = (int) Math.round(cfg("souls.manipulation.false-reality.duration", 8) * 20);
        realityDelay.put(vid, now + (long) ((cfg("souls.manipulation.false-reality.duration", 8)
                + cfg("souls.manipulation.false-reality.delay-seconds", 20)) * 1000));
        Reality r = new Reality();
        realities.put(vid, r);

        // Names and skins other players have FOR THIS VICTIM ONLY (needs ProtocolLib).
        double radius = cfg("souls.manipulation.false-reality.radius", 48);
        List<Player> nearby = new ArrayList<>();
        Map<UUID, ProfileMask.Fake> fakes = new HashMap<>();
        for (Player n : victim.getWorld().getNearbyPlayers(victim.getLocation(), radius)) {
            if (n.equals(victim)) continue;
            nearby.add(n);
            fakes.put(n.getUniqueId(), new ProfileMask.Fake(scramble(n.getName()), steveTexture(), null));
            r.subjects.add(n.getUniqueId());
        }
        if (mask.packetSupport) {
            mask.maskViewer(vid, fakes);
            mask.refreshViewer(victim, nearby);
        }
        // Health display: one heart on the victim's own client. The real health, max health, attributes and regeneration are never touched.
        r.health = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!victim.isOnline() || victim.isDead()) { endReality(vid, false); return; }
            victim.sendHealthUpdate(2.0, victim.getFoodLevel(), victim.getSaturation());
        }, 0L, 5L);
        r.end = Bukkit.getScheduler().runTaskLater(plugin, () -> endReality(vid, true), ticks);
        victim.playSound(victim.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, SoundCategory.PLAYERS, 1f, 0.7f);
    }

    /** Everything goes back to what the server really knows. */
    private void endReality(UUID vid, boolean refresh) {
        Reality r = realities.remove(vid);
        if (r == null) return;
        if (r.health != null) r.health.cancel();
        if (r.end != null) r.end.cancel();
        mask.unmaskViewer(vid);
        Player victim = Bukkit.getPlayer(vid);
        if (victim == null || !victim.isOnline()) return;
        victim.sendHealthUpdate();                       // the real health, food and saturation
        if (refresh) {
            List<Player> subjects = new ArrayList<>();
            for (UUID s : r.subjects) { Player sp = Bukkit.getPlayer(s); if (sp != null) subjects.add(sp); }
            mask.refreshViewer(victim, subjects);
        }
    }

    private String scramble(String name) {
        String alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(16, Math.max(3, name.length())); i++) sb.append(alphabet.charAt(ThreadLocalRandom.current().nextInt(alphabet.length())));
        return sb.toString();
    }

    private String steveTexture() {
        String configured = plugin.getConfig().getString("souls.manipulation.false-reality.steve-texture", "");
        if (configured != null && !configured.isBlank()) return configured;
        String json = "{\"textures\":{\"SKIN\":{\"url\":\"" + plugin.getConfig().getString("souls.manipulation.false-reality.steve-url", STEVE_URL) + "\"}}}";
        return Base64.getEncoder().encodeToString(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    // ---------------------------------------------------------------- session handling

    @EventHandler
    public void quit(PlayerQuitEvent e) { leave(e.getPlayer()); }

    @EventHandler
    public void death(PlayerDeathEvent e) {
        UUID id = e.getEntity().getUniqueId();
        locked.remove(id);
        busy.remove(id);
        removeDecoy(id, false);
        endReality(id, false);
        // Shapeshift is indefinite and survives death; it is only lost together with the Soul.
    }

    private void leave(Player p) {
        UUID id = p.getUniqueId();
        locked.remove(id);
        busy.remove(id);
        removeDecoy(id, false);
        endReality(id, false);
        mask.undisguise(id);                          // the saved state re-applies it on the next join
        mask.unmaskViewer(id);
        originalTab.remove(id);
        lookups.remove(id);
    }

    void shutdown() {
        for (UUID id : new HashSet<>(realities.keySet())) endReality(id, false);
        for (UUID id : new HashSet<>(decoys.keySet())) removeDecoy(id, false);
        locked.clear();
        busy.clear();
        mask.shutdown();
    }

    // ---------------------------------------------------------------- particles

    private void dust(Location l, Color c, float size) {
        l.getWorld().spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0, new Particle.DustOptions(c, size));
    }

    private void smoke(Location at) {
        for (int i = 0; i < 30; i++) {
            Vector v = new Vector(Math.random() - .5, Math.random() - .3, Math.random() - .5).multiply(1.1);
            dust(at.clone().add(v), i % 2 == 0 ? BLACK : PURPLE, 1.3f);
        }
        at.getWorld().spawnParticle(Particle.LARGE_SMOKE, at, 12, 0.4, 0.5, 0.4, 0.02);
    }
}
