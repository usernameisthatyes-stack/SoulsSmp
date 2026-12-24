package dev.soulssmp.item;

import com.destroystokyo.paper.event.inventory.PrepareResultEvent;
import dev.soulssmp.core.ClickRules;
import dev.soulssmp.restoration.RestorationManager;
import java.util.Arrays;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/** Blocks every route by which a soul item could leave its owner's inventory. */
public final class ItemGuardListener implements Listener {
    private final SoulItems items;
    private final InventoryKeeper keeper;

    private final RestorationManager restoration;

    public ItemGuardListener(SoulItems items, InventoryKeeper keeper, RestorationManager restoration) {
        this.restoration = restoration;
        this.items = items;
        this.keeper = keeper;
    }

    private static boolean ownView(InventoryView view) {
        InventoryType type = view.getTopInventory().getType();
        return type == InventoryType.CRAFTING || type == InventoryType.CREATIVE;
    }

    private static boolean bundle(ItemStack item) {
        return item != null && item.getType().name().endsWith("BUNDLE");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (e instanceof InventoryCreativeEvent) return;
        if (!(e.getWhoClicked() instanceof Player player)) return;
        PlayerInventory own = player.getInventory();
        ItemStack current = e.getCurrentItem();
        ItemStack cursor = e.getCursor();
        ItemStack swap = null;
        if (e.getClick() == ClickType.NUMBER_KEY && e.getHotbarButton() >= 0) swap = own.getItem(e.getHotbarButton());
        else if (e.getClick() == ClickType.SWAP_OFFHAND) swap = own.getItemInOffHand();

        boolean ownSlot = own.equals(e.getClickedInventory()) && (e.getSlot() < 36 || e.getSlot() == 40);
        InventoryAction action = e.getAction();
        ClickRules.Click click = new ClickRules.Click(
                ownView(e.getView()), ownSlot, e.getClickedInventory() == null, e.isShiftClick(),
                e.getClick() == ClickType.DROP || e.getClick() == ClickType.CONTROL_DROP,
                action == InventoryAction.CLONE_STACK || e.getClick() == ClickType.MIDDLE,
                action == InventoryAction.COLLECT_TO_CURSOR,
                items.isSoul(current), items.isSoul(cursor), items.isSoul(swap),
                bundle(current) || bundle(cursor) || bundle(swap));
        if (!ClickRules.allowed(click)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (!items.isSoul(e.getOldCursor())) return;
        InventoryView view = e.getView();
        for (int raw : e.getRawSlots()) {
            int slot = view.convertSlot(raw);
            if (!(view.getInventory(raw) instanceof PlayerInventory) || (slot >= 36 && slot != 40)) {
                e.setCancelled(true);
                return;
            }
        }
    }

    /**
     * The creative screen edits slots client-side and only reports the result, so a move looks
     * like "this slot is now X". Picking up and placing are allowed: placing removes every other
     * copy, and the keeper restores a soul that was never placed. Dropping stays blocked.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCreative(InventoryCreativeEvent e) {
        ItemStack cursor = e.getCursor();
        if (!items.isSoul(cursor) && !items.isSoul(e.getCurrentItem())) return;
        // Slot -999 is a drop from the creative screen.
        boolean outside = e.getRawSlot() < 0;
        boolean armour = e.getSlotType() == InventoryType.SlotType.ARMOR;
        boolean foreign = items.isSoul(cursor)
                && !e.getWhoClicked().getUniqueId().toString().equals(items.owner(cursor));
        if (outside || foreign || (items.isSoul(cursor) && armour)) e.setCancelled(true);
        // The keeper may have handed back a soul while this one was being carried.
        else if (items.isSoul(cursor) && e.getWhoClicked() instanceof Player player) {
            keeper.keepOnly(player, e.getSlot());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (items.isSoul(e.getItemDrop().getItemStack())
                && !restoration.tryOffer(e.getPlayer(), e.getItemDrop())) e.setCancelled(true);
    }

    /** Catches every other way an item could appear in the world. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSpawn(ItemSpawnEvent e) {
        if (items.isSoul(e.getEntity().getItemStack()) && !restoration.isOffering(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!items.isSoul(e.getItem().getItemStack())) return;
        if (!(e.getEntity() instanceof Player player && restoration.reclaim(player, e.getItem()))) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHopperPickup(InventoryPickupItemEvent e) {
        if (items.isSoul(e.getItem().getItemStack())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHopperMove(InventoryMoveItemEvent e) {
        if (items.isSoul(e.getItem())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent e) {
        if (items.isSoul(e.getItem())) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        // Removed from the drops here; the keeper gives it back after respawn.
        e.getDrops().removeIf(items::isSoul);
    }

    @EventHandler
    public void onOpen(InventoryOpenEvent e) {
        var top = e.getInventory();
        if (!(top instanceof PlayerInventory)) keeper.purge(top);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory() instanceof PlayerInventory) && e.getInventory().getType() != InventoryType.CRAFTING) {
            keeper.purge(e.getInventory());
        }
    }

    @EventHandler
    public void onPrepareCraft(PrepareItemCraftEvent e) {
        if (Arrays.stream(e.getInventory().getMatrix()).anyMatch(items::isSoul)) e.getInventory().setResult(null);
    }

    @EventHandler
    public void onPrepareResult(PrepareResultEvent e) {
        if (Arrays.stream(e.getInventory().getContents()).anyMatch(items::isSoul)) e.setResult(null);
    }

    // ---- world interactions that take the held item ----

    private boolean holdingSoul(Player player, EquipmentSlot hand) {
        return hand != null && items.isSoul(player.getInventory().getItem(hand));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntity(PlayerInteractEntityEvent e) {
        if (holdingSoul(e.getPlayer(), e.getHand())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityAt(PlayerInteractAtEntityEvent e) {
        if (holdingSoul(e.getPlayer(), e.getHand())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        if (items.isSoul(e.getPlayerItem())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onBlock(PlayerInteractEvent e) {
        Block block = e.getClickedBlock();
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || block == null) return;
        Material type = block.getType();
        PlayerInventory inv = e.getPlayer().getInventory();
        // A powered shelf swaps the whole hotbar, so any hotbar soul blocks it.
        if (Tag.WOODEN_SHELVES.isTagged(type)) {
            for (int slot = 0; slot < 9; slot++) {
                if (items.isSoul(inv.getItem(slot))) { e.setUseInteractedBlock(Event.Result.DENY); return; }
            }
        }
        boolean takesItem = type == Material.DECORATED_POT || type == Material.FLOWER_POT
                || type == Material.CHISELED_BOOKSHELF || Tag.WOODEN_SHELVES.isTagged(type);
        if (takesItem && holdingSoul(e.getPlayer(), e.getHand())) e.setUseInteractedBlock(Event.Result.DENY);
    }
}
