package com.soulssmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Soul Sovereign form. While a player is in it:
 * <ul>
 *   <li>everyone else can no longer see the player (model, armor, held items and nametag are all gone: the player entity is
 *       hidden from them with Player#hideEntity) and sees a floating, glowing energy star instead (an ItemDisplay
 *       with a CENTER billboard showing the resource pack's flat sprite, so it always faces each viewer's own camera);</li>
 *   <li>the Sovereign still sees the star, in third person, because the display is never hidden from them;</li>
 *   <li>movement and controls are completely normal, only the look changes;</li>
 *   <li>Normal and Anger can be switched at any time without restarting anything.</li>
 * </ul>
 * Everything spawned (displays, fragments, the item, hidden state, invisibility) is tracked per form and removed by
 * {@link #stop}, which death, quit, world change, command and plugin shutdown all call.
 */
final class SovereignManager implements Listener {
    enum Mode {
        NORMAL, ANGER;
        String label() { return this == NORMAL ? "Normal" : "Anger"; }
    }

    private static final class Fragment {
        final TextDisplay display;
        int age;
        Fragment(TextDisplay display) { this.display = display; }
    }

    private static final class Form {
        final UUID id;
        Mode mode = Mode.NORMAL;
        ItemDisplay star, circle;
        final List<Fragment> fragments = new ArrayList<>();
        boolean wasInvisible;
        Location last;
        long tick;
        Form(UUID id) { this.id = id; }
    }

    private final SoulsPlugin plugin;
    private final NamespacedKey itemKey, hiddenKey;
    private final Map<UUID, Form> forms = new HashMap<>();
    private BukkitTask loop;

    SovereignManager(SoulsPlugin plugin) {
        this.plugin = plugin;
        this.itemKey = new NamespacedKey(plugin, "sovereign_item");
        this.hiddenKey = new NamespacedKey(plugin, "sovereign_invisible");
    }

    private double cfg(String path, double def) { return plugin.getConfig().getDouble("sovereign." + path, def); }

    private boolean flag(String path, boolean def) { return plugin.getConfig().getBoolean("sovereign." + path, def); }

    // ---------------------------------------------------------------- permissions

    /** Personal use follows the plugin's admin permission, or the dedicated soulssmp.sovereign permission. */
    static boolean canUse(CommandSender s) {
        return !(s instanceof Player p) || SoulsPlugin.isAdmin(p) || p.hasPermission("soulssmp.sovereign");
    }

    /** Controlling somebody else's form is for operators only. */
    static boolean isOperator(CommandSender s) {
        return !(s instanceof Player p) || p.isOp() || p.hasPermission("soulssmp.admin");
    }

    boolean isSovereign(Player p) { return forms.containsKey(p.getUniqueId()); }

    Mode mode(Player p) {
        Form f = forms.get(p.getUniqueId());
        return f == null ? Mode.NORMAL : f.mode;
    }

    // ---------------------------------------------------------------- the item

    ItemStack createItem() {
        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Text.of("&d&l\u2726 &f&lSovereign's Will"));
        meta.lore(List.of(
                Text.of("&7The will of the divine entity that"),
                Text.of("&7holds every Soul."),
                Text.of(""),
                Text.of("&d&lRight-click &7to open the Sovereign menu"),
                Text.of("&8Vanishes when the form ends.")));
        meta.setItemModel(new NamespacedKey("soulssmp", "sovereign_scepter"));
        meta.setMaxStackSize(1);
        meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    /** Identified by persistent item data, never by name. */
    boolean isItem(ItemStack item) {
        return item != null && item.getType() == Material.NETHER_STAR && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(itemKey, PersistentDataType.BYTE);
    }

    private void removeItems(Player p) {
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) if (isItem(inv.getItem(i))) inv.setItem(i, null);
        if (isItem(p.getItemOnCursor())) p.setItemOnCursor(null);
        if (p.getOpenInventory().getTopInventory().getType() == InventoryType.CRAFTING) {
            var top = p.getOpenInventory().getTopInventory();
            for (int i = 0; i < top.getSize(); i++) if (isItem(top.getItem(i))) top.setItem(i, null);
        }
    }

    // ---------------------------------------------------------------- start / stop

    /** Returns an error text, or null when the form started. */
    String start(Player p) {
        if (forms.containsKey(p.getUniqueId())) return "You are already in Sovereign Form.";
        if (p.isDead() || !p.isOnline()) return "You cannot transform right now.";
        PlayerInventory inv = p.getInventory();
        int slot = inv.firstEmpty();
        if (slot < 0 || slot > 35) return "Free one inventory slot first: the Sovereign item needs room and nothing is ever replaced.";
        removeItems(p);                                   // a leftover from a crash, never a normal item
        slot = inv.firstEmpty();
        if (slot < 0) return "Free one inventory slot first.";

        Form form = new Form(p.getUniqueId());
        forms.put(p.getUniqueId(), form);
        inv.setItem(slot, createItem());
        form.wasInvisible = p.isInvisible();
        if (flag("hide-own-model", true) && !form.wasInvisible) {
            p.setInvisible(true);
            p.getPersistentDataContainer().set(hiddenKey, PersistentDataType.BYTE, (byte) 1);   // lets a join after a crash undo it
        }
        form.star = spawnStar(p, form);
        form.last = p.getLocation().clone();
        for (Player other : Bukkit.getOnlinePlayers()) if (!other.equals(p)) other.hideEntity(plugin, p);
        if (loop == null) loop = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
        p.getWorld().playSound(p.getLocation(), org.bukkit.Sound.BLOCK_BEACON_ACTIVATE, org.bukkit.SoundCategory.PLAYERS, 1.0f, 1.6f);
        Msg.send(p, Msg.Kind.SUCCESS, "SOUL SOVEREIGN", "You have taken the form of the Sovereign. Use the item in your inventory to open the menu.");
        return null;
    }

    /** Ends the form and everything it created. Safe to call at any time, also for players who are leaving. */
    boolean stop(UUID id, String reason) {
        Form form = forms.remove(id);
        if (form == null) return false;
        discard(form.star);
        discard(form.circle);
        for (Fragment f : form.fragments) discard(f.display);
        form.fragments.clear();
        Player p = Bukkit.getPlayer(id);
        plugin.sovereignMenus.forget(id);
        plugin.announcer.cancel(id);
        if (p != null) {
            p.setInvisible(form.wasInvisible);
            p.getPersistentDataContainer().remove(hiddenKey);
            removeItems(p);
            for (Player other : Bukkit.getOnlinePlayers()) if (!other.equals(p)) other.showEntity(plugin, p);
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu) p.closeInventory();
            if (p.isOnline() && reason != null) Msg.send(p, Msg.Kind.INFO, "SOUL SOVEREIGN", reason);
        }
        if (forms.isEmpty() && loop != null) { loop.cancel(); loop = null; }
        return true;
    }

    void shutdown() {
        for (UUID id : new ArrayList<>(forms.keySet())) stop(id, null);
        if (loop != null) { loop.cancel(); loop = null; }
    }

    private static void discard(org.bukkit.entity.Entity e) {
        if (e != null && e.isValid()) e.remove();
    }

    // ---------------------------------------------------------------- modes

    /** Switches the look. Nothing is respawned except the anger circle, so the form itself never restarts. */
    boolean setMode(Player p, Mode mode) {
        Form f = forms.get(p.getUniqueId());
        if (f == null) return false;
        if (f.mode == mode) return true;
        f.mode = mode;
        applyLook(p, f);
        p.getWorld().playSound(p.getLocation(), mode == Mode.ANGER ? org.bukkit.Sound.ENTITY_WITHER_SPAWN : org.bukkit.Sound.BLOCK_AMETHYST_BLOCK_CHIME,
                org.bukkit.SoundCategory.PLAYERS, 0.6f, mode == Mode.ANGER ? 0.6f : 1.4f);
        return true;
    }

    private ItemStack starItem(Mode mode) {
        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey("soulssmp", mode == Mode.ANGER ? "sovereign_star_anger" : "sovereign_star"));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack circleItem() {
        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey("soulssmp", "sovereign_anger_circle"));
        item.setItemMeta(meta);
        return item;
    }

    private ItemDisplay spawnStar(Player p, Form f) {
        Location at = p.getLocation().add(0, cfg("height", 0.95), 0);
        return p.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(starItem(f.mode));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setBillboard(Display.Billboard.CENTER);        // each client turns the sprite to face its own camera
            d.setViewRange((float) cfg("view-range", 2.0));
            d.setTeleportDuration(2);
            d.setInterpolationDuration(2);
            d.setInvulnerable(true);
            d.setGlowing(flag("outline-glow", true));
            d.setGlowColorOverride(f.mode == Mode.ANGER ? Color.fromRGB(0xDC143C) : Color.fromRGB(0xC9A8FF));
        });
    }

    private ItemDisplay spawnCircle(Player p) {
        return p.getWorld().spawn(p.getLocation().add(0, cfg("height", 0.95), 0), ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(circleItem());
            d.setBrightness(new Display.Brightness(15, 15));
            d.setBillboard(Display.Billboard.CENTER);
            d.setViewRange((float) cfg("view-range", 2.0));
            d.setTeleportDuration(2);
            d.setInterpolationDuration(4);
            d.setInvulnerable(true);
        });
    }

    /** Re-skins the existing displays for the current mode. */
    private void applyLook(Player p, Form f) {
        f.star.setItemStack(starItem(f.mode));
        f.star.setGlowColorOverride(f.mode == Mode.ANGER ? Color.fromRGB(0xDC143C) : Color.fromRGB(0xC9A8FF));
        if (f.mode == Mode.ANGER && (f.circle == null || !f.circle.isValid())) f.circle = spawnCircle(p);
        if (f.mode == Mode.NORMAL && f.circle != null) { discard(f.circle); f.circle = null; }
    }

    // ---------------------------------------------------------------- the one tick loop

    private void tick() {
        for (Form f : new ArrayList<>(forms.values())) {
            Player p = Bukkit.getPlayer(f.id);
            if (p == null || !p.isOnline() || p.isDead() || f.star == null || !f.star.isValid()) {
                stop(f.id, p != null && p.isOnline() && !p.isDead() ? "Your Sovereign Form was lost." : null);
                continue;
            }
            f.tick++;
            Location base = p.getLocation().add(0, cfg("height", 0.95), 0);
            boolean anger = f.mode == Mode.ANGER;
            double bob = Math.sin(f.tick / 18.0) * 0.07;
            Location at = base.clone().add(0, bob, 0);
            f.star.teleport(at);
            if (f.circle != null && f.circle.isValid()) f.circle.teleport(at);
            if (anger || f.tick % 2 == 0) transform(f, anger);
            if (f.circle != null && f.circle.isValid() && f.tick % 4 == 0) circleTransform(f);
            effects(p, f, at, anger);
            f.last = p.getLocation().clone();
        }
    }

    /**
     * The star is a flat sprite with a CENTER billboard: the client turns it to face the viewer every frame, so it works from
     * every angle and for every player at once. Nothing here rotates it out of that plane. What is animated is only a gentle
     * sway in the plane of the screen, a slow breathing of the size, and the shaking (small and slow in Normal, quick and
     * larger in Anger). The bobbing up and down is done by the teleport in {@link #tick}.
     */
    private void transform(Form f, boolean anger) {
        double t = f.tick / 20.0;
        float roll = (float) (Math.sin(t * (anger ? 2.4 : 0.9)) * (anger ? 0.10 : 0.07));          // radians, about 4-6 degrees
        Quaternionf sway = new Quaternionf().rotateZ(roll);
        double shake = anger ? cfg("shake-anger", 0.085) : cfg("shake-normal", 0.02);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Vector3f shift = new Vector3f((float) (r.nextDouble(-1, 1) * shake), (float) (r.nextDouble(-1, 1) * shake), 0f);
        float scale = (float) cfg("scale", 1.9) * (1.0f + (float) (Math.sin(t * (anger ? 5.0 : 1.7)) * (anger ? 0.04 : 0.025)));
        f.star.setInterpolationDelay(0);
        f.star.setInterpolationDuration(anger ? 1 : 2);
        f.star.setTransformation(new Transformation(shift, sway, new Vector3f(scale, scale, scale), new Quaternionf()));
    }

    private void circleTransform(Form f) {
        float pulse = 1.0f + (float) (Math.sin(f.tick / 6.0) * 0.06);
        float scale = (float) cfg("circle-scale", 3.4) * pulse;
        f.circle.setInterpolationDelay(0);
        f.circle.setInterpolationDuration(4);
        // The circle always faces the viewer; pushing it back along its own axis keeps it behind the star.
        f.circle.setTransformation(new Transformation(new Vector3f(0, 0, -0.9f), new Quaternionf(), new Vector3f(scale, scale, 1.0f), new Quaternionf()));
    }

    // ---------------------------------------------------------------- particles and fragments

    private static final String GLYPHS = "\u16A0\u16A2\u16A6\u16B1\u16B7\u16C1\u16CA\u16D2\u16DE\u16DF" + "0123456789#$%&*?!";

    private void effects(Player p, Form f, Location at, boolean anger) {
        double density = Math.max(0, Math.min(2, cfg("particle-density", 1.0)));
        boolean moved = f.last != null && f.last.getWorld() == p.getWorld() && f.last.distanceSquared(p.getLocation()) > 0.0036;
        Particle.DustTransition trail = anger
                ? new Particle.DustTransition(Color.fromRGB(0xDC143C), Color.fromRGB(0x5A0010), 1.6f)
                : new Particle.DustTransition(Color.fromRGB(0xB07CFF), Color.fromRGB(0xE9D8FF), 1.6f);
        if (moved && f.tick % 2 == 0) {
            p.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, at, (int) Math.ceil(5 * density), 0.35, 0.5, 0.35, 0.0, trail);
        } else if (!moved && f.tick % (anger ? 6 : 12) == 0) {
            Location spark = at.clone().add(ThreadLocalRandom.current().nextDouble(-0.9, 0.9), ThreadLocalRandom.current().nextDouble(-0.9, 0.9), ThreadLocalRandom.current().nextDouble(-0.9, 0.9));
            if (anger) p.getWorld().spawnParticle(Particle.DUST, spark, (int) Math.ceil(2 * density), 0.1, 0.1, 0.1, 0.0, new Particle.DustOptions(Color.fromRGB(0xFF3050), 1.2f));
            else p.getWorld().spawnParticle(Particle.END_ROD, spark, (int) Math.ceil(2 * density), 0.1, 0.1, 0.1, 0.01);
        }
        // Obfuscated text fragments: spawned rarely, flown outward and faded by age, then removed.
        int every = anger ? 6 : 14;
        int cap = (int) cfg("max-fragments", 10);
        if (f.tick % every == 0 && f.fragments.size() < cap) spawnFragment(f, at, anger);
        for (var it = f.fragments.iterator(); it.hasNext(); ) {
            Fragment frag = it.next();
            frag.age++;
            if (!frag.display.isValid()) { it.remove(); continue; }
            if (frag.age == 2) {
                Vector3f out = new Vector3f((float) ThreadLocalRandom.current().nextDouble(-1, 1), (float) ThreadLocalRandom.current().nextDouble(-0.3, 0.7), (float) ThreadLocalRandom.current().nextDouble(-1, 1));
                if (out.lengthSquared() < 0.01f) out.set(1, 0.3f, 0);
                out.normalize(2.6f);
                frag.display.setInterpolationDelay(0);
                frag.display.setInterpolationDuration(30);
                frag.display.setTransformation(new Transformation(out, new Quaternionf(), new Vector3f(0.55f, 0.55f, 0.55f), new Quaternionf()));
            } else if (frag.age == 16) frag.display.setTextOpacity((byte) 170);
            else if (frag.age == 23) frag.display.setTextOpacity((byte) 90);
            else if (frag.age == 29) frag.display.setTextOpacity((byte) 40);
            else if (frag.age >= 33) { discard(frag.display); it.remove(); }
        }
    }

    private void spawnFragment(Form f, Location at, boolean anger) {
        StringBuilder sb = new StringBuilder();
        int len = 2 + ThreadLocalRandom.current().nextInt(4);
        for (int i = 0; i < len; i++) sb.append(GLYPHS.charAt(ThreadLocalRandom.current().nextInt(GLYPHS.length())));
        TextColor color = anger ? TextColor.color(0xDC143C) : TextColor.color(0xD9B8FF);
        Component text = Component.text(sb.toString(), color).decorate(TextDecoration.OBFUSCATED);
        TextDisplay display = at.getWorld().spawn(at, TextDisplay.class, t -> {
            t.setPersistent(false);
            t.text(text);
            t.setBillboard(Display.Billboard.CENTER);
            t.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            t.setShadowed(false);
            t.setSeeThrough(false);
            t.setBrightness(new Display.Brightness(15, 15));
            t.setViewRange(1.0f);
            t.setInvulnerable(true);
            t.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.3f, 0.3f, 0.3f), new Quaternionf()));
        });
        f.fragments.add(new Fragment(display));
    }

    // ---------------------------------------------------------------- listeners: lifecycle

    @EventHandler
    public void quit(PlayerQuitEvent e) { stop(e.getPlayer().getUniqueId(), null); }

    @EventHandler
    public void world(PlayerChangedWorldEvent e) { stop(e.getPlayer().getUniqueId(), "Sovereign Form ended because you changed world."); }

    @EventHandler(priority = EventPriority.HIGH)
    public void death(PlayerDeathEvent e) {
        e.getDrops().removeIf(this::isItem);
        e.getItemsToKeep().removeIf(this::isItem);
        stop(e.getEntity().getUniqueId(), null);
    }

    @EventHandler
    public void join(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        removeItems(p);                                                      // a form never survives a disconnect or a crash
        if (p.getPersistentDataContainer().has(hiddenKey, PersistentDataType.BYTE)) {     // left over from a crash or a forced shutdown
            if (!hasInvisibilityEffect(p)) p.setInvisible(false);
            p.getPersistentDataContainer().remove(hiddenKey);
        }
        for (UUID id : forms.keySet()) {
            Player s = Bukkit.getPlayer(id);
            if (s != null && !s.equals(p)) p.hideEntity(plugin, s);
        }
    }

    private static boolean hasInvisibilityEffect(Player p) { return p.hasPotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY); }

    // ---------------------------------------------------------------- listeners: the item

    @EventHandler(priority = EventPriority.HIGH)
    public void use(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK)) return;
        if (!isItem(e.getItem())) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!isSovereign(p) || !canUse(p)) {                                 // a stray item in the wrong hands is simply removed
            removeItems(p);
            return;
        }
        plugin.sovereignMenus.openMain(p);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void entityUse(PlayerInteractEntityEvent e) {
        PlayerInventory inv = e.getPlayer().getInventory();
        if (isItem(inv.getItemInMainHand()) || isItem(inv.getItemInOffHand())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void drop(PlayerDropItemEvent e) {
        if (isItem(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void spawn(ItemSpawnEvent e) {
        if (isItem(e.getEntity().getItemStack())) e.setCancelled(true);       // whatever way it came loose, it never exists as an entity
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void craft(PrepareItemCraftEvent e) {
        for (ItemStack item : e.getInventory().getMatrix()) {
            if (isItem(item)) { e.getInventory().setResult(null); return; }
        }
    }

    /** The item may be rearranged inside the player's own inventory and nowhere else. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void click(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) return;       // menus have their own listener
        ItemStack hotbar = e.getClick() == ClickType.NUMBER_KEY && e.getWhoClicked() instanceof Player p
                ? p.getInventory().getItem(e.getHotbarButton()) : null;
        boolean involved = isItem(e.getCurrentItem()) || isItem(e.getCursor()) || isItem(hotbar)
                || (e.getClick() == ClickType.SWAP_OFFHAND && e.getWhoClicked() instanceof Player q && isItem(q.getInventory().getItemInOffHand()));
        if (!involved) return;
        boolean ownInventory = e.getClickedInventory() != null && e.getClickedInventory() == e.getView().getBottomInventory();
        boolean leaves = !ownInventory || e.isShiftClick() || e.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY
                || e.getAction() == InventoryAction.DROP_ALL_SLOT || e.getAction() == InventoryAction.DROP_ONE_SLOT
                || e.getAction() == InventoryAction.DROP_ALL_CURSOR || e.getAction() == InventoryAction.DROP_ONE_CURSOR
                || e.getAction() == InventoryAction.COLLECT_TO_CURSOR || e.getClick() == ClickType.CREATIVE;
        if (leaves) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void drag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) return;
        if (!isItem(e.getOldCursor())) return;
        int top = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) if (raw < top) { e.setCancelled(true); return; }
    }

    // ---------------------------------------------------------------- commands: /soverign

    void command(CommandSender sender, String[] args) {
        if (args.length == 0) { help(sender); return; }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "on" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Only players can transform."); return; }
                if (!canUse(sender)) { Msg.noPermission(sender); return; }
                String problem = start(p);
                if (problem != null) Msg.send(p, Msg.Kind.ERROR, "CANNOT TRANSFORM", problem);
            }
            case "off" -> {
                if (args.length >= 2) {
                    if (!isOperator(sender)) { Msg.noPermission(sender); return; }
                    Player target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) { Msg.send(sender, Msg.Kind.ERROR, "PLAYER NOT FOUND", "<white>" + Msg.esc(args[1]) + "</white> is not online."); return; }
                    if (!stop(target.getUniqueId(), "An operator ended your Sovereign Form."))
                        Msg.send(sender, Msg.Kind.ERROR, "NOT TRANSFORMED", "<white>" + Msg.esc(target.getName()) + "</white> is not in Sovereign Form.");
                    else Msg.send(sender, Msg.Kind.SUCCESS, "SOUL SOVEREIGN", "<white>" + Msg.esc(target.getName()) + "</white>'s form was ended.");
                    return;
                }
                if (!(sender instanceof Player p)) { sender.sendMessage("Use /soverign off <player>."); return; }
                if (!canUse(sender)) { Msg.noPermission(sender); return; }
                if (!stop(p.getUniqueId(), "You left Sovereign Form.")) Msg.send(p, Msg.Kind.ERROR, "NOT TRANSFORMED", "You are not in Sovereign Form.");
            }
            case "form" -> form(sender, args);
            default -> help(sender);
        }
    }

    private void form(CommandSender sender, String[] args) {
        // /soverign form <normal|anger>            your own form
        // /soverign form <player> <normal|anger>   somebody else's (operators only)
        Mode mode;
        Player target;
        if (args.length == 2) {
            if (!(sender instanceof Player p)) { sender.sendMessage("Use /soverign form <player> <normal|anger>."); return; }
            if (!canUse(sender)) { Msg.noPermission(sender); return; }
            mode = parseMode(args[1]);
            target = p;
        } else if (args.length == 3) {
            if (!isOperator(sender)) { Msg.noPermission(sender); return; }
            target = Bukkit.getPlayerExact(args[1]);
            mode = parseMode(args[2]);
            if (target == null) { Msg.send(sender, Msg.Kind.ERROR, "PLAYER NOT FOUND", "<white>" + Msg.esc(args[1]) + "</white> is not online."); return; }
        } else { help(sender); return; }
        if (mode == null) { Msg.send(sender, Msg.Kind.ERROR, "UNKNOWN FORM", "Use <white>normal</white> or <white>anger</white>."); return; }
        if (!isSovereign(target)) {
            Msg.send(sender, Msg.Kind.ERROR, "NOT TRANSFORMED", (target.equals(sender) ? "You are" : "<white>" + Msg.esc(target.getName()) + "</white> is") + " not in Sovereign Form.");
            return;
        }
        setMode(target, mode);
        Msg.send(sender, Msg.Kind.SUCCESS, "SOUL SOVEREIGN", (target.equals(sender) ? "Your" : "<white>" + Msg.esc(target.getName()) + "</white>'s") + " form is now <white>" + mode.label() + "</white>.");
        if (!target.equals(sender)) Msg.send(target, Msg.Kind.INFO, "SOUL SOVEREIGN", "Your form was changed to <white>" + mode.label() + "</white>.");
    }

    private static Mode parseMode(String s) {
        return switch (s.toLowerCase(Locale.ROOT)) {
            case "normal" -> Mode.NORMAL;
            case "anger" -> Mode.ANGER;
            default -> null;
        };
    }

    private void help(CommandSender s) {
        Msg.send(s, Msg.Kind.INFO, "SOUL SOVEREIGN", """
                <white>/soverign on</white> <dark_gray>-</dark_gray> become the Sovereign
                <white>/soverign off</white> <dark_gray>-</dark_gray> end your form
                <white>/soverign form normal|anger</white> <dark_gray>-</dark_gray> change your mode
                <white>/soverign form <player> normal|anger</white> <dark_gray>-</dark_gray> change another player's mode <gray>(OP)</gray>
                <white>/soverign off <player></white> <dark_gray>-</dark_gray> end another player's form <gray>(OP)</gray>""".stripIndent());
    }

    List<String> tab(CommandSender s, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) out.addAll(List.of("on", "off", "form"));
        else if (args.length == 2 && args[0].equalsIgnoreCase("form")) {
            out.addAll(List.of("normal", "anger"));
            if (isOperator(s)) for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        } else if (args.length == 2 && args[0].equalsIgnoreCase("off") && isOperator(s)) {
            for (Player p : Bukkit.getOnlinePlayers()) if (isSovereign(p)) out.add(p.getName());
        } else if (args.length == 3 && args[0].equalsIgnoreCase("form") && isOperator(s)) out.addAll(List.of("normal", "anger"));
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(prefix));
        return out;
    }
}
