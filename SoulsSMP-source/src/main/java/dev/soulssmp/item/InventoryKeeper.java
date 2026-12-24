package dev.soulssmp.item;

import dev.soulssmp.core.PlayerStore;
import dev.soulssmp.core.Reconciler;
import dev.soulssmp.core.SoulType;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/** Safety net: whatever happens, each player ends up with exactly their one soul item. */
public final class InventoryKeeper {
    private static final int OFFHAND = 40;
    private static final int CURSOR = -2;

    private final SoulItems items;
    private final PlayerStore store;

    /** Players whose soul item is in a ritual and must not be handed back yet. */
    private Predicate<UUID> withheld = id -> false;

    public void withhold(Predicate<UUID> withheld) { this.withheld = withheld; }

    public InventoryKeeper(SoulItems items, PlayerStore store) {
        this.items = items;
        this.store = store;
    }

    public void reconcile(Player player) {
        if (player.isDead()) return;
        PlayerInventory inv = player.getInventory();
        List<Reconciler.Found> found = new ArrayList<>();
        // Hotbar and main (0-35), then offhand, then armour, then cursor.
        for (int slot = 0; slot < 36; slot++) collect(found, slot, inv.getItem(slot), true);
        collect(found, OFFHAND, inv.getItem(OFFHAND), true);
        for (int slot = 36; slot < 40; slot++) collect(found, slot, inv.getItem(slot), false);
        collect(found, CURSOR, player.getItemOnCursor(), true);

        SoulType soul = store.revealed(player.getUniqueId()) && !withheld.test(player.getUniqueId())
                ? store.soul(player.getUniqueId()) : null;
        Reconciler.Plan plan = Reconciler.plan(found, soul == null ? null : soul.id(),
                player.getUniqueId().toString());
        // Update the text on the copy being kept (trimmed and missing ones are created fresh below).
        for (Reconciler.Found f : found) {
            if (plan.remove().contains(f.slot()) || plan.trim() == f.slot()) continue;
            ItemStack item = f.slot() == CURSOR ? player.getItemOnCursor() : inv.getItem(f.slot());
            item = items.refresh(item);
            if (item == null) continue;
            if (f.slot() == CURSOR) player.setItemOnCursor(item);
            else inv.setItem(f.slot(), item);
        }
        for (int slot : plan.remove()) {
            if (slot == CURSOR) player.setItemOnCursor(null);
            else inv.setItem(slot, null);
        }
        if (plan.trim() == CURSOR) player.setItemOnCursor(items.create(soul, player.getUniqueId()));
        else if (plan.trim() >= 0) inv.setItem(plan.trim(), items.create(soul, player.getUniqueId()));
        if (plan.missing()) give(inv, items.create(soul, player.getUniqueId()));
    }

    /** Removes the player's soul items from every slot but the one about to receive one. */
    public void keepOnly(Player player, int keep) {
        PlayerInventory inv = player.getInventory();
        for (int slot = 0; slot < inv.getSize(); slot++) {
            if (slot != keep && items.isSoul(inv.getItem(slot))) inv.setItem(slot, null);
        }
    }

    /** Hotbar first, then offhand, then main inventory. A full inventory is retried on the next sweep. */
    private void give(PlayerInventory inv, ItemStack item) {
        for (int slot = 0; slot < 9; slot++) {
            if (isEmpty(inv.getItem(slot))) { inv.setItem(slot, item); return; }
        }
        if (isEmpty(inv.getItem(OFFHAND))) { inv.setItem(OFFHAND, item); return; }
        for (int slot = 9; slot < 36; slot++) {
            if (isEmpty(inv.getItem(slot))) { inv.setItem(slot, item); return; }
        }
    }

    /** Removes owned soul items from a non-player inventory. Ownerless menu icons stay. */
    public void purge(Inventory inventory) {
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (items.owner(inventory.getItem(slot)) != null) inventory.setItem(slot, null);
        }
    }

    private static boolean isEmpty(ItemStack item) { return item == null || item.getType().isAir(); }

    private void collect(List<Reconciler.Found> out, int slot, ItemStack item, boolean legal) {
        String soul = items.soulId(item);
        if (soul != null) out.add(new Reconciler.Found(slot, soul, items.owner(item), item.getAmount(), legal));
    }
}
