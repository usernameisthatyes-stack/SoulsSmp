package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import java.util.UUID;

/** Soul Friends: one-way by default, checked before any Soul damage or harmful effect. */
final class FriendManager {
    private final SoulsPlugin plugin;

    FriendManager(SoulsPlugin plugin) { this.plugin = plugin; }

    /** True when Soul powers of 'source' must leave 'victim' alone. */
    boolean protects(Entity source, Entity victim) {
        if (!(source instanceof Player a) || !(victim instanceof Player b) || a.equals(b)) return false;
        if (plugin.data.get(a.getUniqueId()).friends.contains(b.getUniqueId())) return true;
        return plugin.getConfig().getBoolean("friends.mutual", false)
                && plugin.data.get(b.getUniqueId()).friends.contains(a.getUniqueId());
    }

    boolean command(Player p, String[] args) {
        if (args.length == 0 || args.length > 2) {
            Msg.send(p, Msg.Kind.INFO, "SOUL FRIENDS", "<white>/friend [player]</white> <dark_gray>|</dark_gray> <white>/friend remove [player]</white> <dark_gray>|</dark_gray> <white>/friend list</white>");
            return true;
        }
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (args.length == 1 && args[0].equalsIgnoreCase("list")) {
            if (d.friends.isEmpty()) { Msg.send(p, Msg.Kind.INFO, "NO SOUL FRIENDS", "You have not added anyone yet. Use <white>/friend [player]</white>."); return true; }
            StringBuilder names = new StringBuilder();
            for (UUID id : d.friends) {
                String name = Bukkit.getOfflinePlayer(id).getName();
                names.append(name == null ? id.toString().substring(0, 8) : name).append(", ");
            }
            Msg.send(p, Msg.Kind.INFO, "SOUL FRIENDS", "<white>" + Msg.esc(names.substring(0, names.length() - 2)) + "</white>");
            return true;
        }
        boolean remove = args.length == 2 && args[0].equalsIgnoreCase("remove");
        if (args.length == 2 && !remove) {
            Msg.send(p, Msg.Kind.INFO, "SOUL FRIENDS", "Usage: <white>/friend remove [player]</white>");
            return true;
        }
        String name = args[args.length - 1];
        OfflinePlayer target = Bukkit.getPlayerExact(name);
        if (target == null) target = Bukkit.getOfflinePlayerIfCached(name);
        if (target == null || (!target.isOnline() && !target.hasPlayedBefore())) {
            Msg.send(p, Msg.Kind.ERROR, "PLAYER NOT FOUND", "No player named <white>" + Msg.esc(name) + "</white> was found.");
            return true;
        }
        if (target.getUniqueId().equals(p.getUniqueId())) {
            Msg.send(p, Msg.Kind.ERROR, "INVALID TARGET", "You cannot friend yourself.");
            return true;
        }
        String shown = target.getName() == null ? name : target.getName();
        if (remove) {
            if (d.friends.remove(target.getUniqueId())) {
                plugin.data.save(d);
                Msg.send(p, Msg.Kind.SUCCESS, "FRIEND REMOVED", "<white>" + Msg.esc(shown) + "</white> was removed from your Soul Friends.");
            } else {
                Msg.send(p, Msg.Kind.ERROR, "NOT A FRIEND", "<white>" + Msg.esc(shown) + "</white> is not on your Soul Friends list.");
            }
            return true;
        }
        if (!d.friends.add(target.getUniqueId())) {
            Msg.send(p, Msg.Kind.ERROR, "ALREADY FRIENDS", "<white>" + Msg.esc(shown) + "</white> is already your Soul Friend.");
            return true;
        }
        plugin.data.save(d);
        Msg.send(p, Msg.Kind.SUCCESS, "SOUL FRIEND ADDED", "Your Soul powers will no longer harm <white>" + Msg.esc(shown) + "</white>.");
        return true;
    }
}
