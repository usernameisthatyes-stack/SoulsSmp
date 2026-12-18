package com.soulssmp;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSprintEvent;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

final class SoulPassiveManager implements Listener {
    private record Burn(UUID attacker, long until, boolean fireImmune) {}
    private record WaterScan(Block at, long time, boolean result) {}

    private final SoulsPlugin plugin;
    private final Map<String, Long> timers = new HashMap<>();
    private final Map<UUID, Burn> burns = new HashMap<>();
    private final Map<UUID, Long> living = new HashMap<>();
    private final Map<UUID, WaterScan> water = new HashMap<>();
    private final Set<UUID> jumped = new HashSet<>();
    private final Set<UUID> jumpHeld = new HashSet<>();
    private final Set<UUID> frostLocked = new HashSet<>();
    private final Set<UUID> landing = new HashSet<>();      // airborne after a jump or dash, for the landing sound

    SoulPassiveManager(SoulsPlugin plugin) { this.plugin = plugin; }

    private double cfg(String path, double def) { return plugin.getConfig().getDouble(path, def); }

    /** Passives work while the Soul is carried (or held, see config) and not shattered. */
    Soul active(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.soul == null || !d.awakened || d.stage > 0 || plugin.awakening.isAwakening(p)) return null;
        return plugin.items.carries(p, plugin.getConfig().getString("passives.require", "inventory")) ? d.soul : null;
    }

    /** True once per interval for this key. */
    private boolean ready(String key, long millis) {
        long now = System.currentTimeMillis();
        if (timers.getOrDefault(key, 0L) > now) return false;
        timers.put(key, now + millis);
        return true;
    }

    private void trigger(Player p, Soul s, String name, long minGap) {
        if (!ready(p.getUniqueId() + name, minGap)) return;
        plugin.particles.passive(p, s);
        plugin.sounds.passive(p, s, name);
    }

    // ---------------------------------------------------------------- effects and attributes

    /** Our effects are infinite and ambient, so we never remove beacon or potion effects. */
    void effect(Player p, PotionEffectType type, int amplifier, boolean wanted) {
        PotionEffect current = p.getPotionEffect(type);
        boolean ours = current != null && current.isInfinite() && current.isAmbient() && current.getAmplifier() == amplifier;
        if (wanted && !ours && (current == null || current.getAmplifier() <= amplifier)) {
            p.addPotionEffect(new PotionEffect(type, PotionEffect.INFINITE_DURATION, amplifier, true, false, true));
        } else if (!wanted && ours) {
            p.removePotionEffect(type);
        }
    }

    private void modifier(Player p, Attribute attribute, String name, double amount, AttributeModifier.Operation op, boolean wanted) {
        AttributeInstance inst = p.getAttribute(attribute);
        if (inst == null) return;
        NamespacedKey key = new NamespacedKey(plugin, name);
        AttributeModifier existing = null;
        for (AttributeModifier m : inst.getModifiers()) if (m.getKey().equals(key)) existing = m;
        if (wanted && existing == null) inst.addTransientModifier(new AttributeModifier(key, amount, op, EquipmentSlotGroup.ANY));
        else if (!wanted && existing != null) inst.removeModifier(existing);
    }

    void refresh(Player p) {
        apply(p, active(p));
    }

    private void apply(Player p, Soul s) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        boolean inWater = p.isInWater();
        effect(p, PotionEffectType.SPEED, 0, s == Soul.SPEED);
        effect(p, PotionEffectType.HASTE, 0, s == Soul.SPEED);
        effect(p, PotionEffectType.FIRE_RESISTANCE, 0, s == Soul.FLAME);
        effect(p, PotionEffectType.DOLPHINS_GRACE, 0, s == Soul.TIDE && inWater);
        effect(p, PotionEffectType.WATER_BREATHING, 0, s == Soul.TIDE && p.isUnderWater());
        modifier(p, Attribute.MAX_HEALTH, "vitality", 2, AttributeModifier.Operation.ADD_NUMBER, s == Soul.LIFE);
        modifier(p, Attribute.MOVEMENT_SPEED, "windrunner", cfg("souls.tuft.sprint-speed-bonus", 0.05),
                AttributeModifier.Operation.MULTIPLY_SCALAR_1, s == Soul.TUFT && p.isSprinting());
        modifier(p, Attribute.WATER_MOVEMENT_EFFICIENCY, "aquatic", cfg("souls.speed.water-efficiency", 0.03),
                AttributeModifier.Operation.ADD_NUMBER, s == Soul.SPEED);
        modifier(p, Attribute.KNOCKBACK_RESISTANCE, "steadfast", cfg("souls.ward.knockback-reduction", 0.05),
                AttributeModifier.Operation.ADD_NUMBER, s == Soul.WARD && plugin.getConfig().getBoolean("souls.ward.steadfast", true));
        modifier(p, Attribute.ATTACK_SPEED, "tidal_rhythm", cfg("souls.tide.attack-speed-bonus", 0.10),
                AttributeModifier.Operation.MULTIPLY_SCALAR_1, s == Soul.TIDE && nearWater(p));
        boolean snowy = s == Soul.FROST && snowyBiome(p);
        modifier(p, Attribute.ATTACK_DAMAGE, "frozen_guard_damage", cfg("souls.frost.biome-damage-bonus", 0.02),
                AttributeModifier.Operation.ADD_SCALAR, snowy);
        modifier(p, Attribute.ATTACK_SPEED, "frozen_guard_speed", cfg("souls.frost.biome-attack-speed", 1.0),
                AttributeModifier.Operation.ADD_NUMBER, snowy);
        if (s == Soul.FROST) {
            p.setFreezeTicks(0);
            p.lockFreezeTicks(true);
            frostLocked.add(p.getUniqueId());
        } else if (frostLocked.remove(p.getUniqueId())) {
            p.lockFreezeTicks(false);
        }
        if (s != Soul.LIFE) living.remove(p.getUniqueId());
    }

    /** Removes everything the plugin has applied (quit, disable, reroll, shatter). */
    void clear(Player p) {
        apply(p, null);
        plugin.freeze.clear(p);
        landing.remove(p.getUniqueId());
        water.remove(p.getUniqueId());
        living.remove(p.getUniqueId());
        jumped.remove(p.getUniqueId());
        jumpHeld.remove(p.getUniqueId());
        burns.values().removeIf(b -> b.attacker.equals(p.getUniqueId()));
    }

    /** Dread Presence triggers only on entering the health band, never while staying in it. */
    private void checkDread(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.soul != Soul.WARD || p.isDead()) return;
        var max = p.getAttribute(Attribute.MAX_HEALTH);
        if (max == null) return;
        double percent = p.getHealth() / max.getValue() * 100;
        boolean inside = percent >= cfg("souls.ward.dread.min-health-percent", 30) - 1e-6
                && percent <= cfg("souls.ward.dread.max-health-percent", 35) + 1e-6;
        if (inside == d.dreadInside) return;
        d.dreadInside = inside;
        long now = System.currentTimeMillis();
        if (inside && d.dreadReady <= now && active(p) == Soul.WARD) {
            d.dreadReady = now + plugin.cooldowns.scaledMillis(d, cfg("souls.ward.dread.cooldown", 120));
            // 20-25 blocks, whatever the config says.
            double radius = Math.max(20, Math.min(25, cfg("souls.ward.dread.radius", 22)));
            // Lower health means longer Darkness: max seconds at 0% health, min seconds at the top of the band.
            double top = cfg("souls.ward.dread.max-health-percent", 35);
            double low = cfg("souls.ward.dread.min-seconds", 5), high = cfg("souls.ward.dread.max-seconds", 8);
            double seconds = high - (high - low) * Math.max(0, Math.min(1, percent / top));
            int ticks = (int) Math.round(seconds * 20);
            boolean sight = plugin.getConfig().getBoolean("souls.ward.dread.require-line-of-sight", true);
            int affected = 0;
            for (Player other : p.getWorld().getPlayers()) {
                if (other.equals(p) || other.isDead() || other.getGameMode() == GameMode.SPECTATOR
                        || other.getGameMode() == GameMode.CREATIVE || !other.canSee(p)
                        || plugin.friends.protects(p, other)
                        || other.getLocation().distanceSquared(p.getLocation()) > radius * radius
                        || (sight && !other.hasLineOfSight(p))) continue;
                PotionEffect current = other.getPotionEffect(PotionEffectType.DARKNESS);
                if (current != null && current.getDuration() >= ticks) continue;   // no pointless stacking
                other.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, ticks,
                        (int) cfg("souls.ward.dread.amplifier", 255), false, true, true));
                affected++;
            }
            Msg.send(p, Msg.Kind.INFO, "DREAD PRESENCE", "Darkness spreads around you" + (affected > 0 ? " (<white>" + affected + "</white> affected)." : "."));
            plugin.particles.dread(p, radius);
            plugin.sounds.passive(p, Soul.WARD, "dread");
        }
        plugin.data.save(d);
    }

    // ---------------------------------------------------------------- periodic work

    void tick(Player p, long ticks) {
        refresh(p);
        if (onGround(p)) jumped.remove(p.getUniqueId());
        PlayerData d = plugin.data.get(p.getUniqueId());
        Soul s = active(p);
        checkDread(p);
        if (s != null) tickSurge(p, d, ticks);
        if (d.wardUntil > 0 && d.wardUntil <= System.currentTimeMillis()) {
            d.wardUntil = 0;
            plugin.data.save(d);
            plugin.particles.wardBreak(p);
        }
        if (s == null || p.getGameMode() == GameMode.SPECTATOR) return;
        if (ticks % 10 == 0) plugin.particles.ambient(p, s, ticks);
        if (d.wardUntil > 0) plugin.particles.passive(p, Soul.WARD);

        switch (s) {
            case FROST -> {
                if (ticks % 20 == 0 && coldAt(p)) trigger(p, s, "zero", 8000);
                if (ticks % 40 == 0 && coldAt(p)) plugin.particles.passive(p, s);
            }
            case LIFE -> {
                UUID id = p.getUniqueId();
                if (p.getHealth() >= cfg("souls.life.living-essence-threshold", 12)) living.remove(id);
                else {
                    long elapsed = living.merge(id, 5L, Long::sum);
                    if (elapsed >= cfg("souls.life.living-essence-seconds", 16) * 20) {
                        heal(p, 1);
                        living.put(id, 0L);
                        trigger(p, s, "essence", 1000);
                    }
                }
                if (ticks % 200 == 0) trigger(p, s, "vitality", 60000);
            }
            case FLAME -> {
                if (ticks % 20 == 0 && p.getNearbyEntities(8, 8, 8).stream()
                        .anyMatch(e -> e instanceof LivingEntity && e.getFireTicks() > 0)) {
                    p.getWorld().spawnParticle(Particle.FLAME, p.getLocation().add(0, 1.5, 0), 4, 0.45, 0.15, 0.45, 0.01);
                    trigger(p, s, "spirit", 6000);
                }
                if (ticks % 40 == 0 && nearHeat(p)) trigger(p, s, "volcanic", 6000);
            }
            case TIDE -> {
                if (p.isInWater() && ticks % 10 == 0) p.getWorld().spawnParticle(Particle.BUBBLE_POP, p.getLocation().add(0, 0.5, 0), 4, 0.3, 0.3, 0.3, 0);
                if (p.isInWater()) trigger(p, s, "grace", 10000);
                if (p.isUnderWater()) trigger(p, s, "breath", 15000);
                if (ticks % 40 == 0 && nearWater(p)) trigger(p, s, "rhythm", 20000);
            }
            case SPEED -> {
                if (p.isSprinting()) {
                    p.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, p.getLocation().add(0, 0.5, 0), 3, 0.2, 0.3, 0.2, 0);
                    trigger(p, s, "quickstep", 8000);
                }
                if (p.isInWater()) trigger(p, s, "aquatic", 10000);
                if (ticks % 200 == 0) trigger(p, s, "haste", 30000);
            }
            case TUFT -> {
                if (landing.contains(p.getUniqueId()) && onGround(p)) {
                    landing.remove(p.getUniqueId());
                    plugin.sounds.passive(p, s, "landing");
                }
                if (ticks % 20 == 0) windBurst(p);
                if (p.getFallDistance() > 3 && ticks % 10 == 0) {
                    p.getWorld().spawnParticle(Particle.WHITE_ASH, p.getLocation().add(0, 1.2, 0), 8, 0.4, 0.4, 0.4, 0);
                    trigger(p, s, "featherfall", 8000);
                }
                if (p.isSprinting()) trigger(p, s, "windrunner", 10000);
            }
            default -> {}
        }
    }

    void tickGlobal(long ticks) {
        long now = System.currentTimeMillis();
        plugin.freeze.tickMobs();
        if (ticks % 20 == 0) {
            // Iterate a copy: the damage below can kill and change the map.
            for (var entry : new HashMap<>(burns).entrySet()) {
                Burn b = entry.getValue();
                Entity e = Bukkit.getEntity(entry.getKey());
                if (!(e instanceof LivingEntity target) || b.until < now || target.getFireTicks() <= 0) {
                    burns.remove(entry.getKey());
                } else if (b.fireImmune) {
                    Player attacker = Bukkit.getPlayer(b.attacker);
                    if (attacker != null && plugin.friends.protects(attacker, target)) continue;
                    DamageSource.Builder src = DamageSource.builder(DamageType.MAGIC);
                    if (attacker != null) src.withCausingEntity(attacker).withDirectEntity(attacker);
                    target.damage(1.0, src.build());
                }
            }
        }
        if (ticks % 1200 == 0) timers.values().removeIf(v -> v < now);
    }

    private void tickSurge(Player p, PlayerData d, long ticks) {
        if (d.surgeLeft <= 0 || ticks % 10 != 0) return;
        double step = Math.min(d.surgeLeft, plugin.shards.power(d));
        heal(p, step);
        d.surgeLeft -= step;
        if (d.surgeLeft < 0.01) d.surgeLeft = 0;
        p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, p.getLocation().add(0, 1, 0), 6, 0.25, 0.6, 0.25, 0);
        if (d.surgeLeft == 0) plugin.data.save(d);
    }

    private void heal(Player p, double amount) {
        AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
        if (max != null && !p.isDead()) p.setHealth(Math.min(max.getValue(), p.getHealth() + amount));
    }

    // ---------------------------------------------------------------- environment checks

    private boolean onGround(Player p) {
        if (p.isInWater() || p.isClimbing()) return true;
        Block below = p.getLocation().subtract(0, 0.2, 0).getBlock();
        return !below.isPassable() || !p.getLocation().getBlock().isPassable();
    }

    private static final Set<String> SNOWY = Set.of("snowy_plains", "ice_spikes", "snowy_taiga", "snowy_slopes",
            "frozen_peaks", "jagged_peaks", "grove", "frozen_river", "frozen_ocean", "deep_frozen_ocean", "snowy_beach");

    /** Snow and ice biomes only. The bonuses disappear as soon as the player leaves. */
    private boolean snowyBiome(Player p) {
        return SNOWY.contains(p.getLocation().getBlock().getBiome().getKey().getKey());
    }

    private boolean coldAt(Player p) {
        return p.getLocation().getBlock().getTemperature() < 0.15;
    }

    private boolean nearWater(Player p) {
        Block at = p.getLocation().getBlock();
        WaterScan last = water.get(p.getUniqueId());
        long now = System.currentTimeMillis();
        if (last != null && now - last.time < 10000 && last.at.getWorld().equals(at.getWorld())
                && (now - last.time < 2000 || last.at.getLocation().distanceSquared(at.getLocation()) < 4)) {
            return last.result;
        }
        boolean found = p.isInWater() || scan(at, (int) cfg("souls.tide.water-radius", 20), EnumSet.of(Material.WATER));
        water.put(p.getUniqueId(), new WaterScan(at, now, found));
        return found;
    }

    private boolean nearHeat(Player p) {
        if (p.getWorld().getEnvironment() == World.Environment.NETHER) return true;
        return scan(p.getLocation().getBlock(), (int) cfg("souls.flame.heat-radius", 6),
                EnumSet.of(Material.LAVA, Material.FIRE, Material.SOUL_FIRE));
    }

    /** Searches outward in shells so nearby matches return quickly. Never loads chunks. */
    private boolean scan(Block c, int radius, Set<Material> wanted) {
        World w = c.getWorld();
        for (int r = 0; r <= radius; r++) {
            for (int x = -r; x <= r; x++) for (int y = -r; y <= r; y++) {
                boolean edge = Math.abs(x) == r || Math.abs(y) == r;
                for (int z = -r; z <= r; z += (edge || r == 0) ? 1 : 2 * r) {
                    if (x * x + y * y + z * z > radius * radius) continue;
                    int bx = c.getX() + x, by = c.getY() + y, bz = c.getZ() + z;
                    if (by < w.getMinHeight() || by >= w.getMaxHeight() || !w.isChunkLoaded(bx >> 4, bz >> 4)) continue;
                    if (wanted.contains(w.getType(bx, by, bz))) return true;
                }
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- combat

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void damage(EntityDamageEvent e) {
        if (plugin.abilities.probing) return;
        var cause = e.getCause();
        double mult = 1.0;

        // Attacker bonuses
        Player attacker = e.getDamageSource().getCausingEntity() instanceof Player a && !a.equals(e.getEntity()) && !plugin.fireballs.damaging ? a : null;
        boolean melee = cause == EntityDamageEvent.DamageCause.ENTITY_ATTACK
                || cause == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK;
        boolean attack = melee || cause == EntityDamageEvent.DamageCause.PROJECTILE;
        if (attacker != null && plugin.friends.protects(attacker, e.getEntity())) attacker = null;   // no Soul bonuses against friends
        if (attacker != null && cause == EntityDamageEvent.DamageCause.ENTITY_ATTACK && active(attacker) == Soul.TUFT
                && attacker.getInventory().getItemInMainHand().getType() == org.bukkit.Material.MACE) {
            mult *= 1 - cfg("souls.tuft.mace-damage-reduction", 0.05);
        }
        if (attacker != null && attack && active(attacker) == Soul.FLAME) {
            if (nearHeat(attacker)) mult *= 1 + cfg("souls.flame.volcanic-bonus", 0.05);
            Burn b = burns.get(e.getEntity().getUniqueId());
            if (b != null && b.attacker.equals(attacker.getUniqueId()) && e.getEntity().getFireTicks() > 0) {
                mult *= 1 + cfg("souls.flame.burning-bonus", 0.03);
            }
        }
        if (attacker != null && cause == EntityDamageEvent.DamageCause.ENTITY_ATTACK && e.getEntity() instanceof LivingEntity) {
            PlayerData ad = plugin.data.get(attacker.getUniqueId());
            if (active(attacker) == Soul.DETERMINATION && ad.strikeArmed) {
                mult *= 1 + cfg("souls.determination.strike-bonus", 0.10) * plugin.shards.power(ad);
                ad.strikeArmed = false;
                plugin.data.save(ad);
                plugin.particles.targetHit(e.getEntity(), Soul.DETERMINATION);
                plugin.sounds.passive(attacker, Soul.DETERMINATION, "strike");
            }
        }

        // Victim reductions
        if (e.getEntity() instanceof Player victim) {
            PlayerData vd = plugin.data.get(victim.getUniqueId());
            Soul s = active(victim);
            if (s == Soul.FROST) {
                if (cause == EntityDamageEvent.DamageCause.FREEZE) { e.setCancelled(true); return; }
                String ground = victim.getLocation().subtract(0, 0.1, 0).getBlock().getType().name()
                        + victim.getLocation().getBlock().getType().name();
                if (ground.contains("SNOW") || ground.contains("ICE")) {
                    mult *= 1 - cfg("souls.frost.guard-reduction", 0.05);
                    trigger(victim, s, "guard", 3000);
                }
            }
            if (s == Soul.TUFT && cause == EntityDamageEvent.DamageCause.FALL) {
                mult *= 1 - cfg("souls.tuft.fall-reduction", 0.45);
                trigger(victim, s, "featherfall", 8000);
            }
            if (s == Soul.DETERMINATION) {
                var max = victim.getAttribute(Attribute.MAX_HEALTH);
                if (max != null && victim.getHealth() < max.getValue() * 0.30) {
                    mult *= 1 - cfg("souls.determination.last-stand-reduction", 0.05);
                    trigger(victim, s, "laststand", 5000);
                }
            }
            if (s == Soul.WARD) {
                if (cause == EntityDamageEvent.DamageCause.PROJECTILE) {
                    mult *= 1 - cfg("souls.ward.projectile-reduction", 0.05);
                    trigger(victim, s, "guardian", 2000);
                }
                if (cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) {
                    mult *= 1 - cfg("souls.ward.explosion-reduction", 0.05);
                    trigger(victim, s, "reinforced", 2000);
                }
                if (e instanceof EntityDamageByEntityEvent) trigger(victim, s, "steadfast", 3000);
            }
            // Protective Ward never stacks with Resistance.
            if (s == Soul.WARD && vd.wardUntil > System.currentTimeMillis() && !victim.hasPotionEffect(PotionEffectType.RESISTANCE)) {
                mult *= 1 - Math.min(0.9, cfg("souls.ward.shield-reduction", 0.15) * plugin.shards.power(vd));
                plugin.particles.passive(victim, Soul.WARD);
            }
        }
        if (mult != 1.0) e.setDamage(e.getDamage() * mult);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void after(EntityDamageEvent e) {
        if (plugin.abilities.probing) return;
        if (e.getEntity() instanceof Player hurt) Bukkit.getScheduler().runTask(plugin, () -> { if (hurt.isOnline()) checkDread(hurt); });
        if (e.getEntity() instanceof Player victim && active(victim) == Soul.DETERMINATION) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                PlayerData d = plugin.data.get(victim.getUniqueId());
                if (active(victim) != Soul.DETERMINATION || victim.isDead() || victim.getHealth() >= 10 || d.unbrokenReady > System.currentTimeMillis()) return;
                d.unbrokenReady = System.currentTimeMillis() + plugin.cooldowns.scaledMillis(d, cfg("souls.determination.unbroken-cooldown", 60));
                victim.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE,
                        (int) (cfg("souls.determination.unbroken-duration", 5) * 20), 0));
                plugin.data.save(d);
                plugin.particles.passive(victim, Soul.DETERMINATION);
                plugin.sounds.passive(victim, Soul.DETERMINATION, "unbroken");
            });
        }
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK || !(e.getEntity() instanceof LivingEntity target)
                || !(e.getDamageSource().getCausingEntity() instanceof Player attacker) || attacker.equals(target)) return;
        if (plugin.friends.protects(attacker, target)) return;
        Soul s = active(attacker);
        if (s == Soul.FROST && ThreadLocalRandom.current().nextDouble() < cfg("souls.frost.touch-chance", 0.05)
                && ready("touch" + target.getUniqueId(), (long) (cfg("souls.frost.touch-cooldown", 8) * 1000))) {
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                    (int) (cfg("souls.frost.touch-duration", 1.5) * 20), 0));
            plugin.particles.targetHit(target, s);
            plugin.sounds.passive(attacker, Soul.FROST, "touch");
        }
        if (s == Soul.FLAME && ThreadLocalRandom.current().nextDouble() < cfg("souls.flame.ember-chance", 0.05)) {
            int fire = (int) (cfg("souls.flame.ember-seconds", 5) * 20);
            target.setFireTicks(Math.max(target.getFireTicks(), fire));
            burns.put(target.getUniqueId(), new Burn(attacker.getUniqueId(), System.currentTimeMillis() + fire * 50L,
                    target.hasPotionEffect(PotionEffectType.FIRE_RESISTANCE)));
            plugin.particles.targetHit(target, s);
            trigger(attacker, s, "ember", 1000);
        }
    }

    void markAirborne(Player p) { landing.add(p.getUniqueId()); }

    // ---------------------------------------------------------------- Tuft: Wind Burst on Maces

    /** Any Mace a Tuft player carries gets Wind Burst II once, keeping its other enchantments. */
    private void windBurst(Player p) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || item.getType() != Material.MACE) continue;
            if (item.getEnchantmentLevel(Enchantment.WIND_BURST) >= 2) continue;
            ItemMeta meta = item.getItemMeta();
            meta.addEnchant(Enchantment.WIND_BURST, 2, true);
            item.setItemMeta(meta);
            inv.setItem(i, item);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void maceObtained(org.bukkit.event.entity.EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && e.getItem().getItemStack().getType() == Material.MACE) {
            Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline() && active(p) == Soul.TUFT) windBurst(p); });
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void maceCrafted(org.bukkit.event.inventory.CraftItemEvent e) {
        if (e.getWhoClicked() instanceof Player p && e.getRecipe().getResult().getType() == Material.MACE) {
            Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline() && active(p) == Soul.TUFT) windBurst(p); });
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void maceMoved(org.bukkit.event.inventory.InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p && (e.getCurrentItem() != null && e.getCurrentItem().getType() == Material.MACE
                || e.getCursor().getType() == Material.MACE)) {
            Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline() && active(p) == Soul.TUFT) windBurst(p); });
        }
    }

    // ---------------------------------------------------------------- movement and hunger

    @EventHandler
    public void input(PlayerInputEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        if (!e.getInput().isJump()) { jumpHeld.remove(id); return; }
        if (!jumpHeld.add(id)) return;              // only a fresh press counts
        if (p.getOpenInventory().getTopInventory().getType() != org.bukkit.event.inventory.InventoryType.CRAFTING
                || plugin.freeze.isFrozen(p) || plugin.awakening.isAwakening(p)) return;
        if (active(p) != Soul.TUFT || jumped.contains(id) || onGround(p) || p.isFlying() || p.isGliding()
                || p.isInsideVehicle() || p.isInLava() || p.getGameMode() == GameMode.SPECTATOR) return;
        jumped.add(id);
        landing.add(id);
        Vector v = p.getVelocity();
        v.setY(cfg("souls.tuft.double-jump-power", 1.1));
        p.setVelocity(v);
        p.setFallDistance(0);
        plugin.particles.doubleJump(p);
        plugin.sounds.passive(p, Soul.TUFT, "doublejump");
    }

    @EventHandler(ignoreCancelled = true)
    public void sprint(PlayerToggleSprintEvent e) {
        Bukkit.getScheduler().runTask(plugin, () -> { if (e.getPlayer().isOnline()) refresh(e.getPlayer()); });
    }

    @EventHandler(ignoreCancelled = true)
    public void food(FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player p) || active(p) != Soul.LIFE) return;
        int gain = e.getFoodLevel() - p.getFoodLevel();
        if (gain <= 0) return;
        PlayerData d = plugin.data.get(p.getUniqueId());
        d.hungerCarry += gain * cfg("souls.life.natural-recovery-bonus", 0.05);
        int extra = (int) d.hungerCarry;
        if (extra > 0) {
            d.hungerCarry -= extra;
            e.setFoodLevel(Math.min(20, e.getFoodLevel() + extra));
        }
        trigger(p, Soul.LIFE, "recovery", 5000);
    }

    // ---------------------------------------------------------------- session handling

    @EventHandler
    public void join(PlayerJoinEvent e) { plugin.join(e.getPlayer()); }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        plugin.awakening.abort(p);
        plugin.reforger.quit(p);
        clear(p);
        plugin.glow.restore(p);
        plugin.sounds.forget(p);
        plugin.awakening.forget(p);
        plugin.abilities.forget(p);
        String prefix = p.getUniqueId().toString();
        timers.keySet().removeIf(k -> k.startsWith(prefix));
        burns.remove(p.getUniqueId());
        plugin.data.unload(p.getUniqueId());
    }

    @EventHandler
    public void respawn(PlayerPostRespawnEvent e) {
        PlayerData d = plugin.data.get(e.getPlayer().getUniqueId());
        d.surgeLeft = 0;
        d.wardUntil = 0;
        plugin.join(e.getPlayer());
    }

    @EventHandler
    public void world(PlayerChangedWorldEvent e) {
        water.remove(e.getPlayer().getUniqueId());
        refresh(e.getPlayer());
    }
}
