package com.soulssmp;

import org.bukkit.Color;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

enum Soul {
    FROST("&b&l", "Frost Soul", "Ice, freezing and crowd control.", "Frost Nova", 75, 0x55EFFF, 0xB9F7FF,
            List.of("Frozen Touch: 5% chance to slow on melee", "Absolute Zero: immune to freezing", "Frozen Guard: -5% damage on snow or ice; +2% damage and +1 attack speed in snowy biomes"),
            "Freezes enemies solid for 3s: no moving or turning, but they can still fight and eat"),
    TUFT("&f&l", "Tuft Soul", "Wind, feathers and aerial movement.", "Tuft Dash", 35, 0xA5E9FF, 0xF5FCFF,
            List.of("Featherfall: -45% fall damage", "Double Jump: one extra jump per airtime, about a Wind Charge high", "Windrunner: +5% speed while sprinting", "Wind Mace: Maces gain Wind Burst II but deal 5% less damage"),
            "Powerful dash where you look, then brief Slow Falling"),
    DETERMINATION("&c&l", "Determination Soul", "Endurance and crimson energy.", "Determined Strike", 75, 0xD92745, 0xFF5365,
            List.of("Unbroken Will: Resistance I below 5 hearts", "Last Stand: -5% damage below 30% health"),
            "Your next melee hit deals +10% damage"),
    SPEED("&9&l", "Speed Soul", "Electricity and movement.", "Velocity Burst", 80, 0x347BFF, 0x77E8FF,
            List.of("Quickstep: Speed I", "Aquatic Momentum: about 7% faster in water", "Haste: Haste I"),
            "Speed II and Haste III for 10s"),
    LIFE("&a&l", "Life Soul", "Nature, healing and life energy.", "Life Surge", 90, 0x25D878, 0xA5FF78,
            List.of("Living Essence: half a heart every 16s below 6 hearts", "Vitality: +1 heart", "Natural Recovery: 5% more hunger restored"),
            "Restores 3 hearts over 3s and blooms nearby grass"),
    TIDE("&3&l", "Tide Soul", "Water movement and water attacks.", "Undertow", 85, 0x20BFC1, 0x8FF0EA,
            List.of("Ocean's Grace: Dolphin's Grace I in water", "Deep Breathing: Water Breathing underwater", "Tidal Rhythm: +10% attack speed near water"),
            "1.5 heart armor-piercing pulse that cannot kill"),
    FLAME("&6&l", "Flame Soul", "Fire, heat and offense.", "Fireball", 85, 0xFF9638, 0xFFC94D,
            List.of("Heat Resistance: Fire Resistance", "Ember Touch: 5% chance to ignite for 5s, +3% damage", "Burning Spirit: embers near burning foes", "Volcanic Presence: +5% damage in the Nether or near fire"),
            "Exploding fireball; fails in rain or while burning"),
    WARD("&9&l", "Ward Soul", "Defense, shields and stability.", "Protective Ward", 90, 0x8CB9FF, 0xDCE8F5,
            List.of("Guardian: -5% projectile damage", "Reinforced Spirit: -5% explosion damage", "Steadfast: -5% knockback", "Dread Presence: at 30-35% health, Darkness for nearby players who see you"),
            "-15% incoming damage for 5s");

    final String colorCode, plain, display, description, active, activeText;
    net.kyori.adventure.text.format.NamedTextColor glow;
    final int cooldown;
    final Color main, light;
    final List<String> passives;

    Soul(String code, String name, String description, String active, int cooldown, int main, int light,
         List<String> passives, String activeText) {
        this.colorCode = code;
        this.plain = name;
        this.display = code + name;
        this.description = description;
        this.active = active;
        this.cooldown = cooldown;
        this.main = Color.fromRGB(main);
        this.light = Color.fromRGB(light);
        this.passives = passives;
        this.activeText = activeText;
        this.glow = switch (name()) {
            case "FROST" -> net.kyori.adventure.text.format.NamedTextColor.AQUA;
            case "TUFT" -> net.kyori.adventure.text.format.NamedTextColor.WHITE;
            case "DETERMINATION" -> net.kyori.adventure.text.format.NamedTextColor.RED;
            case "SPEED" -> net.kyori.adventure.text.format.NamedTextColor.BLUE;
            case "LIFE" -> net.kyori.adventure.text.format.NamedTextColor.GREEN;
            case "TIDE" -> net.kyori.adventure.text.format.NamedTextColor.DARK_AQUA;
            case "FLAME" -> net.kyori.adventure.text.format.NamedTextColor.GOLD;
            default -> net.kyori.adventure.text.format.NamedTextColor.LIGHT_PURPLE;
        };
    }

    String id() { return name().toLowerCase(java.util.Locale.ROOT); }

    /** Bold, coloured name for MiniMessage text. */
    String mini() { return String.format("<bold><color:#%06X>%s</color></bold>", main.asRGB(), plain); }

    static Soul random(Soul not) {
        Soul s;
        do { s = values()[ThreadLocalRandom.current().nextInt(values().length)]; } while (s == not);
        return s;
    }
}
