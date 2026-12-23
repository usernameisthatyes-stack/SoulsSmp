package dev.soulssmp.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The soul item tooltip, written as MiniMessage. One string is one tooltip line. */
public final class SoulLore {
    private SoulLore() {}

    /** Longest description line before it wraps. Lore never wraps by itself. */
    static final int WIDTH = 36;
    private static final String NONE = "<gray>- Not revealed yet";

    public record PassiveInfo(String name, String effect) {}
    public record AbilityInfo(String name, long cooldownSeconds, String description) {}

    public static String name(SoulType type) {
        return colored(type, "<b>" + type.displayName().toUpperCase(Locale.ROOT) + "</b>");
    }

    /** @param soulbound true for a player's own item, false for display copies */
    public static List<String> lines(SoulType type, List<PassiveInfo> passives, List<AbilityInfo> abilities,
            boolean soulbound) {
        List<String> out = new ArrayList<>();
        out.add(colored(type, "(Soul)"));
        out.add("<white><b>SOULS SMP</b></white>");

        out.add("");
        out.add(heading(type, "PASSIVES"));
        if (passives.isEmpty()) out.add(NONE);
        for (PassiveInfo p : passives) {
            out.add(colored(type, "- " + escape(p.name())));
            for (String line : wrap(p.effect())) out.add("<gray>  " + escape(line));
        }

        out.add("");
        out.add(heading(type, "ABILITY"));
        if (abilities.isEmpty()) out.add(NONE);
        for (AbilityInfo a : abilities) {
            out.add(colored(type, "- " + escape(a.name())));
            out.add("<gray>Cooldown: <white>" + a.cooldownSeconds() + "s");
            for (String line : wrap(a.description())) out.add("<gray>" + escape(line));
        }

        if (!type.weaknesses().isEmpty()) {
            out.add("");
            out.add(heading(type, "WEAKNESSES"));
            for (String weakness : type.weaknesses()) {
                String prefix = "- ";
                for (String line : wrap(weakness)) {
                    out.add("<white>" + prefix + escape(line));
                    prefix = "  ";
                }
            }
        }

        if (soulbound) {
            out.add("");
            out.add("<dark_gray>Soulbound");
        }
        return out;
    }

    /** The soul's emblem from the resource pack (white keeps its own colours), then the title. */
    private static String heading(SoulType type, String title) {
        return "<font:soulssmp:icons><white>" + type.icon() + "</white></font> "
                + colored(type, "<b>" + title + "</b>");
    }

    private static String colored(SoulType type, String text) {
        String hex = String.format("#%06X", type.rgb());
        return "<color:" + hex + ">" + text + "</color>";
    }

    private static String escape(String text) { return text.replace("<", "\\<"); }

    static List<String> wrap(String text) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.trim().split("\\s+")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > WIDTH) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) lines.add(line.toString());
        return lines;
    }
}
