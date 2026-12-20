package com.soulssmp;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import java.util.ArrayList;
import java.util.List;

final class SoulRecipesGUI {
    private final SoulsPlugin plugin;
    private final RecipeEditorGUI editor;

    SoulRecipesGUI(SoulsPlugin plugin) {
        this.plugin = plugin;
        this.editor = new RecipeEditorGUI(plugin, this);
    }

    void openMain(Player p, String selected) {
        if (!SoulsPlugin.isAdmin(p)) { p.closeInventory(); return; }
        Menu menu = new Menu(54, "&8Soul Fragment Recipes");
        menu.set(4, plugin.items.shard(1));
        ItemStack reforger = plugin.items.reforger();
        ItemMeta rm = reforger.getItemMeta();
        List<net.kyori.adventure.text.Component> lore = new ArrayList<>(rm.lore());
        lore.add(Text.of(""));
        lore.add(Text.of("&eClick to view its recipe"));
        rm.lore(lore);
        reforger.setItemMeta(rm);
        menu.set(6, reforger, c -> openReforger(p));
        int slot = 19;
        for (RecipeManager.Entry e : plugin.recipes.entries.values()) {
            if (slot > 34) break;
            if (slot == 26) slot = 28;
            boolean chosen = e.id.equals(selected);
            menu.set(slot++, SoulItemManager.icon(chosen ? Material.KNOWLEDGE_BOOK : Material.BOOK,
                    (chosen ? "&b» " : "&f") + "Recipe " + e.id,
                    e.enabled ? "&aEnabled" : "&cDisabled", "&7" + (e.shaped ? "Shaped" : "Shapeless") + ", makes " + e.amount,
                    "&8Click to select"), c -> openMain(p, e.id));
        }
        menu.set(45, SoulItemManager.icon(Material.ARROW, "&fBack", "&7Clear selection"), c -> openMain(p, null));
        menu.set(47, SoulItemManager.icon(Material.EMERALD, "&aCreate recipe"), c -> {
            if (plugin.recipes.entries.size() >= 14) { Msg.send(p, Msg.Kind.ERROR, "RECIPE LIMIT", "You can have at most 14 recipes."); return; }
            RecipeManager.Entry entry = new RecipeManager.Entry();
            entry.id = "r" + Long.toString(System.currentTimeMillis(), 36);
            editor.open(p, entry, -1);
        });
        RecipeManager.Entry current = selected == null ? null : plugin.recipes.entries.get(selected);
        if (current != null) {
            menu.set(48, SoulItemManager.icon(Material.WRITABLE_BOOK, "&eEdit recipe"), c -> editor.open(p, current.copy(), -1));
            menu.set(49, SoulItemManager.icon(current.enabled ? Material.LIME_DYE : Material.GRAY_DYE,
                    current.enabled ? "&aDisable recipe" : "&7Enable recipe"), c -> {
                plugin.recipes.toggle(current.id);
                openMain(p, current.id);
            });
            menu.set(50, SoulItemManager.icon(Material.LAVA_BUCKET, "&cDelete recipe", "&7Shift-click to confirm"), c -> {
                if (!c.isShiftClick()) return;
                plugin.recipes.delete(current.id);
                openMain(p, null);
            });
        }
        menu.set(53, SoulItemManager.icon(Material.BARRIER, "&cClose"), c -> p.closeInventory());
        menu.open(p);
    }

    /** The Soul Reforger crafting recipe, shown as a 3x3 grid. Operators can shift-click the result to take one. */
    void openReforger(Player p) {
        if (!SoulsPlugin.isAdmin(p)) { p.closeInventory(); return; }
        Menu menu = new Menu(45, "&8Soul Reforger Recipe");
        Material[] grid = plugin.reforger.recipeGrid();
        int[] slots = {10, 11, 12, 19, 20, 21, 28, 29, 30};
        for (int i = 0; i < 9; i++) {
            if (grid[i] == null) { menu.set(slots[i], SoulItemManager.icon(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "&7Empty")); continue; }
            ItemStack ingredient = new ItemStack(grid[i]);
            ItemMeta meta = ingredient.getItemMeta();
            meta.lore(List.of(Text.of("&8Ingredient")));
            ingredient.setItemMeta(meta);
            menu.set(slots[i], ingredient);
        }
        menu.set(23, SoulItemManager.icon(Material.ARROW, "&7Crafts into", plugin.reforger.recipeActive() ? "&aRecipe enabled" : "&cRecipe disabled (reforger.recipe.enabled)"));
        ItemStack result = plugin.items.reforger();
        ItemMeta rm = result.getItemMeta();
        List<net.kyori.adventure.text.Component> lore = new ArrayList<>(rm.lore());
        lore.add(Text.of(""));
        lore.add(Text.of("&eShift-click to take one"));
        rm.lore(lore);
        result.setItemMeta(rm);
        menu.set(25, result, c -> {
            if (!c.isShiftClick()) return;
            plugin.shards.giveOrQueue(p, plugin.items.reforger());
            Msg.send(p, Msg.Kind.SUCCESS, "SOUL REFORGER", "You received a Soul Reforger.");
        });
        menu.set(36, SoulItemManager.icon(Material.ARROW, "&fBack"), c -> openMain(p, null));
        menu.set(44, SoulItemManager.icon(Material.BARRIER, "&cClose"), c -> p.closeInventory());
        menu.open(p);
    }
}
