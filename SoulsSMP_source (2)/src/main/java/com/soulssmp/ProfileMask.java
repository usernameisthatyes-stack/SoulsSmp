package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What other clients are TOLD about a player: the name and skin sent in the tab-list/player-info packet.
 * Nothing here touches the real account, UUID, username, server-side player list or chat name.
 * <ul>
 *   <li>disguises: everybody sees player X as someone else (Shapeshift)</li>
 *   <li>viewer masks: ONE viewer sees other players with fake names and the Steve skin (False Reality)</li>
 * </ul>
 * The actual rewriting of the outgoing packets needs ProtocolLib ({@link ProtocolMask}). Without it nothing is
 * rewritten and {@link #packetSupport} is false; callers then tell the player what is not available.
 */
final class ProfileMask {
    record Fake(String name, String texture, String signature) { }

    private final SoulsPlugin plugin;
    private final Map<UUID, Fake> disguises = new ConcurrentHashMap<>();
    private final Map<UUID, Map<UUID, Fake>> viewerMasks = new ConcurrentHashMap<>();
    boolean packetSupport;
    private ProtocolMask protocol;

    ProfileMask(SoulsPlugin plugin) {
        this.plugin = plugin;
        if (Bukkit.getPluginManager().getPlugin("ProtocolLib") == null) {
            plugin.getLogger().warning("ProtocolLib is not installed: Shapeshift cannot change the skin or nametag others see, and "
                    + "False Reality cannot change skins and names (the fake health display and the TAB name still work).");
            return;
        }
        try {
            protocol = new ProtocolMask(plugin, this);
            protocol.install();
            packetSupport = true;
            plugin.getLogger().info("ProtocolLib found: client-side skin and name masks are active.");
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not hook ProtocolLib (" + t + "). Skin and nametag masks are disabled.");
        }
    }

    void shutdown() {
        if (protocol != null) { try { protocol.remove(); } catch (Throwable ignored) { } }
        disguises.clear();
        viewerMasks.clear();
    }

    /** Called from the network thread by the packet adapter. */
    Fake resolve(UUID viewer, UUID target) {
        Map<UUID, Fake> mine = viewerMasks.get(viewer);
        if (mine != null && !viewer.equals(target)) {
            Fake f = mine.get(target);
            if (f != null) return f;
        }
        return disguises.get(target);
    }

    void disguise(UUID target, Fake fake) { disguises.put(target, fake); }
    void undisguise(UUID target) { disguises.remove(target); }
    void maskViewer(UUID viewer, Map<UUID, Fake> fakes) { viewerMasks.put(viewer, new ConcurrentHashMap<>(fakes)); }
    void unmaskViewer(UUID viewer) { viewerMasks.remove(viewer); }

    /** Makes every viewer receive a fresh player-info packet for the subject (hide, then show a moment later). */
    void refreshSubject(Player subject, Collection<? extends Player> viewers) {
        if (!packetSupport) return;
        for (Player v : viewers) {
            if (v.equals(subject) || !v.isOnline()) continue;
            v.hidePlayer(plugin, subject);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (Player v : viewers) if (v.isOnline() && subject.isOnline() && !v.equals(subject)) v.showPlayer(plugin, subject);
        }, 2L);
    }

    /** Makes one viewer receive fresh player-info packets for each of the subjects. */
    void refreshViewer(Player viewer, Collection<? extends Player> subjects) {
        if (!packetSupport) return;
        for (Player s : subjects) if (!s.equals(viewer)) viewer.hidePlayer(plugin, s);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!viewer.isOnline()) return;
            for (Player s : subjects) if (s.isOnline() && !s.equals(viewer)) viewer.showPlayer(plugin, s);
        }, 2L);
    }
}
