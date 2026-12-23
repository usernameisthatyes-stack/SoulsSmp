package dev.soulssmp.gui;

import java.util.Arrays;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Shared parts of the admin menus. The holder is how a menu is recognised, never its title. */
final class Menu implements InventoryHolder {
    enum Kind { MAIN, PLAYERS, MANAGE, COOLDOWNS, SOUL, PICK, RECIPES, EDITOR }

    final Kind kind;
    /** The kind-specific subject: a player UUID, a custom item id, or null. */
    final Object subject;
    int page;
    private Inventory inventory;

    private Menu(Kind kind, Object subject) {
        this.kind = kind;
        this.subject = subject;
    }

    @Override public Inventory getInventory() { return inventory; }

    static Menu of(Kind kind, Object subject, int size, String title) {
        Menu menu = new Menu(kind, subject);
        menu.inventory = Bukkit.createInventory(menu, size, text(title, NamedTextColor.DARK_PURPLE));
        ItemStack pane = button(Material.BLACK_STAINED_GLASS_PANE, " ", NamedTextColor.BLACK);
        for (int i = 0; i < size; i++) menu.inventory.setItem(i, pane);
        return menu;
    }

    static Component text(String s, NamedTextColor color) {
        return Component.text(s, color).decoration(TextDecoration.ITALIC, false);
    }

    static ItemStack button(Material material, String name, NamedTextColor color, String... lore) {
        return named(new ItemStack(material), name, color, lore);
    }

    static ItemStack named(ItemStack item, String name, NamedTextColor color, String... lore) {
        ItemMeta meta = item.getItemMeta();
        meta.displayName(text(name, color));
        List<Component> lines = Arrays.stream(lore).map(l -> text(l, NamedTextColor.GRAY)).toList();
        meta.lore(lines);
        item.setItemMeta(meta);
        return item;
    }
}
