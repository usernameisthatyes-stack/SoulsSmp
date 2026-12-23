package dev.soulssmp.item;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Craftable Souls SMP items, identified by a saved id and never by name. Anything registered
 * here appears in the recipe editor. Soul items are not here: they are soulbound and not craftable.
 */
public final class CustomItems {
    private CustomItems() {}

    public static final String FRAGMENT = "soul_fragment";
    public static final String BOOK = "restoration_book";
    public static final String SHRINE = "soul_shrine";
    private static final Map<String, Supplier<ItemStack>> ITEMS = new LinkedHashMap<>();
    private static NamespacedKey key;

    public static void init(Plugin plugin) {
        key = new NamespacedKey(plugin, "item");
        ITEMS.put(FRAGMENT, CustomItems::fragment);
        ITEMS.put(BOOK, () -> plain(Material.BOOK, BOOK, "Restoration Soul Ritual Book", BOOK,
                "Use while standing on a Soul Shrine"));
        // No model: a Soul Shrine looks exactly like a beacon.
        ITEMS.put(SHRINE, () -> plain(Material.BEACON, SHRINE, "Soul Shrine", null, "Place to create a shrine"));
    }

    public static List<String> ids() { return List.copyOf(ITEMS.keySet()); }

    /** One of the item, or null for an unknown id. */
    public static ItemStack create(String id) {
        Supplier<ItemStack> s = ITEMS.get(id);
        return s == null ? null : s.get();
    }

    /** The custom id of a stack, or null for anything else. */
    public static String id(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return id != null && ITEMS.containsKey(id) ? id : null;
    }

    private static ItemStack plain(Material base, String id, String name, String model, String hint) {
        ItemStack item = new ItemStack(base);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(Component.text(hint, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
        if (model != null) meta.setItemModel(new NamespacedKey("soulssmp", model));
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack fragment() {
        ItemStack item = new ItemStack(Material.DISC_FRAGMENT_5);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Soul Fragment", NamedTextColor.AQUA)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(Component.text("Right-click to claim 1 Energy", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)));
        meta.setItemModel(new NamespacedKey("soulssmp", FRAGMENT));
        meta.setEnchantmentGlintOverride(false);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, FRAGMENT);
        item.setItemMeta(meta);
        return item;
    }
}
