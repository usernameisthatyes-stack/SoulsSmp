package dev.soulssmp.item;

import dev.soulssmp.core.SoulType;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

public final class SoulItems {
    /** A material with no right-click behaviour. The look comes from the item model. */
    private static final Material BASE = Material.DISC_FRAGMENT_5;

    private final NamespacedKey soulKey;
    private final NamespacedKey ownerKey;

    public SoulItems(Plugin plugin) {
        soulKey = new NamespacedKey(plugin, "soul");
        ownerKey = new NamespacedKey(plugin, "owner");
    }

    /** @param owner null for display copies (menus and the animation). */
    public ItemStack create(SoulType type, UUID owner) {
        ItemStack item = new ItemStack(BASE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(type.displayName() + " Soul", TextColor.color(type.rgb()), TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        if (owner != null) {
            meta.lore(List.of(Component.text("Soulbound", NamedTextColor.DARK_GRAY)
                    .decoration(TextDecoration.ITALIC, false)));
            meta.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, owner.toString());
        }
        meta.setItemModel(new NamespacedKey("soulssmp", "soul_" + type.id()));
        meta.setMaxStackSize(1);
        // The soul-coloured glint is part of the animated texture; vanilla glint is always purple.
        meta.setEnchantmentGlintOverride(false);
        meta.getPersistentDataContainer().set(soulKey, PersistentDataType.STRING, type.id());
        item.setItemMeta(meta);
        return item;
    }

    public String soulId(ItemStack item) { return read(item, soulKey); }
    public String owner(ItemStack item) { return read(item, ownerKey); }
    public boolean isSoul(ItemStack item) { return soulId(item) != null; }

    private String read(ItemStack item, NamespacedKey key) {
        if (item == null || item.getType() != BASE || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }
}
