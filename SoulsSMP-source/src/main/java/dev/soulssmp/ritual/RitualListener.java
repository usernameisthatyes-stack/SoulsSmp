package dev.soulssmp.ritual;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/** Freezes everything a player could do while the animation runs. */
public final class RitualListener implements Listener {
    private final RitualManager rituals;

    public RitualListener(RitualManager rituals) { this.rituals = rituals; }

    private void block(Object who, Cancellable event) {
        if (who instanceof Player p && rituals.active(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST) public void on(PlayerInteractEvent e) { if (rituals.active(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void on(PlayerInteractEntityEvent e) { block(e.getPlayer(), e); }
    @EventHandler(priority = EventPriority.LOWEST) public void on(PlayerDropItemEvent e) { block(e.getPlayer(), e); }
    @EventHandler(priority = EventPriority.LOWEST) public void on(PlayerSwapHandItemsEvent e) { block(e.getPlayer(), e); }
    @EventHandler(priority = EventPriority.LOWEST) public void on(PlayerCommandPreprocessEvent e) { block(e.getPlayer(), e); }
    @EventHandler(priority = EventPriority.LOWEST) public void on(InventoryClickEvent e) { block(e.getWhoClicked(), e); }
    @EventHandler(priority = EventPriority.LOWEST) public void on(InventoryOpenEvent e) { block(e.getPlayer(), e); }
    @EventHandler(priority = EventPriority.LOWEST) public void on(EntityDamageEvent e) { block(e.getEntity(), e); }
    @EventHandler(priority = EventPriority.LOWEST) public void on(EntityDamageByEntityEvent e) { block(e.getDamager(), e); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(PlayerTeleportEvent e) {
        // PLUGIN is this animation or another plugin; UNKNOWN includes movement corrections.
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.PLUGIN
                && e.getCause() != PlayerTeleportEvent.TeleportCause.UNKNOWN) block(e.getPlayer(), e);
    }
}
