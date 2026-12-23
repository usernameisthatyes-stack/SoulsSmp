package dev.soulssmp.gui;

import dev.soulssmp.item.CustomItems;
import dev.soulssmp.item.SoulItems;
import dev.soulssmp.recipe.RecipeManager;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * The 3x3 recipe editor. The grid holds copies: nothing is ever taken from the admin,
 * so closing or discarding cannot lose or duplicate items.
 */
public final class RecipeGui implements Listener {
    private static final int[] GRID = {11, 12, 13, 20, 21, 22, 29, 30, 31};
    private static final int OUTPUT = 24;
    private static final int SAVE = 38;
    private static final int DISCARD = 42;

    private final Plugin plugin;
    private final RecipeManager recipes;
    private final SoulItems souls;
    private Consumer<Player> back = Player::closeInventory;

    public RecipeGui(Plugin plugin, RecipeManager recipes, SoulItems souls) {
        this.plugin = plugin;
        this.recipes = recipes;
        this.souls = souls;
    }

    public void onBack(Consumer<Player> back) { this.back = back; }

    void open(Player player, String id) {
        Menu menu = Menu.of(Menu.Kind.EDITOR, id, 45, "Recipe Editor");
        Inventory inv = menu.getInventory();
        List<String> saved = recipes.get(id);
        for (int i = 0; i < 9; i++) inv.setItem(GRID[i], saved == null ? null : RecipeManager.display(saved.get(i)));
        inv.setItem(OUTPUT, CustomItems.create(id));
        inv.setItem(SAVE, Menu.button(Material.LIME_STAINED_GLASS_PANE, "Save Recipe", NamedTextColor.GREEN));
        inv.setItem(DISCARD, Menu.button(Material.RED_STAINED_GLASS_PANE, "Discard Changes", NamedTextColor.RED));
        player.openInventory(inv);
    }

    private static int gridIndex(int raw) {
        for (int i = 0; i < 9; i++) if (GRID[i] == raw) return i;
        return -1;
    }

    private void put(Player player, Inventory inv, int slot, ItemStack source) {
        if (souls.isSoul(source)) {
            player.sendMessage(Menu.text("Soul items cannot be ingredients.", NamedTextColor.RED));
            return;
        }
        ItemStack copy = null;
        if (source != null && !source.getType().isAir()) {
            copy = source.clone();
            copy.setAmount(1);
        }
        inv.setItem(slot, copy);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder(false) instanceof Menu menu) || menu.kind != Menu.Kind.EDITOR) return;
        if (!(e.getWhoClicked() instanceof Player player) || !player.hasPermission(AdminGui.PERMISSION)) {
            e.setCancelled(true);
            return;
        }
        int raw = e.getRawSlot();
        boolean own = raw >= top.getSize();
        ClickType click = e.getClick();
        // Plain clicks in the admin's own inventory are allowed, to pick ingredients up.
        if (own && (click == ClickType.LEFT || click == ClickType.RIGHT)) return;
        e.setCancelled(true);
        if (own) {
            if (!e.isShiftClick()) return;
            for (int slot : GRID) {
                if (top.getItem(slot) == null) {
                    put(player, top, slot, e.getCurrentItem());
                    return;
                }
            }
        } else if (gridIndex(raw) >= 0) {
            put(player, top, raw, e.getCursor());
        } else if (raw == DISCARD) {
            later(() -> back.accept(player));
        } else if (raw == SAVE) {
            List<String> grid = new ArrayList<>();
            for (int slot : GRID) grid.add(RecipeManager.entry(top.getItem(slot)));
            String error = recipes.save((String) menu.subject, grid, player.getWorld());
            if (error != null) {
                player.sendMessage(Menu.text(error, NamedTextColor.RED));
                return;
            }
            player.sendMessage(Menu.text("Recipe saved.", NamedTextColor.GREEN));
            later(() -> back.accept(player));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder(false) instanceof Menu menu) || menu.kind != Menu.Kind.EDITOR) return;
        if (e.getRawSlots().stream().noneMatch(raw -> raw < top.getSize())) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player player) || !player.hasPermission(AdminGui.PERMISSION)) return;
        for (int raw : e.getRawSlots()) if (gridIndex(raw) >= 0) put(player, top, raw, e.getOldCursor());
    }

    private void later(Runnable task) { Bukkit.getScheduler().runTask(plugin, task); }
}
