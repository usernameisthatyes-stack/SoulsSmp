package dev.soulssmp.power;

import dev.soulssmp.ability.AbilityManager;
import dev.soulssmp.core.PlayerStore;
import dev.soulssmp.core.SoulType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Vector;

/** What every soul needs: who counts as an ally, safe soul damage, silencing and small helpers. */
public final class Powers implements Listener {
    /** Soul damage never takes a target below one heart. */
    private static final double FLOOR = 2;

    public final Plugin plugin;
    public final PlayerStore store;
    private AbilityManager abilities;
    private final Map<UUID, Integer> silenced = new HashMap<>();
    /** The entity soul damage is being dealt to right now. */
    private UUID casting;
    private boolean refused;

    public Powers(Plugin plugin, PlayerStore store) {
        this.plugin = plugin;
        this.store = store;
    }

    public void bind(AbilityManager abilities) { this.abilities = abilities; }

    public boolean has(Player player, SoulType type) {
        return abilities.soulOf(player) == type && abilities.passivesActive(player);
    }

    /** True while the soul is in the hotbar or offhand, whether or not anything disables it. */
    public boolean holds(Player player, SoulType type) {
        return abilities.soulOf(player) == type && abilities.inHotbarOrOffhand(player);
    }

    // ---- silence: passives and abilities off ----

    public void silence(Player player, int ticks) {
        silenced.merge(player.getUniqueId(), Bukkit.getCurrentTick() + ticks, Math::max);
    }

    public void unsilence(Player player) { silenced.remove(player.getUniqueId()); }

    public boolean silenced(Player player) {
        return silenced.getOrDefault(player.getUniqueId(), 0) > Bukkit.getCurrentTick();
    }

    // ---- friends ----

    /** Allies share a scoreboard team. The ritual's glow team does not count. */
    private String team(Player p) {
        String saved = p.getPersistentDataContainer()
                .get(new NamespacedKey(plugin, "gold_glow"), PersistentDataType.STRING);
        if (saved != null) return saved.substring(2);
        Team team = Bukkit.getScoreboardManager().getMainScoreboard().getEntryTeam(p.getName());
        return team == null ? "" : team.getName();
    }

    public boolean ally(Player a, Player b) {
        return a.equals(b) || (!team(a).isEmpty() && team(a).equals(team(b)));
    }

    /** Something an ability may hurt: alive, not the caster, not an ally or an ally's pet. */
    public boolean enemy(Player caster, Entity target) {
        if (!(target instanceof LivingEntity living) || target.equals(caster) || living.isDead()
                || target instanceof ArmorStand) return false;
        if (target instanceof Player p) {
            return p.getGameMode() != GameMode.CREATIVE && p.getGameMode() != GameMode.SPECTATOR && !ally(caster, p);
        }
        return !(target instanceof Tameable t && t.getOwner() instanceof Player owner && ally(caster, owner));
    }

    public List<LivingEntity> enemiesNear(Player caster, Location centre, double radius) {
        return centre.getWorld().getNearbyLivingEntities(centre, radius).stream()
                .filter(e -> enemy(caster, e) && e.getLocation().distance(centre) <= radius).toList();
    }

    /** A raised shield facing the source of an attack. */
    public static boolean blocks(LivingEntity target, Location from) {
        if (!(target instanceof Player p) || !p.isBlocking()) return false;
        Vector toSource = from.toVector().subtract(p.getEyeLocation().toVector()).setY(0);
        Vector facing = p.getLocation().getDirection().setY(0);
        return toSource.lengthSquared() < 0.01 || facing.dot(toSource) > 0;
    }

    // ---- damage ----

    /** True while soul damage is being dealt, so hit passives do not count it as a weapon hit. */
    public boolean casting() { return casting != null; }

    private boolean strike(LivingEntity target, Player source, double amount, DamageType type) {
        UUID before = casting;
        casting = target.getUniqueId();
        refused = false;
        target.setNoDamageTicks(0);
        target.damage(amount, DamageSource.builder(type).withCausingEntity(source).withDirectEntity(source).build());
        casting = before;
        return !refused;
    }

    /** Ability damage that armour reduces (except damage types that ignore it). */
    public void hurt(LivingEntity target, Player source, double amount, DamageType type) {
        strike(target, source, amount, type);
    }

    /** Ignores armour and resistance. A small probe lets protection plugins refuse it first. */
    public void trueDamage(LivingEntity target, Player source, double amount) {
        if (!target.isDead() && strike(target, source, 0.01, DamageType.PLAYER_ATTACK) && !target.isDead()) {
            target.setHealth(Math.max(Math.min(target.getHealth(), FLOOR), target.getHealth() - amount));
            target.setNoDamageTicks(0);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void floor(EntityDamageEvent e) {
        if (!e.getEntity().getUniqueId().equals(casting) || !(e.getEntity() instanceof LivingEntity target)) return;
        if (e.isCancelled()) {
            refused = true;
            return;
        }
        if (e.getFinalDamage() > target.getHealth() - FLOOR) {
            e.setCancelled(true);
            target.setHealth(Math.min(target.getHealth(), FLOOR));
            target.playHurtAnimation(0);
        }
    }

    /** A successful weapon hit: a melee attack that did damage and was not a soul's own. */
    public Player meleeAttacker(EntityDamageByEntityEvent e) {
        return !casting() && e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && e.getDamager() instanceof Player p && e.getEntity() instanceof LivingEntity
                && e.getFinalDamage() > 0 ? p : null;
    }

    // ---- attributes, sounds, timing ----

    public void modifier(Player p, Attribute attribute, String name, double amount, AttributeModifier.Operation op) {
        AttributeInstance instance = p.getAttribute(attribute);
        NamespacedKey key = new NamespacedKey(plugin, name);
        if (instance != null && instance.getModifier(key) == null) {
            instance.addTransientModifier(new AttributeModifier(key, amount, op));
        }
    }

    public void clearModifier(Player p, Attribute attribute, String name) {
        AttributeInstance instance = p.getAttribute(attribute);
        if (instance != null) instance.removeModifier(new NamespacedKey(plugin, name));
    }

    public static void sound(Location at, Sound sound, float pitch) {
        at.getWorld().playSound(at, sound, 1.2f, pitch);
    }

    public void later(long ticks, Runnable task) { Bukkit.getScheduler().runTaskLater(plugin, task, ticks); }
}
