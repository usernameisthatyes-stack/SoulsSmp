package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.power.Effects;
import dev.soulssmp.power.Powers;
import dev.soulssmp.soul.Soul;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameEvent;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockReceiveGameEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

public final class TuftSoul extends Soul {
    /** Upward speed that carries a player about 6 blocks. */
    private static final double JUMP_SPEED = 1.05;
    private static final int JUMP_HEIGHT = 6;
    private static final int DASH_BLOCKS = 8;
    private static final int DASH_TICKS = 8;
    private static final double DASH_DAMAGE = 3;

    private static final class Dash {
        final Vector velocity;
        final Set<UUID> struck = new HashSet<>();
        int ticks = DASH_TICKS;

        Dash(Vector velocity) { this.velocity = velocity; }
    }

    private final Map<UUID, Dash> dashes = new HashMap<>();
    /** Used the air jump and not yet landed. */
    private final Set<UUID> jumped = new HashSet<>();
    private final Map<UUID, Integer> lastJump = new HashMap<>();
    private final Set<UUID> jumpHeld = new HashSet<>();

    public TuftSoul(Powers powers) {
        super(SoulType.TUFT, powers);
        passive("Featherweight", "Completely immune to fall damage.");
        passive("Double Jump", "Press jump again in mid-air to launch about " + JUMP_HEIGHT + " blocks up.",
                "Once per airtime, 1 second cooldown");
        passive("Light-Footed", "You never trample farmland, and your steps and landings do not trigger Sculk Sensors.");
        ability("tuft.dash", "Breezy Dash", 15, "Dash about " + DASH_BLOCKS + " blocks toward your crosshair.",
                this::cast,
                "Slow Falling for 1 second",
                (DASH_DAMAGE / 2) + " hearts of true damage to enemies you pass, once each",
                "Knocks nearby enemies away");
    }

    private boolean cast(Player p) {
        Vector velocity = p.getEyeLocation().getDirection().multiply(DASH_BLOCKS / (double) DASH_TICKS);
        dashes.put(p.getUniqueId(), new Dash(velocity));
        Effects.give(p, PotionEffectType.SLOW_FALLING, 1, DASH_TICKS + 20);
        Powers.sound(p.getLocation(), Sound.ENTITY_BREEZE_WIND_BURST, 1.2f);
        return true;
    }

    @SuppressWarnings("deprecation") // isOnGround is client-reported, which is fine for resetting a jump
    @Override public void tick() {
        jumped.removeIf(id -> {
            Player p = Bukkit.getPlayer(id);
            return p == null || p.isOnGround() || p.isInWater();
        });
        for (UUID id : dashes.keySet().toArray(UUID[]::new)) {
            Dash dash = dashes.get(id);
            Player p = Bukkit.getPlayer(id);
            if (p == null || p.isDead() || --dash.ticks < 0) {
                dashes.remove(id);
                if (p != null) p.setVelocity(new Vector());
                continue;
            }
            p.setVelocity(dash.velocity);
            p.setFallDistance(0);
            p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation().add(0, 1, 0), 8, 0.3, 0.3, 0.3, 0.03);
            p.getWorld().spawnParticle(Particle.GUST, p.getLocation().add(0, 1, 0), 1);
            for (LivingEntity e : powers.enemiesNear(p, p.getLocation(), 2.5)) {
                if (!dash.struck.add(e.getUniqueId())) continue;
                if (e.getLocation().distance(p.getLocation()) <= 1.8) powers.trueDamage(e, p, DASH_DAMAGE);
                Vector away = e.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
                e.setVelocity(away.normalize().multiply(0.9).setY(0.4));
                e.getWorld().spawnParticle(Particle.SWEEP_ATTACK, e.getLocation().add(0, 1, 0), 1);
            }
        }
    }

    @SuppressWarnings("deprecation")
    @EventHandler
    public void onInput(PlayerInputEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        if (!e.getInput().isJump()) {
            jumpHeld.remove(id);
            return;
        }
        if (!jumpHeld.add(id)) return;
        if (!has(p) || p.isOnGround() || p.isInWater() || p.isInLava() || p.isFlying() || p.isGliding()
                || p.isClimbing() || p.isInsideVehicle() || p.getGameMode() == GameMode.SPECTATOR
                || Bukkit.getCurrentTick() - lastJump.getOrDefault(id, -20) < 20 || !jumped.add(id)) return;
        lastJump.put(id, Bukkit.getCurrentTick());
        p.setVelocity(p.getVelocity().setY(JUMP_SPEED));
        p.setFallDistance(0);
        p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation(), 20, 0.4, 0.1, 0.4, 0.05);
        Powers.sound(p.getLocation(), Sound.ENTITY_BREEZE_JUMP, 1.3f);
    }

    @Override public void cleanup(Player p) {
        dashes.remove(p.getUniqueId());
        jumpHeld.remove(p.getUniqueId());
    }

    @EventHandler(ignoreCancelled = true)
    public void onFall(EntityDamageEvent e) {
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && e.getEntity() instanceof Player p && has(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onTrample(PlayerInteractEvent e) {
        if (e.getAction() == Action.PHYSICAL && e.getClickedBlock() != null
                && e.getClickedBlock().getType() == Material.FARMLAND && has(e.getPlayer())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSoil(EntityChangeBlockEvent e) {
        if (e.getBlock().getType() == Material.FARMLAND && e.getEntity() instanceof Player p && has(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSense(BlockReceiveGameEvent e) {
        if ((e.getEvent() == GameEvent.STEP || e.getEvent() == GameEvent.HIT_GROUND)
                && e.getEntity() instanceof Player p && has(p)) {
            e.setCancelled(true);
        }
    }
}
