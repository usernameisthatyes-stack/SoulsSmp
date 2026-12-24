package dev.soulssmp.restoration;

import dev.soulssmp.core.Energy;
import dev.soulssmp.core.PlayerStore;
import dev.soulssmp.core.Restoration;
import dev.soulssmp.core.Restoration.Phase;
import dev.soulssmp.core.SoulType;
import dev.soulssmp.energy.EnergyService;
import dev.soulssmp.item.CustomItems;
import dev.soulssmp.item.InventoryKeeper;
import dev.soulssmp.item.SoulItems;
import dev.soulssmp.ritual.RitualManager;
import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Beacon;
import org.bukkit.block.Block;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/** Every shrine, its ritual and its effects. All state changes happen on the server thread. */
public final class RestorationManager {
    private final Plugin plugin;
    private final PlayerStore store;
    private final SoulItems items;
    private final InventoryKeeper keeper;
    private final EnergyService energy;
    private final RitualManager selection;
    private final File file;
    private final NamespacedKey shrineKey;
    private final Fx fx = new Fx();
    private final GoldGlow glow;
    private final Map<String, Shrine> shrines = new LinkedHashMap<>();
    /** Restored souls still flying to their owner. */
    private record Delivery(ItemDisplay display, int[] ticks) {}
    private final Map<UUID, Delivery> deliveries = new HashMap<>();
    private boolean readable = true;
    private int clock;

    public RestorationManager(Plugin plugin, PlayerStore store, SoulItems items, InventoryKeeper keeper,
            EnergyService energy, RitualManager selection) {
        this.plugin = plugin;
        this.store = store;
        this.items = items;
        this.keeper = keeper;
        this.energy = energy;
        this.selection = selection;
        this.file = new File(plugin.getDataFolder(), "shrines.yml");
        this.shrineKey = new NamespacedKey(plugin, "soul_shrine");
        this.glow = new GoldGlow(plugin);
    }

    // ---- persistence ----

    public void load() {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            if (file.exists()) yaml.load(file);
        } catch (IOException | InvalidConfigurationException e) {
            readable = false;
            plugin.getLogger().log(Level.SEVERE, "shrines.yml is unreadable; shrines are off until it is fixed.", e);
            return;
        }
        var list = yaml.getMapList("shrines");
        for (Map<?, ?> m : list) {
            Shrine s = new Shrine((String) m.get("world"), num(m, "x"), num(m, "y"), num(m, "z"));
            s.phase = Phase.valueOf((String) m.get("phase"));
            Object owner = m.get("owner");
            s.owner = owner == null ? null : UUID.fromString((String) owner);
            s.shards = num(m, "shards");
            s.ticksLeft = num(m, "ticks");
            s.health = num(m, "health");
            s.pushed = Boolean.TRUE.equals(m.get("pushed"));
            s.cooldownUntil = ((Number) m.get("cooldown")).longValue();
            shrines.put(s.key(), s);
            if (s.phase != Phase.IDLE) activate(s);
        }
    }

    private static int num(Map<?, ?> m, String k) { return ((Number) m.get(k)).intValue(); }

    private void save() {
        if (!readable) return;
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("shrines", shrines.values().stream().map(s -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("world", s.world);
            m.put("x", s.x);
            m.put("y", s.y);
            m.put("z", s.z);
            m.put("phase", s.phase.name());
            if (s.owner != null) m.put("owner", s.owner.toString());
            m.put("shards", s.shards);
            m.put("ticks", s.ticksLeft);
            m.put("health", s.health);
            m.put("pushed", s.pushed);
            m.put("cooldown", s.cooldownUntil);
            return m;
        }).toList());
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not save shrines.yml", e);
        }
    }

    // ---- shrines ----

    public boolean isShrine(Block block) {
        return block.getType() == Material.BEACON && block.getState() instanceof Beacon b
                && b.getPersistentDataContainer().has(shrineKey, PersistentDataType.BYTE);
    }

    private void tag(Block block) {
        if (block.getState() instanceof Beacon b) {
            b.getPersistentDataContainer().set(shrineKey, PersistentDataType.BYTE, (byte) 1);
            b.update();
        }
    }

    Shrine at(Block b) { return shrines.get(Shrine.key(b.getWorld().getName(), b.getX(), b.getY(), b.getZ())); }

    boolean register(Block block) {
        if (!readable) return false;
        tag(block);
        Shrine s = new Shrine(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        shrines.put(s.key(), s);
        save();
        return true;
    }

    void unregister(Block block) {
        if (shrines.remove(Shrine.key(block.getWorld().getName(), block.getX(), block.getY(), block.getZ())) != null) {
            save();
        }
    }

    // ---- ritual steps ----

    private Shrine ritualOf(UUID owner) {
        for (Shrine s : shrines.values()) if (s.phase != Phase.IDLE && owner.equals(s.owner)) return s;
        return null;
    }

    /** True while the ritual, not the inventory, holds this player's soul. */
    public boolean holdsSoul(UUID id) {
        if (deliveries.containsKey(id)) return true;
        Shrine s = ritualOf(id);
        return s != null && (s.phase == Phase.FINAL || s.offering != null);
    }

    /** The book was used on top of a shrine block. Returns true if it must be consumed. */
    boolean start(Player player, Block block) {
        Shrine s = block == null || !isShrine(block) ? null : at(block);
        UUID id = player.getUniqueId();
        String error = null;
        if (s == null) error = "Stand on a Soul Shrine to use this book.";
        else if (s.phase != Phase.IDLE) error = "This shrine already has a ritual running.";
        else if (System.currentTimeMillis() < s.cooldownUntil) {
            error = "This shrine recovers in " + (s.cooldownUntil - System.currentTimeMillis()) / 1000 + "s.";
        } else if (selection.active(player) || !store.revealed(id)) error = "You do not have a soul yet.";
        else if (energy.energy(id) > Energy.MIN) error = "Only a shattered soul (1/10) can be restored.";
        else if (ritualOf(id) != null || deliveries.containsKey(id)) error = "You already have a ritual running.";
        if (error != null) {
            player.sendMessage(Component.text(error, NamedTextColor.RED));
            return false;
        }
        s.phase = Phase.SHARDS;
        s.owner = id;
        s.shards = 0;
        s.health = Restoration.MAX_HEALTH;
        s.pushed = false;
        activate(s);
        save();
        Location hand = player.getEyeLocation().add(player.getEyeLocation().getDirection());
        for (int i = 0; i < 18; i++) {
            fx.emit(hand, i % 3 == 0 ? "fx_gold" : "fx_page", 0.35f, 18, Vector.getRandom()
                    .subtract(new Vector(0.5, 0.3, 0.5)).multiply(0.4));
        }
        fx.emit(hand, "fx_burst_gold", 2.5f, 8, new Vector());
        sound(hand, "book");
        return true;
    }

    private static BossBar.Color barColor(SoulType soul) {
        return switch (soul) {
            case FLAME, SPEED -> BossBar.Color.YELLOW;
            case TIDE, SCULK -> BossBar.Color.BLUE;
            case FROST, TUFT -> BossBar.Color.WHITE;
            case LIFE -> BossBar.Color.GREEN;
            case WITHERED -> BossBar.Color.PURPLE;
            case STRENGTH -> BossBar.Color.RED;
        };
    }

    private void activate(Shrine s) {
        SoulType soul = store.soul(s.owner);
        s.bar = BossBar.bossBar(Component.text("Soul Restoration Ritual"), 0,
                soul == null ? BossBar.Color.YELLOW : barColor(soul), BossBar.Overlay.PROGRESS);
        Bukkit.getOnlinePlayers().forEach(p -> p.showBossBar(s.bar));
        progress(s);
        Location c = s.centre();
        if (c != null) c.getWorld().addPluginChunkTicket(s.x >> 4, s.z >> 4, plugin);
    }

    private void progress(Shrine s) {
        float value = s.phase == Phase.FINAL ? s.ticksLeft / (float) Restoration.FINAL_TICKS
                : s.shards / (float) Restoration.SHARDS;
        s.bar.progress(Math.max(0, Math.min(1, value)));
    }

    /** Called for a soul item its owner is dropping. True lets the drop through. */
    public boolean tryOffer(Player player, Item dropped) {
        Shrine s = ritualOf(player.getUniqueId());
        ItemStack stack = dropped.getItemStack();
        SoulType soul = store.soul(player.getUniqueId());
        if (s == null || s.phase != Phase.SOUL || s.offering != null || soul == null
                || !soul.id().equals(items.soulId(stack)) || !player.getUniqueId().toString().equals(items.owner(stack))
                || energy.energy(player.getUniqueId()) != Energy.MIN) return false;
        Location c = s.centre();
        if (c == null || !player.getWorld().equals(c.getWorld()) || player.getLocation().distance(c) > 5) return false;
        dropped.setOwner(player.getUniqueId());
        dropped.setPickupDelay(20);
        dropped.setUnlimitedLifetime(true);
        dropped.setInvulnerable(true);
        dropped.setCanMobPickup(false);
        dropped.setPersistent(false);
        s.offering = dropped;
        s.offeringTicks = 0;
        return true;
    }

    public boolean isOffering(Item item) {
        return shrines.values().stream().anyMatch(s -> s.offering != null
                && s.offering.getUniqueId().equals(item.getUniqueId()));
    }

    /** Only the owner may take a pending offering back. */
    public boolean reclaim(Player player, Item item) {
        for (Shrine s : shrines.values()) {
            if (s.offering != null && s.offering.getUniqueId().equals(item.getUniqueId())
                    && player.getUniqueId().equals(s.owner)) {
                s.offering = null;
                return true;
            }
        }
        return false;
    }

    public void quit(Player player) {
        glow.remove(player);
        Shrine s = ritualOf(player.getUniqueId());
        if (s != null && s.offering != null) {
            s.offering.remove();
            s.offering = null;
        }
        Delivery d = deliveries.remove(player.getUniqueId());
        if (d != null) d.display().remove();
    }

    public void join(Player player) {
        glow.remove(player);
        shrines.values().stream().filter(s -> s.bar != null).forEach(s -> player.showBossBar(s.bar));
    }

    /** One legitimate block break during the final ritual. */
    void hit(Shrine s) {
        if (s.phase != Phase.FINAL || s.health <= 0) return;
        s.health--;
        Location c = s.centre();
        tell(c, 10, "Soul Shrine Health: " + s.health + "/" + Restoration.MAX_HEALTH, NamedTextColor.RED);
        sound(c, "hit");
        for (int i = 0; i < 4; i++) {
            fx.emit(c.clone().add(0, 0.7, 0), "fx_red", 0.3f, 10,
                    Vector.getRandom().subtract(new Vector(0.5, 0.2, 0.5)).multiply(0.3));
        }
        if (s.health == Restoration.CRITICAL_HEALTH) {
            sound(c, "critical");
            s.beam.forEach(d -> d.setItemStack(Fx.model("beam_red")));
            s.circle.forEach(d -> d.setItemStack(Fx.model("fx_ring_red")));
        }
        if (s.health <= 0) destroyed(s);
        else save();
    }

    private void destroyed(Shrine s) {
        Location c = s.centre();
        s.cooldownUntil = System.currentTimeMillis() + Restoration.SHRINE_COOLDOWN_MILLIS;
        end(s);
        sound(c, "explode");
        fx.emit(c, "fx_burst_red", 20, 12, new Vector());
        for (int i = 0; i < 60; i++) {
            Vector v = Vector.getRandom().subtract(new Vector(0.5, 0.3, 0.5)).normalize().multiply(0.7);
            fx.emit(c, i % 2 == 0 ? "fx_red" : "fx_burst_red", 0.9f, 14, v);
        }
        for (Player p : c.getWorld().getPlayers()) {
            if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR || p.isDead()
                    || p.getLocation().distance(c) > Restoration.BLAST_RADIUS) continue;
            // Setting health directly ignores armour, enchantments and resistance.
            p.setHealth(Math.max(0, p.getHealth() - Restoration.BLAST_DAMAGE));
            if (p.isDead()) continue;
            p.playHurtAnimation(0);
            Vector away = p.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
            p.setVelocity(away.normalize().multiply(1.2).setY(0.6));
        }
        Component line = Component.text("RITUAL HAS BEEN CANCELED", NamedTextColor.DARK_RED)
                .decorate(TextDecoration.BOLD);
        Bukkit.broadcast(line);
        Bukkit.getOnlinePlayers().forEach(p -> p.showTitle(Title.title(line, Component.empty(),
                Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(3), Duration.ofMillis(600)))));
    }

    /** Admin override. Shards are returned only if the final ritual has not begun. */
    boolean cancelNear(Player admin) {
        for (Shrine s : shrines.values()) {
            Location c = s.centre();
            if (s.phase == Phase.IDLE || c == null || !c.getWorld().equals(admin.getWorld())
                    || c.distance(admin.getLocation()) > 8) continue;
            if (s.phase != Phase.FINAL && s.shards > 0) {
                ItemStack back = CustomItems.create(CustomItems.FRAGMENT);
                back.setAmount(s.shards);
                c.getWorld().dropItemNaturally(c.clone().add(0, 1, 0), back);
            }
            end(s);
            return true;
        }
        return false;
    }

    /** Clears every trace of the ritual. The owner's soul item comes back through the keeper. */
    private void end(Shrine s) {
        if (s.offering != null) s.offering.remove();
        s.offering = null;
        stop(s);
        s.phase = Phase.IDLE;
        s.owner = null;
        s.shards = 0;
        s.ticksLeft = 0;
        save();
        updateGlow();
    }

    private void stop(Shrine s) {
        s.removeVisuals();
        if (s.bar != null) Bukkit.getOnlinePlayers().forEach(p -> p.hideBossBar(s.bar));
        s.bar = null;
        Location c = s.centre();
        if (c == null) return;
        c.getWorld().removePluginChunkTicket(s.x >> 4, s.z >> 4, plugin);
        c.getWorld().getPlayers().forEach(RitualSounds::stop);
    }

    private void complete(Shrine s) {
        UUID id = s.owner;
        Location c = s.centre();
        SoulType soul = store.soul(id);
        Player owner = Bukkit.getPlayer(id);
        if (owner != null && !owner.isDead() && soul != null && owner.getWorld().equals(c.getWorld())) {
            deliveries.put(id, new Delivery(Fx.display(c.clone().add(0, 4, 0), items.create(soul, null), 1.2f,
                    Display.Billboard.CENTER), new int[1]));
        }
        end(s);
        energy.setEnergy(id, Restoration.RESTORED_ENERGY);
        sound(c, "restore");
        fx.emit(c.clone().add(0, 2, 0), "fx_burst_gold", 8, 14, new Vector());
        if (owner != null) {
            owner.sendMessage(Component.text("Your soul has been restored: Pure 5/10. If your inventory is full, "
                    + "free a slot to receive it.", NamedTextColor.GOLD));
        }
    }

    // ---- ticking ----

    public void tick() {
        clock++;
        fx.tick();
        for (Shrine s : shrines.values().toArray(Shrine[]::new)) {
            if (s.phase == Phase.IDLE) continue;
            Location c = s.centre();
            if (c == null || !c.isChunkLoaded()) continue;
            Block block = c.getBlock();
            // Commands and world editors can bypass events; put the shrine back.
            if (!isShrine(block)) {
                block.setType(Material.BEACON);
                tag(block);
            }
            if (s.phase == Phase.SHARDS && clock % 5 == 0) absorb(s, c);
            else if (s.phase == Phase.SOUL) offering(s, c);
            else if (s.phase == Phase.FINAL) finalTick(s, c);
            if (s.phase != Phase.IDLE && clock % 10 == 0) {
                fx.emit(c.clone().add(Math.random() * 2 - 1, 0.6, Math.random() * 2 - 1), "fx_gold", 0.25f, 16,
                        new Vector(0, 0.06, 0));
            }
        }
        deliver();
        if (clock % 5 == 0) updateGlow();
    }

    private void absorb(Shrine s, Location c) {
        for (var entity : c.getWorld().getNearbyEntities(c.clone().add(0, 1, 0), 0.5, 0.6, 0.5)) {
            if (!(entity instanceof Item item) || !item.isValid()) continue;
            ItemStack stack = item.getItemStack();
            if (!CustomItems.FRAGMENT.equals(CustomItems.id(stack))) continue;
            int take = Restoration.accept(s.shards, stack.getAmount());
            if (take == 0) continue;
            if (take == stack.getAmount()) item.remove();
            else {
                stack.setAmount(stack.getAmount() - take);
                item.setItemStack(stack);
            }
            for (int i = 0; i < take; i++) {
                s.shards++;
                tell(c, 5, s.shards + "/" + Restoration.SHARDS + " Soul Fragments Deposited", NamedTextColor.AQUA);
            }
            sound(c, "deposit", (s.shards - 1) * 0.12f);
            fx.emit(c.clone().add(0, 1, 0), "fx_burst_gold", 1.5f, 8, new Vector());
            progress(s);
            if (s.shards >= Restoration.SHARDS) {
                s.phase = Phase.SOUL;
                Player owner = Bukkit.getPlayer(s.owner);
                if (owner != null) {
                    owner.sendMessage(Component.text("Hold your shattered soul near the shrine and press your "
                            + "drop key to offer it.", NamedTextColor.GOLD));
                }
            }
            save();
            if (s.phase != Phase.SHARDS) return;
        }
    }

    private void offering(Shrine s, Location c) {
        Item item = s.offering;
        if (item == null) return;
        if (!item.isValid()) {
            s.offering = null;
        } else if (++s.offeringTicks >= 50) {
            boolean near = item.getWorld().equals(c.getWorld()) && item.getLocation().distance(c) <= 5;
            item.remove();
            s.offering = null;
            // Landed too far away: the keeper hands the soul back.
            if (!near) return;
            s.phase = Phase.FINAL;
            s.ticksLeft = Restoration.FINAL_TICKS;
            sound(c, "start");
            build(s, c);
            progress(s);
            save();
        }
    }

    /** Gold beam and circle. */
    private void build(Shrine s, Location c) {
        String tone = s.health <= Restoration.CRITICAL_HEALTH ? "red" : "gold";
        for (int i = 0; i < 10; i++) {
            ItemDisplay d = Fx.display(c.clone().add(0, 2.5 + 4 * i, 0), Fx.model("beam_" + tone), 1,
                    Display.Billboard.FIXED);
            d.setTransformation(Fx.size(1, 4, 1));
            s.beam.add(d);
        }
        for (int i = 0; i < 80; i++) {
            double a = Math.PI * 2 * i / 80;
            s.circle.add(Fx.display(c.clone().add(Math.cos(a) * Restoration.CIRCLE_RADIUS, -0.25,
                    Math.sin(a) * Restoration.CIRCLE_RADIUS), Fx.model("fx_ring_" + tone), 0.45f,
                    Display.Billboard.CENTER));
        }
    }

    private void finalTick(Shrine s, Location c) {
        if (s.beam.isEmpty() || s.beam.stream().anyMatch(d -> !d.isValid())
                || s.circle.stream().anyMatch(d -> !d.isValid())) {
            s.removeVisuals();
            build(s, c);
        }
        s.ticksLeft--;
        if (s.ticksLeft <= 0) {
            complete(s);
            return;
        }
        s.angle += Restoration.spin(s.ticksLeft);
        SoulType[] types = SoulType.values();
        for (int i = 0; i < Restoration.appeared(s.ticksLeft); i++) {
            if (s.gone[i]) continue;
            double in = Restoration.entering(i, s.ticksLeft);
            double a = s.angle + Math.PI * 2 * i / types.length;
            double radius = 3 * (1 - in);
            Location at = c.clone().add(Math.cos(a) * radius, 1.3 + in * 2, Math.sin(a) * radius);
            if (s.souls[i] == null || !s.souls[i].isValid()) {
                s.souls[i] = Fx.display(at, items.create(types[i], null), 0.05f, Display.Billboard.CENTER);
                popIn(s.souls[i]);
                fx.emit(at, "fx_burst_gold", 1.8f, 8, new Vector());
                sound(at, "pop", i * 0.07f);
                if (!s.pushed) push(s, c);
            } else {
                s.souls[i].teleport(at);
            }
            if (in >= 1) {
                s.souls[i].remove();
                s.gone[i] = true;
                fx.emit(at, "fx_burst_" + (s.health <= Restoration.CRITICAL_HEALTH ? "red" : "gold"), 2.5f, 10,
                        new Vector());
                sound(at, "enter", i * 0.1f);
            }
        }
        if (s.ticksLeft % 3 == 0) {
            // Scrambled gold text drifting off the beam.
            double a = Math.random() * Math.PI * 2;
            Vector out = new Vector(Math.cos(a), 0, Math.sin(a));
            fx.rune(c.clone().add(out.clone().multiply(0.3)).add(0, 1 + Math.random() * 9, 0), 30,
                    out.multiply(0.025).setY(0.02));
        }
        if (s.ticksLeft % 60 == 0) sound(c, "hum");
        // A heartbeat for the last 30 seconds, twice as fast for the last 10.
        if (s.ticksLeft <= 600 && s.ticksLeft % (s.ticksLeft <= 200 ? 10 : 20) == 0) sound(c, "heartbeat");
        if (s.ticksLeft == 160) sound(c, "riser");
        if (s.ticksLeft % 20 == 0) {
            progress(s);
            save();
        }
        slowMiners(s, c);
    }

    /** Grows from nothing, overshoots, then settles. */
    private void popIn(ItemDisplay soul) {
        later(2, () -> grow(soul, 1.5f, 5));
        later(8, () -> grow(soul, 1f, 4));
    }

    private void grow(ItemDisplay d, float scale, int ticks) {
        if (!d.isValid()) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(Fx.size(scale, scale, scale));
    }

    private void push(Shrine s, Location c) {
        s.pushed = true;
        for (Player p : c.getWorld().getPlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR || p.getLocation().distance(c) > 3) continue;
            p.setVelocity(p.getVelocity().setY(0.95));
            // Covers the whole flight, so there is no fall damage.
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 100, 0, false, false));
            for (int i = 0; i < 6; i++) {
                fx.emit(p.getLocation().add(Math.random() - 0.5, Math.random(), Math.random() - 0.5), "fx_gold",
                        0.3f, 20, new Vector(0, 0.15, 0));
            }
        }
        save();
    }

    /**
     * Gives the shrine obsidian's break time for the tool in hand. The beacon takes 90 ticks to break;
     * obsidian takes about 188 with diamond, 167 with netherite and 5000 without a suitable pickaxe.
     */
    private void slowMiners(Shrine s, Location c) {
        for (Player p : c.getWorld().getPlayers()) {
            Block target = p.getLocation().distance(c) <= 7 ? p.getTargetBlockExact(6) : null;
            if (target == null || !target.equals(c.getBlock())) continue;
            Material tool = p.getInventory().getItemInMainHand().getType();
            double factor = tool == Material.NETHERITE_PICKAXE ? 0.54 : tool == Material.DIAMOND_PICKAXE ? 0.48 : 0.018;
            MiningSlow.apply(plugin, p, factor);
        }
    }

    private void deliver() {
        for (var it = deliveries.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            Delivery d = entry.getValue();
            Player owner = Bukkit.getPlayer(entry.getKey());
            boolean lost = owner == null || owner.isDead() || !d.display().isValid()
                    || !owner.getWorld().equals(d.display().getWorld());
            Location from = d.display().getLocation();
            Vector path = lost ? null : owner.getLocation().add(0, 1, 0).toVector().subtract(from.toVector());
            if (lost || path.length() < 0.7 || ++d.ticks()[0] > 80) {
                d.display().remove();
                it.remove();
                if (owner != null) keeper.reconcile(owner);
            } else {
                d.display().teleport(from.add(path.multiply(Math.min(1, 0.04 + d.ticks()[0] * 0.004))));
                if (d.ticks()[0] % 2 == 0) fx.emit(from, "fx_gold", 0.3f, 10, new Vector());
            }
        }
    }

    private void updateGlow() {
        Set<Player> inside = new HashSet<>();
        for (Shrine s : shrines.values()) {
            Location c = s.centre();
            if (s.phase != Phase.FINAL || c == null) continue;
            for (Player p : c.getWorld().getPlayers()) {
                Location l = p.getLocation();
                if (p.getGameMode() != GameMode.SPECTATOR && Math.abs(l.getY() - c.getY()) <= 8
                        && Math.hypot(l.getX() - c.getX(), l.getZ() - c.getZ()) <= Restoration.CIRCLE_RADIUS) {
                    inside.add(p);
                }
            }
        }
        glow.update(inside);
    }

    /** Disable: take down every effect. Running rituals stay in shrines.yml and resume. */
    public void shutdown() {
        save();
        for (Shrine s : shrines.values()) {
            if (s.offering != null) s.offering.remove();
            s.offering = null;
            stop(s);
        }
        deliveries.values().forEach(d -> d.display().remove());
        deliveries.clear();
        fx.clear();
        Bukkit.getOnlinePlayers().forEach(glow::remove);
    }

    private void tell(Location c, double range, String message, NamedTextColor color) {
        for (Player p : c.getWorld().getPlayers()) {
            if (p.getLocation().distance(c) <= range) p.sendMessage(Component.text(message, color));
        }
    }

    private void sound(Location at, String cue) { sound(at, cue, 0); }

    private void sound(Location at, String cue, float lift) { RitualSounds.play(plugin, at, cue, lift); }

    private void later(long delay, Runnable task) {
        Bukkit.getScheduler().runTaskLater(plugin, task, delay);
    }
}
