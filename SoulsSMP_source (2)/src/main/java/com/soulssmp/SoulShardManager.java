package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import java.util.Iterator;
import java.util.UUID;

/**
 * Shards are backed by a ledger (ItemRegistry). Minting, crafting and drops register shards;
 * using one spends a ledger unit, so duplicated items stop working once the ledger is empty.
 */
final class SoulShardManager implements Listener {
    static final double[] DEFAULT_REDUCTION = {0, 4, 8, 12, 16, 20};   // percent per shard held: 4% each, 20% at 5/5
    private final SoulsPlugin plugin;
    final ItemRegistry registry;

    SoulShardManager(SoulsPlugin plugin) {
        this.plugin = plugin;
        registry = new ItemRegistry(plugin, "shard");
    }

    /** Fraction (0.0 - 0.9) taken off a cooldown by holding this many Soul Shards. */
    double cooldownReduction(int shards) {
        int n = Math.max(0, Math.min(SoulChargeManager.MAX, shards));
        double percent = plugin.getConfig().getDouble("shards.cooldown-reduction-percent." + n, DEFAULT_REDUCTION[n]);
        return Math.max(0, Math.min(90, percent)) / 100.0;       // capped so a cooldown can never vanish
    }

    /** "4 / 8 / 12 / 16 / 20%" for menus, read from the config so the text is always true. */
    String reductionTable() {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= SoulChargeManager.MAX; i++) {
            if (i > 1) sb.append(" / ");
            sb.append(percent(cooldownReduction(i)));
        }
        return sb.append("%").toString();
    }

    /** A fraction as a tidy percent: 0.04 -> "4", 0.045 -> "4.5". */
    String percent(double fraction) {
        double v = Math.round(fraction * 1000) / 10.0;
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    /** Multiplier for active ability strength: 1.00 to 1.05. */
    double power(PlayerData d) {
        return 1.0 + d.shards * plugin.getConfig().getDouble("shards.bonus-percent-each", 1) / 100.0;
    }

    void set(PlayerData d, int amount) {
        d.shards = Math.max(0, Math.min(5, amount));
        plugin.data.save(d);
    }

    /** Gives a shard to a player and registers it. Used for rewards. */
    ItemStack mint(UUID owner, int amount) {
        UUID id = UUID.randomUUID();
        registry.register(id, owner, amount);
        return plugin.items.signedShard(amount, id, owner);
    }

    /** Shards made by crafting or /give have no ID yet; give them one and enter them in the ledger. */
    void stamp(Player p) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (plugin.items.isShard(item) && plugin.items.shardId(item) == null) inv.setItem(i, stamped(p, item));
        }
        ItemStack cursor = p.getItemOnCursor();
        if (plugin.items.isShard(cursor) && plugin.items.shardId(cursor) == null) p.setItemOnCursor(stamped(p, cursor));
    }

    private ItemStack stamped(Player p, ItemStack item) {
        UUID id = UUID.randomUUID();
        registry.register(id, p.getUniqueId(), item.getAmount());
        ItemStack copy = plugin.items.signedShard(item.getAmount(), id, p.getUniqueId());
        return copy;
    }

    // ---------------------------------------------------------------- recovery

    /** Gives an item back, or keeps it safely until there is room. Nothing is ever deleted. */
    void giveOrQueue(Player p, ItemStack item) {
        for (ItemStack left : p.getInventory().addItem(item).values()) {
            PlayerData d = plugin.data.get(p.getUniqueId());
            d.pendingReturns.add(left);
            plugin.data.save(d);
            Msg.send(p, Msg.Kind.WARN, "ITEM WAITING", "Free a slot and run <white>/soul</white> to receive it.");
        }
    }

    void queueFor(UUID owner, ItemStack item) {
        PlayerData d = plugin.data.get(owner);
        d.pendingReturns.add(item);
        plugin.data.save(d);
    }

    void flushReturns(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.pendingReturns.isEmpty() || p.isDead()) return;
        for (Iterator<ItemStack> it = d.pendingReturns.iterator(); it.hasNext(); ) {
            ItemStack item = it.next();
            if (p.getInventory().addItem(item.clone()).isEmpty()) it.remove();
            else break;                        // no room; try again later
        }
        plugin.data.save(d);
    }

    // ---------------------------------------------------------------- using shards

    /** Right-click: restores one Soul Shard charge (or one shattered stage if the Soul is shattered). */
    @EventHandler(priority = EventPriority.HIGH)
    public void use(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!plugin.items.isShard(e.getItem()) || e.useItemInHand() == Event.Result.DENY) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!plugin.abilities.claimClick(p)) return;
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.soul == null || !d.awakened) return;
        stamp(p);
        var inv = p.getInventory();
        ItemStack item = e.getHand() == org.bukkit.inventory.EquipmentSlot.OFF_HAND ? inv.getItemInOffHand() : inv.getItemInMainHand();
        UUID id = plugin.items.shardId(item);
        if (id == null || !registry.known(id)) {
            item.setAmount(0);
            Msg.send(p, Msg.Kind.ERROR, "INVALID SOUL SHARD", "This shard is not valid and was removed.");
            return;
        }
        if (plugin.getConfig().getBoolean("shards.owner-only-use", false) && !p.getUniqueId().equals(registry.ownerOf(id))) {
            Msg.send(p, Msg.Kind.ERROR, "NOT YOUR SHARD", "Only the shard's owner can use it.");
            return;
        }
        if (d.stage > 0) {                       // shattered: this shard repairs one stage
            if (!registry.consume(id)) return;
            item.setAmount(item.getAmount() - 1);
            plugin.sounds.event(p, "shard-click");
            plugin.charges.restoreStage(p);
            return;
        }
        // At 5/5 nothing is used up: the shard stays in the inventory.
        if (d.shards >= SoulChargeManager.MAX) {
            plugin.sounds.event(p, "shard-max");
            Msg.bar(p, Msg.Kind.ERROR, "MAXIMUM CAPACITY", "Your Soul already holds <white>5/5</white> Soul Shards.");
            return;
        }
        if (!registry.consume(id)) return;
        item.setAmount(item.getAmount() - 1);
        plugin.sounds.event(p, "shard-click");
        plugin.charges.set(p, d.shards + 1);
        plugin.sounds.eventLater(p, "shard-restore", 4L);
        Msg.send(p, Msg.Kind.SHARD, "SOUL SHARD RESTORED", "You gained <white>1 Soul Shard</white>. <gray>(" + d.shards + "/" + SoulChargeManager.MAX + ")");
    }

    @EventHandler
    public void crafted(CraftItemEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !plugin.items.isShard(e.getRecipe().getResult())) return;
        Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) stamp(p); });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void pickup(EntityPickupItemEvent e) {
        ItemStack item = e.getItem().getItemStack();
        if (!plugin.items.isShard(item)) return;
        UUID id = plugin.items.shardId(item);
        if (id == null) {                            // unsigned shard: stamped after pickup
            if (e.getEntity() instanceof Player p) Bukkit.getScheduler().runTask(plugin, () -> stamp(p));
            return;
        }
        if (!registry.known(id)) {                   // a copy: it never reaches an inventory
            e.setCancelled(true);
            e.getItem().remove();
        }
    }

    // ---------------------------------------------------------------- death

    @EventHandler(priority = EventPriority.HIGH)
    public void death(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        boolean keep = e.getKeepInventory();
        if (keep) {
            // Nothing should drop. Anything that tries goes back to its owner.
            for (Iterator<ItemStack> it = e.getDrops().iterator(); it.hasNext(); ) {
                ItemStack drop = it.next();
                if (plugin.items.isShard(drop)) {
                    queueFor(victim.getUniqueId(), drop.clone());
                    it.remove();
                }
            }
            if (!plugin.getConfig().getBoolean("shards.drop-on-keep-inventory", false)) return;
        }
        if (killedByPlayer(victim)) {
            victim.getWorld().dropItemNaturally(victim.getLocation(), mint(victim.getUniqueId(), 1));
        }
    }

    boolean killedByPlayer(Player victim) {
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return false;
        if (plugin.getConfig().getBoolean("shards.count-assisted-deaths", true)) return true;
        var source = victim.getLastDamageCause();
        return source != null && killer.equals(source.getDamageSource().getCausingEntity());
    }

    @EventHandler(ignoreCancelled = true)
    public void noBrewing(BrewEvent e) {
        if (plugin.items.isShard(e.getContents().getIngredient())) e.setCancelled(true);
    }
}
