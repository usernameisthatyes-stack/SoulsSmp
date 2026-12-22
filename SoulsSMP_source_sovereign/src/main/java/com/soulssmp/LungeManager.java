package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Tuft's Dash grants Lunge IV on every spear the player carries for a limited time. The original
 * enchantment level is stored on the item and restored when the time is up, when the spear leaves
 * the player's inventory, or when the player quits or dies, so Lunge can never be kept or passed on.
 * The enchantment is looked up by name at runtime, so a server without spears simply skips this.
 */
final class LungeManager implements Listener {
    private final SoulsPlugin plugin;
    private final NamespacedKey untilKey, originalKey;
    private final Map<UUID, Long> windows = new HashMap<>();
    private Enchantment lunge;
    private boolean lookedUp;

    LungeManager(SoulsPlugin plugin) {
        this.plugin = plugin;
        untilKey = new NamespacedKey(plugin, "lunge_until");
        originalKey = new NamespacedKey(plugin, "lunge_original");
    }

    private Enchantment lunge() {
        if (!lookedUp) {
            lookedUp = true;
            lunge = Registry.ENCHANTMENT.get(NamespacedKey.minecraft("lunge"));
            if (lunge == null) plugin.getLogger().warning("This server has no Lunge enchantment; Tuft's Dash will not grant it.");
        }
        return lunge;
    }

    private static boolean isSpear(ItemStack item) {
        return item != null && item.getType().name().endsWith("_SPEAR");
    }

    private boolean tagged(ItemStack item) {
        return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(untilKey, PersistentDataType.LONG);
    }

    /** Starts (or refreshes) the window and enchants every spear the player has. */
    void grant(Player p) {
        if (lunge() == null) return;
        long until = System.currentTimeMillis() + Math.round(plugin.getConfig().getDouble("souls.tuft.lunge-seconds", 30) * 1000);
        windows.put(p.getUniqueId(), until);
        sweep(p);
    }

    private int level() { return Math.max(1, plugin.getConfig().getInt("souls.tuft.lunge-level", 4)); }

    private ItemStack enchanted(ItemStack item, long until) {
        ItemMeta meta = item.getItemMeta();
        var pdc = meta.getPersistentDataContainer();
        if (!pdc.has(untilKey, PersistentDataType.LONG)) {
            pdc.set(originalKey, PersistentDataType.INTEGER, meta.getEnchantLevel(lunge));
            meta.addEnchant(lunge, Math.max(level(), meta.getEnchantLevel(lunge)), true);
        }
        pdc.set(untilKey, PersistentDataType.LONG, until);
        item.setItemMeta(meta);
        return item;
    }

    /** Puts the item's own enchantment back and removes our tags. */
    private void restore(ItemStack item) {
        if (!tagged(item) || lunge() == null) return;
        ItemMeta meta = item.getItemMeta();
        var pdc = meta.getPersistentDataContainer();
        Integer original = pdc.get(originalKey, PersistentDataType.INTEGER);
        meta.removeEnchant(lunge);
        if (original != null && original > 0) meta.addEnchant(lunge, original, true);
        pdc.remove(untilKey);
        pdc.remove(originalKey);
        item.setItemMeta(meta);
    }

    private void restoreAll(Inventory inv) {
        for (ItemStack item : inv.getContents()) restore(item);
    }

    /** Called every few ticks for each player: enchants new spears during the window, restores expired ones. */
    void sweep(Player p) {
        if (lunge() == null) return;
        long now = System.currentTimeMillis();
        Long until = windows.get(p.getUniqueId());
        boolean open = until != null && until > now;
        if (until != null && !open) windows.remove(p.getUniqueId());
        var inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (item == null) continue;
            if (tagged(item)) {
                if (!open) restore(item);
            } else if (open && isSpear(item)) {
                enchanted(item, until);
            }
        }
        if (!open) restore(p.getItemOnCursor());
    }

    /** Removes the window and every temporary enchantment the player holds. */
    void clear(Player p) {
        windows.remove(p.getUniqueId());
        restoreAll(p.getInventory());
        restore(p.getItemOnCursor());
    }

    void clearAll() {
        for (Player p : Bukkit.getOnlinePlayers()) clear(p);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void drop(PlayerDropItemEvent e) {
        ItemStack item = e.getItemDrop().getItemStack();
        if (tagged(item)) { restore(item); e.getItemDrop().setItemStack(item); }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void pickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) sweep(p); });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void death(PlayerDeathEvent e) {
        for (ItemStack drop : e.getDrops()) restore(drop);
        clear(e.getEntity());
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) { clear(e.getPlayer()); }

    /** Anything put into a chest, shulker box or other storage loses the temporary enchantment. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void click(InventoryClickEvent e) {
        InventoryType top = e.getView().getTopInventory().getType();
        if (top == InventoryType.CRAFTING || top == InventoryType.CREATIVE) return;
        Bukkit.getScheduler().runTask(plugin, () -> restoreAll(e.getView().getTopInventory()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void close(InventoryCloseEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top.getType() != InventoryType.CRAFTING) restoreAll(top);
    }
}
