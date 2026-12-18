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
        Menu menu = new Menu(36, "&8Souls");
        int[] slots = {10, 12, 14, 16, 19, 21, 23, 25};
        for (Soul s : Soul.values()) {
            menu.set(slots[s.ordinal()], gem(s, List.of("&7" + s.description, "",
                    "&f&lActive: " + s.colorCode + s.active, "&8Click for details")), c -> openInfo(p, s));
        }
        menu.set(31, SoulItemManager.icon(Material.BARRIER, "&c&lClose"), c -> p.closeInventory());
        menu.open(p);
    }

    private List<String> effects(Soul s) {
        return switch (s) {
            case FROST -> List.of("Freezes targets within 6 blocks for 3 seconds", "Frozen: cannot move, turn or teleport away",
                    "Frozen players can still attack and eat", "Frost Souls are immune to the freeze");
            case TUFT -> List.of("Dashes where your camera points, up or down", "Slow Falling for 2 seconds afterwards",
                    "Stops short of solid blocks", "No damage dealt");
            case DETERMINATION -> List.of("Your next melee hit deals +10% damage", "Used up by the first successful hit");
            case SPEED -> List.of("Speed II and Haste III for 10 seconds");
            case LIFE -> List.of("Restores 3 hearts over 3 seconds", "Damage does not interrupt the healing",
                    "Bone meals grass within 5 blocks");
            case TIDE -> List.of("Water pulse for 1.5 hearts, ignoring armor", "Cannot kill: leaves half a heart");
            case FLAME -> List.of("Shoots a fireball where you look", "Up to 6 damage, never more", "Small crater where it lands (configurable)");
            case WARD -> List.of("Shield for 5 seconds", "Takes 15% less damage", "Does not stack with Resistance");
        };
    }

    private List<String> special(Soul s) {
        return switch (s) {
            case FROST -> List.of("Snowy biomes: +2% damage and +1 attack speed", "Frozen Touch: 5% chance to slow (8s per target)");
            case TUFT -> List.of("Double Jump: one per airtime, about a Wind Charge high", "Maces gain Wind Burst II", "Maces deal 5% less damage",
                    "Normal knockback, no resistance");
            case DETERMINATION -> List.of("Unbroken Will: Resistance I below 5 hearts (60s)", "Last Stand: -5% damage below 30% health");
            case SPEED -> List.of("Quickstep: Speed I", "Haste: Haste I", "Aquatic Momentum: about 7% faster in water");
            case LIFE -> List.of("Living Essence: half a heart every 16s below 6 hearts", "Vitality: +1 heart", "Natural Recovery: 5% more hunger restored");
            case TIDE -> List.of("Ocean's Grace: Dolphin's Grace I in water", "Deep Breathing: Water Breathing underwater",
                    "Tidal Rhythm: +10% attack speed within 20 blocks of water");
            case FLAME -> List.of("Ember Touch: 5% chance to ignite for 5s, +3% damage", "Burning Spirit: embers near burning foes",
                    "Volcanic Presence: +5% damage in the Nether or near fire", "Heat Resistance: Fire Resistance");
            case WARD -> List.of("Dread Presence at 30-35% health: Darkness for 5-8s", "Lower health means longer Darkness",
                    "Reaches players within 20-25 blocks who can see you", "Guardian, Reinforced Spirit and Steadfast: -5% each");
        };
    }

    private List<String> restrictions(Soul s) {
        List<String> out = new ArrayList<>();
        out.add("Shattered Souls lose every power");
        if (s == Soul.FLAME) out.add("Fireball cannot be cast in rain or while burning");
        if (s == Soul.TUFT || s == Soul.SPEED) out.add("Movement abilities are blocked while frozen");
        out.add("Soul Friends are never harmed by Soul powers");
        return out;
    }

    private String[] block(String title, String color, List<String> lines) {
        List<String> lore = new ArrayList<>();
        for (String line : lines) lore.add("&7" + line);
        return lore.toArray(String[]::new);
    }

    void openInfo(Player p, Soul s) {
        Menu menu = new Menu(54, "&8" + s.plain);
        double cooldown = plugin.getConfig().getDouble("souls." + s.id() + ".cooldown", s.cooldown);
        menu.set(4, gem(s, List.of("&7" + s.description)));
        int[] slots = s.passives.size() == 4 ? new int[]{10, 12, 14, 16} : new int[]{11, 13, 15};
        for (int i = 0; i < s.passives.size() && i < slots.length; i++) {
            String[] parts = s.passives.get(i).split(": ", 2);
            menu.set(slots[i], SoulItemManager.icon(Material.PAPER, s.colorCode + parts[0], "&8&lPassive", "&7" + parts[1]));
        }
        menu.set(22, SoulItemManager.icon(Material.NETHER_STAR, s.colorCode + s.active, "&8&lActive ability", "&7" + s.activeText,
                "&f&lActivation: &7right-click while holding your Soul"));
        menu.set(29, SoulItemManager.icon(Material.BLAZE_POWDER, "&f&lAbility Effects", block("", "", effects(s))));
        menu.set(31, SoulItemManager.icon(Material.CLOCK, "&f&lCooldown", "&7" + (int) cooldown + " seconds",
                "&7Stored Soul Shards shorten it (up to " + plugin.shards.percent(plugin.shards.cooldownReduction(SoulChargeManager.MAX)) + "%)"));
        menu.set(33, SoulItemManager.icon(Material.ENCHANTED_BOOK, "&f&lSpecial Mechanics", block("", "", special(s))));
        menu.set(38, SoulItemManager.icon(Material.GHAST_TEAR, "&b&lBonuses", "&7Each stored Soul Shard: +1% active strength",
                "&7Cooldown cut (1-5 shards): " + plugin.shards.reductionTable(), "&7Shards are never spent by abilities", "&7Shards also repair shattered Souls"));
        menu.set(40, SoulItemManager.icon(Material.IRON_BARS, "&c&lRestrictions", block("", "", restrictions(s))));
        menu.set(45, SoulItemManager.icon(Material.ARROW, "&f&lBack"), c -> openMain(p));
        menu.set(49, SoulItemManager.icon(Material.BARRIER, "&c&lClose"), c -> p.closeInventory());
        menu.open(p);
    }
}
