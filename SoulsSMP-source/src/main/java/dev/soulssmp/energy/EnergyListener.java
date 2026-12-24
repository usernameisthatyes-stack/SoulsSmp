package dev.soulssmp.energy;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import dev.soulssmp.core.Energy;
import dev.soulssmp.core.PlayerStore;
import dev.soulssmp.item.CustomItems;
import dev.soulssmp.ritual.RitualManager;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;

/** Claiming fragments, death drops and the kill cooldown reset. */
public final class EnergyListener implements Listener {
    private final PlayerStore store;
    private final EnergyService energy;
    private final RitualManager rituals;
    /** Players whose current death is already handled. */
    private final Set<UUID> dead = new HashSet<>();
    private final Map<UUID, Integer> lastClaim = new HashMap<>();

    public EnergyListener(PlayerStore store, EnergyService energy, RitualManager rituals) {
        this.store = store;
        this.energy = energy;
        this.rituals = rituals;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (!e.getAction().isRightClick() || e.getHand() == null) return;
        Player player = e.getPlayer();
        ItemStack item = player.getInventory().getItem(e.getHand());
        if (!CustomItems.FRAGMENT.equals(CustomItems.id(item))) return;
        if (e.getClickedBlock() != null && !player.isSneaking() && e.getClickedBlock().getType().isInteractable()) return;
        e.setCancelled(true);
        Integer now = Bukkit.getCurrentTick();
        if (now.equals(lastClaim.put(player.getUniqueId(), now))) return;

        UUID id = player.getUniqueId();
        if (rituals.active(player) || !store.revealed(id)) {
            fail(player, "You do not have a soul yet.");
        } else if (player.getGameMode() == GameMode.CREATIVE) {
            fail(player, "Fragments cannot be claimed in creative mode.");
        } else if (energy.energy(id) <= Energy.MIN) {
            fail(player, "Your soul is shattered. It needs a Restoration Ritual.");
        } else if (energy.energy(id) >= Energy.MAX) {
            fail(player, "Your Energy is already 10/10.");
        } else {
            // Consume first: a fragment can never pay out twice.
            item.setAmount(item.getAmount() - 1);
            energy.setEnergy(id, energy.energy(id) + 1);
            player.sendMessage(Component.text("Energy claimed: " + energy.energy(id) + "/10", NamedTextColor.GREEN));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getPlayer();
        UUID id = victim.getUniqueId();
        if (!store.revealed(id) || rituals.active(victim) || !dead.add(id)) return;
        Player killer = victim.getKiller();
        if (killer != null && !killer.equals(victim)) store.resetCooldowns(killer.getUniqueId());
        // With keep inventory nothing drops, so no Energy is lost either.
        if (!e.getKeepInventory() && energy.energy(id) > Energy.MIN) {
            energy.setEnergy(id, energy.energy(id) - 1);
            victim.getWorld().dropItemNaturally(victim.getLocation(), CustomItems.create(CustomItems.FRAGMENT));
        }
    }

    @EventHandler
    public void onRespawn(PlayerPostRespawnEvent e) { dead.remove(e.getPlayer().getUniqueId()); }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!e.getPlayer().isDead()) dead.remove(e.getPlayer().getUniqueId());
    }

    private static void fail(Player player, String message) {
        player.sendMessage(Component.text(message, NamedTextColor.RED));
    }
}
