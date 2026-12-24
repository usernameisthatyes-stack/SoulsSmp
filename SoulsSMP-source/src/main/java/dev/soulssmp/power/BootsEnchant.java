package dev.soulssmp.power;

import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * Lends an enchantment to worn boots. The boots are marked, and the mark is stripped the moment
 * they leave the feet. Boots that already had the enchantment are never touched.
 */
public final class BootsEnchant implements Listener {
    private final Enchantment enchantment;
    private final int level;
    private final NamespacedKey mark;

    public BootsEnchant(Powers powers, Enchantment enchantment, int level) {
        this.enchantment = enchantment;
        this.level = level;
        this.mark = new NamespacedKey(powers.plugin, "lent_" + enchantment.getKey().getKey());
    }

    private boolean marked(ItemStack item) {
        return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(mark);
    }

    public ItemStack strip(ItemStack item) {
        if (!marked(item)) return item;
        ItemMeta meta = item.getItemMeta();
        meta.removeEnchant(enchantment);
        meta.getPersistentDataContainer().remove(mark);
        item.setItemMeta(meta);
        return item;
    }

    private void lend(ItemStack boots) {
        if (boots == null || boots.getType().isAir() || boots.containsEnchantment(enchantment)) return;
        ItemMeta meta = boots.getItemMeta();
        meta.addEnchant(enchantment, level, true);
        meta.getPersistentDataContainer().set(mark, PersistentDataType.BYTE, (byte) 1);
        boots.setItemMeta(meta);
    }

    /** Call every tick. */
    public void tick(Predicate<Player> active) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean on = active.test(p);
            PlayerInventory inv = p.getInventory();
            for (int slot = 0; slot < inv.getSize(); slot++) {
                ItemStack item = inv.getItem(slot);
                if (marked(item) && (slot != 36 || !on)) inv.setItem(slot, strip(item));
            }
            if (marked(p.getItemOnCursor())) p.setItemOnCursor(strip(p.getItemOnCursor()));
            ItemStack boots = inv.getBoots();
            if (on && boots != null && !boots.containsEnchantment(enchantment)) {
                lend(boots);
                inv.setBoots(boots);
            }
        }
    }

    public void cleanup(Player p) {
        PlayerInventory inv = p.getInventory();
        for (int slot = 0; slot < inv.getSize(); slot++) {
            if (marked(inv.getItem(slot))) inv.setItem(slot, strip(inv.getItem(slot)));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        if (marked(e.getCurrentItem())) e.setCurrentItem(strip(e.getCurrentItem()));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent e) {
        e.getItemDrop().setItemStack(strip(e.getItemDrop().getItemStack()));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        e.getDrops().forEach(this::strip);
        e.getItemsToKeep().forEach(this::strip);
        cleanup(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) { cleanup(e.getPlayer()); }
}
