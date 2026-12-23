package dev.soulssmp.item;

import dev.soulssmp.core.Energy;
import dev.soulssmp.core.PlayerStore;
import dev.soulssmp.core.SoulLore;
import dev.soulssmp.core.SoulText;
import dev.soulssmp.core.SoulType;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

public final class SoulItems {
    /** A material with no right-click behaviour. The look comes from the item model. */
    private static final Material BASE = Material.DISC_FRAGMENT_5;

    private final PlayerStore store;
    private final int startingEnergy;
    private final NamespacedKey soulKey;
    private final NamespacedKey ownerKey;

    /** Fingerprint of the tooltip on an item, so outdated items are rewritten exactly once. */
    private final NamespacedKey loreKey;

    public SoulItems(Plugin plugin, PlayerStore store, int startingEnergy) {
        this.store = store;
        this.startingEnergy = startingEnergy;
        loreKey = new NamespacedKey(plugin, "lore");
        soulKey = new NamespacedKey(plugin, "soul");
        ownerKey = new NamespacedKey(plugin, "owner");
    }

    /** @param owner null for display copies (menus and the animation). */
    public ItemStack create(SoulType type, UUID owner) {
        ItemStack item = new ItemStack(BASE);
        ItemMeta meta = item.getItemMeta();
        applyText(meta, type, owner != null);
        if (owner != null) {
            meta.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, owner.toString());
        }
        meta.setItemModel(model(type, stage(owner)));
        meta.setMaxStackSize(1);
        // The soul-coloured glint is part of the animated texture; vanilla glint is always purple.
        meta.setEnchantmentGlintOverride(false);
        meta.getPersistentDataContainer().set(soulKey, PersistentDataType.STRING, type.id());
        item.setItemMeta(meta);
        return item;
    }

    /**
     * Brings an owned item made by an older version up to the current name and lore.
     * Nothing else on the item changes. Returns true if the stack was modified.
     */
    public boolean refresh(ItemStack item) {
        SoulType type = SoulType.byId(soulId(item));
        if (type == null || owner(item) == null) return false;
        ItemMeta meta = item.getItemMeta();
        Integer current = meta.getPersistentDataContainer().get(loreKey, PersistentDataType.INTEGER);
        int stage = stage(UUID.fromString(owner(item)));
        NamespacedKey model = model(type, stage);
        if (current != null && current == fingerprint(type, true) && model.equals(meta.getItemModel())) return false;
        applyText(meta, type, true);
        meta.setItemModel(model);
        item.setItemMeta(meta);
        return true;
    }

    private int stage(UUID owner) {
        return owner == null ? 0 : Energy.stage(store.energy(owner, startingEnergy));
    }

    private static NamespacedKey model(SoulType type, int stage) {
        return new NamespacedKey("soulssmp", "soul_" + type.id() + (stage == 0 ? "" : "_" + stage));
    }

    private void applyText(ItemMeta meta, SoulType type, boolean soulbound) {
        meta.displayName(parse(SoulLore.name(type)));
        meta.lore(lore(type, soulbound).stream().map(SoulItems::parse).toList());
        meta.getPersistentDataContainer().set(loreKey, PersistentDataType.INTEGER, fingerprint(type, soulbound));
    }

    private List<String> lore(SoulType type, boolean soulbound) {
        SoulText text = SoulText.of(type);
        return SoulLore.lines(type, text.passives(), List.of(text.ability()), soulbound);
    }

    private int fingerprint(SoulType type, boolean soulbound) {
        return (SoulLore.name(type) + lore(type, soulbound)).hashCode();
    }

    private static Component parse(String line) {
        return MiniMessage.miniMessage().deserialize(line).decoration(TextDecoration.ITALIC, false);
    }

    public String soulId(ItemStack item) { return read(item, soulKey); }
    public String owner(ItemStack item) { return read(item, ownerKey); }
    public boolean isSoul(ItemStack item) { return soulId(item) != null; }

    private String read(ItemStack item, NamespacedKey key) {
        if (item == null || item.getType() != BASE || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }
}
