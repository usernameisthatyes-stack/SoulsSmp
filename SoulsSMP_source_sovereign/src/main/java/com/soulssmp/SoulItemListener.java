package com.soulssmp;

import org.bukkit.Material;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import java.util.ArrayList;
import java.util.List;

/** Right-click activation and soulbound protection. */
final class SoulItemListener implements Listener {
    private final SoulsPlugin plugin;

    SoulItemListener(SoulsPlugin plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.HIGH)
    public void use(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!plugin.items.isSoul(e.getItem()) || e.useItemInHand() == Event.Result.DENY) return;
        // Chests, doors and the like still open normally unless the player sneaks.
        if (e.getClickedBlock() != null && e.getClickedBlock().getType().isInteractable() && !p.isSneaking()) return;
        e.setCancelled(true);
        if (plugin.items.isOwnSoul(p, e.getItem()) && plugin.abilities.claimClick(p)) {
            // Crouch + right-click is the secondary ability (Life: Nature's Restoration, Ward: Focus).
            if (p.isSneaking() && SoulAbilityManager.hasSecondary(plugin.data.get(p.getUniqueId()).soul)) plugin.abilities.secondary(p);
            else plugin.abilities.activate(p);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void drop(PlayerDropItemEvent e) {
        ItemStack item = e.getItemDrop().getItemStack();
        if (plugin.items.isSoul(item)) { e.setCancelled(true); return; }
        // Shattered Souls cannot pass on fragments, by any inventory action or hotkey.
        if (plugin.items.isShard(item)
                && plugin.data.get(e.getPlayer().getUniqueId()).stage > 0) {
            e.setCancelled(true);
            Msg.bar(e.getPlayer(), Msg.Kind.ERROR, "SOUL SHATTERED", "A shattered Soul cannot drop fragments.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void death(PlayerDeathEvent e) {
        if (e.isCancelled()) return;
        Player p = e.getEntity();
        if (!e.getKeepInventory()) {
            for (int i = 0; i < p.getInventory().getSize(); i++) {
                if (plugin.items.isSoul(p.getInventory().getItem(i))) {
                    PlayerData d = plugin.data.get(p.getUniqueId());
                    d.soulSlot = i;      // returned to the same slot on respawn
                    plugin.data.save(d);
                    break;
                }
            }
        }
        e.getDrops().removeIf(plugin.items::isSoul);
    }

    @EventHandler
    public void itemSpawn(ItemSpawnEvent e) {
        if (plugin.items.isSoul(e.getEntity().getItemStack())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void click(InventoryClickEvent e) {
        ItemStack current = e.getCurrentItem(), cursor = e.getCursor();
        ItemStack other = e.getHotbarButton() >= 0 ? e.getWhoClicked().getInventory().getItem(e.getHotbarButton()) : null;
        if (e.getClick() == ClickType.SWAP_OFFHAND) other = e.getWhoClicked().getInventory().getItemInOffHand();
        if (!plugin.items.isSoul(current) && !plugin.items.isSoul(cursor) && !plugin.items.isSoul(other)) return;
        InventoryType top = e.getView().getTopInventory().getType();
        boolean external = top != InventoryType.CRAFTING && top != InventoryType.CREATIVE;
        if (external || isBundle(current) || isBundle(cursor) || e.getClickedInventory() == null) e.setCancelled(true);
    }

    private boolean isBundle(ItemStack item) {
        return item != null && item.getType().name().endsWith("BUNDLE");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void drag(InventoryDragEvent e) {
        if (!plugin.items.isSoul(e.getOldCursor()) || e.getView().getTopInventory().getType() == InventoryType.CRAFTING) return;
        int size = e.getView().getTopInventory().getSize();
        if (e.getRawSlots().stream().anyMatch(s -> s < size)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void entity(PlayerInteractEntityEvent e) {
        if ((e.getRightClicked() instanceof ItemFrame || e.getRightClicked() instanceof ArmorStand
                || e.getRightClicked().getType().name().equals("ALLAY"))
                && plugin.items.isSoul(e.getPlayer().getInventory().getItem(e.getHand()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void armorStand(PlayerArmorStandManipulateEvent e) {
        if (plugin.items.isSoul(e.getPlayerItem())) e.setCancelled(true);
    }

    void openInfo(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.soul == null || !d.awakened) {
            Msg.send(p, Msg.Kind.INFO, "NOT AWAKENED", "Your Soul has not awakened yet.");
            return;
        }
        Soul s = d.soul;
        Menu menu = new Menu(45, "&8" + s.plain);
        menu.set(4, plugin.items.soul(s, d.stage));
        var passives = plugin.info.passives(s);
        int[] slots = passives.size() == 2 ? new int[]{20, 24} : new int[]{22};
        for (int i = 0; i < passives.size(); i++) {
            var e = passives.get(i);
            List<String> lore = new ArrayList<>();
            lore.add("&8&lPassive");
            lore.addAll(plugin.info.legacy(e));
            menu.set(slots[i], SoulItemManager.icon(Material.PAPER, s.colorCode + e.name(), lore.toArray(String[]::new)));
        }
        var active = plugin.info.active(s);
        List<String> lore = new ArrayList<>(plugin.info.legacy(active));
        lore.add("&f&lCooldown: &e" + plugin.info.cooldownText(s));
        lore.add("&f&lControl: &7Right-click while holding" + (s == Soul.MANIPULATION ? " (crouch + right-click selects or cancels)" : ""));
        menu.set(31, SoulItemManager.icon(Material.NETHER_STAR, s.colorCode + active.name(), lore.toArray(String[]::new)));
        var extras = plugin.info.extras(s);
        int[] extraSlots = {12, 13, 14};
        for (int i = 0; i < extras.size() && i < extraSlots.length; i++) {
            List<String> le = new ArrayList<>(plugin.info.legacy(extras.get(i)));
            le.add("&f&lCooldown: &e" + SoulInfo.duration(plugin.info.extraCooldown(s, i)));
            menu.set(extraSlots[i], SoulItemManager.icon(Material.ECHO_SHARD, s.colorCode + extras.get(i).name(), le.toArray(String[]::new)));
        }
        var second = plugin.info.secondary(s);
        if (second != null) {
            List<String> l2 = new ArrayList<>(plugin.info.legacy(second));
            l2.add("&f&lCooldown: &e" + SoulInfo.duration(plugin.cooldowns.secondaryBaseSeconds(s)));
            l2.add("&f&lControl: &7Crouch + right-click while holding");
            menu.set(33, SoulItemManager.icon(Material.AMETHYST_SHARD, s.colorCode + second.name(), l2.toArray(String[]::new)));
        }
        menu.set(29, SoulItemManager.icon(Material.GHAST_TEAR, "&b&lSoul Fragments", "&f" + d.shards + " / " + SoulChargeManager.MAX,
                "&7Never spent by abilities", "&7Cooldown now: &f-" + plugin.shards.percent(plugin.shards.cooldownReduction(d.shards)) + "%",
                "&7Cut (1-5 fragments): " + plugin.shards.reductionTable(), "&7Shattered stage: " + d.stage));
        menu.set(44, SoulItemManager.icon(Material.BARRIER, "&c&lClose"), c -> p.closeInventory());
        menu.open(p);
    }
}
