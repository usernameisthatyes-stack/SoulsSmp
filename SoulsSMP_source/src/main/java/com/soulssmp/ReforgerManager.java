package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The Soul Reforger: a one-use book. Right-click and the player's Soul splits apart and is replaced by a
 * completely random one (any of the eight, the current one included).
 *
 * Safety: the book is removed in the same tick as the click, and the result is stored in the player's data
 * (PlayerData.reforgeTo) before the animation starts, so a quit, death, crash or reload can never lose the book
 * or leave the player without their new Soul. Soul Shards, abilities and cooldowns are never touched.
 */
final class ReforgerManager implements Listener {
    private static final int EMERGE = 30, SPLIT = 26, PAUSE = 8, SHOW = 16, GAP = 4, FINAL_ORBIT = 18, FINAL_APPROACH = 26, TEASERS = 4;
    private static final String[] DEFAULT_SHAPE = {"AEA", "DBD", "ANA"};
    private static final String SOUND = "block.respawn_anchor.charge";   // BLOCK_RESPAWN_ANCHOR_CHARGE

    private enum Phase { EMERGE, SPLIT, PAUSE, SHOW, GAP, FINAL }

    private static final class Session {
        final Player player;
        final Soul from, to;
        final List<Soul> teasers;
        final BukkitRunnable task;
        Phase phase = Phase.EMERGE;
        int t, phaseTick, index;
        double angle;
        ItemDisplay main, left, right, orbit;
        Location lastMain;

        Session(Player player, Soul from, Soul to, List<Soul> teasers, BukkitRunnable task) {
            this.player = player; this.from = from; this.to = to; this.teasers = teasers; this.task = task;
        }
    }

    private final SoulsPlugin plugin;
    private final NamespacedKey recipeKey;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Material[] grid = new Material[9];     // the recipe as shown in /soulsrecipe
    private boolean recipeActive;

    ReforgerManager(SoulsPlugin plugin) {
        this.plugin = plugin;
        recipeKey = new NamespacedKey(plugin, "soul_reforger");
    }

    boolean isReforging(Player p) { return sessions.containsKey(p.getUniqueId()); }

    // ---------------------------------------------------------------- recipe

    Material[] recipeGrid() { return grid.clone(); }

    boolean recipeActive() { return recipeActive; }

    void unregister() {
        Bukkit.removeRecipe(recipeKey);
        recipeActive = false;
    }

    /** Reads reforger.recipe from the config (falling back to the default) and registers it. */
    void loadRecipe() {
        unregister();
        Arrays.fill(grid, null);
        var cfg = plugin.getConfig();
        List<String> shape = new ArrayList<>(cfg.getStringList("reforger.recipe.shape"));
        Map<Character, Material> ing = new HashMap<>();
        ConfigurationSection sec = cfg.getConfigurationSection("reforger.recipe.ingredients");
        if (sec != null) {
            for (String k : sec.getKeys(false)) {
                Material m = Material.matchMaterial(sec.getString(k, ""));
                if (k.length() == 1 && k.charAt(0) != ' ' && m != null && m.isItem() && !m.isAir()) ing.put(k.charAt(0), m);
            }
        }
        if (!validShape(shape, ing)) {
            if (!shape.isEmpty() || sec != null) plugin.getLogger().warning("reforger.recipe in config.yml is invalid; using the default recipe.");
            shape = List.of(DEFAULT_SHAPE);
            ing = new HashMap<>(Map.of('A', Material.AMETHYST_SHARD, 'E', Material.ENDER_EYE, 'D', Material.DIAMOND,
                    'B', Material.BOOK, 'N', Material.NETHER_STAR));
        }
        int width = shape.stream().mapToInt(String::length).max().orElse(3);
        List<String> rows = new ArrayList<>();
        for (String row : shape) rows.add(row + " ".repeat(width - row.length()));
        for (int r = 0; r < rows.size(); r++) {
            for (int c = 0; c < width; c++) grid[r * 3 + c] = ing.get(rows.get(r).charAt(c));
        }
        if (!cfg.getBoolean("reforger.recipe.enabled", true)) return;
        try {
            ShapedRecipe recipe = new ShapedRecipe(recipeKey, plugin.items.reforger());
            recipe.shape(rows.toArray(String[]::new));
            for (var entry : ing.entrySet()) {
                if (rows.stream().anyMatch(row -> row.indexOf(entry.getKey()) >= 0)) {
                    recipe.setIngredient(entry.getKey(), new RecipeChoice.MaterialChoice(entry.getValue()));
                }
            }
            Bukkit.addRecipe(recipe);
            recipeActive = true;
            Bukkit.getOnlinePlayers().forEach(p -> p.discoverRecipe(recipeKey));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            plugin.getLogger().warning("Could not register the Soul Reforger recipe: " + ex.getMessage());
            Arrays.fill(grid, null);
        }
    }

    private static boolean validShape(List<String> shape, Map<Character, Material> ing) {
        if (shape.isEmpty() || shape.size() > 3) return false;
        boolean any = false;
        for (String row : shape) {
            if (row.isEmpty() || row.length() > 3) return false;
            for (char ch : row.toCharArray()) {
                if (ch == ' ') continue;
                if (!ing.containsKey(ch)) return false;
                any = true;
            }
        }
        return any;
    }

    @EventHandler
    public void join(org.bukkit.event.player.PlayerJoinEvent e) {
        if (recipeActive) e.getPlayer().discoverRecipe(recipeKey);
    }

    // ---------------------------------------------------------------- activation

    @EventHandler(priority = EventPriority.HIGH)
    public void use(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (e.getHand() == null || !plugin.items.isReforger(e.getItem()) || e.useItemInHand() == Event.Result.DENY) return;
        Player p = e.getPlayer();
        // Chests, doors and the like still open normally unless the player sneaks.
        if (e.getClickedBlock() != null && e.getClickedBlock().getType().isInteractable() && !p.isSneaking()) return;
        e.setCancelled(true);                       // never behaves like a vanilla knowledge book
        if (!plugin.abilities.claimClick(p)) return;
        start(p, e.getHand());
    }

    private void start(Player p, EquipmentSlot hand) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (isReforging(p) || d.reforgeTo != null) return;
        if (p.isDead() || p.getGameMode() == GameMode.SPECTATOR || plugin.awakening.isAwakening(p)) return;
        if (d.soul == null || !d.awakened) {
            Msg.bar(p, Msg.Kind.ERROR, "NO SOUL", "Your Soul must awaken before it can be reforged.");
            return;
        }
        if (d.stage > 0) {
            Msg.bar(p, Msg.Kind.ERROR, "SOUL SHATTERED", "Restore your Soul with Soul Shards before reforging it.");
            return;
        }
        ItemStack held = p.getInventory().getItem(hand);
        if (!plugin.items.isReforger(held)) return;
        // The book is spent right now, before anything else can happen.
        if (held.getAmount() > 1) held.setAmount(held.getAmount() - 1);
        else p.getInventory().setItem(hand, null);

        Soul[] all = Soul.values();
        Soul to = all[ThreadLocalRandom.current().nextInt(all.length)];       // completely random, current Soul included
        List<Soul> pool = new ArrayList<>(List.of(all));
        pool.remove(to);
        Collections.shuffle(pool);
        List<Soul> teasers = new ArrayList<>(pool.subList(0, TEASERS));       // never all eight at once

        d.reforgeTo = to;                                                     // saved before the animation starts
        plugin.data.save(d);

        BukkitRunnable runner = new BukkitRunnable() {
            @Override public void run() { tick(p); }
        };
        sessions.put(p.getUniqueId(), new Session(p, d.soul, to, teasers, runner));
        runner.runTaskTimer(plugin, 1L, 1L);
    }

    // ---------------------------------------------------------------- animation

    private void sound(Player p, float pitch) { plugin.sounds.play(p, SOUND, pitch); }

    private ItemDisplay spawn(Player p, ItemStack item, Soul soul, Location at, boolean billboard) {
        return p.getWorld().spawn(at, ItemDisplay.class, display -> {
            display.setItemStack(item);
            display.setPersistent(false);                  // never saved with the world
            display.setTeleportDuration(2);
            display.setBrightness(new Display.Brightness(15, 15));
            display.setGlowing(true);
            display.setGlowColorOverride(soul.main);
            display.setViewRange(1.5f);
            if (billboard) display.setBillboard(Display.Billboard.VERTICAL);
            shape(display, 0.05f, 0f);
        });
    }

    private static void shape(ItemDisplay d, float scale, float roll) {
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(2);
        d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(roll, 0, 0, 1), new Vector3f(scale, scale, scale), new AxisAngle4f()));
    }

    private ItemStack half(Soul soul, boolean first) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey("soulssmp", soul.id() + (first ? "_half_a" : "_half_b")));
        item.setItemMeta(meta);
        return item;
    }

    private void next(Session s, Phase phase) {
        s.phase = phase;
        s.phaseTick = 0;
    }

    private void tick(Player p) {
        Session s = sessions.get(p.getUniqueId());
        if (s == null) return;
        if (!p.isOnline() || p.isDead() || (s.main != null && !s.main.getWorld().equals(p.getWorld()))
                || (s.orbit != null && !s.orbit.getWorld().equals(p.getWorld()))) {
            finish(p, false);
            return;
        }
        s.t++;
        s.phaseTick++;
        Location feet = p.getLocation();                    // the player is never moved, lifted or frozen
        double yaw = Math.toRadians(feet.getYaw());
        Vector fwd = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        Vector right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));
        Location torso = feet.clone().add(0, 1.1, 0);
        Location hold = torso.clone().add(fwd.clone().multiply(0.8)).add(0, 0.3, 0);

        switch (s.phase) {
            case EMERGE -> {
                if (s.main == null) {
                    s.main = spawn(p, plugin.items.soul(s.from, 0), s.from, torso, true);
                    sound(p, 0.8f);                                       // the Soul appears
                }
                double k = Math.min(1, (double) s.phaseTick / EMERGE);
                double ease = 1 - (1 - k) * (1 - k);
                Location at = torso.clone().add(fwd.clone().multiply(0.8 * ease)).add(0, 0.3 * ease, 0);
                shape(s.main, (float) (0.05 + 0.85 * ease), 0f);
                s.main.teleport(at);
                if (s.t % 2 == 0) plugin.particles.gemAura(at, s.from, s.t, k > 0.6);
                s.lastMain = at;
                if (s.phaseTick >= EMERGE) next(s, Phase.SPLIT);
            }
            case SPLIT -> {
                if (s.left == null) {                                      // the Soul breaks in two
                    Location at = s.lastMain == null ? hold : s.lastMain;
                    s.main.remove();
                    s.main = null;
                    s.left = spawn(p, half(s.from, true), s.from, at, true);
                    s.right = spawn(p, half(s.from, false), s.from, at, true);
                    plugin.particles.reforgeCrack(at, s.from);
                }
                double k = Math.min(1, (double) s.phaseTick / SPLIT);
                double spread = 0.05 + 0.8 * k;
                double drop = 0.2 * k * k;
                Location a = hold.clone().add(right.clone().multiply(-spread)).add(0, -drop, 0);
                Location b = hold.clone().add(right.clone().multiply(spread)).add(0, -drop, 0);
                shape(s.left, (float) (0.9 - 0.15 * k), (float) (0.6 * k));
                shape(s.right, (float) (0.9 - 0.15 * k), (float) (-0.6 * k));
                s.left.teleport(a);
                s.right.teleport(b);
                if (s.t % 2 == 0) {
                    plugin.particles.gemAura(a, s.from, s.t, false);
                    plugin.particles.gemAura(b, s.from, s.t, false);
                }
                if (s.phaseTick >= SPLIT) {                                // both pieces vanish in a small explosion
                    plugin.particles.reforgeBurst(a, s.from);
                    plugin.particles.reforgeBurst(b, s.from);
                    s.left.remove();
                    s.right.remove();
                    s.left = s.right = null;
                    sound(p, 0.7f);                                        // the Soul disappears
                    next(s, Phase.PAUSE);
                }
            }
            case PAUSE -> {
                if (s.phaseTick >= PAUSE) next(s, Phase.SHOW);
            }
            case SHOW -> {
                Soul teaser = s.teasers.get(s.index);
                if (s.orbit == null) {                                     // exactly one new Soul at a time
                    s.orbit = spawn(p, plugin.items.soul(teaser, 0), teaser, orbitAt(s, feet, 1.7, 1.1), false);
                    sound(p, 0.9f + 0.1f * s.index);                       // a Soul appears
                }
                s.angle += 0.3;
                double k = Math.min(1, s.phaseTick / 4.0);
                shape(s.orbit, (float) (0.9 * k), 0f);
                orbit(s, p, teaser, 1.7, false);
                if (s.phaseTick >= SHOW) {
                    plugin.particles.soulPoof(s.orbit.getLocation(), teaser);
                    s.orbit.remove();
                    s.orbit = null;
                    sound(p, 0.9f + 0.1f * s.index);                       // a Soul disappears
                    s.index++;
                    next(s, Phase.GAP);
                }
            }
            case GAP -> {
                if (s.phaseTick >= GAP) next(s, s.index < s.teasers.size() ? Phase.SHOW : Phase.FINAL);
            }
            case FINAL -> {
                if (s.orbit == null) {
                    s.orbit = spawn(p, plugin.items.soul(s.to, 0), s.to, orbitAt(s, feet, 1.9, 1.1), false);
                    sound(p, 1.1f);                                        // the new Soul appears
                }
                double radius = 1.9, speed = 0.3;
                if (s.phaseTick > FINAL_ORBIT) {
                    double k = Math.min(1, (double) (s.phaseTick - FINAL_ORBIT) / FINAL_APPROACH);
                    radius = 1.9 * (1 - k * k) + 0.25;
                    speed = 0.3 + 0.25 * k;
                }
                s.angle += speed;
                shape(s.orbit, (float) (0.9 * Math.min(1, s.phaseTick / 4.0)), 0f);
                orbit(s, p, s.to, radius, true);
                if (s.phaseTick >= FINAL_ORBIT + FINAL_APPROACH) {
                    s.orbit.remove();
                    s.orbit = null;
                    plugin.particles.absorb(p, s.to);                      // the new Soul bonds
                    sound(p, 1.4f);                                        // the Soul disappears into the player
                    finish(p, true);
                }
            }
        }
    }

    private Location orbitAt(Session s, Location feet, double radius, double height) {
        double a = s.angle;
        Location at = feet.clone().add(Math.cos(a) * radius, height + Math.sin(s.t * 0.12) * 0.1, Math.sin(a) * radius);
        at.setYaw((float) Math.toDegrees(-a) + 90);
        at.setPitch(0);
        return at;
    }

    private void orbit(Session s, Player p, Soul soul, double radius, boolean strong) {
        Location at = orbitAt(s, p.getLocation(), radius, 1.1);
        s.orbit.teleport(at);
        if (s.t % 2 == 0) plugin.particles.gemAura(at, soul, s.t, strong);
    }

    // ---------------------------------------------------------------- result

    /**
     * Ends the animation (if one is running) and makes the stored result real. Safe to call at any time.
     * For a player who is dead or leaving only the saved data changes; the items sync when they are back.
     * animationDone: true when the animation played to the end (adds the glow and the chat message).
     */
    void finish(Player p, boolean animationDone) {
        Session s = sessions.remove(p.getUniqueId());
        if (s != null) {
            s.task.cancel();
            for (ItemDisplay d : new ItemDisplay[]{s.main, s.left, s.right, s.orbit}) if (d != null) d.remove();
        }
        apply(p, p.isOnline() && !p.isDead() && !quitting.contains(p.getUniqueId()), animationDone);
    }

    private final java.util.Set<UUID> quitting = new java.util.HashSet<>();

    /** Quit handler: the result is saved, nothing else touches a player who is leaving. */
    void quit(Player p) {
        quitting.add(p.getUniqueId());
        try { finish(p, false); } finally { quitting.remove(p.getUniqueId()); }
    }

    /** Run on join: finishes a reforge that was interrupted by a crash or a disconnect. */
    void recover(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.reforgeTo == null || isReforging(p)) return;
        Soul to = d.reforgeTo;
        apply(p, false, false);
        Msg.send(p, Msg.Kind.SHARD, "SOUL REFORGED", "Your reforge finished while you were away. Your Soul is now " + to.mini() + ".");
    }

    private void apply(Player p, boolean live, boolean celebrate) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        Soul to = d.reforgeTo;
        if (to == null) return;
        d.reforgeTo = null;
        if (live) plugin.passives.clear(p);
        d.soul = to;
        d.strikeArmed = false;               // as with any Soul change; shards and cooldowns are not touched
        d.wardUntil = 0;
        d.surgeLeft = 0;
        plugin.data.save(d);
        if (!live) return;
        plugin.items.sync(p);
        plugin.passives.refresh(p);
        if (celebrate) {
            plugin.glow.glow(p, to.glow, 60);
            Msg.send(p, Msg.Kind.SHARD, "SOUL REFORGED", "Your Soul is now " + to.mini() + ".");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void died(PlayerDeathEvent e) {
        if (isReforging(e.getEntity()) || plugin.data.get(e.getEntity().getUniqueId()).reforgeTo != null) finish(e.getEntity(), false);
    }
}
