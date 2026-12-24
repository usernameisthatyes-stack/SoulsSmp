package dev.soulssmp.restoration;

import java.util.Set;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/**
 * Gold outline through a scoreboard team. What the player had before is written on the player,
 * so it is put back even after a crash.
 */
final class GoldGlow {
    private static final String TEAM = "ssmp_gold";
    private final NamespacedKey key;

    GoldGlow(Plugin plugin) { key = new NamespacedKey(plugin, "gold_glow"); }

    private static Team gold(Scoreboard board) {
        Team team = board.getTeam(TEAM);
        if (team == null) team = board.registerNewTeam(TEAM);
        team.color(NamedTextColor.GOLD);
        return team;
    }

    void update(Set<Player> inside) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (inside.contains(player)) add(player);
            else remove(player);
        }
    }

    private void add(Player player) {
        Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
        if (!player.getPersistentDataContainer().has(key, PersistentDataType.STRING)) {
            Team before = board.getEntryTeam(player.getName());
            // "1|team" if the player was already glowing for another reason.
            player.getPersistentDataContainer().set(key, PersistentDataType.STRING,
                    (player.isGlowing() ? "1|" : "0|") + (before == null ? "" : before.getName()));
        }
        Team team = gold(board);
        if (!team.hasEntry(player.getName())) team.addEntry(player.getName());
        if (!player.isGlowing()) player.setGlowing(true);
    }

    /** Does nothing for a player this ritual never lit. */
    void remove(Player player) {
        String saved = player.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (saved == null) return;
        Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
        gold(board).removeEntry(player.getName());
        Team before = board.getTeam(saved.substring(2));
        if (before != null) before.addEntry(player.getName());
        if (saved.startsWith("0")) player.setGlowing(false);
        player.getPersistentDataContainer().remove(key);
    }
}
