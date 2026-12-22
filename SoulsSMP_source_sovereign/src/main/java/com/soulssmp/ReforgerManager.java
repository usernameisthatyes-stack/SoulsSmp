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
import java.util.LinkedHashMap;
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
    private static final int EMERGE = 24, SPLIT = 22, PAUSE = 6;
    private static final int SPAWN_EVERY = 5, HOLD = 8, SLOW = 70, SELECT = 12, APPROACH = 26, VANISH_EVERY = 5, END_WAIT = 8;
    private static final double RADIUS = 2.4, HEIGHT = 1.1, FAST = 0.30, CRAWL = 0.045;
    private static final String[] DEFAULT_SHAPE = {"AEA", "DBD", "ANA"};
    private static final String SOUND = "block.respawn_anchor.charge";   // BLOCK_RESPAWN_ANCHOR_CHARGE

    private enum Phase { EMERGE, SPLIT, PAUSE, SPIN, SELECT, APPROACH, VANISH }

    private static final class Session {
        final Player player;
        final Soul from, to;
        final List<Soul> lineup;                         // order the Souls appear in; contains the winner exactly once
        final BukkitRunnable task;
        final Map<Soul, ItemDisplay> orbit = new LinkedHashMap<>();
        final List<Soul> vanishing = new ArrayList<>();
        Phase phase = Phase.EMERGE;
        int t, phaseTick, spinTick;
        double angle, chosenAngle;
        ItemDisplay main, left, right;
        Location lastMain;

        Session(Player player, Soul from, Soul to, List<Soul> lineup, BukkitRunnable task) {
            this.player = player; this.from = from; this.to = to; this.lineup = lineup; this.task = task;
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

    /** Why a reforge cannot start right now: null when it can, "" when it should fail silently. */
    private String blocker(Player p, PlayerData d) {
        if (isReforging(p) || d.reforgeTo != null) return "";
        if (p.isDead() || p.getGameMode() == GameMode.SPECTATOR || plugin.awakening.isAwakening(p)) return "";
        if (d.soul == null || !d.awakened) return "Your Soul must awaken before it can be reforged.";
        if (d.stage > 0) return "Restore your Soul with Soul Fragments before reforging it.";
        return null;
    }

    private void start(Player p, EquipmentSlot hand) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        String blocked = blocker(p, d);
        if (blocked != null) {
            if (!blocked.isEmpty()) Msg.bar(p, Msg.Kind.ERROR, d.stage > 0 ? "SOUL SHATTERED" : "NO SOUL", blocked);
            return;
        }
        ItemStack held = p.getInventory().getItem(hand);
        if (!plugin.items.isReforger(held)) return;
        // The book is spent right now, before anything else can happen.
        if (held.getAmount() > 1) held.setAmount(held.getAmount() - 1);
        else p.getInventory().setItem(hand, null);
        run(p, d);
    }

    /**
     * /reroll: the same reforge as the book (same checks, random roll and animation) without needing
     * or spending the item. Returns the reason it could not start, or null once it has started.
     */
    /**
     * Soul Sovereign reroll: exactly the same animation, sounds and result handling as /reroll and the Soul Reforger
     * (it is the same code), but the new Soul is always a different one. Returns an error text, or null when started.
     */
    String startForced(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        String blocked = blocker(p, d);
        if (blocked != null) return blocked.isEmpty() ? "A reforge or awakening is already in progress, or they cannot reroll right now." : blocked;
        run(p, d, true);
        return null;
    }

    String startCommand(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        String blocked = blocker(p, d);
        if (blocked != null) return blocked.isEmpty() ? "A reforge or awakening is already in progress, or you cannot use it right now." : blocked;
        run(p, d);
        return null;
    }

    private void run(Player p, PlayerData d) { run(p, d, false); }

    private void run(Player p, PlayerData d, boolean differentSoul) {
        Soul[] all = Soul.values();
        Soul to = all[ThreadLocalRandom.current().nextInt(all.length)];       // completely random, current Soul included
        while (differentSoul && all.length > 1 && to == d.soul) to = all[ThreadLocalRandom.current().nextInt(all.length)];
        int count = Math.max(3, Math.min(all.length, plugin.getConfig().getInt("reforger.animation.souls", all.length)));
        List<Soul> lineup = new ArrayList<>(List.of(all));
        lineup.remove(to);
        Collections.shuffle(lineup);
        lineup = new ArrayList<>(lineup.subList(0, count - 1));
        lineup.add(to);
        Collections.shuffle(lineup);                                          // the winner can appear at any point

        d.reforgeTo = to;                                                     // saved before the animation starts
        plugin.data.save(d);

        BukkitRunnable runner = new BukkitRunnable() {
            @Override public void run() { tick(p); }
        };
        sessions.put(p.getUniqueId(), new Session(p, d.soul, to, lineup, runner));
        runner.runTaskTimer(plugin, 1L, 1L);
    }

    // ---------------------------------------------------------------- animation

    private void sound(Player p, float pitch) { plugin.sounds.play(p, SOUND, pitch); }

    private ItemDisplay spawn(Player p, ItemStack item, Soul soul, Location at) {
        return p.getWorld().spawn(at, ItemDisplay.class, display -> {
            display.setItemStack(item);
            display.setPersistent(false);                  // never saved with the world
            display.setTeleportDuration(2);
            display.setBrightness(new Display.Brightness(15, 15));
            display.setGlowing(true);
            display.setGlowColorOverride(soul.main);
            display.setViewRange(1.5f);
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

    private static double clamp01(double v) { return Math.max(0, Math.min(1, v)); }

    private void removeAll(Session s) {
        for (ItemDisplay d : new ItemDisplay[]{s.main, s.left, s.right}) if (d != null) d.remove();
        s.orbit.values().forEach(ItemDisplay::remove);
        s.orbit.clear();
    }

    private boolean wrongWorld(Session s, Player p) {
        if (s.main != null && !s.main.getWorld().equals(p.getWorld())) return true;
        for (ItemDisplay d : s.orbit.values()) if (!d.getWorld().equals(p.getWorld())) return true;
        return false;
    }

    private void tick(Player p) {
        Session s = sessions.get(p.getUniqueId());
        if (s == null) return;
        if (!p.isOnline() || p.isDead() || wrongWorld(s, p)) { finish(p, false); return; }
        s.t++;
        s.phaseTick++;
        Location feet = p.getLocation();                    // the player is never moved, lifted or frozen
        double yaw = Math.toRadians(feet.getYaw());
        Vector fwd = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        Vector right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));     // the player's own right-hand side
        Location torso = feet.clone().add(0, 1.1, 0);
        Location hold = torso.clone().add(fwd.clone().multiply(0.8)).add(0, 0.3, 0);
        float faceYaw = feet.getYaw() + 180f;               // front of the piece faces the player

        switch (s.phase) {
            case EMERGE -> {
                if (s.main == null) {
                    s.main = spawn(p, plugin.items.soul(s.from, 0), s.from, torso);
                    sound(p, 0.8f);                                       // the Soul appears
                }
                double k = clamp01((double) s.phaseTick / EMERGE);
                double ease = 1 - (1 - k) * (1 - k);
                Location at = torso.clone().add(fwd.clone().multiply(0.8 * ease)).add(0, 0.3 * ease, 0);
                at.setYaw(faceYaw);
                at.setPitch(0);
                shape(s.main, (float) (0.05 + 0.85 * ease), 0f);
                s.main.teleport(at);
                if (s.t % 2 == 0) plugin.particles.reforgeAura(at, s.from, s.t, k > 0.6);
                s.lastMain = at;
                if (s.phaseTick >= EMERGE) next(s, Phase.SPLIT);
            }
            case SPLIT -> {
                if (s.left == null) {                                      // the Soul breaks in two
                    Location at = s.lastMain == null ? hold.clone() : s.lastMain.clone();
                    at.setYaw(faceYaw);
                    s.main.remove();
                    s.main = null;
                    s.left = spawn(p, half(s.from, true), s.from, at);     // left half of the picture
                    s.right = spawn(p, half(s.from, false), s.from, at);   // right half of the picture
                    plugin.particles.reforgeCrack(at, s.from);
                }
                double k = clamp01((double) s.phaseTick / SPLIT);
                double spread = 0.05 + 0.8 * k;
                double drop = 0.2 * k * k;
                // The left half moves to the player's left, the right half to the player's right: outward, away from the cut.
                Location a = hold.clone().add(right.clone().multiply(-spread)).add(0, -drop, 0);
                Location b = hold.clone().add(right.clone().multiply(spread)).add(0, -drop, 0);
                a.setYaw(faceYaw); b.setYaw(faceYaw);
                a.setPitch(0); b.setPitch(0);
                shape(s.left, (float) (0.9 - 0.12 * k), (float) (0.45 * k));      // tops lean outward
                shape(s.right, (float) (0.9 - 0.12 * k), (float) (-0.45 * k));
                s.left.teleport(a);
                s.right.teleport(b);
                if (s.t % 2 == 0) {
                    plugin.particles.reforgeAura(a, s.from, s.t, false);
                    plugin.particles.reforgeAura(b, s.from, s.t, false);
                }
                if (s.phaseTick >= SPLIT) {                                // a small, Soul-coloured explosion
                    plugin.particles.reforgeExplosion(a, s.from);
                    plugin.particles.reforgeExplosion(b, s.from);
                    plugin.particles.reforgeTheme(hold, s.from);
                    s.left.remove();
                    s.right.remove();
                    s.left = s.right = null;
                    sound(p, 0.7f);                                        // the Soul disappears
                    next(s, Phase.PAUSE);
                }
            }
            case PAUSE -> {
                if (s.phaseTick >= PAUSE) next(s, Phase.SPIN);
            }
            case SPIN -> {
                s.spinTick++;
                int n = s.lineup.size();
                // New Souls appear one by one, evenly spaced, and keep spinning.
                int due = Math.min(n, 1 + (s.spinTick - 1) / SPAWN_EVERY);
                while (s.orbit.size() < due) {
                    int i = s.orbit.size();
                    Soul soul = s.lineup.get(i);
                    s.orbit.put(soul, spawn(p, plugin.items.soul(soul, 0), soul, orbitPoint(feet, s.angle + offset(i, n), RADIUS, s.t)));
                    sound(p, 0.8f + 0.06f * i);                            // a Soul appears
                }
                int allAt = (n - 1) * SPAWN_EVERY + 1;
                // Fast at first, then an ease-out slowdown.
                double u = clamp01((double) (s.spinTick - allAt - HOLD) / SLOW);
                s.angle += CRAWL + (FAST - CRAWL) * Math.pow(1 - u, 2);
                spinAll(s, feet, null);
                if (u >= 1) next(s, Phase.SELECT);
            }
            case SELECT -> {
                s.angle += CRAWL;
                double k = clamp01((double) s.phaseTick / SELECT);
                spinAll(s, feet, s.to);
                for (var e : s.orbit.entrySet()) {                         // the winner swells, the rest dim
                    shape(e.getValue(), (float) (e.getKey() == s.to ? 0.9 + 0.4 * k : 0.9 - 0.2 * k), 0f);
                }
                plugin.particles.reforgeAura(s.orbit.get(s.to).getLocation(), s.to, s.t, true);
                if (s.phaseTick >= SELECT) {
                    s.chosenAngle = s.angle + offset(s.lineup.indexOf(s.to), s.lineup.size());
                    next(s, Phase.APPROACH);
                }
            }
            case APPROACH -> {
                s.angle += CRAWL;
                double k = clamp01((double) s.phaseTick / APPROACH);
                s.chosenAngle += CRAWL + 0.4 * k;                            // spirals faster as it nears
                spinAll(s, feet, s.to);
                ItemDisplay win = s.orbit.get(s.to);
                Location at = orbitPoint(feet, s.chosenAngle, RADIUS * (1 - k * k) + 0.25, s.t);
                at.setY(feet.getY() + HEIGHT + (1.0 - HEIGHT) * k);
                win.teleport(at);
                shape(win, (float) (1.3 - 0.3 * k), 0f);
                plugin.particles.reforgeAura(at, s.to, s.t, true);
                if (s.phaseTick >= APPROACH) {
                    win.remove();
                    s.orbit.remove(s.to);
                    apply(p, true);                                         // the new Soul is assigned right here
                    plugin.particles.reforgeAbsorb(p, s.to);
                    sound(p, 1.3f);                                         // the chosen Soul disappears into the player
                    s.vanishing.addAll(s.orbit.keySet());
                    next(s, Phase.VANISH);
                }
            }
            case VANISH -> {
                s.angle += CRAWL;
                spinAll(s, feet, null);
                if (!s.vanishing.isEmpty() && (s.phaseTick - 1) % VANISH_EVERY == 0) {
                    Soul gone = s.vanishing.remove(0);                     // the rest leave one by one
                    ItemDisplay d = s.orbit.remove(gone);
                    plugin.particles.reforgePoof(d.getLocation(), gone);
                    d.remove();
                    sound(p, 1.0f - 0.04f * s.vanishing.size());           // a Soul disappears
                }
                if (s.vanishing.isEmpty() && s.orbit.isEmpty() && s.phaseTick > END_WAIT + VANISH_EVERY) finish(p, true);
            }
        }
    }

    private static double offset(int index, int count) { return index * Math.PI * 2 / count; }

    private Location orbitPoint(Location feet, double angle, double radius, int t) {
        Location at = feet.clone().add(Math.cos(angle) * radius, HEIGHT + Math.sin(t * 0.1 + angle) * 0.1, Math.sin(angle) * radius);
        at.setYaw((float) Math.toDegrees(-angle) + 90);
        at.setPitch(0);
        return at;
    }

    /** Moves every spinning Soul to its place on the circle. skip: one Soul that is positioned elsewhere. */
    private void spinAll(Session s, Location feet, Soul skip) {
        int n = s.lineup.size();
        for (var e : s.orbit.entrySet()) {
            if (e.getKey() == skip && s.phase == Phase.APPROACH) continue;
            int i = s.lineup.indexOf(e.getKey());
            Location at = orbitPoint(feet, s.angle + offset(i, n), RADIUS, s.t);
            ItemDisplay d = e.getValue();
            d.teleport(at);
            if (s.phase == Phase.SPIN) shape(d, (float) (0.9 * clamp01((s.spinTick - i * SPAWN_EVERY) / 6.0)), 0f);   // grows in
            if (s.t % 2 == 0) plugin.particles.reforgeAura(at, e.getKey(), s.t + i, false);
        }
    }

    // ---------------------------------------------------------------- result

    /**
     * Ends the animation (if one is running) and makes the stored result real. Safe to call at any time.
     * For a player who is dead or leaving only the saved data changes; the items sync when they are back.
     * animationDone: true when the animation played to the end (adds the glow and the chat message).
     * The Soul itself is assigned the moment the chosen one enters the player, before the others vanish.
     */
    void finish(Player p, boolean animationDone) {
        Session s = sessions.remove(p.getUniqueId());
        Soul shown = null;
        if (s != null) {
            s.task.cancel();
            removeAll(s);
            shown = s.to;
        }
        boolean live = p.isOnline() && !p.isDead() && !quitting.contains(p.getUniqueId());
        apply(p, live);                      // normally already done when the Soul entered the player
        if (animationDone && live && shown != null) {
            plugin.glow.glow(p, shown.glow, 60);
            Msg.send(p, Msg.Kind.SHARD, "SOUL REFORGED", "Your Soul is now " + shown.mini() + ".");
        }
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
        apply(p, false);
        Msg.send(p, Msg.Kind.SHARD, "SOUL REFORGED", "Your reforge finished while you were away. Your Soul is now " + to.mini() + ".");
    }

    private void apply(Player p, boolean live) {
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
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void died(PlayerDeathEvent e) {
        if (isReforging(e.getEntity()) || plugin.data.get(e.getEntity().getUniqueId()).reforgeTo != null) finish(e.getEntity(), false);
    }
}
