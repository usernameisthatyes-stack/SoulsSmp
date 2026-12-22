package com.soulssmp;

import org.bukkit.Color;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

enum Soul {
    FROST("&b&l", "Frost Soul", "Ice, freezing and crowd control.", "Frost Nova", 75, 0x55EFFF, 0xB9F7FF,
            "Even time freezes in my presence.", 0x7FDBFF, 0xE6FBFF),
    TUFT("&f&l", "Tuft Soul", "Wind, feathers and aerial movement.", "Dash", 30, 0xA5E9FF, 0xF5FCFF,
            "The sky was never the limit.", 0xD8F5D0, 0xFFFFFF),
    DETERMINATION("&c&l", "Determination Soul", "Endurance and crimson energy.", "Determination", 75, 0xD92745, 0xFF5365,
            "I may fall, but I will never surrender.", 0xDC143C, 0xFF8C42),
    SPEED("&e&l", "Speed Soul", "Electricity and movement.", "Velocity Burst", 80, 0xFFD700, 0xFFF6B0,
            "The world is so slow, yet I never stop.", 0xFFD700, 0xFFF6B0),
    LIFE("&a&l", "Life Soul", "Nature, healing and life energy.", "Nature's Embrace", 60, 0x25D878, 0xA5FF78,
            "Everything that lives deserves another chance.", 0x55E65A, 0xC4FF5A),
    TIDE("&3&l", "Tide Soul", "Water movement and water attacks.", "Tidal Chains", 85, 0x20BFC1, 0x8FF0EA,
            "The deeper you go, the harder it becomes to breathe.", 0x1F4FBF, 0x3FE0E0),
    FLAME("&6&l", "Flame Soul", "Fire, heat and offense.", "Fireball", 120, 0xFF9638, 0xFFC94D,
            "I was not born to fade. I was born to burn.", 0xFF8A1F, 0xFFD34D),
    WARD("&5&l", "Ward Soul", "Defense, shields and stability.", "Dark Territory", 8700, 0x7B3FD1, 0xBFF4FF,
            "You cannot escape what you cannot see.", 0x7B3FD1, 0xBFF4FF),
    MANIPULATION("&8&l", "Manipulation Soul", "Deception, imitation, control and distortion.", "Shapeshift", 60, 0x15101E, 0x6B2FA8,
            "Nothing you see is what it seems.", 0x7B3FBF, 0xB08AE6);

    final String colorCode, plain, display, description, active, quote;
    net.kyori.adventure.text.format.NamedTextColor glow;
    final int cooldown;
    final Color main, light;
    /** Lore theme: gradient start and end (RGB). */
    final int theme1, theme2;

    Soul(String code, String name, String description, String active, int cooldown, int main, int light,
         String quote, int theme1, int theme2) {
        this.colorCode = code;
        this.plain = name;
        this.display = code + name;
        this.description = description;
        this.active = active;
        this.cooldown = cooldown;
        this.main = Color.fromRGB(main);
        this.light = Color.fromRGB(light);
        this.quote = quote;
        this.theme1 = theme1;
        this.theme2 = theme2;
        this.glow = switch (name()) {
            case "FROST" -> net.kyori.adventure.text.format.NamedTextColor.AQUA;
            case "TUFT" -> net.kyori.adventure.text.format.NamedTextColor.WHITE;
            case "DETERMINATION" -> net.kyori.adventure.text.format.NamedTextColor.RED;
            case "SPEED" -> net.kyori.adventure.text.format.NamedTextColor.YELLOW;
            case "LIFE" -> net.kyori.adventure.text.format.NamedTextColor.GREEN;
            case "TIDE" -> net.kyori.adventure.text.format.NamedTextColor.DARK_AQUA;
            case "FLAME" -> net.kyori.adventure.text.format.NamedTextColor.GOLD;
            case "MANIPULATION" -> net.kyori.adventure.text.format.NamedTextColor.DARK_GRAY;
            default -> net.kyori.adventure.text.format.NamedTextColor.DARK_PURPLE;
        };
    }

    String id() { return name().toLowerCase(java.util.Locale.ROOT); }

    /** Bold, coloured name for MiniMessage text. */
    String mini() { return String.format("<bold><color:#%06X>%s</color></bold>", textColor(), plain); }

    /** Colour used for text: the main colour, or the lighter accent when the main colour is too dark to read (Manipulation). */
    int textColor() {
        int rgb = main.asRGB();
        int lum = ((rgb >> 16) & 0xFF) * 3 + ((rgb >> 8) & 0xFF) * 6 + (rgb & 0xFF);
        return lum < 700 ? light.asRGB() : rgb;
    }

    static Soul random(Soul not) {
        Soul s;
        do { s = values()[ThreadLocalRandom.current().nextInt(values().length)]; } while (s == not);
        return s;
    }
}
