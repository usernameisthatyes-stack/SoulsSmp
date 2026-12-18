package com.soulssmp;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Every player-facing message: a bold gradient title with an icon, then a short grey line.
 * Values that come from players are escaped, so they can never inject formatting.
 */
final class Msg {
    enum Kind {
        SUCCESS("✓", "#55FF55", "#00AA00"),
        ERROR("✕", "#FF5555", "#AA0000"),
        INFO("◆", "#55FFFF", "#00AAAA"),
        WARN("!", "#FFFF55", "#FFAA00"),
        COOLDOWN("●", "#FFAA00", "#FF5555"),
        SHARD("◆", "#C9A8FF", "#8A5CFF");

        final String icon, from, to;

        Kind(String icon, String from, String to) { this.icon = icon; this.from = from; this.to = to; }
    }

    private static final MiniMessage MM = MiniMessage.miniMessage();

    /** Font for the text above the hotbar; null means the normal Minecraft font. Set from the config. */
    private static volatile Key barFont;

    private Msg() { }

    /** Call with the font id (e.g. "soulssmp:small"), or null/empty for normal-size text. */
    static void setBarFont(String id) {
        try { barFont = id == null || id.isBlank() ? null : Key.key(id.trim()); }
        catch (RuntimeException ex) { barFont = null; }
    }

    /** Applies the small hotbar font to an action bar line. */
    static Component small(Component line) {
        Key font = barFont;
        return font == null ? line : line.font(font);
    }

    static String esc(String raw) { return MM.escapeTags(raw); }

    private static Component title(Kind k, String title) {
        return MM.deserialize("<gradient:" + k.from + ":" + k.to + "><bold>" + k.icon + " " + title + "</bold></gradient>");
    }

    private static Component body(String text) { return MM.deserialize("<gray>" + text); }

    /** Chat message: title line, then the explanation. */
    static void send(CommandSender to, Kind k, String title, String text) {
        to.sendMessage(Component.text().append(title(k, title)).appendNewline().append(body(text)).build());
    }

    /** Action bar message on one line. */
    static void bar(Player p, Kind k, String title, String text) {
        p.sendActionBar(small(title(k, title).append(MM.deserialize(" <dark_gray>»</dark_gray> <gray>" + text))));
    }

    static void noPermission(CommandSender to) {
        send(to, Kind.ERROR, "NO PERMISSION", "You do not have permission to use this command.");
    }
}
