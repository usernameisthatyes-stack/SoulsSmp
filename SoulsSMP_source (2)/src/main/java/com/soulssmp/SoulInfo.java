package com.soulssmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.file.FileConfiguration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Single source of truth for every Soul's passives, abilities and cooldowns as shown to players
 * (item lore, /souls and the Soul info menu). All numbers are read from the live config, so what
 * the lore says is what the plugin enforces.
 */
final class SoulInfo {
    /** A named ability. {@code details} are optional extra bullet lines. */
    record Entry(String name, String description, List<String> details) {
        Entry(String name, String description, String... details) {
            this(name, description, java.util.Arrays.stream(details).filter(java.util.Objects::nonNull).toList());
        }
    }

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private final SoulsPlugin plugin;

    SoulInfo(SoulsPlugin plugin) { this.plugin = plugin; }

    private FileConfiguration c() { return plugin.getConfig(); }
    private double n(String path, double def) { return c().getDouble(path, def); }

    // ---------------------------------------------------------------- formatting helpers

    static String num(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v);
    }

    static String pct(double fraction) { return num(fraction * 100) + "%"; }

    static String hearts(double health) { return num(health / 2.0); }

    /** 75 -> "75 seconds", 8700 -> "145 minutes", 5400 -> "90 minutes". */
    static String duration(double seconds) {
        long s = Math.round(seconds);
        if (s >= 120 && s % 60 == 0) return (s / 60) + " minutes";
        if (s == 60) return "60 seconds";
        return s + (s == 1 ? " second" : " seconds");
    }

    /** 90 -> "1m 30s". Used for effect durations. */
    static String clock(double seconds) {
        long s = Math.round(seconds);
        if (s >= 60 && s % 60 == 0) return (s / 60) + "m";
        if (s > 60) return (s / 60) + "m " + (s % 60) + "s";
        return s + "s";
    }

    // ---------------------------------------------------------------- content

    List<Entry> passives(Soul s) {
        List<Entry> out = new ArrayList<>();
        switch (s) {
            case FROST -> out.add(new Entry("Frozen Guard",
                    "Gain " + pct(n("souls.frost.biome-damage-reduction", 0.02)) + " additional damage reduction and "
                            + pct(n("souls.frost.biome-attack-speed", 0.01)) + " attack speed while in snowy or icy biomes."));
            case TUFT -> {
                out.add(new Entry("Featherfall", "You take no fall damage at all."));
                out.add(new Entry("Double Jump", "Jump again in mid-air for a boost about a Wind Charge high."));
            }
            case DETERMINATION -> out.add(new Entry("Unbroken Will",
                    "Your determination strengthens your combat abilities.",
                    "Resistance I for " + num(n("souls.determination.unbroken-duration", 5)) + "s when you drop below 5 hearts ("
                            + duration(n("souls.determination.unbroken-cooldown", 60)) + " recharge)",
                    pct(n("souls.determination.last-stand-reduction", 0.05)) + " less damage taken below 30% health"));
            case SPEED -> {
                out.add(new Entry("Quick Hands", "Permanent Haste III."));
                out.add(new Entry("Swift Movement", "Permanent Speed II."));
            }
            case LIFE -> out.add(new Entry("Nature's Blessing",
                    "Your connection to nature strengthens your healing.",
                    "+" + hearts(n("souls.life.bonus-health", 4)) + " hearts (" + num(n("souls.life.bonus-health", 4))
                            + " health points) of maximum health, only while you hold the Life Soul",
                    "Restore half a heart every " + num(n("souls.life.living-essence-seconds", 16)) + "s while below "
                            + hearts(n("souls.life.living-essence-threshold", 12)) + " hearts",
                    pct(n("souls.life.natural-recovery-bonus", 0.05)) + " more hunger restored from food"));
            case TIDE -> out.add(new Entry("Crushing Pressure",
                    "Your attacks carry the force of the deepest oceans.",
                    "+" + pct(n("souls.tide.attack-speed-bonus", 0.10)) + " attack speed within "
                            + num(n("souls.tide.water-radius", 20)) + " blocks of water",
                    "Dolphin's Grace I while swimming",
                    "Water Breathing while underwater"));
            case FLAME -> {
                out.add(new Entry("Ember Touch",
                        pct(n("souls.flame.ember-chance", 0.10)) + " chance on hit to ignite your target for "
                                + num(n("souls.flame.ember-seconds", 10)) + " seconds. Fire Resistance still protects against it."));
                if (c().getBoolean("souls.flame.fire-resistance", false)) {
                    out.add(new Entry("Heat Resistance", "Permanent Fire Resistance."));
                }
            }
            case WARD -> out.add(new Entry("Soul Awareness",
                    "Your connection to darkness allows you to sense nearby players.",
                    pct(n("souls.ward.projectile-reduction", 0.05)) + " less projectile damage",
                    pct(n("souls.ward.explosion-reduction", 0.05)) + " less explosion damage",
                    c().getBoolean("souls.ward.steadfast", true)
                            ? pct(n("souls.ward.knockback-reduction", 0.05)) + " knockback resistance" : null));
            case MANIPULATION -> {
                out.add(new Entry("Unnatural Immunity",
                        "Your body rejects what would harm others.",
                        "Complete immunity to Poison and Nausea",
                        "They can never be applied, from potions, food or any other source",
                        "Other effects are not affected"));
                out.add(new Entry("False Reality",
                        pct(n("souls.manipulation.false-reality.chance", 0.20)) + " chance when you hit an enemy player to bend what they perceive for "
                                + num(n("souls.manipulation.false-reality.duration", 8)) + " seconds.",
                        "Their health display shows only 1 heart (visual only, real health is untouched)",
                        "Nearby players look like Steve and have scrambled names, for them alone",
                        "Friends and team mates are never affected"));
            }
        }
        return out;
    }

    Entry active(Soul s) {
        return switch (s) {
            case FROST -> new Entry("Frost Nova",
                    "Freeze enemies within " + num(n("souls.frost.nova-radius", 6)) + " blocks for "
                            + num(n("souls.frost.nova-duration", 3)) + " seconds.",
                    "Frozen players cannot move or turn their camera",
                    "Ender Pearls and Chorus Fruit are blocked",
                    "Golden Apples can still be eaten");
            case TUFT -> new Entry("Dash",
                    "Launch yourself in the direction you are looking.",
                    "Grants Lunge IV for " + num(n("souls.tuft.lunge-seconds", 30)) + " seconds",
                    "Slow Falling for " + num(n("souls.tuft.slow-falling-seconds", 2)) + " seconds afterwards");
            case DETERMINATION -> new Entry("Determination",
                    "Your next melee hit deals +" + pct(n("souls.determination.strike-bonus", 0.10)) + " damage.",
                    "Used up by the first successful hit");
            case SPEED -> new Entry("Velocity Burst",
                    "Release a burst of energy that slows every enemy within " + num(n("souls.speed.slow-radius", 8)) + " blocks.",
                    "Slowness " + roman((int) n("souls.speed.slow-amplifier", 1) + 1) + " for " + num(n("souls.speed.slow-seconds", 5)) + " seconds");
            case LIFE -> new Entry("Nature's Embrace",
                    "Release nature energy in a ring of green particles. You and your friends within "
                            + num(n("souls.life.embrace.radius", 8)) + " blocks gain Regeneration I for "
                            + num(n("souls.life.embrace.duration", 8)) + " seconds.",
                    "Enemies receive nothing",
                    "If you are hit, everyone's remaining regeneration drops to "
                            + num(n("souls.life.embrace.interrupted-seconds", 3)) + " seconds and the cooldown is longer");
            case TIDE -> new Entry("Tidal Chains",
                    "Shoot a chain of flowing water at an enemy within " + num(n("souls.tide.range", 15))
                            + " blocks. It wraps around them and pulls them to you.",
                    "Pull time grows with distance: " + num(n("souls.tide.chains.pull-seconds-at-10", 2)) + " seconds at 10 blocks, quicker when closer",
                    "Pulling stops within " + num(n("souls.tide.chains.stop-distance", 1)) + " block of you",
                    "Mining Fatigue " + roman((int) n("souls.tide.chains.fatigue-amplifier", 2) + 1) + " for "
                            + num(n("souls.tide.chains.fatigue-seconds", 3)) + " seconds",
                    "One enemy per cast, never friends or team mates");
            case FLAME -> new Entry("Fireball",
                    "Hurl an exploding fireball for " + hearts(n("souls.flame.fireball.damage-min", 16)) + "-"
                            + hearts(n("souls.flame.fireball.damage-max", 18)) + " hearts of damage.",
                    "Cannot be cast in rain or while burning");
            case WARD -> new Entry("Dark Territory",
                    "Plunge enemies within " + num(darkRadius()) + " blocks into Darkness for "
                            + num(n("souls.ward.dark-territory.min-seconds", 5)) + "-" + num(n("souls.ward.dark-territory.max-seconds", 8))
                            + " seconds (closer enemies suffer longer).",
                    "You gain Strength I and Resistance II for " + clock(n("souls.ward.dark-territory.buff-seconds", 90)));
            case MANIPULATION -> new Entry("Shapeshift",
                    "Choose a player with /shapeshift <name> (online or offline) and take their skin, nametag and TAB name.",
                    "Lets you use the active ability of the Soul they own, never their passives, fragments or items",
                    "All damage you deal is reduced by " + pct(n("souls.manipulation.shapeshift.damage-reduction", 0.45)),
                    "Lasts until cancelled: crouch and right-click the Soul",
                    "Crouch and right-click without a disguise cycles your abilities");
        };
    }

    /** Further active abilities listed next to the main one (Manipulation's other three). */
    List<Entry> extras(Soul s) {
        if (s != Soul.MANIPULATION) return List.of();
        return List.of(
                new Entry("Marionette",
                        "Bind one enemy within " + num(n("souls.manipulation.marionette.range", 20)) + " blocks with dark strings for "
                                + num(n("souls.manipulation.marionette.duration", 4)) + " seconds.",
                        "They cannot move but can still look around"),
                new Entry("False Identity",
                        "Create a copy of yourself for " + num(n("souls.manipulation.false-identity.duration", 15)) + " seconds.",
                        "It cannot deal damage and vanishes when hit"),
                new Entry("Mind Exchange",
                        "Swap places with an enemy within " + num(n("souls.manipulation.mind-exchange.range", 20)) + " blocks.",
                        "Never works on friends or team mates"));
    }

    double extraCooldown(Soul s, int index) {   // index into extras(): 0 marionette, 1 false identity, 2 mind exchange
        return plugin.manip.baseCooldown(index + 1);
    }

    /** The second ability, where a Soul has one. */
    Entry secondary(Soul s) {
        return switch (s) {
            case LIFE -> new Entry("Nature's Restoration",
                    "Crouch and right-click a friend to restore " + hearts(n("souls.life.friend.health", 14)) + " hearts.",
                    "Green guardian particles surround your friend",
                    "Range: " + num(n("souls.life.friend.range", 16)) + " blocks, friends only");
            case WARD -> new Entry("Focus: Echo Location",
                    "Crouch and right-click while holding your Soul. Like a Sculk Sensor, you sense enemy players within "
                            + num(n("souls.ward.focus.radius", 16)) + " blocks for " + num(n("souls.ward.focus.duration", 16)) + " seconds.",
                    "A heartbeat and a vibration pulse every " + num(n("souls.ward.focus.interval-seconds", 1.5)) + " seconds",
                    "Detected enemies glow briefly and feel something sensing them",
                    "Friends and team mates are never revealed");
            default -> null;
        };
    }

    /** Cooldown as shown to players. Life's Nature's Embrace has two outcomes. */
    String cooldownText(Soul s) {
        if (s == Soul.LIFE) {
            return duration(n("souls.life.embrace.cooldown-success", 60)) + " (" + duration(n("souls.life.embrace.cooldown-interrupted", 80)) + " if you are hit)";
        }
        return duration(plugin.cooldowns.baseSeconds(s));
    }

    double darkRadius() { return Math.max(20, Math.min(25, n("souls.ward.dark-territory.radius", 22))); }

    private static String roman(int v) {
        return switch (v) { case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; case 4 -> "IV"; default -> String.valueOf(v); };
    }

    // ---------------------------------------------------------------- item lore (MiniMessage)

    private static String hex(int rgb) { return String.format("#%06X", rgb & 0xFFFFFF); }

    /** Splits text into lines of about {@code width} characters on word boundaries. */
    static List<String> wrap(String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > width) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) lines.add(line.toString());
        return lines;
    }

    private static Component mm(String s) { return MM.deserialize("<!italic>" + s); }

    Component name(Soul s) {
        return mm("<bold><gradient:" + hex(s.theme1) + ":" + hex(s.theme2) + ">" + s.plain + "</gradient></bold>");
    }

    List<Component> lore(Soul s) {
        String t1 = hex(s.theme1), t2 = hex(s.theme2);
        List<Component> out = new ArrayList<>();
        out.add(mm("<color:" + t2 + "><italic>\"" + s.quote + "\"</italic></color>"));
        if (s == Soul.MANIPULATION) {
            out.add(mm(""));
            out.add(mm(" <color:#8C8C99>Category:</color> <color:" + t2 + ">Illusion</color>   <color:#8C8C99>Rarity:</color> <bold><color:" + t1 + ">Mythic</color></bold>"));
            for (String line : wrap(s.description + " Deceive, imitate and bend the reality of your enemies.", 38)) out.add(mm("   <color:#8C8C99>" + esc(line) + "</color>"));
        }
        out.add(mm(""));
        out.add(mm("<bold><color:" + t1 + ">PASSIVES</color></bold>"));
        for (Entry e : passives(s)) entry(out, e, t1, t2);
        out.add(mm(""));
        out.add(mm("<bold><color:" + t1 + ">ABILITIES</color></bold>"));
        entry(out, active(s), t1, t2);
        for (Entry extra : extras(s)) entry(out, extra, t1, t2);
        Entry second = secondary(s);
        if (second != null) {
            out.add(mm(""));
            out.add(mm("<bold><color:" + t1 + ">SECONDARY ABILITY</color></bold>"));
            entry(out, second, t1, t2);
        }
        out.add(mm(""));
        out.add(mm("<bold><color:" + t1 + ">COOLDOWNS</color></bold>"));
        String clock = s == Soul.MANIPULATION ? "<color:#8C8C99>" : "<gold>", clockEnd = s == Soul.MANIPULATION ? "</color>" : "</gold>", value = s == Soul.MANIPULATION ? "<color:" + t2 + ">" : "<yellow>";
        out.add(mm(" " + clock + "\u23F1" + clockEnd + " <color:" + t2 + ">" + active(s).name + ":</color> <bold>" + value
                + cooldownText(s) + "</bold>"));
        List<Entry> more = extras(s);
        for (int i = 0; i < more.size(); i++) {
            out.add(mm(" " + clock + "\u23F1" + clockEnd + " <color:" + t2 + ">" + more.get(i).name + ":</color> <bold>" + value
                    + duration(extraCooldown(s, i)) + "</bold>"));
        }
        if (second != null) {
            out.add(mm(" <gold>\u23F1</gold> <color:" + t2 + ">" + second.name + ":</color> <bold><yellow>"
                    + duration(plugin.cooldowns.secondaryBaseSeconds(s)) + "</yellow></bold>"));
        }
        return out;
    }

    private void entry(List<Component> out, Entry e, String t1, String t2) {
        out.add(mm(" <color:" + t2 + ">\u25B8</color> <bold><color:" + t1 + ">" + esc(e.name) + "</color></bold>"));
        for (String line : wrap(e.description, 38)) out.add(mm("   <gray>" + esc(line) + "</gray>"));
        for (String detail : e.details) {
            List<String> wrapped = wrap(detail, 34);
            for (int i = 0; i < wrapped.size(); i++) {
                out.add(mm("   <dark_gray>" + (i == 0 ? "\u2022 " : "  ") + "</dark_gray><gray>" + esc(wrapped.get(i)) + "</gray>"));
            }
        }
    }

    private static String esc(String s) { return MM.escapeTags(s); }

    // ---------------------------------------------------------------- legacy (&) lines for menus

    /** Plain lines for GUI icons: description then bullet details. */
    List<String> legacy(Entry e) {
        List<String> lines = new ArrayList<>();
        for (String l : wrap(e.description, 40)) lines.add("&7" + l);
        for (String d : e.details) for (String l : wrap(d, 38)) lines.add("&8\u2022 &7" + l);
        return lines;
    }
}
