package dev.soulssmp.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The soul item tooltip, written as MiniMessage. One string is one tooltip line.
 * Everything listed comes from the soul's own passives and abilities, so it cannot drift from them.
 */
public final class SoulLore {
    private SoulLore() {}

    /** Longest line before it wraps. Lore never wraps by itself. */
    static final int WIDTH = 40;

    /** @param cooldownSeconds 0 for a passive */
    public record Entry(String name, String description, List<String> details, long cooldownSeconds) {}

    public static String name(SoulType type) {
        return colored(type, "<b>" + type.displayName().toUpperCase(Locale.ROOT) + "</b>");
    }

    public static List<String> lines(SoulType type, List<Entry> abilities, List<Entry> passives) {
        List<String> out = new ArrayList<>();
        out.add(colored(type, "(Soul)"));
        section(out, type, "ABILITIES", abilities);
        section(out, type, "PASSIVES", passives);

        out.add("");
        out.add(header(type, "COOLDOWNS"));
        for (Entry a : abilities) {
            out.add("<gray>- " + escape(a.name()) + ": " + colored(type, "<b>" + a.cooldownSeconds() + " seconds</b>"));
        }

        if (!type.weaknesses().isEmpty()) {
            out.add("");
            out.add(header(type, "WEAKNESSES"));
            for (String weakness : type.weaknesses()) bullet(out, weakness, "");
        }
        return out;
    }

    private static void section(List<String> out, SoulType type, String title, List<Entry> entries) {
        out.add("");
        out.add(header(type, title));
        for (Entry e : entries) {
            out.add(colored(type, "▸ <b>" + escape(e.name()) + "</b>"));
            for (String line : wrap(e.description(), WIDTH)) out.add("<gray>  " + escape(line));
            for (String detail : e.details()) bullet(out, detail, "  ");
        }
    }

    private static void bullet(List<String> out, String text, String indent) {
        String prefix = indent + "• ";
        for (String line : wrap(text, WIDTH - 2)) {
            out.add("<gray>" + prefix + escape(line));
            prefix = indent + "  ";
        }
    }

    private static String header(SoulType type, String title) { return colored(type, "<b>" + title + "</b>"); }

    private static String colored(SoulType type, String text) {
        String hex = String.format("#%06X", type.rgb());
        return "<color:" + hex + ">" + text + "</color>";
    }

    private static String escape(String text) { return text.replace("<", "\\<"); }

    static List<String> wrap(String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.trim().split("\\s+")) {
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
}
