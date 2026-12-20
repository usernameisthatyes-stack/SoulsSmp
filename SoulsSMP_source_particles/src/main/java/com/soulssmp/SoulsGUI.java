package com.soulssmp;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import java.util.ArrayList;
import java.util.List;

/**
 * /souls: a read-only guide to all eight Souls. The icons are plain display items with no Soul
 * data, and Menu cancels every click, drag, key press and drop, so nothing can be taken.
 */
final class SoulsGUI {
    private final SoulsPlugin plugin;

    SoulsGUI(SoulsPlugin plugin) { this.plugin = plugin; }

    /** Display-only gem: same look as the real item but carries no ownership or identity. */
    private ItemStack gem(Soul s, List<String> lore) {
        ItemStack item = SoulItemManager.icon(Material.PAPER, s.display, lore.toArray(String[]::new));
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey("soulssmp", s.id() + "_soul"));
        item.setItemMeta(meta);
        return item;
    }

    void openMain(Player p) {
        Menu menu = new Menu(45, "&8Souls");
        int[] slots = {10, 12, 14, 16, 19, 21, 23, 25, 31};
        for (Soul s : Soul.values()) {
            menu.set(slots[s.ordinal()], gem(s, List.of("&7" + s.description, "",
                    "&f&lActive: " + s.colorCode + s.active, "&8Click for details")), c -> openInfo(p, s));
        }
        menu.set(40, SoulItemManager.icon(Material.BARRIER, "&c&lClose"), c -> p.closeInventory());
        menu.open(p);
    }

    private List<String> restrictions(Soul s) {
        List<String> out = new ArrayList<>();
        out.add("Shattered Souls lose every power");
        if (s == Soul.FLAME) out.add("Fireball cannot be cast in rain or while burning");
        if (s == Soul.TUFT) out.add("Dash is blocked while frozen");
        if (s == Soul.MANIPULATION) {
            out.add("Shapeshift cannot copy a Manipulation Soul");
            out.add("Shapeshift lends active abilities only, at 55% damage");
        }
        out.add("Soul Friends are never harmed by Soul powers");
        return out;
    }

    private String[] lines(List<String> lines) {
        List<String> lore = new ArrayList<>();
        for (String line : lines) lore.add("&7" + line);
        return lore.toArray(String[]::new);
    }

    void openInfo(Player p, Soul s) {
        Menu menu = new Menu(54, "&8" + s.plain);
        menu.set(4, gem(s, List.of("&8\"" + s.quote + "\"", "&7" + s.description)));
        var passives = plugin.info.passives(s);
        int[] slots = passives.size() == 2 ? new int[]{11, 15} : new int[]{13};
        for (int i = 0; i < passives.size() && i < slots.length; i++) {
            var e = passives.get(i);
            List<String> lore = new ArrayList<>();
            lore.add("&8&lPassive");
            lore.addAll(plugin.info.legacy(e));
            menu.set(slots[i], SoulItemManager.icon(Material.PAPER, s.colorCode + e.name(), lore.toArray(String[]::new)));
        }
        var active = plugin.info.active(s);
        List<String> lore = new ArrayList<>();
        lore.add("&8&lActive ability");
        lore.addAll(plugin.info.legacy(active));
        lore.add("&f&lActivation: &7right-click while holding your Soul");
        lore.add("&f&lCooldown: &e" + plugin.info.cooldownText(s));
        var extras = plugin.info.extras(s);
        int[] extraSlots = {28, 30, 32};
        for (int i = 0; i < extras.size() && i < extraSlots.length; i++) {
            List<String> le = new ArrayList<>();
            le.add("&8&lActive ability");
            le.addAll(plugin.info.legacy(extras.get(i)));
            le.add("&f&lCooldown: &e" + SoulInfo.duration(plugin.info.extraCooldown(s, i)));
            menu.set(extraSlots[i], SoulItemManager.icon(Material.ECHO_SHARD, s.colorCode + extras.get(i).name(), le.toArray(String[]::new)));
        }
        var second = plugin.info.secondary(s);
        menu.set(second == null ? 22 : 21, SoulItemManager.icon(Material.NETHER_STAR, s.colorCode + active.name(), lore.toArray(String[]::new)));
        if (second != null) {
            List<String> l2 = new ArrayList<>();
            l2.add("&8&lSecondary ability");
            l2.addAll(plugin.info.legacy(second));
            l2.add("&f&lActivation: &7crouch + right-click while holding your Soul");
            l2.add("&f&lCooldown: &e" + SoulInfo.duration(plugin.cooldowns.secondaryBaseSeconds(s)));
            menu.set(23, SoulItemManager.icon(Material.AMETHYST_SHARD, s.colorCode + second.name(), l2.toArray(String[]::new)));
        }
        menu.set(31, SoulItemManager.icon(Material.CLOCK, "&f&lCooldown reduction", "&7Every Soul Fragment you hold shortens",
                "&7all cooldowns (up to " + plugin.shards.percent(plugin.shards.cooldownReduction(SoulChargeManager.MAX)) + "% at 5/5)."));
        menu.set(38, SoulItemManager.icon(Material.GHAST_TEAR, "&b&lSoul Fragments", "&7Cooldown cut (1-5 fragments): " + plugin.shards.reductionTable(),
                "&7Fragments are never spent by abilities", "&7Fragments also repair shattered Souls"));
        menu.set(40, SoulItemManager.icon(Material.IRON_BARS, "&c&lRestrictions", lines(restrictions(s))));
        menu.set(45, SoulItemManager.icon(Material.ARROW, "&f&lBack"), c -> openMain(p));
        menu.set(49, SoulItemManager.icon(Material.BARRIER, "&c&lClose"), c -> p.closeInventory());
        menu.open(p);
    }
}
