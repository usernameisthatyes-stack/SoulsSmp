package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.ItemStack;

final class MenuListener implements Listener {
    private final SoulsPlugin plugin;

    MenuListener(SoulsPlugin plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void click(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        e.setCancelled(true);     // covers shift-click, number keys, offhand swap, drop and collect
        if (!(e.getWhoClicked() instanceof Player p) || e.getClick() == ClickType.DOUBLE_CLICK) return;
        int slot = e.getRawSlot();
        ClickType type = e.getClick();
        ItemStack current = e.getCurrentItem() == null ? null : e.getCurrentItem().clone();
        // Screens change on the next tick; Bukkit forbids reopening inside the click event.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.getOpenInventory().getTopInventory().getHolder() != menu) return;
            if (slot >= 0 && slot < menu.getInventory().getSize()) {
                var action = menu.actions.get(slot);
                if (action != null) action.accept(type);
            } else if (menu.ownInventoryClick != null && current != null && !current.getType().isAir()) {
                menu.ownInventoryClick.accept(current);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void drag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }
}
