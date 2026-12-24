package dev.soulssmp.item;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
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
        // One fragment is always 1 Energy, so the lore is fixed and fragments stack.
        ITEMS.put(FRAGMENT, () -> styled(Material.AMETHYST_SHARD, FRAGMENT, "§bSoul Fragment",
                "§7A fragment of a shattered soul.", "§bUsed to restore lost Soul Energy.",
                "§7Energy: §b1", "§8SOULS SMP"));
        ITEMS.put(BOOK, () -> styled(Material.ENCHANTED_BOOK, BOOK, "§aRestoration Book",
                "§7An ancient ritual containing the power", "§7to restore a shattered soul.",
                "§6Requires a Soul Shrine.", "§bRequires 5 Soul Fragments.", "§8SOULS SMP"));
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

    /** An item with its own texture. The glint is part of the texture, so the vanilla one is off. */
    private static ItemStack styled(Material base, String id, String name, String... lore) {
        ItemStack item = new ItemStack(base);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(line(name));
        meta.lore(Arrays.stream(lore).map(CustomItems::line).toList());
        meta.setItemModel(new NamespacedKey("soulssmp", id));
        meta.setEnchantmentGlintOverride(false);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        return item;
    }

    private static Component line(String legacy) {
        return LegacyComponentSerializer.legacySection().deserialize(legacy)
                .decoration(TextDecoration.ITALIC, false);
    }
}
