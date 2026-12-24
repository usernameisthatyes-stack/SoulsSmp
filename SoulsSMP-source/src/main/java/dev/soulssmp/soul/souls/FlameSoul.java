package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.power.Effects;
import dev.soulssmp.power.Powers;
import dev.soulssmp.soul.Soul;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

public final class FlameSoul extends Soul {
    private static final int FIRE_ASPECT_TICKS = 160;
    private static final double HASTE = 0.3;
    private static final double RANGE = 50;
    private static final double SPEED = 1.2;
    private static final double MAX_DAMAGE = 16;
    private static final double MIN_DAMAGE = 12;
    private static final int BURN_SECONDS = 10;
    private static final int CRATER_WIDTH = 8;
    private static final int CRATER_DEPTH = 5;
    private static final int RESTORE_SECONDS = 10;
    private static final double SWIM = 0.11;
    private static final double SPRINT_SWIM = 0.26;

    private static final class Shot {
        final Player caster;
        final Location at;
        final Vector step;
        double travelled;

        Shot(Player caster) {
            this.caster = caster;
            this.at = caster.getEyeLocation();
            this.step = at.getDirection().multiply(SPEED);
        }
    }

    private record Saved(BlockData original, Material placed) {}

    private final List<Shot> shots = new ArrayList<>();
    /** Every temporary block of every live crater. */
    private final Map<Location, Saved> temporary = new HashMap<>();

    public FlameSoul(Powers powers) {
        super(SoulType.FLAME, powers);
        passive("Eternal Flame", "Permanent Fire Resistance I.",
                p -> Effects.upkeep(p, PotionEffectType.FIRE_RESISTANCE, 1),
                p -> Effects.release(p, PotionEffectType.FIRE_RESISTANCE, 1));
        passive("Infernal Touch", "Your weapons hit with Fire Aspect II. Mined ores are smelted into your inventory.",
                "Silk Touch ore blocks are not smelted");
        passive("Molten Movement", "Cooldowns recharge " + Math.round(HASTE * 100)
                + "% faster in the Nether. Swim through lava at water speed.",
                p -> {
                    if (p.getWorld().getEnvironment() == World.Environment.NETHER) {
                        powers.store.advanceCooldowns(p.getUniqueId(), Math.round(50 * HASTE));
                    }
                    swim(p);
                }, p -> {});
        ability("flame.fireball", "Fireball", 100, "Launch a fireball at your crosshair, up to " + (int) RANGE
                + " blocks. " + (int) MIN_DAMAGE / 2 + " to " + (int) MAX_DAMAGE / 2
                + " hearts, more near the centre.", this::cast,
                "Sets targets on fire for " + BURN_SECONDS + " seconds",
                "Crater " + CRATER_WIDTH + " blocks wide, " + (CRATER_DEPTH - 1) + " to " + CRATER_DEPTH + " deep",
                "Terrain restores after " + RESTORE_SECONDS + " seconds",
                "A raised shield blocks it");
    }

    private void swim(Player p) {
        if (!p.isInLava() || p.isFlying() || p.isGliding() || p.isInsideVehicle()) return;
        Input in = p.getCurrentInput();
        boolean moving = in.isForward() || in.isBackward() || in.isLeft() || in.isRight();
        if (!moving && !in.isJump() && !in.isSneak()) return;
        Vector forward = p.getLocation().getDirection().setY(0);
        if (forward.lengthSquared() < 1e-6) return;
        forward.normalize();
        Vector right = new Vector(-forward.getZ(), 0, forward.getX());
        Vector move = new Vector();
        if (in.isForward()) move.add(forward);
        if (in.isBackward()) move.subtract(forward);
        if (in.isRight()) move.add(right);
        if (in.isLeft()) move.subtract(right);
        double speed = p.isSprinting() ? SPRINT_SWIM : SWIM;
        if (move.lengthSquared() > 0) move.normalize().multiply(speed);
        // Sprint-swimming follows the view; otherwise jump rises and sneak sinks.
        double y = p.isSprinting() ? p.getLocation().getDirection().getY() * speed : -0.02;
        if (in.isJump()) y = SWIM;
        if (in.isSneak()) y = -SWIM;
        p.setVelocity(move.setY(y));
    }

    private boolean cast(Player p) {
        shots.add(new Shot(p));
        Powers.sound(p.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 0.7f);
        return true;
    }

    @Override public void tick() {
        for (Shot s : shots.toArray(Shot[]::new)) {
            World w = s.at.getWorld();
            RayTraceResult hit = w.rayTrace(s.at, s.step, SPEED, FluidCollisionMode.NEVER, true, 0.3,
                    e -> powers.enemy(s.caster, e));
            if (hit != null) {
                shots.remove(s);
                explode(s, hit.getHitPosition().toLocation(w),
                        hit.getHitBlock() != null ? hit.getHitBlock() : null);
                continue;
            }
            s.at.add(s.step);
            s.travelled += SPEED;
            w.spawnParticle(Particle.FLAME, s.at, 14, 0.2, 0.2, 0.2, 0.02);
            w.spawnParticle(Particle.LAVA, s.at, 2);
            if (s.travelled >= RANGE || !s.at.isChunkLoaded()) {
                shots.remove(s);
                explode(s, s.at, null);
            }
        }
    }

    private void explode(Shot shot, Location at, Block struck) {
        World w = at.getWorld();
        w.spawnParticle(Particle.EXPLOSION_EMITTER, at, 1);
        w.spawnParticle(Particle.FLAME, at, 120, 1.5, 1, 1.5, 0.08);
        Powers.sound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.8f);
        double radius = CRATER_WIDTH / 2.0;
        for (LivingEntity e : w.getNearbyLivingEntities(at, radius + 1)) {
            if (!shot.caster.isOnline() || !powers.enemy(shot.caster, e)) continue;
            double distance = Math.min(e.getLocation().distance(at), e.getEyeLocation().distance(at));
            if (distance > radius || Powers.blocks(e, shot.at)) continue;
            powers.hurt(e, shot.caster, MAX_DAMAGE - (MAX_DAMAGE - MIN_DAMAGE) * distance / radius,
                    DamageType.EXPLOSION);
            e.setFireTicks(Math.max(e.getFireTicks(), BURN_SECONDS * 20));
        }
        // Only a hit on terrain leaves a crater.
        Block centre = struck != null ? struck : at.getBlock().getRelative(0, -1, 0);
        if (centre.getType().isSolid() && shot.caster.isOnline()) crater(shot.caster, centre);
    }

    private boolean changeable(Block b) {
        return b.getType().isSolid() && b.getType().getHardness() >= 0 && b.getType() != Material.OBSIDIAN
                && !(b.getState(false) instanceof TileState) && !temporary.containsKey(b.getLocation());
    }

    private void crater(Player caster, Block centre) {
        double radius = CRATER_WIDTH / 2.0;
        List<Location> made = new ArrayList<>();
        List<Block> floor = new ArrayList<>();
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                double d = Math.hypot(x, z);
                if (d > radius) continue;
                int depth = (int) Math.round(CRATER_DEPTH * (1 - (d / (radius + 0.5)) * (d / (radius + 0.5))));
                for (int y = 1; y >= -depth; y--) {
                    Block b = centre.getRelative(x, y, z);
                    if (!changeable(b)) continue;
                    // Ask protection plugins before touching anything.
                    if (!new BlockBreakEvent(b, caster).callEvent()) continue;
                    boolean lining = y == -depth;
                    Material to = !lining ? Material.AIR : ThreadLocalRandom.current().nextInt(3) == 0
                            ? Material.MAGMA_BLOCK : Material.NETHERRACK;
                    replace(b, to, made);
                    if (to == Material.NETHERRACK) floor.add(b);
                }
            }
        }
        int fires = 2 + ThreadLocalRandom.current().nextInt(2);
        java.util.Collections.shuffle(floor);
        for (Block b : floor) {
            Block above = b.getRelative(0, 1, 0);
            if (fires == 0) break;
            Saved saved = temporary.get(above.getLocation());
            if (saved != null && above.getType() == Material.AIR) {
                above.setType(Material.FIRE, false);
                temporary.put(above.getLocation(), new Saved(saved.original(), Material.FIRE));
                fires--;
            } else if (saved == null && above.getType() == Material.AIR) {
                replace(above, Material.FIRE, made);
                fires--;
            }
        }
        powers.later(RESTORE_SECONDS * 20L, () -> made.forEach(this::restore));
    }

    private void replace(Block b, Material to, List<Location> made) {
        temporary.put(b.getLocation(), new Saved(b.getBlockData(), to));
        made.add(b.getLocation());
        b.setType(to, false);
    }

    /** Puts a block back, unless something else has taken its place since. */
    private void restore(Location l) {
        Saved saved = temporary.remove(l);
        if (saved == null) return;
        Block b = l.getBlock();
        boolean burnedOut = saved.placed() == Material.FIRE && b.getType().isAir();
        if (b.getType() == saved.placed() || burnedOut) b.setBlockData(saved.original(), false);
    }

    @Override public void shutdown() {
        List.copyOf(temporary.keySet()).forEach(this::restore);
        shots.clear();
    }

    // ---- guarding temporary terrain, so it cannot be mined for items or left behind ----

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreakTemporary(BlockBreakEvent e) {
        if (temporary.containsKey(e.getBlock().getLocation())
                && e.getBlock().getType() == temporary.get(e.getBlock().getLocation()).placed()
                && !e.getBlock().getType().isAir()) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) { temporary.remove(e.getBlock().getLocation()); }

    @EventHandler(ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent e) { temporary.remove(e.getBlock().getLocation()); }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) { e.blockList().removeIf(b -> temporary.containsKey(b.getLocation())); }

    @EventHandler(ignoreCancelled = true)
    public void onPhysics(BlockPhysicsEvent e) {
        if (!temporary.isEmpty() && near(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        if (temporary.containsKey(e.getToBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) {
        if (temporary.containsKey(e.getSource().getLocation())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (e.getIgnitingBlock() != null && temporary.containsKey(e.getIgnitingBlock().getLocation())) {
            e.setCancelled(true);
        }
    }

    private boolean near(Block b) {
        return temporary.containsKey(b.getLocation())
                || temporary.containsKey(b.getRelative(0, -1, 0).getLocation())
                || temporary.containsKey(b.getRelative(0, 1, 0).getLocation());
    }

    // ---- Infernal Touch ----

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Player p = powers.meleeAttacker(e);
        if (p == null || !has(p) || !weapon(p.getInventory().getItemInMainHand().getType())) return;
        e.getEntity().setFireTicks(Math.max(e.getEntity().getFireTicks(), FIRE_ASPECT_TICKS));
    }

    private static boolean weapon(Material m) {
        String n = m.name();
        return n.endsWith("_SWORD") || n.endsWith("_AXE") || n.endsWith("_SPEAR") || m == Material.MACE
                || m == Material.TRIDENT;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOre(BlockDropItemEvent e) {
        Player p = e.getPlayer();
        String mined = e.getBlockState().getType().name();
        if (!has(p) || !(mined.endsWith("_ORE") || mined.equals("ANCIENT_DEBRIS"))) return;
        e.getItems().forEach(drop -> {
            ItemStack stack = drop.getItemStack();
            Material out = switch (stack.getType()) {
                case RAW_IRON -> Material.IRON_INGOT;
                case RAW_GOLD -> Material.GOLD_INGOT;
                case RAW_COPPER -> Material.COPPER_INGOT;
                case ANCIENT_DEBRIS -> Material.NETHERITE_SCRAP;
                default -> stack.getType();
            };
            p.getInventory().addItem(new ItemStack(out, stack.getAmount())).values()
                    .forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
        });
        e.getItems().clear();
    }
}
