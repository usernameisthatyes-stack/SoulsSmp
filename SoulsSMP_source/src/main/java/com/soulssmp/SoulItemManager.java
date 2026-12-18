package com.soulssmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import java.util.ArrayList;
import java.util.List;

final class SoulItemManager {
    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V"};
    private final SoulsPlugin plugin;
    private final NamespacedKey soulKey, shardKey, ownerKey, stageKey, shardIdKey, shardOwnerKey, reforgerKey;

    SoulItemManager(SoulsPlugin plugin) {
        this.plugin = plugin;
        soulKey = new NamespacedKey(plugin, "soul");
        shardKey = new NamespacedKey(plugin, "shard");
        ownerKey = new NamespacedKey(plugin, "owner");
        stageKey = new NamespacedKey(plugin, "stage");
        shardIdKey = new NamespacedKey(plugin, "shard_id");
        shardOwnerKey = new NamespacedKey(plugin, "shard_owner");
        reforgerKey = new NamespacedKey(plugin, "soul_reforger");
    }

    static ItemStack icon(Material type, String name, String... lore) {
        ItemStack item = new ItemStack(type);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Text.of(name));
        meta.lore(java.util.Arrays.stream(lore).map(Text::of).toList());
        item.setItemMeta(meta);
        return item;
    }

    ItemStack shard(int amount) {
        ItemStack item = icon(Material.GHAST_TEAR, "&b&lSoul Shard",
                "&f&lWhat it is", "&7A crystal fragment of a lost soul.", "",
                "&f&lWhat it restores", "&7One Soul Shard charge (maximum 5/5).", "&7On a shattered Soul: one shattered stage.", "",
                "&f&lHow to use", "&7Right-click to restore it.", "&7More shards = faster ability recharge.");
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey("soulssmp", "soul_shard"));
        meta.getPersistentDataContainer().set(shardKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        item.setAmount(amount);
        return item;
    }

    /** The Soul Reforger: a one-use recipe-style book (teal) that rerolls the holder's Soul at random. */
    ItemStack reforger() {
        ItemStack item = icon(Material.KNOWLEDGE_BOOK, "&3&l❖ &b&lSoul Reforger",
                "&7A forbidden tome that rewrites a Soul's fate.", "",
                "&f&lWhat it does", "&7Unravels your current Soul and binds a",
                "&7brand new one, chosen completely at random.", "&7You may even receive the same Soul again.", "",
                "&f&lGood to know", "&7Your Soul Shards, abilities and cooldowns",
                "&7are not touched. Consumed on use.", "",
                "&b&lRight-click to reforge");
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey("soulssmp", "soul_reforger"));
        meta.setMaxStackSize(1);
        meta.getPersistentDataContainer().set(reforgerKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    boolean isReforger(ItemStack item) {
        return item != null && item.getType() == Material.KNOWLEDGE_BOOK && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(reforgerKey, PersistentDataType.BYTE);
    }

    ItemStack soul(Soul soul, int stage) {
        List<String> lore = new ArrayList<>();
        if (stage == 0) {
            lore.add("&7" + soul.description);
            lore.add("");
            lore.add("&f&lPassives");
            for (String passive : soul.passives) {
                String[] parts = passive.split(": ", 2);
                lore.add(soul.colorCode.replace("&l", "") + parts[0]);
                lore.add("&7" + parts[1]);
            }
            lore.add("");
            lore.add("&f&lActive: " + soul.colorCode + soul.active);
            lore.add("&7" + soul.activeText);
            lore.add("&8Right-click while holding");
            lore.add("");
            lore.add("&f&lSoul Shards");
            lore.add("&7Abilities never spend shards. The more you hold");
            lore.add("&7(max 5), the faster your abilities recharge.");
        } else {
            lore.add("&f&lOriginal Soul: " + soul.display);
            lore.add("&f&lStage: &7" + ROMAN[stage] + " of V");
            lore.add("");
            lore.add("&c&lPowers disabled");
            lore.add("&7No active or passive abilities.");
            lore.add("");
            lore.add("&f&lRestoration");
            lore.add("&7Right-click a Soul Shard. Each one");
            lore.add("&7restores exactly one stage.");
        }
        ItemStack item = icon(Material.PAPER, soul.display, lore.toArray(String[]::new));
        ItemMeta meta = item.getItemMeta();
        if (stage > 0) {
            // Mostly grey, with a little of the original colour.
            TextColor tint = TextColor.color(mix(soul.main.getRed()), mix(soul.main.getGreen()), mix(soul.main.getBlue()));
            meta.displayName(Component.text("Shattered " + soul.plain + " — Stage " + ROMAN[stage], tint)
                    .decorate(TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        }
        meta.setItemModel(new NamespacedKey("soulssmp", soul.id() + "_soul" + (stage > 0 ? "_" + stage : "")));
        meta.setMaxStackSize(1);
        meta.getPersistentDataContainer().set(soulKey, PersistentDataType.STRING, soul.name());
        meta.getPersistentDataContainer().set(stageKey, PersistentDataType.INTEGER, stage);
        item.setItemMeta(meta);
        return item;
    }

    private static int mix(int channel) { return (int) (150 * 0.7 + channel * 0.3); }

    private ItemStack owned(Player p, PlayerData d) {
        ItemStack item = soul(d.soul, d.stage);
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, p.getUniqueId().toString());
        item.setItemMeta(meta);
        return item;
    }

    /** A shard that is registered in the ledger, tied to an owner. */
    ItemStack signedShard(int amount, java.util.UUID id, java.util.UUID owner) {
        ItemStack item = shard(amount);
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(shardIdKey, PersistentDataType.STRING, id.toString());
        meta.getPersistentDataContainer().set(shardOwnerKey, PersistentDataType.STRING, owner.toString());
        item.setItemMeta(meta);
        return item;
    }

    java.util.UUID shardId(ItemStack item) {
        if (!isShard(item)) return null;
        String raw = item.getItemMeta().getPersistentDataContainer().get(shardIdKey, PersistentDataType.STRING);
        try {
            return raw == null ? null : java.util.UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    boolean isSoul(ItemStack item) {
        return item != null && item.getType() == Material.PAPER && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(soulKey, PersistentDataType.STRING);
    }

    /** True only for this player's own assigned Soul. */
    boolean isOwnSoul(Player p, ItemStack item) {
        if (!isSoul(item)) return false;
        PlayerData d = plugin.data.get(p.getUniqueId());
        var tags = item.getItemMeta().getPersistentDataContainer();
        return d.soul != null && d.soul.name().equals(tags.get(soulKey, PersistentDataType.STRING))
                && p.getUniqueId().toString().equals(tags.get(ownerKey, PersistentDataType.STRING));
    }

    boolean isShard(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(shardKey, PersistentDataType.BYTE);
    }

    boolean carries(Player p, String mode) {
        var inv = p.getInventory();
        if (isOwnSoul(p, inv.getItemInMainHand()) || isOwnSoul(p, inv.getItemInOffHand())) return true;
        if (mode.equalsIgnoreCase("held")) return false;
        for (ItemStack item : inv.getContents()) if (isOwnSoul(p, item)) return true;
        return isOwnSoul(p, p.getItemOnCursor());
    }

    /**
     * Updates the Soul item where it is. Nothing is ever moved: outdated copies are replaced in
     * their own slot and extra copies are removed.
     */
    void sync(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        var inv = p.getInventory();
        ItemStack wanted = d.soul == null || !d.rewarded ? null : owned(p, d);
        boolean kept = false;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (!isSoul(item)) continue;
            if (wanted == null || kept) inv.setItem(i, null);
            else {
                if (!item.isSimilar(wanted)) inv.setItem(i, wanted.clone());
                kept = true;
            }
        }
        if (isSoul(p.getItemOnCursor())) {
            p.setItemOnCursor(wanted == null || kept ? null : wanted.clone());
            kept = wanted != null;
        }
        if (kept || wanted == null) return;
        int slot = d.soulSlot >= 0 && d.soulSlot < inv.getSize() && inv.getItem(d.soulSlot) == null
                ? d.soulSlot : inv.firstEmpty();
        if (slot < 0) Msg.send(p, Msg.Kind.ERROR, "INVENTORY FULL", "Free a slot and run <white>/soul</white> to get your Soul back.");
        else inv.setItem(slot, wanted);
        d.soulSlot = -1;
    }
}
