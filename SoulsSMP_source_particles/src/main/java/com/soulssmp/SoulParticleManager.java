package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;
import java.util.function.BiConsumer;

/** Every effect is finite. Player effects re-read the player's position each tick. */
final class SoulParticleManager {
    private final SoulsPlugin plugin;

    SoulParticleManager(SoulsPlugin plugin) { this.plugin = plugin; }

    private int n(int base) {
        double density = Math.max(0, Math.min(2, plugin.getConfig().getDouble("particles.density", 1.0)));
        return (int) Math.max(1, Math.round(base * density));
    }

    private void dust(Location l, Color c, float size) {
        l.getWorld().spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0, new Particle.DustOptions(c, size));
    }

    private void puff(Location l, Particle type, int count, double spread, double speed) {
        l.getWorld().spawnParticle(type, l, n(count), spread, spread, spread, speed);
    }

    /** A point on a horizontal circle around a base position. */
    private static Location around(Location base, double angle, double radius, double y) {
        return base.clone().add(Math.cos(angle) * radius, y, Math.sin(angle) * radius);
    }

    private void ring(Location c, double radius, int points, Color color, float size) {
        int total = n(points);
        for (int i = 0; i < total; i++) dust(around(c, Math.PI * 2 * i / total, radius, 0), color, size);
    }

    private void follow(Player p, int ticks, BiConsumer<Location, Integer> frame) {
        World world = p.getWorld();
        new BukkitRunnable() {
            int t;
            @Override public void run() {
                if (t >= ticks || !p.isOnline() || p.isDead() || !p.getWorld().equals(world)) { cancel(); return; }
                frame.accept(p.getLocation(), t++);
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void snowflake(Location c, double radius, double turn, Color color) {
        for (int arm = 0; arm < 6; arm++) {
            double a = turn + Math.PI / 3 * arm;
            for (int i = 1; i <= n(5); i++) dust(around(c, a, radius * i / n(5), 0), color, 0.9f);
            dust(around(c, a + 0.22, radius * 0.7, 0), Color.WHITE, 0.8f);
            dust(around(c, a - 0.22, radius * 0.7, 0), Color.WHITE, 0.8f);
        }
    }

    void ambient(Player p, Soul s, long ticks) {
        if (p.isInvisible() || p.getGameMode() == GameMode.SPECTATOR) return;
        Location feet = p.getLocation();
        double a = ticks / 12.0;
        Location one = around(feet, a, 0.85, 0.9);
        Location two = around(feet, a + Math.PI, 0.85, 1.3);
        switch (s) {
            case FROST -> { dust(one, s.main, 1f); puff(two, Particle.SNOWFLAKE, 2, 0.05, 0); }
            case TUFT -> { dust(one, Color.WHITE, 0.9f); puff(two, Particle.WHITE_ASH, 4, 0.15, 0); }
            case DETERMINATION -> { dust(one, s.main, 1.2f); dust(two, s.light, 0.8f); }
            case SPEED -> puff(around(feet, a * 3, 0.4, 0.4), Particle.ELECTRIC_SPARK, 3, 0.15, 0.02);
            case LIFE -> { dust(one, s.main, 1f); dust(two, s.light, 0.8f); }
            case TIDE -> { dust(one, s.main, 0.9f); dust(two, s.light, 0.7f); puff(feet, Particle.SPLASH, 3, 0.25, 0); }
            case FLAME -> { puff(one, Particle.SMALL_FLAME, 1, 0.02, 0.005); dust(two, s.main, 0.9f); }
            case WARD -> { dust(one, s.main, 1f); dust(two, s.light, 0.8f); }
            case MANIPULATION -> { dust(one, s.main, 1.3f); dust(two, s.light, 0.9f); if (ticks % 30 == 0) puff(one, Particle.SQUID_INK, 1, 0.05, 0.01); }
        }
        ambientSprites(p, s, ticks);
    }

    void activate(Player p, Soul s) {
        burst(p.getLocation().add(0, 1, 0), s, 14);
        switch (s) {
            case MANIPULATION -> follow(p, 16, (feet, t) -> {
                double r = 0.5 + t * 0.3;
                ring(feet.clone().add(0, 0.2, 0), r, (int) (r * 9), t % 2 == 0 ? s.main : s.light, 1.3f);
                puff(feet.clone().add(0, 0.4 + t * 0.07, 0), Particle.LARGE_SMOKE, 2, 0.3, 0.01);
            });
            case FROST -> follow(p, 16, (feet, t) -> {
                double r = 0.5 + t * 0.36;
                ring(feet.clone().add(0, 0.2, 0), r, (int) (r * 9), t % 2 == 0 ? s.main : s.light, 1.1f);
                if (t % 5 == 0) snowflake(feet.clone().add(0, 0.3 + t * 0.08, 0), 2.2, t * 0.2, s.light);
                if (t == 15) puff(feet.add(0, 1, 0), Particle.SNOWFLAKE, 60, 0.5, 0.2);
            });
            case TUFT -> follow(p, 12, (feet, t) -> {
                for (int k = 0; k < 2; k++) dust(around(feet, t * 0.8 + k * Math.PI, 1.1 - t * 0.04, t * 0.17),
                        k == 0 ? Color.WHITE : s.main, 1.2f);
                if (t == 0) puff(feet, Particle.GUST, 2, 0.2, 0);
            });
            case DETERMINATION -> follow(p, 20, (feet, t) -> {
                for (int k = 0; k < 3; k++) dust(around(feet, t * 0.5 + k * Math.PI * 2 / 3, 0.8, t * 0.1),
                        k == 0 ? s.light : s.main, 1.3f);
                if (t % 7 == 0) ring(feet.clone().add(0, 0.15, 0), 1 + t * 0.1, 30, s.main, 1.4f);
            });
            case SPEED -> follow(p, 14, (feet, t) -> {
                for (int bolt = 0; bolt < 3; bolt++) {
                    double a = t * 0.9 + bolt * Math.PI * 2 / 3;
                    for (int i = 0; i < n(5); i++) dust(around(feet, a + (i % 2) * 0.35, 0.9, i * 0.4), i % 2 == 0 ? s.light : s.main, 0.9f);
                }
                puff(feet.add(0, 1, 0), Particle.ELECTRIC_SPARK, 8, 0.4, 0.2);
            });
            case LIFE -> follow(p, 30, (feet, t) -> {
                for (int k = 0; k < 2; k++) dust(around(feet, t * 0.4 + k * Math.PI, 0.9, (t % 22) * 0.1),
                        k == 0 ? s.main : s.light, 1.2f);
                if (t % 3 == 0 && t < 18) ring(feet.clone().add(0, 0.15, 0), 0.5 + t * 0.27, (int) (8 + t * 2), s.main, 1.1f);
                if (t % 6 == 0) puff(feet.add(0, 1, 0), Particle.HAPPY_VILLAGER, 8, 0.6, 0);
            });
            case TIDE -> follow(p, 18, (feet, t) -> {
                double y = 1.0 + Math.sin(t * 0.5) * 0.7;
                ring(feet.clone().add(0, y, 0), 1.1, 24, t % 2 == 0 ? s.main : s.light, 1f);
                puff(feet.add(0, y, 0), Particle.BUBBLE_POP, 6, 0.6, 0.03);
            });
            case FLAME -> follow(p, 10, (feet, t) -> {
                for (int k = 0; k < 2; k++) puff(around(feet, t * 0.9 + k * Math.PI, 0.8, 0.3 + t * 0.14), Particle.FLAME, 2, 0.03, 0.01);
                if (t == 0) puff(feet.add(0, 1.2, 0), Particle.LAVA, 8, 0.3, 0);
            });
            case WARD -> follow(p, 24, (feet, t) -> {
                for (int i = 0; i < 6; i++) {
                    double a = t * 0.18 + i * Math.PI / 3;
                    Location from = around(feet, a, 1.4, 1.0), to = around(feet, a + Math.PI / 3, 1.4, 1.0);
                    Vector step = to.toVector().subtract(from.toVector()).multiply(0.25);
                    for (int k = 0; k < 4; k++) dust(from.clone().add(step.clone().multiply(k)), k == 0 ? s.light : s.main, 1f);
                }
                if (t % 8 == 0) ring(feet.clone().add(0, 0.15, 0), 1.6, 30, s.main, 1.2f);
            });
        }
    }

    void passive(Player p, Soul s) {
        Location feet = p.getLocation().add(0, 0.15, 0);
        switch (s) {
            case FROST -> snowflake(feet, 1.2, 0, s.light);
            case TUFT -> { ring(feet, 0.8, 14, s.main, 1f); puff(feet, Particle.WHITE_ASH, 12, 0.3, 0); }
            case DETERMINATION -> ring(feet, 1.2, 24, s.main, 1.3f);
            case SPEED -> puff(feet.clone().add(0, 0.8, 0), Particle.ELECTRIC_SPARK, 10, 0.35, 0.05);
            case LIFE -> { ring(feet, 0.8, 14, s.light, 1f); puff(feet.clone().add(0, 1, 0), Particle.HAPPY_VILLAGER, 8, 0.4, 0); }
            case TIDE -> puff(p.getEyeLocation(), Particle.BUBBLE_POP, 10, 0.25, 0.02);
            case FLAME -> { ring(feet, 0.8, 16, s.main, 1f); puff(feet, Particle.SMALL_FLAME, 6, 0.3, 0.02); }
            case WARD -> { ring(feet.clone().add(0, 0.9, 0), 0.9, 18, s.main, 1f); puff(feet.clone().add(0, 1, 0), Particle.END_ROD, 3, 0.3, 0.02); }
            case MANIPULATION -> { rise(p.getLocation(), s, 3); ring(feet, 0.9, 16, s.main, 1.2f); ring(feet.clone().add(0, 0.5, 0), 0.7, 12, s.light, 1f); puff(feet.clone().add(0, 1, 0), Particle.SOUL, 4, 0.3, 0.02); }
        }
    }

    /** Wind Charge style burst under the feet, with a short upward streak. */
    void doubleJump(Player p) {
        Location under = p.getLocation().add(0, -0.1, 0);
        under.getWorld().spawnParticle(Particle.GUST_EMITTER_SMALL, under, 1);
        puff(under, Particle.GUST, 3, 0.5, 0);
        for (int i = 0; i < n(20); i++) {
            double a = Math.PI * 2 * i / n(20);
            // A count of 0 turns the offsets into a direction, so these fly outward.
            under.getWorld().spawnParticle(Particle.CLOUD, under, 0, Math.cos(a), 0.05, Math.sin(a), 0.3);
        }
        follow(p, 8, (feet, t) -> {
            for (int k = 0; k < 3; k++) dust(around(feet, t * 0.7 + k * Math.PI * 2 / 3, 0.45, -0.2), Color.WHITE, 1.1f);
        });
    }

    void dashTrail(Player p, Soul s) {
        follow(p, 12, (feet, t) -> {
            Location c = feet.add(0, 1, 0);
            Vector f = p.getVelocity().lengthSquared() > 0.01 ? p.getVelocity().normalize() : c.getDirection();
            Vector right = f.getCrossProduct(Math.abs(f.getY()) > 0.95 ? new Vector(1, 0, 0) : new Vector(0, 1, 0)).normalize();
            Vector up = right.getCrossProduct(f).normalize();
            for (int i = 0; i < n(8); i++) {
                double a = Math.PI * 2 * i / n(8) + t * 0.5;
                dust(c.clone().add(right.clone().multiply(Math.cos(a) * 0.9)).add(up.clone().multiply(Math.sin(a) * 0.9)),
                        i % 2 == 0 ? Color.WHITE : s.main, 0.9f);
            }
            puff(c, Particle.CLOUD, 3, 0.15, 0.01);
            trail(c, s, f);
        });
    }

    void targetHit(Entity target, Soul s) {
        Location chest = target.getLocation().add(0, target.getHeight() * 0.6, 0);
        switch (s) {
            case FROST -> { snowflake(chest, 0.9, 0, s.main); puff(chest, Particle.SNOWFLAKE, 12, 0.3, 0.03); }
            case DETERMINATION -> { for (int i = 0; i < n(24); i++) dust(chest.clone().add(Math.random() - .5, Math.random() - .5, Math.random() - .5), s.light, 1.3f); }
            case TIDE -> { ring(chest, 0.9, 20, s.main, 1.1f); ring(chest, 1.5, 28, s.light, 0.9f); puff(chest, Particle.SPLASH, 40, 0.5, 0.1); }
            case FLAME -> puff(chest, Particle.FLAME, 12, 0.2, 0.04);
            default -> puff(chest, Particle.CRIT, 8, 0.2, 0.05);
        }
    }

    void wave(Location from, Location to, Soul s) {
        Vector step = to.toVector().subtract(from.toVector()).multiply(1.0 / 8);
        for (int i = 1; i <= 8; i++) {
            Location at = from.clone().add(step.clone().multiply(i));
            Bukkit.getScheduler().runTaskLater(plugin, () -> { ring(at, 0.55, 14, s.main, 1f); puff(at, Particle.SPLASH, 6, 0.2, 0); }, i);
        }
    }

    void fireTrail(Location at, int tick) {
        if (tick % 2 == 0) spr(at, Soul.FLAME, 1, 0.1, 0.01);
        puff(at, Particle.FLAME, 6, 0.12, 0.01);
        puff(at, Particle.SMOKE, 3, 0.1, 0.01);
        dust(at.clone().add(0, Math.sin(tick * 0.9) * 0.3, Math.cos(tick * 0.9) * 0.3), Color.fromRGB(0xFFC94D), 1.3f);
    }

    void explosion(Location at, Block hit) {
        at.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, at, 1);
        puff(at, Particle.FLAME, 60, 0.3, 0.22);
        puff(at, Particle.LARGE_SMOKE, 30, 0.9, 0.05);
        puff(at, Particle.LAVA, 12, 0.8, 0);
        if (hit != null && !hit.getType().isAir()) {
            at.getWorld().spawnParticle(Particle.BLOCK, at, n(50), 1, 0.5, 1, 0.2, hit.getBlockData());
        }
        for (int i = 1; i <= 5; i++) {
            double r = i * 0.7;
            Bukkit.getScheduler().runTaskLater(plugin, () -> ring(at, r, (int) (r * 10), Color.fromRGB(0xFF9638), 1.4f), i);
        }
    }

    /** Dark wave that travels out to the edge of the Dark Territory area. */
    void dread(Player p, double radius) {
        Color dark = Color.fromRGB(0x14202B), sick = Color.fromRGB(0x0E5A66);
        follow(p, 20, (feet, t) -> {
            double r = radius * (t + 1) / 20.0;
            int points = n((int) Math.min(120, 20 + r * 4));
            for (int i = 0; i < points; i++) {
                Location l = around(feet, Math.PI * 2 * i / points + t * 0.05, r, 0.4);
                l.getWorld().spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0,
                        new Particle.DustOptions(i % 3 == 0 ? sick : dark, 2.0f), true);
            }
            for (int k = 0; k < 4; k++) dust(around(feet, t * 0.45 + k * Math.PI / 2, 1.5 - t * 0.04, t * 0.14), dark, 1.8f);
            puff(feet.add(0, 1, 0), Particle.SCULK_SOUL, 2, 0.5, 0.02);
        });
    }

    /** Orbiting gem: coloured trail, plus a few motes streaming towards the player. */
    void orbitTrail(Location gem, Location chest, Soul s, int tick) {
        if (tick % 2 == 0) trail(gem, s, gem.toVector().subtract(chest.toVector()).normalize());
        if (tick % 6 == 0) spawnHelix(chest, s, tick);
        dust(gem, s.main, 1.3f);
        dust(gem.clone().add(0, 0.2, 0), s.light, 0.8f);
        dust(around(gem, tick * 0.6, 0.45, 0), s.light, 0.8f);
        if (tick % 3 == 0) {
            Vector step = chest.toVector().subtract(gem.toVector()).multiply(0.2);
            for (int i = 1; i < 5; i++) dust(gem.clone().add(step.clone().multiply(i)), s.main, 0.6f);
        }
        if (tick % 4 == 0) dust(around(chest, tick * 0.15, 1.2, -1.0 + (tick % 40) * 0.05), s.light, 1f);
    }

    /** Soft glowing aura on one of the orbiting Souls. */
    void gemAura(Location gem, Soul s, int tick, boolean strong) {
        if (tick % (strong ? 2 : 6) == 0) spr(around(gem, tick * 0.5, 0.4, Math.sin(tick * 0.3) * 0.2), s, 1, 0.02, 0);
        dust(gem, s.main, strong ? 1.6f : 1.1f);
        dust(around(gem, tick * 0.5, 0.35, Math.sin(tick * 0.3) * 0.2), s.light, 0.8f);
        if (strong) {
            puff(gem, Particle.END_ROD, 1, 0.12, 0.01);
            dust(around(gem, -tick * 0.7, 0.55, 0.1), s.light, 1.0f);
        }
    }

    /** A Soul that was not chosen dissolves into coloured motes. */
    void soulPoof(Location at, Soul s) {
        burst(at, s, 12);
        for (int i = 0; i < n(26); i++) {
            Vector v = new Vector(Math.random() - .5, Math.random() - .3, Math.random() - .5).normalize().multiply(0.25);
            at.getWorld().spawnParticle(Particle.DUST, at, 0, v.getX(), v.getY(), v.getZ(), 1,
                    new Particle.DustOptions(i % 3 == 0 ? s.light : s.main, 1.3f));
        }
        puff(at, Particle.END_ROD, 6, 0.2, 0.05);
    }

    // ---------------------------------------------------------------- Soul Reforger (every particle uses the Soul's own gem colours)

    private void tint(Location l, Soul s, float size, boolean light) {
        l.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, l, 1, 0, 0, 0, 0,
                new Particle.DustTransition(light ? s.light : s.main, light ? s.main : s.light, size));
    }

    /** Soft glow on a spinning Soul. */
    void reforgeAura(Location at, Soul s, int tick, boolean strong) {
        if (tick % 4 == 0) spr(around(at, -tick * 0.7, 0.5, Math.cos(tick * 0.3) * 0.25), s, 1, 0.02, 0);
        tint(at, s, strong ? 1.5f : 1.0f, false);
        tint(around(at, tick * 0.5, 0.35, Math.sin(tick * 0.3) * 0.2), s, 0.8f, true);
        if (strong) {
            tint(around(at, -tick * 0.7, 0.55, 0.1), s, 1.0f, false);
            tint(around(at, tick * 0.9 + Math.PI, 0.45, -0.1), s, 0.9f, true);
        }
    }

    /** The Soul cracks in two: a short spray of sparks in its colours. */
    void reforgeCrack(Location at, Soul s) {
        shatter(at, s, 10);
        for (int i = 0; i < n(18); i++) {
            tint(at.clone().add(Math.random() * 0.6 - 0.3, Math.random() * 0.8 - 0.4, Math.random() * 0.2 - 0.1), s, 1.1f, i % 2 == 0);
        }
    }

    /** Points spread evenly over a sphere. */
    private static Vector sphere(int i, int count) {
        double y = 1 - 2.0 * (i + 0.5) / count, r = Math.sqrt(1 - y * y), phi = i * Math.PI * (3 - Math.sqrt(5));
        return new Vector(Math.cos(phi) * r, y, Math.sin(phi) * r);
    }

    /** A small explosion: a coloured core flash, then two shells that expand outward over a few ticks. */
    void reforgeExplosion(Location at, Soul s) {
        Location c = at.clone();
        shatter(c, s, 22);
        for (int i = 0; i < n(6); i++) tint(c.clone().add(Math.random() * 0.2 - 0.1, Math.random() * 0.2 - 0.1, Math.random() * 0.2 - 0.1), s, 2.4f, i % 2 == 0);
        int count = n(26);
        for (int frame = 0; frame < 6; frame++) {
            final int f = frame;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                double radius = 0.15 + f * 0.17;
                for (int i = 0; i < count; i++) tint(c.clone().add(sphere(i, count).multiply(radius)), s, 1.3f - f * 0.1f, i % 3 == 0);
                if (f % 2 == 0) ring(c, radius * 1.15, 18, f % 4 == 0 ? s.main : s.light, 1.0f);
            }, frame);
        }
    }

    /** Subtle accents around the explosion that match the Soul's theme (still in its colours). */
    void reforgeTheme(Location at, Soul s) {
        Particle accent = switch (s) {
            case FROST -> Particle.SNOWFLAKE;
            case TUFT -> Particle.CLOUD;
            case DETERMINATION -> Particle.CRIMSON_SPORE;
            case SPEED -> Particle.ELECTRIC_SPARK;
            case LIFE -> Particle.HAPPY_VILLAGER;
            case TIDE -> Particle.BUBBLE_POP;
            case FLAME -> Particle.FLAME;
            case WARD -> Particle.SOUL_FIRE_FLAME;
            case MANIPULATION -> Particle.SOUL;
        };
        puff(at, accent, 10, 0.7, 0.03);
        spr(at, s, 6, 0.6, 0.02);
        for (int i = 0; i < n(16); i++) {
            tint(at.clone().add(Math.random() * 1.6 - 0.8, Math.random() * 1.2 - 0.6, Math.random() * 1.6 - 0.8), s, 0.9f, i % 2 == 0);
        }
    }

    /** A spinning Soul dissolves into motes of its own colour. */
    void reforgePoof(Location at, Soul s) {
        burst(at, s, 10);
        for (int i = 0; i < n(26); i++) {
            Vector v = new Vector(Math.random() - .5, Math.random() - .5, Math.random() - .5).normalize().multiply(Math.random() * 0.45);
            tint(at.clone().add(v), s, 1.2f, i % 3 == 0);
        }
        puff(at, switch (s) {
            case FROST -> Particle.SNOWFLAKE;
            case TUFT -> Particle.CLOUD;
            case DETERMINATION -> Particle.CRIMSON_SPORE;
            case SPEED -> Particle.ELECTRIC_SPARK;
            case LIFE -> Particle.HAPPY_VILLAGER;
            case TIDE -> Particle.BUBBLE_POP;
            case FLAME -> Particle.SMALL_FLAME;
            case WARD -> Particle.SOUL_FIRE_FLAME;
            case MANIPULATION -> Particle.SOUL;
        }, 3, 0.2, 0.02);
    }

    /** The chosen Soul bonds with the player: expanding rings and a burst, in the Soul's colours. */
    void reforgeAbsorb(Player p, Soul s) {
        follow(p, 14, (feet, t) -> {
            Location chest = feet.add(0, 1, 0);
            if (t == 0) implode(chest, s, 18);
            if (t % 3 == 0) rise(chest.clone().subtract(0, 1, 0), s, 2);
            double r = 0.2 + t * 0.16;
            ring(chest, r, (int) (12 + r * 8), t % 2 == 0 ? s.main : s.light, 1.3f);
            if (t == 0) for (int i = 0; i < n(60); i++) tint(chest.clone().add(sphere(i, n(60)).multiply(0.3 + Math.random() * 0.9)), s, 1.4f, i % 2 == 0);
        });
    }

    void absorb(Player p, Soul s) {
        follow(p, 14, (feet, t) -> {
            Location chest = feet.add(0, 1, 0);
            if (t == 0) implode(chest, s, 16);
            if (t % 4 == 0) spawnHelix(chest, s, t);
            double r = 0.2 + t * 0.16;
            ring(chest, r, (int) (12 + r * 8), t % 2 == 0 ? s.main : s.light, 1.3f);
            if (t == 0) {
                puff(chest, Particle.END_ROD, 30, 0.2, 0.15);
                for (int i = 0; i < n(60); i++) dust(chest.clone().add(Math.random() * 2 - 1, Math.random() * 2 - 1, Math.random() * 2 - 1), s.main, 1.4f);
            }
        });
    }

    /** Green ring that sweeps out to the Embrace radius, visible to everyone nearby. */
    void embraceRing(Player p, double radius) {
        Color green = Color.fromRGB(0x55E65A), lime = Color.fromRGB(0xC4FF5A);
        follow(p, 12, (feet, t) -> {
            double r = radius * (t + 1) / 12.0;
            ring(feet.clone().add(0, 0.15, 0), r, (int) Math.min(160, 24 + r * 12), t % 2 == 0 ? green : lime, 1.5f);
            if (t % 3 == 0) puff(feet.clone().add(0, 0.3, 0), Particle.HAPPY_VILLAGER, 8, Math.min(2.5, r * 0.5), 0);
        });
        puff(p.getLocation().add(0, 1, 0), Particle.COMPOSTER, 20, 0.6, 0.05);
    }

    /** A quiet pulse each second so the area stays readable while the effect runs. */
    void embracePulse(Player p, double radius) {
        ring(p.getLocation().add(0, 0.15, 0), radius, (int) Math.min(120, 20 + radius * 8), Color.fromRGB(0x55E65A), 1.2f);
    }

    /** The chain shooting out: a line of linked blue water particles growing from the caster's hand towards the target. */
    void chainTravel(Location from, Location to, double progress, int t) {
        drawChain(from, to, progress, t);
        from.getWorld().spawnParticle(Particle.SPLASH, from.clone().add(to.clone().subtract(from).toVector().multiply(progress)), 6, 0.1, 0.1, 0.1, 0.1);
    }

    /** The chain while pulling: connected to the target, with water wrapped around their body. */
    void chainPull(Location from, Location to, org.bukkit.entity.LivingEntity target, int t) {
        drawChain(from, to, 1.0, t);
        Location feet = target.getLocation();
        double h = Math.max(1.0, target.getHeight());
        Color deep = Color.fromRGB(0x1F4FBF), aqua = Color.fromRGB(0x3FE0E0);
        for (int k = 0; k < 2; k++) {
            double y = h * (0.25 + 0.5 * ((t * 0.07 + k * 0.5) % 1.0));
            ring(feet.clone().add(0, y, 0), 0.55, 12, k == 0 ? deep : aqua, 1.3f);
        }
        if (t % 3 == 0) puff(feet.clone().add(0, h * 0.5, 0), Particle.FALLING_WATER, 4, 0.3, 0);
    }

    /** Burst where the chain bites. */
    void chainConnect(org.bukkit.entity.LivingEntity target) {
        Location c = target.getLocation().add(0, target.getHeight() * 0.6, 0);
        puff(c, Particle.SPLASH, 40, 0.5, 0.3);
        puff(c, Particle.BUBBLE_POP, 16, 0.5, 0.05);
        ring(target.getLocation().add(0, 0.2, 0), 0.8, 24, Color.fromRGB(0x3FE0E0), 1.5f);
    }

    private void drawChain(Location from, Location to, double progress, int t) {
        org.bukkit.util.Vector dir = to.toVector().subtract(from.toVector());
        double length = dir.length() * progress;
        if (length < 0.1) return;
        org.bukkit.util.Vector unit = dir.clone().normalize();
        org.bukkit.util.Vector side = unit.clone().crossProduct(new org.bukkit.util.Vector(0, 1, 0));
        if (side.lengthSquared() < 1e-4) side = new org.bukkit.util.Vector(1, 0, 0);
        side.normalize();
        org.bukkit.util.Vector up = side.clone().crossProduct(unit).normalize();
        Color deep = Color.fromRGB(0x1F6FFF), aqua = Color.fromRGB(0x5CD6FF), pale = Color.fromRGB(0xBDF3FF);
        int links = (int) Math.max(2, length * 3);
        for (int i = 0; i <= links; i++) {
            double d = length * i / links;
            double wave = Math.sin(i * 0.9 + t * 0.7) * 0.08;
            Location p = from.clone().add(unit.clone().multiply(d)).add(side.clone().multiply(wave)).add(up.clone().multiply(Math.cos(i * 0.9 + t * 0.7) * 0.08));
            // Alternate "links": a bigger dark link, then a lighter one.
            dust(p, i % 2 == 0 ? deep : aqua, i % 2 == 0 ? 1.5f : 1.1f);
            if (i % 5 == 0) dust(p, pale, 0.9f);
        }
    }

    /** Green guardian-like particles: orbiting leaf motes and a rising ring around the healed friend. */
    void natureRestoration(Player target) {
        Color green = Color.fromRGB(0x55E65A), lime = Color.fromRGB(0xC4FF5A), deep = Color.fromRGB(0x1E9E4A);
        follow(target, 36, (feet, t) -> {
            double rise = (t % 24) * 0.09;
            for (int k = 0; k < 3; k++) {
                double a = t * 0.35 + k * Math.PI * 2 / 3;
                dust(around(feet, a, 1.0, rise), k == 0 ? lime : green, 1.3f);
                dust(around(feet, -a, 0.7, 1.9 - rise), deep, 1.1f);
            }
            if (t % 4 == 0) ring(feet.clone().add(0, 0.1 + (t % 24) * 0.08, 0), 0.9, 20, green, 1.1f);
            if (t % 6 == 0) puff(feet.clone().add(0, 1, 0), Particle.HAPPY_VILLAGER, 6, 0.5, 0);
            if (t == 0) puff(feet.clone().add(0, 1, 0), Particle.COMPOSTER, 14, 0.5, 0.05);
        });
    }

    /** Shown only to the Ward user: a pale beacon over every detected player. */
    void focusMark(Player viewer, Player target) {
        Color pale = Color.fromRGB(0xBFF4FF), violet = Color.fromRGB(0x7B3FD1);
        Location base = target.getLocation();
        for (int i = 0; i < 24; i++) {
            Location l = base.clone().add(0, i * 0.1, 0);
            viewer.spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0, new Particle.DustOptions(i % 2 == 0 ? pale : violet, 1.4f));
        }
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * 2 * i / 24;
            viewer.spawnParticle(Particle.DUST, base.clone().add(Math.cos(a) * 0.8, 0.1, Math.sin(a) * 0.8), 1, 0, 0, 0, 0,
                    new Particle.DustOptions(violet, 1.2f));
        }
        viewer.spawnParticle(Particle.END_ROD, base.clone().add(0, 2.3, 0), 4, 0.1, 0.1, 0.1, 0.01);
    }

    /** Expanding golden shockwave out to the slow radius. */
    void velocityBurst(Player p, double radius) {
        Color gold = Color.fromRGB(0xFFD700), pale = Color.fromRGB(0xFFF6B0);
        follow(p, 10, (feet, t) -> {
            double r = radius * (t + 1) / 10.0;
            ring(feet.clone().add(0, 0.2, 0), r, (int) Math.min(120, 16 + r * 8), t % 2 == 0 ? gold : pale, 1.5f);
            ring(feet.clone().add(0, 1.0, 0), r * 0.6, (int) Math.min(80, 12 + r * 5), pale, 1.2f);
            puff(feet.clone().add(0, 1, 0), Particle.ELECTRIC_SPARK, 10, Math.min(1.2, r * 0.3), 0.15);
        });
    }

    /** Water collapsing inwards on the target: converging rings, bubbles and splashes. */
    void undertowCrush(org.bukkit.entity.Entity target) {
        Color deep = Color.fromRGB(0x1F4FBF), aqua = Color.fromRGB(0x3FE0E0);
        World world = target.getWorld();
        new BukkitRunnable() {
            int t;
            @Override public void run() {
                if (t >= 12 || !target.isValid() || !target.getWorld().equals(world)) { cancel(); return; }
                Location feet = target.getLocation();
                double r = 2.2 - t * 0.16;
                for (int level = 0; level < 4; level++) {
                    ring(feet.clone().add(0, 0.2 + level * 0.55, 0), Math.max(0.3, r + level * 0.05), 22, level % 2 == 0 ? deep : aqua, 1.4f);
                }
                puff(feet.clone().add(0, 1, 0), Particle.BUBBLE_POP, 6, 0.5, 0.02);
                if (t % 3 == 0) puff(feet.clone().add(0, 1.8, 0), Particle.FALLING_WATER, 8, 0.4, 0);
                if (t == 11) puff(feet.clone().add(0, 1, 0), Particle.SPLASH, 40, 0.6, 0.3);
                t++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    void wardBreak(Player p) {
        Location c = p.getLocation().add(0, 1, 0);
        ring(c, 1.5, 32, Color.SILVER, 1f);
        puff(c, Particle.FIREWORK, 12, 0.7, 0.08);
    }

    void shattered(Player p) {
        Location c = p.getLocation().add(0, 1, 0);
        for (int i = 0; i < n(60); i++) dust(c.clone().add(Math.random() * 2 - 1, Math.random() * 2 - 1, Math.random() * 2 - 1),
                i % 2 == 0 ? Color.GRAY : Color.WHITE, 1.3f);
    }

    // ---------------------------------------------------------------- custom Soul particles (resource pack)
    //
    // A resource pack cannot add new particle types, only re-texture existing ones. Every Soul therefore owns ONE vanilla
    // particle type that the SoulsSMP resource pack replaces with the Soul's own pixel art (assets/minecraft/particles/*.json
    // -> assets/soulssmp/textures/particle/<soul>/). No other Soul spawns that type. Players without the pack simply see the
    // vanilla particle, so nothing breaks. Counts are small and scale with particles.custom-density.

    /** The vanilla particle type that the resource pack re-textures for this Soul. Keep in sync with make_particles.py. */
    static Particle spriteOf(Soul s) {
        return switch (s) {
            case FROST -> Particle.SNOWFLAKE;
            case FLAME -> Particle.SMALL_FLAME;
            case TIDE -> Particle.BUBBLE_POP;
            case TUFT -> Particle.WHITE_ASH;
            case LIFE -> Particle.HAPPY_VILLAGER;
            case WARD -> Particle.SCULK_SOUL;
            case DETERMINATION -> Particle.CRIMSON_SPORE;
            case SPEED -> Particle.ELECTRIC_SPARK;
            case MANIPULATION -> Particle.SOUL;
        };
    }

    private boolean customOn() { return plugin.getConfig().getBoolean("particles.custom", true); }

    /** Sprite count after the global and the custom-particle density are applied (never less than 1). */
    private int c(int base) {
        double density = Math.max(0, Math.min(2, plugin.getConfig().getDouble("particles.custom-density", 1.0)));
        return (int) Math.max(1, Math.round(n(base) * density));
    }

    /** A soft cloud of the Soul's sprites. */
    private void spr(Location l, Soul s, int count, double spread, double speed) {
        if (!customOn()) return;
        l.getWorld().spawnParticle(spriteOf(s), l, c(count), spread, spread, spread, speed);
    }

    /** One sprite that flies in a set direction (a count of 0 turns the offsets into a velocity). */
    private void fly(Location l, Soul s, double dx, double dy, double dz, double speed) {
        l.getWorld().spawnParticle(spriteOf(s), l, 0, dx, dy, dz, speed);
    }

    /** Floating around the player: two sprites orbit slowly, one rises from the feet and fades away. */
    private void ambientSprites(Player p, Soul s, long ticks) {
        if (!customOn()) return;
        Location feet = p.getLocation();
        double a = ticks / 24.0;                                   // half the speed of the dust orbit, so it reads as drifting
        double sway = Math.sin(ticks / 17.0) * 0.15;
        switch (s) {
            case TUFT -> fly(around(feet, a * 2, 0.9, 0.6 + sway), s, Math.cos(a * 2 + 1.6), 0.15, Math.sin(a * 2 + 1.6), 0.05);   // drifts in a spiral
            case SPEED -> fly(around(feet, a * 4, 0.7, 0.4), s, Math.cos(a * 4 + 1.6), 0, Math.sin(a * 4 + 1.6), 0.25);               // streaks round the body
            case FLAME -> fly(around(feet, a, 0.5, 0.2), s, 0, 1, 0, 0.04);                                                           // embers climb straight up
            case TIDE -> fly(around(feet, a, 0.8, 0.1), s, 0, 1, 0, 0.02);                                                            // droplets float slowly up
            case WARD -> fly(around(feet, -a, 0.8, 1.2), s, 0, 0.3, 0, 0.02);                                                         // wisps hang and curl the other way
            case MANIPULATION -> { flicker(around(feet, a, 0.85, 1.0 + sway), s); flicker(around(feet, a + Math.PI * 0.7, 0.85, 0.5 - sway), s); }  // flickers in and out of place
            default -> spr(around(feet, a, 0.85, 1.0 + sway), s, 1, 0.03, 0);
        }
        if (ticks % 30 == 0) rise(feet, s, 1);
    }

    private void flicker(Location at, Soul s) { spr(at, s, 1, 0.05, 0.01); }

    /** Sprites rise from the feet and fade away. */
    void rise(Location feet, Soul s, int count) {
        if (!customOn()) return;
        for (int i = 0; i < c(count); i++) {
            double a = Math.random() * Math.PI * 2, r = 0.3 + Math.random() * 0.5;
            fly(feet.clone().add(Math.cos(a) * r, 0.1, Math.sin(a) * r), s, 0, 1, 0, 0.03 + Math.random() * 0.03);
        }
    }

    /** A small burst when an ability fires: sprites fly outward in every direction. */
    void burst(Location at, Soul s, int count) {
        if (!customOn()) return;
        int total = c(count);
        for (int i = 0; i < total; i++) {
            Vector v = sphere(i, total);
            fly(at, s, v.getX(), v.getY() * 0.8, v.getZ(), 0.18 + (i % 3) * 0.05);
        }
    }

    /** Hard fragments for the Soul Reforger: faster, flatter and unevenly spread, so it reads as something breaking. */
    private void shatter(Location at, Soul s, int count) {
        if (!customOn()) return;
        int total = c(count);
        for (int i = 0; i < total; i++) {
            Vector v = sphere(i, total);
            double jitter = 0.7 + Math.random() * 0.6;
            fly(at, s, v.getX() * jitter, v.getY() * jitter * 0.6, v.getZ() * jitter, 0.28 + Math.random() * 0.12);
        }
    }

    /** Sprites that fly inwards (the Soul bonds with the player). */
    private void implode(Location centre, Soul s, int count) {
        if (!customOn()) return;
        int total = c(count);
        for (int i = 0; i < total; i++) {
            Vector v = sphere(i, total).multiply(1.4);
            Location from = centre.clone().add(v);
            fly(from, s, -v.getX(), -v.getY(), -v.getZ(), 0.1);
        }
    }

    /** Soul spawning: two sprite strands climb around the chest like a double helix. */
    private void spawnHelix(Location chest, Soul s, int tick) {
        if (!customOn()) return;
        for (int k = 0; k < 2; k++) {
            double a = tick * 0.35 + k * Math.PI;
            fly(around(chest, a, 0.8, -0.8 + (tick % 30) * 0.06), s, 0, 1, 0, 0.03);
        }
    }

    /** Movement trail: sprites are left behind and drift against the direction of travel. */
    void trail(Location at, Soul s, Vector heading) {
        if (!customOn()) return;
        Vector back = heading.clone().multiply(-1);
        for (int i = 0; i < c(2); i++) {
            Location l = at.clone().add(Math.random() * 0.5 - 0.25, Math.random() * 0.5 - 0.25, Math.random() * 0.5 - 0.25);
            fly(l, s, back.getX(), back.getY(), back.getZ(), 0.05 + Math.random() * 0.05);
        }
    }
}
