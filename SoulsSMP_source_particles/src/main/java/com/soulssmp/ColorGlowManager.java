package com.soulssmp;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Coloured glowing outlines. Minecraft takes the outline colour from the player's scoreboard team,
 * so the player is moved to a temporary colour team and put back afterwards.
 * Their original team (and its options) is remembered and restored exactly.
 */
final class ColorGlowManager {
    private record Saved(Team previous) {}

    private final SoulsPlugin plugin;
    private final Map<UUID, Saved> saved = new HashMap<>();
    private final Map<UUID, BukkitTask> tasks = new HashMap<>();

    ColorGlowManager(SoulsPlugin plugin) { this.plugin = plugin; }

    private Scoreboard board() { return Bukkit.getScoreboardManager().getMainScoreboard(); }

    void glow(Player p, NamedTextColor color, int ticks) {
        Scoreboard board = board();
        String entry = p.getName();
        UUID id = p.getUniqueId();
        Team current = board.getEntryTeam(entry);
        if (!saved.containsKey(id)) saved.put(id, new Saved(current != null && !isOurs(current) ? current : null));
        String name = "sg_" + NamedTextColor.NAMES.key(color);
        Team team = board.getTeam(name);
        if (team == null) team = board.registerNewTeam(name);
        team.color(color);
        Team previous = saved.get(id).previous;
        if (previous != null) {                       // keep the look and rules of their own team
            team.prefix(previous.prefix());
            team.suffix(previous.suffix());
            team.setAllowFriendlyFire(previous.allowFriendlyFire());
            team.setCanSeeFriendlyInvisibles(previous.canSeeFriendlyInvisibles());
            for (Team.Option option : Team.Option.values()) team.setOption(option, previous.getOption(option));
        }
        team.addEntry(entry);
        p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, ticks, 0, false, false, false));
        BukkitTask old = tasks.remove(id);
        if (old != null) old.cancel();
        tasks.put(id, Bukkit.getScheduler().runTaskLater(plugin, () -> restore(p), ticks + 2L));
    }

    private boolean isOurs(Team team) { return team.getName().startsWith("sg_"); }

    /** Puts the player back in the team they had. Safe to call when nothing is active. */
    void restore(Player p) {
        UUID id = p.getUniqueId();
        BukkitTask task = tasks.remove(id);
        if (task != null) task.cancel();
        Saved s = saved.remove(id);
        if (s == null) return;
        Scoreboard board = board();
        Team now = board.getEntryTeam(p.getName());
        if (now != null && isOurs(now)) now.removeEntry(p.getName());
        if (s.previous != null && board.getTeam(s.previous.getName()) != null) s.previous.addEntry(p.getName());
    }

    void restoreAll() {
        for (Player p : Bukkit.getOnlinePlayers()) restore(p);
        for (Team team : board().getTeams()) if (isOurs(team) && team.getEntries().isEmpty()) team.unregister();
    }
}
